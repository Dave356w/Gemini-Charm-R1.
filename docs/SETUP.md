# Install Gemini Charm from source

**Using a coding agent?** Start with [AGENTS.md](../AGENTS.md). Run `bash scripts/preflight.sh` to check your computer before connecting the R1.

**Coming from a previous build?** The old signing key was public. This project uses your own private key. Android will reject an update signed by a different key. Before removing an older install, restore normal power-button behavior and switch to your previous Home app using [recovery](RECOVERY.md). Uninstalling deletes Charm's local data. A button override installed by another method needs its original reversal procedure.

**New to Charm?** This is a launcher for an unlocked Android 14 Rabbit R1. There is no Creations QR code. Start with touch and leave the power key alone until Home works. Only one R1 has been used for development. A clean install from stock has not been validated.

**Risk:** unlocking and flashing wipes the R1, can leave it unusable and requires a separate recovery plan. You do this at your own risk. Charm does not run on stock rabbitOS.

## 1. Install Android 14

First read [Rabbit’s official developer mode, unlock and stock recovery instructions](https://hole.rabbit.tech/support/article/unlock-bootloader-rabbit-r1). Rabbit states that enabling developer mode permanently voids the warranty. Back up personal data and confirm recovery options before unlocking. Enter account and device information only in Rabbit’s interface.

This repository builds the launcher. It does not provide a firmware installer. [Doug Belshaw’s LineageOS report](https://substrate.dougbelshaw.com/rabbit-r1-android) describes one community setup. Confirm compatibility with your own device before proceeding.

| Item | Used for Charm |
|---|---|
| Image | `lineage-21.0-20250621-UNOFFICIAL-arm64_bgN` (Android 14, `userdebug`, with Google apps), from [Andy Yan's GSI builds](https://sourceforge.net/projects/andyyan-gsi/files/) |
| Vendor partition | Rabbit's own Android 12 |

Before unlocking or flashing, prepare a private device backup where supported and keep the copy somewhere permanent. It contains your R1's own IDs, so never publish it.

Other images are untested.

## 2. Prepare your computer and apps

Install [Android Platform Tools](https://developer.android.com/tools/releases/platform-tools) and add the extracted directory to PATH. Download the [project ZIP](https://github.com/Dave356w/Gemini-Charm-R1./archive/refs/heads/main.zip) and extract it. Open Terminal on Mac or Linux, or Git Bash on Windows, in the folder containing README.md and scripts. On Windows, extract to a folder named `Charm` without a trailing period. You will need a JDK and the Android SDK.

On Android, tap Build number seven times under Settings → About phone. Turn on USB debugging under Developer options. Connect with a data cable, unlock the screen and approve your computer.

```bash
export MSYS_NO_PATHCONV=1
adb devices
adb shell getprop ro.build.version.release
adb shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME
```

Alternatively, `bash scripts/preflight.sh --device` checks these conditions without printing serial numbers. Expect one device marked **device** and Android **14**. Save the final package/activity line for [rollback](RECOVERY.md). If it shows a chooser, select a default launcher first and repeat. Keep that launcher installed.

Install the apps you want to use separately. Open Gemini and check that Live works before testing the shortcut.

| App | Package | Needed for |
|---|---|---|
| YouTube Music | `com.google.android.apps.youtube.music` | Idle Music tile |
| Gemini | `com.google.android.apps.bard` | Gemini Live |
| Google Clock | `com.google.android.deskclock` | Alarms and timers |
| Aperture | `org.lineageos.aperture` | Camera |
| Glimpse | `org.lineageos.glimpse` | Opening photos from Aperture |
| Etar | `org.lineageos.etar` | Agenda and calendar. An earlier test on the development R1 reported a Google Calendar crash |

Set the system language to English: Charm finds the Gemini Live button and the alarm's Snooze and Stop buttons by their English names.

## 3. Build and install

Install JDK 17, Python 3 and Android Studio. In SDK Manager install Android SDK Platform 34, Platform Tools and Build Tools 34.0.0 (Show Package Details). Set ANDROID_HOME to the SDK Location shown there. Check `java -version` and `javac -version` both report 17. Use Bash in the extracted project folder.

```bash
# First build only. Choose a unique password when prompted.
bash android-launcher/build_apk.sh init
# Each build. Enter the same password to sign.
bash android-launcher/build_apk.sh
```

Keep `~/.charm/r1.p12` outside the project. Back it up privately and store the password separately. Reuse it for upgrades. The build checks the APK signature and prints the certificate fingerprint. Do not install if verification fails or your fingerprint unexpectedly changes.

```bash
adb install -r android-launcher/charm-launcher.apk
```

Wait for **Success**. On updates with the same key, skip directly to step 5. For a first install, try the launcher before setting Home.

```bash
adb shell am start -n com.charm.launcher/.MainActivity
```

## 4. Choose Home and enable controls

Review [the grant command](../scripts/grant.sh) first. It enables powerful access, including reading screen content and notifications. It also allows Google Clock notifications if installed. Run only if comfortable with all grants.

| Access | Why |
|---|---|
| Accessibility service | Reads the wheel and side button, scrolls other apps, presses the Gemini Live button. It can see screen content |
| Notification access | Notification list, media controls, ringing alarms |
| Calendar, Bluetooth | Next event and agenda; headphone status |
| `WRITE_SETTINGS`, `WRITE_SECURE_SETTINGS` | Brightness and timeout; turning the button service back on |

Charm does not request the `INTERNET` permission.

```bash
adb shell cmd package set-home-activity com.charm.launcher/.MainActivity
bash scripts/grant.sh
adb shell am start -a android.intent.action.MAIN -c android.intent.category.HOME
```

## 5. Test before remapping

See the [10.9 feature guide](../README.md#what-you-can-do-in-109) for supported controls. The maintainer tested Wi-Fi, AirPods and all apps installed on the development R1. To check your own setup, start with these steps.

- Open Controls → Wi-Fi and select **Switch network**. Connect to your network and return to Controls to check the status.
- Open Controls → Bluetooth → **Pair or manage in Settings**. Pair your AirPods or other headphones. Play audio, check that it comes through the headphones and roll the wheel to change the volume.
- Pause playback, open Apps and launch each app you plan to use. Check that you can return Home.
- Tap the star to open Gemini Live. End the session before continuing.
- Pause playback. Roll down on Home to open Apps. Start music and check that the wheel now changes volume.
- Tap Camera to open Aperture. Hold the tile for the selfie shortcut.
- Check notification and calendar access. Verify an alarm actually rings before relying on it.

For button presses, follow the [experimental side-button guide](BUTTON.md). Only attempt the remap if you can recover with USB. See [troubleshooting and rollback](RECOVERY.md) for missing controls, a blank screen or a failed update.
