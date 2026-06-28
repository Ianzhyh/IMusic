package com.example.ianmusic.network

import org.junit.Assert.assertEquals
import org.junit.Test

class RetrofitClientTest {

    @Test
    fun testAudioQualityPrefixes() {
        assertEquals("F000", AudioQuality.LOSSLESS.prefix)
        assertEquals("M500", AudioQuality.HIGH.prefix)
        assertEquals("C400", AudioQuality.STANDARD.prefix)
    }
}
