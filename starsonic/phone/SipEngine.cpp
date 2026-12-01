#include "SipEngine.h"

#include <pjsua2.hpp>
#ifndef _WIN32
#include <sys/socket.h>   // SO_REUSEPORT (no Windows o pjlib ja traz o winsock2.h)
#endif

#include <algorithm>
#include <atomic>
#include <cctype>
#include <cstdint>
#include <exception>
#include <functional>
#include <map>
#include <mutex>
#include <string>

#include "AccountConfig.h"
#include "AccountPolicy.h"
#include "AudioDeviceName.h"
#include "EngineAccount.h"
#include "EngineCall.h"
#include "EngineEndpoint.h"
#include "EngineEvents.h"
#include "EngineLog.h"
#include "PushDataCheck.h"
#include "RoomVideo.h"
#include "Text.h"
#include "Video.h"
#include "VideoRenderer.h"

namespace starsonic {
namespace {

const char kThreadName[] = "starsonic-caller";
// Quanto o motor espera o servidor confirmar a saída de uma conta antes de seguir sem a resposta.
const int kUnregisterWaitMs = 3000;
// Quanto o motor espera uma ligação desligada acabar antes de seguir (conta saindo ou motor acabando).
const int kCallEndWaitMs = 2000;
// O id que a lista de AudioDevices dá ao dispositivo nulo (só com nullAudio), que o PJSIP não lista. Não é o do PJSIP
// (PJSUA_SND_NULL_DEV é -99): nesta lista ele só existe com nullAudio, em que nenhum id vai ao PJSIP.
const int kNullAudioDevice = -2;
// O padrão do sistema, como o app o pede (-1), nos dois papéis. No PJSIP o padrão de cada papel tem o seu número: o do
// microfone é o -1 (PJMEDIA_AUD_DEFAULT_CAPTURE_DEV) e o do alto-falante, o -2 (PJMEDIA_AUD_DEFAULT_PLAYBACK_DEV).
const int kDefaultAudioDevice = -1;
// Quanto o motor espera, com o microfone da ligação trocado, para ver se o som já fechou e a escolha da pessoa pode
// voltar.
const unsigned kAudioChoicePollMs = 500;

// O PJSIP deu um erro de abrir o microfone: a faixa de entrada do WMME (o Windows; o que vem depois da base é o
// MMSYSERR_*, como o 450011 do MMSYSERR_INVALPARAM) ou o erro genérico de abrir a captura. Os erros que não dizem de
// que lado vêm (PJMEDIA_EAUD_*) não entram: a saída também os dá.
bool IsCaptureOpenError(pj_status_t status) {
    return (status >= PJMEDIA_AUDIODEV_WMME_IN_ERROR_START && status <= PJMEDIA_AUDIODEV_WMME_IN_ERROR_END) ||
           status == PJMEDIA_ENOSNDREC || status == PJMEDIA_ESNDINDEVID;
}
// Quanto o motor espera o pjsua refazer os transportes depois de uma troca de rede (leva alguns ms).
const int kIpChangeWaitMs = 2000;

// O pjsua tem estado global: um motor por processo.
std::mutex g_aliveMutex;
bool g_alive = false;

bool SameCodecId(const std::string& a, const std::string& b) {
    return a.size() == b.size() &&
           std::equal(a.begin(), a.end(), b.begin(), [](char x, char y) {
               return std::tolower(static_cast<unsigned char>(x)) == std::tolower(static_cast<unsigned char>(y));
           });
}

}  // namespace

// Travas: apiMutex_ põe um método público por vez e nunca é presa nos callbacks do PJSIP; a tabela de
// ligações, as contas e a fila de eventos têm travas próprias, curtas, que nunca ficam presas enquanto o
// listener é avisado (os eventos saem pela fila).
class SipEngine::Impl : private TimerTarget {
public:
    Impl(const EngineConfig& config, EngineListener* listener)
        : config_(config), listener_(listener), events_(listener), calls_(&events_, config.profile.global.dtmf) {}

    ~Impl() {
#if PJMEDIA_HAS_VIDEO
        SetRendererSink(nullptr);   // nenhum quadro ao sink do app daqui em diante
        SetRendererTap(nullptr);    // nem à loja da sala
#endif
        // Daqui em diante nenhuma ligação nova e nenhum evento (o destrutor não avisa o listener).
        calls_.Close();
        events_.Stop();
        if (!endpoint_) return;
        endpoint_->RemoveTimerTarget(kAudioChoiceTimer);   // espera a volta da escolha que esteja saindo
        if (RegisterThread()) {
            std::lock_guard<std::mutex> lock(apiMutex_);
            if (account_) {
                RetireAccount();
            } else if (!calls_.End(kCallEndWaitMs)) {
                Log(2, "a ligacao nao terminou a tempo; o PJSIP a encerra ao sair");
            }
            calls_.Stop();
        }
        // Um objeto de ligação que ainda exista se apaga no fim dela, que o libDestroy provoca; depois
        // do libDestroy nenhum pode ser apagado (o destrutor do pj::Call mexe no pjsua).
        Shutdown();
    }

    bool Start(std::string* error) {
        try {
            EarlyLogScope earlyLog(listener_, config_.logLevel);
            endpoint_.reset(new EngineEndpoint);
            endpoint_->AddTimerTarget(kAudioChoiceTimer, this);
            endpoint_->libCreate();

            pj::EpConfig ep;
            ep.uaConfig.userAgent = config_.userAgent;
            ep.uaConfig.threadCnt = 1;
            // STUN do perfil (spec 6.3), global como no MicroSIP; vazio = sem STUN. As contas seguem o
            // global (sipStunUse e mediaStunUse ficam no padrão).
            ep.uaConfig.stunServer = StunServers(config_.profile.global.stun);
            ep.medConfig.ecTailLen = 0;   // o eco fica com o do aparelho
            ep.logConfig.level = static_cast<unsigned>(config_.logLevel);
            // O pjsua só entrega ao writer as linhas até o consoleLevel; com um writer o PJSIP não
            // escreve no terminal.
            ep.logConfig.consoleLevel = static_cast<unsigned>(config_.logLevel);
            ep.logConfig.writer = new LogForwarder(listener_);
            endpoint_->libInit(ep);
#if PJMEDIA_HAS_VIDEO
            // Os dispositivos da sala e o desenhista nosso, com o vídeo da PJSIP já de pé (o libInit), antes de
            // qualquer conta (o ResolveVideoDevices, no fim, acha os ids). A sala vem antes do desenhista: ele segue
            // logo antes das câmeras que entram depois na lista, como antes da sala, e continua o padrão de saída da
            // PJSIP.
            std::string roomError;
            if (!RegisterRoomDevices(&roomError)) Log(1, "dispositivos da sala recusados: " + roomError);
            std::string rendererError;
            if (RegisterVideoRenderer(&rendererError) == PJMEDIA_VID_INVALID_DEV) {
                Log(1, "desenhista de video recusado: " + rendererError);
            }
#endif

            pj::TransportConfig transport;   // porta 0: o sistema escolhe
            udpId_ = endpoint_->transportCreate(PJSIP_TRANSPORT_UDP, transport);
            // Na troca de rede o pjsua fecha o listener TCP e abre outro na mesma porta, no mesmo instante.
            // O socket fechado só é solto quando a thread do PJLIB volta do select(); sem SO_REUSEPORT a
            // porta ainda está ocupada, a segunda tentativa do pjsua nada recria e a fábrica TCP sai do
            // gerenciador ("Specified factory for creating transport is not found") até o motor acabar.
#ifdef SO_REUSEPORT
            transport.sockOptParams.sockOpts.push_back(pj::SockOpt(SOL_SOCKET, SO_REUSEPORT, 1));
            // O SockOpt aponta optVal para o próprio optValInt: a cópia do push_back ainda apontava para o
            // temporário, que já saiu da pilha quando o transportCreate o lê.
            transport.sockOptParams.sockOpts.back().setOptValInt(1);
#endif
            tcpId_ = endpoint_->transportCreate(PJSIP_TRANSPORT_TCP, transport);
            endpoint_->libStart();
            if (config_.nullAudio) endpoint_->audDevManager().setNullDev();
            // O pjsua2 cria o objeto do microfone e do alto-falante no primeiro uso, sem trava: aqui,
            // antes de qualquer ligação, ele nasce numa thread só.
            endpoint_->audDevManager().getCaptureDevMedia();
            ConfigureCodecs();
#if PJMEDIA_HAS_VIDEO
            // As escolhas do vídeo de fábrica, antes de qualquer ligação, e o temporizador das ligações (o envio da
            // câmera fora dos callbacks).
            VideoSettings settings;
            settings.h264Available = config_.h264Available;
            calls_.SetVideoSettings(settings, [this, &settings] { ApplyVideoSettings(settings); });
            calls_.Start(endpoint_.get());
            calls_.SetVideoDevices(ResolveVideoDevices());
#endif
            return true;
        } catch (const pj::Error& failure) {
            if (error) *error = "nao foi possivel iniciar o PJSIP: " + failure.info();
        }
        Shutdown();
        return false;
    }

