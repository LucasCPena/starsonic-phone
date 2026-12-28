#!/usr/bin/env bash
# Só no Mac do GitHub: escolhe o Xcode do build/deps.lock (ios.xcode), o mesmo do Mac da Starsonic (o Xcode 26.3, o
# mais novo que roda no macOS Sequoia). A imagem do GitHub tem vários Xcode, em /Applications/Xcode_<versão>.app; sem
# o do deps.lock, para com a lista dos que existem (o dia em que a imagem o tirar, o deps.lock muda).
#
# Uso: build/ios/escolher-xcode.sh
set -euo pipefail
NOME=escolher-xcode
# shellcheck source=comum.sh
source "$(dirname "${BASH_SOURCE[0]}")/comum.sh"

versao="$(valor_do_lock ios xcode)"
app="/Applications/Xcode_${versao}.app"
if [ ! -d "$app" ]; then
    existentes="$(cd /Applications && ls -d Xcode*.app 2>/dev/null | tr '\n' ' ' || true)"
    falhar "o Xcode $versao não está nesta máquina ($app); os que existem: ${existentes:-nenhum}"
fi
sudo xcode-select -s "$app"
primeira="$(primeira_linha xcodebuild -version)"
[ "$primeira" = "Xcode $versao" ] || falhar "o xcode-select escolheu $app, mas o xcodebuild diz: $primeira"
echo "Xcode escolhido: $primeira ($app)"
