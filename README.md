# Buds Pro Control

> **GitHub Description:** Open-source Android controller for Samsung Galaxy Buds Pro (SM-R190) — persistent one-shot touchpad lock on reconnect, hardware-stored ANC/EQ/gesture settings, Samsung Fast Pair, and in-app FOTA updates without Galaxy Wearable.

A lightweight Material 3 Expressive Android app for **Samsung Galaxy Buds Pro (SM-R190)** that works completely without Galaxy Wearable. It started with one goal: a touch lock that **really stays on**—adjusting an earbud in your ear should never accidentally pause or skip what you're listening to.

## Why you might want it

Galaxy Wearable has a "Lock touch controls" toggle, but on current Buds Pro firmware it quietly stops working. After you put both earbuds back in the case and take them out again, taps start registering once more even though Wearable still shows the lock as enabled.

This app solves it cleanly without draining your battery:

- **Config-only design with zero background service:** Every earbud setting (ANC, EQ, voice detect, touch gestures, seamless connection) is written straight to the earbuds' own memory.
- **One-shot lock on reconnect:** Whenever your Buds Pro reconnect to your phone over Bluetooth (`ACTION_ACL_CONNECTED`), the app briefly wakes, re-sends the lock command until acknowledged, and disconnects—even if the app isn't open.

## Features

- **Touch lock that stays on.** Automatically enforced on Bluetooth reconnect, with a **Buds touch lock** Quick Settings tile for one-tap toggling.
- **Battery & wear status.** Live Left, Right, and Case battery levels plus wear placement (in ear, out of ear, in case).
- **Noise control.** Switch between Off, Active Noise Cancelling, and Ambient sound, plus a **Buds noise mode** Quick Settings tile.
  - ANC strength: Low or High.
  - Ambient sound level (1–4).
  - Voice detect: switches to Ambient sound when you speak and restores after 5, 10, or 15 s.
- **Sound & connectivity.** Equalizer presets (Normal, Bass boost, Soft, Dynamic, Clear, Treble boost), **Game mode** for lower latency, and **Seamless earbud connection**.
- **Touch gestures & find.**
  - Custom touch-and-hold actions per earbud (Noise control, Voice assistant, Volume, Spotify).
  - Customizable touch-and-hold noise cycle (pick at least two of ANC / Ambient / Off).
  - Double-tap earbud edge for volume.
  - **Find my earbuds** loud chime.
- **Samsung Fast Pair.** Scan for nearby Galaxy Buds Pro when opening the charging case and pair directly inside the app.
- **Software updates (FOTA).** Check official Samsung SM-R190 firmware releases (with GitHub firmware archive fallback) or flash a local `.bin` file, with live transfer progress displayed in an in-app pop-up.
- **Material 3 Expressive.** Dynamic Monet colors following your wallpaper, adaptive dark/light themes, no ads, no accounts, and zero notification permission required.

## Permissions

- **Nearby devices (`BLUETOOTH_CONNECT` / `BLUETOOTH_SCAN` with `neverForLocation`):** Required to talk to your earbuds over Bluetooth SPP and scan for nearby Buds Pro during Fast Pair. Location access is never requested.
- **Internet (`INTERNET`):** Used only when you manually tap **Check for updates** or download a firmware package.
- **Notifications:** Not requested or declared. Update progress is shown directly inside the app.

## Requirements

- Android 13 or newer (`minSdk 33`, `targetSdk 36`, `arm64-v8a`). Works on GrapheneOS and stock Android.
- Galaxy Buds Pro (SM-R190), paired via Android Bluetooth settings or the in-app **Fast Pair** sheet.
- Galaxy Wearable should **not** run at the same time in any profile, as it can hold the earbuds' SPP control channel and block connection.

## Download & Install

1. Download the latest `BudsPro-v<version>-arm64.apk` from [Releases](../../releases/latest).
2. Open the APK on your phone and allow installation from that source when prompted.
3. Install it in the same Android profile as your media apps.
4. Open **Buds Pro**, grant **Nearby devices**, and pick your earbuds (or tap **Fast Pair**).
5. **Lock touch controls** is enabled by default. Optionally add the **Buds touch lock** and **Buds noise mode** tiles to Quick Settings.

To update, install a newer release APK over your existing installation—your preferences are preserved.

> Note: While touch lock is on, the earbuds still play their built-in touch beep when tapped. That tone comes from the earbud firmware itself and cannot be disabled, though taps will have no effect.

## GitHub Releases & CI

Every push to `main` automatically runs unit tests (`testDebugUnitTest`), Android Lint (`lintRelease`), builds a minified `arm64-v8a` release APK, verifies its signature with `apksigner`, and publishes a version-tagged GitHub Release (`v<versionName>.<run_number>`) containing:

- `BudsPro-v<version>-arm64.apk`
- `BudsPro-v<version>-arm64.apk.sha256`

To sign automated releases with your own key (you can safely reuse an existing `release.jks` from another app since this app has its own package ID `dev.pk.budspro`):

1. Encode your keystore to Base64 locally and verify its alias with `keytool -list -keystore release.jks`:
   - **macOS:** `base64 -i release.jks | pbcopy`
   - **Linux:** `base64 -w 0 release.jks`
   - **Windows (PowerShell):** `[Convert]::ToBase64String([IO.File]::ReadAllBytes("release.jks")) | Set-Clipboard`
2. On GitHub, open **Settings → Secrets and variables → Actions → New repository secret** and add:
   - `KEYSTORE_BASE64` — pasted Base64 contents of `release.jks`
   - `KEYSTORE_PASSWORD` — your keystore store password
   - `KEY_ALIAS` — alias name inside your `release.jks`
   - `KEY_PASSWORD` — password for that key alias
3. Push to `main` (or open **Actions → Release → Run workflow**) to start building and releasing your signed ARM64 APK.

If any secret is omitted, CI falls back to the repository debug keystore.

<details>
<summary>Suggested GitHub "About" description &amp; topics</summary>

- **Description:** `Control Samsung Galaxy Buds Pro (SM-R190) without Galaxy Wearable — reliable touch lock on reconnect, ANC/EQ/gestures, Fast Pair, and FOTA updates.`
- **Topics:** `galaxy-buds-pro`, `android`, `kotlin`, `jetpack-compose`, `material3`, `bluetooth`, `grapheneos`, `sm-r190`

</details>

## Known limitations

- Only **Samsung Galaxy Buds Pro (SM-R190)** is supported. Other Galaxy Buds models use different protocol payloads.
- Voice wake-up is not exposed in this app. Use Galaxy Wearable for that setting if needed, then close it.

## Disclaimer

This project is not affiliated with Samsung. Use it at your own risk.

Technical details, build instructions, and reverse-engineered protocol notes are documented in [AGENTS.md](AGENTS.md).