    int SetAccount(const AccountInput& input) {
        std::lock_guard<std::mutex> lock(apiMutex_);
        if (!RegisterThread()) return 0;
        if (input.address.empty() || input.ramal.empty()) {
            Log(2, "conta recusada: endereco ou ramal vazio");
            return 0;
        }
        RetireAccount();
        AccountProfile profile = config_.profile.account;
        if (input.serverPorts) profile.serverPorts = *input.serverPorts;
        const AccountFields fields =
            BuildAccount(profile, input.address, input.ramal, input.senha, input.transport, L"");
        const PjAccountSettings settings = ToPjAccount(fields);
        pj::AccountConfig config = MakeAccountConfig(settings, settings.transport == "tcp" ? tcpId_ : udpId_);
#if PJMEDIA_HAS_VIDEO
        // O vídeo da conta: aceitar o vídeo mostra a imagem que chega (no desenhista nosso), mas a câmera só manda
        // depois de um pedido (START_TRANSMIT); a taxa é a da qualidade das escolhas.
        config.videoConfig.autoShowIncoming = true;
        config.videoConfig.autoTransmitOutgoing = false;
        config.videoConfig.defaultCaptureDevice = AccountCamera();
        config.videoConfig.defaultRenderDevice = AccountRenderer();
        config.videoConfig.rateControlBandwidth = videoBandwidth_;
#endif
        // O id vem antes do create(): uma resposta que chegue durante ele já sai com o id da conta.
        const int accountId = ++lastAccountId_;
        std::unique_ptr<EngineAccount> account(new EngineAccount(&events_, &calls_, endpoint_.get(), accountId));
        try {
            // Sem rede a conta nasce parada: registra quando SetNetworkAvailable(true) chegar. Cada vez que
            // ela volta a ficar registrada, o BLF que tinha acabado é assinado de novo (na thread dos
            // eventos, fora do callback do PJSIP), só com números de BLF: sem eles (o Android), a fila dos
            // eventos nunca espera a apiMutex_. Quando ela perde o registro, as assinaturas de até ali ficam
            // marcadas para a volta (a central pode tê-las perdido). Os dois só leem e escrevem atômicos: o
            // callback está com a trava do pjsua.
            account->Start(
                config, !networkAvailable_,
                [this, accountId] {
                    if (hasBlf_) events_.Post([this, accountId](EngineListener&) { RetryBlf(accountId); });
                },
                [this] { blfLossMark_.store(blfSerial_.load()); });
        } catch (const pj::Error& failure) {
            Log(1, "o PJSIP recusou a conta " + settings.idUri + ": " + failure.info());
            return 0;
        }
        account_ = std::move(account);
        callHost_ = WideToUtf8(fields.domain);   // o domínio já leva a porta fora da 5060 (BuildAccount)
        return accountId;
    }

    void RemoveAccount() {
        std::lock_guard<std::mutex> lock(apiMutex_);
        if (!RegisterThread() || !account_) return;
        const int accountId = account_->Id();
        RetireAccount();
        // A saída da conta, com ou sem a confirmação do servidor (o log diz qual).
        events_.Post([accountId](EngineListener& listener) { listener.OnRegistration(200, false, accountId); });
    }

    void Reregister() {
        std::lock_guard<std::mutex> lock(apiMutex_);
        if (!RegisterThread() || !account_) return;
        if (!networkAvailable_) {
            Log(3, "renovar o registro: sem rede, nada a fazer");
            return;
        }
        RefreshRegistration();
    }

    void HandleIpChange() {
        std::lock_guard<std::mutex> lock(apiMutex_);
        if (!RegisterThread()) return;
        bool started = true;
        endpoint_->ExpectIpChange();
        try {
            endpoint_->handleIpChange(pj::IpChangeParam());
        } catch (const pj::Error& failure) {
            Log(1, "troca de rede: " + failure.info());
            started = false;
        }
        if (started && !endpoint_->WaitIpChange(kIpChangeWaitMs)) Log(2, "a troca de rede nao terminou a tempo");
        // Com o Contact sem reescrita o pjsua não refaz o registro por conta própria (UDP) ou só o faz
        // depois de 0 a 10 s (TCP). O MicroSIP também registra de novo à mão (mainDlg.cpp).
        if (account_ && networkAvailable_) RefreshRegistration();
    }

    void SetNetworkAvailable(bool available) {
        std::lock_guard<std::mutex> lock(apiMutex_);
        if (!RegisterThread()) return;
        if (!available) {
            if (!networkAvailable_) return;
            networkAvailable_ = false;
            Log(3, "sem rede: o registro para de tentar (o do servidor fica ate vencer) e o BLF para");
            if (!account_) return;
            DropBlf();
            for (auto& entry : blf_) entry.second.track->SetUnknown(false);
            account_->Pause();
            return;
        }
        const bool wasDown = !networkAvailable_;
        networkAvailable_ = true;
        if (!account_) return;
        Log(3, wasDown ? "a rede voltou: registrando de novo" : "rede disponivel: renovando o registro");
        if (wasDown) {
            account_->Resume();
        } else {
            account_->Register();
        }
        for (const std::string& number : blfNumbers_) {
            if (!blf_[number].buddy) SubscribeBlf(number);
        }
    }

    // O PJSIP (Windows e Android) não usa dados de push: só confere os dados (PushDataProblem) e diz no log que
    // não os usa.
    bool SetPushData(const std::optional<PushData>& data) {
        std::lock_guard<std::mutex> lock(apiMutex_);
        if (!RegisterThread()) return false;
        const std::string problem = data ? PushDataProblem(*data) : std::string();
        if (!problem.empty()) {
            Log(2, "push: dados recusados: " + problem);
            return false;
        }
        Log(3, "push: o motor do PJSIP nao usa os dados de push");
        return true;
    }

