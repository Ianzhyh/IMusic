package com.ianmusica.android.theme

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

/**
 * 设计令牌：间距、圆角、层级阴影与动效参数。
 *
 * 数值对齐桌面端 Melodix HIG + `tokens.css` 标尺（1x 栅格 / radius 标尺 / elevation 分级）。
 */
object Spacing {
    val xs = 4.dp    // 1x 栅格:图标内边距、微间距
    val sm = 8.dp    // 2x:触控目标间距
    val md = 12.dp   // 3x:chip 内边距
    val lg = 16.dp   // 4x:标准内边距、卡片内容边距
    val xl = 24.dp   // 6x:列表项高度内边距
    val xxl = 32.dp  // 8x:区块大留白
    val xxxl = 48.dp // 12x:触控目标最小尺寸
}

object Corners {
    val none = 0.dp
    val xs = 4.dp      // 进度条轨道、标签、徽章
    val sm = 8.dp      // 按钮、输入框、小缩略图
    val md = 12.dp     // 卡片、专辑封面、面板
    val lg = 16.dp     // 大面板、沉浸封面
    val xl = 24.dp     // Toast、大模态、底部导航
    val xxl = 24.dp    // 兼容旧名；桌面 radius 标尺最大档即 24，无更大值
    val full = RoundedCornerShape(50) // 胶囊、FAB（等价桌面 --radius-full 9999px）
}

object Elevation {
    val e0 = 0.dp   // 全屏背景、平面内容
    val e1 = 1.dp   // 卡片悬浮态、文本输入框
    val e3 = 3.dp   // FAB、悬浮按钮
    val e4 = 8.dp   // 导航栏、底部导航(skill level4)
    val e6 = 6.dp   // FAB(skill level3 备用)
    val e8 = 8.dp   // 导航栏
    val e12 = 12.dp // 模态 sheet、对话框
}

object Motion {
    const val durationShort = 150
    const val durationMedium = 300
    const val durationLong = 400
    val easingStandard = FastOutSlowInEasing
    val springBouncy = Spring.DampingRatioMediumBouncy  // 0.5
    val springStiffness = Spring.StiffnessMediumLow     // 400f
}
