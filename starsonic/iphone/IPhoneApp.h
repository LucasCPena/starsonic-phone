#pragma once
// O app do iPhone em C++ (spec do iPhone, 6.1 e 6.4): junta o nucleo de sempre (o DesktopApp no modo iPhone), o motor
// numa thread propria (EngineRunner), o disco (PosixFiles), o diagnostico.log (DiagFile), o relogio e o agendador, na
// ordem de abertura e de fechamento do executavel do Windows (windows/app/src/main.cpp). O hospedeiro em Swift so o
// embrulha (ios/Bridge/SSCore.mm): da a pasta de dados, o perfil embutido, a versao, o nome do aparelho, o cifrador
// (com a chave no Keychain) e os ganchos que valem no iPhone.
//
// A rede (SetNetworkPath): o hospedeiro so diz se o caminho do sistema serve (o NWPathMonitor). Sem caminho, a conta
// fica "sem internet" (InternetState::NoNetwork); o NoDns nunca vem daqui. O HandleIpChange do motor (que refaz os
// transportes nos enderecos de agora) roda quando o caminho volta, ou quando os enderecos locais mudam com o caminho
// servindo: um aviso do sistema sem mudanca de endereco nao refaz os transportes (importa no meio de uma ligacao).
#include <condition_variable>
#include <functional>
#include <memory>
#include <mutex>
#include <optional>
#include <string>
#include <vector>

#include "Cipher.h"
#include "DesktopApp.h"

namespace starsonic {

class DiagFile;
class EngineRunner;
class PosixFiles;

struct IPhoneAppConfig {
    std::string dataFolder;    // a pasta de dados, ja criada, sem a barra no fim
    std::string profileText;   // o perfil.ini embutido (UTF-8, com ou sem BOM)
    std::string version;       // o versao do estado e o User-Agent "Starsonic Phone iOS/<versao>"
    std::string deviceName;    // o chat.computador ("iPhone")
    bool nullAudio = false;    // o dispositivo nulo do motor (os testes)
    // Os enderecos locais de agora, para a troca de rede. Vazio: LocalAddresses().
    std::function<std::vector<std::string>()> localAddresses;
};

class IPhoneApp {
public:
    // O perfil que nao le: nullptr, e *error (e a linha no diagnostico) "perfil invalido (linha N): <mensagem>". O
    // hooks.log passa a escrever no diagnostico.log; o que o hospedeiro deu nele recebe cada linha depois. O cifrador
    // precisa durar mais que o IPhoneApp.
    static std::unique_ptr<IPhoneApp> Create(IPhoneAppConfig config, DesktopHooks hooks, SecretCipher& cipher,
                                             std::string* error);
    ~IPhoneApp();   // Shutdown()

    IPhoneApp(const IPhoneApp&) = delete;
    IPhoneApp& operator=(const IPhoneApp&) = delete;

    // Uma vez: o motor numa thread propria e a abertura do DesktopApp (nenhum dos dois espera).
    void Start();
    // Um comando da interface (o JSON do protocolo): so poe na fila do DesktopApp.
    void HandleCommand(const std::string& json);
    // O caminho do sistema serve (true) ou nao (false), de qualquer thread. Antes do Start, so guarda.
    void SetNetworkPath(bool usable);
    // O app na frente (a cena ativa) ou fora dela: o DesktopApp::SetWindowInFront.
    void SetInFront(bool inFront);
    // Uma linha do hospedeiro no diagnostico.log (sem senhas).
    void Log(const std::string& line);
    // O DesktopApp::Shutdown, o Stop do agendador e o do motor, nessa ordem (o DesktopApp.h). De novo: nada.
    void Shutdown();
    const std::string& DiagnosticsPath() const { return diagnosticsPath_; }

private:
    IPhoneApp() = default;

    IPhoneAppConfig config_;
    std::string diagnosticsPath_;
    std::function<void(const std::string& line)> log_;   // o diagnostico.log e o log do hospedeiro
    // Na ordem em que nascem; o destrutor roda o Shutdown antes de solta-los (o motor morre antes do DesktopApp).
    std::unique_ptr<DiagFile> diag_;
    std::unique_ptr<PosixFiles> files_;
    std::unique_ptr<SystemClock> clock_;
    std::unique_ptr<ThreadScheduler> scheduler_;
    std::unique_ptr<EngineRunner> engine_;
    std::unique_ptr<DesktopApp> app_;

    // A rede, o Start e o Shutdown, com a trava propria. O Shutdown espera as chamadas da rede que ja passaram por ela.
    std::mutex mutex_;
    std::condition_variable idle_;
    bool started_ = false;
    bool shutdown_ = false;
    int inFlight_ = 0;
    std::optional<bool> usable_;            // o ultimo caminho (nada: nenhum ainda)
    std::vector<std::string> addresses_;    // os enderecos do ultimo caminho que servia
};

// Os enderecos IPv4 e IPv6 das interfaces ligadas (getifaddrs), como "<interface> <endereco>", sem o loopback e sem os
// link-local (169.254.0.0/16 e fe80::/10), em ordem e sem repetir.
std::vector<std::string> LocalAddresses();

}  // namespace starsonic
