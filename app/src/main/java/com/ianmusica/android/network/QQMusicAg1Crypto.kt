package com.ianmusica.android.network

import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * QQ 音乐 `u.y.qq.com/cgi-bin/musics.fcg` 的 `zzc` 签名与 `ag-1` AES-128-GCM 加密/响应解掩码协议。
 *
 * 用于所有需要登录鉴权或服务端校验的写操作（红心收藏 `PlaylistDetailWrite`、发表/点赞评论
 * `CommentWriteServer`/`UpdateHotComment`、云端歌单管理）及高阶数据读取（`ListenReportSvr.GetRank`）。
 * 纯 JVM/Kotlin 实现（不依赖 Android Base64），可直接进行本地单元测试。
 */
internal object QQMusicAg1Crypto {

    private val AES_KEY = byteArrayOf(
        189.toByte(), 48, 95, 16, 208.toByte(), 255.toByte(), 116, 182.toByte(),
        239.toByte(), 84, 218.toByte(), 184.toByte(), 53, 181.toByte(), 225.toByte(), 207.toByte(),
    )

    private val SIGN_MASK = byteArrayOf(
        89, 39, 179.toByte(), 150.toByte(), 218.toByte(), 82, 58, 252.toByte(),
        177.toByte(), 52, 186.toByte(), 123, 120, 64, 242.toByte(), 133.toByte(),
        143.toByte(), 161.toByte(), 121, 179.toByte(),
    )

    internal val RESPONSE_MASK = byteArrayOf(
        122, 63, 140.toByte(), 29, 94, 155.toByte(), 47, 10,
        108, 77, 126, 139.toByte(), 31, 58, 92, 157.toByte(),
        14, 43, 111, 74, 129.toByte(),
    )

    // 40 字符 SHA-1 十六进制摘要中的位置索引（索引 40 在上游 JS 中越界为空串，须用 getOrNull 保持完全一致）
    private val FIRST_INDEXES = intArrayOf(23, 14, 6, 36, 16, 40, 7, 19)
    private val LAST_INDEXES = intArrayOf(16, 1, 32, 12, 19, 27, 8, 5)

    private val secureRandom = SecureRandom()

    private const val B64_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

    /** 生成 `musics.fcg` 请求所需的 `sign=zzc...` 参数。 */
    fun sign(body: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(body.toByteArray(Charsets.UTF_8))
        val hex = StringBuilder(digest.size * 2)
        for (b in digest) {
            val v = b.toInt() and 0xFF
            hex.append(HEX_CHARS[v ushr 4]).append(HEX_CHARS[v and 0x0F])
        }
        val hexStr = hex.toString()
        val first = StringBuilder(FIRST_INDEXES.size)
        for (idx in FIRST_INDEXES) {
            hexStr.getOrNull(idx)?.let { first.append(it) }
        }
        val last = StringBuilder(LAST_INDEXES.size)
        for (idx in LAST_INDEXES) {
            hexStr.getOrNull(idx)?.let { last.append(it) }
        }
        val xored = ByteArray(digest.size) { i ->
            (digest[i].toInt() xor SIGN_MASK[i].toInt()).toByte()
        }
        val middle = base64Encode(xored)
            .replace("+", "")
            .replace("/", "")
            .replace("=", "")
        return ("zzc$first$middle$last").lowercase(Locale.ROOT)
    }

    /** 将请求 JSON 经 AES-128-GCM（12 字节随机 Nonce + 16 字节 Tag）加密为 `ag-1` Base64 文本。 */
    fun encryptAg1Body(body: String, nonce: ByteArray = randomNonce12()): String {
        require(nonce.size == 12) { "A fresh 12-byte nonce is required" }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(AES_KEY, "AES"), GCMParameterSpec(128, nonce))
        val encrypted = cipher.doFinal(body.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(nonce.size + encrypted.size)
        System.arraycopy(nonce, 0, combined, 0, nonce.size)
        System.arraycopy(encrypted, 0, combined, nonce.size, encrypted.size)
        return base64Encode(combined)
    }

    private val INT_STRING_REGEX = Regex("^-?\\d+$")

