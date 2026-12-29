package com.ianmusica.android.ui.lyrics

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import com.ianmusica.android.R
import com.ianmusica.android.domain.LyricFontPreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** 本地自定义字体最大允许体积（40 MB，兼容完整 CJK 苹方/思源单字重或合集）。 */
private const val MAX_CUSTOM_FONT_BYTES = 40L * 1024L * 1024L

/** 导入成功的本地歌词字体元数据。 */
data class ImportedLyricFont(
    val path: String,
    val displayName: String,
)

/** 校验字体二进制魔数头（TrueType `00 01 00 00` / `true`、OpenType `OTTO`、TTC 集合 `ttcf`）。 */
internal fun isValidFontFileHeader(header: ByteArray): Boolean {
    if (header.size < 4) return false
    val b0 = header[0].toInt() and 0xFF
    val b1 = header[1].toInt() and 0xFF
    val b2 = header[2].toInt() and 0xFF
    val b3 = header[3].toInt() and 0xFF
    val isSfntTrueType = b0 == 0x00 && b1 == 0x01 && b2 == 0x00 && b3 == 0x00
    val isOpenTypeCff = b0 == 'O'.code && b1 == 'T'.code && b2 == 'T'.code && b3 == 'O'.code
    val isAppleTrue = b0 == 't'.code && b1 == 'r'.code && b2 == 'u'.code && b3 == 'e'.code
    val isCollection = b0 == 't'.code && b1 == 't'.code && b2 == 'c'.code && b3 == 'f'.code
    return isSfntTrueType || isOpenTypeCff || isAppleTrue || isCollection
}

/** 清理并规范自定义字体展示名称（移除路径前缀，保留直观文件名）。 */
internal fun sanitizeCustomFontDisplayName(rawName: String?): String {
    val base = rawName.orEmpty()
        .substringAfterLast('/')
        .substringAfterLast('\\')
        .trim()
    return base.ifEmpty { "CustomFont.ttf" }.take(80)
}

/**
 * 全端歌词苹果排版与自定义字体核心解析器：
 * - [appleDisplayFontFamily]：主歌词（20..48sp）专用光学大字号变量体（`opsz = 28sp`），还原 Apple Music SF Pro Display 紧凑张力；
 * - [appleTextFontFamily]：译文/注音（11..20sp）专用正文光学变量体（`opsz = 16sp`），确保小字高清晰开口；
 * - [resolveComposeFontFamily]：线程安全缓存自定义 `.ttf/.otf` 字体，文件缺失或损坏自动安全回退至苹果体；
 * - [resolveAndroidTypeface]：供歌词海报 Native Canvas 等直接复用完全一致的字体渲染。
 */
object LyricTypography {

    @OptIn(ExperimentalTextApi::class)
    val appleDisplayFontFamily: FontFamily by lazy {
        FontFamily(
            Font(
                resId = R.font.lyric_apple_sans,
                weight = FontWeight.Normal,
                variationSettings = FontVariation.Settings(
                    FontVariation.weight(400),
                    FontVariation.opticalSizing(28.sp),
                ),
            ),
            Font(
                resId = R.font.lyric_apple_sans,
                weight = FontWeight.Medium,
                variationSettings = FontVariation.Settings(
                    FontVariation.weight(500),
                    FontVariation.opticalSizing(28.sp),
                ),
            ),
            Font(
                resId = R.font.lyric_apple_sans,
                weight = FontWeight.SemiBold,
                variationSettings = FontVariation.Settings(
                    FontVariation.weight(600),
                    FontVariation.opticalSizing(28.sp),
                ),
            ),
            Font(
                resId = R.font.lyric_apple_sans,
                weight = FontWeight.Bold,
                variationSettings = FontVariation.Settings(
                    FontVariation.weight(700),
                    FontVariation.opticalSizing(28.sp),
                ),
            ),
            Font(
                resId = R.font.lyric_apple_sans,
                weight = FontWeight.ExtraBold,
                variationSettings = FontVariation.Settings(
                    FontVariation.weight(800),
                    FontVariation.opticalSizing(28.sp),
                ),
            ),
            Font(
                resId = R.font.lyric_apple_sans,
                weight = FontWeight.Black,
                variationSettings = FontVariation.Settings(
                    FontVariation.weight(900),
                    FontVariation.opticalSizing(28.sp),
                ),
            ),
        )
    }

