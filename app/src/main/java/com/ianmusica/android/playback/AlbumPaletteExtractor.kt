package com.ianmusica.android.playback

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.util.Log
import androidx.compose.ui.graphics.Color
import androidx.palette.graphics.Palette
import coil.ImageLoader
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.ianmusica.android.di.ApplicationScope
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
data class AlbumPalette(
    val primary: Color,     // 主色（vibrant 或 dominant）
    val secondary: Color,   // 次色（darkVibrant 或 lightVibrant）
    val tertiary: Color,    // 第三色（muted 或 darkMuted）
    val base: Color         // 基底深色
)

@Singleton
class AlbumPaletteExtractor @Inject constructor(
    @ApplicationContext private val context: Context,
    @ApplicationScope private val scope: CoroutineScope
) {
    private val imageLoader: ImageLoader = context.imageLoader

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
        // 各 swatch 找不到时全部回退到 dominant，绝不引入封面之外的颜色
        val primary = Color(palette.getVibrantColor(dominant))
        val secondary = Color(palette.getDarkVibrantColor(dominant))
        val tertiary = Color(palette.getMutedColor(dominant))
        val base = Color(palette.getDarkMutedColor(dominant))
        Log.d("AlbumPaletteExtractor", "提取颜色 primary=$primary secondary=$secondary tertiary=$tertiary base=$base dominant=${Color(dominant)}")
        return AlbumPalette(primary, secondary, tertiary, base)
    }
}
