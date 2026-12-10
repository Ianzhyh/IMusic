package com.ianmusica.android.network

import android.util.Log
import com.ianmusica.android.domain.AiDictEntry
import com.ianmusica.android.domain.LyricEnhanceRepository
import com.ianmusica.android.domain.MultiStyleTranslation
import com.ianmusica.android.domain.SingingAnnotation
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
            val data = request("GetSingingAnnotationsInfo") { put("songID", songId) }
            parseAnnotations(data)
        }

    override suspend fun hasAiDict(songId: Int): Boolean = withContext(Dispatchers.IO) {
        if (songId <= 0) return@withContext false
        val data = request("IsAIDictExists") { put("songID", songId) }
        // 上游可能返回 exists / is_exists / 数字 0/1，逐个兜底。
        when {
            data.has("exists") -> data.optBoolean("exists")
            data.has("is_exists") -> data.optBoolean("is_exists")
            data.has("isExists") -> data.optBoolean("isExists")
            else -> data.optInt("result", data.optInt("code", 0)) != 0
        }
    }

    override suspend fun getAiDict(songId: Int): List<AiDictEntry> = withContext(Dispatchers.IO) {
        if (songId <= 0) return@withContext emptyList()
        val data = request("GetAIDictInfo") { put("songID", songId) }
        parseAiDict(data)
    }

    private suspend fun request(method: String, param: JSONObject.() -> Unit): JSONObject {
        val payload = JSONObject().apply {
            put("comm", jsonParser.buildCommJson())
            put("req_0", musicuClient.module(MODULE, method, param))
        }
        return runCatching {
            musicuClient.postForData(payload, "req_0", MusicuClient.Channel.SIGNED, MusicuClient.TimeoutTier.READ)
        }.onFailure { Log.w(TAG, "$method 获取失败", it) }.getOrDefault(JSONObject())
    }

    // ==================== 纯解析（可单测） ====================

    /** 解析多风格翻译；兼容 `styles` / `trans` / `vecTrans` 三种容器。 */
    internal fun parseMultiStyle(data: JSONObject?): List<MultiStyleTranslation> {
        if (data == null) return emptyList()
        val array = data.optJSONArray("styles")
            ?: data.optJSONArray("trans")
            ?: data.optJSONArray("vecTrans")
            ?: data.optJSONArray("list")
            ?: return emptyList()
        val out = ArrayList<MultiStyleTranslation>(array.length())
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val styleId = firstNonBlank(item, "style", "style_id", "id", "type")
            val lyricText = firstNonBlank(item, "lyric", "lyrics", "text", "content", "trans")
            if (styleId.isEmpty() && lyricText.isEmpty()) continue
            out.add(
                MultiStyleTranslation(
                    styleId = styleId,
                    styleName = firstNonBlank(item, "style_name", "name", "title", "desc"),
                    lyricText = lyricText,
                ),
            )
        }
        return out
    }

    /** 解析助唱标注；兼容 `annotations` / `list` / `sings`。 */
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

    /** 解析 AI 词典；兼容 `dict` / `words` / `list`。 */
    internal fun parseAiDict(data: JSONObject?): List<AiDictEntry> {
        if (data == null) return emptyList()
        val array = data.optJSONArray("dict")
            ?: data.optJSONArray("words")
            ?: data.optJSONArray("list")
            ?: data.optJSONArray("vecDict")
            ?: return emptyList()
        val out = ArrayList<AiDictEntry>(array.length())
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val word = firstNonBlank(item, "word", "key", "text", "title")
            if (word.isEmpty()) continue
            out.add(
                AiDictEntry(
                    word = word,
                    meaning = firstNonBlank(item, "meaning", "value", "desc", "explanation"),
                    startMs = firstLong(item, "start_time", "startTime", "time", "start"),
                ),
            )
        }
        return out
    }

    private fun firstNonBlank(raw: JSONObject, vararg keys: String): String {
        for (key in keys) {
            val value = raw.optString(key, "")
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
        parseMultiStyle(JSONObject().put("styles", array))
}
