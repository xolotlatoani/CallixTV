# Blood TV Launcher

A fast, Gemini-personalized Android TV launcher powered by a **Blood (`v0.0.25`) 32-bit WebAssembly (`wasm32-wasi`) core engine** wrapped in a thin **Kotlin + Jetpack Compose** Android TV host.

Because the Blood engine compiles to portable 32-bit `wasm32` and runs inside the pure-JVM **Chicory** WebAssembly runtime, a **single universal APK** runs natively on both **32-bit (`armeabi-v7a`)** Android TVs (such as Hisense SmartTV 4K) and **64-bit (`arm64-v8a`)** Android TVs (such as NVIDIA Shield TV or Google TV Streamer).

## Features

- **Blood `wasm32` Core Engine (`blood-engine/`)**:
  - Time-of-day personalized greetings & profile summaries
  - Smart **Play Next** ranking (prioritizing actively in-progress 5%–95% titles, then most recently engaged)
  - App ranking & filtering by launch frequency and media category
  - Zero-GC, ownership-checked Blood code with unit tests (`blood test --engine vm`)
- **Gemini Personalization (`GeminiPersonalizer.kt`)**:
  - Uses the **Gemini Interactions API (`v1/interactions`)** with **`gemini-3.5-flash-lite`** and structured JSON output (`response_format`)
  - Generates glanceable 10-foot TV "For You" cards tailored to the signed-in account, time of day, Play Next queue, and installed apps
- **Play Next (`TvContractCompat.WatchNextPrograms`)**:
  - Reads pending playback titles, poster art, progress bars, and deep-link intents from streaming apps
- **Browse Apps**:
  - Lists all Android TV (`LEANBACK_LAUNCHER`) and standard apps with D-pad focus animations, Media-only filter, and launch-count ranking

## Project Structure

```text
blood-tv-launcher/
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

### 3. Install & Configure on Your Android TV via ADB
```powershell
adb install -r app\build\outputs\apk\debug\app-debug.apk

# Optional: pass your Gemini API key & profile name directly via ADB (no remote typing!)
adb shell am start -n com.blood.tvlauncher/.MainActivity `
  --es profile_name "Juan" `
  --es gemini_api_key "YOUR_GEMINI_API_KEY"
```

> **Note:** Never commit your Gemini API key to Git. Set it at runtime in the TV's Settings dialog or via the `adb shell am start` command above.
