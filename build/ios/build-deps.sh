#!/usr/bin/env bash
# Compila para o iPhone as bibliotecas das ligações (spec do iPhone, 6.2 e 9.1): a libre, o baresip com os módulos, a
# libg722 e o Opus, estáticos, nos commits do build/deps.lock (a libre, o baresip e a libg722 da chave "baresip", os
# mesmos do motor testado no Linux; o Opus da chave "ios"). Roda no Mac, com o Xcode.
#
# Uso: build/ios/build-deps.sh WORKDIR OUT
#   WORKDIR  onde as fontes são buscadas (reaproveitadas se já estão no commit certo) e compiladas, com os logs
#   OUT      apagado e refeito a cada build, com:
#            - StarsonicDeps.xcframework: o libstarsonic-deps.a (as quatro bibliotecas juntas) nas fatias ios-arm64
#              (o aparelho) e ios-arm64_x86_64-simulator (o simulador dos Mac com chip da Apple e dos Mac Intel);
#            - include/: re/ (a libre), baresip.h, os cabeçalhos da libg722 e opus/.
#
# As decisões (docs/build-notes.md, "O app do iPhone (Mac)"):
# - Três builds separados, cada um do zero: o aparelho (arm64) e o simulador em arm64 e em x86_64. Com as duas
#   arquiteturas num build só, a detecção de SIMD do Opus erra.
# - A libre sem o OpenSSL: a cifra do SRTP e o HMAC vêm do CommonCrypto da Apple (src/aes/apple e src/hmac/apple).
# - Os módulos do baresip são os do deps_ios.py modulos (os do Linux e o audiounit); o g722, sob a LGPL da spandsp,
#   nunca entra. O nm de cada fatia é conferido: falta ou sobra de um módulo para o script.
# - O pkg-config aponta para uma pasta vazia, para nada do Homebrew do Mac entrar no build do iPhone.
# - Sem o MACOSX_BUNDLE (o padrão do CMake no iOS): com ele, o install do executável do baresip (que o script nem
#   compila) pede um destino de pacote, e o configure para.
set -euo pipefail
NOME=build-deps
# shellcheck source=comum.sh
source "$(dirname "${BASH_SOURCE[0]}")/comum.sh"

if [ "$#" -ne 2 ]; then
    echo "uso: $0 WORKDIR OUT" >&2
    exit 2
fi
mkdir -p "$1"
WORKDIR="$(cd "$1" && pwd)"
mkdir -p "$(dirname "$2")"
OUT="$(cd "$(dirname "$2")" && pwd)/$(basename "$2")"
LOGS="$WORKDIR/logs"
FONTES="$WORKDIR/fontes"
JOBS="$(sysctl -n hw.ncpu 2>/dev/null || echo 4)"
mkdir -p "$LOGS" "$FONTES"

command -v xcrun > /dev/null || falhar "falta o Xcode (o xcrun)"
usar_ferramentas cmake
ALVO="$(valor_do_lock ios deploymentTarget)"
MODULOS_LINHAS="$(python3 -I "$RAIZ/build/ios/deps_ios.py" modulos)"
MODULOS="$(echo "$MODULOS_LINHAS" | tr '\n' ' ' | sed 's/ *$//')"
MODULOS_CMAKE="$(echo "$MODULOS_LINHAS" | tr '\n' ';' | sed 's/;*$//')"

PKG_VAZIO="$WORKDIR/pkgconfig-vazio"
mkdir -p "$PKG_VAZIO"
export PKG_CONFIG_LIBDIR="$PKG_VAZIO" PKG_CONFIG_PATH="$PKG_VAZIO"

rm -rf "$OUT"

# As fontes, cada uma no commit fixado.
FONTES_LISTA="$(python3 -I "$RAIZ/build/ios/deps_ios.py" fontes)"
while read -r nome repo commit; do
    [ -n "$nome" ] || continue
    buscar_commit "$repo" "$commit" "$FONTES/$nome"
done <<<"$FONTES_LISTA"
# A libre sem o OpenSSL no Apple não compila o src/tls/stub.c (o CMakeLists.txt dela só põe o aes e o hmac da Apple),
# e o ua.c do baresip chama o tls_add_certf sempre: sem o stub, o link do app falha. O stub entra aqui.
python3 -I "$RAIZ/build/ios/deps_ios.py" stub-tls "$FONTES/re/CMakeLists.txt" ||
    falhar "o stub do TLS da libre não entrou (outra versão da libre?)"

