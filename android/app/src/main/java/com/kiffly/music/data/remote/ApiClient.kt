package com.kiffly.music.data.remote

import android.content.Context
import android.content.SharedPreferences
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

    private var _api: BackendApi? = null

    val api: BackendApi
        get() {
            if (_api == null) {
                _api = createApi(baseUrl)
            }
            return _api!!
        }

    private fun rebuildApi(newUrl: String) {
        _api = createApi(newUrl)
    }

    private fun createApi(url: String): BackendApi {
        val logging = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC
        }

        val okHttpClient = OkHttpClient.Builder()
            .addInterceptor(logging)
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()

        return Retrofit.Builder()
            .baseUrl(url)
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(BackendApi::class.java)
    }
}
