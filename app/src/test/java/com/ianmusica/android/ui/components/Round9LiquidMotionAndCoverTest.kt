package com.ianmusica.android.ui.components

import com.ianmusica.android.network.QqCoverUrlUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Round 9 自动化防退化护栏：
 * 1. 锁定 Liquid Glass 物理弹簧参数（Q 弹水滴、按压回弹、面层、视差）；
 * 2. 锁定 QQ 音乐封面 CDN 白名单策略，防止任何后续改动误改写 qpic.cn 路径引发 404 空白图。
 */
class Round9LiquidMotionAndCoverTest {

    @Test
    fun `SpringPresets liquid physics tokens preserve expected Q-bounce damping and stiffness`() {
        val droplet = SpringPresets.liquidDroplet<Float>()
        assertEquals(0.56f, droplet.dampingRatio, 0.001f)
        assertEquals(280f, droplet.stiffness, 0.01f)
        assertTrue("liquidDroplet must remain underdamped for Q-bounce", droplet.dampingRatio in 0.45f..0.68f)

        val press = SpringPresets.liquidPress<Float>()
        assertEquals(0.46f, press.dampingRatio, 0.001f)
        assertEquals(420f, press.stiffness, 0.01f)

        val sheet = SpringPresets.liquidSheet<Float>()
        assertEquals(0.78f, sheet.dampingRatio, 0.001f)
        assertEquals(310f, sheet.stiffness, 0.01f)

        val parallax = SpringPresets.pageParallax<Float>()
        assertEquals(0.80f, parallax.dampingRatio, 0.001f)
        assertEquals(340f, parallax.stiffness, 0.01f)

        // Resting gap must exceed Glasmio's 3dp CASDF meniscus threshold and 4dp contact distance
        // so idle controls never falsely stick together when not pressed/long-pressed.
        assertEquals(8f, SpringPresets.LiquidContactRestingGap.value, 0.001f)
        assertTrue(
            "LiquidContactRestingGap must be >= 8dp to avoid idle adhesion",
            SpringPresets.LiquidContactRestingGap.value >= 8f,
        )
    }

    @Test
    fun `QqCoverUrlUtils never rewrites qpic or non-gtimg paths and snaps gtimg sizes to verified tiers`() {
        // qpic.cn playlist covers must keep /300?n=1 intact (rewriting to /600 causes HTTP 404)
        assertEquals(
            "https://p.qpic.cn/music_cover/6d7f89ab/300?n=1",
            QqCoverUrlUtils.upgradeCoverUrl("http://p.qpic.cn/music_cover/6d7f89ab/300?n=1", 600),
        )
        assertEquals(
            "https://qpic.y.qq.com/music_cover/xyz999/300",
            QqCoverUrlUtils.upgradeCoverUrl("https://qpic.y.qq.com/music_cover/xyz999/300", 800),
        )
        // Non-gtimg editorial banner untouched except scheme
        assertEquals(
            "https://y.qq.com/music/common/upload/t_music_radio/12345.jpg",
            QqCoverUrlUtils.upgradeCoverUrl("http://y.qq.com/music/common/upload/t_music_radio/12345.jpg", 800),
        )
        // Verified y.gtimg.cn T002R/T001R snaps target size to {300, 500, 800}
        assertEquals(
            "https://y.gtimg.cn/music/photo_new/T002R500x500M000001abc.jpg",
            QqCoverUrlUtils.upgradeCoverUrl("https://y.gtimg.cn/music/photo_new/T002R150x150M000001abc.jpg", 600),
        )
        assertEquals(
            "https://y.gtimg.cn/music/photo_new/T001R800x800M000001abc.jpg",
            QqCoverUrlUtils.upgradeCoverUrl("https://y.gtimg.cn/music/photo_new/T001R300x300M000001abc.jpg", 800),
        )
        assertEquals(
            "https://y.gtimg.cn/music/photo_new/T001R800x800M000001abc.jpg",
            QqCoverUrlUtils.upgradeCoverUrl("https://y.gtimg.cn/music/photo_new/T001R300x300M000001abc.jpg", 900),
        )
        assertEquals(
            "https://y.gtimg.cn/music/photo_new/T002R300x300M000001abc.jpg",
            QqCoverUrlUtils.upgradeCoverUrl("https://y.gtimg.cn/music/photo_new/T002R150x150M000001abc.jpg", 200),
        )
    }
}
