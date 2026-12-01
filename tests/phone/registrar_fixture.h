#pragma once
// Apoio aos testes do motor: o registrador SIP falso (tests/smoke/fake_registrar.py) como processo
// filho, com a porta de controle, e um EngineListener que guarda os eventos. Só POSIX: estes testes
// rodam no Linux.
#include <arpa/inet.h>
#include <fcntl.h>
#include <netinet/in.h>
#include <signal.h>
#include <spawn.h>
#include <sys/socket.h>
#include <sys/stat.h>
#include <sys/time.h>
#include <sys/types.h>
#include <sys/wait.h>
#include <unistd.h>

#include <algorithm>
#include <chrono>
#include <condition_variable>
#include <cstdio>
#include <cstdlib>
#include <deque>
#include <fstream>
#include <functional>
#include <iterator>
#include <map>
#include <mutex>
#include <stdexcept>
#include <string>
#include <thread>
#include <utility>
#include <vector>

#include "SipEngine.h"
#include "Video.h"

extern char** environ;

namespace phone_test {

// Uma porta livre em 127.0.0.1 para TCP e UDP ao mesmo tempo (o registrador usa as duas).
inline int FreePort() {
    for (int attempt = 0; attempt < 100; ++attempt) {
        sockaddr_in address;
        address.sin_family = AF_INET;
        address.sin_addr.s_addr = htonl(INADDR_LOOPBACK);
        address.sin_port = 0;
        const int tcp = socket(AF_INET, SOCK_STREAM, 0);
        if (tcp < 0 || bind(tcp, reinterpret_cast<sockaddr*>(&address), sizeof(address)) != 0) {
            if (tcp >= 0) close(tcp);
            continue;
        }
        socklen_t length = sizeof(address);
        getsockname(tcp, reinterpret_cast<sockaddr*>(&address), &length);
        const int udp = socket(AF_INET, SOCK_DGRAM, 0);
        const bool udpFree = udp >= 0 && bind(udp, reinterpret_cast<sockaddr*>(&address), sizeof(address)) == 0;
        const int port = ntohs(address.sin_port);
        if (udp >= 0) close(udp);
        close(tcp);
        if (udpFree) return port;
    }
    throw std::runtime_error("sem porta livre em 127.0.0.1");
}

// Um socket TCP ligado a 127.0.0.1:port, ou -1.
inline int ConnectTcp(int port) {
    const int fd = socket(AF_INET, SOCK_STREAM, 0);
    if (fd < 0) return -1;
    sockaddr_in address;
    address.sin_family = AF_INET;
    address.sin_addr.s_addr = htonl(INADDR_LOOPBACK);
    address.sin_port = htons(static_cast<unsigned short>(port));
    if (connect(fd, reinterpret_cast<sockaddr*>(&address), sizeof(address)) != 0) {
        close(fd);
        return -1;
    }
    return fd;
}

inline std::string ReadText(const std::string& path) {
    std::ifstream file(path.c_str(), std::ios::binary);
    return std::string(std::istreambuf_iterator<char>(file), std::istreambuf_iterator<char>());
}

// Sem o fim de linha que o registrador grava nos arquivos de --log e --transport-log.
inline std::string ReadLine(const std::string& path) {
    std::string text = ReadText(path);
    while (!text.empty() && (text.back() == '\n' || text.back() == '\r')) text.pop_back();
    return text;
}

// tests/smoke/fake_registrar.py numa porta livre, com os ramais 2001 e 2002 (mesma senha), a porta
// de controle (RING, HANGUP, LOG...) em outra porta livre e a PORTA do vídeo (--video-port) numa terceira. O
// construtor só volta quando o registrador avisa que está pronto (a porta de controle é a última a abrir). O
// destrutor mata o processo e apaga os arquivos.
class FakeRegistrar {
public:
    explicit FakeRegistrar(const std::string& password)
        : port_(FreePort()), controlPort_(FreePort()), videoPort_(FreePort()) {
        while (controlPort_ == port_) controlPort_ = FreePort();
        while (videoPort_ == port_ || videoPort_ == controlPort_) videoPort_ = FreePort();
        const char* base = std::getenv("TMPDIR");
        std::string pattern = std::string(base && *base ? base : "/tmp") + "/starsonic-phone-XXXXXX";
        std::vector<char> buffer(pattern.begin(), pattern.end());
        buffer.push_back('\0');
        if (!mkdtemp(buffer.data())) throw std::runtime_error("mkdtemp falhou");
        dir_ = buffer.data();

        const std::string script = std::string(STARSONIC_REPO_DIR) + "/tests/smoke/fake_registrar.py";
        const std::string port = std::to_string(port_);
        const std::string control = std::to_string(controlPort_);
        const std::string video = std::to_string(videoPort_);
        const std::string args[] = {"python3", script, "--host", "127.0.0.1", "--port", port,
                                    "--user", "2001,2002", "--password", password,
                                    "--log", UserAgentPath(), "--transport-log", TransportPath(),
                                    "--control-port", control, "--video-port", video};
        std::vector<char*> argv;
        for (const std::string& arg : args) argv.push_back(const_cast<char*>(arg.c_str()));
        argv.push_back(nullptr);

        // A saída do registrador vai para um arquivo: o teste não polui o terminal.
        posix_spawn_file_actions_t actions;
        posix_spawn_file_actions_init(&actions);
        posix_spawn_file_actions_addopen(&actions, 1, OutputPath().c_str(), O_WRONLY | O_CREAT | O_TRUNC, 0600);
        posix_spawn_file_actions_adddup2(&actions, 1, 2);
        const int status = posix_spawnp(&pid_, "python3", &actions, nullptr, argv.data(), environ);
        posix_spawn_file_actions_destroy(&actions);
        if (status != 0) {
            Cleanup();
            throw std::runtime_error("nao foi possivel iniciar o python3");
        }
        if (!WaitUntilReady(10)) {
            const std::string output = ReadText(OutputPath());
            Stop();
            Cleanup();
            throw std::runtime_error("o registrador falso nao subiu: " + output);
        }
    }

