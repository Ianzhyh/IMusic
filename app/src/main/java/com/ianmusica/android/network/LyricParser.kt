package com.ianmusica.android.network

import com.ianmusica.android.domain.LyricLine
import com.ianmusica.android.domain.LyricChar
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LyricParser @Inject constructor() {
    companion object {
        private const val TRANSLATION_TOLERANCE_MS = 2000L
        private val TIME_TAG_REGEX = Regex("""^\[\d+,\d+\].*""")
        private val META_CHECK_REGEX = Regex("""^\[\w+:.+\]$""")
        private val LRC_TIME_REGEX = Regex("""\[(\d{2,}):(\d{2})(?:\.(\d{1,3}))?]""")
        private val QRC_TAG_REGEX = Regex("""\(\d+,\d+\)""")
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
        if (!qrcRaw.isNullOrBlank()) {
            // Independent QRC field has data (encrypted string)
            val qrcText = tryDecrypt(qrcRaw)
            // Translation after decryption may be pure LRC or XML-wrapped, handle uniformly
            val transText = if (!transRaw.isNullOrBlank()) {
                val decrypted = tryDecrypt(transRaw)
                extractLyricContent(decrypted) ?: decrypted
            } else null
            return parseQrcLyrics(qrcText, transText)
        } else if (!lyricRaw.isNullOrBlank()) {
            // lyric field has data, after decryption may be XML-wrapped QRC or pure LRC
            val decrypted = tryDecrypt(lyricRaw)
            val transText = if (!transRaw.isNullOrBlank()) {
                val decryptedTrans = tryDecrypt(transRaw)
                extractLyricContent(decryptedTrans) ?: decryptedTrans
            } else null

            // Extract LyricContent from XML (decrypted QRC lyrics are usually XML-wrapped)
            val lyricContent = extractLyricContent(decrypted)
            return if (lyricContent != null) {
                parseQrcLyrics(lyricContent, transText)
            } else {
                parseLrcLyrics(decrypted, transText)
            }
        } else {
            return emptyList()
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
     * Extract LyricContent from XML-wrapped QRC lyrics
     * Decrypted format example:
     *   <?xml version="1.0" encoding="utf-8"?>
     *   <QrcInfos><LyricInfo LyricCount="1">
     *     <Lyric_1 LyricType="1" LyricContent="[0,2250]晴(0,160)天..."/>
     *   </LyricInfo></QrcInfos>
     *
     * Note: LyricContent attribute value may contain &#10; newline entities,
     * which decode to real newlines, so a simple [^"]* regex cannot match completely.
     * Use DOTALL mode and non-greedy matching for correct extraction.
     */
    private fun extractLyricContent(xml: String): String? {
        if (!xml.contains("LyricContent")) return null
        // Use DOTALL mode (. matches newlines), non-greedy match to next attribute quote
        // Match LyricContent="..." followed by space or /> (XML attribute end markers)
        val regex = Regex("""LyricContent="(.*?)"(\s|/)""", RegexOption.DOT_MATCHES_ALL)
        val match = regex.find(xml) ?: return null
        // Decode XML entities
        return match.groupValues[1]
            .replace("&apos;", "'")
            .replace("&quot;", "\"")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&#10;", "\n")
            .replace("&#13;", "\r")
            .replace("&#9;", "\t")
            .replace("&amp;", "&")   // Must be decoded last to avoid double decoding
    }

    /**
     * Parse QRC format lyrics (with per-character timing)
     * Format example:
     *   [offset:0]
     *   [12345,678]text1(100,50)text2(200,60)
     * Where [lineStartMs,lineDurationMs] is followed by text and per-character timing
     */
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

    private fun parseQrcLyrics(qrcText: String, transText: String?): List<LyricLine> {
        val transMap = parseTranslations(transText)
        val result = mutableListOf<LyricLine>()
        // Match [lineStartMs,lineDurationMs] followed by content
        val lineRegex = Regex("""^\[(\d+),(\d+)\](.*)$""")
        // Match per-character timing text(startMs,durationMs)
        val charRegex = Regex("""([^(]+?)\((\d+),(\d+)\)""")

        for (line in qrcText.lines()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue

            // Skip metadata lines like [offset:0]
            if (trimmed.startsWith("[") && !trimmed.matches(TIME_TAG_REGEX)) {
                if (META_CHECK_REGEX.matches(trimmed)) continue
            }

            val match = lineRegex.find(trimmed) ?: continue
            val lineStartMs = match.groupValues[1].toLong()
            val lineDurationMs = match.groupValues[2].toLong()
            val content = match.groupValues[3]

            // Parse per-character timing
            val chars = mutableListOf<LyricChar>()
            val textBuilder = StringBuilder()
            var pos = 0
            while (pos < content.length) {
                val remaining = content.substring(pos)
                val charMatch = charRegex.find(remaining)
                
                if (charMatch != null) {
                    if (charMatch.range.first > 0) {
                        // Plain text before the tag
                        val plainText = remaining.substring(0, charMatch.range.first)
                        textBuilder.append(plainText)
                        val lastTime = chars.lastOrNull()?.let { it.startMs + it.durationMs } ?: lineStartMs
                        chars.add(LyricChar(text = plainText, startMs = lastTime, durationMs = 0))
                        pos += charMatch.range.first
                    } else {
                        val charText = charMatch.groupValues[1]
                        val charStartMs = charMatch.groupValues[2].toLong()
                        val charDurationMs = charMatch.groupValues[3].toLong()
                        textBuilder.append(charText)
                        
                        val tokens = splitIntoTokens(charText)
                        if (tokens.size <= 1) {
                            chars.add(LyricChar(text = charText, startMs = charStartMs, durationMs = charDurationMs))
                        } else {
                            val totalLen = charText.length
                            var currentStartMs = charStartMs
                            for (token in tokens) {
                                val ratio = token.length.toFloat() / totalLen
                                val tokenDur = (charDurationMs * ratio).toLong()
                                chars.add(LyricChar(text = token, startMs = currentStartMs, durationMs = tokenDur))
                                currentStartMs += tokenDur
                            }
                        }
                        pos += charMatch.range.last + 1
                    }
                } else {
                    // Trailing plain text
                    val plainText = remaining
                    textBuilder.append(plainText)
                    if (plainText.isNotEmpty()) {
                        val lastTime = chars.lastOrNull()?.let { it.startMs + it.durationMs } ?: lineStartMs
                        chars.add(LyricChar(text = plainText, startMs = lastTime, durationMs = 0))
                    }
                    pos += plainText.length
                }
            }

            val text = textBuilder.toString().trim()
            if (text.isEmpty()) continue

            result.add(LyricLine(
                timeMs = lineStartMs,
                text = text,
                chars = chars.ifEmpty { null },
                trans = getNearestTrans(lineStartMs, transMap)
            ))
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
        val result = mutableListOf<LyricLine>()

        for (line in lyricText.lines()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue

            // Match [mm:ss.xx] or [mm:ss] format timestamps
            val matches = LRC_TIME_REGEX.findAll(trimmed).toList()
            if (matches.isEmpty()) continue

            // Extract plain text part (remove all matched timestamps and possible QRC per-character tags)
            var text = trimmed.replace(LRC_TIME_REGEX, "").trim()
            text = text.replace(QRC_TAG_REGEX, "").trim()
            if (text.isEmpty()) continue

            for (match in matches) {
                val min = match.groupValues[1].toLong()
                val sec = match.groupValues[2].toLong()
                val msStr = match.groupValues[3]
                val ms = if (msStr.isNotEmpty()) {
                    msStr.padEnd(3, '0').substring(0, 3).toLong()
                } else 0L
                val timeMs = min * 60000 + sec * 1000 + ms

                result.add(LyricLine(timeMs = timeMs, text = text, trans = getNearestTrans(timeMs, transMap)))
            }
        }
        // There may be disordered timestamps like [00:22][00:11], or multiple timestamps per line, so re-sort by time
        result.sortBy { it.timeMs }
        return result
    }

    private fun parseTranslations(transText: String?): Map<Long, String> {
        if (transText.isNullOrBlank()) return emptyMap()
        val result = mutableMapOf<Long, String>()
        val qrcLineRegex = Regex("""^\[(\d+),(\d+)\](.*)$""")
        val lrcTimeRegex = Regex("""\[(\d{2,}):(\d{2})(?:\.(\d{1,3}))?]""")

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