    @OptIn(ExperimentalTextApi::class)
    val appleTextFontFamily: FontFamily by lazy {
        FontFamily(
            Font(
                resId = R.font.lyric_apple_sans,
                weight = FontWeight.Normal,
                variationSettings = FontVariation.Settings(
                    FontVariation.weight(400),
                    FontVariation.opticalSizing(16.sp),
                ),
            ),
            Font(
                resId = R.font.lyric_apple_sans,
                weight = FontWeight.Medium,
                variationSettings = FontVariation.Settings(
                    FontVariation.weight(500),
                    FontVariation.opticalSizing(16.sp),
                ),
            ),
            Font(
                resId = R.font.lyric_apple_sans,
                weight = FontWeight.SemiBold,
                variationSettings = FontVariation.Settings(
                    FontVariation.weight(600),
                    FontVariation.opticalSizing(16.sp),
                ),
            ),
            Font(
                resId = R.font.lyric_apple_sans,
                weight = FontWeight.Bold,
                variationSettings = FontVariation.Settings(
                    FontVariation.weight(700),
                    FontVariation.opticalSizing(16.sp),
                ),
            ),
            Font(
                resId = R.font.lyric_apple_sans,
                weight = FontWeight.ExtraBold,
                variationSettings = FontVariation.Settings(
                    FontVariation.weight(800),
                    FontVariation.opticalSizing(16.sp),
                ),
            ),
        )
    }

    private data class CachedCustomFont(
        val lastModified: Long,
        val length: Long,
        val typeface: Typeface,
        val composeFamily: FontFamily,
    )

    private val customFontCache = ConcurrentHashMap<String, CachedCustomFont>()

    @Volatile
    private var cachedAppleAndroidBase: Typeface? = null

    /** 主歌词苹果级字距（`APPLE` 更紧致，接近 Apple Music SF Pro Display 观感）。 */
    fun mainLetterSpacing(preset: LyricFontPreset): TextUnit = when (preset) {
        LyricFontPreset.APPLE -> (-0.022).em
        LyricFontPreset.CUSTOM -> (-0.014).em
        LyricFontPreset.SYSTEM -> (-0.01).em
    }

    /** 译文/注音字距。 */
    fun secondaryLetterSpacing(preset: LyricFontPreset): TextUnit = when (preset) {
        LyricFontPreset.APPLE -> (-0.01).em
        LyricFontPreset.CUSTOM -> (-0.005).em
        LyricFontPreset.SYSTEM -> 0.em
    }

    /** Inter OpenType 精细特性：开阔数字与更贴近 SF Pro 的字符形态。 */
    fun fontFeatureSettings(preset: LyricFontPreset): String? = when (preset) {
        LyricFontPreset.APPLE -> "cv05, cv11, ss01"
        else -> null
    }

    private fun loadCustomFontLocked(path: String): CachedCustomFont? {
        if (path.isBlank()) return null
        val file = File(path)
        if (!file.isFile || !file.canRead()) {
            customFontCache.remove(path)
            return null
        }
        val len = file.length()
        if (len <= 0L || len > MAX_CUSTOM_FONT_BYTES) {
            customFontCache.remove(path)
            return null
        }
        val mod = file.lastModified()
        val cached = customFontCache[path]
        if (cached != null && cached.lastModified == mod && cached.length == len) {
            return cached
        }
        val tf = runCatching { Typeface.createFromFile(file) }.getOrNull() ?: return null
        val entry = CachedCustomFont(
            lastModified = mod,
            length = len,
            typeface = tf,
            composeFamily = FontFamily(tf),
        )
        customFontCache[path] = entry
        return entry
    }

    /** 解析 Compose 侧使用的歌词 [FontFamily]（所有组件共享零重复解码）。 */
    fun resolveComposeFontFamily(
        preset: LyricFontPreset,
        customFontPath: String,
        isDisplay: Boolean = true,
    ): FontFamily = when (preset) {
        LyricFontPreset.SYSTEM -> FontFamily.Default
        LyricFontPreset.APPLE -> if (isDisplay) appleDisplayFontFamily else appleTextFontFamily
        LyricFontPreset.CUSTOM -> {
            loadCustomFontLocked(customFontPath)?.composeFamily
                ?: if (isDisplay) appleDisplayFontFamily else appleTextFontFamily
        }
    }

