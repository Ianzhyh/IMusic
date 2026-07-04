package com.ianmusica.android.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QqLoginCryptoTest {

    // ==================== parseSetCookieKeyValue ====================

    @Test
    fun `parseSetCookieKeyValue - 正常键值对`() {
        val result = QqLoginCrypto.parseSetCookieKeyValue("key=value; Path=/; HttpOnly")
        assertEquals(Pair("key", "value"), result)
    }

    @Test
    fun `parseSetCookieKeyValue - 空值时返回 null`() {
        val result = QqLoginCrypto.parseSetCookieKeyValue("key=; Path=/")
        assertNull("空值应跳过", result)
    }

    @Test
    fun `parseSetCookieKeyValue - 仅有等号无值时返回 null`() {
        val result = QqLoginCrypto.parseSetCookieKeyValue("key=")
        assertNull(result)
    }

    @Test
    fun `parseSetCookieKeyValue - 无等号时返回 null`() {
        val result = QqLoginCrypto.parseSetCookieKeyValue("novalue")
        assertNull(result)
    }

    @Test
    fun `parseSetCookieKeyValue - 空键时返回 null`() {
        val result = QqLoginCrypto.parseSetCookieKeyValue("=value")
        assertNull(result)
    }

    @Test
    fun `parseSetCookieKeyValue - 正确 trim 键值`() {
        val result = QqLoginCrypto.parseSetCookieKeyValue(" key = value ; Path=/")
        assertEquals(Pair("key", "value"), result)
    }

    @Test
    fun `parseSetCookieKeyValue - 无分号时正常解析`() {
        val result = QqLoginCrypto.parseSetCookieKeyValue("key=value")
        assertEquals(Pair("key", "value"), result)
    }

    // ==================== calcPtqrtoken ====================

    @Test
    fun `calcPtqrtoken - 已知输入 abc 输出 108966`() {
        assertEquals("108966", QqLoginCrypto.calcPtqrtoken("abc"))
    }

    @Test
    fun `calcPtqrtoken - 已知输入 test 输出 4282592`() {
        assertEquals("4282592", QqLoginCrypto.calcPtqrtoken("test"))
    }

    @Test
    fun `calcPtqrtoken - Long 算术防止 Int 溢出`() {
        // "abcdef" 的第 6 步: e=118667375, e.toInt() shl 5 = 3797356000
        // 3797356000 超过 Int.MAX(2147483647), 如果用 Int 累加会出错
        // 用 Long 累加保证结果正确
        assertEquals("1768539829", QqLoginCrypto.calcPtqrtoken("abcdef"))
    }

    @Test
    fun `calcPtqrtoken - 长字符串不崩溃且结果在合法范围`() {
        val longQrsig = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
        val result = QqLoginCrypto.calcPtqrtoken(longQrsig).toLong()
        assertTrue("结果应为非负值", result >= 0)
        assertTrue("结果应不超过 0x7fffffff", result <= 0x7fffffff)
    }

    // ==================== extractQQCookies ====================

    @Test
    fun `extractQQCookies - 提取完整 cookie 集`() {
        val raw = mapOf(
            "uin" to "12345",
            "skey" to "abc",
            "p_skey" to "def",
            "pt4_token" to "tk",
            "qm_keyst" to "qmk",
            "qqmusic_key" to "qmk2"
        )
        val result = QqLoginCrypto.extractQQCookies(raw)
        assertEquals("uin=12345; skey=abc; p_skey=def; pt4_token=tk; qqmusic_key=qmk2; qm_keyst=qmk", result)
    }

    @Test
    fun `extractQQCookies - 空映射返回空字符串`() {
        assertEquals("", QqLoginCrypto.extractQQCookies(emptyMap()))
    }

    @Test
    fun `extractQQCookies - uin 包含非数字字符时仅保留数字`() {
        val raw = mapOf("uin" to "o12345abc")
        val result = QqLoginCrypto.extractQQCookies(raw)
        assertEquals("uin=12345", result)
    }
}
