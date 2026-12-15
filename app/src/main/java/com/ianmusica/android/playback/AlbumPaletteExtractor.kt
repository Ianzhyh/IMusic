package com.ianmusica.android.playback

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.palette.graphics.Palette
import coil.ImageLoader
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.ianmusica.android.di.ApplicationScope
import com.ianmusica.android.theme.MelodixColors
import com.ianmusica.android.theme.color.ColorExtractionUtils
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 封面调色板：从封面 bitmap 提取多主色，用于播放器背景渐变。
 * 参考 Apple Music 的多色径向渐变方案。
 */
@Immutable
data class AlbumPalette(
    val primary: Color,     // 主色（vibrant 或 dominant）
    val secondary: Color,   // 次色（darkVibrant 或 lightVibrant）
    val tertiary: Color,    // 第三色（muted 或 darkMuted）
    val base: Color,        // 基底深色
    /**
     * 动态主色 —— 驱动全应用的激活态/进度条/按钮（对齐桌面端 `--color-primary`）。
     * 桌面端优先级：Vibrant → DarkVibrant → Muted → 品牌默认 `#6366F1`。
     * 无封面时保持品牌默认色。
     */
    val themeColor: Color = MelodixColors.Primary
)

@Singleton
class AlbumPaletteExtractor @Inject constructor(
    @ApplicationContext private val context: Context,
    @ApplicationScope private val scope: CoroutineScope
) {
    private val imageLoader: ImageLoader
        get() = context.imageLoader

    suspend fun extract(url: String): AlbumPalette? {
        if (url.isBlank()) return null
        return withContext(Dispatchers.IO) {
            try {
                val request = ImageRequest.Builder(context)
                    .data(url)
                    .size(256)  // 只需要提取颜色，小图即可
                    .bitmapConfig(Bitmap.Config.ARGB_8888)  // Palette 不支持 HARDWARE bitmap
                    .build()
                val result = imageLoader.execute(request)
                Log.d("AlbumPaletteExtractor", "url=$url result=${result::class.simpleName}")
                val drawable = (result as? SuccessResult)?.drawable
                Log.d("AlbumPaletteExtractor", "drawable=${drawable?.javaClass?.name}")
                val bitmap = (drawable as? BitmapDrawable)?.bitmap
                    ?: return@withContext null
                Log.d("AlbumPaletteExtractor", "bitmap size=${bitmap.width}x${bitmap.height}")
                extractFromBitmap(bitmap)
            } catch (e: Exception) {
                Log.w("AlbumPaletteExtractor", "提取封面调色板失败: $url", e)
                null
            }
        }
    }

    private fun extractFromBitmap(bitmap: Bitmap): AlbumPalette {
        val palette = Palette.from(bitmap).generate()
        // dominant 色一定存在，作为兜底，避免 Palette 返回硬编码紫色默认值
        val dominant = palette.getDominantColor(0xFF2A2A2A.toInt())

        // --- 播放页背景：走 MeiloX 的「色相保留 + 亮度受控」路线 ---
        // 直接拿 vibrantSwatch 当背景，浅色封面会炸、深色封面会糊成黑块。
        // ColorExtractionUtils.detailBackgroundColor 把感知亮度钉在 tone 22（暗色），
        // 也就保证了「无论封面多亮，背景都不会刺眼」。
        val seed = Color(palette.getVibrantColor(dominant))
        val bgStart = ColorExtractionUtils.detailBackgroundColor(seed, isDark = true)
        val bgEnd = ColorExtractionUtils.detailBackgroundEndColor(bgStart)
        val accent = ColorExtractionUtils.detailAccentColor(
            seedColor = seed,
            backgroundColor = bgStart,
            backgroundEndColor = bgEnd
        )

        // 中间两档仍用 Palette 的语义色，保持着色层次（纯 HCT 生成会丢掉层次）
        val secondary = Color(palette.getDarkVibrantColor(dominant))
        val tertiary = Color(palette.getMutedColor(dominant))

        // 动态主色：Vibrant → DarkVibrant → Muted → 品牌默认。
        // 关键改动：过一遍 themeAccentColor 做对比度修正 ——
        // 原来裸色在浅色主题下经常读不清（灰白封面抽出近白色当强调色）。
        val rawTheme = palette.vibrantSwatch?.rgb
            ?: palette.darkVibrantSwatch?.rgb
            ?: palette.mutedSwatch?.rgb
        val resolvedThemeColor = ColorExtractionUtils.themeAccentColor(
            seedColor = rawTheme?.let { Color(it) } ?: MelodixColors.Primary,
            isDark = true
        )

        Log.d(
            "AlbumPaletteExtractor",
            "提取颜色 seed=$seed bgStart=$bgStart bgEnd=$bgEnd accent=$accent " +
                "secondary=$secondary tertiary=$tertiary themeColor=$resolvedThemeColor " +
                "dominant=${Color(dominant)}"
        )
        return AlbumPalette(bgStart, secondary, tertiary, bgEnd, resolvedThemeColor)
    }
}
