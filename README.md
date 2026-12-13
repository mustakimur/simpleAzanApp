# Simple Azan App

A lightweight, offline-first, single-activity Android app that calculates daily Islamic prayer times based on the device's current location and plays the Makkah Azan automatically at each scheduled prayer time.

## Features

- **ISNA Prayer Time Calculation (USA Standard)**: Offline astronomical calculation using ISNA angles (Fajr 15.0°, Isha 15.0°, Standard/Shafi Asr).
- **Device Location**: Uses Android `LocationManager` (`FUSED_PROVIDER`, `NETWORK_PROVIDER`, `GPS_PROVIDER`) to determine coordinates and `Geocoder` for city/state display, falling back to coordinates when offline.
- **No Internet Permission Required**: Prayer calculation and bundled Makkah Azan playback (`res/raw/azan_makkah.mp3`) work completely offline.
- **Reliable Background Scheduling (Android 14+)**: Uses `AlarmManager.setAlarmClock(...)` with a `mediaPlayback` foreground service (`AzanPlaybackService`), `USAGE_ALARM` audio routing, and `BootAndTimeReceiver` to reschedule after reboots or timezone/time changes.
- **Simple Single-Activity UI**: Displays today's 5 prayer times with the next upcoming prayer highlighted, an active playback stop banner, and a Settings dialog to enable/disable scheduled Azan or test audio.

## Requirements & Permissions

- **Min SDK**: 26 (Android 8.0)
- **Target SDK**: 34 (Android 14)
- **Compile SDK**: 35
- **Permissions**:
  - `ACCESS_COARSE_LOCATION` / `ACCESS_FINE_LOCATION`: Calculate prayer times for your current location.
  - `POST_NOTIFICATIONS`: Show ongoing Azan playback notification with a **Stop Azan** button (Android 13+).
  - `SCHEDULE_EXACT_ALARM`: Trigger Azan at the exact prayer minute (Android 12+).
  - `FOREGROUND_SERVICE` & `FOREGROUND_SERVICE_MEDIA_PLAYBACK`: Play Azan audio reliably in the background (Android 14+).
  - `RECEIVE_BOOT_COMPLETED` & `WAKE_LOCK`: Reschedule prayer alarms after device reboot.

> **Samsung One UI Tip:** Set the app's battery usage to **Unrestricted** in Device Care / App Info so background alarms are not delayed.

## Build & Test

Run unit tests:

```bash
./gradlew testDebugUnitTest
```

Build debug APK:

```bash
./gradlew assembleDebug
```

Install on a connected device via ADB:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```
