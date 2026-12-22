#pragma once
// Os falsos dos testes do motor da localizacao do iPhone (LocationEngine, Localizacao.h): o relogio que dorme, o
// servidor do chat, o GPS e o LocationRig que os junta ao motor. Dados inventados: a chave, a empresa, a conta e as
// posicoes nao sao de ninguem.
#include <algorithm>
#include <cstdint>
#include <functional>
#include <memory>
#include <optional>
#include <string>
#include <utility>
#include <vector>

#include "CallController.h"
#include "Chat.h"
#include "Localizacao.h"
#include "nlohmann/json.hpp"

namespace location_test {

constexpr int64_t kStart = 1793790000000;   // a hora da parede no comeco de cada teste
constexpr int64_t kSecond = 1000;
constexpr int64_t kMinute = 60 * kSecond;
constexpr int64_t kHour = 60 * kMinute;

constexpr double kLat = -23.5505;
constexpr double kLon = -46.6333;

// A chave inventada (43 caracteres de [A-Za-z0-9_-]) e a empresa da ligacao.
const char* const kKey = "Chave_inventada-do-teste-0123456789-abcdefg";
const char* const kCompany = "ACME";
const char* const kPersonBody = R"({"pessoa":{"id":12,"ramal":"2001","nome":"Bruno Lima"}})";

// Um deslocamento para o norte, em graus de latitude (a Terra de raio 6.371.000 m).
inline double North(double meters) { return kLat + meters / 6371000.0 * 180.0 / 3.14159265358979323846; }

// O relogio (a hora da parede) e o agendador (o tempo que passa), como no iPhone: as tarefas seguem o tempo que passa,
// e a hora da parede pode pular (SetNow).
// - Advance(ms): anda de tarefa em tarefa, e cada uma roda na hora dela; as vencidas (as de um Sleep) rodam logo,
//   atrasadas, na ordem.
// - Sleep(ms): o iPhone suspenso: a hora e o tempo andam, e nada roda.
// - SetNow(ms): a hora da parede em qualquer instante, tambem para tras (o iPhone acertou o relogio).
// - lateCancel: o Cancel nao tira nada (como a tarefa que ja saiu do agendador do DesktopApp).
class SleepyTime : public starsonic::Clock, public starsonic::Scheduler {
public:
    bool lateCancel = false;

    int64_t NowMs() override { return wall_; }

    int Schedule(int64_t delayMs, std::function<void()> task) override {
        const int id = ++lastId_;
        tasks_.push_back(Task{id, elapsed_ + std::max<int64_t>(delayMs, 0), order_++, std::move(task)});
        return id;
    }

    void Cancel(int id) override {
        if (lateCancel) return;
        tasks_.erase(std::remove_if(tasks_.begin(), tasks_.end(), [id](const Task& t) { return t.id == id; }),
                     tasks_.end());
    }

    void Advance(int64_t ms) {
        const int64_t end = elapsed_ + ms;
        for (;;) {
            auto due = tasks_.end();
            for (auto it = tasks_.begin(); it != tasks_.end(); ++it) {
                if (it->at > end) continue;
                if (due == tasks_.end() || it->at < due->at || (it->at == due->at && it->order < due->order)) due = it;
            }
            if (due == tasks_.end()) break;
            if (due->at > elapsed_) {
                wall_ += due->at - elapsed_;
                elapsed_ = due->at;
            }
            std::function<void()> task = std::move(due->task);
            tasks_.erase(due);
            task();
        }
        wall_ += end - elapsed_;
        elapsed_ = end;
    }

    void Sleep(int64_t ms) {
        elapsed_ += ms;
        wall_ += ms;
    }

    void SetNow(int64_t ms) { wall_ = ms; }

    // As tarefas marcadas que ainda nao rodaram.
    size_t Pending() const { return tasks_.size(); }

private:
    struct Task {
        int id;
        int64_t at;
        uint64_t order;
        std::function<void()> task;
    };
    int64_t wall_ = kStart;
    int64_t elapsed_ = 0;
    int lastId_ = 0;
    uint64_t order_ = 0;
    std::vector<Task> tasks_;
};

// O estado do GET /api/v1/localizacao, com o expediente de segunda a sexta, das 08:00 as 18:00.
struct ServerState {
    bool ligada = true;
    bool dentro = true;
    bool manda = true;
    bool pausada = false;
    std::optional<int64_t> muda = kStart + 10 * kHour;

