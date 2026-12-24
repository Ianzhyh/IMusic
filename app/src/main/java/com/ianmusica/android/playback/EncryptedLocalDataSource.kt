package com.ianmusica.android.playback

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSpec
import com.ianmusica.android.data.localcrypto.ContainerKind
import com.ianmusica.android.data.localcrypto.DecodeFailure
import com.ianmusica.android.data.localcrypto.EncryptedLibrary
import com.ianmusica.android.data.localcrypto.EncryptedMediaStore
import com.ianmusica.android.data.localcrypto.EncryptedTrack
import com.ianmusica.android.data.localcrypto.LocalKeyStoreManager
import com.ianmusica.android.data.localcrypto.QmcCipher
import com.ianmusica.android.data.localcrypto.QmcFailure
import com.ianmusica.android.data.localcrypto.QmcLayout
import com.ianmusica.android.data.localcrypto.QmcLayoutReader
import com.ianmusica.android.data.localcrypto.QmcSource
import com.ianmusica.android.data.localcrypto.QmcStreamReader
import com.ianmusica.android.data.localcrypto.openAndroidSource
import com.ianmusica.android.network.EncryptedEkeyGateway
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import java.io.FileNotFoundException
import java.io.IOException
import javax.inject.Inject

internal class EncryptedPlaybackException(val code: String?, override val message: String) : IOException(message)

/**
 * 本地加密音频播放源：直接把密文当作播放器的随机访问流，按需即时解密，
 * 行为和普通本地文件完全一致（无需整曲预解密、无进度、无落地缓存）。
 */
