#!/usr/bin/env bash
# Inspect local tools by default. Only --device contacts ADB.
set -euo pipefail
export MSYS_NO_PATHCONV=1
case "${1:-}" in
  "") ;;
  --device)
    command -v adb >/dev/null || { echo "Missing adb"; exit 1; }
    devices=$(adb devices)
    status=$(printf '%s\n' "$devices" | tr -d '\r' | awk 'NR > 1 && NF >= 2 { n++; state=$2 } END { if(n==1) print state; else print "count=" (n+0) }')
    if [[ "$status" != device ]]; then
      echo "Need exactly one authorized Android device ($status). Stock rabbitOS may have no ADB."
      exit 1
    fi
    api=$(adb shell getprop ro.build.version.sdk | tr -d '\r')
    [[ "$api" == 34 ]] || { echo "Expected Android 14 (API 34). Stop before installing."; exit 1; }
    home=$(adb shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME | tr -d '\r' | tail -n 1)
    case "$home" in
      android/*|*/ResolverActivity*|*ChooserActivity*) echo "Choose a default Home before continuing."; exit 1 ;;
      */*) printf 'Current Home (save locally): %s\n' "$home" ;;
      *) echo "No Home resolved. Stop."; exit 1 ;;
    esac
    echo "API 34 detected. Confirm this is the intended R1 before any changes."
    exit 0 ;;
  *) echo "Usage: bash scripts/preflight.sh [--device]"; exit 2 ;;
esac
failed=0
missing() { echo "Check $1"; failed=1; }
sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
[[ -n "$sdk" ]] || missing ANDROID_HOME
for cmd in java javac keytool adb fastboot; do
  command -v "$cmd" >/dev/null || missing "$cmd"
done
for cmd in java javac; do
  bin="$cmd"
  if [[ -n "${JAVA_HOME:-}" ]]; then bin="$JAVA_HOME/bin/$cmd"; fi
  "$bin" -version 2>&1 | grep -Eq '(version "|javac )17([."]|$)' || missing "$cmd 17"
done
py=$(command -v python3 || command -v python || echo python3)
"$py" -c 'import sys; sys.exit(sys.version_info.major != 3)' 2>/dev/null || missing 'Python 3'
[[ -f "$sdk/platforms/android-34/android.jar" ]] || missing 'SDK Platform 34'
for tool in aapt2 d8 zipalign apksigner; do
  base="$sdk/build-tools/34.0.0/$tool"
  [[ -f "$base" || -f "$base.exe" || -f "$base.bat" ]] || missing "Build Tools 34.0.0 ($tool)"
done
if [[ "$failed" == 0 ]]; then echo "Host tools found. No device checks performed."; fi
exit "$failed"
