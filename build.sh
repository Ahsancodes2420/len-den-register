#!/usr/bin/env bash
# Builds Len-Den-Register.apk with plain javac + Android build-tools (no Gradle).
# Works on GitHub Actions (ANDROID_HOME/JAVA_HOME set) and locally
# (toolchain under ~/workspace/tools).
set -euo pipefail
cd "$(dirname "$0")"

if [ -z "${ANDROID_HOME:-}" ]; then
  TOOLS="${TOOLS:-$HOME/workspace/tools}"
  export ANDROID_HOME="$TOOLS/android-sdk"
  export JAVA_HOME="${JAVA_HOME:-$TOOLS/jdk17}"
fi
export PATH="$JAVA_HOME/bin:$PATH"
BT="$ANDROID_HOME/build-tools/34.0.0"
ANDROID_JAR="$ANDROID_HOME/platforms/android-34/android.jar"
OUT="build"
APK="Len-Den-Register.apk"

rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex"

echo "== resources =="
"$BT/aapt2" compile --dir res -o "$OUT/res.zip"
"$BT/aapt2" link -o "$OUT/unsigned.apk" -I "$ANDROID_JAR" \
    --manifest AndroidManifest.xml --java "$OUT/gen" "$OUT/res.zip"

echo "== javac =="
find src "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
"$JAVA_HOME/bin/javac" -encoding UTF-8 -source 8 -target 8 -classpath "$ANDROID_JAR" \
    -d "$OUT/classes" @"$OUT/sources.txt"

echo "== d8 =="
"$BT/d8" --lib "$ANDROID_JAR" --min-api 24 --output "$OUT/dex" \
    $(find "$OUT/classes" -name '*.class')

echo "== package =="
cp "$OUT/unsigned.apk" "$OUT/with-dex.apk"
(cd "$OUT/dex" && zip -q ../with-dex.apk classes.dex)
"$BT/zipalign" -f 4 "$OUT/with-dex.apk" "$OUT/aligned.apk"

echo "== sign (debug key, fine for direct sharing) =="
if [ ! -f debug.keystore ]; then
    "$JAVA_HOME/bin/keytool" -genkeypair -keystore debug.keystore \
        -storepass android -keypass android -alias androiddebugkey \
        -keyalg RSA -keysize 2048 -validity 10000 \
        -dname "CN=Android Debug,O=Len-Den Register,C=IN" >/dev/null 2>&1
fi
"$BT/apksigner" sign --ks debug.keystore --ks-pass pass:android \
    --key-pass pass:android --out "$APK" "$OUT/aligned.apk"

echo "== verify =="
"$BT/apksigner" verify --verbose "$APK" | head -5
"$BT/aapt" dump badging "$APK" | grep -E "package:|sdkVersion|targetSdkVersion|application-label:" || true
ls -lh "$APK"
echo "Built $APK"
