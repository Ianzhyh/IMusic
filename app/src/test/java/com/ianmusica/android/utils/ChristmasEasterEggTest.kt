package com.ianmusica.android.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class ChristmasEasterEggTest {
    private val zone = ZoneId.of("Asia/Shanghai")

    @Test
    fun `Christmas window is active from Dec 24 00 00 through Dec 26 00 00 exclusive`() {
        assertFalse(ChristmasEasterEgg.isActive(ZonedDateTime.of(2026, 12, 23, 23, 59, 59, 999_000_000, zone)))
        assertTrue(ChristmasEasterEgg.isActive(ZonedDateTime.of(2026, 12, 24, 0, 0, 0, 0, zone)))
        assertTrue(ChristmasEasterEgg.isActive(ZonedDateTime.of(2026, 12, 24, 22, 0, 0, 0, zone)))
        assertTrue(ChristmasEasterEgg.isActive(ZonedDateTime.of(2026, 12, 25, 23, 59, 59, 999_000_000, zone)))
        assertFalse(ChristmasEasterEgg.isActive(ZonedDateTime.of(2026, 12, 26, 0, 0, 0, 0, zone)))
        assertFalse(ChristmasEasterEgg.isActive(ZonedDateTime.of(2026, 12, 27, 0, 0, 0, 0, zone)))
    }

    @Test
    fun `next boundary before during and after window triggers at correct local midnight`() {
        val before = ZonedDateTime.of(2026, 12, 23, 23, 59, 59, 999_000_000, zone)
        assertEquals(ZonedDateTime.of(2026, 12, 24, 0, 0, 0, 0, zone), ChristmasEasterEgg.nextBoundary(before))
        assertEquals(1L, ChristmasEasterEgg.millisUntilBoundary(before))

        val atStart = ZonedDateTime.of(2026, 12, 24, 0, 0, 0, 0, zone)
        assertEquals(ZonedDateTime.of(2026, 12, 26, 0, 0, 0, 0, zone), ChristmasEasterEgg.nextBoundary(atStart))
        assertEquals(172_800_000L, ChristmasEasterEgg.millisUntilBoundary(atStart))

        val atEnd = ZonedDateTime.of(2026, 12, 26, 0, 0, 0, 0, zone)
        assertEquals(ZonedDateTime.of(2027, 12, 24, 0, 0, 0, 0, zone), ChristmasEasterEgg.nextBoundary(atEnd))

        val after = ZonedDateTime.of(2026, 12, 31, 23, 59, 0, 0, zone)
        assertEquals(ZonedDateTime.of(2027, 12, 24, 0, 0, 0, 0, zone), ChristmasEasterEgg.nextBoundary(after))
    }

    @Test
    fun `window uses local time zone and repeats every year`() {
        val utc = ZoneId.of("UTC")
        val dec23EndUtc = ZonedDateTime.of(2026, 12, 23, 15, 59, 59, 0, utc)
        val dec23EndShanghai = ZonedDateTime.of(2026, 12, 23, 23, 59, 59, 0, zone)
        assertEquals(dec23EndUtc.toInstant(), dec23EndShanghai.toInstant())
        assertFalse(ChristmasEasterEgg.isActive(dec23EndUtc))
        assertFalse(ChristmasEasterEgg.isActive(dec23EndShanghai))
        assertTrue(ChristmasEasterEgg.isActive(ZonedDateTime.of(2030, 12, 25, 8, 0, 0, 0, zone)))
        assertFalse(ChristmasEasterEgg.isActive(ZonedDateTime.of(2030, 12, 26, 8, 0, 0, 0, zone)))
    }

    @Test
    fun `winter window is not active in summer`() {
        assertFalse(ChristmasEasterEgg.isActive(ZonedDateTime.of(2026, 7, 25, 12, 0, 0, 0, zone)))
    }

    @Test
    fun `snow burst fades in holds then fully fades out and never loops`() {
        assertEquals(0f, ChristmasEasterEgg.snowBurstAlpha(-0.1f), 0f)
        assertEquals(0f, ChristmasEasterEgg.snowBurstAlpha(0f), 0f)
        val entering = ChristmasEasterEgg.snowBurstAlpha(0.3f)
        assertTrue(entering > 0f && entering < 1f)
        assertEquals(1f, ChristmasEasterEgg.snowBurstAlpha(1.2f), 0f)
        assertEquals(1f, ChristmasEasterEgg.snowBurstAlpha(5f), 0f)
        assertEquals(1f, ChristmasEasterEgg.snowBurstAlpha(30f), 0f)
        val leaving = ChristmasEasterEgg.snowBurstAlpha(44.2f)
        assertTrue(leaving > 0f && leaving < 1f)
        assertEquals(0f, ChristmasEasterEgg.snowBurstAlpha(ChristmasEasterEgg.SNOW_BURST_SECONDS), 0f)
        assertEquals(0f, ChristmasEasterEgg.snowBurstAlpha(60f), 0f)
    }
}
