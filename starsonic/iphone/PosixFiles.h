#pragma once
// O disco do app do iPhone (spec do iPhone, 6.4): o FileSystem do nucleo (Files.h) com as chamadas POSIX. Roda tambem
// no Linux, onde os testes rodam (tests/iphone). Os caminhos sao UTF-8. A protecao de arquivo do iPhone ("ate o
// primeiro desbloqueio") vem da pasta, que o hospedeiro cria com ela: os arquivos novos herdam a da pasta.
#include <optional>
#include <string>

#include "Files.h"

namespace starsonic {

class PosixFiles : public FileSystem {
public:
    std::optional<std::string> Read(const std::string& path) const override;
    // Grava <path>.tmp (criado do zero, 0600) ate o fim e faz o fsync; troca o <path> por ele (rename) e faz o fsync da
    // pasta. Qualquer falha apaga o .tmp e devolve false: o <path> de antes fica como estava.
    bool WriteAtomic(const std::string& path, const std::string& bytes) override;
    bool Exists(const std::string& path) const override;
    // O rename do POSIX (troca o destino, se ele existir). false se nao renomeou.
    bool Rename(const std::string& from, const std::string& to) override;
};

}  // namespace starsonic
