package com.ianmusica.android.data.localcrypto

import android.net.Uri
import com.ianmusica.android.domain.Song
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

enum class TrackNeed { READY, NEED_KEY, NEED_LOGIN, UNSUPPORTED, CORRUPT, UNKNOWN }

data class EncryptedTrack(
    val localId: String,
    val uri: Uri,
    val fileName: String,
    val title: String,
    val artist: String,
    val album: String,
    val format: QmcFormat,
    val footer: FooterKind,
    val mid: String,
    val songId: String,
    val size: Long,
    val modified: Long,
    val need: TrackNeed,
    val note: String = "",
    val coverUrl: String = "",
    val coverLargeUrl: String = "",
    val artistMid: String = "",
    val albumMid: String = "",
    val durationSec: Int = 0,
    val matchedTitle: Boolean = false,
) {
    val key: String get() = "$localId:$size:$modified:${format.wireName}"
}

/** 加密文件与普通本地文件共用同一个歌曲模型：列表展示、点播、队列、上一首/下一首完全一致。 */
fun EncryptedTrack.asSong(): Song {
    val cleanTitle = com.ianmusica.android.data.repository.LocalTrackMetadataParser
        .stripAudioExtensionsAndNoise(title.ifBlank { fileName })
        .ifBlank { title.ifBlank { fileName } }
    val cleanArtist = com.ianmusica.android.data.repository.LocalTrackMetadataParser.cleanArtist(artist)
    return Song(
        id = "localcrypto:$localId",
        title = cleanTitle,
        artist = cleanArtist.ifBlank { "未知歌手" },
        albumUrl = coverUrl,
        albumUrlLarge = coverLargeUrl.ifBlank { coverUrl },
        albumName = album,
        artistId = artistMid,
        albumId = albumMid,
        interval = durationSec,
        localUri = playbackUri(localId),
    )
}

/** 播放器按该地址直接流式解密播放，无需任何预先解密步骤。 */
fun playbackUri(localId: String): String = "localcrypto://track/$localId"

internal fun splitArtistAndTitle(raw: String): Pair<String, String> {
    val trimmed = raw.trim()
    val sep = trimmed.indexOf(" - ")
    if (sep <= 0 || sep + 3 >= trimmed.length) return "" to trimmed
    return trimmed.substring(0, sep).trim() to trimmed.substring(sep + 3).trim()
}

/**
 * 与 QQ 音乐 Android 客户端 `AudioStreamEKeyManager` 一致：不同加密后缀对应固定的音质资源前缀，
 * 官方 GetEVkey 接口按「前缀 + mediaMid + 扩展名」返回对应 ekey。
 */
internal fun ekeyResourceNames(track: EncryptedTrack, layout: QmcLayout): List<String> {
    val mid = layout.mid.ifBlank { track.mid }.trim()
    if (mid.isBlank()) return emptyList()
    val names = LinkedHashSet<String>()
    if (layout.footer == FooterKind.MUSICEX && layout.fileName.isNotBlank()) names += layout.fileName.trim()
    val prefix: String
    val ext: String
    when (track.format.wireName.lowercase()) {
        "mgg0" -> { prefix = "O4M0"; ext = ".mgg" }
        "mgg1" -> { prefix = "O6M0"; ext = ".mgg" }
        "mgg2", "mggl", "mgg" -> { prefix = "O8M0"; ext = ".mgg" }
        "mflac0" -> { prefix = "F0M0"; ext = ".mflac" }
        "mflac1", "mflach" -> { prefix = "RSM1"; ext = ".mflac" }
        "mflac2" -> { prefix = "AIM0"; ext = ".mflac" }
        "mflac3" -> { prefix = "Q0M1"; ext = ".mflac" }
        "mflac4" -> { prefix = "Q0M0"; ext = ".mflac" }
        "mflac5" -> { prefix = "V0M0"; ext = ".mflac" }
        else -> { prefix = "F0M0"; ext = if (track.format.kind == ContainerKind.OGG) ".mgg" else ".mflac" }
    }
    names += prefix + mid + ext
    names += mid + ext
    return names.toList()
}

@Singleton
class EncryptedMediaStore @Inject constructor() {
    private val engine = QmcEngine()
    val index: MutableStateFlow<List<EncryptedTrack>> = MutableStateFlow(emptyList())
    private val layouts = ConcurrentHashMap<String, QmcLayout>()
    @Volatile private var tracksById: Map<String, EncryptedTrack> = emptyMap()

    fun publishIndex(rows: List<EncryptedTrack>) {
        tracksById = rows.associateBy { it.localId }
        index.value = rows
    }

    fun findTrack(localId: String): EncryptedTrack? = tracksById[localId]

    /** 文件布局只与文件内容（大小/修改时间）有关，缓存后每次起播或拖动进度都不必再读文件尾部。 */
    fun layoutFor(track: EncryptedTrack, source: QmcSource): QmcLayout =
        layouts.getOrPut(track.key) { engine.inspect(source, track.fileName) }
}
