package com.ianmusica.android.ui.lyrics

import android.view.Surface
import androidx.compose.ui.graphics.Color
import com.ianmusica.android.domain.LyricChar
import com.ianmusica.android.domain.LyricLine
import com.ianmusica.android.domain.PlayerBackgroundStyle
import com.ianmusica.android.playback.AlbumPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

class FullscreenLyricsMathTest {

    // ── AMLL CIE LAB & OkLab color space math ──────────────────────────────────

    @Test
    fun `rgb255ToLab and labToRgb255 round-trip saturated and neutral colors accurately`() {
        val samples = listOf(
            floatArrayOf(220f, 48f, 92f),
            floatArrayOf(38f, 128f, 232f),
            floatArrayOf(240f, 196f, 64f),
            floatArrayOf(42f, 44f, 52f),
            floatArrayOf(180f, 180f, 180f),
        )
        for (rgb in samples) {
            val lab = rgb255ToLab(rgb[0], rgb[1], rgb[2])
            val back = labToRgb255(lab[0], lab[1], lab[2])
            assertEquals("R round-trip for ${rgb.contentToString()}", rgb[0], back[0], 1.5f)
            assertEquals("G round-trip for ${rgb.contentToString()}", rgb[1], back[1], 1.5f)
            assertEquals("B round-trip for ${rgb.contentToString()}", rgb[2], back[2], 1.5f)
        }
    }

    @Test
    fun `srgbToOkLab and okLabToSrgb round-trip cleanly and lerpOkLab stays vibrant`() {
        val samples = listOf(
            Color(0xFFE63946),
            Color(0xFF1D3557),
            Color(0xFF2A9D8F),
            Color(0xFFE9C46A),
            Color(0xFF8338EC),
        )
        for (c in samples) {
            val ok = srgbToOkLab(c)
            val back = okLabToSrgb(ok[0], ok[1], ok[2])
            assertEquals(c.red, back.red, 0.005f)
            assertEquals(c.green, back.green, 0.005f)
            assertEquals(c.blue, back.blue, 0.005f)
        }

        // Opposite hues (deep blue -> warm coral) interpolated in OkLab should stay clean and luminous, not muddy grey
        val from = Color(0xFF2852E8)
        val to = Color(0xFFFF6B4A)
        val mid = lerpOkLab(from, to, 0.5f)
        val midOk = srgbToOkLab(mid)
        assertTrue("OkLab midpoint lightness should remain balanced", midOk[0] in 0.45f..0.75f)
        assertEquals(from, lerpOkLab(from, to, 0f))
        assertEquals(to, lerpOkLab(from, to, 1f))
    }

    // ── AMLL Deterministic CIE LAB K-Means++ Clustering ────────────────────────

    @Test
    fun `clusterKMeansLab is deterministic, ignores near-white noise, and separates distinct clusters`() {
        val histogram = listOf(
            AmllColorCount(254f, 253f, 252f, 400), // near-white border noise -> ignored
            AmllColorCount(225f, 42f, 88f, 320),   // crimson
            AmllColorCount(220f, 46f, 92f, 280),
            AmllColorCount(32f, 96f, 232f, 260),   // cobalt blue
            AmllColorCount(38f, 102f, 224f, 210),
            AmllColorCount(244f, 192f, 52f, 190),  // warm gold
            AmllColorCount(28f, 184f, 152f, 150),  // emerald teal
        )
        val runA = clusterKMeansLab(histogram, clusterCount = 4, ignoreNearWhite = true)
        val runB = clusterKMeansLab(histogram, clusterCount = 4, ignoreNearWhite = true)
        assertEquals("Deterministic mulberry32 seed must produce identical clusters", runA, runB)
        assertEquals(4, runA.size)
        // Near-white border should NOT dominate the resulting clusters
        assertTrue(
            "Filtered near-white should not appear as a pure white cluster",
            runA.none { it.red > 0.96f && it.green > 0.96f && it.blue > 0.96f },
        )
        // Top cluster should correspond to the heaviest crimson cluster
        assertTrue("Top weighted cluster should be crimson-red", runA[0].red > 0.78f && runA[0].green < 0.30f)
    }

