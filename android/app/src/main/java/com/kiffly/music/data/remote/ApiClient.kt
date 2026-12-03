package com.kiffly.music.data.remote

import android.content.Context
import android.content.SharedPreferences
import com.kiffly.music.BuildConfig
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

class ApiClient(private val context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("kiffly_settings", Context.MODE_PRIVATE)

    companion object {
        const val PREF_BASE_URL = "pref_base_url"
        const val PREF_AI_SERVER_URL = "pref_ai_server_url"
        const val PREF_MVSEP_TOKEN = "pref_mvsep_token"
        const val DEFAULT_BASE_URL = "http://192.168.100.112:8000/"
    }

    var baseUrl: String
        get() {
            var url = prefs.getString(PREF_BASE_URL, DEFAULT_BASE_URL) ?: DEFAULT_BASE_URL
            if (url.contains("10.0.2.2") || url.contains("10.119.228.9")) {
                url = DEFAULT_BASE_URL
                prefs.edit().putString(PREF_BASE_URL, url).apply()
            }
            if (!url.endsWith("/")) {
                url += "/"
            }
            return url
        }
        set(value) {
            var url = value.trim()
            if (!url.endsWith("/")) {
                url += "/"
            }
            prefs.edit().putString(PREF_BASE_URL, url).apply()
            rebuildApi(url)
        }

    var aiServerUrl: String
        get() {
            val saved = prefs.getString(PREF_AI_SERVER_URL, "")?.trim().orEmpty()
            val raw = saved.ifBlank { baseUrl }
            return if (raw.endsWith("/")) raw else "$raw/"
        }
        set(value) {
            var url = value.trim()
            if (url.isNotEmpty()) {
                if (!url.startsWith("http://") && !url.startsWith("https://")) {
                    url = "https://$url"
                }
                if (!url.endsWith("/")) {
                    url += "/"
                }
            }
            prefs.edit().putString(PREF_AI_SERVER_URL, url).apply()
            _aiApi = null
        }

    var mvsepApiToken: String
        get() = prefs.getString(PREF_MVSEP_TOKEN, "")?.trim().orEmpty()
            .ifBlank { BuildConfig.DEFAULT_MVSEP_TOKEN }
        set(value) {
            prefs.edit().putString(PREF_MVSEP_TOKEN, value.trim()).apply()
        }

    private var _api: BackendApi? = null
    private var _aiApi: BackendApi? = null

    val api: BackendApi
        get() {
            if (_api == null) {
                _api = createApi(baseUrl, ioTimeoutSec = 60L)
            }
            return _api!!
        }

    val aiApi: BackendApi
        get() {
            if (_aiApi == null) {
                _aiApi = createApi(aiServerUrl, ioTimeoutSec = 180L)
            }
            return _aiApi!!
        }

    private fun rebuildApi(newUrl: String) {
        _api = createApi(newUrl, ioTimeoutSec = 60L)
        if (prefs.getString(PREF_AI_SERVER_URL, "").isNullOrBlank()) {
            _aiApi = null
        }
    }

    private fun createApi(url: String, ioTimeoutSec: Long): BackendApi {
        val logging = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC
        }

        val okHttpClient = OkHttpClient.Builder()
            .addInterceptor(logging)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(ioTimeoutSec, TimeUnit.SECONDS)
            .writeTimeout(ioTimeoutSec, TimeUnit.SECONDS)
            .build()

        return Retrofit.Builder()
            .baseUrl(url)
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(BackendApi::class.java)
    }
}
