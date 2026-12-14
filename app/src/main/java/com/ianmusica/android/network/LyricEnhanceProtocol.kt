package com.ianmusica.android.network

import android.util.Log
import com.ianmusica.android.domain.AiDictEntry
import com.ianmusica.android.domain.LyricEnhanceRepository
import com.ianmusica.android.domain.MultiStyleTranslation
import com.ianmusica.android.domain.SingingAnnotation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 歌词增强协议（多风格翻译 / 助唱标注 / AI 歌词词典）。
 *
 * 对照 `qqmusic_api/modules/lyric.py`，四个接口都在 `music.musichallSong.PlayLyricInfo`：
 * - `BatchGetMultiStyleTransLyric`
 * - `GetSingingAnnotationsInfo`
 * - `IsAIDictExists`
 * - `GetAIDictInfo`
 *
 * 这些数据是 QQ 音乐独有的（普通 LRC / QRC 里没有），之前完全没有接入。
 */
@Singleton
class LyricEnhanceProtocol @Inject constructor(
    private val musicuClient: MusicuClient,
    private val jsonParser: QQMusicJsonParser,
) : LyricEnhanceRepository {

    companion object {
        private const val TAG = "LyricEnhance"
        private const val MODULE = "music.musichallSong.PlayLyricInfo"
        private val TIMESTAMP_REGEX = Regex("""^(\d{1,2}):(\d{2})(?:\.(\d{1,3}))?$""")
    }

    override suspend fun getMultiStyleTranslations(songId: Int): List<MultiStyleTranslation> =
        withContext(Dispatchers.IO) {
            if (songId <= 0) return@withContext emptyList()
            val data = request("BatchGetMultiStyleTransLyric") { put("songID", songId) }
            parseMultiStyle(data)
        }

    override suspend fun getSingingAnnotations(songId: Int): List<SingingAnnotation> =
        withContext(Dispatchers.IO) {
            if (songId <= 0) return@withContext emptyList()
            // 对齐 QQMusicApi/modules/lyric.py:80-86：必传 needNum=false
            val data = request("GetSingingAnnotationsInfo") {
                put("songID", songId)
                put("needNum", false)
            }
            parseAnnotations(data)
        }

    /** 探测歌曲是否具备助唱标注（上游 `GetSingingAnnotationsInfo` 真实返回布尔 `hasSingingAnnotationsLyric`）。 */
    suspend fun hasSingingAnnotations(songId: Int): Boolean = withContext(Dispatchers.IO) {
        if (songId <= 0) return@withContext false
        val data = request("GetSingingAnnotationsInfo") {
            put("songID", songId)
            put("needNum", false)
        }
        parseHasSingingAnnotations(data)
    }

    override suspend fun hasAiDict(songId: Int): Boolean = withContext(Dispatchers.IO) {
        if (songId <= 0) return@withContext false
        val data = request("IsAIDictExists") { put("songID", songId) }
        parseHasAiDict(data)
    }

    override suspend fun getAiDict(songId: Int): List<AiDictEntry> = withContext(Dispatchers.IO) {
        if (songId <= 0) return@withContext emptyList()
        val data = request("GetAIDictInfo") { put("songID", songId) }
        parseAiDict(data)
    }

    private suspend fun request(method: String, param: JSONObject.() -> Unit): JSONObject {
        val payload = JSONObject().apply {
            // 歌词增强接口属于 QQ 音乐客户端能力，优先使用 Android 公参（ct=11）
            put("comm", jsonParser.buildAndroidCommJson())
            put("req_0", musicuClient.module(MODULE, method, param))
        }
        return try {
            musicuClient.postForData(payload, "req_0", MusicuClient.Channel.SIGNED, MusicuClient.TimeoutTier.READ)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "$method 获取失败", e)
            JSONObject()
        }
    }

    // ==================== 纯解析（可单测） ====================

    /** 探测是否存在 AI 歌词词典；严禁把错误码 `code != 0` 误判为 true。 */
    internal fun parseHasAiDict(data: JSONObject?): Boolean {
        if (data == null) return false
        return when {
            data.has("exists") -> optTruthy(data, "exists")
            data.has("is_exists") -> optTruthy(data, "is_exists")
            data.has("isExists") -> optTruthy(data, "isExists")
            else -> false
        }
    }

    /** 解析助唱标注存在标志（对齐 `GetSingingAnnotationsInfoResponse.hasSingingAnnotationsLyric`）。 */
    internal fun parseHasSingingAnnotations(data: JSONObject?): Boolean {
        if (data == null) return false
        return when {
            data.has("hasSingingAnnotationsLyric") -> optTruthy(data, "hasSingingAnnotationsLyric")
            data.has("has_singing_annotations_lyric") -> optTruthy(data, "has_singing_annotations_lyric")
            else -> false
        }
    }

    /**
     * 解析多风格翻译（对齐 `BatchGetMultiStyleTransLyricResponse`：`lyrics[]` + `style`/`styleName`/`lyric`）。
     * 上游 `lyric` 可能是 QRC Triple-DES 十六进制密文，自动解密后再交付 UI/解析器。
     */
    internal fun parseMultiStyle(
        data: JSONObject?,
        decryptor: (String) -> String = ::maybeDecryptQrc,
    ): List<MultiStyleTranslation> {
        if (data == null) return emptyList()
        val array = data.optJSONArray("lyrics")
            ?: data.optJSONArray("styles")
            ?: data.optJSONArray("trans")
            ?: data.optJSONArray("vecTrans")
            ?: data.optJSONArray("list")
            ?: return emptyList()
        val out = ArrayList<MultiStyleTranslation>(array.length())
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val styleId = firstNonBlank(item, "style", "style_id", "id", "type")
            val rawLyric = firstNonBlank(item, "lyric", "lyrics", "text", "content", "trans")
            val lyricText = if (rawLyric.isNotEmpty()) decryptor(rawLyric) else ""
            if (styleId.isEmpty() && lyricText.isEmpty()) continue
            val styleName = firstNonBlank(item, "styleName", "style_name", "name", "title", "desc")
                .ifBlank { styleId }
            out.add(
                MultiStyleTranslation(
                    styleId = styleId.ifBlank { styleName },
                    styleName = styleName,
                    lyricText = lyricText,
                ),
            )
        }
        return out
    }

    /** 解析助唱标注列表（若服务端直接返回数组）。 */
    internal fun parseAnnotations(data: JSONObject?): List<SingingAnnotation> {
        if (data == null) return emptyList()
        val array = data.optJSONArray("annotations")
            ?: data.optJSONArray("list")
            ?: data.optJSONArray("sings")
            ?: data.optJSONArray("vecAnnotation")
            ?: return emptyList()
        val out = ArrayList<SingingAnnotation>(array.length())
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val singer = firstNonBlank(item, "singer", "singer_name", "name", "nick")
            val annotation = firstNonBlank(item, "annotation", "type", "tag", "desc")
            val startMs = firstLong(item, "start_time", "startTime", "time", "start", "begin")
            if (singer.isEmpty() && annotation.isEmpty()) continue
            out.add(SingingAnnotation(startMs = startMs, singerName = singer, annotation = annotation))
        }
        return out
    }

    /** 解析 AI 歌词词典（对齐 `GetAIDictResponse`：`dictList[]` + `phrase`/`explain`/`lyric_timestamp`）。 */
    internal fun parseAiDict(data: JSONObject?): List<AiDictEntry> {
        if (data == null) return emptyList()
        val array = data.optJSONArray("dictList")
            ?: data.optJSONArray("dict_list")
            ?: data.optJSONArray("dict")
            ?: data.optJSONArray("words")
            ?: data.optJSONArray("list")
            ?: data.optJSONArray("vecDict")
            ?: return emptyList()
        val out = ArrayList<AiDictEntry>(array.length())
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val word = firstNonBlank(item, "phrase", "word", "key", "text", "title")
            if (word.isEmpty()) continue
            val startMs = parseTimestampMs(item.optString("lyric_timestamp", ""))
                .takeIf { it > 0L }
                ?: firstLong(item, "start_time", "startTime", "time", "start")
            out.add(
                AiDictEntry(
                    word = word,
                    meaning = firstNonBlank(item, "explain", "meaning", "value", "desc", "explanation"),
                    startMs = startMs,
                ),
            )
        }
        return out
    }

    private fun maybeDecryptQrc(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.length >= 16 && trimmed.length % 2 == 0 && trimmed.all {
                it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F'
            }
        ) {
            return runCatching { QrcDecryptor.decrypt(trimmed) }
                .getOrDefault(raw)
        }
        return raw
    }

    private fun parseTimestampMs(raw: String): Long {
        val trimmed = raw.trim().removePrefix("[").removeSuffix("]")
        if (trimmed.isEmpty()) return 0L
        trimmed.toLongOrNull()?.let { return it }
        val match = TIMESTAMP_REGEX.find(trimmed) ?: return 0L
        val min = match.groupValues[1].toLongOrNull() ?: return 0L
        val sec = match.groupValues[2].toLongOrNull() ?: return 0L
        val frac = match.groupValues[3]
        val ms = when (frac.length) {
            0 -> 0L
            1 -> (frac.toLongOrNull() ?: 0L) * 100L
            2 -> (frac.toLongOrNull() ?: 0L) * 10L
            else -> frac.take(3).toLongOrNull() ?: 0L
        }
        return (min * 60L + sec) * 1000L + ms
    }

    private fun optTruthy(raw: JSONObject, key: String): Boolean {
        val v = raw.opt(key)
        return when (v) {
            is Boolean -> v
            is Number -> v.toInt() != 0
            is String -> v == "1" || v.equals("true", ignoreCase = true)
            else -> false
        }
    }

    private fun firstNonBlank(raw: JSONObject, vararg keys: String): String {
        for (key in keys) {
            if (!raw.has(key) || raw.isNull(key)) continue
            val value = raw.opt(key)?.toString().orEmpty()
            if (value.isNotBlank()) return value
        }
        return ""
    }

    private fun firstLong(raw: JSONObject, vararg keys: String): Long {
        for (key in keys) {
            if (raw.has(key)) {
                val value = raw.optLong(key, 0L)
                if (value != 0L) return value
            }
        }
        return 0L
    }

    /** 供单测直接构造数组输入的小工具。 */
    internal fun parseMultiStyleFromArray(array: JSONArray): List<MultiStyleTranslation> =
        parseMultiStyle(JSONObject().put("lyrics", array))
}
