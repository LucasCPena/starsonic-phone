#include "call_fixture.h"

#include <pjmedia-audiodev/audiodev.h>
#include <pjmedia-audiodev/audiodev_imp.h>
#include <pjmedia-audiodev/errno.h>
#include <pjsua2.hpp>

#include <chrono>
#include <memory>
#include <mutex>
#include <thread>
#include <string>
#include <vector>

#include "AudioDeviceName.h"
#include "Profile.h"
#include "SipEngine.h"

using namespace starsonic;
using phone_test::CallEvent;
using phone_test::FakeRegistrar;
using phone_test::Input;
using phone_test::kWaitSeconds;
using phone_test::LoadProfile;
using phone_test::Phone;
using phone_test::RecordingListener;
using phone_test::StartEngine;

TEST_CASE("AudioDevices lists at least one device") {
    FakeRegistrar registrar("senha");
    RecordingListener listener;
    INFO(listener.LogTail());
    std::unique_ptr<SipEngine> engine = StartEngine(&listener, LoadProfile(registrar.port()));

    const std::vector<AudioDevice> devices = engine->AudioDevices();
    REQUIRE_FALSE(devices.empty());
    for (const AudioDevice& device : devices) {
        CHECK_FALSE(device.name.empty());
        CHECK((device.capture || device.playback));
    }
}

TEST_CASE("SetAudioDevices accepts the defaults and refuses an unknown device") {
    FakeRegistrar registrar("senha");
    RecordingListener listener;
    INFO(listener.LogTail());
    INFO(registrar.LogText());
    std::unique_ptr<SipEngine> engine = StartEngine(&listener, LoadProfile(registrar.port()));
    REQUIRE(engine->SetAccount(Input(Transport::Udp)));
    REQUIRE(listener.WaitFor(RecordingListener::Reached(200, true, 1), kWaitSeconds));

    CHECK(engine->SetAudioDevices(-1, -1));
    CHECK_FALSE(engine->SetAudioDevices(9999, 9999));

    // Depois da recusa o motor segue no dispositivo padrao e a ligacao completa.
    REQUIRE(registrar.Control("RING 2001") == std::vector<std::string>{"OK"});
    REQUIRE(listener.WaitForCalls(RecordingListener::Count(CallEvent::Incoming, 1), kWaitSeconds));
    int callId = -1;
    for (const CallEvent& event : listener.Calls()) {
        if (event.kind == CallEvent::Incoming) callId = event.callId;
    }
    REQUIRE(callId >= 0);
    REQUIRE(engine->Answer(callId));
    CHECK(listener.WaitForCalls(RecordingListener::StateReached(callId, CallState::Confirmed), kWaitSeconds));
}

TEST_CASE("DeviceNameToUtf8 keeps ASCII names and, outside Windows, every byte") {
    CHECK(DeviceNameToUtf8("") == "");
    CHECK(DeviceNameToUtf8("Microfone (USB Audio)") == "Microfone (USB Audio)");
#ifndef _WIN32
    // Fora do Windows o PJSIP ja devolve UTF-8: "Alto-falantes (Realtek) \xC3\x81udio" passa sem mudar.
    const std::string utf8 = std::string("Alto-falantes (Realtek) ") + "\xC3\x81" + "udio";
    CHECK(DeviceNameToUtf8(utf8) == utf8);
#endif
}

TEST_CASE("RefreshAudioDevices rereads the devices and a call still completes after it") {
    FakeRegistrar registrar("senha");
    RecordingListener listener;
    INFO(listener.LogTail());
    INFO(registrar.LogText());
    std::unique_ptr<SipEngine> engine = StartEngine(&listener, LoadProfile(registrar.port()));
    REQUIRE(engine->SetAccount(Input(Transport::Udp)));
    REQUIRE(listener.WaitFor(RecordingListener::Reached(200, true, 1), kWaitSeconds));

    const std::vector<AudioDevice> before = engine->AudioDevices();
    engine->RefreshAudioDevices();
    CHECK(listener.LogTail().find("dispositivos de som relidos") != std::string::npos);
    const std::vector<AudioDevice> after = engine->AudioDevices();
    REQUIRE(after.size() == before.size());   // nada mudou no sistema: a mesma lista
    for (size_t i = 0; i < after.size(); ++i) CHECK(after[i].name == before[i].name);
    CHECK(engine->SetAudioDevices(-1, -1));

    // Uma ligacao recebida e atendida depois de reler, e reler de novo com ela em andamento.
    REQUIRE(registrar.Control("RING 2001") == std::vector<std::string>{"OK"});
    REQUIRE(listener.WaitForCalls(RecordingListener::Count(CallEvent::Incoming, 1), kWaitSeconds));
    int callId = -1;
    for (const CallEvent& event : listener.Calls()) {
        if (event.kind == CallEvent::Incoming) callId = event.callId;
    }
    REQUIRE(callId >= 0);
    REQUIRE(engine->Answer(callId));
    REQUIRE(listener.WaitForCalls(RecordingListener::StateReached(callId, CallState::Confirmed), kWaitSeconds));
    engine->RefreshAudioDevices();
    CHECK(engine->Hangup(callId));
    CHECK(listener.WaitForCalls(RecordingListener::StateReached(callId, CallState::Disconnected), kWaitSeconds));
}

