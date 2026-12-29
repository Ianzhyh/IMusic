package com.ianmusica.android.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.ianmusica.android.R
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.GlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.LocalBlurBackdrop
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop as GlasmioLocalGlassBackdrop
import io.github.neoruaa.glasmio.glass.LocalIosToolbarActionGroup
import io.github.neoruaa.glasmio.glass.rememberSharedGlassBackdrop
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.layerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCanvasBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop
import io.github.neoruaa.glasmio.glass.trackBackdropPosition
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioBottomSheet
import io.github.neoruaa.glasmio.ui.GlasmioIconButton
import io.github.neoruaa.glasmio.ui.GlasmioSheetState
import io.github.neoruaa.glasmio.ui.LocalGlasmioRealtimeSheetGlass
import io.github.neoruaa.glasmio.ui.rememberGlasmioSheetState

// Nested modals retain the outer presenter backdrop instead of inheriting a sheet-local menu source.
internal val LocalIanSheetPresenterBackdrop = staticCompositionLocalOf<Backdrop?> { null }

/**
 * 统一封装 [GlasmioBottomSheet]，把「抽屉内部的光学层级」分清：
 *
 * **抽屉 = 两层**：Glasmio 壳体（`GlasmioSheetSurface`，采样 presenter 并做模糊/着色）
 * + 抽屉内容（分组列表、行、文字、图标）。
 *
 * - **壳体**：`backdrop = presenterBackdrop`（主窗口 `modalSheetBackdrop`），保留原生液态玻璃，
 *   透出下层播放页 / 页面景深。
 * - **弹出菜单**（`GlasmioMenu`，独立 Popup 窗口）：采样
 *   `rememberSharedGlassBackdrop(presenterBackdrop, sheetContentBackdrop)` ——
 *   **先画 presenter，再叠抽屉自己的内容录制层**，于是菜单看到的就是「抽屉」本身：
 *   抽屉背后那层已经糊好的播放页 + 抽屉里的行与文字。`CrossWindowBackdrop` 按屏幕坐标把
 *   抽屉录制层映射进 Popup，所以不构成自采样（不同窗口）。
 * - **抽屉内部控件**（开关 / 按钮 / 滑块，与内容同窗口）：只能采 `presenterBackdrop`。
 *   它们**不能**采 `sheetContentBackdrop` —— 那层录的就是包含它们自己的 Column，等于自采样
 *   （AESTHETIC 红线 2），会得到一圈自身残影。
 *
 * 历史踩坑（勿回退）：
 * - 曾用 `rememberCombinedBackdrop(presenterBackdrop, veil)` 在中间垫一层
 *   `groupedBackground` α 0.68/0.76 的黑幕：深色下把采样压到只剩 ~32% 亮度，菜单的
 *   `RegularMedium` fills（含 `#1A1A1A` 亮度下限）再把它钉成均匀 `#1B1B1B`
 *   → 表现为"菜单完全不通透、染黑"。**veil 已删除，不要加回来。**
 * - 曾把菜单基面换成不透明 `rememberCanvasBackdrop(groupedBackground)` → 菜单变实心色块。
 * - 曾让菜单直接采 `presenterBackdrop`（跳过 `sheetContentBackdrop`）→ 菜单折射的是
 *   **播放页**而不是抽屉，菜单浮在抽屉上却看不穿抽屉。
 */
