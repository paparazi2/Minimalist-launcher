#!/usr/bin/env bash
# Build still-launcher.apk without Gradle.
# Needs: JDK 17, Android SDK platform 34 + build-tools 34 (ANDROID_HOME set).
set -euo pipefail

cd "$(dirname "$0")"
SDK="${ANDROID_HOME:?Set ANDROID_HOME to your Android SDK directory}"
BT="$SDK/build-tools/34.0.0"
ANDROID_JAR="$SDK/platforms/android-34/android.jar"
OUT=build
rm -rf "$OUT"
mkdir -p "$OUT/res" "$OUT/classes" "$OUT/dex"

# 1. Compile resources
"$BT/aapt2" compile --dir app/src/main/res -o "$OUT/res.zip"

# 2. Link resources + manifest into an unsigned APK skeleton
"$BT/aapt2" link \
  -o "$OUT/unsigned.apk" \
  -I "$ANDROID_JAR" \
  --manifest app/src/main/AndroidManifest.xml \
  "$OUT/res.zip"

# 3. Compile Java
find app/src/main/java -name '*.java' > "$OUT/sources.txt"
javac -encoding UTF-8 -source 17 -target 17 -classpath "$ANDROID_JAR" \
  -d "$OUT/classes" @"$OUT/sources.txt"

# 4. Dex
"$BT/d8" --min-api 26 --lib "$ANDROID_JAR" --output "$OUT/dex" \
  $(find "$OUT/classes" -name '*.class')

# 5. Add dex to the APK, align, sign
cd "$OUT/dex" && zip -q ../unsigned.apk classes.dex && cd ../..
"$BT/zipalign" -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

if [ ! -f debug.keystore ]; then
  keytool -genkeypair -keystore debug.keystore -alias still \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass android -keypass android \
    -dname "CN=Still Launcher,O=Aditya Yadav,C=IN"
fi

"$BT/apksigner" sign --ks debug.keystore --ks-pass pass:android \
  --key-pass pass:android --out still-launcher.apk "$OUT/aligned.apk"

echo "Built still-launcher.apk"
