package com.kiffly.music.data.remote

import android.util.Log
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.kiffly.music.data.model.Song
import com.kiffly.music.data.model.YouTubeAccountProfile
import com.kiffly.music.data.model.YouTubeFeedPage
import com.kiffly.music.data.model.YouTubePlaylist
import com.kiffly.music.data.model.YouTubePlaylistDetailPage
import com.kiffly.music.data.model.YouTubePlaylistSong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern

class YouTubeAccountService(
    private val authManager: YouTubeAuthManager
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    companion object {
        private const val TAG = "YouTubeAccountService"
        private const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
        private const val DEFAULT_CLIENT_VERSION = "2.20241201.00.00"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        private val INNERTUBE_API_KEY_PATTERN = Pattern.compile("\"INNERTUBE_API_KEY\"\\s*:\\s*\"([^\"]+)\"")
        private val INNERTUBE_CLIENT_VER_PATTERN = Pattern.compile("\"INNERTUBE_CLIENT_VERSION\"\\s*:\\s*\"([^\"]+)\"")
        private val VISITOR_DATA_PATTERN = Pattern.compile("\"VISITOR_DATA\"\\s*:\\s*\"([^\"]+)\"")
        private val SESSION_INDEX_PATTERN = Pattern.compile("\"SESSION_INDEX\"\\s*:\\s*\"?([0-9]+)\"?")
        private val DELEGATED_SESSION_PATTERN = Pattern.compile("\"DELEGATED_SESSION_ID\"\\s*:\\s*\"([^\"]+)\"")
        private val YT_INITIAL_DATA_PATTERN = Pattern.compile("var ytInitialData = (\\{.*?\\});</script>", Pattern.DOTALL)

        internal fun parseInnertubeConfig(html: String): SessionConfig {
            return SessionConfig(
                apiKey = extractPatternGroup(INNERTUBE_API_KEY_PATTERN, html).orEmpty(),
                clientVersion = extractPatternGroup(INNERTUBE_CLIENT_VER_PATTERN, html).orEmpty()
                    .ifBlank { DEFAULT_CLIENT_VERSION },
                visitorData = extractPatternGroup(VISITOR_DATA_PATTERN, html).orEmpty(),
                authUser = extractPatternGroup(SESSION_INDEX_PATTERN, html).orEmpty().ifBlank { "0" },
                delegatedSessionId = extractPatternGroup(DELEGATED_SESSION_PATTERN, html).orEmpty()
            )
        }

        internal fun parseAccountProfileJson(
            jsonRoot: JsonObject,
            config: SessionConfig = SessionConfig()
        ): YouTubeAccountProfile? {
            val header = findObjectByKey(jsonRoot, "activeAccountHeaderRenderer") ?: return null
            val name = extractText(header.get("accountName")).ifBlank { "Akun YouTube" }
            val handle = extractText(header.get("channelHandle"))
                .ifBlank { extractText(header.get("accountHandle")) }
            val email = extractText(header.get("email"))
            val avatarUrl = extractLargestThumbnail(header.getAsJsonObject("accountPhoto"))

            return YouTubeAccountProfile(
                name = name,
                handle = handle,
                email = email,
                avatarUrl = avatarUrl,
                apiKey = config.apiKey,
                clientVersion = config.clientVersion,
                visitorData = config.visitorData,
                authUser = config.authUser,
                delegatedSessionId = config.delegatedSessionId
            )
        }

        internal fun parseVideoFeedJson(
            jsonRoot: JsonObject,
            apiKey: String = "",
            clientVersion: String = DEFAULT_CLIENT_VERSION,
            isPersonalized: Boolean = true,
            isMusicOnly: Boolean = false,
            feedSource: String = "youtube_home"
        ): YouTubeFeedPage {
            val songs = mutableListOf<Song>()
            val seenIds = mutableSetOf<String>()
            collectVideosRecursively(jsonRoot, seenIds, songs, maxItems = 80)
            val nextToken = extractLastContinuationToken(jsonRoot)
            return YouTubeFeedPage(
                songs = songs,
                nextContinuationToken = nextToken,
                apiKey = apiKey.ifBlank { null },
                clientVersion = clientVersion.ifBlank { DEFAULT_CLIENT_VERSION },
                isPersonalized = isPersonalized,
                isMusicOnly = isMusicOnly,
                feedSource = feedSource
            )
        }

        internal fun extractMusicChipContinuationToken(jsonRoot: JsonObject): String? {
            var token: String? = null
            fun walk(el: JsonElement?) {
                if (token != null || el == null || el.isJsonNull) return
                when {
                    el.isJsonObject -> {
                        val obj = el.asJsonObject
                        if (obj.has("chipCloudChipRenderer") && obj.get("chipCloudChipRenderer").isJsonObject) {
                            val chip = obj.getAsJsonObject("chipCloudChipRenderer")
                            val label = extractText(chip.get("text")).trim()
                            if (label.equals("Musik", ignoreCase = true) || label.equals("Music", ignoreCase = true)) {
                                val candidate = chip.getAsJsonObject("navigationEndpoint")
                                    ?.getAsJsonObject("continuationCommand")
                                    ?.get("token")?.asString?.trim()
                                    ?: chip.getAsJsonObject("navigationEndpoint")
                                        ?.getAsJsonObject("continuationEndpoint")
                                        ?.getAsJsonObject("continuationCommand")
                                        ?.get("token")?.asString?.trim()
                                if (!candidate.isNullOrBlank()) {
                                    token = candidate
                                    return
                                }
                            }
                        }
                        for (entry in obj.entrySet()) {
                            walk(entry.value)
                            if (token != null) return
                        }
                    }
                    el.isJsonArray -> {
                        val arr = el.asJsonArray
                        for (i in 0 until arr.size()) {
                            walk(arr.get(i))
                            if (token != null) return
                        }
                    }
                }
            }
            walk(jsonRoot)
            return token
        }

        internal fun parseMusicHomeJson(
            jsonRoot: JsonObject,
            apiKey: String = "",
            clientVersion: String = "1.20241201.01.00"
        ): YouTubeFeedPage {
            val songs = mutableListOf<Song>()
            val seenIds = mutableSetOf<String>()
            collectMusicItemsRecursively(jsonRoot, seenIds, songs, maxItems = 80)
            val nextToken = extractMusicContinuationToken(jsonRoot)
            return YouTubeFeedPage(
                songs = songs,
                nextContinuationToken = nextToken,
                apiKey = apiKey.ifBlank { null },
                clientVersion = clientVersion.ifBlank { "1.20241201.01.00" },
                isPersonalized = true,
                isMusicOnly = true,
                feedSource = "youtube_music"
            )
        }

        private fun collectMusicItemsRecursively(
            element: JsonElement?,
            seenIds: MutableSet<String>,
            out: MutableList<Song>,
            maxItems: Int = 80
        ) {
            if (element == null || element.isJsonNull || out.size >= maxItems) return
            when {
                element.isJsonObject -> {
                    val obj = element.asJsonObject
                    if (obj.has("musicResponsiveListItemRenderer") && obj.get("musicResponsiveListItemRenderer").isJsonObject) {
                        parseMusicResponsiveListItem(obj.getAsJsonObject("musicResponsiveListItemRenderer"))?.let { song ->
                            if (seenIds.add(song.id)) out.add(song)
                        }
                        return
                    }
                    if (obj.has("musicTwoRowItemRenderer") && obj.get("musicTwoRowItemRenderer").isJsonObject) {
                        parseMusicTwoRowItem(obj.getAsJsonObject("musicTwoRowItemRenderer"))?.let { song ->
                            if (seenIds.add(song.id)) out.add(song)
                        }
                        return
                    }
                    for (entry in obj.entrySet()) {
                        collectMusicItemsRecursively(entry.value, seenIds, out, maxItems)
                        if (out.size >= maxItems) return
                    }
                }
                element.isJsonArray -> {
                    val arr = elArray(element)
                    for (i in 0 until arr.size()) {
                        collectMusicItemsRecursively(arr.get(i), seenIds, out, maxItems)
                        if (out.size >= maxItems) return
                    }
                }
            }
        }

        private fun elArray(element: JsonElement): JsonArray = element.asJsonArray

        private fun parseMusicResponsiveListItem(item: JsonObject): Song? {
            val videoId = item.getAsJsonObject("playlistItemData")?.get("videoId")?.asString?.trim()
                ?.takeIf { it.length == 11 }
                ?: item.getAsJsonObject("overlay")
                    ?.getAsJsonObject("musicItemThumbnailOverlayRenderer")
                    ?.getAsJsonObject("content")
                    ?.getAsJsonObject("musicPlayButtonRenderer")
                    ?.getAsJsonObject("playNavigationEndpoint")
                    ?.getAsJsonObject("watchEndpoint")
                    ?.get("videoId")?.asString?.trim()?.takeIf { it.length == 11 }
                ?: return null

            val flexCols = item.getAsJsonArray("flexColumns") ?: return null
            val title = flexCols.takeIf { it.size() > 0 }
                ?.get(0)?.asJsonObject
                ?.getAsJsonObject("musicResponsiveListItemFlexColumnRenderer")
                ?.getAsJsonObject("text")?.let { extractText(it) }
                ?.takeIf { it.isNotBlank() } ?: return null

            val metaRuns = flexCols.takeIf { it.size() > 1 }
                ?.get(1)?.asJsonObject
                ?.getAsJsonObject("musicResponsiveListItemFlexColumnRenderer")
                ?.getAsJsonObject("text")
                ?.getAsJsonArray("runs")

            var artist = "YouTube Music"
            var durationRaw: String? = null
            if (metaRuns != null) {
                for (i in 0 until metaRuns.size()) {
                    val txt = metaRuns.get(i)?.asJsonObject?.get("text")?.asString?.trim().orEmpty()
                    if (txt.isBlank() || txt == "•" || txt == "·") continue
                    if (txt.matches(Regex("^\\d{1,2}:\\d{2}(:\\d{2})?$"))) {
                        durationRaw = txt
                    } else if (artist == "YouTube Music" &&
                        !txt.equals("Lagu", ignoreCase = true) &&
                        !txt.equals("Song", ignoreCase = true) &&
                        !txt.equals("Video", ignoreCase = true) &&
                        !txt.contains("ditonton", ignoreCase = true) &&
                        !txt.contains("plays", ignoreCase = true) &&
                        !txt.contains("putar", ignoreCase = true) &&
                        !txt.contains("views", ignoreCase = true)
                    ) {
                        artist = txt
                    }
                }
            }

            // Also check fixedColumns for duration
            if (durationRaw.isNullOrBlank()) {
                val fixedCols = item.getAsJsonArray("fixedColumns")
                val fixedText = fixedCols?.takeIf { it.size() > 0 }
                    ?.get(0)?.asJsonObject
                    ?.getAsJsonObject("musicResponsiveListItemFixedColumnRenderer")
                    ?.getAsJsonObject("text")?.let { extractText(it) }
                    ?.trim()
                if (!fixedText.isNullOrBlank() && fixedText.matches(Regex("^\\d{1,2}:\\d{2}(:\\d{2})?$"))) {
                    durationRaw = fixedText
                }
            }

            val cleanDuration = normalizeDurationText(durationRaw)
            return Song(
                id = videoId,
                title = title,
                artist = artist,
                duration = cleanDuration,
                durationSeconds = parseDurationToSeconds(cleanDuration),
                thumbnailUrl = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg",
                isDownloaded = false
            )
        }

        private fun parseMusicTwoRowItem(item: JsonObject): Song? {
            // Only keep directly playable music video/song items (skip albums/playlists without watchEndpoint)
            val watchEndpoint = item.getAsJsonObject("navigationEndpoint")
                ?.getAsJsonObject("watchEndpoint")
                ?: item.getAsJsonObject("thumbnailOverlay")
                    ?.getAsJsonObject("musicItemThumbnailOverlayRenderer")
                    ?.getAsJsonObject("content")
                    ?.getAsJsonObject("musicPlayButtonRenderer")
                    ?.getAsJsonObject("playNavigationEndpoint")
                    ?.getAsJsonObject("watchEndpoint")
            val videoId = watchEndpoint?.get("videoId")?.asString?.trim()
                ?.takeIf { it.length == 11 } ?: return null

            val title = extractText(item.get("title")).takeIf { it.isNotBlank() } ?: return null
            val subtitleRuns = item.getAsJsonObject("subtitle")?.getAsJsonArray("runs")
            var artist = "YouTube Music"
            if (subtitleRuns != null) {
                for (i in 0 until subtitleRuns.size()) {
                    val txt = subtitleRuns.get(i)?.asJsonObject?.get("text")?.asString?.trim().orEmpty()
                    if (txt.isBlank() || txt == "•" || txt == "·") continue
                    if (!txt.equals("Lagu", ignoreCase = true) &&
                        !txt.equals("Song", ignoreCase = true) &&
                        !txt.equals("Video", ignoreCase = true) &&
                        !txt.contains("ditonton", ignoreCase = true) &&
                        !txt.contains("views", ignoreCase = true) &&
                        !txt.contains("plays", ignoreCase = true)
                    ) {
                        artist = txt
                        break
                    }
                }
            }

            val thumb = extractLargestThumbnail(
                item.getAsJsonObject("thumbnailRenderer")
                    ?.getAsJsonObject("musicThumbnailRenderer")
                    ?.getAsJsonObject("thumbnail")
            ).ifBlank { "https://i.ytimg.com/vi/$videoId/hqdefault.jpg" }

            return Song(
                id = videoId,
                title = title,
                artist = artist,
                duration = "00:00",
                durationSeconds = 0L,
                thumbnailUrl = thumb,
                isDownloaded = false
            )
        }

        private fun extractMusicContinuationToken(jsonRoot: JsonObject): String? {
            val sectionList = findObjectByKey(jsonRoot, "sectionListRenderer")
            val continuations = sectionList?.getAsJsonArray("continuations")
            if (continuations != null && continuations.size() > 0) {
                val token = continuations.get(0)?.asJsonObject
                    ?.getAsJsonObject("nextContinuationData")
                    ?.get("continuation")?.asString?.trim()
                if (!token.isNullOrBlank()) return token
            }
            return extractLastContinuationToken(jsonRoot)
        }

        internal fun parsePlaylistsJson(jsonRoot: JsonObject): List<YouTubePlaylist> {
            val playlists = mutableListOf<YouTubePlaylist>()
            val seenIds = mutableSetOf<String>()
            collectPlaylistsRecursively(jsonRoot, seenIds, playlists)
            return playlists.sortedWith(
                compareByDescending<YouTubePlaylist> { it.isSystemPlaylist }
                    .thenBy {
                        when (it.id) {
                            "WL" -> 0
                            "LL" -> 1
                            else -> 2
                        }
                    }
            )
        }

        internal fun parsePlaylistDetailJson(
            jsonRoot: JsonObject,
            playlistId: String,
            fallbackTitle: String = "Playlist YouTube",
            apiKey: String = "",
            clientVersion: String = DEFAULT_CLIENT_VERSION
        ): YouTubePlaylistDetailPage {
            val normalizedId = YouTubeAuthUtils.normalizePlaylistId(playlistId)
            val isSystem = normalizedId == "WL" || normalizedId == "LL"

            val pageHeader = findObjectByKey(jsonRoot, "pageHeaderViewModel")
            val legacyHeader = findObjectByKey(jsonRoot, "playlistHeaderRenderer")
            val metadataRenderer = findObjectByKey(jsonRoot, "playlistMetadataRenderer")

            val title = metadataRenderer?.get("title")?.asString?.trim()?.takeIf { it.isNotBlank() }
                ?: extractText(legacyHeader?.get("title")).takeIf { it.isNotBlank() }
                ?: extractText(pageHeader?.getAsJsonObject("title")?.getAsJsonObject("dynamicTextViewModel")?.get("text"))
                    .takeIf { it.isNotBlank() }
                ?: fallbackTitle

            val description = metadataRenderer?.get("description")?.asString?.trim()
                ?: extractText(legacyHeader?.get("descriptionText"))

            val author = extractText(legacyHeader?.get("ownerText"))
                .ifBlank { extractText(legacyHeader?.get("subtitle")) }

            val privacyRaw = legacyHeader?.get("privacy")?.asString
                ?: extractPrivacyFromHeader(jsonRoot)
            val privacyStatus = YouTubeAuthUtils.sanitizePrivacyStatus(privacyRaw)

            val isEditable = if (isSystem) {
                true
            } else {
                legacyHeader?.get("isEditable")?.asBoolean ?: true
            }

            val items = mutableListOf<YouTubePlaylistSong>()
            val seenKeys = mutableSetOf<String>()
            collectPlaylistItemsRecursively(jsonRoot, seenKeys, items)
            val nextToken = extractLastContinuationToken(jsonRoot)

            return YouTubePlaylistDetailPage(
                playlistId = normalizedId,
                title = title,
                description = description,
                author = author,
                privacyStatus = privacyStatus,
                isEditable = isEditable,
                items = items,
                nextContinuationToken = nextToken,
                apiKey = apiKey.ifBlank { null },
                clientVersion = clientVersion.ifBlank { DEFAULT_CLIENT_VERSION }
            )
        }

        private fun extractPrivacyFromHeader(jsonRoot: JsonObject): String? {
            val legacy = findObjectByKey(jsonRoot, "playlistHeaderRenderer")
            val privacyBadge = findObjectByKey(legacy, "privacyBadgeRenderer")
            val iconType = privacyBadge?.getAsJsonObject("icon")?.get("iconType")?.asString
            if (!iconType.isNullOrBlank()) {
                return when {
                    iconType.contains("LOCK", ignoreCase = true) -> "PRIVATE"
                    iconType.contains("UNLISTED", ignoreCase = true) ||
                        iconType.contains("LINK", ignoreCase = true) -> "UNLISTED"
                    iconType.contains("PUBLIC", ignoreCase = true) -> "PUBLIC"
                    else -> null
                }
            }
            val metadataText = findObjectByKey(jsonRoot, "pageHeaderViewModel")
                ?.toString()
                .orEmpty()
            return when {
                metadataText.contains("Tidak publik", ignoreCase = true) ||
                    metadataText.contains("Unlisted", ignoreCase = true) -> "UNLISTED"
                metadataText.contains("Publik", ignoreCase = true) ||
                    metadataText.contains("Public", ignoreCase = true) -> "PUBLIC"
                metadataText.contains("Pribadi", ignoreCase = true) ||
                    metadataText.contains("Private", ignoreCase = true) -> "PRIVATE"
                else -> null
            }
        }

        private fun collectPlaylistsRecursively(
            element: JsonElement?,
            seenIds: MutableSet<String>,
            out: MutableList<YouTubePlaylist>
        ) {
            if (element == null || element.isJsonNull || out.size >= 200) return
            when {
                element.isJsonObject -> {
                    val obj = element.asJsonObject
                    if (obj.has("lockupViewModel")) {
                        val pl = parsePlaylistLockup(obj.getAsJsonObject("lockupViewModel"))
                        if (pl != null && seenIds.add(pl.id)) {
                            out.add(pl)
                        }
                        return
                    }
                    val renderer = when {
                        obj.has("gridPlaylistRenderer") -> obj.getAsJsonObject("gridPlaylistRenderer")
                        obj.has("playlistRenderer") -> obj.getAsJsonObject("playlistRenderer")
                        obj.has("compactPlaylistRenderer") -> obj.getAsJsonObject("compactPlaylistRenderer")
                        else -> null
                    }
                    if (renderer != null) {
                        val pl = parseLegacyPlaylistRenderer(renderer)
                        if (pl != null && seenIds.add(pl.id)) {
                            out.add(pl)
                        }
                        return
                    }
                    for (entry in obj.entrySet()) {
                        collectPlaylistsRecursively(entry.value, seenIds, out)
                    }
                }
                element.isJsonArray -> {
                    val arr = element.asJsonArray
                    for (i in 0 until arr.size()) {
                        collectPlaylistsRecursively(arr.get(i), seenIds, out)
                    }
                }
            }
        }

        private fun parsePlaylistLockup(lvm: JsonObject): YouTubePlaylist? {
            val contentType = lvm.get("contentType")?.asString.orEmpty()
            if (contentType != "LOCKUP_CONTENT_TYPE_PLAYLIST") return null

            val rawId = lvm.get("contentId")?.asString?.trim().orEmpty()
            val id = YouTubeAuthUtils.normalizePlaylistId(rawId)
            if (id.isBlank()) return null

            val lockupMeta = lvm.getAsJsonObject("metadata")?.getAsJsonObject("lockupMetadataViewModel")
            val title = lockupMeta?.getAsJsonObject("title")?.get("content")?.asString?.trim()
                ?.takeIf { it.isNotBlank() } ?: return null

            var privacy = "PRIVATE"
            var author = ""
            var countText = ""

            val rows = lockupMeta.getAsJsonObject("metadata")
                ?.getAsJsonObject("contentMetadataViewModel")
                ?.getAsJsonArray("metadataRows")
            if (rows != null) {
                for (i in 0 until rows.size()) {
                    val parts = rows.get(i)?.asJsonObject?.getAsJsonArray("metadataParts") ?: continue
                    for (j in 0 until parts.size()) {
                        val txt = parts.get(j)?.asJsonObject
                            ?.getAsJsonObject("text")?.get("content")?.asString?.trim().orEmpty()
                        if (txt.isBlank()) continue
                        when {
                            txt.equals("Pribadi", ignoreCase = true) || txt.equals("Private", ignoreCase = true) ->
                                privacy = "PRIVATE"
                            txt.equals("Publik", ignoreCase = true) || txt.equals("Public", ignoreCase = true) ->
                                privacy = "PUBLIC"
                            txt.equals("Tidak publik", ignoreCase = true) || txt.equals("Unlisted", ignoreCase = true) ->
                                privacy = "UNLISTED"
                            txt.contains("video", ignoreCase = true) || txt.contains("lagu", ignoreCase = true) ->
                                countText = txt
                            author.isBlank() && !txt.contains("diperbarui", ignoreCase = true) &&
                                !txt.contains("updated", ignoreCase = true) &&
                                !txt.contains("Lihat playlist", ignoreCase = true) &&
                                !txt.contains("View full playlist", ignoreCase = true) ->
                                author = txt
                        }
                    }
                }
            }

            // Thumbnail & badge count
            val contentImage = lvm.getAsJsonObject("contentImage")
            val thumbVm = contentImage?.getAsJsonObject("collectionThumbnailViewModel")
                ?.getAsJsonObject("primaryThumbnail")
                ?.getAsJsonObject("thumbnailViewModel")
                ?: contentImage?.getAsJsonObject("thumbnailViewModel")

            val thumbUrl = extractLargestThumbnailFromSources(
                thumbVm?.getAsJsonObject("image")?.getAsJsonArray("sources")
            )

            if (countText.isBlank()) {
                val overlays = thumbVm?.getAsJsonArray("overlays")
                if (overlays != null) {
                    for (i in 0 until overlays.size()) {
                        val badges = overlays.get(i)?.asJsonObject
                            ?.getAsJsonObject("thumbnailOverlayBadgeViewModel")
                            ?.getAsJsonArray("thumbnailBadges") ?: continue
                        for (j in 0 until badges.size()) {
                            val badgeText = badges.get(j)?.asJsonObject
                                ?.getAsJsonObject("thumbnailBadgeViewModel")
                                ?.get("text")?.asString?.trim().orEmpty()
                            if (badgeText.any { it.isDigit() }) {
                                countText = badgeText
                                break
                            }
                        }
                        if (countText.isNotBlank()) break
                    }
                }
            }

            val videoCount = extractFirstInt(countText)
            val isSystem = id == "WL" || id == "LL"

            return YouTubePlaylist(
                id = id,
                title = title,
                videoCountText = countText,
                videoCount = videoCount,
                thumbnailUrl = thumbUrl,
                privacyStatus = privacy,
                author = author,
                isEditable = !isSystem,
                isSystemPlaylist = isSystem
            )
        }

        private fun parseLegacyPlaylistRenderer(obj: JsonObject): YouTubePlaylist? {
            val rawId = obj.get("playlistId")?.asString?.trim().orEmpty()
            val id = YouTubeAuthUtils.normalizePlaylistId(rawId)
            if (id.isBlank()) return null

            val title = extractText(obj.get("title")).ifBlank { return null }
            val countText = extractText(obj.get("videoCountText"))
                .ifBlank { extractText(obj.get("videoCountShortText")) }
            val count = obj.get("videoCount")?.asString?.let { extractFirstInt(it) }
                ?: extractFirstInt(countText)
            val author = extractText(obj.get("shortBylineText"))
                .ifBlank { extractText(obj.get("longBylineText")) }

            var thumbUrl = extractLargestThumbnail(obj.getAsJsonObject("thumbnail"))
            if (thumbUrl.isBlank()) {
                val thumbsArr = obj.getAsJsonArray("thumbnails")
                if (thumbsArr != null && thumbsArr.size() > 0) {
                    thumbUrl = extractLargestThumbnail(thumbsArr.get(0)?.asJsonObject)
                }
            }

            val isSystem = id == "WL" || id == "LL"
            val privacy = when {
                author.contains("Pribadi", ignoreCase = true) || author.contains("Private", ignoreCase = true) -> "PRIVATE"
                author.contains("Tidak publik", ignoreCase = true) || author.contains("Unlisted", ignoreCase = true) -> "UNLISTED"
                else -> "PRIVATE"
            }

            return YouTubePlaylist(
                id = id,
                title = title,
                videoCountText = countText.ifBlank { if (count > 0) "$count video" else "" },
                videoCount = count,
                thumbnailUrl = thumbUrl,
                privacyStatus = privacy,
                author = author,
                isEditable = !isSystem,
                isSystemPlaylist = isSystem
            )
        }

        private fun collectPlaylistItemsRecursively(
            element: JsonElement?,
            seenKeys: MutableSet<String>,
            out: MutableList<YouTubePlaylistSong>
        ) {
            if (element == null || element.isJsonNull || out.size >= 300) return
            when {
                element.isJsonObject -> {
                    val obj = element.asJsonObject
                    if (obj.has("playlistVideoRenderer")) {
                        val pv = obj.getAsJsonObject("playlistVideoRenderer")
                        val videoId = pv.get("videoId")?.asString?.trim()
                        if (!videoId.isNullOrBlank()) {
                            val setVideoId = pv.get("setVideoId")?.asString?.trim()?.takeIf { it.isNotBlank() }
                            val dedupeKey = setVideoId ?: videoId
                            if (seenKeys.add(dedupeKey)) {
                                parseVideoRenderer(pv)?.let { song ->
                                    out.add(YouTubePlaylistSong(song = song, setVideoId = setVideoId))
                                }
                            }
                        }
                        return
                    }
                    for (entry in obj.entrySet()) {
                        collectPlaylistItemsRecursively(entry.value, seenKeys, out)
                    }
                }
                element.isJsonArray -> {
                    val arr = element.asJsonArray
                    for (i in 0 until arr.size()) {
                        collectPlaylistItemsRecursively(arr.get(i), seenKeys, out)
                    }
                }
            }
        }

        private fun collectVideosRecursively(
            element: JsonElement?,
            seenIds: MutableSet<String>,
            out: MutableList<Song>,
            maxItems: Int = 100
        ) {
            if (element == null || element.isJsonNull || out.size >= maxItems) return
            when {
                element.isJsonObject -> {
                    val obj = element.asJsonObject
                    // Skip Shorts reel items & shelf ads so home feed focuses on watchable videos/music
                    if (obj.has("shortsLockupViewModel") || obj.has("reelItemRenderer")) return

                    if (obj.has("lockupViewModel")) {
                        val lvm = obj.getAsJsonObject("lockupViewModel")
                        parseVideoLockup(lvm)?.let { song ->
                            if (seenIds.add(song.id)) out.add(song)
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
                        parseVideoRenderer(renderer)?.let { song ->
                            if (seenIds.add(song.id)) out.add(song)
                        }
                        return
                    }

                    for (entry in obj.entrySet()) {
                        collectVideosRecursively(entry.value, seenIds, out, maxItems)
                    }
                }
                element.isJsonArray -> {
                    val arr = element.asJsonArray
                    for (i in 0 until arr.size()) {
                        collectVideosRecursively(arr.get(i), seenIds, out, maxItems)
                    }
                }
            }
        }

        private fun parseVideoLockup(lvm: JsonObject): Song? {
            val contentType = lvm.get("contentType")?.asString.orEmpty()
            if (contentType.isNotBlank() && contentType != "LOCKUP_CONTENT_TYPE_VIDEO") return null
            val videoId = lvm.get("contentId")?.asString?.trim() ?: return null
            if (videoId.length != 11) return null

            val lockupMeta = lvm.getAsJsonObject("metadata")?.getAsJsonObject("lockupMetadataViewModel")
            val title = lockupMeta?.getAsJsonObject("title")?.get("content")?.asString?.trim()
                ?.takeIf { it.isNotBlank() } ?: return null

            var artist = "YouTube"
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
                !candidate.contains("views", ignoreCase = true)
            ) {
                artist = candidate
            }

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
                        val text = badges.get(j)?.asJsonObject
                            ?.getAsJsonObject("thumbnailBadgeViewModel")
                            ?.get("text")?.asString?.trim()
                        if (!text.isNullOrBlank() && text.any { it.isDigit() }) {
                            durationRaw = text
                            break
                        }
                    }
                    if (durationRaw != null) break
                }
            }
            val cleanDuration = normalizeDurationText(durationRaw)
            return Song(
                id = videoId,
                title = title,
                artist = artist,
                duration = cleanDuration,
                durationSeconds = parseDurationToSeconds(cleanDuration),
                thumbnailUrl = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg",
                isDownloaded = false
            )
        }

        private fun parseVideoRenderer(v: JsonObject): Song? {
            val videoId = v.get("videoId")?.asString?.trim()?.takeIf { it.isNotBlank() } ?: return null
            val title = extractText(v.get("title")).ifBlank { "Unknown Title" }

            val ownerRuns = v.getAsJsonObject("ownerText")?.getAsJsonArray("runs")
                ?: v.getAsJsonObject("longBylineText")?.getAsJsonArray("runs")
                ?: v.getAsJsonObject("shortBylineText")?.getAsJsonArray("runs")
            val firstOwnerRun = ownerRuns?.takeIf { it.size() > 0 }?.get(0)?.asJsonObject
            val artist = firstOwnerRun?.get("text")?.asString?.takeIf { it.isNotBlank() } ?: "YouTube"

            val browseEndpoint = firstOwnerRun
                ?.getAsJsonObject("navigationEndpoint")
                ?.getAsJsonObject("browseEndpoint")
            val channelId = browseEndpoint?.get("browseId")?.asString.orEmpty()
            val channelUrl = browseEndpoint?.get("canonicalBaseUrl")?.asString
                ?: firstOwnerRun?.getAsJsonObject("navigationEndpoint")
                    ?.getAsJsonObject("commandMetadata")
                    ?.getAsJsonObject("webCommandMetadata")
                    ?.get("url")?.asString.orEmpty()

            var durationStr = extractText(v.get("lengthText")).takeIf { it.isNotBlank() }
            if (durationStr.isNullOrBlank()) {
                val lenSec = v.get("lengthSeconds")?.asString?.toLongOrNull()
                if (lenSec != null && lenSec > 0L) {
                    val h = lenSec / 3600
                    val m = (lenSec % 3600) / 60
                    val s = lenSec % 60
                    durationStr = if (h > 0) String.format("%d:%02d:%02d", h, m, s) else String.format("%02d:%02d", m, s)
                }
            }
            if (durationStr.isNullOrBlank()) {
                val overlays = v.getAsJsonArray("thumbnailOverlays")
                if (overlays != null) {
                    for (i in 0 until overlays.size()) {
                        val txt = overlays.get(i)?.asJsonObject
                            ?.getAsJsonObject("thumbnailOverlayTimeStatusRenderer")
                            ?.getAsJsonObject("text")?.let { extractText(it) }
                        if (!txt.isNullOrBlank()) {
                            durationStr = txt
                            break
                        }
                    }
                }
            }
            val cleanDuration = normalizeDurationText(durationStr)
            return Song(
                id = videoId,
                title = title,
                artist = artist,
                duration = cleanDuration,
                durationSeconds = parseDurationToSeconds(cleanDuration),
                thumbnailUrl = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg",
                isDownloaded = false,
                channelId = channelId,
                channelUrl = channelUrl
            )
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

        private fun findObjectByKey(element: JsonElement?, targetKey: String): JsonObject? {
            if (element == null || element.isJsonNull) return null
            when {
                element.isJsonObject -> {
                    val obj = element.asJsonObject
                    if (obj.has(targetKey) && obj.get(targetKey).isJsonObject) {
                        return obj.getAsJsonObject(targetKey)
                    }
                    for (entry in obj.entrySet()) {
                        val found = findObjectByKey(entry.value, targetKey)
                        if (found != null) return found
                    }
                }
                element.isJsonArray -> {
                    val arr = element.asJsonArray
                    for (i in 0 until arr.size()) {
                        val found = findObjectByKey(arr.get(i), targetKey)
                        if (found != null) return found
                    }
                }
            }
            return null
        }

        private fun extractText(el: JsonElement?): String {
            if (el == null || el.isJsonNull) return ""
            if (el.isJsonPrimitive) return el.asString.trim()
            if (!el.isJsonObject) return ""
            val obj = el.asJsonObject
            obj.get("simpleText")?.takeIf { it.isJsonPrimitive }?.asString?.trim()?.let {
                if (it.isNotEmpty()) return it
            }
            obj.get("content")?.takeIf { it.isJsonPrimitive }?.asString?.trim()?.let {
                if (it.isNotEmpty()) return it
            }
            val runs = obj.getAsJsonArray("runs") ?: return ""
            return buildString {
                for (i in 0 until runs.size()) {
                    append(runs.get(i)?.asJsonObject?.get("text")?.asString.orEmpty())
                }
            }.trim()
        }

        private fun extractLargestThumbnail(thumbnailObj: JsonObject?): String {
            return extractLargestThumbnailFromSources(thumbnailObj?.getAsJsonArray("thumbnails"))
        }

        private fun extractLargestThumbnailFromSources(arr: JsonArray?): String {
            if (arr == null || arr.size() == 0) return ""
            var bestUrl = ""
            var bestWidth = -1
            for (i in 0 until arr.size()) {
                val item = arr.get(i)?.asJsonObject ?: continue
                val url = item.get("url")?.asString?.trim().orEmpty()
                if (url.isBlank()) continue
                val width = item.get("width")?.asInt ?: 0
                if (width >= bestWidth) {
                    bestWidth = width
                    bestUrl = url
                }
            }
            return when {
                bestUrl.startsWith("//") -> "https:$bestUrl"
                else -> bestUrl
            }
        }

        private fun extractPatternGroup(pattern: Pattern, input: String): String? {
            val m = pattern.matcher(input)
            return if (m.find()) m.group(1)?.takeIf { it.isNotBlank() } else null
        }

        private fun extractFirstInt(text: String): Int {
            val digits = Regex("[0-9.,]+").find(text)?.value ?: return 0
            return digits.replace(".", "").replace(",", "").toIntOrNull() ?: 0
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

        private fun parseDurationToSeconds(durationStr: String): Long {
            return try {
                val parts = durationStr.replace('.', ':').split(":")
                when (parts.size) {
                    1 -> parts[0].toLongOrNull() ?: 0L
                    2 -> (parts[0].toLongOrNull() ?: 0L) * 60 + (parts[1].toLongOrNull() ?: 0L)
                    3 -> (parts[0].toLongOrNull() ?: 0L) * 3600 + (parts[1].toLongOrNull() ?: 0L) * 60 + (parts[2].toLongOrNull() ?: 0L)
                    else -> 0L
                }
            } catch (_: Exception) {
                0L
            }
        }
    }

    internal data class SessionConfig(
        val apiKey: String = "",
        val clientVersion: String = DEFAULT_CLIENT_VERSION,
        val visitorData: String = "",
        val authUser: String = "0",
        val delegatedSessionId: String = ""
    )

    private suspend fun ensureSessionConfig(cookieHeaderOverride: String? = null): SessionConfig =
        withContext(Dispatchers.IO) {
            val cachedKey = authManager.getCachedApiKey()
            val cachedVer = authManager.getCachedClientVersion()
            val cachedVisitor = authManager.getCachedVisitorData()
            val cachedAuthUser = authManager.getCachedAuthUser()
            val cachedDelegated = authManager.getCachedDelegatedSessionId()

            if (cookieHeaderOverride == null && cachedKey.isNotBlank()) {
                return@withContext SessionConfig(
                    apiKey = cachedKey,
                    clientVersion = cachedVer,
                    visitorData = cachedVisitor,
                    authUser = cachedAuthUser,
                    delegatedSessionId = cachedDelegated
                )
            }

            val html = fetchAuthenticatedHtml("https://www.youtube.com/", cookieHeaderOverride)
            if (!html.isNullOrBlank()) {
                val parsed = parseInnertubeConfig(html)
                if (parsed.apiKey.isNotBlank()) {
                    if (cookieHeaderOverride == null) {
                        authManager.updateSessionConfig(
                            apiKey = parsed.apiKey,
                            clientVersion = parsed.clientVersion,
                            visitorData = parsed.visitorData,
                            authUser = parsed.authUser,
                            delegatedSessionId = parsed.delegatedSessionId
                        )
                    }
                    return@withContext parsed
                }
            }

            SessionConfig(
                apiKey = cachedKey,
                clientVersion = cachedVer,
                visitorData = cachedVisitor,
                authUser = cachedAuthUser,
                delegatedSessionId = cachedDelegated
            )
        }

    private fun buildContextJson(config: SessionConfig): JsonObject {
        val clientObj = JsonObject().apply {
            addProperty("clientName", "WEB")
            addProperty("clientVersion", config.clientVersion.ifBlank { DEFAULT_CLIENT_VERSION })
            addProperty("hl", "id")
            addProperty("gl", "ID")
            if (config.visitorData.isNotBlank()) {
                addProperty("visitorData", config.visitorData)
            }
        }
        val userObj = JsonObject().apply {
            addProperty("lockedSafetyMode", false)
            if (config.delegatedSessionId.isNotBlank()) {
                addProperty("onBehalfOfUser", config.delegatedSessionId)
            }
        }
        return JsonObject().apply {
            add("client", clientObj)
            add("user", userObj)
        }
    }

    private fun fetchAuthenticatedHtml(url: String, cookieHeaderOverride: String? = null): String? {
        val cookie = cookieHeaderOverride ?: authManager.getCookieHeader()
        val reqBuilder = Request.Builder()
            .url(url)
            .header("User-Agent", DESKTOP_UA)
            .header("Accept-Language", "id-ID,id;q=0.9,en-US;q=0.8,en;q=0.7")
        if (cookie.isNotBlank()) {
            reqBuilder.header("Cookie", cookie)
        }
        return runCatching {
            client.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) null else resp.body?.string()
            }
        }.getOrNull()
    }

    private fun postInnertube(
        endpoint: String,
        bodyModifier: JsonObject.() -> Unit,
        config: SessionConfig,
        cookieHeaderOverride: String? = null
    ): Result<JsonObject> {
        val apiKey = config.apiKey
        if (apiKey.isBlank()) {
            return Result.failure(Exception("Konfigurasi sesi YouTube tidak tersedia. Silakan login ulang."))
        }
        val url = "https://www.youtube.com/youtubei/v1/$endpoint?key=$apiKey&prettyPrint=false"
        val payload = JsonObject().apply {
            add("context", buildContextJson(config))
            bodyModifier()
        }

        val reqBuilder = Request.Builder()
            .url(url)
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .header("User-Agent", DESKTOP_UA)
            .header("Content-Type", "application/json")
            .header("Accept-Language", "id-ID,id;q=0.9,en-US;q=0.8,en;q=0.7")

        authManager.buildAuthHeaders(cookieHeaderOverride).forEach { (k, v) ->
            reqBuilder.header(k, v)
        }

        return try {
            client.newCall(reqBuilder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    Log.w(TAG, "InnerTube $endpoint HTTP ${resp.code}")
                    val msg = when (resp.code) {
                        401, 403 -> "Sesi YouTube telah berakhir. Silakan login kembali di Pengaturan."
                        else -> "Permintaan ke YouTube gagal (HTTP ${resp.code})."
                    }
                    return Result.failure(Exception(msg))
                }
                @Suppress("DEPRECATION")
                val json = JsonParser().parse(raw).asJsonObject
                Result.success(json)
            }
        } catch (e: Exception) {
            Log.e(TAG, "InnerTube $endpoint failed: ${e.message}")
            Result.failure(Exception("Gagal terhubung ke YouTube. Periksa koneksi internet Anda."))
        }
    }

    suspend fun fetchAccountProfile(cookieHeaderOverride: String? = null): Result<YouTubeAccountProfile> =
        withContext(Dispatchers.IO) {
            val cookie = cookieHeaderOverride ?: authManager.getCookieHeader()
            if (!YouTubeAuthUtils.hasRequiredYouTubeAuthCookies(cookie)) {
                return@withContext Result.failure(Exception("Belum ada sesi login YouTube yang valid."))
            }

            // Always refresh config from YouTube homepage when syncing profile
            val html = fetchAuthenticatedHtml("https://www.youtube.com/", cookie)
            val config = if (!html.isNullOrBlank()) {
                parseInnertubeConfig(html)
            } else {
                ensureSessionConfig(cookie)
            }

            val apiResult = postInnertube(
                endpoint = "account/account_menu",
                bodyModifier = {},
                config = config,
                cookieHeaderOverride = cookie
            )

            apiResult.mapCatching { json ->
                parseAccountProfileJson(json, config)
                    ?: throw Exception("Tidak dapat membaca profil akun YouTube. Pastikan login berhasil.")
            }
        }

    private fun postYouTubeMusicInnertube(
        endpoint: String,
        bodyModifier: JsonObject.() -> Unit,
        config: SessionConfig,
        queryContinuation: String? = null
    ): Result<JsonObject> {
        val apiKey = config.apiKey
        if (apiKey.isBlank()) {
            return Result.failure(Exception("Konfigurasi sesi YouTube tidak tersedia."))
        }
        val musicOrigin = "https://music.youtube.com"
        val musicClientVersion = "1.20241201.01.00"
        val url = buildString {
            append("$musicOrigin/youtubei/v1/$endpoint?key=$apiKey&prettyPrint=false")
            if (!queryContinuation.isNullOrBlank()) {
                append("&ctoken=$queryContinuation&continuation=$queryContinuation&type=next")
            }
        }
        val payload = JsonObject().apply {
            val clientObj = JsonObject().apply {
                addProperty("clientName", "WEB_REMIX")
                addProperty("clientVersion", musicClientVersion)
                addProperty("hl", "id")
                addProperty("gl", "ID")
                if (config.visitorData.isNotBlank()) {
                    addProperty("visitorData", config.visitorData)
                }
            }
            val userObj = JsonObject().apply {
                addProperty("lockedSafetyMode", false)
                if (config.delegatedSessionId.isNotBlank()) {
                    addProperty("onBehalfOfUser", config.delegatedSessionId)
                }
            }
            add("context", JsonObject().apply {
                add("client", clientObj)
                add("user", userObj)
            })
            bodyModifier()
        }

        val reqBuilder = Request.Builder()
            .url(url)
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .header("User-Agent", DESKTOP_UA)
            .header("Content-Type", "application/json")
            .header("Accept-Language", "id-ID,id;q=0.9,en-US;q=0.8,en;q=0.7")

        authManager.buildAuthHeaders(origin = musicOrigin).forEach { (k, v) ->
            reqBuilder.header(k, v)
        }
        reqBuilder.header("X-YouTube-Client-Name", "67")
        reqBuilder.header("X-YouTube-Client-Version", musicClientVersion)

        return try {
            client.newCall(reqBuilder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    Log.w(TAG, "YouTube Music InnerTube $endpoint HTTP ${resp.code}")
                    return Result.failure(Exception("YouTube Music HTTP ${resp.code}"))
                }
                @Suppress("DEPRECATION")
                val json = JsonParser().parse(raw).asJsonObject
                Result.success(json)
            }
        } catch (e: Exception) {
            Log.e(TAG, "YouTube Music InnerTube $endpoint failed: ${e.message}")
            Result.failure(Exception("Gagal memuat rekomendasi YouTube Music."))
        }
    }

    suspend fun fetchMusicRecommendations(): Result<YouTubeFeedPage> = withContext(Dispatchers.IO) {
        if (!authManager.isLoggedIn()) {
            return@withContext Result.failure(Exception("Belum masuk ke akun YouTube."))
        }
        val config = ensureSessionConfig()

        // 1. Primary: personalized YouTube Music Home (FEmusic_home)
        val musicRes = postYouTubeMusicInnertube(
            endpoint = "browse",
            bodyModifier = { addProperty("browseId", "FEmusic_home") },
            config = config
        )
        musicRes.getOrNull()?.let { json ->
            val page = parseMusicHomeJson(jsonRoot = json, apiKey = config.apiKey)
            if (page.songs.isNotEmpty()) {
                return@withContext Result.success(page)
            }
        }

        // 2. Fallback: YouTube Home (FEwhat_to_watch) filtered by the "Musik" / "Music" chip
        val homeRes = postInnertube(
            endpoint = "browse",
            bodyModifier = { addProperty("browseId", "FEwhat_to_watch") },
            config = config
        )
        val musicChipToken = homeRes.getOrNull()?.let { extractMusicChipContinuationToken(it) }
        if (!musicChipToken.isNullOrBlank()) {
            val chipRes = postInnertube(
                endpoint = "browse",
                bodyModifier = { addProperty("continuation", musicChipToken) },
                config = config
            )
            chipRes.getOrNull()?.let { chipJson ->
                val page = parseVideoFeedJson(
                    jsonRoot = chipJson,
                    apiKey = config.apiKey,
                    clientVersion = config.clientVersion,
                    isPersonalized = true,
                    isMusicOnly = true,
                    feedSource = "youtube_music_chip"
                )
                if (page.songs.isNotEmpty()) {
                    return@withContext Result.success(page)
                }
            }
        }

        Result.failure(Exception("Rekomendasi musik pribadi tidak tersedia saat ini."))
    }

    suspend fun fetchHomeRecommendations(): Result<YouTubeFeedPage> = withContext(Dispatchers.IO) {
        if (!authManager.isLoggedIn()) {
            return@withContext Result.failure(Exception("Belum masuk ke akun YouTube."))
        }
        val config = ensureSessionConfig()
        val res = postInnertube(
            endpoint = "browse",
            bodyModifier = { addProperty("browseId", "FEwhat_to_watch") },
            config = config
        )
        res.mapCatching { json ->
            val page = parseVideoFeedJson(
                jsonRoot = json,
                apiKey = config.apiKey,
                clientVersion = config.clientVersion,
                isPersonalized = true,
                isMusicOnly = false,
                feedSource = "youtube_home"
            )
            if (page.songs.isEmpty()) {
                throw Exception("Rekomendasi YouTube sedang kosong.")
            }
            page
        }
    }

    suspend fun fetchHomeRecommendationsNextPage(
        continuationToken: String,
        apiKey: String,
        clientVersion: String,
        feedSource: String = "youtube_home"
    ): Result<YouTubeFeedPage> = withContext(Dispatchers.IO) {
        if (!authManager.isLoggedIn() || continuationToken.isBlank()) {
            return@withContext Result.failure(Exception("Token halaman berikutnya tidak tersedia."))
        }
        val config = SessionConfig(
            apiKey = apiKey.ifBlank { authManager.getCachedApiKey() },
            clientVersion = clientVersion.ifBlank { authManager.getCachedClientVersion() },
            visitorData = authManager.getCachedVisitorData(),
            authUser = authManager.getCachedAuthUser(),
            delegatedSessionId = authManager.getCachedDelegatedSessionId()
        )
        if (feedSource == "youtube_music") {
            return@withContext postYouTubeMusicInnertube(
                endpoint = "browse",
                bodyModifier = {},
                config = config,
                queryContinuation = continuationToken
            ).map { json ->
                parseMusicHomeJson(
                    jsonRoot = json,
                    apiKey = config.apiKey,
                    clientVersion = "1.20241201.01.00"
                )
            }
        }
        val isMusicChip = feedSource == "youtube_music_chip"
        postInnertube(
            endpoint = "browse",
            bodyModifier = { addProperty("continuation", continuationToken) },
            config = config
        ).map { json ->
            parseVideoFeedJson(
                jsonRoot = json,
                apiKey = config.apiKey,
                clientVersion = config.clientVersion,
                isPersonalized = true,
                isMusicOnly = isMusicChip,
                feedSource = feedSource
            )
        }
    }

    suspend fun fetchUserPlaylists(): Result<List<YouTubePlaylist>> = withContext(Dispatchers.IO) {
        if (!authManager.isLoggedIn()) {
            return@withContext Result.failure(Exception("Silakan masuk ke akun YouTube terlebih dahulu."))
        }
        val config = ensureSessionConfig()

        // Try dedicated playlists aggregation feed first
        val primary = postInnertube(
            endpoint = "browse",
            bodyModifier = { addProperty("browseId", "FEplaylist_aggregation") },
            config = config
        )
        val merged = mutableListOf<YouTubePlaylist>()
        val seenIds = mutableSetOf<String>()

        primary.getOrNull()?.let { json ->
            parsePlaylistsJson(json).forEach { pl ->
                if (seenIds.add(pl.id)) merged.add(pl)
            }
        }

        // Also check Library feed for Watch Later / Liked Videos / additional playlists
        val library = postInnertube(
            endpoint = "browse",
            bodyModifier = { addProperty("browseId", "FElibrary") },
            config = config
        )
        library.getOrNull()?.let { json ->
            parsePlaylistsJson(json).forEach { pl ->
                if (seenIds.add(pl.id)) merged.add(pl)
            }
        }

        if (merged.isEmpty()) {
            // Try HTML scrape of /feed/playlists as a final fallback
            val html = fetchAuthenticatedHtml("https://www.youtube.com/feed/playlists")
            val initialData = html?.let {
                val m = YT_INITIAL_DATA_PATTERN.matcher(it)
                if (m.find()) {
                    runCatching {
                        @Suppress("DEPRECATION")
                        JsonParser().parse(m.group(1)).asJsonObject
                    }.getOrNull()
                } else null
            }
            initialData?.let { json ->
                parsePlaylistsJson(json).forEach { pl ->
                    if (seenIds.add(pl.id)) merged.add(pl)
                }
            }
        }

        if (merged.isEmpty() && primary.isFailure && library.isFailure) {
            return@withContext Result.failure(
                primary.exceptionOrNull() ?: library.exceptionOrNull()
                    ?: Exception("Gagal memuat playlist YouTube.")
            )
        }

        // Ensure standard system playlists are easily accessible if user is signed in
        if (seenIds.add("WL")) {
            merged.add(
                0,
                YouTubePlaylist(
                    id = "WL",
                    title = "Tonton Nanti",
                    videoCountText = "Daftar YouTube",
                    privacyStatus = "PRIVATE",
                    isEditable = true,
                    isSystemPlaylist = true
                )
            )
        }
        if (seenIds.add("LL")) {
            merged.add(
                1.coerceAtMost(merged.size),
                YouTubePlaylist(
                    id = "LL",
                    title = "Video yang Disukai",
                    videoCountText = "Daftar YouTube",
                    privacyStatus = "PRIVATE",
                    isEditable = true,
                    isSystemPlaylist = true
                )
            )
        }

        val sorted = merged.sortedWith(
            compareByDescending<YouTubePlaylist> { it.isSystemPlaylist }
                .thenBy {
                    when (it.id) {
                        "WL" -> 0
                        "LL" -> 1
                        else -> 2
                    }
                }
        )
        Result.success(sorted)
    }

    suspend fun fetchPlaylistDetail(
        playlistId: String,
        fallbackTitle: String = "Playlist YouTube"
    ): Result<YouTubePlaylistDetailPage> = withContext(Dispatchers.IO) {
        if (!authManager.isLoggedIn()) {
            return@withContext Result.failure(Exception("Silakan masuk ke akun YouTube terlebih dahulu."))
        }
        val cleanId = YouTubeAuthUtils.normalizePlaylistId(playlistId)
        val config = ensureSessionConfig()
        val res = postInnertube(
            endpoint = "browse",
            bodyModifier = { addProperty("browseId", "VL$cleanId") },
            config = config
        )
        res.map { json ->
            parsePlaylistDetailJson(
                jsonRoot = json,
                playlistId = cleanId,
                fallbackTitle = fallbackTitle,
                apiKey = config.apiKey,
                clientVersion = config.clientVersion
            )
        }
    }

    suspend fun fetchPlaylistDetailNextPage(
        playlistId: String,
        continuationToken: String,
        apiKey: String,
        clientVersion: String
    ): Result<YouTubePlaylistDetailPage> = withContext(Dispatchers.IO) {
        val config = SessionConfig(
            apiKey = apiKey.ifBlank { authManager.getCachedApiKey() },
            clientVersion = clientVersion.ifBlank { authManager.getCachedClientVersion() },
            visitorData = authManager.getCachedVisitorData(),
            authUser = authManager.getCachedAuthUser(),
            delegatedSessionId = authManager.getCachedDelegatedSessionId()
        )
        postInnertube(
            endpoint = "browse",
            bodyModifier = { addProperty("continuation", continuationToken) },
            config = config
        ).map { json ->
            parsePlaylistDetailJson(
                jsonRoot = json,
                playlistId = playlistId,
                apiKey = config.apiKey,
                clientVersion = config.clientVersion
            )
        }
    }

    suspend fun createPlaylist(
        title: String,
        privacyStatus: String = "PRIVATE",
        description: String = "",
        videoIds: List<String> = emptyList()
    ): Result<String> = withContext(Dispatchers.IO) {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) {
            return@withContext Result.failure(Exception("Nama playlist tidak boleh kosong."))
        }
        if (!authManager.isLoggedIn()) {
            return@withContext Result.failure(Exception("Silakan masuk ke akun YouTube terlebih dahulu."))
        }
        val config = ensureSessionConfig()
        val res = postInnertube(
            endpoint = "playlist/create",
            bodyModifier = {
                addProperty("title", cleanTitle)
                addProperty("privacyStatus", YouTubeAuthUtils.sanitizePrivacyStatus(privacyStatus))
                if (description.isNotBlank()) {
                    addProperty("description", description.trim())
                }
                if (videoIds.isNotEmpty()) {
                    val arr = JsonArray()
                    videoIds.forEach { arr.add(it) }
                    add("videoIds", arr)
                }
            },
            config = config
        )
        res.mapCatching { json ->
            val newId = json.get("playlistId")?.asString?.trim()
                ?: throw Exception("Playlist mungkin gagal dibuat di YouTube.")
            newId
        }
    }

    suspend fun deletePlaylist(playlistId: String): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanId = YouTubeAuthUtils.normalizePlaylistId(playlistId)
        if (cleanId == "WL" || cleanId == "LL") {
            return@withContext Result.failure(Exception("Playlist sistem YouTube tidak dapat dihapus."))
        }
        val config = ensureSessionConfig()
        postInnertube(
            endpoint = "playlist/delete",
            bodyModifier = { addProperty("playlistId", cleanId) },
            config = config
        ).map { }
    }

    suspend fun renamePlaylist(
        playlistId: String,
        newTitle: String,
        privacyStatus: String? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanId = YouTubeAuthUtils.normalizePlaylistId(playlistId)
        val trimmedTitle = newTitle.trim()
        if (trimmedTitle.isEmpty()) {
            return@withContext Result.failure(Exception("Nama playlist tidak boleh kosong."))
        }
        val config = ensureSessionConfig()
        postInnertube(
            endpoint = "browse/edit_playlist",
            bodyModifier = {
                addProperty("playlistId", cleanId)
                val actions = JsonArray()
                actions.add(JsonObject().apply {
                    addProperty("action", "ACTION_SET_PLAYLIST_NAME")
                    addProperty("playlistName", trimmedTitle)
                })
                if (!privacyStatus.isNullOrBlank()) {
                    actions.add(JsonObject().apply {
                        addProperty("action", "ACTION_SET_PLAYLIST_PRIVACY")
                        addProperty("playlistPrivacy", YouTubeAuthUtils.sanitizePrivacyStatus(privacyStatus))
                    })
                }
                add("actions", actions)
            },
            config = config
        ).map { }
    }

    suspend fun addVideoToPlaylist(playlistId: String, videoId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val cleanId = YouTubeAuthUtils.normalizePlaylistId(playlistId)
            val cleanVideo = videoId.trim()
            if (cleanVideo.isEmpty() || cleanVideo.startsWith("local_")) {
                return@withContext Result.failure(Exception("Hanya lagu/video YouTube yang dapat ditambahkan ke playlist YouTube."))
            }
            val config = ensureSessionConfig()
            postInnertube(
                endpoint = "browse/edit_playlist",
                bodyModifier = {
                    addProperty("playlistId", cleanId)
                    val actions = JsonArray()
                    actions.add(JsonObject().apply {
                        addProperty("action", "ACTION_ADD_VIDEO")
                        addProperty("addedVideoId", cleanVideo)
                    })
                    add("actions", actions)
                },
                config = config
            ).map { }
        }

    suspend fun removeVideoFromPlaylist(
        playlistId: String,
        videoId: String,
        setVideoId: String? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanId = YouTubeAuthUtils.normalizePlaylistId(playlistId)
        val config = ensureSessionConfig()
        postInnertube(
            endpoint = "browse/edit_playlist",
            bodyModifier = {
                addProperty("playlistId", cleanId)
                val actions = JsonArray()
                actions.add(JsonObject().apply {
                    if (!setVideoId.isNullOrBlank()) {
                        addProperty("action", "ACTION_REMOVE_VIDEO")
                        addProperty("setVideoId", setVideoId)
                    } else {
                        addProperty("action", "ACTION_REMOVE_VIDEO_BY_VIDEO_ID")
                        addProperty("removedVideoId", videoId.trim())
                    }
                })
                add("actions", actions)
            },
            config = config
        ).map { }
    }
}
