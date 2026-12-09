package com.ianmusica.android.network

import com.ianmusica.android.BuildConfig
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.DataFormatException
import java.util.zip.Deflater

/**
 * QrcDecryptor 单元测试。
 *
 * QrcDecryptor 是 `object`,私钥从 [BuildConfig.QQ_DES_KEY] 读取,主入口是
 * [QrcDecryptor.decrypt],流程: hex -> 3DES(ECB) 解密 -> zlib inflate -> UTF-8 字符串。
 *
 * 这里没有真实的 QQ 音乐加密样本,所以通过反射调用内部纯函数做 round-trip 验证,
 * 并对 [QrcDecryptor.decrypt] 做边界场景测试。最后再用反射拿到 ENCRYPT 调度,
 * 自己构造一段「压缩 -> 加密 -> hex」的密文,反向验证 [QrcDecryptor.decrypt] 端到端。
 */
class QrcDecryptorTest {

    // ==================== BuildConfig 密钥 ====================

    @Test
    fun `BuildConfig QQ_DES_KEY 为空时跳过（未配置密钥的克隆环境不应失败）`() {
        // 密钥改为从环境变量 / local.properties 读取，仓库不含明文。
        // 未配置时 buildConfigField 写入空串，此时加解密相关断言无意义，直接跳过。
        org.junit.Assume.assumeTrue(
            "未配置 IMUSIC_QQ_DES_KEY，跳过密钥相关断言",
            BuildConfig.QQ_DES_KEY.isNotEmpty(),
        )
    }

    @Test
    fun `BuildConfig QQ_DES_KEY 非空时必须是 24 字节满足 3DES 长度要求`() {
        org.junit.Assume.assumeTrue(
            "未配置 IMUSIC_QQ_DES_KEY，跳过",
            BuildConfig.QQ_DES_KEY.isNotEmpty(),
        )
        // 3DES 需要 3 个 8 字节子密钥 = 24 字节
        val keyBytes = BuildConfig.QQ_DES_KEY.toByteArray(Charsets.ISO_8859_1)
        assertEquals(24, keyBytes.size)
    }

    // ==================== decrypt() 边界场景 ====================

    @Test
    fun `decrypt 空字符串原样返回空字符串`() {
        // chunked(2) 返回空列表 -> inputBuffer 为空 -> while 不执行
        // -> decryptedChunks 为空 -> return encryptedHex
        assertEquals("", QrcDecryptor.decrypt(""))
    }

    @Test
    fun `decrypt 不足 8 字节时原样返回 hex`() {
        // 6 个 hex 字符 = 3 字节,chunk.size < 8 触发 break
        // decryptedChunks 为空,直接返回 encryptedHex
        val shortHex = "010203"
        assertEquals(shortHex, QrcDecryptor.decrypt(shortHex))
    }

    @Test
    fun `decrypt 奇数长度 hex 不会抛异常最后一个字符单独成字节`() {
        // "abc" -> chunked(2) -> ["ab", "c"]
        // "c".toInt(16) = 12 = 0x0c,合法,不抛异常
        // 结果是 2 字节,chunk.size < 8 -> break -> 返回原 hex
        val oddHex = "abc"
        assertEquals(oddHex, QrcDecryptor.decrypt(oddHex))
    }

    @Test
    fun `decrypt 非法十六进制字符抛出 NumberFormatException`() {
        assertThrows(NumberFormatException::class.java) {
            QrcDecryptor.decrypt("zz")
        }
    }

    @Test
    fun `decrypt 8 字节随机密文解出的不是有效 zlib 数据应抛 DataFormatException`() {
        // 16 个 hex 字符 = 8 字节,正好一个 3DES 块
        // 3DES 解密后得到 8 字节随机数据,几乎不可能是有效 zlib 头(0x78...)
        // Inflater.inflate() 会抛 DataFormatException
        val randomHex = "0123456789abcdef"
        assertThrows(DataFormatException::class.java) {
            QrcDecryptor.decrypt(randomHex)
        }
    }