    ~FakeRegistrar() {
        Stop();
        Cleanup();
    }

    FakeRegistrar(const FakeRegistrar&) = delete;
    FakeRegistrar& operator=(const FakeRegistrar&) = delete;

    int port() const { return port_; }
    // Último User-Agent de um REGISTER (--log) e protocolo do último REGISTER aceito (--transport-log).
    std::string UserAgent() const { return ReadLine(UserAgentPath()); }
    std::string TransportUsed() const { return ReadLine(TransportPath()); }

    // Um comando na porta de controle e as linhas da resposta (a de LOG e a de VIDEO SDP sem o END); vazio se a
    // porta não respondeu em 5 s.
    std::vector<std::string> Control(const std::string& command) const {
        std::vector<std::string> lines;
        const int fd = ConnectTcp(controlPort_);
        if (fd < 0) return lines;
        timeval timeout;
        timeout.tv_sec = 5;
        timeout.tv_usec = 0;
        setsockopt(fd, SOL_SOCKET, SO_RCVTIMEO, &timeout, sizeof(timeout));
        const std::string request = command + "\n";
        // LOG e VIDEO SDP respondem várias linhas e END; os outros comandos, uma linha.
        const bool isLog = command == "LOG" || command == "VIDEO SDP";
        bool done = send(fd, request.data(), request.size(), MSG_NOSIGNAL) != static_cast<ssize_t>(request.size());
        std::string received;
        char chunk[4096];
        while (!done) {
            const ssize_t got = recv(fd, chunk, sizeof(chunk), 0);
            if (got <= 0) break;   // fechou ou o tempo acabou
            received.append(chunk, static_cast<size_t>(got));
            size_t end;
            while (!done && (end = received.find('\n')) != std::string::npos) {
                lines.push_back(received.substr(0, end));
                received.erase(0, end + 1);
                done = !isLog || lines.back() == "END";
            }
        }
        close(fd);
        if (isLog && !lines.empty() && lines.back() == "END") lines.pop_back();
        return lines;
    }

    // O registro de ligações (inv-out, ack-sent, bye-in...).
    std::vector<std::string> Log() const { return Control("LOG"); }

