#!/usr/bin/env bash
# Compila o Baixador de Vídeos sem Gradle (aapt2 + javac + d8).
# Requisitos: JDK 17 e Android SDK (build-tools + platform android-34).
# Variáveis de ambiente:
#   ANDROID_SDK_ROOT ou ANDROID_HOME  pasta do Android SDK (obrigatória)
#   JAVA_HOME                         pasta do JDK (opcional, se javac estiver no PATH)
#   BUILD_TOOLS_VERSION               padrão: a mais nova instalada
#   KEYSTORE                          caminho da sua chave de assinatura (opcional)
#   KEYSTORE_PASS / KEY_PASS / KEY_ALIAS  senhas e alias da chave (opcionais)
# Sem KEYSTORE, o APK sai sem assinatura em build/sem-assinatura.apk
# (é assim que lojas como o F-Droid compilam: elas assinam depois).
set -euo pipefail
cd "$(dirname "$0")"

SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}"
if [ -z "$SDK" ]; then
  echo "Defina ANDROID_SDK_ROOT (ou ANDROID_HOME) apontando para o Android SDK." >&2
  exit 1
fi
if [ -n "${JAVA_HOME:-}" ]; then
  export PATH="$JAVA_HOME/bin:$PATH"
fi
BT_VERSION="${BUILD_TOOLS_VERSION:-$(ls "$SDK/build-tools" | sort -V | tail -n 1)}"
BT="$SDK/build-tools/$BT_VERSION"
ANDROID_JAR="$SDK/platforms/android-34/android.jar"

VERSAO="1.5.0"; CODIGO=11
BUILD=build
rm -rf "$BUILD"
mkdir -p "$BUILD/classes" "$BUILD/dex" "$BUILD/gen"

"$BT/aapt2" compile --dir app/src/main/res -o "$BUILD/app-res.zip"
"$BT/aapt2" link -o "$BUILD/base.apk" -I "$ANDROID_JAR" \
  --manifest app/src/main/AndroidManifest.xml --java "$BUILD/gen" \
  --min-sdk-version 29 --target-sdk-version 34 \
  --version-code "$CODIGO" --version-name "$VERSAO" "$BUILD/app-res.zip"

find app/src/main/java "$BUILD/gen" -name '*.java' > "$BUILD/fontes.txt"
javac -encoding UTF-8 -source 8 -target 8 -cp "$ANDROID_JAR" \
  -d "$BUILD/classes" @"$BUILD/fontes.txt"
find "$BUILD/classes" -name '*.class' > "$BUILD/classes.txt"
"$BT/d8" --min-api 29 --lib "$ANDROID_JAR" --output "$BUILD/dex" @"$BUILD/classes.txt"

cp "$BUILD/base.apk" "$BUILD/sem-assinatura.apk"
(cd "$BUILD/dex" && zip -q "../sem-assinatura.apk" classes*.dex)
"$BT/zipalign" -f 4 "$BUILD/sem-assinatura.apk" "$BUILD/alinhado.apk"

if [ -n "${KEYSTORE:-}" ]; then
  SAIDA="BaixadorDeVideos-$VERSAO.apk"
  "$BT/apksigner" sign --ks "$KEYSTORE" \
    --ks-pass "pass:${KEYSTORE_PASS:?defina KEYSTORE_PASS}" \
    --key-pass "pass:${KEY_PASS:-$KEYSTORE_PASS}" \
    --ks-key-alias "${KEY_ALIAS:-baixador}" \
    --out "$SAIDA" "$BUILD/alinhado.apk"
  "$BT/apksigner" verify --verbose "$SAIDA" | sed -n '1,4p'
  echo "APK assinado: $SAIDA"
else
  cp "$BUILD/alinhado.apk" "$BUILD/sem-assinatura.apk"
  echo "APK sem assinatura: $BUILD/sem-assinatura.apk"
  echo "Para assinar, defina KEYSTORE, KEYSTORE_PASS e rode de novo."
fi
"$BT/aapt2" dump badging "$BUILD/alinhado.apk" | sed -n '1,8p'
