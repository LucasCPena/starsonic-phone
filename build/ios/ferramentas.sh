#!/usr/bin/env bash
# Baixa e confere as ferramentas do Mac fixadas no build/deps.lock (a chave ios.ferramentas): o CMake (o build das
# bibliotecas), o XcodeGen (o projeto do Xcode) e o Node (o build da interface). No Mac basta o Xcode; o resto vem
# daqui, nas mesmas versões no Mac do GitHub e no da Starsonic.
#
# Cada uma fica em $STARSONIC_FERRAMENTAS (padrão: ~/Library/Caches/starsonic-ferramentas)/<nome>-<versão>/. O
# SHA-256 do pacote é conferido antes de abrir; um que não confere apaga o download e para. Depois de aberto e de o
# executável responder, a pasta ganha o .conferido, e uma pasta com ele não é baixada de novo. O Node vem na
# arquitetura do Mac (arm64 ou x64, pela uname -m).
#
# Uso: build/ios/ferramentas.sh [cmake] [xcodegen] [node]   (sem nada: as três)
set -euo pipefail
NOME=ferramentas
# shellcheck source=comum.sh
source "$(dirname "${BASH_SOURCE[0]}")/comum.sh"

arquitetura_do_node() {
    case "$(uname -m)" in
        arm64) echo arm64 ;;
        x86_64) echo x64 ;;
        *) falhar "arquitetura sem o Node fixado: $(uname -m)" ;;
    esac
}

# A ferramenta responde: o executável abre e diz a versão.
conferir_executavel() {   # conferir_executavel NOME PASTA_BIN
    case "$1" in
        cmake) primeira_linha "$2/cmake" --version ;;
        xcodegen) "$2/xcodegen" --version ;;
        node) "$2/node" --version ;;
    esac
}

instalar() {   # instalar NOME
    local nome="$1" pasta arquitetura="" url sha recebido temporaria
    pasta="$(pasta_da_ferramenta "$nome")"
    if [ -e "$pasta/.conferido" ]; then
        echo "$nome: já conferido em $pasta"
        return 0
    fi
    [ "$nome" = "node" ] && arquitetura="$(arquitetura_do_node)"
    # shellcheck disable=SC2086
    read -r url sha <<<"$(python3 -I "$RAIZ/build/ios/deps_ios.py" ferramenta "$nome" $arquitetura)"
    [ -n "$url" ] && [ -n "$sha" ] || falhar "$nome: sem o endereço e o SHA-256 no build/deps.lock"

    temporaria="$(mktemp -d)"
    echo "$nome: baixando $url"
    if ! curl -fsSL --retry 3 -o "$temporaria/pacote" "$url"; then
        rm -rf "$temporaria"
        falhar "$nome: não foi possível baixar $url"
    fi
    recebido="$(shasum -a 256 "$temporaria/pacote" | awk '{print $1}')"
    if [ "$recebido" != "$sha" ]; then
        rm -rf "$temporaria"
        falhar "$nome: o SHA-256 de $url não confere (esperado $sha, veio $recebido)"
    fi

    rm -rf "$pasta"
    mkdir -p "$pasta"
    case "$url" in
        *.zip) unzip -q "$temporaria/pacote" -d "$pasta" ;;
        *.tar.gz) tar -xzf "$temporaria/pacote" -C "$pasta" --strip-components 1 ;;
        *) rm -rf "$temporaria" "$pasta"; falhar "$nome: formato de pacote desconhecido: $url" ;;
    esac
    rm -rf "$temporaria"

    conferir_executavel "$nome" "$(bin_da_ferramenta "$nome")" || falhar "$nome: o executável não abriu em $pasta"
    touch "$pasta/.conferido"
    echo "$nome: pronto em $pasta"
}

if [ "$#" -eq 0 ]; then
    set -- cmake xcodegen node
fi
for nome in "$@"; do
    case "$nome" in
        cmake | xcodegen | node) instalar "$nome" ;;
        *) falhar "ferramenta desconhecida: $nome (use cmake, xcodegen ou node)" ;;
    esac
done
