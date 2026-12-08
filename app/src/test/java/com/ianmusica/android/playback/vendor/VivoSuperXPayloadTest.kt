package com.ianmusica.android.playback.vendor

import com.ianmusica.android.domain.LyricLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * vivo SuperX 载荷的关键字面量必须与 MeloX / origin-isle 的真机实现逐字一致：
 * 键名错一个字母卡片就会被静默丢弃，且没有任何报错。
 */
class VivoSuperXPayloadTest {

    private fun snapshot(
        mediaId: String = "song-1",
        title: String = "歌名",
        artist: String = "艺人",
        currentLyric: String = "当前歌词",
        progress: Int = 42,
    ) = VendorIslandSnapshot(
        mediaId = mediaId,
        title = title,
        artist = artist,
        artworkUri = null,
        isPlaying = true,
        isFavorite = false,
        positionMs = 42_000L,
        durationMs = 100_000L,
        progressPercent = progress,
        lyrics = listOf(LyricLine(0L, currentLyric)),
        currentLyric = currentLyric,
        nextLyric = "",
        lyricIndex = 0,
        sequence = 1L,
        accentColorHex = "#FF757575",
        elapsedRealtimeMs = 0L,
    )

    @Test
    fun `键名与协议逐字一致`() {
        assertEquals("notification.superx.operation", VivoSuperXPayload.KEY_OPERATION)
        assertEquals("notification.superx.showNotify", VivoSuperXPayload.KEY_SHOW_NOTIFY)
        assertEquals("notification.superx.template", VivoSuperXPayload.KEY_TEMPLATE)
        assertEquals("notification.superx.clickResp", VivoSuperXPayload.KEY_CLICK_RESP)
        assertEquals("notification.superx.scene", VivoSuperXPayload.KEY_SCENE)
        assertEquals("notification.superx.displays", VivoSuperXPayload.KEY_DISPLAYS)
        assertEquals("notification.superx.baseInfos", VivoSuperXPayload.KEY_BASE_INFOS)
        assertEquals("notification.superx.baseInfos.icon", VivoSuperXPayload.KEY_BASE_ICON)
        assertEquals("notification.superx.baseInfos.title", VivoSuperXPayload.KEY_BASE_TITLE)
        assertEquals("notification.superx.baseInfos.content", VivoSuperXPayload.KEY_BASE_CONTENT)
        assertEquals("notification.superx.island", VivoSuperXPayload.KEY_ISLAND)
        assertEquals("island.superx.forceShow", VivoSuperXPayload.KEY_ISLAND_FORCE_SHOW)
    }

    @Test
    fun `触点掩码覆盖通知锁屏状态栏与熄屏`() {
        assertEquals(65809, VivoSuperXPayload.DISPLAYS_DEFAULT)
        // 通知(1) | 锁屏(16) | 状态栏(256) | 熄屏(65536)
        assertEquals(0x1 or 0x10 or 0x100 or 0x10000, VivoSuperXPayload.DISPLAYS_DEFAULT)
    }

    @Test
    fun `上岛载荷取歌词作标题且强制显示为真`() {
        val fields = VivoSuperXPayload.build(snapshot(), VivoSuperXPayload.OPERATION_CREATE)
        assertEquals(VivoSuperXPayload.OPERATION_CREATE, fields.operation)
        assertEquals("当前歌词", fields.title)
        assertEquals("歌名 · 艺人", fields.content)
        assertEquals("MUSIC_PLAYBACK", fields.scene)
        assertEquals(VivoSuperXPayload.DISPLAYS_DEFAULT, fields.displays)
        assertTrue(fields.forceShow)
        assertTrue(fields.showNotify)
        assertEquals(2, fields.template)
        assertEquals(42, fields.progressPercent)
    }

    @Test
    fun `没有歌词时退回歌名`() {
        val fields = VivoSuperXPayload.build(snapshot(currentLyric = ""), VivoSuperXPayload.OPERATION_UPDATE)
        assertEquals("歌名", fields.title)
        assertEquals(VivoSuperXPayload.OPERATION_UPDATE, fields.operation)
    }

    @Test
    fun `进度越界钳到 0 到 100`() {
        assertEquals(0, VivoSuperXPayload.build(snapshot(progress = -5), 0).progressPercent)
        assertEquals(100, VivoSuperXPayload.build(snapshot(progress = 150), 0).progressPercent)
    }

    @Test
    fun `下岛载荷只有 operation 等于 2`() {
        val fields = VivoSuperXPayload.remove()
        assertEquals(VivoSuperXPayload.OPERATION_REMOVE, fields.operation)
        assertFalse(fields.showNotify)
        assertFalse(fields.forceShow)
        assertTrue(fields.title.isEmpty())
        assertTrue(fields.content.isEmpty())
    }
}
