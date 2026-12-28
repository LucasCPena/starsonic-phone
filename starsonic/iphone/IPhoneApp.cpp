#include "IPhoneApp.h"

#include <arpa/inet.h>
#include <ifaddrs.h>
#include <net/if.h>
#include <netinet/in.h>
#include <sys/socket.h>

#include <algorithm>
#include <cstdint>
#include <utility>

#include "DiagFile.h"
#include "EngineRunner.h"
#include "PosixFiles.h"
#include "Profile.h"
#include "Text.h"

namespace starsonic {

std::unique_ptr<IPhoneApp> IPhoneApp::Create(IPhoneAppConfig config, DesktopHooks hooks, SecretCipher& cipher,
                                             std::string* error) {
    std::unique_ptr<IPhoneApp> app(new IPhoneApp());
    app->config_ = std::move(config);
    const IPhoneAppConfig& settings = app->config_;
    const std::string& data = settings.dataFolder;

    // O diagnostico primeiro: a linha do perfil que nao le vai para ele.
    app->diagnosticsPath_ = data + "/diagnostico.log";
    app->diag_.reset(new DiagFile(app->diagnosticsPath_));
    DiagFile* diag = app->diag_.get();
    const std::function<void(const std::string&)> hostLog = hooks.log;
    app->log_ = [diag, hostLog](const std::string& line) {
        diag->Write(line);
        if (hostLog) hostLog(line);
    };
    app->log_("Starsonic Phone iOS " + settings.version + " abrindo");

    Profile profile;
    const ParseResult parsed = ParseProfile(Utf8ToWide(StripUtf8Bom(settings.profileText)), &profile);
    if (!parsed.ok) {
        const std::string message =
            "perfil invalido (linha " + std::to_string(parsed.errorLine) + "): " + WideToUtf8(parsed.errorMessage);
        app->log_(message);
        if (error) *error = message;
        return nullptr;
    }

    // O nucleo no modo iPhone, com os arquivos na pasta de dados (os da rc.7 nunca: a migracao e so do Windows).
    DesktopConfig desktop;
    desktop.platform = Platform::IPhone;
    desktop.paths.accounts = data + "/contas.json";
    desktop.paths.contacts = data + "/contatos.json";
    desktop.paths.recents = data + "/recentes.json";
    desktop.paths.settings = data + "/config.json";
    desktop.paths.atalhos = data + "/atalhos.json";
    desktop.paths.admin = data + "/admin.json";
    desktop.paths.companyList = data + "/contatos-empresa.json";
    desktop.paths.chat = data + "/chat.json";
    desktop.profile = profile;
    desktop.version = settings.version;
    desktop.computerName = settings.deviceName;

    EngineConfig engine;
    engine.userAgent = "Starsonic Phone iOS/" + settings.version;
    engine.profile = profile;
    engine.nullAudio = settings.nullAudio;

    hooks.log = app->log_;
    app->files_.reset(new PosixFiles());
    app->clock_.reset(new SystemClock());
    app->scheduler_.reset(new ThreadScheduler());
    app->engine_.reset(new EngineRunner(engine, app->log_));
    app->app_.reset(new DesktopApp(desktop, hooks, *app->engine_, *app->engine_, *app->files_, cipher, *app->clock_,
                                   *app->scheduler_));
    app->engine_->SetListener(app->app_.get());
    return app;
}

IPhoneApp::~IPhoneApp() {
    // O motor morre antes do DesktopApp, e o agendador para antes dos dois (DesktopApp.h, "Para fechar").
    if (app_) Shutdown();
}

void IPhoneApp::Start() {
    bool offline = false;
    {
        std::lock_guard<std::mutex> lock(mutex_);
        if (started_ || shutdown_) return;
        started_ = true;
        offline = usable_.has_value() && !*usable_;   // o caminho que ja nao servia antes do Start
    }
    engine_->Start();
    app_->Start();
    if (offline) app_->SetInternet(InternetState::NoNetwork);
}

void IPhoneApp::HandleCommand(const std::string& json) { app_->HandleCommand(json); }

void IPhoneApp::ReturnToForeground() {
    // Sem ligacao e com o caminho servindo (ou ainda sem nenhum aviso dele): o iOS pode ter deixado o socket do motor
    // sem uso enquanto o app dormia, e o registro pode ter vencido no servidor. Com uma ligacao, nada.
    const bool idle = engine_->CallCount() == 0;
    {
        std::lock_guard<std::mutex> lock(mutex_);
        if (shutdown_ || !started_ || usable_ == false || !idle) return;
        ++inFlight_;
    }
    log_("rede: o app voltou para a frente; os transportes do motor sao refeitos");
    engine_->HandleIpChange();
    std::lock_guard<std::mutex> lock(mutex_);
    if (--inFlight_ == 0) idle_.notify_all();
}

void IPhoneApp::SetNetworkPath(bool usable) {
    std::vector<std::string> current;
    if (usable) current = config_.localAddresses ? config_.localAddresses() : LocalAddresses();
    // Sem ligacao, refazer os transportes nao derruba nada (CallCount nunca espera pelo motor).
    const bool idle = usable && engine_->CallCount() == 0;
    bool offline = false;
    bool online = false;
    bool ipChange = false;
    bool sameAddresses = false;
    {
        std::lock_guard<std::mutex> lock(mutex_);
        if (shutdown_) return;
        const std::optional<bool> before = usable_;
        usable_ = usable;
        if (!usable) {
            offline = started_ && before != false;
        } else if (!before.has_value()) {
            addresses_ = current;   // o primeiro caminho: o motor acabou de ler os enderecos ao subir
        } else if (!*before) {
            addresses_ = current;   // o caminho que volta: registra de novo, tambem com os mesmos enderecos
            online = started_;
            ipChange = started_;
        } else if (current != addresses_) {
            addresses_ = current;   // o caminho que segue, com os enderecos que mudaram (o Wi-Fi para o 4G)
            ipChange = started_;
        } else if (idle) {
            // O caminho que segue com os mesmos enderecos, sem ligacao: registra de novo assim mesmo. O aviso anterior
            // pode ter vindo antes do DNS da rede nova, e o HandleIpChange dele deixou a libre sem servidor de DNS
            // (spec do iPhone, 15.10, item 3). Com uma ligacao, nada: refazer os transportes a derrubaria.
            ipChange = started_;
            sameAddresses = true;
        }
        if (offline || online || ipChange) ++inFlight_;
    }
    if (!offline && !online && !ipChange) return;
    if (offline) {
        log_("rede: sem caminho");
        app_->SetInternet(InternetState::NoNetwork);
    }
    if (online) {
        log_("rede: o caminho voltou");
        app_->SetInternet(InternetState::Online);
    }
    if (ipChange) {
        log_(sameAddresses ? "rede: o caminho mudou com os mesmos enderecos; os transportes do motor sao refeitos"
                           : "rede: os enderecos locais mudaram; os transportes do motor sao refeitos");
        engine_->HandleIpChange();
    }
    std::lock_guard<std::mutex> lock(mutex_);
    if (--inFlight_ == 0) idle_.notify_all();
}

void IPhoneApp::SetInFront(bool inFront) { app_->SetWindowInFront(inFront); }

void IPhoneApp::Log(const std::string& line) { log_(line); }

void IPhoneApp::Shutdown() {
    {
        std::unique_lock<std::mutex> lock(mutex_);
        if (shutdown_) return;
        shutdown_ = true;
        // Uma chamada da rede que ja passou pela trava termina antes: nenhuma toca o motor depois do Stop dele.
        idle_.wait(lock, [this] { return inFlight_ == 0; });
    }
    app_->Shutdown();
    scheduler_->Stop();
    engine_->Stop();
}

std::vector<std::string> LocalAddresses() {
    std::vector<std::string> addresses;
    struct ifaddrs* list = nullptr;
    if (getifaddrs(&list) != 0) return addresses;
    for (const struct ifaddrs* item = list; item; item = item->ifa_next) {
        if (!item->ifa_addr || !item->ifa_name) continue;
        if (!(item->ifa_flags & IFF_UP) || (item->ifa_flags & IFF_LOOPBACK)) continue;
        char text[INET6_ADDRSTRLEN] = {};
        if (item->ifa_addr->sa_family == AF_INET) {
            const struct sockaddr_in* in = reinterpret_cast<const struct sockaddr_in*>(item->ifa_addr);
            const uint32_t host = ntohl(in->sin_addr.s_addr);
            if ((host >> 24) == 127 || (host >> 16) == 0xA9FE) continue;   // o loopback e o 169.254.0.0/16
            if (!inet_ntop(AF_INET, &in->sin_addr, text, sizeof(text))) continue;
        } else if (item->ifa_addr->sa_family == AF_INET6) {
            const struct sockaddr_in6* in6 = reinterpret_cast<const struct sockaddr_in6*>(item->ifa_addr);
            if (IN6_IS_ADDR_LOOPBACK(&in6->sin6_addr) || IN6_IS_ADDR_LINKLOCAL(&in6->sin6_addr)) continue;
            if (!inet_ntop(AF_INET6, &in6->sin6_addr, text, sizeof(text))) continue;
        } else {
            continue;
        }
        addresses.push_back(std::string(item->ifa_name) + " " + text);
    }
    freeifaddrs(list);
    std::sort(addresses.begin(), addresses.end());
    addresses.erase(std::unique(addresses.begin(), addresses.end()), addresses.end());
    return addresses;
}

}  // namespace starsonic
