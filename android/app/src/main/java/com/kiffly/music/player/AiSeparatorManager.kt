package com.kiffly.music.player

import android.content.Context
import android.net.Uri
import com.kiffly.music.data.model.Song
import com.kiffly.music.data.remote.ApiClient
import com.kiffly.music.data.remote.dto.SeparationEnginesDto
import com.kiffly.music.data.remote.dto.SeparationJobDto
import com.kiffly.music.data.remote.dto.StemResultDto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

sealed class AiSeparationUiState {
    data object Idle : AiSeparationUiState()
    data class Running(
        val step: String,
        val progress: Float,
        val engineUsed: String = ""
    ) : AiSeparationUiState()

    data class Completed(
        val baseSong: Song,
        val job: SeparationJobDto
    ) : AiSeparationUiState()

    data class Error(val message: String) : AiSeparationUiState()
}

class AiSeparatorManager(
    private val context: Context,
    private val apiClient: ApiClient
) {
    private val stemsCacheDir = File(context.cacheDir, "ai_stems").apply { mkdirs() }
    private val textType = "text/plain".toMediaType()
    private val youtubeCache = YouTubeAudioCacheManager(context)
    private val downloadHttp = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var activeMvsepHash: String = ""

    suspend fun checkEngines(): Result<SeparationEnginesDto> = withContext(Dispatchers.IO) {
        try {
            val resp = apiClient.aiApi.getSeparationEngines()
            if (resp.success) {
                Result.success(resp.engines)
            } else {
                Result.failure(Exception("Server AI tidak merespons"))
            }
        } catch (e: Exception) {
            Result.failure(Exception("Tidak dapat terhubung ke server AI: ${e.localizedMessage ?: "periksa URL server"}"))
        }
    }

    suspend fun separateWithMvsep(
        song: Song,
        model: MvsepModelOption,
        outputFormatCode: String = "0",
        onProgress: (step: String, progress: Float, engineUsed: String) -> Unit
    ): Result<SeparationJobDto> = withContext(Dispatchers.IO) {
        var tempUploadFile: File? = null
        activeMvsepHash = ""
        try {
            val token = apiClient.mvsepApiToken
            if (token.isBlank()) {
                return@withContext Result.failure(
                    Exception("API Token MVSEP belum diisi. Dapatkan token gratis di mvsep.com/user-api.")
                )
            }

            val label = "MVSEP • ${model.name}"
            onProgress("Menyiapkan file audio...", 8f, label)

            val uploadFile: File = if (!song.localFilePath.isNullOrBlank()) {
                val resolved = resolveLocalUploadFile(song.localFilePath)
                    ?: return@withContext Result.failure(Exception("File audio lokal tidak dapat dibaca"))
                if (resolved.parentFile == context.cacheDir) {
                    tempUploadFile = resolved
                }
                resolved
            } else {
                if (song.id.isBlank() || song.id.startsWith("local_")) {
                    return@withContext Result.failure(Exception("Sumber audio tidak valid"))
                }
                onProgress("Mengambil audio lagu untuk diproses...", 12f, label)
                youtubeCache.getOrDownloadCache(song.id)
                    ?: return@withContext Result.failure(
                        Exception("Gagal mengunduh audio YouTube untuk diproses MVSEP.")
                    )
            }

            val res = MvsepClient.separate(
                token = token,
                audioFile = uploadFile,
                songTitle = song.title.ifBlank { "Lagu" },
                model = model,
                outputFormatCode = outputFormatCode,
                onProgress = { step, pct -> onProgress(step, pct, label) },
                onHashCreated = { hash -> activeMvsepHash = hash }
            )
            activeMvsepHash = ""
            res
        } catch (e: CancellationException) {
            val hashToCancel = activeMvsepHash
            activeMvsepHash = ""
            if (hashToCancel.isNotBlank()) {
                MvsepClient.cancelJob(apiClient.mvsepApiToken, hashToCancel)
            }
            throw e
        } finally {
            tempUploadFile?.delete()
        }
    }

    suspend fun cancelActiveMvsep() {
        val hash = activeMvsepHash
        activeMvsepHash = ""
        if (hash.isNotBlank()) {
            MvsepClient.cancelJob(apiClient.mvsepApiToken, hash)
        }
    }

    suspend fun separateSong(
        song: Song,
        engine: String,
        mode: String,
        onProgress: (step: String, progress: Float, engineUsed: String) -> Unit
    ): Result<SeparationJobDto> = withContext(Dispatchers.IO) {
        var tempUploadFile: File? = null
        try {
            val effectiveEngine = if (mode == "4stems" && engine == "mdx") "demucs" else engine
            onProgress("Menghubungkan ke server AI...", 5f, effectiveEngine)

            val localPath = song.localFilePath
            var filePart: MultipartBody.Part? = null
            var videoIdParam = ""

            if (!localPath.isNullOrBlank()) {
                val preparedFile = resolveLocalUploadFile(localPath)
                    ?: return@withContext Result.failure(Exception("File audio lokal tidak dapat dibaca untuk diunggah"))
                if (preparedFile.parentFile == context.cacheDir) {
                    tempUploadFile = preparedFile
                }
                onProgress("Mengunggah audio ke server AI...", 15f, effectiveEngine)
                val body = preparedFile.asRequestBody("audio/*".toMediaTypeOrNull())
                filePart = MultipartBody.Part.createFormData("file", preparedFile.name, body)
            } else {
                if (song.id.isBlank() || song.id.startsWith("local_")) {
                    return@withContext Result.failure(Exception("Sumber audio tidak valid"))
                }
                val cachedFile = youtubeCache.getCachedFile(song.id)
                if (cachedFile != null) {
                    onProgress("Mengunggah audio cache ke server AI...", 15f, effectiveEngine)
                    val body = cachedFile.asRequestBody("audio/*".toMediaTypeOrNull())
                    filePart = MultipartBody.Part.createFormData("file", cachedFile.name, body)
                } else {
                    videoIdParam = song.id
                }
            }

            val startResp = apiClient.aiApi.startSeparation(
                file = filePart,
                videoId = videoIdParam.toRequestBody(textType),
                engine = effectiveEngine.toRequestBody(textType),
                mode = mode.toRequestBody(textType),
                title = song.title.ifBlank { "Lagu" }.toRequestBody(textType)
            )

            if (!startResp.success) {
                return@withContext Result.failure(Exception("Server gagal memulai pemisahan audio"))
            }

            tempUploadFile?.delete()
            tempUploadFile = null

            val jobId = startResp.jobId
            var usedEngine = startResp.engineUsed

            while (true) {
                delay(1800L)
                val statusResp = apiClient.aiApi.getSeparationStatus(jobId)
                val job = statusResp.job
                if (job.engineUsed.isNotBlank()) usedEngine = job.engineUsed
                onProgress(job.step.ifBlank { "Memproses pemisahan audio..." }, job.progress, usedEngine)

                when (job.status.lowercase()) {
                    "completed" -> return@withContext Result.success(job)
                    "failed" -> return@withContext Result.failure(
                        Exception(job.error ?: "Pemisahan audio gagal di server")
                    )
                }
            }
            @Suppress("UNREACHABLE_CODE")
            Result.failure(Exception("Terhenti"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(
                Exception(e.localizedMessage ?: "Gagal terhubung ke server AI pemisah vokal")
            )
        } finally {
            tempUploadFile?.delete()
        }
    }

    suspend fun downloadStemToCache(
        jobId: String,
        stem: StemResultDto,
        onProgress: (percent: Int, downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _, _ -> }
    ): Result<File> =
        withContext(Dispatchers.IO) {
            try {
                val safeFile = "${jobId}_${stem.filename.replace(Regex("[^a-zA-Z0-9._-]"), "_")}"
                val target = File(stemsCacheDir, safeFile)
                if (target.exists() && target.length() > 1024L) {
                    val len = target.length()
                    onProgress(100, len, len)
                    return@withContext Result.success(target)
                }

                val base = apiClient.aiServerUrl.trimEnd('/')
                val fullUrl = if (stem.url.startsWith("http")) {
                    stem.url
                } else {
                    "$base/${stem.url.trimStart('/')}"
                }

                val tmp = File(stemsCacheDir, "$safeFile.part")
                if (stem.url.startsWith("http") && stem.url.contains("mvsep.com", ignoreCase = true)) {
                    val req = Request.Builder()
                        .url(fullUrl)
                        .get()
                        .header("User-Agent", "Mozilla/5.0")
                        .build()
                    downloadHttp.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) {
                            return@withContext Result.failure(Exception("Gagal mengunduh stem (HTTP ${resp.code})"))
                        }
                        val body = resp.body ?: return@withContext Result.failure(Exception("Respon unduhan kosong"))
                        val totalBytes = body.contentLength().takeIf { it > 0L } ?: stem.sizeBytes
                        copyStreamWithProgress(body.byteStream(), tmp, totalBytes, onProgress)
                    }
                } else {
                    val respBody = apiClient.aiApi.downloadFromUrl(fullUrl)
                    val totalBytes = respBody.contentLength().takeIf { it > 0L } ?: stem.sizeBytes
                    copyStreamWithProgress(respBody.byteStream(), tmp, totalBytes, onProgress)
                }

                if (tmp.length() <= 1024L) {
                    tmp.delete()
                    return@withContext Result.failure(Exception("File hasil unduhan kosong"))
                }
                if (target.exists()) target.delete()
                tmp.renameTo(target)
                val finalSize = target.length()
                onProgress(100, finalSize, finalSize)
                Result.success(target)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    private fun copyStreamWithProgress(
        input: java.io.InputStream,
        destFile: File,
        totalBytes: Long,
        onProgress: (percent: Int, downloadedBytes: Long, totalBytes: Long) -> Unit
    ) {
        onProgress(if (totalBytes > 0L) 0 else -1, 0L, totalBytes)
        input.use { src ->
            FileOutputStream(destFile).use { out ->
                val buffer = ByteArray(16 * 1024)
                var downloaded = 0L
                var lastPct = -2
                var lastReportedBytes = 0L
                while (true) {
                    val read = src.read(buffer)
                    if (read == -1) break
                    out.write(buffer, 0, read)
                    downloaded += read
                    if (totalBytes > 0L) {
                        val pct = ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                        if (pct != lastPct) {
                            lastPct = pct
                            onProgress(pct, downloaded, totalBytes)
                        }
                    } else if (downloaded - lastReportedBytes >= 65_536L) {
                        lastReportedBytes = downloaded
                        onProgress(-1, downloaded, 0L)
                    }
                }
                out.flush()
            }
        }
    }

    private fun resolveLocalUploadFile(localPath: String): File? {
        if (localPath.startsWith("content://")) {
            return try {
                val uri = Uri.parse(localPath)
                val tmp = File(context.cacheDir, "ai_upload_${System.currentTimeMillis()}.mp3")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(tmp).use { output ->
                        input.copyTo(output)
                    }
                } ?: return null
                tmp.takeIf { it.exists() && it.length() > 1024L }
            } catch (_: Exception) {
                null
            }
        }
        val f = File(localPath)
        return f.takeIf { it.exists() && it.isFile && it.length() > 1024L }
    }
}
