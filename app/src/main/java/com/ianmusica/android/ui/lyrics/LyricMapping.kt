package com.ianmusica.android.ui.lyrics

import com.ianmusica.android.domain.LyricLine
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

    fun toSyncedLyrics(lines: List<LyricLine>): SyncedLyrics {
        if (lines.isEmpty()) return SyncedLyrics(emptyList())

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

            val chars = line.chars
            val validSyllables = if (!chars.isNullOrEmpty()) buildSyllables(chars) else null

            if (validSyllables != null) {
                val syllableStart = validSyllables.minOf { it.start }
                val syllableEnd = validSyllables.maxOf { it.end }
                val resolvedStart = minOf(start, syllableStart)
                val resolvedEnd = maxOf(
                    explicitEnd ?: syllableEnd,
                    syllableEnd,
                    resolvedStart + 1,
                )
                mapped += KaraokeLine.MainKaraokeLine(
                    syllables = validSyllables,
                    translation = translation,
                    alignment = if (line.isRightAligned) KaraokeAlignment.End else KaraokeAlignment.Start,
                    start = resolvedStart,
                    end = resolvedEnd,
                )
            } else {
                val resolvedEnd = max(explicitEnd ?: fallbackEnd, start + 1)
                mapped += SyncedLine(
                    content = line.text,
                    translation = translation,
                    start = start,
                    end = resolvedEnd,
                )
            }
        }
        return SyncedLyrics(lines = mapped)
    }

    private fun buildSyllables(chars: List<com.ianmusica.android.domain.LyricChar>): List<KaraokeSyllable>? {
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
            )
        }
        if (out.isEmpty() || out.all { it.content.isBlank() }) return null
        return out
    }

    private fun Long.toSafeIntMs(): Int =
        coerceAtLeast(0L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
}