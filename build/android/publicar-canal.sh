#!/usr/bin/env bash
# Publica a versão num canal fixo do Android: o release que só leva o APK e o versao-android.json da versão mais nova, de
# onde os celulares recebem a atualização. O release da versão (com o AAB e o código-fonte) é outro, feito antes.
#
# Uso: build/android/publicar-canal.sh CANAL VERSAO DIST RELEASE_URL
#   CANAL        canal-android (estável: release normal) ou canal-teste-android (pre-release)
#   VERSAO       X.Y.Z ou X.Y.Z-rc.N
#   DIST         a pasta com StarsonicPhone-android-VERSAO.apk e versao-android.json
#   RELEASE_URL  o endereço do release da versão, citado nas notas do canal
# Pelo ambiente: GH (o comando do GitHub, padrão gh), GITHUB_SHA (o commit em que o canal nasce) e RUNNER_TEMP.
# Regra: o canal que não existe é criado; um canal com versão de versionCode maior que a da VERSAO fica como está; senão os
# outros arquivos saem, os dois entram (--clobber, então a mesma versão de novo não dá erro) e as notas são trocadas.
# Só o canal cuja lista de arquivos não tem o versao-android.json conta como sem versão: se ele tem e o download falha,
# o script para sem mexer no canal.
# Código: 0 = feito (ou nada a fazer); 1 = o versao-android.json do canal não baixou; 2 = uso; o resto vem do gh.
set -euo pipefail

if [ "$#" -ne 4 ]; then
    echo "uso: $0 CANAL VERSAO DIST RELEASE_URL" >&2
    exit 2
fi
CANAL="$1"
VERSION="$2"
DIST="$3"
RELEASE="$4"
GH="${GH:-gh}"
HERE="$(cd "$(dirname "$0")" && pwd)"
WORK="${RUNNER_TEMP:-${TMPDIR:-/tmp}}"

case "$CANAL" in
    canal-teste-android)
        kind=(--prerelease)
        latest=()
        title="Canal de teste (Android)"
        notes="Versões de teste (rc) e versões estáveis do Starsonic Phone para Android, para quem testa. Aqui estão o APK e o versao-android.json da $VERSION; o código-fonte completo dela está no release android-v$VERSION: $RELEASE"
        ;;
    canal-android)
        kind=()
        latest=(--latest=false)
        title="Canal estável (Android)"
        notes="A versão estável do Starsonic Phone para Android. Aqui estão o APK e o versao-android.json da $VERSION; o código-fonte completo dela está no release android-v$VERSION: $RELEASE"
        ;;
    *)
        echo "canal desconhecido: $CANAL (use canal-android ou canal-teste-android)" >&2
        exit 2
        ;;
esac

apk="$DIST/StarsonicPhone-android-$VERSION.apk"
manifest="$DIST/versao-android.json"

if ! "$GH" release view "$CANAL" > /dev/null 2>&1; then
    "$GH" release create "$CANAL" --target "${GITHUB_SHA:-}" --latest=false "${kind[@]}" --title "$title" --notes "$notes" \
        "$apk" "$manifest"
    echo "::notice title=canal::o $CANAL foi criado, com a $VERSION"
    exit 0
fi

current=""
mkdir -p "$WORK/canal-$CANAL"
rm -f "$WORK/canal-$CANAL/versao-android.json"
if "$GH" release download "$CANAL" --pattern versao-android.json --dir "$WORK/canal-$CANAL" \
    2> "$WORK/canal-$CANAL/download.txt"; then
    current="$(python3 -I -c 'import json, sys; print(json.load(open(sys.argv[1], encoding="utf-8"))["versao"])' \
        "$WORK/canal-$CANAL/versao-android.json" 2> /dev/null || true)"
else
    # O download falhou. Contar o canal como vazio deixaria uma versão mais velha tomar o lugar da que está lá: isso só
    # vale se a lista de arquivos dele não tem o versao-android.json. Uma falha da API ou da rede (também ao ler a
    # lista) para o script, e o "Re-run failed jobs" tenta de novo.
    assets="$("$GH" release view "$CANAL" --json assets --jq '.assets[].name')"
    if grep -qx versao-android.json <<< "$assets"; then
        echo "::error title=canal::não consegui baixar o versao-android.json do $CANAL, e ele está lá:" \
            "$(tr '\n' ' ' < "$WORK/canal-$CANAL/download.txt")"
        exit 1
    fi
fi
if [ -n "$current" ] && current_code="$(python3 -I "$HERE/version_code.py" "$current" 2> /dev/null)" &&
    [ "$current_code" -gt "$(python3 -I "$HERE/version_code.py" "$VERSION")" ]; then
    echo "::notice title=canal::o $CANAL está com a $current, mais nova que a $VERSION: o canal fica como está"
    exit 0
fi

"$GH" release view "$CANAL" --json assets --jq '.assets[].name' | while read -r asset; do
    if [ "$asset" != "StarsonicPhone-android-$VERSION.apk" ] && [ "$asset" != versao-android.json ]; then
        "$GH" release delete-asset "$CANAL" "$asset" -y
    fi
done
"$GH" release upload "$CANAL" "$apk" "$manifest" --clobber
"$GH" release edit "$CANAL" "${latest[@]}" --notes "$notes"
echo "::notice title=canal::o $CANAL agora tem a $VERSION (antes: ${current:-nada})"
