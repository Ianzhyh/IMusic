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
import com.ianmusica.android.theme.Motion

/**
 * Spring 物理动画预设，对齐桌面端 Melodix HIG 第 14 章。
 *
 * 使用方式：
 *   import com.ianmusica.android.ui.components.SpringPresets.*
 *   val anim = spring<Float>(spec = SpringSnappy)
 */
object SpringPresets {

    /** Snappy：图标按钮、小交互元素 */
    fun <T> snappy() = spring<T>(
        dampingRatio = Spring.DampingRatioLowBouncy,
        stiffness = Spring.StiffnessHigh
    )

    /** Standard：页面过渡、面板进出 */
    fun <T> standard() = spring<T>(
        dampingRatio = Spring.DampingRatioLowBouncy,
        stiffness = Spring.StiffnessMedium
    )

    /** Bouncy：Toast、通知 */
    fun <T> bouncy() = spring<T>(
        dampingRatio = Spring.DampingRatioLowBouncy,
        stiffness = 350f
    )

    /** Heavy：队列抽屉、全屏歌词滑动 */
    fun <T> heavy() = spring<T>(
        dampingRatio = Spring.DampingRatioLowBouncy,
        stiffness = 260f
    )

    /** Gentle：背景色过渡、环境效果 */
    fun <T> gentle() = spring<T>(
        dampingRatio = Spring.DampingRatioLowBouncy,
        stiffness = 200f
    )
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
