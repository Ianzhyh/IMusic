package com.ianmusica.android.ui.lyrics

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas as AndroidCanvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.ianmusica.android.R
import com.ianmusica.android.domain.LyricFontPreset
import com.ianmusica.android.playback.AlbumPalette
import com.ianmusica.android.ui.components.AppToastManager
import com.ianmusica.android.ui.components.IanBottomSheet
import com.ianmusica.android.ui.components.IanProgressIndicator
import com.ianmusica.android.ui.components.SpringPresets
import com.ianmusica.android.ui.components.liquidPressFeedback
import com.kyant.capsule.ContinuousRoundedRectangle
import com.kyant.shapes.Capsule
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.BottomNavigationContact
import io.github.neoruaa.glasmio.glass.GlassEmphasis
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.glass.GlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop
import io.github.neoruaa.glasmio.glass.LocalGlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.LocalIosToolbarActionGroup
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioSegmentedControl
import io.github.neoruaa.glasmio.ui.rememberGlasmioSheetState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * 纯 Kotlin 歌词选择、自适应字号防触底与对比度算法（无 Android 依赖，供 JVM 单测直接覆盖）。
 */
object LyricPosterMath {

    enum class SelectionUpdateStatus { UPDATED, MAX_REACHED }

    data class SelectionUpdate(val indices: Set<Int>, val status: SelectionUpdateStatus)

    /**
     * 连续 1~6 行选择状态机：
     * - 再次点选已选中边界行 → 收缩；点选内部行 → 保留较大一侧连续区间避免断行；
     * - 点选相邻行 → 在不超过 [maxCount] 时平滑扩选；
     * - 点选非相邻行 → 跳到新行重新单行起选（符合 Apple Music 直觉）。
     */
    fun toggleConsecutiveLine(
        current: Set<Int>,
        toggledIndex: Int,
        maxCount: Int = 6,
    ): SelectionUpdate {
        if (current.isEmpty()) {
            return SelectionUpdate(setOf(toggledIndex), SelectionUpdateStatus.UPDATED)
        }
        val sorted = current.sorted()
        val first = sorted.first()
        val last = sorted.last()
        return when {
            toggledIndex in current -> {
                if (current.size == 1) {
                    SelectionUpdate(emptySet(), SelectionUpdateStatus.UPDATED)
                } else if (toggledIndex == first) {
                    SelectionUpdate((first + 1..last).toSet(), SelectionUpdateStatus.UPDATED)
                } else if (toggledIndex == last) {
                    SelectionUpdate((first until last).toSet(), SelectionUpdateStatus.UPDATED)
                } else {
                    val leftSize = toggledIndex - first
                    val rightSize = last - toggledIndex
                    val kept = if (rightSize >= leftSize) {
                        ((toggledIndex + 1)..last).toSet()
                    } else {
                        (first until toggledIndex).toSet()
                    }
                    SelectionUpdate(kept, SelectionUpdateStatus.UPDATED)
                }
            }

            toggledIndex == first - 1 || toggledIndex == last + 1 -> {
                if (current.size >= maxCount) {
                    SelectionUpdate(current, SelectionUpdateStatus.MAX_REACHED)
                } else {
                    SelectionUpdate(current + toggledIndex, SelectionUpdateStatus.UPDATED)
                }
            }

            else -> SelectionUpdate(setOf(toggledIndex), SelectionUpdateStatus.UPDATED)
        }
    }

    /**
     * 二分/收敛自适配字号算法：保证任意长度双语歌词都不会溢出或触底碰撞底部封面/水印。
     * [measureHeight] 接收候选字号返回完整排布总高度（含译文与行间距）。
     */
    fun fitFontSizeToHeight(
        desiredFontSize: Float,
        minFontSize: Float,
        availableHeight: Float,
        measureHeight: (Float) -> Float,
    ): Float {
        if (availableHeight <= 0f || desiredFontSize <= minFontSize) return minFontSize
        var candidate = desiredFontSize
        repeat(8) {
            val h = measureHeight(candidate)
            if (h <= availableHeight) return candidate
            val ratio = sqrt((availableHeight / h).coerceIn(0.25f, 0.98f)) * 0.96f
            val next = (candidate * ratio).coerceAtLeast(minFontSize)
            if (next >= candidate - 0.25f) return minFontSize
            candidate = next
        }
        return candidate.coerceAtLeast(minFontSize)
    }

    /** WCAG 相对亮度判定背景是否偏亮，亮底自动切换深墨字色。 */
    fun prefersDarkInk(r: Float, g: Float, b: Float): Boolean {
        val luminance = 0.2126f * r + 0.7152f * g + 0.0722f * b
        return luminance > 0.56f
    }
}

data class LyricPosterLine(
    val text: String,
    val translation: String? = null,
)

private enum class PosterRatio(val widthPx: Int, val heightPx: Int, val aspect: Float) {
    SQUARE_1_1(1080, 1080, 1f),
    CARD_3_4(1080, 1440, 3f / 4f),
    STORY_9_16(1080, 1920, 9f / 16f),
}

private enum class PosterTemplate {
    APPLE_FLOW,   // 流光（顶部左对齐封面 + 歌词）
    EDITORIAL,    // 典藏（原广受好评卡片升级版：大气流光 + 轻盈引号 + 底部分割线与封面）
    GALLERY,      // 画报（上半张大画幅封面主体 + 下半歌词，唱片内页质感）
    CINEMA,       // 极简（无封面缩略图干扰，纯大字居中排版 + 底部极简曲目）
}

private enum class PosterMood {
    AUTO_COVER,   // 自动封面流光
    OBSIDIAN,     // 深邃黑曜夜幕
    IVORY_PAPER,  // 温润美术纸白
    ACCENT_TONE,  // 封面主色单色画报
    MIST_PASTEL,  // 柔雾浅彩
    MIDNIGHT_INK, // 暮光深靛
}

private enum class PosterAlign { START, CENTER }

private enum class PosterFont { SANS, SERIF }

private enum class PosterFontScale(val factor: Float) {
    SMALL(0.84f),
    MEDIUM(1.00f),
    LARGE(1.16f),
}

private data class PosterConfig(
    val ratio: PosterRatio = PosterRatio.CARD_3_4,
    val template: PosterTemplate = PosterTemplate.APPLE_FLOW,
    val mood: PosterMood = PosterMood.AUTO_COVER,
    val align: PosterAlign = PosterAlign.START,
    val font: PosterFont = PosterFont.SANS,
    val fontScale: PosterFontScale = PosterFontScale.MEDIUM,
    val showTranslation: Boolean = true,
    val showWatermark: Boolean = true,
)

