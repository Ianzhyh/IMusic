package com.ianmusica.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [CookieCipher] 的格式层单测。
 *
 * 纯 JVM 环境下 Android Keystore 不可用，[CookieCipher.encrypt] 会按设计**降级为明文**。
 * 因此这里只断言两条与设备无关的契约：
 * 1. 格式层前缀语义（[CookieCipher.isEncrypted] / [CookieCipher.encodeWithPrefix]）；
 * 2. 降级路径不会丢数据、不会把明文误判成需要解密的密文。
 *
 * 真实的 Keystore 加解密需要 androidTest（真机），已在测试目录的 README 说明。
 */
class CookieCipherTest {

    @Test
    fun `isEncrypted 只认 v1 前缀`() {
        assertTrue(CookieCipher.isEncrypted("v1:AAAA"))
        assertFalse(CookieCipher.isEncrypted("uin=123; qm_keyst=abc"))
        assertFalse(CookieCipher.isEncrypted(""))
        assertFalse("大小写敏感", CookieCipher.isEncrypted("V1:AAAA"))
    }

    @Test
    fun `encodeWithPrefix 产出可被 isEncrypted 识别的前缀`() {
        val encoded = CookieCipher.encodeWithPrefix("payload")
        assertEquals("v1:payload", encoded)
        assertTrue(CookieCipher.isEncrypted(encoded))
    }

    @Test
    fun `Keystore 不可用时 encrypt 降级为明文且不丢数据`() {
        val cipher = CookieCipher()
        val cookie = "uin=10086; qm_keyst=W_X_demo; qqmusic_key=W_X_demo"
        val stored = cipher.encrypt(cookie)
        // 纯 JVM 无 Keystore → 明文；若未来在真机跑，则应为密文。两者都不能丢内容。
        if (CookieCipher.isEncrypted(stored)) {
            assertEquals(cookie, cipher.decrypt(stored))
        } else {
            assertEquals("降级路径必须原样保存", cookie, stored)
            assertEquals(cookie, cipher.decrypt(stored))
        }
    }

    @Test
    fun `decrypt 对历史明文兼容（无前缀直接返回）`() {
        val cipher = CookieCipher()
        val legacy = "uin=10086; qm_keyst=W_X_legacy"
        assertEquals(legacy, cipher.decrypt(legacy))
    }

    @Test
    fun `空串往返仍为空串`() {
        val cipher = CookieCipher()
        assertEquals("", cipher.encrypt(""))
        assertEquals("", cipher.decrypt(""))
    }

    @Test
    fun `非法密文不会返回乱码而是空串`() {
        val cipher = CookieCipher()
        // v1 + 非 Base64/过短载荷：视为密钥丢失/数据损坏，必须返回空串而不是乱码 Cookie
        assertEquals("", cipher.decrypt("v1:not-a-valid-payload"))
        assertEquals("", cipher.decrypt("v1:"))
    }
}
