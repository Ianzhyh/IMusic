package com.ianmusica.android.ui.components

import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol

/**
 * 用 SF 语义名画图标。
 *
 * 项目里的图标调用点有两种写法：
 * 1. `IanGlassIcon(sfSymbol = "gearshape")` —— 推荐，语义与 MeiloX 一致；
 * 2. `Icon(imageVector = Icons.Outlined.X)` —— Material 旧写法，逐步迁移。
 *
 * 注意：`SfIcon` 在没有注入 SF Pro 字体时会落到 `MaterialGlasmioIconResolver`，
 * 也就是**实际字形仍是 Material**。要真 SF Symbols 需要 Kotlin 2.4.21 + sfcompose，
 * 本项目（Kotlin 2.0.21）暂时做不到。这里的价值是调用点语义统一，
 * 将来升级工具链后只改这一层即可全局换字形。
 */
@Composable
fun IanGlassIcon(
    sfSymbol: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
    size: Dp = 24.dp,
) {
    SfIcon(
        systemName = sfSymbol,
        contentDescription = contentDescription,
        modifier = modifier,
        tint = tint,
        size = size,
    )
}

/** 强类型重载：编译期就能发现拼错的符号名。 */
@Composable
fun IanGlassIcon(
    symbol: SfSymbol,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
    size: Dp = 24.dp,
) {
    SfIcon(
        symbol = symbol,
        contentDescription = contentDescription,
        modifier = modifier,
        tint = tint,
        size = size,
    )
}