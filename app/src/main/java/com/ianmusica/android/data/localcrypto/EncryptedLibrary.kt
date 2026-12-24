package com.ianmusica.android.data.localcrypto

import android.content.Context
import android.net.Uri
import com.ianmusica.android.di.ApplicationScope
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 只读扫描设备上可见的加密音频（系统媒体库自动发现 + 历史已授权来源），把歌名/歌手/容器信息发布到
 * [EncryptedMediaStore] 的索引中；播放时由播放器流式即时解密，不在此处预先解密任何文件。
 */
@Singleton
class EncryptedLibrary @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sources: LocalSourceStore,
    private val store: EncryptedMediaStore,
    @ApplicationScope private val scope: kotlinx.coroutines.CoroutineScope,
) {
    private val engine = QmcEngine()
    private val scanMutex = Mutex()
    private val rescanQueued = AtomicBoolean(false)
    private val scanActive = AtomicBoolean(false)

    init { refresh() }

    fun refresh() {
        rescanQueued.set(true)
        scope.launch(Dispatchers.IO) {
            scanMutex.withLock {
                if (rescanQueued.getAndSet(false)) {
                    scanActive.set(true)
                    try { rescan() } finally { scanActive.set(false) }
                }
            }
        }
    }

    /** 恢复队列早于索引扫描完成时，等本次扫描把目标歌曲发布出来；已存在则立刻返回。 */
    suspend fun awaitTrack(localId: String, timeoutMs: Long = 12_000L): EncryptedTrack? {
        store.findTrack(localId)?.let { return it }
        if (!scanActive.get()) refresh()
        return kotlinx.coroutines.withTimeoutOrNull(timeoutMs) {
            store.index
                .map { rows -> rows.firstOrNull { it.localId == localId } }
                .filterNotNull()
                .first()
        }
    }

    private fun rescan() {
        val rows = ArrayList<EncryptedTrack>()
        val seen = HashSet<String>()
        var count = 0
        try {
            for (src in sources.list()) {
                try {
                    for (e in sources.entries(src)) {
                        val fmt = QmcFormat.fromName(e.name) ?: continue
                        if (e.size <= 0L || e.size > MAX_DECODED_BYTES) continue
                        val sig = e.name + "|" + e.size + "|" + e.modified
                        if (!seen.add(sig)) continue
                        count++
                        val id = sources.idFor(src, e)
                        val stored = sources.uriOf(id)
                        val uri = stored ?: e.uri
                        if (stored == null) sources.remember(LocalSource(id, e.name, false), uri)
                        inspect(id, uri, e, fmt)?.let { rows.add(it) }
                        if (count % 8 == 0) store.publishIndex(rows.toList())
                    }
                } catch (_: SecurityException) {
                    // 来源授权已失效：跳过该来源，其余来源继续扫描
                } catch (_: Exception) {
                    // 单个来源读取失败时保留已识别的歌曲
                }
            }
            // 自动纳入系统媒体库可见的加密文件（如 QQMusic/song），无需手动选择文件夹。
            runCatching {
                for (e in sources.mediaStoreEncryptedEntries()) {
                    val fmt = QmcFormat.fromName(e.name) ?: continue
                    val sig = e.name + "|" + e.size + "|" + e.modified
                    if (!seen.add(sig)) continue
                    count++
                    val src = LocalSource("media:" + e.id, e.name, false)
                    val uri = e.uri
                    val id = sources.idFor(src, e)
                    if (sources.uriOf(id) == null) sources.remember(LocalSource(id, e.name, false), uri)
                    inspect(id, uri, e, fmt)?.let { rows.add(it) }
                }
            }
        } finally {
            rows.sortBy { it.fileName.lowercase() }
            store.publishIndex(rows.toList())
        }
    }

    private fun inspect(id: String, uri: Uri, e: DocumentEntry, fmt: QmcFormat): EncryptedTrack? {
        var source: QmcSource? = null
        var layout: QmcLayout? = null
        var need = TrackNeed.UNKNOWN
        var note = ""
        val fallback = cleanDisplayTitle(e.name, fmt)
        try {
            val opened = openAndroidSource(context.contentResolver, uri.toString(), e.size)
            source = opened
            val first = QmcLayoutReader.read(opened, 0, minOf(16, e.size).toInt())
            val plain = first.size >= 4 && (
                first.copyOfRange(0, 4).contentEquals("fLaC".toByteArray()) ||
                    first.copyOfRange(0, 4).contentEquals("OggS".toByteArray()) ||
                    first.copyOfRange(0, 3).contentEquals("ID3".toByteArray())
                )
            if (plain) {
                need = TrackNeed.UNSUPPORTED
                note = "普通音频，无需解密"
            } else {
                val l = engine.inspect(opened, e.name)
                layout = l
                if (!fmt.qmc2) need = TrackNeed.READY
                else if (l.footer == FooterKind.STAG) { need = TrackNeed.NEED_KEY; note = "新版 STag 密钥需账号授权" }
                else if (l.footer == FooterKind.UNKNOWN) { need = TrackNeed.NEED_KEY; note = "需要有效 ekey 或登录 QQ 音乐" }
                else {
                    val key = QmcLayoutReader.inlineKey(l, opened)
                    if (key == null) { need = TrackNeed.NEED_KEY; note = "此文件不含 ekey，需要账号密钥" }
                    else try {
                        val cipher = engine.cipher(l, opened, key)
                        val bytes = ByteArray(minOf(32, e.size).toInt())
                        if (opened.read(0, bytes, bytes.size) != bytes.size) throw QmcFailure(DecodeFailure.MALFORMED)
                        need = if (QmcProbe.check(cipher, l, bytes)) TrackNeed.READY else TrackNeed.NEED_KEY
                        if (need != TrackNeed.READY) note = "密钥不能解开该文件，请取得新的 ekey"
                    } catch (_: QmcFailure) { need = TrackNeed.NEED_KEY; note = "内嵌密钥需刷新或无效" }
                }
            }
        } catch (f: QmcFailure) {
            need = if (f.reason == DecodeFailure.MALFORMED || f.reason == DecodeFailure.UNSUPPORTED) TrackNeed.CORRUPT else TrackNeed.UNKNOWN
            note = if (f.reason == DecodeFailure.MALFORMED) "尾部或文件异常" else "暂不支持该版本"
        } catch (_: SecurityException) {
            need = TrackNeed.UNKNOWN
            note = "来源授权已失效"
        } catch (_: Exception) {
            need = TrackNeed.UNKNOWN
            note = "无法读取加密音乐"
        } finally {
            runCatching { (source as? AutoCloseable)?.close() }
        }
        val l = layout ?: return null
        val cleaned = com.ianmusica.android.data.repository.LocalTrackMetadataParser.cleanEncryptedTrackTitle(
            layoutFileName = l.fileName,
            displayFileName = e.name,
        )
        return EncryptedTrack(id, uri, e.name, cleaned.title, cleaned.artist, "", fmt, l.footer, l.mid, l.songId, e.size, e.modified, need, note)
    }

    private fun cleanDisplayTitle(name: String, @Suppress("UNUSED_PARAMETER") fmt: QmcFormat): String =
        com.ianmusica.android.data.repository.LocalTrackMetadataParser.stripAudioExtensionsAndNoise(name)
            .ifBlank { name }
}