    bool LogHas(const std::string& line) const {
        const std::vector<std::string> log = Log();
        return std::find(log.begin(), log.end(), line) != log.end();
    }

    // Espera até `seconds` pela linha no registro de ligações.
    bool WaitForLog(const std::string& line, int seconds) const {
        const auto deadline = std::chrono::steady_clock::now() + std::chrono::seconds(seconds);
        while (!LogHas(line)) {
            if (std::chrono::steady_clock::now() >= deadline) return false;
            std::this_thread::sleep_for(std::chrono::milliseconds(20));
        }
        return true;
    }

    // O registro de ligações numa linha só, para as mensagens dos testes.
    std::string LogText() const {
        std::string text;
        for (const std::string& line : Log()) text += line + "; ";
        return text;
    }

    // Os datagramas com carga que chegaram na PORTA do vídeo (VIDEO PACKETS), de qualquer ligação; -1 se a porta
    // de controle não respondeu.
    int VideoPackets() const {
        const std::vector<std::string> reply = Control("VIDEO PACKETS");
        return reply.empty() ? -1 : std::stoi(reply[0]);
    }

    // Zera a contagem do VideoPackets (e as do VideoKeyframes e do VideoReplayed) e esquece os datagramas guardados (os
    // que o RINGVIDEO com o replay manda).
    void ResetVideoPackets() { Control("VIDEO PACKETS reset"); }

    // Os quadros-chave que chegaram na PORTA do vídeo desde o último ResetVideoPackets (VIDEO KEYFRAMES), um por
    // quadro: um IDR do H.264 ou um quadro-chave do VP8. -1 se a porta de controle não respondeu.
    int VideoKeyframes() const {
        const std::vector<std::string> reply = Control("VIDEO KEYFRAMES");
        return reply.empty() ? -1 : std::stoi(reply[0]);
    }

    // Os datagramas que a reprodução do RINGVIDEO com o replay mandou ao telefone desde o último ResetVideoPackets
    // (VIDEO REPLAYED): a imagem de um porteiro que o registrador ainda manda. -1 se a porta de controle não respondeu.
    int VideoReplayed() const {
        const std::vector<std::string> reply = Control("VIDEO REPLAYED");
        return reply.empty() ? -1 : std::stoi(reply[0]);
    }

    // Espera até `seconds` que o VideoPackets chegue a atLeast.
    bool WaitForVideoPackets(int atLeast, int seconds) const {
        const auto deadline = std::chrono::steady_clock::now() + std::chrono::seconds(seconds);
        while (VideoPackets() < atLeast) {
            if (std::chrono::steady_clock::now() >= deadline) return false;
            std::this_thread::sleep_for(std::chrono::milliseconds(20));
        }
        return true;
    }

    // O VideoPackets não muda durante `seconds`: nada chega na PORTA do vídeo.
    bool VideoPacketsStay(int seconds) const {
        const int start = VideoPackets();
        const auto deadline = std::chrono::steady_clock::now() + std::chrono::seconds(seconds);
        while (std::chrono::steady_clock::now() < deadline) {
            if (VideoPackets() != start) return false;
            std::this_thread::sleep_for(std::chrono::milliseconds(50));
        }
        return VideoPackets() == start;
    }

    // A origem da imagem de um convidado (VIDEO SOURCE <alvo> <origem>): "echo", "none", "color <Y> <U> <V>" ou
    // "default". Vale para a ligação de agora do alvo (o usuário da Request-URI do INVITE) e para as próximas.
    void VideoSource(const std::string& alvo, const std::string& source) const {
        const std::vector<std::string> reply = Control("VIDEO SOURCE " + alvo + " " + source);
        if (reply != std::vector<std::string>{"OK"}) {
            throw std::runtime_error("VIDEO SOURCE " + alvo + " " + source + ": " + (reply.empty() ? "sem resposta" : reply[0]));
        }
    }

    // Os datagramas com carga que chegaram do endereço de vídeo da ligação do alvo (VIDEO PACKETS <alvo>); -1 se a
    // porta de controle não respondeu.
    int PacketsOf(const std::string& alvo) const {
        const std::vector<std::string> reply = Control("VIDEO PACKETS " + alvo);
        return reply.empty() ? -1 : std::stoi(reply[0]);
    }

