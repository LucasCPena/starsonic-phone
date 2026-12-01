#include "DesktopApp.h"

#include <algorithm>
#include <string>
#include <vector>

// O video do DesktopApp (0.3.0): as escolhas que vao ao motor, a situacao do modulo H.264, a camera e o teste dela, as
// vistas e o modo da janela, e os avisos da camera. Os mesmos metodos da classe, em um arquivo so (o DesktopApp.cpp
// ficou grande); os ganchos dentro dos outros metodos (Execute, BuildState, AdminSet...) ficam la.
namespace starsonic {

namespace {

// 0.3.0: os avisos da camera (o OnCameraProblem).
const char kNoCamera[] = "Nenhuma c\xc3\xa2mera encontrada.";
const char kCameraInUse[] = "A c\xc3\xa2mera est\xc3\xa1 sendo usada por outro programa.";
const char kCameraGone[] = "A c\xc3\xa2mera foi desconectada.";
const char kCameraBlocked[] =
    "O Windows bloqueou a c\xc3\xa2mera para este app. Libere em Configura\xc3\xa7\xc3\xb5" "es do Windows \xe2\x86\x92 "
    "Privacidade e seguran\xc3\xa7" "a \xe2\x86\x92 C\xc3\xa2mera.";

// 0.5.0-rc.2: o aviso do microfone que nao abre (o OnMicrophoneProblem). O texto e o do windows/ui/src/video/textos.ts.
const char kNoMicrophone[] =
    "N\xc3\xa3o deu para usar o microfone. Confira se ele est\xc3\xa1 conectado e tente de novo. "
    "Se continuar, chame o suporte.";

// 0.3.0: os avisos da recusa do video (o OnVideoRefused do controlador).
const char kVideoRefusedByPeer[] = "A outra ponta n\xc3\xa3o aceitou o v\xc3\xad" "deo.";
const char kVideoNeedsH264[] = "Este v\xc3\xad" "deo precisa do H.264, que ainda n\xc3\xa3o foi baixado.";

}  // namespace

// ---------------------------------------------------------------- 0.3.0: o video

// A abertura do video (so no Windows): a camera escolhida vai ao motor, a lista de cameras entra no estado, o modulo
// H.264 e pedido se esta ligado e as escolhas vao ao motor.
void DesktopApp::StartVideo() {
    const Settings settings = settings_.Get();
    if (!settings.cameraName.empty() && !port_.SetCaptureDevice(settings.cameraName)) {
        Log("video: o motor nao aceitou a camera escolhida");
    }
    RefreshCameras();
    ApplyH264Wish();
    PushVideoSettings();
}

// Le as cameras que o motor lista agora (so os nomes, na ordem dele).
void DesktopApp::RefreshCameras() {
    cameras_.clear();
    for (const VideoDevice& device : port_.VideoDevices()) cameras_.push_back(device.name);
    Log("video: " + std::to_string(cameras_.size()) + " camera(s)");
}

// Ha video: o ligado do estado. Olha so as escolhas, com o H.264 contado como disponivel quando ele vale (H264Wanted: o
// cartao, a pessoa e o download liberado no build). O modulo que ainda baixa nao desliga o video: o motor atende com a
// voz e avisa a recusa, com o aviso do H.264. No iPhone, nunca.
bool DesktopApp::VideoOn() const {
    if (IPhone()) return false;
    VideoSettings choices = VideoChoices();
    choices.h264Available = H264Wanted();
    return VideoEnabled(choices);
}

// O H.264 que vale: o download do modulo liberado no build (DesktopConfig::h264Download, ligado no app desde a etapa 2), e
// ligado no cartao do administrador e pela pessoa.
bool DesktopApp::H264Wanted() const {
    return config_.h264Download && admin_.Get().videoH264 && settings_.Get().h264Person;
}

// As escolhas que o motor recebe: o cartao, os Porteiros e o h264Available (o H.264 que vale e o modulo instalado).
VideoSettings DesktopApp::VideoChoices() const {
    const AdminConfig& admin = admin_.Get();
    VideoSettings choices;
    choices.h264 = admin.videoH264;
    choices.vp8 = admin.videoVp8;
    choices.vp9 = admin.videoVp9;
    choices.first = admin.videoFirst;
    choices.quality = admin.videoQuality;
    choices.h264Available = H264Wanted() && h264State_ == H264State::Installed;
    choices.doorphones = admin.doorphones;
    return choices;
}

// Manda ao motor as escolhas de agora, se mudaram desde a ultima vez.
void DesktopApp::PushVideoSettings() {
    const VideoSettings choices = VideoChoices();
    if (videoSent_ && videoSent_->h264 == choices.h264 && videoSent_->vp8 == choices.vp8 &&
        videoSent_->vp9 == choices.vp9 && videoSent_->first == choices.first &&
        videoSent_->quality == choices.quality && videoSent_->h264Available == choices.h264Available &&
        videoSent_->doorphones == choices.doorphones) {
        return;
    }
    videoSent_ = choices;
    port_.SetVideoSettings(choices);
}

// O cartao ou a pessoa mudou o H.264: desligado (ou sem o download no build), a situacao e "desligado"; ligado de novo
// (ou na abertura) sem estar instalado, vira "baixando" e o executavel baixa e confere o modulo (hooks.h264Ensure), que
// responde pelo SetH264State.
void DesktopApp::ApplyH264Wish() {
    if (!H264Wanted()) {
        h264State_ = H264State::Off;
        return;
    }
    if (h264State_ != H264State::Off) return;
    h264State_ = H264State::Downloading;
    Log("video: o modulo H.264 foi pedido");
    if (hooks_.h264Ensure) hooks_.h264Ensure();
}

void DesktopApp::HandleH264State(H264State state) {
    if (IPhone() || !H264Wanted()) return;   // um resultado atrasado, com o H.264 desligado: nada muda
    if (state != H264State::Installed && state != H264State::Failed) return;
    h264State_ = state;
    Log(state == H264State::Installed ? "video: o modulo H.264 esta instalado" : "video: o modulo H.264 falhou");
    PushVideoSettings();
}

void DesktopApp::H264Retry() {
    if (h264State_ != H264State::Failed || !H264Wanted()) {
        Log("h264Retry ignorado: nao houve falha");
        return;
    }
    h264State_ = H264State::Downloading;
    Log("video: o modulo H.264 foi pedido de novo");
    if (hooks_.h264Ensure) hooks_.h264Ensure();
}

// Primeiro grava (como o setAudio): o motor so recebe o que ficou gravado. Se o disco recusa, nada muda (a linha do
// SaveSettings vai ao diagnostico) e a escolha nao chega ao motor.
void DesktopApp::SetVideoChoices(const Command& command) {
    Settings settings = settings_.Get();
    if (command.cameraName) settings.cameraName = *command.cameraName;
    if (command.h264) settings.h264Person = *command.h264;
    SaveSettings(settings);
    const Settings saved = settings_.Get();
    if (command.cameraName && saved.cameraName == *command.cameraName &&
        !port_.SetCaptureDevice(saved.cameraName)) {
        Log("video: o motor nao aceitou a camera escolhida");
    }
    ApplyH264Wish();
    PushVideoSettings();
}

// A camera da ligacao de cima (o pedido camera): ligar ou desligar. Sem ligacao, nada (o controlador).
void DesktopApp::CameraCommand(bool on) {
    controller_->Camera(on);
}

// O video foi recusado (o motor, ou o 488/415 que o controlador discou de novo so com a voz): o aviso conta o motivo
// que o nucleo sabe, o modulo H.264 que falta. O diagnostico leva so uma linha fixa.
void DesktopApp::HandleVideoRefused() {
    if (IPhone()) return;
    const bool needsH264 = H264Wanted() && h264State_ != H264State::Installed;
    Log(needsH264 ? "video: recusado, falta o modulo H.264" : "video: recusado pela outra ponta");
    Toast(needsH264 ? kVideoNeedsH264 : kVideoRefusedByPeer);
}

void DesktopApp::CameraTest(bool on) {
    if (on) {
        if (cameraTest_) return;   // ja ligado: o motor nao abre a camera duas vezes
        cameraTest_ = port_.StartCameraTest();
        if (!cameraTest_) Log("video: o teste da camera nao ligou");
        return;
    }
    port_.StopCameraTest();
    cameraTest_ = false;
}

// A janela principal fora da vista (minimizada ou na bandeja): a pessoa nao ve mais a previa, e o teste ligado para, como
// ao sair da tela Configuracoes. O estado sai depois da tarefa (Post), com o video.teste false. A volta nao liga de novo.
void DesktopApp::SetWindowOutOfSight(bool outOfSight) {
    Post([this, outOfSight] {
        if (!outOfSight || !cameraTest_) return;
        Log("video: o teste da camera parou: janela fora da vista");
        CameraTest(false);
    });
}

// Uma vista que nao e da pagina e ignorada (a "principal" tem remoto e local; o "aviso", o porteiro).
void DesktopApp::VideoViews(const Command& command) {
    const bool notice = command.page == "aviso";
    std::vector<std::string> views;
    for (const std::string& view : command.views) {
        const bool fits = notice ? view == "porteiro" : (view == "remoto" || view == "local");
        if (fits && std::find(views.begin(), views.end(), view) == views.end()) views.push_back(view);
    }
    if (hooks_.videoViews) hooks_.videoViews(views, notice);
}

// O fixo: um tamanho que nenhuma ligacao pediu, e o fim da ultima ligacao nao o devolve ao normal (o OnSnapshot).
void DesktopApp::VideoWindow(const std::string& mode, bool fixed) {
    if (mode != "normal" && mode != "grande" && mode != "telaCheia") {
        Log("videoWindow ignorado: modo desconhecido");
        return;
    }
    videoWindow_ = mode;
    videoWindowFixed_ = fixed;
    if (hooks_.videoWindow) hooks_.videoWindow(mode);
}

// O aviso da camera (o toast). O que o motor parou (a camera que some ou que nao abre de novo) para tambem o teste.
void DesktopApp::HandleCameraProblem(CameraProblem problem) {
    if (IPhone()) return;
    switch (problem) {
        case CameraProblem::NoCamera:
            Log("video: nenhuma camera");
            Toast(kNoCamera);
            break;
        case CameraProblem::OpenFailed: {
            const bool blocked = hooks_.cameraBlocked && hooks_.cameraBlocked();
            Log(blocked ? "video: a camera nao abriu (bloqueada pelo Windows)" : "video: a camera nao abriu");
            Toast(blocked ? kCameraBlocked : kCameraInUse);
            cameraTest_ = false;
            break;
        }
        case CameraProblem::Disconnected:
            Log("video: a camera foi desconectada");
            Toast(kCameraGone);
            cameraTest_ = false;
            break;
    }
}

// 0.5.0-rc.2: o aviso do microfone (o toast). Nenhum microfone abriu: a ligacao nao saiu ou nao foi atendida.
void DesktopApp::HandleMicrophoneProblem() {
    if (IPhone()) return;
    Log("som: nenhum microfone abriu");
    Toast(kNoMicrophone);
}

}  // namespace starsonic
