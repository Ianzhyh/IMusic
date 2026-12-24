package com.ianmusica.android.data.localcrypto

/**
 * 按播放位置即时光解密文：QMC 解密只依赖绝对偏移、无跨块状态，支持随机访问，
 * 因此无需先把整首歌解码落地，播放器读到哪就解到哪（点开即播、拖动进度直接重解该位置）。
 */
internal class QmcStreamReader(
    private val source: QmcSource,
    private val layout: QmcLayout,
    private val cipher: QmcCipher,
    chunkSize: Int = DEFAULT_CHUNK,
) {
    private val scratch = ByteArray(chunkSize.coerceIn(1, MAX_CHUNK))
    val size: Long = layout.audioBytes

    init {
        if (size <= 0 || size > source.size || size > MAX_DECODED_BYTES) throw QmcFailure(DecodeFailure.MALFORMED)
        if (!layout.format.qmc2 && layout.footer != FooterKind.NONE) throw QmcFailure(DecodeFailure.MALFORMED)
        if (cipher.isQmc1 != !layout.format.qmc2) throw QmcFailure(DecodeFailure.KEY_INVALID)
    }

    /** 从 [position] 解密读取到 [target] 的 [targetOffset] 起；流结束时返回 -1。 */
    fun read(position: Long, target: ByteArray, targetOffset: Int = 0, count: Int = target.size - targetOffset): Int {
        if (position < 0 || targetOffset < 0 || count < 0 || targetOffset + count > target.size) {
            throw IllegalArgumentException("invalid read range")
        }
        if (position >= size) return -1
        if (count == 0) return 0
        val want = minOf(count.toLong(), size - position, scratch.size.toLong()).toInt()
        val got = source.read(position, scratch, want)
        if (got < 0 || got > want) throw QmcFailure(DecodeFailure.IO)
        if (got == 0) throw QmcFailure(DecodeFailure.MALFORMED)
        cipher.decrypt(position, scratch, 0, got)
        scratch.copyInto(target, targetOffset, 0, got)
        return got
    }

    private companion object {
        const val DEFAULT_CHUNK = 128 * 1024
        const val MAX_CHUNK = 256 * 1024
    }
}