    // Os quadros-chave que chegaram desse endereço (VIDEO KEYFRAMES <alvo>); -1 se a porta de controle não respondeu.
    int KeyframesOf(const std::string& alvo) const {
        const std::vector<std::string> reply = Control("VIDEO KEYFRAMES " + alvo);
        return reply.empty() ? -1 : std::stoi(reply[0]);
    }

    // Espera até `seconds` que o PacketsOf(alvo) chegue a atLeast.
    bool WaitForPacketsOf(const std::string& alvo, int atLeast, int seconds) const {
        const auto deadline = std::chrono::steady_clock::now() + std::chrono::seconds(seconds);
        while (PacketsOf(alvo) < atLeast) {
            if (std::chrono::steady_clock::now() >= deadline) return false;
            std::this_thread::sleep_for(std::chrono::milliseconds(20));
        }
        return true;
    }

    // O PacketsOf(alvo) não muda durante `seconds`: nada chega do endereço de vídeo desse convidado.
    bool PacketsStayOf(const std::string& alvo, int seconds) const {
        const int start = PacketsOf(alvo);
        const auto deadline = std::chrono::steady_clock::now() + std::chrono::seconds(seconds);
        while (std::chrono::steady_clock::now() < deadline) {
            if (PacketsOf(alvo) != start) return false;
            std::this_thread::sleep_for(std::chrono::milliseconds(50));
        }
        return PacketsOf(alvo) == start;
    }

    // O último SDP que o telefone mandou (VIDEO SDP), uma linha por linha do SDP.
    std::string VideoSdp() const {
        std::string text;
        for (const std::string& line : Control("VIDEO SDP")) text += line + "\n";
        return text;
    }

private:
    std::string UserAgentPath() const { return dir_ + "/ua.txt"; }
    std::string TransportPath() const { return dir_ + "/transport.txt"; }
    std::string OutputPath() const { return dir_ + "/registrar.log"; }

    // A linha de pronto só sai depois que UDP, TCP e a porta de controle estão abertos.
    bool WaitUntilReady(int seconds) {
        const auto deadline = std::chrono::steady_clock::now() + std::chrono::seconds(seconds);
        while (std::chrono::steady_clock::now() < deadline) {
            int status = 0;
            if (waitpid(pid_, &status, WNOHANG) == pid_) {
                pid_ = 0;   // morreu antes de escutar
                return false;
            }
            if (ReadText(OutputPath()).find("controle em") != std::string::npos) return true;
            std::this_thread::sleep_for(std::chrono::milliseconds(50));
        }
        return false;
    }

    void Stop() {
        if (pid_ > 0) {
            kill(pid_, SIGTERM);
            int status = 0;
            waitpid(pid_, &status, 0);
            pid_ = 0;
        }
    }

    void Cleanup() {
        if (dir_.empty()) return;
        std::remove(UserAgentPath().c_str());
        std::remove(TransportPath().c_str());
        std::remove(OutputPath().c_str());
        rmdir(dir_.c_str());
    }

