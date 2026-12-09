package com.ianmusica.android.playback

import com.ianmusica.android.domain.LyricLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * vivo 原子岛协议里可纯函数验证的部分：
 * - 能力位必须包含播放控制、歌曲信息、封面、歌词、进度拖动，缺一项卡片就会把对应功能关掉；
 * - LRC 的时间格式必须是 `[mm:ss.xx]`（分钟两位），这是卡片解析歌词的前提。
 *
 * Bundle 相关的方法在 JVM 单测里是空实现（unitTests.isReturnDefaultValues），只验证纯逻辑。
 */
class VivoMusicCardProtocolTest {

    @Test
    fun `能力位包含播放控制信息封面歌词进度红心与循环`() {
        assertEquals(31L or (1L shl 6) or (1L shl 7), VivoMusicCardProtocol.SUPPORT_EVENT)
    }

    @Test
    fun `LRC 时间按分钟两位秒两位百分秒输出`() {
        val lyrics = listOf(
            LyricLine(timeMs = 0L, text = "第一行"),
            LyricLine(timeMs = 8_430L, text = "第二行"),
            LyricLine(timeMs = 61_250L, text = "第三行"),
            LyricLine(timeMs = 3_599_990L, text = "一小时"),
        )

        assertEquals(
            "[00:00.00]第一行\n[00:08.43]第二行\n[01:01.25]第三行\n[59:59.99]一小时\n",
            VivoMusicCardProtocol.toLrc(lyrics),
        )
    }

    @Test
    fun `LRC 对负时间与换行做防御`() {
        val lyrics = listOf(LyricLine(timeMs = -100L, text = "第一句\n第二句"))

        assertEquals("[00:00.00]第一句 第二句\n", VivoMusicCardProtocol.toLrc(lyrics))
    }

    @Test
    fun `空歌词产出空字符串`() {
        assertTrue(VivoMusicCardProtocol.toLrc(emptyList()).isEmpty())
    }

    @Test
    fun `服务动作与卡片读取的键名保持原样`() {
        assertEquals("com.vivo.musicwidgetmix.support.service", VivoMusicCardProtocol.SERVICE_ACTION)
        assertEquals("vivomusicmix.media.metadata.support_event", VivoMusicCardProtocol.KEY_SUPPORT_EVENT)
    }

    @Test
    fun `SUPPORT_EVENT 与已实现能力集合保持一致`() {
        assertEquals(VivoMusicCardProtocol.computedSupportEvent(), VivoMusicCardProtocol.SUPPORT_EVENT)
    }

    @Test
    fun `未实现的能力位不得声明`() {
        val forbidden = VivoCapability.CUSTOM_COLOR.bit or
            VivoCapability.LIST_CURRENT.bit or
            VivoCapability.LIST_FAVORITE.bit or
            VivoCapability.LIST_LOCAL.bit
        assertEquals(0L, VivoMusicCardProtocol.SUPPORT_EVENT and forbidden)
    }

    @Test
    fun `循环模式换算优先随机再单曲`() {
        assertEquals(VivoMusicCardProtocol.LOOP_MODE_LIST, VivoMusicCardProtocol.loopModeOf(false, false))
        assertEquals(VivoMusicCardProtocol.LOOP_MODE_SINGLE, VivoMusicCardProtocol.loopModeOf(true, false))
        assertEquals(VivoMusicCardProtocol.LOOP_MODE_RANDOM, VivoMusicCardProtocol.loopModeOf(false, true))
        assertEquals(VivoMusicCardProtocol.LOOP_MODE_RANDOM, VivoMusicCardProtocol.loopModeOf(true, true))
    }

    @Test
    fun `能力位与 LastWave 逆向定义一致`() {
        assertEquals(1L shl 5, VivoCapability.CUSTOM_COLOR.bit)
        assertEquals(1L shl 6, VivoCapability.FAVORITE.bit)
        assertEquals(1L shl 7, VivoCapability.LOOP_MODE.bit)
        assertEquals(1L shl 10, VivoCapability.LIST_LOCAL.bit)
    }
}
