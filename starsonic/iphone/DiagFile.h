#pragma once
// O diagnostico.log do app do iPhone (spec do iPhone, 6.4), com o formato do Windows (windows/app/src/DiagLog.h): as
// linhas do app e do motor, cada uma com a data e a hora locais ("2026-12-28 09:30:00.123 <linha>"), sem senhas (quem
// escreve nunca manda uma: o DesktopApp e o motor ja tiram) e sem o valor dos cabecalhos Authorization e
// Proxy-Authorization das mensagens SIP do motor (RedactSecrets: a pessoa manda este arquivo ao suporte).
// Passando de 1 MB, o arquivo vira <path>.1 (o .1 de antes sai) e um novo comeca.
//
// Write pode ser chamado de qualquer thread, tambem do OnLog do motor com as travas dele presas: so pega a trava
// propria (que nunca espera outra coisa) e escreve no arquivo. Nunca chama o motor nem o DesktopApp.
#include <cstdio>
#include <mutex>
#include <string>

namespace starsonic {

class DiagFile {
public:
    static constexpr long long kMaxBytes = 1024 * 1024;

    // path: o diagnostico.log (UTF-8). A pasta precisa existir.
    explicit DiagFile(std::string path);
    ~DiagFile();

    DiagFile(const DiagFile&) = delete;
    DiagFile& operator=(const DiagFile&) = delete;

    // Uma linha (UTF-8; as quebras de linha dentro dela viram espaco).
    void Write(const std::string& line);
    const std::string& Path() const { return path_; }

private:
    void OpenLocked();
    void RotateLocked();

    std::string path_;
    std::mutex mutex_;
    std::FILE* file_ = nullptr;
    long long size_ = 0;
};

}  // namespace starsonic
