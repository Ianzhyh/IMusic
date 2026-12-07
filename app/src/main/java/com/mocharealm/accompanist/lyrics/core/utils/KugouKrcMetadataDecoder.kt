package com.mocharealm.accompanist.lyrics.core.utils

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject

/**
 * 酷狗 KRC 语言头里的翻译 / 罗马音元数据解码。
 *
 * 上游用 `kotlinx.serialization.json` + `kotlin.io.encoding.Base64`（后者是 Kotlin 2.2 的实验 API）。
 * 本项目锁定 Kotlin 2.0.21 且不引 kotlinx-serialization，因此改为
 * `android.util.Base64` + `org.json` 实现，语义与上游逐行对应：
 *
 * - `type == 1` 的 `lyricContent` 是翻译行（每行由若干片段拼接）
 * - `type == 0` 的 `lyricContent` 是罗马音行（每行是音节数组，每个音节由若干片段拼接）
 *
 * 任何解析异常都回退到空结果，绝不抛出 —— 歌词元数据不该让播放崩溃。
 */
object KugouKrcMetadataDecoder {
    data class Metadata(
        val translations: List<String> = emptyList(),
        val phonetics: List<List<String>> = emptyList()
    )

    fun decode(languageHeader: String?): Metadata {
        if (languageHeader.isNullOrBlank()) return Metadata()

        val contentBase64 = languageHeader
            .substringAfter("[language:", missingDelimiterValue = "")
            .substringBeforeLast("]", missingDelimiterValue = "")
            .trim()

        if (contentBase64.isEmpty()) return Metadata()

        return try {
            val decodedBytes = Base64.decode(contentBase64, Base64.DEFAULT)
            parseJsonContent(String(decodedBytes, Charsets.UTF_8))
        } catch (e: Exception) {
            Metadata()
        }
    }

    private fun parseJsonContent(jsonStr: String): Metadata {
        return try {
            val root = JSONObject(jsonStr)
            val contentArray = root.optJSONArray("content") ?: return Metadata()

            val lyricLines = mutableListOf<String>()
            val pronLines = mutableListOf<List<String>>()

            for (i in 0 until contentArray.length()) {
                val jsonObj = contentArray.optJSONObject(i) ?: continue
                val type = if (jsonObj.has("type")) jsonObj.optInt("type", Int.MIN_VALUE) else null

                if (type == 1) {
                    val allRows = jsonObj.optJSONArray("lyricContent") ?: continue
                    for (r in 0 until allRows.length()) {
                        val row = allRows.optJSONArray(r) ?: continue
                        lyricLines.add(buildString {
                            for (p in 0 until row.length()) {
                                append(row.optString(p, ""))
                            }
                        })
                    }
                } else if (type == 0) {
                    val allRows = jsonObj.optJSONArray("lyricContent") ?: continue
                    for (r in 0 until allRows.length()) {
                        val row = allRows.optJSONArray(r) ?: continue
                        pronLines.add(buildList {
                            for (s in 0 until row.length()) {
                                val syllableParts = row.optJSONArray(s) ?: continue
                                add(buildString {
                                    for (p in 0 until syllableParts.length()) {
                                        append(syllableParts.optString(p, ""))
                                    }
                                })
                            }
                        })
                    }
                }
            }

            Metadata(translations = lyricLines, phonetics = pronLines)
        } catch (e: Exception) {
            Metadata()
        }
    }
}