#pragma once
// O motor de ligacoes do iPhone (o SipEngine com o baresip, starsonic/phone/baresip) para o DesktopApp: o CallEngine
// do controlador, o RegistrationPort do registro e os eventos do motor repassados ao listener (o DesktopApp). E o
// EngineHost do Windows (windows/app/src/EngineHost.h) sem o COM e sem o video: o motor do iPhone nao tem video.
//
// O SipEngine::Create pode demorar: Start o cria numa thread propria, e o app abre sem esperar. Os metodos que precisam
// do motor esperam ele ficar pronto: so a thread de comandos do DesktopApp (e a de eventos do proprio motor) os chama,
// nunca a da tela. CallCount e os do video nunca esperam. Sem o Start, ou com o motor que nao nasceu, cada metodo
// devolve o "nao deu" dele (-1, 0, false, a lista vazia), sem esperar, e o diagnostico diz por que.
//
// Fechar: depois do Shutdown do DesktopApp e do Stop do agendador, Stop() destroi o motor; depois de ele voltar, nenhum
// evento chega ao listener, que precisa durar ate la.
#include <atomic>
#include <condition_variable>
#include <functional>
#include <memory>
#include <mutex>
#include <string>
#include <thread>
#include <vector>

#include "CallEngine.h"
#include "DesktopApp.h"
#include "SipEngine.h"

namespace starsonic {

class EngineRunner : public CallEngine, public RegistrationPort, public EngineListener {
public:
    using LogFunction = std::function<void(const std::string& line)>;
    using Factory = std::function<std::unique_ptr<SipEngine>(const EngineConfig&, EngineListener*, std::string* error)>;

    // config.userAgent: "Starsonic Phone iOS/<versao>". log: o diagnostico (de qualquer thread). factory: nullptr e o
    // SipEngine::Create (os testes dao uma que falha).
    EngineRunner(EngineConfig config, LogFunction log, Factory factory = nullptr);
    ~EngineRunner() override;   // Stop()

    EngineRunner(const EngineRunner&) = delete;
    EngineRunner& operator=(const EngineRunner&) = delete;

    // Os eventos do motor vao para listener (que precisa durar ate o Stop). Antes do Start.
    void SetListener(EngineListener* listener) { listener_.store(listener); }
    // Cria o motor numa thread propria (uma vez).
    void Start();
    // Espera a criacao terminar e destroi o motor; depois dele, nenhum evento. De novo: nada.
    void Stop();
    // A rede mudou (SipEngine::HandleIpChange): espera o motor.
    void HandleIpChange();

    // CallEngine
    int MakeCall(const std::string& number, bool video) override;
    bool Answer(int callId, bool video) override;
    bool SetCamera(int callId, bool on) override;
    bool Reject(int callId) override;
    bool Hangup(int callId) override;
    bool Activate(int callId) override;
    bool Join(int callId, int otherId) override;
    bool Split(int callId, int otherId) override;
    bool SetHold(int callId, bool hold) override;
    void SetMute(bool muted) override;
    bool SendDtmf(int callId, const std::string& digits) override;
    bool Transfer(int callId, const std::string& number) override;
    bool TransferAttended(int callId, int targetCallId) override;
    int CallCount() const override;
    int RoomAdd(const std::string& number) override;

    // RegistrationPort
    int SetAccount(const AccountInput& input) override;
    void RemoveAccount() override;
    std::vector<AudioDevice> AudioDevices() override;
    bool SetAudioDevices(int captureId, int playbackId) override;
    void RefreshAudioDevices() override;
    void WatchBlf(const std::vector<std::string>& numbers) override;
    void SetNetworkAvailable(bool available) override;
    // O video nunca chega ao motor do iPhone: a lista vazia, false e nada.
    std::vector<VideoDevice> VideoDevices() override;
    bool SetCaptureDevice(const std::string& name) override;
    void RefreshVideoDevices() override;
    bool StartCameraTest() override;
    void StopCameraTest() override;
    void SetVideoSettings(const VideoSettings& settings) override;

    // EngineListener (do SipEngine): repassados ao listener; o OnLog vai direto ao diagnostico.
    void OnRegistration(int sipCode, bool active, int accountId) override;
    void OnIncomingCall(int callId, const std::string& remoteUser, const std::string& remoteName) override;
    void OnRejectedBusy(const std::string& remoteUser, const std::string& remoteName) override;
    void OnCallState(int callId, CallState state, int sipCode) override;
    void OnTransfer(int callId, int sipCode) override;
    void OnBlf(const std::string& number, BlfState state) override;
    void OnCallVideo(int callId, const CallVideo& video) override;
    void OnCameraProblem(CameraProblem problem) override;
    void OnMicrophoneProblem() override;
    void OnRoom(const RoomInfo& room) override;
    void OnLog(int level, const std::string& line) override;

private:
    void Create();
    // O motor, depois de esperar a criacao (nullptr: sem o Start, falhou, ou ja parou).
    SipEngine* Ready();

    EngineConfig config_;
    LogFunction log_;
    Factory factory_;
    std::atomic<EngineListener*> listener_{nullptr};

    std::mutex mutex_;
    std::condition_variable created_;
    bool started_ = false;
    bool done_ = false;                       // a criacao terminou (com ou sem motor)
    std::unique_ptr<SipEngine> engine_;       // escrito na criacao e no Stop
    std::atomic<SipEngine*> live_{nullptr};   // o motor para os metodos (nullptr antes, se falhou e no Stop)
    std::thread creator_;
};

}  // namespace starsonic