# Uma fatia: as quatro bibliotecas compiladas, instaladas no prefixo dela e juntas num libstarsonic-deps.a, com os
# módulos conferidos.
compilar_fatia() {   # compilar_fatia NOME SDK ARQUITETURA
    local fatia="$1" sdk="$2" arquitetura="$3"
    local base="$WORKDIR/$fatia" prefixo="$WORKDIR/$fatia/prefixo" sysroot processador
    sysroot="$(xcrun --sdk "$sdk" --show-sdk-path)"
    case "$arquitetura" in
        arm64) processador=arm64 ;;
        x86_64) processador=x86_64 ;;
        *) falhar "arquitetura desconhecida: $arquitetura" ;;
    esac
    rm -rf "$base"
    mkdir -p "$base" "$prefixo"
    local comum=(-G "Unix Makefiles"
        -DCMAKE_SYSTEM_NAME=iOS "-DCMAKE_SYSTEM_PROCESSOR=$processador"
        "-DCMAKE_OSX_SYSROOT=$sysroot" "-DCMAKE_OSX_ARCHITECTURES=$arquitetura"
        "-DCMAKE_OSX_DEPLOYMENT_TARGET=$ALVO" -DCMAKE_BUILD_TYPE=Release
        "-DCMAKE_INSTALL_PREFIX=$prefixo" -DCMAKE_INSTALL_LIBDIR=lib
        -DCMAKE_DISABLE_FIND_PACKAGE_OpenSSL=ON -DCMAKE_POSITION_INDEPENDENT_CODE=ON
        -DCMAKE_MACOSX_BUNDLE=OFF)

    echo "== $fatia ($sdk, $arquitetura)"

    # O Opus só estático, sem os testes, os programas e os arquivos de pkg-config e de CMake.
    registrar "$fatia-opus-cmake" cmake -S "$FONTES/opus" -B "$base/opus" "${comum[@]}" \
        -DOPUS_BUILD_SHARED_LIBRARY=OFF -DOPUS_BUILD_TESTING=OFF -DOPUS_BUILD_PROGRAMS=OFF -DBUILD_TESTING=OFF \
        -DOPUS_INSTALL_PKG_CONFIG_MODULE=OFF -DOPUS_INSTALL_CMAKE_CONFIG_MODULE=OFF
    registrar "$fatia-opus" cmake --build "$base/opus" -j "$JOBS"
    registrar "$fatia-opus-install" cmake --install "$base/opus"

    # A libg722 só estática, sem os programas de teste (as opções do build/baresip/build-linux.sh).
    registrar "$fatia-libg722-cmake" cmake -S "$FONTES/libg722" -B "$base/libg722" "${comum[@]}" \
        -DENABLE_SHARED_LIB=OFF -DENABLE_STATIC_LIB=ON -DG722_BUILD_TEST_PROGRAMS=OFF -DBUILD_TESTING=OFF
    registrar "$fatia-libg722" cmake --build "$base/libg722" -j "$JOBS"
    registrar "$fatia-libg722-install" cmake --install "$base/libg722"

    # A libre só estática, sem BFCP, PCP e RTMP, como no Linux, mas sem o OpenSSL (a cifra da Apple).
    registrar "$fatia-re-cmake" cmake -S "$FONTES/re" -B "$base/re" "${comum[@]}" \
        -DLIBRE_BUILD_SHARED=OFF -DLIBRE_BUILD_STATIC=ON -DUSE_BFCP=OFF -DUSE_PCP=OFF -DUSE_RTMP=OFF -DUSE_OPENSSL=OFF
    registrar "$fatia-re" cmake --build "$base/re" -j "$JOBS"
    registrar "$fatia-re-install" cmake --install "$base/re"

    # O baresip estático, só com os módulos do deps.lock, com a libre, a libg722 e o Opus do prefixo. Só a biblioteca
    # (como no Linux): o executável e os testes do baresip não entram.
    registrar "$fatia-baresip-cmake" cmake -S "$FONTES/baresip" -B "$base/baresip" "${comum[@]}" \
        -DSTATIC=ON "-DMODULES=$MODULOS_CMAKE" \
        "-Dre_DIR=$prefixo/lib/cmake/re" "-DRE_INCLUDE_DIR=$prefixo/include/re" "-DRE_LIBRARY=$prefixo/lib/libre.a" \
        "-DLIBG722_INCLUDE_DIR=$prefixo/include" "-DLIBG722_LIBRARY=$prefixo/lib/libg722.a" \
        "-DOPUS_INCLUDE_DIR=$prefixo/include" "-DOPUS_LIBRARY=$prefixo/lib/libopus.a"
    registrar "$fatia-baresip" cmake --build "$base/baresip" -j "$JOBS" --target baresip

    # As quatro num .a só. Os dois sdp.c.o do libbaresip.a (o do baresip e o do opus) ficam: o libtool avisa o nome
    # repetido, e é esperado.
    registrar "$fatia-libtool" libtool -static -o "$base/libstarsonic-deps.a" "$base/baresip/libbaresip.a" \
        "$prefixo/lib/libre.a" "$prefixo/lib/libg722.a" "$prefixo/lib/libopus.a"

    # Os módulos do arquivo são os do deps.lock, nem mais nem menos (o baresip deixa de fora, sem erro, um módulo que
    # não acha a biblioteca dele).
    nm -gU "$base/libstarsonic-deps.a" > "$base/nm.txt" 2> /dev/null || true
    local problemas
    if ! problemas="$(python3 -I "$RAIZ/build/ios/deps_ios.py" conferir-modulos "$base/nm.txt")"; then
        falhar "$fatia: os módulos do libstarsonic-deps.a não conferem: $(echo "$problemas" | tr '\n' ';')"
    fi
    # O tls_add_certf que o ua.c do baresip chama (o stub da libre, acima): sem ele, o link do app falha.
    grep -q " _tls_add_certf$" "$base/nm.txt" || falhar "$fatia: o libstarsonic-deps.a não tem o tls_add_certf da libre"
    echo "build-deps: $fatia: módulos conferidos: $MODULOS"
}

