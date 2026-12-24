package com.ianmusica.android.data.localcrypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class QmcStreamReaderTest {
    private class BytesSource(val data: ByteArray) : QmcSource {
        override val size = data.size.toLong()
        override fun read(offset: Long, target: ByteArray, count: Int): Int {
            if (offset >= data.size) return 0
            val n = minOf(count, data.size - offset.toInt())
            data.copyInto(target, 0, offset.toInt(), offset.toInt() + n)
            return n
        }
    }

    private val engine = QmcEngine()
    private fun key(seed: Int, len: Int) = ByteArray(len) { ((it * 37 + seed) % 250 + 1).toByte() }
    private fun b64(b: ByteArray) = java.util.Base64.getEncoder().encodeToString(b)

    private fun readAll(reader: QmcStreamReader, chunk: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(chunk)
        var pos = 0L
        while (true) {
            val n = reader.read(pos, buf, 0, chunk)
            if (n < 0) break
            out.write(buf, 0, n)
            pos += n
        }
        return out.toByteArray()
    }

    @Test fun `qmc1 stream matches plaintext with arbitrary chunk sizes`() {
        val plain = ByteArray(0x4101) { (it * 19 + 7).toByte() }
        val enc = QmcEncoder.encryptQmc1(plain)
        val src = BytesSource(enc)
        val layout = engine.inspect(src, "a.qmcflac")
        val reader = QmcStreamReader(src, layout, QmcCipher.qmc1(), chunkSize = 733)
        for (chunk in listOf(1, 17, 4096, 65536)) {
            assertEquals("chunk=$chunk", plain.toList(), readAll(reader, chunk).toList())
        }
    }

    @Test fun `qmc2 stream matches plaintext and supports seek`() {
        val plain = ByteArray(0x6201) { (it * 13 + 9).toByte() }
        for (len in listOf(100, 300, 301)) {
            val raw = key(0, len)
            val enc = QmcEncoder.encrypt(QmcCipher.fromRaw(raw), plain)
            val bytes = when (len) {
                100 -> QmcEncoder.appendV1(enc, raw)
                300 -> QmcEncoder.appendQTag(enc, b64(raw), "998877")
                else -> QmcEncoder.appendMusicex(enc, 998877, "00TestMid", "歌名.mflac")
            }
            val src = BytesSource(bytes)
            val layout = engine.inspect(src, "x.mflac")
            assertEquals("len=$len", plain.size.toLong(), layout.audioBytes)
            val reader = QmcStreamReader(src, layout, QmcCipher.fromEkey(b64(raw)), chunkSize = 999)
            assertEquals("len=$len", plain.toList(), readAll(reader, 1000).toList())
            // 拖动进度：从任意偏移读取，并验证 targetOffset 前后哨兵不被改写
            for (at in listOf(0, 1, 127, 128, 129, 0x147f, 0x1480, 0x2001, 0x4101, plain.size - 1)) {
                val target = ByteArray(800)
                val want = minOf(733, plain.size - at)
                val got = reader.read(at.toLong(), target, 10, want)
                assertEquals("len=$len at=$at", want, got)
                assertArrayEquals("len=$len at=$at", plain.copyOfRange(at, at + want), target.copyOfRange(10, 10 + want))
                for (i in 0 until 10) assertEquals(0, target[i].toInt())
                for (i in 10 + want until 800) assertEquals(0, target[i].toInt())
            }
            assertEquals(-1, reader.read(plain.size.toLong(), ByteArray(8)))
        }
    }

    @Test fun `stream rejects mismatched cipher and layout`() {
        val plain = ByteArray(256) { it.toByte() }
        val raw = key(1, 100)
        val enc = QmcEncoder.encrypt(QmcCipher.fromRaw(raw), plain)
        val src = BytesSource(enc)
        val layout = engine.inspect(src, "x.mflac")
        var reason: DecodeFailure? = null
        try {
            QmcStreamReader(src, layout, QmcCipher.qmc1())
        } catch (e: QmcFailure) {
            reason = e.reason
        }
        assertEquals(DecodeFailure.KEY_INVALID, reason)
        assertTrue(layout.format.qmc2)
    }
}