/**
 * 自由度拉满的 Apple Music 风格歌词海报工坊（挂载在 MainScreen Layer 5，复用 `modalSheetBackdrop` 折射全屏播放页）：
 * - 4 套精调模板（流光 / 典藏 / 画报 / 极简）× 3 画幅（1:1 / 3:4 / 9:16）× 6 氛围配色 × 对齐/字体/字号/译文/水印自由切换；
 * - [LyricPosterMath.fitFontSizeToHeight] 严格收敛字号，6 行双语长歌词也绝不触底或撞水印；
 * - 底部常驻真折射 [BottomNavigationContact]（「保存相册」↔「分享海报」）。
 */
@Composable
fun LyricPosterSheet(
    lines: List<LyricPosterLine>,
    songTitle: String,
    songArtist: String,
    coverUrl: String,
    albumPalette: AlbumPalette?,
    lyricFontPreset: LyricFontPreset = LyricFontPreset.APPLE,
    customFontPath: String = "",
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val colors = LocalGlassColors.current
    val sheetState = rememberGlasmioSheetState(skipPartiallyExpanded = true)

    val hasAnyTranslation = remember(lines) { lines.any { !it.translation.isNullOrBlank() } }
    var config by remember { mutableStateOf(PosterConfig(showTranslation = hasAnyTranslation)) }
    var coverBitmap by remember(coverUrl) { mutableStateOf<Bitmap?>(null) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isWorking by remember { mutableStateOf(false) }

    val titleText = stringResource(R.string.lyric_poster_title)
    val ratio11Text = stringResource(R.string.lyric_poster_ratio_1_1)
    val ratio34Text = stringResource(R.string.lyric_poster_ratio_3_4)
    val ratio916Text = stringResource(R.string.lyric_poster_ratio_9_16)
    val tplFlowText = stringResource(R.string.lyric_poster_tpl_flow)
    val tplEditorialText = stringResource(R.string.lyric_poster_tpl_editorial)
    val tplGalleryText = stringResource(R.string.lyric_poster_tpl_gallery)
    val tplCinemaText = stringResource(R.string.lyric_poster_tpl_cinema)
    val alignLeftText = stringResource(R.string.lyric_poster_align_left)
    val alignCenterText = stringResource(R.string.lyric_poster_align_center)
    val fontSansText = stringResource(R.string.lyric_poster_font_sans)
    val fontSerifText = stringResource(R.string.lyric_poster_font_serif)
    val sizeSText = stringResource(R.string.lyric_poster_size_s)
    val sizeMText = stringResource(R.string.lyric_poster_size_m)
    val sizeLText = stringResource(R.string.lyric_poster_size_l)
    val translationText = stringResource(R.string.lyric_poster_translation)
    val watermarkText = stringResource(R.string.lyric_poster_watermark)
    val saveLabel = stringResource(R.string.lyric_poster_save)
    val shareLabel = stringResource(R.string.lyric_poster_share)
    val savedToast = stringResource(R.string.lyric_poster_saved)
    val saveFailedToast = stringResource(R.string.lyric_poster_save_failed)
    val shareFailedToast = stringResource(R.string.lyric_poster_share_failed)
    val shareChooserTitle = stringResource(R.string.lyric_poster_share_chooser)

    val accentColor = remember(albumPalette, colors.accent) {
        albumPalette?.themeColor ?: colors.accent
    }

    LaunchedEffect(coverUrl) {
        if (coverUrl.isBlank()) {
            coverBitmap = null
            return@LaunchedEffect
        }
        coverBitmap = withContext(Dispatchers.IO) {
            runCatching {
                val request = ImageRequest.Builder(context)
                    .data(coverUrl)
                    .size(640)
                    .bitmapConfig(Bitmap.Config.ARGB_8888)
                    .allowHardware(false)
                    .build()
                ((context.imageLoader.execute(request) as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
            }.getOrNull()
        }
    }

    LaunchedEffect(lines, songTitle, songArtist, coverBitmap, albumPalette, config, lyricFontPreset, customFontPath) {
        val previewH = 900
        val previewW = (previewH * config.ratio.aspect).toInt().coerceIn(480, 900)
        val rendered = withContext(Dispatchers.Default) {
            renderLyricPosterBitmap(
                context = context,
                lines = lines,
                songTitle = songTitle,
                songArtist = songArtist,
                cover = coverBitmap,
                palette = albumPalette,
                config = config,
                widthPx = previewW,
                heightPx = previewH,
                lyricFontPreset = lyricFontPreset,
                customFontPath = customFontPath,
            )
        }
        previewBitmap = rendered
    }

    val cardShape = remember { ContinuousRoundedRectangle(20.dp) }
    val chipFill = if (colors.isDark) Color.White.copy(alpha = 0.11f) else Color.Black.copy(alpha = 0.06f)

    IanBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        fitContent = true,
        title = titleText,
    ) {
        val sheetBackdrop = LocalGlassBackdrop.current
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // ── 顶部标题 + 3 画幅分段开关（1:1 / 3:4 / 9:16）──
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = titleText,
                    style = IosTypography.title3,
                    fontWeight = FontWeight.Bold,
                    color = colors.content,
                )
                GlasmioSegmentedControl(
                    items = listOf(
                        PosterRatio.SQUARE_1_1 to ratio11Text,
                        PosterRatio.CARD_3_4 to ratio34Text,
                        PosterRatio.STORY_9_16 to ratio916Text,
                    ),
                    selected = config.ratio,
                    onSelected = { next ->
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        config = config.copy(ratio = next)
                    },
                    modifier = Modifier.widthIn(max = 204.dp),
                )
            }

            // ── 可滚动预览与自由度定制区（小屏不挤出底栏）──
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val previewHeightDp = when (config.ratio) {
                    PosterRatio.SQUARE_1_1 -> 286.dp
                    PosterRatio.CARD_3_4 -> 324.dp
                    PosterRatio.STORY_9_16 -> 346.dp
                }
                Box(
                    modifier = Modifier
                        .height(previewHeightDp)
                        .aspectRatio(config.ratio.aspect)
                        .clip(cardShape)
                        .background(albumPalette?.base ?: Color(0xFF1A1B24))
                        .border(0.5.dp, Color.White.copy(alpha = if (colors.isDark) 0.16f else 0.30f), cardShape),
                    contentAlignment = Alignment.Center,
                ) {
                    val bmp = previewBitmap
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = titleText,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        IanProgressIndicator(color = Color.White.copy(alpha = 0.85f), size = 26.dp)
                    }
                }

                // ── 4 套精调海报模板（流光 / 典藏 / 画报 / 极简）──
                val templates = remember(tplFlowText, tplEditorialText, tplGalleryText, tplCinemaText) {
                    listOf(
                        PosterTemplate.APPLE_FLOW to tplFlowText,
                        PosterTemplate.EDITORIAL to tplEditorialText,
                        PosterTemplate.GALLERY to tplGalleryText,
                        PosterTemplate.CINEMA to tplCinemaText,
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                ) {
                    templates.forEach { (tpl, label) ->
                        val selected = config.template == tpl
                        PosterOptionChip(
                            label = label,
                            selected = selected,
                            accentColor = accentColor,
                            inactiveFill = chipFill,
                            contentColor = colors.content,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                val defaultAlign = when (tpl) {
                                    PosterTemplate.CINEMA -> PosterAlign.CENTER
                                    else -> config.align
                                }
                                config = config.copy(template = tpl, align = defaultAlign)
                            },
                        )
                    }
                }

                // ── 6 组氛围配色圆点（支持封面流光 / 深邃夜幕 / 纸白 / 主色 / 柔雾 / 暮光靛蓝）──
                val moods = remember(albumPalette, accentColor) {
                    val base = albumPalette?.base ?: Color(0xFF1B1D26)
                    val sec = albumPalette?.secondary ?: Color(0xFF3E355C)
                    listOf(
                        PosterMood.AUTO_COVER to listOf(accentColor, sec),
                        PosterMood.OBSIDIAN to listOf(Color(0xFF17181E), Color(0xFF282B36)),
                        PosterMood.IVORY_PAPER to listOf(Color(0xFFF6F3EC), Color(0xFFE7E1D6)),
                        PosterMood.ACCENT_TONE to listOf(accentColor, base),
                        PosterMood.MIST_PASTEL to listOf(
                            Color(
                                red = (accentColor.red * 0.25f + 0.72f).coerceIn(0f, 1f),
                                green = (accentColor.green * 0.25f + 0.72f).coerceIn(0f, 1f),
                                blue = (accentColor.blue * 0.25f + 0.72f).coerceIn(0f, 1f),
                            ),
                            Color(0xFFEFEFF4),
                        ),
                        PosterMood.MIDNIGHT_INK to listOf(Color(0xFF152036), Color(0xFF253759)),
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    moods.forEach { (mood, swatchColors) ->
                        val selected = config.mood == mood
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .then(
                                    if (selected) Modifier.border(2.dp, accentColor, CircleShape).padding(3.dp)
                                    else Modifier.border(0.75.dp, Color.White.copy(alpha = 0.28f), CircleShape),
                                )
                                .clip(CircleShape)
                                .background(Brush.linearGradient(swatchColors))
                                .clickable(role = Role.Button) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    config = config.copy(mood = mood)
                                },
                        )
                    }
                }

                // ── 排版自由度轻胶囊（对齐 · 字体 · 字号 · 译文 · 水印）──
                val fontSizeLabel = when (config.fontScale) {
                    PosterFontScale.SMALL -> sizeSText
                    PosterFontScale.MEDIUM -> sizeMText
                    PosterFontScale.LARGE -> sizeLText
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                ) {
                    PosterOptionChip(
                        label = if (config.align == PosterAlign.START) alignLeftText else alignCenterText,
                        icon = if (config.align == PosterAlign.START) "text.alignleft" else "text.aligncenter",
                        selected = false,
                        accentColor = accentColor,
                        inactiveFill = chipFill,
                        contentColor = colors.content,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            config = config.copy(
                                align = if (config.align == PosterAlign.START) PosterAlign.CENTER else PosterAlign.START,
                            )
                        },
                    )
                    PosterOptionChip(
                        label = if (config.font == PosterFont.SANS) fontSansText else fontSerifText,
                        icon = "textformat",
                        selected = config.font == PosterFont.SERIF,
                        accentColor = accentColor,
                        inactiveFill = chipFill,
                        contentColor = colors.content,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            config = config.copy(
                                font = if (config.font == PosterFont.SANS) PosterFont.SERIF else PosterFont.SANS,
                            )
                        },
                    )
                    PosterOptionChip(
                        label = fontSizeLabel,
                        icon = "textformat.size",
                        selected = config.fontScale != PosterFontScale.MEDIUM,
                        accentColor = accentColor,
                        inactiveFill = chipFill,
                        contentColor = colors.content,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            val next = when (config.fontScale) {
                                PosterFontScale.SMALL -> PosterFontScale.MEDIUM
                                PosterFontScale.MEDIUM -> PosterFontScale.LARGE
                                PosterFontScale.LARGE -> PosterFontScale.SMALL
                            }
                            config = config.copy(fontScale = next)
                        },
                    )
                    if (hasAnyTranslation) {
                        PosterOptionChip(
                            label = translationText,
                            icon = "translate",
                            selected = config.showTranslation,
                            accentColor = accentColor,
                            inactiveFill = chipFill,
                            contentColor = colors.content,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                config = config.copy(showTranslation = !config.showTranslation)
                            },
                        )
                    }
                    PosterOptionChip(
                        label = watermarkText,
                        icon = "sparkles",
                        selected = config.showWatermark,
                        accentColor = accentColor,
                        inactiveFill = chipFill,
                        contentColor = colors.content,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            config = config.copy(showWatermark = !config.showWatermark)
                        },
                    )
                }
            }

            // ── 固定底部真折射双胶囊（「保存相册」↔「分享海报」）──
            CompositionLocalProvider(
                LocalIosToolbarActionGroup provides null,
                LocalGlassSurfaceStyle provides GlassSurfaceStyle.Navigation,
            ) {
                BottomNavigationContact(
                    backdrop = sheetBackdrop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp)
                        .height(46.dp),
                ) {
                    GlassSurface(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            isWorking = true
                            scope.launch {
                                val saved = withContext(Dispatchers.IO) {
                                    runCatching {
                                        val full = renderLyricPosterBitmap(
                                            context = context,
                                            lines = lines,
                                            songTitle = songTitle,
                                            songArtist = songArtist,
                                            cover = coverBitmap,
                                            palette = albumPalette,
                                            config = config,
                                            widthPx = config.ratio.widthPx,
                                            heightPx = config.ratio.heightPx,
                                            lyricFontPreset = lyricFontPreset,
                                            customFontPath = customFontPath,
                                        )
                                        val ok = savePosterToGallery(context, full, songTitle)
                                        full.recycle()
                                        ok
                                    }.getOrDefault(false)
                                }
                                isWorking = false
                                AppToastManager.show(if (saved) savedToast else saveFailedToast)
                                if (saved) onDismiss()
                            }
                        },
                        enabled = !isWorking,
                        emphasis = GlassEmphasis.Regular,
                        style = GlassSurfaceStyle.Navigation,
                        shape = Capsule(),
                        backdrop = sheetBackdrop,
                        nativeNavigationFlex = true,
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SfIcon("arrow.down.to.line", null, tint = colors.content, size = 15.dp)
                            Text(
                                text = saveLabel,
                                style = IosTypography.subheadline.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.content,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }

                    Spacer(Modifier.width(SpringPresets.LiquidContactRestingGap))

                    GlassSurface(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            isWorking = true
                            scope.launch {
                                val shared = withContext(Dispatchers.IO) {
                                    runCatching {
                                        val full = renderLyricPosterBitmap(
                                            context = context,
                                            lines = lines,
                                            songTitle = songTitle,
                                            songArtist = songArtist,
                                            cover = coverBitmap,
                                            palette = albumPalette,
                                            config = config,
                                            widthPx = config.ratio.widthPx,
                                            heightPx = config.ratio.heightPx,
                                            lyricFontPreset = lyricFontPreset,
                                            customFontPath = customFontPath,
                                        )
                                        val file = writePosterToShareCache(context, full)
                                        full.recycle()
                                        file
                                    }.getOrNull()
                                }
                                isWorking = false
                                if (shared != null) {
                                    val ok = runCatching {
                                        val uri = FileProvider.getUriForFile(
                                            context,
                                            "${context.packageName}.fileprovider",
                                            shared,
                                        )
                                        val intent = Intent(Intent.ACTION_SEND).apply {
                                            type = "image/png"
                                            putExtra(Intent.EXTRA_STREAM, uri)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(Intent.createChooser(intent, shareChooserTitle))
                                        true
                                    }.getOrDefault(false)
                                    if (!ok) AppToastManager.show(shareFailedToast)
                                } else {
                                    AppToastManager.show(shareFailedToast)
                                }
                            }
                        },
                        enabled = !isWorking,
                        emphasis = GlassEmphasis.Prominent,
                        style = GlassSurfaceStyle.Navigation,
                        shape = Capsule(),
                        navigationSurfaceColor = accentColor,
                        backdrop = sheetBackdrop,
                        nativeNavigationFlex = true,
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (isWorking) {
                                IanProgressIndicator(color = Color.White, size = 15.dp)
                            } else {
                                SfIcon("square.and.arrow.up", null, tint = Color.White, size = 15.dp)
                            }
                            Text(
                                text = shareLabel,
                                style = IosTypography.subheadline.copy(fontWeight = FontWeight.SemiBold),
                                color = Color.White,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun PosterOptionChip(
    label: String,
    selected: Boolean,
    accentColor: Color,
    inactiveFill: Color,
    contentColor: Color,
    onClick: () -> Unit,
    icon: String? = null,
) {
    val bg = if (selected) accentColor.copy(alpha = 0.22f) else inactiveFill
    val fg = if (selected) accentColor else contentColor
    val chipInteraction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .height(32.dp)
            .liquidPressFeedback(chipInteraction, pressedScale = 0.93f, pressedAlpha = 0.82f)
            .clip(Capsule())
            .background(bg)
            .then(
                if (selected) Modifier.border(0.75.dp, accentColor.copy(alpha = 0.48f), Capsule())
                else Modifier,
            )
            .clickable(
                interactionSource = chipInteraction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            SfIcon(systemName = icon, contentDescription = null, tint = fg, size = 13.dp)
        }
        Text(
            text = label,
            style = IosTypography.footnote.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium),
            color = fg,
            maxLines = 1,
            softWrap = false,
        )
    }
}

private data class PosterInkPalette(
    val isLightBg: Boolean,
    val mainInk: Int,
    val subInk: Int,
    val faintInk: Int,
    val frameStroke: Int,
    val sansTypefaceResolver: (Int) -> Typeface = { w -> Typeface.create(Typeface.SANS_SERIF, w, false) },
)

private fun renderLyricPosterBitmap(
    context: Context,
    lines: List<LyricPosterLine>,
    songTitle: String,
    songArtist: String,
    cover: Bitmap?,
    palette: AlbumPalette?,
    config: PosterConfig,
    widthPx: Int,
    heightPx: Int,
    lyricFontPreset: LyricFontPreset = LyricFontPreset.APPLE,
    customFontPath: String = "",
): Bitmap {
    val bmp = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bmp)
    val w = widthPx.toFloat()
    val h = heightPx.toFloat()

    val sansResolver: (Int) -> Typeface = { weight ->
        LyricTypography.resolveAndroidTypeface(context, lyricFontPreset, customFontPath, weight)
    }
    val ink = drawPosterBackdrop(canvas, w, h, cover, palette, config).copy(
        sansTypefaceResolver = sansResolver,
    )
    val padX = w * 0.088f
    val contentW = (w - padX * 2f).toInt().coerceAtLeast(100)
    val effectiveLines = lines.map { line ->
        if (config.showTranslation) line else line.copy(translation = null)
    }

    when (config.template) {
        PosterTemplate.APPLE_FLOW -> drawAppleFlowPoster(
            canvas, w, h, padX, contentW, effectiveLines, songTitle, songArtist, cover, palette, config, ink,
        )
        PosterTemplate.EDITORIAL -> drawEditorialPoster(
            canvas, w, h, padX, contentW, effectiveLines, songTitle, songArtist, cover, palette, config, ink,
        )
        PosterTemplate.GALLERY -> drawGalleryPoster(
            canvas, w, h, padX, contentW, effectiveLines, songTitle, songArtist, cover, palette, config, ink,
        )
        PosterTemplate.CINEMA -> drawCinemaPoster(
            canvas, w, h, padX, contentW, effectiveLines, songTitle, songArtist, config, ink,
        )
    }

    // 极细内高光画框
    canvas.drawRect(
        0.75f,
        0.75f,
        w - 0.75f,
        h - 0.75f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.5f
            color = ink.frameStroke
        },
    )

    return bmp
}

