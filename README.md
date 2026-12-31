<p align="center">
  <img src="https://raw.githubusercontent.com/xolotlatoani/CallixTV/main/docs/logo.png" alt="CallixTV Logo" width="160" />
</p>

<h1 align="center">CallixTV</h1>

<p align="center">
  <em>From Nahuatl <strong>calli</strong> (house / home)</em> — An ad-free, privacy-first, multi-profile <strong>Android TV Home Launcher</strong> built with <strong>Kotlin (Jetpack Compose)</strong>, native <strong>Media3 ExoPlayer</strong>, and a core ranking engine written in <a href="https://github.com/anomalyco/blood"><strong>Blood (<code>v0.0.26</code>)</strong></a> compiled to <strong><code>wasm32-wasi</code></strong>.
</p>

<p align="center">
  <a href="https://github.com/xolotlatoani/CallixTV/releases/tag/v0.4.0"><strong>⬇ Download v0.4.0 Universal APK (Pre-Release)</strong></a>
  &nbsp;•&nbsp;
  <a href="#what-is-callixtv">Overview</a>
  &nbsp;•&nbsp;
  <a href="#screenshots">Screenshots</a>
  &nbsp;•&nbsp;
  <a href="#features">Features</a>
  &nbsp;•&nbsp;
  <a href="#installing-callixtv-on-your-android-tv">Install Guide</a>
  &nbsp;•&nbsp;
  <a href="#contributing">Contributing</a>
</p>

---

## What Is CallixTV?

Modern Android TV and Google TV home screens are crowded with sponsored banners, unrequested recommendations for apps you don't own, and slow UIs. **CallixTV** replaces the stock launcher with a fast, 60fps living-room hub that puts **your apps, your watch history, your live sports, and your live streams** front and center — with **zero ads** and **zero mandatory accounts or API keys**.

- **Works out of the box:** Installs cleanly with no API keys required — uses on-device signals and the compiled Blood `wasm32` engine locally.
- **Only shows what you can actually watch:** Filters movie/TV recommendations and Live Sports strictly to apps installed on your TV (while clearly flagging **`➕ ADD-ON`** channels and **`💲 RENT / BUY`** options inside apps you own).
- **One universal APK for every Android TV:** Because the Blood core engine compiles to portable 32-bit `wasm32-wasi` and runs inside the pure-JVM **Chicory** runtime, a single APK (`com.callixtv.launcher`) runs natively on both **32-bit (`armeabi-v7a`)** and **64-bit (`arm64-v8a`)** Android TVs.
- **Zero remote typing:** Built-in local Wi-Fi **Phone Setup (`http://<TV_IP>:8765`)** lets you connect optional services (Gemini AI, Trakt.tv, TMDB, YouTube) or cast `.m3u8` streams straight from your phone browser via QR code.

---

## Screenshots

<table>
  <tr>
    <td align="center" width="50%">
      <strong>For You — Multi-User Profile Switcher, Rotating AI Hero Carousel &amp; Ambient Backdrop</strong><br/>
      <img src="https://raw.githubusercontent.com/xolotlatoani/CallixTV/main/docs/screenshots/home-hero.png?v=4" alt="CallixTV Home Hero Carousel" width="100%" />
    </td>
    <td align="center" width="50%">
      <strong>Discover — Canonical Mood &amp; Platform Filters, ✦ AI Recommended Movies &amp; Uniform Badges</strong><br/>
      <img src="https://raw.githubusercontent.com/xolotlatoani/CallixTV/main/docs/screenshots/discover.png?v=4" alt="CallixTV Discover AI Recommendations" width="100%" />
    </td>
  </tr>
  <tr>
    <td align="center" width="50%">
      <strong>Cinematic Title Modal — Add-On Detection, Per-Title Advisories, More Like This &amp; Back-Stack</strong><br/>
      <img src="https://raw.githubusercontent.com/xolotlatoani/CallixTV/main/docs/screenshots/title-modal.png?v=4" alt="CallixTV Full-Bleed Cinematic Title Modal" width="100%" />
    </td>
    <td align="center" width="50%">
      <strong>Live Sports — Real-Time Scores &amp; Upcoming Matches Filtered Strictly to Your Installed Apps</strong><br/>
      <img src="https://raw.githubusercontent.com/xolotlatoani/CallixTV/main/docs/screenshots/live-sports.png?v=1" alt="CallixTV Live Sports Tab" width="100%" />
    </td>
  </tr>
  <tr>
    <td align="center" width="50%">
      <strong>Live Streams &amp; IPTV — Native Media3 HLS Player, Phone M3U8 Casting &amp; Per-Country Filters</strong><br/>
      <img src="https://raw.githubusercontent.com/xolotlatoani/CallixTV/main/docs/screenshots/live-iptv.png?v=1" alt="CallixTV Live Streams and IPTV Tab" width="100%" />
    </td>
    <td align="center" width="50%">
      <strong>Account Modal — Scrollable ✦ Gemini Viewer Profile &amp; Connected Integrations</strong><br/>
      <img src="https://raw.githubusercontent.com/xolotlatoani/CallixTV/main/docs/screenshots/ai-profile.png?v=3" alt="CallixTV Gemini Viewer Profile Modal" width="100%" />
    </td>
  </tr>
  <tr>
    <td align="center" width="50%">
      <strong>System — Live Gemini Model Picker, Reasoning Effort, Spoiler Protection &amp; 1-Tap Connections</strong><br/>
      <img src="https://raw.githubusercontent.com/xolotlatoani/CallixTV/main/docs/screenshots/system-ai.png?v=3" alt="CallixTV System AI Model and Reasoning Effort Settings" width="100%" />
    </td>
    <td align="center" width="50%">
      <strong>Apps — Clean Ad-Free Grid, Long-Press App Options &amp; Pin Favorites</strong><br/>
      <img src="https://raw.githubusercontent.com/xolotlatoani/CallixTV/main/docs/screenshots/apps.png?v=2" alt="CallixTV Apps Grid" width="100%" />
    </td>
  </tr>