    @Test
    fun `buildAmllCoverPaletteFromColors and deriveFallbackAmllPalette produce valid 6-color & 4-OkLab palettes`() {
        val brightCover = listOf(
            Color(0xFFF6F2EC),
            Color(0xFFEDE2D8),
            Color(0xFFD8B8A8),
            Color(0xFFE8C8B0),
        )
        val lightPalette = buildAmllCoverPaletteFromColors(brightCover)
        assertEquals(6, lightPalette.colors.size)
        assertEquals(12, lightPalette.okLabFour.size)
        assertTrue("Light pastel cover should flag isLightCover for readable lyrics veil", lightPalette.isLightCover)
        assertTrue(
            "Curated cover colors should cap excessive lightness so white lyrics remain legible",
            lightPalette.colors.all { srgbToOkLab(it)[0] <= 0.76f },
        )
        assertTrue("backdropDark must stay deep dark", srgbToOkLab(lightPalette.backdropDark)[0] <= 0.24f)

        val darkAlbum = AlbumPalette(
            primary = Color(0xFF2D1E5F),
            secondary = Color(0xFF8B2E6B),
            tertiary = Color(0xFF18365E),
            base = Color(0xFF121024),
            themeColor = Color(0xFFD94A8C),
        )
        val fallback = deriveFallbackAmllPalette(darkAlbum)
        assertEquals(6, fallback.colors.size)
        assertEquals(12, fallback.okLabFour.size)
        assertFalse("Rich dark cover should not trigger light-cover veil", fallback.isLightCover)
        assertTrue("Bloom color should be luminous", srgbToOkLab(fallback.bloomColor)[0] >= 0.68f)

        val nullFallback = deriveFallbackAmllPalette(null)
        assertEquals(6, nullFallback.colors.size)
        assertEquals(12, nullFallback.okLabFour.size)
    }

    // ── Paper Design & AMLL AGSL Shader Integrity ──────────────────────────────

    @Test
    fun `deriveIsolationFlowSeed is deterministic per song and yields bounded shader flow parameters`() {
        val (randA, flowA) = deriveIsolationFlowSeed("song_mid_001")
        val (randB, flowB) = deriveIsolationFlowSeed("song_mid_001")
        assertTrue(randA.contentEquals(randB))
        assertTrue(flowA.contentEquals(flowB))
        assertEquals(3, randA.size)
        assertEquals(4, flowA.size)
        assertTrue("Frequency in [2.6, 4.8]", flowA[0] in 2.6f..4.81f)
        assertTrue("Amplitude divisor in [6.5, 11.0]", flowA[1] in 6.5f..11.01f)
        assertTrue("Speed magnitude in [0.28, 0.50]", abs(flowA[2]) in 0.28f..0.51f)
        assertTrue("Axis tilt in [0, PI]", flowA[3] in 0f..3.15f)
    }

    @Test
    fun `all 7 AGSL shader sources are non-blank and SkSL-compliant without unsupported GLSL derivatives`() {
        val shaders = listOf(
            "PAPER_MESH_GRADIENT_AGSL" to PAPER_MESH_GRADIENT_AGSL,
            "AMLL_ISOLATION_OKLAB_AGSL" to AMLL_ISOLATION_OKLAB_AGSL,
            "PAPER_ECHO_RINGS_AGSL" to PAPER_ECHO_RINGS_AGSL,
            "PAPER_SOFT_PASTEL_AGSL" to PAPER_SOFT_PASTEL_AGSL,
            "PAPER_GOD_RAYS_AGSL" to PAPER_GOD_RAYS_AGSL,
            "PAPER_GRAIN_GRADIENT_AGSL" to PAPER_GRAIN_GRADIENT_AGSL,
            "PAPER_SMOKE_RING_AGSL" to PAPER_SMOKE_RING_AGSL,
        )
        assertEquals(FullscreenShaderStyle.entries.size, shaders.size)
        for ((name, src) in shaders) {
            assertTrue("$name must define half4 main(float2 fragCoord)", src.contains("half4 main(float2 fragCoord)"))
            assertTrue("$name must declare uResolution uniform", src.contains("uniform float2 uResolution;"))
            assertTrue("$name must declare uTime uniform", src.contains("uniform float uTime;"))
            assertFalse("$name must not use unsupported SkSL fwidth()", src.contains("fwidth("))
            assertFalse("$name must not use unsupported SkSL dFdx()", src.contains("dFdx("))
            assertFalse("$name must not use unsupported SkSL dFdy()", src.contains("dFdy("))
            assertFalse("$name must not use unsupported WebGL texture()", src.contains("texture("))
        }
    }

