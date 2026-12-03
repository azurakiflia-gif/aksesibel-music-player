package com.kiffly.music.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kiffly.music.ui.navigation.Screen
import com.kiffly.music.ui.theme.DarkBackground
import com.kiffly.music.ui.theme.DarkSurface
import com.kiffly.music.ui.theme.PrimaryPurple
import com.kiffly.music.ui.theme.TextMuted
import com.kiffly.music.ui.theme.TextPrimary
import com.kiffly.music.ui.util.LocalScreenReaderEnabled
import com.kiffly.music.ui.util.talkBackSemantics

data class NavItem(
    val title: String,
    val route: String,
    val icon: ImageVector
)

val navItems = listOf(
    NavItem("Beranda", Screen.Home.route, Icons.Default.Home),
    NavItem("Playlist", Screen.Playlists.route, Icons.AutoMirrored.Filled.QueueMusic),
    NavItem("Unduhan", Screen.Downloads.route, Icons.Default.Download),
    NavItem("Lokal", Screen.LocalMusic.route, Icons.Default.Folder),
    NavItem("Pengaturan", Screen.Settings.route, Icons.Default.Settings)
)

@Composable
fun BottomNavBar(
    currentRoute: String?,
    onNavigate: (String) -> Unit
) {
    val screenReaderEnabled = LocalScreenReaderEnabled.current
    NavigationBar(
        containerColor = DarkSurface,
        tonalElevation = 8.dp
    ) {
        navItems.forEach { item ->
            val isSelected = currentRoute == item.route
            NavigationBarItem(
                selected = isSelected,
                onClick = {
                    if (currentRoute != item.route) {
                        onNavigate(item.route)
                    }
                },
                modifier = Modifier.talkBackSemantics(screenReaderEnabled) {
                    role = Role.Tab
                    contentDescription = item.title
                },
                icon = {
                    Icon(
                        imageVector = item.icon,
                        contentDescription = null,
                        tint = if (isSelected) PrimaryPurple else TextMuted
                    )
                },
                label = {
                    Text(
                        text = item.title,
                        color = if (isSelected) TextPrimary else TextMuted,
                        fontSize = 10.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                colors = NavigationBarItemDefaults.colors(
                    indicatorColor = Color.Transparent
                )
            )
        }
    }
}
