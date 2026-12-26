package com.kiffly.music.ui.viewmodel

import android.content.Context
import android.content.SharedPreferences
import android.os.Environment
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.kiffly.music.data.model.YouTubeAuthState
import com.kiffly.music.data.remote.ApiClient
import com.kiffly.music.data.remote.YouTubeAccountService
import com.kiffly.music.data.remote.YouTubeAuthManager
import com.kiffly.music.player.AppUpdateInfo
import com.kiffly.music.player.AppUpdateManager
import com.kiffly.music.player.UpdateCheckResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

sealed class AppUpdateUiState {
    data object Idle : AppUpdateUiState()
    data object Checking : AppUpdateUiState()
    data class UpToDate(val currentVersion: String) : AppUpdateUiState()
    data class Available(val info: AppUpdateInfo) : AppUpdateUiState()
    data class Downloading(val info: AppUpdateInfo, val progressPercent: Int) : AppUpdateUiState()
    data class PermissionRequired(val info: AppUpdateInfo, val apkFile: File) : AppUpdateUiState()
    data class ReadyToInstall(val info: AppUpdateInfo, val apkFile: File) : AppUpdateUiState()
    data class Error(
        val message: String,
        val showDialog: Boolean,
        val pendingInfo: AppUpdateInfo? = null
    ) : AppUpdateUiState()
}

