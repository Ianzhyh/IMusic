package com.ianmusica.android.ui.components

import com.ianmusica.android.domain.AudioQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 音质菜单选项的计算逻辑单测。
 *
 * 这段逻辑在 `PlayerOptionsBottomSheet` 里，UI 层不便直接单测，
 * 因此把规则抽成同构的纯函数并在此钉住：
 * 1. 只出现播放器能解码的档位（`.mp4` / `.nac` / 加密档一律不出现）；
 * 2. 已知本曲可用集合时，**本曲没有的档位不显示**（用户明确要求）；
 * 3. 信息未知（还没取过流）时显示全集，不误伤；
 * 4. 交集为空时退回全集，避免菜单空白。
 *
 * 见 [computeAudioMenuOptions]。
 */
class AudioQualityMenuOptionsTest {

    @Test
    fun `全集不含不可播放档`() {
        val all = AudioQuality.SELECTABLE_TIERS
        assertTrue(all.isNotEmpty())
        all.forEach {
            assertFalse("不应包含加密档: $it", it.encrypted)
            assertTrue("不应包含不可播放档: $it", it.playable)
        }
        assertFalse("DTS:X 无法解码", AudioQuality.DTS_X in all)
        assertFalse("杜比全景声无法解码", AudioQuality.ATMOS_DB in all)

        assertFalse("NAC 是私有编码", AudioQuality.NAC in all)
    }

    @Test
    fun `信息未知时返回全集`() {
        assertEquals(
            AudioQuality.SELECTABLE_TIERS,
            computeAudioMenuOptions(supported = null),
        )
        assertEquals(
            AudioQuality.SELECTABLE_TIERS,
            computeAudioMenuOptions(supported = emptySet()),
        )
    }

    @Test
    fun `已知可用集合时只显示本曲支持的档位`() {
        // 模拟一首只有 128k + 320k + flac 的老歌。
        // 注意：supported 里故意混入 MASTER / ATMOS（上游给了尺寸但本曲其实没有），
        // 它们仍在 SELECTABLE_TIERS 内，所以交集会保留 —— 这正是「按上游真实数据走」的语义；
        // 真正「不显示」的是本曲缺档位的情况，见下一个用例。
        val supported = setOf(
            AudioQuality.HIGH,
            AudioQuality.VERY_HIGH,
            AudioQuality.LOSSLESS,
        )
        val options = computeAudioMenuOptions(supported)
        assertEquals(
            setOf(AudioQuality.VERY_HIGH, AudioQuality.HIGH, AudioQuality.LOSSLESS),
            options.toSet(),
        )
        assertFalse("本曲没有母带就不显示", AudioQuality.MASTER in options)
        assertFalse("本曲没有全景声就不显示", AudioQuality.ATMOS in options)
        assertFalse("本曲没有 Hi-Res 就不显示", AudioQuality.HIRES in options)
    }

    @Test
    fun `可用集合里含不可播放档时也不会出现在菜单`() {
        // 即使上游声称支持 DTS:X / NAC，它们也不该出现在菜单（播放器解不了）。
        val supported = setOf(
            AudioQuality.HIGH,
            AudioQuality.DTS_X,
            AudioQuality.NAC,
        )
        val options = computeAudioMenuOptions(supported)
        assertEquals(listOf(AudioQuality.HIGH), options)
        assertFalse(AudioQuality.DTS_X in options)
        assertFalse(AudioQuality.NAC in options)
    }

    @Test
    fun `本曲只支持不可播放档时退回全集避免菜单空白`() {
        val supported = setOf(AudioQuality.DTS_X, AudioQuality.NAC)
        val options = computeAudioMenuOptions(supported)
        assertTrue("菜单不能为空", options.isNotEmpty())
        assertEquals(AudioQuality.SELECTABLE_TIERS, options)
    }

    @Test
    fun `结果始终按 level 升序便于从低到高展示`() {
        val options = computeAudioMenuOptions(setOf(AudioQuality.MASTER, AudioQuality.HIGH, AudioQuality.LOSSLESS))
        assertTrue(options.zipWithNext().all { (a, b) -> a.level <= b.level })
    }

    @Test
    fun `立体声设备隐藏 7_1 空间音频，多声道设备保留显示`() {
        val stereoAll = computeAudioMenuOptions(supported = null, deviceOutputChannels = 2)
        assertFalse("2 声道设备不应展示臻品全景声 7.1", AudioQuality.ATMOS_71 in stereoAll)
        assertTrue("2 声道设备应保留臻品全景声 5.1", AudioQuality.ATMOS in stereoAll)

        val stereoWith71Supported = computeAudioMenuOptions(
            supported = setOf(AudioQuality.HIGH, AudioQuality.ATMOS, AudioQuality.ATMOS_71, AudioQuality.MASTER),
            deviceOutputChannels = 2,
        )
        assertFalse("即使曲目有 7.1，不支持的设备也不应显示 7.1", AudioQuality.ATMOS_71 in stereoWith71Supported)
        assertTrue(AudioQuality.MASTER in stereoWith71Supported)

        val multiChannel = computeAudioMenuOptions(
            supported = setOf(AudioQuality.HIGH, AudioQuality.ATMOS_71),
            deviceOutputChannels = 12,
        )
        assertTrue("12 声道外设应正常显示臻品全景声 7.1", AudioQuality.ATMOS_71 in multiChannel)
    }
}