@OptIn(UnstableApi::class)
class EncryptedLocalDataSource @Inject constructor(
    @ApplicationContext private val context: Context,
    private val store: EncryptedMediaStore,
    private val library: EncryptedLibrary,
    private val keyStore: LocalKeyStoreManager,
    private val ekey: EncryptedEkeyGateway,
) : BaseDataSource(false) {
    private var originalUri: Uri? = null
    private var source: QmcSource? = null
    private var reader: QmcStreamReader? = null
    private var position = 0L
    private var remaining = 0L

    override fun open(dataSpec: DataSpec): Long {
        close()
        originalUri = dataSpec.uri
        val localId = dataSpec.uri.lastPathSegment.orEmpty()
        val track = store.findTrack(localId) ?: runBlocking { library.awaitTrack(localId) }
            ?: throw EncryptedPlaybackException("MISSING", "找不到这首本地加密歌曲，请稍后重试")
        val opened = try {
            openAndroidSource(context.contentResolver, track.uri.toString(), track.size)
        } catch (_: SecurityException) {
            throw EncryptedPlaybackException("PERMISSION", "没有读取本地文件的权限，请检查存储权限")
        } catch (_: FileNotFoundException) {
            throw EncryptedPlaybackException("IO", "本地文件无法打开，可能已被移动或删除")
        } catch (_: IOException) {
            throw EncryptedPlaybackException("IO", "本地文件读取失败，请重试")
        }
        try {
            val layout = store.layoutFor(track, opened)
            val cipher = resolveCipher(track, layout, opened)
            reader = QmcStreamReader(opened, layout, cipher)
        } catch (e: Exception) {
            runCatching { (opened as? AutoCloseable)?.close() }
            throw when (e) {
                is EncryptedPlaybackException -> e
                is QmcFailure -> EncryptedPlaybackException(e.reason.name, decodeFailureMessage(e.reason))
                else -> EncryptedPlaybackException("IO", "本地加密歌曲读取失败，请重试")
            }
        }
        source = opened
        val size = reader?.size ?: 0L
        position = dataSpec.position.coerceAtLeast(0L)
        val available = (size - position).coerceAtLeast(0L)
        remaining = if (dataSpec.length != C.LENGTH_UNSET.toLong()) minOf(available, dataSpec.length) else available
        return remaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (remaining <= 0) return C.RESULT_END_OF_INPUT
        val active = reader ?: return C.RESULT_END_OF_INPUT
        val want = minOf(length.toLong(), remaining).toInt()
        val got = try {
            active.read(position, buffer, offset, want)
        } catch (e: QmcFailure) {
            throw EncryptedPlaybackException(e.reason.name, decodeFailureMessage(e.reason))
        }
        if (got <= 0) return C.RESULT_END_OF_INPUT
        position += got
        remaining -= got
        return got
    }

    override fun getUri(): Uri? = originalUri

    override fun getResponseHeaders(): Map<String, List<String>> = emptyMap()

    override fun close() {
        reader = null
        remaining = 0
        position = 0
        val active = source
        source = null
        runCatching { (active as? AutoCloseable)?.close() }
        originalUri = null
    }

    private fun resolveCipher(track: EncryptedTrack, layout: QmcLayout, source: QmcSource): QmcCipher {
        if (!track.format.qmc2) return QmcCipher.qmc1()
        val tried = HashSet<String>()
        fun accept(encoded: String?): QmcCipher? {
            val key = encoded?.trim().orEmpty()
            if (key.isEmpty() || !tried.add(key)) return null
            val cipher = try { QmcCipher.fromEkey(key) } catch (_: QmcFailure) { return null }
            return if (headMatches(cipher, layout, source)) cipher else null
        }
        accept(runCatching { QmcLayoutReader.inlineKey(layout, source) }.getOrNull())?.let { return it }
        accept(keyStore.findEkey(track))?.let { return it }
        if (track.songId.isBlank() || track.mid.isBlank()) {
            throw EncryptedPlaybackException("KEY_REQUIRED", "未识别到完整歌曲信息，无法请求解密密钥")
        }
        val result = runBlocking {
            withTimeoutOrNull(KEY_TIMEOUT_MS) { ekey.obtain(track, layout) }
        } ?: throw EncryptedPlaybackException("KEY_TIMEOUT", "获取歌曲密钥超时，请检查网络后重试")
        val key = result.ekey
            ?: throw EncryptedPlaybackException("KEY_REQUIRED", result.message.ifBlank { "未取得该歌曲的解密密钥，请稍后重试" })
        return accept(key) ?: throw EncryptedPlaybackException("KEY_INVALID", "密钥无效或不适用于此文件")
    }

    private fun headMatches(cipher: QmcCipher, layout: QmcLayout, source: QmcSource): Boolean {
        val n = minOf(16L, layout.audioBytes).toInt()
        if (n < 4) return false
        val head = ByteArray(n)
        if (source.read(0, head, n) != n) return false
        cipher.decrypt(0, head)
        return when (layout.format.kind) {
            ContainerKind.FLAC -> head.copyOfRange(0, 4).contentEquals("fLaC".toByteArray())
            ContainerKind.OGG -> head.copyOfRange(0, 4).contentEquals("OggS".toByteArray())
            ContainerKind.MP3 -> head.copyOfRange(0, 3).contentEquals("ID3".toByteArray()) ||
                ((head[0].toInt() and 255) == 255 && (head[1].toInt() and 0xE0) == 0xE0)
        }
    }

    private fun decodeFailureMessage(reason: DecodeFailure): String = when (reason) {
        DecodeFailure.KEY_REQUIRED -> "需要可用密钥：请登录 QQ 音乐账号后重试"
        DecodeFailure.KEY_INVALID -> "密钥无效或不适用于此文件"
        DecodeFailure.MALFORMED -> "文件尾部异常或音频不完整"
        DecodeFailure.UNSUPPORTED -> "暂不支持这个版本或文件过大"
        DecodeFailure.IO -> "读取本地文件失败，请重试"
        DecodeFailure.VERIFICATION -> "解密后校验失败，请检查音源"
        else -> "本地加密歌曲暂时无法播放，请重试"
    }

    private companion object {
        const val KEY_TIMEOUT_MS = 25_000L
    }
}
