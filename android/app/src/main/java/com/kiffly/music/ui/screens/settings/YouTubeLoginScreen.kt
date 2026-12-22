package com.kiffly.music.ui.screens.settings

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.kiffly.music.data.remote.YouTubeAccountService
import com.kiffly.music.data.remote.YouTubeAuthManager
import com.kiffly.music.data.remote.YouTubeAuthUtils
import com.kiffly.music.ui.theme.CyanAccent
import com.kiffly.music.ui.theme.DarkBackground
import com.kiffly.music.ui.theme.DarkSurface
import com.kiffly.music.ui.theme.DarkSurfaceElevated
import com.kiffly.music.ui.theme.PrimaryPurple
import com.kiffly.music.ui.theme.SuccessGreen
import com.kiffly.music.ui.theme.TextMuted
import com.kiffly.music.ui.theme.TextPrimary
import com.kiffly.music.ui.theme.TextSecondary
import com.kiffly.music.ui.util.LocalScreenReaderEnabled
import com.kiffly.music.ui.util.talkBackDescription
import com.kiffly.music.ui.util.talkBackHeading
import com.kiffly.music.ui.util.talkBackSemantics
import kotlinx.coroutines.launch

private const val YOUTUBE_LOGIN_URL =
    "https://accounts.google.com/ServiceLogin?service=youtube&passive=true&continue=https%3A%2F%2Fwww.youtube.com%2F"

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YouTubeLoginScreen(
    authManager: YouTubeAuthManager?,
    accountService: YouTubeAccountService?,
    onLoginSuccess: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val screenReaderEnabled = LocalScreenReaderEnabled.current

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var pageProgress by remember { mutableIntStateOf(0) }
    var isFinalizing by remember { mutableStateOf(false) }
    var cookieDetected by remember { mutableStateOf(false) }
    var webViewError by remember { mutableStateOf<String?>(null) }
    var hasSubmittedLogin by remember { mutableStateOf(false) }

    fun collectCurrentYouTubeCookies(): String {
        return runCatching {
            val cm = CookieManager.getInstance()
            val c1 = cm.getCookie("https://www.youtube.com")
            val c2 = cm.getCookie("https://m.youtube.com")
            val c3 = cm.getCookie("https://youtube.com")
            YouTubeAuthUtils.mergeCookieHeaders(c1, c2, c3)
        }.getOrDefault("")
    }

    fun finalizeSession(manualTrigger: Boolean = false) {
        if (isFinalizing || hasSubmittedLogin) return
        val manager = authManager
        val service = accountService
        if (manager == null || service == null) {
            Toast.makeText(context, "Layanan login YouTube tidak tersedia", Toast.LENGTH_SHORT).show()
            return
        }

        val mergedCookies = collectCurrentYouTubeCookies()
        if (!YouTubeAuthUtils.hasRequiredYouTubeAuthCookies(mergedCookies)) {
            if (manualTrigger) {
                Toast.makeText(
                    context,
                    "Sesi login belum terdeteksi. Silakan selesaikan proses masuk Google terlebih dahulu.",
                    Toast.LENGTH_LONG
                ).show()
            }
            return
        }

        hasSubmittedLogin = true
        isFinalizing = true
        scope.launch {
            runCatching { CookieManager.getInstance().flush() }
            val profileResult = service.fetchAccountProfile(cookieHeaderOverride = mergedCookies)
            val profile = profileResult.getOrNull()
            manager.saveCookieSession(mergedCookies, profile)
            isFinalizing = false
            val accountLabel = profile?.name?.takeIf { it.isNotBlank() } ?: "Akun YouTube"
            Toast.makeText(
                context,
                "Berhasil masuk sebagai $accountLabel",
                Toast.LENGTH_SHORT
            ).show()
            onLoginSuccess()
        }
    }

    fun checkUrlAndCookies(url: String?) {
        val cookies = collectCurrentYouTubeCookies()
        val hasAuth = YouTubeAuthUtils.hasRequiredYouTubeAuthCookies(cookies)
        if (hasAuth) {
            cookieDetected = true
        }
        val lower = url.orEmpty().lowercase()
        val landedOnYouTube = lower.startsWith("https://www.youtube.com") ||
            lower.startsWith("https://m.youtube.com")
        if (hasAuth && landedOnYouTube && !isFinalizing && !hasSubmittedLogin) {
            finalizeSession(manualTrigger = false)
        }
    }

    BackHandler {
        val wv = webViewRef
        if (wv != null && wv.canGoBack() && !isFinalizing) {
            wv.goBack()
        } else {
            onBack()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                webViewRef?.stopLoading()
                webViewRef?.destroy()
                webViewRef = null
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBackground)
    ) {
        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(DarkSurface)
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = {
                    val wv = webViewRef
                    if (wv != null && wv.canGoBack() && !isFinalizing) {
                        wv.goBack()
                    } else {
                        onBack()
                    }
                },
                modifier = Modifier.talkBackSemantics(screenReaderEnabled) {
                    contentDescription = "Kembali"
                }
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = null,
                    tint = TextPrimary
                )
            }

            Spacer(modifier = Modifier.width(6.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Masuk Akun YouTube",
                    color = TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.talkBackHeading(screenReaderEnabled)
                )
                Text(
                    text = "Rekomendasi pribadi & kelola playlist",
                    color = CyanAccent,
                    fontSize = 11.sp
                )
            }

            IconButton(
                onClick = {
                    webViewError = null
                    webViewRef?.reload()
                },
                enabled = !isFinalizing,
                modifier = Modifier.talkBackSemantics(screenReaderEnabled) {
                    contentDescription = "Muat ulang halaman login"
                }
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = null,
                    tint = CyanAccent
                )
            }
        }

        // Security Info Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(DarkSurfaceElevated)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = null,
                tint = SuccessGreen,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Login dilakukan langsung di halaman resmi Google. Kata sandi tidak disimpan oleh aplikasi.",
                color = TextSecondary,
                fontSize = 11.sp,
                lineHeight = 14.sp
            )
        }

        if (pageProgress in 1..99 && !isFinalizing) {
            LinearProgressIndicator(
                progress = { pageProgress / 100f },
                color = CyanAccent,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // WebView Area
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            if (webViewError != null) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "Halaman login tidak dapat dimuat",
                        color = TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = webViewError ?: "Periksa koneksi internet Anda.",
                        color = TextMuted,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = {
                            webViewError = null
                            webViewRef?.loadUrl(YOUTUBE_LOGIN_URL)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = PrimaryPurple)
                    ) {
                        Text("Coba Lagi", color = Color.White)
                    }
                }
            } else {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        runCatching {
                            WebView(ctx).apply {
                                val cm = CookieManager.getInstance()
                                cm.setAcceptCookie(true)
                                cm.setAcceptThirdPartyCookies(this, true)

                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.databaseEnabled = true
                                settings.loadWithOverviewMode = true
                                settings.useWideViewPort = true
                                settings.setSupportZoom(true)
                                settings.builtInZoomControls = true
                                settings.displayZoomControls = false
                                // Clean "; wv" token so Google Sign-In renders cleanly inside WebView
                                val defaultUa = settings.userAgentString.orEmpty()
                                if (defaultUa.contains("; wv")) {
                                    settings.userAgentString = defaultUa
                                        .replace("; wv", "")
                                        .replace(Regex("Version/\\d+\\.\\d+\\s+"), "")
                                }

                                webChromeClient = object : WebChromeClient() {
                                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                        pageProgress = newProgress
                                    }
                                }

                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest?
                                    ): Boolean {
                                        val reqUrl = request?.url?.toString().orEmpty()
                                        if (reqUrl.startsWith("https://") || reqUrl.startsWith("http://")) {
                                            return false
                                        }
                                        return true
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        super.onPageFinished(view, url)
                                        checkUrlAndCookies(url)
                                    }

                                    override fun doUpdateVisitedHistory(
                                        view: WebView?,
                                        url: String?,
                                        isReload: Boolean
                                    ) {
                                        super.doUpdateVisitedHistory(view, url, isReload)
                                        checkUrlAndCookies(url)
                                    }
                                }

                                webViewRef = this
                                loadUrl(YOUTUBE_LOGIN_URL)
                            }
                        }.getOrElse { err ->
                            webViewError = "Android System WebView tidak tersedia (${err.message ?: "error"})."
                            WebView(ctx)
                        }
                    }
                )
            }

            if (isFinalizing) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(DarkBackground.copy(alpha = 0.88f)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = CyanAccent)
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "Menyimpan sesi & memuat profil YouTube...",
                            color = TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }

        // Bottom Manual Confirm Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(DarkSurface)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (cookieDetected) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = SuccessGreen,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Sesi terdeteksi! Ketuk Selesai.",
                        color = SuccessGreen,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                } else {
                    Text(
                        text = "Masuk lalu tunggu hingga halaman YouTube terbuka.",
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            Button(
                onClick = { finalizeSession(manualTrigger = true) },
                enabled = !isFinalizing,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (cookieDetected) SuccessGreen else PrimaryPurple
                ),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(
                    text = "Selesai",
                    color = if (cookieDetected) Color.Black else Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    modifier = Modifier.talkBackSemantics(screenReaderEnabled) {
                        contentDescription = talkBackDescription(
                            screenReaderEnabled,
                            "Selesai masuk dan sinkronkan akun YouTube"
                        ).orEmpty()
                    }
                )
            }
        }
    }
}
