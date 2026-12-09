package com.ianmusica.android.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import io.github.neoruaa.glasmio.core.LocalGlassColors

/**
 * 全应用统一的图片加载封装：loading 态一律用 [IanProgressIndicator] 圆形呼吸弧线。
 *
 * 为什么需要这层封装：
 * - Coil 的 `AsyncImage` **没有 `loading` 槽**（只有 `onLoading` 回调），未加载完成时它什么都不画，
 *   于是露出容器底层 —— 表现就是那个放射条占位。要画自定义 loading 必须用 `SubcomposeAsyncImage`。
 * - 统一后全应用所有封面/头像/写真都是同一种圆形弧线，不再出现第二种加载图标。
 *
 * 尺寸策略（适配平板）：
 * - 列表小封面（44–52dp 容器）传 [loadingSize] = [IanSmallArtworkLoadingSize]（18dp），弧线不挤；
 * - 大封面 / 写真 / 画廊卡用默认 26dp，平板上也足够醒目。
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
) {
    SubcomposeAsyncImage(
        model = model,
        contentDescription = contentDescription,
        modifier = modifier,
        contentScale = contentScale,
        alignment = alignment,
        loading = {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                IanProgressIndicator(color = loadingColor, size = loadingSize)
            }
        },
        error = {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                IanProgressIndicator(color = loadingColor, size = loadingSize)
            }
        },
    )
    // placeholder / fallback 仅用于兼容旧调用方；SubcomposeAsyncImage 用 loading/error 槽表达，
    // 这里保留参数避免调用点签名变化。
    @Suppress("UNUSED_EXPRESSION")
    placeholder
    @Suppress("UNUSED_EXPRESSION")
    fallback
    @Suppress("UNUSED_EXPRESSION")
    error
}

/** 列表小封面的默认指示器尺寸（44–52dp 容器内）。 */
val IanSmallArtworkLoadingSize: Dp = 18.dp
