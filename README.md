# CallixTV

A cozy-futuristic, ad-free, personalized **Android TV Home Launcher** built with **Kotlin** (Jetpack Compose) and powered by a **Blood (`v0.0.25`) 32-bit WebAssembly (`wasm32-wasi`) core engine**.

Because the Blood engine compiles to portable 32-bit `wasm32` and runs inside the pure-JVM **Chicory** WebAssembly runtime, a **single universal APK** (`com.callixtv.launcher`) runs natively on both **32-bit (`armeabi-v7a`)** Android TVs and **64-bit (`arm64-v8a`)** Android TVs.

## Tech Stack

- **Programming Languages:** **Kotlin** (Android TV UI, services, networking, OAuth, local HTTP setup server) + **Blood `v0.0.25`** (32-bit `wasm32-wasi` ranking & personalization core)
- **UI Framework:** Jetpack Compose (Material 3, D-pad 10-foot TV focus navigation, Canvas ambient weather engine)
- **WebAssembly Runtime:** Chicory (`1.7.5`, pure-JVM WASI interpreter)
- **Networking & Media:** OkHttp, Coil, AndroidX `TvProvider`, ZXing QR Code generator, optional Google Gemini Interactions API (`gemini-3.5-flash-lite`)

## Features

- **Cozy Weather Ambient Backdrop**: Automatically detects your TV's native location + live NOAA (`api.weather.gov`) / Open-Meteo weather and rotates cozy living-room weather scenes in real time.
- **Continue Watching (`MediaCaptureService` + `TvContract`)**: Captures actual movie, show, and video titles with left-off timestamps, progress bars, and artwork.
- **Play Next & Rotating Discover**:
  - Cross-platform recommendations matched to your installed streaming apps and 7-day watch habits, with HD artwork and direct streaming-app deep links.
  - Separate **Movies For You** and **TV Shows & Series For You** rails with rotating mood filters (**Thriller**, **Sci-Fi**, **Anime**, **Action**, **Comedy**, **Drama**, **Family**) and an on-demand **Refresh Picks** button.
  - Top-bar **Global Google Search (`⌕`)** and full hardware remote **Home** & **Apps** button support.
- **Feature-Rich Personal Brief Widgets & Modals**: Live Weather range meter, 7-day Watch Habits proportional bar chart, TV Health RAM & Storage gauges, Calendar timeline, and Account summary — both on the Home tiles and inside their interactive detail dashboards.
- **Automatic Background Gemini AI Layering**: Optional Gemini API (`v1/interactions` • `gemini-3.5-flash-lite`) seamlessly enriches Play Next, Discover, and Personal Briefs in the background with zero prompting.
- **QR Code Phone Setup (`PhoneSetupServer.kt`)**: Built-in local Wi-Fi setup page (`http://<TV_IP>:8765`) for 1-tap TMDB OAuth callback, YouTube connection, and optional Gemini AI setup from your phone browser.
- **Transparent Data Sources**: Full on-device vs. live-API transparency dashboard in the **System** tab.

## Project Structure

```text
callixtv/
├── blood-engine/                # Blood 0.0.25 wasm32-wasi core engine
│   ├── package.blood
│   └── main.blood
└── android-app/                 # Universal 32-bit + 64-bit Android TV launcher APK
    └── app/src/main/
        ├── assets/launcher_engine.wasm
        └── java/com/blood/tvlauncher/
            ├── MainActivity.kt
            ├── BloodWasmEngine.kt
            ├── GeminiPersonalizer.kt
            ├── TvDataProviders.kt
            ├── MediaCaptureService.kt
            ├── YouTubeAndOAuth.kt
            ├── PhoneSetupServer.kt
            └── Models.kt
```

## Build Instructions

### 1. Test & Build the Blood `wasm32` Engine
```powershell
cd blood-engine
blood test --engine vm
blood build launcher_engine.main --target wasm32-wasi --emit exe `
  -o ..\android-app\app\src\main\assets\launcher_engine.wasm
```

### 2. Build the Universal Android TV APK
```powershell
cd android-app
gradle assembleDebug
```

### 3. Install on Your Android TV via ADB
```powershell
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

> **Note:** Never commit API keys to Git. Configure optional Gemini or TMDB keys at runtime via **System → Setup From Phone (QR)**.
