# R1 Charm

**English** | [日本語](README.ja.md)

**R1 Charm** is a lightweight, privacy-first custom launcher tailored for the **Rabbit R1** (`480×640`, physical scroll wheel, single side button, Android 15 / CipherOS 6), forked from [Dave356w/Gemini-Charm-R1](https://github.com/Dave356w/Gemini-Charm-R1) (v12.0, GPL-3.0).

- **Zero `INTERNET` permission** — 100% local, no cloud telemetry, no accounts or API keys
- **No root & no keylayout edits required** — works natively with CipherOS 6 (`KEYCODE_PAIRING` / `och1970_holl_key`)
- **English & Japanese UI** — follows Android system language automatically, plus an in-app **Language switcher (`System default / 日本語 / English`)**

---

## Screenshots

| Rabbit Orange (Dark) | Clean Light | English Settings | External JSON Themes |
| :---: | :---: | :---: | :---: |
| ![Home Rabbit Orange](docs/images/home-rabbit-orange.png) | ![Home Light](docs/images/home-light.png) | ![English Settings](docs/images/settings-en.png) | ![Theme Picker](docs/images/theme-picker.png) |

---

## Key Features

### Icon-First Home Screen (480×640)
- **3×3 rounded-square icon grid + Hero Favorite slot**: Clean, text-free Home icons with subtle hairline frames (and soft shadows in Light mode). The larger Hero Favorite slot beside the clock aligns vertically with the right column and features a subtle accent ring.
- **Drag-and-drop reordering & Layout Lock**: Long-press any icon to drag and swap slots (with dashed drop-target guides). Release in place to open the slot app/action picker, or turn on **Lock home layout** in Settings to prevent accidental moves.
- **5-button outlined bottom dock**: Volume sidebar trigger (hold to mute) · R1 Charm Settings · Notifications (with unread badge) · Android Settings · Large Apps Grid button.
- **Dual-weight clock & battery % pill**: Medium hours, accent-colored colon `:`, Regular minutes, and color-changing charging/low-battery indicator.

### Side Button & Scroll Wheel
- **Short press (preserved)**: Sleep on Home, return Home from other apps, or trigger shutter inside camera apps.
- **Long press on release (ON by default, toggleable)**: Subtle haptic confirmation when hold delay is reached, then fires on release (default: official Muse app, customizable to Gemini Live or any installed app/action).
- **Hold + Wheel Up / Down chords**: Rolling the scroll wheel while holding the side button cancels the plain long press and fires directional actions once per hold (defaults: Up = **Screenshot**, Down = **Recent apps**).
- **Customizable Double / Triple press, timing windows & Vibration strength**: Adjust hold delay, multi-tap window, and vibration (`Light / Medium / Strong / OFF`) directly in Settings.
- **Wheel as Volume keys outside launcher**: Passes hardware volume keys through to foreground apps (e.g., Open Camera shutter/zoom) and Android's native volume control, with a toggle to restore legacy scroll mode anytime.

### Customization, Themes & Apps Deck
- **5 built-in themes + External JSON theme import/export**:
  - Built-in: `Dark`, `Light`, `Midnight`, `Warm`, `Rabbit Orange`
  - External: Import `.json` themes via Android's file picker, export the current theme as a template, and long-press to delete imported themes.
- **Custom app icons**: Pick any gallery image or screenshot for any app — automatically center-cropped into a crisp rounded-square Home icon and circular Apps wheel icon (long-press to reset).
- **2-level Settings & in-app Language switcher**: Clean 3-category top menu (`Home & Look`, `Button & Wheel`, `Apps & Icons`) with Android 13+ `LocaleManager` switching between `System default`, `日本語`, and `English`.
- **Wheel-driven Apps list**: Toggle `Recent first` / `A–Z`, star favorites (`★`), hide unwanted apps, and see the active `HOLD` badge.
- **Android default camera & Gemini Live auto-handoff (with dedicated Live badge)**: Launches Android's configured default camera (`STILL_IMAGE_CAMERA`, e.g. Open Camera) and improves Gemini Live auto-tap reliability. On the Home grid, the **Gemini Live** shortcut automatically displays a blue **voice-wave badge** in the bottom-right corner so you can tell Gemini Live and regular Gemini apart at a glance even when placed side by side.

---

## Installation

Download the latest APK from [Releases](https://github.com/Haru-desu/R1-Charm/releases) and install via `adb`:

```bash
adb install -r r1-charm-v12-lang.apk
```

After installing, enable **R1 Charm** in **Android Settings → Accessibility** for side button, scroll wheel, and screenshot support (and optionally grant Notification Access for the unread badge).

---

## External JSON Themes

Open **R1 Charm Settings → Home & Look → Color theme → Import theme file** to load any `.json` theme.
Four ready-to-use samples are included in [`themes/`](themes/):

- [`themes/sakura.json`](themes/sakura.json) (Light cherry-blossom pink)
- [`themes/matcha.json`](themes/matcha.json) (Dark Japanese matcha green)
- [`themes/cyberpunk.json`](themes/cyberpunk.json) (Dark neon cyan & magenta)
- [`themes/retro-cream.json`](themes/retro-cream.json) (Light warm retro handheld)

Even a minimal 3-field JSON (`name`, `bg`, `primary`) works — light/dark mode and contrast colors are derived automatically:

```json
{
  "name": "Sakura",
  "light": true,
  "bg": "#FFF5F7",
  "tile": "#FFFFFF",
  "tileHigh": "#FFE6EE",
  "border": "#F2C6D4",
  "primary": "#E04878",
  "text": "#2B1820",
  "textSub": "#735260"
}
```

Use **Export current theme** in the theme picker to generate a complete editable JSON template.

---

## Tests & Build

Requires JDK 17 and Android SDK 34 (`platforms;android-34`, `build-tools;34.0.0`). Pure-Java unit tests (97 assertions) run directly on the host JVM:

```bash
cd android-launcher
mkdir -p /tmp/r1charm-tests
javac -encoding UTF-8 -d /tmp/r1charm-tests \
  src/com/charm/launcher/WheelPolicy.java \
  src/com/charm/launcher/AppOrdering.java \
  src/com/charm/launcher/SideButtonPolicy.java \
  src/com/charm/launcher/ThemeSpec.java \
  tests/WheelPolicyTest.java \
  tests/AppOrderingTest.java \
  tests/SideButtonPolicyTest.java \
  tests/ThemeSpecTest.java

java -ea -cp /tmp/r1charm-tests com.charm.launcher.WheelPolicyTest
java -ea -cp /tmp/r1charm-tests com.charm.launcher.AppOrderingTest
java -ea -cp /tmp/r1charm-tests com.charm.launcher.SideButtonPolicyTest
java -ea -cp /tmp/r1charm-tests com.charm.launcher.ThemeSpecTest
```

---

## License & Credits

- **License**: [GNU General Public License v3.0 (GPL-3.0)](LICENSE)
- **Original Project**: [Dave356w/Gemini-Charm-R1](https://github.com/Dave356w/Gemini-Charm-R1) — huge thanks to Dave356w for the original Gemini Charm launcher.
