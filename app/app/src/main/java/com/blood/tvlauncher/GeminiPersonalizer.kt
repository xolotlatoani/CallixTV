package com.blood.tvlauncher

import android.content.Context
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

class GeminiPersonalizer(private val appContext: Context? = null) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .callTimeout(100, TimeUnit.SECONDS)
        .build()

    private val titleInsightCache = java.util.concurrent.ConcurrentHashMap<String, String>()

    private val promptSections: Map<String, String> by lazy {
        val raw = runCatching {
            appContext?.assets?.open("prompts/gemini_system_prompts.md")?.bufferedReader()?.use { it.readText() }.orEmpty()
        }.getOrDefault("")
        parsePromptMarkdown(raw)
    }

    private fun parsePromptMarkdown(markdown: String): Map<String, String> {
        if (markdown.isBlank()) return emptyMap()
        val sections = mutableMapOf<String, StringBuilder>()
        var currentKey: String? = null
        for (line in markdown.lines()) {
            val trimmed = line.trim()
            if (trimmed.startsWith("## ")) {
                currentKey = trimmed.removePrefix("## ").trim().lowercase()
                sections[currentKey] = StringBuilder()
            } else if (currentKey != null) {
                sections[currentKey]?.appendLine(line)
            }
        }
        return sections.mapValues { it.value.toString().trim() }
    }

    private fun getPrompt(key: String, fallback: String, vars: Map<String, String> = emptyMap()): String {
        var text = promptSections[key.lowercase()]?.takeIf { it.isNotBlank() } ?: fallback
        for ((k, v) in vars) {
            text = text.replace("{{$k}}", v)
        }
        return text
    }

    /**
     * Generates a fast, on-demand personalized "Why It Matched You" insight for a specific title
     * when the user clicks it, cached in memory so re-opening the title is instantaneous.
     */
    suspend fun generateTitleMatchInsight(
        apiKey: String,
        title: String,
        year: String,
        genre: String,
        mediaType: String,
        overview: String,
        persona: GeminiViewerPersona,
        profileName: String,
        profileEmail: String = "",
        weather: WeatherInfo,
        modelId: String = "gemini-3.5-flash-lite",
        fallbackModelIds: List<String> = emptyList(),
        thinkingLevel: String = ""
    ): Result<String> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank() || title.isBlank()) return@withContext Result.success("")
        val cacheKey = "${profileEmail.trim().lowercase()}:${modelId.lowercase()}:${thinkingLevel.lowercase()}:${mediaType.lowercase()}:${title.trim().lowercase()}"
        titleInsightCache[cacheKey]?.let { return@withContext Result.success(it) }

        runCatching {
            val personaContext = listOfNotNull(
                persona.archetype.takeIf { it.isNotBlank() }?.let { "Archetype: $it" },
                persona.summary.takeIf { it.isNotBlank() }?.let { "Taste: $it" }
            ).joinToString(" | ").ifBlank { "Enjoys acclaimed movies and TV series across streaming platforms." }
            val weatherText = if (weather.condition.isBlank()) "" else " | Weather: ${weather.tempF}F ${weather.condition}"
            val taskInstruction = getPrompt(
                key = "title_match_task",
                fallback = "Write 1-2 concise sentences explaining why \"{{title}}\" specifically fits {{profile_name}}'s viewing taste or tonight's vibe. Never summarize or repeat the plot.",
                vars = mapOf("title" to title, "profile_name" to profileName)
            )
            val prompt = """
                Viewer: $profileName ($personaContext$weatherText)
                Title: "$title" ($year, $genre, $mediaType)
                Plot summary (DO NOT repeat or paraphrase the plot!): ${overview.take(220)}

                $taskInstruction
            """.trimIndent()

            val schema = JSONObject()
                .put("type", "object")
                .put(
                    "properties",
                    JSONObject().put("why_matched", JSONObject().put("type", "string"))
                )
                .put("required", JSONArray().put("why_matched"))

            val sysInstruction = getPrompt(
                key = "title_match_system",
                fallback = "You are a concise TV concierge. Return strictly valid JSON with a unique personalized match reason."
            )
            val root = executeInteractionWithFallback(
                apiKey = apiKey,
                oauthBearerToken = null,
                primaryModelId = modelId,
                fallbackModelIds = fallbackModelIds,
                thinkingLevel = thinkingLevel
            ) { activeModel ->
                JSONObject()
                    .put("model", activeModel)
                    .put("system_instruction", sysInstruction)
                    .put("input", prompt)
                    .put("store", false)
                    .put(
                        "response_format",
                        JSONObject()
                            .put("type", "text")
                            .put("mime_type", "application/json")
                            .put("schema", schema)
                    )
            }
            val parsed = JSONObject(extractOutputText(root))
            val reason = parsed.optString("why_matched", "").trim()
            if (reason.isNotBlank()) {
                titleInsightCache[cacheKey] = reason
            }
            reason
        }
    }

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

    private fun friendlyModelName(modelId: String): String =
        modelId.trim()
            .removePrefix("models/")
            .split("-")
            .filter { it.isNotBlank() && !it.equals("it", ignoreCase = true) }
            .joinToString(" ") { part ->
                if (part.first().isLetter()) part.replaceFirstChar { it.uppercase() } else part
            }
            .ifBlank { "Gemini" }

    private fun parseFriendlyApiError(code: Int, bodyStr: String, modelId: String): String {
        val name = friendlyModelName(modelId)
        val apiMsg = runCatching {
            JSONObject(bodyStr).optJSONObject("error")?.optString("message", "")?.trim().orEmpty()
        }.getOrDefault("")
        return when {
            code == 503 -> "$name is temporarily experiencing high demand (503). Try again or pick another model in System."
            code == 429 -> "$name hit its rate limit (429). Try again shortly or switch to a Flash model in System."
            code == 401 || code == 403 -> "Gemini API key was rejected ($code). Check your key in Setup From Phone (QR)."
            code == 404 -> "$name is not available right now (404). Pick another model in System."
            apiMsg.isNotBlank() -> "$name error ($code): ${apiMsg.take(140)}"
            else -> "$name request failed (HTTP $code)."
        }
    }

    private fun executeInteractionWithFallback(
        apiKey: String,
        oauthBearerToken: String?,
        primaryModelId: String,
        fallbackModelIds: List<String>,
        thinkingLevel: String = "",
        buildPayload: (modelId: String) -> JSONObject
    ): JSONObject {
        val candidates = buildList {
            val cleanPrimary = primaryModelId.trim().ifBlank { GeminiModelOption.DEFAULT.modelId }
            add(cleanPrimary)
            // Prioritize fast, high-capacity Flash models first on 503/429 fallback
            val sortedFallbacks = fallbackModelIds
                .map { it.trim() }
                .filter { it.isNotBlank() && !it.equals(cleanPrimary, ignoreCase = true) }
                .sortedBy { id ->
                    when {
                        id.contains("flash-lite", true) -> 0
                        id.contains("flash", true) -> 1
                        else -> 2
                    }
                }
            addAll(sortedFallbacks)
            if (none { it.equals("gemini-3.5-flash-lite", ignoreCase = true) }) {
                add("gemini-3.5-flash-lite")
            }
        }.distinct().take(4)

        var lastError: String? = null
        val cleanThinking = thinkingLevel.trim().lowercase()
        for ((idx, candidateModel) in candidates.withIndex()) {
            val attemptLevels = if (cleanThinking.isNotBlank()) listOf(cleanThinking, "") else listOf("")
            for ((lvlIdx, lvl) in attemptLevels.withIndex()) {
                val payload = buildPayload(candidateModel).apply {
                    if (lvl.isNotBlank()) {
                        put("generation_config", JSONObject().put("thinking_level", lvl))
                    }
                }
                val reqBuilder = Request.Builder()
                    .url("https://generativelanguage.googleapis.com/v1/interactions")
                    .addHeader("Content-Type", "application/json")
                    .post(payload.toString().toRequestBody("application/json".toMediaType()))

                if (apiKey.isNotBlank()) {
                    reqBuilder.addHeader("x-goog-api-key", apiKey.trim())
                } else if (!oauthBearerToken.isNullOrBlank()) {
                    reqBuilder.addHeader("Authorization", "Bearer $oauthBearerToken")
                }

                var moveToNextModel = false
                try {
                    val result = client.newCall(reqBuilder.build()).execute().use { response ->
                        val bodyStr = response.body?.string().orEmpty()
                        if (response.isSuccessful) {
                            return JSONObject(bodyStr)
                        }
                        // If the model rejects thinking_level (HTTP 400), retry this same model without thinking_level
                        if (response.code == 400 && lvl.isNotBlank() && lvlIdx == 0) {
                            "retry_without_thinking"
                        } else {
                            val friendly = parseFriendlyApiError(response.code, bodyStr, candidateModel)
                            lastError = friendly
                            val retryable = response.code in listOf(404, 429, 500, 502, 503, 504)
                            if (!retryable || idx == candidates.lastIndex) {
                                throw IllegalStateException(friendly)
                            }
                            "next_model"
                        }
                    }
                    if (result == "retry_without_thinking") continue
                    if (result == "next_model") moveToNextModel = true
                } catch (e: IllegalStateException) {
                    throw e
                } catch (e: Exception) {
                    lastError = "${friendlyModelName(candidateModel)}: ${e.message ?: "network error"}"
                    if (idx == candidates.lastIndex) {
                        throw IllegalStateException(lastError)
                    }
                    moveToNextModel = true
                }
                if (moveToNextModel) break
            }
        }
        throw IllegalStateException(lastError ?: "Gemini request failed.")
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
        modelId: String = "gemini-3.5-flash-lite",
        fallbackModelIds: List<String> = emptyList(),
        thinkingLevel: String = ""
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

            val ytSubsText = if (youtubeChannels.isEmpty()) "None" else youtubeChannels.take(6).joinToString(", ")
            val extraText = if (extraHistory.isEmpty()) "None" else extraHistory.take(80).joinToString("\n")
            val watchedText = if (alreadyWatched.isEmpty()) "None" else alreadyWatched.take(300).joinToString(", ")
            val (watchModeName, watchModeGuide) = TvDataProviders.resolveAutoWatchMode()
            val varietySeed = (System.currentTimeMillis() / 1000L) % 9973L
            val feedTask = getPrompt(
                key = "feed_task",
                fallback = """
                    Generate:
                    1. `viewer_persona`: An object with `archetype`, `summary`, `tonight_plan`, `hero_title`, and `hero_subtitle` for {{profile_name}}.
                    2. `cards` (4 concise TV home brief cards; titles <= 34 chars, bodies <= 92 chars).
                    3. `movie_picks` (8 diverse MOVIES included on the installed subscription platforms above using Freshness Seed #{{variety_seed}}).
                """.trimIndent(),
                vars = mapOf("profile_name" to profile.name, "variety_seed" to varietySeed.toString())
            )
            val prompt = """
                Logged-in Account: ${profile.name} (${profile.email})
                Local Hour (24h): $hour | Auto Watch Mode: $watchModeName ($watchModeGuide)
                Local Weather: $weatherText
                Upcoming Synced Calendar Events: $calText
                Recent 7-Day Platform Watch History: $usageText
                Pending Continue Watching: $pending
                Already Watched MOVIES (DO NOT recommend ANY of these again!): $watchedText
                Watched & Watchlist MOVIE Taste Library (Titles, Genres, Personal Ratings & Descriptions):
                $extraText
                YouTube Subscribed Channels (LIGHT background context ONLY): $ytSubsText
                Installed Subscription Streaming Platforms (PRIORITIZE these, NEVER pick YouTube Rent/Buy!): $mediaApps
                Freshness Seed: #$varietySeed
                $userQuestion

                $feedTask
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
                                .put("minItems", 6)
                                .put("maxItems", 10)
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

            val feedSystem = getPrompt(
                key = "feed_system",
                fallback = "You are a futuristic AI Android TV concierge. Return strictly valid JSON matching the schema."
            )
            val root = executeInteractionWithFallback(
                apiKey = apiKey,
                oauthBearerToken = oauthBearerToken,
                primaryModelId = modelId,
                fallbackModelIds = fallbackModelIds,
                thinkingLevel = thinkingLevel
            ) { activeModel ->
                JSONObject()
                    .put("model", activeModel)
                    .put("system_instruction", feedSystem)
                    .put("input", prompt)
                    .put("store", false)
                    .put(
                        "response_format",
                        JSONObject()
                            .put("type", "text")
                            .put("mime_type", "application/json")
                            .put("schema", schema)
                    )
            }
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

    /**
     * Focused, lean TV Shows / Series-only recommendation call that sends ONLY TV show history
     * and TV show exclusions so it runs in parallel with Movies for ~2x faster results.
     */
    suspend fun generateTvShowFeed(
        apiKey: String,
        oauthBearerToken: String?,
        profile: ProfileInfo,
        hour: Int,
        weather: WeatherInfo,
        usageHistory: List<String>,
        apps: List<InstalledApp>,
        watchNext: List<WatchNextItem>,
        showHistory: List<String> = emptyList(),
        watchedShows: List<String> = emptyList(),
        modelId: String = "gemini-3.5-flash-lite",
        fallbackModelIds: List<String> = emptyList(),
        thinkingLevel: String = ""
    ): Result<List<MoviePick>> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank() && oauthBearerToken.isNullOrBlank()) {
            return@withContext Result.success(emptyList())
        }
        runCatching {
            val subAppsOnly = apps.filter { it.isMedia && !it.packageName.contains("youtube", true) }
            val mediaApps = (if (subAppsOnly.isNotEmpty()) subAppsOnly else apps.filter { it.isMedia }).take(12)
                .joinToString(", ") { "${it.label} [${it.packageName}]" }
            val nonYtWatchNext = watchNext.filterNot { it.appPackage.contains("youtube", true) }
            val pending = if (nonYtWatchNext.isEmpty()) "None" else {
                nonYtWatchNext.take(4).joinToString("; ") { "${it.title} (${it.progressPct}%)" }
            }
            val usageText = if (usageHistory.isEmpty()) "None" else usageHistory.take(4).joinToString(", ")
            val weatherText = if (weather.condition.isBlank()) "Unknown" else "${weather.tempF}F ${weather.condition}"
            val showsText = if (showHistory.isEmpty()) "None" else showHistory.take(80).joinToString("\n")
            val watchedText = if (watchedShows.isEmpty()) "None" else watchedShows.take(300).joinToString(", ")
            val (watchModeName, watchModeGuide) = TvDataProviders.resolveAutoWatchMode()
            val varietySeed = ((System.currentTimeMillis() / 1000L) + 137L) % 9973L

            val tvTask = getPrompt(
                key = "tv_feed_task",
                fallback = "Recommend 8 diverse TV SHOWS / SERIES ONLY included on the installed subscription platforms above using Freshness Seed #{{variety_seed}}. Set media_type to \"SERIES\".",
                vars = mapOf("variety_seed" to varietySeed.toString())
            )
            val prompt = """
                Viewer: ${profile.name} | Local Hour (24h): $hour | Watch Mode: $watchModeName ($watchModeGuide) | Weather: $weatherText
                Top 7-Day Apps: $usageText | Continue Watching: $pending
                Already Watched TV SHOWS (DO NOT recommend ANY of these again!): $watchedText
                Watched & Watchlist TV SERIES Taste Library (Titles, Genres, Personal Ratings & Descriptions):
                $showsText
                Installed Subscription Streaming Platforms (PRIORITIZE these, NEVER pick YouTube Rent/Buy!): $mediaApps
                Freshness Seed: #$varietySeed

                $tvTask
            """.trimIndent()

            val schema = JSONObject()
                .put("type", "object")
                .put(
                    "properties",
                    JSONObject().put(
                        "tv_picks",
                        JSONObject()
                            .put("type", "array")
                            .put("minItems", 6)
                            .put("maxItems", 10)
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
                .put("required", JSONArray().put("tv_picks"))

            val tvSystem = getPrompt(
                key = "tv_feed_system",
                fallback = "You are a precision TV series recommendation engine. Return strictly valid JSON matching the schema."
            )
            val root = executeInteractionWithFallback(
                apiKey = apiKey,
                oauthBearerToken = oauthBearerToken,
                primaryModelId = modelId,
                fallbackModelIds = fallbackModelIds,
                thinkingLevel = thinkingLevel
            ) { activeModel ->
                JSONObject()
                    .put("model", activeModel)
                    .put("system_instruction", tvSystem)
                    .put("input", prompt)
                    .put("store", false)
                    .put(
                        "response_format",
                        JSONObject()
                            .put("type", "text")
                            .put("mime_type", "application/json")
                            .put("schema", schema)
                    )
            }
            val parsed = JSONObject(extractOutputText(root))
            val arr = parsed.optJSONArray("tv_picks") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val p = arr.getJSONObject(i)
                    add(
                        MoviePick(
                            title = p.optString("title", ""),
                            year = p.optString("year", ""),
                            genre = p.optString("genre", "TV Series"),
                            mediaType = "SERIES",
                            platform = p.optString("platform", ""),
                            matchPct = p.optLong("match_pct", 94L).coerceIn(75L, 99L),
                            reason = "✦ AI • " + p.optString("reason", ""),
                            actionPackage = p.optString("action_package", "")
                        )
                    )
                }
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
        modelId: String = "gemini-3.5-flash-lite",
        fallbackModelIds: List<String> = emptyList(),
        thinkingLevel: String = ""
    ): Result<List<MoviePick>> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank() || anchorTitle.isBlank()) return@withContext Result.success(emptyList())
        runCatching {
            val mediaApps = apps.filter { it.isMedia }.take(12)
                .joinToString(", ") { "${it.label} [${it.packageName}]" }
            val seed = (System.currentTimeMillis() / 1000L) % 991L
            val bywTask = getPrompt(
                key = "because_you_watched_task",
                fallback = "Recommend 6 closely related follow-up movies or TV shows they'll love next because they watched \"{{anchor_title}}\".",
                vars = mapOf("anchor_title" to anchorTitle)
            )
            val prompt = """
                The user just watched: "$anchorTitle" ($anchorSubtitle).
                Current Weather: ${weather.tempF}F ${weather.condition} | Freshness Seed: #$seed
                Installed Streaming Platforms: $mediaApps

                $bywTask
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

            val bywSystem = getPrompt(
                key = "because_you_watched_system",
                fallback = "You are an Android TV follow-up recommender. Return strictly valid JSON matching the schema."
            )
            val root = executeInteractionWithFallback(
                apiKey = apiKey,
                oauthBearerToken = null,
                primaryModelId = modelId,
                fallbackModelIds = fallbackModelIds,
                thinkingLevel = thinkingLevel
            ) { activeModel ->
                JSONObject()
                    .put("model", activeModel)
                    .put("system_instruction", bywSystem)
                    .put("input", prompt)
                    .put("store", false)
                    .put(
                        "response_format",
                        JSONObject()
                            .put("type", "text")
                            .put("mime_type", "application/json")
                            .put("schema", schema)
                    )
            }
            val parsed = JSONObject(extractOutputText(root))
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
        modelId: String = "gemini-3.5-flash-lite",
        fallbackModelIds: List<String> = emptyList()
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

            val root = executeInteractionWithFallback(
                apiKey = apiKey,
                oauthBearerToken = null,
                primaryModelId = modelId,
                fallbackModelIds = fallbackModelIds
            ) { activeModel ->
                JSONObject()
                    .put("model", activeModel)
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
            }
            val parsed = JSONObject(extractOutputText(root))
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
