package com.ianmusica.android.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ianmusica.android.R
import com.ianmusica.android.domain.LyricChar
import com.ianmusica.android.domain.LyricLine
import com.ianmusica.android.domain.LyricSettings
import com.ianmusica.android.theme.IanMusicTheme
import com.ianmusica.android.theme.IanMusicTypography
import kotlinx.coroutines.launch

private const val LAST_LINE_DISPLAY_DURATION_MS = 5000L

/**
 * 非当前行的缩放。
 *
 * 关键：**缩小非当前行**，而不是放大当前行。
 *
 * 之前是当前行放大到 1.25 倍。`graphicsLayer` 的缩放会作用在已经布局好的宽度上，
 * 所以 1.25 倍会让长句超出右边距、直接顶出屏幕（真机已复现）。
 * 原来的代码用 `fillMaxWidth(1f / 1.25f)` 补偿，但那又会让当前行的**布局宽度**
 * 在切句时变化 → 文字重新换行 → 肉眼可见的一跳。
 *
 * 改成缩小非当前行就两个问题都没有了：
 * - 所有行的布局宽度一致（都是满宽），切句不重排；
 * - 当前行是 1.0 倍，永远不会超出可用宽度。
 */
private const val INACTIVE_SCALE = 1f / 1.25f

private const val WAVE_ROW_DELAY_MS = 40L
private const val WAVE_ROW_COUNT = 9
private val WAVE_AMPLITUDES_DP = floatArrayOf(24f, 19f, 15f, 11f, 8f, 5f, 3f, 2f, 1f)

/**
 * 歌词字号。
 *
 * 当前行明显更大，其余行统一一个字号 —— 距离造成的层次交给 alpha 表达
 * （绘制期生效，不触发重排）。
 *
 * 为什么不用 `graphicsLayer` 缩放：缩放是「先按原宽度排版、再整体放大」，
 * 长句必然可能顶出边框；而且为了不溢出就得把布局宽度缩到 75% 左右
 * （桌面端就是这么做的），可用宽度反而变窄。
 * 直接给不同字号，文字会按新字号自然换行，既不会溢出也能用满宽度。
 */
private val ACTIVE_LYRIC_SP = 25.sp
private val INACTIVE_LYRIC_SP = 19.sp
private val ACTIVE_TRANS_SP = 15.sp
private val INACTIVE_TRANS_SP = 13.sp

/** 用户手动滚动后，暂停自动跟随的时间。 */
private const val USER_SCROLL_PAUSE_MS = 3000L

/** 当前行固定的读取位置：占歌词视口高度的比例。数值越小越靠上。 */
private const val READING_POSITION_FRACTION = 0.15f

/** 当前行与首个可见行相差超过这么多行时，直接定位而不是播滚动动画。 */
private const val LONG_JUMP_ITEM_THRESHOLD = 12

/**
 * 当前位置对应的歌词行号（二分查找，取最后一个 `timeMs <= positionMs` 的行）。
 *
 * 抽成纯函数是为了可测：边界（第一句之前、正好命中、最后一句之后）最容易写错，
 * 而它决定了「哪一句被高亮」，错一行用户立刻能看出来。
 *
 * @return 行号；[lyrics] 为空时返回 0
 */
internal fun lyricIndexAt(lyrics: List<LyricLine>, positionMs: Long): Int {
    if (lyrics.isEmpty()) return 0
    var low = 0
    var high = lyrics.size - 1
    var best = 0
    while (low <= high) {
        val mid = (low + high) / 2
        if (lyrics[mid].timeMs <= positionMs) {
            best = mid
            low = mid + 1
        } else {
            high = mid - 1
        }
    }
    return best
}

/**
 * 逐行歌词，带「果冻」波浪位移与逐字填充高亮。
 *
 * ## 性能约定（重要）
 *
 * [positionMs] 是**函数**而不是 `Long` 值，这是刻意的：
 * 播放位置每帧都在变（见 `PositionTracker`），如果把它作为普通参数传进来，
 * 这个 Composable 以及它下面所有可见歌词行**每帧都会重组**，帧预算被吃光，
 * 表现就是歌词滚动/高亮「不丝滑」。
 *
 * 传函数之后，位置只在 **draw 阶段**被读取（`drawWithContent` / `graphicsLayer`），
 * Compose 会把失效限制在绘制层，**完全不触发重组**。
 *
 * 调用方应当这样传：
 * ```
 * val posState = viewModel.currentPositionMs.collectAsStateWithLifecycle()
 * JellyLyricsList(positionMs = { posState.value }, ...)   // 注意不要在组合里读 .value
 * ```
 * 当前行号仍用 [derivedStateOf] 计算：它每帧重算（二分查找，很便宜），
 * 但只在**行号真的变了**时才通知重组 —— 也就是每句歌词一次。
 */
