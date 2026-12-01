package com.kiffly.music.data.remote

import android.util.Log
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.kiffly.music.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern

data class ChannelPageResult(
    val songs: List<Song>,
    val resolvedChannelTitle: String = "",
    val resolvedChannelId: String = "",
    val resolvedChannelUrl: String = "",
    val nextContinuationToken: String? = null,
    val apiKey: String? = null,
    val clientVersion: String = "2.20240501.01.00",
    val isSearchFallback: Boolean = false
)

object DirectYouTubeSearcher {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    private val YT_INITIAL_DATA_PATTERN = Pattern.compile("var ytInitialData = (\\{.*?\\});</script>", Pattern.DOTALL)
    private val CHANNEL_ID_PATTERN = Pattern.compile("\"(?:externalChannelId|channelId)\"\\s*:\\s*\"(UC[a-zA-Z0-9_-]{20,})\"")
    private val INNERTUBE_API_KEY_PATTERN = Pattern.compile("\"INNERTUBE_API_KEY\"\\s*:\\s*\"([^\"]+)\"")
    private val INNERTUBE_CLIENT_VER_PATTERN = Pattern.compile("\"INNERTUBE_CLIENT_VERSION\"\\s*:\\s*\"([^\"]+)\"")
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    suspend fun search(query: String): List<Song> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext emptyList()