    /** 解析原生 Android Canvas 侧（歌词海报导出等）使用的 [Typeface]。 */
    fun resolveAndroidTypeface(
        context: Context,
        preset: LyricFontPreset,
        customFontPath: String,
        weight: Int,
    ): Typeface {
        val clampedWeight = weight.coerceIn(100, 900)
        val base = when (preset) {
            LyricFontPreset.SYSTEM -> Typeface.SANS_SERIF
            LyricFontPreset.APPLE -> {
                cachedAppleAndroidBase ?: runCatching {
                    ResourcesCompat.getFont(context, R.font.lyric_apple_sans)
                }.getOrNull()?.also { cachedAppleAndroidBase = it } ?: Typeface.SANS_SERIF
            }
            LyricFontPreset.CUSTOM -> {
                loadCustomFontLocked(customFontPath)?.typeface
                    ?: cachedAppleAndroidBase
                    ?: runCatching { ResourcesCompat.getFont(context, R.font.lyric_apple_sans) }.getOrNull()
                    ?: Typeface.SANS_SERIF
            }
        }
        return runCatching { Typeface.create(base, clampedWeight, false) }.getOrDefault(base)
    }

    /** 从系统文件选择器 SAF [Uri] 安全校验并导入本地 `.ttf` / `.otf` 歌词字体。 */
    suspend fun importCustomFontFromUri(
        context: Context,
        uri: Uri,
    ): ImportedLyricFont? = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val displayName = sanitizeCustomFontDisplayName(
            runCatching {
                resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
            }.getOrNull() ?: uri.lastPathSegment,
        )
        val ext = displayName.substringAfterLast('.', "").lowercase().let {
            if (it in setOf("ttf", "otf", "ttc")) it else "ttf"
        }
        val fontsDir = File(context.filesDir, "fonts").apply { mkdirs() }
        val stagingFile = File(fontsDir, "staging_lyric_font_${System.currentTimeMillis()}.$ext")
        try {
            var totalBytes = 0L
            val header = ByteArray(4)
            var headerRead = 0
            resolver.openInputStream(uri)?.use { input ->
                stagingFile.outputStream().use { out ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        if (headerRead < 4) {
                            val take = minOf(4 - headerRead, n)
                            System.arraycopy(buf, 0, header, headerRead, take)
                            headerRead += take
                        }
                        totalBytes += n
                        if (totalBytes > MAX_CUSTOM_FONT_BYTES) {
                            return@withContext null
                        }
                        out.write(buf, 0, n)
                    }
                    out.flush()
                }
            } ?: return@withContext null

            if (headerRead < 4 || !isValidFontFileHeader(header)) {
                return@withContext null
            }
            // 真机 Skia 验证字体可被 Typeface 成功解码，杜绝畸形文件导致渲染崩溃
            val validated = runCatching { Typeface.createFromFile(stagingFile) }.getOrNull()
                ?: return@withContext null

            val targetFile = File(fontsDir, "custom_lyric_font_${System.currentTimeMillis()}.$ext")
            if (!stagingFile.renameTo(targetFile)) {
                stagingFile.copyTo(targetFile, overwrite = true)
                stagingFile.delete()
            }
            // 清理此前残留的旧自定义字体，节省存储空间
            fontsDir.listFiles()?.forEach { old ->
                if (old.isFile && old.absolutePath != targetFile.absolutePath && old.name.startsWith("custom_lyric_font")) {
                    customFontCache.remove(old.absolutePath)
                    old.delete()
                }
            }
            customFontCache[targetFile.absolutePath] = CachedCustomFont(
                lastModified = targetFile.lastModified(),
                length = targetFile.length(),
                typeface = validated,
                composeFamily = FontFamily(validated),
            )
            ImportedLyricFont(
                path = targetFile.absolutePath,
                displayName = displayName,
            )
        } catch (_: Throwable) {
            null
        } finally {
            if (stagingFile.exists()) stagingFile.delete()
        }
    }

    /** 删除私有目录中的自定义歌词字体并清缓存。 */
    suspend fun clearCustomFonts(context: Context) = withContext(Dispatchers.IO) {
        val fontsDir = File(context.filesDir, "fonts")
        fontsDir.listFiles()?.forEach { file ->
            if (file.isFile) {
                customFontCache.remove(file.absolutePath)
                file.delete()
            }
        }
    }
}

/** 供所有 Compose 歌词组件一键记忆获取当前生效的歌词 [FontFamily]。 */
@Composable
fun rememberResolvedLyricFontFamily(
    preset: LyricFontPreset,
    customFontPath: String,
    isDisplay: Boolean = true,
): FontFamily = remember(preset, customFontPath, isDisplay) {
    LyricTypography.resolveComposeFontFamily(preset, customFontPath, isDisplay)
}
