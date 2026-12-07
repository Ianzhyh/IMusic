package com.ianmusica.android.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 动态主色（对齐桌面端 `applyThemeColor()` 覆盖 `--color-primary` 的行为）。
 */
class ThemeColorControllerTest {

    @Test
    fun `初始主色为品牌默认靛蓝`() {
        val controller = ThemeColorController()
        assertEquals(MelodixColors.Primary, controller.themeColorFlow.value)
    }

    @Test
    fun `set 封面主色后主色随之改变`() {
        val controller = ThemeColorController()
        val albumColor = Color(0xFF1DB954) // 封面取到的绿

        controller.set(albumColor)

        assertEquals(albumColor, controller.themeColorFlow.value)
    }

    @Test
    fun `set null 回落到品牌默认色`() {
        val controller = ThemeColorController()
        controller.set(Color(0xFF1DB954))

        controller.set(null)

        assertEquals(MelodixColors.Primary, controller.themeColorFlow.value)
    }

    @Test
    fun `reset 回落到品牌默认色`() {
        val controller = ThemeColorController()
        controller.set(Color(0xFF1DB954))

        controller.reset()

        assertEquals(MelodixColors.Primary, controller.themeColorFlow.value)
    }

    // ---- primaryLightOf：对齐桌面端 --color-primary-light ----

    @Test
    fun `primaryLight 比主色更亮且保留不透明度`() {
        val primary = MelodixColors.Primary

        val light = primaryLightOf(primary)

        assertTrue(
            "浅色变体应比主色更亮",
            light.luminance() > primary.luminance()
        )
        assertEquals(1f, light.alpha, 0.001f)
    }

    @Test
    fun `primaryLight 对任意封面主色都成立`() {
        val colors = listOf(
            Color(0xFF1DB954), // 绿
            Color(0xFFE53935), // 红
            Color(0xFF1E3A8A), // 深蓝
            Color(0xFF6366F1), // 品牌靛蓝
        )
        colors.forEach { c ->
            val light = primaryLightOf(c)
            assertTrue("$c 的浅色变体应更亮", light.luminance() > c.luminance())
            assertNotEquals(c, light)
        }
    }

    // ---- AlbumPalette 的 themeColor 默认值 ----

    @Test
    fun `AlbumPalette 未提供 themeColor 时回落到品牌默认色`() {
        val palette = com.ianmusica.android.playback.AlbumPalette(
            primary = Color(0xFF112233),
            secondary = Color(0xFF223344),
            tertiary = Color(0xFF334455),
            base = Color(0xFF000000),
        )

        assertEquals(MelodixColors.Primary, palette.themeColor)
    }
}