@Composable
fun JellyLyricsList(
    lyrics: List<LyricLine>,
    lyricsError: String? = null,
    isLoading: Boolean = false,
    positionMs: () -> Long,
    onSeekTo: (Long) -> Unit,
    showTranslation: Boolean = true,
    showPhonetic: Boolean = true,
    settings: LyricSettings = LyricSettings(),
    bottomPadding: androidx.compose.ui.unit.Dp = 200.dp,
    modifier: Modifier = Modifier
) {
    if (lyricsError != null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = lyricsError,
                style = IanMusicTypography.Footnote,
                color = io.github.neoruaa.glasmio.core.LocalGlassColors.current.destructive,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(32.dp)
            )
        }
        return
    }

    if (lyrics.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = if (isLoading) stringResource(R.string.player_lyrics_loading)
                       else stringResource(R.string.player_no_lyrics),
                style = IanMusicTypography.Title1,
                color = IanMusicTheme.extendedColors.textSecondary
            )
        }
        return
    }

    val listState = rememberLazyListState()

    // remember(lyrics) 会把第一个 lambda 一直留住；如果调用方每次重组都传新 lambda，
    // 直接捕获就会读到「旧的」那一个。用 rememberUpdatedState 保证始终取最新的。
    val latestPositionMs by rememberUpdatedState(positionMs)

    // 只依赖「行号」，不依赖位置本身：位置每帧变，但行号每句才变一次
    val currentLineIndex by remember(lyrics) {
        derivedStateOf { lyricIndexAt(lyrics, latestPositionMs()) }
    }

    // 波浪：9 个 Animatable 只在行号变化时被触发，值在 graphicsLayer 里读取（绘制阶段）
    val waveAnimatables = remember { List(WAVE_ROW_COUNT) { Animatable(0f) } }

    LaunchedEffect(currentLineIndex) {
        waveAnimatables.forEachIndexed { i, anim ->
            launch {
                kotlinx.coroutines.delay(i * WAVE_ROW_DELAY_MS)
                anim.snapTo(1f)
                anim.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(
                        dampingRatio = (0.7f + i * 0.02f).coerceAtMost(0.95f),
                        stiffness    = (280f - i * 15f).coerceAtLeast(100f)
                    )
                )
            }
        }
    }

    val accentColor = Color.White
    val normalColor = Color.White.copy(alpha = 0.5f)

    // 需要视口高度才能把「读取位置」换算成 top padding
    androidx.compose.foundation.layout.BoxWithConstraints(
        modifier = modifier.fillMaxSize()
    ) {
    // 自动跟随滚动（放在 BoxWithConstraints 里才能拿到 maxHeight）
    LyricsAutoScroll(
        listState = listState,
        currentLineIndex = currentLineIndex,
        lineCount = lyrics.size,
        viewportHeight = maxHeight
    )

    val effectivePhoneticAbove = remember(lyrics, settings.phoneticPosition, showTranslation) {
        com.ianmusica.android.ui.lyrics.LyricMapping.resolveEffectivePhoneticPosition(
            lines = lyrics,
            preference = settings.phoneticPosition,
            showTranslation = showTranslation,
        ) == com.ianmusica.android.domain.LyricPhoneticPosition.ABOVE_SYLLABLE
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        // 左右不留内边距：外层播放器容器已经有 28dp 的 padding，
        // 这里再加 24dp 会变成 52dp（真机实测 169px），文字被挤得太窄。
        // 留 0 让歌词与标题/进度条对齐在同一条左基准线上。
        //
        // top 就是「固定读取位置」：scrollToItem(index, 0) 会把该行对齐到这里，
        // 所以当前句永远停在这个高度，不需要额外的偏移计算。
        contentPadding = PaddingValues(
            start = 0.dp,
            top = maxHeight * READING_POSITION_FRACTION,
            end = 0.dp,
            bottom = bottomPadding
        ),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        horizontalAlignment = Alignment.Start
    ) {
        itemsIndexed(lyrics, key = { index, line -> "${line.timeMs}_$index" }) { index, line ->
            LyricItem(
                index = index,
                line = line,
                // 传值而不是传 State：行号变化才重组，这正是我们要的
                isCurrentLine = index == currentLineIndex,
                signedDistance = index - currentLineIndex,
                positionMs = positionMs,
                waveAnimatables = waveAnimatables,
                accentColor = accentColor,
                normalColor = normalColor,
                showTranslation = showTranslation,
                showPhonetic = showPhonetic,
                phoneticAbove = effectivePhoneticAbove,
                settings = settings,
                onSeekTo = onSeekTo,
                nextLineTimeMs = lyrics.getOrNull(index + 1)?.timeMs
                    ?: (line.timeMs + LAST_LINE_DISPLAY_DURATION_MS)
            )
        }
    }
    } // BoxWithConstraints
}

