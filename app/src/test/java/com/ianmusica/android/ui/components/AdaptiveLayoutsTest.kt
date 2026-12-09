package com.ianmusica.android.ui.components

import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 针对 [adaptiveGridColumns] 与 [shouldUseNavigationRail] 纯函数的单测。
 *
 * 验证不同 WindowWidthSizeClass 下的布局分级决策：
 * - Compact（手机竖屏 < 600dp）：2 列网格，不使用 NavigationRail
 * - Medium（手机横屏/小平板 600-839dp）：3 列网格，不使用 NavigationRail
 * - Expanded（平板/折叠屏 ≥ 840dp）：4 列网格，使用 NavigationRail
 *
 * 这两个函数是 Phase 3 响应式布局的基础决策点，必须保证可单测。
 */
class AdaptiveLayoutsTest {

    @Test
    fun `Compact 宽度下 adaptiveGridColumns 返回 2`() {
        assertEquals(2, adaptiveGridColumns(WindowWidthSizeClass.Compact))
    }

    @Test
    fun `Medium 宽度下 adaptiveGridColumns 返回 3`() {
        assertEquals(3, adaptiveGridColumns(WindowWidthSizeClass.Medium))
    }

    @Test
    fun `Expanded 宽度下 adaptiveGridColumns 返回 4`() {
        assertEquals(4, adaptiveGridColumns(WindowWidthSizeClass.Expanded))
    }

    @Test
    fun `Compact 宽度下 shouldUseNavigationRail 返回 false`() {
        assertFalse(shouldUseNavigationRail(WindowWidthSizeClass.Compact))
    }

    @Test
    fun `Medium 宽度下 shouldUseNavigationRail 返回 false`() {
        assertFalse(shouldUseNavigationRail(WindowWidthSizeClass.Medium))
    }

    @Test
    fun `Expanded 宽度下 shouldUseNavigationRail 返回 true`() {
        assertTrue(shouldUseNavigationRail(WindowWidthSizeClass.Expanded))
    }

    @Test
    fun `shouldUseTabletLayout 在 Medium 和 Expanded 宽度下返回 true`() {
        assertFalse(shouldUseTabletLayout(WindowWidthSizeClass.Compact))
        assertTrue(shouldUseTabletLayout(WindowWidthSizeClass.Medium))
        assertTrue(shouldUseTabletLayout(WindowWidthSizeClass.Expanded))
    }

    @Test
    fun `shouldUseDualPaneDetail 在 720dp 及以上宽度返回 true`() {
        assertFalse(shouldUseDualPaneDetail(360))
        assertFalse(shouldUseDualPaneDetail(600))
        assertFalse(shouldUseDualPaneDetail(719))
        assertTrue(shouldUseDualPaneDetail(720))
        assertTrue(shouldUseDualPaneDetail(1024))
    }

    @Test
    fun `isCompactLandscape 仅在宽大于高且高度低于 480dp 时返回 true`() {
        assertTrue(isCompactLandscape(widthDp = 800, heightDp = 360))
        assertTrue(isCompactLandscape(widthDp = 420, heightDp = 400))
        assertFalse(isCompactLandscape(widthDp = 800, heightDp = 480))
        assertFalse(isCompactLandscape(widthDp = 390, heightDp = 844))
        assertFalse(isCompactLandscape(widthDp = 600, heightDp = 0))
    }

    @Test
    fun `adaptiveHorizontalPaddingDp 随宽度分级单调递增且弹窗宽度上限为 580`() {
        val compact = adaptiveHorizontalPaddingDp(WindowWidthSizeClass.Compact)
        val medium = adaptiveHorizontalPaddingDp(WindowWidthSizeClass.Medium)
        val expanded = adaptiveHorizontalPaddingDp(WindowWidthSizeClass.Expanded)
        assertTrue(compact > 0)
        assertTrue(medium >= compact)
        assertTrue(expanded >= medium)
        assertEquals(20, medium)
        assertEquals(20, expanded)
        assertEquals(580, TabletModalSheetMaxWidthDp)
    }

    @Test
    fun `tabletGridColumns 按内容可用宽度分级且不会让卡片无限拉大`() {
        assertEquals(2, tabletGridColumns(320))
        assertEquals(3, tabletGridColumns(600))
        assertEquals(3, tabletGridColumns(899))
        assertEquals(4, tabletGridColumns(900))
        assertEquals(4, tabletGridColumns(1199))
        assertEquals(5, tabletGridColumns(1200))
        assertEquals(5, tabletGridColumns(1600))
        // 卡片宽度上限必须远小于大屏单列自然宽度，否则等于没封顶（纯拉伸）
        assertTrue(TabletGridCardMaxWidthDp <= 260)
    }

    @Test
    fun `tabletGridColumns 对宽度单调不减`() {
        var previous = tabletGridColumns(320)
        for (width in 320..2000 step 40) {
            val current = tabletGridColumns(width)
            assertTrue("width=$width 时列数从 $previous 降到 $current", current >= previous)
            previous = current
        }
    }
}