</table>

---

## Features

### Home Hub & Multi-User Profiles (`For You`)
- **3-Pick Rotating Hero Carousel:** Rotates every 8 seconds across personalized picks with explicit **`✦ WHY`** callouts; pauses on focus so **Left / Right** switches picks and **OK** opens details.
- **Multi-User Profile Switcher (Zero Cross-Pollination):** Switch profiles right above the Hero Banner. Each profile keeps its own isolated Google Account, Calendar, YouTube feed, Gemini API key & cached picks/Viewer Profile, Trakt.tv history/ratings/watchlist, Already Watched, and Continue Watching — while sharing TMDB and IPTV playlists across the TV.
- **Smart Continue Watching:** Tracks real playback (`10%–89%`) via `MediaCaptureService` + `TvContract`, ignores accidental clicks, trailers, finished (`≥90%`) videos, and YouTube Kids channels, and auto-scrobbles movies/shows at **≥80%**.
- **5 GPU-Rendered Ambient Backgrounds:** **Live Weather** (native Android location + NOAA NWS / Open-Meteo, zero IP trackers), **AI Mood Canvas**, **Fireplace Hearth**, **Aurora Night**, and **Deep Minimal** — with zero-recomposition draw-phase rendering that automatically pauses behind modals for 60fps UI smoothness.

### Discover & Cinematic Title Detail Modal (`Discover`)
- **Installed-Apps-First 4-Rail Discover:** Filter by dynamic watch-based mood chips, **`+ More Genres`**, and installed platforms across **`✦ AI Recommended Movies`**, **`✦ AI Recommended TV Shows`**, **`Movies For You`**, and **`TV Shows & Series For You`**.
- **Full-Bleed Title Modal with "More Like This" Back-Stack:**
  - Defaults focus straight to **`▶ Watch`** (with native Hulu `ACTION_SEARCH` deep-linking).
  - Shows official US Content Ratings & per-title advisories (**Nudity**, **Sexual Content**, **Foul Language**, **Graphic Violence & Gore**, **Drugs / Alcohol**, **Intense Themes**), **`➕ ADD-ON`** vs **`💲 RENT / BUY`** availability, unique on-demand **Why It Matched You** insights, **`💬 Reviews`** (auto-focused for instant Up/Down scrolling), **`★ Rate`** (1–10 Trakt stars), per-season/whole-show **`Watched`**, and **`+ Watch Later`**.
  - Includes a live **More Like This** strip & full gallery — clicking any related title refreshes the modal and tracks your navigation trail so pressing **Back** walks cleanly back through every title (and steps back one level from Reviews, Rate, or Seasons without accidentally closing the modal).

