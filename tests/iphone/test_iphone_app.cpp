// O app do iPhone em C++ (starsonic/iphone/IPhoneApp): o nucleo no modo iPhone com o motor de verdade (o baresip, sem
// som), o disco de verdade numa pasta temporaria e o registrador falso (tests/smoke/fake_registrar.py). O cifrador e o
// de brinquedo dos testes do nucleo (o HexCipher): no iPhone, o do Keychain.
#include "doctest/doctest.h"

#include <chrono>
#include <functional>
#include <mutex>
#include <string>
#include <thread>
#include <vector>

#include "IPhoneApp.h"
#include "desktop/desktop_fixture.h"
#include "iphone_fixture.h"
#include "phone/registrar_fixture.h"

using iphone_test::ReadAll;
using iphone_test::TempFolder;
using iphone_test::WaitUntil;
using phone_test::FakeRegistrar;
using starsonic::IPhoneApp;
using starsonic::IPhoneAppConfig;

namespace {

const char kSenhaDeTeste[] = "senha-de-teste-iphone";

// O branding/perfil.ini (o mesmo que vai no app, sem STUN) com a porta do registrador falso.
std::string ProfileFor(int port) {
    std::string text = ReadAll(STARSONIC_REPO_DIR "/branding/perfil.ini");
    const std::string from = "porta=5060";
    const size_t at = text.find(from);
    REQUIRE(at != std::string::npos);
    text.replace(at, from.size(), "porta=" + std::to_string(port));
    return text;
}

// O que o nucleo manda a pagina (o hooks.post), de qualquer thread.
class Posts {
public:
    void Add(const std::string& text) {
        std::lock_guard<std::mutex> lock(mutex_);
        items_.push_back(text);
    }
    std::vector<std::string> All() {
        std::lock_guard<std::mutex> lock(mutex_);
        return items_;
    }
    void Clear() {
        std::lock_guard<std::mutex> lock(mutex_);
        items_.clear();
    }
    bool Has(const std::string& text) {
        for (const std::string& item : All()) {
            if (item == text) return true;
        }
        return false;
    }

private:
    std::mutex mutex_;
    std::vector<std::string> items_;
};

// Espera um estado ({"type":"state"}) que case; *found fica com o state dele.
bool WaitForState(Posts& posts, const std::function<bool(const json&)>& match, int ms, json* found = nullptr) {
    return WaitUntil(
        [&] {
            for (const std::string& text : posts.All()) {
                const json message = json::parse(text, nullptr, false);
                if (message.is_discarded() || message.value("type", "") != "state") continue;
                if (match(message["state"])) {
                    if (found) *found = message["state"];
                    return true;
                }
            }
            return false;
        },
        ms);
}

bool Connected(const json& state) { return state["conta"].is_object() && state["conta"]["status"] == "conectado"; }

std::string LoginCommand() {
    return json{{"v", 1},          {"cmd", "login"}, {"servidor", "127.0.0.1"}, {"protocolo", "udp"},
                {"ramal", "2001"}, {"senha", kSenhaDeTeste}, {"nome", ""}}
        .dump();
}

int Accepted(const FakeRegistrar& registrar) {
    const std::vector<std::string> answer = registrar.Control("REGISTERS 2001");
    return answer.empty() ? -1 : std::stoi(answer[0]);
}

// A pasta, o cifrador e o que a pagina recebe; Make monta um IPhoneApp nela (de novo, depois de um Shutdown).
struct Rig {
    TempFolder folder;
    HexCipher cipher;
    Posts posts;
    std::mutex addressesMutex;
    std::vector<std::string> addresses{"en0 10.0.0.2"};

