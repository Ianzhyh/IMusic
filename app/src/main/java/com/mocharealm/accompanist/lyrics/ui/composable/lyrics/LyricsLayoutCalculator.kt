package com.mocharealm.accompanist.lyrics.ui.composable.lyrics

import androidx.compose.runtime.Stable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeSyllable
import com.mocharealm.accompanist.lyrics.ui.utils.isArabic
import com.mocharealm.accompanist.lyrics.ui.utils.isDevanagari
import com.mocharealm.accompanist.lyrics.ui.utils.isPunctuation
import com.mocharealm.accompanist.lyrics.ui.utils.isPureCjk
import kotlin.math.pow

@Stable
data class SyllableLayout(
    val syllable: KaraokeSyllable,
    val textLayoutResult: TextLayoutResult,
    val wordId: Int,
    val useAwesomeAnimation: Boolean,
    val width: Float = textLayoutResult.size.width.toFloat(),
    val position: Offset = Offset.Zero,
    val wordPivot: Offset = Offset.Zero,
    val wordAnimInfo: WordAnimationInfo? = null,
    val charOffsetInWord: Int = 0,
    val charLayouts: List<TextLayoutResult>? = null,
    val charOriginalBounds: List<Rect>? = null,
    val firstBaseline: Float = 0f,
    val phonetic: String? = null,
    val phoneticLayoutResult: TextLayoutResult? = null,
)

@Stable
data class WordAnimationInfo(
    val wordStartTime: Long,
    val wordEndTime: Long,
    val wordContent: String,
    val wordDuration: Long = wordEndTime - wordStartTime
)

@Stable
data class WrappedLine(
    val syllables: List<SyllableLayout>, val totalWidth: Float
)

@Stable
data class RowRenderData(
    val rowLayouts: List<SyllableLayout>,
    val totalMinX: Float,
    val totalMaxX: Float,
    val totalWidth: Float,
    val firstSyllableStart: Int,
    val lastSyllableEnd: Int,
    val layerBounds: Rect
)

fun calculateRowRenderData(
    lineLayouts: List<List<SyllableLayout>>,
    showPhonetic: Boolean,
    density: Float,
    edgePaddingDp: Float = 8f
): List<RowRenderData> {
    return lineLayouts.mapNotNull { rowLayouts ->
        if (rowLayouts.isEmpty()) return@mapNotNull null

        val totalMinX = rowLayouts.minOf { it.position.x }
        val totalMaxX = rowLayouts.maxOf { it.position.x + it.width }
        val totalWidth = totalMaxX - totalMinX
        val minY = rowLayouts.minOf { it.position.y }
        val totalHeight = rowLayouts.maxOf { it.textLayoutResult.size.height }.toFloat()
        val maxPhoneticHeight = if (showPhonetic) {
            rowLayouts.maxOfOrNull { it.phoneticLayoutResult?.size?.height ?: 0 }?.toFloat() ?: 0f
        } else {
            0f
        }

        val verticalPadding = (totalHeight * 0.1f) * density
        val horizontalPadding = ((totalMaxX - totalMinX) * 0.2f) * density
        val edgePaddingPx = edgePaddingDp * density

        RowRenderData(
            rowLayouts = rowLayouts,
            totalMinX = totalMinX,
            totalMaxX = totalMaxX,
            totalWidth = totalWidth,
            firstSyllableStart = rowLayouts.first().syllable.start,
            lastSyllableEnd = rowLayouts.last().syllable.end,
            layerBounds = Rect(
                left = totalMinX - horizontalPadding,
                top = minY - verticalPadding - maxPhoneticHeight - edgePaddingPx,
                right = totalMaxX + horizontalPadding,
                bottom = minY + totalHeight + verticalPadding + edgePaddingPx
            )
        )
    }
}

fun String.shouldUseSimpleAnimation(): Boolean {
    val cleanedStr = this.filter { !it.isWhitespace() && !it.toString().isPunctuation() }
    if (cleanedStr.isEmpty()) return false
    return cleanedStr.isPureCjk() || cleanedStr.any { it.isArabic() || it.isDevanagari() }
}

private const val TRAILING_NO_BREAK_PUNCT = "，。、！？；：”’）》】」』,.!?;:)]}\"…—～~"
private const val LEADING_NO_BREAK_PUNCT = "“‘（《【「『([{"

