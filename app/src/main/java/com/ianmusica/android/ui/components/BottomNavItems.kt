package com.ianmusica.android.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.ui.graphics.vector.ImageVector
import com.ianmusica.android.navigation.Screen

data class BottomNavItem(
    val route: Screen,
    val title: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

val BottomNavItems = listOf(
    BottomNavItem(Screen.Listen, "现在就听", Icons.Filled.Home, Icons.Outlined.Home),
    BottomNavItem(Screen.Browse, "浏览", Icons.Filled.Explore, Icons.Outlined.Explore),
    BottomNavItem(Screen.Library, "资料库", Icons.Filled.LibraryMusic, Icons.Outlined.LibraryMusic)
)
