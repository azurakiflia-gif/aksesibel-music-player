package com.kiffly.music.player

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class ReleaseChangelogSection(
    val versionName: String,
    val bullets: List<String>
)

data class AppUpdateInfo(
    val versionName: String,
    val releaseName: String,
    val releaseNotes: String,
    val apkDownloadUrl: String,
    val fileName: String,
    val sizeBytes: Long,
    val changelogSections: List<ReleaseChangelogSection> = emptyList(),
    val isMandatory: Boolean = true
)

sealed class UpdateCheckResult {
    data object UpToDate : UpdateCheckResult()
    data class UpdateAvailable(val info: AppUpdateInfo) : UpdateCheckResult()
    data class Error(val message: String) : UpdateCheckResult()
}

object AppUpdateManager {

    private const val LATEST_RELEASE_API =
        "https://api.github.com/repos/azurakiflia-gif/aksesibel-music-player/releases/latest"
    private const val RELEASES_LIST_API =
        "https://api.github.com/repos/azurakiflia-gif/aksesibel-music-player/releases?per_page=8"
    private const val UPDATES_DIR = "updates"
    private const val PREFS_UPDATE_CACHE = "kiffly_update_cache"
    private const val KEY_VERSION_NAME = "cached_version_name"
    private const val KEY_RELEASE_NAME = "cached_release_name"
    private const val KEY_RELEASE_NOTES = "cached_release_notes"
    private const val KEY_APK_URL = "cached_apk_url"
    private const val KEY_FILE_NAME = "cached_file_name"
    private const val KEY_SIZE_BYTES = "cached_size_bytes"
    private const val KEY_MANDATORY = "cached_mandatory"

    val CURRENT_VERSION_HIGHLIGHTS: List<Pair<String, String>> = listOf(
        "Login Akun YouTube di Pengaturan" to "Masuk langsung dengan akun Google/YouTube secara aman untuk membuka rekomendasi pribadi dan pengelolaan playlist YouTube.",
        "Rekomendasi Pribadi & Mode Musik Saja" to "Saklar \"Rekomendasi Musik Saja\" di Pengaturan untuk memilih rekomendasi musik dari YouTube Music / filter Musik atau semua tontonan beranda YouTube.",
        "Kelola Playlist YouTube Lengkap" to "Lihat, buat, edit nama/privasi, hapus playlist, serta tambah/hapus lagu pada playlist YouTube (termasuk Tonton Nanti & Video yang Disukai) dan simpan ke playlist lokal.",
        "Pemisah Vokal & Instrumen AI (37 Model)" to "Hapus vokal atau pisahkan Drum, Bass, Gitar, hingga 6 stem langsung dari menu pemutar tanpa perlu isi token.",
        "Putar & Progres Unduh di Jendela Vocal Remover" to "Pratinjau hasil vokal/karaoke langsung di dialog pemisahan disertai indikator persentase & MB unduhan.",
        "Nada Suara Jernih Bebas Pecah (Float32 Phase Vocoder)" to "Pengaturan naik/turun nada musik kini memakai pemroses khusus musik agar vokal dan instrumen tetap halus.",
        "Menu Channel Muat Semua Konten Otomatis" to "Gulir daftar video di menu Channel untuk memuat seluruh koleksi video channel secara bertahap.",
        "Tambah Folder ke Playlist di Tab Lokal" to "Tambahkan 1 folder lagu lokal sekaligus atau per lagu ke playlist langsung dari dalam tab Lokal.",
        "Aksesibilitas Adaptif & Responsif" to "Fitur TalkBack aktif otomatis saat pembaca layar menyala dan nonaktif saat pembaca layar dimatikan agar sentuhan tetap responsif.",
        "Pembaruan Wajib & Otomatis" to "Ketika versi terbaru tersedia, pengguna wajib memperbarui aplikasi agar tetap kompatibel dan mendapatkan fitur serta perbaikan terkini."
    )

    fun getCurrentVersionName(context: Context): String {
        return try {
            @Suppress("DEPRECATION")
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            info.versionName?.trim()?.removePrefix("v")?.removePrefix("V") ?: "1.0.0"
        } catch (_: Exception) {
            "1.0.0"
        }
    }

