package com.ianmusica.android.data.localcrypto

import java.io.OutputStream
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive

/** Shared codec for JVM tests and Android; decode uses fixed-size buffers and never writes the source. */
internal class QmcEngine {
    fun inspect(source: QmcSource, name: String): QmcLayout = QmcLayoutReader.inspect(source, QmcFormat.fromName(name) ?: throw QmcFailure(DecodeFailure.UNSUPPORTED))
    fun cipher(layout: QmcLayout, source: QmcSource, external: String? = null): QmcCipher = when {
        layout.format.qmc2 -> QmcCipher.fromEkey(external ?: QmcLayoutReader.inlineKey(layout, source) ?: throw QmcFailure(DecodeFailure.KEY_REQUIRED))
        else -> QmcCipher.qmc1()
    }
    suspend fun decode(layout: QmcLayout, source: QmcSource, cipher: QmcCipher, out: OutputStream, chunk: Int = 128 * 1024, progress: (Long) -> Unit = {}) {
        val total = layout.audioBytes
        if (total <= 0) throw QmcFailure(DecodeFailure.MALFORMED)
        if (total > source.size || total > MAX_DECODED_BYTES) throw QmcFailure(DecodeFailure.UNSUPPORTED)
        if (chunk !in 1..256 * 1024) throw QmcFailure(DecodeFailure.MALFORMED)
        if (!layout.format.qmc2 && layout.footer != FooterKind.NONE) throw QmcFailure(DecodeFailure.MALFORMED)
        if (cipher.isQmc1 != !layout.format.qmc2) throw QmcFailure(DecodeFailure.KEY_INVALID)
        val buf = ByteArray(chunk); var position = 0L
        while (position < total) {
            coroutineContext.ensureActive()
            val want = minOf(buf.size.toLong(), total - position).toInt()
            val got = source.read(position, buf, want)
            if (got < 0 || got > want) throw QmcFailure(DecodeFailure.IO)
            if (got == 0) throw QmcFailure(DecodeFailure.MALFORMED)
            cipher.decrypt(position, buf, 0, got)
            out.write(buf, 0, got); position += got; progress(position)
        }
        out.flush()
        if (position != total) throw QmcFailure(DecodeFailure.IO)
    }
    fun verifyHead(kind:ContainerKind,bytes:ByteArray):Boolean=when(kind){ContainerKind.MP3->Mp3Container.strict(bytes);ContainerKind.OGG->OggContainer.check(bytes,bytes.size){};ContainerKind.FLAC->FlacContainer.check(bytes,bytes.size){}}
}