// ---------------------------------------------------------------------------------------------------------------------
// O driver de som dos testes: um microfone que não abre e dois que abrem, mais um alto-falante, no lugar do som do
// sistema (o PJSIP dos testes não tem driver de som). Cada dispositivo tem o erro que o abrir devolve (0: abre).
namespace {

const int kInputInvalidParam = PJMEDIA_AUDIODEV_WMME_IN_ERROR_START + 11;    // MMSYSERR_INVALPARAM, na entrada: 450011
const int kOutputInvalidParam = PJMEDIA_AUDIODEV_WMME_OUT_ERROR_START + 11;  // o mesmo, na saída

struct FakeDevice {
    std::string name;
    bool capture = false;
    int openError = 0;
};

std::mutex g_soundMutex;
std::vector<FakeDevice> g_fakeDevices;
std::vector<std::string> g_openedMicrophones;   // os microfones que abriram, na ordem

struct FakeFactory {
    pjmedia_aud_dev_factory base;
    pj_pool_factory* pf;
};

struct FakeStream {
    pjmedia_aud_stream base;
    pjmedia_aud_param param;
    pj_pool_t* pool;
};

pj_status_t FactoryInit(pjmedia_aud_dev_factory*) { return PJ_SUCCESS; }
pj_status_t FactoryDestroy(pjmedia_aud_dev_factory* factory) {
    delete reinterpret_cast<FakeFactory*>(factory);
    return PJ_SUCCESS;
}
pj_status_t FactoryRefresh(pjmedia_aud_dev_factory*) { return PJ_SUCCESS; }
unsigned FactoryCount(pjmedia_aud_dev_factory*) {
    std::lock_guard<std::mutex> lock(g_soundMutex);
    return static_cast<unsigned>(g_fakeDevices.size());
}
pj_status_t FactoryInfo(pjmedia_aud_dev_factory*, unsigned index, pjmedia_aud_dev_info* info) {
    std::lock_guard<std::mutex> lock(g_soundMutex);
    if (index >= g_fakeDevices.size()) return PJMEDIA_EAUD_INVDEV;
    pj_bzero(info, sizeof(*info));
    pj_ansi_strxcpy(info->name, g_fakeDevices[index].name.c_str(), sizeof(info->name));
    pj_ansi_strxcpy(info->driver, "fake", sizeof(info->driver));
    info->input_count = g_fakeDevices[index].capture ? 1 : 0;
    info->output_count = g_fakeDevices[index].capture ? 0 : 1;
    info->default_samples_per_sec = 16000;
    return PJ_SUCCESS;
}
pj_status_t FactoryDefaultParam(pjmedia_aud_dev_factory* factory, unsigned index, pjmedia_aud_param* param) {
    pjmedia_aud_dev_info info;
    const pj_status_t status = FactoryInfo(factory, index, &info);
    if (status != PJ_SUCCESS) return status;
    pj_bzero(param, sizeof(*param));
    param->dir = info.input_count ? PJMEDIA_DIR_CAPTURE : PJMEDIA_DIR_PLAYBACK;
    param->rec_id = info.input_count ? static_cast<pjmedia_aud_dev_index>(index) : PJMEDIA_AUD_INVALID_DEV;
    param->play_id = info.input_count ? PJMEDIA_AUD_INVALID_DEV : static_cast<pjmedia_aud_dev_index>(index);
    param->clock_rate = info.default_samples_per_sec;
    param->channel_count = 1;
    param->samples_per_frame = info.default_samples_per_sec * 20 / 1000;
    param->bits_per_sample = 16;
    return PJ_SUCCESS;
}
pj_status_t StreamGetParam(pjmedia_aud_stream* stream, pjmedia_aud_param* param) {
    *param = reinterpret_cast<FakeStream*>(stream)->param;
    return PJ_SUCCESS;
}
pj_status_t StreamGetCap(pjmedia_aud_stream*, pjmedia_aud_dev_cap, void*) { return PJMEDIA_EAUD_INVCAP; }
pj_status_t StreamSetCap(pjmedia_aud_stream*, pjmedia_aud_dev_cap, const void*) { return PJMEDIA_EAUD_INVCAP; }
pj_status_t StreamStartStop(pjmedia_aud_stream*) { return PJ_SUCCESS; }
pj_status_t StreamDestroy(pjmedia_aud_stream* stream) {
    pj_pool_release(reinterpret_cast<FakeStream*>(stream)->pool);
    return PJ_SUCCESS;
}

pjmedia_aud_stream_op g_streamOp = {&StreamGetParam, &StreamGetCap, &StreamSetCap, &StreamStartStop, &StreamStartStop,
                                    &StreamDestroy};

pj_status_t FactoryCreateStream(pjmedia_aud_dev_factory* factory, const pjmedia_aud_param* param, pjmedia_aud_rec_cb,
                                pjmedia_aud_play_cb, void*, pjmedia_aud_stream** stream) {
    {
        std::lock_guard<std::mutex> lock(g_soundMutex);
        if (param->dir & PJMEDIA_DIR_CAPTURE) {
            const FakeDevice& device = g_fakeDevices.at(static_cast<size_t>(param->rec_id));
            if (device.openError != 0) return device.openError;
        }
        if (param->dir & PJMEDIA_DIR_PLAYBACK) {
            const FakeDevice& device = g_fakeDevices.at(static_cast<size_t>(param->play_id));
            if (device.openError != 0) return device.openError;
        }
        if (param->dir & PJMEDIA_DIR_CAPTURE) {
            g_openedMicrophones.push_back(g_fakeDevices.at(static_cast<size_t>(param->rec_id)).name);
        }
    }
    FakeFactory* fake = reinterpret_cast<FakeFactory*>(factory);
    pj_pool_t* pool = pj_pool_create(fake->pf, "fake-audio", 1000, 1000, nullptr);
    FakeStream* fakeStream = PJ_POOL_ZALLOC_T(pool, FakeStream);
    fakeStream->param = *param;
    fakeStream->pool = pool;
    fakeStream->base.op = &g_streamOp;
    *stream = &fakeStream->base;
    return PJ_SUCCESS;
}

pjmedia_aud_dev_factory_op g_factoryOp = {&FactoryInit,   &FactoryDestroy,       &FactoryCount,
                                          &FactoryInfo,   &FactoryDefaultParam,  &FactoryCreateStream,
                                          &FactoryRefresh};

pjmedia_aud_dev_factory* CreateFactory(pj_pool_factory* pf) {
    FakeFactory* fake = new FakeFactory();
    fake->pf = pf;
    fake->base.op = &g_factoryOp;
    return &fake->base;
}

// Põe o driver dos testes no PJSIP do motor (depois do Create) com os dispositivos, na ordem; o Phone tem de ter
// sido criado com o som do sistema (nullAudio false). Os dispositivos saem junto com o motor.
class FakeSound {
public:
    explicit FakeSound(const std::vector<FakeDevice>& devices) {
        {
            std::lock_guard<std::mutex> lock(g_soundMutex);
            g_fakeDevices = devices;
            g_openedMicrophones.clear();
        }
        if (!pj::Endpoint::instance().libIsThreadRegistered()) pj::Endpoint::instance().libRegisterThread("test");
        REQUIRE(pjmedia_aud_register_factory(&CreateFactory) == PJ_SUCCESS);
    }

