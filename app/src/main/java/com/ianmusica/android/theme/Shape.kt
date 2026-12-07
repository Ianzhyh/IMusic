package com.ianmusica.android.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes

/**
 * Material3 形状标尺，对齐桌面端 `tokens.css` 的 `--radius-*`：
 * `xs 4 / sm 8 / md 12 / lg 16 / xl 24 / full 9999`。
 */
val MelodixShapes = Shapes(
    small = RoundedCornerShape(Corners.sm),      // 8dp  —— 按钮、输入框、小缩略图
    medium = RoundedCornerShape(Corners.md),     // 12dp —— 卡片、专辑封面、面板
    large = RoundedCornerShape(Corners.lg),      // 16dp —— 大面板、沉浸封面
    extraLarge = RoundedCornerShape(Corners.xl)  // 24dp —— Toast、大模态
)

/** 旧名兼容包装。 */
val IanMusicShapes = MelodixShapes