    int port_;
    int controlPort_;
    int videoPort_;
    std::string dir_;
    pid_t pid_ = 0;
};

struct RegistrationEvent {
    int code;
    bool active;
    int accountId;
};

inline const char* StateName(starsonic::CallState state) {
    static const char* const kNames[] = {"Incoming", "Calling", "Early", "Connecting", "Confirmed", "Disconnected"};
    return kNames[static_cast<int>(state)];
}

// OnBlf, como chegou.
struct BlfEvent {
    std::string number;
    starsonic::BlfState state;
};

inline const char* BlfName(starsonic::BlfState state) {
    static const char* const kNames[] = {"Free", "Ringing", "Busy", "Unknown"};
    return kNames[static_cast<int>(state)];
}

// OnCallVideo, como chegou.
struct VideoEvent {
    int callId;
    starsonic::CallVideo video;
};

// O CallVideo num texto curto, para as mensagens dos testes: os campos ligados, como "offered+active".
inline std::string VideoText(const starsonic::CallVideo& video) {
    std::string text;
    const std::pair<bool, const char*> fields[] = {{video.offered, "offered"}, {video.active, "active"},
                                                   {video.remote, "remote"},   {video.camera, "camera"},
                                                   {video.early, "early"},     {video.refused, "refused"},
                                                   {video.doorphone, "doorphone"}};
    for (const auto& field : fields) {
        if (!field.first) continue;
        if (!text.empty()) text += "+";
        text += field.second;
    }
    return text.empty() ? "none" : text;
}

// O RoomInfo num texto curto, para as mensagens dos testes: "room <id>[ out][ full][ ended]: <id>=<estado>[+image]
// @x,y,w,h; ...".
inline std::string RoomText(const starsonic::RoomInfo& room) {
    static const char* const kStates[] = {"Calling", "In", "Held"};
    auto number = [](double value) {
        std::string text = std::to_string(value);
        text.erase(text.find_last_not_of('0') + 1);
        if (!text.empty() && text.back() == '.') text.pop_back();
        return text;
    };
    std::string text = "room " + std::to_string(room.id) + (room.out ? " out" : "") + (room.full ? " full" : "") +
                       (room.ended ? " ended" : "") + ":";
    for (const starsonic::RoomMember& member : room.members) {
        text += " " + std::to_string(member.callId) + "=" + kStates[static_cast<int>(member.state)] +
                (member.image ? "+image" : "") + "@" + number(member.tile.x) + "," + number(member.tile.y) + "," +
                number(member.tile.width) + "," + number(member.tile.height) + ";";
    }
    return text;
}

// OnIncomingCall, OnRejectedBusy, OnCallState, OnTransfer ou OnRoom, como chegou.
struct CallEvent {
    enum Kind { Incoming, Busy, State, Transfer, Room };
    Kind kind;
    int callId;                     // Incoming, State e Transfer; em Room, o id da sala
    std::string user, name;         // Incoming e Busy
    starsonic::CallState state;     // State
    int code;                       // State e Transfer
};

// Guarda os eventos do motor (chegam na thread de eventos do motor; OnLog, em qualquer thread) e
// deixa o teste esperar por uma condição.
class RecordingListener : public starsonic::EngineListener {
public:
    using CallCondition = std::function<bool(const std::vector<CallEvent>&)>;

    void OnRegistration(int sipCode, bool active, int accountId) override {
        std::lock_guard<std::mutex> lock(mutex_);
        registrations_.push_back({sipCode, active, accountId});
        changed_.notify_all();
    }
    void OnIncomingCall(int callId, const std::string& user, const std::string& name) override {
        std::function<void(int)> hook;
        {
            std::lock_guard<std::mutex> lock(mutex_);
            calls_.push_back({CallEvent::Incoming, callId, user, name, starsonic::CallState::Incoming, 0});
            timeline_.emplace_back(callId, "incoming");
            hook = incomingHook_;
            changed_.notify_all();
        }
        if (hook) hook(callId);
    }
    void OnRejectedBusy(const std::string& user, const std::string& name) override {
        std::lock_guard<std::mutex> lock(mutex_);
        calls_.push_back({CallEvent::Busy, 0, user, name, starsonic::CallState::Incoming, 0});
        changed_.notify_all();
    }
    void OnCallState(int callId, starsonic::CallState state, int sipCode) override {
        std::lock_guard<std::mutex> lock(mutex_);
        calls_.push_back({CallEvent::State, callId, "", "", state, sipCode});
        timeline_.emplace_back(callId, std::string("state(") + StateName(state) + ")");
        changed_.notify_all();
    }
    void OnTransfer(int callId, int sipCode) override {
        std::lock_guard<std::mutex> lock(mutex_);
        calls_.push_back({CallEvent::Transfer, callId, "", "", starsonic::CallState::Incoming, sipCode});
        timeline_.emplace_back(callId, "transfer(" + std::to_string(sipCode) + ")");
        changed_.notify_all();
    }
    void OnBlf(const std::string& number, starsonic::BlfState state) override {
        std::lock_guard<std::mutex> lock(mutex_);
        blfs_.push_back({number, state});
        changed_.notify_all();
    }
    void OnCallVideo(int callId, const starsonic::CallVideo& video) override {
        std::lock_guard<std::mutex> lock(mutex_);
        videos_.push_back({callId, video});
        timeline_.emplace_back(callId, "video(" + VideoText(video) + ")");
        changed_.notify_all();
    }
    void OnCameraProblem(starsonic::CameraProblem problem) override {
        std::lock_guard<std::mutex> lock(mutex_);
        problems_.push_back(problem);
        changed_.notify_all();
    }
    void OnMicrophoneProblem() override {
        std::lock_guard<std::mutex> lock(mutex_);
        ++microphoneProblems_;
        changed_.notify_all();
    }
    // Em Rooms() e, na ordem dos eventos de ligação, em Calls() (o tipo Room, com o id da sala).
    void OnRoom(const starsonic::RoomInfo& room) override {
        std::lock_guard<std::mutex> lock(mutex_);
        rooms_.push_back(room);
        calls_.push_back({CallEvent::Room, room.id, "", "", starsonic::CallState::Incoming, 0});
        changed_.notify_all();
    }
    void OnLog(int level, const std::string& line) override {
        std::lock_guard<std::mutex> lock(mutex_);
        log_.push_back(line);
        if (log_.size() > kMaxLogLines) log_.pop_front();
        for (auto& counted : counted_) {
            if (line.find(counted.first) == std::string::npos) continue;
            ++counted.second;
            countedLevels_[counted.first].push_back(level);
        }
    }