    void WatchBlf(const std::vector<std::string>& numbers) {
        std::lock_guard<std::mutex> lock(apiMutex_);
        if (!RegisterThread()) return;
        if (!account_) {
            if (!numbers.empty()) Log(2, "BLF sem conta: nada a assinar");
            return;
        }
        // A lista nova, sem vazios nem repetidos, na ordem em que veio.
        std::vector<std::string> wanted;
        for (const std::string& number : numbers) {
            if (number.empty() || std::find(wanted.begin(), wanted.end(), number) != wanted.end()) continue;
            if (number.size() > kMaxBlfNumber) {
                Log(2, "BLF: numero longo demais, ignorado");
                continue;
            }
            wanted.push_back(number);
        }
        // Quem saiu da lista: o ~Buddy manda o SUBSCRIBE com Expires: 0 (o buddy sai antes do track).
        for (auto it = blf_.begin(); it != blf_.end();) {
            if (std::find(wanted.begin(), wanted.end(), it->first) == wanted.end()) {
                it = blf_.erase(it);
            } else {
                ++it;
            }
        }
        blfNumbers_ = wanted;
        hasBlf_ = !blfNumbers_.empty();
        for (const std::string& number : wanted) {
            BlfEntry& entry = Entry(number);
            if (!networkAvailable_) {
                entry.track->SetUnknown(false);   // só avisa os que entraram (os outros já estão assim)
            } else if (!entry.buddy) {
                SubscribeBlf(number);
            }
        }
    }

    std::vector<std::string> ActiveCodecs() {
        std::lock_guard<std::mutex> lock(apiMutex_);
        std::vector<std::string> ids;
        if (!RegisterThread()) return ids;
        try {
            pj::CodecInfoVector2 codecs = endpoint_->codecEnum2();
            std::stable_sort(codecs.begin(), codecs.end(),
                             [](const pj::CodecInfo& a, const pj::CodecInfo& b) { return a.priority > b.priority; });
            for (const pj::CodecInfo& codec : codecs) {
                if (codec.priority > 0) ids.push_back(codec.codecId);
            }
        } catch (const pj::Error& failure) {
            Log(1, "codecs: " + failure.info());
        }
        return ids;
    }

    // O videoCodecEnum2 é o pjsua_vid_enum_codecs. Sem o vídeo no PJSIP, a lista vazia.
    std::vector<std::string> VideoCodecs() {
        std::vector<std::string> ids;
#if PJMEDIA_HAS_VIDEO
        std::lock_guard<std::mutex> lock(apiMutex_);
        if (!RegisterThread()) return ids;
        try {
            pj::CodecInfoVector2 codecs = endpoint_->videoCodecEnum2();
            std::stable_sort(codecs.begin(), codecs.end(),
                             [](const pj::CodecInfo& a, const pj::CodecInfo& b) { return a.priority > b.priority; });
            for (const pj::CodecInfo& codec : codecs) {
                if (codec.priority > 0) ids.push_back(codec.codecId);
            }
        } catch (const pj::Error& failure) {
            Log(1, "codecs de video: " + failure.info());
        }
#endif
        return ids;
    }

    void SetVideoSettings(const VideoSettings& settings) {
#if PJMEDIA_HAS_VIDEO
        std::lock_guard<std::mutex> lock(apiMutex_);
        if (!RegisterThread()) return;
        // A taxa da conta é a da escolhida, o teto (a qualidade da sala nunca passa dela).
        const unsigned bandwidth = static_cast<unsigned>(ValuesOf(settings.quality).kbps) * 1000u;
        if (bandwidth != videoBandwidth_) {
            videoBandwidth_ = bandwidth;
            if (account_) account_->SetVideoBandwidth(videoBandwidth_);
        }
        // As prioridades e o fmtp daqui, e a qualidade da tabela.
        calls_.SetVideoSettings(settings, [this, &settings] { ApplyVideoSettings(settings); });
#else
        (void)settings;
#endif
    }

    int MakeCall(const std::string& number, bool video) {
        std::lock_guard<std::mutex> lock(apiMutex_);
        if (!RegisterThread()) return -1;
#if !PJMEDIA_HAS_VIDEO
        if (video) {
            Log(2, "ligacao com video recusada: sem video neste motor");
            return -1;
        }
#endif
        if (!account_ || number.empty()) {
            Log(2, account_ ? "ligacao recusada: numero vazio" : "ligacao recusada: nao ha conta");
            return -1;
        }
        // O som abre depois das recusas da tabela, como o makeCall o abriria, para o microfone que não abre dar o aviso
        // (ou outro microfone); sem a opção tryOtherMicrophones, nada disso: o caminho de antes.
        return calls_.Make(*account_, CallUri(number), video, SoundCheck());
    }

    bool Answer(int callId, bool video) {
        std::lock_guard<std::mutex> lock(apiMutex_);
#if !PJMEDIA_HAS_VIDEO
        if (video) return false;
#endif
        // O som abre depois que a tabela confirma a ligação: uma que acabou não deixa o microfone aberto.
        return RegisterThread() && calls_.Answer(callId, video, SoundCheck());
    }

    // A sala só existe com o vídeo: sem ele (o Android), nenhum convidado é chamado.
    int RoomAdd(const std::string& number) {
        std::lock_guard<std::mutex> lock(apiMutex_);
        if (!RegisterThread()) return -1;
#if PJMEDIA_HAS_VIDEO
        if (!account_ || number.empty()) {
            Log(2, account_ ? "convidado da sala recusado: numero vazio" : "convidado da sala recusado: nao ha conta");
            return -1;
        }
        return calls_.RoomAdd(*account_, CallUri(number));
#else
        (void)number;
        Log(2, "convidado da sala recusado: sem video neste motor");
        return -1;
#endif
    }

    // Sem a apiMutex_ e sem o PJSIP, como o CallCount: só a tabela.
    RoomInfo Room() { return calls_.Room(); }

    bool SetCamera(int callId, bool on) {
#if PJMEDIA_HAS_VIDEO
        std::lock_guard<std::mutex> lock(apiMutex_);
        return RegisterThread() && calls_.SetCamera(callId, on);
#else
        (void)callId;
        (void)on;
        return false;
#endif
    }

    void SetCameraPaused(bool paused) {
#if PJMEDIA_HAS_VIDEO
        std::lock_guard<std::mutex> lock(apiMutex_);
        if (RegisterThread()) calls_.SetCameraPaused(paused);
#else
        (void)paused;
#endif
    }

    // Sem a apiMutex_ e sem o PJSIP, como o CallCount: só a tabela.
    CallVideo Video(int callId) { return calls_.Video(callId); }

    // Sem a apiMutex_: só a trava do desenhista.
    void SetFrameSink(FrameSink* sink) {
#if PJMEDIA_HAS_VIDEO
        SetRendererSink(sink);
#else
        (void)sink;
#endif
    }

    std::vector<VideoDevice> VideoDevices() {
        std::vector<VideoDevice> devices;
#if PJMEDIA_HAS_VIDEO
        std::lock_guard<std::mutex> lock(apiMutex_);
        if (!RegisterThread()) return devices;
        // A DirectShow dá o nome na página ANSI, como os dispositivos de som (AudioDeviceName.h).
        for (const auto& camera : EngineCameras()) devices.push_back(VideoDevice{DeviceNameToUtf8(camera.second)});
#endif
        return devices;
    }

    bool SetCaptureDevice(const std::string& name) {
#if PJMEDIA_HAS_VIDEO
        std::lock_guard<std::mutex> lock(apiMutex_);
        if (!RegisterThread()) return false;
        wantedCamera_ = name;
        calls_.SetVideoDevices(ResolveVideoDevices());
        return true;
#else
        (void)name;
        return false;
#endif
    }

