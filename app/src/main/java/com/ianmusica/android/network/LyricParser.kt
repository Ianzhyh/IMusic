package com.ianmusica.android.network

import com.ianmusica.android.domain.LyricLine
import com.ianmusica.android.domain.LyricChar
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LyricParser @Inject constructor() {
    companion object {
        private const val TRANSLATION_TOLERANCE_MS = 2000L
        private const val MAX_HEADER_OFFSET_MS = 300_000L
        private val TIME_TAG_REGEX = Regex("""^\[\d+,\d+\].*""")
        private val META_CHECK_REGEX = Regex("""^\[\w+:.+\]$""")
        private val OFFSET_TAG_REGEX = Regex("""^\s*\[\s*offset\s*:\s*([+-]?\d+)\s*]\s*$""", RegexOption.IGNORE_CASE)
        private val LRC_TIME_REGEX = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")
        private val QRC_TAG_REGEX = Regex("""\((\d+),(\d+)\)""")
        private val LYRIC_NODE_REGEX = Regex("""<Lyric_\d+\b[\s\S]*?(?:/>|</Lyric_\d+>)""")
        private val TRAILING_XML_ATTR_REGEX = Regex(
            """\s+(?:Lyric[A-Za-z0-9_]*|SaveTime|SongName|Singer|Type|Version)="[^"]*"\s*$"""
        )
        private val BASE64_LIKELY_REGEX = Regex("""^[A-Za-z0-9+/=\r\n]+$""")
    }

    /**
     * Parse raw lyric data from QQ Music API into structured LyricLine list.
     *
     * @param qrcRaw  raw qrc field from API (may be encrypted)
     * @param lyricRaw raw lyric field from API (may be encrypted)
     * @param transRaw raw trans field from API (may be encrypted)
     * @return parsed lyric lines, or empty list if no data
     */
    fun parse(qrcRaw: String?, lyricRaw: String?, transRaw: String?): List<LyricLine> {
        val transText = transRaw?.takeIf { it.isNotBlank() }?.let { decodePayloadText(it) }
        val qrcLines = if (!qrcRaw.isNullOrBlank()) {
            parseAuto(decodePayloadText(qrcRaw), transText)
        } else {
            emptyList()
        }
        val lrcLines = if (!lyricRaw.isNullOrBlank()) {
            parseAuto(decodePayloadText(lyricRaw), transText)
        } else {
            emptyList()
        }
        return chooseRicherLyrics(qrcLines, lrcLines)
    }

    /**
     * 在逐字 QRC 与普通 LRC 候选间择优：
     * - QRC 完整时优先返回 QRC（保留逐字卡拉 OK 时间轴）；
     * - 若 QRC 解密失败、为空或明显残缺（行数显著少于 LRC），自动回退至更完整的 LRC。
     */
    internal fun chooseRicherLyrics(
        primary: List<LyricLine>,
        fallback: List<LyricLine>,
    ): List<LyricLine> {
        if (primary.isEmpty()) return fallback
        if (fallback.isEmpty()) return primary
        val primaryHasSyllables = primary.any { !it.chars.isNullOrEmpty() }
        val fallbackHasSyllables = fallback.any { !it.chars.isNullOrEmpty() }
        if (primaryHasSyllables && !fallbackHasSyllables) {
            return if (primary.size >= (fallback.size * 0.65f).toInt().coerceAtLeast(1)) primary else fallback
        }
        if (fallbackHasSyllables && !primaryHasSyllables) {
            return if (fallback.size >= (primary.size * 0.65f).toInt().coerceAtLeast(1)) fallback else primary
        }
        return if (fallback.size > primary.size) fallback else primary
    }

    private fun decodePayloadText(raw: String): String {
        val decrypted = tryDecrypt(raw)
        val decoded = if (decrypted == raw) tryDecodeBase64Lyrics(raw) ?: raw else decrypted
        return extractLyricContent(decoded) ?: decoded
    }

    private fun tryDecodeBase64Lyrics(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.length < 16 || trimmed.contains('[') || trimmed.contains('<')) return null
        if (!BASE64_LIKELY_REGEX.matches(trimmed)) return null
        return runCatching {
            val bytes = java.util.Base64.getMimeDecoder().decode(trimmed)
            val text = String(bytes, Charsets.UTF_8)
            if (text.contains('[') || text.contains('<')) text else null
        }.getOrNull()
    }

    private fun parseAuto(content: String, transText: String?): List<LyricLine> {
        if (content.isBlank()) return emptyList()
        val qrcLines = parseQrcLyrics(content, transText)
        val lrcLines = parseLrcLyrics(content, transText)
        return chooseRicherLyrics(qrcLines, lrcLines)
    }

    /**
     * 将多风格翻译原文（支持 QRC 加密/XML 包裹/Base64/普通 LRC）无感叠加到现有逐字歌词上，
     * 保留原词时间戳与逐字结构，实现零重载瞬时切换翻译风格。
     */
    fun applyTranslationOverlay(
        baseLines: List<LyricLine>,
        transRaw: String?,
    ): List<LyricLine> {
        if (baseLines.isEmpty() || transRaw.isNullOrBlank()) return baseLines
        val content = decodePayloadText(transRaw)
        val transMap = parseTranslations(content)
        if (transMap.isEmpty()) return baseLines
        return baseLines.map { line ->
            line.copy(trans = getNearestTrans(line.timeMs, transMap) ?: line.trans)
        }
    }

    private fun tryDecrypt(raw: String): String {
        return try {
            QrcDecryptor.decrypt(raw)
        } catch (e: Exception) {
            raw
        }
    }

    /**
     * 安全提取 XML 包裹歌词中的 `LyricContent`：
     * - 旧版非贪婪正则 `LyricContent="(.*?)"(\s|/)` 在歌词正文出现英文引号加空格（如 `"hello" `）时会提前截断；
     * - 改为按 `<Lyric_N .../>` 标签闭边界逆向定位属性结束引号，并兼容多段 `<Lyric_N>` 节点拼接。
     */
    internal fun extractLyricContent(xml: String): String? {
        if (!xml.contains("LyricContent")) return null
        val nodes = LYRIC_NODE_REGEX.findAll(xml).toList()
        if (nodes.isNotEmpty()) {
            val parts = nodes.mapNotNull { extractSingleLyricContent(it.value) }.filter { it.isNotBlank() }
            if (parts.isNotEmpty()) return parts.joinToString("\n")
        }
        return extractSingleLyricContent(xml)
    }

    private fun extractSingleLyricContent(fragment: String): String? {
        val attrMarker = "LyricContent=\""
        val markerIdx = fragment.indexOf(attrMarker)
        if (markerIdx < 0) return null
        val valueStart = markerIdx + attrMarker.length
        val tagCloseIdx = fragment.lastIndexOf("/>").takeIf { it > valueStart }
            ?: fragment.lastIndexOf('>').takeIf { it > valueStart }
            ?: fragment.length
        var tail = fragment.substring(valueStart, tagCloseIdx).trimEnd()
        while (true) {
            val attrMatch = TRAILING_XML_ATTR_REGEX.find(tail) ?: break
            tail = tail.substring(0, attrMatch.range.first).trimEnd()
        }
        val endQuoteIdx = tail.lastIndexOf('"')
        val rawValue = if (endQuoteIdx >= 0) tail.substring(0, endQuoteIdx) else tail
        return decodeXmlEntities(rawValue)
    }

    private fun decodeXmlEntities(raw: String): String = raw
        .replace("&apos;", "'")
        .replace("&quot;", "\"")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&#10;", "\n")
        .replace("&#13;", "\r")
        .replace("&#9;", "\t")
        .replace("&amp;", "&") // Must be decoded last to avoid double decoding

    private fun extractHeaderOffsetMs(raw: String): Long {
        for (line in raw.lineSequence()) {
            val match = OFFSET_TAG_REGEX.matchEntire(line) ?: continue
            val parsed = match.groupValues[1].toLongOrNull() ?: continue
            if (parsed in -MAX_HEADER_OFFSET_MS..MAX_HEADER_OFFSET_MS) {
                return parsed
            }
        }
        return 0L
    }

    private fun shiftByHeaderOffset(timeMs: Long, headerOffsetMs: Long): Long {
        if (headerOffsetMs == 0L) return timeMs.coerceAtLeast(0L)
        return (timeMs - headerOffsetMs).coerceAtLeast(0L)
    }

    private fun splitIntoTokens(text: String): List<String> {
        val tokens = mutableListOf<String>()
        val currentWord = StringBuilder()
        for (char in text) {
            if (char.code <= 0x02AF) {
                currentWord.append(char)
            } else {
                if (currentWord.isNotEmpty()) {
                    tokens.add(currentWord.toString())
                    currentWord.clear()
                }
                tokens.add(char.toString())
            }
        }
        if (currentWord.isNotEmpty()) {
            tokens.add(currentWord.toString())
        }
        return tokens
    }

    private fun isDuetToggleMarker(lineText: String): Boolean {
        val trimmed = lineText.trim()
        if (trimmed.isEmpty()) return false
        val colonIdx = trimmed.indexOfFirst { it == '：' || it == ':' }
        if (colonIdx <= 0 || colonIdx > 6) return false
        val prefix = trimmed.substring(0, colonIdx).trim().lowercase()
        return prefix in setOf("男", "女", "m", "f", "male", "female", "boy", "girl", "合唱", "合")
    }

    private fun isDuetResetMarker(lineText: String): Boolean {
        val trimmed = lineText.trim()
        val colonIdx = trimmed.indexOfFirst { it == '：' || it == ':' }
        if (colonIdx <= 0 || colonIdx > 6) return false
        val prefix = trimmed.substring(0, colonIdx).trim().lowercase()
        return prefix in setOf("合", "合唱", "all", "duet")
    }

    private fun parseQrcLyrics(qrcText: String, transText: String?): List<LyricLine> {
        val transMap = parseTranslations(transText)
        val headerOffsetMs = extractHeaderOffsetMs(qrcText)
        val result = mutableListOf<LyricLine>()
        val lineRegex = Regex("""^\[(\d+),(\d+)\](.*)$""")

        var currentRightAligned = false
        var lastLineStartMs = -1L

        data class RawQrcToken(val text: String, val startMs: Long, val durationMs: Long)

        for (line in qrcText.lines()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue

            // Skip metadata lines like [offset:0], [ti:...], [ar:...]
            if (trimmed.startsWith("[") && !trimmed.matches(TIME_TAG_REGEX)) {
                if (META_CHECK_REGEX.matches(trimmed)) continue
            }

            val match = lineRegex.find(trimmed) ?: continue
            var rawLineStartMs = match.groupValues[1].toLong()
            val lineDurationMs = match.groupValues[2].toLong()
            val content = match.groupValues[3]

            // 防止时间戳回退（对齐 MeiloX QRCParser）
            if (lastLineStartMs != -1L && rawLineStartMs < lastLineStartMs) {
                rawLineStartMs = lastLineStartMs + 3L
            }
            lastLineStartMs = rawLineStartMs

            // 全局扫描 (start,duration) 标签，直接切取标签之间的原文片段，
            // 无论歌词中是否自带 "(" / ")"（如 ((2960,370)Gary Cao)），都绝不会泄漏数字标！
            val tagMatches = QRC_TAG_REGEX.findAll(content).toList()
            val chars = mutableListOf<LyricChar>()
            val textBuilder = StringBuilder()

            if (tagMatches.isEmpty()) {
                val plain = content.replace(QRC_TAG_REGEX, "").trim()
                if (plain.isEmpty()) continue
                textBuilder.append(plain)
            } else {
                val rawTokens = mutableListOf<RawQrcToken>()
                var cursor = 0
                for (tagMatch in tagMatches) {
                    val segText = content.substring(cursor, tagMatch.range.first)
                    val tagStart = tagMatch.groupValues[1].toLongOrNull() ?: rawLineStartMs
                    val tagDur = tagMatch.groupValues[2].toLongOrNull() ?: 0L
                    cursor = tagMatch.range.last + 1
                    if (segText.isNotEmpty()) {
                        rawTokens.add(RawQrcToken(segText, tagStart, tagDur))
                    }
                }
                // 处理最后一个时间标签之后的尾部纯文本（如未带时间戳的闭合括号 ")" 等）
                if (cursor < content.length) {
                    val trailing = content.substring(cursor)
                    if (trailing.isNotEmpty()) {
                        val lastToken = rawTokens.lastOrNull()
                        val trailingStart = lastToken?.let { it.startMs + it.durationMs } ?: rawLineStartMs
                        rawTokens.add(RawQrcToken(trailing, trailingStart, 0L))
                    }
                }

                if (rawTokens.isEmpty()) continue

                // 兼容绝对时间戳与相对行首偏移时间戳（对齐 MeiloX QRCParser）
                val useAbsoluteTime = rawLineStartMs == 0L ||
                    rawTokens.first().startMs >= rawLineStartMs ||
                    (rawTokens.last().startMs >= rawLineStartMs && rawTokens.first().startMs > rawLineStartMs / 2L)

                // 合并独立冒号到前一音节，并按 CJK/Latin 拆分为细腻音节
                var i = 0
                while (i < rawTokens.size) {
                    val cur = rawTokens[i]
                    val next = rawTokens.getOrNull(i + 1)
                    val curStartAbs = if (useAbsoluteTime) cur.startMs else rawLineStartMs + cur.startMs
                    val combinedText: String
                    val combinedStart: Long
                    val combinedDur: Long

                    if (next != null && (next.text == "：" || next.text == ":")) {
                        val nextStartAbs = if (useAbsoluteTime) next.startMs else rawLineStartMs + next.startMs
                        val mergedStart = minOf(curStartAbs, nextStartAbs)
                        val mergedEnd = maxOf(curStartAbs + cur.durationMs, nextStartAbs + next.durationMs)
                        combinedText = cur.text + next.text
                        combinedStart = mergedStart
                        combinedDur = (mergedEnd - mergedStart).coerceAtLeast(0L)
                        i += 2
                    } else {
                        combinedText = cur.text
                        combinedStart = curStartAbs
                        combinedDur = cur.durationMs.coerceAtLeast(0L)
                        i++
                    }

                    textBuilder.append(combinedText)
                    val shiftedStart = shiftByHeaderOffset(combinedStart, headerOffsetMs)
                    val tokens = splitIntoTokens(combinedText)
                    if (tokens.size <= 1) {
                        chars.add(LyricChar(text = combinedText, startMs = shiftedStart, durationMs = combinedDur))
                    } else {
                        val totalLen = combinedText.length
                        var runningStart = shiftedStart
                        for (token in tokens) {
                            val ratio = token.length.toFloat() / totalLen
                            val tokenDur = (combinedDur * ratio).toLong().coerceAtLeast(0L)
                            chars.add(LyricChar(text = token, startMs = runningStart, durationMs = tokenDur))
                            runningStart += tokenDur
                        }
                    }
                }
            }

            val text = textBuilder.toString().trim()
            if (text.isEmpty()) continue

            if (isDuetResetMarker(text)) {
                currentRightAligned = false
            } else if (isDuetToggleMarker(text)) {
                currentRightAligned = !currentRightAligned
            }

            val shiftedLineStart = shiftByHeaderOffset(rawLineStartMs, headerOffsetMs)
            val syllableStart = chars.minOfOrNull { it.startMs }
            val syllableEnd = chars.maxOfOrNull { it.startMs + it.durationMs }
            val headerEnd = if (lineDurationMs > 0L) {
                shiftByHeaderOffset(rawLineStartMs + lineDurationMs, headerOffsetMs)
            } else {
                0L
            }
            val effectiveStart = if (syllableStart != null && syllableStart < shiftedLineStart) {
                syllableStart
            } else {
                shiftedLineStart
            }
            // 优先使用真实音节结束时间（准确反映歌手停唱时刻，不把间奏吞掉）
            val effectiveEnd = when {
                syllableEnd != null && syllableEnd > effectiveStart -> syllableEnd
                headerEnd > effectiveStart -> headerEnd
                else -> effectiveStart + 1L
            }

            result.add(
                LyricLine(
                    timeMs = effectiveStart,
                    text = text,
                    chars = chars.ifEmpty { null },
                    trans = getNearestTrans(effectiveStart, transMap),
                    endTimeMs = effectiveEnd,
                    isRightAligned = currentRightAligned,
                )
            )
        }
        return result
    }

    private fun getNearestTrans(timeMs: Long, transMap: Map<Long, String>): String? {
        if (transMap.containsKey(timeMs)) return transMap[timeMs]
        if (transMap.isEmpty()) return null
        val sortedKeys = transMap.keys.sorted()
        val insertionPoint = sortedKeys.binarySearch(timeMs).let { if (it < 0) -(it + 1) else it }

        val candidates = mutableListOf<Long>()
        if (insertionPoint > 0) candidates.add(sortedKeys[insertionPoint - 1])
        if (insertionPoint < sortedKeys.size) candidates.add(sortedKeys[insertionPoint])

        val nearest = candidates.minByOrNull { kotlin.math.abs(it - timeMs) } ?: return null
        return if (kotlin.math.abs(nearest - timeMs) <= TRANSLATION_TOLERANCE_MS) transMap[nearest] else null
    }

    private fun parseLrcLyrics(lyricText: String, transText: String?): List<LyricLine> {
        val transMap = parseTranslations(transText)
        val headerOffsetMs = extractHeaderOffsetMs(lyricText)
        data class LrcEvent(val timeMs: Long, val text: String)
        val events = mutableListOf<LrcEvent>()

        for (line in lyricText.lines()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue

            val matches = LRC_TIME_REGEX.findAll(trimmed).toList()
            if (matches.isEmpty()) continue

            var text = trimmed.replace(LRC_TIME_REGEX, "").trim()
            text = text.replace(QRC_TAG_REGEX, "").trim()

            for (match in matches) {
                val min = match.groupValues[1].toLong()
                val sec = match.groupValues[2].toLong()
                val msStr = match.groupValues[3]
                val ms = if (msStr.isNotEmpty()) {
                    msStr.padEnd(3, '0').substring(0, 3).toLong()
                } else 0L
                val timeMs = shiftByHeaderOffset(min * 60000 + sec * 1000 + ms, headerOffsetMs)
                events.add(LrcEvent(timeMs = timeMs, text = text))
            }
        }
        events.sortBy { it.timeMs }

        // 保留空白时间戳行作为上一句的显式结束标记，使纯 LRC 间奏也能触发三点呼吸等待球
        val result = mutableListOf<LyricLine>()
        for (idx in events.indices) {
            val ev = events[idx]
            if (ev.text.isEmpty()) {
                if (result.isNotEmpty()) {
                    val prev = result.last()
                    if (prev.endTimeMs <= prev.timeMs && ev.timeMs > prev.timeMs) {
                        result[result.lastIndex] = prev.copy(endTimeMs = ev.timeMs)
                    }
                }
                continue
            }
            result.add(
                LyricLine(
                    timeMs = ev.timeMs,
                    text = ev.text,
                    trans = getNearestTrans(ev.timeMs, transMap),
                )
            )
        }
        return result
    }

    private fun parseTranslations(transText: String?): Map<Long, String> {
        if (transText.isNullOrBlank()) return emptyMap()
        val result = mutableMapOf<Long, String>()
        val qrcLineRegex = Regex("""^\[(\d+),(\d+)\](.*)$""")
        val lrcTimeRegex = LRC_TIME_REGEX

        for (line in transText.lines()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue

            // Try QRC format
            val qrcMatch = qrcLineRegex.find(trimmed)
            if (qrcMatch != null) {
                val timeMs = qrcMatch.groupValues[1].toLong()
                val text = qrcMatch.groupValues[3].replace(QRC_TAG_REGEX, "").trim()
                if (text.isNotEmpty() && !isInvalidTranslation(text)) result[timeMs] = text
                continue
            }

            // Try multi-timestamp LRC format
            val matches = lrcTimeRegex.findAll(trimmed).toList()
            if (matches.isNotEmpty()) {
                var text = trimmed.replace(lrcTimeRegex, "").trim()
                text = text.replace(QRC_TAG_REGEX, "").trim() // Remove QRC tags
                if (text.isNotEmpty() && !isInvalidTranslation(text)) {
                    for (match in matches) {
                        val min = match.groupValues[1].toLong()
                        val sec = match.groupValues[2].toLong()
                        val msStr = match.groupValues[3]
                        val ms = if (msStr.isNotEmpty()) {
                            msStr.padEnd(3, '0').substring(0, 3).toLong()
                        } else 0L
                        val timeMs = min * 60000 + sec * 1000 + ms
                        result[timeMs] = text
                    }
                }
            }
        }
        return result
    }

    /** Determine if the translation text is meaningless (e.g. //, copyright notices, etc.) */
    private fun isInvalidTranslation(text: String): Boolean {
        val trimmed = text.trim()
        // "//" means no translation for this line
        if (trimmed == "//") return true
        // QQ Music copyright notice line
        if (trimmed.contains("QQ音乐享有本翻译作品的著作权")) return true
        // Pure punctuation or symbols
        if (trimmed.all { it in setOf('/', '-', ' ', '.', ',', '!', '?', '…') }) return true
        return false
    }
}