class SettingsViewModel(
    private val context: Context,
    private val apiClient: ApiClient,
    val youtubeAuthManager: YouTubeAuthManager? = null,
    val youtubeAccountService: YouTubeAccountService? = null
) : ViewModel() {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("kiffly_user_settings", Context.MODE_PRIVATE)

    companion object {
        const val PREF_AUDIO_QUALITY = "pref_audio_quality"
        const val PREF_BACKGROUND_PLAYBACK = "pref_background_playback"
        const val PREF_AUDIO_ONLY_MODE = "pref_audio_only_mode"
        const val PREF_AUTO_NEXT = "pref_auto_next"
        const val PREF_DOWNLOAD_PATH = "pref_download_path"

        val AUDIO_QUALITY_OPTIONS = listOf(
            "Kualitas Tinggi (320 kbps)",
            "Kualitas Standar (192 kbps)",
            "Hemat Kuota (128 kbps)",
            "Otomatis"
        )

        val DOWNLOAD_PATH_OPTIONS = listOf(
            "Folder Musik Internal (Aman & Otomatis)",
            "Folder Unduhan Publik (/Download/KifflyMusic)"
        )
    }

    // Audio Playback Quality
    private val _audioQuality = MutableStateFlow(
        prefs.getString(PREF_AUDIO_QUALITY, AUDIO_QUALITY_OPTIONS[0]) ?: AUDIO_QUALITY_OPTIONS[0]
    )
    val audioQuality: StateFlow<String> = _audioQuality.asStateFlow()

    // Background Playback
    private val _backgroundPlayback = MutableStateFlow(
        prefs.getBoolean(PREF_BACKGROUND_PLAYBACK, true)
    )
    val backgroundPlayback: StateFlow<Boolean> = _backgroundPlayback.asStateFlow()

    // Audio-Only Mode Default (Hemat Kuota & Baterai)
    private val _audioOnlyMode = MutableStateFlow(
        prefs.getBoolean(PREF_AUDIO_ONLY_MODE, true)
    )
    val audioOnlyMode: StateFlow<Boolean> = _audioOnlyMode.asStateFlow()

    // Auto-Next Video Default
    private val _autoNextEnabled = MutableStateFlow(
        prefs.getBoolean(PREF_AUTO_NEXT, true)
    )
    val autoNextEnabled: StateFlow<Boolean> = _autoNextEnabled.asStateFlow()

    // Download Path
    private val _downloadPath = MutableStateFlow(
        prefs.getString(PREF_DOWNLOAD_PATH, DOWNLOAD_PATH_OPTIONS[0]) ?: DOWNLOAD_PATH_OPTIONS[0]
    )
    val downloadPath: StateFlow<String> = _downloadPath.asStateFlow()

    // Server URL
    private val _serverUrl = MutableStateFlow(apiClient.baseUrl)
    val serverUrl: StateFlow<String> = _serverUrl.asStateFlow()

    private val _mvsepToken = MutableStateFlow(apiClient.mvsepApiToken)
    val mvsepToken: StateFlow<String> = _mvsepToken.asStateFlow()

    fun setServerUrl(url: String) {
        var clean = url.trim()
        if (!clean.startsWith("http://") && !clean.startsWith("https://")) {
            clean = "http://$clean"
        }
        if (!clean.endsWith("/")) {
            clean += "/"
        }
        apiClient.baseUrl = clean
        _serverUrl.value = clean
    }

    fun setMvsepToken(token: String) {
        apiClient.mvsepApiToken = token.trim()
        _mvsepToken.value = apiClient.mvsepApiToken
    }

    // Actual storage path info
    val internalMusicDirPath: String
        get() = context.getExternalFilesDir(Environment.DIRECTORY_MUSIC)?.absolutePath ?: context.filesDir.absolutePath

    // Storage & Cache calculation
    private val _storageUsedFormatted = MutableStateFlow("Menghitung...")
    val storageUsedFormatted: StateFlow<String> = _storageUsedFormatted.asStateFlow()

    private val _cacheSizeFormatted = MutableStateFlow("Menghitung...")
    val cacheSizeFormatted: StateFlow<String> = _cacheSizeFormatted.asStateFlow()

    private val _isClearingCache = MutableStateFlow(false)
    val isClearingCache: StateFlow<Boolean> = _isClearingCache.asStateFlow()

    private val _cacheStatusMessage = MutableStateFlow<String?>(null)
    val cacheStatusMessage: StateFlow<String?> = _cacheStatusMessage.asStateFlow()

    val currentVersionName: String
        get() = AppUpdateManager.getCurrentVersionName(context)

    private val _updateState = MutableStateFlow<AppUpdateUiState>(AppUpdateUiState.Idle)
    val updateState: StateFlow<AppUpdateUiState> = _updateState.asStateFlow()

    private var lastSilentCheckRealtimeMs = 0L

    init {
        AppUpdateManager.getCachedMandatoryUpdate(context)?.let { cached ->
            _updateState.value = AppUpdateUiState.Available(cached)
        }
        calculateStorageUsage()
    }

    fun isMandatoryUpdateLocked(state: AppUpdateUiState = _updateState.value): Boolean {
        return when (state) {
            is AppUpdateUiState.Available -> state.info.isMandatory
            is AppUpdateUiState.Downloading -> state.info.isMandatory
            is AppUpdateUiState.PermissionRequired -> state.info.isMandatory
            is AppUpdateUiState.ReadyToInstall -> state.info.isMandatory
            is AppUpdateUiState.Error -> state.showDialog && state.pendingInfo?.isMandatory == true
            else -> false
        }
    }

    fun checkForUpdates(silent: Boolean = false) {
        val currentState = _updateState.value
        if (currentState is AppUpdateUiState.Checking ||
            currentState is AppUpdateUiState.Downloading ||
            currentState is AppUpdateUiState.PermissionRequired ||
            currentState is AppUpdateUiState.ReadyToInstall
        ) {
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (silent && lastSilentCheckRealtimeMs != 0L && (now - lastSilentCheckRealtimeMs) < 15_000L) {
            return
        }
        if (silent) {
            lastSilentCheckRealtimeMs = now
        } else {
            _updateState.value = AppUpdateUiState.Checking
        }

        viewModelScope.launch {
            when (val result = AppUpdateManager.checkLatestRelease(context)) {
                is UpdateCheckResult.UpdateAvailable -> {
                    _updateState.value = AppUpdateUiState.Available(result.info)
                }
                is UpdateCheckResult.UpToDate -> {
                    _updateState.value = if (silent) {
                        AppUpdateUiState.Idle
                    } else {
                        AppUpdateUiState.UpToDate(currentVersionName)
                    }
                }
                is UpdateCheckResult.Error -> {
                    val cached = AppUpdateManager.getCachedMandatoryUpdate(context)
                    _updateState.value = when {
                        silent && _updateState.value is AppUpdateUiState.Available -> _updateState.value
                        silent && cached != null -> AppUpdateUiState.Available(cached)
                        silent -> AppUpdateUiState.Idle
                        cached != null -> AppUpdateUiState.Error(
                            message = result.message,
                            showDialog = true,
                            pendingInfo = cached
                        )
                        else -> AppUpdateUiState.Error(result.message, showDialog = false)
                    }
                }
            }
        }
    }

    fun downloadAndInstallUpdate(info: AppUpdateInfo) {
        if (_updateState.value is AppUpdateUiState.Downloading) return
        _updateState.value = AppUpdateUiState.Downloading(info, 0)

        viewModelScope.launch {
            val apkFile = AppUpdateManager.downloadApk(
                context = context,
                url = info.apkDownloadUrl,
                fileName = info.fileName
            ) { percent ->
                _updateState.value = AppUpdateUiState.Downloading(info, percent)
            }

            if (apkFile == null) {
                _updateState.value = AppUpdateUiState.Error(
                    message = "Gagal mengunduh pembaruan APK. Periksa koneksi internet Anda.",
                    showDialog = true,
                    pendingInfo = info
                )
                return@launch
            }

            if (!AppUpdateManager.canInstallPackages(context)) {
                _updateState.value = AppUpdateUiState.PermissionRequired(info, apkFile)
            } else {
                _updateState.value = AppUpdateUiState.ReadyToInstall(info, apkFile)
                AppUpdateManager.installApk(context, apkFile)
            }
        }
    }

    fun openInstallPermissionSettings() {
        AppUpdateManager.openInstallPermissionSettings(context)
    }

    fun retryInstallPendingApk() {
        val state = _updateState.value
        val (info, apkFile) = when (state) {
            is AppUpdateUiState.PermissionRequired -> state.info to state.apkFile
            is AppUpdateUiState.ReadyToInstall -> state.info to state.apkFile
            else -> return
        }
        if (!apkFile.exists()) {
            _updateState.value = AppUpdateUiState.Error(
                message = "File APK pembaruan sudah dihapus. Silakan unduh ulang.",
                showDialog = true,
                pendingInfo = info
            )
            return
        }
        if (!AppUpdateManager.canInstallPackages(context)) {
            _updateState.value = AppUpdateUiState.PermissionRequired(info, apkFile)
        } else {
            _updateState.value = AppUpdateUiState.ReadyToInstall(info, apkFile)
            AppUpdateManager.installApk(context, apkFile)
        }
    }

    fun dismissUpdateDialog() {
        if (isMandatoryUpdateLocked()) return
        _updateState.value = AppUpdateUiState.Idle
    }

    fun clearCacheStatusMessage() {
        _cacheStatusMessage.value = null
    }

    fun setAudioQuality(quality: String) {
        _audioQuality.value = quality
        prefs.edit().putString(PREF_AUDIO_QUALITY, quality).apply()
    }

    fun setBackgroundPlayback(enabled: Boolean) {
        _backgroundPlayback.value = enabled
        prefs.edit().putBoolean(PREF_BACKGROUND_PLAYBACK, enabled).apply()
    }

    fun setAudioOnlyMode(enabled: Boolean) {
        _audioOnlyMode.value = enabled
        prefs.edit().putBoolean(PREF_AUDIO_ONLY_MODE, enabled).apply()
    }

    fun setAutoNextEnabled(enabled: Boolean) {
        _autoNextEnabled.value = enabled
        prefs.edit().putBoolean(PREF_AUTO_NEXT, enabled).apply()
    }

    fun setDownloadPath(path: String) {
        _downloadPath.value = path
        prefs.edit().putString(PREF_DOWNLOAD_PATH, path).apply()
    }

    private fun dirSize(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        var size = 0L
        dir.walkTopDown().filter { it.isFile }.forEach { size += it.length() }
        return size
    }

    private fun formatSize(bytes: Long): String {
        return when {
            bytes >= 1024L * 1024L * 1024L -> String.format("%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
            bytes >= 1024L * 1024L -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
            bytes >= 1024L -> String.format("%.0f KB", bytes / 1024.0)
            else -> "$bytes B"
        }
    }

    private fun clearDirContents(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        var freed = 0L
        val children = dir.listFiles() ?: return 0L
        for (child in children) {
            if (child.isDirectory) {
                freed += clearDirContents(child)
                child.delete()
            } else if (child.isFile) {
                val len = child.length()
                if (child.delete()) {
                    freed += len
                }
            }
        }
        return freed
    }

    fun calculateStorageUsage() {
        viewModelScope.launch {
            val (downloadBytes, cacheBytes) = withContext(Dispatchers.IO) {
                val musicDir = context.getExternalFilesDir(Environment.DIRECTORY_MUSIC)
                val moviesDir = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES)
                val publicKiffly = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "KifflyMusic"
                )
                val downloads = dirSize(musicDir) + dirSize(moviesDir) + dirSize(publicKiffly)
                val cache = dirSize(context.cacheDir) + dirSize(context.externalCacheDir) + dirSize(context.codeCacheDir)
                downloads to cache
            }
            _storageUsedFormatted.value = formatSize(downloadBytes + cacheBytes)
            _cacheSizeFormatted.value = formatSize(cacheBytes)
        }
    }

    fun clearCache() {
        if (_isClearingCache.value) return
        viewModelScope.launch {
            _isClearingCache.value = true
            var freedBytes = 0L
            withContext(Dispatchers.IO) {
                try {
                    freedBytes += clearDirContents(context.cacheDir)
                    freedBytes += clearDirContents(context.externalCacheDir)
                    freedBytes += clearDirContents(context.codeCacheDir)
                    File(context.cacheDir, "yt_audio_cache").mkdirs()
                } catch (_: Exception) {
                }
            }
            val (downloadBytes, cacheBytes) = withContext(Dispatchers.IO) {
                val musicDir = context.getExternalFilesDir(Environment.DIRECTORY_MUSIC)
                val moviesDir = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES)
                val publicKiffly = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "KifflyMusic"
                )
                val downloads = dirSize(musicDir) + dirSize(moviesDir) + dirSize(publicKiffly)
                val cache = dirSize(context.cacheDir) + dirSize(context.externalCacheDir) + dirSize(context.codeCacheDir)
                downloads to cache
            }
            _storageUsedFormatted.value = formatSize(downloadBytes + cacheBytes)
            _cacheSizeFormatted.value = formatSize(cacheBytes)
            _cacheStatusMessage.value = if (freedBytes > 0L) {
                "Cache berhasil dibersihkan (${formatSize(freedBytes)} dibebaskan)"
            } else {
                "Cache aplikasi sudah bersih"
            }
            _isClearingCache.value = false
        }
    }

    // YouTube Account Login State & Actions
    private val fallbackAuthState = MutableStateFlow(YouTubeAuthState())
    val youtubeAuthState: StateFlow<YouTubeAuthState> =
        youtubeAuthManager?.authState ?: fallbackAuthState.asStateFlow()

    private val fallbackMusicOnly = MutableStateFlow(
        prefs.getBoolean(YouTubeAuthManager.PREF_MUSIC_ONLY_RECS, true)
    )
    val musicOnlyRecommendations: StateFlow<Boolean> =
        youtubeAuthManager?.musicOnlyRecommendations ?: fallbackMusicOnly.asStateFlow()

    fun setMusicOnlyRecommendations(enabled: Boolean) {
        if (youtubeAuthManager != null) {
            youtubeAuthManager.setMusicOnlyRecommendations(enabled)
        } else {
            fallbackMusicOnly.value = enabled
            prefs.edit().putBoolean(YouTubeAuthManager.PREF_MUSIC_ONLY_RECS, enabled).apply()
        }
    }

    private val _isSyncingYouTube = MutableStateFlow(false)
    val isSyncingYouTube: StateFlow<Boolean> = _isSyncingYouTube.asStateFlow()

    private val _youtubeStatusMessage = MutableStateFlow<String?>(null)
    val youtubeStatusMessage: StateFlow<String?> = _youtubeStatusMessage.asStateFlow()

    fun clearYouTubeStatusMessage() {
        _youtubeStatusMessage.value = null
    }

    fun syncYouTubeAccount() {
        val service = youtubeAccountService ?: return
        val manager = youtubeAuthManager ?: return
        if (!manager.isLoggedIn() || _isSyncingYouTube.value) return
        _isSyncingYouTube.value = true
        viewModelScope.launch {
            val result = service.fetchAccountProfile()
            result.onSuccess { profile ->
                manager.updateProfile(profile)
                _youtubeStatusMessage.value = "Akun YouTube tersinkron: ${profile.name}"
            }.onFailure { err ->
                _youtubeStatusMessage.value = err.message ?: "Gagal menyinkronkan akun YouTube"
            }
            _isSyncingYouTube.value = false
        }
    }

    fun logoutYouTube() {
        youtubeAuthManager?.clearSession(clearWebViewCookies = true)
        _youtubeStatusMessage.value = "Berhasil keluar dari akun YouTube"
    }
}

class SettingsViewModelFactory(
    private val context: Context,
    private val apiClient: ApiClient,
    private val youtubeAuthManager: YouTubeAuthManager? = null,
    private val youtubeAccountService: YouTubeAccountService? = null
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return SettingsViewModel(context, apiClient, youtubeAuthManager, youtubeAccountService) as T
    }
}
