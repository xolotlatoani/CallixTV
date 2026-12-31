package com.blood.tvlauncher

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit

enum class SportCategory(val displayName: String, val icon: String) {
    ALL("All Sports", "🏆"),
    FOOTBALL("Football", "🏈"),
    BASKETBALL("Basketball", "🏀"),
    SOCCER("Soccer", "⚽"),
    BASEBALL("Baseball", "⚾"),
    HOCKEY("Hockey", "🏒"),
    COMBAT("UFC / Combat", "🥊"),
    RACING("F1 Racing", "🏎️"),
    TENNIS("Tennis", "🎾")
}

enum class SportsLeague(
    val sportPath: String,
    val leagueSlug: String,
    val shortLabel: String,
    val category: SportCategory
) {
    NFL("football", "nfl", "NFL", SportCategory.FOOTBALL),
    NCAAF("football", "college-football", "NCAAF", SportCategory.FOOTBALL),
    NBA("basketball", "nba", "NBA", SportCategory.BASKETBALL),
    EPL("soccer", "eng.1", "Premier League", SportCategory.SOCCER),
    UCL("soccer", "uefa.champions", "Champions League", SportCategory.SOCCER),
    MLS("soccer", "usa.1", "MLS", SportCategory.SOCCER),
    LA_LIGA("soccer", "esp.1", "La Liga", SportCategory.SOCCER),
    LIGA_MX("soccer", "mex.1", "Liga MX", SportCategory.SOCCER),
    MLB("baseball", "mlb", "MLB", SportCategory.BASEBALL),
    NHL("hockey", "nhl", "NHL", SportCategory.HOCKEY),
    UFC("mma", "ufc", "UFC", SportCategory.COMBAT),
    F1("racing", "f1", "Formula 1", SportCategory.RACING),
    ATP("tennis", "atp", "ATP Tennis", SportCategory.TENNIS)
}

enum class SportsEventStatus(val apiState: String, val badgeLabel: String) {
    LIVE("in", "LIVE"),
    UPCOMING("pre", "UPCOMING"),
    FINAL("post", "FINAL");

    companion object {
        fun fromApiState(state: String): SportsEventStatus = when (state.trim().lowercase(Locale.US)) {
            LIVE.apiState -> LIVE
            FINAL.apiState -> FINAL
            else -> UPCOMING
        }
    }
}

enum class SportsTimeFilter(val displayName: String) {
    ALL("All Matches"),
    LIVE_ONLY("Live Now"),
    UPCOMING("Upcoming")
}

data class SportsBroadcastMatch(
    val appPackage: String,
    val appLabel: String,
    val subscriptionNote: String,
    val requiresAddOn: Boolean = false
)

data class SportsEvent(
    val id: String,
    val title: String,
    val shortName: String,
    val league: SportsLeague,
    val category: SportCategory,
    val status: SportsEventStatus,
    val statusDetail: String,
    val homeTeam: String,
    val homeAbbr: String,
    val homeScore: String,
    val homeLogoUrl: String,
    val awayTeam: String,
    val awayAbbr: String,
    val awayScore: String,
    val awayLogoUrl: String,
    val broadcastNetworks: List<String>,
    val matchedAppPackage: String,
    val matchedAppLabel: String,
    val subscriptionNote: String,
    val requiresAddOn: Boolean
)

/**
 * Fetches live & upcoming sports scoreboards from ESPN's free public JSON endpoints
 * (zero API key required) and strictly filters results to matches available on apps
 * installed on the user's Android TV, annotating each match with its subscription requirement.
 */
