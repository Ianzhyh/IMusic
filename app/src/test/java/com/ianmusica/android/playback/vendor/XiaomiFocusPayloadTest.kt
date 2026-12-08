package com.ianmusica.android.playback.vendor

import com.ianmusica.android.domain.LyricLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 小米焦点通知的文案模型，取值对齐 MeloX 的真机实现。
 */
class XiaomiFocusPayloadTest {

    private fun snapshot(
        title: String = "歌名",
        artist: String = "艺人",
        currentLyric: String = "当前歌词",
        nextLyric: String = "下一句歌词",
        progress: Int = 42,
    ) = VendorIslandSnapshot(
        mediaId = "song-1",
        title = title,
        artist = artist,
        artworkUri = null,
        isPlaying = true,
        isFavorite = false,
        positionMs = 0L,
        durationMs = 100_000L,
        progressPercent = progress,
        lyrics = listOf(LyricLine(0L, currentLyric)),
        currentLyric = currentLyric,
        nextLyric = nextLyric,
        lyricIndex = 0,
        sequence = 7L,
        accentColorHex = "#FF757575",
        elapsedRealtimeMs = 0L,
    )

    @Test
    fun `歌词作为 ticker 与 chat 标题`() {
        val model = XiaomiFocusPayload.build(snapshot())
        assertEquals("当前歌词", model.ticker)
        assertEquals("当前歌词", model.chatTitle)
        assertEquals("歌名 · 艺人", model.chatContent)
        assertEquals(7L, model.sequence)
        assertEquals(42, model.progressPercent)
    }

    @Test
    fun `息屏标题最多二十字`() {
        val long = "这是一句非常非常长的歌词用来验证息屏标题会被截断到二十个字以内"
        val model = XiaomiFocusPayload.build(snapshot(currentLyric = long))
        assertEquals(20, model.aodTitle.length)
        assertTrue(long.startsWith(model.aodTitle))
    }

    @Test
    fun `没有歌词时退回歌名`() {
        val model = XiaomiFocusPayload.build(snapshot(currentLyric = "", nextLyric = ""))
        assertEquals("歌名", model.ticker)
        assertEquals("歌名", model.islandCurrent)
        assertEquals("歌名", model.islandNext)
    }

    @Test
    fun `只有艺人时正文与兜底用艺人`() {
        val model = XiaomiFocusPayload.build(
            snapshot(title = "", artist = "只演唱人", currentLyric = "", nextLyric = "")
        )
        assertEquals("只演唱人", model.chatContent)
        assertEquals("只演唱人", model.ticker)
        assertEquals("只演唱人", model.islandCurrent)
    }

    @Test
    fun `进度越界钳到 0 到 100`() {
        assertEquals(0, XiaomiFocusPayload.build(snapshot(progress = -1)).progressPercent)
        assertEquals(100, XiaomiFocusPayload.build(snapshot(progress = 101)).progressPercent)
    }

    @Test
    fun `V3 工厂 JSON 包含 param_v2 与 param_island`() {
        // getFactoryJSON 只走 kotlinx.serialization，不碰 Android API，可在 JVM 单测里断言整段载荷。
        val json = com.xzakota.hyper.notification.focus.FocusNotification.createV3 {
            business = XiaomiFocusPayload.BUSINESS
            enableFloat = false
            updatable = true
            islandFirstFloat = false
            isShowNotification = true
            sequence = 7L
            ticker = "当前歌词"
            aodTitle = "当前歌词"
            chatInfo {
                title = "当前歌词"
                content = "歌名 · 艺人"
            }
            island {
                islandProperty = 1
                bigIslandArea {
                    imageTextInfoLeft = com.xzakota.hyper.notification.island.model.ImageTextInfo().apply {
                        type = 1
                        textInfo = com.xzakota.hyper.notification.island.model.TextInfo().apply {
                            title = "当前句"
                        }
                    }
                    textInfo = com.xzakota.hyper.notification.island.model.TextInfo().apply {
                        title = "下一句"
                    }
                }
            }
        }.getFactoryJSON()

        assertTrue(json, json.contains("param_v2"))
        assertTrue(json, json.contains("param_island"))
        assertTrue(json, json.contains("lyric_display"))
        assertTrue(json, json.contains("islandProperty"))
    }
}
