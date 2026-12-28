<p align="center">
  <img src="https://raw.githubusercontent.com/xolotlatoani/CallixTV/main/docs/logo.png" alt="CallixTV Logo" width="160" />
</p>

<h1 align="center">CallixTV</h1>

<p align="center">
  <em>From Nahuatl <strong>calli</strong> (house / home)</em> — A cozy-futuristic, ad-free, personalized <strong>Android TV Home Launcher</strong> built with <strong>Kotlin</strong> (Jetpack Compose) with a core ranking &amp; personalization engine written in <strong>Blood (<code>v0.0.25</code>)</strong> and compiled to <strong><code>wasm32-wasi</code></strong>.
</p>

<p align="center">
  <a href="https://github.com/xolotlatoani/CallixTV/releases/tag/v0.1.0"><strong>⬇ Download v0.1.0 Universal APK (Pre-Release)</strong></a>
  &nbsp;•&nbsp;
  <a href="#installing-callixtv-on-your-android-tv">Install Guide</a>
  &nbsp;•&nbsp;
  <a href="#setting-up-youtube-personal-feed">YouTube Feed</a>
  &nbsp;•&nbsp;
  <a href="AGENTS.md">AGENTS.md</a>
</p>

Because the Blood engine compiles to portable 32-bit `wasm32-wasi` and runs inside the pure-JVM **Chicory** WebAssembly runtime, a **single universal APK** (`com.callixtv.launcher`) runs natively on both **32-bit (`armeabi-v7a`)** Android TVs and **64-bit (`arm64-v8a`)** Android TVs.

## Screenshots

<table>
  <tr>
    <td align="center" width="50%">
      <strong>For You — Multi-User Profile Switcher, Rotating AI Hero Carousel &amp; Cozy Weather Hearth</strong><br/>
      <img src="https://raw.githubusercontent.com/xolotlatoani/CallixTV/main/docs/screenshots/home-hero.png?v=2" alt="CallixTV Home Hero Carousel" width="100%" />
    </td>
    <td align="center" width="50%">
      <strong>Discover — Dynamic Mood Chips, ✦ AI Recommended Movies/Shows &amp; Live Catalog</strong><br/>
      <img src="https://raw.githubusercontent.com/xolotlatoani/CallixTV/main/docs/screenshots/discover.png?v=2" alt="CallixTV Discover AI Recommendations" width="100%" />
    </td>
  </tr>
  <tr>
    <td align="center" width="50%">
      <strong>Full-Bleed Cinematic Title Modal — US Content Ratings, Advisories, Full Synopsis &amp; Trailer</strong><br/>
      <img src="https://raw.githubusercontent.com/xolotlatoani/CallixTV/main/docs/screenshots/title-modal.png?v=2" alt="CallixTV Full-Bleed Cinematic Title Modal" width="100%" />
    </td>
    <td align="center" width="50%">
      <strong>Apps — Clean Ad-Free Grid &amp; Pin Favorites</strong><br/>
      <img src="https://raw.githubusercontent.com/xolotlatoani/CallixTV/main/docs/screenshots/apps.png?v=2" alt="CallixTV Apps Grid" width="100%" />
    </td>
  </tr>
</table>

## Tech Stack

- **Programming Languages:** **Kotlin** (Android TV UI, services, networking, OAuth, local HTTP setup server) + **Blood `v0.0.25`** (compiled to 32-bit `wasm32-wasi` for ranking & personalization)
- **UI Framework:** Jetpack Compose (Material 3, D-pad 10-foot TV focus navigation, Canvas animated cozy weather hearth)
- **WebAssembly Runtime:** Chicory (`1.7.5`, pure-JVM WASI interpreter)
- **Networking & Media:** OkHttp, Coil, AndroidX `TvProvider`, ZXing QR Code generator, optional Google Gemini Interactions API (`gemini-3.5-flash-lite`)

## Features

