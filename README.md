# Gemini Charm for Rabbit R1

A home screen built for the R1's 480 × 640 display, scroll wheel and side button. Tap the star for Gemini Live, roll through apps, or control music while it plays.

**[Install from source](docs/SETUP.md) · [Side button](docs/BUTTON.md) · [Recovery](docs/RECOVERY.md)**

![Annotated R1 photo showing the Live, Music and Camera shortcuts](docs/media/tour.gif)

[Device photo](docs/media/r1.jpg) · [Home walkthrough](docs/media/home.mp4) · [Wheel walkthrough](docs/media/wheel.mp4)

Both silent walkthroughs use an annotated still from the device demo.

## Before you start

This unofficial hobby project requires an unlocked R1 running Android 14. Stock rabbitOS cannot install it with a Creations QR code. Unlocking and flashing erase data and can leave the device unusable. The launcher has been developed on one R1. Test with touch first. The optional button remap and its undo still need hardware validation.

**Source only, based on 10.9.** Build with your own signing key. There is no official APK in this repository. Earlier builds used a publicly available signing key. Read the [migration instructions](docs/SETUP.md) before switching.

## Controls

| Action | Result |
|---|---|
| Tap the star | Open Live in Google's Gemini app |
| Roll down on Home with playback paused | Open Apps |
| Roll while audio plays | Adjust volume |
| Tap Music or hold Camera | Open YouTube Music or the selfie shortcut |
| Press the remapped button | Sleep on Home, select in Apps, take a photo in Aperture |
| Double / triple press | Controls / Back. In Aperture, double press returns Home |
| Hold the remapped button | Request Gemini Live |

## Privacy and permissions

The launcher has no Android INTERNET permission. Gemini, media and other apps use their own accounts and network connections. Charm can read screen content through Accessibility and notifications through notification access. The [optional permission script](scripts/grant.sh) also enables calendar, Bluetooth and system settings access. Review it before granting access.

Report bugs with your Android version and steps to reproduce. Remove account names, notifications, device IDs and tokens from screenshots and logs. Never post keys or device backups.

## Development

The [build checks](.github/workflows/check.yml) run wheel tests and verify an APK signed with a disposable key. They do not publish binaries. Hardware testing is still necessary for sleep, wake, Live, camera and alarms.

[GPL-3.0](LICENSE). Independent project, unaffiliated with Rabbit or Google.