    void RefreshVideoDevices() {
#if PJMEDIA_HAS_VIDEO
        std::lock_guard<std::mutex> lock(apiMutex_);
        if (!RegisterThread()) return;
        calls_.RefreshCameras([this] {
            const pj_status_t status = pjmedia_vid_dev_refresh();
            if (status != PJ_SUCCESS) Log(1, "reler as cameras: " + endpoint_->utilStrError(status));
            return ResolveVideoDevices();
        });
#endif
    }

    bool StartCameraTest() {
#if PJMEDIA_HAS_VIDEO
        std::lock_guard<std::mutex> lock(apiMutex_);
        return RegisterThread() && calls_.StartCameraTest();
#else
        return false;
#endif
    }

    void StopCameraTest() {
#if PJMEDIA_HAS_VIDEO
        std::lock_guard<std::mutex> lock(apiMutex_);
        if (RegisterThread()) calls_.StopCameraTest();
#endif
    }

    bool Reject(int callId) {
        std::lock_guard<std::mutex> lock(apiMutex_);
        return RegisterThread() && calls_.Reject(callId);
    }

    bool Hangup(int callId) {
        std::lock_guard<std::mutex> lock(apiMutex_);
        return RegisterThread() && calls_.Hangup(callId);
    }

    bool Activate(int callId) {
        std::lock_guard<std::mutex> lock(apiMutex_);
        return RegisterThread() && calls_.Activate(callId);
    }

    bool SetHold(int callId, bool hold) {
        std::lock_guard<std::mutex> lock(apiMutex_);
        return RegisterThread() && calls_.SetHold(callId, hold);
    }

    void SetMute(bool muted) {
        std::lock_guard<std::mutex> lock(apiMutex_);
        if (!RegisterThread()) return;
        try {
            // O que a ponte de áudio recebe do microfone: zero é mudo.
            endpoint_->audDevManager().getCaptureDevMedia().adjustTxLevel(muted ? 0.0f : 1.0f);
        } catch (const pj::Error& failure) {
            Log(1, "mudo: " + failure.info());
        }
    }

    std::vector<AudioDevice> AudioDevices() {
        std::lock_guard<std::mutex> lock(apiMutex_);
        if (!RegisterThread()) return std::vector<AudioDevice>();
        return ListAudioDevices();
    }

    bool SetAudioDevices(int captureId, int playbackId) {
        std::lock_guard<std::mutex> lock(apiMutex_);
        if (!RegisterThread()) return false;
        try {
            const std::vector<AudioDevice> devices = ListAudioDevices();
            const bool captureOk = IsAudioDevice(devices, captureId, true);
            const bool playbackOk = IsAudioDevice(devices, playbackId, false);
            if (!captureOk) Log(2, "microfone " + std::to_string(captureId) + " desconhecido; usando o padrao");
            if (!playbackOk) Log(2, "alto-falante " + std::to_string(playbackId) + " desconhecido; usando o padrao");
            // Com nullAudio o motor fica no dispositivo nulo: trocar o dispositivo o tiraria dele.
            if (!config_.nullAudio) {
                // O padrão de cada papel tem o seu número no PJSIP: o -1 do app é o -2 no alto-falante.
                const int oldCapture = chosenCapture_;
                const int oldPlayback = chosenPlayback_;
                chosenCapture_ = captureOk ? captureId : PJMEDIA_AUD_DEFAULT_CAPTURE_DEV;
                chosenPlayback_ = playbackOk && playbackId != kDefaultAudioDevice ? playbackId
                                                                                  : PJMEDIA_AUD_DEFAULT_PLAYBACK_DEV;
                pj::AudDevManager& manager = endpoint_->audDevManager();
                if (fallbackActive_ && manager.sndIsActive()) {
                    // Uma ligação segue no microfone que tomou, com o som aberto: reaplicar o escolhido o reabriria
                    // no microfone que não abre, e a ligação ficaria muda. O app reaplica a mesma escolha a cada
                    // gravação das configurações e a cada aviso de dispositivo do Windows. Escolha igual: a ligação
                    // fica como está (só um alto-falante novo vale já) e a escolha volta quando o som fecha.
                    if (chosenCapture_ != oldCapture) {
                        // Outro microfone: tenta, e depois os outros (nunca deixa a ligação sem dispositivo).
                        OpenWithFallback(chosenCapture_, chosenPlayback_);
                    } else if (chosenPlayback_ != oldPlayback) {
                        SetSoundIds(manager.getCaptureDev(), chosenPlayback_);
                    }
                } else {
                    fallbackActive_ = false;
                    SetSoundIds(chosenCapture_, chosenPlayback_);
                }
            }
            return captureOk && playbackOk;
        } catch (const pj::Error& failure) {
            Log(1, "escolha dos dispositivos de som: " + failure.info());
            return false;
        }
    }

    void RefreshAudioDevices() {
        std::lock_guard<std::mutex> lock(apiMutex_);
        if (!RegisterThread()) return;
        try {
            pj::AudDevManager& manager = endpoint_->audDevManager();
            if (config_.nullAudio) {
                // O motor fica no dispositivo nulo: so a lista muda.
                manager.refreshDevs();
                Log(3, "dispositivos de som relidos (dispositivo nulo)");
                return;
            }
            // Os nomes da escolha da pessoa, na lista velha (o id e a posicao nela); o padrao nao tem nome. Com o
            // microfone da ligacao trocado (e o som aberto), o que esta em uso e outro: o nome dele tambem fica.
            const std::vector<AudioDevice> old = ListAudioDevices();
            const std::string captureName = NameOf(old, chosenCapture_);
            const std::string playbackName = NameOf(old, chosenPlayback_);
            // Com o som aberto, o PJSIP nao pode reler debaixo dele (pjmedia_aud_dev_refresh): o nulo entra antes.
            const bool active = manager.sndIsActive();
            const bool onCallMicrophone = fallbackActive_ && active;
            const std::string callMicrophoneName = onCallMicrophone ? NameOf(old, manager.getCaptureDev()) : "";
            if (active) manager.setNullDev();
            manager.refreshDevs();
            const std::vector<AudioDevice> fresh = ListAudioDevices();
            chosenCapture_ = IdOf(fresh, captureName, true);
            chosenPlayback_ = IdOf(fresh, playbackName, false);
            const int captureId = onCallMicrophone ? IdOf(fresh, callMicrophoneName, true) : chosenCapture_;
            fallbackActive_ = onCallMicrophone && captureId != chosenCapture_;
            SetSoundIds(captureId, chosenPlayback_);
            Log(3, "dispositivos de som relidos: " + std::to_string(fresh.size()) + (active ? " (com o som aberto)" : ""));
        } catch (const pj::Error& failure) {
            Log(1, "reler os dispositivos de som: " + failure.info());
        }
    }

    bool SendDtmf(int callId, const std::string& digits) {
        std::lock_guard<std::mutex> lock(apiMutex_);
        return RegisterThread() && calls_.SendDtmf(callId, digits);
    }

    bool Transfer(int callId, const std::string& number) {
        std::lock_guard<std::mutex> lock(apiMutex_);
        if (!RegisterThread() || !account_ || number.empty()) return false;
        return calls_.Transfer(callId, CallUri(number));
    }

    bool TransferAttended(int callId, int targetCallId) {
        std::lock_guard<std::mutex> lock(apiMutex_);
        return RegisterThread() && calls_.TransferAttended(callId, targetCallId);
    }

