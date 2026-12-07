package com.ianmusica.android.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ianmusica.android.theme.Motion

/**
 * Spring 物理动画预设，严格对齐桌面端 Melodix HIG 第 14.1 节。
 *
 * 桌面端以 Framer Motion 的 `{ stiffness, damping }` 原始参数给出，Compose 的
 * [spring] 接受的是 `dampingRatio`(ζ) 与 `stiffness`(k)，换算关系（质量 m = 1）：
 *
 *     ζ = damping / (2 * √stiffness)
 *
 * 换算结果（勿改回 Spring.DampingRatio* 常量，那会丢失五个预设的区分度）：
 *
 * | 预设     | HIG k | HIG damping | Compose ζ | Compose k |
 * |----------|-------|-------------|-----------|-----------|
 * | Snappy   | 400   | 17          | 0.425     | 400       |
 * | Standard | 300   | 25          | 0.722     | 300       |
 * | Bouncy   | 350   | 20          | 0.535     | 350       |
 * | Heavy    | 260   | 28          | 0.868     | 260       |
 * | Gentle   | 200   | 30          | 1.000（原 1.061，过阻尼后钳位） | 200 |
 *
 * 使用方式：
 *   import com.ianmusica.android.ui.components.SpringPresets
 *   val anim = SpringPresets.snappy<Float>()
 */
object SpringPresets {

    /** Snappy：图标按钮、小交互元素（ζ 0.425 / k 400） */
    fun <T> snappy() = spring<T>(dampingRatio = 0.425f, stiffness = 400f)

    /** Standard：页面过渡、面板进出（ζ 0.722 / k 300） */
    fun <T> standard() = spring<T>(dampingRatio = 0.722f, stiffness = 300f)

    /** Bouncy：Toast、通知（ζ 0.535 / k 350） */
    fun <T> bouncy() = spring<T>(dampingRatio = 0.535f, stiffness = 350f)

    /** Heavy：队列抽屉、全屏歌词滑动（ζ 0.868 / k 260） */
    fun <T> heavy() = spring<T>(dampingRatio = 0.868f, stiffness = 260f)

    /** Gentle：背景色过渡、环境效果（ζ 1.0 过阻尼 / k 200） */
    fun <T> gentle() = spring<T>(dampingRatio = 1f, stiffness = 200f)

    /** LiquidDroplet：液态玻璃水滴融合、折叠成球、悬浮条展开的 Q 弹果冻弹簧（ζ 0.56 / k 280） */
    fun <T> liquidDroplet() = spring<T>(dampingRatio = 0.56f, stiffness = 280f)

    /** LiquidPress：液态微交互按压/图标切换回弹（对标 Glasmio 按压物理，ζ 0.46 / k 420） */
    fun <T> liquidPress() = spring<T>(dampingRatio = 0.46f, stiffness = 420f)

    /** LiquidSheet：全屏播放页内部板块、底部抽屉与悬浮栏进出（ζ 0.78 / k 310） */
    fun <T> liquidSheet() = spring<T>(dampingRatio = 0.78f, stiffness = 310f)

    /**
     * PlayerMorph：Mini 播放器 ↔ 全屏播放页往返专用液态形变弹簧（临界阻尼 ζ 1.0 / k 300）。
     * 对齐 iOS 26 音乐播放器展开手感：起止利落流畅、零回弹过冲与胶囊裁切抖动。
     */
    fun <T> playerMorph() = spring<T>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 300f)

    /** PageParallax：iOS 风格页面推入与返回视差弹簧（ζ 0.80 / k 340） */
    fun <T> pageParallax() = spring<T>(dampingRatio = 0.80f, stiffness = 340f)

    /**
     * Glasmio `BottomNavigationContact` 标准静止净距（8.dp）。
     *
     * Glasmio CASDF 平滑粘连半径 `nativeSmoothness = 6.dp`（静态熔接阈值 `3.dp`），
     * 按压/长按膨胀半径约 `8.dp`（`nativeFlexLiftPoints = 16.dp`）。
     * 静止保持 `8.dp` 可确保：
     * 1. 未按压/未长按时绝不误触发水滴粘连，两个胶囊清爽分离且零多余 SDF 重算；
     * 2. 长按/拖拽或顶栏滑动收折靠近时自然跨过 `3.dp` 阈值，拉出真实折射水滴颈部。
     */
    val LiquidContactRestingGap: Dp = 8.dp
}

/**
 * 页面过渡预设。
 * 进入 300ms / 退出 150ms（对齐 HIG 第 15.3 节：退出比进入更快以感觉利落）
 */
object PageTransitions {

    /** 标准页面进入：向上滑入 + 淡入 */
    val standardEnter: EnterTransition
        get() = slideInVertically(
            initialOffsetY = { it / 12 },
            animationSpec = tween(Motion.durationMedium)
        ) + fadeIn(animationSpec = tween(Motion.durationMedium))

    /** 标准页面退出：向下滑出 + 淡出（更快） */
    val standardExit: ExitTransition
        get() = slideOutVertically(
            targetOffsetY = { it / 12 },
            animationSpec = tween(Motion.durationShort)
        ) + fadeOut(animationSpec = tween(Motion.durationShort))
}

/**
 * 列表错峰入场动画工具。
 * 对齐 HIG 第 15.1 节：每项延迟 30ms，最多 15 项参与错峰。
 */
object StaggerAnimations {

    /** 错峰间隔（毫秒） */
    const val STAGGER_INTERVAL_MS = 30L

    /** 最大参与错峰的项数 */
    const val MAX_STAGGER_ITEMS = 15

    /**
     * 计算第 index 项的入场延迟（毫秒）。
     * 超过 MAX_STAGGER_ITEMS 的项不延迟，同时入场。
     */
    fun delayForIndex(index: Int): Long {
        return if (index < MAX_STAGGER_ITEMS) {
            index * STAGGER_INTERVAL_MS
        } else {
            MAX_STAGGER_ITEMS * STAGGER_INTERVAL_MS
        }
    }
}