    // O erro que abrir o dispositivo name devolve daqui em diante (0: abre).
    void SetError(const std::string& name, int error) {
        std::lock_guard<std::mutex> lock(g_soundMutex);
        for (FakeDevice& device : g_fakeDevices) {
            if (device.name == name) device.openError = error;
        }
    }

    std::vector<std::string> Opened() const {
        std::lock_guard<std::mutex> lock(g_soundMutex);
        return g_openedMicrophones;
    }
};

void UseSystemSound(EngineConfig& config) {
    config.nullAudio = false;
    config.tryOtherMicrophones = true;   // o Windows liga; o motor sem a opcao segue o caminho de antes
}

// O som do sistema, sem a opcao de tentar os outros microfones (o Android).
void UseSystemSoundOldPath(EngineConfig& config) { config.nullAudio = false; }

// Três microfones (o primeiro não abre) e um alto-falante.
std::vector<FakeDevice> Devices(int firstError = kInputInvalidParam, int secondError = 0, int speakerError = 0) {
    return {{"Test Mic 1", true, firstError},
            {"Test Mic 2", true, secondError},
            {"Test Mic 3", true, 0},
            {"Test Speaker", false, speakerError}};
}

int IdOf(const std::vector<AudioDevice>& devices, const std::string& name) {
    for (const AudioDevice& device : devices) {
        if (device.name == name) return device.id;
    }
    FAIL("dispositivo de teste sem id: " << name);
    return -1;
}

// Quantas linhas do log do motor têm todas as partes.
bool LogHasLine(const RecordingListener& listener, const std::vector<std::string>& parts) {
    const std::string log = listener.LogTail();
    size_t start = 0;
    while (start < log.size()) {
        size_t end = log.find('\n', start);
        if (end == std::string::npos) end = log.size();
        const std::string line = log.substr(start, end - start);
        bool all = true;
        for (const std::string& part : parts) all = all && line.find(part) != std::string::npos;
        if (all) return true;
        start = end + 1;
    }
    return false;
}

int ActiveCaptureDev() { return pj::Endpoint::instance().audDevManager().getCaptureDev(); }
int ActivePlaybackDev() { return pj::Endpoint::instance().audDevManager().getPlaybackDev(); }
bool SoundIsOpen() { return pj::Endpoint::instance().audDevManager().sndIsActive(); }

// Uma pausa curta para um aviso que não devia vir (os avisos saem pela fila dos eventos, quase na hora).
void LetEventsArrive() { std::this_thread::sleep_for(std::chrono::milliseconds(300)); }

}  // namespace