private fun drawPosterBackdrop(
    canvas: AndroidCanvas,
    w: Float,
    h: Float,
    cover: Bitmap?,
    palette: AlbumPalette?,
    config: PosterConfig,
): PosterInkPalette {
    val base = palette?.base ?: Color(0xFF15171F)
    val primary = palette?.primary ?: Color(0xFF23283A)
    val secondary = palette?.secondary ?: Color(0xFF332D49)
    val tertiary = palette?.tertiary ?: Color(0xFF473E5E)
    val theme = palette?.themeColor ?: Color(0xFFFF375F)

    fun drawAura(cx: Float, cy: Float, radius: Float, color: Color, alpha: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = RadialGradient(cx, cy, radius, color.copy(alpha = alpha).toArgb(), color.copy(alpha = 0f).toArgb(), Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, radius, p)
    }

    val isLightBg: Boolean
    when (config.mood) {
        PosterMood.AUTO_COVER -> {
            isLightBg = false
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            bgPaint.shader = LinearGradient(0f, 0f, w * 0.6f, h, base.toArgb(), primary.toArgb(), Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, w, h, bgPaint)
            if (cover != null) {
                val soft = createSilkyBlurredCover(cover)
                val cm = ColorMatrix().apply { setSaturation(1.36f) }
                val washPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                    alpha = 152
                    colorFilter = ColorMatrixColorFilter(cm)
                }
                val scale = maxOf(w / soft.width, h / soft.height) * 1.24f
                val sw = soft.width * scale
                val sh = soft.height * scale
                val dst = RectF((w - sw) * 0.5f, (h - sh) * 0.5f, (w + sw) * 0.5f, (h + sh) * 0.5f)
                canvas.drawBitmap(soft, null, dst, washPaint)
                soft.recycle()
            }
            drawAura(w * 0.18f, h * 0.16f, min(w, h) * 0.88f, theme, if (cover != null) 0.22f else 0.42f)
            drawAura(w * 0.86f, h * 0.82f, min(w, h) * 0.86f, secondary, if (cover != null) 0.24f else 0.46f)
            if (config.template == PosterTemplate.EDITORIAL) {
                drawAura(w * 0.22f, h * 0.84f, min(w, h) * 0.78f, tertiary, 0.28f)
            }
            canvas.drawRect(
                0f, 0f, w, h,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        0f, 0f, 0f, h,
                        intArrayOf(0x3D000000, 0x22000000, 0x5C000000),
                        floatArrayOf(0f, 0.48f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                },
            )
        }

        PosterMood.OBSIDIAN -> {
            isLightBg = false
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            bgPaint.shader = LinearGradient(0f, 0f, w, h, 0xFF0E0F14.toInt(), 0xFF1A1C24.toInt(), Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, w, h, bgPaint)
            drawAura(w * 0.22f, h * 0.20f, min(w, h) * 0.82f, theme, 0.22f)
            drawAura(w * 0.82f, h * 0.85f, min(w, h) * 0.75f, secondary, 0.18f)
        }

        PosterMood.IVORY_PAPER -> {
            isLightBg = true
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            bgPaint.shader = LinearGradient(0f, 0f, 0f, h, 0xFFF7F4EE.toInt(), 0xFFECE6DC.toInt(), Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, w, h, bgPaint)
            drawAura(w * 0.85f, h * 0.14f, min(w, h) * 0.78f, theme, 0.08f)
        }

        PosterMood.ACCENT_TONE -> {
            val lum = LyricPosterMath.prefersDarkInk(theme.red * 0.78f, theme.green * 0.78f, theme.blue * 0.78f)
            isLightBg = lum
            val deep = Color(theme.red * 0.42f, theme.green * 0.42f, theme.blue * 0.42f, 1f)
            val rich = Color(theme.red * 0.78f, theme.green * 0.78f, theme.blue * 0.78f, 1f)
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            bgPaint.shader = LinearGradient(0f, 0f, w, h, rich.toArgb(), deep.toArgb(), Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, w, h, bgPaint)
            drawAura(w * 0.20f, h * 0.16f, min(w, h) * 0.85f, theme, 0.35f)
            drawAura(w * 0.84f, h * 0.86f, min(w, h) * 0.75f, base, 0.35f)
        }

        PosterMood.MIST_PASTEL -> {
            isLightBg = true
            val topTint = Color(
                red = (theme.red * 0.20f + 0.78f).coerceIn(0f, 1f),
                green = (theme.green * 0.20f + 0.78f).coerceIn(0f, 1f),
                blue = (theme.blue * 0.20f + 0.78f).coerceIn(0f, 1f),
            )
            val botTint = Color(
                red = (secondary.red * 0.14f + 0.84f).coerceIn(0f, 1f),
                green = (secondary.green * 0.14f + 0.84f).coerceIn(0f, 1f),
                blue = (secondary.blue * 0.14f + 0.84f).coerceIn(0f, 1f),
            )
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            bgPaint.shader = LinearGradient(0f, 0f, w, h, topTint.toArgb(), botTint.toArgb(), Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, w, h, bgPaint)
            drawAura(w * 0.16f, h * 0.18f, min(w, h) * 0.85f, theme, 0.16f)
            drawAura(w * 0.86f, h * 0.82f, min(w, h) * 0.80f, tertiary, 0.14f)
        }

        PosterMood.MIDNIGHT_INK -> {
            isLightBg = false
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            bgPaint.shader = LinearGradient(0f, 0f, w * 0.5f, h, 0xFF10192D.toInt(), 0xFF22304E.toInt(), Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, w, h, bgPaint)
            drawAura(w * 0.82f, h * 0.20f, min(w, h) * 0.85f, Color(0xFF4F78C8), 0.26f)
            drawAura(w * 0.18f, h * 0.86f, min(w, h) * 0.78f, theme, 0.18f)
        }
    }

    // 极细胶片颗粒消除渐变色阶
    val grainBmp = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
    val rng = Random(42)
    val pixels = IntArray(128 * 128)
    val grainAlpha = if (isLightBg) 6 else 9
    for (i in pixels.indices) {
        val v = rng.nextInt(256)
        pixels[i] = (grainAlpha shl 24) or (v shl 16) or (v shl 8) or v
    }
    grainBmp.setPixels(pixels, 0, 128, 0, 0, 128, 128)
    canvas.drawRect(
        0f, 0f, w, h,
        Paint().apply { shader = BitmapShader(grainBmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT) },
    )
    grainBmp.recycle()

    return if (isLightBg) {
        PosterInkPalette(
            isLightBg = true,
            mainInk = 0xFF171920.toInt(),
            subInk = 0xA8171920.toInt(),
            faintInk = 0x5C171920.toInt(),
            frameStroke = 0x16000000,
        )
    } else {
        PosterInkPalette(
            isLightBg = false,
            mainInk = 0xFFFFFFFF.toInt(),
            subInk = 0xBAFFFFFF.toInt(),
            faintInk = 0x7AFFFFFF.toInt(),
            frameStroke = 0x1EFFFFFF,
        )
    }
}

