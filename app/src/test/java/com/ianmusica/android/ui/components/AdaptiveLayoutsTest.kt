package com.ianmusica.android.ui.components

import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.ui.unit.dp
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

    @Test
    fun `settledSidebarWidthDp 手机与收起态及覆盖抽屉态返回 0`() {
        // 手机宽度 < 600dp 永远返回 0
        assertEquals(0, settledSidebarWidthDp(windowWidthDp = 411, windowHeightDp = 915, sidebarExpanded = true))
        // 收起态永远返回 0
        assertEquals(0, settledSidebarWidthDp(windowWidthDp = 1280, windowHeightDp = 800, sidebarExpanded = false))
        // 599dp 以下覆盖抽屉（剩余内容宽度 < 320dp）返回 0：600 - 280 = 320 刚好分栏，599 - 280 = 319 -> 0
        assertEquals(0, settledSidebarWidthDp(windowWidthDp = 599, windowHeightDp = 900, sidebarExpanded = true))
        assertEquals(280, settledSidebarWidthDp(windowWidthDp = 600, windowHeightDp = 900, sidebarExpanded = true))
    }

    @Test
    fun `settledSidebarWidthDp 竖屏平板封顶 320dp 横屏平板封顶 400dp`() {
        // 竖屏平板（width < height）：1100 * 0.3125 = 343.75 -> 封顶 320
        assertEquals(320, settledSidebarWidthDp(windowWidthDp = 1100, windowHeightDp = 1400, sidebarExpanded = true))
        // 横屏平板（width >= height）：1280 * 0.3125 = 400 -> 400；1600 * 0.3125 = 500 -> 封顶 400
        assertEquals(400, settledSidebarWidthDp(windowWidthDp = 1280, windowHeightDp = 800, sidebarExpanded = true))
        assertEquals(400, settledSidebarWidthDp(windowWidthDp = 1600, windowHeightDp = 900, sidebarExpanded = true))
        // 中等平板横屏：960 * 0.3125 = 300
        assertEquals(300, settledSidebarWidthDp(windowWidthDp = 960, windowHeightDp = 640, sidebarExpanded = true))
    }

    @Test
    fun `宽屏舒适阅读宽度常量合理且有序`() {
        assertEquals(760, TabletReadableMaxWidthDp)
        assertEquals(680, TabletCompactEditMaxWidthDp)
        assertTrue(TabletModalSheetMaxWidthDp < TabletCompactEditMaxWidthDp)
        assertTrue(TabletCompactEditMaxWidthDp < TabletReadableMaxWidthDp)
    }

    @Test
    fun `手机紧凑横屏双栏断点低于常规平板且不影响竖屏`() {
        // 常规平板（非紧凑横屏）保持原阈值：歌单 820 / 歌手 840 / 设置 780
        assertFalse(shouldUsePlaylistDualPane(contentWidthDp = 760, compactLandscape = false))
        assertTrue(shouldUsePlaylistDualPane(contentWidthDp = 820, compactLandscape = false))
        assertFalse(shouldUseArtistDualPane(contentWidthDp = 800, compactLandscape = false))
        assertTrue(shouldUseArtistDualPane(contentWidthDp = 840, compactLandscape = false))
        assertFalse(shouldUseSettingsDualPane(contentWidthDp = 740, compactLandscape = false))
        assertTrue(shouldUseSettingsDualPane(contentWidthDp = 780, compactLandscape = false))

        // 手机紧凑横屏提前开启双栏，避免单栏大封面霸占整屏纵高
        assertFalse(shouldUsePlaylistDualPane(contentWidthDp = 599, compactLandscape = true))
        assertTrue(shouldUsePlaylistDualPane(contentWidthDp = 600, compactLandscape = true))
        assertFalse(shouldUseArtistDualPane(contentWidthDp = 639, compactLandscape = true))
        assertTrue(shouldUseArtistDualPane(contentWidthDp = 640, compactLandscape = true))
        assertFalse(shouldUseSettingsDualPane(contentWidthDp = 639, compactLandscape = true))
        assertTrue(shouldUseSettingsDualPane(contentWidthDp = 640, compactLandscape = true))
    }

    @Test
    fun `playlistDualPaneMaxCoverDp 在手机紧凑横屏收紧并有上下界`() {
        assertEquals(260, playlistDualPaneMaxCoverDp(screenHeightDp = 800, compactLandscape = false))
        assertEquals(112, playlistDualPaneMaxCoverDp(screenHeightDp = 320, compactLandscape = true))
        assertEquals(160, playlistDualPaneMaxCoverDp(screenHeightDp = 380, compactLandscape = true))
        assertEquals(168, playlistDualPaneMaxCoverDp(screenHeightDp = 440, compactLandscape = true))
    }

    @Test
    fun `compactLandscapePlayerHeaderCoverDp 在 320 到 440dp 高度永不纵向溢出`() {
        for (height in listOf(260f, 295f, 328f, 360f, 400f)) {
            for (hasError in listOf(false, true)) {
                val cover = compactLandscapePlayerHeaderCoverDp(
                    leftPaneWidthDp = 340f,
                    availableHeightDp = height,
                    hasPlaybackError = hasError,
                )
                assertTrue("height=$height error=$hasError cover=$cover 过小", cover >= 72f)
                assertTrue("height=$height error=$hasError cover=$cover 过大", cover <= 132f)
                val chrome = 156f + if (hasError) 40f else 0f
                if (height >= chrome + 72f) {
                    assertTrue(
                        "height=$height error=$hasError 总高 ${cover + chrome} 超出可用纵高",
                        cover + chrome <= height,
                    )
                }
            }
        }
    }

    @Test
    fun `compactLandscapePlayerStageCoverDp 与歌词缩放随高度单调增长`() {
        val small = compactLandscapePlayerStageCoverDp(availableWidthDp = 600f, availableHeightDp = 280f)
        val medium = compactLandscapePlayerStageCoverDp(availableWidthDp = 780f, availableHeightDp = 340f)
        val large = compactLandscapePlayerStageCoverDp(availableWidthDp = 900f, availableHeightDp = 400f)
        assertTrue(small in 140f..280f)
        assertTrue(medium >= small)
        assertTrue(large >= medium)

        assertTrue(compactLandscapeLyricFontScaleMultiplier(340) < compactLandscapeLyricFontScaleMultiplier(380))
        assertTrue(compactLandscapeLyricFontScaleMultiplier(380) < compactLandscapeLyricFontScaleMultiplier(420))
    }

    @Test
    fun `homeUnifiedSquareCardWidth 默认列数下各方形模块严格等大并响应自定义列数`() {
        val phoneDefault = com.ianmusica.android.ui.listen.homeUnifiedSquareCardWidth(
            maxWidth = 390.dp,
            horizontalPadding = 20.dp,
            columns = com.ianmusica.android.domain.HomeLayoutDefaults.DEFAULT_COLUMNS,
        )
        assertEquals(148.dp, phoneDefault)

        val tabletDefault = com.ianmusica.android.ui.listen.homeUnifiedSquareCardWidth(
            maxWidth = 1024.dp,
            horizontalPadding = 28.dp,
            columns = com.ianmusica.android.domain.HomeLayoutDefaults.DEFAULT_COLUMNS,
        )
        assertTrue("平板默认方卡应处于舒适区间，实得 $tabletDefault", tabletDefault in 152.dp..212.dp)

        // 用户自定义列数变多时卡片平滑变小，变少时平滑变大
        val denseCols = com.ianmusica.android.ui.listen.homeUnifiedSquareCardWidth(
            maxWidth = 390.dp,
            horizontalPadding = 20.dp,
            columns = 4,
        )
        val wideCols = com.ianmusica.android.ui.listen.homeUnifiedSquareCardWidth(
            maxWidth = 390.dp,
            horizontalPadding = 20.dp,
            columns = 2,
        )
        assertTrue(denseCols < phoneDefault)
        assertTrue(wideCols > phoneDefault)
    }
}