TEST_CASE("a call goes out on the next microphone when the chosen one does not open") {
    Phone phone(Transport::Udp, nullptr, UseSystemSound);
    INFO(phone.listener.CallsText());
    INFO(phone.listener.LogTail());
    FakeSound sound(Devices());
    const std::vector<AudioDevice> devices = phone.engine->AudioDevices();
    REQUIRE(phone.engine->SetAudioDevices(IdOf(devices, "Test Mic 1"), IdOf(devices, "Test Speaker")));

    const int id = phone.Dial("2002");

    CHECK(phone.engine->HasCall());
    CHECK(sound.Opened() == std::vector<std::string>{"Test Mic 2"});
    CHECK(LogHasLine(phone.listener, {"Test Mic 1", "Test Mic 2"}));
    LetEventsArrive();
    CHECK(phone.listener.MicrophoneProblems() == 0);
    CHECK(phone.engine->Hangup(id));
}

TEST_CASE("no microphone opens: the call does not go out and OnMicrophoneProblem comes once") {
    Phone phone(Transport::Udp, nullptr, UseSystemSound);
    INFO(phone.listener.CallsText());
    INFO(phone.listener.LogTail());
    FakeSound sound(Devices(kInputInvalidParam, kInputInvalidParam));
    sound.SetError("Test Mic 3", kInputInvalidParam);
    const std::vector<AudioDevice> devices = phone.engine->AudioDevices();
    const int chosen = IdOf(devices, "Test Mic 1");
    REQUIRE(phone.engine->SetAudioDevices(chosen, IdOf(devices, "Test Speaker")));

    CHECK(phone.engine->MakeCall("2002") == -1);

    CHECK(phone_test::WaitUntil([&] { return phone.listener.MicrophoneProblems() == 1; }, kWaitSeconds));
    LetEventsArrive();
    CHECK(phone.listener.MicrophoneProblems() == 1);
    CHECK_FALSE(phone.engine->HasCall());
    CHECK(sound.Opened().empty());
    // Nada abriu: a escolha da pessoa volta na hora, e a ligação seguinte tenta do começo.
    CHECK(ActiveCaptureDev() == chosen);
    sound.SetError("Test Mic 1", 0);
    const int id = phone.Dial("2002");
    CHECK(sound.Opened() == std::vector<std::string>{"Test Mic 1"});
    CHECK(phone.engine->Hangup(id));
}