object SportsDataProvider {
    private const val MAX_EVENTS_PER_LEAGUE = 14

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(NetworkConfig.DEFAULT_CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(NetworkConfig.DEFAULT_READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    private val LINEAR_TV_NETWORKS = setOf(
        "espn", "espn2", "espnu", "espnews", "espn deportes",
        "abc", "cbs", "nbc", "fox", "fs1", "fs2", "fox deportes",
        "tnt", "tbs", "trutv", "usa", "usa net", "usa network",
        "nfl network", "nfl net", "nba tv", "mlb network", "nhl network",
        "cbs sports", "cbssn", "sec network", "acc network", "big ten", "btn",
        "telemundo", "universo", "univision", "tudn", "unimas", "golf", "tennis channel"
    )

    suspend fun fetchInstalledAppSports(
        installedApps: List<InstalledApp>,
        selectedCategory: SportCategory = SportCategory.ALL
    ): List<SportsEvent> = withContext(Dispatchers.IO) {
        if (installedApps.isEmpty()) return@withContext emptyList()
        val leaguesToQuery = if (selectedCategory == SportCategory.ALL) {
            SportsLeague.entries
        } else {
            SportsLeague.entries.filter { it.category == selectedCategory }
        }

        val allEvents = coroutineScope {
            leaguesToQuery.map { league ->
                async { fetchLeagueScoreboard(league, installedApps) }
            }.awaitAll().flatten()
        }

        allEvents
            .distinctBy { "${it.league.name}:${it.id}" }
            .sortedWith(
                compareBy<SportsEvent>(
                    {
                        when (it.status) {
                            SportsEventStatus.LIVE -> 0
                            SportsEventStatus.UPCOMING -> 1
                            SportsEventStatus.FINAL -> 2
                        }
                    },
                    { if (it.requiresAddOn) 1 else 0 },
                    { it.league.ordinal }
                )
            )
    }

    private fun fetchLeagueScoreboard(
        league: SportsLeague,
        installedApps: List<InstalledApp>
    ): List<SportsEvent> {
        val url = "${NetworkConfig.ESPN_SCOREBOARD_BASE_URL}/${league.sportPath}/${league.leagueSlug}/scoreboard"
        val req = Request.Builder().url(url).build()
        return runCatching {
            httpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use emptyList()
                val root = JSONObject(res.body?.string().orEmpty())
                val eventsArr = root.optJSONArray("events") ?: return@use emptyList()
                buildList {
                    val limit = minOf(eventsArr.length(), MAX_EVENTS_PER_LEAGUE)
                    for (i in 0 until limit) {
                        val ev = eventsArr.optJSONObject(i) ?: continue
                        val parsed = parseEvent(ev, league, installedApps) ?: continue
                        add(parsed)
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun parseEvent(
        ev: JSONObject,
        league: SportsLeague,
        installedApps: List<InstalledApp>
    ): SportsEvent? {
        val id = ev.optString("id", "").trim()
        val title = ev.optString("name", "").trim()
        val shortName = ev.optString("shortName", title).trim()
        if (title.isBlank()) return null

        val statusObj = ev.optJSONObject("status")
        val statusType = statusObj?.optJSONObject("type")
        val stateRaw = statusType?.optString("state", SportsEventStatus.UPCOMING.apiState).orEmpty()
        val status = SportsEventStatus.fromApiState(stateRaw)
        val statusDetail = statusType?.optString("shortDetail", "").orEmpty()
            .ifBlank { statusType?.optString("detail", "").orEmpty() }
            .ifBlank { status.badgeLabel }

        val comp = ev.optJSONArray("competitions")?.optJSONObject(0) ?: return null

        // Extract all broadcast network names from geoBroadcasts and broadcasts
        val networks = linkedSetOf<String>()
        val geoArr = comp.optJSONArray("geoBroadcasts")
        if (geoArr != null) {
            for (g in 0 until geoArr.length()) {
                val media = geoArr.optJSONObject(g)?.optJSONObject("media")
                val name = media?.optString("shortName", "").orEmpty().trim()
                if (name.isNotBlank()) networks.add(name)
            }
        }
        val bcastArr = comp.optJSONArray("broadcasts")
        if (bcastArr != null) {
            for (b in 0 until bcastArr.length()) {
                val namesArr = bcastArr.optJSONObject(b)?.optJSONArray("names") ?: continue
                for (n in 0 until namesArr.length()) {
                    val name = namesArr.optString(n, "").trim()
                    if (name.isNotBlank()) networks.add(name)
                }
            }
        }

        // Strict installed-app filter: only show matches watchable on an installed TV app!
        val matched = resolveBroadcastToInstalledApp(networks.toList(), league, installedApps)
            ?: return null

        var homeTeam = ""
        var homeAbbr = ""
        var homeScore = ""
        var homeLogo = ""
        var awayTeam = ""
        var awayAbbr = ""
        var awayScore = ""
        var awayLogo = ""

        val competitors = comp.optJSONArray("competitors")
        if (competitors != null) {
            for (c in 0 until competitors.length()) {
                val cObj = competitors.optJSONObject(c) ?: continue
                val homeAway = cObj.optString("homeAway", "")
                val teamObj = cObj.optJSONObject("team")
                val athleteObj = cObj.optJSONObject("athlete")
                val name = teamObj?.optString("shortDisplayName", "").orEmpty()
                    .ifBlank { teamObj?.optString("displayName", "").orEmpty() }
                    .ifBlank { athleteObj?.optString("shortName", "").orEmpty() }
                    .ifBlank { athleteObj?.optString("displayName", "").orEmpty() }
                val abbr = teamObj?.optString("abbreviation", "").orEmpty()
                    .ifBlank { name.take(3).uppercase(Locale.US) }
                val score = cObj.optString("score", "").trim()
                val logo = teamObj?.optString("logo", "").orEmpty().trim()
                if (homeAway.equals("home", ignoreCase = true) || (homeTeam.isBlank() && c == 0)) {
                    homeTeam = name
                    homeAbbr = abbr
                    homeScore = score
                    homeLogo = logo
                } else {
                    awayTeam = name
                    awayAbbr = abbr
                    awayScore = score
                    awayLogo = logo
                }
            }
        }

        return SportsEvent(
            id = id.ifBlank { shortName },
            title = title,
            shortName = shortName,
            league = league,
            category = league.category,
            status = status,
            statusDetail = statusDetail,
            homeTeam = homeTeam,
            homeAbbr = homeAbbr,
            homeScore = homeScore,
            homeLogoUrl = homeLogo,
            awayTeam = awayTeam,
            awayAbbr = awayAbbr,
            awayScore = awayScore,
            awayLogoUrl = awayLogo,
            broadcastNetworks = networks.toList(),
            matchedAppPackage = matched.appPackage,
            matchedAppLabel = matched.appLabel,
            subscriptionNote = matched.subscriptionNote,
            requiresAddOn = matched.requiresAddOn
        )
    }

    private fun findInstalledApp(installedApps: List<InstalledApp>, vararg packageHints: String): InstalledApp? {
        for (hint in packageHints) {
            val h = hint.lowercase(Locale.US)
            installedApps.firstOrNull { app ->
                app.packageName.lowercase(Locale.US).contains(h) ||
                    app.label.lowercase(Locale.US).contains(h)
            }?.let { return it }
        }
        return null
    }

    /**
     * Maps ESPN broadcast network names to an installed app on the user's TV and returns
     * a clear subscription/tier note, or `null` if no installed app carries the broadcast.
     */
    private fun resolveBroadcastToInstalledApp(
        networks: List<String>,
        league: SportsLeague,
        installedApps: List<InstalledApp>
    ): SportsBroadcastMatch? {
        val normalizedList = networks.map { it.trim() }.filter { it.isNotBlank() }

        // Pass 1: Direct streaming-app matches (most accurate & lowest friction)
        for (rawNet in normalizedList) {
            val net = rawNet.lowercase(Locale.US)
            when {
                net.contains("prime video") || net.contains("amazon") -> {
                    findInstalledApp(installedApps, StreamingPackage.PRIME_VIDEO.packageName, "prime video")?.let {
                        return SportsBroadcastMatch(it.packageName, it.label, "Included with Prime Video")
                    }
                }
                net.contains("peacock") -> {
                    findInstalledApp(installedApps, StreamingPackage.PEACOCK.packageName, "peacock")?.let {
                        return SportsBroadcastMatch(it.packageName, it.label, "Peacock Premium")
                    }
                }
                net.contains("paramount") -> {
                    findInstalledApp(installedApps, StreamingPackage.PARAMOUNT_PLUS.packageName, "paramount")?.let {
                        return SportsBroadcastMatch(it.packageName, it.label, "Paramount+ subscription")
                    }
                }
                net.contains("apple tv") || net.contains("mls season pass") -> {
                    findInstalledApp(installedApps, StreamingPackage.APPLE_TV.packageName, "apple tv")?.let {
                        val isMlsPass = net.contains("mls") || league == SportsLeague.MLS
                        return SportsBroadcastMatch(
                            it.packageName,
                            it.label,
                            if (isMlsPass) "Apple TV+ • MLS Season Pass" else "Apple TV+ subscription",
                            requiresAddOn = isMlsPass
                        )
                    }
                }
                net.contains("netflix") -> {
                    findInstalledApp(installedApps, StreamingPackage.NETFLIX.packageName, "netflix")?.let {
                        return SportsBroadcastMatch(it.packageName, it.label, "Included with Netflix")
                    }
                }
                net.contains("espn+") -> {
                    findInstalledApp(installedApps, "espn", StreamingPackage.HULU.packageName, StreamingPackage.DISNEY_PLUS.packageName)?.let {
                        return SportsBroadcastMatch(
                            it.packageName,
                            it.label,
                            "ESPN+ / Disney Bundle",
                            requiresAddOn = true
                        )
                    }
                }
                net == "max" || net.contains("hbo max") || net.contains("tru") || net == "tnt" || net == "tbs" -> {
                    findInstalledApp(installedApps, StreamingPackage.HBO_MAX.packageName, "hbo max", "max")?.let {
                        return SportsBroadcastMatch(
                            it.packageName,
                            it.label,
                            "Max • B/R Sports ($rawNet)",
                            requiresAddOn = false
                        )
                    }
                }
                net.contains("dazn") -> {
                    findInstalledApp(installedApps, "dazn")?.let {
                        return SportsBroadcastMatch(it.packageName, it.label, "DAZN subscription")
                    }
                }
                net.contains("vix") -> {
                    findInstalledApp(installedApps, "vix")?.let {
                        return SportsBroadcastMatch(it.packageName, it.label, "ViX subscription")
                    }
                }
                net.contains("youtube") && !net.contains("youtube tv") -> {
                    findInstalledApp(installedApps, StreamingPackage.YOUTUBE.packageName, "youtube")?.let {
                        return SportsBroadcastMatch(it.packageName, it.label, "YouTube ($rawNet)")
                    }
                }
            }
        }

        // Pass 2: Linear TV / Broadcast networks (NBC, CBS, FOX, ABC, ESPN, USA, TNT, FS1, NBA TV, etc.)
        // Check live-TV apps installed on the device (YouTube TV, Hulu + Live TV, Sling, Fubo) and direct network streamers
        val linearMatch = normalizedList.firstOrNull { raw ->
            val lower = raw.lowercase(Locale.US)
            LINEAR_TV_NETWORKS.any { token -> lower == token || lower.contains(token) }
        }
        if (linearMatch != null) {
            val lower = linearMatch.lowercase(Locale.US)
            // Direct network streaming apps first when applicable
            if (lower.contains("nbc") || lower.contains("telemundo") || lower.contains("universo")) {
                findInstalledApp(installedApps, StreamingPackage.PEACOCK.packageName, "peacock")?.let {
                    return SportsBroadcastMatch(it.packageName, it.label, "Peacock ($linearMatch)")
                }
            }
            if (lower == "cbs" || lower.contains("cbs sports")) {
                findInstalledApp(installedApps, StreamingPackage.PARAMOUNT_PLUS.packageName, "paramount")?.let {
                    return SportsBroadcastMatch(it.packageName, it.label, "Paramount+ ($linearMatch)")
                }
            }
            // Live TV bundles (YouTube TV is installed on many Android TVs!)
            findInstalledApp(installedApps, StreamingPackage.YOUTUBE_TV.packageName, "youtube tv")?.let {
                return SportsBroadcastMatch(it.packageName, it.label, "YouTube TV • $linearMatch")
            }
            findInstalledApp(installedApps, StreamingPackage.SLING.packageName, "sling")?.let {
                return SportsBroadcastMatch(it.packageName, it.label, "Sling TV • $linearMatch")
            }
            findInstalledApp(installedApps, "fubo")?.let {
                return SportsBroadcastMatch(it.packageName, it.label, "FuboTV • $linearMatch")
            }
            findInstalledApp(installedApps, StreamingPackage.HULU.packageName, "hulu")?.let {
                return SportsBroadcastMatch(
                    it.packageName,
                    it.label,
                    "Hulu + Live TV ($linearMatch)",
                    requiresAddOn = true
                )
            }
        }

        // No installed app carries this broadcast
        return null
    }
}
