# Build Gemini Charm for a Rabbit R1

Use this guide when helping an owner start from stock rabbitOS, resume a conversion or update an existing launcher. Work in checkpoints. A request to build authorizes the local build. It does not by itself authorize wiping a device, accepting warranty terms or changing its default Home.

## 1. Establish the starting point

Read [setup](docs/SETUP.md), [recovery](docs/RECOVERY.md) and the [launcher manifest](android-launcher/AndroidManifest.xml). Check the current checkout and preserve local edits. Identify the host OS and shell. Ask only for missing device state. Never ask the owner to paste an IMEI, serial, account credential, signing password or backup into chat.

| Current state | Next action |
|---|---|
| No physical access or build only | Complete section 2 locally. Report the APK path and what remains on device. |
| Stock rabbitOS, even with developer mode enabled | Build first, then use section 3. Stock may expose no ADB device. |
| Android 14 already booting | Skip conversion. Follow sections 2 and 4. |
| Charm already installed | Check signing identity before updating. Preserve the existing Home and button configuration. |
| Boot loop, fastboot, missing backup or uncertain prior modifications | Prioritize [recovery](docs/RECOVERY.md). Identify the last successful step before considering writes. |

## 2. Build before changing the R1

Use Bash from the repository root. On Windows, clone into a folder without a trailing period. For a fresh checkout from a parent folder use `git clone https://github.com/Dave356w/Gemini-Charm-R1..git Charm`, then `cd Charm`. The period before `.git` is part of the repository name. A cloud coding agent cannot assume it has access to the owner’s USB device or private signing key.

Run `bash scripts/preflight.sh`. This checks local tools without contacting the R1. Fix missing prerequisites using [setup](docs/SETUP.md#3-build-and-install). Match [CI](.github/workflows/check.yml) with JDK 17, Python 3, Android Platform 34 and Build Tools 34.0.0. Put Platform Tools on PATH and set ANDROID_HOME. Review the [build script](android-launcher/build_apk.sh) before signing.

```bash
test_dir=$(mktemp -d)
javac -d "$test_dir" android-launcher/src/com/charm/launcher/WheelPolicy.java android-launcher/tests/WheelPolicyTest.java
java -ea -cp "$test_dir" com.charm.launcher.WheelPolicyTest
```

Expect 23 assertions to pass for 10.9. Resolve failures before installing. For a first installation let the owner run `bash android-launcher/build_apk.sh init` in a private terminal once. Keep the key outside Git, normally at `~/.charm/r1.p12`. Back it up privately. For upgrades, reuse the original trusted key. Never substitute the old public debug key or a disposable CI key.

Run `bash android-launcher/build_apk.sh`. The owner enters the password at the local prompt. Verify successful signing, record the public certificate fingerprint locally and locate `android-launcher/charm-launcher.apk`. If signing is unavailable, run the tests and report the signing step as pending. Do not publish binaries, secrets or device data.

## 3. Stock rabbitOS checkpoint

Charm is an Android launcher. Building the APK leaves rabbitOS unchanged. The project has run on one converted R1 and has not validated an end-to-end stock conversion or stock restore.

1. **Explain the consequences first.** Rabbit says enabling developer mode permanently voids the warranty. Unlocking wipes data and flashing can leave the R1 unusable. Let the owner decide whether to continue. They must personally handle account sign-in, warranty acknowledgement and device identifiers.
2. **Plan recovery before unlocking.** Read [Rabbit’s developer and restore guide](https://hole.rabbit.tech/support/article/unlock-bootloader-rabbit-r1) and locate its stock recovery tool. Back up recoverable personal data separately. Confirm a private, device-specific backup and recovery plan with the owner. A partition copy excluding userdata does not preserve personal files. If recovery or backup procedures are unclear, stop before modifying the device.
3. **Use the official path.** For a linked R1, the owner opens OS3 → Settings → r1 and follows Rabbit’s current developer-mode instructions. With the device online, check the device modification setting for unlock authorization. Authorization and actual bootloader state are separate. If unavailable, pause and resolve eligibility through Rabbit. Do not bypass device protections.
4. **Assess Android compatibility separately.** Compare the current R1, image provenance and published checksums where available with the [reference configuration](docs/SETUP.md#1-install-android-14). The reference is LineageOS 21 arm64_bgN with Google apps over the R1 vendor image. Rabbit does not supply Charm or support third-party ROM installation. Community reports are context, not universal flash scripts.
5. **Before a destructive action**, describe the target, exact operation, data loss and recovery route. Obtain explicit authorization for the specific operation if not already given. Never guess partition names, slots or image variants. Do not use another R1’s backup. If a matching documented procedure cannot be established, stop at the prepared APK and explain the gap. Resume after Android 14 boots and the owner finishes setup.

## 4. Install on Android 14

- Enable USB debugging on Android and let the owner approve their computer. Disconnect other devices and emulators. Run `bash scripts/preflight.sh --device`. It checks ADB state, API 34 and the default Home component. It cannot prove hardware identity. Confirm the target physically and save the old Home component privately. Keep that launcher installed.
- For an update, check the installed package and certificate against the trusted build. If the signer differs, stop and explain [migration](docs/SETUP.md). Never auto-uninstall, downgrade, clear app data or reset the device.
- With installation authorized, follow [setup steps 3–5](docs/SETUP.md#3-build-and-install). Require an install success, open Charm by touch and verify the fallback launcher before changing Home. Leave the power key alone.
- Explain the capabilities in [grant.sh](scripts/grant.sh) before granting access. Let the owner decide whether to enable them. Do not pipe answers into the prompt. Allow sign-in and microphone prompts to be handled privately. Confirm Gemini Live works directly in Gemini before testing the star.
- Treat the [side-button override](docs/BUTTON.md) as an optional, experimental follow-up. Check the alternate wake method and undo procedure first. Avoid `adb root` and `adb reboot bootloader` on this build. Revert any Charm remap before uninstalling.

## 5. Verify and hand off

Check Home and Apps, Wi-Fi, paired Bluetooth audio, wheel volume during playback and navigation while paused. Test Live, camera, alerts, alarm delivery, sleep and wake only when available and authorized. Use the [feature list](README.md#what-you-can-do-in-109). Do not count emulator results or another owner’s tests as a pass on this R1.

Report the starting state, source revision, tests passed or skipped, APK location, signing check, device changes, last working checkpoint and next action. Include the [rollback route](docs/RECOVERY.md). If no device was connected, say so explicitly. Keep all logs and screenshots free of personal information.
