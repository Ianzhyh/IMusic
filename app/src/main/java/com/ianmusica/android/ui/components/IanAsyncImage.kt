package com.ianmusica.android.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.request.ImageRequest
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol

/**
 * 全应用统一的图片加载封装（120fps 零滚动重组 + 磁盘/网络 160ms 平滑淡入，内存缓存 0ms 瞬出）：
 * - 列表/网格缩略图默认不挂载旋转指示器（[showLoadingIndicator] = false），避免快速滚屏时
 *   每行触发 2 次重组并同时跑几十个 `rememberInfiniteTransition` 旋转动画，同时杜绝与底槽静态占位图标叠画；
 * - 对 URL 字符串自动封装 Coil `crossfade(160)`（Coil 对 `MEMORY_CACHE` 自动跳过动画、仅磁盘/网络柔和淡入）；
 * - 大图/全屏查看器可显式开启 [showLoadingIndicator] 或指定 [errorSystemName]。
 */
@Composable
fun IanAsyncImage(
    model: Any?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    placeholder: Painter? = null,
    error: Painter? = null,
    fallback: Painter? = null,
    alignment: Alignment = Alignment.Center,
    loadingSize: Dp = 26.dp,
    loadingColor: Color = LocalGlassColors.current.secondaryContent,
    showLoadingIndicator: Boolean = false,
    errorSystemName: String? = null,
    crossfadeDurationMs: Int = 160,
) {
    val context = LocalContext.current
    val effectiveModel = remember(context, model, crossfadeDurationMs) {
        if (model is String && model.isNotBlank() && crossfadeDurationMs > 0) {
            ImageRequest.Builder(context)
                .data(model)
                .crossfade(crossfadeDurationMs)
                .build()
        } else {
            model
        }
    }

    if (!showLoadingIndicator && errorSystemName == null) {
        // 零状态变量、零 onLoading/onSuccess 额外重组的最快路径（99% 列表封面与画廊卡片走此路径）
        AsyncImage(
            model = effectiveModel,
            contentDescription = contentDescription,
            modifier = modifier,
            placeholder = placeholder,
            error = error,
            fallback = fallback,
            contentScale = contentScale,
            alignment = alignment,
        )
        return
    }

    var loadState by remember(model) {
        mutableStateOf<AsyncImagePainter.State>(AsyncImagePainter.State.Empty)
    }
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            model = effectiveModel,
            contentDescription = contentDescription,
            modifier = Modifier.fillMaxSize(),
            placeholder = placeholder,
            error = error,
            fallback = fallback,
            contentScale = contentScale,
            alignment = alignment,
            onLoading = { loadState = it },
            onSuccess = { loadState = it },
            onError = { loadState = it },
        )
        when (loadState) {
            is AsyncImagePainter.State.Loading -> {
                if (showLoadingIndicator && placeholder == null) {
                    IanProgressIndicator(color = loadingColor, size = loadingSize)
                }
            }
            is AsyncImagePainter.State.Error -> {
                if (error == null && errorSystemName != null) {
                    SfIcon(
                        systemName = errorSystemName,
                        contentDescription = null,
                        tint = loadingColor.copy(alpha = 0.45f),
                        size = loadingSize,
                    )
                }
            }
            else -> Unit
        }
    }
}

/** 列表小封面的默认指示器尺寸（44–52dp 容器内）。 */
val IanSmallArtworkLoadingSize: Dp = 18.dp