    // Daqui em diante, conta as linhas de log com `part` (o LogTail guarda so as ultimas; isto conta todas).
    void CountLog(const std::string& part) {
        std::lock_guard<std::mutex> lock(mutex_);
        counted_.emplace(part, 0);
    }

    // Quantas linhas de log com `part` chegaram desde o CountLog(part).
    size_t LogCount(const std::string& part) const {
        std::lock_guard<std::mutex> lock(mutex_);
        const auto found = counted_.find(part);
        return found == counted_.end() ? 0 : found->second;
    }

    // O nível de cada linha de log com `part` desde o CountLog(part), em ordem.
    std::vector<int> LogLevels(const std::string& part) const {
        std::lock_guard<std::mutex> lock(mutex_);
        const auto found = countedLevels_.find(part);
        return found == countedLevels_.end() ? std::vector<int>() : found->second;
    }

    // Chamado de dentro de OnIncomingCall, depois de guardar o evento (sem a trava do listener).
    void SetIncomingHook(std::function<void(int)> hook) {
        std::lock_guard<std::mutex> lock(mutex_);
        incomingHook_ = std::move(hook);
    }

    std::vector<RegistrationEvent> Registrations() const {
        std::lock_guard<std::mutex> lock(mutex_);
        return registrations_;
    }

    std::vector<CallEvent> Calls() const {
        std::lock_guard<std::mutex> lock(mutex_);
        return calls_;
    }

    std::vector<BlfEvent> Blfs() const {
        std::lock_guard<std::mutex> lock(mutex_);
        return blfs_;
    }

    // Os estados de BLF que chegaram para o número, em ordem.
    std::vector<starsonic::BlfState> BlfStates(const std::string& number) const {
        std::lock_guard<std::mutex> lock(mutex_);
        std::vector<starsonic::BlfState> states;
        for (const BlfEvent& event : blfs_) {
            if (event.number == number) states.push_back(event.state);
        }
        return states;
    }

    // Espera até `seconds` pelo estado `state` como o último de BLF que chegou para o número.
    bool WaitForBlf(const std::string& number, starsonic::BlfState state, int seconds) {
        std::unique_lock<std::mutex> lock(mutex_);
        return changed_.wait_for(lock, std::chrono::seconds(seconds), [&] {
            for (auto it = blfs_.rbegin(); it != blfs_.rend(); ++it) {
                if (it->number == number) return it->state == state;
            }
            return false;
        });
    }

    // Os OnCallVideo que chegaram, em ordem.
    std::vector<VideoEvent> Videos() const {
        std::lock_guard<std::mutex> lock(mutex_);
        return videos_;
    }

