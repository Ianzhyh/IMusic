package com.ianmusica.android.ui.search

import com.ianmusica.android.navigation.Screen
import com.ianmusica.android.ui.main.resolveTabletTopTabSelectedKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchBarMorphTest {

    @Test
    fun imeLift_tracksBothRiseAndFallContinuouslyWithoutTeleport() {
        val restPx = 60 // 20dp @ 3x
        val gapPx = 30 // 10dp @ 3x
        val maxLiftPx = 2200

        // Keyboard closed or below rest margin -> 0 lift
        assertEquals(0, computeSearchImeLiftPx(0, restPx, gapPx, maxLiftPx))
        assertEquals(0, computeSearchImeLiftPx(15, restPx, gapPx, maxLiftPx))
        assertEquals(0, computeSearchImeLiftPx(30, restPx, gapPx, maxLiftPx))

        // Rising frames increase smoothly
        val riseFrames = listOf(100, 300, 600, 900).map {
            computeSearchImeLiftPx(it, restPx, gapPx, maxLiftPx)
        }
        assertEquals(listOf(70, 270, 570, 870), riseFrames)

        // Falling frames MUST decrease smoothly (no ratchet freeze / teleport on final frame!)
        val fallFrames = listOf(900, 700, 500, 250, 80, 30, 0).map {
            computeSearchImeLiftPx(it, restPx, gapPx, maxLiftPx)
        }
        assertEquals(listOf(870, 670, 470, 220, 50, 0, 0), fallFrames)
        for (i in 1 until fallFrames.size) {
            assertTrue(fallFrames[i] <= fallFrames[i - 1])
        }

        // Clamped in split-screen / floating window so bar never escapes viewport
        assertEquals(500, computeSearchImeLiftPx(900, restPx, gapPx, maxLiftPx = 500))
    }

    @Test
    fun phoneSearchMorphFrame_matchesRestingOrbAtZeroAndExpandedBarAtOne() {
        val hostW = 1170f // 390dp @ 3x
        val orbSize = 174f // 58dp @ 3x
        val bottomBarPad = 60f // 20dp @ 3x
        val orbLeft = hostW - bottomBarPad - orbSize // 936f
        val expandedPad = 48f // 16dp @ 3x
        val barHeight = 150f // 50dp @ 3x
        val gap = 24f // 8dp @ 3x

        val collapsed = computePhoneSearchBarMorphFrame(
            hostWidthPx = hostW,
            orbLeftPx = orbLeft,
            orbWidthPx = orbSize,
            orbHeightPx = orbSize,
            expandedHorizontalPaddingPx = expandedPad,
            expandedFieldHeightPx = barHeight,
            closeButtonSizePx = barHeight,
            restingGapPx = gap,
            progress = 0f,
            isLtr = true,
        )
        assertEquals(orbLeft, collapsed.fieldLeftPx, 1e-3f)
        assertEquals(orbSize, collapsed.fieldWidthPx, 1e-3f)
        assertEquals(orbSize, collapsed.fieldHeightPx, 1e-3f)
        assertFalse(collapsed.showCloseButton)
        assertEquals(0f, collapsed.contentReveal, 1e-5f)

        val expanded = computePhoneSearchBarMorphFrame(
            hostWidthPx = hostW,
            orbLeftPx = orbLeft,
            orbWidthPx = orbSize,
            orbHeightPx = orbSize,
            expandedHorizontalPaddingPx = expandedPad,
            expandedFieldHeightPx = barHeight,
            closeButtonSizePx = barHeight,
            restingGapPx = gap,
            progress = 1f,
            isLtr = true,
        )
        assertEquals(expandedPad, expanded.fieldLeftPx, 1e-3f)
        assertEquals(barHeight, expanded.fieldHeightPx, 1e-3f)
        assertTrue(expanded.showCloseButton)
        assertEquals(1f, expanded.closeReveal, 1e-5f)
        assertEquals(1f, expanded.contentReveal, 1e-5f)
        // Exact 8dp resting gap between search capsule right edge and close orb left edge
        val actualGap = expanded.closeLeftPx - (expanded.fieldLeftPx + expanded.fieldWidthPx)
        assertEquals(gap, actualGap, 1e-2f)
        // Close orb right edge aligns with hostW - expandedPad
        assertEquals(hostW - expandedPad, expanded.closeLeftPx + expanded.closeSizePx, 1e-2f)
    }

    @Test
    fun simultaneousBottomBarSlideAndSearchMorph_neverCollideAcrossFullCurve() {
        val hostW = 1170f // 390dp @ 3x
        val bottomBarPad = 60f // 20dp @ 3x
        val orbSize = 174f // 58dp @ 3x
        val gap = 24f // 8dp @ 3x
        val mainBarWidth = hostW - 2f * bottomBarPad - orbSize - gap // 852f
        val orbLeft = hostW - bottomBarPad - orbSize // 936f
        val extraClearance = 84f // 28dp @ 3x

        for (step in 0..20) {
            val p = step / 20f
            val mainSlide = computeBottomTabSlideOffsetPx(
                mainBarWidthPx = mainBarWidth,
                extraClearancePx = extraClearance,
                progress = p,
                isLtr = true,
            )
            val mainRightInHost = bottomBarPad + mainSlide + mainBarWidth
            val searchFrame = computePhoneSearchBarMorphFrame(
                hostWidthPx = hostW,
                orbLeftPx = orbLeft,
                orbWidthPx = orbSize,
                orbHeightPx = orbSize,
                expandedHorizontalPaddingPx = 48f,
                expandedFieldHeightPx = 150f,
                closeButtonSizePx = 150f,
                restingGapPx = gap,
                progress = p,
                isLtr = true,
            )
            assertTrue(
                "Overlap at p=$p: mainRight=$mainRightInHost >= fieldLeft=${searchFrame.fieldLeftPx}",
                searchFrame.fieldLeftPx - mainRightInHost >= gap - 1f,
            )
        }
    }

    @Test
    fun revealCurves_stayCleanlyBoundedAndMonotonic() {
        assertEquals(0f, searchCancelRevealProgress(0f), 1e-5f)
        assertEquals(0f, searchCancelRevealProgress(0.30f), 1e-5f)
        assertEquals(1f, searchCancelRevealProgress(1f), 1e-5f)

        assertEquals(0f, searchContentRevealProgress(0f), 1e-5f)
        assertEquals(0f, searchContentRevealProgress(0.22f), 1e-5f)
        assertEquals(1f, searchContentRevealProgress(0.75f), 1e-5f)
        assertEquals(1f, searchContentRevealProgress(1f), 1e-5f)
    }

    @Test
    fun resolveTabletTopTabSelectedKey_selectsSearchExclusivelyOnSearchRoute() {
        val mainTabs = listOf(Screen.Listen, Screen.Browse, Screen.Library)

        // Entering Search from Home must select Screen.Search (never leave Screen.Listen active)
        assertEquals(
            Screen.Search,
            resolveTabletTopTabSelectedKey(Screen.Search, mainTabs, Screen.Listen),
        )
        // Main tabs select themselves
        assertEquals(
            Screen.Browse,
            resolveTabletTopTabSelectedKey(Screen.Browse, mainTabs, Screen.Listen),
        )
        // Non-main top-tab routes (e.g. Downloads) fall back to lastMainTab
        assertEquals(
            Screen.Library,
            resolveTabletTopTabSelectedKey(Screen.Downloads, mainTabs, Screen.Library),
        )
    }

    @Test
    fun computeSearchCategoryColumns_adaptsToAvailablePaneWidth() {
        assertEquals(2, computeSearchCategoryColumns(390))
        assertEquals(2, computeSearchCategoryColumns(519))
        assertEquals(3, computeSearchCategoryColumns(520))
        assertEquals(3, computeSearchCategoryColumns(680))
        assertEquals(4, computeSearchCategoryColumns(720))
        assertEquals(4, computeSearchCategoryColumns(960))
        assertEquals(5, computeSearchCategoryColumns(1020))
        assertEquals(5, computeSearchCategoryColumns(1280))
    }
}
