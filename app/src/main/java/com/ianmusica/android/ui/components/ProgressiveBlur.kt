package com.ianmusica.android.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.neoruaa.glasmio.glass.progressiveBlurBackdrop
import io.github.neoruaa.glasmio.glass.render.Backdrop

/**
 * 渐进模糊顶栏兼容入口（新页面统一使用 [IanPinnedListPage] / `GlasmioPinnedPage`）。
 * 已移除旧版 `ScrollEdgeContentFadeNode` 使用 `SrcOver` 绘制不透明白条的缺陷。
 */
@Composable
fun PageTopBar(
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    topBarBlurProgress: () -> Float = { 1f },
    headerHeight: Dp? = null,
    maxBlurRadius: Dp = 24.dp,
    content: @Composable RowScope.() -> Unit,
) {
    val progressState = remember(topBarBlurProgress) {
        derivedStateOf { topBarBlurProgress().coerceIn(0f, 1f) }
    }
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val resolvedHeaderHeight = headerHeight ?: (statusBarTop + IanToolbarHeight)
    val blurBandHeight = resolvedHeaderHeight + 34.dp

    Box(modifier.fillMaxWidth().height(blurBandHeight)) {
        Box(
            Modifier
                .fillMaxSize()
                .progressiveBlurBackdrop(
                    backdrop = backdrop,
                    active = progressState.value > 0f,
                    alpha = { progressState.value },
                    maxRadius = maxBlurRadius,
                    bottomEdge = false,
                ),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(IanToolbarHeight)
                .padding(horizontal = IanPageHorizontalPadding),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

@Composable
fun rememberScrollBlurProgress(
    listState: LazyListState,
    thresholdPx: Float = 96f,
): () -> Float = remember(listState, thresholdPx) {
    {
        if (listState.firstVisibleItemIndex > 0) 1f
        else (listState.firstVisibleItemScrollOffset / thresholdPx).coerceIn(0f, 1f)
    }
}

@Composable
fun BottomProgressiveBlur(
    backdrop: Backdrop,
    height: Dp = 100.dp,
    maxBlurRadius: Dp = 20.dp,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .progressiveBlurBackdrop(
                backdrop = backdrop,
                active = true,
                alpha = { 1f },
                maxRadius = maxBlurRadius,
                bottomEdge = true,
            ),
    )
}
