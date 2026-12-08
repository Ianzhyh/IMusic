package com.ianmusica.android.playback.vendor

import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession

/**
 * OPPO / 一加 / realme 锁屏歌词。
 *
 * 流程：从平台 controller 读回 Media3 刚推的 metadata → 深拷贝并只改 `lyricInfo`
 * → 按 Parcel 实际大小校验 → 写回平台会话。
 *
 * 重贴时机：换歌（mediaId 变化）或歌词内容变化。Media3 在换歌时会用原始 metadata
 * 覆盖平台会话，所以换歌后这次重贴是必需的。
 */
@UnstableApi
class ColorOsLockScreenLyricsAdapter(
    private val provider: String,
) : VendorIslandAdapter {

    override val id = VendorId.OPLUS_LOCK_SCREEN_LYRICS
    override val minIntervalMs = 1_000L

    private var session: MediaSession? = null
    private var lastMediaId = ""
    private var lastKey = ""
    private var generation = 0

    fun attach(session: MediaSession) {
        this.session = session
    }

    override fun isSupported(): Boolean = session != null

    override fun publish(snapshot: VendorIslandSnapshot) {
        val session = session ?: return
        if (snapshot.mediaId.isBlank()) return
        if (snapshot.mediaId != lastMediaId) {
            lastMediaId = snapshot.mediaId
            generation++
        }
        val key = "${snapshot.mediaId}|${snapshot.lyrics.size}|${snapshot.lyrics.hashCode()}"
        if (key == lastKey) return

        val handle = PlatformSessionBridge.obtain(session) ?: return
        val original = handle.readMetadata() ?: return
        val lyricInfo = ColorOsLyricPayload.buildLyricInfo(
            songName = snapshot.title,
            artist = snapshot.artist,
            songId = snapshot.mediaId,
            generation = generation,
            provider = provider,
            lyrics = snapshot.lyrics,
        )
        val candidate = ColorOsMetadataPatcher.patch(original, lyricInfo)
        if (!ColorOsMetadataPatcher.fits(candidate, ColorOsMetadataPatcher.MAX_BYTES)) {
            VendorLog.w(id, "metadata 超出 Binder 上限，放弃本次写入")
            return
        }
        if (handle.setMetadata(candidate)) {
            lastKey = key
            VendorLog.d(id, "lyricInfo 已写入 ${lyricInfo?.length ?: 0} 字符")
        }
    }

    override fun clear() {
        lastMediaId = ""
        lastKey = ""
        generation = 0
    }
}
