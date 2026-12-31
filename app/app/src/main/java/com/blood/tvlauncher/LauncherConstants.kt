package com.blood.tvlauncher

/**
 * Centralized domain enums and named constants for CallixTV.
 *
 * Eliminates magic numbers and raw string literals across the launcher, data providers,
 * OAuth/API clients, persistence layer, accessibility key handler, and Compose UI.
 */

enum class MediaKind(val apiValue: String, val displayLabel: String) {
    MOVIE("MOVIE", "Movie"),
    SERIES("SERIES", "TV Series");

    companion object {
        fun fromRaw(raw: String): MediaKind =
            if (raw.equals(MOVIE.apiValue, ignoreCase = true)) MOVIE else SERIES

        fun isMovie(raw: String): Boolean = raw.equals(MOVIE.apiValue, ignoreCase = true)
    }
}

enum class AppCategory(val code: String) {
    ALL("ALL"),
    STREAMING("STREAMING"),
    MUSIC("MUSIC"),
    SYSTEM("SYSTEM"),
    OTHER("OTHER");

    companion object {
        val FILTER_TABS: List<AppCategory> = listOf(ALL, STREAMING, MUSIC, SYSTEM)
    }
}

enum class ContentAccessType(val code: String, val badgeLabel: String) {
    INCLUDED("INCLUDED", "✓ INCLUDED"),
    FREE("FREE", "✓ FREE"),
    RENT_OR_BUY("RENT / BUY", "💲 RENT / BUY"),
    ADD_ON("ADD-ON", "➕ ADD-ON REQUIRED"),
    EXTRA_SUB("EXTRA SUB", "EXTRA SUBSCRIPTION"),
    UNKNOWN("", "");

    val isRentOrBuy: Boolean
        get() = this == RENT_OR_BUY

    companion object {
        fun fromRaw(raw: String): ContentAccessType {
            val normalized = raw.trim().uppercase()
            return when {
                normalized == INCLUDED.code -> INCLUDED
                normalized == FREE.code -> FREE
                normalized == ADD_ON.code -> ADD_ON
                normalized == EXTRA_SUB.code -> EXTRA_SUB
                normalized.contains("RENT") || normalized.contains("BUY") -> RENT_OR_BUY
                else -> UNKNOWN
            }
        }
    }
}

enum class StreamingPackage(val packageName: String, val displayName: String) {
    NETFLIX("com.netflix.ninja", "Netflix"),
    YOUTUBE("com.google.android.youtube.tv", "YouTube"),
    YOUTUBE_TV("com.google.android.youtube.tvunplugged", "YouTube TV"),
    PRIME_VIDEO("com.amazon.amazonvideo.livingroom", "Prime Video"),
    VUDU("air.com.vudu.air.DownloaderTablet", "Vudu"),
    HULU("com.hulu.livingroomplus", "Hulu"),
    DISNEY_PLUS("com.disney.disneyplus", "Disney+"),
    PEACOCK("com.peacocktv.peacockandroid", "Peacock TV"),
    TUBI("com.tubitv", "Tubi"),
    SLING("com.sling", "Sling TV"),
    GOOGLE_PLAY("com.android.vending", "Google Play"),
    HBO_MAX("com.wbd.stream", "HBO Max"),
    PARAMOUNT_PLUS("com.cbs.ott", "Paramount+"),
    APPLE_TV("com.apple.atve.androidtv.appletv", "Apple TV+"),
    PLUTO_TV("tv.pluto.android", "Pluto TV"),
    PLEX("com.plexapp.android", "Plex")
}

object RemoteKeyCodes {
    const val KEYCODE_NETFLIX = 265
    const val KEYCODE_YOUTUBE = 293
    const val SCAN_YOUTUBE = 245
    const val KEYCODE_AMAZON_PRIME = 295
    const val SCAN_AMAZON_PRIME = 244
    const val SCAN_VUDU = 258
    const val KEYCODE_HULU = 296
    const val SCAN_HULU_PRIMARY = 248
    const val SCAN_HULU_ALT = 469
    const val KEYCODE_DISNEY_PLUS = 607
    const val SCAN_DISNEY_PLUS = 481
    const val KEYCODE_PEACOCK = 608
    const val SCAN_PEACOCK = 483
    const val KEYCODE_TUBI = 606
    const val SCAN_TUBI = 482
    const val SCAN_SLING = 243
    const val KEYCODE_GOOGLE_PLAY = 303
    const val SCAN_GOOGLE_PLAY = 260

    const val UNHANDLED_KEYCODE_LOG_THRESHOLD = 180
    const val UNHANDLED_SCANCODE_LOG_THRESHOLD = 240
}