private fun String.isTrailingPunctOnly(): Boolean {
    val trimmed = trim()
    return trimmed.isNotEmpty() && trimmed.all { it in TRAILING_NO_BREAK_PUNCT }
}

private fun String.isLeadingPunctOnly(): Boolean {
    val trimmed = trim()
    return trimmed.isNotEmpty() && trimmed.all { it in LEADING_NO_BREAK_PUNCT }
}

private fun String.containsCjkChar(): Boolean =
    any { ch -> ch.toString().isPureCjk() }

fun groupIntoWords(syllables: List<KaraokeSyllable>): List<List<KaraokeSyllable>> {
    if (syllables.isEmpty()) return emptyList()
    val words = mutableListOf<List<KaraokeSyllable>>()
    var currentWord = mutableListOf<KaraokeSyllable>()
    syllables.forEachIndexed { index, syllable ->
        val content = syllable.content
        val nextContent = syllables.getOrNull(index + 1)?.content
        val prevContent = currentWord.lastOrNull()?.content

        // 当非 CJK 词遇到紧随其后的 CJK 音节（无空格中英混排）时，在边界处断词，确保平衡换行生效
        if (currentWord.isNotEmpty() &&
            !prevContent.orEmpty().isLeadingPunctOnly() &&
            content.containsCjkChar() &&
            !prevContent.orEmpty().containsCjkChar() &&
            !content.isTrailingPunctOnly()
        ) {
            words.add(currentWord.toList())
            currentWord = mutableListOf()
        }

        currentWord.add(syllable)

        val endsWithSpace = content.trimEnd().length < content.length
        val isCjkBreakable = content.containsCjkChar() &&
            !content.isLeadingPunctOnly() &&
            nextContent?.isTrailingPunctOnly() != true
        val isTrailingPunctDone = content.isTrailingPunctOnly() &&
            nextContent?.isTrailingPunctOnly() != true &&
            prevContent?.containsCjkChar() == true

        if (endsWithSpace || isCjkBreakable || isTrailingPunctDone) {
            words.add(currentWord.toList())
            currentWord = mutableListOf()
        }
    }
    if (currentWord.isNotEmpty()) {
        words.add(currentWord.toList())
    }
    return words
}

fun measureSyllablesAndDetermineAnimation(
    syllables: List<KaraokeSyllable>,
    textMeasurer: TextMeasurer,
    style: TextStyle,
    phoneticStyle: TextStyle,
    isAccompanimentLine: Boolean,
    spaceWidth: Float,
    showPhonetic: Boolean = true,
): List<SyllableLayout> {
    val words = groupIntoWords(syllables)
    val fastCharAnimationThresholdMs = 200f
    val cjkLongToneThresholdMs = 850L

    return words.flatMapIndexed { wordIndex, word ->
        val wordContent = word.joinToString("") { it.content }
        val wordDuration = if (word.isNotEmpty()) word.last().end - word.first().start else 0
        val cleanedWordContent = wordContent.filter { !it.isWhitespace() && !it.toString().isPunctuation() }
        val perCharDuration = if (wordContent.isNotEmpty() && wordDuration > 0) {
            wordDuration.toFloat() / wordContent.length
        } else {
            0f
        }

        val isLatinLongTone =
            perCharDuration > fastCharAnimationThresholdMs && wordDuration >= 1000 &&
                !wordContent.shouldUseSimpleAnimation()
        // 中文/日韩单字拖长音（>= 850ms）：解锁温和呼吸膨胀与柔光，不拆字形不重叠
        val isCjkLongTone =
            word.size == 1 && cleanedWordContent.length == 1 &&
                cleanedWordContent.isPureCjk() && wordDuration >= cjkLongToneThresholdMs
        val useAwesomeAnimation = (isLatinLongTone || isCjkLongTone) && !isAccompanimentLine

        word.map { syllable ->
            val layoutResult = textMeasurer.measure(syllable.content, style)
            val phoneticLayout = if (showPhonetic) {
                syllable.phonetic?.takeIf { it.isNotBlank() }?.let { phoneticText ->
                    textMeasurer.measure(phoneticText, phoneticStyle)
                }
            } else null

            // --- Fix: 修正尾部空格宽度丢失 ---
            var layoutWidth = layoutResult.size.width.toFloat()
            if (syllable.content.endsWith(" ")) {
                val trimmedWidth = textMeasurer.measure(syllable.content.trimEnd(), style).size.width.toFloat()
                if (layoutWidth <= trimmedWidth) {
                    val spaceCount = syllable.content.length - syllable.content.trimEnd().length
                    layoutWidth = trimmedWidth + (spaceWidth * spaceCount)
                }
            }
            // -----------------------------

            // Ensure width covers both glyph and ruby phonetic with subtle horizontal breathing space
            // so adjacent Cantonese Jyutping / Japanese romaji never collide.
            val phoneticBoxWidth = phoneticLayout?.let {
                it.size.width.toFloat() + (spaceWidth * 0.55f).coerceAtLeast(6f)
            } ?: 0f
            val finalWidth = maxOf(layoutWidth, phoneticBoxWidth)

            // 新增：如果需要高级动画，预先测量每个字符
            val (charLayouts, charBounds) = if (useAwesomeAnimation) {
                val layouts = syllable.content.map { char ->
                    textMeasurer.measure(char.toString(), style)
                }
                val bounds = syllable.content.indices.map { index ->
                    layoutResult.getBoundingBox(index)
                }
                layouts to bounds
            } else {
                null to null
            }

            SyllableLayout(
                syllable = syllable,
                textLayoutResult = layoutResult,
                wordId = wordIndex,
                useAwesomeAnimation = useAwesomeAnimation,
                width = finalWidth, 
                charLayouts = charLayouts,      // 存入缓存
                charOriginalBounds = charBounds,
                firstBaseline = layoutResult.firstBaseline,
                phonetic = syllable.phonetic,
                phoneticLayoutResult = phoneticLayout
            )
        }
    }
}