    // ==================== 内部纯函数 - 结构验证 ====================

    @Test
    fun `tripleDesKeySetup 返回 3 个子密钥调度每个含 16 轮每轮 6 个 Int`() {
        val key = BuildConfig.QQ_DES_KEY.toByteArray(Charsets.ISO_8859_1)
        val schedule = callTripleDesKeySetup(key, ENCRYPT_MODE)

        assertEquals("3DES 应有 3 个子调度", 3, schedule.size)
        for (sub in schedule) {
            assertEquals("每个子调度应有 16 轮", 16, sub.size)
            for (round in sub) {
                assertEquals("每轮应有 6 个 Int", 6, round.size)
            }
        }
    }

    @Test
    fun `keySchedule 返回 16 轮调度`() {
        val key = BuildConfig.QQ_DES_KEY.toByteArray(Charsets.ISO_8859_1).copyOfRange(0, 8)
        val schedule = callKeySchedule(key, ENCRYPT_MODE)

        assertEquals(16, schedule.size)
        for (round in schedule) {
            assertEquals(6, round.size)
        }
    }

    // ==================== 内部纯函数 - round-trip ====================

    @Test
    fun `desCrypt 单 DES 加密再解密能还原 8 字节原文`() {
        val key = BuildConfig.QQ_DES_KEY.toByteArray(Charsets.ISO_8859_1).copyOfRange(0, 8)
        val encryptSchedule = callKeySchedule(key, ENCRYPT_MODE)
        val decryptSchedule = callKeySchedule(key, DECRYPT_MODE)

        val original = byteArrayOf(
            0x01, 0x23, 0x45, 0x67, 0x89.toByte(), 0xAB.toByte(), 0xCD.toByte(), 0xEF.toByte()
        )
        val encrypted = callDesCrypt(original, encryptSchedule)
        val decrypted = callDesCrypt(encrypted, decryptSchedule)

        assertArrayEquals(original, decrypted)
    }

    @Test
    fun `tripleDesCrypt 3DES 加密再解密能还原 8 字节原文`() {
        val key = BuildConfig.QQ_DES_KEY.toByteArray(Charsets.ISO_8859_1)
        val encryptSchedule = callTripleDesKeySetup(key, ENCRYPT_MODE)
        val decryptSchedule = callTripleDesKeySetup(key, DECRYPT_MODE)

        val original = byteArrayOf(
            0x01, 0x23, 0x45, 0x67, 0x89.toByte(), 0xAB.toByte(), 0xCD.toByte(), 0xEF.toByte()
        )
        val encrypted = callTripleDesCrypt(original, encryptSchedule)
        val decrypted = callTripleDesCrypt(encrypted, decryptSchedule)

        assertArrayEquals(original, decrypted)
    }

    @Test
    fun `tripleDesCrypt 多块 3DES 加密再解密能还原原文`() {
        val key = BuildConfig.QQ_DES_KEY.toByteArray(Charsets.ISO_8859_1)
        val encryptSchedule = callTripleDesKeySetup(key, ENCRYPT_MODE)
        val decryptSchedule = callTripleDesKeySetup(key, DECRYPT_MODE)

        // 3 个 8 字节块 = 24 字节
        val original = ByteArray(24) { (it * 7).toByte() }
        var encrypted = ByteArray(0)
        for (i in original.indices step 8) {
            val chunk = original.copyOfRange(i, i + 8)
            encrypted += callTripleDesCrypt(chunk, encryptSchedule)
        }
        var decrypted = ByteArray(0)
        for (i in encrypted.indices step 8) {
            val chunk = encrypted.copyOfRange(i, i + 8)
            decrypted += callTripleDesCrypt(chunk, decryptSchedule)
        }

        assertArrayEquals(original, decrypted)
    }

    // ==================== decrypt() 端到端 ====================