    // ── AuraPlayer Spatial Gyro Parallax Filter ────────────────────────────────

    @Test
    fun `SpatialGyroFilter stays bounded in unit range, recenters smoothly, and remaps all 4 rotations`() {
        val filter = SpatialGyroFilter()
        // Sustained strong angular velocity must remain smoothly bounded inside (-1, 1) via tanh
        repeat(40) {
            filter.ingestAngularVelocity(wxRadPerSec = 3.5f, wyRadPerSec = -4.2f, dtSec = 0.016f, displayRotation = Surface.ROTATION_0)
            val (x, y) = filter.step(0.016f)
            assertTrue("x bounded: $x", x in -1f..1f)
            assertTrue("y bounded: $y", y in -1f..1f)
        }
        val peakMag = abs(filter.x) + abs(filter.y)
        assertTrue("Active tilt should displace visibly", peakMag > 0.8f)

        // When motion stops, soft auto-recentering brings tilt smoothly back toward zero
        repeat(240) {
            filter.step(0.016f)
        }
        assertTrue("Auto-recentering should relax x near 0, got ${filter.x}", abs(filter.x) < 0.05f)
        assertTrue("Auto-recentering should relax y near 0, got ${filter.y}", abs(filter.y) < 0.05f)

        // Verify all 4 display rotations map axes orthogonally without zeroing out
        assertEquals(2f to 1f, SpatialGyroFilter.remapAxes(1f, 2f, Surface.ROTATION_0))
        assertEquals(-1f to 2f, SpatialGyroFilter.remapAxes(1f, 2f, Surface.ROTATION_90))
        assertEquals(-2f to -1f, SpatialGyroFilter.remapAxes(1f, 2f, Surface.ROTATION_180))
        assertEquals(1f to -2f, SpatialGyroFilter.remapAxes(1f, 2f, Surface.ROTATION_270))

        filter.reset()
        assertEquals(0f, filter.x, 0.0001f)
        assertEquals(0f, filter.y, 0.0001f)
    }

    // ── Optical Blur-Dissolve Single-Line Lyrics State & Navigation ────────────

    @Test
    fun `resolveOpticalLyricSlot handles empty, intro, active line, long interlude, short gap, and outro`() {
        assertEquals(OpticalLyricSlot.Empty, resolveOpticalLyricSlot(emptyList(), 2_000L))

        val lines = listOf(
            LyricLine(
                timeMs = 5_000L,
                endTimeMs = 8_000L,
                text = "风吹过云层与海岸线",
                chars = listOf(
                    LyricChar("风吹过", 5_000L, 1_500L),
                    LyricChar("云层与海岸线", 6_500L, 1_500L),
                ),
            ),
            LyricLine(
                timeMs = 15_000L, // 7.0s gap after line 0 -> triggers long interlude
                endTimeMs = 18_500L,
                text = "星光落进静止的窗前",
            ),
            LyricLine(
                timeMs = 20_500L, // 2.0s short gap after line 1 -> stays on line 1 without flashing interlude
                endTimeMs = 24_000L,
                text = "一切都恰逢其时",
            ),
        )

        // Intro (>= 1.5s before line 0)
        val intro = resolveOpticalLyricSlot(lines, 1_200L)
        assertTrue("Intro should enter Interlude", intro is OpticalLyricSlot.Interlude)
        assertEquals(0, (intro as OpticalLyricSlot.Interlude).nextLineIndex)

        // Lead-in 200ms before line 0 smoothly focuses line 0
        val leadIn = resolveOpticalLyricSlot(lines, 4_800L)
        assertTrue(leadIn is OpticalLyricSlot.Line && leadIn.index == 0)

        // Active line 0
        val active0 = resolveOpticalLyricSlot(lines, 6_800L)
        assertTrue(active0 is OpticalLyricSlot.Line && active0.index == 0)

        // +450ms hold right after line 0 ends keeps line 0 breathing before dissolving
        val hold0 = resolveOpticalLyricSlot(lines, 8_300L)
        assertTrue(hold0 is OpticalLyricSlot.Line && hold0.index == 0)

        // Mid-song 7s interlude
        val interlude = resolveOpticalLyricSlot(lines, 11_000L)
        assertTrue("Long >=4.5s gap should enter Interlude", interlude is OpticalLyricSlot.Interlude)
        val gap = interlude as OpticalLyricSlot.Interlude
        assertEquals(0, gap.previousLineIndex)
        assertEquals(1, gap.nextLineIndex)

        // Short 2s gap between line 1 and line 2 must NOT flash interlude
        val shortGap = resolveOpticalLyricSlot(lines, 19_500L)
        assertTrue(shortGap is OpticalLyricSlot.Line && shortGap.index == 1)

        // Outro > 4.5s after last line ends dissolves cleanly into outro Interlude
        val outro = resolveOpticalLyricSlot(lines, 29_500L)
        assertTrue("Long outro should dissolve to Interlude", outro is OpticalLyricSlot.Interlude)
        assertEquals(-1, (outro as OpticalLyricSlot.Interlude).nextLineIndex)
    }

