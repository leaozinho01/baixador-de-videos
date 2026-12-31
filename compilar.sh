#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
export JAVA_HOME="${JAVA_HOME:-$HOME/workspace/tools/jdk17}"
SDK="$HOME/workspace/tools/sdk"
BT="$SDK/build-tools/37.0.0"
ANDROID_JAR="$SDK/platforms/android-34/android.jar"
export PATH="$JAVA_HOME/bin:$PATH"
VERSAO="1.2.0"; CODIGO=3
BUILD=build
rm -rf "$BUILD"
mkdir -p "$BUILD/classes" "$BUILD/dex" "$BUILD/gen"
"$BT/aapt2" compile --dir app/src/main/res -o "$BUILD/app-res.zip"
"$BT/aapt2" link -o "$BUILD/base.apk" -I "$ANDROID_JAR" \
  --manifest app/src/main/AndroidManifest.xml --java "$BUILD/gen" \
  --min-sdk-version 29 --target-sdk-version 34 \
  --version-code $CODIGO --version-name "$VERSAO" "$BUILD/app-res.zip"
find app/src/main/java "$BUILD/gen" -name '*.java' > "$BUILD/fontes.txt"
javac -encoding UTF-8 -source 8 -target 8 -cp "$ANDROID_JAR" -d "$BUILD/classes" @"$BUILD/fontes.txt"
find "$BUILD/classes" -name '*.class' > "$BUILD/classes.txt"
"$BT/d8" --min-api 29 --lib "$ANDROID_JAR" --output "$BUILD/dex" @"$BUILD/classes.txt"
cp "$BUILD/base.apk" "$BUILD/sem-assinatura.apk"
(cd "$BUILD/dex" && zip -q "../sem-assinatura.apk" classes*.dex)
"$BT/zipalign" -f 4 "$BUILD/sem-assinatura.apk" "$BUILD/alinhado.apk"
# Assinatura com a sua própria chave (nunca publique a chave nem as senhas):
#   BAIXADOR_KEYSTORE=/caminho/para/sua.keystore BAIXADOR_KS_PASS=... BAIXADOR_KEY_PASS=... ./compilar.sh
KEYSTORE="${BAIXADOR_KEYSTORE:-baixador.keystore}"
: "${BAIXADOR_KS_PASS:?Defina BAIXADOR_KS_PASS no ambiente}"
: "${BAIXADOR_KEY_PASS:?Defina BAIXADOR_KEY_PASS no ambiente}"
if [ ! -f "$KEYSTORE" ]; then
  keytool -genkeypair -keystore "$KEYSTORE" -storepass "$BAIXADOR_KS_PASS" -keypass "$BAIXADOR_KEY_PASS" \
    -alias baixador -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Baixador de Videos, O=Lucas, C=BR"
fi
SAIDA="$HOME/workspace/your_files/baixador-de-videos/BaixadorDeVideos-$VERSAO.apk"
mkdir -p "$(dirname "$SAIDA")"
"$BT/apksigner" sign --ks "$KEYSTORE" --ks-pass "pass:$BAIXADOR_KS_PASS" --key-pass "pass:$BAIXADOR_KEY_PASS" \
  --out "$SAIDA" "$BUILD/alinhado.apk"
"$BT/apksigner" verify --verbose "$SAIDA" | sed -n '1,4p'
"$BT/aapt2" dump badging "$SAIDA" | sed -n '1,8p'
"$BT/aapt2" dump permissions "$SAIDA"
sha256sum "$SAIDA"
ls -lh "$SAIDA"