TEST_CASE("answering tries the other microphones too") {
    SUBCASE("the next microphone opens") {
        Phone phone(Transport::Udp, nullptr, UseSystemSound);
        INFO(phone.listener.CallsText());
        INFO(phone.listener.LogTail());
        FakeSound sound(Devices());
        const std::vector<AudioDevice> devices = phone.engine->AudioDevices();
        REQUIRE(phone.engine->SetAudioDevices(IdOf(devices, "Test Mic 1"), IdOf(devices, "Test Speaker")));

        const int id = phone.Ring();
        REQUIRE(phone.engine->Answer(id));
        CHECK(phone.WaitState(id, CallState::Confirmed));
        CHECK(sound.Opened() == std::vector<std::string>{"Test Mic 2"});
        CHECK(LogHasLine(phone.listener, {"Test Mic 1", "Test Mic 2"}));
        LetEventsArrive();
        CHECK(phone.listener.MicrophoneProblems() == 0);
    }
    SUBCASE("no microphone opens: the call is not answered") {
        Phone phone(Transport::Udp, nullptr, UseSystemSound);
        INFO(phone.listener.CallsText());
        INFO(phone.listener.LogTail());
        FakeSound sound(Devices(kInputInvalidParam, kInputInvalidParam));
        sound.SetError("Test Mic 3", kInputInvalidParam);
        const std::vector<AudioDevice> devices = phone.engine->AudioDevices();
        REQUIRE(phone.engine->SetAudioDevices(IdOf(devices, "Test Mic 1"), IdOf(devices, "Test Speaker")));

        const int id = phone.Ring();
        CHECK_FALSE(phone.engine->Answer(id));

        CHECK(phone_test::WaitUntil([&] { return phone.listener.MicrophoneProblems() == 1; }, kWaitSeconds));
        LetEventsArrive();
        CHECK(phone.listener.MicrophoneProblems() == 1);
        CHECK_FALSE(phone.registrar.LogHas("inv-out 2001 200"));   // nenhum 200: ninguém atendeu mudo
        // A ligação segue tocando: com o microfone de volta, atender dá certo.
        sound.SetError("Test Mic 1", 0);
        CHECK(phone.engine->Answer(id));
        CHECK(phone.WaitState(id, CallState::Confirmed));
    }
}

TEST_CASE("the next call starts from the person's choice") {
    Phone phone(Transport::Udp, nullptr, UseSystemSound);
    INFO(phone.listener.CallsText());
    INFO(phone.listener.LogTail());
    FakeSound sound(Devices());
    const std::vector<AudioDevice> devices = phone.engine->AudioDevices();
    const int chosen = IdOf(devices, "Test Mic 1");
    const int speaker = IdOf(devices, "Test Speaker");
    REQUIRE(phone.engine->SetAudioDevices(chosen, speaker));

    const int first = phone.Dial("2002");
    REQUIRE(sound.Opened() == std::vector<std::string>{"Test Mic 2"});
    REQUIRE(phone.engine->Hangup(first));
    REQUIRE(phone.WaitState(first, CallState::Disconnected));

    // Com a ligação acabada e o som fechado pelo PJSIP, a escolha da pessoa volta sozinha.
    CHECK(phone_test::WaitUntil([&] { return !SoundIsOpen() && ActiveCaptureDev() == chosen; }, kWaitSeconds));
    CHECK(ActivePlaybackDev() == speaker);

    // E a ligação seguinte começa por ela: com o microfone escolhido de volta, é ele que abre.
    sound.SetError("Test Mic 1", 0);
    const int second = phone.Dial("2002");
    CHECK(sound.Opened() == std::vector<std::string>{"Test Mic 2", "Test Mic 1"});
    CHECK(ActiveCaptureDev() == chosen);
    CHECK(phone.engine->Hangup(second));
}

