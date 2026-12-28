#include "EngineRunner.h"

#include <utility>

namespace starsonic {

EngineRunner::EngineRunner(EngineConfig config, LogFunction log, Factory factory)
    : config_(std::move(config)), log_(std::move(log)), factory_(std::move(factory)) {}

EngineRunner::~EngineRunner() { Stop(); }

void EngineRunner::Start() {
    std::lock_guard<std::mutex> lock(mutex_);
    if (started_) return;
    started_ = true;
    creator_ = std::thread([this] { Create(); });
}

void EngineRunner::Create() {
    std::string error;
    std::unique_ptr<SipEngine> engine =
        factory_ ? factory_(config_, this, &error) : SipEngine::Create(config_, this, &error);
    if (log_) log_(engine ? "motor pronto: " + config_.userAgent : "o motor nao abriu: " + error);
    std::lock_guard<std::mutex> lock(mutex_);
    engine_ = std::move(engine);
    live_.store(engine_.get());
    done_ = true;
    created_.notify_all();
}

SipEngine* EngineRunner::Ready() {
    {
        std::unique_lock<std::mutex> lock(mutex_);
        if (!started_) return nullptr;
        created_.wait(lock, [this] { return done_; });
    }
    return live_.load();
}

void EngineRunner::Stop() {
    std::thread creator;
    {
        std::lock_guard<std::mutex> lock(mutex_);
        creator = std::move(creator_);
    }
    if (creator.joinable()) creator.join();
    std::unique_ptr<SipEngine> engine;
    {
        std::lock_guard<std::mutex> lock(mutex_);
        live_.store(nullptr);
        engine = std::move(engine_);
        done_ = true;   // um metodo que esperava (ou chega agora) volta com o "nao deu"
        created_.notify_all();
    }
    // Fora da trava: o destrutor do motor ainda manda linhas de log e espera a thread dele. Depois dele, nenhum evento.
    engine.reset();
    listener_.store(nullptr);
}

void EngineRunner::HandleIpChange() {
    if (SipEngine* engine = Ready()) engine->HandleIpChange();
}

// ---- CallEngine

int EngineRunner::MakeCall(const std::string& number, bool video) {
    SipEngine* engine = Ready();
    return engine ? engine->MakeCall(number, video) : -1;
}

bool EngineRunner::Answer(int callId, bool video) {
    SipEngine* engine = Ready();
    return engine && engine->Answer(callId, video);
}

bool EngineRunner::SetCamera(int /*callId*/, bool /*on*/) { return false; }   // sem video no iPhone

bool EngineRunner::Reject(int callId) {
    SipEngine* engine = Ready();
    return engine && engine->Reject(callId);
}

bool EngineRunner::Hangup(int callId) {
    SipEngine* engine = Ready();
    return engine && engine->Hangup(callId);
}

bool EngineRunner::Activate(int callId) {
    SipEngine* engine = Ready();
    return engine && engine->Activate(callId);
}

bool EngineRunner::Join(int callId, int otherId) {
    SipEngine* engine = Ready();
    return engine && engine->Join(callId, otherId);
}

bool EngineRunner::Split(int callId, int otherId) {
    SipEngine* engine = Ready();
    return engine && engine->Split(callId, otherId);
}

bool EngineRunner::SetHold(int callId, bool hold) {
    SipEngine* engine = Ready();
    return engine && engine->SetHold(callId, hold);
}

void EngineRunner::SetMute(bool muted) {
    if (SipEngine* engine = Ready()) engine->SetMute(muted);
}

bool EngineRunner::SendDtmf(int callId, const std::string& digits) {
    SipEngine* engine = Ready();
    return engine && engine->SendDtmf(callId, digits);
}

bool EngineRunner::Transfer(int callId, const std::string& number) {
    SipEngine* engine = Ready();
    return engine && engine->Transfer(callId, number);
}

bool EngineRunner::TransferAttended(int callId, int targetCallId) {
    SipEngine* engine = Ready();
    return engine && engine->TransferAttended(callId, targetCallId);
}

int EngineRunner::CallCount() const {
    // Nunca espera: sem motor (antes da criacao, se falhou, depois do Stop), 0.
    SipEngine* engine = live_.load();
    return engine ? engine->CallCount() : 0;
}

int EngineRunner::RoomAdd(const std::string& /*number*/) { return -1; }   // a sala de video e so do Windows

// ---- RegistrationPort

int EngineRunner::SetAccount(const AccountInput& input) {
    SipEngine* engine = Ready();
    return engine ? engine->SetAccount(input) : 0;
}

void EngineRunner::RemoveAccount() {
    if (SipEngine* engine = Ready()) engine->RemoveAccount();
}

std::vector<AudioDevice> EngineRunner::AudioDevices() {
    SipEngine* engine = Ready();
    return engine ? engine->AudioDevices() : std::vector<AudioDevice>();
}

bool EngineRunner::SetAudioDevices(int captureId, int playbackId) {
    SipEngine* engine = Ready();
    return engine && engine->SetAudioDevices(captureId, playbackId);
}

void EngineRunner::RefreshAudioDevices() {
    if (SipEngine* engine = Ready()) engine->RefreshAudioDevices();
}

void EngineRunner::WatchBlf(const std::vector<std::string>& numbers) {
    if (SipEngine* engine = Ready()) engine->WatchBlf(numbers);
}

void EngineRunner::SetNetworkAvailable(bool available) {
    if (SipEngine* engine = Ready()) engine->SetNetworkAvailable(available);
}

std::vector<VideoDevice> EngineRunner::VideoDevices() { return {}; }

bool EngineRunner::SetCaptureDevice(const std::string& /*name*/) { return false; }

void EngineRunner::RefreshVideoDevices() {}

bool EngineRunner::StartCameraTest() { return false; }

void EngineRunner::StopCameraTest() {}

void EngineRunner::SetVideoSettings(const VideoSettings& /*settings*/) {}

// ---- EngineListener

void EngineRunner::OnRegistration(int sipCode, bool active, int accountId) {
    if (EngineListener* listener = listener_.load()) listener->OnRegistration(sipCode, active, accountId);
}

void EngineRunner::OnIncomingCall(int callId, const std::string& remoteUser, const std::string& remoteName) {
    if (EngineListener* listener = listener_.load()) listener->OnIncomingCall(callId, remoteUser, remoteName);
}

void EngineRunner::OnRejectedBusy(const std::string& remoteUser, const std::string& remoteName) {
    if (EngineListener* listener = listener_.load()) listener->OnRejectedBusy(remoteUser, remoteName);
}

void EngineRunner::OnCallState(int callId, CallState state, int sipCode) {
    if (EngineListener* listener = listener_.load()) listener->OnCallState(callId, state, sipCode);
}

void EngineRunner::OnTransfer(int callId, int sipCode) {
    if (EngineListener* listener = listener_.load()) listener->OnTransfer(callId, sipCode);
}

void EngineRunner::OnBlf(const std::string& number, BlfState state) {
    if (EngineListener* listener = listener_.load()) listener->OnBlf(number, state);
}

void EngineRunner::OnCallVideo(int callId, const CallVideo& video) {
    if (EngineListener* listener = listener_.load()) listener->OnCallVideo(callId, video);
}

void EngineRunner::OnCameraProblem(CameraProblem problem) {
    if (EngineListener* listener = listener_.load()) listener->OnCameraProblem(problem);
}

void EngineRunner::OnMicrophoneProblem() {
    if (EngineListener* listener = listener_.load()) listener->OnMicrophoneProblem();
}

void EngineRunner::OnRoom(const RoomInfo& room) {
    if (EngineListener* listener = listener_.load()) listener->OnRoom(room);
}

void EngineRunner::OnLog(int level, const std::string& line) {
    // Como o EngineHost do Windows: direto ao diagnostico, sem passar pela fila (chega com as travas do motor presas).
    if (log_) log_("motor " + std::to_string(level) + ": " + line);
}

}  // namespace starsonic
