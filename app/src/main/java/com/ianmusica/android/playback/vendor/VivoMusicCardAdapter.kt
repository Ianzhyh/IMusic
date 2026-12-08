package com.ianmusica.android.playback.vendor

import android.os.Bundle
import androidx.media3.session.MediaSession
import com.ianmusica.android.domain.LyricLine
import com.ianmusica.android.playback.VivoMusicCardProtocol

/**
 * vivo 锁屏音乐卡片 / 原子岛歌词（`com.vivo.musicwidgetmix`）。
 *
 * 卡片不主动向 App 要歌词，只能由 App 把整首 LRC 写进会话 extras；
 * 岛重建（锁屏、岛折叠）后会忘掉，所以播放期间必须周期性重发。
 */
class VivoMusicCardAdapter : VendorIslandAdapter {

    override val id = VendorId.VIVO_MUSIC_CARD
    override val minIntervalMs = LYRICS_REFRESH_MS

    private var session: MediaSession? = null
    private var lastMediaId: String = ""

    fun attach(session: MediaSession) {
        this.session = session
    }

    fun detach() {
        session = null
    }

    override fun isSupported(): Boolean = session != null

    override fun publish(snapshot: VendorIslandSnapshot) {
        val session = session ?: return
        if (snapshot.mediaId.isBlank()) return
        lastMediaId = snapshot.mediaId
        push(session, snapshot.mediaId, snapshot.lyrics)
    }

    override fun clear() {
        val session = session ?: return
        if (lastMediaId.isBlank()) return
        push(session, lastMediaId, emptyList())
        lastMediaId = ""
    }

    private fun push(session: MediaSession, mediaId: String, lyrics: List<LyricLine>) {
        val extras = Bundle(session.sessionExtras)
        extras.putAll(VivoMusicCardProtocol.lyricsExtras(mediaId, lyrics))
        session.setSessionExtras(extras)
    }

    companion object {
        /**
         * 与参考实现（origin-island-patches 的 LastWave 补丁）一致：vivo 卡片实测隔几秒会丢歌词。
         */
        const val LYRICS_REFRESH_MS = 4_000L
    }
}