    bool Join(int callId, int otherId) {
        std::lock_guard<std::mutex> lock(apiMutex_);
        return RegisterThread() && calls_.Join(callId, otherId);
    }

    bool Split(int callId, int otherId) {
        std::lock_guard<std::mutex> lock(apiMutex_);
        return RegisterThread() && calls_.Split(callId, otherId);
    }

    int CallCount() { return calls_.CallCount(); }

    std::vector<int> AudioLinks(int callId) {
        std::lock_guard<std::mutex> lock(apiMutex_);
        if (!RegisterThread()) return std::vector<int>();
        return calls_.AudioLinks(callId);
    }

private:
    // Os dispositivos do PJSIP (o id é a posição na lista) e, com nullAudio, mais o dispositivo nulo, que o
    // PJSIP não lista (sem som no sistema, como nos testes, a lista dele é vazia). Vazio se o PJSIP falha.
    std::vector<AudioDevice> ListAudioDevices() {
        std::vector<AudioDevice> devices;
        try {
            const pj::AudioDevInfoVector2& infos = endpoint_->audDevManager().enumDev2();
            for (size_t i = 0; i < infos.size(); ++i) {
                AudioDevice device;
                device.id = static_cast<int>(i);
                device.name = DeviceNameToUtf8(infos[i].name);
                device.capture = infos[i].inputCount > 0;
                device.playback = infos[i].outputCount > 0;
                devices.push_back(device);
            }
        } catch (const pj::Error& failure) {
            Log(1, "dispositivos de som: " + failure.info());
        }
        if (config_.nullAudio) {
            AudioDevice device;
            device.id = kNullAudioDevice;
            device.name = "Null Audio";
            device.capture = true;
            device.playback = true;
            devices.push_back(device);
        }
        return devices;
    }

    // O nome do dispositivo id na lista ("" para o padrão, o nulo ou um id que não está nela).
    static std::string NameOf(const std::vector<AudioDevice>& devices, int id) {
        if (id < 0) return std::string();
        for (const AudioDevice& device : devices) {
            if (device.id == id) return device.name;
        }
        return std::string();
    }

    // O id do dispositivo com esse nome que serve ao papel; o padrão do papel (o -1 do microfone, o -2 do alto-falante)
    // sem nome ou sem ele na lista.
    static int IdOf(const std::vector<AudioDevice>& devices, const std::string& name, bool capture) {
        const int fallback = capture ? PJMEDIA_AUD_DEFAULT_CAPTURE_DEV : PJMEDIA_AUD_DEFAULT_PLAYBACK_DEV;
        if (name.empty()) return fallback;
        for (const AudioDevice& device : devices) {
            if (device.name == name && device.id >= 0 && (capture ? device.capture : device.playback)) return device.id;
        }
        return fallback;
    }

    // -1 é o padrão do sistema (e o -2, o do alto-falante, que o PJSIP devolve); outro id precisa estar na lista e
    // servir ao papel (microfone ou alto-falante).
    static bool IsAudioDevice(const std::vector<AudioDevice>& devices, int id, bool capture) {
        if (id == kDefaultAudioDevice) return true;
        if (!capture && id == PJMEDIA_AUD_DEFAULT_PLAYBACK_DEV) return true;
        for (const AudioDevice& device : devices) {
            if (device.id == id) return capture ? device.capture : device.playback;
        }
        return false;
    }

    // Com a apiMutex_: os ids que o PJSIP guarda para o próximo som, sem abrir nada (com o som aberto, ele reabre).
    void SetSoundIds(int captureId, int playbackId) {
        pj::AudDevManager& manager = endpoint_->audDevManager();
        manager.setCaptureDev(captureId);
        manager.setPlaybackDev(playbackId);
    }

    // Abre o som já, com esses dispositivos, como o makeCall o abre (pjsua_set_snd_dev); o código do PJSIP.
    static pj_status_t OpenSound(int captureId, int playbackId) {
        pjsua_snd_dev_param param;
        pjsua_snd_dev_param_default(&param);
        param.capture_dev = captureId;
        param.playback_dev = playbackId;
        param.mode = 0;
        return pjsua_set_snd_dev2(&param);
    }

    // Com a apiMutex_. Se uma ligação trocou de microfone e o som já fechou, a escolha da pessoa volta (com o som
    // aberto, voltar reabriria o som no microfone que não abre e a ligação ficaria muda). true: nada mais a voltar.
    bool RestoreAudioChoice() {
        if (!fallbackActive_) return true;
        try {
            if (endpoint_->audDevManager().sndIsActive()) return false;
            SetSoundIds(chosenCapture_, chosenPlayback_);
            Log(3, "microfone escolhido de volta");
        } catch (const pj::Error& failure) {
            Log(1, "voltar o microfone escolhido: " + failure.info());
        }
        fallbackActive_ = false;
        return true;
    }

    // O temporizador da volta da escolha: o som fecha uns segundos depois da ligação (o PJSIP espera um pouco), e a
    // escolha da pessoa volta então. Com a apiMutex_ ocupada, ou o som ainda aberto, tenta de novo daqui a pouco.
    void OnEngineTimer() override {
        bool done = true;
        {
            std::unique_lock<std::mutex> lock(apiMutex_, std::try_to_lock);
            done = lock.owns_lock() ? RestoreAudioChoice() : false;
        }
        if (!done && endpoint_) endpoint_->ScheduleTimer(kAudioChoiceTimer, kAudioChoicePollMs);
    }

    // A verificação do som que a tabela roda depois de confirmar a ligação (nenhuma sem a tryOtherMicrophones).
    std::function<bool()> SoundCheck() {
        if (!config_.tryOtherMicrophones) return nullptr;
        return [this] { return OpenSoundForCall(); };
    }

    // Com a apiMutex_, depois que a ligação foi confirmada (a que sai, depois das recusas da tabela; a atendida, com a
    // ligação na tabela). Abre o som como o makeCall o abriria; ver OpenWithFallback para o microfone que não abre. O
    // resultado é false só quando nenhum microfone abriu (a ligação não sai nem é atendida). Com o som já aberto
    // (outra ligação) e com nullAudio, nada a fazer.
    bool OpenSoundForCall() {
        if (config_.nullAudio || !config_.tryOtherMicrophones) return true;
        try {
            pj::AudDevManager& manager = endpoint_->audDevManager();
            RestoreAudioChoice();   // a ligação começa pela escolha da pessoa, se o som já fechou
            if (manager.sndIsActive()) return true;
            const int capture = manager.getCaptureDev();
            if (capture == PJSUA_SND_NULL_DEV || capture == PJSUA_SND_NO_DEV) return true;
            return OpenWithFallback(capture, manager.getPlaybackDev());
        } catch (const pj::Error& failure) {
            Log(1, "abrir o som da ligacao: " + failure.info());
            return true;
        }
    }

