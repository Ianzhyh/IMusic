package com.ianmusica.android.network

import com.ianmusica.android.domain.AudioQuality
import org.junit.Assert.assertEquals
import org.junit.Test

class AudioQualityTest {

    @Test
    fun testAudioQualityPrefixes() {
        assertEquals("F000", AudioQuality.LOSSLESS.prefix)
        assertEquals("M500", AudioQuality.HIGH.prefix)
        assertEquals("C400", AudioQuality.STANDARD.prefix)
    }
}