fun calculateGreedyWrappedLines(
    syllableLayouts: List<SyllableLayout>,
    availableWidthPx: Float,
    textMeasurer: TextMeasurer,
    style: TextStyle
): List<WrappedLine> {
    val lines = mutableListOf<WrappedLine>()
    val currentLine = mutableListOf<SyllableLayout>()
    var currentLineWidth = 0f

    val wordGroups = mutableListOf<List<SyllableLayout>>()
    if (syllableLayouts.isNotEmpty()) {
        var currentWordGroup = mutableListOf<SyllableLayout>()
        var currentWordId = syllableLayouts.first().wordId

        syllableLayouts.forEach { layout ->
            if (layout.wordId != currentWordId) {
                wordGroups.add(currentWordGroup)
                currentWordGroup = mutableListOf()
                currentWordId = layout.wordId
            }
            currentWordGroup.add(layout)
        }
        wordGroups.add(currentWordGroup)
    }

    // 按单词进行排版
    wordGroups.forEach { wordSyllables ->
        val wordWidth = wordSyllables.sumOf { it.width.toDouble() }.toFloat()

        // 如果当前行能放下整个单词
        if (currentLineWidth + wordWidth <= availableWidthPx) {
            currentLine.addAll(wordSyllables)
            currentLineWidth += wordWidth
        } else {
            // 放不下，先换行（如果当前行不是空的）
            if (currentLine.isNotEmpty()) {
                val trimmedDisplayLine = trimDisplayLineTrailingSpaces(currentLine, textMeasurer, style)
                if (trimmedDisplayLine.syllables.isNotEmpty()) {
                    lines.add(trimmedDisplayLine)
                }
                currentLine.clear()
                currentLineWidth = 0f
            }

            // 换行后，检查新行能不能放下这个单词
            if (wordWidth <= availableWidthPx) {
                // 能放下，直接加入
                currentLine.addAll(wordSyllables)
                currentLineWidth += wordWidth
            } else {
                // 特殊情况: 单词超级长（比如德语符合词），比一整行还宽
                // 此时必须破坏单词完整性，退化回按音节换行
                wordSyllables.forEach { syllable ->
                    if (currentLineWidth + syllable.width > availableWidthPx && currentLine.isNotEmpty()) {
                        val trimmedLine = trimDisplayLineTrailingSpaces(currentLine, textMeasurer, style)
                        if (trimmedLine.syllables.isNotEmpty()) lines.add(trimmedLine)
                        currentLine.clear()
                        currentLineWidth = 0f
                    }
                    currentLine.add(syllable)
                    currentLineWidth += syllable.width
                }
            }
        }
    }

    // 处理最后一行
    if (currentLine.isNotEmpty()) {
        val trimmedDisplayLine = trimDisplayLineTrailingSpaces(currentLine, textMeasurer, style)
        if (trimmedDisplayLine.syllables.isNotEmpty()) {
            lines.add(trimmedDisplayLine)
        }
    }
    return lines
}