    // Com a apiMutex_. Abre o som com esses dispositivos. Se o microfone não abre (erro de captura), tenta cada outro
    // microfone da lista (AudioDevices), na ordem dela: o primeiro que abre fica só para esta ligação (a escolha da
    // pessoa volta quando o som fecha: RestoreAudioChoice). Se nenhum abre, a escolha volta na hora, sai o
    // OnMicrophoneProblem e o resultado é false (também sem nenhum microfone na lista). Um erro do alto-falante, ou outro
    // que não é do microfone, não é tratado aqui: true, e a ligação segue (e falha) como antes.
    bool OpenWithFallback(int capture, int playback) {
        const pj_status_t status = OpenSound(capture, playback);
        if (status == PJ_SUCCESS) {
            fallbackActive_ = false;
            return true;
        }
        const std::vector<AudioDevice> devices = ListAudioDevices();
        // Um PC sem nenhum microfone: o PJSIP nem acha o padrão (um erro genérico, PJMEDIA_EAUD_NODEFDEV), que não é da
        // faixa de entrada. Sem microfone na lista, a falha é do microfone.
        const bool noMicrophone = std::none_of(devices.begin(), devices.end(),
                                               [](const AudioDevice& device) { return device.capture && device.id >= 0; });
        if (!IsCaptureOpenError(status) && !noMicrophone) return true;
        const std::string failedName = capture < 0 ? std::string("padrao do sistema") : NameOf(devices, capture);
        Log(2, "microfone '" + failedName + "' nao abriu (" + std::to_string(status) + ")");
        for (const AudioDevice& device : devices) {
            if (!device.capture || device.id < 0 || device.id == capture) continue;
            if (OpenSound(device.id, playback) != PJ_SUCCESS) continue;
            fallbackActive_ = true;
            Log(2, "microfone '" + failedName + "' nao abriu; esta ligacao usa '" + device.name + "'");
            if (endpoint_) endpoint_->ScheduleTimer(kAudioChoiceTimer, kAudioChoicePollMs);
            return true;
        }
        // Nenhum abriu: o som segue fechado, e a escolha da pessoa volta já (o PJSIP guardou o último tentado).
        fallbackActive_ = false;
        SetSoundIds(chosenCapture_, chosenPlayback_);
        Log(1, "nenhum microfone abriu");
        MicrophoneProblem();
        return false;
    }

    // Qualquer thread: o OnMicrophoneProblem, pela fila dos eventos.
    void MicrophoneProblem() {
        try {
            events_.Post([](EngineListener& listener) { listener.OnMicrophoneProblem(); });
        } catch (...) {   // sem memória: o aviso se perde
        }
    }

    // O PJLIB só aceita chamadas de threads que ele conhece.
    bool RegisterThread() {
        try {
            if (!endpoint_->libIsThreadRegistered()) endpoint_->libRegisterThread(kThreadName);
            return true;
        } catch (const pj::Error&) {
            return false;
        }
    }

    // sip:<número>@<domínio da conta>. O transporte é o da conta (UDP ou TCP), que o pjsua usa
    // sozinho: a conta está presa a ele.
    std::string CallUri(const std::string& number) const { return "sip:" + number + "@" + callHost_; }

#if PJMEDIA_HAS_VIDEO
    // As escolhas do vídeo na PJSIP, para as próximas ofertas e respostas: a prioridade de cada codec (255, 254 e 253
    // na ordem do CodecOrder; 0 nos outros, que a PJSIP nunca oferece nem aceita, como o H.264 sem o módulo, que ela
    // registra mesmo assim) e o fmtp do H.264 (Constrained Baseline, nível 3.1, o modo 1 de empacotamento). A qualidade
    // no codificador de cada um é da tabela (o alvo: a escolhida, ou o teto da sala), que chama esta no
    // SetVideoSettings dela, com a trava em que os parâmetros dos codecs mudam.
    void ApplyVideoSettings(const VideoSettings& settings) {
        const std::vector<VideoCodec> order = CodecOrder(settings);
        pjsua_codec_info codecs[32];
        unsigned count = PJ_ARRAY_SIZE(codecs);
        pj_status_t status = pjsua_vid_enum_codecs(codecs, &count);
        if (status != PJ_SUCCESS) {
            Log(1, "codecs de video: " + endpoint_->utilStrError(status));
            return;
        }
        for (unsigned index = 0; index < count; ++index) {
            const pj_str_t& id = codecs[index].codec_id;
            const std::string name(id.ptr, static_cast<size_t>(id.slen));   // "H264/97"
            const std::string codec = name.substr(0, name.find('/'));
            int priority = 0;
            for (size_t position = 0; position < order.size(); ++position) {
                if (SameCodecId(codec, CodecName(order[position]))) priority = 255 - static_cast<int>(position);
            }
            status = pjsua_vid_codec_set_priority(&id, static_cast<pj_uint8_t>(priority));
            if (status != PJ_SUCCESS) Log(1, "prioridade do codec " + name + ": " + endpoint_->utilStrError(status));
            if (!SameCodecId(codec, "H264")) continue;
            pjmedia_vid_codec_param param;
            status = pjsua_vid_codec_get_param(&id, &param);
            if (status != PJ_SUCCESS) {
                Log(1, "parametros do codec " + name + ": " + endpoint_->utilStrError(status));
                continue;
            }
            // Como o fmtp de fábrica da PJSIP (o espaço antes do segundo nome sai no SDP depois do ";").
            param.dec_fmtp.cnt = 2;
            param.dec_fmtp.param[0].name = pj_str(const_cast<char*>("profile-level-id"));
            param.dec_fmtp.param[0].val = pj_str(const_cast<char*>("42e01f"));
            param.dec_fmtp.param[1].name = pj_str(const_cast<char*>(" packetization-mode"));
            param.dec_fmtp.param[1].val = pj_str(const_cast<char*>("1"));
            status = pjsua_vid_codec_set_param(&id, &param);   // a PJSIP copia os textos do fmtp
            if (status != PJ_SUCCESS) Log(1, "parametros do codec " + name + ": " + endpoint_->utilStrError(status));
        }
    }

    // Os ids de agora do desenhista e da câmera escolhida (pelo nome; vazio ou ausente da lista: a primeira câmera),
    // que também vão para a conta (com o lugar 1 da sala, sem câmera): as próximas ligações montam o vídeo com eles. Os
    // ids da PJSIP mudam a cada releitura da lista. Com a apiMutex_ (ou no Create).
    VideoDeviceIds ResolveVideoDevices() {
        VideoDeviceIds ids;
        ids.renderer = FindVideoRenderer();
        if (ids.renderer == PJMEDIA_VID_INVALID_DEV) Log(1, "o desenhista de video saiu da lista de video");
        for (const auto& camera : EngineCameras()) {
            if (ids.camera == PJMEDIA_VID_INVALID_DEV) ids.camera = camera.first;
            if (!wantedCamera_.empty() && DeviceNameToUtf8(camera.second) == wantedCamera_) {
                ids.camera = camera.first;
                break;
            }
        }
        renderDevice_ = ids.renderer;
        cameraDevice_ = ids.camera;
        firstSeatDevice_ = FindRoomDevices().seats[0];
        if (account_) account_->SetVideoDevices(AccountCamera(), AccountRenderer());
        return ids;
    }

    // A câmera e o desenhista da conta. Sem câmera, o lugar 1 da sala: a PJSIP só monta um vídeo que manda (o sendrecv
    // de um convidado) com uma captura, e o convidado passa ao lugar dele antes de mandar. As ligações comuns seguem só
    // recebendo sem câmera (a tabela pede o vídeo só para receber).
    pjmedia_vid_dev_index AccountCamera() const {
        return cameraDevice_ != PJMEDIA_VID_INVALID_DEV ? cameraDevice_ : firstSeatDevice_;
    }
    // A ligação guarda o desenhista da conta do começo ao fim e o usa em cada vídeo que monta de novo (a espera, a
    // retomada), sem um jeito de trocá-lo: com o id padrão, que a PJSIP acha de novo a cada vez, a ligação segue com o
    // desenhista nosso depois de uma releitura que mude os ids. Só quando o padrão é o nosso (o único de saída nas
    // nossas PJSIP); senão, o id de agora.
    pjmedia_vid_dev_index AccountRenderer() const {
        if (renderDevice_ == PJMEDIA_VID_INVALID_DEV) return PJMEDIA_VID_DEFAULT_RENDER_DEV;
        pjmedia_vid_dev_info info;
        if (pjmedia_vid_dev_get_info(PJMEDIA_VID_DEFAULT_RENDER_DEV, &info) == PJ_SUCCESS && info.id == renderDevice_) {
            return PJMEDIA_VID_DEFAULT_RENDER_DEV;
        }
        return renderDevice_;
    }

