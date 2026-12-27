#!/usr/bin/env bash
# Builds QuranRenamer.apk with plain aapt2 + javac + d8 (no Gradle/AndroidX).
# Reuses JDK/Android tooling downloaded for whatsapp-direct.
set -euo pipefail
cd "$(dirname "$0")"
TOOLS="$PWD/../whatsapp-direct/tools"
export JAVA_HOME="$TOOLS/jdk"
export PATH="$JAVA_HOME/bin:$PATH"
SDK="$TOOLS/android-sdk"
BT="$SDK/build-tools/34.0.0"
ANDROID_JAR="$SDK/platforms/android-35/android.jar"
OUT="$PWD/build"
KEYSTORE="$PWD/release.keystore"
KS_PASS="${KS_PASS:?set KS_PASS env var to your keystore password}"

echo "== logic tests (JVM) =="
rm -rf "$OUT/test-classes"
mkdir -p "$OUT/test-classes"
javac -encoding UTF-8 -d "$OUT/test-classes" \
  app/src/com/mohamed/quranrenamer/Surahs.java \
  app/src/com/mohamed/quranrenamer/RenameLogic.java \
  test/TestRenameLogic.java
java -Dfile.encoding=UTF-8 -cp "$OUT/test-classes" TestRenameLogic

rm -rf "$OUT/compiled" "$OUT/classes" "$OUT/dex" "$OUT/gen"
mkdir -p "$OUT/compiled" "$OUT/classes" "$OUT/dex" "$OUT/gen"
echo "== compile resources =="
"$BT/aapt2" compile --dir app/res -o "$OUT/compiled/res.zip"
echo "== link =="
"$BT/aapt2" link -I "$ANDROID_JAR" --manifest app/AndroidManifest.xml \
  --java "$OUT/gen" -o "$OUT/unsigned.apk" "$OUT/compiled/res.zip"
echo "== compile java =="
find app/src "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
javac -encoding UTF-8 -source 8 -target 8 -bootclasspath "$ANDROID_JAR" \
  -d "$OUT/classes" @"$OUT/sources.txt"
echo "== dex =="
"$BT/d8" --lib "$ANDROID_JAR" --min-api 26 --output "$OUT/dex" \
  $(find "$OUT/classes" -name '*.class')
(cd "$OUT/dex" && zip -q "$OUT/unsigned.apk" classes.dex)
echo "== zipalign =="
"$BT/zipalign" -f -p 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"
if [ ! -f "$KEYSTORE" ]; then
  echo "== generate signing keystore =="
  keytool -genkeypair -keystore "$KEYSTORE" -alias quranrenamer \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass "$KS_PASS" -keypass "$KS_PASS" \
    -dname "CN=mohamed, O=Personal, C=EG" >/dev/null 2>&1
fi
echo "== sign =="
mkdir -p "$PWD/../your_files"
"$BT/apksigner" sign --ks "$KEYSTORE" --ks-key-alias quranrenamer \
  --ks-pass "pass:$KS_PASS" --key-pass "pass:$KS_PASS" \
  --out "$PWD/../your_files/QuranRenamer.apk" "$OUT/aligned.apk"
echo "== verify =="
"$BT/apksigner" verify --verbose --print-certs "$PWD/../your_files/QuranRenamer.apk"
"$BT/aapt2" dump badging "$PWD/../your_files/QuranRenamer.apk"
"$BT/aapt2" dump permissions "$PWD/../your_files/QuranRenamer.apk" || true
"$BT/zipalign" -c -p 4 "$PWD/../your_files/QuranRenamer.apk" && echo "zipalign OK"
ls -lh "$PWD/../your_files/QuranRenamer.apk"
sha256sum "$PWD/../your_files/QuranRenamer.apk"
echo "BUILD OK"
