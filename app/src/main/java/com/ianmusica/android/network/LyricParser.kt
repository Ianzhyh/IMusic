package com.ianmusica.android.network

import com.ianmusica.android.domain.LyricLine
import com.ianmusica.android.domain.LyricChar
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LyricParser @Inject constructor() {
    companion object {
        private const val TRANSLATION_TOLERANCE_MS = 2000L
        private const val ROMA_LINE_TOLERANCE_MS = 1500L
        private const val ROMA_SYLLABLE_TOLERANCE_MS = 45L
        private const val MAX_HEADER_OFFSET_MS = 300_000L
        private val TIME_TAG_REGEX = Regex("""^\[\d+,\d+\].*""")
        private val QRC_LINE_REGEX = Regex("""^\[(\d+),(\d+)\](.*)$""")
        private val META_CHECK_REGEX = Regex("""^\[\w+:.+\]$""")
        private val OFFSET_TAG_REGEX = Regex("""^\s*\[\s*offset\s*:\s*([+-]?\d+)\s*]\s*$""", RegexOption.IGNORE_CASE)
        private val LRC_TIME_REGEX = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")
        private val QRC_TAG_REGEX = Regex("""\((\d+),(\d+)\)""")
        private val LYRIC_NODE_REGEX = Regex("""<Lyric_\d+\b[\s\S]*?(?:/>|</Lyric_\d+>)""")
        private val TRAILING_XML_ATTR_REGEX = Regex(
            """\s+(?:Lyric[A-Za-z0-9_]*|SaveTime|SongName|Singer|Type|Version)="[^"]*"\s*$"""
        )
        private val BASE64_LIKELY_REGEX = Regex("""^[A-Za-z0-9+/=\r\n]+$""")
        private val PUNCT_ONLY_REGEX = Regex("""^[\p{P}\p{S}\s]+$""")
        private val DUET_TOGGLE_PREFIXES = setOf("男", "女", "m", "f", "male", "female", "boy", "girl", "合唱", "合")
        private val DUET_RESET_PREFIXES = setOf("合", "合唱", "all", "duet")
        private val INVALID_TRANS_CHARS = setOf('/', '-', ' ', '.', ',', '!', '?', '…')
    }

    /** 预排序原始数组翻译查找表：O(M log M) 构表一次，单次查询 O(log M) 零装箱零临时集合分配。 */
    private class TranslationLookup(map: Map<Long, String>) {
        private val keys: LongArray
        private val values: Array<String>

        init {
            if (map.isEmpty()) {
                keys = LongArray(0)
                values = emptyArray()
            } else {
                val entries = map.entries.sortedBy { it.key }
                keys = LongArray(entries.size) { entries[it].key }
                values = Array(entries.size) { entries[it].value }
            }
        }

        val isEmpty: Boolean get() = keys.isEmpty()

        fun findNearest(timeMs: Long): String? {
            if (keys.isEmpty()) return null
            val pos = java.util.Arrays.binarySearch(keys, timeMs)
            if (pos >= 0) return values[pos]
            val ins = -(pos + 1)
            var bestIdx = -1
            var bestDiff = Long.MAX_VALUE
            if (ins > 0) {
                val diff = kotlin.math.abs(timeMs - keys[ins - 1])
                if (diff < bestDiff) {
                    bestDiff = diff
                    bestIdx = ins - 1
                }
            }
            if (ins < keys.size) {
                val diff = kotlin.math.abs(keys[ins] - timeMs)
                if (diff < bestDiff) {
                    bestDiff = diff
                    bestIdx = ins
                }
            }
            return if (bestIdx >= 0 && bestDiff <= TRANSLATION_TOLERANCE_MS) values[bestIdx] else null
        }

        companion object {
            val EMPTY = TranslationLookup(emptyMap())
        }
    }

    private data class RomaSyllable(
        val text: String,
        val startMs: Long,
        val durationMs: Long,
    )

    private data class ParsedRomaLine(
        val timeMs: Long,
        val fullText: String,
        val syllables: List<RomaSyllable> = emptyList(),
    )

    /**
     * Parse raw lyric data from QQ Music API into structured LyricLine list.
     *
     * @param qrcRaw   raw qrc field from API (may be encrypted)
     * @param lyricRaw raw lyric field from API (may be encrypted)
     * @param transRaw raw trans field from API (may be encrypted)
     * @param romaRaw  raw roma field from API (Cantonese Jyutping / Japanese Romaji / Korean romanization)
     * @return parsed lyric lines, or empty list if no data
     */
    fun parse(
        qrcRaw: String?,
        lyricRaw: String?,
        transRaw: String?,
        romaRaw: String? = null,
    ): List<LyricLine> {
        val transText = transRaw?.takeIf { it.isNotBlank() }?.let { decodePayloadText(it) }
        val transLookup = if (transText.isNullOrBlank()) {
            TranslationLookup.EMPTY
        } else {
            TranslationLookup(parseTranslations(transText))
        }
        val romaText = romaRaw?.takeIf { it.isNotBlank() }?.let { decodePayloadText(it) }
        val romaLines = parseRomaLines(romaText)
        val qrcLines = if (!qrcRaw.isNullOrBlank()) {
            parseAuto(decodePayloadText(qrcRaw), transLookup, romaLines)
        } else {
            emptyList()
        }
        val lrcLines = if (!lyricRaw.isNullOrBlank()) {
            parseAuto(decodePayloadText(lyricRaw), transLookup, romaLines)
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

    private fun parseAuto(
        content: String,
        transLookup: TranslationLookup,
        romaLines: List<ParsedRomaLine>,
    ): List<LyricLine> {
        if (content.isBlank()) return emptyList()
        val qrcLines = parseQrcLyrics(content, transLookup, romaLines)
        if (qrcLines.isNotEmpty() && qrcLines.any { !it.chars.isNullOrEmpty() }) {
            return qrcLines
        }
        val lrcLines = parseLrcLyrics(content, transLookup, romaLines)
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
        val transLookup = TranslationLookup(parseTranslations(content))
        if (transLookup.isEmpty) return baseLines
        return baseLines.map { line ->
            line.copy(trans = transLookup.findNearest(line.timeMs) ?: line.trans)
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
        return prefix in DUET_TOGGLE_PREFIXES
    }

    private fun isDuetResetMarker(lineText: String): Boolean {
        val trimmed = lineText.trim()
        val colonIdx = trimmed.indexOfFirst { it == '：' || it == ':' }
        if (colonIdx <= 0 || colonIdx > 6) return false
        val prefix = trimmed.substring(0, colonIdx).trim().lowercase()
        return prefix in DUET_RESET_PREFIXES
    }

    private fun parseQrcLyrics(
        qrcText: String,
        transLookup: TranslationLookup,
        romaLines: List<ParsedRomaLine>,
    ): List<LyricLine> {
        val headerOffsetMs = extractHeaderOffsetMs(qrcText)
        val result = mutableListOf<LyricLine>()
        val lineRegex = QRC_LINE_REGEX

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
            var rawLineStartMs = match.groupValues[1].toLongOrNull() ?: continue
            val lineDurationMs = match.groupValues[2].toLongOrNull() ?: 0L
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

            val matchedRoma = findNearestRomaLine(effectiveStart, romaLines)
            val alignedChars = if (chars.isNotEmpty() && matchedRoma != null && matchedRoma.syllables.isNotEmpty()) {
                attachRomaToChars(chars, matchedRoma.syllables)
            } else {
                chars
            }

            result.add(
                LyricLine(
                    timeMs = effectiveStart,
                    text = text,
                    chars = alignedChars.ifEmpty { null },
                    trans = transLookup.findNearest(effectiveStart),
                    roma = matchedRoma?.fullText?.takeIf { it.isNotBlank() },
                    endTimeMs = effectiveEnd,
                    isRightAligned = currentRightAligned,
                )
            )
        }
        return result
    }

    private fun parseLrcLyrics(
        lyricText: String,
        transLookup: TranslationLookup,
        romaLines: List<ParsedRomaLine>,
    ): List<LyricLine> {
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
                val min = match.groupValues[1].toLongOrNull() ?: continue
                val sec = match.groupValues[2].toLongOrNull() ?: continue
                val msStr = match.groupValues[3]
                val ms = if (msStr.isNotEmpty()) {
                    msStr.padEnd(3, '0').substring(0, 3).toLongOrNull() ?: 0L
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
                    trans = transLookup.findNearest(ev.timeMs),
                    roma = findNearestRomaLine(ev.timeMs, romaLines)?.fullText?.takeIf { it.isNotBlank() },
                )
            )
        }
        return result
    }

    private fun parseTranslations(transText: String?): Map<Long, String> {
        if (transText.isNullOrBlank()) return emptyMap()
        val result = mutableMapOf<Long, String>()
        val qrcLineRegex = QRC_LINE_REGEX
        val lrcTimeRegex = LRC_TIME_REGEX

        for (line in transText.lines()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue

            // Try QRC format
            val qrcMatch = qrcLineRegex.find(trimmed)
            if (qrcMatch != null) {
                val timeMs = qrcMatch.groupValues[1].toLongOrNull() ?: continue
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
                        val min = match.groupValues[1].toLongOrNull() ?: continue
                        val sec = match.groupValues[2].toLongOrNull() ?: continue
                        val msStr = match.groupValues[3]
                        val ms = if (msStr.isNotEmpty()) {
                            msStr.padEnd(3, '0').substring(0, 3).toLongOrNull() ?: 0L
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
        if (trimmed.all { it in INVALID_TRANS_CHARS }) return true
        return false
    }

    /** 过滤 QQ 音乐音译/注音通道中的 AI 免责声明头与空白占位行。 */
    private fun isInvalidRoma(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || isInvalidTranslation(trimmed)) return true
        val compact = trimmed.replace(" ", "").lowercase()
        if (compact.contains("音译标注由") || compact.contains("由ai工具生产") || compact.contains("音译歌词由")) {
            return true
        }
        return false
    }

    /**
     * 解析 QQ 音乐 `roma` 音译/粤语注音通道（同时兼容 QRC 逐字音译与 LRC 逐行音译）。
     */
    private fun parseRomaLines(romaText: String?): List<ParsedRomaLine> {
        if (romaText.isNullOrBlank()) return emptyList()
        val headerOffsetMs = extractHeaderOffsetMs(romaText)
        val qrcLineRegex = QRC_LINE_REGEX
        val out = mutableListOf<ParsedRomaLine>()

        for (rawLine in romaText.lines()) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) continue
            if (trimmed.startsWith("[") && !trimmed.matches(TIME_TAG_REGEX) && META_CHECK_REGEX.matches(trimmed)) {
                continue
            }

            val qrcMatch = qrcLineRegex.find(trimmed)
            if (qrcMatch != null) {
                val rawLineStartMs = qrcMatch.groupValues[1].toLongOrNull() ?: continue
                val content = qrcMatch.groupValues[3]
                val tagMatches = QRC_TAG_REGEX.findAll(content).toList()
                val rawTokens = mutableListOf<RomaSyllable>()
                if (tagMatches.isEmpty()) {
                    val plain = content.replace(QRC_TAG_REGEX, "").trim()
                    if (!isInvalidRoma(plain)) {
                        out.add(ParsedRomaLine(shiftByHeaderOffset(rawLineStartMs, headerOffsetMs), plain))
                    }
                    continue
                }
                var cursor = 0
                for (tag in tagMatches) {
                    val seg = content.substring(cursor, tag.range.first).trim()
                    val tStart = tag.groupValues[1].toLongOrNull() ?: rawLineStartMs
                    val tDur = tag.groupValues[2].toLongOrNull() ?: 0L
                    cursor = tag.range.last + 1
                    if (seg.isNotEmpty()) {
                        rawTokens.add(RomaSyllable(seg, tStart, tDur.coerceAtLeast(0L)))
                    }
                }
                if (rawTokens.isEmpty()) continue
                val useAbsoluteTime = rawLineStartMs == 0L ||
                    rawTokens.first().startMs >= rawLineStartMs ||
                    (rawTokens.last().startMs >= rawLineStartMs && rawTokens.first().startMs > rawLineStartMs / 2L)
                val syllables = rawTokens.map { tok ->
                    val absStart = if (useAbsoluteTime) tok.startMs else rawLineStartMs + tok.startMs
                    RomaSyllable(
                        text = tok.text,
                        startMs = shiftByHeaderOffset(absStart, headerOffsetMs),
                        durationMs = tok.durationMs,
                    )
                }
                val fullText = syllables.joinToString(" ") { it.text }.trim()
                if (isInvalidRoma(fullText)) continue
                val lineStart = minOf(
                    shiftByHeaderOffset(rawLineStartMs, headerOffsetMs),
                    syllables.first().startMs,
                )
                out.add(ParsedRomaLine(lineStart, fullText, syllables))
                continue
            }

            val lrcMatches = LRC_TIME_REGEX.findAll(trimmed).toList()
            if (lrcMatches.isNotEmpty()) {
                val text = trimmed.replace(LRC_TIME_REGEX, "").replace(QRC_TAG_REGEX, "").trim()
                if (isInvalidRoma(text)) continue
                for (m in lrcMatches) {
                    val min = m.groupValues[1].toLongOrNull() ?: continue
                    val sec = m.groupValues[2].toLongOrNull() ?: continue
                    val msStr = m.groupValues[3]
                    val ms = if (msStr.isNotEmpty()) {
                        msStr.padEnd(3, '0').substring(0, 3).toLongOrNull() ?: 0L
                    } else 0L
                    val timeMs = shiftByHeaderOffset(min * 60_000L + sec * 1_000L + ms, headerOffsetMs)
                    out.add(ParsedRomaLine(timeMs, text))
                }
            }
        }
        return out.sortedBy { it.timeMs }
    }

    private fun findNearestRomaLine(timeMs: Long, romaLines: List<ParsedRomaLine>): ParsedRomaLine? {
        if (romaLines.isEmpty()) return null
        val idx = romaLines.binarySearch { it.timeMs.compareTo(timeMs) }
            .let { if (it < 0) -(it + 1) else it }
        val candidates = ArrayList<ParsedRomaLine>(2)
        if (idx > 0) candidates.add(romaLines[idx - 1])
        if (idx < romaLines.size) candidates.add(romaLines[idx])
        val nearest = candidates.minByOrNull { kotlin.math.abs(it.timeMs - timeMs) } ?: return null
        return if (kotlin.math.abs(nearest.timeMs - timeMs) <= ROMA_LINE_TOLERANCE_MS) nearest else null
    }

    /**
     * 将逐字音译（如粤语 `zong(28833,193)` 或日语 `yu(1547,223) me(1771,152)`）精确归属到
     * 对应的主歌词音节：每个音译 token 仅归属唯一最佳主音节，杜绝边界重复；
     * 若主歌词汉字对应多音拍（如日语 `夢` ← `yu` + `me`），自动按顺序拼合为 `yume`。
     */
    private fun attachRomaToChars(
        chars: List<LyricChar>,
        romaSyllables: List<RomaSyllable>,
    ): List<LyricChar> {
        if (chars.isEmpty() || romaSyllables.isEmpty()) return chars
        val eligibleIndices = chars.indices.filter { idx ->
            val t = chars[idx].text.trim()
            t.isNotEmpty() && !PUNCT_ONLY_REGEX.matches(t)
        }
        if (eligibleIndices.isEmpty()) return chars

        // 双方均按时间戳递增，采用单调双指针滑窗把 O(R × C) 压降至 O(R + C)
        val buckets = HashMap<Int, MutableList<String>>(eligibleIndices.size)
        var leftPtr = 0
        val eligCount = eligibleIndices.size
        for (roma in romaSyllables) {
            val token = roma.text.trim()
            if (token.isEmpty()) continue
            val romaMid = roma.startMs + (roma.durationMs / 2L)
            val windowMin = minOf(roma.startMs, romaMid) - ROMA_SYLLABLE_TOLERANCE_MS
            val windowMax = maxOf(roma.startMs, romaMid) + ROMA_SYLLABLE_TOLERANCE_MS

            while (leftPtr < eligCount) {
                val c = chars[eligibleIndices[leftPtr]]
                val cEnd = c.startMs + c.durationMs.coerceAtLeast(1L)
                if (cEnd < windowMin) leftPtr++ else break
            }

            var bestIdx = -1
            var bestScore = Long.MAX_VALUE
            var scan = leftPtr
            while (scan < eligCount) {
                val charIdx = eligibleIndices[scan]
                val c = chars[charIdx]
                val cStart = c.startMs
                if (cStart > windowMax) break
                val cEnd = cStart + c.durationMs.coerceAtLeast(1L)
                // 1) 精确起始命中优先级最高
                if (kotlin.math.abs(roma.startMs - cStart) <= 12L) {
                    bestIdx = charIdx
                    bestScore = 0L
                    break
                }
                // 2) 音译中心落入主音节区间（兼容日语单汉字多音拍如 夢 = yu + me）
                if (romaMid in cStart..cEnd || (roma.startMs >= cStart && roma.startMs < cEnd)) {
                    val dist = kotlin.math.abs(roma.startMs - cStart)
                    if (dist < bestScore) {
                        bestScore = dist
                        bestIdx = charIdx
                    }
                    scan++
                    continue
                }
                // 3) 极小边界容差回退
                val edgeDist = minOf(
                    kotlin.math.abs(roma.startMs - cStart),
                    kotlin.math.abs(romaMid - (cStart + cEnd) / 2L),
                )
                if (edgeDist <= ROMA_SYLLABLE_TOLERANCE_MS && edgeDist + 10_000L < bestScore) {
                    bestScore = edgeDist + 10_000L
                    bestIdx = charIdx
                }
                scan++
            }
            if (bestIdx >= 0) {
                buckets.getOrPut(bestIdx) { mutableListOf() }.add(token)
            }
        }

        // 若时间戳整体存在偏移导致未对齐，但有效字数与音译音节数精确相等，按序 1:1 兜底对齐
        if (buckets.isEmpty() && eligibleIndices.size == romaSyllables.size) {
            eligibleIndices.forEachIndexed { pos, charIdx ->
                val token = romaSyllables[pos].text.trim()
                if (token.isNotEmpty()) {
                    buckets[charIdx] = mutableListOf(token)
                }
            }
        }

        if (buckets.isEmpty()) return chars
        return chars.mapIndexed { idx, c ->
            val tokens = buckets[idx]
            if (tokens.isNullOrEmpty()) {
                c
            } else {
                val merged = if (tokens.size == 1) tokens[0] else tokens.joinToString("")
                val cleanChar = c.text.trim()
                if (merged.equals(cleanChar, ignoreCase = true)) {
                    c
                } else {
                    c.copy(phonetic = merged)
                }
            }
        }
    }
}
