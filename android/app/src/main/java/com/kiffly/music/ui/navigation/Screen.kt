package com.kiffly.music.ui.navigation

import android.net.Uri

sealed class Screen(val route: String) {
    object Splash : Screen("splash")
    object Home : Screen("home")
    object Search : Screen("search")
    object LocalMusic : Screen("local_music")
    object NowPlaying : Screen("now_playing")
    object Playlists : Screen("playlists")
    object PlaylistDetail : Screen("playlist_detail/{playlistId}/{playlistName}") {
        fun createRoute(playlistId: Long, playlistName: String): String {
            return "playlist_detail/$playlistId/${Uri.encode(playlistName)}"
        }
    }
    object Downloads : Screen("downloads")
    object DownloadManager : Screen("download_manager")
    object History : Screen("history")
    object Channel : Screen("channel")
    object Settings : Screen("settings")
}