TEST_CASE("a call on the fallback microphone keeps its sound when the app reapplies the choice") {
    Phone phone(Transport::Udp, nullptr, UseSystemSound);
    INFO(phone.listener.CallsText());
    INFO(phone.listener.LogTail());
    FakeSound sound(Devices());
    const std::vector<AudioDevice> devices = phone.engine->AudioDevices();
    const int chosen = IdOf(devices, "Test Mic 1");
    const int fallback = IdOf(devices, "Test Mic 2");
    const int speaker = IdOf(devices, "Test Speaker");
    REQUIRE(phone.engine->SetAudioDevices(chosen, speaker));
    const int id = phone.Dial("2002");
    REQUIRE(ActiveCaptureDev() == fallback);

    // O que o app faz ao salvar as configuracoes e quando o Windows avisa de um dispositivo novo.
    phone.engine->RefreshAudioDevices();   // reabre o som, no microfone da ligacao
    const size_t openedBefore = sound.Opened().size();
    CHECK(phone.engine->SetAudioDevices(chosen, speaker));

    CHECK(SoundIsOpen());
    CHECK(ActiveCaptureDev() == fallback);
    CHECK(sound.Opened().size() == openedBefore);   // a mesma escolha nao reabre o som
    CHECK(sound.Opened().back() == "Test Mic 2");
    CHECK_FALSE(LogHasLine(phone.listener, {"escolha dos dispositivos de som"}));
    LetEventsArrive();
    CHECK(phone.listener.MicrophoneProblems() == 0);

    // A escolha segue valendo: volta quando o som fecha, depois da ligacao.
    REQUIRE(phone.engine->Hangup(id));
    CHECK(phone_test::WaitUntil([&] { return !SoundIsOpen() && ActiveCaptureDev() == chosen; }, kWaitSeconds));
}

TEST_CASE("picking another microphone during a call on the fallback microphone tries it, then the others") {
    Phone phone(Transport::Udp, nullptr, UseSystemSound);
    INFO(phone.listener.CallsText());
    INFO(phone.listener.LogTail());
    FakeSound sound(Devices());
    sound.SetError("Test Mic 3", kInputInvalidParam);
    const std::vector<AudioDevice> devices = phone.engine->AudioDevices();
    const int speaker = IdOf(devices, "Test Speaker");
    REQUIRE(phone.engine->SetAudioDevices(IdOf(devices, "Test Mic 1"), speaker));
    const int id = phone.Dial("2002");
    REQUIRE(ActiveCaptureDev() == IdOf(devices, "Test Mic 2"));

    // Um que nao abre: a ligacao fica num que abre, e o som segue aberto.
    CHECK(phone.engine->SetAudioDevices(IdOf(devices, "Test Mic 3"), speaker));
    CHECK(SoundIsOpen());
    CHECK(ActiveCaptureDev() == IdOf(devices, "Test Mic 2"));
    LetEventsArrive();
    CHECK(phone.listener.MicrophoneProblems() == 0);

    // Um que abre (o primeiro, que voltou a funcionar): a ligacao passa para ele, e ele e a escolha.
    sound.SetError("Test Mic 1", 0);
    CHECK(phone.engine->SetAudioDevices(IdOf(devices, "Test Mic 1"), speaker));
    CHECK(SoundIsOpen());
    CHECK(ActiveCaptureDev() == IdOf(devices, "Test Mic 1"));
    REQUIRE(phone.engine->Hangup(id));
    CHECK(phone_test::WaitUntil([&] { return !SoundIsOpen(); }, kWaitSeconds));
    CHECK(ActiveCaptureDev() == IdOf(devices, "Test Mic 1"));
}

TEST_CASE("answering a call that has ended opens no sound") {
    Phone phone(Transport::Udp, nullptr, UseSystemSound);
    INFO(phone.listener.CallsText());
    INFO(phone.listener.LogTail());
    FakeSound sound(Devices(0));
    const std::vector<AudioDevice> devices = phone.engine->AudioDevices();
    REQUIRE(phone.engine->SetAudioDevices(IdOf(devices, "Test Mic 1"), IdOf(devices, "Test Speaker")));
    const int id = phone.Ring();
    REQUIRE(phone.registrar.Control("HANGUP 2001") == phone_test::Lines{"OK"});
    REQUIRE(phone.WaitState(id, CallState::Disconnected));

    CHECK_FALSE(phone.engine->Answer(id));

    CHECK_FALSE(SoundIsOpen());   // o microfone nao fica aberto sem ligacao (o Windows o mostraria em uso)
    CHECK(sound.Opened().empty());
    LetEventsArrive();
    CHECK(phone.listener.MicrophoneProblems() == 0);
}

