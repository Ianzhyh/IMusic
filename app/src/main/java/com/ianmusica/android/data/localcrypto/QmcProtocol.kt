package com.ianmusica.android.data.localcrypto

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

class QmcFormat(val wireName: String, val extension: String, val kind: ContainerKind, val qmc2: Boolean) {
    companion object {
        val QMC1 = listOf(QmcFormat("qmc0", "mp3", ContainerKind.MP3, false), QmcFormat("qmc3", "mp3", ContainerKind.MP3, false), QmcFormat("qmc2", "ogg", ContainerKind.OGG, false), QmcFormat("qmcogg", "ogg", ContainerKind.OGG, false), QmcFormat("qmcflac", "flac", ContainerKind.FLAC, false))
        // QQ Music mobile files often look like 'song [mqms2].mflac2.flac' or 'song [mqms2].mflac4.flac'. The encrypted wire suffix is the last QMC token in the name, not always the final extension.
        val QMC2 = (listOf("mgg", "mgg0", "mgg1", "mggl", "mgg2").map { QmcFormat(it, "ogg", ContainerKind.OGG, true) } + listOf("mflac", "mflac0", "mflach", "mflac1", "mflac2", "mflac3", "mflac4", "mflac5").map { QmcFormat(it, "flac", ContainerKind.FLAC, true) })
        private val formats = QMC1 + QMC2
        private val known = formats.associateBy { it.wireName }
        fun fromName(name: String): QmcFormat? {
            val lower = name.lowercase(java.util.Locale.ROOT)
            val tokens = lower.split('.').drop(1)
            for (token in tokens) known[token]?.let { return it }
            // Older/plain names end with the QMC token as their last extension.
            val ext = lower.substringAfterLast('.')
            return known[ext]
        }
    }
}
enum class ContainerKind { MP3, FLAC, OGG }
enum class FooterKind { NONE, V1, QTAG, STAG, MUSICEX, UNKNOWN }
enum class DecodeFailure { MALFORMED, KEY_REQUIRED, KEY_INVALID, UNSUPPORTED, IO, CANCELLED, VERIFICATION, NOT_ENCRYPTED }
class QmcFailure(val reason: DecodeFailure) : Exception(reason.name)
internal const val MAX_DECODED_BYTES = 512L * 1024 * 1024

/** Read-only view of source bytes; no API allows writes to the user's file. */
interface QmcSource {
    val size: Long
    fun read(offset: Long, target: ByteArray, count: Int): Int
}
data class QmcLayout(val format: QmcFormat, val footer: FooterKind, val audioBytes: Long, val qtagBytes: Long = 0, val v1KeySize: Int = 0, val mid: String = "", val fileName: String = "", val songId: String = "")

