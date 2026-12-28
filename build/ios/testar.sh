#!/usr/bin/env bash
# Roda os testes do app do iPhone (o XCTest) num simulador: gera o projeto, escolhe o simulador que o Xcode da vez
# aceita (build/ios/escolher_simulador.py) e roda o xcodebuild test. O resultado fica em build-ios/resultado.xcresult,
# e as capturas que os testes guardam, em build-ios/capturas.
#
# Uso: build/ios/testar.sh
#   STARSONIC_DESTINO   o destino do xcodebuild no lugar do escolhido (ex.: "platform=iOS Simulator,name=iPhone 17")
# Saídas: a do xcodebuild test; 3 quando este Xcode não tem um simulador de iPhone (o workflow troca o Xcode).
set -euo pipefail
NOME=testar
# shellcheck source=comum.sh
source "$(dirname "${BASH_SOURCE[0]}")/comum.sh"
cd "$RAIZ"

esperado="Xcode $(valor_do_lock ios xcode)"
atual="$(primeira_linha xcodebuild -version)"
[ "$atual" = "$esperado" ] || echo "testar: aviso: o Xcode desta máquina é o $atual; o do build/deps.lock é o $esperado" >&2

bash build/ios/gerar-projeto.sh

DESTINO="${STARSONIC_DESTINO:-}"
if [ -z "$DESTINO" ]; then
    destinos="$(xcodebuild -project ios/StarsonicPhone.xcodeproj -scheme StarsonicPhone -showdestinations 2> /dev/null || true)"
    if ! DESTINO="$(printf '%s\n' "$destinos" | python3 -I build/ios/escolher_simulador.py)"; then
        echo "testar: nenhum simulador de iPhone para o $atual" >&2
        exit 3
    fi
fi
echo "testar: destino $DESTINO"

rm -rf build-ios/resultado.xcresult build-ios/capturas
mkdir -p build-ios
codigo=0
xcodebuild test -project ios/StarsonicPhone.xcodeproj -scheme StarsonicPhone -destination "$DESTINO" \
    -derivedDataPath build-ios/DerivedData -resultBundlePath build-ios/resultado.xcresult || codigo=$?
xcrun xcresulttool export attachments --path build-ios/resultado.xcresult --output-path build-ios/capturas \
    > /dev/null 2>&1 || true
exit "$codigo"
