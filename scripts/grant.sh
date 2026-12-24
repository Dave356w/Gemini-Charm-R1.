#!/usr/bin/env bash
# Optional permissions for the launcher. Review docs/SETUP.md first.
set -euo pipefail
export MSYS_NO_PATHCONV=1
ADB="${ADB:-adb}"
sh() { "$ADB" shell "$@"; }
get() { sh settings get "$1" "$2" | tr -d '\r'; }
sh pm path com.charm.launcher | grep -q '^package:' || { echo 'Check device and Charm installation.'; exit 1; }
read -r -p 'Enable screen access, notifications, calendar, Bluetooth and system setting changes for Charm? Type YES: ' answer
[[ "$answer" = YES ]] || exit 1
sh pm grant com.charm.launcher android.permission.READ_CALENDAR
sh pm grant com.charm.launcher android.permission.BLUETOOTH_CONNECT
sh cmd notification allow_listener com.charm.launcher/com.charm.launcher.MediaListener
sh appops set com.charm.launcher WRITE_SETTINGS allow
# Lets the watch face turn the button service back on (5.2 and later)
sh pm grant com.charm.launcher android.permission.WRITE_SECURE_SETTINGS || echo "WRITE_SECURE_SETTINGS not granted: needs launcher 5.2"
sh pm grant com.google.android.deskclock android.permission.POST_NOTIFICATIONS || echo "Google Clock not installed: skipped"  # without it alarms never ring
svc=com.charm.launcher/.LockService
cur="$(get secure enabled_accessibility_services)"
case ":$cur:" in
  *":$svc:"* | *":com.charm.launcher/com.charm.launcher.LockService:"*) ;;
  ::|:null:) sh settings put secure enabled_accessibility_services "$svc" ;;
  *) sh settings put secure enabled_accessibility_services "$cur:$svc" ;;
esac
sh settings put secure accessibility_enabled 1
echo "Check Charm in Accessibility and Notification access."
