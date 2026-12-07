package com.ianmusica.android.ui.components

import androidx.annotation.StringRes
import com.ianmusica.android.R
import com.ianmusica.android.navigation.Screen
import io.github.neoruaa.glasmio.icons.SfSymbol

/**
 * 底部导航条目。
 *
 * 迁移到 Glasmio 后，图标不再用 Material `ImageVector`，而是 SF Symbols 的语义名
 * （[SfSymbol]）：Glasmio 的 `SfIcon` 会用打包的 SFCompose 图形描出真实 iOS 字形，
 * 并参与玻璃透镜采样（Material 矢量图在透镜里是"贴纸"，不会折射）。
 */
data class BottomNavItem(
    val route: Screen,
    @StringRes val titleRes: Int,
    val symbol: SfSymbol,
    /** 压缩态（仅图标）时的符号；缺省与 [symbol] 相同。 */
    val compactSymbol: SfSymbol = symbol,
)

val BottomNavItems = listOf(
    // 首页：house（iOS 惯例的首页符号）
    BottomNavItem(Screen.Listen, R.string.nav_listen_now, SfSymbol.House, SfSymbol.HouseFilled),
    // 发现：safari（iOS 的"浏览/发现"符号，与 Material Explore 同语义）
    BottomNavItem(Screen.Browse, R.string.nav_browse, SfSymbol.Safari, SfSymbol.SafariFilled),
    // 媒体库：square.stack（iOS 的"资料库"符号）
    BottomNavItem(Screen.Library, R.string.nav_library, SfSymbol.SquareStack, SfSymbol.SquareStackFilled),
    // 设置：gearshape（iOS 26/27 已改用 gearshape 取代 gear）
    BottomNavItem(Screen.Settings, R.string.settings_title, SfSymbol.Gearshape, SfSymbol.Settings)
)