TEST_CASE("a speaker that does not open says nothing about the microphone") {
    Phone phone(Transport::Udp, nullptr, UseSystemSound);
    INFO(phone.listener.CallsText());
    INFO(phone.listener.LogTail());
    FakeSound sound(Devices(0, 0, kOutputInvalidParam));
    const std::vector<AudioDevice> devices = phone.engine->AudioDevices();
    REQUIRE(phone.engine->SetAudioDevices(IdOf(devices, "Test Mic 1"), IdOf(devices, "Test Speaker")));

    CHECK(phone.engine->MakeCall("2002") == -1);   // como antes: a ligação não sai

    LetEventsArrive();
    CHECK(phone.listener.MicrophoneProblems() == 0);
    CHECK(sound.Opened().empty());
    CHECK_FALSE(LogHasLine(phone.listener, {"Test Mic 2"}));   // nenhum outro microfone foi tentado (nem citado)
}

TEST_CASE("the default speaker stays the default playback device") {
    Phone phone(Transport::Udp, nullptr, UseSystemSound);
    INFO(phone.listener.LogTail());
    FakeSound sound(Devices());

    CHECK(phone.engine->SetAudioDevices(-1, -1));
    CHECK(ActiveCaptureDev() == PJMEDIA_AUD_DEFAULT_CAPTURE_DEV);
    CHECK(ActivePlaybackDev() == PJMEDIA_AUD_DEFAULT_PLAYBACK_DEV);

    phone.engine->RefreshAudioDevices();
    CHECK(ActiveCaptureDev() == PJMEDIA_AUD_DEFAULT_CAPTURE_DEV);
    CHECK(ActivePlaybackDev() == PJMEDIA_AUD_DEFAULT_PLAYBACK_DEV);
}

TEST_CASE("a PC with no microphone at all gets the notice, on dial and on answer") {
    Phone phone(Transport::Udp, nullptr, UseSystemSound);
    INFO(phone.listener.CallsText());
    INFO(phone.listener.LogTail());
    FakeSound sound({{"Test Speaker", false, 0}});

    SUBCASE("dial") {
        CHECK(phone.engine->MakeCall("2002") == -1);
        CHECK(phone_test::WaitUntil([&] { return phone.listener.MicrophoneProblems() == 1; }, kWaitSeconds));
        LetEventsArrive();
        CHECK(phone.listener.MicrophoneProblems() == 1);
        CHECK_FALSE(phone.engine->HasCall());
        CHECK(LogHasLine(phone.listener, {"nenhum microfone abriu"}));
    }
    SUBCASE("answer") {
        const int id = phone.Ring();
        CHECK_FALSE(phone.engine->Answer(id));
        CHECK(phone_test::WaitUntil([&] { return phone.listener.MicrophoneProblems() == 1; }, kWaitSeconds));
        LetEventsArrive();
        CHECK(phone.listener.MicrophoneProblems() == 1);
        CHECK_FALSE(phone.registrar.LogHas("inv-out 2001 200"));   // nenhum 200 sem som
    }
}

TEST_CASE("without tryOtherMicrophones the engine keeps the old path") {
    Phone phone(Transport::Udp, nullptr, UseSystemSoundOldPath);
    INFO(phone.listener.CallsText());
    INFO(phone.listener.LogTail());
    FakeSound sound(Devices());
    const std::vector<AudioDevice> devices = phone.engine->AudioDevices();
    REQUIRE(phone.engine->SetAudioDevices(IdOf(devices, "Test Mic 1"), IdOf(devices, "Test Speaker")));

    SUBCASE("answer: the 200 goes out at once, with no sound probe, as before") {
        const int id = phone.Ring();
        CHECK(phone.engine->Answer(id));   // antes: o motor atendia sem abrir o som (que abre depois, na midia)
        CHECK(phone.WaitState(id, CallState::Confirmed));
        CHECK(phone.registrar.LogHas("inv-out 2001 200"));
    }
    SUBCASE("dial: the refused microphone fails the call and nothing else is tried") {
        CHECK(phone.engine->MakeCall("2002") == -1);
    }
    LetEventsArrive();
    CHECK(phone.listener.MicrophoneProblems() == 0);
    CHECK(sound.Opened().empty());                                       // nenhum outro microfone abriu
    CHECK_FALSE(LogHasLine(phone.listener, {"esta ligacao usa"}));       // nem houve troca
    CHECK_FALSE(LogHasLine(phone.listener, {"microfone escolhido de volta"}));   // nem o temporizador da volta
}
