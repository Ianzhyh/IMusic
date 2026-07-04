package com.ianmusica.android.theme

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

object GlassTokens {
    val blurRadiusFull = 24.dp      // Regular 变体模糊半径
    val blurRadiusMedium = 16.dp    // Clear 变体模糊半径
    val vibrancyFull = 1.4f         // Regular 饱和度倍数(kyant vibrancy() 内部固定 1.5f,此值用于 colorControls 精准控制时参考)
    val vibrancyMedium = 1.2f       // Clear 饱和度倍数
    val borderAlpha = 0.15f         // Regular 边框透明度
    val borderAlphaClear = 0.08f    // Clear 边框透明度
    val highlightAlpha = 0.25f      // Regular 顶部高光带透明度
    val highlightAlphaClear = 0.12f // Clear 顶部高光带透明度
    val innerStrokeAlpha = 0.05f    // 内描边透明度(仅 Regular)
    val microNoiseAlpha = 0.02f     // 微噪点透明度(仅 Regular)
    val regularAlpha = 0.6f         // Regular 玻璃层透明度
    val clearAlpha = 0.3f           // Clear 玻璃层透明度
}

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
    val xs = 4.dp      // 标签、徽章
    val sm = 8.dp      // 输入框、小按钮
    val md = 14.dp     // 标准按钮、卡片内元素
    val lg = 22.dp     // 卡片、弹层
    val xl = 28.dp     // 底部导航、大容器
    val xxl = 44.dp    // 浮层、全屏 sheet 顶部
    val full = RoundedCornerShape(50) // 胶囊、FAB(Capsule 等价)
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