    // As câmeras que o motor usa: as da PJSIP, ou nenhuma com o nullVideo (como num computador sem câmera; a câmera da
    // conta fica com o id inválido, e a PJSIP também não acha nenhuma para as ligações).
    std::vector<std::pair<pjmedia_vid_dev_index, std::string>> EngineCameras() const {
        if (config_.nullVideo) return {};
        return Cameras();
    }
#endif

    // Todos os codecs desligados, menos os do perfil, do mais para o menos preferido.
    void ConfigureCodecs() {
        const pj::CodecInfoVector2 available = endpoint_->codecEnum2();
        for (const pj::CodecInfo& codec : available) endpoint_->codecSetPriority(codec.codecId, 0);
        int priority = 255;
        for (const std::string& id : CodecIds(config_.profile.global.codecs)) {
            const bool present = std::any_of(available.begin(), available.end(), [&id](const pj::CodecInfo& codec) {
                return SameCodecId(codec.codecId, id);
            });
            if (!present) {
                Log(2, "codec do perfil ausente neste build, ignorado: " + id);
                continue;
            }
            endpoint_->codecSetPriority(id, static_cast<pj_uint8_t>(priority--));
        }
    }

    // Um ramal do BLF: o que se sabe dele e a assinatura de agora (vazia sem rede ou se o PJSIP a recusou).
    // O buddy é declarado depois: sai antes do track, que os avisos dele usam.
    struct BlfEntry {
        std::unique_ptr<BlfTrack> track;
        std::unique_ptr<BlfBuddy> buddy;
        uint64_t serial = 0;   // a vez da assinatura de agora (blfSerial_; 0: nenhuma)
    };

    BlfEntry& Entry(const std::string& number) {
        BlfEntry& entry = blf_[number];
        if (!entry.track) entry.track.reset(new BlfTrack(&events_, number));
        return entry;
    }

    // Assina o BLF do número na conta de agora (a assinatura de antes, se havia, sai antes); se o PJSIP
    // recusa, o ramal fica Unknown.
    void SubscribeBlf(const std::string& number) {
        BlfEntry& entry = Entry(number);
        entry.buddy.reset();
        entry.track->Restart();
        pj::BuddyConfig config;
        config.uri = CallUri(number);
        config.subscribe = false;
        config.subscribe_dlg_event = true;
        std::unique_ptr<BlfBuddy> buddy(new BlfBuddy(entry.track.get()));
        try {
            buddy->create(*account_, config);
        } catch (const pj::Error& failure) {
            Log(1, "BLF: o PJSIP recusou a assinatura de " + config.uri + ": " + failure.info());
            entry.track->SetUnknown(true);
            return;
        }
        entry.buddy = std::move(buddy);
        entry.serial = ++blfSerial_;
    }

    // Retira as assinaturas de BLF (a lista e o que se sabe de cada ramal ficam). Os avisos delas param aqui.
    void DropBlf() {
        for (auto& entry : blf_) entry.second.buddy.reset();
    }

    // A conta accountId voltou a ficar registrada (thread dos eventos): assina de novo os ramais cuja
    // assinatura acabou (recusada, vencida, sem resposta), sem esperar a nova tentativa do PJSIP (~5 min), e os
    // assinados antes da última perda do registro (o PJSIP os acha vivos, mas a central reiniciada, ou que
    // encerrou a assinatura sem o NOTIFY chegar, não manda mais nada: o cartão ficaria com um estado velho até a
    // renovação da assinatura, ~10 min). Os assinados depois da perda (a volta da rede) ficam como estão.
    void RetryBlf(int accountId) {
        std::lock_guard<std::mutex> lock(apiMutex_);
        if (!RegisterThread() || !account_ || account_->Id() != accountId || !networkAvailable_) return;
        const uint64_t lossMark = blfLossMark_.load();
        int renewed = 0;
        for (const std::string& number : blfNumbers_) {
            BlfEntry& entry = Entry(number);
            if (!entry.buddy || entry.track->Ended() || entry.serial <= lossMark) {
                SubscribeBlf(number);
                ++renewed;
            }
        }
        Log(3, "BLF: a conta registrou de novo; " + std::to_string(renewed) + " assinatura(s) feita(s) de novo");
    }

    // Desliga as ligações, tira a conta do servidor (esperando a resposta, até um limite) e a apaga.
    // Nenhuma resposta de registro desta conta vira evento daqui em diante. As assinaturas de BLF saem
    // antes (o pjsua2 pede os buddies apagados antes da conta) e a lista delas se esvazia.
    void RetireAccount() {
        if (!account_) return;
        account_->Retire();
        blf_.clear();   // cada buddy antes do track dele
        blfNumbers_.clear();
        hasBlf_ = false;
        if (!calls_.End(kCallEndWaitMs)) Log(2, "a ligacao nao terminou a tempo; a conta sai assim mesmo");
        switch (account_->Unregister(kUnregisterWaitMs)) {
            case EngineAccount::Exit::Confirmed:
                Log(3, "a conta saiu do servidor");
                break;
            case EngineAccount::Exit::NothingToRemove:
                Log(3, "a conta nao estava registrada: nada a retirar do servidor");
                break;
            case EngineAccount::Exit::NoAnswer:
                Log(2, "sem resposta do servidor: a conta sai sem a confirmacao dele");
                break;
        }
        // Tira a conta do pjsua com o objeto ainda inteiro: depois disso nenhum resultado de REGISTER
        // atrasado chega a ele. Só o reset() faria isso dentro do ~Account, com os campos do
        // EngineAccount já desmontados.
        account_->shutdown();
        account_.reset();
        callHost_.clear();
    }

    void RefreshRegistration() {
        try {
            account_->setRegistration(true);
        } catch (const pj::Error& failure) {
            // PJSIP_EBUSY: já há um registro em andamento, que vale como a renovação.
            Log(3, "renovar o registro: " + failure.info());
        }
    }

    void Shutdown() {
        if (!endpoint_) return;
        try {
            endpoint_->libDestroy();
        } catch (const pj::Error&) {
        }
        endpoint_.reset();
    }

    static constexpr int kAudioChoiceTimer = -5;   // os outros alvos: a conta (id > 0) e a tabela (0 a -4)

