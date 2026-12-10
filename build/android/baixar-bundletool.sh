#!/usr/bin/env bash
# Baixa o bundletool fixado em build/android/bundletool.json (a versão, o endereço e o SHA-256 do jar) e só deixa o
# arquivo em DESTINO se o SHA-256 confere. O JSON fica fora do build/deps.lock de propósito: o deps.lock entra nas
# chaves dos caches do PJSIP, e uma troca de versão do bundletool não pode invalidá-los.
#
# Uso: build/android/baixar-bundletool.sh DESTINO
#   DESTINO  o caminho do jar (a pasta é criada, se faltar); um jar que já esteja lá só é trocado por um que confere
# Pelo ambiente: BUNDLETOOL_JSON, o JSON a ler (padrão: o bundletool.json ao lado; os testes põem um com um file://).
# Código: 0 = o jar está em DESTINO, conferido; 1 = o download falhou ou o SHA-256 não confere (nada fica em DESTINO);
# 2 = uso ou JSON ilegível.
set -euo pipefail

if [ "$#" -ne 1 ] || [ -z "$1" ]; then
    echo "uso: $0 DESTINO" >&2
    exit 2
fi
DEST="$1"
HERE="$(cd "$(dirname "$0")" && pwd)"
PIN="${BUNDLETOOL_JSON:-$HERE/bundletool.json}"

if ! FIELDS="$(python3 -I -c '
import json, re, sys
pin = json.load(open(sys.argv[1], encoding="utf-8"))
sha = pin["sha256"].lower()
if not re.fullmatch(r"[0-9a-f]{64}", sha):
    sys.exit("sha256 inválido")
print(pin["jar"])
print(sha)
' "$PIN")"; then
    echo "baixar-bundletool: não consegui ler $PIN" >&2
    exit 2
fi
URL="$(printf '%s\n' "$FIELDS" | sed -n 1p)"
EXPECTED="$(printf '%s\n' "$FIELDS" | sed -n 2p)"

WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

if ! curl -fsSL "$URL" -o "$WORK/bundletool.jar"; then
    echo "baixar-bundletool: o download de $URL falhou" >&2
    exit 1
fi
ACTUAL="$(sha256sum "$WORK/bundletool.jar" | cut -d' ' -f1)"
if [ "$ACTUAL" != "$EXPECTED" ]; then
    echo "baixar-bundletool: o SHA-256 de $URL é $ACTUAL, e não o fixado ($EXPECTED)" >&2
    exit 1
fi
mkdir -p "$(dirname "$DEST")"
mv -f "$WORK/bundletool.jar" "$DEST"
echo "ok: bundletool $(basename "$URL") em $DEST (SHA-256 $ACTUAL)"
