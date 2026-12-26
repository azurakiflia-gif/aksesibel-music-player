package com.kiffly.music

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.core.content.ContextCompat
import androidx.navigation.compose.rememberNavController
import com.kiffly.music.ui.navigation.KifflyNavHost
import com.kiffly.music.ui.theme.KifflyMusicTheme
import com.kiffly.music.ui.util.LocalScreenReaderEnabled
import com.kiffly.music.ui.util.rememberScreenReaderEnabled
import com.kiffly.music.ui.viewmodel.DownloadViewModel
import com.kiffly.music.ui.viewmodel.DownloadViewModelFactory
import com.kiffly.music.ui.viewmodel.MusicViewModel
import com.kiffly.music.ui.viewmodel.MusicViewModelFactory
import com.kiffly.music.ui.viewmodel.SettingsViewModel
import com.kiffly.music.ui.viewmodel.SettingsViewModelFactory

class MainActivity : ComponentActivity() {

    private val requestNotificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { _ -> }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Request notification permission for background playback notifications on Android 13+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                requestNotificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        val app = application as KifflyMusicApp

        val musicViewModel: MusicViewModel by viewModels {
            MusicViewModelFactory(
                app.musicRepository,
                app.downloadRepository,
                app.playbackManager,
                app.queueManager,
                app.applicationContext
            )
        }

        val downloadViewModel: DownloadViewModel by viewModels {
            DownloadViewModelFactory(
                app.musicRepository,
                app.downloadRepository,
                app.playbackManager
            )
        }

        val settingsViewModel: SettingsViewModel by viewModels {
            SettingsViewModelFactory(
                this,
                app.apiClient,
                app.youtubeAuthManager,
                app.youtubeAccountService
            )
        }

        setContent {
            KifflyMusicTheme {
                val screenReaderEnabled = rememberScreenReaderEnabled()
                CompositionLocalProvider(LocalScreenReaderEnabled provides screenReaderEnabled) {
                    val navController = rememberNavController()
                    KifflyNavHost(
                        navController = navController,
                        musicViewModel = musicViewModel,
                        downloadViewModel = downloadViewModel,
                        settingsViewModel = settingsViewModel
                    )
                }
            }
        }
    }
}