    std::unique_ptr<IPhoneApp> Make(const std::string& profile, std::string* error = nullptr) {
        IPhoneAppConfig config;
        config.dataFolder = folder.Path();
        config.profileText = profile;
        config.version = "9.8.7";
        config.deviceName = "iPhone de teste";
        config.nullAudio = true;
        config.localAddresses = [this] {
            std::lock_guard<std::mutex> lock(addressesMutex);
            return addresses;
        };
        starsonic::DesktopHooks hooks;
        hooks.post = [this](const std::string& text) { posts.Add(text); };
        std::string ignored;
        return IPhoneApp::Create(config, hooks, cipher, error ? error : &ignored);
    }
    void SetAddresses(std::vector<std::string> next) {
        std::lock_guard<std::mutex> lock(addressesMutex);
        addresses = std::move(next);
    }
};

// Um app registrado no registrador falso: o Create, o Start, o ready e o Entrar.
std::unique_ptr<IPhoneApp> LoggedIn(Rig& rig, const FakeRegistrar& registrar, json* state = nullptr) {
    std::unique_ptr<IPhoneApp> app = rig.Make(ProfileFor(registrar.port()));
    REQUIRE(app != nullptr);
    app->Start();
    app->HandleCommand(R"({"v":1,"cmd":"ready"})");
    app->HandleCommand(LoginCommand());
    REQUIRE(WaitForState(rig.posts, Connected, 10000, state));
    return app;
}

}  // namespace

TEST_CASE("IPhoneApp refuses a profile that does not parse") {
    Rig rig;
    std::string error;
    std::unique_ptr<IPhoneApp> app = rig.Make("[conta]\nporta=abc\n", &error);
    CHECK(app == nullptr);
    CHECK(error.rfind("perfil invalido (linha ", 0) == 0);
    CHECK(ReadAll(rig.folder.File("diagnostico.log")).find("perfil invalido (linha ") != std::string::npos);
}

TEST_CASE("IPhoneApp answers ready with the iPhone state, the version and the device name") {
    FakeRegistrar registrar(kSenhaDeTeste);
    Rig rig;
    std::unique_ptr<IPhoneApp> app = rig.Make(ProfileFor(registrar.port()));
    REQUIRE(app != nullptr);
    app->Start();
    app->HandleCommand(R"({"v":1,"cmd":"ready"})");
    CHECK(WaitForState(
        rig.posts,
        [](const json& state) {
            return state["plataforma"] == "ios" && state["tela"] == "entrar" && state["versao"] == "9.8.7" &&
                   state["chat"]["computador"] == "iPhone de teste";
        },
        10000));
    CHECK(app->DiagnosticsPath() == rig.folder.File("diagnostico.log"));
    CHECK(ReadAll(app->DiagnosticsPath()).find("Starsonic Phone iOS 9.8.7 abrindo") != std::string::npos);
}

TEST_CASE("IPhoneApp logs in, registers with the iPhone user agent and keeps the password sealed") {
    FakeRegistrar registrar(kSenhaDeTeste);
    Rig rig;
    std::unique_ptr<IPhoneApp> app = LoggedIn(rig, registrar);
    CHECK(registrar.UserAgent() == "Starsonic Phone iOS/9.8.7");
    const std::string accounts = ReadAll(rig.folder.File("contas.json"));
    CHECK(accounts.find("enc:") != std::string::npos);
    CHECK(accounts.find(kSenhaDeTeste) == std::string::npos);
    app->Shutdown();
    const std::string diagnostics = ReadAll(rig.folder.File("diagnostico.log"));
    CHECK(diagnostics.find("REGISTER") != std::string::npos);
    CHECK(diagnostics.find(kSenhaDeTeste) == std::string::npos);
}

TEST_CASE("IPhoneApp opens again with the saved account and registers without asking the password") {
    FakeRegistrar registrar(kSenhaDeTeste);
    Rig rig;
    {
        std::unique_ptr<IPhoneApp> first = LoggedIn(rig, registrar);
        first->Shutdown();
    }
    rig.posts.Clear();   // a pagina nova; a pasta e o cifrador sao os do primeiro
    std::unique_ptr<IPhoneApp> second = rig.Make(ProfileFor(registrar.port()));
    REQUIRE(second != nullptr);
    second->Start();
    second->HandleCommand(R"({"v":1,"cmd":"ready"})");
    CHECK(WaitForState(
        rig.posts, [](const json& state) { return Connected(state) && state["entrar"]["pedeSenha"] == false; },
        10000));
}

