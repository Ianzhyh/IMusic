package com.ianmusica.android.ui.components

import android.content.Context
import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.ianmusica.android.theme.color.ColorExtractionUtils
import io.github.neoruaa.glasmio.core.LocalGlassColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * 详情页封面衍生背景（移植自 MeiloX `PlaylistBackground.kt`）：
 * 从封面提取鲜艳种子色，通过 HCT / HSL 对比度与色度约束生成柔和的渐变底色，
 * 并用 600ms 平滑插值从标准页面底色过渡，避免详情页打开时突兀闪色。
 */
data class CoverBackground(
    val color: Color,
    val endColor: Color,
    val brush: Brush,
    val seedColor: Color? = null,
)

private object CoverSeedColorCache {
    private const val MAX_ENTRIES = 128
    private val map = ConcurrentHashMap<String, Color>()

    fun get(url: String): Color? = map[url]

    fun put(url: String, color: Color) {
        if (map.size >= MAX_ENTRIES) {
            map.keys.firstOrNull()?.let { map.remove(it) }
        }
        map[url] = color
    }
}

private suspend fun extractCoverSeedColor(context: Context, coverUrl: String): Color? {
    CoverSeedColorCache.get(coverUrl)?.let { return it }
    return withContext(Dispatchers.IO) {
        val request = ImageRequest.Builder(context)
            .data(coverUrl)
            .size(128)
            .allowHardware(false)
            .build()
        val result = context.imageLoader.execute(request)
        val bitmap = ((result as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
            ?: return@withContext null
        val seed = ColorExtractionUtils.extractSeedColor(bitmap, fallback = Color.Black)
            .takeUnless { it == Color.Black }
        if (seed != null) {
            CoverSeedColorCache.put(coverUrl, seed)
        }
        seed
    }
}

@Composable
fun rememberCoverBackground(
    coverUrl: String?,
    ownerKey: Any? = Unit,
): CoverBackground {
    val colors = LocalGlassColors.current
    val context = LocalContext.current
    val url = coverUrl.orEmpty()

    var coverColor by remember(ownerKey, url) {
        mutableStateOf(
            if (url.isBlank()) null
            else CoverSeedColorCache.get(url)?.takeUnless { it == Color.Black },
        )
    }

    LaunchedEffect(ownerKey, url) {
        if (url.isBlank()) return@LaunchedEffect
        try {
            coverColor = extractCoverSeedColor(context, url)?.takeUnless { it == Color.Black }
        } catch (cause: CancellationException) {
            throw cause
        } catch (_: Exception) {
            // 提取失败时保持中性底色或已缓存色
        }
    }

    val targetBackground = remember(coverColor, colors.isDark, colors.groupedBackground) {
        coverColor?.let {
            ColorExtractionUtils.detailBackgroundColor(it, colors.isDark)
        } ?: colors.groupedBackground
    }
    val targetBackgroundEnd = remember(targetBackground, coverColor) {
        if (coverColor == null) targetBackground
        else ColorExtractionUtils.detailBackgroundEndColor(targetBackground)
    }

    // 仅以 ownerKey 与深浅色模式作为动画实例 key，避免封面 URL 异步到达后重设为灰色再突变
    val backgroundAnimation = remember(ownerKey, colors.isDark) {
        Animatable(colors.groupedBackground)
    }
    val backgroundEndAnimation = remember(ownerKey, colors.isDark) {
        Animatable(colors.groupedBackground)
    }

    LaunchedEffect(backgroundAnimation, backgroundEndAnimation, targetBackground, targetBackgroundEnd) {
        coroutineScope {
            launch { backgroundAnimation.animateTo(targetBackground, tween(600)) }
            launch { backgroundEndAnimation.animateTo(targetBackgroundEnd, tween(600)) }
        }
    }

    val pageBackground = backgroundAnimation.value
    val animatedBackgroundEnd = backgroundEndAnimation.value
    val pageBackgroundEnd = if (
        abs(animatedBackgroundEnd.luminance() - pageBackground.luminance()) <=
        pageBackground.luminance() * 0.1f
    ) animatedBackgroundEnd else pageBackground

    val brush = remember(pageBackground, pageBackgroundEnd) {
        Brush.verticalGradient(listOf(pageBackground, pageBackgroundEnd))
    }

    return CoverBackground(
        color = pageBackground,
        endColor = pageBackgroundEnd,
        brush = brush,
        seedColor = coverColor,
    )
}