    std::string Body() const {
        nlohmann::json dias = nlohmann::json::array();
        for (int dia = 0; dia < 7; ++dia) {
            if (dia == 0 || dia == 6) {
                dias.push_back(nullptr);
            } else {
                dias.push_back({{"inicio", "08:00"}, {"fim", "18:00"}});
            }
        }
        nlohmann::json body = {{"ligada", ligada},
                               {"expediente", {{"fuso", "America/Sao_Paulo"}, {"dias", dias}}},
                               {"dentro", dentro},
                               {"manda", manda},
                               {"pausada", pausada},
                               {"mostraMapa", false},
                               {"creditoMapa", ""}};
        if (muda) {
            body["muda"] = *muda;
        } else {
            body["muda"] = nullptr;
        }
        return body.dump();
    }
};

// No expediente, mandando e sem pausa, com o muda dado.
inline std::string Inside(int64_t muda = kStart + 10 * kHour) {
    ServerState state;
    state.muda = muda;
    return state.Body();
}

// O servidor do chat: guarda os pedidos inteiros (requests) e o resumo deles (calls: "entrar:<ramal>", "localizacao",
// "posicao", "semLocalizacao") e responde depois, num Schedule com atraso 0 (o envio, com sendDelayMs), nunca dentro
// do pedido. Com segurar, guarda a resposta para o teste (Answer, na ordem dos pedidos segurados).
class FakeChatServer {
public:
    using Answer_ = std::function<void(const starsonic::ChatHttpResponse&)>;

    explicit FakeChatServer(starsonic::Scheduler& scheduler) : scheduler_(scheduler) {}

    std::vector<starsonic::ChatHttpRequest> requests;
    std::vector<std::string> calls;
    starsonic::ChatHttpResponse aoEntrar{200, kPersonBody};
    starsonic::ChatHttpResponse estado{200, Inside()};
    starsonic::ChatHttpResponse aoMandar{204, ""};
    int64_t sendDelayMs = 0;
    bool segurar = false;
    std::vector<Answer_> held;

    void Request(const starsonic::ChatHttpRequest& request, Answer_ answer) {
        requests.push_back(request);
        const std::string kind = Kind(request);
        calls.push_back(kind);
        if (segurar) {
            held.push_back(std::move(answer));
            return;
        }
        starsonic::ChatHttpResponse response = aoMandar;
        int64_t delay = sendDelayMs;
        if (kind.rfind("entrar:", 0) == 0) {
            response = aoEntrar;
            delay = 0;
        } else if (kind == "localizacao") {
            response = estado;
            delay = 0;
        }
        scheduler_.Schedule(delay, [answer, response] { answer(response); });
    }

    // Responde agora o pedido segurado de numero i (0: o primeiro segurado).
    void Answer(size_t i, int status, const std::string& body) {
        held.at(i)(starsonic::ChatHttpResponse{status, body});
    }

    // Os n primeiros pedidos, resumidos.
    std::vector<std::string> First(size_t n) const {
        const auto end = calls.begin() + static_cast<std::ptrdiff_t>(std::min(n, calls.size()));
        return std::vector<std::string>(calls.begin(), end);
    }

    static std::string Kind(const starsonic::ChatHttpRequest& request) {
        const std::string server = starsonic::kChatServer;
        if (request.method == "POST" && request.url == server + "/api/v1/pessoas/eu") {
            const nlohmann::json body = nlohmann::json::parse(request.body, nullptr, false);
            const std::string ramal = body.is_object() && body.contains("ramal") && body["ramal"].is_string()
                                          ? body["ramal"].get<std::string>()
                                          : std::string("?");
            return "entrar:" + ramal;
        }
        if (request.method == "GET" && request.url == server + "/api/v1/localizacao") return "localizacao";
        if (request.method == "PUT" && request.url == server + "/api/v1/localizacao/posicao") {
            const nlohmann::json body = nlohmann::json::parse(request.body, nullptr, false);
            return body.is_object() && body.contains("semLocalizacao") ? "semLocalizacao" : "posicao";
        }
        return "outro:" + request.method + " " + request.url;
    }

private:
    starsonic::Scheduler& scheduler_;
};

// Uma posicao como o servidor a recebeu.
struct SentFix {
    double lat = 0;
    double lon = 0;
    double precision = 0;
    int64_t ageMs = 0;
};

// O motor com os falsos: a ligacao (Link()), a conta 2001 ("Bruno Lima"), o acesso completo e o GPS (next: a proxima
// posicao, nullopt: nenhuma). gps, watch, removed, changed e logs guardam o que o motor chamou.
struct LocationRig {
    using Next = std::function<std::optional<starsonic::LocationFix>()>;