/**
 * 把当前行固定在歌词视口的固定读取位置（[READING_POSITION_FRACTION] 处）。
 *
 * 实现方式：列表的 `contentPadding.top` 就等于「读取位置」的像素值，
 * 而 `scrollToItem(index, 0)` 会把该行对齐到 `contentPadding.top` ——
 * 所以只需要「滚到当前行」，它自然就停在固定高度上，不需要任何偏移量计算。
 * （上一版用 `animateScrollBy` 算差值，`viewportStartOffset` 在带 contentPadding 时
 *   为负值，很容易算错；现在这条路彻底绕开了。）
 *
 * 保留两点体验优化：
 * - 用户**手动拖动**期间不抢滚动，松手 [USER_SCROLL_PAUSE_MS] 后再恢复跟随；
 * - 距离过远（拖动进度条/快进）时直接定位，避免长动画滚过几十行。
 */
@Composable
private fun LyricsAutoScroll(
    listState: LazyListState,
    currentLineIndex: Int,
    lineCount: Int,
    viewportHeight: androidx.compose.ui.unit.Dp
) {
    val isUserScrolling = remember { androidx.compose.runtime.mutableStateOf(false) }

    // 必须用 interactionSource 的 DragInteraction 判断「用户是否在拖」。
    // 不能用 `isScrollInProgress`：**程序化滚动也会把它置为 true**，
    // 于是每次自动滚动都会被误判成用户在滑，接下来 3 秒的跟随全被跳过 ——
    // 结果就是当前行一路往下漂（真机复现过）。
    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is androidx.compose.foundation.interaction.DragInteraction.Start -> {
                    isUserScrolling.value = true
                }
                is androidx.compose.foundation.interaction.DragInteraction.Stop,
                is androidx.compose.foundation.interaction.DragInteraction.Cancel -> {
                    kotlinx.coroutines.delay(USER_SCROLL_PAUSE_MS)
                    isUserScrolling.value = false
                }
            }
        }
    }

    // viewportHeight 也是 key：歌词面板展开的动画期间视口高度还在变，
    // 如果只按行号触发，第一次定位会用「还没稳定的高度」算 top padding，
    // 结果停在偏高的位置，而且暂停时不会有下一句来纠正它（真机复现过）。
    LaunchedEffect(currentLineIndex, lineCount, viewportHeight) {
        if (isUserScrolling.value) return@LaunchedEffect
        val target = currentLineIndex.coerceIn(0, (lineCount - 1).coerceAtLeast(0))

        val distance = kotlin.math.abs(target - listState.firstVisibleItemIndex)
        if (distance > LONG_JUMP_ITEM_THRESHOLD) {
            // 快进/跳转：直接定位，避免长动画滚过几十行
            listState.scrollToItem(target)
        } else {
            listState.animateScrollToItem(target, scrollOffset = 0)
        }
    }
}