/** 模板 1：经典 Apple Music 流光卡（顶部封面 + 歌名/歌手 + 自适应不触底歌词） */
private fun drawAppleFlowPoster(
    canvas: AndroidCanvas,
    w: Float,
    h: Float,
    padX: Float,
    contentW: Int,
    lines: List<LyricPosterLine>,
    songTitle: String,
    songArtist: String,
    cover: Bitmap?,
    palette: AlbumPalette?,
    config: PosterConfig,
    ink: PosterInkPalette,
) {
    val headerTop = h * 0.068f
    val thumbSize = min(w * 0.142f, h * 0.125f)
    val thumbRect = RectF(padX, headerTop, padX + thumbSize, headerTop + thumbSize)
    drawRoundedCoverArt(canvas, thumbRect, thumbSize * 0.16f, cover, palette, ink)

    val metaX = padX + thumbSize + w * 0.036f
    drawTrackMeta(
        canvas = canvas,
        x = metaX,
        centerY = thumbRect.centerY(),
        maxW = (w - padX - metaX).coerceAtLeast(80f),
        w = w,
        songTitle = songTitle,
        songArtist = songArtist,
        ink = ink,
        font = config.font,
    )

    val footerReserve = if (config.showWatermark) h * 0.095f else h * 0.065f
    val bodyTop = thumbRect.bottom + h * 0.052f
    val bodyBottom = h - footerReserve
    drawAutoFittedLyricsBlock(
        canvas = canvas,
        lines = lines,
        padX = padX,
        contentW = contentW,
        topBound = bodyTop,
        bottomBound = bodyBottom,
        canvasW = w,
        config = config,
        ink = ink,
        centerVertically = true,
    )

    if (config.showWatermark) {
        drawWatermark(canvas, w - padX, h - h * 0.048f, w, ink, Paint.Align.RIGHT)
    }
}

