package com.ianmusica.android.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.LocalBlurBackdrop
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop as GlasmioLocalGlassBackdrop
import io.github.neoruaa.glasmio.glass.rememberSharedGlassBackdrop
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.layerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCanvasBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCombinedBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop
import io.github.neoruaa.glasmio.glass.trackBackdropPosition
import io.github.neoruaa.glasmio.ui.GlasmioBottomSheet
import io.github.neoruaa.glasmio.ui.GlasmioSheetState
import io.github.neoruaa.glasmio.ui.rememberGlasmioSheetState

// Nested modals retain the outer presenter backdrop instead of inheriting a sheet-local menu source.
internal val LocalIanSheetPresenterBackdrop = staticCompositionLocalOf<Backdrop?> { null }

/**
 * 统一封装 [GlasmioBottomSheet]：
 * - 外层弹窗壳体保留完整原生 iOS 26 液态玻璃折射（透出下层页面/全屏播放器景深）；
 * - 内部通过抽屉专属内容录制层 [sheetContentBackdrop] + 柔雾底色合成 [menuBackdrop]：
 *   - 内部开关/按钮读取 [LocalGlassBackdrop]（抽屉柔雾基面，杜绝自采样循环）；
 *   - 内部弹出菜单（`GlasmioMenu` 位于独立 Popup 窗口）读取 [LocalBlurBackdrop]（折射抽屉本身卡片与柔雾色调，
 *     保持真实透明液态玻璃折射而非实心灰块，且绝不穿透显示清晰的下层主页）。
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
    content: @Composable ColumnScope.() -> Unit,
) {
    val presenterBackdrop = LocalIanSheetPresenterBackdrop.current ?: LocalBlurBackdrop.current
    val colors = LocalGlassColors.current
    val sheetContentBackdrop = rememberLayerBackdrop()
    val veilColor = colors.groupedBackground.copy(alpha = if (colors.isDark) 0.68f else 0.76f)
    val veilBackdrop = rememberCanvasBackdrop { drawRect(veilColor) }
    val sheetTintBackdrop = rememberCombinedBackdrop(presenterBackdrop, veilBackdrop)
    val menuBackdrop = rememberSharedGlassBackdrop(sheetTintBackdrop, sheetContentBackdrop)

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
                    // 顶栏按钮沿用 Glasmio 内置滚动模糊采集层，弹出菜单折射当前抽屉玻璃与内容层
                    CompositionLocalProvider(LocalBlurBackdrop provides menuBackdrop) { toolbar() }
                }
            },
            topBarBlurProgress = topBarBlurProgress,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (fitContent) Modifier else Modifier.weight(1f))
                    .layerBackdrop(sheetContentBackdrop, reuseContent = true)
                    .trackBackdropPosition(sheetContentBackdrop),
            ) {
                CompositionLocalProvider(
                    LocalGlassBackdrop provides sheetTintBackdrop,
                    GlasmioLocalGlassBackdrop provides sheetTintBackdrop,
                    LocalBlurBackdrop provides menuBackdrop,
                ) {
                    content()
                }
            }
        }
    }
}
