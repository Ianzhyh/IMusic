package com.ianmusica.android.domain

import io.github.neoruaa.glasmio.core.DefaultGlassDiffusion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassEffectModeTest {

    @Test
    fun `fromKey resolves all valid tiers and defaults on unknown`() {
        assertEquals(GlassEffectMode.CLEAR, GlassEffectMode.fromKey("clear"))
        assertEquals(GlassEffectMode.DEFAULT, GlassEffectMode.fromKey("default"))
        assertEquals(GlassEffectMode.GAUSSIAN_BLUR, GlassEffectMode.fromKey("gaussian_blur"))
        assertEquals(GlassEffectMode.SOLID, GlassEffectMode.fromKey("solid"))
        assertEquals(GlassEffectMode.DEFAULT, GlassEffectMode.fromKey("unexpected"))
        assertEquals(GlassEffectMode.DEFAULT, GlassEffectMode.fromKey(null))
    }

    @Test
    fun `toGlassAppearance maps optical flags per tier`() {
        val clear = GlassEffectMode.CLEAR.toGlassAppearance()
        assertTrue(clear.liquidGlassEnabled)
        assertFalse(clear.reduceTransparency)
        assertEquals(0.08f, clear.glassDiffusion, 0.001f)

        val def = GlassEffectMode.DEFAULT.toGlassAppearance()
        assertTrue(def.liquidGlassEnabled)
        assertFalse(def.reduceTransparency)
        assertEquals(DefaultGlassDiffusion, def.glassDiffusion, 0.001f)

        val gaussian = GlassEffectMode.GAUSSIAN_BLUR.toGlassAppearance()
        assertFalse(gaussian.liquidGlassEnabled)
        assertFalse(gaussian.reduceTransparency)
        assertEquals(0.90f, gaussian.glassDiffusion, 0.001f)

        val solid = GlassEffectMode.SOLID.toGlassAppearance()
        assertFalse(solid.liquidGlassEnabled)
        assertTrue(solid.reduceTransparency)
    }
}
