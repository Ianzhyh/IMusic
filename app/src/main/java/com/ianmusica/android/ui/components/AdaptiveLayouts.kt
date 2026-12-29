package com.ianmusica.android.ui.components

import androidx.activity.compose.LocalActivity
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import io.github.neoruaa.glasmio.scaffold.LocalGlasmioSidebarExpanded
import kotlin.math.roundToInt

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

/** ≥ 720dp 启用常规双栏分屏；若内容区含宽按钮组或侧边栏，建议传入稳态内容宽。 */
fun shouldUseDualPaneDetail(widthDp: Int): Boolean = widthDp >= 720

/**
 * 与 Glasmio `GlasmioAdaptiveNavigationScaffold` 完全同源的**稳态**分栏侧边栏宽度（dp）。
 *
 * - 仅依赖目标展开态 [sidebarExpanded] 与窗口尺寸，绝不读取逐帧动画 `LocalGlasmioSidebarInsets`；
 * - 侧边栏开关动画期间触发 0 次整页重组，消除 120Hz 重排抖动与动画中途双栏拆建闪跳；
 * - 当 `windowWidthDp - paneWidth < 320` 时侧边栏为覆盖抽屉（overlay），不侵占内容宽，返回 0。
 */
fun settledSidebarWidthDp(
    windowWidthDp: Int,
    windowHeightDp: Int,
    sidebarExpanded: Boolean,
): Int {
    if (!sidebarExpanded || windowWidthDp < 600) return 0
    val maxSidebar = if (windowWidthDp < windowHeightDp) 320f else 400f
    val paneWidth = (windowWidthDp * 0.3125f).coerceIn(280f, maxSidebar).roundToInt()
    return if (windowWidthDp - paneWidth < 320) 0 else paneWidth
}

/**
 * 当前内容区稳态可用宽度（dp）：整窗宽度扣除稳态分栏侧边栏宽度（绝不读取逐帧动画 insets）。
 */
@Composable
fun rememberSettledContentWidthDp(): Int {
    val config = LocalConfiguration.current
    val sidebarExpanded = LocalGlasmioSidebarExpanded.current
    val sidebarW = settledSidebarWidthDp(
        windowWidthDp = config.screenWidthDp,
        windowHeightDp = config.screenHeightDp,
        sidebarExpanded = sidebarExpanded,
    )
    return (config.screenWidthDp - sidebarW).coerceAtLeast(320)
}

/**
 * 平板网格列数 —— 按**内容可用宽度**（已扣侧栏）而非整窗宽度计算。
 */
fun tabletGridColumns(contentWidthDp: Int): Int = when {
    contentWidthDp >= 1200 -> 5
    contentWidthDp >= 900 -> 4
    contentWidthDp >= 600 -> 3
    else -> 2
}

/** 平板网格单卡宽度上限（dp）。 */
const val TabletGridCardMaxWidthDp: Int = 220

/** 弹窗 / 模态抽屉在平板上的最大舒适宽度（iPadOS sheet 规范）。 */
const val TabletModalSheetMaxWidthDp: Int = 580

/** 宽屏平板单列分组列表/表单/聊天的舒适阅读最大宽度（dp）。 */
const val TabletReadableMaxWidthDp: Int = 760

/** 宽屏平板编辑/排序分组列表的最大舒适宽度（dp），避免拖把与标题相距过远。 */
const val TabletCompactEditMaxWidthDp: Int = 680

/** 手机紧凑横屏判定（高度不足 480dp 时需压缩纵高并隐藏次要控件）。 */
fun isCompactLandscape(widthDp: Int, heightDp: Int): Boolean =
    widthDp > heightDp && heightDp in 1..479

/** 歌单/专辑详情页双栏阈值：常规平板 >= 820dp，手机紧凑横屏 >= 600dp 即开启左右双栏避免大封面占满纵高。 */
fun shouldUsePlaylistDualPane(contentWidthDp: Int, compactLandscape: Boolean): Boolean =
    contentWidthDp >= 820 || (compactLandscape && contentWidthDp >= 600)

/** 歌手详情页双栏阈值：常规平板 >= 840dp，手机紧凑横屏 >= 640dp 开启左写真右榜单双栏。 */
fun shouldUseArtistDualPane(contentWidthDp: Int, compactLandscape: Boolean): Boolean =
    contentWidthDp >= 840 || (compactLandscape && contentWidthDp >= 640)

/** 设置页双栏阈值：常规平板 >= 780dp，手机紧凑横屏 >= 640dp 开启左目录右详情双栏。 */
fun shouldUseSettingsDualPane(contentWidthDp: Int, compactLandscape: Boolean): Boolean =
    contentWidthDp >= 780 || (compactLandscape && contentWidthDp >= 640)

/** 歌单/专辑详情页双栏左栏封面最大边长（dp）：手机横屏随可用纵高自适应压缩，确保封面 + 标题 + 播放按钮同屏可见。 */
fun playlistDualPaneMaxCoverDp(screenHeightDp: Int, compactLandscape: Boolean): Int =
    if (compactLandscape) (screenHeightDp - 220).coerceIn(112, 168) else 260

/** 手机横屏全屏播放页双栏态左侧横向头图封面尺寸（dp）：数学钳位确保任意 320~479dp 高度均零纵向溢出。 */
fun compactLandscapePlayerHeaderCoverDp(
    leftPaneWidthDp: Float,
    availableHeightDp: Float,
    hasPlaybackError: Boolean,
): Float {
    val chromeBelowHeader = 164f + if (hasPlaybackError) 40f else 0f
    val maxByHeight = availableHeightDp - chromeBelowHeader
    val maxByWidth = leftPaneWidthDp * 0.38f
    return minOf(maxByHeight, maxByWidth).coerceIn(72f, 132f)
}

/** 手机横屏全屏播放页纯封面舞台态（右侧面板收起时）左栏大封面尺寸（dp）。 */
fun compactLandscapePlayerStageCoverDp(
    availableWidthDp: Float,
    availableHeightDp: Float,
): Float {
    val maxByHeight = availableHeightDp - 20f
    val maxByWidth = availableWidthDp * 0.40f
    return minOf(maxByHeight, maxByWidth).coerceIn(140f, 280f)
}

/** 手机横屏播放页右侧逐字歌词的舒适字号缩放倍率，让 320~479dp 矮屏一屏完整呈现 4~5 行歌词。 */
fun compactLandscapeLyricFontScaleMultiplier(screenHeightDp: Int): Float = when {
    screenHeightDp <= 350 -> 0.76f
    screenHeightDp <= 390 -> 0.82f
    else -> 0.88f
}

fun adaptiveHorizontalPaddingDp(widthSizeClass: WindowWidthSizeClass): Int = when (widthSizeClass) {
    WindowWidthSizeClass.Expanded -> 20
    WindowWidthSizeClass.Medium -> 20
    else -> 16
}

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