/** 模板 2：典藏卡片（升级版原经典构图：轻盈引号 + 自适应居中/左排歌词 + 细分割线 + 底部封面与水印） */
private fun drawEditorialPoster(
    canvas: AndroidCanvas,
    w: Float,
    h: Float,
    padX: Float,
    contentW: Int,
    lines: List<LyricPosterLine>,
    songTitle: String,
    songArtist: String,
    cover: Bitmap?,
    palette: AlbumPalette?,
    config: PosterConfig,
    ink: PosterInkPalette,
) {
    val quotePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ink.faintInk
        textSize = min(w * 0.145f, h * 0.11f)
        typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        textAlign = if (config.align == PosterAlign.CENTER) Paint.Align.CENTER else Paint.Align.LEFT
    }
    val quoteY = h * 0.135f
    val quoteX = if (config.align == PosterAlign.CENTER) w * 0.5f else padX - w * 0.008f
    canvas.drawText("“", quoteX, quoteY, quotePaint)

    val footerBottom = h - h * 0.062f
    val thumbSize = min(w * 0.132f, h * 0.112f)
    val thumbTop = footerBottom - thumbSize
    val dividerY = thumbTop - h * 0.032f

    canvas.drawLine(
        padX,
        dividerY,
        w - padX,
        dividerY,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink.faintInk
            strokeWidth = (w * 0.0016f).coerceAtLeast(1.2f)
        },
    )

    val thumbRect = RectF(padX, thumbTop, padX + thumbSize, thumbTop + thumbSize)
    drawRoundedCoverArt(canvas, thumbRect, thumbSize * 0.18f, cover, palette, ink)

    val textStartX = padX + thumbSize + w * 0.034f
    val wmReserve = if (config.showWatermark) w * 0.16f else 0f
    drawTrackMeta(
        canvas = canvas,
        x = textStartX,
        centerY = thumbRect.centerY(),
        maxW = (w - padX - textStartX - wmReserve).coerceAtLeast(80f),
        w = w,
        songTitle = songTitle,
        songArtist = songArtist,
        ink = ink,
        font = config.font,
    )

    if (config.showWatermark) {
        drawWatermark(canvas, w - padX, thumbRect.centerY() + w * 0.010f, w, ink, Paint.Align.RIGHT)
    }

    drawAutoFittedLyricsBlock(
        canvas = canvas,
        lines = lines,
        padX = padX,
        contentW = contentW,
        topBound = quoteY + h * 0.020f,
        bottomBound = dividerY - h * 0.036f,
        canvasW = w,
        config = config,
        ink = ink,
        centerVertically = true,
    )
}