    EngineConfig config_;
    EngineListener* listener_;
    EventQueue events_;   // antes da tabela e das contas, que avisam por ela
    CallTable calls_;
    std::unique_ptr<EngineEndpoint> endpoint_;
    pj::TransportId udpId_ = -1;
    pj::TransportId tcpId_ = -1;
    std::mutex apiMutex_;   // um método público por vez; nunca presa nos callbacks do PJSIP
    std::unique_ptr<EngineAccount> account_;
    int lastAccountId_ = 0;   // o id da última conta criada (com a apiMutex_)
    std::string callHost_;   // <domínio>[:<porta>] da conta (UTF-8), para as URIs das ligações
    // Com a apiMutex_: a rede como o app a vê (SetNetworkAvailable), os ramais do BLF da conta, na ordem, e
    // cada um com o que se sabe dele e a assinatura de agora (vazia sem rede). Saem antes da conta
    // (RetireAccount).
    bool networkAvailable_ = true;
    // Com a apiMutex_: a escolha da pessoa para o som (os ids do PJSIP; os padrões, no começo) e se uma ligação está
    // com outro microfone no lugar do escolhido (então o PJSIP guarda o que abriu, até o som fechar).
    int chosenCapture_ = PJMEDIA_AUD_DEFAULT_CAPTURE_DEV;
    int chosenPlayback_ = PJMEDIA_AUD_DEFAULT_PLAYBACK_DEV;
    bool fallbackActive_ = false;
    std::vector<std::string> blfNumbers_;
    std::map<std::string, BlfEntry> blf_;
    // A vez de cada assinatura de BLF feita (sobe a cada uma, com a apiMutex_) e a vez da última antes de a conta
    // perder o registro (o onInactive da conta, na thread do PJSIP): na volta, as de até a marca são feitas de novo.
    std::atomic<uint64_t> blfSerial_{0};
    std::atomic<uint64_t> blfLossMark_{0};
    // A conta tem números de BLF (escrito com a apiMutex_, no WatchBlf e no RetireAccount; lido no onActive da conta).
    std::atomic<bool> hasBlf_{false};
#if PJMEDIA_HAS_VIDEO
    // Com a apiMutex_ depois do Create: o desenhista nosso e a câmera escolhida na lista de vídeo da PJSIP (os ids de
    // agora, que a conta usa: ResolveVideoDevices), o nome que o SetCaptureDevice pediu (vazio: a primeira câmera) e a
    // taxa do vídeo das contas, em bit/s (a da qualidade das escolhas).
    pjmedia_vid_dev_index renderDevice_ = PJMEDIA_VID_INVALID_DEV;
    pjmedia_vid_dev_index cameraDevice_ = PJMEDIA_VID_INVALID_DEV;
    pjmedia_vid_dev_index firstSeatDevice_ = PJMEDIA_VID_INVALID_DEV;   // o lugar 1 da sala (a câmera da conta sem uma)
    std::string wantedCamera_;
    unsigned videoBandwidth_ = static_cast<unsigned>(ValuesOf(VideoQuality::Medium).kbps) * 1000u;
#endif
};

SipEngine::SipEngine(std::unique_ptr<Impl> impl) : impl_(std::move(impl)) {}

SipEngine::~SipEngine() {
    impl_.reset();
    std::lock_guard<std::mutex> lock(g_aliveMutex);
    g_alive = false;
}

std::unique_ptr<SipEngine> SipEngine::Create(const EngineConfig& config, EngineListener* listener,
                                             std::string* error) {
    std::string ignored;
    std::string& reason = error ? *error : ignored;
    reason.clear();
    if (!listener) {
        reason = "falta o listener dos eventos";
        return nullptr;
    }
    std::lock_guard<std::mutex> lock(g_aliveMutex);
    if (g_alive) {
        reason = "ja existe um motor neste processo";
        return nullptr;
    }
    std::unique_ptr<Impl> impl;
    try {
        impl.reset(new Impl(config, listener));
    } catch (const std::exception& failure) {   // a thread dos eventos não nasceu
        reason = std::string("nao foi possivel iniciar o motor: ") + failure.what();
        return nullptr;
    }
    if (!impl->Start(&reason)) return nullptr;
    std::unique_ptr<SipEngine> engine(new SipEngine(std::move(impl)));
    g_alive = true;
    return engine;
}

int SipEngine::SetAccount(const AccountInput& input) { return impl_->SetAccount(input); }

void SipEngine::RemoveAccount() { impl_->RemoveAccount(); }

void SipEngine::Reregister() { impl_->Reregister(); }

void SipEngine::HandleIpChange() { impl_->HandleIpChange(); }

void SipEngine::SetNetworkAvailable(bool available) { impl_->SetNetworkAvailable(available); }

bool SipEngine::SetPushData(const std::optional<PushData>& data) { return impl_->SetPushData(data); }

void SipEngine::WatchBlf(const std::vector<std::string>& numbers) { impl_->WatchBlf(numbers); }

std::vector<std::string> SipEngine::ActiveCodecs() const { return impl_->ActiveCodecs(); }

std::vector<std::string> SipEngine::VideoCodecs() const { return impl_->VideoCodecs(); }

void SipEngine::SetVideoSettings(const VideoSettings& settings) { impl_->SetVideoSettings(settings); }

int SipEngine::MakeCall(const std::string& number) { return impl_->MakeCall(number, false); }

int SipEngine::MakeCall(const std::string& number, bool video) { return impl_->MakeCall(number, video); }

bool SipEngine::Answer(int callId) { return impl_->Answer(callId, false); }

bool SipEngine::Answer(int callId, bool video) { return impl_->Answer(callId, video); }

bool SipEngine::SetCamera(int callId, bool on) { return impl_->SetCamera(callId, on); }

void SipEngine::SetCameraPaused(bool paused) { impl_->SetCameraPaused(paused); }

CallVideo SipEngine::Video(int callId) const { return impl_->Video(callId); }

void SipEngine::SetFrameSink(FrameSink* sink) { impl_->SetFrameSink(sink); }

std::vector<VideoDevice> SipEngine::VideoDevices() const { return impl_->VideoDevices(); }

bool SipEngine::SetCaptureDevice(const std::string& name) { return impl_->SetCaptureDevice(name); }

void SipEngine::RefreshVideoDevices() { impl_->RefreshVideoDevices(); }

bool SipEngine::StartCameraTest() { return impl_->StartCameraTest(); }

void SipEngine::StopCameraTest() { impl_->StopCameraTest(); }

int SipEngine::RoomAdd(const std::string& number) { return impl_->RoomAdd(number); }

RoomInfo SipEngine::Room() const { return impl_->Room(); }

bool SipEngine::Reject(int callId) { return impl_->Reject(callId); }

bool SipEngine::Hangup(int callId) { return impl_->Hangup(callId); }

bool SipEngine::Activate(int callId) { return impl_->Activate(callId); }

bool SipEngine::SetHold(int callId, bool hold) { return impl_->SetHold(callId, hold); }

void SipEngine::SetMute(bool muted) { impl_->SetMute(muted); }

std::vector<AudioDevice> SipEngine::AudioDevices() const { return impl_->AudioDevices(); }

bool SipEngine::SetAudioDevices(int captureId, int playbackId) {
    return impl_->SetAudioDevices(captureId, playbackId);
}

void SipEngine::RefreshAudioDevices() { impl_->RefreshAudioDevices(); }

bool SipEngine::SendDtmf(int callId, const std::string& digits) { return impl_->SendDtmf(callId, digits); }

bool SipEngine::Transfer(int callId, const std::string& number) { return impl_->Transfer(callId, number); }

bool SipEngine::TransferAttended(int callId, int targetCallId) {
    return impl_->TransferAttended(callId, targetCallId);
}

bool SipEngine::Join(int callId, int otherId) { return impl_->Join(callId, otherId); }

bool SipEngine::Split(int callId, int otherId) { return impl_->Split(callId, otherId); }

int SipEngine::CallCount() const { return impl_->CallCount(); }

bool SipEngine::HasCall() const { return impl_->CallCount() > 0; }

std::vector<int> SipEngine::AudioLinks(int callId) const { return impl_->AudioLinks(callId); }

}  // namespace starsonic
