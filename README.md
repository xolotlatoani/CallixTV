<p align="center">
  <img src="https://raw.githubusercontent.com/xolotlatoani/CallixTV/main/docs/logo.png" alt="CallixTV Logo" width="160" />
</p>

<h1 align="center">CallixTV</h1>

<p align="center">
  <em>From Nahuatl <strong>calli</strong> (house / home)</em> — A cozy-futuristic, ad-free, personalized <strong>Android TV Home Launcher</strong> built with <strong>Kotlin</strong> (Jetpack Compose) and powered by a <strong>Blood (<code>v0.0.25</code>) 32-bit WebAssembly (<code>wasm32-wasi</code>)</strong> core engine.
</p>

Because the Blood engine compiles to portable 32-bit `wasm32` and runs inside the pure-JVM **Chicory** WebAssembly runtime, a **single universal APK** (`com.callixtv.launcher`) runs natively on both **32-bit (`armeabi-v7a`)** Android TVs and **64-bit (`arm64-v8a`)** Android TVs.

## Screenshots

<table>
  <tr>
    <td align="center" width="50%">
      <strong>For You — Rotating AI Hero Carousel &amp; Smart-Ordered Apps</strong><br/>
      <img src="https://raw.githubusercontent.com/xolotlatoani/CallixTV/main/docs/screenshots/home-hero.png" alt="CallixTV Home Hero Carousel" width="100%" />
    </td>
    <td align="center" width="50%">
      <strong>Discover — ✦ AI Recommendations, Mood &amp; Platform Filters</strong><br/>
      <img src="https://raw.githubusercontent.com/xolotlatoani/CallixTV/main/docs/screenshots/discover.png" alt="CallixTV Discover AI Recommendations" width="100%" />
    </td>
  </tr>
  <tr>
    <td align="center" width="50%">
      <strong>Full-Bleed Cinematic Title Modal — Ratings, Synopsis &amp; Trailer</strong><br/>
      <img src="https://raw.githubusercontent.com/xolotlatoani/CallixTV/main/docs/screenshots/title-modal.png" alt="CallixTV Full-Bleed Cinematic Title Modal" width="100%" />
    </td>
    <td align="center" width="50%">
      <strong>Apps — Clean Ad-Free Grid &amp; Pin Favorites</strong><br/>
      <img src="https://raw.githubusercontent.com/xolotlatoani/CallixTV/main/docs/screenshots/apps.png" alt="CallixTV Apps Grid" width="100%" />
    </td>
  </tr>
</table>

## Tech Stack

- **Programming Languages:** **Kotlin** (Android TV UI, services, networking, OAuth, local HTTP setup server) + **Blood `v0.0.25`** (32-bit `wasm32-wasi` ranking & personalization core)
- **UI Framework:** Jetpack Compose (Material 3, D-pad 10-foot TV focus navigation, Canvas ambient weather engine)
- **WebAssembly Runtime:** Chicory (`1.7.5`, pure-JVM WASI interpreter)
- **Networking & Media:** OkHttp, Coil, AndroidX `TvProvider`, ZXing QR Code generator, optional Google Gemini Interactions API (`gemini-3.5-flash-lite`)

## Features

- **Cozy Weather Ambient Backdrop**: Automatically detects your TV's native location + live NOAA (`api.weather.gov`) / Open-Meteo weather and rotates cozy living-room weather scenes in real time (zero third-party IP trackers).
- **Continue Watching (`MediaCaptureService` + `TvContract`)**: Captures actual movie, show, and video titles with left-off timestamps, progress bars, and artwork.
- **Play Next & Rotating Discover**:
  - Dedicated **✦ AI Recommendations** rail first, followed by **Movies For You** and **TV Shows & Series For You**.
  - Rotating mood filters (**Thriller**, **Sci-Fi**, **Anime**, **Action**, **Comedy**, **Drama**, **Family**) + **↻ Refresh Picks** button.
  - Cinematic Title Detail Modal (HD artwork, `★ / 10` rating, Match %, "Why It Matched You", synopsis, and **▶ Watch**).
  - Top-bar **Global Google Search (`⌕`)** and hardware remote **Home** & **Apps** button support.
- **Feature-Rich Personal Brief Widgets & Modals**: Live Weather range meter, 7-day Watch Habits proportional bar chart, TV Health RAM & Storage gauges, Calendar timeline, and Account summary.
- **Automatic Background Gemini AI Layering**: Optional Gemini API (`v1/interactions` • `gemini-3.5-flash-lite`) enriches Play Next, Discover, and Personal Briefs automatically with zero user prompting.
- **QR Code Phone Setup (`PhoneSetupServer.kt`)**: Built-in local Wi-Fi setup page (`http://<TV_IP>:8765`) for Gemini AI, YouTube Personal Feed, and 1-tap TMDB OAuth callback from your phone browser.
- **Interactive Data Sources & Privacy Inspector**: Click any Data Source tile in **System** to see exact collected data, what stays 100% local on your TV, external requests, and controls.

---

## Installing CallixTV on Your Android TV

### Option A: Install Over Wi-Fi via ADB (Recommended)

1. On your Android TV, enable **Developer Options**:
   - Go to **Settings → Device Preferences → About**, click **Build** 7 times, then go back to **Developer Options** and enable **USB debugging** / **Network debugging**.