@Composable
fun IanBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    skipPartiallyExpanded: Boolean = true,
    sheetState: GlasmioSheetState = rememberGlasmioSheetState(skipPartiallyExpanded),
    contentWindowInsets: @Composable () -> WindowInsets = { WindowInsets.statusBars.union(WindowInsets.ime) },
    visible: Boolean = true,
    fitContent: Boolean = false,
    dismissOnClickOutside: Boolean = true,
    dismissOnBackPress: Boolean = true,
    title: String = "Sheet",
    topBar: (@Composable () -> Unit)? = null,
    topBarBlurProgress: Float = 0f,
    /** 平板大屏（>= 840dp）浮卡态的最大宽度；未指定时紧凑表单收拢到 580dp，宽列表抽屉收拢到 760dp。 */
    maxWidth: Dp = Dp.Unspecified,
    content: @Composable ColumnScope.() -> Unit,
) {
    val presenterBackdrop = LocalIanSheetPresenterBackdrop.current ?: LocalBlurBackdrop.current
    val colors = LocalGlassColors.current
    val isCompactHeight = LocalConfiguration.current.screenHeightDp < 480
    val effectiveMaxWidth = when {
        maxWidth != Dp.Unspecified -> maxWidth
        isCompactHeight -> 520.dp
        fitContent -> 580.dp
        else -> 760.dp
    }
    // 抽屉内容录制层：录的是下面那个 Column 画出来的东西（分组列表、行、文字、图标）。
    val sheetContentBackdrop = rememberLayerBackdrop()
    // 区分两类抽屉的光学语义：
    // - 不透明大抽屉（fitContent == false，如 CommentSheet / QueueBottomSheet）：Glasmio 壳体
    //   铺的是不透明 groupedBackground，菜单基面采样「抽屉自身不透明底色 + 抽屉内容录制层」，
    //   100% 隔绝背后播放页（防止评论排序菜单透出绿/彩底色），同时真实折射抽屉里的列表与头像。
    // - 半透明紧凑抽屉（fitContent == true，如 PlayerOptionsBottomSheet / SleepTimerDialog）：
    //   壳体保持原生半透明液态玻璃，菜单基面采样 presenter + 抽屉内容录制层，中间不垫暗幕。
    val opaqueSheetBase = rememberCanvasBackdrop(colors.groupedBackground.copy(alpha = 1f))
    val menuAtGlass by remember(sheetState, fitContent, skipPartiallyExpanded, isCompactHeight) {
        derivedStateOf { fitContent || isCompactHeight || (!skipPartiallyExpanded && sheetState.expansionProgress < 0.5f) }
    }
    val menuBaseBackdrop = if (menuAtGlass) presenterBackdrop else opaqueSheetBase
    val menuBackdrop = rememberSharedGlassBackdrop(menuBaseBackdrop, sheetContentBackdrop)

    CompositionLocalProvider(LocalIanSheetPresenterBackdrop provides presenterBackdrop) {
        GlasmioBottomSheet(
            onDismissRequest = onDismissRequest,
            modifier = modifier,
            skipPartiallyExpanded = skipPartiallyExpanded,
            backdrop = presenterBackdrop,
            sheetState = sheetState,
            contentWindowInsets = contentWindowInsets,
            visible = visible,
            fitContent = fitContent,
            dismissOnClickOutside = dismissOnClickOutside,
            dismissOnBackPress = dismissOnBackPress,
            title = title,
            topBar = topBar?.let { toolbar ->
                {
                    // 顶栏在内容 Column 之外，其弹出菜单采 menuBackdrop 不构成自采样
                    CompositionLocalProvider(LocalBlurBackdrop provides menuBackdrop) { toolbar() }
                }
            },
            topBarBlurProgress = topBarBlurProgress,
            edgeAttachedInCompactHeight = true,
            maxWidth = effectiveMaxWidth,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (fitContent && !isCompactHeight) Modifier else Modifier.weight(1f)),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (fitContent && !isCompactHeight) Modifier else Modifier.matchParentSize())
                        .layerBackdrop(sheetContentBackdrop, reuseContent = true)
                        // 必需：CrossWindowBackdrop 靠它定位抽屉录制层在屏幕上的位置，才能映射进菜单 Popup
                        .trackBackdropPosition(sheetContentBackdrop),
                ) {
                    CompositionLocalProvider(
                        // 内部控件与内容同窗口 → 只能采 presenter，采 sheetContentBackdrop 会自采样
                        LocalGlassBackdrop provides presenterBackdrop,
                        GlasmioLocalGlassBackdrop provides presenterBackdrop,
                        // 菜单在独立 Popup 窗口 → 采「抽屉」= presenter + 抽屉内容
                        LocalBlurBackdrop provides menuBackdrop,
                    ) {
                        content()
                    }
                }

                // 紧凑横屏（height < 480dp）FullScreen 形态下禁止点外关闭且难以拖动关闭：
                // 统一使用原生 GlasmioIconButton 液态玻璃关闭钮，确保材质全应用一致且永不困死。
                if (isCompactHeight && topBar == null) {
                    CompositionLocalProvider(LocalIosToolbarActionGroup provides null) {
                        GlasmioIconButton(
                            onClick = onDismissRequest,
                            backdrop = presenterBackdrop,
                            style = GlassSurfaceStyle.Navigation,
                            size = 34.dp,
                            nativeNavigationFlex = true,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .zIndex(4f)
                                .statusBarsPadding()
                                .padding(top = 8.dp, end = 12.dp),
                        ) {
                            SfIcon(
                                systemName = "xmark",
                                contentDescription = stringResource(R.string.action_close),
                                tint = colors.content,
                                size = 13.dp,
                            )
                        }
                    }
                }
            }
        }
    }
}