    // O último OnCallVideo da ligação, ou o CallVideo{} se nenhum chegou.
    starsonic::CallVideo LastVideo(int callId) const {
        std::lock_guard<std::mutex> lock(mutex_);
        for (auto it = videos_.rbegin(); it != videos_.rend(); ++it) {
            if (it->callId == callId) return it->video;
        }
        return starsonic::CallVideo();
    }

    // Quantos OnCallVideo da ligação chegaram com o refused.
    int RefusedCount(int callId) const {
        std::lock_guard<std::mutex> lock(mutex_);
        return static_cast<int>(std::count_if(videos_.begin(), videos_.end(), [callId](const VideoEvent& event) {
            return event.callId == callId && event.video.refused;
        }));
    }

    // Espera até `seconds` que o último OnCallVideo da ligação satisfaça `condition` (sem nenhum, conta o
    // CallVideo{}).
    bool WaitForVideo(int callId, std::function<bool(const starsonic::CallVideo&)> condition, int seconds) {
        std::unique_lock<std::mutex> lock(mutex_);
        return changed_.wait_for(lock, std::chrono::seconds(seconds), [&] {
            for (auto it = videos_.rbegin(); it != videos_.rend(); ++it) {
                if (it->callId == callId) return condition(it->video);
            }
            return condition(starsonic::CallVideo());
        });
    }

    // Os eventos da ligação (OnIncomingCall, OnCallState, OnTransfer e OnCallVideo), na ordem em que chegaram:
    // "incoming", "state(<estado>)", "transfer(<código>)" e "video(<VideoText>)".
    std::vector<std::string> Timeline(int callId) const {
        std::lock_guard<std::mutex> lock(mutex_);
        std::vector<std::string> events;
        for (const auto& entry : timeline_) {
            if (entry.first == callId) events.push_back(entry.second);
        }
        return events;
    }

    // O Timeline numa linha só, para as mensagens dos testes.
    std::string TimelineText(int callId) const {
        std::string text;
        for (const std::string& event : Timeline(callId)) text += event + "; ";
        return text;
    }

    // Os OnRoom que chegaram, em ordem.
    std::vector<starsonic::RoomInfo> Rooms() const {
        std::lock_guard<std::mutex> lock(mutex_);
        return rooms_;
    }

    // Espera até `seconds` que o último OnRoom satisfaça `condition` (sem nenhum, conta o RoomInfo{}).
    bool WaitForRoom(std::function<bool(const starsonic::RoomInfo&)> condition, int seconds) {
        std::unique_lock<std::mutex> lock(mutex_);
        return changed_.wait_for(lock, std::chrono::seconds(seconds), [&] {
            return condition(rooms_.empty() ? starsonic::RoomInfo() : rooms_.back());
        });
    }

    // Os OnRoom numa linha só, para as mensagens dos testes.
    std::string RoomsText() const {
        std::string text;
        for (const starsonic::RoomInfo& room : Rooms()) text += RoomText(room) + " | ";
        return text;
    }

    // Os OnCameraProblem que chegaram, em ordem.
    std::vector<starsonic::CameraProblem> CameraProblems() const {
        std::lock_guard<std::mutex> lock(mutex_);
        return problems_;
    }

    // Quantos OnMicrophoneProblem chegaram.
    size_t MicrophoneProblems() const {
        std::lock_guard<std::mutex> lock(mutex_);
        return microphoneProblems_;
    }

    // Os OnCameraProblem numa linha só, para as mensagens dos testes.
    std::string CameraProblemsText() const {
        static const char* const kNames[] = {"NoCamera", "OpenFailed", "Disconnected"};
        std::string text;
        for (const starsonic::CameraProblem problem : CameraProblems()) {
            text += std::string(kNames[static_cast<int>(problem)]) + "; ";
        }
        return text;
    }

    // Os OnCallVideo numa linha só, para as mensagens dos testes.
    std::string VideosText() const {
        std::string text;
        for (const VideoEvent& event : Videos()) {
            text += "video(" + std::to_string(event.callId) + "," + VideoText(event.video) + "); ";
        }
        return text;
    }

    // Os eventos de BLF numa linha só, para as mensagens dos testes.
    std::string BlfText() const {
        std::string text;
        for (const BlfEvent& event : Blfs()) text += event.number + "=" + BlfName(event.state) + "; ";
        return text;
    }