TEST_CASE("IPhoneApp Sair goes back to Entrar") {
    FakeRegistrar registrar(kSenhaDeTeste);
    Rig rig;
    json state;
    std::unique_ptr<IPhoneApp> app = LoggedIn(rig, registrar, &state);
    const std::string id = state["conta"]["id"];
    app->HandleCommand(json{{"v", 1}, {"cmd", "removeAccount"}, {"contaId", id}}.dump());
    CHECK(WaitForState(
        rig.posts, [](const json& next) { return next["tela"] == "entrar" && next["conta"].is_null(); }, 10000));
}

TEST_CASE("IPhoneApp shows no internet on an unusable path and registers again when it comes back") {
    FakeRegistrar registrar(kSenhaDeTeste);
    Rig rig;
    std::unique_ptr<IPhoneApp> app = LoggedIn(rig, registrar);
    app->SetNetworkPath(true);   // o primeiro caminho: so guarda os enderecos
    app->SetNetworkPath(false);
    CHECK(WaitForState(
        rig.posts, [](const json& state) { return state["conta"].is_object() && state["conta"]["internet"] == false; },
        5000));
    const int before = Accepted(registrar);
    app->SetNetworkPath(true);   // os mesmos enderecos: a volta registra de novo assim mesmo
    CHECK(WaitUntil([&] { return Accepted(registrar) > before; }, 5000));
    json last;
    CHECK(WaitUntil(
        [&] {
            json state;
            // o ultimo estado mandado e o que vale
            const std::vector<std::string> all = rig.posts.All();
            for (auto it = all.rbegin(); it != all.rend(); ++it) {
                const json message = json::parse(*it, nullptr, false);
                if (message.is_discarded() || message.value("type", "") != "state") continue;
                last = message["state"];
                return last["conta"].is_object() && last["conta"]["internet"] == true && Connected(last);
            }
            return false;
        },
        5000));
}

// O ultimo estado mandado (o que vale agora).
json LastState(Posts& posts) {
    const std::vector<std::string> all = posts.All();
    for (auto it = all.rbegin(); it != all.rend(); ++it) {
        const json message = json::parse(*it, nullptr, false);
        if (!message.is_discarded() && message.value("type", "") == "state") return message["state"];
    }
    return json();
}

// Uma ligacao do registrador (o RING), tocando no telefone.
void Ringing(Rig& rig, const FakeRegistrar& registrar) {
    REQUIRE(registrar.Control("RING 2001") == std::vector<std::string>{"OK"});
    REQUIRE(WaitUntil([&] { return LastState(rig.posts)["ligacao"].is_object(); }, 10000));
}

// O registrador desiste da ligacao (o CANCEL), e o telefone fica sem ligacao.
void HungUp(Rig& rig, const FakeRegistrar& registrar) {
    REQUIRE(registrar.Control("HANGUP 2001") == std::vector<std::string>{"OK"});
    REQUIRE(WaitUntil([&] { return LastState(rig.posts)["ligacao"].is_null(); }, 10000));
}

TEST_CASE("IPhoneApp registers again on every usable path update when no call is up") {
    FakeRegistrar registrar(kSenhaDeTeste);
    Rig rig;
    std::unique_ptr<IPhoneApp> app = LoggedIn(rig, registrar);
    int before = Accepted(registrar);
    REQUIRE(before >= 1);
    app->SetNetworkPath(true);   // o primeiro caminho: o motor acabou de ler os enderecos ao subir
    std::this_thread::sleep_for(std::chrono::seconds(1));
    CHECK(Accepted(registrar) == before);
    app->SetNetworkPath(true);   // os mesmos enderecos: o DNS da rede nova pode ter chegado so agora (15.10, item 3)
    CHECK(WaitUntil([&] { return Accepted(registrar) > before; }, 5000));
    before = Accepted(registrar);
    rig.SetAddresses({"pdp_ip0 10.1.0.3"});
    app->SetNetworkPath(true);   // o 4G no lugar do Wi-Fi
    CHECK(WaitUntil([&] { return Accepted(registrar) > before; }, 5000));
}

