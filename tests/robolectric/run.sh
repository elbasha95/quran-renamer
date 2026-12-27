#!/usr/bin/env bash
# Robolectric UI launch tests: opens MainActivity for real (onCreate + buildUi)
# on SDK 30/33/35 and asserts the main screen shows (no fallback error screen).
# Deps are fetched once into ~/workspace/.robo/lib by fetch.py.
set -euo pipefail
cd "$(dirname "$0")/../.."
TOOLS="$PWD/../whatsapp-direct/tools"
export JAVA_HOME="$TOOLS/jdk"
export PATH="$JAVA_HOME/bin:$PATH"
ANDROID_JAR="$TOOLS/android-sdk/platforms/android-35/android.jar"
LIB="$HOME/workspace/.robo/lib"
if [ ! -d "$LIB" ]; then
  python3 tests/robolectric/fetch.py
fi
OUT="$PWD/build/robolectric"
rm -rf "$OUT"
mkdir -p "$OUT/classes" "$OUT/gen"
# R class from resources (same as build.sh link step, into a temp apk)
BT="$TOOLS/android-sdk/build-tools/34.0.0"
"$BT/aapt2" compile --dir app/res -o "$OUT/res.zip"
"$BT/aapt2" link -I "$ANDROID_JAR" --manifest app/AndroidManifest.xml \
  --java "$OUT/gen" -o "$OUT/tmp.apk" "$OUT/res.zip"
CP="$ANDROID_JAR:$(ls "$LIB"/*.jar | tr '\n' ':')"
find app/src "$OUT/gen" tests/robolectric -name '*.java' > "$OUT/sources.txt"
javac -encoding UTF-8 -cp "$CP" -d "$OUT/classes" @"$OUT/sources.txt"
PROXY_OPTS="$(python3 - <<'PY'
import os, urllib.parse
u = urllib.parse.urlparse(os.environ.get("https_proxy") or os.environ.get("HTTPS_PROXY") or "")
if u.hostname:
    opts = [f"-Dhttps.proxyHost={u.hostname}", f"-Dhttps.proxyPort={u.port or 443}",
            f"-Dhttp.proxyHost={u.hostname}", f"-Dhttp.proxyPort={u.port or 80}"]
    if u.username: opts.append(f"-Dhttps.proxyUser={urllib.parse.unquote(u.username)}")
    if u.password: opts.append(f"-Dhttps.proxyPassword={urllib.parse.unquote(u.password)}")
    print(" ".join(opts))
PY
)"
# shellcheck disable=SC2086
mkdir -p "$HOME/workspace/.robo/android-all"
for v in 11-robolectric-6757853-i7 13-robolectric-9030017-i7 15-robolectric-12650502-i7; do
  src="$HOME/.m2/repository/org/robolectric/android-all-instrumented/$v/android-all-instrumented-$v.jar"
  if [ ! -f "$src" ]; then
    mkdir -p "$(dirname "$src")"
    python3 -c "import urllib.request,sys; urllib.request.urlretrieve(sys.argv[1], sys.argv[2])" \
      "https://repo1.maven.org/maven2/org/robolectric/android-all-instrumented/$v/android-all-instrumented-$v.jar" "$src"
  fi
  ln -sf "$src" "$HOME/workspace/.robo/android-all/android-all-instrumented-$v.jar"
done
java -Dfile.encoding=UTF-8 -Drobolectric.offline=true \
  -Drobolectric.dependency.dir="$HOME/workspace/.robo/android-all" \
  $PROXY_OPTS -cp "$OUT/classes:$CP" \
  com.mohamed.quranrenamer.RunOne launch30 launch33 launch35
echo "ROBOLECTRIC OK"
