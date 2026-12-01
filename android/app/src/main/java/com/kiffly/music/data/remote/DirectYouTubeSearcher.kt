package com.kiffly.music.data.remote

import android.util.Log
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.kiffly.music.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern

object DirectYouTubeSearcher {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    private val YT_INITIAL_DATA_PATTERN = Pattern.compile("var ytInitialData = (\\{.*?\\});</script>", Pattern.DOTALL)
    private val CHANNEL_ID_PATTERN = Pattern.compile("\"channelId\"\\s*:\\s*\"(UC[a-zA-Z0-9_-]{20,})\"")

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
     * Fetches songs/videos uploaded to a YouTube channel so the user can browse and play all channel music.
     */
    suspend fun fetchChannelSongs(
        channelName: String,
        channelId: String = "",
        channelUrl: String = "",
        sourceVideoId: String = ""
    ): List<Song> = withContext(Dispatchers.IO) {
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

            val results = mutableListOf<Song>()
            val seenIds = mutableSetOf<String>()

            for (targetUrl in candidateUrls) {
                val html = fetchHtml(targetUrl) ?: continue
                val jsonRoot = extractInitialData(html) ?: continue
                collectVideoRenderersRecursively(
                    element = jsonRoot,
                    fallbackArtist = channelName.ifBlank { "Channel YouTube" },
                    fallbackChannelId = resolvedId,
                    fallbackChannelUrl = resolvedUrl,
                    seenIds = seenIds,
                    out = results
                )
                if (results.isNotEmpty()) break
            }

            if (results.isNotEmpty()) {
                return@withContext results
            }

            // Fallback: search by channel name and prioritize matching channel results
            if (channelName.isNotBlank()) {
                val searchFallback = search(channelName)
                val exactMatches = searchFallback.filter {
                    it.artist.equals(channelName, ignoreCase = true) ||
                        (resolvedId.isNotBlank() && it.channelId == resolvedId)
                }
                return@withContext if (exactMatches.isNotEmpty()) exactMatches else searchFallback
            }

            emptyList()
        } catch (e: Exception) {
            Log.e("DirectYTSearcher", "Channel fetch failed: ${e.message}", e)
            emptyList()
        }
    }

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

    private fun extractInitialData(html: String): JsonObject? {
        val matcher = YT_INITIAL_DATA_PATTERN.matcher(html)
        if (!matcher.find()) return null
        val jsonString = matcher.group(1) ?: return null
        return runCatching {
            @Suppress("DEPRECATION")
            JsonParser().parse(jsonString).asJsonObject
        }.getOrNull()
    }

    private fun collectVideoRenderersRecursively(
        element: JsonElement?,
        fallbackArtist: String,
        fallbackChannelId: String,
        fallbackChannelUrl: String,
        seenIds: MutableSet<String>,
        out: MutableList<Song>
    ) {
        if (element == null || element.isJsonNull || out.size >= 60) return
        when {
            element.isJsonObject -> {
                val obj = element.asJsonObject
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
                        out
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
                        out
                    )
                }
            }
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
        val cleanDuration = durationStr?.trim()?.takeIf { it.isNotBlank() } ?: "00:00"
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
            val parts = durationStr.split(":")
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