### Live Sports & Native M3U8 / IPTV (`Live Sports`)
- **Live Sports (Installed Apps Only):** Real-time scores, game clocks, team logos, and upcoming schedules across **NFL, NCAAF, NBA, Premier League, Champions League, MLS, La Liga, Liga MX, MLB, NHL, UFC, Formula 1, and ATP Tennis** — strictly filtered to apps installed on your TV (including **YouTube TV**, **Prime Video**, **Peacock**, **Paramount+**, **HBO Max**, **Hulu**, **Disney+**, **Apple TV+**) with clear subscription/add-on badges.
- **Native Media3 ExoPlayer (HLS) & Multi-Playlist Auto-Indexer:**
  - Hardware-accelerated in-launcher `.m3u8` playback with **adaptive bitrate**, **chunkless fast HLS prep**, live-edge buffer tuning, auto `BEHIND_LIVE_WINDOW` recovery, `http://` & cross-protocol redirect support, `OK` Play/Pause, `▶` **Jump to Live**, and `▲ / ▼` channel surfing.
  - **Per-Country Filtering:** Built-in open public playlists (`iptv-org`) with **`🇲🇽 Mexico`**, **`🇺🇸 United States`**, **`🇪🇸 Spain`**, **`🇬🇧 UK`**, **`🇨🇦 Canada`**, and **`🌎 All Countries`** — indexing full A–Z channel catalogs automatically.
  - **1-Tap Phone-to-TV M3U8 Casting:** Scan the QR code from **`📡 Cast M3U8 / Add Playlist`** to cast any `.m3u8` link directly to the TV or add your own `.m3u` playlists to the auto-indexer.

### Apps, Remote Shortcuts & System (`Apps` / `System`)
- **Long-Press App Options:** Hold **OK** (or press **Menu**) on any app tile to **Open**, **Pin / Unpin**, **Clear Cache / Data**, or **Uninstall**.
- **Hardware Remote Shortcuts:** Built-in `CallixRemoteKeyService` (`AccessibilityService`) maps dedicated remote streaming buttons (Netflix, YouTube, Prime Video, Vudu, Hulu, Disney+, Peacock, Tubi, Sling, HBO Max, Paramount+, Apple TV+), plus **Home** (returns to top of For You) and **Double-Back** (scrolls current tab to top).
- **Live Telemetry & Transparency:** Real-time RAM, storage, and account telemetry plus clickable **Data Sources & Transparency** cards detailing what stays local vs. external APIs.

---

## Tech Stack

