package com.ianmusica.android.ui.components

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.ianmusica.android.ui.listen.HeroUpwardParallaxFactor
import com.ianmusica.android.ui.listen.artistHeroTitleColor
import com.ianmusica.android.ui.listen.computeHeroBackdropScale
import com.ianmusica.android.ui.listen.computeHeroParallaxOffsetPx
import com.ianmusica.android.ui.listen.computeHeroPullVisualPx
import com.ianmusica.android.ui.listen.computeTopFlingStretchPx
import com.ianmusica.android.ui.listen.invertHeroPullVisualPx
import io.github.neoruaa.glasmio.ui.shouldAbortMenuRetraction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UiPolishMathTest {

    @Test
    fun computeStrokeArcInset_keepsOuterStrokeAndAntiAliasingInsideCanvas() {
        val canvasPx = 78f // 26.dp @ 3x
        val strokePx = 9f  // ~3.dp @ 3x
        val (inset, diameter) = computeStrokeArcInset(
            canvasMinDimensionPx = canvasPx,
            strokeWidthPx = strokePx,
        )

        val outerStart = inset - strokePx / 2f
        val outerEnd = inset + diameter + strokePx / 2f
        assertTrue("Outer start edge must not overflow canvas left/top: $outerStart", outerStart >= 0f)
        assertTrue("Outer end edge must not overflow canvas right/bottom: $outerEnd", outerEnd <= canvasPx)
        // Arc centerline must stay concentric with canvas center (radius = diameter / 2)
        assertEquals(canvasPx / 2f, inset + diameter / 2f, 0.001f)
    }

    @Test
    fun computeStrokeArcInset_smallRing_staysBoundedAndConcentric() {
        val canvasPx = 54f // 18.dp @ 3x
        val strokePx = 7.2f
        val (inset, diameter) = computeStrokeArcInset(
            canvasMinDimensionPx = canvasPx,
            strokeWidthPx = strokePx,
        )

        assertTrue(inset - strokePx / 2f >= 0f)
        assertTrue(inset + diameter + strokePx / 2f <= canvasPx)
        assertEquals(canvasPx / 2f, inset + diameter / 2f, 0.001f)
    }

    @Test
    fun computeStrokeArcInset_degenerateInputs_neverProduceNegativeValues() {
        assertEquals(0f to 0f, computeStrokeArcInset(0f, 4f))
        assertEquals(0f to 0f, computeStrokeArcInset(-10f, 4f))

        val (inset, diameter) = computeStrokeArcInset(10f, 20f)
        assertTrue(inset >= 0f)
        assertTrue(diameter >= 0f)
        assertEquals(5f, inset + diameter / 2f, 0.001f)
    }

    @Test
    fun shouldAbortMenuRetraction_allowsStationaryAndInPlaceResize() {
        val thresholdPx = 30f // 10.dp @ 3x
        val baseline = Rect(left = 280f, top = 700f, right = 360f, bottom = 744f)

        // Exact same bounds
        assertFalse(shouldAbortMenuRetraction(baseline, baseline, thresholdPx))
        // Minor press-release relaxation (< 10dp)
        assertFalse(
            shouldAbortMenuRetraction(
                baseline,
                Rect(left = 284f, top = 702f, right = 356f, bottom = 742f),
                thresholdPx,
            ),
        )
        // Right-aligned popup button shrinks width (e.g. "无损 FLAC" -> "标准"): right edge fixed
        assertFalse(
            shouldAbortMenuRetraction(
                baseline,
                Rect(left = 325f, top = 700f, right = 360f, bottom = 744f),
                thresholdPx,
            ),
        )
        // Left-aligned popup button grows width: left edge fixed
        assertFalse(
            shouldAbortMenuRetraction(
                baseline,
                Rect(left = 280f, top = 700f, right = 440f, bottom = 744f),
                thresholdPx,
            ),
        )
        // Null baseline never aborts
        assertFalse(shouldAbortMenuRetraction(null, baseline, thresholdPx))
    }

    @Test
    fun shouldAbortMenuRetraction_abortsOnPagePushSheetDismissOrDetach() {
        val thresholdPx = 30f
        val baseline = Rect(left = 280f, top = 700f, right = 360f, bottom = 744f)

        // Host page horizontal push parallax (-110px)
        assertTrue(
            shouldAbortMenuRetraction(
                baseline,
                baseline.translate(-110f, 0f),
                thresholdPx,
            ),
        )
        // BottomSheet vertical slide-down dismissal (+60px)
        assertTrue(
            shouldAbortMenuRetraction(
                baseline,
                baseline.translate(0f, 60f),
                thresholdPx,
            ),
        )
        // Detached or empty anchor
        assertTrue(shouldAbortMenuRetraction(baseline, null, thresholdPx))
        assertTrue(shouldAbortMenuRetraction(baseline, Rect.Zero, thresholdPx))
    }

    @Test
    fun motionPresets_keepSnappyStiffnessAndRestingGapContract() {
        assertEquals(8.dp, SpringPresets.LiquidContactRestingGap)
        assertTrue(SpringPresets.liquidDroplet<Float>().stiffness >= 380f)
        assertTrue(SpringPresets.playerMorph<Float>().stiffness >= 500f)
        assertTrue(SpringPresets.searchMorph().stiffness >= 700f)
        assertTrue(SpringPresets.pageParallax<Float>().stiffness >= 500f)
    }

    @Test
    fun artistStretchyHeroMath_rubberBandAndInverseStayContinuousAndAligned() {
        val maxVisual = 660f // 220dp @ 3x
        assertEquals(0f, computeHeroPullVisualPx(0f, maxVisual), 0.001f)
        assertEquals(0f, computeHeroPullVisualPx(-50f, maxVisual), 0.001f)

        val small = computeHeroPullVisualPx(100f, maxVisual)
        val medium = computeHeroPullVisualPx(300f, maxVisual)
        val deep = computeHeroPullVisualPx(1200f, maxVisual)
        assertTrue("Rubber-band pull must increase monotonically", small > 0f && medium > small && deep > medium)
        assertTrue("Visual pull must asymptotically stay under maxVisual", deep < maxVisual)

        // Exact inverse round-trip ensures zero jump when grabbing hero mid-snapback
        val recoveredRaw = invertHeroPullVisualPx(medium, maxVisual)
        assertEquals(300f, recoveredRaw, 0.5f)
        assertEquals(medium, computeHeroPullVisualPx(recoveredRaw, maxVisual), 0.5f)

        // Backdrop scale matches exact stretched height (baseHeight * scale == baseHeight + pull)
        val baseH = 1140f
        assertEquals(1f, computeHeroBackdropScale(baseH, 0f), 0.0001f)
        val scale = computeHeroBackdropScale(baseH, medium)
        assertEquals(baseH + medium, baseH * scale, 0.5f)

        // Top fling cushion stays zero below threshold and capped at maxBounce
        assertEquals(0f, computeTopFlingStretchPx(200f, 140f), 0.001f)
        assertTrue(computeTopFlingStretchPx(3000f, 140f) in 1f..140f)
        assertEquals(140f, computeTopFlingStretchPx(50000f, 140f), 0.001f)

        // Upward 0.6x parallax stays 0 during pull-down and moves slower than foreground during scroll-up
        assertEquals(0f, computeHeroParallaxOffsetPx(0f, 120f), 0.001f)
        assertEquals(0f, computeHeroParallaxOffsetPx(100f, 50f), 0.001f)
        assertEquals(-200f * HeroUpwardParallaxFactor, computeHeroParallaxOffsetPx(200f, 0f), 0.001f)
    }

    @Test
    fun artistHeroTitleColor_preservesThemeHueWithHighReadability() {
        val warmGold = Color(0xFFC9A05B)
        val darkTitle = artistHeroTitleColor(warmGold, isDark = true)
        assertTrue("Dark hero title should be brighter than base accent", darkTitle.luminance() > warmGold.luminance())
        assertTrue("Dark hero title must keep warm theme tint rather than pure white", darkTitle.red > darkTitle.blue + 0.10f)

        val deepGold = Color(0xFF8C6324)
        val lightTitle = artistHeroTitleColor(deepGold, isDark = false)
        assertTrue("Light hero title should stay darker for light-mode contrast", lightTitle.luminance() < deepGold.luminance())
        assertTrue("Light hero title must keep theme tint", lightTitle.red > lightTitle.blue + 0.10f)
    }
}
