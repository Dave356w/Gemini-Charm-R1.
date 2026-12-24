#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
umask 077

# Works on Linux/ChromeOS and on Windows (Git Bash). Default SDK locations, first match wins.
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [ -z "$SDK" ]; then
  for d in "$HOME/Android/Sdk" /opt/android-sdk-linux; do [ -d "$d" ] && { SDK="$d"; break; }; done
fi
BT="$SDK/build-tools/34.0.0"
ANDROID_JAR="$SDK/platforms/android-34/android.jar"

# On Windows some build tools are .bat wrappers; prefer them when present.
tool() { if [ -f "$BT/$1.bat" ]; then echo "$BT/$1.bat"; else echo "$BT/$1"; fi; }
JAVAC="javac"; KEYTOOL="keytool"
if [ -n "${JAVA_HOME:-}" ]; then JAVAC="$JAVA_HOME/bin/javac"; KEYTOOL="$JAVA_HOME/bin/keytool"; fi
PY="$(command -v python3 || command -v python)"
KEYSTORE="${CHARM_KEYSTORE:-$HOME/.charm/r1.p12}"
[[ -f "$ANDROID_JAR" && -d "$BT" ]] || { echo "Install Android SDK platform 34 and build-tools 34.0.0. Check ANDROID_HOME."; exit 1; }
[[ "$KEYSTORE" = /* || "$KEYSTORE" = ?:/* ]] || { echo "Use an absolute keystore path."; exit 1; }
case "${1:-build}" in
  init)
    [[ ! -e "$KEYSTORE" ]] || { echo "Key already exists. Keep it for upgrades."; exit 1; }
    mkdir -p "$(dirname "$KEYSTORE")"
    "$KEYTOOL" -genkeypair -storetype PKCS12 -keystore "$KEYSTORE" -alias charm \
      -keyalg RSA -keysize 3072 -validity 10000 -dname "CN=Charm local build"
    exit 0 ;;
  build) ;;
  *) echo "Usage: bash build_apk.sh [init|build]"; exit 1 ;;
esac
[[ -f "$KEYSTORE" ]] || { echo "Missing local signing key. Restore your key or run with init for a fresh install."; exit 1; }

rm -rf build charm-launcher.apk
mkdir -p build/res build/gen build/obj build/dex

"$BT/aapt2" compile --dir res -o build/res/res.zip
"$BT/aapt2" link -I "$ANDROID_JAR" \
  --manifest AndroidManifest.xml \
  -o build/unsigned.apk \
  --java build/gen \
  build/res/res.zip

"$JAVAC" -encoding UTF-8 -source 8 -target 8 -cp "$ANDROID_JAR" -d build/obj $(find src build/gen -name '*.java')
"$(tool d8)" --lib "$ANDROID_JAR" --min-api 33 --output build/dex $(find build/obj -name '*.class')

"$PY" - << 'PY'
import zipfile
with zipfile.ZipFile("build/unsigned.apk", "a", compression=zipfile.ZIP_DEFLATED) as z:
    z.write("build/dex/classes.dex", "classes.dex")
PY

"$BT/zipalign" -f -p 4 build/unsigned.apk build/aligned.apk

args=()
if [[ -n "${CHARM_SIGNING_PASSWORD:-}" ]]; then
  args+=(--ks-pass env:CHARM_SIGNING_PASSWORD)
fi
"$(tool apksigner)" sign --ks "$KEYSTORE" --ks-key-alias charm "${args[@]}" \
  --out charm-launcher.apk build/aligned.apk
"$(tool apksigner)" verify --print-certs charm-launcher.apk
