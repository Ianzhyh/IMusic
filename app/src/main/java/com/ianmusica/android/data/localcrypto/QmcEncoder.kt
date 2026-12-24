package com.ianmusica.android.data.localcrypto

/** Synthetic-fixture encoder. It is never called on an imported source file or exported to the UI. */
internal object QmcEncoder {
    fun encrypt(cipher: QmcCipher, plain: ByteArray, offset: Long = 0): ByteArray = plain.copyOf().also { cipher.decrypt(offset, it) }
    fun encryptQmc1(plain: ByteArray): ByteArray = encrypt(QmcCipher.qmc1(), plain)
    fun appendV1(encrypted: ByteArray, rawKey: ByteArray): ByteArray = encrypted + rawKey + le32(rawKey.size)
    fun appendSTag(encrypted: ByteArray, token: String, songId: String): ByteArray {
        // Synthetic STag metadata mirrors mobile mflac2: "<songId>,2,<opaque token>" (not an inline ekey).
        val meta = (songId + ",2," + token).toByteArray(Charsets.UTF_8)
        return encrypted + meta + java.nio.ByteBuffer.allocate(4).order(java.nio.ByteOrder.BIG_ENDIAN).putInt(meta.size).array() + "STag".toByteArray()
    }
    fun appendQTag(encrypted: ByteArray, ekey: String, songId: String): ByteArray {
        val meta = (ekey + "," + songId + ",").toByteArray(Charsets.UTF_8)
        return encrypted + meta + java.nio.ByteBuffer.allocate(4).order(java.nio.ByteOrder.BIG_ENDIAN).putInt(meta.size).array() + "QTag".toByteArray()
    }
    fun appendMusicex(encrypted: ByteArray, songId: Long, mid: String, fileName: String): ByteArray {
        val metadata = ByteArray(0xe0)
        java.nio.ByteBuffer.wrap(metadata, 0, 4).order(java.nio.ByteOrder.LITTLE_ENDIAN).putInt(songId.toInt())
        utf16(metadata, 0x0c, mid, 60); utf16(metadata, 0x48, fileName, 68)
        val footerSize = metadata.size + 16
        return encrypted + metadata + le32(footerSize) + le32(1) + "musicex\u0000".toByteArray(Charsets.US_ASCII)
    }
    private fun le32(v: Int) = java.nio.ByteBuffer.allocate(4).order(java.nio.ByteOrder.LITTLE_ENDIAN).putInt(v).array()
    private fun utf16(target: ByteArray, at: Int, value: String, maxBytes: Int) { for ((i, c) in value.take((maxBytes - 2) / 2).withIndex()) { target[at + i * 2] = (c.code and 255).toByte(); target[at + i * 2 + 1] = (c.code ushr 8).toByte() } }
    private fun rawKey(header: ByteArray): IntArray = IntArray(4) { i -> ((header[i * 4].toInt() and 255) shl 24) or ((header[i * 4 + 1].toInt() and 255) shl 16) or ((header[i * 4 + 2].toInt() and 255) shl 8) or (header[i * 4 + 3].toInt() and 255) }
    private fun teaKey(header: ByteArray): IntArray {
        val seed = intArrayOf(0x69,0x56,0x46,0x38,0x2b,0x20,0x15,0x0b)
        return IntArray(4) { i -> (seed[i * 2] shl 24) or ((header[i * 2].toInt() and 255) shl 16) or (seed[i * 2 + 1] shl 8) or (header[i * 2 + 1].toInt() and 255) }
    }
    /** Mirror of tc-tea (10 rounds? No: the pinned crate is TEA with 16 rounds as upstream verified). */
    private fun encryptTcTea(value: ByteArray, key: ByteArray, header: Boolean = true): ByteArray {
        val k = if (header) teaKey(key) else rawKey(key)
        val pad = (8 - value.size % 8) % 8; val data = value.copyOf(value.size + pad); data.fill(pad.toByte(), value.size)
        for (i in data.indices step 8) {
            var l = ((data[i].toInt() and 255) shl 24) or ((data[i+1].toInt() and 255) shl 16) or ((data[i+2].toInt() and 255) shl 8) or (data[i+3].toInt() and 255)
            var r = ((data[i+4].toInt() and 255) shl 24) or ((data[i+5].toInt() and 255) shl 16) or ((data[i+6].toInt() and 255) shl 8) or (data[i+7].toInt() and 255)
            var sum = 0
            repeat(16) { sum += -0x61c88647; l += ((r shl 4) + k[0]) xor (r + sum) xor ((r ushr 5) + k[1]); r += ((l shl 4) + k[2]) xor (l + sum) xor ((l ushr 5) + k[3]) }
            for (j in 0..3) { data[i + 3 - j] = (l ushr (j * 8)).toByte(); data[i + 7 - j] = (r ushr (j * 8)).toByte() }
        }
        return data
    }
}
