# shellcheck shell=bash
# As funções dos scripts do iPhone (build/ios). Cada script define NOME (o nome que vai nas mensagens) e faz:
#   source "$(dirname "${BASH_SOURCE[0]}")/comum.sh"
# Roda no bash 3.2 do macOS (sem mapfile e sem arrays associativos; um array vazio não vai solto com o set -u).

RAIZ="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
# Onde ficam as ferramentas do Mac (o build/ios/ferramentas.sh baixa e confere cada uma).
FERRAMENTAS="${STARSONIC_FERRAMENTAS:-$HOME/Library/Caches/starsonic-ferramentas}"

# Anotação do GitHub Actions (aparece no resumo do run); fora dele, nada.
anotar() {   # anotar notice|error TÍTULO TEXTO
    [ "${GITHUB_ACTIONS:-}" = "true" ] || return 0
    local texto="$3"
    texto="${texto//'%'/'%25'}"
    texto="${texto//$'\r'/'%0D'}"
    texto="${texto//$'\n'/'%0A'}"
    echo "::$1 title=$2::$texto"
}

falhar() {   # falhar TEXTO
    echo "${NOME:-ios}: $*" >&2
    anotar error "${NOME:-ios}" "$*"
    exit 1
}

# A primeira linha do que um programa escreve (ex.: primeira_linha xcodebuild -version, "Xcode 26.3"). Sem o
# "| head -n 1": o head sai depois da primeira linha, e o programa que ainda escreve morre com o cano fechado (o
# xcodebuild -version morria assim no Mac do GitHub, com "Broken pipe"). A saída vem inteira, e a primeira linha sai dela.
primeira_linha() {   # primeira_linha COMANDO...
    local saida linha=""
    saida="$("$@")" || return $?
    read -r linha <<<"$saida" || true
    printf '%s\n' "$linha"
}

# Um valor do build/deps.lock pelo caminho de chaves (uma lista sai um item por linha). Ex.: valor_do_lock ios xcode
valor_do_lock() {
    python3 -I "$RAIZ/build/ios/deps_ios.py" valor "$@"
}

# A pasta de uma ferramenta: <FERRAMENTAS>/<nome>-<versão do deps.lock>.
pasta_da_ferramenta() {   # pasta_da_ferramenta cmake|xcodegen|node
    echo "$FERRAMENTAS/$1-$(valor_do_lock ios ferramentas "$1" version)"
}

# A pasta dos executáveis de uma ferramenta, dentro da pasta dela.
bin_da_ferramenta() {   # bin_da_ferramenta cmake|xcodegen|node
    case "$1" in
        cmake) echo "$(pasta_da_ferramenta cmake)/CMake.app/Contents/bin" ;;
        xcodegen) echo "$(pasta_da_ferramenta xcodegen)/xcodegen/bin" ;;
        node) echo "$(pasta_da_ferramenta node)/bin" ;;
        *) falhar "ferramenta desconhecida: $1" ;;
    esac
}

# Põe as ferramentas pedidas no PATH, na frente das do sistema; as que faltam (sem o .conferido) são baixadas antes.
usar_ferramentas() {   # usar_ferramentas NOME...
    local nome faltam=""
    for nome in "$@"; do
        [ -e "$(pasta_da_ferramenta "$nome")/.conferido" ] || faltam="$faltam $nome"
    done
    if [ -n "$faltam" ]; then
        # shellcheck disable=SC2086
        bash "$RAIZ/build/ios/ferramentas.sh" $faltam || falhar "as ferramentas do Mac não ficaram prontas:$faltam"
    fi
    for nome in "$@"; do
        PATH="$(bin_da_ferramenta "$nome"):$PATH"
    done
    export PATH
}

# Busca só o commit fixado (sem o histórico) e deixa a pasta limpa nele, como o fetch_commit do
# build/android/build-deps.sh.
buscar_commit() {   # buscar_commit REPO COMMIT PASTA
    local repo="$1" commit="$2" pasta="$3" atual=""
    mkdir -p "$pasta"
    if [ -e "$pasta/.git" ]; then
        atual="$(git -C "$pasta" rev-parse HEAD 2>/dev/null || true)"
    fi
    if [ "$atual" != "$commit" ]; then
        echo "buscando $repo @ $commit"
        [ -e "$pasta/.git" ] || git -C "$pasta" init -q
        git -C "$pasta" fetch -q --depth 1 "$repo" "$commit"
        git -C "$pasta" checkout -q -f --detach FETCH_HEAD
    fi
    if [ "$(git -C "$pasta" rev-parse HEAD)" != "$commit" ]; then
        falhar "$pasta não ficou no commit $commit"
    fi
    git -C "$pasta" reset -q --hard
    git -C "$pasta" clean -fdxq
}

# Roda o comando mostrando a saída, que também fica em $LOGS/<nome>.log; se falhar, o fim do log vai para uma
# anotação e o script sai com o código do comando. Precisa de LOGS.
registrar() {   # registrar NOME COMANDO...
    local nome="$1" codigo=0
    shift
    echo "+ $*"
    "$@" 2>&1 | tee "$LOGS/$nome.log" || codigo=$?
    if [ "$codigo" -ne 0 ]; then
        echo "${NOME:-ios}: $nome falhou (código $codigo); o log inteiro: $LOGS/$nome.log" >&2
        anotar error "${NOME:-ios} $nome" "$(tail -n 40 "$LOGS/$nome.log")"
        exit "$codigo"
    fi
}
