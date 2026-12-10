package com.ianmusica.android.ui.settings

import com.ianmusica.android.domain.DislikeCategory
import com.ianmusica.android.domain.DislikeEntry
import com.ianmusica.android.domain.DislikeOverview
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountUiHelpersTest {

    @Test
    fun classifyTodayListenDuration_handlesSecondsMinutesAndHours() {
        assertEquals(ListenDurationFormat.Seconds(0), classifyTodayListenDuration(-10))
        assertEquals(ListenDurationFormat.Seconds(0), classifyTodayListenDuration(0))
        assertEquals(ListenDurationFormat.Seconds(59), classifyTodayListenDuration(59))
        assertEquals(ListenDurationFormat.Minutes(1), classifyTodayListenDuration(60))
        assertEquals(ListenDurationFormat.Minutes(42), classifyTodayListenDuration(42 * 60 + 29))
        assertEquals(ListenDurationFormat.Hours(1), classifyTodayListenDuration(3600))
        assertEquals(ListenDurationFormat.HoursMinutes(1, 15), classifyTodayListenDuration(3600 + 15 * 60))
        assertEquals(ListenDurationFormat.Hours(2), classifyTodayListenDuration(7200 + 30))
    }

    @Test
    fun computeSoundPowerProgress_clampsAndHandlesMaxLevel() {
        assertEquals(1f, computeSoundPowerProgress(10, 100, reachMaxLevel = true), 0.0001f)
        assertEquals(0f, computeSoundPowerProgress(50, 0, reachMaxLevel = false), 0.0001f)
        assertEquals(0f, computeSoundPowerProgress(-5, 100, reachMaxLevel = false), 0.0001f)
        assertEquals(0.45f, computeSoundPowerProgress(45, 100, reachMaxLevel = false), 0.0001f)
        assertEquals(1f, computeSoundPowerProgress(150, 100, reachMaxLevel = false), 0.0001f)
    }

    @Test
    fun computeSoundPowerRemaining_neverReturnsNegative() {
        assertEquals(0, computeSoundPowerRemaining(10, 100, reachMaxLevel = true))
        assertEquals(0, computeSoundPowerRemaining(10, 0, reachMaxLevel = false))
        assertEquals(55, computeSoundPowerRemaining(45, 100, reachMaxLevel = false))
        assertEquals(0, computeSoundPowerRemaining(120, 100, reachMaxLevel = false))
    }

    @Test
    fun canSaveAlbumToCloud_requiresPositiveNumericIdAndCallback() {
        assertTrue(canSaveAlbumToCloud(numericAlbumId = 12345L, hasToggleCallback = true))
        assertFalse(canSaveAlbumToCloud(numericAlbumId = 0L, hasToggleCallback = true))
        assertFalse(canSaveAlbumToCloud(numericAlbumId = -1L, hasToggleCallback = true))
        assertFalse(canSaveAlbumToCloud(numericAlbumId = 12345L, hasToggleCallback = false))
    }

    @Test
    fun dislikeOverview_routesCategoriesAndCountsTotals() {
        val song = DislikeEntry(id = 1L, title = "Song A", subtitle = "Artist A", category = DislikeCategory.SONGS)
        val artist = DislikeEntry(id = 2L, title = "Artist B", category = DislikeCategory.ARTISTS)
        val style = DislikeEntry(id = 3L, title = "Rock", category = DislikeCategory.STYLES)
        val overview = DislikeOverview(
            songs = listOf(song),
            artists = listOf(artist),
            styles = listOf(style),
        )

        assertEquals(listOf(song), overview.itemsFor(DislikeCategory.SONGS))
        assertEquals(listOf(artist), overview.itemsFor(DislikeCategory.ARTISTS))
        assertEquals(listOf(style), overview.itemsFor(DislikeCategory.STYLES))
        assertEquals(3, overview.totalCount)
    }
}