    // Quantos eventos (registros e ligações; o log não conta) chegaram até agora.
    size_t EventCount() const {
        std::lock_guard<std::mutex> lock(mutex_);
        return registrations_.size() + calls_.size();
    }

    // Espera até `seconds` por uma lista de registros que satisfaça `condition`.
    bool WaitFor(const std::function<bool(const std::vector<RegistrationEvent>&)>& condition, int seconds) {
        std::unique_lock<std::mutex> lock(mutex_);
        return changed_.wait_for(lock, std::chrono::seconds(seconds), [&] { return condition(registrations_); });
    }

    // Espera até `seconds` por uma lista de eventos de ligação que satisfaça `condition`.
    bool WaitForCalls(const CallCondition& condition, int seconds) {
        std::unique_lock<std::mutex> lock(mutex_);
        return changed_.wait_for(lock, std::chrono::seconds(seconds), [&] { return condition(calls_); });
    }

    // Já chegou OnCallState(callId, state, ...).
    static CallCondition StateReached(int callId, starsonic::CallState state) {
        return [=](const std::vector<CallEvent>& events) {
            return std::any_of(events.begin(), events.end(), [&](const CallEvent& event) {
                return event.kind == CallEvent::State && event.callId == callId && event.state == state;
            });
        };
    }

    // Já chegaram `times` eventos do tipo `kind`.
    static CallCondition Count(CallEvent::Kind kind, size_t times) {
        return [=](const std::vector<CallEvent>& events) {
            return static_cast<size_t>(std::count_if(events.begin(), events.end(), [&](const CallEvent& event) {
                       return event.kind == kind;
                   })) >= times;
        };
    }

    // Os eventos de ligação numa linha só, para as mensagens dos testes.
    std::string CallsText() const {
        std::string text;
        for (const CallEvent& event : Calls()) {
            if (event.kind == CallEvent::Incoming) {
                text += "incoming(" + std::to_string(event.callId) + "," + event.user + "," + event.name + "); ";
            } else if (event.kind == CallEvent::Busy) {
                text += "busy(" + event.user + "," + event.name + "); ";
            } else if (event.kind == CallEvent::Transfer) {
                text += "transfer(" + std::to_string(event.callId) + "," + std::to_string(event.code) + "); ";
            } else if (event.kind == CallEvent::Room) {
                text += "room(" + std::to_string(event.callId) + "); ";
            } else {
                text += "state(" + std::to_string(event.callId) + "," + StateName(event.state) + "," +
                        std::to_string(event.code) + "); ";
            }
        }
        return text;
    }

    // Quantos registros (code, active) já chegaram.
    static std::function<bool(const std::vector<RegistrationEvent>&)> Reached(int code, bool active, size_t times) {
        return [=](const std::vector<RegistrationEvent>& events) {
            size_t seen = 0;
            for (const RegistrationEvent& event : events) {
                if (event.code == code && event.active == active) ++seen;
            }
            return seen >= times;
        };
    }

    // As últimas linhas de log do motor, para aparecer na mensagem quando um teste falha.
    std::string LogTail() const {
        std::lock_guard<std::mutex> lock(mutex_);
        std::string text;
        for (const std::string& line : log_) text += line + "\n";
        return text;
    }

private:
    static const size_t kMaxLogLines = 150;

    mutable std::mutex mutex_;
    std::condition_variable changed_;
    std::vector<RegistrationEvent> registrations_;
    std::vector<CallEvent> calls_;
    std::vector<BlfEvent> blfs_;
    std::vector<VideoEvent> videos_;
    std::vector<starsonic::CameraProblem> problems_;
    size_t microphoneProblems_ = 0;
    std::vector<starsonic::RoomInfo> rooms_;
    std::vector<std::pair<int, std::string>> timeline_;   // Timeline: o id da ligação e o evento, em ordem
    std::function<void(int)> incomingHook_;
    std::deque<std::string> log_;
    std::map<std::string, size_t> counted_;   // CountLog: o texto e quantas linhas o tiveram
    std::map<std::string, std::vector<int>> countedLevels_;   // CountLog: o texto e o nível de cada linha
};

}  // namespace phone_test
