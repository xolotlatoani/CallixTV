package com.blood.tvlauncher

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Locale
import java.util.concurrent.TimeUnit

enum class LiveHubMode(val displayName: String) {
    SPORTS("🏆 Live Sports"),
    IPTV_STREAMS("📺 Live Streams & IPTV")
}

enum class IptvCountry(
    val code: String,
    val displayName: String,
    val flag: String,
    val playlistUrl: String
) {
    ALL("ALL", "All Countries", "🌎", ""),
    MX("MX", "Mexico", "🇲🇽", NetworkConfig.IPTV_DEFAULT_MX_M3U_URL),
    US("US", "United States", "🇺🇸", NetworkConfig.IPTV_DEFAULT_US_M3U_URL),
    ES("ES", "Spain", "🇪🇸", NetworkConfig.IPTV_DEFAULT_ES_M3U_URL),
    UK("UK", "UK", "🇬🇧", NetworkConfig.IPTV_DEFAULT_UK_M3U_URL),
    CA("CA", "Canada", "🇨🇦", NetworkConfig.IPTV_DEFAULT_CA_M3U_URL);

    fun toPlaylistSource(): IptvPlaylistSource? =
        if (playlistUrl.isBlank()) null
        else IptvPlaylistSource("$displayName Free TV (iptv-org)", playlistUrl, enabled = true, countryCode = code)
}

data class IptvPlaylistSource(
    val name: String,
    val url: String,
    val enabled: Boolean = true,
    val countryCode: String = ""
)

data class IptvChannel(
    val id: String,
    val name: String,
    val streamUrl: String,
    val logoUrl: String = "",
    val group: String = DEFAULT_GROUP,
    val sourceName: String = "",
    val countryCode: String = "",
    val isCastFromPhone: Boolean = false
) {
    companion object {
        const val DEFAULT_GROUP = "Live TV"
        const val CAST_GROUP = "Cast from Phone"
    }
}

/**
 * Automatic multi-playlist M3U / M3U8 indexer for CallixTV.
 *
 * Fetches all enabled open/public or user-added M3U playlists in parallel, parses
 * `#EXTINF` metadata (`tvg-logo`, `group-title`, `tvg-name`), deduplicates streams,
 * and merges phone-cast M3U8 links into a unified searchable channel catalog.
 */
object IptvManager {
    private const val MAX_CHANNELS_PER_PLAYLIST = 5_000
    private const val MAX_TOTAL_INDEXED_CHANNELS = 10_000
    private const val PLAYLIST_READ_TIMEOUT_SECONDS = 25L
    const val ALL_GROUPS_FILTER = "All"

