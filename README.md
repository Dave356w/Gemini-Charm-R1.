# Gemini Charm for Rabbit R1

A home screen built for the R1's 480 × 640 display, scroll wheel and side button. Tap the star for Gemini Live, roll through apps, or control music while it plays.

**[Install from source](docs/SETUP.md) · [Side button](docs/BUTTON.md) · [Recovery](docs/RECOVERY.md)**

## Starting with a stock R1?

### Copy-and-paste prompt for others

Paste this into your coding agent to get started with [AGENTS.md](AGENTS.md).

```text
Read https://github.com/Dave356w/Gemini-Charm-R1./blob/main/AGENTS.md and guide me through converting my stock Rabbit R1 into Gemini Charm. Check my computer, install the necessary dependencies, build the launcher and walk me through each step. Request confirmation before irreversible changes.
```

You can build the APK while the R1 stays on rabbitOS. [Rabbit’s developer mode](https://hole.rabbit.tech/support/article/unlock-bootloader-rabbit-r1) permanently voids the warranty. The Android conversion is a separate step.

## Tested on a physical Rabbit R1 · 10.9

The project maintainer tested **every app installed on the development R1**, **Wi-Fi connectivity** and **Bluetooth audio with Apple AirPods**. All worked on that Android 14 setup. Tapping the star to start Gemini Live was also tested on the device.

This covers the apps and accessories on that R1. Other Android builds, app versions and headphone models may behave differently. Apps and Google services are installed separately.

## Launcher screens

| Home | Apps | Controls |
|:---:|:---:|:---:|
| [![Home screen](docs/media/home.png)](docs/media/home.png) | [![Apps screen](docs/media/apps.png)](docs/media/apps.png) | [![Controls screen](docs/media/controls.png)](docs/media/controls.png) |

Captured from the [10.9 launcher source](android-launcher/src/com/charm/launcher) running on an Android 14 emulator at the R1’s 480 × 640 resolution. Fonts, device status and installed apps can differ on physical hardware. Select a screenshot to view it full size.

## Before you start

This unofficial hobby project requires an unlocked R1 running Android 14. Stock rabbitOS cannot install it with a Creations QR code. Unlocking and flashing erase data and can leave the device unusable. The launcher has been developed on one R1. Test with touch first. The optional button remap and its undo still need hardware validation.

**Source only, based on 10.9.** Build with your own signing key. There is no official APK in this repository. Earlier builds used a publicly available signing key. Read the [migration instructions](docs/SETUP.md) before switching.

## What you can do in 10.9

These features are built into the launcher. Some depend on the [companion apps and permissions](docs/SETUP.md) on your device.

| Feature | How to use it |
|---|---|
| Gemini Live | Tap the animated star or hold the remapped side button. Complete sign-in and microphone setup in Gemini first. |
| Home | Check the date, battery, charging status, next event and upcoming alarm. Tap an event or alarm to open its app. |
| Wi-Fi | Open Controls → Wi-Fi to check connectivity. **Switch network** opens Android’s Wi-Fi panel. Tap **Offline** on Home to reconnect. |
| Bluetooth and AirPods | Open Controls → Bluetooth to see connected and paired audio devices. Choose **Pair or manage in Settings** to add headphones. Home can show the connected headset when there are no unread alerts. |
| Music and video | Tap **Music** for YouTube Music. During playback, Home shows artwork and play/pause. Tap the card for Now Playing, then skip, seek, change volume or tap the artwork to return to the player. Controls depend on the media app. |
| Camera and gallery | Tap **Camera** for Aperture or hold the tile for a selfie. Use the wheel to zoom and the remapped button for the shutter. In Glimpse, roll through full-screen photos or scroll the gallery grid. |
| Apps and multitasking | Roll down on Home to browse apps. Tap a row or press to launch. Swipe up on Home for Android Recents, roll between cards and swipe a card up to close it. |
| Notifications | Open **Inbox** or the unread count. Expand a card to open or dismiss it. **Gemini** shares the notification text with the Gemini app. **Clear all** asks for confirmation. |
| Calendar | Browse a 30-day agenda and open events in the calendar app. Etar is the reference calendar for this build. |
| Clock | Set an alarm or timer through Android Clock. Use the built-in stopwatch to start, pause and reset. The side button can snooze or stop a ringing alert when the English notification actions are available. |
| Display and sound | Swipe down from the top of Home for Controls. Adjust brightness, volume and screen timeout, put the display to sleep or open Google Account settings. |
| Desk Stand | While charging, tap the battery indicator for a large clock. Roll to adjust brightness and tap the background to return Home. |
| Rotation | Charm supports automatic portrait and landscape switching in YouTube, Glimpse, Jelly Browser, Etar and VLC. |

## Wheel and side button

**While local media plays, the wheel controls volume across apps.** Pause playback to navigate, zoom or adjust brightness. When idle, roll up on Home for Now Playing if a media session exists, then unread notifications or Recent apps in order of availability.

| Action | Result |
|---|---|
| Roll up at the first app | Return Home |
| Roll down on Home with playback paused | Open Apps |
| Roll while audio plays | Adjust volume |
| Press on a volume or brightness slider | Start adjusting with the wheel. Press again to resume navigation |
| Press the remapped button | Sleep on Home, select in Apps, take a photo in Aperture |
| Double / triple press | Controls / Back. In Aperture, double press returns Home |
| Hold the remapped button | Request Gemini Live |

## Privacy and permissions

The launcher has no Android INTERNET permission. Gemini, media and other apps use their own accounts and network connections. Charm can read screen content through Accessibility and notifications through notification access. The [optional permission script](scripts/grant.sh) also enables calendar, Bluetooth and system settings access. Review it before granting access.

Report bugs with your Android version and steps to reproduce. Remove account names, notifications, device IDs and tokens from screenshots and logs. Never post keys or device backups.

## Development

The [build checks](.github/workflows/check.yml) run wheel tests and verify an APK signed with a disposable key. They do not publish binaries. The on-device results above cover one installation. A fresh install, the [remap helper and its undo](docs/BUTTON.md), sleep and wake after remapping, and alarm delivery still need separate checks. Verify an alarm rings before relying on it.

[GPL-3.0](LICENSE). Independent project, unaffiliated with Rabbit or Google.