/** 模板 3：黑胶画报（上半张大画幅圆角封面主体 + 下半区精排歌词与曲目信息） */
private fun drawGalleryPoster(
    canvas: AndroidCanvas,
    w: Float,
    h: Float,
    padX: Float,
    contentW: Int,
    lines: List<LyricPosterLine>,
    songTitle: String,
    songArtist: String,
    cover: Bitmap?,
    palette: AlbumPalette?,
    config: PosterConfig,
    ink: PosterInkPalette,
) {
    val coverTop = h * 0.072f
    val maxArtSide = min(w - padX * 2f, h * if (config.ratio == PosterRatio.SQUARE_1_1) 0.40f else 0.43f)
    val artLeft = (w - maxArtSide) * 0.5f
    val artRect = RectF(artLeft, coverTop, artLeft + maxArtSide, coverTop + maxArtSide)
    drawRoundedCoverArt(canvas, artRect, maxArtSide * 0.065f, cover, palette, ink, bigShadow = true)

    val footerY = h - h * 0.052f
    val metaLine = listOfNotNull(
        songTitle.takeIf { it.isNotBlank() },
        songArtist.takeIf { it.isNotBlank() },
    ).joinToString(" · ").ifBlank { "IMusic" }
    val metaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ink.subInk
        textSize = w * 0.031f
        typeface = posterTypeface(config.font, 500, ink)
    }
    val wmReserve = if (config.showWatermark) w * 0.16f else 0f
    val ellipsized = android.text.TextUtils.ellipsize(
        metaLine, metaPaint, (w - padX * 2f - wmReserve).coerceAtLeast(80f), android.text.TextUtils.TruncateAt.END,
    ).toString()
    canvas.drawText(ellipsized, padX, footerY, metaPaint)
    if (config.showWatermark) {
        drawWatermark(canvas, w - padX, footerY, w, ink, Paint.Align.RIGHT)
    }

    drawAutoFittedLyricsBlock(
        canvas = canvas,
        lines = lines,
        padX = padX,
        contentW = contentW,
        topBound = artRect.bottom + h * 0.044f,
        bottomBound = footerY - h * 0.050f,
        canvasW = w,
        config = config,
        ink = ink,
        centerVertically = true,
        baseSizeMultiplier = 0.86f,
    )
}

