package com.ianmusica.android.network

import com.ianmusica.android.domain.AudioQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AudioQualityTest {

    @Test
    fun testAudioQualityPrefixes() {
        assertEquals("F000", AudioQuality.LOSSLESS.prefix)
        assertEquals("M500", AudioQuality.HIGH.prefix)
        assertEquals("C400", AudioQuality.STANDARD.prefix)
    }

    @Test
    fun `fromStreamUrl 准确识别九档 QQ 音质前缀与本地扩展名`() {
        assertEquals(AudioQuality.MASTER, AudioQuality.fromStreamUrl("https://cdn.qq.com/AI00001.flac?vkey=abc"))
        assertEquals(AudioQuality.ATMOS, AudioQuality.fromStreamUrl("https://cdn.qq.com/Q001001.flac?vkey=abc"))
        assertEquals(AudioQuality.HIRES, AudioQuality.fromStreamUrl("https://cdn.qq.com/RS01001.flac?vkey=abc"))
        assertEquals(AudioQuality.LOSSLESS, AudioQuality.fromStreamUrl("https://cdn.qq.com/F000001.flac"))
        assertEquals(AudioQuality.VERY_HIGH, AudioQuality.fromStreamUrl("https://cdn.qq.com/M800001.mp3"))
        assertEquals(AudioQuality.HIGH, AudioQuality.fromStreamUrl("https://cdn.qq.com/M500001.mp3"))
        assertEquals(AudioQuality.STANDARD, AudioQuality.fromStreamUrl("https://cdn.qq.com/C400001.m4a"))
        assertEquals(AudioQuality.LOW, AudioQuality.fromStreamUrl("https://cdn.qq.com/C200001.m4a"))
        assertEquals(AudioQuality.LOWEST, AudioQuality.fromStreamUrl("https://cdn.qq.com/C100001.m4a"))

        assertEquals(AudioQuality.LOSSLESS, AudioQuality.fromStreamUrl("file:///storage/emulated/0/Music/song.flac"))
        assertEquals(AudioQuality.HIGH, AudioQuality.fromStreamUrl("/sdcard/Music/song.mp3"))
        assertEquals(AudioQuality.STANDARD, AudioQuality.fromStreamUrl("content://media/external/audio/123.m4a"))
        assertNull(AudioQuality.fromStreamUrl("http://cached.example/stream"))
    }
}