        try {
            val encoded = URLEncoder.encode(trimmed, "UTF-8")
            val url = "https://www.youtube.com/results?search_query=$encoded"
            val html = fetchHtml(url) ?: return@withContext emptyList()

            val jsonRoot = extractInitialData(html) ?: return@withContext emptyList()
            val results = mutableListOf<Song>()

            val contents = jsonRoot.getAsJsonObject("contents")
                ?.getAsJsonObject("twoColumnSearchResultsRenderer")
                ?.getAsJsonObject("primaryContents")
                ?.getAsJsonObject("sectionListRenderer")
                ?.getAsJsonArray("contents") ?: return@withContext emptyList()

            for (i in 0 until contents.size()) {
                val secObj = contents.get(i)?.asJsonObject ?: continue
                if (!secObj.has("itemSectionRenderer")) continue

                val items = secObj.getAsJsonObject("itemSectionRenderer")?.getAsJsonArray("contents") ?: continue
                for (j in 0 until items.size()) {
                    val itObj = items.get(j)?.asJsonObject ?: continue
                    if (!itObj.has("videoRenderer")) continue
                    parseVideoRenderer(itObj.getAsJsonObject("videoRenderer"))?.let { results.add(it) }
                }
            }

            Log.d("DirectYTSearcher", "Direct search parsed ${results.size} songs for query: $trimmed")
            return@withContext results
        } catch (e: Exception) {
            Log.e("DirectYTSearcher", "Direct YouTube search failed: ${e.message}", e)
            return@withContext emptyList()
        }
    }

    /**
     * Fetches the first page of songs/videos uploaded to a YouTube channel, including continuation metadata
     * so additional pages can be loaded automatically as the user scrolls.
     */
    suspend fun fetchChannelPage(
        channelName: String,
        channelId: String = "",
        channelUrl: String = "",
        sourceVideoId: String = ""
    ): ChannelPageResult = withContext(Dispatchers.IO) {
        try {
            var resolvedId = channelId.trim()
            val resolvedUrl = channelUrl.trim()

            if (resolvedId.isBlank() && resolvedUrl.isBlank() &&
                sourceVideoId.isNotBlank() && !sourceVideoId.startsWith("local_")
            ) {
                val watchHtml = fetchHtml("https://www.youtube.com/watch?v=$sourceVideoId")
                if (!watchHtml.isNullOrBlank()) {
                    val m = CHANNEL_ID_PATTERN.matcher(watchHtml)
                    if (m.find()) {
                        resolvedId = m.group(1) ?: ""
                    }
                }
            }

            val candidateUrls = buildList {
                if (resolvedId.startsWith("UC")) {
                    add("https://www.youtube.com/channel/$resolvedId/videos")
                }
                if (resolvedUrl.isNotBlank()) {
                    val cleanPath = resolvedUrl.trimStart('/')
                    add("https://www.youtube.com/$cleanPath/videos")
                }
            }.distinct()

            for (targetUrl in candidateUrls) {
                val html = fetchHtml(targetUrl) ?: continue
                val jsonRoot = extractInitialData(html) ?: continue
                val apiKey = extractPatternGroup(INNERTUBE_API_KEY_PATTERN, html)
                val clientVer = extractPatternGroup(INNERTUBE_CLIENT_VER_PATTERN, html) ?: "2.20240501.01.00"

                val metaObj = jsonRoot.getAsJsonObject("metadata")
                    ?.getAsJsonObject("channelMetadataRenderer")
                val metaTitle = metaObj?.get("title")?.asString?.trim().orEmpty()
                val effectiveArtist = metaTitle.ifBlank { channelName.ifBlank { "Channel YouTube" } }
                val effectiveId = metaObj?.get("externalId")?.asString?.takeIf { it.isNotBlank() } ?: resolvedId

                val results = mutableListOf<Song>()
                val seenIds = mutableSetOf<String>()

                val selectedTab = findSelectedTabContent(jsonRoot)
                collectVideoRenderersRecursively(
                    element = selectedTab ?: jsonRoot,
                    fallbackArtist = effectiveArtist,
                    fallbackChannelId = effectiveId,
                    fallbackChannelUrl = resolvedUrl,
                    seenIds = seenIds,
                    out = results,
                    forceChannelArtist = true
                )

                val nextToken = extractChannelContinuationToken(selectedTab ?: jsonRoot)

                if (results.isNotEmpty()) {
                    return@withContext ChannelPageResult(
                        songs = results,
                        resolvedChannelTitle = effectiveArtist,
                        resolvedChannelId = effectiveId,
                        resolvedChannelUrl = resolvedUrl,
                        nextContinuationToken = nextToken,
                        apiKey = apiKey,
                        clientVersion = clientVer,
                        isSearchFallback = false
                    )
                }
            }

            // Fallback: search by channel name (also captures search continuation token if available)
            if (channelName.isNotBlank()) {
                val encoded = URLEncoder.encode(channelName.trim(), "UTF-8")
                val searchHtml = fetchHtml("https://www.youtube.com/results?search_query=$encoded")
                if (!searchHtml.isNullOrBlank()) {
                    val jsonRoot = extractInitialData(searchHtml)
                    if (jsonRoot != null) {
                        val apiKey = extractPatternGroup(INNERTUBE_API_KEY_PATTERN, searchHtml)
                        val clientVer = extractPatternGroup(INNERTUBE_CLIENT_VER_PATTERN, searchHtml) ?: "2.20240501.01.00"
                        val allSongs = mutableListOf<Song>()
                        val seenIds = mutableSetOf<String>()
                        collectVideoRenderersRecursively(
                            element = jsonRoot,
                            fallbackArtist = channelName.ifBlank { "Channel YouTube" },
                            fallbackChannelId = resolvedId,
                            fallbackChannelUrl = resolvedUrl,
                            seenIds = seenIds,
                            out = allSongs
                        )
                        val exactMatches = allSongs.filter {
                            it.artist.equals(channelName, ignoreCase = true) ||
                                (resolvedId.isNotBlank() && it.channelId == resolvedId)
                        }
                        val picked = if (exactMatches.isNotEmpty()) exactMatches else allSongs
                        val searchCont = extractLastContinuationToken(jsonRoot)
                        return@withContext ChannelPageResult(
                            songs = picked,
                            resolvedChannelTitle = channelName,
                            resolvedChannelId = resolvedId,
                            resolvedChannelUrl = resolvedUrl,
                            nextContinuationToken = searchCont,
                            apiKey = apiKey,
                            clientVersion = clientVer,
                            isSearchFallback = true
                        )
                    }
                }
            }

            ChannelPageResult(songs = emptyList())
        } catch (e: Exception) {
            Log.e("DirectYTSearcher", "Channel fetch failed: ${e.message}", e)
            ChannelPageResult(songs = emptyList())
        }
    }

    /**
     * Fetches the next page of channel items using YouTube InnerTube continuation token.
     */
    suspend fun fetchChannelNextPage(
        continuationToken: String,
        apiKey: String,
        clientVersion: String,
        channelName: String,
        channelId: String = "",
        channelUrl: String = "",
        isSearchFallback: Boolean = false
    ): ChannelPageResult = withContext(Dispatchers.IO) {
        if (continuationToken.isBlank() || apiKey.isBlank()) {
            return@withContext ChannelPageResult(songs = emptyList())
        }
        try {
            val endpoint = if (isSearchFallback) "search" else "browse"
            val url = "https://www.youtube.com/youtubei/v1/$endpoint?key=$apiKey"
            val payloadObj = JsonObject().apply {
                val clientObj = JsonObject().apply {
                    addProperty("clientName", "WEB")
                    addProperty("clientVersion", clientVersion.ifBlank { "2.20240501.01.00" })
                    addProperty("hl", "id")
                    addProperty("gl", "ID")
                }
                val contextObj = JsonObject().apply {
                    add("client", clientObj)
                }
                add("context", contextObj)
                addProperty("continuation", continuationToken)
            }

            val request = Request.Builder()
                .url(url)
                .post(payloadObj.toString().toRequestBody(JSON_MEDIA_TYPE))
                .header("User-Agent", DESKTOP_UA)
                .header("Content-Type", "application/json")
                .header("Accept-Language", "id-ID,id;q=0.9,en-US;q=0.8,en;q=0.7")
                .build()

            val responseBody = client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext ChannelPageResult(songs = emptyList())
                resp.body?.string()
            } ?: return@withContext ChannelPageResult(songs = emptyList())

            @Suppress("DEPRECATION")
            val jsonRoot = JsonParser().parse(responseBody).asJsonObject
            val results = mutableListOf<Song>()
            val seenIds = mutableSetOf<String>()

            collectVideoRenderersRecursively(
                element = jsonRoot,
                fallbackArtist = channelName.ifBlank { "Channel YouTube" },
                fallbackChannelId = channelId,
                fallbackChannelUrl = channelUrl,
                seenIds = seenIds,
                out = results,
                forceChannelArtist = !isSearchFallback
            )

            val filtered = if (isSearchFallback && channelName.isNotBlank()) {
                val exact = results.filter {
                    it.artist.equals(channelName, ignoreCase = true) ||
                        (channelId.isNotBlank() && it.channelId == channelId)
                }
                if (exact.isNotEmpty()) exact else results
            } else {
                results
            }

            val nextToken = extractLastContinuationToken(jsonRoot)

            ChannelPageResult(
                songs = filtered,
                resolvedChannelTitle = channelName,
                resolvedChannelId = channelId,
                resolvedChannelUrl = channelUrl,
                nextContinuationToken = nextToken,
                apiKey = apiKey,
                clientVersion = clientVersion,
                isSearchFallback = isSearchFallback
            )
        } catch (e: Exception) {
            Log.e("DirectYTSearcher", "Channel continuation fetch failed: ${e.message}", e)
            ChannelPageResult(songs = emptyList())
        }
    }

    suspend fun fetchChannelSongs(
        channelName: String,
        channelId: String = "",
        channelUrl: String = "",
        sourceVideoId: String = ""
    ): List<Song> = fetchChannelPage(channelName, channelId, channelUrl, sourceVideoId).songs

    private fun fetchHtml(url: String): String? {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", DESKTOP_UA)
            .header("Accept-Language", "id-ID,id;q=0.9,en-US;q=0.8,en;q=0.7")
            .build()
        client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) return null
            return resp.body?.string()
        }
    }

    private fun extractPatternGroup(pattern: Pattern, input: String): String? {
        val m = pattern.matcher(input)
        return if (m.find()) m.group(1)?.takeIf { it.isNotBlank() } else null
    }

    private fun extractInitialData(html: String): JsonObject? {
        val matcher = YT_INITIAL_DATA_PATTERN.matcher(html)
        if (!matcher.find()) return null
        val jsonString = matcher.group(1) ?: return null
        return runCatching {
            @Suppress("DEPRECATION")
            JsonParser().parse(jsonString).asJsonObject
        }.getOrNull()
    }

    private fun findSelectedTabContent(jsonRoot: JsonObject): JsonObject? {
        val tabs = jsonRoot.getAsJsonObject("contents")
            ?.getAsJsonObject("twoColumnBrowseResultsRenderer")
            ?.getAsJsonArray("tabs") ?: return null
        for (i in 0 until tabs.size()) {
            val tabRenderer = tabs.get(i)?.asJsonObject?.getAsJsonObject("tabRenderer") ?: continue
            if (tabRenderer.get("selected")?.asBoolean == true) {
                return tabRenderer.getAsJsonObject("content")
            }
        }
        return null
    }

    private fun extractChannelContinuationToken(tabContent: JsonElement): String? {
        if (tabContent.isJsonObject) {
            val richGridItems = tabContent.asJsonObject
                .getAsJsonObject("richGridRenderer")
                ?.getAsJsonArray("contents")
            if (richGridItems != null) {
                for (i in richGridItems.size() - 1 downTo 0) {
                    val item = richGridItems.get(i)?.asJsonObject ?: continue
                    val token = item.getAsJsonObject("continuationItemRenderer")
                        ?.getAsJsonObject("continuationEndpoint")
                        ?.getAsJsonObject("continuationCommand")
                        ?.get("token")?.asString
                    if (!token.isNullOrBlank()) return token
                }
            }
        }
        return extractLastContinuationToken(tabContent)
    }

    private fun extractLastContinuationToken(element: JsonElement?): String? {
        if (element == null || element.isJsonNull) return null
        var lastToken: String? = null
        fun walk(el: JsonElement?) {
            if (el == null || el.isJsonNull) return
            when {
                el.isJsonObject -> {
                    val obj = el.asJsonObject
                    if (obj.has("continuationItemRenderer")) {
                        val token = obj.getAsJsonObject("continuationItemRenderer")
                            ?.getAsJsonObject("continuationEndpoint")
                            ?.getAsJsonObject("continuationCommand")
                            ?.get("token")?.asString
                        if (!token.isNullOrBlank()) {
                            lastToken = token
                        }
                    }
                    for (entry in obj.entrySet()) {
                        walk(entry.value)
                    }
                }
                el.isJsonArray -> {
                    val arr = el.asJsonArray
                    for (i in 0 until arr.size()) {
                        walk(arr.get(i))
                    }
                }
            }
        }
        walk(element)
        return lastToken
    }

    private fun collectVideoRenderersRecursively(
        element: JsonElement?,
        fallbackArtist: String,
        fallbackChannelId: String,
        fallbackChannelUrl: String,
        seenIds: MutableSet<String>,
        out: MutableList<Song>,
        forceChannelArtist: Boolean = false
    ) {
        if (element == null || element.isJsonNull || out.size >= 120) return
        when {
            element.isJsonObject -> {
                val obj = element.asJsonObject
                if (obj.has("lockupViewModel")) {
                    val song = parseLockupViewModel(
                        lvm = obj.getAsJsonObject("lockupViewModel"),
                        fallbackArtist = fallbackArtist,
                        fallbackChannelId = fallbackChannelId,
                        fallbackChannelUrl = fallbackChannelUrl,
                        forceChannelArtist = forceChannelArtist
                    )
                    if (song != null && seenIds.add(song.id)) {
                        out.add(song)
                    }
                    return
                }
                val renderer = when {
                    obj.has("videoRenderer") -> obj.getAsJsonObject("videoRenderer")
                    obj.has("gridVideoRenderer") -> obj.getAsJsonObject("gridVideoRenderer")
                    obj.has("playlistVideoRenderer") -> obj.getAsJsonObject("playlistVideoRenderer")
                    else -> null
                }
                if (renderer != null) {
                    val song = parseVideoRenderer(
                        v = renderer,
                        fallbackArtist = fallbackArtist,
                        fallbackChannelId = fallbackChannelId,
                        fallbackChannelUrl = fallbackChannelUrl
                    )
                    if (song != null && seenIds.add(song.id)) {
                        out.add(song)
                    }
                    return
                }
                for (entry in obj.entrySet()) {
                    collectVideoRenderersRecursively(
                        entry.value,
                        fallbackArtist,
                        fallbackChannelId,
                        fallbackChannelUrl,
                        seenIds,
                        out,
                        forceChannelArtist
                    )
                }
            }
            element.isJsonArray -> {
                val arr = element.asJsonArray
                for (i in 0 until arr.size()) {
                    collectVideoRenderersRecursively(
                        arr.get(i),
                        fallbackArtist,
                        fallbackChannelId,
                        fallbackChannelUrl,
                        seenIds,
                        out,
                        forceChannelArtist
                    )
                }
            }
        }
    }

    private fun parseLockupViewModel(
        lvm: JsonObject,
        fallbackArtist: String,
        fallbackChannelId: String,
        fallbackChannelUrl: String,
        forceChannelArtist: Boolean
    ): Song? {
        val contentType = lvm.get("contentType")?.asString ?: ""
        if (contentType.isNotBlank() && contentType != "LOCKUP_CONTENT_TYPE_VIDEO") {
            return null
        }
        val videoId = lvm.get("contentId")?.asString?.trim() ?: return null
        if (videoId.length != 11) return null

        val lockupMeta = lvm.getAsJsonObject("metadata")?.getAsJsonObject("lockupMetadataViewModel")
        val title = lockupMeta?.getAsJsonObject("title")?.get("content")?.asString?.trim()
            ?.takeIf { it.isNotBlank() } ?: return null

        var artist = fallbackArtist
        if (!forceChannelArtist) {
            val rows = lockupMeta.getAsJsonObject("metadata")
                ?.getAsJsonObject("contentMetadataViewModel")
                ?.getAsJsonArray("metadataRows")
            val firstPart = rows?.takeIf { it.size() > 0 }
                ?.get(0)?.asJsonObject
                ?.getAsJsonArray("metadataParts")
                ?.takeIf { it.size() > 0 }
                ?.get(0)?.asJsonObject
            val candidate = firstPart?.getAsJsonObject("text")?.get("content")?.asString?.trim()
            if (!candidate.isNullOrBlank() &&
                !candidate.contains("ditonton", ignoreCase = true) &&
                !candidate.contains("views", ignoreCase = true) &&
                !candidate.contains("lalu", ignoreCase = true)
            ) {
                artist = candidate
            }
        }

        // Extract duration badge from thumbnail overlays
        var durationRaw: String? = null
        val overlays = lvm.getAsJsonObject("contentImage")
            ?.getAsJsonObject("thumbnailViewModel")
            ?.getAsJsonArray("overlays")
        if (overlays != null) {
            for (i in 0 until overlays.size()) {
                val badges = overlays.get(i)?.asJsonObject
                    ?.getAsJsonObject("thumbnailBottomOverlayViewModel")
                    ?.getAsJsonArray("badges") ?: continue
                for (j in 0 until badges.size()) {
                    val badgeText = badges.get(j)?.asJsonObject
                        ?.getAsJsonObject("thumbnailBadgeViewModel")
                        ?.get("text")?.asString?.trim()
                    if (!badgeText.isNullOrBlank() && badgeText.any { it.isDigit() }) {
                        durationRaw = badgeText
                        break
                    }
                }
                if (durationRaw != null) break
            }
        }

        val normalizedDuration = normalizeDurationText(durationRaw)
        val durationSec = parseDurationToSeconds(normalizedDuration)

        return Song(
            id = videoId,
            title = title,
            artist = artist,
            duration = normalizedDuration,
            durationSeconds = durationSec,
            thumbnailUrl = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg",
            isDownloaded = false,
            channelId = fallbackChannelId,
            channelUrl = fallbackChannelUrl
        )
    }

    private fun normalizeDurationText(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isBlank()) return "00:00"
        return if (trimmed.matches(Regex("^\\d+(\\.\\d{2}){1,2}$"))) {
            trimmed.replace('.', ':')
        } else {
            trimmed
        }
    }

    private fun parseVideoRenderer(
        v: JsonObject,
        fallbackArtist: String = "YouTube Artist",
        fallbackChannelId: String = "",
        fallbackChannelUrl: String = ""
    ): Song? {
        val videoId = v.get("videoId")?.asString ?: return null

        // Title (supports both runs and simpleText across videoRenderer / gridVideoRenderer)
        val titleObj = v.getAsJsonObject("title")
        val title = titleObj?.getAsJsonArray("runs")?.let { runs ->
            buildString {
                for (k in 0 until runs.size()) {
                    append(runs.get(k)?.asJsonObject?.get("text")?.asString ?: "")
                }
            }.trim().takeIf { it.isNotBlank() }
        } ?: titleObj?.get("simpleText")?.asString ?: "Unknown Title"

        // Artist / Channel & Navigation Endpoint
        val ownerRuns = v.getAsJsonObject("ownerText")?.getAsJsonArray("runs")
            ?: v.getAsJsonObject("longBylineText")?.getAsJsonArray("runs")
            ?: v.getAsJsonObject("shortBylineText")?.getAsJsonArray("runs")
        val firstOwnerRun = ownerRuns?.takeIf { it.size() > 0 }?.get(0)?.asJsonObject
        val artist = firstOwnerRun?.get("text")?.asString?.takeIf { it.isNotBlank() } ?: fallbackArtist

        val browseEndpoint = firstOwnerRun
            ?.getAsJsonObject("navigationEndpoint")
            ?.getAsJsonObject("browseEndpoint")
        val channelId = browseEndpoint?.get("browseId")?.asString?.takeIf { it.isNotBlank() }
            ?: fallbackChannelId
        val channelUrl = browseEndpoint?.get("canonicalBaseUrl")?.asString?.takeIf { it.isNotBlank() }
            ?: firstOwnerRun?.getAsJsonObject("navigationEndpoint")
                ?.getAsJsonObject("commandMetadata")
                ?.getAsJsonObject("webCommandMetadata")
                ?.get("url")?.asString?.takeIf { it.isNotBlank() }
            ?: fallbackChannelUrl

        // Duration (also checks thumbnailOverlays if lengthText is missing in gridVideoRenderer)
        var durationStr = v.getAsJsonObject("lengthText")?.get("simpleText")?.asString
        if (durationStr.isNullOrBlank()) {
            val overlays = v.getAsJsonArray("thumbnailOverlays")
            if (overlays != null) {
                for (i in 0 until overlays.size()) {
                    val timeStatus = overlays.get(i)?.asJsonObject?.getAsJsonObject("thumbnailOverlayTimeStatusRenderer")
                    val text = timeStatus?.getAsJsonObject("text")?.get("simpleText")?.asString
                    if (!text.isNullOrBlank()) {
                        durationStr = text
                        break
                    }
                }
            }
        }
        val cleanDuration = normalizeDurationText(durationStr)
        val durationSec = parseDurationToSeconds(cleanDuration)

        val thumbUrl = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"

        return Song(
            id = videoId,
            title = title,
            artist = artist,
            duration = cleanDuration,
            durationSeconds = durationSec,
            thumbnailUrl = thumbUrl,
            isDownloaded = false,
            channelId = channelId,
            channelUrl = channelUrl
        )
    }

    private fun parseDurationToSeconds(durationStr: String): Long {
        try {
            val normalized = durationStr.replace('.', ':')
            val parts = normalized.split(":")
            return when (parts.size) {
                1 -> parts[0].toLongOrNull() ?: 0L
                2 -> (parts[0].toLongOrNull() ?: 0L) * 60 + (parts[1].toLongOrNull() ?: 0L)
                3 -> (parts[0].toLongOrNull() ?: 0L) * 3600 + (parts[1].toLongOrNull() ?: 0L) * 60 + (parts[2].toLongOrNull() ?: 0L)
                else -> 0L
            }
        } catch (_: Exception) {
            return 0L
        }
    }
}