object PrefKeys {
    const val PREFS_FILE_NAME = "blood_tv_prefs"
    const val LOCAL_PROFILE_EMAIL = "tv.local"
    const val LOCAL_PROFILE_KEY_SUFFIX = "tv_local"
    const val DEFAULT_PROFILE_NAME = "Living Room"
    const val EMPTY_JSON_ARRAY = "[]"

    const val ACTIVE_PROFILE_EMAIL = "active_profile_email"
    const val GEMINI_API_KEY = "gemini_api_key"
    const val TMDB_API_KEY = "tmdb_api_key"
    const val TMDB_SESSION_ID = "tmdb_session_id"
    const val TRAKT_USERNAME = "trakt_username"
    const val TRAKT_ACCESS_TOKEN = "trakt_access_token"
    const val TRAKT_REFRESH_TOKEN = "trakt_refresh_token"
    const val TRAKT_CLIENT_ID = "trakt_client_id"
    const val TRAKT_APP_CLIENT_ID = "trakt_app_client_id"
    const val LAST_TRAILER_LAUNCH_MS = "last_trailer_launch_ms"
    const val LAST_TRAILER_TITLE = "last_trailer_title"
    const val WATCHED_TITLES = "watched_titles"
    const val TRAKT_WATCHED_CACHE = "trakt_watched_cache"
    const val WATCHLIST_PICKS = "watchlist_picks"
    const val CITY_OVERRIDE = "city_override"
    const val CUSTOM_PROFILE_NAME = "custom_profile_name"
    const val LINKED_GOOGLE_EMAIL = "linked_google_email"
    const val GOOGLE_GIVEN_NAME = "google_given_name"
    const val THEME_NAME = "theme_name"
    const val BACKGROUND_MODE = "background_mode"
    const val ALLOW_REVIEW_SPOILERS = "allow_review_spoilers"
    const val GEMINI_MODEL_ID = "gemini_model_id"
    const val LEGACY_GEMINI_MODEL_OPTION = "gemini_model_option"
    const val GEMINI_REASONING_EFFORT = "gemini_reasoning_effort"
    const val CACHED_GEMINI_MODELS = "cached_gemini_models"
    const val CACHED_GEMINI_PERSONA = "gemini_persona_cache"
    const val CACHED_GEMINI_PICKS = "gemini_picks_cache"
    const val CACHED_GEMINI_CARDS = "gemini_cards_cache"
    const val PINNED_PACKAGES = "pinned_pkgs"
    const val LAUNCH_COUNT_PREFIX = "launch_"
    const val SAVED_WATCH_NEXT = "saved_watch_next"
    const val IPTV_PLAYLISTS = "iptv_playlists"
    const val IPTV_CAST_STREAMS = "iptv_cast_streams"
}

object WatchThresholds {
    const val MIN_CONTINUE_WATCHING_PROGRESS_PCT = 10L
    const val MAX_CONTINUE_WATCHING_PROGRESS_PCT = 90L
    const val AUTO_SCROBBLE_COMPLETION_PCT = 80L
    const val AUTO_SCROBBLE_MIN_DURATION_MS = 480_000L // 8 minutes
    const val YOUTUBE_FEATURE_FILM_MIN_DURATION_MS = 4_500_000L // 75 minutes
    const val SHORT_TRAILER_MAX_DURATION_MS = 300_000L // 5 minutes
    const val CONTINUE_WATCHING_FALLBACK_POSITION_MS = 120_000L // 2 minutes when duration is unavailable
    const val TRAILER_LAUNCH_COOLDOWN_MINUTES = 10L

    const val DEFAULT_MATCH_PCT = 90L
    const val MIN_DISPLAY_MATCH_PCT = 70L
    const val MAX_DISPLAY_MATCH_PCT = 99L
    const val WATCH_AGAIN_MATCH_PCT = 95L
    const val MAX_SEASON_PILLS_DISPLAYED = 20
}

object NetworkConfig {
    const val PHONE_SETUP_SERVER_PORT = 8765
    const val LOOPBACK_IPV4 = "127.0.0.1"

    const val DEFAULT_CONNECT_TIMEOUT_SECONDS = 10L
    const val DEFAULT_READ_TIMEOUT_SECONDS = 15L
    const val PHONE_SERVER_READ_TIMEOUT_SECONDS = 12L
    const val GEMINI_CONNECT_TIMEOUT_SECONDS = 15L
    const val GEMINI_READ_TIMEOUT_SECONDS = 90L
    const val GEMINI_CALL_TIMEOUT_SECONDS = 100L