/** 模板 4：极简胶片（纯大字歌词居中呼吸 + 底部一行极简曲目） */
private fun drawCinemaPoster(
    canvas: AndroidCanvas,
    w: Float,
    h: Float,
    padX: Float,
    contentW: Int,
    lines: List<LyricPosterLine>,
    songTitle: String,
    songArtist: String,
    config: PosterConfig,
    ink: PosterInkPalette,
) {
    val footerY = h - h * 0.064f
    val metaLine = listOfNotNull(
        songTitle.takeIf { it.isNotBlank() },
        songArtist.takeIf { it.isNotBlank() },
    ).joinToString("  ·  ").ifBlank { "IMusic" }
    val metaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ink.subInk
        textSize = w * 0.031f
        typeface = posterTypeface(config.font, 500, ink)
        textAlign = Paint.Align.CENTER
        letterSpacing = 0.03f
    }
    val safeMeta = android.text.TextUtils.ellipsize(
        metaLine, metaPaint, (w - padX * 2f).coerceAtLeast(80f), android.text.TextUtils.TruncateAt.END,
    ).toString()
    canvas.drawText(safeMeta, w * 0.5f, footerY - if (config.showWatermark) w * 0.044f else 0f, metaPaint)
    if (config.showWatermark) {
        drawWatermark(canvas, w * 0.5f, footerY + w * 0.004f, w, ink, Paint.Align.CENTER)
    }

    drawAutoFittedLyricsBlock(
        canvas = canvas,
        lines = lines,
        padX = padX,
        contentW = contentW,
        topBound = h * 0.11f,
        bottomBound = footerY - h * 0.10f,
        canvasW = w,
        config = config,
        ink = ink,
        centerVertically = true,
        baseSizeMultiplier = 1.06f,
    )
}

/** 自适应排布歌词块：通过 [LyricPosterMath.fitFontSizeToHeight] 严格保证永不溢出、永不触底。 */
private fun drawAutoFittedLyricsBlock(
    canvas: AndroidCanvas,
    lines: List<LyricPosterLine>,
    padX: Float,
    contentW: Int,
    topBound: Float,
    bottomBound: Float,
    canvasW: Float,
    config: PosterConfig,
    ink: PosterInkPalette,
    centerVertically: Boolean,
    baseSizeMultiplier: Float = 1f,
) {
    if (lines.isEmpty()) return
    val availableH = (bottomBound - topBound).coerceAtLeast(40f)
    val baseSize = when {
        lines.size >= 5 -> canvasW * 0.056f
        lines.size == 4 -> canvasW * 0.062f
        lines.size == 3 -> canvasW * 0.068f
        else -> canvasW * 0.078f
    } * config.fontScale.factor * baseSizeMultiplier
    val minSize = canvasW * 0.026f
    val layoutAlign = if (config.align == PosterAlign.CENTER) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL

    fun buildBlocks(fontSize: Float): Triple<List<Pair<StaticLayout, StaticLayout?>>, Float, Pair<Float, Float>> {
        val mainPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink.mainInk
            textSize = fontSize
            typeface = posterTypeface(config.font, 700, ink)
            letterSpacing = if (config.font == PosterFont.SANS) -0.022f else 0.005f
            if (!ink.isLightBg) {
                setShadowLayer(canvasW * 0.016f, 0f, canvasW * 0.004f, 0x28000000)
            }
        }
        val transPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink.subInk
            textSize = fontSize * 0.54f
            typeface = posterTypeface(config.font, 500, ink)
            letterSpacing = if (config.font == PosterFont.SANS) -0.010f else 0f
        }
        val blockGap = fontSize * 0.46f
        val transGap = fontSize * 0.14f
        val blocks = lines.map { line ->
            val mainLayout = StaticLayout.Builder.obtain(line.text, 0, line.text.length, mainPaint, contentW)
                .setAlignment(layoutAlign)
                .setLineSpacing(fontSize * 0.14f, 1.0f)
                .setIncludePad(false)
                .build()
            val transLayout = line.translation?.takeIf { it.isNotBlank() }?.let { trans ->
                StaticLayout.Builder.obtain(trans, 0, trans.length, transPaint, contentW)
                    .setAlignment(layoutAlign)
                    .setLineSpacing(fontSize * 0.08f, 1.0f)
                    .setIncludePad(false)
                    .build()
            }
            mainLayout to transLayout
        }
        val totalH = blocks.sumOf { (m, t) ->
            m.height + if (t != null) transGap.toInt() + t.height else 0
        }.toFloat() + (blocks.size - 1).coerceAtLeast(0) * blockGap
        return Triple(blocks, totalH, blockGap to transGap)
    }

    val fittedSize = LyricPosterMath.fitFontSizeToHeight(
        desiredFontSize = baseSize,
        minFontSize = minSize,
        availableHeight = availableH,
        measureHeight = { sz -> buildBlocks(sz).second },
    )
    val (blocks, totalH, gaps) = buildBlocks(fittedSize)
    val (blockGap, transGap) = gaps

    var cursorY = if (centerVertically) {
        topBound + ((availableH - totalH) * 0.5f).coerceAtLeast(0f)
    } else {
        topBound
    }
    canvas.save()
    canvas.clipRect(padX, topBound, padX + contentW, bottomBound)
    blocks.forEach { (mainLayout, transLayout) ->
        canvas.save()
        canvas.translate(padX, cursorY)
        mainLayout.draw(canvas)
        canvas.restore()
        cursorY += mainLayout.height
        if (transLayout != null) {
            cursorY += transGap
            canvas.save()
            canvas.translate(padX, cursorY)
            transLayout.draw(canvas)
            canvas.restore()
            cursorY += transLayout.height
        }
        cursorY += blockGap
    }
    canvas.restore()
}

