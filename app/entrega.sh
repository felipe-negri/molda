#!/usr/bin/env bash
# Gera os APKs do GitHub assinados com a chave de depuração antiga e com a de publicação (rotação de chave, esquema v3).
# Uso: entrega.sh PASTA. Os dados das chaves vêm do arquivo apontado por moldaChave: arquivo, senha e troca (o .lineage).
set -euo pipefail
pasta=$(realpath -m "$1"); cd "$(dirname "$0")"
dados=$(sed -n 's/^moldaChave=//p' ~/.gradle/gradle.properties)
dado() { sed -n "s/^$1=//p" "$dados"; }
SENHA=$(dado senha); export SENHA
apksigner=$(ls -d "$ANDROID_HOME"/build-tools/*/apksigner | sort -V | tail -1)
assinar() {
    "$apksigner" sign --ks ~/.android/debug.keystore --ks-pass pass:android \
        --next-signer --ks "$(dado arquivo)" --ks-key-alias molda --ks-pass env:SENHA \
        --lineage "$(dado troca)" --rotation-min-sdk-version 28 --v4-signing-enabled false --out "$2" "$1"
}
versao=$(sed -n 's/.*versionName = "\(.*\)"/\1/p' celular/build.gradle.kts)
mkdir -p "$pasta"
./gradlew :celular:levarRelogio
embutido=celular/src/github/assets/relogio.apk
assinar "$embutido" "$pasta/molda-relogio-$versao.apk"
cp "$pasta/molda-relogio-$versao.apk" "$embutido"  # o que viaja dentro do celular também sai com as duas chaves
./gradlew :celular:assembleGithubRelease -x levarRelogio ${ABI--PsoArm}
assinar celular/build/outputs/apk/github/release/celular-github-release.apk "$pasta/molda-$versao.apk"
cmp <(unzip -p "$pasta/molda-$versao.apk" assets/relogio.apk) "$pasta/molda-relogio-$versao.apk"