    @Test
    fun `resolveAdjacentOpticalSeekMs navigates cleanly across lines, interludes and bounds`() {
        val lines = listOf(
            LyricLine(timeMs = 5_000L, endTimeMs = 8_000L, text = "Line 0"),
            LyricLine(timeMs = 15_000L, endTimeMs = 18_000L, text = "Line 1"),
            LyricLine(timeMs = 20_000L, endTimeMs = 23_000L, text = "Line 2"),
        )
        val line1 = OpticalLyricSlot.Line(1, lines[1])
        assertEquals(20_000L, resolveAdjacentOpticalSeekMs(lines, line1, +1))
        assertEquals(5_000L, resolveAdjacentOpticalSeekMs(lines, line1, -1))

        val line0 = OpticalLyricSlot.Line(0, lines[0])
        assertNull(resolveAdjacentOpticalSeekMs(lines, line0, -1))

        val line2 = OpticalLyricSlot.Line(2, lines[2])
        assertNull(resolveAdjacentOpticalSeekMs(lines, line2, +1))

        val midGap = OpticalLyricSlot.Interlude(8_000L, 15_000L, previousLineIndex = 0, nextLineIndex = 1)
        assertEquals(15_000L, resolveAdjacentOpticalSeekMs(lines, midGap, +1))
        assertEquals(5_000L, resolveAdjacentOpticalSeekMs(lines, midGap, -1))
    }

    // ── Background Style Unification, Pastel Polarity & Four-in-One Stage Helpers ─

    @Test
    fun `PlayerBackgroundStyle maps 7 Paper and AMLL shaders bijectively and keeps legacy compatibility`() {
        assertEquals(FullscreenShaderStyle.AMLL_ISOLATION, FullscreenShaderStyle.fromKey(null))
        assertEquals(FullscreenShaderStyle.AMLL_ISOLATION, FullscreenShaderStyle.fromKey("unknown"))
        for (shader in FullscreenShaderStyle.entries) {
            val bg = shader.toPlayerBackgroundStyle()
            assertTrue("$bg should be marked as Paper/AMLL shader", bg.isPaperAmllShader)
            assertEquals(bg, PlayerBackgroundStyle.fromKey(bg.key))
            assertEquals(shader, bg.toFullscreenShaderStyleOrNull())
            assertEquals(shader, FullscreenShaderStyle.fromKey(shader.key))
        }
        assertFalse(PlayerBackgroundStyle.CLASSIC.isPaperAmllShader)
        assertNull(PlayerBackgroundStyle.COVER_BLUR.toFullscreenShaderStyleOrNull())
        assertEquals(FullscreenLayoutMode.DISC_DEPTH_SPLIT, FullscreenLayoutMode.fromKey(null))
        assertEquals(FullscreenLayoutMode.DISC_DEPTH_SPLIT, FullscreenLayoutMode.fromKey("gallery_split"))
        assertEquals(FullscreenLayoutMode.KINETIC_ECHO, FullscreenLayoutMode.fromKey("optical_focus"))
        for (layout in FullscreenLayoutMode.entries) {
            assertEquals(layout, FullscreenLayoutMode.fromKey(layout.key))
        }
    }

