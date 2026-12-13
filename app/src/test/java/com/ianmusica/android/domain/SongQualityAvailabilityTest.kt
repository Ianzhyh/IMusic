package com.ianmusica.android.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [SongQualityAvailability] 的映射与夹取单测。
 *
 * 这一层的错误后果是「菜单里列出这首歌根本没有的音质」或者「明明有高音质却只给低档」，
 * 所以字段 → 档位的映射与 clamp 语义都要逐条钉住。
 */
class SongQualityAvailabilityTest {

    private fun sizes(
        a24: Int = 0, a48: Int = 0, a96: Int = 0,
        mp3_128: Int = 0, mp3_320: Int = 0,
        flac: Int = 0, dolby: Int = 0, dts: Int = 0,
        new: List<Int> = emptyList(),
    ) = SongQualityAvailability.FileSizes(
        size24aac = a24, size48aac = a48, size96aac = a96,
        size128mp3 = mp3_128, size320mp3 = mp3_320,
        sizeFlac = flac, sizeDolby = dolby, sizeDts = dts, sizeNew = new,
    )

    // ==================== isEmpty ====================

    @Test
    fun `全零视为信息未知`() {
        assertTrue(sizes().isEmpty)
        assertTrue(sizes(new = listOf(0, 0, 0)).isEmpty)
        assertTrue("负值也视为无效", sizes(mp3_128 = -1).isEmpty)
    }

    @Test
    fun `任一字段非零即视为有信息`() {
        assertTrue(!sizes(mp3_128 = 1024).isEmpty)
        assertTrue(!sizes(new = listOf(0, 0, 0, 0, 0, 999)).isEmpty)
    }

    // ==================== availableQualities ====================

    @Test
    fun `信息未知时返回全部可选档位（不缩小用户选择）`() {
        val all = SongQualityAvailability.availableQualities(sizes())
        assertEquals(
            AudioQuality.SELECTABLE_TIERS.toSet(),
            all.toSet(),
        )
        assertTrue("应按 level 降序", all.zipWithNext().all { (a, b) -> a.level >= b.level })
    }

    @Test
    fun `只有 128k 的老歌只给到 HIGH`() {
        val available = SongQualityAvailability.availableQualities(sizes(mp3_128 = 3_000_000))
        assertEquals(listOf(AudioQuality.HIGH), available)
    }

    @Test
    fun `标准与极高按字段独立识别`() {
        val available = SongQualityAvailability.availableQualities(
            sizes(a96 = 1_000_000, mp3_128 = 2_000_000, mp3_320 = 5_000_000),
        )
        assertEquals(
            listOf(AudioQuality.VERY_HIGH, AudioQuality.HIGH, AudioQuality.STANDARD),
            available,
        )
    }

    @Test
    fun `flac 与 dolby 分别映射到 LOSSLESS 与 ATMOS_DB`() {
        val available = SongQualityAvailability.availableQualities(
            sizes(mp3_320 = 1, flac = 30_000_000, dolby = 40_000_000),
        )
        assertTrue(available.contains(AudioQuality.LOSSLESS))
        assertTrue(available.contains(AudioQuality.ATMOS_DB))
        assertTrue(available.contains(AudioQuality.VERY_HIGH))
    }

    @Test
    fun `sizeHires 或 size_new 1 均可正确解锁 HIRES 档位`() {
        val byField = SongQualityAvailability.availableQualities(
            SongQualityAvailability.FileSizes(sizeHires = 45_000_000),
        )
        assertTrue("size_hires > 0 必须包含 HIRES", AudioQuality.HIRES in byField)

        val byNew1 = SongQualityAvailability.availableQualities(
            sizes(new = listOf(0, 19_407_042)),
        )
        assertTrue("size_new[1] > 0 必须包含 HIRES", AudioQuality.HIRES in byNew1)
    }

    @Test
    fun `size_new 各索引映射到对应臻品档位`() {
        val available = SongQualityAvailability.availableQualities(
            sizes(
                mp3_128 = 1,
                new = listOf(
                    50_000_000, // 0 → MASTER
                    0,
                    60_000_000, // 2 → ATMOS
                    0,
                    0,
                    70_000_000, // 5 → OGG_640
                    80_000_000, // 6 → ATMOS_71
                    9_000_000, // 7 → NAC
                    0,
                    90_000_000, // 9 → DTS_X
                ),
            ),
        )
        listOf(
            AudioQuality.MASTER,
            AudioQuality.ATMOS,
            AudioQuality.OGG_640,
            AudioQuality.ATMOS_71,
            AudioQuality.NAC,
            AudioQuality.DTS_X,
        ).forEach { assertTrue("缺少 $it", available.contains(it)) }
    }

    @Test
    fun `size_dts 与 size_new 9 都能识别 DTS_X（取并集不重复）`() {
        val byField = SongQualityAvailability.availableQualities(sizes(dts = 1))
        val byArray = SongQualityAvailability.availableQualities(sizes(new = listOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 1)))
        assertEquals(listOf(AudioQuality.DTS_X), byField)
        assertEquals(listOf(AudioQuality.DTS_X), byArray)

        val both = SongQualityAvailability.availableQualities(sizes(dts = 1, new = listOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 1)))
        assertEquals("两个来源指向同一档位不能重复", 1, both.count { it == AudioQuality.DTS_X })
    }

    @Test
    fun `lavc 低位字段映射 LOW`() {
        val available = SongQualityAvailability.availableQualities(sizes(a24 = 500_000))
        assertEquals(listOf(AudioQuality.LOW), available)
    }

    @Test
    fun `结果按 level 降序且不含加密档`() {
        val available = SongQualityAvailability.availableQualities(
            sizes(mp3_128 = 1, flac = 1, dts = 1, new = listOf(1, 0, 1)),
        )
        assertTrue(available.zipWithNext().all { (a, b) -> a.level >= b.level })
        assertTrue("可用音质里不应出现需要本地解密的加密档", available.none { it.encrypted })
    }

    @Test
    fun `size_new 越界索引不崩溃`() {
        val available = SongQualityAvailability.availableQualities(sizes(new = listOf(1)))
        assertTrue(available.isNotEmpty())
        // 只有 index 0（MASTER）有值 + 兜底
        assertTrue(available.contains(AudioQuality.MASTER))
    }

    // ==================== clampToAvailable ====================

    @Test
    fun `偏好档位可用时原样返回`() {
        val available = listOf(AudioQuality.HIGH, AudioQuality.STANDARD)
        assertEquals(
            AudioQuality.HIGH,
            SongQualityAvailability.clampToAvailable(AudioQuality.HIGH, available),
        )
    }

    @Test
    fun `偏好高于歌曲最高档时夹到最高可用档`() {
        val available = listOf(AudioQuality.HIGH)
        assertEquals(
            "选了 atmos 但歌只有 128k，应夹到 HIGH 而不是先失败再降级",
            AudioQuality.HIGH,
            SongQualityAvailability.clampToAvailable(AudioQuality.ATMOS, available),
        )
    }

    @Test
    fun `偏好为空列表时原样返回（信息未知不缩小选择）`() {
        assertEquals(
            AudioQuality.MASTER,
            SongQualityAvailability.clampToAvailable(AudioQuality.MASTER, emptyList()),
        )
    }

    @Test
    fun `偏好低于所有可用档时退回最低可用档`() {
        val available = listOf(AudioQuality.VERY_HIGH, AudioQuality.HIGH)
        assertEquals(
            AudioQuality.HIGH,
            SongQualityAvailability.clampToAvailable(AudioQuality.LOW, available),
        )
    }
}
