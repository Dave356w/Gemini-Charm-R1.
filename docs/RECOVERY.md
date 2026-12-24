# Recovery and troubleshooting

Start with one R1 on a data cable. Keep the previous launcher installed and USB debugging authorized during setup. Save the original Home component before changing it. Never flash another owner's partitions or run device-specific boot scripts as a launcher fix.

| Symptom | First check |
|---|---|
| No device in `adb devices` | Try another data cable and port. Unlock and accept the USB prompt for your computer. Check Developer options and USB debugging again after restarting. If root debugging dropped USB, restart normally. |
| Screen stays off | From an already authorized computer try `adb shell input keyevent KEYCODE_WAKEUP`. If accessible, [undo the remap](BUTTON.md#undo-before-uninstalling-charm). |
| Home crashes or loops | Run `adb shell am start -a android.settings.HOME_SETTINGS` and select the old launcher. If necessary use the saved component as shown below. |
| App update rejected | Check the package, version and source. A signing mismatch or downgrade can block updates. Keep the working installation. Do not uninstall just to bypass the error. |
| Wheel only changes volume | Pause active media. Check Settings → Accessibility → Charm and restart the launcher. After a force-stop, reopen Home and press the remapped side button once to restore the service. |
| Side button still sleeps immediately | Check the active mtk-kpd layout and LockService. See [button setup](BUTTON.md). |
| Live stays on the Gemini screen | Open Gemini directly. Finish sign-in, allow microphone access, use English and verify Live works there. Then retry the star. |
| Missing media or alerts | Check notification access for Charm and notifications for Clock. Test a near-term alarm with a backup alarm elsewhere. |
| Already in fastboot | Run `fastboot devices`. Only if your R1 is listed, run `fastboot reboot`. Windows may need WinUSB for `0E8D:201C`. Avoid bootloader reboots. |

## Return to the previous Android launcher

1. [Undo any Charm button override](BUTTON.md#undo-before-uninstalling-charm) while Charm is still installed. Confirm the power key works.
2. In Settings → Apps → Default apps → Home app select your previous launcher. Alternatively replace OLD_PACKAGE/OLD_ACTIVITY below with the exact component recorded during setup.

   ```bash
   adb shell cmd package set-home-activity OLD_PACKAGE/OLD_ACTIVITY
   adb shell am start -a android.intent.action.MAIN -c android.intent.category.HOME
   ```

3. Verify the old Home opens. Turn off Charm under Accessibility and Notification access. If you want to delete Charm and its local data, run `adb uninstall com.charm.launcher`. Review any Clock permission you changed separately.

## Returning to rabbitOS

Removing Charm leaves Android installed. Restoring firmware is a separate, potentially destructive operation. The project has **not** tested restoring a stock device. Start with [Rabbit’s official return-to-stock guidance](https://hole.rabbit.tech/support/article/unlock-bootloader-rabbit-r1). If the device cannot boot or your own backup is missing, stop before writing partitions. When asking for help, include the build, Charm version, last successful step and sanitized error. Omit device IDs, backups, account details and raw logs.
