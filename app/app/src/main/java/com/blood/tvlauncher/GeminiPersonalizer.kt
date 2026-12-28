package com.blood.tvlauncher

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Optional background AI personalization client backed by the Google Gemini Interactions API
 * (`v1/interactions`, `gemini-3.5-flash-lite`) with strict JSON schema output.
 *
 * Automatically layers AI-curated Play Next recommendations, Discover mood picks, and
 * Personal Brief insights on top of local TV signals whenever an API key is configured.
 */
data class GeminiViewerPersona(
    val archetype: String = "",
    val summary: String = "",
    val tonightPlan: String = "",
    val heroTitle: String = "",
    val heroSubtitle: String = ""
)

data class GeminiHomeBundle(
    val insights: List<InsightCard>,
    val moviePicks: List<MoviePick>,
    val persona: GeminiViewerPersona = GeminiViewerPersona()
)

class GeminiPersonalizer {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(28, TimeUnit.SECONDS)
        .build()

    /**
     * Dynamically fetches the latest text-generation Gemini / Gemma models available to the
     * user's API key via `GET v1beta/models`, filtering out legacy/non-text/duplicate snapshots
     * so CallixTV never hardcodes stale models.
     */
    suspend fun fetchAvailableModels(
        apiKey: String,
        oauthBearerToken: String? = null
    ): Result<List<GeminiModelOption>> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank() && oauthBearerToken.isNullOrBlank()) {
            return@withContext Result.success(listOf(GeminiModelOption.DEFAULT))
        }
        runCatching {
            val reqBuilder = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/models?pageSize=200")
                .get()
            if (apiKey.isNotBlank()) {
                reqBuilder.addHeader("x-goog-api-key", apiKey.trim())
            } else if (!oauthBearerToken.isNullOrBlank()) {
                reqBuilder.addHeader("Authorization", "Bearer $oauthBearerToken")
            }

            client.newCall(reqBuilder.build()).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IllegalStateException("ListModels ${response.code}: ${bodyStr.take(120)}")
                }
                val arr = JSONObject(bodyStr).optJSONArray("models") ?: JSONArray()
                val excludedTokens = listOf(
                    "embedding", "aqa", "imagen", "veo", "lyria", "tts", "audio",
                    "live", "transcribe", "robotics", "computer-use", "image",
                    "omni", "decision", "genie", "nano-banana", "customtools",
                    "tuning", "1.0", "1.5", "2.0", "-exp", "-latest"
                )
                val datedSnapshotRegex = Regex(".*-(00\\d|\\d{2}-\\d{2}|\\d{4})$")
                val rawModels = mutableListOf<GeminiModelOption>()

                for (i in 0 until arr.length()) {
                    val m = arr.getJSONObject(i)
                    val id = m.optString("name", "").removePrefix("models/").trim()
                    if (id.isBlank()) continue
                    val lower = id.lowercase()
                    if (!lower.startsWith("gemini-") && !lower.startsWith("gemma-")) continue
                    if (excludedTokens.any { lower.contains(it) }) continue
                    if (datedSnapshotRegex.matches(lower)) continue

                    val methods = m.optJSONArray("supportedGenerationMethods")
                    var supportsGen = false
                    if (methods != null) {
                        for (j in 0 until methods.length()) {
                            val method = methods.optString(j, "")
                            if (method.equals("generateContent", ignoreCase = true) ||
                                method.equals("createInteraction", ignoreCase = true)
                            ) {
                                supportsGen = true
                                break
                            }
                        }
                    }
                    if (!supportsGen) continue

                    val display = m.optString("displayName", id)
                        .removePrefix("Gemini ")
                        .trim()
                        .ifBlank { id }
                    val desc = m.optString("description", "")
                        .substringBefore(". ")
                        .trim()
                        .take(56)
                    rawModels.add(
                        GeminiModelOption(
                            modelId = id,
                            displayName = if (lower.startsWith("gemma-")) m.optString("displayName", id).trim() else display,
                            subtitle = desc.ifBlank { "Live Gemini API model" }
                        )
                    )
                }

                // Sort newest major.minor version first, with Gemini ahead of Gemma, and keep top 8 latest
                val versionRegex = Regex("(?:gemini|gemma)-(\\d+)(?:\\.(\\d+))?")
                val sorted = rawModels
                    .distinctBy { it.modelId.lowercase() }
                    .sortedWith(
                        compareByDescending<GeminiModelOption> { it.modelId.startsWith("gemini-", ignoreCase = true) }
                            .thenByDescending { opt ->
                                val match = versionRegex.find(opt.modelId.lowercase())
                                val major = match?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
                                val minor = match?.groupValues?.getOrNull(2)?.toIntOrNull() ?: 0
                                major * 100 + minor
                            }
                            .thenBy { opt ->
                                when {
                                    opt.modelId.contains("flash-lite", true) -> 0
                                    opt.modelId.contains("flash", true) -> 1
                                    opt.modelId.contains("pro", true) -> 2
                                    else -> 3
                                }
                            }
                            .thenBy { it.modelId }
                    )
                    .take(8)

                if (sorted.isEmpty()) listOf(GeminiModelOption.DEFAULT) else sorted
            }
        }
    }

    suspend fun generatePersonalizedFeed(
        apiKey: String,
        oauthBearerToken: String?,
        profile: ProfileInfo,
        hour: Int,
        weather: WeatherInfo,
        calendar: List<CalendarEvent>,
        usageHistory: List<String>,
        apps: List<InstalledApp>,
        watchNext: List<WatchNextItem>,
        youtubeLiked: List<YouTubeVideoItem> = emptyList(),
        youtubeChannels: List<String> = emptyList(),
        extraHistory: List<String> = emptyList(),
        alreadyWatched: List<String> = emptyList(),
        customPrompt: String? = null,
        modelId: String = "gemini-3.5-flash-lite"
    ): Result<GeminiHomeBundle> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank() && oauthBearerToken.isNullOrBlank()) {
            return@withContext Result.failure(
                IllegalStateException("Sign in with Google Account OAuth or add a Gemini API key in Settings")
            )
        }

        runCatching {
            val subAppsOnly = apps.filter { it.isMedia && !it.packageName.contains("youtube", true) }
            val mediaApps = (if (subAppsOnly.isNotEmpty()) subAppsOnly else apps.filter { it.isMedia }).take(12)
                .joinToString(", ") { "${it.label} [${it.packageName}]" }
            val nonYtWatchNext = watchNext.filterNot { it.appPackage.contains("youtube", true) }
            val pending = if (nonYtWatchNext.isEmpty()) "None" else {
                nonYtWatchNext.take(6).joinToString("; ") { "${it.title} (${it.progressPct}% on ${it.appPackage})" }
            }
            val calText = if (calendar.isEmpty()) "No upcoming synced events" else {
                calendar.take(4).joinToString("; ") { "${it.title} at ${it.timeLabel}" }
            }
            val usageText = if (usageHistory.isEmpty()) "No weekly stats yet" else usageHistory.joinToString(", ")
            val weatherText = if (weather.condition.isBlank()) "Unknown" else {
                "${weather.city}: ${weather.tempF}F ${weather.condition} (High ${weather.highF}F / Low ${weather.lowF}F)"
            }

            val userQuestion = if (!customPrompt.isNullOrBlank()) {
                "\nUSER REQUEST: $customPrompt\nTailor ALL movie_picks directly to this user request across their installed platforms!"
            } else {
                ""
            }

            val ytSubsText = if (youtubeChannels.isEmpty()) "None" else youtubeChannels.take(8).joinToString(", ")
            val extraText = if (extraHistory.isEmpty()) "None" else extraHistory.take(150).joinToString("\n")
            val watchedText = if (alreadyWatched.isEmpty()) "None" else alreadyWatched.take(500).joinToString(", ")
            val (watchModeName, watchModeGuide) = TvDataProviders.resolveAutoWatchMode()
            val varietySeed = (System.currentTimeMillis() / 1000L) % 9973L
            val prompt = """
                Logged-in Account: ${profile.name} (${profile.email})
                Local Hour (24h): $hour | Auto Watch Mode: $watchModeName ($watchModeGuide)
                Local Weather: $weatherText
                Upcoming Synced Calendar Events: $calText
                Recent 7-Day Platform Watch History: $usageText
                Pending Movie/TV Continue Watching: $pending
                Complete Already Watched Titles List (DO NOT recommend ANY of these again!): $watchedText
                Detailed Trakt / Reelgood / TMDB Taste Library (Titles, Genres, Personal Ratings & Descriptions — PRIMARY taste signal!):
                $extraText
                YouTube Subscribed Channels (LIGHT background context ONLY — only treat actual Movies or TV Shows watched on YouTube with full weight, not regular YouTube videos!): $ytSubsText
                Installed Subscription Streaming Platforms (PRIORITIZE these, NEVER pick YouTube Rent/Buy!): $mediaApps
                Freshness Seed: #$varietySeed
                $userQuestion

                Generate:
                1. `viewer_persona`: An object with `archetype` (a cool 3-5 word viewer persona like "Late-Night Sci-Fi Explorer"), `summary` (2 concise sentences summarizing ${profile.name}'s movie & TV taste across their streaming apps & Trakt/TMDB history), `tonight_plan` (1 crisp sentence recommending tonight's watch vibe based on weather & schedule), `hero_title` (punchy <= 30 char futuristic home headline for ${profile.name}), and `hero_subtitle` (<= 85 char personalized subheadline referencing their weather or top streaming app).
                2. `cards` (4 concise, futuristic TV home brief cards tailored to the user's Google account, weather, schedule, and watch habits; titles <= 34 chars, bodies <= 92 chars).
                3. `movie_picks` (12 diverse, fresh cross-platform movie and TV show recommendations specifically INCLUDED on the user's INSTALLED subscription streaming platforms above — NEVER recommend YouTube Rent/Buy movies. Base recommendations primarily on their Trakt/TMDB movie & TV watch history, Continue Watching shows/movies, time of day, and weather — do NOT heavily base movie/TV picks on short-form YouTube videos). Use Freshness Seed #$varietySeed to pick a DIFFERENT, varied mix every run — blend acclaimed hidden gems, cult favorites, and recent releases instead of repeating the same obvious top 5 titles. Spread recommendations across multiple installed platforms. For each pick, set `action_package` to the EXACT package name from Installed Subscription Streaming Platforms above, `media_type` to "MOVIE" or "SERIES", and `match_pct` between 85 and 99.
            """.trimIndent()

            val schema = JSONObject()
                .put("type", "object")
                .put(
                    "properties",
                    JSONObject()
                        .put(
                            "viewer_persona",
                            JSONObject()
                                .put("type", "object")
                                .put(
                                    "properties",
                                    JSONObject()
                                        .put("archetype", JSONObject().put("type", "string"))
                                        .put("summary", JSONObject().put("type", "string"))
                                        .put("tonight_plan", JSONObject().put("type", "string"))
                                        .put("hero_title", JSONObject().put("type", "string"))
                                        .put("hero_subtitle", JSONObject().put("type", "string"))
                                )
                                .put("required", JSONArray().put("archetype").put("summary").put("tonight_plan").put("hero_title").put("hero_subtitle"))
                        )
                        .put(
                            "cards",
                            JSONObject()
                                .put("type", "array")
                                .put("minItems", 1)
                                .put("maxItems", 4)
                                .put(
                                    "items",
                                    JSONObject()
                                        .put("type", "object")
                                        .put(
                                            "properties",
                                            JSONObject()
                                                .put("tag", JSONObject().put("type", "string"))
                                                .put("title", JSONObject().put("type", "string"))
                                                .put("body", JSONObject().put("type", "string"))
                                                .put("action_package", JSONObject().put("type", "string"))
                                        )
                                        .put(
                                            "required",
                                            JSONArray().put("tag").put("title").put("body").put("action_package")
                                        )
                                )
                        )
                        .put(
                            "movie_picks",
                            JSONObject()
                                .put("type", "array")
                                .put("minItems", 8)
                                .put("maxItems", 14)
                                .put(
                                    "items",
                                    JSONObject()
                                        .put("type", "object")
                                        .put(
                                            "properties",
                                            JSONObject()
                                                .put("title", JSONObject().put("type", "string"))
                                                .put("year", JSONObject().put("type", "string"))
                                                .put("genre", JSONObject().put("type", "string"))
                                                .put("media_type", JSONObject().put("type", "string"))
                                                .put("platform", JSONObject().put("type", "string"))
                                                .put("match_pct", JSONObject().put("type", "integer"))
                                                .put("reason", JSONObject().put("type", "string"))
                                                .put("action_package", JSONObject().put("type", "string"))
                                        )
                                        .put(
                                            "required",
                                            JSONArray()
                                                .put("title").put("year").put("genre").put("media_type")
                                                .put("platform").put("match_pct").put("reason").put("action_package")
                                        )
                                )
                        )
                )
                .put("required", JSONArray().put("viewer_persona").put("cards").put("movie_picks"))

            val payload = JSONObject()
                .put("model", modelId)
                .put(
                    "system_instruction",
                    "You are a futuristic AI Android TV concierge. Return strictly valid JSON matching the schema."
                )
                .put("input", prompt)
                .put("store", false)
                .put(
                    "response_format",
                    JSONObject()
                        .put("type", "text")
                        .put("mime_type", "application/json")
                        .put("schema", schema)
                )

            val reqBuilder = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1/interactions")
                .addHeader("Content-Type", "application/json")
                .post(payload.toString().toRequestBody("application/json".toMediaType()))

            if (apiKey.isNotBlank()) {
                reqBuilder.addHeader("x-goog-api-key", apiKey.trim())
            } else if (!oauthBearerToken.isNullOrBlank()) {
                reqBuilder.addHeader("Authorization", "Bearer $oauthBearerToken")
            }

            client.newCall(reqBuilder.build()).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IllegalStateException("Gemini API ${response.code}: ${bodyStr.take(160)}")
                }
                val root = JSONObject(bodyStr)
                val outputText = extractOutputText(root)
                val parsed = JSONObject(outputText)

                val cardsArr = parsed.optJSONArray("cards") ?: JSONArray()
                val cards = buildList {
                    for (i in 0 until cardsArr.length()) {
                        val c = cardsArr.getJSONObject(i)
                        add(
                            InsightCard(
                                tag = c.optString("tag", "GEMINI").uppercase(),
                                title = c.optString("title", ""),
                                body = c.optString("body", ""),
                                actionPackage = c.optString("action_package", "")
                            )
                        )
                    }
                }

                val picksArr = parsed.optJSONArray("movie_picks") ?: JSONArray()
                val picks = buildList {
                    for (i in 0 until picksArr.length()) {
                        val p = picksArr.getJSONObject(i)
                        val mt = p.optString("media_type", "MOVIE").uppercase()
                        add(
                            MoviePick(
                                title = p.optString("title", ""),
                                year = p.optString("year", ""),
                                genre = p.optString("genre", ""),
                                mediaType = if (mt.contains("SERIES") || mt.contains("TV") || mt.contains("SHOW") || mt.contains("ANIME")) "SERIES" else "MOVIE",
                                platform = p.optString("platform", ""),
                                matchPct = p.optLong("match_pct", 94L).coerceIn(70L, 99L),
                                reason = "✦ AI • " + p.optString("reason", ""),
                                actionPackage = p.optString("action_package", "")
                            )
                        )
                    }
                }
                val personaObj = parsed.optJSONObject("viewer_persona")
                val persona = if (personaObj != null) {
                    GeminiViewerPersona(
                        archetype = personaObj.optString("archetype", ""),
                        summary = personaObj.optString("summary", ""),
                        tonightPlan = personaObj.optString("tonight_plan", ""),
                        heroTitle = personaObj.optString("hero_title", ""),
                        heroSubtitle = personaObj.optString("hero_subtitle", "")
                    )
                } else GeminiViewerPersona()

                GeminiHomeBundle(insights = cards, moviePicks = picks, persona = persona)
            }
        }
    }

    /**
     * Generates 6 follow-up "Because You Watched <title>" recommendations automatically
     * whenever the user has a recent Continue Watching title and Gemini is linked.
     */
    suspend fun generateBecauseYouWatchedPicks(
        apiKey: String,
        anchorTitle: String,
        anchorSubtitle: String,
        apps: List<InstalledApp>,
        weather: WeatherInfo,
        modelId: String = "gemini-3.5-flash-lite"
    ): Result<List<MoviePick>> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank() || anchorTitle.isBlank()) return@withContext Result.success(emptyList())
        runCatching {
            val mediaApps = apps.filter { it.isMedia }.take(12)
                .joinToString(", ") { "${it.label} [${it.packageName}]" }
            val seed = (System.currentTimeMillis() / 1000L) % 991L
            val prompt = """
                The user just watched: "$anchorTitle" ($anchorSubtitle).
                Current Weather: ${weather.tempF}F ${weather.condition} | Freshness Seed: #$seed
                Installed Streaming Platforms: $mediaApps

                Recommend 6 closely related follow-up movies or TV shows they'll love next because they watched "$anchorTitle".
                Spread across their installed streaming platforms above. Set `media_type` to "MOVIE" or "SERIES", `action_package` to the exact package name, and `reason` to a short 1-line link back to "$anchorTitle" (<= 60 chars).
            """.trimIndent()

            val schema = JSONObject()
                .put("type", "object")
                .put(
                    "properties",
                    JSONObject().put(
                        "movie_picks",
                        JSONObject()
                            .put("type", "array")
                            .put("minItems", 4)
                            .put("maxItems", 8)
                            .put(
                                "items",
                                JSONObject()
                                    .put("type", "object")
                                    .put(
                                        "properties",
                                        JSONObject()
                                            .put("title", JSONObject().put("type", "string"))
                                            .put("year", JSONObject().put("type", "string"))
                                            .put("genre", JSONObject().put("type", "string"))
                                            .put("media_type", JSONObject().put("type", "string"))
                                            .put("platform", JSONObject().put("type", "string"))
                                            .put("match_pct", JSONObject().put("type", "integer"))
                                            .put("reason", JSONObject().put("type", "string"))
                                            .put("action_package", JSONObject().put("type", "string"))
                                    )
                                    .put(
                                        "required",
                                        JSONArray()
                                            .put("title").put("year").put("genre").put("media_type")
                                            .put("platform").put("match_pct").put("reason").put("action_package")
                                    )
                            )
                    )
                )
                .put("required", JSONArray().put("movie_picks"))

            val payload = JSONObject()
                .put("model", modelId)
                .put("system_instruction", "You are an Android TV follow-up recommender. Return strictly valid JSON matching the schema.")
                .put("input", prompt)
                .put("store", false)
                .put(
                    "response_format",
                    JSONObject()
                        .put("type", "text")
                        .put("mime_type", "application/json")
                        .put("schema", schema)
                )

            val req = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1/interactions")
                .addHeader("Content-Type", "application/json")
                .addHeader("x-goog-api-key", apiKey.trim())
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .build()

            client.newCall(req).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                if (!response.isSuccessful) throw IllegalStateException("Gemini ${response.code}")
                val parsed = JSONObject(extractOutputText(JSONObject(bodyStr)))
                val arr = parsed.optJSONArray("movie_picks") ?: JSONArray()
                buildList {
                    for (i in 0 until arr.length()) {
                        val p = arr.getJSONObject(i)
                        val mt = p.optString("media_type", "MOVIE").uppercase()
                        add(
                            MoviePick(
                                title = p.optString("title", ""),
                                year = p.optString("year", ""),
                                genre = p.optString("genre", ""),
                                mediaType = if (mt.contains("SERIES") || mt.contains("TV") || mt.contains("SHOW") || mt.contains("ANIME")) "SERIES" else "MOVIE",
                                platform = p.optString("platform", ""),
                                matchPct = p.optLong("match_pct", 96L).coerceIn(82L, 99L),
                                reason = "✦ AI • " + p.optString("reason", ""),
                                actionPackage = p.optString("action_package", "")
                            )
                        )
                    }
                }
            }
        }
    }

    /**
     * Generates fresh, rotating AI-curated Movies & TV Shows for Discover moods (Thriller, Sci-Fi, Anime, etc.)
     * using the user's installed apps and watch history — automatically, with zero user prompting.
     */
    suspend fun generateDiscoverPicks(
        apiKey: String,
        mood: String,
        pageSeed: Int,
        profile: ProfileInfo,
        weather: WeatherInfo,
        usageHistory: List<String>,
        apps: List<InstalledApp>,
        alreadyWatched: List<String> = emptyList(),
        modelId: String = "gemini-3.5-flash-lite"
    ): Result<List<MoviePick>> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) return@withContext Result.success(emptyList())
        runCatching {
            val subApps = apps.filter { it.isMedia && !it.packageName.contains("youtube", true) }
            val mediaApps = (if (subApps.isNotEmpty()) subApps else apps.filter { it.isMedia }).take(12)
                .joinToString(", ") { "${it.label} [${it.packageName}]" }
            val usageText = if (usageHistory.isEmpty()) "General TV viewer" else usageHistory.joinToString(", ")
            val watchedText = if (alreadyWatched.isEmpty()) "None" else alreadyWatched.take(500).joinToString(", ")
            val varietySeed = pageSeed * 31 + ((System.currentTimeMillis() / 1000L) % 997).toInt()
            val prompt = """
                User: ${profile.name} | Top 7-Day Apps: $usageText | Weather: ${weather.tempF}F ${weather.condition}
                Installed Subscription Streaming Platforms (NEVER pick YouTube Rent/Buy!): $mediaApps
                Already Watched Titles (DO NOT recommend ANY of these again!): $watchedText
                Discover Mood: $mood | Freshness Seed: #$varietySeed

                Recommend 10 distinct, real, well-known titles (5 MOVIE and 5 SERIES) that fit the "$mood" mood, are INCLUDED on the user's installed subscription streaming platforms above, and are NOT in Already Watched Titles.
                IMPORTANT: Always produce a fresh, different mix for Freshness Seed #$varietySeed — mix acclaimed hidden gems, international hits, cult classics, and recent releases so the user never sees the same static list twice.
                For each item set `media_type` to exactly "MOVIE" or "SERIES", `action_package` to the exact package name from Installed Subscription Streaming Platforms, and `reason` to a short 1-line personalized pitch (<= 65 chars).
            """.trimIndent()

            val schema = JSONObject()
                .put("type", "object")
                .put(
                    "properties",
                    JSONObject().put(
                        "movie_picks",
                        JSONObject()
                            .put("type", "array")
                            .put("minItems", 6)
                            .put("maxItems", 12)
                            .put(
                                "items",
                                JSONObject()
                                    .put("type", "object")
                                    .put(
                                        "properties",
                                        JSONObject()
                                            .put("title", JSONObject().put("type", "string"))
                                            .put("year", JSONObject().put("type", "string"))
                                            .put("genre", JSONObject().put("type", "string"))
                                            .put("media_type", JSONObject().put("type", "string"))
                                            .put("platform", JSONObject().put("type", "string"))
                                            .put("match_pct", JSONObject().put("type", "integer"))
                                            .put("reason", JSONObject().put("type", "string"))
                                            .put("action_package", JSONObject().put("type", "string"))
                                    )
                                    .put(
                                        "required",
                                        JSONArray()
                                            .put("title").put("year").put("genre").put("media_type")
                                            .put("platform").put("match_pct").put("reason").put("action_package")
                                    )
                            )
                    )
                )
                .put("required", JSONArray().put("movie_picks"))

            val payload = JSONObject()
                .put("model", modelId)
                .put("system_instruction", "You are an Android TV discovery curator. Return strictly valid JSON matching the schema.")
                .put("input", prompt)
                .put("store", false)
                .put(
                    "response_format",
                    JSONObject()
                        .put("type", "text")
                        .put("mime_type", "application/json")
                        .put("schema", schema)
                )

            val req = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1/interactions")
                .addHeader("Content-Type", "application/json")
                .addHeader("x-goog-api-key", apiKey.trim())
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .build()

            client.newCall(req).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                if (!response.isSuccessful) throw IllegalStateException("Gemini ${response.code}")
                val parsed = JSONObject(extractOutputText(JSONObject(bodyStr)))
                val arr = parsed.optJSONArray("movie_picks") ?: JSONArray()
                buildList {
                    for (i in 0 until arr.length()) {
                        val p = arr.getJSONObject(i)
                        val mt = p.optString("media_type", "MOVIE").uppercase()
                        add(
                            MoviePick(
                                title = p.optString("title", ""),
                                year = p.optString("year", ""),
                                genre = p.optString("genre", mood),
                                mediaType = if (mt.contains("SERIES") || mt.contains("TV") || mt.contains("SHOW") || mt.contains("ANIME")) "SERIES" else "MOVIE",
                                platform = p.optString("platform", ""),
                                matchPct = p.optLong("match_pct", 95L).coerceIn(80L, 99L),
                                reason = "✦ AI • " + p.optString("reason", ""),
                                actionPackage = p.optString("action_package", "")
                            )
                        )
                    }
                }
            }
        }
    }

    private fun extractOutputText(interaction: JSONObject): String {
        val steps = interaction.optJSONArray("steps") ?: JSONArray()
        val sb = StringBuilder()
        for (i in 0 until steps.length()) {
            val step = steps.getJSONObject(i)
            val content = step.optJSONArray("content") ?: continue
            for (j in 0 until content.length()) {
                val part = content.getJSONObject(j)
                if (part.optString("type") == "text") {
                    sb.append(part.optString("text", ""))
                }
            }
        }
        if (sb.isNotEmpty()) return sb.toString().trim()
        val outputs = interaction.optJSONArray("outputs") ?: JSONArray()
        for (i in 0 until outputs.length()) {
            val out = outputs.getJSONObject(i)
            if (out.optString("type") == "text") {
                sb.append(out.optString("text", ""))
            }
        }
        return sb.toString().trim()
    }
}