    @Test
    fun `decrypt 端到端 - 自构造的压缩加密 hex 能被还原为原文`() {
        // 1. 一段类似 QRC 歌词的 XML 原文
        val originalXml =
            "<?xml version=\"1.0\" encoding=\"utf-8\"?><QrcInfos><LyricInfo>hello</LyricInfo></QrcInfos>"

        // 2. 用 Deflater 压缩(对应 decrypt 里的 Inflater)
        val deflater = Deflater()
        deflater.setInput(originalXml.toByteArray(Charsets.UTF_8))
        deflater.finish()
        val compressedOut = ByteArrayOutputStream()
        val defBuf = ByteArray(4096)
        while (!deflater.finished()) {
            val n = deflater.deflate(defBuf)
            compressedOut.write(defBuf, 0, n)
        }
        deflater.end()
        val compressed = compressedOut.toByteArray()

        // 3. 补零到 8 字节倍数(decrypt 每 8 字节一块,尾部不足 8 会被直接丢弃)
        val padLen = (8 - compressed.size % 8) % 8
        val padded = ByteArray(compressed.size + padLen)
        System.arraycopy(compressed, 0, padded, 0, compressed.size)

        // 4. 用反射拿 ENCRYPT 调度,逐块 3DES 加密
        val key = BuildConfig.QQ_DES_KEY.toByteArray(Charsets.ISO_8859_1)
        val encryptSchedule = callTripleDesKeySetup(key, ENCRYPT_MODE)

        val hexBuilder = StringBuilder()
        var i = 0
        while (i < padded.size) {
            val chunk = padded.copyOfRange(i, i + 8)
            val enc = callTripleDesCrypt(chunk, encryptSchedule)
            hexBuilder.append(toHex(enc))
            i += 8
        }

        // 5. 交给 QrcDecryptor.decrypt() 应解出原文
        val result = QrcDecryptor.decrypt(hexBuilder.toString())
        assertEquals(originalXml, result)
    }

    // ==================== 反射辅助方法 ====================

    private fun callTripleDesKeySetup(key: ByteArray, mode: Int): Array<Array<IntArray>> {
        val m = QrcDecryptor::class.java.getDeclaredMethod(
            "tripleDesKeySetup",
            ByteArray::class.java,
            Int::class.javaPrimitiveType
        )
        m.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        return m.invoke(QrcDecryptor, key, mode) as Array<Array<IntArray>>
    }

    private fun callTripleDesCrypt(data: ByteArray, key: Array<Array<IntArray>>): ByteArray {
        val m = QrcDecryptor::class.java.getDeclaredMethod(
            "tripleDesCrypt",
            ByteArray::class.java,
            Array<Array<IntArray>>::class.java
        )
        m.isAccessible = true
        return m.invoke(QrcDecryptor, data, key) as ByteArray
    }

    private fun callKeySchedule(key: ByteArray, mode: Int): Array<IntArray> {
        val m = QrcDecryptor::class.java.getDeclaredMethod(
            "keySchedule",
            ByteArray::class.java,
            Int::class.javaPrimitiveType
        )
        m.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        return m.invoke(QrcDecryptor, key, mode) as Array<IntArray>
    }

    private fun callDesCrypt(data: ByteArray, key: Array<IntArray>): ByteArray {
        val m = QrcDecryptor::class.java.getDeclaredMethod(
            "desCrypt",
            ByteArray::class.java,
            Array<IntArray>::class.java
        )
        m.isAccessible = true
        return m.invoke(QrcDecryptor, data, key) as ByteArray
    }

    private fun toHex(bytes: ByteArray): String {
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val v = b.toInt() and 0xff
            sb.append(HEX_CHARS[v ushr 4])
            sb.append(HEX_CHARS[v and 0x0f])
        }
        return sb.toString()
    }

    private companion object {
        const val ENCRYPT_MODE = 1
        const val DECRYPT_MODE = 0
        val HEX_CHARS = "0123456789abcdef".toCharArray()
    }
}
