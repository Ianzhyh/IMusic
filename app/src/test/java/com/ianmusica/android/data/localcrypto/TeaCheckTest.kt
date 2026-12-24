package com.ianmusica.android.data.localcrypto
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
class TeaCheckTest {
    @Test fun knownCrateVectorAndKeyWrappers() {
        val vector = byteArrayOf(0x91.toByte(),0x09,0x51,0x62,0xe3.toByte(),0xf5.toByte(),0xb6.toByte(),0xdc.toByte(),0x6b,0x41,0x4b,0x50,0xd1.toByte(),0xa5.toByte(),0xb8.toByte(),0x4e,0xc5.toByte(),0x0d,0x0c,0x1b,0x11,0x96.toByte(),0xfd.toByte(),0x3c)
        assertEquals(listOf<Byte>(1,2,3,4,5,6,7,8), QmcCipher.tcTeaDecrypt(vector, QmcCipher.rawKeyWords("12345678ABCDEFGH".toByteArray()))?.toList())
        for (n in listOf(100, 301, 512)) {
            val raw = ByteArray(n) { ((it * 37 + 6) % 250 + 1).toByte() }
            assertEquals("v1/$n", raw.toList(), QmcCipher.deriveKey(QmcCipher.encryptTeaV1(raw)).toList())
            assertEquals("v2/$n", raw.toList(), QmcCipher.deriveKey(QmcCipher.encryptTeaV2(raw)).toList())
        }
    }
    @Test fun realAudioEncryptedWithWrappedKeysDecodesExactly() {
        val root = java.io.File("E:/ianmusica/.local/qmc-fixtures/sources")
        val audio = java.io.File(root, "tone-a.flac").readBytes()
        for (n in listOf(100, 301)) {
            val raw = ByteArray(n) { ((it * 37 + 6) % 250 + 1).toByte() }
            for (ekey in listOf(QmcCipher.encryptTeaV1(raw), QmcCipher.encryptTeaV2(raw))) {
                val cipher = QmcCipher.fromEkey(ekey)
                val layout = QmcLayout(QmcFormat.fromName("mflac")!!, FooterKind.NONE, audio.size.toLong())
                val encrypted = QmcEncoder.encrypt(cipher, audio)
                val source = object : QmcSource { override val size = encrypted.size.toLong(); override fun read(offset: Long, target: ByteArray, count: Int): Int { if (offset >= encrypted.size) return 0; val c = minOf(count, encrypted.size - offset.toInt()); encrypted.copyInto(target, 0, offset.toInt(), offset.toInt() + c); return c } }
                val out = java.io.ByteArrayOutputStream(); runBlocking { QmcEngine().decode(layout, source, cipher, out, 4096) }
                assertEquals("len=$n", audio.toList(), out.toByteArray().toList())
            }
        }
    }
}
