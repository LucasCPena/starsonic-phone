#!/usr/bin/env bash
# Gera o ios/StarsonicPhone.xcodeproj a partir do ios/project.yml, com o XcodeGen fixado no build/deps.lock. O projeto
# gerado fica fora do Git (o project.yml é a fonte): rode de novo depois de mudar o project.yml (o testar.sh já roda).
#
# Uso: build/ios/gerar-projeto.sh
set -euo pipefail
NOME=gerar-projeto
# shellcheck source=comum.sh
source "$(dirname "${BASH_SOURCE[0]}")/comum.sh"

[ -d "$RAIZ/ios/Dependencias/StarsonicDeps.xcframework" ] ||
    falhar "rode antes: bash build/ios/build-deps.sh work/ios-deps ios/Dependencias"
usar_ferramentas xcodegen
xcodegen generate --spec "$RAIZ/ios/project.yml" --project "$RAIZ/ios" --quiet
echo "gerar-projeto: $RAIZ/ios/StarsonicPhone.xcodeproj"
