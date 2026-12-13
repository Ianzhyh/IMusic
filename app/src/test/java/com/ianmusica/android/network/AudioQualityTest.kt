package com.ianmusica.android.network

import com.ianmusica.android.domain.AudioQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioQualityTest {

    @Test
    fun testAudioQualityPrefixes() {
        assertEquals("F000", AudioQuality.LOSSLESS.prefix)
        assertEquals("M500", AudioQuality.HIGH.prefix)
        assertEquals("C400", AudioQuality.STANDARD.prefix)
    }

    @Test
    fun `fromStreamUrl 准确识别 QQ 音质前缀与本地扩展名`() {
        assertEquals(AudioQuality.MASTER, AudioQuality.fromStreamUrl("https://cdn.qq.com/AI00001.flac?vkey=abc"))
        assertEquals(AudioQuality.ATMOS, AudioQuality.fromStreamUrl("https://cdn.qq.com/Q001001.flac?vkey=abc"))
        assertEquals(AudioQuality.ATMOS_71, AudioQuality.fromStreamUrl("https://cdn.qq.com/Q003001.ogg?vkey=abc"))
        assertEquals(AudioQuality.DTS_X, AudioQuality.fromStreamUrl("https://cdn.qq.com/DT03001.mp4?vkey=abc"))
        assertEquals(AudioQuality.ATMOS_DB, AudioQuality.fromStreamUrl("https://cdn.qq.com/D004001.mp4?vkey=abc"))
        assertEquals(AudioQuality.NAC, AudioQuality.fromStreamUrl("https://cdn.qq.com/TL01001.nac?vkey=abc"))
        assertEquals(AudioQuality.HIRES, AudioQuality.fromStreamUrl("https://cdn.qq.com/RS01001.flac?vkey=abc"))
        assertEquals(AudioQuality.OGG_640, AudioQuality.fromStreamUrl("https://cdn.qq.com/O801001.ogg?vkey=abc"))
        assertEquals(AudioQuality.LOSSLESS, AudioQuality.fromStreamUrl("https://cdn.qq.com/F000001.flac"))
        assertEquals(AudioQuality.VERY_HIGH, AudioQuality.fromStreamUrl("https://cdn.qq.com/M800001.mp3"))
        assertEquals(AudioQuality.HIGH, AudioQuality.fromStreamUrl("https://cdn.qq.com/M500001.mp3"))
        assertEquals(AudioQuality.STANDARD, AudioQuality.fromStreamUrl("https://cdn.qq.com/C400001.m4a"))
        assertEquals(AudioQuality.LOW, AudioQuality.fromStreamUrl("https://cdn.qq.com/C200001.m4a"))

        assertEquals(AudioQuality.LOSSLESS, AudioQuality.fromStreamUrl("file:///storage/emulated/0/Music/song.flac"))
        assertEquals(AudioQuality.HIGH, AudioQuality.fromStreamUrl("/sdcard/Music/song.mp3"))
        assertEquals(AudioQuality.STANDARD, AudioQuality.fromStreamUrl("content://media/external/audio/123.m4a"))
        assertNull(AudioQuality.fromStreamUrl("http://cached.example/stream"))
    }

    @Test
    fun `加密格式前缀与明文前缀不会互相误判`() {
        // F0M0(.mflac 加密) 必须先于 F000(.flac 明文) 命中，否则加密文件会被当成明文播放
        assertEquals(AudioQuality.LOSSLESS_ENC, AudioQuality.fromStreamUrl("https://cdn.qq.com/F0M0001.mflac"))
        assertEquals(AudioQuality.LOSSLESS, AudioQuality.fromStreamUrl("https://cdn.qq.com/F000001.flac"))
        assertEquals(AudioQuality.OGG_640_ENC, AudioQuality.fromStreamUrl("https://cdn.qq.com/O8M1001.mgg"))
        assertEquals(AudioQuality.OGG_640, AudioQuality.fromStreamUrl("https://cdn.qq.com/O801001.ogg"))
        assertEquals(AudioQuality.VINYL, AudioQuality.fromStreamUrl("https://cdn.qq.com/V0M0001.mflac"))
        assertEquals(AudioQuality.ATMOS_ENC, AudioQuality.fromStreamUrl("https://cdn.qq.com/Q0M1001.mflac"))
        assertEquals(AudioQuality.ATMOS_71_ENC, AudioQuality.fromStreamUrl("https://cdn.qq.com/Q0M3001.mgg"))
        assertEquals(AudioQuality.MASTER_ENC, AudioQuality.fromStreamUrl("https://cdn.qq.com/AIM0001.mflac"))
        // 无前缀时按扩展名兜底：加密扩展名优先于明文同类
        assertEquals(AudioQuality.LOSSLESS_ENC, AudioQuality.fromStreamUrl("file:///x/unknown.mflac"))
        assertEquals(AudioQuality.LOSSLESS_ENC, AudioQuality.fromStreamUrl("file:///x/unknown.mgg"))
    }

    @Test
    fun `C100 不再是独立档位而是按扩展名兜底为标准音质`() {
        // 旧实现把 C100 当作最低档 LOWEST，但 QQ 音乐真实最低是 C200(ACC_48)。
        // 现在 C100 不再命中任何前缀，交由扩展名兜底 → .m4a 归入 STANDARD，
        // 这比「识别成一个服务端根本不存在的档位」更安全。
        assertEquals(
            AudioQuality.STANDARD,
            AudioQuality.fromStreamUrl("https://cdn.qq.com/C100001.m4a"),
        )
        assertTrue(
            "不应再有 C100 前缀的档位",
            AudioQuality.entries.none { it.prefix.equals("C100", ignoreCase = true) },
        )
    }

    @Test
    fun `nextLowerQuality 跳过加密与不可播放档并止于最低档`() {
        // 从 VINYL（加密，level=11）往下降：跳过 DTS_X(10, .mp4 不可播) → MASTER(9)
        assertEquals(AudioQuality.MASTER, AudioQuality.nextLowerQuality(AudioQuality.VINYL))
        // 从 LOSSLESS_ENC(3) 下降：跳过同级 OGG_640_ENC(3) 与 LOSSLESS(3) → VERY_HIGH(2)
        assertEquals(AudioQuality.VERY_HIGH, AudioQuality.nextLowerQuality(AudioQuality.LOSSLESS_ENC))
        // 从 OGG_640(3) 下降应先落到 LOSSLESS(FLAC)，而非直接跳过无损掉到 320k MP3
        assertEquals(AudioQuality.LOSSLESS, AudioQuality.nextLowerQuality(AudioQuality.OGG_640))
        // 最低档 LOW 没有更低档
        assertNull(AudioQuality.nextLowerQuality(AudioQuality.LOW))
        // 全链不得出现加密档或不可播放档（从第一个**可播放**的高档起算）
        var q: AudioQuality? = AudioQuality.MASTER
        while (q != null) {
            assertFalse("降级链不应包含加密档: $q", q.encrypted)
            assertTrue("降级链不应包含不可播放档: $q", q.playable)
            q = AudioQuality.nextLowerQuality(q)
        }
    }

    @Test
    fun `fromPrefKey 向后兼容历史键且自动归一到可播放档`() {
        assertEquals(AudioQuality.LOW, AudioQuality.fromPrefKey("lowest"))
        assertEquals(AudioQuality.LOW, AudioQuality.fromPrefKey("low"))
        assertEquals(AudioQuality.HIGH, AudioQuality.fromPrefKey(null))
        assertEquals(AudioQuality.HIGH, AudioQuality.fromPrefKey("不存在的键"))
        // 可播放档位原样解析
        assertEquals(AudioQuality.MASTER, AudioQuality.fromPrefKey("master"))
        assertEquals(AudioQuality.ATMOS, AudioQuality.fromPrefKey("atmos"))
        assertEquals(AudioQuality.HIRES, AudioQuality.fromPrefKey("hires"))
        // 不可播放档位（.mp4 / .nac）自动降到最近的可用档，避免启动无声
        // dts_x / atmos_db 均不可解码，解析后自动降到可播放档
        assertEquals(AudioQuality.MASTER, AudioQuality.fromPrefKey("dts_x"))
        assertEquals(AudioQuality.HIRES, AudioQuality.fromPrefKey("atmos_db"))
        assertEquals(AudioQuality.HIRES, AudioQuality.fromPrefKey("nac"))
    }

    @Test
    fun `SELECTABLE_TIERS 只含可播放的非加密档`() {
        assertTrue("可选项不应为空", AudioQuality.SELECTABLE_TIERS.isNotEmpty())
        AudioQuality.SELECTABLE_TIERS.forEach {
            assertFalse("加密档不应出现在选择页: $it", it.encrypted)
        }
        // LOW（48k AAC）官方已从选择列表移除
        assertFalse("LOW 不应出现在选择列表", AudioQuality.LOW in AudioQuality.SELECTABLE_TIERS)
        // .mp4 容器与 .nac 私有编码当前无法解码，必须排除
        // DTS_X 与 ATMOS_DB 保留在候选集：能否播放取决于设备是否内置对应解码器
        assertFalse("ATMOS_DB 是 .mp4 容器", AudioQuality.ATMOS_DB in AudioQuality.SELECTABLE_TIERS)
        assertFalse("NAC 是腾讯私有编码", AudioQuality.NAC in AudioQuality.SELECTABLE_TIERS)

        val expected = AudioQuality.entries
            .filter { it.playable && !it.encrypted && it != AudioQuality.LOW }
            .toSet()
        assertEquals("可选项应恰好等于可播放的非加密档", expected, AudioQuality.SELECTABLE_TIERS.toSet())
    }

    @Test
    fun `无法解码的档位被静态排除且不出现在选择列表`() {
        // 实测结论（下载真实文件 + ffprobe/ffmpeg 验证）：
        // DTS:X 的 .mp4 sample entry 是 `dtsx`，ffmpeg 的 dca 报
        // `Not a valid DCA frame`；杜比全景声 .mp4 同理；NAC 是私有编码。
        // 这些档位一律不可播，且**不出现在选择列表**。
        assertFalse("DTS:X 无法解码", AudioQuality.DTS_X.playable)
        assertFalse("杜比全景声无法解码", AudioQuality.ATMOS_DB.playable)
        assertFalse("NAC 是私有编码", AudioQuality.NAC.playable)
        assertTrue(AudioQuality.MASTER.playable)

        assertFalse(AudioQuality.DTS_X in AudioQuality.SELECTABLE_TIERS)
        assertFalse(AudioQuality.ATMOS_DB in AudioQuality.SELECTABLE_TIERS)
        assertFalse(AudioQuality.NAC in AudioQuality.SELECTABLE_TIERS)

        // 历史上存了 dts_x 的用户自动降级，避免启动无声
        assertEquals(AudioQuality.MASTER, AudioQuality.fromPrefKey("dts_x"))
        assertEquals(AudioQuality.HIRES, AudioQuality.nearestPlayable(AudioQuality.NAC))
    }

    @Test
    fun `加密档都有对应的非加密回落档`() {
        AudioQuality.entries.filter { it.encrypted }.forEach { enc ->
            val fallback = AudioQuality.nonEncryptedFallback(enc)
            assertNotNull("加密档 $enc 缺少回落档", fallback)
            assertFalse("回落档不能还是加密档: $fallback", fallback!!.encrypted)
        }
    }
}
