# Gemini Charm for Rabbit R1

A clean, native-first home screen built for the R1's 480 × 640 display, scroll wheel and side button. Tap the animated Gemini orb for Gemini Live, roll through apps, or control music while it plays — while delegating Quick Settings, Notifications, Recents, Calendar, and Clock directly to Android 14 and Google apps.

**[Install from source](docs/SETUP.md) · [Side button](docs/BUTTON.md) · [Recovery](docs/RECOVERY.md)**

## Starting with a stock R1?

### Copy-and-paste prompt for others

Paste this into your coding agent to get started with [AGENTS.md](AGENTS.md).

```text
Read https://github.com/Dave356w/Gemini-Charm-R1/blob/main/AGENTS.md and guide me through converting my stock Rabbit R1 into Gemini Charm 12.0. Check my computer, install the necessary dependencies, build the launcher with my own signing key and walk me through each step (including signing into my own Google account in Gemini). Request confirmation before irreversible changes.
```

You can build the APK while the R1 stays on rabbitOS. [Rabbit's developer mode](https://hole.rabbit.tech/support/article/unlock-bootloader-rabbit-r1) permanently voids the warranty. The Android conversion is a separate step.

## Tested on a physical Rabbit R1 · 12.0

The maintainer verified **v12.0 (`versionCode=48`, 1 Activity + 2 Services)** on physical Rabbit R1 hardware running Android 14 (480 × 640 portrait):

- Home screen with animated AGSL Gemini orb and dock shortcuts (`Music`, `Camera`, `Alerts`, `Apps`, Quick Settings)
- Apps wheel and centered Android Recents
- Native Android Quick Settings and Notification shade scaled cleanly at `160 dpi` / `font_scale 1.0`
- Smooth, pixel-matched AGSL Orb → Gemini Live handoff with off-main-thread accessibility polling
- Gemini Live controlling YouTube Music on-device using `GsaVoiceInteractionService`
- Direct launch to Etar (Calendar) and Google Clock, plus Wi-Fi connectivity and Bluetooth audio with AirPods

This covers the apps and accessories on that R1. Other Android builds, app versions and headphone models may behave differently. Apps and Google services are installed separately using **your own Google account**.

## Launcher screens

| Home | Apps | Gemini Live |
|:---:|:---:|:---:|
| [![Home screen](docs/media/home.png)](docs/media/home.png) | [![Apps wheel](docs/media/apps.png)](docs/media/apps.png) | [![Gemini Live controlling YouTube Music](docs/media/live.png)](docs/media/live.png) |

Captured directly from a physical Rabbit R1 running **Charm 12.0** on Android 14 (480 × 640). Installed apps, time and status vary by device. Select a screenshot to view it full size.

## Before you start

This unofficial hobby project requires an unlocked R1 running Android 14. Stock rabbitOS cannot install it with a Creations QR code. Unlocking and flashing erase data and can leave the device unusable. The launcher has been developed on one R1. Test with touch first. The optional button remap and its undo still need validation on additional hardware.

**Source only, version 12.0 (`versionCode=48`).** Build with your own private signing key. There is no prebuilt APK or Google credential stored in this repository. Earlier builds used a publicly available signing key. Read the [migration instructions](docs/SETUP.md) before switching.

## What you can do in 12.0

These features are built into the slimmed-down `1 Activity + 2 Services` launcher (`MainActivity`, `LockService`, `MediaListener`). Some depend on the [companion apps and permissions](docs/SETUP.md) on your device.

| Feature | How to use it |
|---|---|
| Gemini Live | Tap the animated orb or hold the remapped side button. Sign in with **your own Google account** in Gemini and enable microphone + any app extensions you want Live to control. |
| Home | Displays the time, date, next calendar event or upcoming alarm chip, animated AGSL orb, and bottom dock (`Music`, `Camera`, `Alerts`, `Apps`, Quick Settings gear). |
| Quick Settings, Wi-Fi & Bluetooth | Tap the gear button on Home or double-press the remapped side button to open **native Android Quick Settings**. No competing custom overlay. |
| Music & media | Tap **Music** for YouTube Music. During playback, Home shows an inline media pill with artwork and play/pause; tap it to jump straight back to the playing app. |
| Camera & gallery | Tap **Camera** for Aperture, or hold it for a selfie shortcut. Use the wheel to zoom and the remapped side button for the shutter. In Glimpse, roll through photos or scroll the gallery grid. |
| Apps & multitasking | Roll down on Home to browse the Apps wheel. Roll up on Home to open Android's native Notification shade when alerts or media are active, or Android Recents otherwise. |
| Notifications | Tap **Alerts** (or roll up when alerts exist) to open the native Android Notification shade. |
| Calendar & Clock | Next-event and alarm chips on Home open Etar and Google Clock directly. The side button can snooze or stop a ringing alarm when English notification actions are available. |
| Rotation | Charm supports automatic portrait and landscape switching in YouTube, Glimpse, Jelly Browser, Etar and VLC. |

## Wheel and side button

**While local media plays, the wheel controls volume across apps.** Pause playback to navigate, scroll or zoom. When idle, roll up on Home for the Notification shade (if unread alerts or media exist) or Android Recents otherwise.

| Action | Result |
|---|---|
| Roll up at the first app | Return Home |
| Roll down on Home with playback paused | Open Apps wheel |
| Roll while audio plays | Adjust volume |
| Press the remapped side button | Sleep on Home, select in Apps, take a photo in Aperture |
| Double / triple press | Native Android Quick Settings / Back (in Aperture, double press returns Home) |
| Hold the remapped side button | Open Gemini Live |

## Privacy and credentials

- **No Google credentials, API keys, or backend servers.** Every user flashes Android 14 and signs into their own Google account inside Google Play, Gemini, YouTube Music, and Google Clock.
- **No `INTERNET` permission.** Charm itself never connects to the internet.
- **Local-only signing key.** You generate and keep your own private PKCS12 keystore outside Git (`~/.charm/r1.p12`).
- Charm can read screen content through Accessibility (to handle the wheel, side button, and Gemini Live handoff) and notifications through Notification access (for media sessions, unread badge count, and alarm silencing). Review [scripts/grant.sh](scripts/grant.sh) and [scripts/tune.sh](scripts/tune.sh) before running them.

Report bugs with your Android version and steps to reproduce. Remove account names, notifications, Wi-Fi names, device IDs and tokens from screenshots and logs. Never post keys or device backups.

## Development

The [build checks](.github/workflows/check.yml) enforce no committed keys/APKs, syntax-check all shell scripts, run `WheelPolicyTest` (23 assertions), and verify an APK signed with a disposable key. They do not publish binaries. The on-device results above cover one installation. A fresh install from stock, the [remap helper and its undo](docs/BUTTON.md), sleep and wake after remapping, and alarm delivery still need separate checks on additional hardware. Verify an alarm rings before relying on it.

[GPL-3.0](LICENSE). Independent project, unaffiliated with Rabbit or Google.