2. Find your TV's local IP address under **Settings → Network & Internet**.
3. From your computer (with [Android Platform-Tools (`adb`)](https://developer.android.com/tools/releases/platform-tools) installed):
   ```bash
   adb connect <TV_IP>:5555
   adb install -r CallixTV-universal.apk
   ```
4. **Grant Optional On-Device Personalization Permissions** *(for Watch Habits, Calendar, Auto Weather & Continue Watching)*:
   ```bash
   adb shell pm grant com.callixtv.launcher android.permission.GET_ACCOUNTS
   adb shell pm grant com.callixtv.launcher android.permission.READ_CALENDAR
   adb shell pm grant com.callixtv.launcher android.permission.ACCESS_COARSE_LOCATION
   adb shell appops set com.callixtv.launcher GET_USAGE_STATS allow
   adb shell cmd notification allow_listener com.callixtv.launcher/com.blood.tvlauncher.MediaCaptureService
   adb shell settings put secure location_mode 3
   ```
5. **Set CallixTV as Your Default Home Launcher** *(so pressing the Home button opens CallixTV)*:
   ```bash
   # Disable the stock Android TV / Google TV launcher for user 0 (reversible anytime)
   adb shell pm disable-user --user 0 com.google.android.tvlauncher
   # (On newer Google TV devices, the stock package may be com.google.android.apps.tv.launcherx)
   adb shell input keyevent KEYCODE_HOME
   ```
   > **To restore the stock launcher anytime:** `adb shell pm enable com.google.android.tvlauncher`

### Option B: Direct APK Sideload (No Computer Required)

1. Download the universal CallixTV APK (`app-debug.apk` or a GitHub Release APK) onto your TV using **Downloader by AFTVnews**, **Send Files to TV**, or a USB drive.
2. Enable **Install unknown apps** for that app in **Settings → Apps → Security & restrictions**, then open the APK to install.
3. Open **CallixTV** from your Apps list (or use a launcher manager like *Projectivy / Launcher Manager* to map the Home button).

---

## Setting Up Phone Sync (Gemini AI & TMDB Watchlist)

1. On your TV, go to **System → Setup From Phone (QR)**.
2. Scan the QR code with your phone (connected to the same home Wi-Fi).
3. From your phone browser:
   - **Gemini AI (Optional):** Paste a free API key from [aistudio.google.com/apikey](https://aistudio.google.com/apikey) — it auto-saves and immediately layers `✦ AI` recommendations across Play Next, Discover, and Personal Briefs.
   - **TMDB Watchlist (Optional):** Save a free TMDB v3 API key from [themoviedb.org/settings/api](https://www.themoviedb.org/settings/api), then tap **Sign In with TMDB (1-Tap)** — approving on TMDB automatically redirects back to your TV.

---

## Setting Up YouTube Personal Feed (Google Cloud OAuth)

Android TV's Google Play Services (`AccountManager`) only issues a read-only YouTube OAuth token (`youtube.readonly`) to APKs whose **package name** and **signing certificate SHA-1** are registered in Google Cloud Console.

1. Open **[Google Cloud Console → YouTube Data API v3](https://console.cloud.google.com/apis/library/youtube.googleapis.com)**, select or create a project (e.g. `CallixTV`), and click **Enable**.
2. Go to **APIs & Services → OAuth consent screen**:
   - Choose **External**, enter an app name (`CallixTV`) and your email.
   - Under **Test users**, add the Google account email signed in on your Android TV.
3. Get the **SHA-1 fingerprint** of the keystore used to sign your CallixTV APK:
   ```bash
   # For debug builds:
   keytool -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android -keypass android
   ```
   Copy the `SHA1:` value (e.g. `AA:BB:CC:...`).
4. Go to **APIs & Services → Credentials → Create Credentials → OAuth client ID**:
   - **Application type:** `Android`
   - **Package name:** `com.callixtv.launcher`
   - **SHA-1 certificate fingerprint:** *(paste your SHA-1 from Step 3)*
   - Click **Create**.
5. Wait ~1–2 minutes for Google Cloud to propagate, then on your TV open **System → Connect YouTube** (or tap **Connect YouTube on TV** from Phone Setup) and click **Allow** on the Google consent prompt.

> **Note:** Google deprecated the YouTube Data API v3 `watchHistory` (`HL`) playlist for privacy reasons. Once connected, CallixTV loads your **YouTube Liked Videos** into the **From Your YouTube** row, while videos you actively play in YouTube TV are captured automatically in **Continue Watching** via `MediaCaptureService`.

---

## Building From Source

### Project Structure

```text
CallixTV/
├── blood-engine/                # Blood 0.0.25 wasm32-wasi core engine
│   ├── package.blood
│   └── main.blood
├── android-app/                 # Universal 32-bit + 64-bit Kotlin/Compose Android TV APK
│   └── app/src/main/
│       ├── assets/launcher_engine.wasm
│       └── java/com/blood/tvlauncher/
│           ├── MainActivity.kt
│           ├── BloodWasmEngine.kt
│           ├── GeminiPersonalizer.kt
│           ├── TvDataProviders.kt
│           ├── MediaCaptureService.kt
│           ├── YouTubeAndOAuth.kt
│           ├── PhoneSetupServer.kt
│           └── Models.kt
├── AGENTS.md                    # Architecture & conventions guide for AI coding agents
└── README.md
```

### 1. Test & Build the Blood `wasm32` Engine
```powershell
cd blood-engine
blood check
blood lint
blood test --engine vm
$env:BLOOD_CPU = "generic"
blood build launcher_engine.main --target wasm32-wasi --emit exe `
  -o ..\android-app\app\src\main\assets\launcher_engine.wasm
```
*(Ensure your C/WASM toolchain passes `-mno-simd128` for Chicory compatibility — see [AGENTS.md](AGENTS.md) for details.)*

### 2. Build the Universal Android TV APK
```powershell
cd android-app
gradle assembleDebug --no-daemon
```
The compiled universal APK is output to `android-app/app/build/outputs/apk/debug/app-debug.apk`.

> **Security Note:** Never commit API keys, OAuth secrets, or signing keystores to Git.
