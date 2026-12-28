# Install Gemini Charm 12.0 from source

**Using a coding agent?** Start with [AGENTS.md](../AGENTS.md). Run `bash scripts/preflight.sh` to check your computer before connecting the R1.

**Coming from a previous build?** If your older install used the legacy public debug key, Android will reject an update signed by your new private key. Before removing an older install, restore normal power-button behavior and switch to your previous Home app using [recovery](RECOVERY.md). Uninstalling deletes Charm's local data. A button override installed by another method needs its original reversal procedure.

**New to Charm?** This is a source-only launcher for an unlocked Android 14 Rabbit R1. There is no Creations QR code and no prebuilt APK. Start with touch and leave the power key alone until Home works. Only one R1 has been used for development. A clean end-to-end conversion from stock has not been validated.

**Risk:** unlocking and flashing wipes the R1, can leave it unusable and requires a separate recovery plan. You do this at your own risk. Charm does not run on stock rabbitOS.

## 1. Unlock and flash Android 14

First read [Rabbit's official developer mode, unlock and stock recovery instructions](https://hole.rabbit.tech/support/article/unlock-bootloader-rabbit-r1). Rabbit states that enabling developer mode permanently voids the warranty. Back up personal data and confirm recovery options before unlocking. Enter account and device information only in Rabbit's interface.

This repository builds the launcher only — it does not ship firmware or Google apps. [Doug Belshaw's LineageOS report](https://substrate.dougbelshaw.com/rabbit-r1-android) describes one community setup. Confirm compatibility with your own device before proceeding.

| Item | Reference setup used for Charm 12.0 |
|---|---|
| Image | `lineage-21.0-20250621-UNOFFICIAL-arm64_bgN` (Android 14, `userdebug`, with Google apps), from [Andy Yan's GSI builds](https://sourceforge.net/projects/andyyan-gsi/files/) |
| Vendor partition | Rabbit's own Android 12 |

Before unlocking or flashing, prepare a private device backup where supported and keep the copy somewhere permanent. It contains your R1's own IDs, so never publish it. Other images are untested.

## 2. Sign in with your own Google account and install companion apps

Charm stores **zero Google credentials or API keys** and has no `INTERNET` permission. All Google services run under your own account on the device.

1. Finish Android 14 first-boot setup, connect to Wi-Fi, and sign into **your own Google account** in Google Play (if your GSI requires Google certification, follow the community guide above first).
2. Set the system language to **English** (Charm matches Gemini Live and alarm Snooze/Stop buttons by their English labels).
3. Install the companion apps you want to use:

| App | Package | Used for |
|---|---|---|
| Gemini | `com.google.android.apps.bard` | Gemini Live & on-device Google app control |
| YouTube Music | `com.google.android.apps.youtube.music` | Home Music tile & playback |
| Google Clock | `com.google.android.deskclock` | Alarms and timers |
| Aperture | `org.lineageos.aperture` | Camera (usually built into LineageOS) |
| Glimpse | `org.lineageos.glimpse` | Opening photos from Aperture (usually built in) |
| Etar | `org.lineageos.etar` | Calendar (reference calendar; Google Calendar crashed in an earlier R1 test) |

4. Open **Gemini**, sign in with your own Google account, allow microphone access, enable **Gemini Live**, and enable any Gemini app extensions (for example YouTube Music, Google Clock / Utilities, Workspace) you want Live to control. **Verify Gemini Live responds directly before installing Charm.**

## 3. Prepare your computer, build & sign Charm 12.0

Install **JDK 17**, **Python 3**, and **Android Studio** (or Android command-line tools). In SDK Manager install:

- Android SDK **Platform 34**
- **Platform Tools** (add to `PATH` so `adb` and `fastboot` work)
- **Build Tools 34.0.0** (under Show Package Details)

Set `ANDROID_HOME` to your SDK directory. Download the [project ZIP](https://github.com/Dave356w/Gemini-Charm-R1/archive/refs/heads/main.zip) and extract it, or clone with:

```bash
git clone https://github.com/Dave356w/Gemini-Charm-R1.git
cd Gemini-Charm-R1
```

Check your host tools:

```bash
bash scripts/preflight.sh
```

On the R1, tap Build number seven times under **Settings → About phone**, turn on **USB debugging** under Developer options, connect with a data cable, unlock the screen and approve your computer. Then verify the device:

```bash
bash scripts/preflight.sh --device
```

Expect one authorized device on **API 34 (Android 14)**. Save the printed `Current Home` component somewhere private for [rollback](RECOVERY.md), and keep that fallback launcher installed.

Build and sign with your own private keystore:

```bash
# First build only. Choose a unique password when prompted.
bash android-launcher/build_apk.sh init
# Each build. Enter the same password to sign.
bash android-launcher/build_apk.sh
```

Keep `~/.charm/r1.p12` outside the project and back it up privately. Reuse it for upgrades. Confirm the signature verification succeeds before installing.

```bash
adb install -r android-launcher/charm-launcher.apk
```

Wait for **Success**. For a first install, open Charm by touch before changing default Home:

```bash
adb shell am start -n com.charm.launcher/.MainActivity
```

## 4. Set Home, grant permissions & optional SystemUI tuning

Review [scripts/grant.sh](../scripts/grant.sh) before running it. It enables powerful access (screen content via Accessibility, notifications via Notification access, calendar, Bluetooth, `WRITE_SETTINGS`, `WRITE_SECURE_SETTINGS`, Google Clock notifications if installed) and sets `GsaVoiceInteractionService` as the active voice interaction service when Google app is present so Gemini Live can control on-device Google apps.

```bash
adb shell cmd package set-home-activity com.charm.launcher/.MainActivity
bash scripts/grant.sh
adb shell am start -a android.intent.action.MAIN -c android.intent.category.HOME
```

**Optional display & SystemUI tuning (recommended for 480 × 640):** Android 14's native Quick Settings and Notification shade can truncate at high DPI or large font scales. Review [scripts/tune.sh](../scripts/tune.sh) to apply `160 dpi`, `font_scale 1.0`, portrait lock, `0.5×` animations, auto-time, battery saver at 15%, and a clean Quick Settings tile layout:

```bash
bash scripts/tune.sh apply
# To restore Android defaults later:
bash scripts/tune.sh revert
```

## 5. Verify before remapping the side button

See the [12.0 feature guide](../README.md#what-you-can-do-in-120) for controls. Check your own device with touch first:

- Tap the gear button on Home to open **native Android Quick Settings**. Confirm Wi-Fi and Bluetooth tiles fit cleanly and pair your headphones if desired.
- Roll down on Home to open the **Apps wheel**, launch a few apps, and return Home.
- Tap **Music** for YouTube Music. While audio plays, confirm the inline media pill appears on Home and the scroll wheel adjusts volume across apps.
- Pause playback and tap **Camera** for Aperture (hold the tile for the selfie shortcut).
- Tap the animated **orb** on Home to launch **Gemini Live**. Test a voice request (for example asking Gemini to play music or set a timer), then end the session.
- Roll up on Home with alerts present to open Android's native **Notification shade**, and with no alerts to open **Recents**.
- Tap next-event or alarm chips to open Etar / Google Clock directly. Verify an alarm actually rings before relying on it.

For physical side-button remapping, follow the [experimental side-button guide](BUTTON.md) only if you can recover via USB. See [troubleshooting and rollback](RECOVERY.md) if anything looks wrong.