compilar_fatia ios-arm64 iphoneos arm64
compilar_fatia simulador-arm64 iphonesimulator arm64
compilar_fatia simulador-x86_64 iphonesimulator x86_64

# O simulador numa fatia só (arm64 e x86_64) e o XCFramework, sem os cabeçalhos (eles vão ao lado, em OUT/include).
mkdir -p "$WORKDIR/simulador"
registrar lipo-simulador lipo -create "$WORKDIR/simulador-arm64/libstarsonic-deps.a" \
    "$WORKDIR/simulador-x86_64/libstarsonic-deps.a" -output "$WORKDIR/simulador/libstarsonic-deps.a"
mkdir -p "$OUT/include"
registrar xcframework xcodebuild -create-xcframework \
    -library "$WORKDIR/ios-arm64/libstarsonic-deps.a" \
    -library "$WORKDIR/simulador/libstarsonic-deps.a" \
    -output "$OUT/StarsonicDeps.xcframework"

# Os cabeçalhos (os mesmos nas três fatias): os do prefixo do aparelho e o baresip.h das fontes (o install do baresip
# não roda: ele pede o executável).
PREFIXO_APARELHO="$WORKDIR/ios-arm64/prefixo"
cp -R "$PREFIXO_APARELHO/include/re" "$OUT/include/re"
cp -R "$PREFIXO_APARELHO/include/opus" "$OUT/include/opus"
cp "$PREFIXO_APARELHO"/include/g722*.h "$OUT/include/"
cp "$FONTES/baresip/include/baresip.h" "$OUT/include/baresip.h"

IDENTIFICADORES="$(python3 -I -c 'import plistlib, sys
dados = plistlib.load(open(sys.argv[1], "rb"))
print(" ".join(sorted(item["LibraryIdentifier"] for item in dados["AvailableLibraries"])))' \
    "$OUT/StarsonicDeps.xcframework/Info.plist")"
[ "$IDENTIFICADORES" = "ios-arm64 ios-arm64_x86_64-simulator" ] ||
    falhar "o XCFramework tem as fatias erradas: $IDENTIFICADORES"
echo "build-deps: XCFramework: $IDENTIFICADORES"
