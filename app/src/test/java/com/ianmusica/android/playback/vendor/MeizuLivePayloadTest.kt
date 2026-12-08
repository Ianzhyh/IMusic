package com.ianmusica.android.playback.vendor

import com.ianmusica.android.domain.LyricLine
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 魅族实况通知的关键字面量必须与社区 demo 源码逐字一致。
 */
class MeizuLivePayloadTest {

    private fun snapshot(
        title: String = "歌名",
        artist: String = "艺人",
        currentLyric: String = "当前歌词",
    ) = VendorIslandSnapshot(
        mediaId = "song-1",
        title = title,
        artist = artist,
        artworkUri = null,
        isPlaying = true,
        isFavorite = false,
        positionMs = 0L,
        durationMs = 100_000L,
        progressPercent = 0,
        lyrics = listOf(LyricLine(0L, currentLyric)),
        currentLyric = currentLyric,
        nextLyric = "",
        lyricIndex = 0,
        sequence = 1L,
        accentColorHex = "#FF757575",
        elapsedRealtimeMs = 0L,
    )

    @Test
    fun `键名与 demo 逐字一致`() {
        assertEquals("is_live", MeizuLivePayload.KEY_IS_LIVE)
        assertEquals("notification.live.operation", MeizuLivePayload.KEY_OPERATION)
        assertEquals("notification.live.type", MeizuLivePayload.KEY_TYPE)
        assertEquals("notification.live.capsule", MeizuLivePayload.KEY_CAPSULE)
        assertEquals("notification.live.capsuleStatus", MeizuLivePayload.KEY_CAPSULE_STATUS)
        assertEquals("notification.live.capsuleType", MeizuLivePayload.KEY_CAPSULE_TYPE)
        assertEquals("notification.live.capsuleContent", MeizuLivePayload.KEY_CAPSULE_CONTENT)
        assertEquals("notification.live.capsuleIcon", MeizuLivePayload.KEY_CAPSULE_ICON)
        assertEquals("notification.live.capsuleBgColor", MeizuLivePayload.KEY_CAPSULE_BG_COLOR)
        assertEquals("notification.live.capsuleContentColor", MeizuLivePayload.KEY_CAPSULE_CONTENT_COLOR)
        assertEquals("notification.live.capsule.content.remote.view", MeizuLivePayload.KEY_CAPSULE_REMOTE_VIEW)
    }

    @Test
    fun `取值与 demo 源码一致`() {
        assertEquals(0, MeizuLivePayload.OPERATION_CREATE)
        assertEquals(2, MeizuLivePayload.TYPE_LIVE)
        assertEquals(1, MeizuLivePayload.CAPSULE_STATUS_SHOW)
        // demo README 写 1 是笔误，源码是 5
        assertEquals(5, MeizuLivePayload.CAPSULE_TYPE_DEFAULT)
    }

    @Test
    fun `胶囊文案取歌词并截到十二字`() {
        val fields = MeizuLivePayload.build(snapshot(currentLyric = "这是一句非常长的歌词会被截断到十二个字"))
        assertEquals(12, fields.capsuleText.length)
        assertEquals("歌名", fields.title)
        assertEquals("歌名 · 艺人", fields.subtitle)
    }

    @Test
    fun `没有歌词时候退歌名`() {
        val fields = MeizuLivePayload.build(snapshot(currentLyric = ""))
        assertEquals("歌名", fields.capsuleText)
        assertEquals("歌名", fields.title)
    }
}
