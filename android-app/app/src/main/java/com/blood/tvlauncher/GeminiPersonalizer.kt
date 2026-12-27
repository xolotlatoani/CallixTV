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

class GeminiPersonalizer {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    suspend fun generatePersonalCards(
        apiKey: String,
        profile: ProfileInfo,
        hour: Int,
        apps: List<InstalledApp>,
        watchNext: List<WatchNextItem>
    ): Result<List<InsightCard>> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Gemini API key not configured"))
        }

        runCatching {
            val topApps = apps.take(10).joinToString(", ") { "${it.label} (${it.packageName})" }
            val pending = if (watchNext.isEmpty()) {
                "None currently queued"
            } else {
                watchNext.take(6).joinToString("; ") { "${it.title} (${it.progressPct}% watched)" }
            }

            val prompt = """
                Active TV Profile: ${profile.name} (${profile.email.ifBlank { "local" }})
                Local Hour (24h): $hour
                Installed Top Apps: $topApps
                Pending Play Next Titles: $pending

                Create 3 concise, useful, glanceable 10-foot TV home cards tailored to this user right now.
                - Card 1: A warm, useful personal brief for this time of day (e.g., evening wind-down, morning quick start, or watch-time tip).
                - Card 2: A smart recommendation referencing their Play Next queue or installed streaming apps.
                - Card 3: A practical shortcut or discovery suggestion using one of their installed apps (set action_package to that exact package name if applicable, else empty string).
                Keep titles under 34 characters and bodies under 95 characters so they read cleanly from a couch.
            """.trimIndent()

            val schema = JSONObject()
                .put("type", "object")
                .put(
                    "properties",
                    JSONObject().put(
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
                )
                .put("required", JSONArray().put("cards"))

            val payload = JSONObject()
                .put("model", "gemini-3.5-flash-lite")
                .put(
                    "system_instruction",
                    "You personalize an Android TV home screen. Return strictly valid JSON matching the schema."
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

            val request = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1/interactions")
                .addHeader("x-goog-api-key", apiKey.trim())
                .addHeader("Content-Type", "application/json")
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .build()

            client.newCall(request).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IllegalStateException("Gemini API ${response.code}: ${bodyStr.take(180)}")
                }
                val root = JSONObject(bodyStr)
                val outputText = extractOutputText(root)
                val parsed = JSONObject(outputText)
                val arr = parsed.getJSONArray("cards")
                buildList {
                    for (i in 0 until arr.length()) {
                        val c = arr.getJSONObject(i)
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

        // Fallback if outputs array is present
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
