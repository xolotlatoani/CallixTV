<p align="center">
  <img src="https://raw.githubusercontent.com/xolotlatoani/CallixTV/main/docs/logo.png" alt="CallixTV Logo" width="160" />
</p>

<h1 align="center">CallixTV</h1>

<p align="center">
  <em>From Nahuatl <strong>calli</strong> (house / home)</em> — A cozy-futuristic, ad-free, personalized <strong>Android TV Home Launcher</strong> built with <strong>Kotlin</strong> (Jetpack Compose) with a core ranking &amp; personalization engine written in <a href="https://github.com/anomalyco/blood"><strong>Blood (<code>v0.0.26</code>)</strong></a> and compiled to <strong><code>wasm32-wasi</code></strong>.
</p>

<p align="center">
  <a href="https://github.com/xolotlatoani/CallixTV/releases/tag/v0.4.0"><strong>⬇ Download v0.4.0 Universal APK (Pre-Release)</strong></a>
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

## Tech Stack

- **Programming Languages:** **Kotlin** (Android TV UI, services, networking, OAuth, local HTTP setup server) + **[Blood `v0.0.26`](https://github.com/anomalyco/blood)** (compiled to 32-bit `wasm32-wasi` for ranking & personalization)
- **UI Framework:** Jetpack Compose (Material 3, D-pad 10-foot TV focus navigation, Canvas animated cozy weather hearth)
- **WebAssembly Runtime:** Chicory (`1.7.5`, pure-JVM WASI interpreter)
- **Networking & Media:** OkHttp, Coil, AndroidX `TvProvider`, ZXing QR Code generator, optional Google Gemini Interactions API (`v1/interactions` with live `v1beta/models` discovery & automatic fallback), Trakt.tv OAuth 2.0 PKCE, TMDB API

## Features

- **Welcome Back & 3-Pick Rotating AI Hero Carousel**: Auto-rotates every 8 seconds across 3 freshly shuffled picks with explicit **`✦ WHY`** recommendation pills; pauses on focus so pressing **Left / Right** switches picks and **OK** launches immediately.
- **Multi-User Profile Switcher (Zero Cross-Pollination)**: Quick avatar strip right above the Hero Banner with real Google account first-name lookup — switching profiles instantly restores each user's cached Gemini picks/cards/Viewer Profile (zero automatic Gemini reload on switch) and strictly isolates Google Account, Calendar, YouTube feed, Gemini AI key/cache, Trakt OAuth/history/ratings/watchlist, Already Watched, and Continue Watching per user while keeping TMDB shared across the TV.
- **5 Living-Room Ambient Background Modes**: Choose between **Live Weather** (native Android location + NOAA `api.weather.gov` / Open-Meteo fallback, zero third-party IP trackers), **AI Mood Canvas** (adapts to Gemini's tonight vibe), **Fireplace Hearth**, **Aurora Night**, and **Deep Minimal** — all rendered 100% locally on your TV GPU.
- **Full-Bleed Cinematic Title Detail Modal**: HD backdrop artwork, `★ / 10` Trakt/TMDB community score, Match %, **`✓ INCLUDED`** / **`💲 RENT / BUY`** banner, official **US Content Ratings & Per-Title Parental Advisories** (explicitly flagging **Nudity**, **Sexual Content**, **Foul Language**, **Graphic Violence & Gore**, **Drugs / Alcohol**, and **Intense Themes**), unique on-demand **WHY IT MATCHED YOU** callout (never repeating the plot), fully D-pad scrollable details (zero text cutoff), **`💬 Reviews`** viewer (up to 25 reviews with total count), **`★ Rate`** (1–10 Trakt star rating), **`Mark Watched`** (per-season or whole-show for TV series), **`+ Watch Later`**, and main-profile **`🎬 Trailer`** playback.
- **Subscription-First 4-Rail Discover**: Instant browsing across dynamic watch-based mood chips, platform filter, **`+ More Genres`**, **↻ Refresh Picks**, and separate **`✦ AI Recommended Movies`**, **`✦ AI Recommended TV Shows`**, **`Movies For You`**, and **`TV Shows & Series For You`** rails. Prioritizes titles **included** on your installed subscription apps (`✓ INCLUDED`) and clearly flags **`💲 RENT / BUY`** titles last.
- **Smart Continue Watching**: Captures active playback via `MediaCaptureService` + `TvContract` with a **≥10% minimum progress** threshold (ignoring accidental clicks and preview trailers), auto-marks watched & scrobbles at **≥80%**, deduplicates across apps, and self-heals mismatched thumbnails.
- **Hardware Remote Shortcuts & Smooth Navigation**: Top-bar **Global Google Search (`⌕`)** via Katniss `VoiceInputActivity`, **`CallixRemoteKeyService`** (`AccessibilityService`) for dedicated remote streaming buttons (Netflix, YouTube, Prime Video, Vudu, Hulu, Disney+, Peacock, Tubi, Sling, HBO Max, Paramount+, Apple TV+), plus **Home** (always returns to top of For You, even from a modal) and **Double-Press Back** (scrolls current tab to top).
- **QR Code Phone Setup (`PhoneSetupServer.kt`)**: Built-in local Wi-Fi setup page (`http://<TV_IP>:8765`) for Gemini AI, YouTube Personal Feed, 1-tap TMDB OAuth (v3 API keys & v4 Read Access Tokens), and 1-tap Trakt.tv PKCE sign-in.
- **Live Telemetry & Privacy Transparency**: **System** opens directly to real-time RAM/storage/account telemetry, followed by Connections, AI Model & Review Preferences, Appearance & Atmosphere, and clickable **Data Sources & Transparency** cards inspecting what stays local vs. external endpoints.

---

## Optional Integrations (Gemini AI, Trakt.tv & TMDB)

CallixTV works out of the box with zero API keys using on-device signals and the Blood `wasm32` engine. Connecting any of the optional integrations below unlocks deeper personalization:

### 1. Optional Gemini AI *(Per-Profile)*
- **Live Model Discovery:** Automatically queries `GET v1beta/models` using your API key to list the latest available Gemini & Gemma text models (displaying clean user-friendly names everywhere — no hardcoded stale model lists).
- **Reasoning Effort Picker:** Choose **`Auto`**, **`Minimal`**, **`Low`**, **`Medium`**, **`High`**, or **`XHigh`** (`generation_config.thinking_level`) right in **System → AI Model, Reviews & Device Preferences**, with automatic fallback if a model doesn't support a specific level.
- **Split Parallel Movie & TV Calls:** Runs two lean, parallel `v1/interactions` requests on launch / model switch / manual sync — sending **movie-only** history & exclusions for **Movies** (+ Viewer Profile & brief cards) and **TV-only** history & exclusions for **TV Shows** — merging each onto your screen as soon as it finishes.
- **On-Demand Title Match Insights:** Clicking any non-AI title generates a fast, cached, per-profile **Why It Matched You** explanation on demand (never repeating the plot synopsis).
- **Automatic `503` / `429` Fallback & Clean Errors:** If your selected model hits temporary high demand (`503`) or rate limits (`429`), CallixTV automatically falls back to the next available Flash model without overwriting your preferred setting.
- **Customizable Markdown System Prompts:** All system & task prompts live in [`app/app/src/main/assets/prompts/gemini_system_prompts.md`](app/app/src/main/assets/prompts/gemini_system_prompts.md) (tuned as a precision recommendation engine weighing taste, genre breadth, personal/community ratings, and runtime/pacing) so you can customize them without editing Kotlin.
- **Privacy & Caching:** API keys, Viewer Profiles, picks, and cards are stored locally per TV profile with `store: false` sent on every Gemini API request. Switching profiles restores cached Gemini data immediately without firing new API calls.

### 2. Optional Trakt.tv *(Per-Profile, 1-Tap OAuth 2.0 PKCE)*
- **Zero-Secret 1-Tap Sign-In:** Click **System → Sign In with Trakt** and scan the QR code on your phone to sign in to your existing Trakt.tv account via OAuth 2.0 PKCE (Client ID only, no Client Secret, via [`docs/trakt-callback.html`](docs/trakt-callback.html)).
- **Full Library Sync & Exclusion:** Pulls your complete watched movies (`/users/me/watched/movies?extended=full`), watched shows (`/users/me/watched/shows?extended=full,noseasons`), personal ratings (`/users/me/ratings`), and Watchlist (`/users/me/watchlist?extended=full`). Watched titles are cached per profile and automatically excluded from **For You**, **Discover**, and **Gemini** recommendations.
- **Two-Way Watch Later & Reelgood Bridge:** Toggle **`+ Watch Later`** / **`✓ In Watchlist`** in any title modal (`POST /sync/watchlist` & `/sync/watchlist/remove`). Also automatically pulls **Reelgood** lists if you enable Reelgood's built-in Trakt Two-Way Sync.
- **Per-Season & Whole-Show Watched + Auto-Scrobbling:** Mark movies watched with 1 click, or open the inline **Season / Whole Show** picker for TV series (`S1`, `S2`, ..., or **Whole Show** via `/shows/{id}/progress/watched` & `POST /sync/history`). Finishing **≥80%** of a movie or TV show (including full movies/shows on YouTube) auto-scrobbles to Trakt.
- **1–10 Star Personal Ratings:** Click **`★ Rate`** in any title modal to rate `1★`–`10★` (or `Clear`) directly to Trakt (`POST /sync/ratings`), feeding your ratings straight into Gemini's taste engine.
- **Randomized Watch Again Rail:** Shuffles across your combined local + Trakt watched library on each launch/refresh so you always see fresh rewatch ideas.
- **Community Ratings & Spoiler-Filtered Reviews:** Fetches Trakt community scores and up to **25** top liked reviews with real total counts (`X-Pagination-Item-Count`), honoring your **Review Spoilers: Hidden / Allowed** setting in **System**.

### 3. Optional TMDB *(Shared Across All TV Profiles)*
- **Subscription-First Catalog & Rent/Buy Indicators:** Queries TMDB `/discover/movie` and `/discover/tv` filtered by your installed streaming apps' watch providers (`flatrate|free|ads`) first, flagging **`✓ INCLUDED`** vs. **`💲 RENT / BUY`** (such as YouTube Movies) cleanly on cards and inside the modal.
- **Per-Title Content Advisories:** Reads TMDB US certification descriptors (`/release_dates`, `/content_ratings`) and crowd-verified content keywords (`/keywords`) to display official US ratings (`R`, `TV-MA`, `PG-13`, `TV-14`, etc.) alongside explicit flags for **Nudity**, **Sexual Content**, **Foul Language**, **Graphic Violence & Gore**, **Drugs / Alcohol**, and **Intense Themes**.
- **HD Artwork, Trailers & Reviews Fallback:** Supplies high-resolution backdrops/posters, official YouTube trailer links, optional 1-tap TMDB Watchlist sync, and automatic review fallback when Trakt has no reviews for a title. Supports both TMDB **v3 API keys** and **v4 Read Access Tokens**.

---

## Installing CallixTV on Your Android TV

### Option A: Install Over Wi-Fi via ADB (Recommended)

1. Download **`CallixTV-v0.3.0-universal.apk`** from the [Releases page](https://github.com/xolotlatoani/CallixTV/releases).
2. On your Android TV, enable **Developer Options**:
   - Go to **Settings → Device Preferences → About**, click **Build** 7 times, then go back to **Developer Options** and enable **USB debugging** / **Network debugging**.
3. Find your TV's local IP address under **Settings → Network & Internet**.
4. From your computer (with [Android Platform-Tools (`adb`)](https://developer.android.com/tools/releases/platform-tools) installed):
   ```bash
   adb connect <TV_IP>:5555
   adb install -r CallixTV-v0.3.0-universal.apk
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

1. Download **`CallixTV-v0.3.0-universal.apk`** from [Releases](https://github.com/xolotlatoani/CallixTV/releases) onto your TV using **Downloader by AFTVnews**, **Send Files to TV**, or a USB drive.
2. Enable **Install unknown apps** for that app in **Settings → Apps → Security & restrictions**, then open the APK to install.
3. Open **CallixTV** from your Apps list (or use a launcher manager to map the Home button).

---

## Setting Up Phone Sync (Gemini AI, TMDB & Trakt)

1. On your TV, go to **System → Setup From Phone (QR)**.
2. Scan the QR code with your phone (connected to the same home Wi-Fi).
3. From your phone browser:
   - **Gemini AI (Optional, per-profile):** Paste a free API key from [aistudio.google.com/apikey](https://aistudio.google.com/apikey) — it auto-saves uniquely for the active profile, discovers the latest available Gemini/Gemma models, and immediately activates ambient AI picks & your Viewer Profile.
   - **TMDB Catalog & Watchlist (Optional, shared across TV):** Save a free TMDB v3 API key or v4 Read Access Token from [themoviedb.org/settings/api](https://www.themoviedb.org/settings/api), then tap **Sign In with TMDB (1-Tap)** — approving on TMDB redirects straight back to your TV.
   - **Trakt.tv Two-Way Sync (Optional, per-profile):** Click **System → Sign In with Trakt** and scan the QR code on your phone to sign in to your existing Trakt.tv account via 1-tap OAuth 2.0 PKCE (no manual API key or Client Secret needed). Syncs your watched history, Watch Later list (including Reelgood via Trakt sync), ratings, and spoiler-filtered reviews.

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
├── engine/                        # Blood 0.0.26 wasm32-wasi core engine
│   ├── package.blood
│   └── main.blood
├── app/                           # Universal 32-bit + 64-bit Kotlin/Compose Android TV APK
│   └── app/src/main/
│       ├── assets/
│       │   ├── launcher_engine.wasm
│       │   └── prompts/gemini_system_prompts.md  # Editable Markdown AI system & task prompts
│       ├── res/drawable/          # Official CallixTV Aztec calli icon & 16:9 TV banner
│       └── java/com/blood/tvlauncher/
│           ├── MainActivity.kt
│           ├── HubTab.kt
│           ├── DiscoverTab.kt
│           ├── AppsTab.kt
│           ├── SystemTab.kt
│           ├── UiComponents.kt
│           ├── LauncherPrefs.kt
│           ├── BloodWasmEngine.kt
│           ├── GeminiPersonalizer.kt
│           ├── TvDataProviders.kt
│           ├── MediaCaptureService.kt
│           ├── CallixRemoteKeyService.kt
│           ├── YouTubeAndOAuth.kt
│           ├── PhoneSetupServer.kt
│           └── Models.kt
├── docs/                          # Official logo, PII-free screenshots & Trakt PKCE OAuth callback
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
gradle assembleDebug
```
For signed releases, push a `v*` tag (e.g. `git tag v0.3.0 && git push origin v0.3.0`) — [`.github/workflows/release.yml`](.github/workflows/release.yml) builds, signs using repository secrets, matches `versionName` to the tag, and publishes the release automatically (`v0.*` tags are marked as pre-releases).

> **Security Note:** Never commit API keys, OAuth secrets, or signing keystores to Git.

## License

Licensed under the **[MIT + No Capture License (MITNC-1.1)](LICENSE)** (`LicenseRef-MITNC-1.1`).
