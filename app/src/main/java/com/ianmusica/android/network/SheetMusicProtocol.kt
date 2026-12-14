package com.ianmusica.android.network

import android.util.Log
import com.ianmusica.android.domain.SheetMusic
import com.ianmusica.android.domain.SheetMusicAvailability
import com.ianmusica.android.domain.SheetMusicRepository
import com.ianmusica.android.domain.SheetSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 曲谱协议。
 *
 * 对照 `qqmusic_api/modules/song.py` 的 `get_sheet` / `has_sheet`：
 * - 默认来源走 `music.mir.SheetMusicSvr.GetMoreSheetMusic`；
 * - 虫虫钢琴来源（`ttype=2`）**换 module** 到 `GetChongChongSheetMusic` 且需要 zzc 签名，
 *   同时 `comm` 必须整体覆盖为 H5 公参（`platform=h5, g_tk=5381, uin=""`），
 *   否则服务端会按 App 身份拒答。
 * - 二者都可能返回 `code=10007`（"没有曲谱"），这属于正常空结果而非错误。
 */
@Singleton
class SheetMusicProtocol @Inject constructor(
    private val musicuClient: MusicuClient,
) : SheetMusicRepository {

    companion object {
        private const val TAG = "SheetMusic"
        private const val MODULE = "music.mir.SheetMusicSvr"

        /** 上游「没有曲谱」的业务码，属正常空结果。 */
        private const val CODE_NO_SHEET = 10007

        /** 虫虫钢琴与曲谱通道专用的 H5 公参（对齐 `QQMusicApi/modules/song.py:524`）。 */
        internal fun h5Comm(): JSONObject = JSONObject().apply {
            put("g_tk", 5381)
            put("uin", "")
            put("format", "json")
            put("inCharset", "utf-8")
            put("outCharset", "utf-8")
            put("notice", 0)
            put("platform", "h5")
            put("needNewCode", 1)
        }
    }

    override suspend fun checkAvailability(songMid: String): SheetMusicAvailability =
        withContext(Dispatchers.IO) {
            val mid = songMid.trim()
            if (mid.isEmpty()) return@withContext SheetMusicAvailability()
            val payload = JSONObject().apply {
                put("comm", h5Comm())
                put("req_0", musicuClient.module(MODULE, "HasSheetMusic") { put("songMid", mid) })
            }
            val data = try {
                musicuClient.postForData(payload, "req_0", MusicuClient.Channel.SIGNED, MusicuClient.TimeoutTier.READ)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "HasSheetMusic 失败 mid=$mid", e)
                JSONObject()
            }
            SheetMusicAvailability(
                hasGuitar = firstBool(data, "has_guitar", "hasGuitar", "guitar"),
                hasChongChong = firstBool(data, "has_chong_chong", "hasChongChong", "chongchong"),
                hasMore = firstBool(data, "has_more", "hasMore", "more"),
            )
        }

    override suspend fun getSheets(songMid: String, sources: Set<Int>): List<SheetMusic> =
        withContext(Dispatchers.IO) {
            val mid = songMid.trim()
            if (mid.isEmpty() || sources.isEmpty()) return@withContext emptyList()

            // 并发拉取多个曲谱来源，再按排序后的来源优先级去重合并（兼顾速度与用户上传优先顺序）
            val sortedSources = sources.sorted()
            val resultsBySource = coroutineScope {
                sortedSources.map { source ->
                    async {
                        try {
                            fetchSource(mid, source)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.w(TAG, "曲谱来源 $source 获取失败 mid=$mid", e)
                            emptyList()
                        }
                    }
                }.awaitAll()
            }
            val seen = LinkedHashSet<String>()
            val merged = ArrayList<SheetMusic>()
            for (items in resultsBySource) {
                for (item in items) {
                    val key = item.scoreMid.ifEmpty { "${item.scoreName}#${item.previewUrl}" }
                    if (seen.add(key)) merged.add(item)
                }
            }
            merged
        }

    private suspend fun fetchSource(songMid: String, source: Int): List<SheetMusic> {
        val isChongChong = source == SheetSource.CHONG_CHONG
        val method = if (isChongChong) "GetChongChongSheetMusic" else "GetMoreSheetMusic"
        // 上游约定：用户上传 scoreType=-1，引擎/AI scoreType=-473，虫虫固定 scoreType=-1 + ttype=1。
        val scoreType = if (source == SheetSource.ENGINE) -473 else -1
        val payload = JSONObject().apply {
            put("comm", h5Comm())
            put(
                "req_0",
                musicuClient.module(MODULE, method) {
                    put("songMid", songMid)
                    put("begin", 0)
                    put("end", 100)
                    put("scoreType", scoreType)
                    put("ttype", if (isChongChong) 1 else source)
                },
            )
        }
        val response = try {
            musicuClient.post(payload, MusicuClient.Channel.SIGNED, MusicuClient.TimeoutTier.READ_HEAVY)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "$method 请求失败", e)
            return emptyList()
        }
        val item = response.optJSONObject("req_0") ?: return emptyList()
        val code = item.optInt("code", 0)
        if (code == CODE_NO_SHEET) return emptyList()
        if (code != 0) return emptyList()
        return parseSheets(item.optJSONObject("data"))
    }

    // ==================== 纯解析（可单测） ====================

    /** 解析曲谱列表；兼容 `result` / `list` / `sheets` 三种容器。 */
    internal fun parseSheets(data: JSONObject?): List<SheetMusic> {
        if (data == null) return emptyList()
        val array = data.optJSONArray("result")
            ?: data.optJSONArray("list")
            ?: data.optJSONArray("sheets")
            ?: data.optJSONArray("vecSheet")
            ?: return emptyList()
        val out = ArrayList<SheetMusic>(array.length())
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val scoreMid = firstNonBlank(item, "scoreMID", "score_mid", "scoreMid", "mid")
            val name = firstNonBlank(item, "scoreName", "score_name", "name", "title")
            if (scoreMid.isEmpty() && name.isEmpty()) continue
            out.add(
                SheetMusic(
                    scoreMid = scoreMid,
                    scoreName = name,
                    // 对齐 `QQMusicApi/models/song.py:305-320`：真实字段名为 strInsType / strScoreType / coverURL
                    instrumentType = firstNonBlank(item, "strInsType", "insTypeText", "ins_type_text", "instrument", "insName"),
                    scoreType = firstNonBlank(item, "strScoreType", "scoreTypeText", "score_type_text", "typeName"),
                    // 谱面图片列表（picURLs）统一升 HTTPS，避免 cleartextTrafficPermitted=false 拦截谱面加载
                    pictureUrls = stringList(item, "picURLs", "pic_urls", "picUrls").map(::upgradeHttps),
                    detailUrl = upgradeHttps(firstNonBlank(item, "url", "detailUrl", "detail_url")),
                    sheetFileUrl = upgradeHttps(firstNonBlank(item, "sheetFile", "sheet_file", "fileUrl")),
                    previewUrl = upgradeHttps(firstNonBlank(item, "coverURL", "coverUrl", "picUrl", "pic_url", "bigPic")),
                    pageCount = firstInt(item, "pageNum", "page_num", "pages", "pageCount"),
                    tonality = firstNonBlank(item, "tonality", "tone", "key"),
                    version = firstNonBlank(item, "version", "subName", "sub_name"),
                    difficulty = firstNonBlank(item, "difficulty", "level"),
                ),
            )
        }
        return out
    }

    /** 读取字符串数组字段（上游返回 JSONArray）。 */
    private fun stringList(raw: JSONObject, vararg keys: String): List<String> {
        for (key in keys) {
            val arr = raw.optJSONArray(key) ?: continue
            val out = ArrayList<String>(arr.length())
            for (i in 0 until arr.length()) {
                val v = arr.optString(i, "")
                if (v.isNotBlank()) out.add(v)
            }
            if (out.isNotEmpty()) return out
        }
        return emptyList()
    }

    private fun upgradeHttps(url: String): String =
        if (url.startsWith("http://")) "https://" + url.removePrefix("http://") else url

    private fun firstNonBlank(raw: JSONObject, vararg keys: String): String {
        for (key in keys) {
            val value = raw.optString(key, "")
            if (value.isNotBlank()) return value
        }
        return ""
    }

    private fun firstInt(raw: JSONObject, vararg keys: String): Int {
        for (key in keys) {
            if (raw.has(key)) {
                val value = raw.optInt(key, 0)
                if (value != 0) return value
            }
        }
        return 0
    }

    /**
     * 布尔字段兜底：上游有时返回 `1/0`，有时返回 `true/false`，也有返回字符串 `"1"`。
     */
    private fun firstBool(raw: JSONObject, vararg keys: String): Boolean {
        for (key in keys) {
            if (!raw.has(key)) continue
            val value = raw.opt(key)
            return when (value) {
                is Boolean -> value
                is Number -> value.toInt() != 0
                is String -> value == "1" || value.equals("true", ignoreCase = true)
                else -> false
            }
        }
        return false
    }
}