    const val GOOGLE_ACCOUNT_TYPE = "com.google"
    const val GOOGLE_USERINFO_URL = "https://www.googleapis.com/oauth2/v3/userinfo"
    const val GOOGLE_SCOPE_PROFILE = "oauth2:https://www.googleapis.com/auth/userinfo.profile"
    const val GOOGLE_SCOPE_YOUTUBE_READONLY = "oauth2:https://www.googleapis.com/auth/youtube.readonly"

    const val GEMINI_API_BASE_URL = "https://generativelanguage.googleapis.com"
    const val TRAKT_API_BASE_URL = "https://api.trakt.tv"
    const val TMDB_API_BASE_URL = "https://api.themoviedb.org/3"
    const val TMDB_IMAGE_BASE_URL = "https://image.tmdb.org/t/p"
    const val TMDB_AUTH_BASE_URL = "https://www.themoviedb.org/authenticate"
    const val PLAY_STORE_MARKET_URI_PREFIX = "market://details?id="
    const val YOUTUBE_TRAILER_SEARCH_BASE_URL = "https://www.youtube.com/results?search_query="
    const val ESPN_SCOREBOARD_BASE_URL = "https://site.api.espn.com/apis/site/v2/sports"
    const val IPTV_DEFAULT_SPORTS_M3U_URL = "https://iptv-org.github.io/iptv/categories/sports.m3u"
    const val IPTV_DEFAULT_NEWS_M3U_URL = "https://iptv-org.github.io/iptv/categories/news.m3u"
    const val IPTV_DEFAULT_MOVIES_M3U_URL = "https://iptv-org.github.io/iptv/categories/movies.m3u"
    const val IPTV_DEFAULT_US_M3U_URL = "https://iptv-org.github.io/iptv/countries/us.m3u"
    const val IPTV_DEFAULT_MX_M3U_URL = "https://iptv-org.github.io/iptv/countries/mx.m3u"
    const val IPTV_DEFAULT_ES_M3U_URL = "https://iptv-org.github.io/iptv/countries/es.m3u"
    const val IPTV_DEFAULT_UK_M3U_URL = "https://iptv-org.github.io/iptv/countries/uk.m3u"
    const val IPTV_DEFAULT_CA_M3U_URL = "https://iptv-org.github.io/iptv/countries/ca.m3u"
}

object EngineConfig {
    const val WASM_ASSET_FILENAME = "launcher_engine.wasm"
    const val PROMPTS_ASSET_PATH = "prompts/gemini_system_prompts.md"
    const val ENGINE_BADGE_VERSION = "Blood 0.0.26 (wasm32)"
    const val ENGINE_BADGE_FALLBACK = "Fallback (WASM unavailable)"
    const val FALLBACK_PINNED_APPS_LIMIT = 6
    const val WASM_SUCCESS_EXIT_CODE = 0

    const val LATE_NIGHT_END_HOUR = 5
    const val MORNING_END_HOUR = 12
    const val AFTERNOON_END_HOUR = 18
}

object UiConstants {
    const val CLOCK_REFRESH_INTERVAL_MS = 30_000L
    const val DOUBLE_BACK_SCROLL_TOP_WINDOW_MS = 1_800L
    const val MODAL_INITIAL_FOCUS_DELAY_MS = 60L
    const val MODAL_ACTION_RELEASE_GUARD_MS = 550L
    const val LONG_PRESS_CLICK_COOLDOWN_MS = 650L

    const val APPS_GRID_COLUMNS = 5
    const val MODAL_WIDTH_DP = 856
    const val MODAL_HEIGHT_DP = 540
    const val MODAL_SCROLL_STEP_PX = 120
    const val LONG_DESCRIPTION_CHAR_THRESHOLD = 160
    const val DUPLICATE_OVERVIEW_PREFIX_LEN = 36
    const val TITLE_MATCH_OVERVIEW_MAX_CHARS = 220

    const val AI_REASON_BADGE_PREFIX = "✦ AI"
    const val SAVED_WATCH_NEXT_ID_PREFIX = "saved_"
    const val DISCOVER_ALL_FILTER = "All"
    const val DISCOVER_MAX_PERSONAL_MOODS = 5
    const val WATCH_AGAIN_LOCAL_SEED_LIMIT = 16
    const val WATCH_AGAIN_MAX_DISPLAY_ITEMS = 24
    const val SUBTITLE_CHANNEL_MAX_CHARS = 28
    const val MORE_LIKE_THIS_LIMIT = 10
    const val MORE_LIKE_THIS_MIN_TMDB_RESULTS = 6
    const val MORE_LIKE_THIS_CARD_WIDTH_DP = 152
    const val MORE_LIKE_THIS_CARD_HEIGHT_DP = 88
    const val MODAL_STACK_MAX_DEPTH = 20

    const val TIME_FORMAT_CLOCK = "h:mm a"
    const val TIME_FORMAT_DATE = "EEE, MMM d"
}