    SleepyTime time;
    FakeChatServer server{time};
    std::optional<starsonic::ChatLink> link;
    std::optional<starsonic::LocationAccount> account = starsonic::LocationAccount{"2001", "Bruno Lima"};
    std::vector<bool> gps;
    std::vector<bool> watch;
    int removed = 0;
    int changed = 0;
    std::vector<std::string> logs;
    std::vector<starsonic::LocationFix> delivered;
    Next next;
    starsonic::LocationEngine engine{Deps()};

    LocationRig() = default;
    LocationRig(const LocationRig&) = delete;
    LocationRig& operator=(const LocationRig&) = delete;

    void Link() { link = starsonic::ChatLink{kKey, kCompany}; }

    // O Start; com o GPS ligado, a primeira posicao chega um segundo depois.
    void Start() {
        engine.Start();
        time.Advance(0);
        if (GpsOn()) {
            time.Advance(kSecond);
            Deliver();
        }
    }

    bool GpsOn() const { return !gps.empty() && gps.back(); }

    // Entrega a posicao do next, se o GPS esta ligado e ele da uma.
    void Deliver() {
        if (GpsOn() && next) {
            if (std::optional<starsonic::LocationFix> fix = next()) {
                delivered.push_back(*fix);
                engine.OnFix(*fix);
            }
        }
        time.Advance(0);
    }

    // n vezes: anda 59 s, entrega a posicao do next e anda 1 s (a volta).
    void Minutes(int n) {
        for (int i = 0; i < n; ++i) {
            time.Advance(59 * kSecond);
            Deliver();
            time.Advance(kSecond);
        }
    }

    // Sem resposta a nada (status 0).
    void Offline() {
        server.aoEntrar = starsonic::ChatHttpResponse{0, ""};
        server.estado = starsonic::ChatHttpResponse{0, ""};
        server.aoMandar = starsonic::ChatHttpResponse{0, ""};
    }

    // Cada posicao 100 m ao norte da anterior, com idade 0.
    static Next Walking() {
        auto steps = std::make_shared<int>(0);
        return [steps]() -> std::optional<starsonic::LocationFix> {
            ++*steps;
            return starsonic::LocationFix{North(100.0 * *steps), kLon, 8.0, 0};
        };
    }

    // Sempre o mesmo ponto, com idade 0.
    static Next Still() {
        return []() -> std::optional<starsonic::LocationFix> { return starsonic::LocationFix{kLat, kLon, 8.0, 0}; };
    }

    // As posicoes que foram ao servidor (as tentativas, tambem as que falharam), na ordem.
    std::vector<SentFix> Positions() const {
        std::vector<SentFix> out;
        for (size_t i = 0; i < server.requests.size(); ++i) {
            if (server.calls[i] != "posicao") continue;
            const nlohmann::json body = nlohmann::json::parse(server.requests[i].body);
            out.push_back(SentFix{body["lat"].get<double>(), body["lon"].get<double>(), body["precisao"].get<double>(),
                                  body["idadeMs"].get<int64_t>()});
        }
        return out;
    }

    size_t Count(const std::string& call) const {
        return static_cast<size_t>(std::count(server.calls.begin(), server.calls.end(), call));
    }

    bool HasLog(const std::string& line) const { return std::find(logs.begin(), logs.end(), line) != logs.end(); }

private:
    starsonic::LocationDeps Deps() {
        return starsonic::LocationDeps{
            time,
            time,
            [this] { return link; },
            [this] { return account; },
            [this](const starsonic::ChatHttpRequest& request,
                   std::function<void(const starsonic::ChatHttpResponse&)> answer) {
                server.Request(request, std::move(answer));
            },
            [this](bool on) { gps.push_back(on); },
            [this](bool on) { watch.push_back(on); },
            [this] { ++removed; },
            [this] { ++changed; },
            [this](const std::string& line) { logs.push_back(line); },
        };
    }
};

}  // namespace location_test