    /**
     * 解码 `musics.fcg?encoding=ag-1` 的响应体并直接返回已解析的 [JSONObject]：
     * - 先查首非空白字节是否为 `{`，避免在 XOR 掩码响应上白分配整包无效 UTF-8 字符串；
     * - 单次 `JSONObject` 解析直接复用，消除上游校验与调用方的双倍整包解析开销。
     */
    fun decodeAg1ResponseJson(rawBytes: ByteArray): JSONObject? {
        if (rawBytes.isEmpty()) return null
        if (firstNonWhitespaceByte(rawBytes) == '{'.code.toByte()) {
            val plain = runCatching { String(rawBytes, Charsets.UTF_8) }.getOrNull()
            val plainObj = plain?.let(::parseValidMusicuJson)
            if (plainObj != null) return plainObj
        }
        val unmasked = ByteArray(rawBytes.size) { i ->
            (rawBytes[i].toInt() xor RESPONSE_MASK[i % RESPONSE_MASK.size].toInt()).toByte()
        }
        val decoded = runCatching { String(unmasked, Charsets.UTF_8) }.getOrNull() ?: return null
        return parseValidMusicuJson(decoded)
    }

    /** 解码 `musics.fcg?encoding=ag-1` 的响应体（优先尝试明文 JSON，失败后按 `RESPONSE_MASK` 逐字节异或解码）。 */
    fun decodeAg1Response(rawBytes: ByteArray): String? {
        if (rawBytes.isEmpty()) return null
        if (firstNonWhitespaceByte(rawBytes) == '{'.code.toByte()) {
            val plain = runCatching { String(rawBytes, Charsets.UTF_8) }.getOrNull()
            if (plain != null && isValidMusicuJson(plain)) {
                return plain
            }
        }
        val unmasked = ByteArray(rawBytes.size) { i ->
            (rawBytes[i].toInt() xor RESPONSE_MASK[i % RESPONSE_MASK.size].toInt()).toByte()
        }
        val decoded = runCatching { String(unmasked, Charsets.UTF_8) }.getOrNull() ?: return null
        return decoded.takeIf { isValidMusicuJson(it) }
    }

    private fun firstNonWhitespaceByte(bytes: ByteArray): Byte? {
        for (b in bytes) {
            val c = b.toInt() and 0xFF
            if (c != 0x20 && c != 0x09 && c != 0x0A && c != 0x0D) return b
        }
        return null
    }

    /** 构造带时间戳与 `zzc` 签名的 `musics.fcg` 请求地址。 */
    fun buildSignedUrl(body: String, timestampMs: Long = System.currentTimeMillis()): String =
        "https://u.y.qq.com/cgi-bin/musics.fcg?_=$timestampMs&encoding=ag-1&sign=${sign(body)}"

    private fun randomNonce12(): ByteArray = ByteArray(12).also { secureRandom.nextBytes(it) }

    internal fun parseValidMusicuJson(text: String): JSONObject? {
        val trimmed = text.trim()
        if (!trimmed.startsWith("{") || !trimmed.endsWith("}")) return null
        return runCatching {
            val obj = JSONObject(trimmed)
            if (!obj.has("code")) return@runCatching null
            val validCode = when (val raw = obj.opt("code")) {
                is Number -> true
                is String -> INT_STRING_REGEX.matches(raw)
                null -> false
                else -> false
            }
            if (validCode) obj else null
        }.getOrNull()
    }

    internal fun isValidMusicuJson(text: String): Boolean = parseValidMusicuJson(text) != null

    internal fun base64Encode(data: ByteArray): String {
        val out = StringBuilder(((data.size + 2) / 3) * 4)
        var i = 0
        while (i < data.size) {
            val b0 = data[i++].toInt() and 0xFF
            val hasB1 = i < data.size
            val b1 = if (hasB1) data[i++].toInt() and 0xFF else 0
            val hasB2 = i < data.size
            val b2 = if (hasB2) data[i++].toInt() and 0xFF else 0
            val triple = (b0 shl 16) or (b1 shl 8) or b2
            out.append(B64_ALPHABET[(triple ushr 18) and 0x3F])
            out.append(B64_ALPHABET[(triple ushr 12) and 0x3F])
            out.append(if (hasB1) B64_ALPHABET[(triple ushr 6) and 0x3F] else '=')
            out.append(if (hasB2) B64_ALPHABET[triple and 0x3F] else '=')
        }
        return out.toString()
    }

    private const val HEX_CHARS = "0123456789ABCDEF"
}
