package com.ianmusica.android.ui.components

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.dp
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
}