fun calculateBalancedLines(
    syllableLayouts: List<SyllableLayout>,
    availableWidthPx: Float,
    textMeasurer: TextMeasurer,
    style: TextStyle
): List<WrappedLine> {
    if (syllableLayouts.isEmpty()) return emptyList()

    val n = syllableLayouts.size
    val costs = DoubleArray(n + 1) { Double.POSITIVE_INFINITY }
    val breaks = IntArray(n + 1)
    costs[0] = 0.0

    for (i in 1..n) {
        var currentLineWidth = 0f
        for (j in i downTo 1) {
            if (j > 1 && syllableLayouts[j - 2].wordId == syllableLayouts[j - 1].wordId) {
                currentLineWidth += syllableLayouts[j - 1].width
                if (currentLineWidth > availableWidthPx) break
                continue
            }

            currentLineWidth += syllableLayouts[j - 1].width

            if (currentLineWidth > availableWidthPx) break

            val badness = (availableWidthPx - currentLineWidth).pow(2).toDouble()

            if (costs[j - 1] != Double.POSITIVE_INFINITY && costs[j - 1] + badness < costs[i]) {
                costs[i] = costs[j - 1] + badness
                breaks[i] = j - 1
            }
        }
    }

    if (costs[n] == Double.POSITIVE_INFINITY) {
        return calculateGreedyWrappedLines(syllableLayouts, availableWidthPx, textMeasurer, style)
    }

    val lines = mutableListOf<WrappedLine>()
    var currentIndex = n
    while (currentIndex > 0) {
        val startIndex = breaks[currentIndex]
        val lineSyllables = syllableLayouts.subList(startIndex, currentIndex)
        val trimmedLine = trimDisplayLineTrailingSpaces(lineSyllables, textMeasurer, style)
        // O(1) 尾部追加 + 结尾 O(L) 原地反转，消除旧版 add(0, ...) 的 O(L²) 数组搬移
        lines.add(trimmedLine)
        currentIndex = startIndex
    }
    lines.reverse()

    return lines
}

/**
 * 修复版：移除 Alignment 依赖，使用布尔值控制布局起始点，解决 RTL 居中问题
 */
