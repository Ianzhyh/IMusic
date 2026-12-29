/*
 * Ported 1:1 from MeiloX PlayerKaraokeLineText.kt (adapted from accompanist-lyrics-ui 1.0.19).
 * Provides critically damped stateless syllable lift, PreparedLongTone Swell animation,
 * quantized glow shadows, and BlendMode.DstIn row gradient sweep.
 */
package com.ianmusica.android.ui.lyrics

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeAlignment
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeLine
import com.mocharealm.accompanist.lyrics.ui.composable.lyrics.LyricsLineItem
import com.mocharealm.accompanist.lyrics.ui.composable.lyrics.RowRenderData
import com.mocharealm.accompanist.lyrics.ui.composable.lyrics.SyllableLayout
import com.mocharealm.accompanist.lyrics.ui.composable.lyrics.calculateBalancedLines
import com.mocharealm.accompanist.lyrics.ui.composable.lyrics.calculateRowRenderData
import com.mocharealm.accompanist.lyrics.ui.composable.lyrics.calculateStaticLineLayout
import com.mocharealm.accompanist.lyrics.ui.composable.lyrics.measureSyllablesAndDetermineAnimation
import com.mocharealm.accompanist.lyrics.ui.utils.LayerPaint
import com.mocharealm.accompanist.lyrics.ui.utils.easing.Bounce
import com.mocharealm.accompanist.lyrics.ui.utils.easing.Swell
import com.mocharealm.accompanist.lyrics.ui.utils.isPunctuation
import com.mocharealm.accompanist.lyrics.ui.utils.isPureCjk
import com.mocharealm.accompanist.lyrics.ui.utils.isRtl
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

internal const val KaraokeSyllableLiftSettleMs = 700
private const val SyllableLiftPx = 4f
// 单位质量、刚度 14、阻尼 7 的真实欠阻尼谐振参数：衰减 3.5，角频率 sqrt(14 - 3.5²) = sqrt(1.75)
private const val SyllableLiftAngularFrequency = 1.3228756555322954
// 未唱态字透明度严格锁定 0.20：配合外层非焦点行纯净 Alpha（默认 0.40）在 BlendMode.Plus 下产出 0.08 柔暗层次，
// 焦点行已唱字保持 1.0 纯白高光，亮/暗封面下皆与 Apple Music 质感完全一致。
internal const val InactiveLyricAlpha = 0.20f

internal fun continuousUnstartedAlpha(@Suppress("UNUSED_PARAMETER") inactiveBrightness: Float = 0.40f): Float =
    InactiveLyricAlpha

private const val GlowBlurStepsPerPx = 2
private const val MaxGlowBlurPx = 10
private val KaraokeCaptionSpacing = 2.dp

internal class KaraokeRenderTimeWindow(
    val first: Int,
    val last: Int,
    private val safeRawFirst: Int,
    private val safeRawLast: Int,
) {
    fun canChangeAt(timeMs: Int): Boolean =
        timeMs < safeRawFirst || timeMs > safeRawLast || (timeMs >= first && timeMs < last)

    fun sample(timeMs: Int): Int {
        if (timeMs < safeRawFirst || timeMs > safeRawLast) return timeMs
        return timeMs.coerceIn(first, last)
    }
}

internal fun karaokeRenderTimeWindow(line: KaraokeLine): KaraokeRenderTimeWindow? {
    val nested = (line as? KaraokeLine.MainKaraokeLine)?.accompanimentLines.orEmpty()
    val renderLines = listOf(line) + nested
    var first = line.start.toLong()
    var last = line.end.toLong()
    var earliestSyllable = Long.MAX_VALUE
    var latestSyllable = Long.MIN_VALUE
    for (renderLine in renderLines) {
        if (renderLine.end <= renderLine.start || renderLine.syllables.isEmpty()) return null
        first = minOf(first, renderLine.start.toLong())
        last = maxOf(last, renderLine.end.toLong())
        if (renderLine !== line) {
            first = minOf(first, renderLine.start.toLong() - 600L)
            last = maxOf(last, renderLine.end.toLong() + 600L)
        }
        for (syllable in renderLine.syllables) {
            if (syllable.end <= syllable.start || syllable.content.isEmpty()) return null
            val start = syllable.start.toLong()
            earliestSyllable = minOf(earliestSyllable, start)
            latestSyllable = maxOf(latestSyllable, start)
            first = minOf(first, start)
            last = maxOf(last, syllable.end.toLong(), start + KaraokeSyllableLiftSettleMs)
        }
    }

    val exactFloatInteger = 1L shl 24
    first -= 16L
    last += 16L
    if (first < -exactFloatInteger || last > exactFloatInteger ||
        last - first > exactFloatInteger
    ) return null

    val safeRawFirst = maxOf(Int.MIN_VALUE.toLong(), Int.MIN_VALUE.toLong() + latestSyllable)
    val safeRawLast = minOf(Int.MAX_VALUE.toLong(), Int.MAX_VALUE.toLong() + earliestSyllable)
    if (first < safeRawFirst || last > safeRawLast) return null
    return KaraokeRenderTimeWindow(first.toInt(), last.toInt(), safeRawFirst.toInt(), safeRawLast.toInt())
}