    @Test
    fun `pastelColors and pastelDarkInk adapt polarity between bright and dark covers`() {
        val bright = buildAmllCoverPaletteFromColors(
            listOf(Color(0xFFF6EFE8), Color(0xFFECD8CE), Color(0xFFD6E4D8), Color(0xFFEBD2DF)),
        )
        assertTrue(bright.isLightCover)
        assertEquals(4, bright.pastelColors.size)
        assertTrue(
            "Light covers should keep airy pastel luminance >= 0.78",
            bright.pastelColors.all { srgbToOkLab(it)[0] >= 0.78f },
        )
        assertTrue(
            "Light covers must produce dark charcoal ink for high-contrast lyrics",
            srgbToOkLab(bright.pastelDarkInk)[0] <= 0.30f,
        )

        val dark = buildAmllCoverPaletteFromColors(
            listOf(Color(0xFF281A4A), Color(0xFF6B224C), Color(0xFF1A3A58), Color(0xFF3E2944)),
        )
        assertFalse(dark.isLightCover)
        assertEquals(4, dark.pastelColors.size)
        assertTrue(
            "Dark covers should remain rich velvet luminance <= 0.62",
            dark.pastelColors.all { srgbToOkLab(it)[0] <= 0.62f },
        )
    }

    @Test
    fun `kinetic echo focal phrase and staggered semantic chunk splitting handle CJK and English`() {
        assertEquals("变得实际", extractEchoFocalPhrase("变得实际\n也许好也许坏各一半"))
        assertEquals("Once upon a time", extractEchoFocalPhrase("Once upon a time"))
        assertTrue(extractEchoFocalPhrase("爱像一颗沙砾沉入海底深处再也不见").length <= 12)

        val enChunks = splitKineticEchoChunks("Once upon a time")
        assertEquals(4, enChunks.size)
        assertEquals("Once upon a time", enChunks.joinToString("").trim())

        val cjkPunctChunks = splitKineticEchoChunks("变得实际，也许好也许坏")
        assertEquals(2, cjkPunctChunks.size)
        assertEquals("变得实际，也许好也许坏", cjkPunctChunks.joinToString(""))

        val cjkLongChunks = splitKineticEchoChunks("爱像一颗沙砾沉入海底")
        assertEquals(3, cjkLongChunks.size)
        assertEquals("爱像一颗沙砾沉入海底", cjkLongChunks.joinToString(""))
    }

    @Test
    fun `extractSongCreditLine and resolveLyricSourceBadge classify credits and lyric formats`() {
        val qrcLyrics = listOf(
            LyricLine(timeMs = 0L, endTimeMs = 2_000L, text = "作曲：DJ Chika a.k.a. INHERIT/Hayato Yamamoto"),
            LyricLine(
                timeMs = 5_000L,
                endTimeMs = 8_000L,
                text = "愛♡スクリ～ム！",
                chars = listOf(LyricChar("愛", 5_000L, 600L)),
            ),
        )
        assertEquals("作曲：DJ Chika a.k.a. INHERIT/Hayato Yamamoto", extractSongCreditLine(qrcLyrics, "AiScReam"))
        assertEquals("QRC", resolveLyricSourceBadge(qrcLyrics))

        val lrcLyrics = listOf(LyricLine(timeMs = 1_000L, endTimeMs = 4_000L, text = "So hit me up"))
        assertEquals("Album Fallback", extractSongCreditLine(lrcLyrics, "Album Fallback"))
        assertEquals("LRC", resolveLyricSourceBadge(lrcLyrics))
        assertNull(resolveLyricSourceBadge(emptyList()))
    }

    @Test
    fun `resolveLiveConsoleLyricCaption tracks live playback line and falls back gracefully on intro or empty`() {
        val lyrics = listOf(
            LyricLine(timeMs = 0L, endTimeMs = 3_000L, text = "词：薛之谦"),
            LyricLine(timeMs = 15_000L, endTimeMs = 20_000L, text = "和你有关 观后无感"),
            LyricLine(timeMs = 96_000L, endTimeMs = 102_000L, text = "我好像在哪见过你"),
        )
        assertEquals("词：薛之谦", resolveLiveConsoleLyricCaption(lyrics, positionMs = 1_500L, fallbackCredit = "初学者"))
        assertEquals("和你有关 观后无感", resolveLiveConsoleLyricCaption(lyrics, positionMs = 18_000L, fallbackCredit = "初学者"))
        assertEquals("我好像在哪见过你", resolveLiveConsoleLyricCaption(lyrics, positionMs = 96_000L, fallbackCredit = "初学者"))
        assertEquals("初学者", resolveLiveConsoleLyricCaption(emptyList(), positionMs = 30_000L, fallbackCredit = "初学者"))

        val delayedIntro = listOf(LyricLine(timeMs = 12_000L, endTimeMs = 16_000L, text = "第一句主歌"))
        assertEquals("曲：某作曲家", resolveLiveConsoleLyricCaption(delayedIntro, positionMs = 3_000L, fallbackCredit = "曲：某作曲家"))
        assertEquals("第一句主歌", resolveLiveConsoleLyricCaption(delayedIntro, positionMs = 12_500L, fallbackCredit = "曲：某作曲家"))
    }