- **Welcome Back & 3-Pick Rotating AI Hero Carousel**: Auto-rotates every 8 seconds across 3 freshly shuffled picks with explicit **`✦ WHY`** recommendation pills; pauses on focus so pressing **Left / Right** switches picks and **OK** launches immediately.
- **Multi-User Profile Switcher**: Quick avatar strip right above the Hero Banner — switching profiles isolates Google Account, Calendar, YouTube feed, Gemini AI key/persona, Trakt history, and Continue Watching per user while keeping TMDB shared across the TV.
- **Cozy Weather Ambient Hearth Backdrop**: Detects your TV's native location + live NOAA (`api.weather.gov`) / Open-Meteo weather (zero third-party IP trackers) and smoothly crossfades 4 cozy hearth/lamp scenes per weather condition with rising firelight motes.
- **Zero-Click Ambient AI (Optional Gemini)**: Automatically layers **AI Hero Archetypes**, **`✦ Because You Watched "<Title>"`**, **Auto Evening / Weekend Watch Mode**, **AI Smart App Ordering**, and a **2-column Gemini Viewer Profile** using your 7-day watch habits, YouTube Subscriptions & Liked Videos, TMDB Watchlist, and optional Trakt.tv history — works cleanly with zero nagging even when Gemini is not configured.
- **4-Rail Discover**: Dynamic watch-based mood chips + **`+ More Genres`** hardcoded catalog, **↻ Refresh Picks**, and separate **`✦ AI Recommended Movies`**, **`✦ AI Recommended TV Shows`**, **`Movies For You`**, and **`TV Shows & Series For You`** rails.
- **Full-Bleed Cinematic Title Detail Modal**: HD backdrop artwork, `★ / 10` score, Match %, official **US Content Ratings & Parental Advisories** (`R`, `TV-MA`, `PG-13`, `TV-14`, etc.), zero-flash expandable full description, and main-profile **`🎬 Trailer`** playback.
- **Hardware Remote & Global Search**: Top-bar **Global Google Search (`⌕`)** via Katniss `VoiceInputActivity`, plus full remote **Home** and **Apps** (`ALL_APPS` / `KEYCODE_ALL_APPS`) button support.
- **QR Code Phone Setup (`PhoneSetupServer.kt`)**: Built-in local Wi-Fi setup page (`http://<TV_IP>:8765`) for Gemini AI, YouTube Personal Feed, 1-tap TMDB OAuth callback (supports both v3 API keys & v4 Read Access Tokens), and optional Trakt.tv watch history.
- **Standardized `CallixModal` & Privacy Transparency**: Click any **Data Source** tile in **System** to inspect what it reads locally, what stays 100% on your TV (zero private cloud collection), external requests, and controls.

---

## Installing CallixTV on Your Android TV

### Option A: Install Over Wi-Fi via ADB (Recommended)

