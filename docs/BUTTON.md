# Side button on Android 14

**Experimental.** The working R1 maps scan 116 on `mtk-kpd` to F12. The original override was unavailable. [This helper](../scripts/r1_button.sh) generates `/data/system/devices/keylayout/mtk-kpd.kl` from your active layout, retaining the other keys. The install and undo commands have not been tested on an R1. A device-specific file or another layout with higher priority may prevent this override from loading.

**You can stop here and use touch.** Remapping removes normal power-button behavior and may prevent wake. Do this only if you already have working root via `su`, a second way to wake the screen and an authorized USB connection that works with the display off. Keep the original launcher and read [recovery](RECOVERY.md) first. Never run `adb root` on this setup.

## Identify your hardware

From the repo root with one R1 connected, run these commands in Bash.

```bash
export MSYS_NO_PATHCONV=1
adb shell dumpsys input | grep -A 16 'Device .*: mtk-kpd'
adb shell getevent -l
```

Note the **KeyLayoutFile** under that device. Briefly press the side button and roll the wheel. Stop with Ctrl+C. Expect KEY_POWER (116) on the keypad and KEY_UP / KEY_DOWN (103 / 108) on the wheel. If permissions block this check or the device differs, stop. The wheel needs no new layout.

If the active file is already under /data, leave it alone. If it already maps 116 to F12, skip installation and check the accessibility service.

## Preview and install

Set LAYOUT below to the exact path you saw. The path shown is an example. Save the original on your computer in a new private folder outside the repo. Never edit the system copy.

```bash
LAYOUT=/system/usr/keylayout/Generic.kl
mkdir "$HOME/charm-original" && adb pull "$LAYOUT" "$HOME/charm-original/active.kl"
adb push scripts/r1_button.sh /data/local/tmp/r1_button.sh
adb shell sh /data/local/tmp/r1_button.sh preview "$LAYOUT" > "$HOME/charm-original/preview.kl"
diff -u "$HOME/charm-original/active.kl" "$HOME/charm-original/preview.kl"
```

Proceed only if all commands succeeded and diff shows exactly one POWER → F12 change. Make sure Charm is Home and its accessibility service is running. Check that `adb shell su -c id` returns uid=0. If any check fails, stop. Run the following from the same Bash session.

```bash
adb shell "su -c 'sh /data/local/tmp/r1_button.sh install $LAYOUT'"
```

Only after the success message, run `adb reboot`. Recheck dumpsys for the new file. The raw Linux event still says KEY_POWER. Test double press for Controls, triple for Back and hold for Live. Try sleep and wake last with USB attached. Simulated key events cannot validate this service.

## Undo before uninstalling Charm

If needed, push the script again. Run the following and wait for confirmation before a normal restart.

```bash
adb shell "su -c 'sh /data/local/tmp/r1_button.sh undo'"
```

Run `adb reboot`, confirm the original layout is active and check sleep and wake. Undo refuses a missing or changed file. If it refuses, keep Charm installed and compare the files with your saved copy. Do not remove an unknown override.
