#!/system/bin/sh
# Run with sh on the R1. No reboot or privilege escalation.
set -eu
dir=/data/system/devices/keylayout
dest=$dir/mtk-kpd.kl
record=$dir/.charm-116-installed
fail() { echo "$*" >&2; exit 1; }
render() {
  awk '
    $1=="key" && ($2=="116" || $2=="0x74" || $2=="0X74") {
      count++
      if ($3!="POWER") bad=1
      sub(/POWER/, "F12")
    }
    { print }
    END { if (count!=1 || bad) exit 1 }
  ' "$1"
}
case ${1:-} in
  preview) render "${2:?provide a key layout}" || fail "Expected one POWER mapping at scan 116."
           exit 0 ;;
  install|undo) ;;
  *) fail "Use preview FILE, install FILE or undo" ;;
esac
[ "$(id -u)" = 0 ] || fail "Requires an existing root shell. Do not use adb root."
[ "$(getprop ro.build.version.sdk)" = 34 ] || fail "Only Android 14 is supported."
case "$1" in
  undo)
    [ -f "$record" ] && [ -f "$dest" ] && cmp -s "$record" "$dest" ||
      fail "No matching Charm override. Leaving layout intact."
    rm "$dest"
    rm "$record"
    echo "Override removed. Restart normally."
    exit 0 ;;
esac
src=${2:?provide the active system layout}
case "$src" in
  /system/usr/keylayout/*.kl|/vendor/usr/keylayout/*.kl|/odm/usr/keylayout/*.kl|/product/usr/keylayout/*.kl) ;;
  *) fail "Expected a system layout path." ;;
esac
[ -f "$src" ] || fail "Missing source."
dumpsys input | awk -v path="$src" '
  /^[[:space:]]*Device -?[0-9]+:/ { keypad=($NF=="mtk-kpd") }
  keypad && $1=="KeyLayoutFile:" && $2==path { found=1 }
  END { exit !found }
' || fail "Cannot confirm active mtk-kpd layout. Stop."
[ ! -e "$dest" ] && [ ! -e "$record" ] || fail "Existing override or record. Stop."
umask 022
mkdir -p "$dir"
restorecon /data/system/devices "$dir"
tmp=$(mktemp "$dir/.charm.XXXXXX")
trap 'rm -f "$tmp"' EXIT
render "$src" > "$tmp" || fail "Expected one POWER mapping at scan 116."
chown system:system "$tmp"
chmod 0644 "$tmp"
restorecon "$tmp"
# Exclusive creation prevents clobbering another layout.
(set -C; cat "$tmp" > "$record")
ln "$tmp" "$dest" || { rm "$record"; fail "Could not create override."; }
echo "Override installed. Restart normally and verify the active layout."