1. Download **`CallixTV-v0.1.0-universal.apk`** from the [Releases page](https://github.com/xolotlatoani/CallixTV/releases).
2. On your Android TV, enable **Developer Options**:
   - Go to **Settings → Device Preferences → About**, click **Build** 7 times, then go back to **Developer Options** and enable **USB debugging** / **Network debugging**.
3. Find your TV's local IP address under **Settings → Network & Internet**.
4. From your computer (with [Android Platform-Tools (`adb`)](https://developer.android.com/tools/releases/platform-tools) installed):
   ```bash
   adb connect <TV_IP>:5555
   adb install -r CallixTV-v0.1.0-universal.apk
   ```
5. **Grant Optional On-Device Personalization Permissions** *(for Watch Habits, Calendar, Auto Weather & Continue Watching)*:
   ```bash
   adb shell pm grant com.callixtv.launcher android.permission.GET_ACCOUNTS
   adb shell pm grant com.callixtv.launcher android.permission.READ_CALENDAR
   adb shell pm grant com.callixtv.launcher android.permission.ACCESS_COARSE_LOCATION
   adb shell appops set com.callixtv.launcher GET_USAGE_STATS allow
   adb shell cmd notification allow_listener com.callixtv.launcher/com.blood.tvlauncher.MediaCaptureService
   adb shell settings put secure location_mode 3
   ```
6. **Set CallixTV as Your Default Home Launcher** *(so pressing the Home button opens CallixTV)*:
   ```bash
   # Disable the stock Android TV / Google TV launcher for user 0 (reversible anytime)
   adb shell pm disable-user --user 0 com.google.android.tvlauncher
   # (On newer Google TV devices, the stock package may be com.google.android.apps.tv.launcherx)
   adb shell input keyevent KEYCODE_HOME
   ```
   > **To restore the stock launcher anytime:** `adb shell pm enable com.google.android.tvlauncher`

### Option B: Direct APK Sideload (No Computer Required)

1. Download **`CallixTV-v0.1.0-universal.apk`** from [Releases](https://github.com/xolotlatoani/CallixTV/releases) onto your TV using **Downloader by AFTVnews**, **Send Files to TV**, or a USB drive.
2. Enable **Install unknown apps** for that app in **Settings → Apps → Security & restrictions**, then open the APK to install.
3. Open **CallixTV** from your Apps list (or use a launcher manager to map the Home button).

---

## Setting Up Phone Sync (Gemini AI, TMDB & Trakt)

1. On your TV, go to **System → Setup From Phone (QR)**.
2. Scan the QR code with your phone (connected to the same home Wi-Fi).
3. From your phone browser:
   - **Gemini AI (Optional, per-profile):** Paste a free API key from [aistudio.google.com/apikey](https://aistudio.google.com/apikey) — it auto-saves uniquely for the active profile and immediately activates ambient AI picks & viewer insights.
   - **TMDB Catalog & Watchlist (Optional, shared across TV):** Save a free TMDB v3 API key or v4 Read Access Token from [themoviedb.org/settings/api](https://www.themoviedb.org/settings/api), then tap **Sign In with TMDB (1-Tap)** — approving on TMDB redirects straight back to your TV.
   - **Trakt.tv Cross-Platform History (Optional, per-profile):** Enter your Trakt username & free Client ID from [trakt.tv/oauth/applications](https://trakt.tv/oauth/applications) to feed your watched Netflix/Max/Hulu/Disney+/Prime/Plex history into Gemini.

---

## Setting Up YouTube Personal Feed

- **Installing an Official Signed Release APK (Easiest):** No Google Cloud setup or API keys required — just click **System → Connect YouTube** on your TV (or **Connect YouTube on TV** from Phone Setup) and tap **Allow** once on Google's native TV consent prompt. CallixTV reconnects automatically on every launch and profile switch.
- **Building Your Own Debug / Self-Signed APK From Source:**
  Because Android TV's Google Play Services (`AccountManager`) only issues a `youtube.readonly` OAuth token to APKs whose package name and signing SHA-1 are registered in Google Cloud Console:
  1. Open **[Google Cloud Console → YouTube Data API v3](https://console.cloud.google.com/apis/library/youtube.googleapis.com)**, select or create a project (e.g. `CallixTV`), and click **Enable**.
  2. Go to **APIs & Services → OAuth consent screen**, choose **External**, and add your TV's Google account email under **Test users**.
  3. Get the **SHA-1 fingerprint** of your signing keystore:
     ```bash
     keytool -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android -keypass android
     ```
  4. Go to **APIs & Services → Credentials → Create Credentials → OAuth client ID → Android**, enter package name `com.callixtv.launcher` and your SHA-1, then click **Create**.
  5. Wait ~1–2 minutes, then click **System → Connect YouTube** on your TV and tap **Allow**.

> **Note:** Google deprecated the YouTube Data API v3 `watchHistory` (`HL`) playlist for privacy reasons. Once connected, CallixTV pulls your **YouTube Liked Videos** and **YouTube Subscriptions** (to enrich Gemini), while videos you actively play in YouTube TV are captured automatically in **Continue Watching** via `MediaCaptureService`. Official signed releases are verified with certificate SHA-1 `53:FC:C3:ED:01:9F:93:BD:0C:B9:47:67:6B:88:03:46:21:81:84:BF`.

---

## Building & Releasing From Source

### Project Structure

```text
CallixTV/
├── .github/workflows/release.yml  # Automated signed universal APK GitHub Release workflow
├── engine/                  # Blood 0.0.25 wasm32-wasi core engine
│   ├── package.blood
│   └── main.blood
├── app/                   # Universal 32-bit + 64-bit Kotlin/Compose Android TV APK
│   └── app/src/main/
│       ├── assets/launcher_engine.wasm
│       ├── res/drawable/          # Official CallixTV Aztec calli icon & 16:9 TV banner
│       └── java/com/blood/tvlauncher/
│           ├── MainActivity.kt
│           ├── BloodWasmEngine.kt
│           ├── GeminiPersonalizer.kt
│           ├── TvDataProviders.kt
│           ├── MediaCaptureService.kt
│           ├── YouTubeAndOAuth.kt
│           ├── PhoneSetupServer.kt
│           └── Models.kt
├── docs/                          # Official logo & PII-free screenshots
├── AGENTS.md                      # Architecture & conventions guide for AI coding agents
└── README.md
```

### 1. Test & Build the Blood `wasm32-wasi` Engine
```powershell
cd engine
blood check
blood lint
blood test --engine vm
$env:BLOOD_CPU = "generic"
blood build launcher_engine.main --target wasm32-wasi --emit exe `
  -o ..\app\app\src\main\assets\launcher_engine.wasm
```
*(Ensure your C/WASM toolchain passes `-mno-simd128` for Chicory compatibility — see [AGENTS.md](AGENTS.md) for details.)*

### 2. Build the Universal Android TV APK
```powershell
cd app
gradle assembleDebug --no-daemon
```
For signed releases, push a `v*` tag (e.g. `git tag v0.2.0 && git push origin v0.2.0`) — [`.github/workflows/release.yml`](.github/workflows/release.yml) builds, signs using repository secrets, matches `versionName` to the tag, and publishes the release automatically (`v0.*` tags are marked as pre-releases).

> **Security Note:** Never commit API keys, OAuth secrets, or signing keystores to Git.

## License

Licensed under the **[MIT + No Capture License (MITNC-1.1)](LICENSE)** (`LicenseRef-MITNC-1.1`).