private val activeLyricGradient = Color.White.let { color ->
    Brush.horizontalGradient(listOf(color, color))
}

private val defaultGlowColor = Color.White.copy(alpha = 0.40f)
private val activeSyllableGlowColor = Color.White.copy(alpha = 0.32f)
private val defaultGlowShadows by lazy {
    Array(MaxGlowBlurPx * GlowBlurStepsPerPx + 1) { index ->
        if (index == 0) Shadow.None
        else Shadow(color = defaultGlowColor, offset = Offset.Zero, blurRadius = index.toFloat() / GlowBlurStepsPerPx)
    }
}
private val activeSyllableGlowShadows by lazy {
    Array(MaxGlowBlurPx * GlowBlurStepsPerPx + 1) { index ->
        if (index == 0) Shadow.None
        else Shadow(color = activeSyllableGlowColor, offset = Offset.Zero, blurRadius = index.toFloat() / GlowBlurStepsPerPx)
    }
}

private fun glowShadow(color: Color, blurRadius: Float): Shadow {
    val step = (blurRadius * GlowBlurStepsPerPx).roundToInt().coerceAtMost(MaxGlowBlurPx * GlowBlurStepsPerPx)
    if (step <= 0) return Shadow.None
    if (color == defaultGlowColor && step < defaultGlowShadows.size) {
        return defaultGlowShadows[step]
    }
    if (color == activeSyllableGlowColor && step < activeSyllableGlowShadows.size) {
        return activeSyllableGlowShadows[step]
    }
    return Shadow(color = color, offset = Offset.Zero, blurRadius = step.toFloat() / GlowBlurStepsPerPx)
}

/** 欠阻尼物理弹簧逐字抬升（质量 1 / 刚度 14 / 阻尼 7）：仅由播放时刻采样，拖动进度条无状态瞬时响应。 */
internal fun karaokeLiftOffset(progress: Float, liftPx: Float = SyllableLiftPx): Float {
    if (progress <= 0f) return 0f
    if (progress >= 1f) return -liftPx

    val seconds = progress * (KaraokeSyllableLiftSettleMs / 1000.0)
    val phase = SyllableLiftAngularFrequency * seconds
    val remaining = exp(-3.5 * seconds) *
        (cos(phase) + 3.5 / SyllableLiftAngularFrequency * sin(phase))
    return (-liftPx * (1.0 - remaining)).toFloat()
}

