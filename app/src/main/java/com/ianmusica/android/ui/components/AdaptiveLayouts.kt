package com.ianmusica.android.ui.components

import androidx.activity.compose.LocalActivity
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration

/**
 * 响应式布局工具集（手机 / 折叠屏 / 平板统一适配）：
 *
 * - Compact（< 600dp，手机竖屏）：经典底栏与单栏流。
 * - Medium / Expanded（≥ 600dp，平板竖屏/横屏、折叠屏展开态）：启用 iPadOS 风格自适应布局
 *   （顶部 [GlasmioTabBar] + 可折叠 [GlasmioSidebar] + 居中 720dp 宽版迷你播放器 + 双栏播控歌词页）。
 * - 紧凑矮横屏（width > height 且 height < 480dp，手机横屏）：全屏播放页自动切紧凑双栏以防纵高截断。
 *
 * 纯函数刻意从 Composable 上下文中抽离，便于单测覆盖。
 */

fun adaptiveGridColumns(widthSizeClass: WindowWidthSizeClass): Int = when (widthSizeClass) {
    WindowWidthSizeClass.Compact -> 2
    WindowWidthSizeClass.Medium -> 3
    WindowWidthSizeClass.Expanded -> 4
    else -> 2
}

fun shouldUseNavigationRail(widthSizeClass: WindowWidthSizeClass): Boolean =
    widthSizeClass == WindowWidthSizeClass.Expanded

/** ≥ 600dp（Medium / Expanded）即启用平板态壳层与宽版播放布局。 */
fun shouldUseTabletLayout(widthSizeClass: WindowWidthSizeClass): Boolean =
    widthSizeClass != WindowWidthSizeClass.Compact

/** ≥ 720dp 启用歌手 / 歌单 / 专辑 / 设置双栏分屏，涵盖平板横屏与大平板竖屏。 */
fun shouldUseDualPaneDetail(widthDp: Int): Boolean = widthDp >= 720

/**
 * 平板网格列数 —— 按**内容可用宽度**（已扣侧栏）而非整窗宽度计算。
 *
 * iPadOS 的做法是"屏越宽列越多、卡片尺寸基本恒定"，而原先按整窗宽 + `weight(1f)` 分配
 * 会让卡片随屏宽线性拉大（纯拉伸）。用 [contentWidthDp] 传入页面实际可用宽度即可避免。
 */
fun tabletGridColumns(contentWidthDp: Int): Int = when {
    contentWidthDp >= 1200 -> 5
    contentWidthDp >= 900 -> 4
    contentWidthDp >= 600 -> 3
    else -> 2
}

/**
 * 平板网格单卡宽度上限（dp）。
 *
 * 列数由 [tabletGridColumns] 决定后，卡片仍用 `weight(1f)` 填满会随屏宽继续拉大；
 * 加此上限并让行内 `Arrangement.Start` 靠左，右侧留白而非拉伸。
 */
const val TabletGridCardMaxWidthDp: Int = 220

/** 手机紧凑横屏判定（高度不足 480dp 时需压缩纵高并隐藏次要控件）。 */
fun isCompactLandscape(widthDp: Int, heightDp: Int): Boolean =
    widthDp > heightDp && heightDp in 1..479

fun adaptiveHorizontalPaddingDp(widthSizeClass: WindowWidthSizeClass): Int = when (widthSizeClass) {
    WindowWidthSizeClass.Expanded -> 20
    WindowWidthSizeClass.Medium -> 20
    else -> 16
}

/** 弹窗 / 模态抽屉在平板上的最大舒适宽度（iPadOS sheet 规范）。 */
const val TabletModalSheetMaxWidthDp: Int = 580

@OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
@Composable
fun rememberWindowWidthSizeClass(): WindowWidthSizeClass {
    val activity = LocalActivity.current ?: return WindowWidthSizeClass.Compact
    return calculateWindowSizeClass(activity).widthSizeClass
}

@Composable
fun rememberIsTabletLayout(): Boolean = shouldUseTabletLayout(rememberWindowWidthSizeClass())

@Composable
fun rememberIsCompactLandscape(): Boolean {
    val config = LocalConfiguration.current
    return isCompactLandscape(config.screenWidthDp, config.screenHeightDp)
}
