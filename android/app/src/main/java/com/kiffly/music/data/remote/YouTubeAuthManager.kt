package com.kiffly.music.data.remote

import android.content.Context
import android.content.SharedPreferences
import android.webkit.CookieManager
import com.kiffly.music.data.model.YouTubeAccountProfile
import com.kiffly.music.data.model.YouTubeAuthState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest

object YouTubeAuthUtils {

    private val AUTH_COOKIE_KEYS = listOf("SAPISID", "__Secure-3PAPISID", "__Secure-1PAPISID")

    fun extractCookieValue(cookieHeader: String, name: String): String? {
        if (cookieHeader.isBlank()) return null
        val pairs = cookieHeader.split(";")
        for (pair in pairs) {
            val idx = pair.indexOf('=')
            if (idx <= 0) continue
            val key = pair.substring(0, idx).trim()
            if (key == name) {
                val value = pair.substring(idx + 1).trim()
                if (value.isNotEmpty()) return value
            }
        }
        return null
    }

    fun hasRequiredYouTubeAuthCookies(cookieHeader: String): Boolean {
        if (cookieHeader.isBlank()) return false
        return AUTH_COOKIE_KEYS.any { extractCookieValue(cookieHeader, it) != null }
    }

    fun sha1Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(input.toByteArray(Charsets.UTF_8))
        val hex = StringBuilder(digest.size * 2)
        for (byte in digest) {
            val v = byte.toInt() and 0xFF
            hex.append("0123456789abcdef"[v ushr 4])
            hex.append("0123456789abcdef"[v and 0x0F])
        }
        return hex.toString()
    }

    fun generateSapiSidHash(
        sapiSid: String,
        origin: String = "https://www.youtube.com",
        timestampSeconds: Long = System.currentTimeMillis() / 1000L
    ): String {
        val hash = sha1Hex("$timestampSeconds $sapiSid $origin")
        return "${timestampSeconds}_$hash"
    }

    fun buildAuthorizationHeader(
        cookieHeader: String,
        origin: String = "https://www.youtube.com",
        timestampSeconds: Long = System.currentTimeMillis() / 1000L
    ): String? {
        val sapiSid = extractCookieValue(cookieHeader, "SAPISID")
            ?: extractCookieValue(cookieHeader, "__Secure-3PAPISID")
            ?: extractCookieValue(cookieHeader, "__Secure-1PAPISID")
            ?: return null

        val parts = mutableListOf<String>()
        parts.add("SAPISIDHASH ${generateSapiSidHash(sapiSid, origin, timestampSeconds)}")

        extractCookieValue(cookieHeader, "__Secure-1PAPISID")?.let { sid1p ->
            parts.add("SAPISID1PHASH ${generateSapiSidHash(sid1p, origin, timestampSeconds)}")
        }
        extractCookieValue(cookieHeader, "__Secure-3PAPISID")?.let { sid3p ->
            parts.add("SAPISID3PHASH ${generateSapiSidHash(sid3p, origin, timestampSeconds)}")
        }

        return parts.joinToString(" ")
    }

    fun mergeCookieHeaders(vararg headers: String?): String {
        val map = LinkedHashMap<String, String>()
        for (header in headers) {
            if (header.isNullOrBlank()) continue
            for (part in header.split(";")) {
                val idx = part.indexOf('=')
                if (idx <= 0) continue
                val key = part.substring(0, idx).trim()
                val value = part.substring(idx + 1).trim()
                if (key.isNotEmpty() && value.isNotEmpty()) {
                    map[key] = value
                }
            }
        }
        return map.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    fun sanitizePrivacyStatus(raw: String?): String {
        return when (raw?.trim()?.uppercase()) {
            "PUBLIC", "PUBLIK" -> "PUBLIC"
            "UNLISTED", "TIDAK PUBLIK", "TIDAK_PUBLIK" -> "UNLISTED"
            else -> "PRIVATE"
        }
    }

    fun privacyStatusLabel(status: String): String {
        return when (status.uppercase()) {
            "PUBLIC" -> "Publik"
            "UNLISTED" -> "Tidak Publik"
            else -> "Pribadi"
        }
    }

    fun normalizePlaylistId(rawId: String): String {
        val trimmed = rawId.trim()
        return if (trimmed.startsWith("VL") && trimmed.length > 2) {
            trimmed.substring(2)
        } else {
            trimmed
        }
    }
}

