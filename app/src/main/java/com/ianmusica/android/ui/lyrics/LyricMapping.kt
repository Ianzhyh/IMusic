package com.ianmusica.android.ui.lyrics

import com.ianmusica.android.domain.LyricLine
import com.ianmusica.android.domain.LyricPhoneticPosition
import com.mocharealm.accompanist.lyrics.core.model.ISyncedLine
import com.mocharealm.accompanist.lyrics.core.model.SyncedLyrics
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeAlignment
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeLine
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeSyllable
import com.mocharealm.accompanist.lyrics.core.model.synced.SyncedLine
import kotlin.math.max

/**
 * 本项目 `LyricLine` → accompanist-lyrics `SyncedLyrics` 的映射（1:1 对齐 MeiloX 语义）。
 *
 * 关键不变量：
 * 1. QRC 逐字行映射为 [KaraokeLine.MainKaraokeLine]，**严格保留真实唱段结束时间 `endTimeMs`**
 *    （不再强行撑满到 `nextStart`），这样前奏与间奏的静默区间才能被 `lyricQuietIntervals`
 *    精确识别并驱动 Apple Music / MeiloX 同款三点呼吸等待球；
 * 2. 纯 LRC 行映射为 [SyncedLine]；若有空行间奏标记（`endTimeMs > timeMs`）同样保留真实结束时间；
 * 3. `KaraokeSyllable.progress` 内部会除以 `duration`，因此每个音节必须满足 `end >= start + 1`（杜绝 NaN 与 init 崩溃）。
 */
object LyricMapping {

    /** 最后一行没有后继时间且未提供显式结束时间时，假定它显示 5 秒。 */
    const val LAST_LINE_FALLBACK_MS = 5_000

    /**
     * 判断整首歌词是否为日语（含至少 2 个非「の」假名，或总假名数 ≥ 4），
     * 既精准识别日语单句/整曲，又避免中文歌里偶发装饰性「の」被误判。
     */
    internal fun isJapaneseLyrics(lines: List<LyricLine>): Boolean {
        var totalKana = 0
        var nonNoKana = 0
        for (line in lines) {
            for (ch in line.text) {
                val isKana = ch in '\u3040'..'\u309F' ||
                    ch in '\u30A0'..'\u30FF' ||
                    ch in '\uFF66'..'\uFF9D'
                if (isKana) {
                    totalKana++
                    if (ch != '\u306E') nonNoKana++
                    if (nonNoKana >= 2 || totalKana >= 4) return true
                }
            }
        }
        return false
    }

    /**
     * 将用户偏好（含默认 [LyricPhoneticPosition.AUTO]）解析为当前曲目实际排布位置：
     * - [LyricPhoneticPosition.AUTO]：当前开启翻译且歌曲含译文，或歌曲为日语时，自动逐字顶标（不与底部译文拥挤）；
     *   粤语等中文无译文歌曲（或关闭译文的其他外语歌）自动放到行下，与正常翻译位置一致。
     */
    internal fun resolveEffectivePhoneticPosition(
        lines: List<LyricLine>,
        preference: LyricPhoneticPosition,
        showTranslation: Boolean = true,
    ): LyricPhoneticPosition = when (preference) {
        LyricPhoneticPosition.AUTO -> {
            val hasVisibleTranslation = showTranslation && lines.any { !it.trans.isNullOrBlank() }
            if (hasVisibleTranslation || isJapaneseLyrics(lines)) {
                LyricPhoneticPosition.ABOVE_SYLLABLE
            } else {
                LyricPhoneticPosition.BELOW_LINE
            }
        }
        LyricPhoneticPosition.BELOW_LINE -> LyricPhoneticPosition.BELOW_LINE
        LyricPhoneticPosition.ABOVE_SYLLABLE -> LyricPhoneticPosition.ABOVE_SYLLABLE
    }