@Composable
private fun LyricItem(
    index: Int,
    line: LyricLine,
    isCurrentLine: Boolean,
    signedDistance: Int,
    positionMs: () -> Long,
    waveAnimatables: List<Animatable<Float, AnimationVector1D>>,
    accentColor: Color,
    normalColor: Color,
    showTranslation: Boolean,
    showPhonetic: Boolean,
    phoneticAbove: Boolean,
    settings: LyricSettings,
    onSeekTo: (Long) -> Unit,
    nextLineTimeMs: Long
) {
    val density = LocalDensity.current

    val targetAlpha = if (isCurrentLine) 1f else {
        when (kotlin.math.abs(signedDistance)) {
            1    -> 0.50f
            2    -> 0.28f
            3    -> 0.13f
            else -> 0.05f
        }
    }
    // 透明度与位移用 Animatable + graphicsLayer（绘制阶段）驱动，
    // 不用 animateFloatAsState —— 后者会按动画帧触发**重组**。
    //
    // 注意这里**没有** scale：字号大小差异直接用 fontSize 表达，不用 graphicsLayer 缩放。
    // 缩放是「先按原宽度排版、再整体放大」，所以必然可能超出边框；
    // 直接调字号则文字会按新字号自然换行，从原理上不可能溢出，还能用满可用宽度。
    val alphaAnim = remember { Animatable(targetAlpha) }
    val shiftAnim = remember { Animatable(0f) }

    LaunchedEffect(targetAlpha) {
        alphaAnim.animateTo(targetAlpha, animationSpec = tween(durationMillis = 300))
    }
    val targetShiftDp = when {
        signedDistance < 0 -> (signedDistance.coerceIn(-3, -1) * 8).toFloat()
        signedDistance > 0 -> (signedDistance.coerceIn( 1,  4) *  8).toFloat()
        else -> 0f
    }
    LaunchedEffect(targetShiftDp) {
        shiftAnim.animateTo(targetShiftDp, animationSpec = spring(dampingRatio = 0.75f, stiffness = 280f))
    }

    // 当前行明显更大；其余行统一一个字号，距离造成的层次交给 alpha（绘制期，零成本）
    val fontSize = if (isCurrentLine) ACTIVE_LYRIC_SP else INACTIVE_LYRIC_SP
    val translationFontSize = if (isCurrentLine) ACTIVE_TRANS_SP else INACTIVE_TRANS_SP
    val displayFont = com.ianmusica.android.ui.lyrics.rememberResolvedLyricFontFamily(
        preset = settings.fontPreset,
        customFontPath = settings.customFontPath,
        isDisplay = true,
    )
    val bodyFont = com.ianmusica.android.ui.lyrics.rememberResolvedLyricFontFamily(
        preset = settings.fontPreset,
        customFontPath = settings.customFontPath,
        isDisplay = false,
    )
    val mainTracking = com.ianmusica.android.ui.lyrics.LyricTypography.mainLetterSpacing(settings.fontPreset)
    val fontFeatures = com.ianmusica.android.ui.lyrics.LyricTypography.fontFeatureSettings(settings.fontPreset)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .graphicsLayer {
                clip = false
                alpha = alphaAnim.value

                val waveDisplacement = when {
                    signedDistance in 1..WAVE_ROW_COUNT -> {
                        val bucket = signedDistance - 1
                        waveAnimatables[bucket].value * WAVE_AMPLITUDES_DP[bucket]
                    }
                    signedDistance in -WAVE_ROW_COUNT..-1 -> {
                        val bucket = (-signedDistance - 1).coerceAtMost(WAVE_ROW_COUNT - 1)
                        -waveAnimatables[bucket].value * WAVE_AMPLITUDES_DP[bucket] * 0.25f
                    }
                    else -> 0f
                }
                translationY = with(density) { (shiftAnim.value + waveDisplacement).dp.toPx() }
            }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (!line.roma.isNullOrBlank() && showPhonetic && phoneticAbove) {
                Text(
                    text = line.roma,
                    style = IanMusicTypography.Caption1.copy(
                        fontFamily = bodyFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = if (isCurrentLine) 12.sp else 11.sp,
                        fontFeatureSettings = fontFeatures,
                    ),
                    color = Color.White.copy(alpha = if (isCurrentLine) 0.68f else 0.42f),
                    textAlign = TextAlign.Start,
                )
            }
            if (isCurrentLine) {
                CurrentLyricLine(
                    line           = line,
                    nextLineTimeMs = nextLineTimeMs,
                    positionMs     = positionMs,
                    accentColor    = accentColor,
                    normalColor    = normalColor,
                    fontSize       = fontSize,
                    fontWeight     = settings.activeFontWeight,
                    fontFamily     = displayFont,
                    letterSpacing  = mainTracking,
                    fontFeatureSettings = fontFeatures,
                    onSeekTo       = onSeekTo
                )
            } else {
                Text(
                    text  = line.text,
                    style = IanMusicTypography.Title2.copy(
                        fontFamily = displayFont,
                        fontWeight = settings.inactiveFontWeight,
                        fontSize   = fontSize,
                        letterSpacing = mainTracking,
                        fontFeatureSettings = fontFeatures,
                        textMotion = TextMotion.Animated
                    ),
                    color     = Color.White,
                    textAlign = TextAlign.Start
                )
            }

            if (line.trans != null && showTranslation) {
                Text(
                    text  = line.trans,
                    style = IanMusicTypography.Subheadline.copy(
                        fontFamily = bodyFont,
                        fontWeight = settings.translationFontWeight,
                        fontSize   = translationFontSize,
                        fontFeatureSettings = fontFeatures,
                    ),
                    color     = Color.White.copy(alpha = if (isCurrentLine) 0.72f else 0.38f),
                    textAlign = TextAlign.Start
                )
            }

            if (!line.roma.isNullOrBlank() && showPhonetic && !phoneticAbove) {
                Text(
                    text  = line.roma,
                    style = IanMusicTypography.Subheadline.copy(
                        fontFamily = bodyFont,
                        fontWeight = settings.translationFontWeight,
                        fontSize   = translationFontSize,
                        fontFeatureSettings = fontFeatures,
                    ),
                    color     = Color.White.copy(alpha = if (isCurrentLine) 0.72f else 0.38f),
                    textAlign = TextAlign.Start
                )
            }
        }
    }
}