    suspend fun checkLatestRelease(context: Context): UpdateCheckResult = withContext(Dispatchers.IO) {
        try {
            val currentVersion = getCurrentVersionName(context)
            val listConn = openWithRedirects(RELEASES_LIST_API, acceptJson = true)
            val listCode = listConn.responseCode
            if (listCode in 200..299) {
                val listBody = listConn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                listConn.disconnect()
                val arr = runCatching { JSONArray(listBody) }.getOrNull()
                if (arr != null && arr.length() > 0) {
                    var latestObj: JSONObject? = null
                    val sections = mutableListOf<ReleaseChangelogSection>()

                    for (i in 0 until arr.length()) {
                        val rel = arr.optJSONObject(i) ?: continue
                        if (rel.optBoolean("draft", false) || rel.optBoolean("prerelease", false)) continue
                        val tag = rel.optString("tag_name", "").trim()
                        if (tag.isBlank() || tag.startsWith("win-", ignoreCase = true)) continue
                        val ver = tag.removePrefix("v").removePrefix("V").trim()
                        if (!isNewerVersion(ver, currentVersion)) continue

                        val bullets = parseChangelogBullets(rel.optString("body", ""))
                        if (bullets.isNotEmpty()) {
                            sections.add(ReleaseChangelogSection(versionName = ver, bullets = bullets))
                        }
                        if (latestObj == null && hasApkAsset(rel)) {
                            latestObj = rel
                        }
                    }

                    val target = latestObj ?: run {
                        clearPendingMandatoryUpdate(context)
                        return@withContext UpdateCheckResult.UpToDate
                    }
                    val result = buildUpdateAvailableFromJson(target, sections, currentVersion)
                    if (result is UpdateCheckResult.UpdateAvailable && result.info.isMandatory) {
                        savePendingMandatoryUpdate(context, result.info)
                    } else if (result is UpdateCheckResult.UpToDate) {
                        clearPendingMandatoryUpdate(context)
                    }
                    return@withContext result
                }
            } else {
                listConn.disconnect()
            }

            // Fallback to single /releases/latest endpoint
            val connection = openWithRedirects(LATEST_RELEASE_API, acceptJson = true)
            val code = connection.responseCode
            if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                connection.disconnect()
                clearPendingMandatoryUpdate(context)
                return@withContext UpdateCheckResult.UpToDate
            }
            if (code !in 200..299) {
                connection.disconnect()
                return@withContext UpdateCheckResult.Error("Gagal memeriksa pembaruan (HTTP $code)")
            }

            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            connection.disconnect()

            val json = JSONObject(body)
            val tagName = json.optString("tag_name", "").trim()
            if (tagName.isBlank() || tagName.startsWith("win-", ignoreCase = true)) {
                return@withContext UpdateCheckResult.UpToDate
            }

            val remoteVersion = tagName.removePrefix("v").removePrefix("V").trim()
            if (!isNewerVersion(remoteVersion, currentVersion)) {
                clearPendingMandatoryUpdate(context)
                return@withContext UpdateCheckResult.UpToDate
            }

            val bullets = parseChangelogBullets(json.optString("body", ""))
            val sections = if (bullets.isNotEmpty()) {
                listOf(ReleaseChangelogSection(versionName = remoteVersion, bullets = bullets))
            } else {
                emptyList()
            }
            val result = buildUpdateAvailableFromJson(json, sections, currentVersion)
            if (result is UpdateCheckResult.UpdateAvailable && result.info.isMandatory) {
                savePendingMandatoryUpdate(context, result.info)
            } else if (result is UpdateCheckResult.UpToDate) {
                clearPendingMandatoryUpdate(context)
            }
            result
        } catch (e: Exception) {
            UpdateCheckResult.Error(e.localizedMessage ?: "Tidak dapat terhubung ke server pembaruan.")
        }
    }

    private fun hasApkAsset(json: JSONObject): Boolean {
        val assets = json.optJSONArray("assets") ?: return false
        for (i in 0 until assets.length()) {
            val name = assets.optJSONObject(i)?.optString("name", "").orEmpty()
            if (name.endsWith(".apk", ignoreCase = true)) return true
        }
        return false
    }

    private fun buildUpdateAvailableFromJson(
        json: JSONObject,
        sections: List<ReleaseChangelogSection>,
        currentVersion: String
    ): UpdateCheckResult {
        val tagName = json.optString("tag_name", "").trim()
        val remoteVersion = tagName.removePrefix("v").removePrefix("V").trim()
        val assets = json.optJSONArray("assets")
        var apkUrl = ""
        var apkName = "Aksesibel_Music_Player_v$remoteVersion.apk"
        var apkSize = 0L

        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name", "")
                if (name.endsWith(".apk", ignoreCase = true)) {
                    apkUrl = asset.optString("browser_download_url", "")
                    if (name.isNotBlank()) apkName = name
                    apkSize = asset.optLong("size", 0L)
                    break
                }
            }
        }

        if (apkUrl.isBlank()) {
            return UpdateCheckResult.Error("File APK belum tersedia di rilis terbaru.")
        }

        val releaseName = json.optString("name", "").ifBlank { "Versi $remoteVersion" }
        val releaseNotes = json.optString("body", "").trim()
        val mandatory = isMandatoryUpdate(
            releaseNotes = releaseNotes,
            currentVersion = currentVersion,
            remoteVersion = remoteVersion
        )

        return UpdateCheckResult.UpdateAvailable(
            AppUpdateInfo(
                versionName = remoteVersion,
                releaseName = releaseName,
                releaseNotes = releaseNotes,
                apkDownloadUrl = apkUrl,
                fileName = apkName,
                sizeBytes = apkSize,
                changelogSections = sections,
                isMandatory = mandatory
            )
        )
    }

    internal fun isMandatoryUpdate(
        releaseNotes: String,
        currentVersion: String,
        remoteVersion: String
    ): Boolean {
        if (!isNewerVersion(remoteVersion, currentVersion)) return false
        if (releaseNotes.contains("[OPSIONAL]", ignoreCase = true) ||
            releaseNotes.contains("[OPTIONAL]", ignoreCase = true)
        ) {
            return false
        }
        val minVerMatch = Regex(
            "\\[?MIN_VERSION\\s*[:=]\\s*v?([0-9]+(?:\\.[0-9]+)*)\\]?",
            RegexOption.IGNORE_CASE
        ).find(releaseNotes)
        if (minVerMatch != null) {
            return isNewerVersion(minVerMatch.groupValues[1], currentVersion)
        }
        return true
    }

    fun getCachedMandatoryUpdate(context: Context): AppUpdateInfo? {
        val prefs = context.getSharedPreferences(PREFS_UPDATE_CACHE, Context.MODE_PRIVATE)
        val cachedVersion = prefs.getString(KEY_VERSION_NAME, null)?.trim().orEmpty()
        if (cachedVersion.isBlank()) return null
        val currentVersion = getCurrentVersionName(context)
        if (!isNewerVersion(cachedVersion, currentVersion)) {
            clearPendingMandatoryUpdate(context)
            return null
        }
        val mandatory = prefs.getBoolean(KEY_MANDATORY, true)
        val apkUrl = prefs.getString(KEY_APK_URL, null).orEmpty()
        if (!mandatory || apkUrl.isBlank()) return null
        val releaseNotes = prefs.getString(KEY_RELEASE_NOTES, "") ?: ""
        val bullets = parseChangelogBullets(releaseNotes)
        val sections = if (bullets.isNotEmpty()) {
            listOf(ReleaseChangelogSection(versionName = cachedVersion, bullets = bullets))
        } else {
            emptyList()
        }
        return AppUpdateInfo(
            versionName = cachedVersion,
            releaseName = prefs.getString(KEY_RELEASE_NAME, null) ?: "Versi $cachedVersion",
            releaseNotes = releaseNotes,
            apkDownloadUrl = apkUrl,
            fileName = prefs.getString(KEY_FILE_NAME, null)
                ?: "Aksesibel_Music_Player_v$cachedVersion.apk",
            sizeBytes = prefs.getLong(KEY_SIZE_BYTES, 0L),
            changelogSections = sections,
            isMandatory = true
        )
    }

    fun savePendingMandatoryUpdate(context: Context, info: AppUpdateInfo) {
        context.getSharedPreferences(PREFS_UPDATE_CACHE, Context.MODE_PRIVATE).edit()
            .putString(KEY_VERSION_NAME, info.versionName)
            .putString(KEY_RELEASE_NAME, info.releaseName)
            .putString(KEY_RELEASE_NOTES, info.releaseNotes)
            .putString(KEY_APK_URL, info.apkDownloadUrl)
            .putString(KEY_FILE_NAME, info.fileName)
            .putLong(KEY_SIZE_BYTES, info.sizeBytes)
            .putBoolean(KEY_MANDATORY, info.isMandatory)
            .apply()
    }

    fun clearPendingMandatoryUpdate(context: Context) {
        context.getSharedPreferences(PREFS_UPDATE_CACHE, Context.MODE_PRIVATE).edit()
            .clear()
            .apply()
    }

    internal fun parseChangelogBullets(rawBody: String): List<String> {
        if (rawBody.isBlank()) return emptyList()
        val markerRegex = Regex(
            "\\[(?:WAJIB|MANDATORY|OPSIONAL|OPTIONAL)\\]|\\[?MIN_VERSION\\s*[:=]\\s*v?[0-9]+(?:\\.[0-9]+)*\\]?",
            RegexOption.IGNORE_CASE
        )
        return rawBody.lines()
            .map { line ->
                line.trim()
                    .replace(markerRegex, "")
                    .removePrefix("- ")
                    .removePrefix("* ")
                    .removePrefix("• ")
                    .replace(Regex("^#+\\s*"), "")
                    .replace("**", "")
                    .replace("`", "")
                    .trim()
            }
            .filter { line ->
                line.isNotBlank() &&
                    !line.startsWith("http://") &&
                    !line.startsWith("https://") &&
                    !line.startsWith("Pembaruan v", ignoreCase = true)
            }
    }

    suspend fun downloadApk(
        context: Context,
        url: String,
        fileName: String,
        onProgress: (Int) -> Unit
    ): File? = withContext(Dispatchers.IO) {
        val updatesDir = File(context.cacheDir, UPDATES_DIR).apply { mkdirs() }
        // Bersihkan file update lama agar cache tetap hemat
        updatesDir.listFiles()?.forEach { oldFile ->
            runCatching { oldFile.delete() }
        }

        val safeName = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val tempFile = File(updatesDir, "$safeName.part")
        val targetFile = File(updatesDir, safeName)

        var connection: HttpURLConnection? = null
        try {
            connection = openWithRedirects(url, acceptJson = false)
            if (connection.responseCode !in 200..299) {
                return@withContext null
            }

            val totalBytes = connection.contentLengthLong
            var downloadedBytes = 0L
            var lastPercent = -1

            connection.inputStream.use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloadedBytes += read
                        if (totalBytes > 0L) {
                            val percent = ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
                            if (percent != lastPercent) {
                                lastPercent = percent
                                onProgress(percent)
                            }
                        }
                    }
                    output.flush()
                }
            }

            if (tempFile.length() <= 0L) {
                tempFile.delete()
                return@withContext null
            }
            if (targetFile.exists()) targetFile.delete()
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }
            onProgress(100)
            targetFile
        } catch (_: Exception) {
            runCatching { tempFile.delete() }
            null
        } finally {
            connection?.disconnect()
        }
    }

    fun canInstallPackages(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun openInstallPermissionSettings(context: Context): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val intent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                true
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    fun installApk(context: Context, apkFile: File): Boolean {
        return try {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.provider",
                apkFile
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun openWithRedirects(initialUrl: String, acceptJson: Boolean): HttpURLConnection {
        var currentUrl = initialUrl
        repeat(6) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", "AksesibelMusicPlayer-Android")
                if (acceptJson) {
                    setRequestProperty("Accept", "application/vnd.github+json")
                }
            }
            val code = conn.responseCode
            if (code in 301..303 || code == 307 || code == 308) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) {
                    throw IllegalStateException("Redirect tanpa header Location")
                }
                currentUrl = URL(URL(currentUrl), location).toString()
            } else {
                return conn
            }
        }
        throw IllegalStateException("Terlalu banyak pengalihan URL")
    }

    internal fun isNewerVersion(remote: String, current: String): Boolean {
        val remoteBase = remote.substringBefore('-').split('.').mapNotNull { it.toIntOrNull() }
        val currentBase = current.substringBefore('-').split('.').mapNotNull { it.toIntOrNull() }
        if (remoteBase.isEmpty() || currentBase.isEmpty()) {
            return remote != current
        }
        val maxLen = maxOf(remoteBase.size, currentBase.size)
        for (i in 0 until maxLen) {
            val r = remoteBase.getOrElse(i) { 0 }
            val c = currentBase.getOrElse(i) { 0 }
            if (r > c) return true
            if (r < c) return false
        }
        return false
    }
}
