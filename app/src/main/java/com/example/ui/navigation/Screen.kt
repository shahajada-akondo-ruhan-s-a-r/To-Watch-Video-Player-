package com.example.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.graphics.vector.ImageVector

import android.net.Uri
import androidx.annotation.StringRes
import com.example.R

sealed class Screen(
    val route: String,
    val title: String,
    @param:StringRes val titleRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    object Home : Screen("home", "Home", R.string.nav_home, Icons.Filled.Home, Icons.Outlined.Home)
    object Videos : Screen("videos", "Videos", R.string.nav_videos, Icons.Filled.VideoLibrary, Icons.Outlined.VideoLibrary)
    object Folders : Screen("folders", "Folders", R.string.nav_folders, Icons.Filled.Folder, Icons.Outlined.Folder)
    object Library : Screen("library", "Library", R.string.nav_library, Icons.Filled.Bookmarks, Icons.Outlined.Bookmarks)
    object Settings : Screen("settings", "Settings", R.string.nav_settings, Icons.Filled.Settings, Icons.Outlined.Settings)

    // Secondary destinations
    companion object {
        const val ROUTE_PLAYER = "player/{videoId}"
        const val ROUTE_FOLDER_DETAIL = "folder_detail/{folderName}"
        const val ROUTE_SEARCH = "search"
        const val ROUTE_DUPLICATES = "duplicates"
        const val ROUTE_STORAGE_ANALYZER = "storage_analyzer"
        const val ROUTE_PRIVATE_VAULT = "private_vault"
        const val ROUTE_PLAYLISTS = "playlists"
        const val ROUTE_PLAYLIST_DETAIL = "playlist_detail/{playlistId}/{playlistName}"
        const val ROUTE_SHARE = "share_hub"
        const val ROUTE_STREAMS = "network_streams"

        fun playerRoute(videoId: String): String = "player/${Uri.encode(videoId)}"
        fun folderDetailRoute(folderName: String): String = "folder_detail/${Uri.encode(folderName)}"
        fun playlistDetailRoute(playlistId: Long, playlistName: String): String = "playlist_detail/$playlistId/${Uri.encode(playlistName)}"

        val bottomNavItems = listOf(Home, Videos, Folders, Library)
        val railNavItems = listOf(Home, Videos, Folders, Library, Settings)
    }
}