    fun toSyncedLyrics(
        lines: List<LyricLine>,
        phoneticPosition: LyricPhoneticPosition = LyricPhoneticPosition.AUTO,
        showTranslation: Boolean = true,
    ): SyncedLyrics {
        if (lines.isEmpty()) return SyncedLyrics(emptyList())

        val effectivePosition = resolveEffectivePhoneticPosition(lines, phoneticPosition, showTranslation)
        val useSyllableRuby = effectivePosition == LyricPhoneticPosition.ABOVE_SYLLABLE
        val mapped = ArrayList<ISyncedLine>(lines.size)
        for (index in lines.indices) {
            val line = lines[index]
            val start = line.timeMs.toSafeIntMs()
            val nextStart = lines.getOrNull(index + 1)?.timeMs?.toSafeIntMs()
            val explicitEnd = line.endTimeMs.takeIf { it > line.timeMs }?.toSafeIntMs()
            val fallbackEnd = when {
                nextStart != null && nextStart > start -> nextStart
                else -> (start.toLong() + LAST_LINE_FALLBACK_MS).toSafeIntMs()
            }
            val translation = line.trans?.takeIf { it.isNotBlank() }
            val lineRoma = line.roma?.takeIf { it.isNotBlank() }

            val chars = line.chars
            val validSyllables = if (!chars.isNullOrEmpty()) {
                buildSyllables(chars, includePhonetic = useSyllableRuby)
            } else null

            if (validSyllables != null) {
                val syllableStart = validSyllables.minOf { it.start }
                val syllableEnd = validSyllables.maxOf { it.end }
                val resolvedStart = minOf(start, syllableStart)
                val resolvedEnd = maxOf(
                    explicitEnd ?: syllableEnd,
                    syllableEnd,
                    resolvedStart + 1,
                )
                // 默认 BELOW_LINE：主歌词保持原字距，整行注音与翻译一致排在行下方；
                // ABOVE_SYLLABLE：逐字居中顶标 ruby（不重复在底行再画一遍；若无逐字对齐则回退整行注音）。
                val hasSyllablePhonetic = useSyllableRuby && validSyllables.any { !it.phonetic.isNullOrBlank() }
                mapped += KaraokeLine.MainKaraokeLine(
                    syllables = validSyllables,
                    translation = translation,
                    alignment = if (line.isRightAligned) KaraokeAlignment.End else KaraokeAlignment.Start,
                    start = resolvedStart,
                    end = resolvedEnd,
                    phonetic = if (hasSyllablePhonetic) null else lineRoma,
                )
            } else {
                val resolvedEnd = max(explicitEnd ?: fallbackEnd, start + 1)
                mapped += SyncedLine(
                    content = line.text,
                    translation = translation,
                    start = start,
                    end = resolvedEnd,
                    phonetic = lineRoma,
                )
            }
        }
        return SyncedLyrics(lines = mapped)
    }

    private fun buildSyllables(
        chars: List<com.ianmusica.android.domain.LyricChar>,
        includePhonetic: Boolean,
    ): List<KaraokeSyllable>? {
        val out = ArrayList<KaraokeSyllable>(chars.size)
        for (char in chars) {
            if (char.text.isEmpty()) continue
            val start = char.startMs.toSafeIntMs()
            val duration = char.durationMs.coerceAtLeast(0L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            // 至少 1ms，避免 KaraokeSyllable.progress 中 0f/0f 产生 NaN
            val end = if (duration > 0) {
                (start.toLong() + duration).toSafeIntMs()
            } else {
                (start.toLong() + 1L).toSafeIntMs()
            }
            out += KaraokeSyllable(
                content = char.text,
                start = start,
                end = max(end, start + 1),
                phonetic = if (includePhonetic) char.phonetic?.takeIf { it.isNotBlank() } else null,
            )
        }
        if (out.isEmpty() || out.all { it.content.isBlank() }) return null
        return out
    }

    private fun Long.toSafeIntMs(): Int =
        coerceAtLeast(0L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
}