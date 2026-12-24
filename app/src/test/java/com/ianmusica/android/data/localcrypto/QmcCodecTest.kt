package com.ianmusica.android.data.localcrypto

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File

class QmcCodecTest {
    private class BytesSource(val data: ByteArray) : QmcSource {
        override val size = data.size.toLong()
        override fun read(offset: Long, target: ByteArray, count: Int): Int { if (offset >= data.size) return 0; val n = minOf(count, data.size - offset.toInt()); data.copyInto(target, 0, offset.toInt(), offset.toInt() + n); return n }
    }
    private val engine = QmcEngine()
    private fun key(seed: Int, len: Int) = ByteArray(len) { ((it * 37 + seed) % 250 + 1).toByte() }
    private fun b64(b: ByteArray) = java.util.Base64.getEncoder().encodeToString(b)
    private fun decode(name: String, data: ByteArray, external: String? = null): ByteArray {
        val s = BytesSource(data); val l = engine.inspect(s, name); val out = ByteArrayOutputStream()
        runBlocking { engine.decode(l, s, engine.cipher(l, s, external), out, 4096) }; return out.toByteArray()
    }
    private fun host(name: String) = File(System.getProperty("imusic.fixtures") ?: "E:/ianmusica/.local/qmc-fixtures", name).readBytes()
    private fun equalsBytes(expected: ByteArray, actual: ByteArray, label: String) {
        assertEquals(label + " size", expected.size, actual.size)
        val bad = (0 until expected.size).firstOrNull { expected[it] != actual[it] }
        assertEquals(label + " head=" + actual.take(8).map { it.toInt() and 255 }, null, bad)
    }
    @Test fun qmc1LongBoundaries() {
        val plain = ByteArray(0x4101) { (it * 19 + 7).toByte() }; val e = QmcEncoder.encryptQmc1(plain)
        equalsBytes(plain, decode("a.qmcflac", e), "qmc1"); assertTrue(plain.contentEquals(QmcEncoder.encryptQmc1(e)))
    }
    @Test fun rawCiphersAllOffsets() {
        val plain = ByteArray(0x6201) { (it * 13 + 9).toByte() }
        for (len in listOf(100, 300, 301)) {
            val c = QmcCipher.fromRaw(key(0, len)); val e = QmcEncoder.encrypt(c, plain)
            for (at in listOf(0, 1, 127, 128, 129, 255, 256, 0x147f, 0x1480, 0x2001, 0x4101, plain.size - 1)) {
                val n = minOf(733, plain.size - at); val out = ByteArray(e.size)
                // Only overwrite the requested span; other bytes are deliberately sentinel bytes.
                for (i in at until at + n) out[i] = e[i]
                c.decrypt(at.toLong(), out, at, at + n)
                assertEquals("len=$len at=$at", plain.sliceArray(at until at + n).toList(), out.sliceArray(at until at + n).toList())
            }
        }
    }
    @Test fun qmc2Footers() {
        val plain = ByteArray(5000) { (it * 7 + 1).toByte() }
        for (format in listOf("mflac", "mgg", "mflac0", "mflach")) for (kind in listOf(FooterKind.V1, FooterKind.QTAG, FooterKind.MUSICEX)) {
            val raw = key(4, 100); val ekey = b64(raw); val enc = QmcEncoder.encrypt(QmcCipher.fromRaw(raw), plain)
            val bytes = when (kind) { FooterKind.V1 -> QmcEncoder.appendV1(enc, raw); FooterKind.QTAG -> QmcEncoder.appendQTag(enc, ekey, "998877"); else -> QmcEncoder.appendMusicex(enc, 998877, "00TestMid", "嵌入歌名.$format") }
            val l = engine.inspect(BytesSource(bytes), "x.$format"); assertEquals("$format/$kind", kind, l.footer); assertEquals(5000L, l.audioBytes)
            equalsBytes(plain, decode("x.$format", bytes, if (kind == FooterKind.MUSICEX) ekey else null), "$format/$kind")
            if (kind == FooterKind.MUSICEX) { assertEquals("00TestMid", l.mid); assertEquals("998877", l.songId); assertTrue(l.fileName.startsWith("嵌入歌名")) }
            if (kind == FooterKind.QTAG) assertEquals("998877", l.songId)
        }
    }
    @Test fun missingKeyAndInvalidTrailer() {
        val f = QmcEncoder.appendMusicex(ByteArray(32), 765, "midA", "未知歌手.mflac"); val l = engine.inspect(BytesSource(f), "a.mflac")
        assertEquals("765", l.songId); assertEquals("midA", l.mid)
        try { decode("a.mflac", f); fail("must reject no key") } catch (e: QmcFailure) { assertEquals(DecodeFailure.KEY_REQUIRED, e.reason) }
        f[f.size - 16] = -1; f[f.size - 12] = -1; try { engine.inspect(BytesSource(f), "a.mflac"); fail("bad footer") } catch (_: QmcFailure) {}
    }
    @Test fun realMp3FlacOgg() {
        for (ext in listOf("mp3", "flac", "ogg")) for (stem in listOf("tone-a", "tone-b")) {
            val orig = host("sources/$stem.$ext"); val suffix = if (ext == "flac") "qmcflac" else if (ext == "mp3") "qmc0" else "qmcogg"
            val encrypted = QmcEncoder.encryptQmc1(orig)
            // We must fill the full ciphertext because the test decoder reads the full file.
            val dec = decode("x.$suffix", encrypted); equalsBytes(orig, dec, "$ext/$stem QMC1")
            if (ext == "mp3") assertTrue("mp3", Mp3Container.strict(orig)) else if (ext == "ogg") assertTrue("ogg CRC", OggContainer.check(orig, orig.size) {}) else assertTrue("flac", orig.copyOfRange(0,4).contentEquals("fLaC".toByteArray()) && orig.size==host("sources/tone-a.flac").let { if(stem=="tone-a") it.size else host("sources/tone-b.flac").size })
        }
    }
    @Test fun rawQmc2WholeFiles() {
        for (ext in listOf("mp3", "flac", "ogg")) for (stem in listOf("tone-a", "tone-b")) {
            val orig = host("sources/$stem.$ext"); for (len in listOf(100, 300, 301)) {
                val raw = key(6, len); val enc = QmcEncoder.encrypt(QmcCipher.fromRaw(raw), orig)
                val out = decode("x.mflac", enc, b64(raw)); equalsBytes(orig, out, "$ext/$stem key=$len")
                if (ext == "flac" && stem == "tone-a" && len == 301) assertEquals(orig.toList(), out.toList())
            }
        }
    }
    @Test fun qmc2ActualKeyFormats() {
        for (len in listOf(100, 301)) { val raw = key(6, len); val enc = QmcEncoder.encrypt(QmcCipher.fromRaw(raw), byteArrayOf(1,2,3)); val tag = QmcEncoder.appendQTag(enc, b64(raw), "1"); val v1 = QmcEncoder.appendV1(enc, raw); equalsBytes(byteArrayOf(1,2,3), decode("x.mgg", tag), "tag $len"); equalsBytes(byteArrayOf(1,2,3), decode("x.mgg", v1), "v1 $len") }
    }
    @Test fun mflac2AndMgg2UseQmc2PipelineAndSTag() {
        val flac = host("sources/tone-b.flac")
        val ogg = host("sources/tone-b.ogg")
        val raw = key(8, 100)
        val ekey = b64(raw)
        for ((name, stag) in listOf("track.mflac2" to false, "track.mgg2" to false, "track.mflac1" to false, "track.mflac4" to false)) {
            val isOgg = name.endsWith("mgg2")
            val plain = if (isOgg) ogg else flac
            val encrypted = QmcEncoder.encrypt(QmcCipher.fromRaw(raw), plain)
            val bytes = if (isOgg) QmcEncoder.appendQTag(encrypted, ekey, "998877") else QmcEncoder.appendV1(encrypted, raw)
            val layout = engine.inspect(BytesSource(bytes), name)
            assertEquals(name + " QMC2", true, layout.format.qmc2)
            assertEquals(name + " container", if (isOgg) ContainerKind.OGG else ContainerKind.FLAC, layout.format.kind)
            assertEquals(name + " footer", if (isOgg) FooterKind.QTAG else FooterKind.V1, layout.footer)
            assertEquals(name + " plain", plain.toList(), decode(name, bytes, if (isOgg) ekey else null).toList())
        }
        // Real mobile filenames have a second '.flac' suffix and STag metadata with no inline ekey.
        val st = QmcEncoder.appendSTag(QmcEncoder.encrypt(QmcCipher.fromRaw(raw), flac), "003d3nL11zGwTG", "105702833")
        val mobile = "Artist - Song [mqms2].mflac2.flac"
        assertEquals("mflac2", QmcFormat.fromName(mobile)?.wireName)
        assertEquals("flac", QmcFormat.fromName(mobile)?.extension)
        assertEquals("mgg2", QmcFormat.fromName("x.mgg2.ogg")?.wireName)
        assertEquals("mflac4", QmcFormat.fromName("x.mflac4.flac")?.wireName)
        val stLayout = engine.inspect(BytesSource(st), mobile)
        assertEquals(FooterKind.STAG, stLayout.footer)
        assertEquals("105702833", stLayout.songId)
        assertEquals("003d3nL11zGwTG", stLayout.mid)
        assertEquals(null, QmcLayoutReader.inlineKey(stLayout, BytesSource(st)))
        try { decode(mobile, st); fail("STag must require an account ekey, not trust the metadata token") } catch (e: QmcFailure) { assertEquals(DecodeFailure.KEY_REQUIRED, e.reason) }
    }

}
