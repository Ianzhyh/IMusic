package com.ianmusica.android.playback.vendor

import com.ianmusica.android.domain.LyricLine
import org.json.JSONObject
import java.util.Locale

/**
 * OPPO / 一加 / realme 锁屏歌词（ColorOS `lyricInfo`）。
 *
 * 参考 NeriPlayer `ColorOsLyricPayload` 与 MeloX `MeloXColorOsPayload` 两个已在真机验证的实现：
 * 时间戳格式 `mm:ss.SSS`，逐字行用 `[行时间]<字起>字…<行尾>`，整段上限 128KB。
 *
 * 注意：这里构造的 JSON 只进平台 metadata 的 extras，**不改 metadata 的 title / artist**——
 * OPlus 上改写标题会导致锁屏歌词双份渲染。
 */
object ColorOsLyricPayload {

    /** ColorOS 侧实测接受的 payload 上限。 */
    const val MAX_CHARACTERS = 128 * 1024

    private val CREDIT_PREFIX = Regex(
        "^(作词|作曲|编曲|制作人|出品人|出品|监制|混音|母带|录音|和声|吉他|贝斯|鼓|键盘|弦乐|词曲)\\s*[:：]"
    )

    /**
     * @param songName 只写进 JSON，用于锁屏歌词页的标题展示；调用方不得用它改写 metadata title
     * @param artist 同上
     * @param songId 曲目标识，ColorOS 用来判断歌词属于哪首
     * @param generation 会话代次，换歌时递增，避免旧载荷覆盖新歌
     * @return JSON 字符串；没有可用歌词或超出上限时返回 null（调用方应跳过此次写入）
     */
    fun buildLyricInfo(
        songName: String,
        artist: String,
        songId: String,
        generation: Int,
        provider: String,
        lyrics: List<LyricLine>,
    ): String? {
        val lines = lyrics
            .filter { it.text.isNotBlank() && !isCreditLine(it.text) }
            .sortedBy { it.timeMs }
        if (lines.isEmpty()) return null

        val lyric = buildString {
            lines.forEach { line ->
                append('[').append(formatTimestamp(line.timeMs)).append(']')
                append(line.text.singleLine())
                append('\n')
            }
        }
        if (lyric.length > MAX_CHARACTERS) return null

        val rawLyric = buildString {
            lines.forEach { line ->
                buildWordLine(line)?.let { append(it) }
            }
        }
        val translation = buildString {
            lines.forEach { line ->
                val text = line.trans?.trim()?.takeIf { it.isNotEmpty() } ?: return@forEach
                if (text == line.text.trim() || isCreditLine(text)) return@forEach
                append('[').append(formatTimestamp(line.timeMs)).append(']')
                append(text.singleLine())
                append('\n')
            }
        }

        val payload = JSONObject().apply {
            put("songName", songName)
            put("artist", artist)
            put("songId", songId)
            put("trackKey", songId)
            put("sessionGeneration", generation)
            put("lyricType", 0)
            put("noLyric", false)
            put("provider", provider)
            put("source", provider)
            put("lyric", lyric)
            if (rawLyric.isNotEmpty()) put("rawLyric", rawLyric)
            if (translation.isNotEmpty()) put("translationLyric", translation)
        }.toString()
        return payload.takeIf { it.length <= MAX_CHARACTERS }
    }

    /** `mm:ss.SSS`，负时间钳到 0。 */
    fun formatTimestamp(timeMs: Long): String {
        val safe = timeMs.coerceAtLeast(0L)
        return String.format(
            Locale.ROOT,
            "%02d:%02d.%03d",
            safe / 60_000L,
            safe / 1_000L % 60L,
            safe % 1_000L,
        )
    }

    /**
     * 逐字行：`[行时间]<字起>字<字起>字…<行尾时间>\n`
     *
     * 字符数与文本长度对不上、时间倒流、音节越界时返回 null——宁可退回整行 LRC，
     * 也不要把错位的逐字数据交给 ColorOS（错位的卡拉 OK 比没有更糟）。
     */
    fun buildWordLine(line: LyricLine): String? {
        val chars = line.chars?.takeIf { it.isNotEmpty() } ?: return null
        val text = line.text.singleLine()
        val result = StringBuilder("[${formatTimestamp(line.timeMs)}]")
        var cursor = 0
        var previousStart = line.timeMs
        for (char in chars) {
            if (char.startMs < previousStart || char.durationMs <= 0L) return null
            val piece = char.text
            if (piece.isEmpty()) return null
            val end = cursor + piece.length
            if (end > text.length) return null
            // 不要把代理对劈成两半交给系统
            if (end < text.length && text[end - 1].isHighSurrogate() && text[end].isLowSurrogate()) return null
            result.append('<').append(formatTimestamp(char.startMs)).append('>')
            result.append(text, cursor, end)
            cursor = end
            previousStart = char.startMs
        }
        if (cursor != text.length) return null
        val endMs = chars.last().startMs + chars.last().durationMs
        result.append('<').append(formatTimestamp(endMs)).append(">\n")
        return result.toString()
    }

    fun isCreditLine(text: String): Boolean = CREDIT_PREFIX.containsMatchIn(text.trim())

    private fun String.singleLine(): String = replace('\r', ' ').replace('\n', ' ')
}
