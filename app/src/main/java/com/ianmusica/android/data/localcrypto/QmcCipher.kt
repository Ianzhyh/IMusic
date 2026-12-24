package com.ianmusica.android.data.localcrypto

import java.nio.charset.StandardCharsets
import java.util.Base64

/** Port of ownlight6/qmc-decoder @ 293bdc262a2f and tc_tea 0.1.4 (GPL-3.0). Pure in-memory primitives. */
internal class QmcCipher private constructor(private val shortKey: ByteArray?, private val rc4: State?, private val qmc1: Boolean) {
    private class State(val s: ByteArray, val key: ByteArray, val hash: Long)
    companion object {
        private const val PERIOD = 0x7fffL
        private const val SEGMENT = 0x1400
        private val QMC1 = intArrayOf(
            0xc3,0x4a,0xd6,0xca,0x90,0x67,0xf7,0x52,0xd8,0xa1,0x66,0x62,0x9f,0x5b,0x09,0x00,
            0xc3,0x5e,0x95,0x23,0x9f,0x13,0x11,0x7e,0xd8,0x92,0x3f,0xbc,0x90,0xbb,0x74,0x0e,
            0xc3,0x47,0x74,0x3d,0x90,0xaa,0x3f,0x51,0xd8,0xf4,0x11,0x84,0x9f,0xde,0x95,0x1d,
            0xc3,0xc6,0x09,0xd5,0x9f,0xfa,0x66,0xf9,0xd8,0xf0,0xf7,0xa0,0x90,0xa1,0xd6,0xf3,
        )
        fun qmc1(): QmcCipher = QmcCipher(null, null, true)
        private fun qmc1Mask(offset: Long): Int {
            val low = (offset % PERIOD).toInt() and 0x7f
            return QMC1[if (low > 63) (0x80 - low) and 63 else low]
        }
        private fun keyWords(k: ByteArray): IntArray = IntArray(4) { i -> ((k[i*4].toInt() and 255) shl 24) or ((k[i*4+1].toInt() and 255) shl 16) or ((k[i*4+2].toInt() and 255) shl 8) or (k[i*4+3].toInt() and 255) }
        private fun headerTeaKey(header: ByteArray): IntArray {
            val seed = intArrayOf(0x69,0x56,0x46,0x38,0x2b,0x20,0x15,0x0b)
            return IntArray(4) { i -> (seed[i*2] shl 24) or ((header[i*2].toInt() and 255) shl 16) or (seed[i*2+1] shl 8) or (header[i*2+1].toInt() and 255) }
        }
        private fun teaBlock(v: IntArray, k: IntArray, decrypt: Boolean) {
            if (decrypt) { var sum = -0x61c88647 * 16; repeat(16) { v[1] -= ((v[0] shl 4) + k[2]) xor (v[0] + sum) xor ((v[0] ushr 5) + k[3]); v[0] -= ((v[1] shl 4) + k[0]) xor (v[1] + sum) xor ((v[1] ushr 5) + k[1]); sum += 0x61c88647 } }
            else { var sum = 0; repeat(16) { sum += -0x61c88647; v[0] += ((v[1] shl 4) + k[0]) xor (v[1] + sum) xor ((v[1] ushr 5) + k[1]); v[1] += ((v[0] shl 4) + k[2]) xor (v[0] + sum) xor ((v[0] ushr 5) + k[3]) } }
        }
        private fun readWord(b: ByteArray, at: Int): Int = ((b[at].toInt() and 255) shl 24) or ((b[at+1].toInt() and 255) shl 16) or ((b[at+2].toInt() and 255) shl 8) or (b[at+3].toInt() and 255)
        private fun putBlock(b: ByteArray, at: Int, v: IntArray) { for (j in 0..1) for (i in 0..3) b[at + j*4 + i] = (v[j] ushr ((3-i)*8)).toByte() }
        /** tc_tea 0.1.4 decrypt: 16 rounds, encrypted block xor previous block, then ciphertext xor; zero-byte tail. */
        internal fun tcTeaDecrypt(body: ByteArray, key: IntArray): ByteArray? {
            if (body.size < 16 || body.size % 8 != 0) return null; val orig = body.copyOf(); val out = body.copyOf(); val v = IntArray(2)
            for (at in out.indices step 8) { if (at >= 8) for (i in at until at+8) out[i] = (out[i].toInt() xor (out[i-8].toInt() and 255)).toByte(); v[0] = readWord(out,at); v[1] = readWord(out,at+4); teaBlock(v,key,true); putBlock(out,at,v) }
            for (i in 8 until out.size) out[i] = (out[i].toInt() xor (orig[i-8].toInt() and 255)).toByte()
            for (i in out.size - 7 until out.size) if (out[i].toInt() != 0) return null
            val pad = out[0].toInt() and 7; val start = 3 + pad; val end = out.size - 7; return if (end >= start) out.copyOfRange(start,end) else null
        }
        /** tc_tea 0.1.4 encrypt: random header length = 1 + pad + 2; first block IV1 is pre-encryption block 0. */
        internal fun tcTeaEncrypt(plain: ByteArray, key: IntArray, initialPad: Int = 0, salt: ByteArray = ByteArray(2)): ByteArray {
            val total0 = plain.size + 10; val pad = (8 - (total0 and 7)) and 7; val n = total0 + pad; val header = 3 + pad
            val p = ByteArray(n); p[0] = pad.toByte(); plain.copyInto(p, header)
            if (salt.isNotEmpty()) p[1 + pad] = salt[0]
            val c = ByteArray(n); val iv1 = ByteArray(n); p.copyInto(iv1, 0, 0, minOf(8, n))
            val v = IntArray(2); v[0] = readWord(p,0); v[1] = readWord(p,4); teaBlock(v,key,false); putBlock(c,0,v)
            for (at in 8 until n step 8) {
                for (i in 0..7) { val t = (p[at+i].toInt() xor (c[at-8+i].toInt() and 255)).toByte(); c[at+i] = t; iv1[at+i] = t }
                v[0] = readWord(c,at); v[1] = readWord(c,at+4); teaBlock(v,key,false); putBlock(c,at,v)
                for (i in 0..7) c[at+i] = (c[at+i].toInt() xor (iv1[at-8+i].toInt() and 255)).toByte()
            }
            return c
        }
        internal fun encryptTeaV1(key: ByteArray): String {
            if (key.size < 8 || key.size > 512) throw QmcFailure(DecodeFailure.KEY_INVALID)
            val header = key.copyOfRange(0,8); val body = key.copyOfRange(8,key.size)
            if (body.isEmpty()) return Base64.getEncoder().encodeToString(key)
            return Base64.getEncoder().encodeToString(header + tcTeaEncrypt(body, headerTeaKey(header)))
        }
        internal fun encryptTeaV2(key: ByteArray): String {
            // Upstream EncV2 decrypts to a Base64-encoded EncV1 ekey, not to raw key bytes.
            val v1Utf8 = encryptTeaV1(key).toByteArray(StandardCharsets.US_ASCII)
            val inner = tcTeaEncrypt(v1Utf8, keyWords("**#!(#$%&^a1cZ,T".toByteArray()))
            val outer = tcTeaEncrypt(inner, keyWords("386ZJY!@#*$%^&)(".toByteArray()))
            return Base64.getEncoder().encodeToString("QQMusic EncV2,Key:".toByteArray() + outer)
        }
        internal fun rawKeyWords(key: ByteArray): IntArray = keyWords(key)
        internal fun decryptTcTea(body: ByteArray, key: ByteArray): ByteArray? = tcTeaDecrypt(body, keyWords(key))
        private fun b64(s: String): ByteArray = try { Base64.getDecoder().decode(s.trim('\u0000').trim()) } catch (_: IllegalArgumentException) { throw QmcFailure(DecodeFailure.KEY_INVALID) }
        internal fun deriveKey(encoded: String): ByteArray {
            var raw = b64(encoded); if (raw.isEmpty()) throw QmcFailure(DecodeFailure.KEY_INVALID)
            val prefix = "QQMusic EncV2,Key:".toByteArray(StandardCharsets.US_ASCII)
            if (raw.size > prefix.size && raw.copyOfRange(0,prefix.size).contentEquals(prefix)) {
                val stage1 = tcTeaDecrypt(raw.copyOfRange(prefix.size,raw.size), keyWords("386ZJY!@#*$%^&)(".toByteArray())) ?: throw QmcFailure(DecodeFailure.KEY_INVALID)
                val stage2 = tcTeaDecrypt(stage1, keyWords("**#!(#$%&^a1cZ,T".toByteArray())) ?: throw QmcFailure(DecodeFailure.KEY_INVALID)
                raw = b64(String(stage2, StandardCharsets.UTF_8))
            }
            if (raw.size < 8 || raw.size > 1024) throw QmcFailure(DecodeFailure.KEY_INVALID)
            val decoded = if (raw.size > 8) tcTeaDecrypt(raw.copyOfRange(8, raw.size), headerTeaKey(raw.copyOfRange(0, 8))) else null
            val final = if (decoded != null) raw.copyOfRange(0, 8) + decoded else raw
            if (final.size < 8 || final.size > 512) throw QmcFailure(DecodeFailure.KEY_INVALID)
            return final

        }
        internal fun rawCipherForTest(encoded: String): QmcCipher = fromRaw(b64(encoded))
        internal fun fromRaw(key: ByteArray): QmcCipher { if (key.isEmpty() || key.size > 512) throw QmcFailure(DecodeFailure.KEY_INVALID)
            if (key.size <= 300) return QmcCipher(key, null, false)
            val n = key.size; val s = ByteArray(n) { it.toByte() }; var j = 0; for (i in 0 until n) { j = (j + (s[i].toInt() and 255) + (key[i].toInt() and 255)) % n; val t = s[i]; s[i] = s[j]; s[j] = t }; var hash = 1L; for (b in key) { val v = (b.toInt() and 255).toLong(); if (v == 0L) continue; val next = (hash * v) and 0xffffffffL; if (next == 0L || next <= hash) break; hash = next }; return QmcCipher(null, State(s,key,hash), false) }
        fun fromEkey(encoded: String): QmcCipher = fromRaw(deriveKey(encoded))
    }
    val isQmc1: Boolean get() = qmc1
    val rawKey: ByteArray? get() = shortKey ?: rc4?.key
    fun decrypt(offset: Long, bytes: ByteArray, from: Int = 0, until: Int = bytes.size) {
        require(offset >= 0 && from >= 0 && until in from..bytes.size)
        if (qmc1) { for (i in from until until) bytes[i] = (bytes[i].toInt() xor qmc1Mask(offset + i - from)).toByte(); return }
        val mapKey = shortKey
        if (mapKey != null) {
            var abs = offset
            for (i in from until until) { val p = (abs % PERIOD).toInt(); val h = (p*p + 71214) % mapKey.size; val r = (h + 4) and 7; val v = mapKey[h].toInt() and 255; bytes[i] = (bytes[i].toInt() xor (((v shl r) or (v ushr r)) and 255)).toByte(); abs++ }
            return
        }
        val r = rc4 ?: error("missing key material"); var abs = offset; var i = from
        fun segHash(id: Long, seed: Int): Long = ((r.hash.toDouble() / ((id + 1).toDouble() * seed)) * 100.0).toLong()
        while (i < until && abs < 0x80) {
            val k1 = r.key[(abs % r.key.size).toInt()].toInt() and 255
            // Rust casts +inf to u64::MAX; its residue modulo the key length differs from Long.MAX_VALUE.
            val sk = if (k1 == 0) (ULong.MAX_VALUE % r.key.size.toULong()).toInt() else (segHash(abs, k1) % r.key.size).toInt()
            bytes[i] = (bytes[i].toInt() xor (r.key[sk].toInt() and 255)).toByte(); i++; abs++
        }
        while (i < until) {
            val seg = abs / SEGMENT; val small = (seg and 0x1ff).toInt(); val rem = (abs % SEGMENT).toInt(); val take = minOf(until - i, SEGMENT - rem)
            var discard = ((segHash(seg, r.key[small].toInt() and 255) and 0x1ff).toInt() + rem)
            val s = r.s.copyOf(); val n = s.size; var j = 0; var k = 0
            fun next(): Byte { j = (j + 1) % n; k = ((s[j].toInt() and 255) + k) % n; val t = s[j]; s[j] = s[k]; s[k] = t; return s[((s[j].toInt() and 255) + (s[k].toInt() and 255)) % n] }
            repeat(discard) { next() }; for (at in i until i + take) bytes[at] = (bytes[at].toInt() xor (next().toInt() and 255)).toByte(); abs += take; i += take
        }
    }
}
