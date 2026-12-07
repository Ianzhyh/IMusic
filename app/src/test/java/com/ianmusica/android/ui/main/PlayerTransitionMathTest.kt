package com.ianmusica.android.ui.main

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerTransitionMathTest {

    @Test
    fun backgroundAlpha_staysTransparentEarlyAndCompletesBeforeOne() {
        assertEquals(0f, playerBackgroundAlpha(0f), 1e-5f)
        // Early stretch (p = 0.25) keeps background < 2% so live Liquid Glass shell stays translucent
        assertTrue(playerBackgroundAlpha(0.25f) < 0.02f)
        assertTrue(playerBackgroundAlpha(0.5f) in 0.10f..0.15f)
        assertEquals(1f, playerBackgroundAlpha(PlayerBackgroundHandoffEnd), 1e-5f)
        assertEquals(1f, playerBackgroundAlpha(1f), 1e-5f)
    }

    @Test
    fun miniContentAndFullForegroundAlphas_areStagedWithoutOverlapClashing() {
        assertEquals(1f, playerMiniContentAlpha(0f), 1e-5f)
        assertEquals(0f, playerContentAlpha(0f), 1e-5f)

        // Full foreground stays completely hidden until 0.30 so mini text never collides with full controls
        assertEquals(0f, playerContentAlpha(PlayerContentAppearStart), 1e-5f)
        assertTrue(playerMiniContentAlpha(PlayerContentAppearStart) in 0.15f..0.35f)

        // Mini content clears by 0.80, full foreground completes by 0.90
        assertEquals(0f, playerMiniContentAlpha(PlayerMiniContentFadeEnd), 1e-5f)
        assertEquals(1f, playerContentAlpha(PlayerContentAppearEnd), 1e-5f)
        assertEquals(1f, playerContentAlpha(1f), 1e-5f)
    }

    @Test
    fun containerRectAndCornerRadius_matchEndpointsAndClearCornerWhenSettled() {
        val src = Rect(left = 60f, top = 2100f, right = 1020f, bottom = 2232f)
        val dst = Rect(left = 0f, top = 0f, right = 1080f, bottom = 2400f)

        assertEquals(src, playerContainerRect(src, dst, 0f))
        assertEquals(dst, playerContainerRect(src, dst, 1f))

        val mid = playerContainerRect(src, dst, 0.5f)
        assertEquals(30f, mid.left, 1e-3f)
        assertEquals(1050f, mid.top, 1e-3f)
        assertEquals(1050f, mid.right, 1e-3f)
        assertEquals(2316f, mid.bottom, 1e-3f)

        assertEquals(66f, playerContainerCornerRadius(66f, 96f, 0f), 1e-3f)
        assertEquals(81f, playerContainerCornerRadius(66f, 96f, 0.5f), 1e-3f)
        assertEquals(0f, playerContainerCornerRadius(66f, 96f, 0.998f), 1e-3f)
        assertEquals(0f, playerContainerCornerRadius(66f, 96f, 1f), 1e-3f)
    }

    @Test
    fun miniContentOrigin_preservesMeasuredInsetFromExpandingContainer() {
        val srcContainer = Rect(left = 60f, top = 2100f, right = 1020f, bottom = 2232f)
        val srcContent = Rect(left = 78f, top = 2100f, right = 1002f, bottom = 2232f)
        val curContainer = Rect(left = 30f, top = 1050f, right = 1050f, bottom = 2316f)

        val origin = playerMiniContentOrigin(srcContent, srcContainer, curContainer)
        // Left inset remains exactly 18px from container.left; top inset remains 0px from container.top
        assertEquals(Offset(48f, 1050f), origin)
    }

    @Test
    fun containerAnchoredArtworkRect_matchesEndpointsAndPreventsEarlyTitleCollision() {
        val srcContainer = Rect(left = 60f, top = 2100f, right = 1020f, bottom = 2232f)
        val dstContainer = Rect(left = 0f, top = 0f, right = 1080f, bottom = 2400f)
        val srcArtwork = Rect(left = 84f, top = 2124f, right = 168f, bottom = 2208f) // 84px cover, 24px inset
        val dstArtwork = Rect(left = 108f, top = 320f, right = 972f, bottom = 1184f) // 864px centered cover

        val atStart = playerContainerAnchoredArtworkRect(
            srcArtwork, dstArtwork, srcContainer, dstContainer, 0f,
        )
        assertEquals(srcArtwork.left, atStart.left, 1e-3f)
        assertEquals(srcArtwork.top, atStart.top, 1e-3f)
        assertEquals(srcArtwork.width, atStart.width, 1e-3f)
        assertEquals(srcArtwork.height, atStart.height, 1e-3f)

        val atEnd = playerContainerAnchoredArtworkRect(
            srcArtwork, dstArtwork, srcContainer, dstContainer, 1f,
        )
        assertEquals(dstArtwork.left, atEnd.left, 1e-3f)
        assertEquals(dstArtwork.top, atEnd.top, 1e-3f)
        assertEquals(dstArtwork.width, atEnd.width, 1e-3f)
        assertEquals(dstArtwork.height, atEnd.height, 1e-3f)

        // At p = 0.1, container moves left by 6px while inset grows by 8.4px — artwork stays cleanly anchored
        val early = playerContainerAnchoredArtworkRect(
            srcArtwork, dstArtwork, srcContainer, dstContainer, 0.1f,
        )
        val earlyContainer = playerContainerRect(srcContainer, dstContainer, 0.1f)
        assertTrue(early.left >= earlyContainer.left + 24f)
        assertTrue(early.top >= earlyContainer.top + 24f)
        assertTrue(early.width > srcArtwork.width && early.width < dstArtwork.width)
    }

    @Test
    fun isUsableBounds_rejectsZeroOrNegativeDimensions() {
        assertFalse(Rect.Zero.isUsableBounds())
        assertFalse(Rect(10f, 10f, 10.2f, 50f).isUsableBounds())
        assertFalse(Rect(50f, 10f, 10f, 50f).isUsableBounds())
        assertTrue(Rect(10f, 10f, 54f, 54f).isUsableBounds())
    }
}
