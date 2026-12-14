package com.ianmusica.android.network

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.zip.GZIPOutputStream
import java.util.zip.Inflater
import javax.inject.Inject
import javax.inject.Singleton

/**
 * QQ 音乐听歌流水上报（`stat6.y.qq.com/android/fcgi-bin/imusic_tj`）。
 *
 * 对照 `luren-dc/QQMusicApi` 的 `examples/sound_power.py`：QQ 音乐只统计**自己客户端**的播放，
 * 第三方客户端不上报的话「今日听歌时长」永远是 0（实测 `todayLT=0`）。这个网关是官方合作方
 * 上报听歌物理流水的入口。
 *
 * 报文结构：gzip 压缩的 XML = `comm` 公参 + `cid=228` + 单条 `<item>` 流水。
 * 响应：前 5 字节为 `\x00` 填充，其后是 zlib 压缩的 JSON，`code == 0` 视为成功。
 *
 * **注意**：该网关面向持有 app_id/app_key 的合作方（官方文档写明「暂不支持个人开发者申请接入」），
 * MeiloX 也遇到过「提示上报成功但官方听歌记录里没有」的情况。所以这里做到「能发、失败静默」，
 * 不对结果做任何 UI 承诺。
 */
@Singleton
class PlayDurationReporter @Inject constructor(
    private val transport: HttpTransport,
    private val jsonParser: QQMusicJsonParser,
    private val qimeiProvider: QimeiProvider,
) {
    private companion object {
        const val TAG = "PlayReport"
        const val REPORT_URL = "https://stat6.y.qq.com/android/fcgi-bin/imusic_tj"
        const val REPORT_CID = 228

        /** timekey 盐值，取自官方 Android 客户端。 */
        const val TIMEKEY_SALT = "gk2\$Lh-&l4#!4iow"

        /** 低于该时长不上报：切歌过快 / 误触没有统计意义，也避免刷接口。 */
        const val MIN_REPORT_SECONDS = 5
    }

    /**
     * 上报单次听歌流水。
     *
     * @param songmid 歌曲 mid（内部换算 songId）
     * @param songId 歌曲数字 ID；<= 0 时直接放弃（网关按数字 ID 统计）
     * @param audioTimeMs 歌曲总时长（毫秒）
     * @param playSeconds 本次实际播放秒数（不含暂停与拖动）
     * @param vkey 播放凭证；缺失时服务端无法关联播放行为
     * @param singerId 主歌手数字 ID
     * @param coSinger 合作歌手名
     * @param uid Android session uid（`music.getSession.session.GetSession`）
     */
    suspend fun report(
        songmid: String,
        songId: Long,
        audioTimeMs: Long,
        playSeconds: Int,
        vkey: String,
        singerId: Long = 0L,
        coSinger: String = "",
        uid: String = "",
        vipLevel: Int = 0,
    ): Boolean = withContext(Dispatchers.IO) {
        if (!jsonParser.isLoggedIn()) return@withContext false
        if (songId <= 0L || playSeconds < MIN_REPORT_SECONDS || vkey.isBlank()) {
            Log.i(
                TAG,
                "skip songmid=$songmid songId=$songId playSeconds=$playSeconds vkeyBlank=${vkey.isBlank()}",
            )
            return@withContext false
        }
        val qq = jsonParser.extractUin()
        if (qq.isBlank() || qq == "0") return@withContext false

        val optime = (System.currentTimeMillis() / 1000L).toInt()
        val timekey = md5Upper("$optime$playSeconds$qq$TIMEKEY_SALT")
        val string27 = base64Of(
            """{"screen_on":1,"app_in":1,"app_time":$playSeconds,""" +
                """"playpage_time":${playSeconds * 4 / 10},"tag_id":10001,"tag_type":15,""" +
                """"start_playtype":0,"start_playtime":0}"""
        )

        val device = qimeiProvider.device
        val item = buildString {
            append("""<item cmd="1" optime="$optime" nettype="1030" QQ="$qq" uid="$uid" """)
            // 设备字段取真实 Build，不再写死 `os="14" model="24129RT7CC"`。
            append(
                """os="${escapeXml(device.osRelease)}" model="${escapeXml(device.model)}" """ +
                    """version="${QimeiProvider.APP_VERSION_NAME}" songtype="1" playtype="5" from="8," """,
            )
            append("""openstore="0" crytype="2" paytype="1" hijackflag="1001" desktoplyric="0" """)
            append("""playdevice="0" playlist_mode="0" outdev="0" url="16" playmode="1" repeat_times="-1" """)
            append("""string25="free" string26="n" string29="0" supersound="5" cdn="" cdnip="" """)
            append("""hasFirstBuffer="3" filetype="4" err="0" time2="161" issoftdecode="1" component_type="-1" """)
            append("""wait_time="325" player_retry="0" audiotime="$audioTimeMs" timekey="$timekey" """)
            append("""co_singer="${escapeXml(coSinger)}" vkey="${escapeXml(vkey)}" time="$playSeconds" """)
            // vip_level 由真实会员信息决定；未知时上报 0，绝不伪造成 69632（VIP 8）。
            append("""play_duration_mi="${playSeconds * 1000}" errcode="" play_speed="1.0" vip_level="$vipLevel" """)
            append("""audio_effect="0:0" string27="$string27" """)
            append("""songid="$songId" singerid="$singerId" fversion="0" buildver="1"/>""")
        }

        val comm = jsonParser.buildAndroidCommJson()
        val xml = buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\r\n<root>\r\n")
            comm.keys().forEach { key -> append("    <$key>${escapeXml(comm.opt(key)?.toString().orEmpty())}</$key>\r\n") }
            append("    <cid>$REPORT_CID</cid>\r\n    $item\r\n</root>")
        }

        val gzipped = gzip(xml.toByteArray(Charsets.UTF_8))
        val request = Request.Builder()
            .url(REPORT_URL)
            .header("User-Agent", device.userAgent)
            .header("Content-Encoding", "gzip")
            .header("Host", "stat6.y.qq.com")
            .header("Accept", "*/*")
            .post(gzipped.toRequestBody("application/octet-stream".toMediaType()))
            .build()

        try {
            transport.okHttpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    Log.w(TAG, "http ${resp.code} songmid=$songmid")
                    return@use false
                }
                val body = resp.body?.bytes() ?: return@use false
                // 前 5 字节是填充，其后是 zlib 压缩的 JSON
                if (body.size <= 5 || body.take(5).any { it != 0.toByte() }) {
                    Log.w(TAG, "unexpected body head songmid=$songmid size=${body.size}")
                    return@use false
                }
                val json = inflate(body.copyOfRange(5, body.size))
                val code = JSONObject(json).optInt("code", -1)
                Log.i(TAG, "report songmid=$songmid playSeconds=$playSeconds code=$code")
                code == 0
            }
        } catch (e: CancellationException) {
            throw e
        } catch (err: Exception) {
            Log.w(TAG, "report failed songmid=$songmid", err)
            false
        }
    }

    private fun md5Upper(raw: String): String =
        MessageDigest.getInstance("MD5").digest(raw.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02X".format(it) }

    private fun base64Of(raw: String): String =
        android.util.Base64.encodeToString(raw.toByteArray(Charsets.UTF_8), android.util.Base64.NO_WRAP)

    private fun gzip(bytes: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(bytes) }
        return out.toByteArray()
    }

    internal fun inflate(bytes: ByteArray): String {
        val inflater = Inflater()
        return try {
            inflater.setInput(bytes)
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(4096)
            while (!inflater.finished()) {
                val n = inflater.inflate(buffer)
                if (n == 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) break
                } else {
                    out.write(buffer, 0, n)
                }
            }
            out.toString(Charsets.UTF_8.name())
        } finally {
            inflater.end()
        }
    }

    private fun escapeXml(raw: String): String = raw
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
}