/** Looks only at bounded head/tail. Rejects impossible framing lengths without allocation. */
internal object QmcLayoutReader {
    private const val MAX_TRAILER = 1 shl 20
    internal fun read(source: QmcSource, offset: Long, count: Int): ByteArray {
        if (offset < 0 || count < 0 || count > MAX_TRAILER || offset > source.size - count.toLong()) throw QmcFailure(DecodeFailure.MALFORMED)
        val out = ByteArray(count); var done = 0
        while (done < count) { val n = try { source.read(offset + done, out, count - done) } catch (_: Exception) { -1 }; if (n <= 0 || n > count - done) throw QmcFailure(DecodeFailure.IO); done += n }
        return out
    }
    private fun indexOfComma(b: ByteArray, start: Int): Int { for (i in start until b.size) if (b[i] == ','.code.toByte()) return i; return -1 }
    private fun utf16(bytes: ByteArray, offset: Int, length: Int): String {
        val end = minOf(bytes.size, offset + length); var i = offset; val out = StringBuilder(48)
        while (i + 1 < end) { val c = ((bytes[i].toInt() and 255) or (bytes[i+1].toInt() shl 8)).toChar(); if (c == '\u0000') break; if (c.code >= 0x20) out.append(c); i += 2 }; return out.toString().trim()
    }
    fun inspect(source: QmcSource, format: QmcFormat): QmcLayout {
        val size = source.size; if (size < 8 || size > MAX_DECODED_BYTES) throw QmcFailure(DecodeFailure.UNSUPPORTED)
        if (!format.qmc2) return QmcLayout(format, FooterKind.NONE, size)
        val tailLen = minOf(size, MAX_TRAILER.toLong()).toInt(); val tail = read(source, size - tailLen, tailLen)
        val tailBytes = tail.copyOfRange(tailLen - 8, tailLen)
        if (tailBytes.contentEquals("musicex\u0000".toByteArray(StandardCharsets.US_ASCII))) {
            if (tailLen < 32) throw QmcFailure(DecodeFailure.MALFORMED)
            val trailer = ByteBuffer.wrap(tail, tailLen - 16, 16).order(ByteOrder.LITTLE_ENDIAN); val declared = trailer.int; val version = trailer.int
            if (version != 1 || declared < 32 || declared > tailLen) throw QmcFailure(DecodeFailure.MALFORMED)
            val start = tailLen - declared; val sid = ByteBuffer.wrap(tail, start, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xffffffffL
            return QmcLayout(format, FooterKind.MUSICEX, size - declared, mid = utf16(tail, start + 12, 60), fileName = utf16(tail, start + 72, 68), songId = if (sid > 0) sid.toString() else "")
        }
        val tag = String(tailBytes, 4, 4, StandardCharsets.US_ASCII)
        if (tag == "QTag" || tag == "STag") {
            if (tailLen < 20) throw QmcFailure(DecodeFailure.MALFORMED)
            val ms = ByteBuffer.wrap(tail, tailLen - 8, 4).order(ByteOrder.BIG_ENDIAN).int
            if (ms < 8 || ms > tailLen - 8) throw QmcFailure(DecodeFailure.MALFORMED)
            val meta = tail.copyOfRange(tailLen - 8 - ms, tailLen - 8)
            if (tag == "STag") {
                // STag is newer metadata-only footer (e.g. mobile mflac2.flac): fields look like "<id>,<version>,<encrypted token>".
                // Unlike QTag, the third field is not a plain inline ekey. Keep identity bounded and require an account key.
                if (meta.isEmpty()) throw QmcFailure(DecodeFailure.MALFORMED)
                val rawText = String(meta, StandardCharsets.UTF_8).trimEnd('\u0000',' ','\r','\n')
                val text = rawText.trimStart('\u0000',' ','\r','\n')
                val fields = text.split(',')
                val sid = fields.getOrNull(0)?.trim().orEmpty().takeIf { it.isNotEmpty() && it.all { c -> c in '0'..'9' } }.orEmpty()
                // STag v2: "<songId>,<version>,<mediaMid>" (the third field is a resource identifier, not a key).
                val mediaId = fields.getOrNull(2)?.trim().orEmpty().takeIf { it.matches(Regex("[A-Za-z0-9_+]{8,64}")) }.orEmpty()
                return QmcLayout(format, FooterKind.STAG, size - 8 - ms, qtagBytes = ms.toLong() + 8, mid = mediaId, songId = sid)
            }
            val first = indexOfComma(meta, 0); val second = if (first >= 0) indexOfComma(meta, first + 1) else -1
            if (first <= 0 || second <= first) throw QmcFailure(DecodeFailure.MALFORMED)
            val sid = String(meta, first + 1, second - first - 1, StandardCharsets.US_ASCII).trim()
            if (!sid.all { it in '0'..'9' }) throw QmcFailure(DecodeFailure.MALFORMED)
            return QmcLayout(format, FooterKind.QTAG, size - 8 - ms, qtagBytes = ms.toLong() + 8, songId = sid.takeIf { it != "0" }.orEmpty())
        }
        val ks = ByteBuffer.wrap(tail, tailLen - 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
        if (ks in 1..512 && ks + 4 < size) return QmcLayout(format, FooterKind.V1, size - 4 - ks, v1KeySize = ks)
        return QmcLayout(format, FooterKind.UNKNOWN, size)
    }
    fun inlineKey(layout: QmcLayout, source: QmcSource): String? = when (layout.footer) {
        FooterKind.QTAG -> { val meta = read(source, source.size - layout.qtagBytes, layout.qtagBytes.toInt() - 8); String(meta, 0, indexOfComma(meta, 0), StandardCharsets.UTF_8) }
        FooterKind.V1 -> java.util.Base64.getEncoder().encodeToString(read(source, layout.audioBytes, layout.v1KeySize))
        else -> null
    }
}
