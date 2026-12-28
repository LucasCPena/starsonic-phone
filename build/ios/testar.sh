#!/usr/bin/env bash
# Roda os testes do app do iPhone (o XCTest) num simulador: gera o projeto, escolhe o simulador que o Xcode da vez
# aceita (build/ios/escolher_simulador.py), sobe o registrador falso (tests/smoke/fake_registrar.py) para os testes do
# Entrar e roda o xcodebuild test. O resultado fica em build-ios/resultado.xcresult, e as capturas que os testes
# guardam, em build-ios/capturas.
#
# Uso: build/ios/testar.sh
#   STARSONIC_DESTINO   o destino do xcodebuild no lugar do escolhido (ex.: "platform=iOS Simulator,name=iPhone 17")
#   STARSONIC_EXIGIR_REGISTRADOR=1   os testes do Entrar falham, em vez de pular, sem o registrador falso (o GitHub)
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
rm -rf build-ios/resultado.xcresult build-ios/capturas
mkdir -p build-ios

DESTINO="${STARSONIC_DESTINO:-}"
if [ -z "$DESTINO" ]; then
    # O serviço dos simuladores (o CoreSimulator) às vezes ainda está subindo no Mac do GitHub, e o -showdestinations
    # vem sem nenhum: o simctl espera por ele, e o -showdestinations tenta de novo antes de desistir. Sem nenhum, o que
    # os dois viram vai para o log.
    xcrun simctl list devices available > build-ios/simuladores.txt 2>&1 || true
    destinos=""
    for tentativa in 1 2 3; do
        destinos="$(xcodebuild -project ios/StarsonicPhone.xcodeproj -scheme StarsonicPhone -showdestinations \
            2> build-ios/destinos-erro.txt || true)"
        if DESTINO="$(printf '%s\n' "$destinos" | python3 -I build/ios/escolher_simulador.py)"; then
            break
        fi
        DESTINO=""
        [ "$tentativa" = 3 ] || sleep 15
    done
    if [ -z "$DESTINO" ]; then
        {
            echo "testar: nenhum simulador de iPhone para o $atual"
            echo "testar: o -showdestinations deu:"
            printf '%s\n' "$destinos"
            cat build-ios/destinos-erro.txt
            echo "testar: o simctl deu:"
            cat build-ios/simuladores.txt
        } >&2
        exit 3
    fi
fi
echo "testar: destino $DESTINO"

# O registrador falso, com o ramal 2001, numa porta livre do 127.0.0.1 (o simulador usa a rede do Mac) e com uma
# senha sorteada agora. A porta de controle é a última que ele abre: com a linha dela no log, ele está pronto.
read -r PORTA_DO_REGISTRADOR PORTA_DE_CONTROLE <<<"$(python3 -I build/ios/portas_livres.py)"
SENHA_DO_REGISTRADOR="$(python3 -I -c 'import secrets; print(secrets.token_hex(8))')"
python3 -I tests/smoke/fake_registrar.py --host 127.0.0.1 --port "$PORTA_DO_REGISTRADOR" --user 2001 \
    --password "$SENHA_DO_REGISTRADOR" --control-port "$PORTA_DE_CONTROLE" > build-ios/registrador.log 2>&1 &
REGISTRADOR=$!
trap 'kill "$REGISTRADOR" 2> /dev/null || true' EXIT
pronto=0
for _ in $(seq 1 100); do
    if grep -q "controle em" build-ios/registrador.log 2> /dev/null; then
        pronto=1
        break
    fi
    kill -0 "$REGISTRADOR" 2> /dev/null || break
    sleep 0.1
done
[ "$pronto" = 1 ] || falhar "o registrador falso não subiu: $(cat build-ios/registrador.log)"
echo "testar: registrador falso em 127.0.0.1:$PORTA_DO_REGISTRADOR"

# O xcodebuild passa as variáveis TEST_RUNNER_* ao app dos testes, sem o prefixo (não são ajustes de build).
codigo=0
env TEST_RUNNER_STARSONIC_REGISTRADOR_PORTA="$PORTA_DO_REGISTRADOR" \
    TEST_RUNNER_STARSONIC_REGISTRADOR_SENHA="$SENHA_DO_REGISTRADOR" \
    TEST_RUNNER_STARSONIC_EXIGIR_REGISTRADOR="${STARSONIC_EXIGIR_REGISTRADOR:-0}" \
    xcodebuild test -project ios/StarsonicPhone.xcodeproj -scheme StarsonicPhone -destination "$DESTINO" \
    -derivedDataPath build-ios/DerivedData -resultBundlePath build-ios/resultado.xcresult || codigo=$?
xcrun xcresulttool export attachments --path build-ios/resultado.xcresult --output-path build-ios/capturas \
    > /dev/null 2>&1 || true
exit "$codigo"
