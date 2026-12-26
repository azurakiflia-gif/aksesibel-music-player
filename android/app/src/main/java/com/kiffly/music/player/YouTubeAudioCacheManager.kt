package com.kiffly.music.player

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.util.Log
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import java.util.regex.Pattern

/**
 * High-speed YouTube audio cache & direct on-device downloader.
 * Uses YouTube's VISIONOS Innertube endpoint and parallel 512KB `&range=` chunks
 * so both background streaming cache and user-triggered downloads run directly on Android
 * without requiring an external PC server.
 */
class YouTubeAudioCacheManager(private val context: Context) {

    private val cacheDir = File(context.cacheDir, "yt_audio_cache").apply {
        if (!exists()) mkdirs()
    }

    private val client = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(12, 5, TimeUnit.MINUTES))
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    private val probeClient = client.newBuilder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var cachedVisitorData: String? = null
    @Volatile
    private var lastWorkingClientName: String? = null
    private val visitorMutex = Mutex()
    private val resolvedStreamCache = ConcurrentHashMap<String, CachedStreamEntry>()
    private val inFlightCacheDownloads = ConcurrentHashMap<String, CompletableDeferred<File?>>()

    private data class CachedStreamEntry(
        val streams: ResolvedStreams,
        val expiresAtMs: Long
    )

    companion object {
        private const val TAG = "YTAudioCache"
        private const val CHUNK_SIZE = 1_048_576L // 1 MB per parallel chunk for fewer round-trips
        private const val MAX_CONCURRENT_CHUNKS = 6
        private const val MAX_CACHE_BYTES = 150L * 1024L * 1024L // 150 MB LRU limit
        private const val VISIONOS_UA =
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15"
        private const val ANDROID_VR_UA =
            "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"
        private const val IOS_UA =
            "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)"
        private const val ANDROID_UA =
            "com.google.android.youtube/20.10.38 (Linux; U; Android 14) gzip"
        private const val WATCH_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        private val VISITOR_PATTERN = Pattern.compile("\"visitorData\":\"([^\"]+)\"")

        internal fun defaultClientProfiles(): List<InnertubeClientProfile> = listOf(
            InnertubeClientProfile(
                name = "VISIONOS",
                clientId = "101",
                clientVersion = "1.02",
                userAgent = VISIONOS_UA,
                deviceMake = "Apple",
                deviceModel = "RealityDevice17,1",
                osName = "visionOS",
                osVersion = "26.5.23O471"
            ),
            InnertubeClientProfile(
                name = "ANDROID_VR",
                clientId = "28",
                clientVersion = "1.60.19",
                userAgent = ANDROID_VR_UA,
                deviceMake = "Oculus",
                deviceModel = "Quest 3",
                osName = "Android",
                osVersion = "12L",
                androidSdkVersion = 32
            ),
            InnertubeClientProfile(
                name = "IOS",
                clientId = "5",
                clientVersion = "20.10.4",
                userAgent = IOS_UA,
                deviceMake = "Apple",
                deviceModel = "iPhone16,2",
                osName = "iPhone",
                osVersion = "18.3.2.22D82"
            ),
            InnertubeClientProfile(
                name = "ANDROID",
                clientId = "3",
                clientVersion = "20.10.38",
                userAgent = ANDROID_UA,
                osName = "Android",
                osVersion = "14",
                androidSdkVersion = 34
            )
        )

        internal fun orderClientProfiles(lastWorkingClientName: String?): List<InnertubeClientProfile> {
            val defaults = defaultClientProfiles()
            if (lastWorkingClientName.isNullOrBlank()) return defaults
            val preferred = defaults.firstOrNull { it.name == lastWorkingClientName } ?: return defaults
            return listOf(preferred) + defaults.filterNot { it.name == lastWorkingClientName }
        }

        internal fun buildRangeUrl(baseUrl: String, start: Long, end: Long): String {
            val separator = if (baseUrl.contains("?")) "&" else "?"
            return "$baseUrl${separator}range=$start-$end"
        }

        internal fun isProbeHttpSuccess(httpCode: Int, bytesRead: Int): Boolean {
            return (httpCode == 200 || httpCode == 206) && bytesRead > 0
        }

        internal fun parseResolvedStreamsFromPlayerJson(
            body: String,
            userAgent: String,
            clientName: String
        ): ResolvedStreams? {
            @Suppress("DEPRECATION")
            val root = JsonParser().parse(body).asJsonObject
            val status = root.getAsJsonObject("playabilityStatus")?.get("status")?.asString
            if (status != "OK") {
                return null
            }

            val streamingData = root.getAsJsonObject("streamingData") ?: return null
            val adaptiveFormats = streamingData.getAsJsonArray("adaptiveFormats")
            val progressiveFormats = streamingData.getAsJsonArray("formats")

            var best140: StreamTarget? = null
            var best139: StreamTarget? = null
            var best251: StreamTarget? = null
            var fallbackAudio: StreamTarget? = null
            val mp4Videos = mutableListOf<StreamTarget>()

            if (adaptiveFormats != null) {
                for (i in 0 until adaptiveFormats.size()) {
                    val f = adaptiveFormats.get(i)?.asJsonObject ?: continue
                    val mime = f.get("mimeType")?.asString ?: continue
                    val streamUrl = f.get("url")?.asString ?: continue
                    val itag = f.get("itag")?.asInt ?: 0
                    val len = f.get("contentLength")?.asString?.toLongOrNull() ?: 0L

                    if (mime.startsWith("audio/")) {
                        val ext = if (mime.contains("webm")) "webm" else "m4a"
                        val candidate = StreamTarget(streamUrl, len, ext, userAgent = userAgent, clientName = clientName)
                        when (itag) {
                            140 -> best140 = candidate
                            139 -> best139 = candidate
                            251 -> best251 = candidate
                            else -> if (fallbackAudio == null) fallbackAudio = candidate
                        }
                    } else if (mime.startsWith("video/mp4") && mime.contains("avc1")) {
                        val height = f.get("height")?.asInt ?: 0
                        if (height >= 144) {
                            mp4Videos.add(StreamTarget(streamUrl, len, "mp4", height, userAgent = userAgent, clientName = clientName))
                        }
                    }
                }
            }

            if (progressiveFormats != null && best140 == null && best251 == null && fallbackAudio == null && best139 == null) {
                for (i in 0 until progressiveFormats.size()) {
                    val f = progressiveFormats.get(i)?.asJsonObject ?: continue
                    val streamUrl = f.get("url")?.asString ?: continue
                    val mime = f.get("mimeType")?.asString ?: continue
                    if (mime.startsWith("video/mp4")) {
                        val len = f.get("contentLength")?.asString?.toLongOrNull() ?: 0L
                        val height = f.get("height")?.asInt ?: 360
                        val candidate = StreamTarget(streamUrl, len, "mp4", height, userAgent = userAgent, clientName = clientName)
                        if (fallbackAudio == null) fallbackAudio = candidate
                        if (mp4Videos.none { it.height == height }) mp4Videos.add(candidate)
                    }
                }
            }

            val high = best140 ?: best251 ?: fallbackAudio ?: best139
            val studioCache = best251 ?: best140 ?: fallbackAudio ?: best139
            val low = best139 ?: best140 ?: fallbackAudio
            if (high == null && studioCache == null && low == null) return null

            return ResolvedStreams(
                audioHigh = high,
                audioStudioCache = studioCache,
                audioLow = low,
                videoTracks = mp4Videos
            )
        }
    }

    internal data class InnertubeClientProfile(
        val name: String,
        val clientId: String,
        val clientVersion: String,
        val userAgent: String,
        val deviceMake: String? = null,
        val deviceModel: String? = null,
        val osName: String? = null,
        val osVersion: String? = null,
        val androidSdkVersion: Int? = null
    )

    data class StreamTarget(
        val url: String,
        val contentLength: Long,
        val ext: String,
        val height: Int = 0,
        val userAgent: String = VISIONOS_UA,
        val clientName: String = "VISIONOS"
    )

    data class ResolvedStreams(
        val audioHigh: StreamTarget?,
        val audioStudioCache: StreamTarget?,
        val audioLow: StreamTarget?,
        val videoTracks: List<StreamTarget>
    )

    /**
     * Checks immediately (zero network) if audio cache already exists on disk.
     */
    fun getCachedFile(videoId: String): File? {
        if (videoId.isBlank() || videoId.startsWith("local_")) return null
        for (ext in listOf("m4a", "webm", "mp4")) {
            val candidate = File(cacheDir, "$videoId.$ext")
            if (candidate.exists() && candidate.length() > 16_384L) {
                candidate.setLastModified(System.currentTimeMillis())
                return candidate
            }
        }
        return null
    }

    /**
     * Pre-warms YouTube visitorData without downloading full audio so first-play stream resolution is faster.
     */
    suspend fun warmUpVisitorData(sampleVideoId: String) = withContext(Dispatchers.IO) {
        if (sampleVideoId.isBlank() || sampleVideoId.startsWith("local_")) return@withContext
        if (cachedVisitorData != null) return@withContext
        ensureVisitorData(sampleVideoId, forceRefresh = false)
    }

    private suspend fun resolveStreamsCached(videoId: String): ResolvedStreams? {
        val now = System.currentTimeMillis()
        val cachedEntry = resolvedStreamCache[videoId]
        if (cachedEntry != null && cachedEntry.expiresAtMs > now) {
            return cachedEntry.streams
        }
        val resolved = resolveStreams(videoId, forceRefreshVisitor = false)
            ?: resolveStreams(videoId, forceRefreshVisitor = true)
            ?: return null
        if (resolvedStreamCache.size >= 32) {
            resolvedStreamCache.keys.firstOrNull()?.let { resolvedStreamCache.remove(it) }
        }
        resolvedStreamCache[videoId] = CachedStreamEntry(
            streams = resolved,
            expiresAtMs = now + 15L * 60L * 1000L
        )
        return resolved
    }

    /**
     * Extracts audio stream URL and downloads it in parallel chunks into cacheDir.
     * Invokes [onStreamResolved] immediately once a working stream URL is probed (before chunk download finishes),
     * and deduplicates concurrent cache downloads for the same [videoId].
     */
    suspend fun getOrDownloadCache(
        videoId: String,
        onStreamResolved: ((StreamTarget) -> Unit)? = null
    ): File? = withContext(Dispatchers.IO) {
        getCachedFile(videoId)?.let { return@withContext it }
        if (videoId.isBlank() || videoId.startsWith("local_")) return@withContext null

        inFlightCacheDownloads[videoId]?.let { existing ->
            resolvedStreamCache[videoId]?.takeIf { it.expiresAtMs > System.currentTimeMillis() }?.streams?.let { s ->
                val target = s.audioStudioCache ?: s.audioHigh ?: s.audioLow
                if (target != null) onStreamResolved?.invoke(target)
            }
            return@withContext existing.await()
        }

        val myDeferred = CompletableDeferred<File?>()
        val racer = inFlightCacheDownloads.putIfAbsent(videoId, myDeferred)
        if (racer != null) {
            resolvedStreamCache[videoId]?.takeIf { it.expiresAtMs > System.currentTimeMillis() }?.streams?.let { s ->
                val target = s.audioStudioCache ?: s.audioHigh ?: s.audioLow
                if (target != null) onStreamResolved?.invoke(target)
            }
            return@withContext racer.await()
        }

        var tmpFile: File? = null
        try {
            val resolved = resolveStreamsCached(videoId) ?: return@withContext null
            val streamInfo = resolved.audioStudioCache ?: resolved.audioHigh ?: resolved.audioLow
                ?: return@withContext null
            onStreamResolved?.invoke(streamInfo)

            if (!cacheDir.exists()) {
                cacheDir.mkdirs()
            }
            val targetFile = File(cacheDir, "$videoId.${streamInfo.ext}")
            tmpFile = File(cacheDir, "$videoId.${streamInfo.ext}.tmp")
            if (tmpFile.exists()) tmpFile.delete()

            val success = downloadTargetToFile(streamInfo, tmpFile) { _, _, _ -> }
            if (success && tmpFile.exists() && tmpFile.length() > 16_384L) {
                if (targetFile.exists()) targetFile.delete()
                if (tmpFile.renameTo(targetFile)) {
                    enforceCacheLimit()
                    myDeferred.complete(targetFile)
                    return@withContext targetFile
                }
            }
            null
        } catch (e: CancellationException) {
            tmpFile?.delete()
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Cache download failed for $videoId: ${e.message}")
            null
        } finally {
            tmpFile?.let { if (it.exists()) it.delete() }
            inFlightCacheDownloads.remove(videoId, myDeferred)
            if (!myDeferred.isCompleted) {
                myDeferred.complete(null)
            }
        }
    }

    suspend fun prefetchCache(videoId: String): File? {
        return getOrDownloadCache(videoId)
    }

    /**
     * Downloads an audio file directly on-device to outputFile with real-time progress.
     */
    suspend fun downloadDirectAudio(
        videoId: String,
        preferDataSaver: Boolean,
        outputFile: File,
        onProgress: (downloadedBytes: Long, totalBytes: Long, speedBps: Long) -> Unit
    ): Boolean = withContext(Dispatchers.IO) {
        // Fast path: if high quality M4A is already cached in memory/disk, copy directly
        if (!preferDataSaver) {
            val cached = getCachedFile(videoId)
            if (cached != null && cached.name.endsWith(".m4a")) {
                cached.copyTo(outputFile, overwrite = true)
                val len = outputFile.length()
                onProgress(len, len, len)
                return@withContext len > 16_384L
            }
        }

        val resolved = resolveStreams(videoId, forceRefreshVisitor = false)
            ?: resolveStreams(videoId, forceRefreshVisitor = true)
            ?: return@withContext false

        val target = if (preferDataSaver) {
            resolved.audioLow ?: resolved.audioHigh
        } else {
            resolved.audioHigh ?: resolved.audioLow
        } ?: return@withContext false

        val tmpFile = File(outputFile.parentFile, "${outputFile.name}.part")
        if (tmpFile.exists()) tmpFile.delete()

        try {
            val ok = downloadTargetToFile(target, tmpFile, onProgress)
            if (ok && tmpFile.exists() && tmpFile.length() > 16_384L) {
                if (outputFile.exists()) outputFile.delete()
                return@withContext tmpFile.renameTo(outputFile)
            }
        } catch (e: CancellationException) {
            tmpFile.delete()
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Direct audio download failed: ${e.message}")
        }
        tmpFile.delete()
        false
    }

    /**
     * Downloads high-quality source audio and converts it on-device to MP3 at targetBitrateKbps (128/192/320).
     */
    suspend fun downloadDirectAudioMp3(
        videoId: String,
        targetBitrateKbps: Int,
        outputMp3File: File,
        onStatus: (String) -> Unit,
        onProgress: (downloadedBytes: Long, totalBytes: Long, speedBps: Long) -> Unit,
        onConvertProgress: (Float) -> Unit
    ): Boolean = withContext(Dispatchers.IO) {
        val srcTmp = File(outputMp3File.parentFile ?: cacheDir, "${outputMp3File.name}.src.tmp")
        val mp3Tmp = File(outputMp3File.parentFile ?: cacheDir, "${outputMp3File.name}.mp3.part")
        if (srcTmp.exists()) srcTmp.delete()
        if (mp3Tmp.exists()) mp3Tmp.delete()

        try {
            val cached = getCachedFile(videoId)
            val downloadedOk = if (cached != null) {
                cached.copyTo(srcTmp, overwrite = true)
                val len = srcTmp.length()
                onProgress(len, len, len)
                len > 16_384L
            } else {
                downloadDirectAudio(
                    videoId = videoId,
                    preferDataSaver = false,
                    outputFile = srcTmp,
                    onProgress = onProgress
                )
            }

            if (!downloadedOk || !srcTmp.exists() || srcTmp.length() <= 16_384L) {
                return@withContext false
            }

            onStatus("CONVERTING")
            val converted = AudioToMp3Converter.convertToMp3(
                inputFile = srcTmp,
                outputMp3File = mp3Tmp,
                bitrateKbps = targetBitrateKbps,
                onProgress = onConvertProgress
            )
            if (converted && mp3Tmp.exists() && mp3Tmp.length() > 8192L) {
                if (outputMp3File.exists()) outputMp3File.delete()
                return@withContext mp3Tmp.renameTo(outputMp3File)
            }
        } catch (e: CancellationException) {
            srcTmp.delete()
            mp3Tmp.delete()
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "MP3 download/convert failed: ${e.message}", e)
        } finally {
            srcTmp.delete()
            mp3Tmp.delete()
        }
        false
    }

    /**
     * Downloads video (H.264 MP4) + audio (AAC M4A) directly on-device and muxes into MP4.
     */
    suspend fun downloadDirectVideoMp4(
        videoId: String,
        targetHeight: Int,
        outputFile: File,
        onStatus: (String) -> Unit,
        onProgress: (downloadedBytes: Long, totalBytes: Long, speedBps: Long) -> Unit
    ): Boolean = withContext(Dispatchers.IO) {
        val resolved = resolveStreams(videoId, forceRefreshVisitor = false)
            ?: resolveStreams(videoId, forceRefreshVisitor = true)
            ?: return@withContext false

        val audioTarget = resolved.audioHigh ?: resolved.audioLow ?: return@withContext false
        val videoTarget = resolved.videoTracks
            .filter { it.height in 144..targetHeight }
            .maxByOrNull { it.height }
            ?: resolved.videoTracks.minByOrNull { it.height }
            ?: return@withContext false

        val workDir = outputFile.parentFile ?: cacheDir
        val tmpVideo = File(workDir, "${outputFile.name}.vid.part")
        val tmpAudio = File(workDir, "${outputFile.name}.aud.part")
        val tmpMuxed = File(workDir, "${outputFile.name}.mux.part")

        try {
            val totalCombined = (videoTarget.contentLength + audioTarget.contentLength).coerceAtLeast(1L)
            var videoDoneBytes = 0L
            var audioDoneBytes = 0L

            onStatus("DOWNLOADING")
            val vidOk = downloadTargetToFile(videoTarget, tmpVideo) { dl, _, spd ->
                videoDoneBytes = dl
                onProgress(videoDoneBytes + audioDoneBytes, totalCombined, spd)
            }
            if (!vidOk) return@withContext false

            val audOk = downloadTargetToFile(audioTarget, tmpAudio) { dl, _, spd ->
                audioDoneBytes = dl
                onProgress(videoDoneBytes + audioDoneBytes, totalCombined, spd)
            }
            if (!audOk) return@withContext false

            onStatus("CONVERTING")
            val muxOk = muxMp4VideoAndAudio(tmpVideo, tmpAudio, tmpMuxed)
            if (muxOk && tmpMuxed.exists() && tmpMuxed.length() > 16_384L) {
                if (outputFile.exists()) outputFile.delete()
                return@withContext tmpMuxed.renameTo(outputFile)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Direct video download/mux failed: ${e.message}")
        } finally {
            tmpVideo.delete()
            tmpAudio.delete()
            tmpMuxed.delete()
        }
        false
    }

    private fun muxMp4VideoAndAudio(videoFile: File, audioFile: File, outFile: File): Boolean {
        val videoExtractor = MediaExtractor()
        val audioExtractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        try {
            videoExtractor.setDataSource(videoFile.absolutePath)
            audioExtractor.setDataSource(audioFile.absolutePath)
            muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            var outVideoTrack = -1
            for (i in 0 until videoExtractor.trackCount) {
                val fmt = videoExtractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("video/")) {
                    videoExtractor.selectTrack(i)
                    outVideoTrack = muxer.addTrack(fmt)
                    break
                }
            }

            var outAudioTrack = -1
            for (i in 0 until audioExtractor.trackCount) {
                val fmt = audioExtractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    audioExtractor.selectTrack(i)
                    outAudioTrack = muxer.addTrack(fmt)
                    break
                }
            }

            if (outVideoTrack < 0 || outAudioTrack < 0) return false
            muxer.start()

            val buf = ByteBuffer.allocate(512 * 1024)
            val info = MediaCodec.BufferInfo()

            while (true) {
                val size = videoExtractor.readSampleData(buf, 0)
                if (size < 0) break
                info.offset = 0
                info.size = size
                info.presentationTimeUs = videoExtractor.sampleTime
                info.flags = if ((videoExtractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                    MediaCodec.BUFFER_FLAG_KEY_FRAME
                } else 0
                muxer.writeSampleData(outVideoTrack, buf, info)
                videoExtractor.advance()
            }

            while (true) {
                val size = audioExtractor.readSampleData(buf, 0)
                if (size < 0) break
                info.offset = 0
                info.size = size
                info.presentationTimeUs = audioExtractor.sampleTime
                info.flags = if ((audioExtractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                    MediaCodec.BUFFER_FLAG_KEY_FRAME
                } else 0
                muxer.writeSampleData(outAudioTrack, buf, info)
                audioExtractor.advance()
            }

            return true
        } catch (e: Exception) {
            Log.e(TAG, "MP4 mux error: ${e.message}")
            return false
        } finally {
            runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            runCatching { videoExtractor.release() }
            runCatching { audioExtractor.release() }
        }
    }

    private suspend fun downloadTargetToFile(
        target: StreamTarget,
        tmpFile: File,
        onProgress: (downloadedBytes: Long, totalBytes: Long, speedBps: Long) -> Unit
    ): Boolean {
        if (target.contentLength > 0L) {
            val parallelOk = downloadParallelRanges(
                baseUrl = target.url,
                totalBytes = target.contentLength,
                userAgent = target.userAgent,
                tmpFile = tmpFile,
                onProgress = onProgress
            )
            if (parallelOk) return true
            Log.w(TAG, "Parallel range download failed for ${target.clientName}, falling back to sequential")
            if (tmpFile.exists()) tmpFile.delete()
        }
        return downloadSequential(target.url, target.userAgent, tmpFile, onProgress)
    }

    private suspend fun ensureVisitorData(videoId: String, forceRefresh: Boolean): String? {
        if (!forceRefresh) {
            cachedVisitorData?.let { return it }
        }
        return visitorMutex.withLock {
            if (!forceRefresh) {
                cachedVisitorData?.let { return@withLock it }
            }
            try {
                val req = Request.Builder()
                    .url("https://www.youtube.com/watch?v=$videoId")
                    .header("User-Agent", WATCH_UA)
                    .header("Accept-Language", "en-US,en;q=0.9")
                    .build()
                client.newCall(req).execute().use { resp ->
                    val html = resp.body?.string() ?: return@withLock null
                    val m = VISITOR_PATTERN.matcher(html)
                    if (m.find()) {
                        val vd = m.group(1)
                        cachedVisitorData = vd
                        return@withLock vd
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed fetching visitorData: ${e.message}")
            }
            null
        }
    }

    private fun probeStreamUrl(target: StreamTarget): Boolean {
        // 1. Probe with HTTP Range header (matches standard players)
        try {
            val req = Request.Builder()
                .url(target.url)
                .header("User-Agent", target.userAgent)
                .header("Range", "bytes=0-63")
                .build()
            probeClient.newCall(req).execute().use { resp ->
                val code = resp.code
                val bytesRead = if (code == 200 || code == 206) {
                    val buf = ByteArray(16)
                    resp.body?.byteStream()?.read(buf) ?: 0
                } else 0
                if (isProbeHttpSuccess(code, bytesRead)) return true
            }
        } catch (_: Exception) {
        }

        // 2. Probe with query &range=0-63
        return try {
            val req = Request.Builder()
                .url(buildRangeUrl(target.url, 0L, 63L))
                .header("User-Agent", target.userAgent)
                .build()
            probeClient.newCall(req).execute().use { resp ->
                val code = resp.code
                val bytesRead = if (code == 200 || code == 206) {
                    val buf = ByteArray(16)
                    resp.body?.byteStream()?.read(buf) ?: 0
                } else 0
                isProbeHttpSuccess(code, bytesRead)
            }
        } catch (_: Exception) {
            false
        }
    }

    private suspend fun resolveStreams(videoId: String, forceRefreshVisitor: Boolean): ResolvedStreams? {
        val vd = ensureVisitorData(videoId, forceRefreshVisitor)

        for (profile in orderClientProfiles(lastWorkingClientName)) {
            try {
                val clientObj = JsonObject().apply {
                    addProperty("clientName", profile.name)
                    addProperty("clientVersion", profile.clientVersion)
                    addProperty("hl", "en")
                    profile.deviceMake?.let { addProperty("deviceMake", it) }
                    profile.deviceModel?.let { addProperty("deviceModel", it) }
                    profile.osName?.let { addProperty("osName", it) }
                    profile.osVersion?.let { addProperty("osVersion", it) }
                    profile.androidSdkVersion?.let { addProperty("androidSdkVersion", it) }
                    if (!vd.isNullOrBlank()) addProperty("visitorData", vd)
                }
                val contextObj = JsonObject().apply { add("client", clientObj) }
                val payload = JsonObject().apply {
                    add("context", contextObj)
                    addProperty("videoId", videoId)
                    addProperty("contentCheckOk", true)
                    addProperty("racyCheckOk", true)
                }

                val reqBuilder = Request.Builder()
                    .url("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
                    .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .header("User-Agent", profile.userAgent)
                    .header("X-YouTube-Client-Name", profile.clientId)
                    .header("X-YouTube-Client-Version", profile.clientVersion)
                if (!vd.isNullOrBlank()) {
                    reqBuilder.header("X-Goog-Visitor-Id", vd)
                }

                val candidate = client.newCall(reqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        Log.w(TAG, "${profile.name} HTTP ${resp.code} for $videoId")
                        return@use null
                    }
                    val body = resp.body?.string() ?: return@use null
                    parseResolvedStreamsFromPlayerJson(
                        body = body,
                        userAgent = profile.userAgent,
                        clientName = profile.name
                    )
                } ?: continue

                val probeTarget = candidate.audioStudioCache ?: candidate.audioHigh ?: candidate.audioLow ?: continue
                if (probeStreamUrl(probeTarget)) {
                    lastWorkingClientName = profile.name
                    Log.d(TAG, "Resolved working stream for $videoId via ${profile.name}")
                    return candidate
                } else {
                    Log.w(TAG, "${profile.name} returned 403/unusable URL for $videoId, trying next client")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "resolveStreams(${profile.name}) error for $videoId: ${e.message}")
            }
        }

        return null
    }

    private suspend fun downloadParallelRanges(
        baseUrl: String,
        totalBytes: Long,
        userAgent: String,
        tmpFile: File,
        onProgress: (downloadedBytes: Long, totalBytes: Long, speedBps: Long) -> Unit
    ): Boolean = coroutineScope {
        val ranges = mutableListOf<Pair<Long, Long>>()
        var start = 0L
        while (start < totalBytes) {
            val end = minOf(totalBytes - 1L, start + CHUNK_SIZE - 1L)
            ranges.add(start to end)
            start = end + 1L
        }

        val semaphore = Semaphore(MAX_CONCURRENT_CHUNKS)
        val fileMutex = Mutex()
        val downloadedSoFar = AtomicLong(0L)
        val startTimeNs = System.nanoTime()
        val raf = RandomAccessFile(tmpFile, "rw")
        raf.setLength(totalBytes)

        try {
            val results = ranges.map { (rangeStart, rangeEnd) ->
                async(Dispatchers.IO) {
                    semaphore.withPermit {
                        ensureActive()
                        val bytes = fetchRangeChunkWithRetry(baseUrl, rangeStart, rangeEnd, userAgent)
                            ?: return@withPermit false
                        fileMutex.withLock {
                            raf.seek(rangeStart)
                            raf.write(bytes)
                        }
                        val dl = downloadedSoFar.addAndGet(bytes.size.toLong())
                        val elapsedSec = ((System.nanoTime() - startTimeNs) / 1_000_000_000.0).coerceAtLeast(0.05)
                        val speed = (dl / elapsedSec).toLong()
                        onProgress(dl, totalBytes, speed)
                        true
                    }
                }
            }.awaitAll()

            results.all { it }
        } finally {
            runCatching { raf.close() }
        }
    }

    private fun fetchRangeChunkWithRetry(baseUrl: String, start: Long, end: Long, userAgent: String): ByteArray? {
        val chunkUrl = buildRangeUrl(baseUrl, start, end)

        repeat(2) {
            try {
                val req = Request.Builder()
                    .url(chunkUrl)
                    .header("User-Agent", userAgent)
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val data = resp.body?.bytes()
                        if (data != null && data.isNotEmpty()) {
                            return data
                        }
                    }
                }
            } catch (_: Exception) {
                // retry once
            }
        }

        // Fallback: HTTP Range header instead of ?range= query parameter
        return try {
            val req = Request.Builder()
                .url(baseUrl)
                .header("User-Agent", userAgent)
                .header("Range", "bytes=$start-$end")
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val data = resp.body?.bytes()
                    if (data != null && data.isNotEmpty()) return data
                }
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun downloadSequential(
        streamUrl: String,
        userAgent: String,
        tmpFile: File,
        onProgress: (downloadedBytes: Long, totalBytes: Long, speedBps: Long) -> Unit
    ): Boolean {
        val req = Request.Builder()
            .url(streamUrl)
            .header("User-Agent", userAgent)
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return false
            val body = resp.body ?: return false
            val total = body.contentLength().coerceAtLeast(0L)
            var downloaded = 0L
            val startNs = System.nanoTime()
            val buf = ByteArray(32_768)

            body.byteStream().use { input ->
                FileOutputStream(tmpFile).use { output ->
                    while (true) {
                        val read = input.read(buf)
                        if (read < 0) break
                        output.write(buf, 0, read)
                        downloaded += read
                        val elapsed = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.05)
                        onProgress(downloaded, total, (downloaded / elapsed).toLong())
                    }
                }
            }
            return true
        }
    }

    private fun enforceCacheLimit() {
        val files = cacheDir.listFiles()?.filter { it.isFile && !it.name.endsWith(".tmp") } ?: return
        var totalSize = files.sumOf { it.length() }
        if (totalSize <= MAX_CACHE_BYTES) return

        val sortedOldestFirst = files.sortedBy { it.lastModified() }
        for (file in sortedOldestFirst) {
            if (totalSize <= MAX_CACHE_BYTES) break
            val len = file.length()
            if (file.delete()) {
                totalSize -= len
            }
        }
    }
}