class YouTubeAuthManager(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val settingsPrefs: SharedPreferences =
        context.getSharedPreferences("kiffly_user_settings", Context.MODE_PRIVATE)

    companion object {
        const val PREFS_NAME = "kiffly_youtube_auth"
        const val PREF_MUSIC_ONLY_RECS = "pref_youtube_music_only_recs"
        private const val KEY_COOKIE = "yt_cookie_header"
        private const val KEY_ACCOUNT_NAME = "yt_account_name"
        private const val KEY_ACCOUNT_HANDLE = "yt_account_handle"
        private const val KEY_ACCOUNT_EMAIL = "yt_account_email"
        private const val KEY_AVATAR_URL = "yt_avatar_url"
        private const val KEY_API_KEY = "yt_innertube_api_key"
        private const val KEY_CLIENT_VERSION = "yt_innertube_client_version"
        private const val KEY_VISITOR_DATA = "yt_visitor_data"
        private const val KEY_AUTH_USER = "yt_auth_user"
        private const val KEY_DELEGATED_SESSION_ID = "yt_delegated_session_id"
        private const val KEY_LAST_SYNCED = "yt_last_synced_at"
    }

    private val _authState = MutableStateFlow(loadAuthState())
    val authState: StateFlow<YouTubeAuthState> = _authState.asStateFlow()

    private val _musicOnlyRecommendations = MutableStateFlow(
        settingsPrefs.getBoolean(PREF_MUSIC_ONLY_RECS, true)
    )
    val musicOnlyRecommendations: StateFlow<Boolean> = _musicOnlyRecommendations.asStateFlow()

    fun isMusicOnlyRecommendationsEnabled(): Boolean = _musicOnlyRecommendations.value

    fun setMusicOnlyRecommendations(enabled: Boolean) {
        _musicOnlyRecommendations.value = enabled
        settingsPrefs.edit().putBoolean(PREF_MUSIC_ONLY_RECS, enabled).apply()
    }

    private fun loadAuthState(): YouTubeAuthState {
        val cookie = prefs.getString(KEY_COOKIE, "").orEmpty()
        val hasValidCookie = YouTubeAuthUtils.hasRequiredYouTubeAuthCookies(cookie)
        return YouTubeAuthState(
            isLoggedIn = hasValidCookie,
            accountName = prefs.getString(KEY_ACCOUNT_NAME, "").orEmpty(),
            accountHandle = prefs.getString(KEY_ACCOUNT_HANDLE, "").orEmpty(),
            accountEmail = prefs.getString(KEY_ACCOUNT_EMAIL, "").orEmpty(),
            avatarUrl = prefs.getString(KEY_AVATAR_URL, "").orEmpty(),
            hasValidCookie = hasValidCookie,
            lastSyncedAt = prefs.getLong(KEY_LAST_SYNCED, 0L)
        )
    }

    fun isLoggedIn(): Boolean = _authState.value.isLoggedIn

    fun getCookieHeader(): String = prefs.getString(KEY_COOKIE, "").orEmpty()

    fun getCachedApiKey(): String = prefs.getString(KEY_API_KEY, "").orEmpty()

    fun getCachedClientVersion(): String =
        prefs.getString(KEY_CLIENT_VERSION, "").orEmpty().ifBlank { "2.20241201.00.00" }

    fun getCachedVisitorData(): String = prefs.getString(KEY_VISITOR_DATA, "").orEmpty()

    fun getCachedAuthUser(): String = prefs.getString(KEY_AUTH_USER, "0").orEmpty().ifBlank { "0" }

    fun getCachedDelegatedSessionId(): String = prefs.getString(KEY_DELEGATED_SESSION_ID, "").orEmpty()

    fun saveCookieSession(
        cookieHeader: String,
        profile: YouTubeAccountProfile? = null
    ) {
        val merged = cookieHeader.trim()
        val editor = prefs.edit().putString(KEY_COOKIE, merged)
        if (profile != null) {
            if (profile.name.isNotBlank()) editor.putString(KEY_ACCOUNT_NAME, profile.name)
            editor.putString(KEY_ACCOUNT_HANDLE, profile.handle)
            editor.putString(KEY_ACCOUNT_EMAIL, profile.email)
            editor.putString(KEY_AVATAR_URL, profile.avatarUrl)
            if (profile.apiKey.isNotBlank()) editor.putString(KEY_API_KEY, profile.apiKey)
            if (profile.clientVersion.isNotBlank()) editor.putString(KEY_CLIENT_VERSION, profile.clientVersion)
            if (profile.visitorData.isNotBlank()) editor.putString(KEY_VISITOR_DATA, profile.visitorData)
            editor.putString(KEY_AUTH_USER, profile.authUser.ifBlank { "0" })
            editor.putString(KEY_DELEGATED_SESSION_ID, profile.delegatedSessionId)
            editor.putLong(KEY_LAST_SYNCED, System.currentTimeMillis())
        } else {
            editor.putLong(KEY_LAST_SYNCED, System.currentTimeMillis())
        }
        editor.apply()
        _authState.value = loadAuthState()
    }

    fun updateProfile(profile: YouTubeAccountProfile) {
        val editor = prefs.edit()
        if (profile.name.isNotBlank()) editor.putString(KEY_ACCOUNT_NAME, profile.name)
        if (profile.handle.isNotBlank()) editor.putString(KEY_ACCOUNT_HANDLE, profile.handle)
        if (profile.email.isNotBlank()) editor.putString(KEY_ACCOUNT_EMAIL, profile.email)
        if (profile.avatarUrl.isNotBlank()) editor.putString(KEY_AVATAR_URL, profile.avatarUrl)
        if (profile.apiKey.isNotBlank()) editor.putString(KEY_API_KEY, profile.apiKey)
        if (profile.clientVersion.isNotBlank()) editor.putString(KEY_CLIENT_VERSION, profile.clientVersion)
        if (profile.visitorData.isNotBlank()) editor.putString(KEY_VISITOR_DATA, profile.visitorData)
        editor.putString(KEY_AUTH_USER, profile.authUser.ifBlank { "0" })
        editor.putString(KEY_DELEGATED_SESSION_ID, profile.delegatedSessionId)
        editor.putLong(KEY_LAST_SYNCED, System.currentTimeMillis())
        editor.apply()
        _authState.value = loadAuthState()
    }

    fun updateSessionConfig(
        apiKey: String,
        clientVersion: String,
        visitorData: String = "",
        authUser: String = "0",
        delegatedSessionId: String = ""
    ) {
        val editor = prefs.edit()
        if (apiKey.isNotBlank()) editor.putString(KEY_API_KEY, apiKey)
        if (clientVersion.isNotBlank()) editor.putString(KEY_CLIENT_VERSION, clientVersion)
        if (visitorData.isNotBlank()) editor.putString(KEY_VISITOR_DATA, visitorData)
        if (authUser.isNotBlank()) editor.putString(KEY_AUTH_USER, authUser)
        if (delegatedSessionId.isNotBlank()) editor.putString(KEY_DELEGATED_SESSION_ID, delegatedSessionId)
        editor.apply()
    }

    fun buildAuthHeaders(
        cookieHeaderOverride: String? = null,
        origin: String = "https://www.youtube.com"
    ): Map<String, String> {
        val cookie = cookieHeaderOverride ?: getCookieHeader()
        val headers = LinkedHashMap<String, String>()
        if (cookie.isNotBlank()) {
            headers["Cookie"] = cookie
            YouTubeAuthUtils.buildAuthorizationHeader(cookie, origin)?.let { auth ->
                headers["Authorization"] = auth
            }
        }
        headers["Origin"] = origin
        headers["X-Origin"] = origin
        headers["Referer"] = "$origin/"
        headers["X-Goog-AuthUser"] = getCachedAuthUser()
        headers["X-YouTube-Client-Name"] = "1"
        val clientVer = getCachedClientVersion()
        if (clientVer.isNotBlank()) {
            headers["X-YouTube-Client-Version"] = clientVer
        }
        val visitorData = getCachedVisitorData()
        if (visitorData.isNotBlank()) {
            headers["X-Goog-Visitor-Id"] = visitorData
        }
        return headers
    }

    fun clearSession(clearWebViewCookies: Boolean = true) {
        prefs.edit().clear().apply()
        _authState.value = YouTubeAuthState()
        if (clearWebViewCookies) {
            runCatching {
                val cm = CookieManager.getInstance()
                cm.removeAllCookies(null)
                cm.flush()
            }
        }
    }
}
