#!/usr/bin/env bash
# A fase "Interface (windows/ui)" do build do app no Xcode (spec do iPhone, 9.2): monta a interface (o npm run build da
# windows/ui) e a copia para a pasta ui/ do pacote do app, de onde o WKWebView a serve (starsonic-app://app). O Node é o
# do build/deps.lock (build/ios/ferramentas.sh); o npm ci só roda quando as dependências mudaram.
#
# Roda no build do Xcode, que dá o TARGET_BUILD_DIR e o UNLOCALIZED_RESOURCES_FOLDER_PATH.
set -euo pipefail
NOME=copiar-interface
# shellcheck source=comum.sh
source "$(dirname "${BASH_SOURCE[0]}")/comum.sh"

: "${TARGET_BUILD_DIR:?o build do Xcode dá o TARGET_BUILD_DIR}"
: "${UNLOCALIZED_RESOURCES_FOLDER_PATH:?o build do Xcode dá o UNLOCALIZED_RESOURCES_FOLDER_PATH}"
usar_ferramentas node

UI="$RAIZ/windows/ui"
cd "$UI"
if [ ! -f node_modules/.package-lock.json ] || [ package-lock.json -nt node_modules/.package-lock.json ]; then
    npm ci --no-audit --no-fund
fi
npm run build

DESTINO="$TARGET_BUILD_DIR/$UNLOCALIZED_RESOURCES_FOLDER_PATH/ui"
mkdir -p "$DESTINO"
rsync -a --delete "$UI/dist/" "$DESTINO/"
echo "copiar-interface: $(find "$DESTINO" -type f | wc -l | tr -d ' ') arquivos em $DESTINO"