TEST_CASE("IPhoneApp keeps the transports on a path update with the same addresses during a call") {
    FakeRegistrar registrar(kSenhaDeTeste);
    Rig rig;
    std::unique_ptr<IPhoneApp> app = LoggedIn(rig, registrar);
    app->SetNetworkPath(true);   // o primeiro caminho
    Ringing(rig, registrar);
    const int before = Accepted(registrar);
    app->SetNetworkPath(true);   // os mesmos enderecos, com a ligacao tocando
    std::this_thread::sleep_for(std::chrono::seconds(1));
    CHECK(Accepted(registrar) == before);
    HungUp(rig, registrar);
    app->SetNetworkPath(true);   // sem a ligacao, o mesmo aviso registra de novo
    CHECK(WaitUntil([&] { return Accepted(registrar) > before; }, 5000));
}

TEST_CASE("IPhoneApp registers again when it returns from the background, but not during a call") {
    FakeRegistrar registrar(kSenhaDeTeste);
    Rig rig;
    std::unique_ptr<IPhoneApp> app = LoggedIn(rig, registrar);
    app->SetNetworkPath(true);   // o primeiro caminho
    int before = Accepted(registrar);
    app->ReturnToForeground();   // o iOS pode ter deixado o socket do motor sem uso enquanto o app dormia
    CHECK(WaitUntil([&] { return Accepted(registrar) > before; }, 5000));
    Ringing(rig, registrar);
    before = Accepted(registrar);
    app->ReturnToForeground();
    std::this_thread::sleep_for(std::chrono::seconds(1));
    CHECK(Accepted(registrar) == before);
    HungUp(rig, registrar);
}

TEST_CASE("IPhoneApp tells the page when it is in front") {
    FakeRegistrar registrar(kSenhaDeTeste);
    Rig rig;
    std::unique_ptr<IPhoneApp> app = rig.Make(ProfileFor(registrar.port()));
    REQUIRE(app != nullptr);
    app->Start();
    app->SetInFront(true);
    CHECK(WaitUntil([&] { return rig.posts.Has(R"({"v":1,"type":"janela","frente":true})"); }, 5000));
}

TEST_CASE("IPhoneApp Shutdown can run twice and the destructor after it") {
    FakeRegistrar registrar(kSenhaDeTeste);
    Rig rig;
    std::unique_ptr<IPhoneApp> app = rig.Make(ProfileFor(registrar.port()));
    REQUIRE(app != nullptr);
    app->Start();
    const auto start = std::chrono::steady_clock::now();
    app->Shutdown();
    app->Shutdown();
    app->ReturnToForeground();   // depois do Shutdown: nada
    app->SetNetworkPath(true);
    app.reset();
    CHECK(std::chrono::steady_clock::now() - start < std::chrono::seconds(10));
}

TEST_CASE("LocalAddresses leaves out the loopback and the link-local addresses") {
    const std::vector<std::string> addresses = starsonic::LocalAddresses();
    CHECK_FALSE(addresses.empty());
    for (const std::string& address : addresses) {
        CHECK(address.find(' ') != std::string::npos);
        CHECK(address.find(" 127.") == std::string::npos);
        CHECK(address.find(" ::1") == std::string::npos);
        CHECK(address.find(" 169.254.") == std::string::npos);
        CHECK(address.find(" fe80:") == std::string::npos);
    }
    std::vector<std::string> sorted = addresses;
    std::sort(sorted.begin(), sorted.end());
    sorted.erase(std::unique(sorted.begin(), sorted.end()), sorted.end());
    CHECK(sorted == addresses);
}