private fun createLineGradientBrush(
    rowData: RowRenderData,
    currentTimeMs: Int,
    isRtl: Boolean,
    minFadeWidthPx: Float = 120f,
    inactiveAlpha: Float = InactiveLyricAlpha,
): Brush {
    val activeColor = Color.White
    val inactiveColor = Color.White.copy(alpha = inactiveAlpha)
    val midBrightColor = Color.White.copy(alpha = inactiveAlpha + (1f - inactiveAlpha) * 0.82f)
    val midSoftColor = Color.White.copy(alpha = inactiveAlpha + (1f - inactiveAlpha) * 0.22f)
    val minFadeWidth = minFadeWidthPx.coerceAtLeast(80f)

    val lineLayout = rowData.rowLayouts
    val totalMinX = rowData.totalMinX
    val totalMaxX = rowData.totalMaxX
    val totalWidth = rowData.totalWidth

    if (totalWidth <= 0f) {
        val isFinished = currentTimeMs >= lineLayout.last().syllable.end
        return SolidColor(if (isFinished) activeColor else inactiveColor)
    }

    val firstSyllableStart = rowData.firstSyllableStart
    val lastSyllableEnd = rowData.lastSyllableEnd

    val lineProgress = run {
        if (currentTimeMs <= firstSyllableStart) return SolidColor(inactiveColor)
        if (currentTimeMs >= lastSyllableEnd) return activeLyricGradient

        // O(log S) 二分定位当前正在演唱或刚结束的音节（替代 60Hz O(S) 线性 find + lastOrNull）
        var lo = 0
        var hi = lineLayout.lastIndex
        var candidateIdx = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (lineLayout[mid].syllable.start <= currentTimeMs) {
                candidateIdx = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        val activeSyllableLayout = if (candidateIdx >= 0 && currentTimeMs < lineLayout[candidateIdx].syllable.end) {
            lineLayout[candidateIdx]
        } else null

        val currentPixelPosition = when {
            activeSyllableLayout != null -> {
                val syllableProgress = activeSyllableLayout.syllable.progress(currentTimeMs)
                if (isRtl) {
                    activeSyllableLayout.position.x + activeSyllableLayout.width * (1f - syllableProgress)
                } else {
                    activeSyllableLayout.position.x + activeSyllableLayout.width * syllableProgress
                }
            }

            else -> {
                val lastFinished = if (candidateIdx >= 0 && currentTimeMs >= lineLayout[candidateIdx].syllable.end) {
                    lineLayout[candidateIdx]
                } else if (candidateIdx > 0 && currentTimeMs >= lineLayout[candidateIdx - 1].syllable.end) {
                    lineLayout[candidateIdx - 1]
                } else {
                    null
                }
                if (isRtl) {
                    lastFinished?.position?.x ?: totalMaxX
                } else {
                    lastFinished?.let { it.position.x + it.width } ?: totalMinX
                }
            }
        }
        ((currentPixelPosition - totalMinX) / totalWidth).coerceIn(0f, 1f)
    }

    val fadeRange = (minFadeWidth / totalWidth).coerceAtMost(1f)
    val fadeCenterStart = -fadeRange / 2f
    val fadeCenterEnd = 1f + fadeRange / 2f
    val fadeCenter = fadeCenterStart + (fadeCenterEnd - fadeCenterStart) * lineProgress
    val fadeStart = fadeCenter - fadeRange / 2f
    val fadeEnd = fadeCenter + fadeRange / 2f
    val fadeMid1 = fadeStart + fadeRange * 0.30f
    val fadeMid2 = fadeStart + fadeRange * 0.70f

    // 4-stop S-curve 柔边光带：消除生硬竖切感，实现流光般柔和擦亮过渡
    val colorStops = if (isRtl) {
        arrayOf(
            0.0f to inactiveColor,
            fadeStart.coerceIn(0f, 1f) to inactiveColor,
            fadeMid1.coerceIn(0f, 1f) to midSoftColor,
            fadeMid2.coerceIn(0f, 1f) to midBrightColor,
            fadeEnd.coerceIn(0f, 1f) to activeColor,
            1.0f to activeColor,
        )
    } else {
        arrayOf(
            0.0f to activeColor,
            fadeStart.coerceIn(0f, 1f) to activeColor,
            fadeMid1.coerceIn(0f, 1f) to midBrightColor,
            fadeMid2.coerceIn(0f, 1f) to midSoftColor,
            fadeEnd.coerceIn(0f, 1f) to inactiveColor,
            1.0f to inactiveColor,
        )
    }

    return Brush.horizontalGradient(
        colorStops = colorStops,
        startX = totalMinX,
        endX = totalMaxX,
    )
}

private class PreparedLyricRow(
    val data: RowRenderData,
    val syllables: List<PreparedLyricSyllable>,
    val liftPx: Float,
    val minFadeWidthPx: Float,
) {
    val liftedBounds = data.layerBounds.copy(top = data.layerBounds.top - liftPx - 4f)
    val earliestAnimationStartMs: Long = syllables.fold(data.firstSyllableStart.toLong()) { earliest, syllable ->
        minOf(earliest, syllable.liftStartMs.toLong(), syllable.longTone?.wordStartMs ?: Long.MAX_VALUE)
    }
    private var cachedGradientTimeMs = Int.MIN_VALUE
    private var cachedGradientRtl = false
    private var cachedGradientAlpha = -1f
    private var cachedGradient: Brush? = null

    fun gradientBrush(currentTimeMs: Int, isRtl: Boolean, inactiveAlpha: Float): Brush {
        val existing = cachedGradient
        if (existing != null &&
            cachedGradientTimeMs == currentTimeMs &&
            cachedGradientRtl == isRtl &&
            cachedGradientAlpha == inactiveAlpha
        ) {
            return existing
        }
        return createLineGradientBrush(data, currentTimeMs, isRtl, minFadeWidthPx, inactiveAlpha).also {
            cachedGradientTimeMs = currentTimeMs
            cachedGradientRtl = isRtl
            cachedGradientAlpha = inactiveAlpha
            cachedGradient = it
        }
    }
}

private class PreparedLyricSyllable(
    val layout: SyllableLayout,
    val liftStartMs: Int,
    val longTone: PreparedLongTone?,
)

private class PreparedLongTone(
    val wordStartMs: Long,
    val wordEndMs: Long,
    val durationMs: Float,
    val swell: Easing,
    val glyphs: List<PreparedLyricGlyph>,
    val phonetic: PreparedLyricGlyph?,
)

private class PreparedLyricGlyph(
    val layout: TextLayoutResult,
    val startMs: Long,
    val x: Float,
    private val rowY: Float,
    private val glyphY: Float,
) {
    val size = Size(layout.size.width.toFloat(), layout.size.height.toFloat())
    private val pivotX = x + size.width / 2f

    fun position(lift: Float) = Offset(x, rowY + (glyphY + lift))
    fun pivot(position: Offset) = Offset(pivotX, position.y + size.height)
}

private fun RowRenderData.prepare(
    phoneticInset: Float,
    longToneEnabled: Boolean,
    liftPx: Float,
    minFadeWidthPx: Float,
): PreparedLyricRow {
    var previousTextStart: Int? = null
    val syllables = rowLayouts.map { layout ->
        val ownStart = layout.syllable.start
        val liftStart = if (layout.syllable.content.trim().isPunctuation()) {
            previousTextStart ?: ownStart
        } else {
            previousTextStart = ownStart
            ownStart
        }
        PreparedLyricSyllable(
            layout = layout,
            liftStartMs = liftStart,
            longTone = if (longToneEnabled) layout.prepareLongTone(phoneticInset) else null,
        )
    }
    return PreparedLyricRow(this, syllables, liftPx, minFadeWidthPx)
}

private fun SyllableLayout.prepareLongTone(phoneticInset: Float): PreparedLongTone? {
    val word = wordAnimInfo ?: return null
    val duration = (word.wordDuration * 0.8f).coerceAtLeast(1f)
    val charCount = word.wordContent.length
    val earliest = word.wordStartTime
    val latest = word.wordEndTime - duration
    fun startAt(index: Float): Long {
        val ratio = if (charCount > 1) index / (charCount - 1) else 0.5f
        return (earliest + (latest - earliest) * ratio).toLong()
    }

    val textCellOffsetX = if (phoneticLayoutResult != null) {
        ((width - textLayoutResult.size.width.toFloat()) * 0.5f).coerceAtLeast(0f)
    } else 0f
    val glyphs = syllable.content.indices.mapNotNull { index ->
        val layout = charLayouts?.getOrNull(index) ?: return@mapNotNull null
        val box = charOriginalBounds?.getOrNull(index) ?: return@mapNotNull null
        val centeredX = (box.width - layout.size.width.toFloat()) / 2f
        PreparedLyricGlyph(
            layout = layout,
            startMs = startAt((charOffsetInWord + index).toFloat()),
            x = position.x + textCellOffsetX + (box.left + centeredX),
            rowY = position.y,
            glyphY = box.top,
        )
    }
    val phonetic = phoneticLayoutResult?.let { layout ->
        val phoneticCenterX = ((width - layout.size.width.toFloat()) * 0.5f).coerceAtLeast(0f)
        PreparedLyricGlyph(
            layout = layout,
            startMs = startAt(charOffsetInWord + (syllable.content.length - 1) / 2f),
            x = position.x + phoneticCenterX,
            rowY = position.y,
            glyphY = -layout.size.height.toFloat() + phoneticInset,
        )
    }
    val isSingleCjk = charCount <= 2 && word.wordContent.trim().isPureCjk()
    val maxSwell = if (isSingleCjk) 0.065 else 0.10
    val intensity = ((word.wordDuration - 200f * charCount) / 1000f).coerceAtLeast(0.25f)
    return PreparedLongTone(
        earliest,
        word.wordEndTime,
        duration,
        Swell((maxSwell * intensity).coerceIn(0.0, maxSwell)),
        glyphs,
        phonetic,
    )
}

private fun DrawScope.drawPreparedLyricsLine(
    rows: List<PreparedLyricRow>,
    currentTimeMs: Int,
    color: Color,
    isRtl: Boolean,
    phoneticInset: Float,
    isFocused: Boolean = true,
    @Suppress("UNUSED_PARAMETER") inactiveBrightness: Float = 0.40f,
    showPhonetic: Boolean = true,
    glowEnabled: Boolean = true,
    liftEnabled: Boolean = true,
) {
    val phoneticDrawColor = color.copy(alpha = 0.62f)
    val longToneGlowMaxPx = MaxGlowBlurPx.toFloat()
    val activeSyllableGlowMaxPx = 4f
    val activePulseLiftPx = 0.4.dp.toPx()
    val unstartedAlpha = InactiveLyricAlpha
    for (row in rows) {
        val rowData = row.data
        val blendProgress = currentTimeMs < rowData.lastSyllableEnd
        val unstarted = currentTimeMs <= row.earliestAnimationStartMs
        val useRowSaveLayer = blendProgress && !unstarted
        val applyProgressMask = blendProgress && !unstarted
        val rowColor = if (unstarted) color.copy(alpha = color.alpha * unstartedAlpha) else color
        val rowPhoneticColor = if (unstarted) {
            phoneticDrawColor.copy(alpha = phoneticDrawColor.alpha * unstartedAlpha)
        } else {
            phoneticDrawColor
        }
        val layerBounds = if (liftEnabled) row.liftedBounds else rowData.layerBounds

        drawIntoCanvas { canvas ->
            if (useRowSaveLayer) canvas.saveLayer(layerBounds, LayerPaint)

            for (syllable in row.syllables) {
                val longTone = syllable.longTone
                if (longTone != null) {
                    drawLongTone(
                        longTone = longTone,
                        currentTimeMs = currentTimeMs,
                        color = rowColor,
                        phoneticDrawColor = rowPhoneticColor,
                        liftPx = row.liftPx,
                        maxGlowPx = longToneGlowMaxPx,
                        showPhonetic = showPhonetic,
                        glowEnabled = glowEnabled && !unstarted,
                        liftEnabled = liftEnabled && !unstarted,
                    )
                } else {
                    val layout = syllable.layout
                    val isCurrentlySung = currentTimeMs in layout.syllable.start until layout.syllable.end
                    val vocalPulse = if (isCurrentlySung) {
                        sin(layout.syllable.progress(currentTimeMs) * PI).toFloat().coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    val lift = if (liftEnabled && !unstarted) {
                        karaokeLiftOffset(
                            progress = (currentTimeMs - syllable.liftStartMs).toFloat() / KaraokeSyllableLiftSettleMs,
                            liftPx = row.liftPx,
                        ) - activePulseLiftPx * vocalPulse
                    } else 0f
                    val position = layout.position.copy(y = layout.position.y + lift)
                    val phoneticResult = if (showPhonetic) layout.phoneticLayoutResult else null
                    val textOffsetX = if (phoneticResult != null) {
                        ((layout.width - layout.textLayoutResult.size.width.toFloat()) * 0.5f).coerceAtLeast(0f)
                    } else 0f
                    val syllableShadow = if (glowEnabled && !unstarted && isFocused && isCurrentlySung) {
                        glowShadow(activeSyllableGlowColor, activeSyllableGlowMaxPx * vocalPulse)
                    } else {
                        Shadow.None
                    }
                    drawText(
                        layout.textLayoutResult,
                        color = rowColor,
                        topLeft = Offset(position.x + textOffsetX, position.y),
                        shadow = syllableShadow,
                    )
                    if (phoneticResult != null) {
                        val phoneticOffsetX = ((layout.width - phoneticResult.size.width.toFloat()) * 0.5f).coerceAtLeast(0f)
                        val y = position.y - phoneticResult.size.height + phoneticInset
                        drawText(phoneticResult, color = rowPhoneticColor, topLeft = Offset(position.x + phoneticOffsetX, y))
                    }
                }
            }

            if (applyProgressMask) {
                drawRect(
                    brush = row.gradientBrush(currentTimeMs, isRtl, InactiveLyricAlpha),
                    topLeft = layerBounds.topLeft,
                    size = layerBounds.size,
                    blendMode = BlendMode.DstIn,
                )
            }
            if (useRowSaveLayer) {
                canvas.restore()
            }
        }
    }
}

private fun DrawScope.drawLongTone(
    longTone: PreparedLongTone,
    currentTimeMs: Int,
    color: Color,
    phoneticDrawColor: Color,
    liftPx: Float,
    maxGlowPx: Float,
    showPhonetic: Boolean,
    glowEnabled: Boolean,
    liftEnabled: Boolean,
) {
    for (glyph in longTone.glyphs) {
        val progress = ((currentTimeMs - glyph.startMs).toFloat() / longTone.durationMs).coerceIn(0f, 1f)
        val lift = if (liftEnabled) karaokeLiftOffset(progress, liftPx) else 0f
        val position = glyph.position(lift)
        scale(scale = 1f + longTone.swell.transform(progress), pivot = glyph.pivot(position)) {
            val shadow = if (glowEnabled) {
                glowShadow(defaultGlowColor, maxGlowPx * Bounce.transform(progress))
            } else Shadow.None
            drawText(glyph.layout, color = color, topLeft = position, shadow = shadow)
        }
    }
    if (showPhonetic) {
        longTone.phonetic?.let { glyph ->
            val progress = ((currentTimeMs - glyph.startMs).toFloat() / longTone.durationMs).coerceIn(0f, 1f)
            val lift = if (liftEnabled) karaokeLiftOffset(progress, liftPx) else 0f
            val position = glyph.position(lift)
            scale(scale = 1f + longTone.swell.transform(progress), pivot = glyph.pivot(position)) {
                drawText(glyph.layout, color = phoneticDrawColor, topLeft = position)
            }
        }
    }
}

@Composable
internal fun PlayerKaraokeLineText(
    line: KaraokeLine,
    currentTimeProvider: () -> Int,
    modifier: Modifier = Modifier,
    isFocused: Boolean = true,
    inactiveBrightness: Float = 0.42f,
    normalLineTextStyle: TextStyle = LocalTextStyle.current,
    accompanimentLineTextStyle: TextStyle = LocalTextStyle.current,
    phoneticTextStyle: TextStyle = LocalTextStyle.current,
    activeColor: Color = Color.White,
    blendMode: BlendMode = BlendMode.Plus,
    showTranslation: Boolean = true,
    showPhonetic: Boolean = true,
    precalculatedLayouts: List<SyllableLayout>? = null,
    textMeasurer: TextMeasurer = rememberTextMeasurer(),
    glowEnabled: Boolean = true,
    liftEnabled: Boolean = true,
    longToneEnabled: Boolean = true,
    horizontalPadding: Dp = 4.dp,
    availableWidthDp: Dp = Dp.Unspecified,
) {
    val isLineRtl = remember(line.syllables) { line.syllables.any { it.content.isRtl() } }

    val isRightAligned = remember(line.alignment, isLineRtl) {
        when (line.alignment) {
            KaraokeAlignment.Start, KaraokeAlignment.Unspecified -> isLineRtl
            KaraokeAlignment.End -> !isLineRtl
        }
    }

    val translationTextAlign = remember(isRightAligned) {
        if (isRightAligned) TextAlign.End else TextAlign.Start
    }

    val columnHorizontalAlignment = remember(isRightAligned) {
        if (isRightAligned) Alignment.End else Alignment.Start
    }

    val mainLine = line as? KaraokeLine.MainKaraokeLine
    val accompanimentLinesBeforeMain = remember(mainLine) {
        mainLine?.accompanimentLines?.filter { it.start < line.start }.orEmpty()
    }
    val accompanimentLinesAfterMain = remember(mainLine) {
        mainLine?.accompanimentLines?.filter { it.start >= line.start }.orEmpty()
    }

    @Composable
    fun AccompanimentLines(isBefore: Boolean, accompanimentLines: List<KaraokeLine>) {
        accompanimentLines.forEach { bgLine ->
            val isAccompanimentVisible by remember(bgLine, currentTimeProvider) {
                derivedStateOf {
                    val currentTime = currentTimeProvider()
                    currentTime >= (bgLine.start - 600) && currentTime <= (bgLine.end + 600)
                }
            }

            AnimatedVisibility(
                visible = isAccompanimentVisible,
                enter = scaleIn(
                    tween(600),
                    transformOrigin = TransformOrigin(
                        if (isRightAligned) 1f else 0f,
                        if (isBefore) 1f else 0f,
                    ),
                ) + fadeIn(tween(600)) + slideInVertically(tween(600)) + expandVertically(
                    tween(600),
                    if (isBefore) Alignment.Top else Alignment.Bottom,
                ),
                exit = scaleOut(
                    tween(600),
                    transformOrigin = TransformOrigin(
                        if (isRightAligned) 1f else 0f,
                        if (isBefore) 1f else 0f,
                    ),
                ) + fadeOut(tween(600)) + slideOutVertically(tween(600)) + shrinkVertically(
                    tween(600),
                    if (isBefore) Alignment.Top else Alignment.Bottom,
                ),
            ) {
                LyricsLineItem(
                    isFocused = true,
                    isRightAligned = isRightAligned,
                    onLineClicked = { },
                    onLinePressed = { },
                    blurRadius = { 0f },
                    blendMode = blendMode,
                    activeAlpha = 0.6f,
                    inactiveAlpha = 0.2f,
                ) {
                    PlayerKaraokeLineText(
                        line = bgLine,
                        currentTimeProvider = currentTimeProvider,
                        normalLineTextStyle = normalLineTextStyle,
                        accompanimentLineTextStyle = accompanimentLineTextStyle,
                        phoneticTextStyle = phoneticTextStyle,
                        activeColor = activeColor,
                        blendMode = blendMode,
                        showTranslation = showTranslation,
                        showPhonetic = showPhonetic,
                        textMeasurer = textMeasurer,
                        glowEnabled = glowEnabled,
                        liftEnabled = liftEnabled,
                        longToneEnabled = longToneEnabled,
                        horizontalPadding = 0.dp,
                        availableWidthDp = if (availableWidthDp != Dp.Unspecified) {
                            (availableWidthDp - horizontalPadding * 2).coerceAtLeast(1.dp)
                        } else {
                            Dp.Unspecified
                        },
                    )
                }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                vertical = if (line is KaraokeLine.AccompanimentKaraokeLine) 4.dp else 8.dp,
                horizontal = if (line is KaraokeLine.AccompanimentKaraokeLine) 0.dp else horizontalPadding,
            ),
        verticalArrangement = Arrangement.spacedBy(KaraokeCaptionSpacing),
        horizontalAlignment = columnHorizontalAlignment,
    ) {
        AccompanimentLines(true, accompanimentLinesBeforeMain)

        // 当父级 KaraokeLyrics 已测出确定宽度时直接复用，彻底消除每行 LazyColumn 内的 BoxWithConstraints SubcomposeLayout 开销
        if (availableWidthDp != Dp.Unspecified) {
            val contentWidthDp = (availableWidthDp - if (line is KaraokeLine.AccompanimentKaraokeLine) 0.dp else horizontalPadding * 2)
                .coerceAtLeast(1.dp)
            PlayerKaraokeLineCanvasBody(
                line = line,
                maxWidthDp = contentWidthDp,
                currentTimeProvider = currentTimeProvider,
                isFocused = isFocused,
                inactiveBrightness = inactiveBrightness,
                normalLineTextStyle = normalLineTextStyle,
                accompanimentLineTextStyle = accompanimentLineTextStyle,
                phoneticTextStyle = phoneticTextStyle,
                activeColor = activeColor,
                blendMode = blendMode,
                showPhonetic = showPhonetic,
                precalculatedLayouts = precalculatedLayouts,
                textMeasurer = textMeasurer,
                glowEnabled = glowEnabled,
                liftEnabled = liftEnabled,
                longToneEnabled = longToneEnabled,
                isLineRtl = isLineRtl,
                isRightAligned = isRightAligned,
            )
        } else {
            BoxWithConstraints {
                PlayerKaraokeLineCanvasBody(
                    line = line,
                    maxWidthDp = maxWidth,
                    currentTimeProvider = currentTimeProvider,
                    isFocused = isFocused,
                    inactiveBrightness = inactiveBrightness,
                    normalLineTextStyle = normalLineTextStyle,
                    accompanimentLineTextStyle = accompanimentLineTextStyle,
                    phoneticTextStyle = phoneticTextStyle,
                    activeColor = activeColor,
                    blendMode = blendMode,
                    showPhonetic = showPhonetic,
                    precalculatedLayouts = precalculatedLayouts,
                    textMeasurer = textMeasurer,
                    glowEnabled = glowEnabled,
                    liftEnabled = liftEnabled,
                    longToneEnabled = longToneEnabled,
                    isLineRtl = isLineRtl,
                    isRightAligned = isRightAligned,
                )
            }
        }

        if (showTranslation) {
            line.translation?.let { translation ->
                Text(
                    text = translation,
                    color = activeColor.copy(alpha = 0.40f),
                    textAlign = translationTextAlign,
                )
            }
        }

        if (showPhonetic) {
            line.phonetic?.let { phonetic ->
                Text(
                    text = phonetic,
                    style = phoneticTextStyle,
                    color = activeColor.copy(alpha = 0.44f),
                    textAlign = translationTextAlign,
                )
            }
        }
        AccompanimentLines(false, accompanimentLinesAfterMain)
    }
}

@Composable
private fun PlayerKaraokeLineCanvasBody(
    line: KaraokeLine,
    maxWidthDp: Dp,
    currentTimeProvider: () -> Int,
    isFocused: Boolean,
    inactiveBrightness: Float,
    normalLineTextStyle: TextStyle,
    accompanimentLineTextStyle: TextStyle,
    phoneticTextStyle: TextStyle,
    activeColor: Color,
    @Suppress("UNUSED_PARAMETER") blendMode: BlendMode,
    showPhonetic: Boolean,
    precalculatedLayouts: List<SyllableLayout>?,
    textMeasurer: TextMeasurer,
    glowEnabled: Boolean,
    liftEnabled: Boolean,
    longToneEnabled: Boolean,
    isLineRtl: Boolean,
    isRightAligned: Boolean,
) {
    val density = LocalDensity.current
    val availableWidthPx = with(density) { maxWidthDp.toPx() }.coerceAtLeast(1f)

    val baseStyle = if (line is KaraokeLine.AccompanimentKaraokeLine) {
        accompanimentLineTextStyle
    } else {
        normalLineTextStyle
    }
    val textStyle = remember(baseStyle) { baseStyle.copy(textDirection = TextDirection.Content) }

    val spaceWidth = remember(textMeasurer, textStyle) {
        textMeasurer.measure(" ", textStyle).size.width.toFloat()
    }

    val processedSyllables = remember(line.syllables, line.alignment) {
        if (line.alignment == KaraokeAlignment.End) {
            line.syllables.dropLastWhile { it.content.isBlank() }
        } else {
            line.syllables
        }
    }

    val initialLayouts = remember(
        precalculatedLayouts, processedSyllables, textMeasurer, textStyle, phoneticTextStyle, spaceWidth, showPhonetic,
    ) {
        precalculatedLayouts ?: measureSyllablesAndDetermineAnimation(
            syllables = processedSyllables,
            textMeasurer = textMeasurer,
            style = textStyle,
            phoneticStyle = phoneticTextStyle,
            isAccompanimentLine = line is KaraokeLine.AccompanimentKaraokeLine,
            spaceWidth = spaceWidth,
            showPhonetic = showPhonetic,
        )
    }

    val wrappedLines = remember(initialLayouts, availableWidthPx, textMeasurer, textStyle) {
        calculateBalancedLines(initialLayouts, availableWidthPx, textMeasurer, textStyle)
    }

    val lineHeight = remember(textMeasurer, textStyle) {
        textMeasurer.measure("M", textStyle).size.height.toFloat()
    }

    val phoneticHeight = remember(textMeasurer, phoneticTextStyle) {
        textMeasurer.measure("M", phoneticTextStyle).size.height.toFloat()
    }

    val finalLineLayouts = remember(
        wrappedLines, availableWidthPx, lineHeight, isLineRtl, isRightAligned, showPhonetic,
    ) {
        calculateStaticLineLayout(
            wrappedLines = wrappedLines,
            isLineRightAligned = isRightAligned,
            canvasWidth = availableWidthPx,
            lineHeight = lineHeight,
            phoneticHeight = if (showPhonetic) phoneticHeight else 0f,
            isRtl = isLineRtl,
        )
    }

    val rowRenderData = remember(finalLineLayouts, showPhonetic, density) {
        calculateRowRenderData(
            lineLayouts = finalLineLayouts,
            showPhonetic = showPhonetic,
            density = density.density,
        )
    }

    val phoneticInset = (phoneticHeight * 0.14f).coerceAtMost(with(density) { 3.dp.toPx() })
    val liftPx = SyllableLiftPx
    val minFadeWidthPx = with(density) { 36.dp.toPx() }
    val preparedRows = remember(rowRenderData, phoneticInset, longToneEnabled, liftPx, minFadeWidthPx) {
        rowRenderData.map { it.prepare(phoneticInset, longToneEnabled, liftPx, minFadeWidthPx) }
    }

    val hasPhonetics = remember(initialLayouts, showPhonetic) {
        showPhonetic && initialLayouts.any { it.phoneticLayoutResult != null }
    }

    val totalHeight = remember(wrappedLines, lineHeight, hasPhonetics, phoneticHeight) {
        var height = lineHeight * wrappedLines.size
        if (hasPhonetics) {
            height += (phoneticHeight * 0.96f) * wrappedLines.size
        }
        height
    }

    Canvas(
        modifier = Modifier.size(maxWidthDp, with(density) { (totalHeight + liftPx + 4f).roundToInt().toDp() }),
    ) {
        drawPreparedLyricsLine(
            rows = preparedRows,
            currentTimeMs = currentTimeProvider(),
            color = activeColor,
            isRtl = isLineRtl,
            phoneticInset = phoneticInset,
            isFocused = isFocused,
            inactiveBrightness = inactiveBrightness,
            showPhonetic = showPhonetic,
            glowEnabled = glowEnabled,
            liftEnabled = liftEnabled,
        )
    }
}