    @Test
    fun `isValidFontFileHeader accepts TTF OTF TTC headers and rejects arbitrary bytes`() {
        assertTrue(isValidFontFileHeader(byteArrayOf(0x00, 0x01, 0x00, 0x00)))
        assertTrue(isValidFontFileHeader("OTTO".toByteArray()))
        assertTrue(isValidFontFileHeader("true".toByteArray()))
        assertTrue(isValidFontFileHeader("ttcf".toByteArray()))
        assertFalse(isValidFontFileHeader("PNG!".toByteArray()))
        assertFalse(isValidFontFileHeader(byteArrayOf(0x00, 0x01)))
        assertEquals("PingFangSC.ttf", sanitizeCustomFontDisplayName("/storage/emulated/0/Download/PingFangSC.ttf"))
        assertEquals("CustomFont.ttf", sanitizeCustomFontDisplayName("   "))
    }

    @Test
    fun `evaluatePinchStageAction expands on pinch-out and collapses on pinch-in with deadzone`() {
        assertNull(evaluatePinchStageAction(1.05f, isCurrentlyFullscreen = false))
        assertEquals(true, evaluatePinchStageAction(1.22f, isCurrentlyFullscreen = false))
        assertNull(evaluatePinchStageAction(0.75f, isCurrentlyFullscreen = false))

        assertNull(evaluatePinchStageAction(0.92f, isCurrentlyFullscreen = true))
        assertEquals(false, evaluatePinchStageAction(0.80f, isCurrentlyFullscreen = true))
        assertNull(evaluatePinchStageAction(1.30f, isCurrentlyFullscreen = true))
    }

    @Test
    fun `applyPaletteColorIntensity preserves identity at 1x, desaturates at 0x, and boosts chroma at 1_5x`() {
        val base = buildAmllCoverPaletteFromColors(
            listOf(Color(0xFF2852E8), Color(0xFFE63946), Color(0xFF2A9D8F), Color(0xFFE9C46A)),
        )
        assertEquals(base, applyPaletteColorIntensity(base, 1.0f))

        val muted = applyPaletteColorIntensity(base, 0f)
        for (c in muted.colors) {
            val ok = srgbToOkLab(c)
            val chroma = hypot(ok[1].toDouble(), ok[2].toDouble()).toFloat()
            assertTrue("Zero intensity should remove chroma, got $chroma", chroma < 0.015f)
        }

        val vivid = applyPaletteColorIntensity(base, 1.5f)
        val baseC = srgbToOkLab(base.colors[0]).let { hypot(it[1].toDouble(), it[2].toDouble()) }
        val vividC = srgbToOkLab(vivid.colors[0]).let { hypot(it[1].toDouble(), it[2].toDouble()) }
        assertTrue("1.5x intensity should boost chroma smoothly ($vividC >= $baseC)", vividC >= baseC - 0.005)
    }

    @Test
    fun `clampSliderThumbX never throws on zero or tiny transient widths during rotation`() {
        assertEquals(0f, clampSliderThumbX(fillWidth = 10f, thumbRadius = 13f, trackWidth = 0f), 0.001f)
        assertEquals(0f, clampSliderThumbX(fillWidth = 10f, thumbRadius = 13f, trackWidth = -5f), 0.001f)
        assertEquals(0.5f, clampSliderThumbX(fillWidth = 10f, thumbRadius = 13f, trackWidth = 1f), 0.001f)
        assertEquals(5f, clampSliderThumbX(fillWidth = 0f, thumbRadius = 13f, trackWidth = 10f), 0.001f)
        assertEquals(13f, clampSliderThumbX(fillWidth = 0f, thumbRadius = 13f, trackWidth = 100f), 0.001f)
        assertEquals(87f, clampSliderThumbX(fillWidth = 100f, thumbRadius = 13f, trackWidth = 100f), 0.001f)
        assertEquals(50f, clampSliderThumbX(fillWidth = 50f, thumbRadius = 13f, trackWidth = 100f), 0.001f)
        assertEquals(13f, clampSliderThumbX(fillWidth = Float.NaN, thumbRadius = 13f, trackWidth = 100f), 0.001f)
    }
}
