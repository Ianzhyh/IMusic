package com.ianmusica.android.network

/**
 * QQ 登录相关的纯计算工具函数：token 计算、js 版本提取、cookie 解析等。
 * 无状态，可静态调用。
 */
object QqLoginCrypto {

    /** 计算 ptqrtoken（qrsig 的 hash33 变体，用于轮询接口）。 */
    fun calcPtqrtoken(qrsig: String): String {
        var e = 0L
        for (c in qrsig) {
            val shifted = (e.toInt() shl 5).toLong()
            e = e + shifted + c.code
        }
        return (e.toInt() and 0x7fffffff).toString()
    }

    /** 从 xlogin 页面 HTML 提取 js_ver。 */
    fun extractJsVer(html: String): String? {
        val patterns = listOf(
            Regex("ptui_version\\s*[=:]\\s*(?:encodeURIComponent\\s*\\(\\s*[\"']|[\"'])(\\d{6,10})"),
            Regex("js_ver\\s*[=:]\\s*[\"']?(\\d{6,10})"),
            Regex("/ver/(\\d{6,10})/")
        )
        for (p in patterns) { p.find(html)?.let { return it.groupValues[1] } }
        return null
    }

    /** 解析 Set-Cookie 头，返回 (key, value)；无法解析返回 null。 */
    fun parseSetCookieKeyValue(header: String): Pair<String, String>? {
        val semiIdx = header.indexOf(';')
        val kv = if (semiIdx > 0) header.substring(0, semiIdx) else header
        val eqIdx = kv.indexOf('=')
        if (eqIdx <= 0) return null
        val key = kv.substring(0, eqIdx).trim()
        val value = kv.substring(eqIdx + 1).trim()
        if (value.isEmpty()) return null
        return key to value
    }

    /** PC 端 g_tk 计算：hash33 算法，初值 5381，& 0x7fffffff。 */
    fun calcGtk(pSkey: String): Int {
        var hash = 5381
        for (c in pSkey) {
            hash += (hash shl 5) + c.code
        }
        return hash and 0x7fffffff
    }

    /** 从合并后的 cookie map 提取 QQ 音乐所需 cookie 字符串。 */
    fun extractQQCookies(raw: Map<String, String>): String {
        val uinRaw = raw["uin"] ?: raw["wxuin"] ?: raw["p_uin"]?.removePrefix("o") ?: raw["pt2gguin"]?.removePrefix("o") ?: ""
        val uin = uinRaw.replace(Regex("\\D"), "")
        val pSkey = raw["p_skey"] ?: ""
        val skey = raw["skey"] ?: ""
        val pt4Token = raw["pt4_token"] ?: ""
        val qmKeyst = raw["qm_keyst"] ?: ""
        val qqmusicKey = raw["qqmusic_key"] ?: if (pSkey.isNotEmpty()) pSkey else qmKeyst
        val parts = mutableListOf<String>()
        if (uin.isNotEmpty()) parts.add("uin=$uin")
        if (skey.isNotEmpty()) parts.add("skey=$skey")
        if (pSkey.isNotEmpty()) parts.add("p_skey=$pSkey")
        if (pt4Token.isNotEmpty()) parts.add("pt4_token=$pt4Token")
        if (qqmusicKey.isNotEmpty()) parts.add("qqmusic_key=$qqmusicKey")
        if (qmKeyst.isNotEmpty()) parts.add("qm_keyst=$qmKeyst")
        return parts.joinToString("; ")
    }
}