- **Languages:** **Kotlin** (Android TV Compose UI, services, networking, OAuth, local HTTP setup server) + **[Blood `v0.0.26`](https://github.com/anomalyco/blood)** (compiled to 32-bit `wasm32-wasi` for core ranking & personalization)
- **UI & Performance:** Jetpack Compose (Material 3, 10-foot D-pad focus memory, `Crossfade` tab transitions, GPU-only `graphicsLayer` focus scaling, bounded `RGB_565` Coil image decoding)
- **Media & WebAssembly:** AndroidX **Media3 ExoPlayer (`1.5.1`)** + `media3-exoplayer-hls`, **Chicory (`1.7.5`)** pure-JVM WASI runtime
- **Networking & Integrations:** OkHttp, Coil, AndroidX `TvProvider`, ZXing QR generator, optional Google Gemini Interactions API (`v1/interactions` + `v1beta/models`), Trakt.tv OAuth 2.0 PKCE, TMDB API, ESPN public scoreboards

---

## Optional Integrations (Gemini AI, Trakt.tv & TMDB)

CallixTV works out of the box with zero API keys. Connecting any of the optional integrations below unlocks deeper personalization:

### 1. Optional Gemini AI *(Per-Profile)*
- **Live Model Discovery:** Queries `GET v1beta/models` with your API key to list the latest available Gemini & Gemma text models using clean friendly names (no stale hardcoded lists).
- **Reasoning Effort Picker:** Choose **`Auto`**, **`Minimal`**, **`Low`**, **`Medium`**, **`High`**, or **`XHigh`** (`generation_config.thinking_level`) in **System → AI Model, Reviews & Device Preferences**.
- **Split Parallel Movie & TV Calls:** Runs lean parallel movie-only and TV-only `v1/interactions` calls with automatic `503` / `429` Flash fallback and fast cached on-demand **Why It Matched You** insights.
- **Editable Markdown Prompts:** Customize system & task prompts directly in [`app/app/src/main/assets/prompts/gemini_system_prompts.md`](app/app/src/main/assets/prompts/gemini_system_prompts.md).
- **Privacy First:** Stored locally per TV profile with `store: false` on every Gemini request; switching profiles restores cached results immediately without extra API calls.

### 2. Optional Trakt.tv *(Per-Profile, 1-Tap OAuth 2.0 PKCE)*
- **Zero-Secret 1-Tap Sign-In:** Scan the QR code in **System → Sign In with Trakt** (OAuth 2.0 PKCE via [`docs/trakt-callback.html`](docs/trakt-callback.html)).
- **Full Sync & Controls:** Syncs watched movies/shows, personal 1–10 star ratings, two-way **Watch Later** (and **Reelgood** via Trakt two-way sync), per-season/whole-show watched toggles, auto-scrobbling at ≥80%, randomized **Watch Again**, and up to **25** spoiler-filtered community reviews.

### 3. Optional TMDB *(Shared Across All TV Profiles)*
- **Availability & Advisories:** Powers live streaming provider checks (`✓ INCLUDED`, `➕ ADD-ON`, `💲 RENT / BUY`), official US content ratings & per-title advisories, HD backdrops, trailers, **More Like This**, and review fallbacks. Supports both TMDB **v3 API keys** and **v4 Read Access Tokens**.

---

## Installing CallixTV on Your Android TV

### Option A: Install Over Wi-Fi via ADB (Recommended — Full Features)

1. Download **`CallixTV-v0.4.0-universal.apk`** from the [Releases page](https://github.com/xolotlatoani/CallixTV/releases).
2. On your Android TV, enable **Developer Options**:
   - **Settings → System (or Device Preferences) → About** → click **Build** 7 times → open **Developer Options** and enable **USB / Network debugging**.
3. Find your TV's local IP address under **Settings → Network & Internet**, then run from your computer:
   ```bash
   adb connect <TV_IP>:5555
   adb install -r CallixTV-v0.4.0-universal.apk
   ```
4. **Grant Optional On-Device Permissions** *(Continue Watching, Usage Stats, Remote Shortcuts, Weather & Calendar)*:
   ```bash
   adb shell pm grant com.callixtv.launcher android.permission.GET_ACCOUNTS
   adb shell pm grant com.callixtv.launcher android.permission.READ_CALENDAR
   adb shell pm grant com.callixtv.launcher android.permission.ACCESS_COARSE_LOCATION
   adb shell appops set com.callixtv.launcher GET_USAGE_STATS allow
   adb shell cmd notification allow_listener com.callixtv.launcher/com.blood.tvlauncher.MediaCaptureService
   adb shell settings put secure enabled_accessibility_services com.callixtv.launcher/com.blood.tvlauncher.CallixRemoteKeyService
   adb shell settings put secure accessibility_enabled 1
   adb shell settings put secure location_mode 3
   ```
5. **Set CallixTV as Your Default Home Launcher:**
   ```bash
   # Disable the stock Android TV / Google TV launcher for user 0 (reversible anytime)
   adb shell pm disable-user --user 0 com.google.android.tvlauncher
   # (On newer Google TV devices, the stock package may be com.google.android.apps.tv.launcherx)
   adb shell input keyevent KEYCODE_HOME
   ```
   > **To restore the stock launcher anytime:** `adb shell pm enable com.google.android.tvlauncher`

### Option B: Direct APK Sideload (No Computer Needed)

1. Download **`CallixTV-v0.4.0-universal.apk`** from [Releases](https://github.com/xolotlatoani/CallixTV/releases) onto your TV using **Downloader by AFTVnews**, **Send Files to TV**, or a USB drive.
2. Allow **Install unknown apps** for that app in TV Settings and install the APK.
3. Open **CallixTV** → **System → Setup From Phone (QR)** to configure optional integrations or cast `.m3u8` streams from your phone.

---

## Setting Up YouTube Personal Feed

- **Official Signed Release APK (Easiest):** No Google Cloud setup needed — click **System → Connect YouTube** on your TV (or from Phone Setup) and tap **Allow** once on Google's native TV consent prompt.
- **Self-Signed / Debug Builds From Source:** Register your debug keystore's SHA-1 fingerprint for package `com.callixtv.launcher` in **[Google Cloud Console → YouTube Data API v3](https://console.cloud.google.com/apis/library/youtube.googleapis.com)** (OAuth consent screen → External → add your email as a Test user → Create Android OAuth client ID).
  ```bash
  keytool -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android -keypass android
  ```
  > Official signed releases are verified with certificate SHA-1 `53:FC:C3:ED:01:9F:93:BD:0C:B9:47:67:6B:88:03:46:21:81:84:BF`.

---

## Contributing

Contributions, bug reports, feature ideas, and pull requests are welcome!

### Prerequisites
- **JDK 17** (`JAVA_HOME` pointing to JDK 17)
- **Android SDK** (`compileSdk 35`, `minSdk 28`, Android Platform-Tools `adb`)
- **Gradle 8+** (or Android Studio)
- **Blood `v0.0.26`** + **Clang 16+ / WASI SDK** *(only required if modifying `engine/main.blood`)* — see [anomalyco/blood](https://github.com/anomalyco/blood)

### Project Structure

```text
CallixTV/
├── .github/workflows/release.yml        # Automated signed universal APK release workflow
├── engine/                              # Blood 0.0.26 wasm32-wasi core ranking engine
│   ├── package.blood
│   └── main.blood
├── app/                                 # Universal 32-bit + 64-bit Kotlin/Compose Android TV app
│   └── app/src/main/
│       ├── assets/
│       │   ├── launcher_engine.wasm     # Prebuilt Blood wasm32 binary (Chicory-compatible)
│       │   └── prompts/gemini_system_prompts.md
│       └── java/com/blood/tvlauncher/
│           ├── MainActivity.kt          # Root navigation, modals, back-stack & focus memory
│           ├── LauncherConstants.kt     # Centralized domain enums & named constants
│           ├── Models.kt                # Immutable UI/domain data models & Blood JSON codec
│           ├── HubTab.kt                # For You hero carousel, Continue Watching & rails
│           ├── DiscoverTab.kt           # Mood/platform filters & 4-rail catalog
│           ├── SportsTab.kt             # Live Sports + Live Streams/IPTV tab
│           ├── SportsDataProvider.kt    # ESPN scoreboard fetcher & installed-app matcher
│           ├── IptvManager.kt           # Multi-playlist M3U/M3U8 indexer & country filters
│           ├── LiveStreamPlayerDialog.kt# Native Media3 ExoPlayer HLS player
│           ├── AppsTab.kt               # Ad-free app grid & pin mode
│           ├── SystemTab.kt             # Telemetry, connections, AI & appearance settings
│           ├── UiComponents.kt          # Shared TV cards, pills, ambient canvas & modals
│           ├── LauncherPrefs.kt         # Per-profile & shared SharedPreferences layer
│           ├── BloodWasmEngine.kt       # Chicory JVM WebAssembly bridge
│           ├── GeminiPersonalizer.kt    # Optional Gemini Interactions API client
│           ├── TvDataProviders.kt       # TMDB, weather, calendar, usage & deep-linking
│           ├── YouTubeAndOAuth.kt       # YouTube OAuth, Trakt PKCE & TMDB auth
│           ├── MediaCaptureService.kt   # NotificationListener Continue Watching capture
│           ├── CallixRemoteKeyService.kt# AccessibilityService hardware remote buttons
│           └── PhoneSetupServer.kt      # Local Wi-Fi HTTP setup & M3U8 cast server
├── docs/                                # Logo, PII-free screenshots & Trakt PKCE callback
├── AGENTS.md                            # Architecture & conventions guide for coding agents
└── README.md
```

### Local Development Workflow

1. **Fork & clone the repository:**
   ```bash
   git clone https://github.com/<your-username>/CallixTV.git
   cd CallixTV
   ```
2. **Build & install a debug APK to your Android TV or TV emulator:**
   ```bash
   cd app
   gradle assembleDebug
   adb connect <TV_IP>:5555
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```
3. **If you modify the Blood core engine (`engine/main.blood`):**
   ```powershell
   cd engine
   blood check
   blood lint
   blood test --engine vm
   $env:BLOOD_CPU = "generic"
   blood build --target wasm32-wasi --release -o ..\app\app\src\main\assets\launcher_engine.wasm
   ```
   > **Important:** The compiled `launcher_engine.wasm` must target `BLOOD_CPU=generic` (`-mno-simd128`) so Chicory executes it cleanly on both 32-bit and 64-bit devices.

### Coding Guidelines & Pull Requests
- **No magic numbers or strings:** Put shared identifiers, thresholds, timeouts, URLs, and categories in [`LauncherConstants.kt`](app/app/src/main/java/com/blood/tvlauncher/LauncherConstants.kt) (Kotlin) or top-level `const` declarations in [`engine/main.blood`](engine/main.blood) (Blood).
- **Keep TV UX 60fps & D-pad friendly:** Use `.graphicsLayer { ... }` for focus scaling, stable `key`s on `LazyRow`/`LazyColumn`, and verify navigation with a TV D-pad (including **Back** focus restoration).
- **Strict profile isolation & privacy:** Never cross-pollinate per-profile state (Google, YouTube, Gemini, Trakt, Watch Later, Continue Watching) and never commit API keys, tokens, keystores, or PII in code or screenshots.
- **Keep PRs focused:** Include a clear summary of what changed, how you tested it on an Android TV device or emulator, and screenshots for UI changes. Signed commits (`git commit -S`) are appreciated!
- **Automated Releases:** Pushing a `v*` tag (e.g. `git tag -s v0.4.0 && git push origin v0.4.0`) triggers [`.github/workflows/release.yml`](.github/workflows/release.yml) to build and publish a signed universal APK.