    val DEFAULT_PUBLIC_PLAYLISTS: List<IptvPlaylistSource> = listOf(
        IptvPlaylistSource("Mexico Free TV (iptv-org)", NetworkConfig.IPTV_DEFAULT_MX_M3U_URL, true, IptvCountry.MX.code),
        IptvPlaylistSource("US Free TV (iptv-org)", NetworkConfig.IPTV_DEFAULT_US_M3U_URL, true, IptvCountry.US.code),
        IptvPlaylistSource("Public Sports (iptv-org)", NetworkConfig.IPTV_DEFAULT_SPORTS_M3U_URL, true, ""),
        IptvPlaylistSource("Public News (iptv-org)", NetworkConfig.IPTV_DEFAULT_NEWS_M3U_URL, true, ""),
        IptvPlaylistSource("Public Movies (iptv-org)", NetworkConfig.IPTV_DEFAULT_MOVIES_M3U_URL, true, "")
    )

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(NetworkConfig.DEFAULT_CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(PLAYLIST_READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val attrRegex = Regex("""([a-zA-Z0-9_-]+)="([^"]*)"""")

    suspend fun indexAllPlaylists(
        playlists: List<IptvPlaylistSource>,
        castStreams: List<IptvChannel> = emptyList(),
        extraCountry: IptvCountry = IptvCountry.ALL
    ): List<IptvChannel> = withContext(Dispatchers.IO) {
        val baseEnabled = playlists.filter { it.enabled && it.url.isNotBlank() }
        val extraSource = extraCountry.toPlaylistSource()
        val enabledSources = if (extraSource != null && baseEnabled.none { it.url.equals(extraSource.url, ignoreCase = true) }) {
            listOf(extraSource) + baseEnabled
        } else {
            baseEnabled
        }
        val fetched = coroutineScope {
            enabledSources.map { src ->
                async { fetchAndParsePlaylist(src) }
            }.awaitAll().flatten()
        }

        val combined = buildList {
            addAll(castStreams)
            addAll(fetched)
        }

        val seenUrls = HashSet<String>()
        val deduped = mutableListOf<IptvChannel>()
        for (ch in combined) {
            val urlKey = ch.streamUrl.trim()
            if (urlKey.isBlank() || !seenUrls.add(urlKey)) continue
            deduped.add(ch)
            if (deduped.size >= MAX_TOTAL_INDEXED_CHANNELS) break
        }
        deduped
    }

    private fun fetchAndParsePlaylist(source: IptvPlaylistSource): List<IptvChannel> {
        val req = Request.Builder()
            .url(source.url.trim())
            .header("User-Agent", "CallixTV/1.0 (AndroidTV)")
            .build()
        return runCatching {
            httpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use emptyList()
                val body = res.body?.string().orEmpty()
                parseM3uContent(body, source.name, source.countryCode)
            }
        }.getOrDefault(emptyList())
    }

    fun parseM3uContent(content: String, sourceName: String, countryCode: String = ""): List<IptvChannel> {
        if (content.isBlank()) return emptyList()
        val lines = content.lineSequence().map { it.trim() }.filter { it.isNotBlank() }.toList()
        val channels = mutableListOf<IptvChannel>()

        // Handle direct single .m3u8 media playlist (not a channel directory)
        if (lines.any { it.startsWith("#EXT-X-TARGETDURATION") || it.startsWith("#EXT-X-STREAM-INF") }) {
            return emptyList()
        }

        var pendingName = ""
        var pendingLogo = ""
        var pendingGroup = IptvChannel.DEFAULT_GROUP

        for (line in lines) {
            when {
                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    val attrs = mutableMapOf<String, String>()
                    for (m in attrRegex.findAll(line)) {
                        attrs[m.groupValues[1].lowercase(Locale.US)] = m.groupValues[2].trim()
                    }
                    val displayAfterComma = line.substringAfterLast(',', "").trim()
                    pendingName = displayAfterComma
                        .ifBlank { attrs["tvg-name"].orEmpty() }
                        .ifBlank { "Live Stream" }
                    pendingLogo = attrs["tvg-logo"].orEmpty()
                    val rawGroup = attrs["group-title"].orEmpty()
                        .substringBefore(';')
                        .trim()
                    pendingGroup = normalizeGroupName(rawGroup, sourceName)
                }
                line.startsWith("#") -> {
                    // Ignore other directives (#EXTM3U, #EXTVLCOPT, #KODIPROP, etc.)
                }
                line.startsWith("http://", ignoreCase = true) || line.startsWith("https://", ignoreCase = true) -> {
                    val chName = pendingName.ifBlank {
                        line.substringAfterLast('/').substringBefore('?').ifBlank { "Live Stream" }
                    }
                    channels.add(
                        IptvChannel(
                            id = "${sourceName.hashCode()}_${line.hashCode()}",
                            name = chName,
                            streamUrl = line,
                            logoUrl = pendingLogo,
                            group = pendingGroup,
                            sourceName = sourceName,
                            countryCode = countryCode,
                            isCastFromPhone = false
                        )
                    )
                    pendingName = ""
                    pendingLogo = ""
                    pendingGroup = IptvChannel.DEFAULT_GROUP
                    if (channels.size >= MAX_CHANNELS_PER_PLAYLIST) break
                }
            }
        }
        return channels
    }

    private fun normalizeGroupName(rawGroup: String, sourceName: String): String {
        val g = rawGroup.trim()
        if (g.isNotBlank() && !g.equals("undefined", ignoreCase = true)) {
            return g.replaceFirstChar { it.uppercase(Locale.US) }
        }
        val src = sourceName.lowercase(Locale.US)
        return when {
            src.contains("sport") -> "Sports"
            src.contains("news") -> "News"
            src.contains("movie") -> "Movies"
            else -> IptvChannel.DEFAULT_GROUP
        }
    }
}
