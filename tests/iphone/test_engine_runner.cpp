// O motor do iPhone numa thread propria (starsonic/iphone/EngineRunner): o motor com o baresip de verdade, sem som,
// contra o registrador falso (tests/smoke/fake_registrar.py).
#include "doctest/doctest.h"

#include <chrono>
#include <mutex>
#include <string>
#include <vector>

#include "EngineRunner.h"
#include "iphone_fixture.h"
#include "phone/engine_fixture.h"

using phone_test::FakeRegistrar;
using phone_test::RecordingListener;
using phone_test::Registers;   // o REGISTERS 2001 do registrador
using phone_test::RegistrationEvent;
using starsonic::EngineConfig;
using starsonic::EngineListener;
using starsonic::EngineRunner;
using starsonic::SipEngine;
using starsonic::Transport;

namespace {

const char kSenhaDeTeste[] = "senha-de-teste";
const wchar_t kSenhaDeTesteW[] = L"senha-de-teste";

EngineConfig ConfigFor(int port) {
    EngineConfig config;
    config.userAgent = "Starsonic Phone iOS/0.0.0-teste";
    config.profile = phone_test::LoadProfile(port);
    config.nullAudio = true;
    return config;
}

// As linhas do diagnostico, de qualquer thread.
struct Lines {
    std::mutex mutex;
    std::vector<std::string> lines;
    EngineRunner::LogFunction Sink() {
        return [this](const std::string& line) {
            std::lock_guard<std::mutex> lock(mutex);
            lines.push_back(line);
        };
    }
    bool Has(const std::string& part) {
        std::lock_guard<std::mutex> lock(mutex);
        for (const std::string& line : lines) {
            if (line.find(part) != std::string::npos) return true;
        }
        return false;
    }
};

bool Registered(RecordingListener& listener, int id) {
    return listener.WaitFor(
        [id](const std::vector<RegistrationEvent>& events) {
            for (const RegistrationEvent& event : events) {
                if (event.code == 200 && event.active && event.accountId == id) return true;
            }
            return false;
        },
        5);
}

size_t EventCount(const RecordingListener& listener) { return listener.Registrations().size() + listener.Calls().size(); }

long long ElapsedMs(std::chrono::steady_clock::time_point since) {
    return std::chrono::duration_cast<std::chrono::milliseconds>(std::chrono::steady_clock::now() - since).count();
}

}  // namespace

TEST_CASE("EngineRunner creates the engine on its own thread and SetAccount waits for it") {
    FakeRegistrar registrar(kSenhaDeTeste);
    RecordingListener listener;
    Lines log;
    EngineRunner runner(ConfigFor(registrar.port()), log.Sink());
    runner.SetListener(&listener);
    runner.Start();
    const int id = runner.SetAccount(phone_test::Input(Transport::Udp, L"2001", kSenhaDeTesteW));
    CHECK(id > 0);
    CHECK(Registered(listener, id));
    CHECK(log.Has("motor pronto: Starsonic Phone iOS/0.0.0-teste"));
    runner.Stop();
}

TEST_CASE("EngineRunner answers CallCount and the video calls without waiting and without an engine") {
    Lines log;
    EngineRunner runner(ConfigFor(5060), log.Sink());
    const auto start = std::chrono::steady_clock::now();
    CHECK(runner.CallCount() == 0);
    CHECK(runner.VideoDevices().empty());
    CHECK_FALSE(runner.SetCaptureDevice("x"));
    CHECK_FALSE(runner.StartCameraTest());
    CHECK_FALSE(runner.SetCamera(1, true));
    runner.StopCameraTest();
    runner.RefreshVideoDevices();
    CHECK(ElapsedMs(start) < 100);
}

TEST_CASE("EngineRunner gives the failure value of each call when the engine cannot be created") {
    Lines log;
    EngineRunner runner(ConfigFor(5060), log.Sink(),
                        [](const EngineConfig&, EngineListener*, std::string* error) -> std::unique_ptr<SipEngine> {
                            *error = "sem rede de teste";
                            return nullptr;
                        });
    runner.Start();
    CHECK(runner.MakeCall("2002", false) == -1);
    CHECK(runner.RoomAdd("2002") == -1);
    CHECK(runner.SetAccount(phone_test::Input(Transport::Udp, L"2001", kSenhaDeTesteW)) == 0);
    CHECK_FALSE(runner.Answer(1, false));
    CHECK(runner.AudioDevices().empty());
    CHECK(runner.CallCount() == 0);
    CHECK(log.Has("o motor nao abriu: sem rede de teste"));
    runner.Stop();
}

TEST_CASE("EngineRunner HandleIpChange registers again") {
    FakeRegistrar registrar(kSenhaDeTeste);
    RecordingListener listener;
    Lines log;
    EngineRunner runner(ConfigFor(registrar.port()), log.Sink());
    runner.SetListener(&listener);
    runner.Start();
    const int id = runner.SetAccount(phone_test::Input(Transport::Udp, L"2001", kSenhaDeTesteW));
    REQUIRE(Registered(listener, id));
    const int before = Registers(registrar);
    REQUIRE(before >= 1);
    runner.HandleIpChange();
    CHECK(iphone_test::WaitUntil([&] { return Registers(registrar) > before; }, 5000));
    runner.Stop();
}

TEST_CASE("EngineRunner Stop right after Start waits for the creation and returns") {
    Lines log;
    EngineRunner runner(ConfigFor(5060), log.Sink());
    const auto start = std::chrono::steady_clock::now();
    runner.Start();
    runner.Stop();
    CHECK(ElapsedMs(start) < 5000);
    CHECK(runner.CallCount() == 0);
}

TEST_CASE("EngineRunner delivers no event after Stop, and a second Stop does nothing") {
    FakeRegistrar registrar(kSenhaDeTeste);
    RecordingListener listener;
    Lines log;
    EngineRunner runner(ConfigFor(registrar.port()), log.Sink());
    runner.SetListener(&listener);
    runner.Start();
    const int id = runner.SetAccount(phone_test::Input(Transport::Udp, L"2001", kSenhaDeTesteW));
    REQUIRE(Registered(listener, id));
    runner.Stop();
    const size_t after = EventCount(listener);
    std::this_thread::sleep_for(std::chrono::milliseconds(500));
    CHECK(EventCount(listener) == after);
    const auto start = std::chrono::steady_clock::now();
    runner.Stop();
    CHECK(ElapsedMs(start) < 100);
    CHECK(runner.SetAccount(phone_test::Input(Transport::Udp, L"2001", kSenhaDeTesteW)) == 0);
}