private fun drawRoundedCoverArt(
    canvas: AndroidCanvas,
    rect: RectF,
    radius: Float,
    cover: Bitmap?,
    palette: AlbumPalette?,
    ink: PosterInkPalette,
    bigShadow: Boolean = false,
) {
    val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (ink.isLightBg) 0x20000000 else 0x38000000
        val blurR = rect.width() * if (bigShadow) 0.14f else 0.20f
        val dy = rect.width() * if (bigShadow) 0.06f else 0.08f
        setShadowLayer(blurR, 0f, dy, if (ink.isLightBg) 0x32000000 else 0x4E000000)
    }
    canvas.drawRoundRect(rect, radius, radius, shadowPaint)

    val clipPath = AndroidPath().apply { addRoundRect(rect, radius, radius, AndroidPath.Direction.CW) }
    canvas.save()
    canvas.clipPath(clipPath)
    if (cover != null) {
        val coverRect = RectF(0f, 0f, cover.width.toFloat(), cover.height.toFloat())
        val scale = maxOf(rect.width() / coverRect.width(), rect.height() / coverRect.height())
        val sw = coverRect.width() * scale
        val sh = coverRect.height() * scale
        val dst = RectF(
            rect.centerX() - sw * 0.5f,
            rect.centerY() - sh * 0.5f,
            rect.centerX() + sw * 0.5f,
            rect.centerY() + sh * 0.5f,
        )
        canvas.drawBitmap(cover, null, dst, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
    } else {
        val fallback = (palette?.themeColor ?: Color(0xFFFF375F)).copy(alpha = 0.42f).toArgb()
        canvas.drawRect(rect, Paint().apply { color = fallback })
    }
    canvas.restore()

    canvas.drawRoundRect(
        rect,
        radius,
        radius,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.6f
            color = if (ink.isLightBg) 0x1F000000 else 0x3AFFFFFF
        },
    )
}

private fun drawTrackMeta(
    canvas: AndroidCanvas,
    x: Float,
    centerY: Float,
    maxW: Float,
    w: Float,
    songTitle: String,
    songArtist: String,
    ink: PosterInkPalette,
    font: PosterFont,
) {
    val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ink.mainInk
        textSize = w * 0.040f
        typeface = posterTypeface(font, 600, ink)
        letterSpacing = if (font == PosterFont.SANS) -0.016f else 0f
    }
    val artistPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ink.subInk
        textSize = w * 0.032f
        typeface = posterTypeface(font, 400, ink)
    }
    val safeTitle = android.text.TextUtils.ellipsize(
        songTitle.ifBlank { "IMusic" }, titlePaint, maxW, android.text.TextUtils.TruncateAt.END,
    ).toString()
    val safeArtist = android.text.TextUtils.ellipsize(
        songArtist, artistPaint, maxW, android.text.TextUtils.TruncateAt.END,
    ).toString()
    if (safeArtist.isNotBlank()) {
        canvas.drawText(safeTitle, x, centerY - w * 0.008f, titlePaint)
        canvas.drawText(safeArtist, x, centerY + w * 0.036f, artistPaint)
    } else {
        canvas.drawText(safeTitle, x, centerY + w * 0.013f, titlePaint)
    }
}

private fun drawWatermark(
    canvas: AndroidCanvas,
    x: Float,
    y: Float,
    w: Float,
    ink: PosterInkPalette,
    align: Paint.Align,
) {
    val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ink.faintInk
        textSize = w * 0.028f
        textAlign = align
        typeface = Typeface.create(Typeface.SANS_SERIF, 600, false)
        letterSpacing = 0.05f
    }
    canvas.drawText("IMusic", x, y, brandPaint)
}

private fun posterTypeface(font: PosterFont, weight: Int, ink: PosterInkPalette): Typeface {
    if (font == PosterFont.SERIF) return Typeface.create(Typeface.SERIF, weight, false)
    return ink.sansTypefaceResolver(weight)
}

/** 64×64 双遍可分离盒式模糊（约 1ms），输出零色块的丝滑流光封面底衬。 */
private fun createSilkyBlurredCover(source: Bitmap): Bitmap {
    val size = 64
    val small = Bitmap.createScaledBitmap(source, size, size, true)
    val src = IntArray(size * size)
    val tmp = IntArray(size * size)
    small.getPixels(src, 0, size, 0, 0, size, size)
    val radius = 6
    val div = radius * 2 + 1
    repeat(2) {
        for (y in 0 until size) {
            val row = y * size
            for (x in 0 until size) {
                var r = 0
                var g = 0
                var b = 0
                for (dx in -radius..radius) {
                    val c = src[row + (x + dx).coerceIn(0, size - 1)]
                    r += (c ushr 16) and 0xFF
                    g += (c ushr 8) and 0xFF
                    b += c and 0xFF
                }
                tmp[row + x] = (0xFF shl 24) or ((r / div) shl 16) or ((g / div) shl 8) or (b / div)
            }
        }
        for (x in 0 until size) {
            for (y in 0 until size) {
                var r = 0
                var g = 0
                var b = 0
                for (dy in -radius..radius) {
                    val c = tmp[(y + dy).coerceIn(0, size - 1) * size + x]
                    r += (c ushr 16) and 0xFF
                    g += (c ushr 8) and 0xFF
                    b += c and 0xFF
                }
                src[y * size + x] = (0xFF shl 24) or ((r / div) shl 16) or ((g / div) shl 8) or (b / div)
            }
        }
    }
    small.setPixels(src, 0, size, 0, 0, size, size)
    return small
}

private fun savePosterToGallery(context: Context, bitmap: Bitmap, songTitle: String): Boolean {
    val safeName = songTitle.replace(Regex("[^a-zA-Z0-9\\u4e00-\\u9fa5_-]"), "_").take(28).ifBlank { "lyric" }
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "IMusic_${safeName}_${System.currentTimeMillis()}.png")
        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/IMusic")
        put(MediaStore.Images.Media.IS_PENDING, 1)
    }
    val resolver = context.contentResolver
    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
    return runCatching {
        resolver.openOutputStream(uri)?.use { out ->
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out))
        } ?: error("Null output stream")
        values.clear()
        values.put(MediaStore.Images.Media.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        true
    }.getOrElse {
        resolver.delete(uri, null, null)
        false
    }
}

private fun writePosterToShareCache(context: Context, bitmap: Bitmap): File {
    val dir = File(context.cacheDir, "shared_posters").apply { mkdirs() }
    val cutoff = System.currentTimeMillis() - 86_400_000L
    dir.listFiles()?.forEach { old -> if (old.lastModified() < cutoff) old.delete() }
    val outFile = File(dir, "imusic_lyric_${System.currentTimeMillis()}.png")
    FileOutputStream(outFile).use { out ->
        check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out))
    }
    return outFile
}
