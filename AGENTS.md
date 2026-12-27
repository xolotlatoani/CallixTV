# AGENTS.md — CallixTV Developer & Agent Guide

This file documents the architecture, build pipeline, conventions, and platform constraints for **CallixTV**, an open-source, ad-free, cozy-futuristic Android TV Home launcher powered by a **Blood (`wasm32-wasi`)** core engine and a **Kotlin + Jetpack Compose** TV host.

---

## 1. Architecture Overview

CallixTV uses a two-layer architecture so a **single universal APK** runs natively on both **32-bit (`armeabi-v7a`)** and **64-bit (`arm64-v8a`)** Android TV devices:

1. **Core Ranking & Personalization Engine (`blood-engine/`)**
   - Written in **Blood `v0.0.25`** (`blood-engine/main.blood`, `blood-engine/package.blood`).
   - Compiled to **32-bit WebAssembly (`wasm32-wasi`)** with **SIMD128 disabled (`-mno-simd128`, `BLOOD_CPU=generic`)** and bundled at `android-app/app/src/main/assets/launcher_engine.wasm`.
   - Executed inside the Android app via the pure-JVM **Chicory 1.7.5** runtime (`BloodWasmEngine.kt`) — zero native `.so` ABI fragmentation.
2. **Android TV Host UI & Data Layer (`android-app/app/src/main/java/com/blood/tvlauncher/`)**
   - **`MainActivity.kt`**: Jetpack Compose TV UI — `TopHudBar` (tabs, Global Google Search `⌕`, Weather pill, Profile avatar, single-line clock), `HubTabContent` (Hero, Your Apps, Continue Watching, Play Next, Personal Brief widgets), `DiscoverTabContent` (rotating mood filters, platform chips, Refresh Picks, Movies & TV rails), `AppsTabContent` (pin favorites + category filters), `SystemTabContent` (themes, QR Phone Setup, OAuth, live Telemetry & Data Sources dashboards), `CozyWeatherBackground`, and `QrCodeBox`.
   - **`Models.kt`**: Shared immutable data models (`InstalledApp`, `WatchNextItem`, `MoviePick`, `InsightCard`, `WeatherInfo`, `CalendarEvent`, `SystemTelemetry`, `HomeUiState`, `LauncherTheme`) and JSON serialization helpers.
   - **`BloodWasmEngine.kt`**: Loads `launcher_engine.wasm` via Chicory + WASI stdio, invokes the Blood engine with JSON state, and parses the ranked output. (Catches `WasiExitException` when `exitCode() == 0`.)
   - **`TvDataProviders.kt`**: On-device TV signals & live keyless APIs:
     - Native `LocationManager` + Google `Geocoder` (zero third-party IP trackers).
     - Live weather via official U.S. National Weather Service (`api.weather.gov` / NOAA) with Open-Meteo international fallback.
     - `UsageStatsManager` 7-day watch habits (aggregated per package), `AccountManager`, `CalendarContract.Instances`, `TvContractCompat.WatchNextPrograms`, and `PackageManager`.
     - Rotating genre discovery (`discoverByGenre`), live search (`searchLiveCatalog`), HD artwork enrichment (`enrichMoviePicksWithArtwork`), and direct streaming-app deep links (`launchTitleOrSearch`).
   - **`MediaCaptureService.kt`**: `NotificationListenerService` + `MediaSessionManager` capture for real Continue Watching titles, left-off timestamps, progress, and thumbnails.
   - **`GeminiPersonalizer.kt`**: Optional background AI personalization using the **Gemini Interactions API (`v1/interactions`, `gemini-3.5-flash-lite`)** with strict JSON schema output. Layers `✦ AI` picks and insights on top of local TV data automatically with zero user prompting.
   - **`YouTubeAndOAuth.kt`**: YouTube Data API v3 OAuth feed + TMDB phone-approval OAuth Watchlist sync.
   - **`PhoneSetupServer.kt`**: Embedded local-Wi-Fi HTTP server (`port 8765`) paired with a ZXing QR code on the TV for 1-tap TMDB OAuth callback (`/tmdb-start` → `/tmdb-callback`), remote YouTube TV account linking (`/youtube-connect`), and optional Gemini AI setup.

---

## 2. Build, Test & Deploy Commands

### Blood Engine (`blood-engine/`)
Always verify with `check`, `lint`, and `test`, and compile with SIMD128 disabled so Chicory's MVP interpreter accepts the module:
```bash
cd blood-engine
blood check
blood lint
blood test --engine vm
BLOOD_CPU=generic blood build launcher_engine.main --target wasm32-wasi --emit exe \
  -o ../android-app/app/src/main/assets/launcher_engine.wasm
```
> **Important:** Ensure your `clang` toolchain passes `-mno-simd128` (e.g., via `clang.cfg`). Chicory 1.7.5 rejects `V128_LOAD` / WASM SIMD instructions.

### Android TV APK (`android-app/`)
```bash
cd android-app
gradle assembleDebug --no-daemon
```

### Deploy & Grant TV Permissions via ADB
```bash
adb connect <TV_IP>:5555
adb -s <TV_IP>:5555 install -r app/build/outputs/apk/debug/app-debug.apk
adb -s <TV_IP>:5555 shell "am force-stop com.callixtv.launcher; input keyevent KEYCODE_HOME"
```
Optional one-time permissions for full on-device personalization:
```bash
adb shell pm grant com.callixtv.launcher android.permission.GET_ACCOUNTS
adb shell pm grant com.callixtv.launcher android.permission.READ_CALENDAR
adb shell pm grant com.callixtv.launcher android.permission.ACCESS_COARSE_LOCATION
adb shell appops set com.callixtv.launcher GET_USAGE_STATS allow
adb shell cmd notification allow_listener com.callixtv.launcher/com.callixtv.launcher.MediaCaptureService
adb shell settings put secure location_mode 3
```

---

## 3. Android TV & Codebase Conventions

- **D-Pad Focus & Scrolling**:
  - Every card inside a vertical `LazyColumn` that should be reachable by pressing `DPAD_DOWN` on a TV remote (even info-only cards like Telemetry and Data Sources in `SystemTabContent`) **must** have `.focusable()` so Android TV focus traversal can scroll down to it.
  - Put horizontal padding (`44.dp`) on each `LazyRow`'s `contentPadding` rather than clipping the parent `LazyColumn`, so focused cards scaling to `1.06f` never clip on the left/right edges.
  - Never auto-focus an `OutlinedTextField` on `DPAD_DOWN` (e.g., in Discover) — keep filter chips first and open search in an explicit dialog so the on-screen keyboard never pops up unexpectedly.
- **Hardware Remote Keys**:
  - `MainActivity` registers `android.intent.action.ALL_APPS` in `AndroidManifest.xml` and intercepts `KEYCODE_ALL_APPS`, `KEYCODE_APP_SWITCH`, and `KEYCODE_MENU` to jump directly to `NavTab.APPS`.
  - Global Google Search (`⌕`) launches `com.google.android.katniss/com.google.android.apps.tvsearch.voice.voiceinput.VoiceInputActivity` directly (falling back to `ACTION_ASSIST` → `NavTab.DISCOVER`).
- **Privacy & Transparency**:
  - Never add third-party IP geolocation services (e.g. `ipwho.is`). Use native Android `LocationManager` + Google `Geocoder`.
  - Never nag users for API keys in the main UI; Gemini and TMDB are strictly optional and configured via **System → Setup From Phone (QR)**.
  - Never commit API keys, OAuth client secrets, or keystores to Git.
  - Keep **System → Data Sources & Transparency** accurate whenever adding or changing a data provider.