fun calculateStaticLineLayout(
    wrappedLines: List<WrappedLine>,
    isLineRightAligned: Boolean,
    canvasWidth: Float,
    lineHeight: Float,
    phoneticHeight: Float,
    isRtl: Boolean
): List<List<SyllableLayout>> {
    val layoutsByWord = mutableMapOf<Int, MutableList<SyllableLayout>>()

    val hasPhoneticInBlock = phoneticHeight > 0f &&
        wrappedLines.any { wl -> wl.syllables.any { it.phoneticLayoutResult != null } }
    val rubyBandHeight = if (hasPhoneticInBlock) phoneticHeight * 0.96f else 0f

    val positionedLines = wrappedLines.mapIndexed { lineIndex, wrappedLine ->
        val maxBaselineInLine = wrappedLine.syllables.maxOfOrNull { it.firstBaseline } ?: 0f

        val rowHeight = lineHeight + rubyBandHeight
        val rowTopY = lineIndex * rowHeight + rubyBandHeight

        // 核心逻辑：如果是右对齐，起始点 = 画布宽 - 行宽。否则为 0。
        val startX = if (isLineRightAligned) {
            canvasWidth - wrappedLine.totalWidth
        } else {
            0f
        }

        // 下面的逻辑处理 RTL 单词内的排列，保持不变
        var currentX = if (isRtl) startX + wrappedLine.totalWidth else startX

        wrappedLine.syllables.map { initialLayout ->
            val positionX = if (isRtl) {
                currentX - initialLayout.width
            } else {
                currentX
            }
            val verticalOffset = maxBaselineInLine - initialLayout.firstBaseline
            val positionY = rowTopY + verticalOffset
            val positionedLayout = initialLayout.copy(position = Offset(positionX, positionY))
            layoutsByWord.getOrPut(positionedLayout.wordId) { mutableListOf() }
                .add(positionedLayout)

            if (isRtl) {
                currentX -= positionedLayout.width
            } else {
                currentX += positionedLayout.width
            }

            positionedLayout
        }
    }

    val animInfoByWord = HashMap<Int, WordAnimationInfo>(layoutsByWord.size)
    val pivotByWord = HashMap<Int, Offset>(layoutsByWord.size)
    val charOffsetsBySyllable = HashMap<SyllableLayout, Int>()

    // 单趟 O(S) 预计算每个词的 pivot 与动画边界，彻底消灭内层 O(sum(wordLen²)) 重复 minOf/maxOf
    layoutsByWord.forEach { (wordId, layouts) ->
        var minX = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxBottomY = Float.NEGATIVE_INFINITY
        var minStart = Int.MAX_VALUE
        var maxEnd = Int.MIN_VALUE
        val useAwesome = layouts.first().useAwesomeAnimation
        val contentBuilder = if (useAwesome) StringBuilder() else null
        var runningCharOffset = 0

        for (layout in layouts) {
            if (layout.position.x < minX) minX = layout.position.x
            val right = layout.position.x + layout.width
            if (right > maxX) maxX = right
            val bottom = layout.position.y + layout.textLayoutResult.size.height
            if (bottom > maxBottomY) maxBottomY = bottom

            if (useAwesome) {
                if (layout.syllable.start < minStart) minStart = layout.syllable.start
                if (layout.syllable.end > maxEnd) maxEnd = layout.syllable.end
                charOffsetsBySyllable[layout] = runningCharOffset
                val text = layout.syllable.content
                contentBuilder!!.append(text)
                runningCharOffset += text.length
            }
        }
        pivotByWord[wordId] = Offset(x = (minX + maxX) / 2f, y = maxBottomY)
        if (useAwesome) {
            animInfoByWord[wordId] = WordAnimationInfo(
                wordStartTime = minStart.toLong(),
                wordEndTime = maxEnd.toLong(),
                wordContent = contentBuilder!!.toString(),
            )
        }
    }

    return positionedLines.map { line ->
        line.map { positionedLayout ->
            positionedLayout.copy(
                wordPivot = pivotByWord.getValue(positionedLayout.wordId),
                wordAnimInfo = animInfoByWord[positionedLayout.wordId],
                charOffsetInWord = charOffsetsBySyllable[positionedLayout] ?: 0
            )
        }
    }
}

fun trimDisplayLineTrailingSpaces(
    displayLineSyllables: List<SyllableLayout>, textMeasurer: TextMeasurer, style: TextStyle
): WrappedLine {
    if (displayLineSyllables.isEmpty()) {
        return WrappedLine(emptyList(), 0f)
    }

    val processedSyllables = displayLineSyllables.toMutableList()
    var lastIndex = processedSyllables.lastIndex

    while (lastIndex >= 0 && processedSyllables[lastIndex].syllable.content.isBlank()) {
        processedSyllables.removeAt(lastIndex)
        lastIndex--
    }

    if (processedSyllables.isEmpty()) {
        return WrappedLine(emptyList(), 0f)
    }

    val lastLayout = processedSyllables.last()
    val originalContent = lastLayout.syllable.content
    val trimmedContent = originalContent.trimEnd()

    if (trimmedContent.length < originalContent.length) {
        if (trimmedContent.isNotEmpty()) {
            val trimmedLayoutResult = textMeasurer.measure(trimmedContent, style)
            val trimmedLayout = lastLayout.copy(
                syllable = lastLayout.syllable.copy(content = trimmedContent),
                textLayoutResult = trimmedLayoutResult,
                width = trimmedLayoutResult.size.width.toFloat()
            )
            processedSyllables[processedSyllables.lastIndex] = trimmedLayout
        } else {
            processedSyllables.removeAt(processedSyllables.lastIndex)
        }
    }

    val totalWidth = processedSyllables.sumOf { it.width.toDouble() }.toFloat()
    return WrappedLine(processedSyllables, totalWidth)
}
