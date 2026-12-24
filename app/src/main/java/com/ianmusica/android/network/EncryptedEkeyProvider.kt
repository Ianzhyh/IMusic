package com.ianmusica.android.network

import android.util.Log
import com.ianmusica.android.data.localcrypto.EncryptedTrack
import com.ianmusica.android.data.localcrypto.QmcCipher
import com.ianmusica.android.data.localcrypto.QmcFailure
import com.ianmusica.android.data.localcrypto.QmcLayout
import com.ianmusica.android.data.localcrypto.ekeyResourceNames
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

data class EkeyResult(val ekey: String?, val message: String = "", val retryable: Boolean = false)

/**
 * 用本机已登录的 QQ 音乐账号会话向官方接口换取本地加密文件的 ekey（与 QQ 音乐客户端同一条路，不需要 root）。
 * 请求文件名按 QQ 音乐 Android 客户端的规则由文件后缀推导（如 mflac2 → AIM0<mediaMid>.mflac）。
 * 密钥只在内存里缓存，不落盘、不上传。
 */
@Singleton
class EncryptedEkeyGateway @Inject constructor(
    private val transport: HttpTransport,
    private val parser: QQMusicJsonParser,
) {
    private val cache = object : LinkedHashMap<String, String>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean = size > 32
    }

    @Volatile internal var lastReason: String = ""

    suspend fun obtain(track: EncryptedTrack, layout: QmcLayout): EkeyResult {
        if (!parser.isLoggedIn()) return EkeyResult(null, "未登录 QQ 音乐账号，请先在账号页登录后重试", true)
        val mediaMid = layout.mid.ifBlank { track.mid }.trim()
        if (mediaMid.isBlank()) return EkeyResult(null, "文件里缺少歌曲资源 ID，无法请求解密密钥", false)
        val filenames = ekeyResourceNames(track, layout)
        if (filenames.isEmpty()) return EkeyResult(null, "无法根据文件信息生成密钥请求", false)
        val cacheKey = mediaMid + "|" + track.format.wireName
        synchronized(cache) { cache[cacheKey]?.let { return EkeyResult(it) } }
        Log.i("EncryptedEkey", "obtain file=${track.fileName} wire=${track.format.wireName} footer=${layout.footer} mid=$mediaMid songId=${track.songId} names=$filenames")
        return withContext(Dispatchers.IO) {
            var failure = "账号未返回该歌曲的密钥，可能当前账号没有对应音质权益"
            try {
                // 1) QQ 音乐 Android 客户端同款接口：music.vkey.GetEVkey / GetEkey（param.finfo = [{mid, filename}]）
                for (filename in filenames) {
                    Log.i("EncryptedEkey", "req GetEkey mid=$mediaMid file=$filename")
                    val response = postMusicu("GetEkey", buildGetEkeyBody(mediaMid, filename))
                    val key = extractGetEkey(response, mediaMid)
                    if (key != null) return@withContext keep(cacheKey, key)
                    val error = responseError(response)
                    if (error != null) failure = error
                    if (isLoginExpired(response)) return@withContext EkeyResult(null, failure, true)
                }
                // 2) 兼容 JSON 数组形式：music.vkey.GetEVkey / CgiGetEVkey（songtype 必须是 1）
                val songMids = listOf(mediaMid, track.songId.trim()).filter { it.isNotBlank() }.distinct()
                for (filename in filenames) {
                    for (songMid in songMids) {
                        Log.i("EncryptedEkey", "req CgiGetEVkey songMid=$songMid file=$filename")
                        val response = postMusicu("CgiGetEVkey", buildCgiEvkeyBody(songMid, filename))
                        val key = extractCgiEvkey(response)
                        if (key != null) return@withContext keep(cacheKey, key)
                        val error = responseError(response)
                        if (error != null) failure = error
                        if (isLoginExpired(response)) return@withContext EkeyResult(null, failure, true)
                    }
                }
                lastReason = failure
                EkeyResult(null, failure, true)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.w("EncryptedEkey", "request failed: " + e.javaClass.simpleName, e)
                lastReason = "网络不可用，联网后重试"
                EkeyResult(null, lastReason, true)
            }
        }
    }

    private fun masked(response: JSONObject): String =
        response.toString().replace(Regex("\"(ekey|vkey)\"\\s*:\\s*\"[^\"]*\""), "\"$1\":\"***\"").take(900)

    private fun keep(cacheKey: String, key: String): EkeyResult {
        synchronized(cache) { cache[cacheKey] = key }
        return EkeyResult(key)
    }

    private fun buildGetEkeyBody(mid: String, filename: String): JSONObject {
        val fileInfo = JSONObject().put("mid", mid).put("filename", filename)
        val param = JSONObject().put("finfo", JSONArray().put(fileInfo))
        return wrap("GetEkey", param)
    }

    private fun buildCgiEvkeyBody(songMid: String, filename: String): JSONObject {
        val param = JSONObject()
            .put("filename", JSONArray().put(filename))
            .put("songmid", JSONArray().put(songMid))
            .put("songtype", JSONArray().put(1))
            .put("uin", parser.extractUin())
            .put("loginflag", 1)
            .put("platform", "20")
            .put("ctx", 1)
            .put("guid", "10000")
        return wrap("CgiGetEVkey", param)
    }

    private fun wrap(method: String, param: JSONObject): JSONObject {
        val comm = parser.buildCommJson()
        val authst = parser.extractAuthst()
        if (authst.isNotBlank() && !comm.has("authst")) {
            comm.put("authst", authst)
            comm.put("tmeLoginType", parser.extractLoginType())
        }
        return JSONObject()
            .put("req_1", JSONObject()
                .put("module", "music.vkey.GetEVkey")
                .put("method", method)
                .put("param", param))
            .put("comm", comm)
    }

    private suspend fun postMusicu(tag: String, body: JSONObject): JSONObject {
        val payload = body.toString().toRequestBody(JSON_MEDIA_TYPE)
        val raw = try {
            transport.apiService.postMusicuRaw(MUSICU_URL, payload).string()
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.w("EncryptedEkey", "$tag plain failed: ${e.javaClass.simpleName}; fallback signed")
            return transport.postSignedMusicu(body)
        }
        val response = if (raw.isBlank()) JSONObject() else JSONObject(raw)
        Log.i("EncryptedEkey", "$tag resp=${masked(response)}")
        return response
    }

    private fun extractGetEkey(response: JSONObject, mid: String): String? {
        val req = response.optJSONObject("req_1") ?: return null
        val data = req.optJSONObject("data") ?: req
        // 服务端 GetEkey 返回的字段是小写 ekeyinfo（客户端 Gson 字段名叫 ekeyInfos，做兼容处理）
        val infos = data.optJSONArray("ekeyinfo") ?: data.optJSONArray("ekeyInfos") ?: return null
        var other: String? = null
        for (i in 0 until infos.length()) {
            val item = infos.optJSONObject(i) ?: continue
            if (item.optInt("code", 0) != 0) continue
            val key = item.optString("ekey", "").trim()
            if (!isValidKey(key)) continue
            if (item.optString("mid", "") == mid) return key
            if (other == null) other = key
        }
        return other
    }

    private fun extractCgiEvkey(response: JSONObject): String? {
        val infos = response.optJSONObject("req_1")?.optJSONObject("data")?.optJSONArray("midurlinfo") ?: return null
        for (i in 0 until infos.length()) {
            val key = infos.optJSONObject(i)?.optString("ekey", "").orEmpty().trim()
            if (isValidKey(key)) return key
        }
        return null
    }

    private fun isValidKey(encoded: String): Boolean {
        if (encoded.isBlank()) return false
        return try {
            QmcCipher.deriveKey(encoded)
            true
        } catch (_: QmcFailure) {
            false
        }
    }

    private fun responseCodes(response: JSONObject): List<Int> {
        val req = response.optJSONObject("req_1")
        val data = req?.optJSONObject("data")
        return listOf(
            response.optInt("code", 0),
            req?.optInt("code", 0) ?: 0,
            data?.optInt("code", 0) ?: 0,
        ).filter { it != 0 }
    }

    private fun isLoginExpired(response: JSONObject): Boolean =
        responseCodes(response).any { it == 500001 || it == -10000 || it == -10001 }

    private fun responseError(response: JSONObject): String? {
        val codes = responseCodes(response)
        val req = response.optJSONObject("req_1")
        val data = req?.optJSONObject("data")
        val detail = listOf(
            response.optString("msg", ""),
            req?.optString("msg", "").orEmpty(),
            data?.optString("msg", "").orEmpty(),
        ).firstOrNull { it.isNotBlank() }?.trim().orEmpty()
        return when {
            codes.any { it == 500001 || it == -10000 || it == -10001 } -> "QQ 音乐登录已过期，请重新登录账号"
            codes.isNotEmpty() -> "未取得该歌曲的密钥（接口错误码 ${codes.joinToString(",")}），可能当前账号没有对应音质权益"
            detail.isNotBlank() -> "未取得该歌曲的密钥：$detail"
            else -> null
        }
    }

    private companion object {
        const val MUSICU_URL = "https://u.y.qq.com/cgi-bin/musicu.fcg"
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