/**
 * 当前行：未唱到的部分是暗色，已唱过的部分按时间进度从左往右「擦亮」。
 *
 * [positionMs] 只在 [drawWithContent] 里读取，因此高亮推进不会引起重组。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CurrentLyricLine(
    line: LyricLine,
    nextLineTimeMs: Long,
    positionMs: () -> Long,
    accentColor: Color,
    normalColor: Color,
    fontSize: androidx.compose.ui.unit.TextUnit,
    fontWeight: FontWeight = FontWeight.Medium,
    fontFamily: androidx.compose.ui.text.font.FontFamily = androidx.compose.ui.text.font.FontFamily.Default,
    letterSpacing: androidx.compose.ui.unit.TextUnit = androidx.compose.ui.unit.TextUnit.Unspecified,
    fontFeatureSettings: String? = null,
    onSeekTo: (Long) -> Unit
) {
    val chars = line.chars
    val textStyle = IanMusicTypography.Title1.copy(
        fontFamily = fontFamily,
        fontWeight = fontWeight,
        fontSize   = fontSize,
        letterSpacing = letterSpacing,
        fontFeatureSettings = fontFeatureSettings,
        textMotion = TextMotion.Animated
    )

    if (chars.isNullOrEmpty()) {
        Box(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier.clickable { onSeekTo(line.timeMs) }.fillMaxWidth()
        ) {
            Text(text = line.text, style = textStyle, color = normalColor, textAlign = TextAlign.Start)
            Text(
                text = line.text, style = textStyle, color = accentColor, textAlign = TextAlign.Start,
                modifier = Modifier.drawWithContent {
                    val currentPos = positionMs()
                    val fillFraction = when {
                        currentPos >= nextLineTimeMs -> 1f
                        currentPos <= line.timeMs    -> 0f
                        else -> (currentPos - line.timeMs).toFloat() /
                                (nextLineTimeMs - line.timeMs).coerceAtLeast(1).toFloat()
                    }
                    clipRect(
                        top = -100f,
                        bottom = size.height + 100f,
                        right = size.width * fillFraction
                    ) { this@drawWithContent.drawContent() }
                }
            )
        }
    } else {
        FlowRow(
            modifier = Modifier.clickable { onSeekTo(line.timeMs) }.fillMaxWidth()
        ) {
            for (lyricChar in chars) {
                val charEnd = lyricChar.startMs + lyricChar.durationMs
                Box(contentAlignment = Alignment.CenterStart) {
                    Text(text = lyricChar.text, style = textStyle, color = normalColor)
                    Text(
                        text = lyricChar.text, style = textStyle, color = accentColor,
                        modifier = Modifier.drawWithContent {
                            val currentPos = positionMs()
                            val charProgress = when {
                                currentPos >= charEnd           -> 1f
                                currentPos <= lyricChar.startMs -> 0f
                                else -> (currentPos - lyricChar.startMs).toFloat() /
                                        lyricChar.durationMs.coerceAtLeast(1).toFloat()
                            }
                            clipRect(
                                top = -100f,
                                bottom = size.height + 100f,
                                right = size.width * charProgress
                            ) { this@drawWithContent.drawContent() }
                        }
                    )
                }
            }
        }
    }
}
