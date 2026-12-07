package com.ianmusica.android.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.ui.GlasmioNavigationBar
import io.github.neoruaa.glasmio.ui.GlasmioTabItem
import io.github.neoruaa.glasmio.ui.NavigationBarSurfaceHeight

/**
 * 底部导航条 —— Glasmio 原生实现。
 *
 * 视觉与交互全部交给 [GlasmioNavigationBar]：
 * - 选中项是一块**会变形的玻璃透镜**（从选中 tab 的位置生长，采样自身背后的内容做折射）；
 * - 支持横向拖拽药丸选择，松手按最近 tab 吸附；
 * - 滚动时自动压缩为图标模式，反向下拉展开（由 compactProgress 驱动）。
 *
 * 本类只负责把 application 的 Screen 枚举 ↔ Glasmio 的 [GlasmioTabItem] 对接，
 * 不再手写 drawBackdrop/lens/Highlight/Shadow 配方 —— 那是"假玻璃"的来源。
 *
 * @param items 每个 tab 的 key / 标题 / 符号
 * @param selectedKey 当前选中的 key
 * @param onSelected 选中回调
 * @param compactProgress 0f = 展开（图标 + 文字），1f = 压缩（仅图标）
 */
@Composable
fun <T> GlasmioBottomTabs(
    items: List<GlasmioTabItem<T>>,
    selectedKey: T,
    onSelected: (T) -> Unit,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    compactProgress: State<Float> = rememberCompactState(),
    onExpand: () -> Unit = {},
) {
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.CenterStart,
    ) {
        GlasmioNavigationBar(
            items = items,
            selectedKey = selectedKey,
            onSelected = onSelected,
            onExpand = onExpand,
            compactProgress = compactProgress,
            compactSize = NavigationBarSurfaceHeight,
            modifier = Modifier.fillMaxWidth(),
            backdrop = backdrop,
        )
    }
}

/**
 * 一个常驻 0f 的 compact 状态：本应用的导航条**始终保持展开态**（图标 + 文字），
 * 由 [MainScreen] 的 floating orb 折叠动画单独接管显隐。
 *
 * Glasmio 的滚动折叠需要把 `GlasmioNavigationScrollState` 的 nestedScrollConnection
 * 挂到滚动容器上；本应用各页面自己管滚动，且已有 floating 模式，故不接管。
 */
@Composable
fun rememberCompactState(): State<Float> {
    val state = remember { mutableFloatStateOf(0f) }
    return state
}

/**
 * 把选定 tab 索引映射成 Glasmio 需要的 key 列表的下标。
 *
 * 保留旧签名（索引驱动）以兼容既有调用点，内部转成 key 驱动。
 */
@Composable
fun <T> GlasmioBottomTabsByIndex(
    items: List<GlasmioTabItem<T>>,
    selectedTabIndex: () -> Int,
    onTabSelected: (index: Int) -> Unit,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
) {
    val currentSelected by rememberUpdatedState(selectedTabIndex)
    val currentCallback by rememberUpdatedState(onTabSelected)
    val safeIndex = currentSelected().coerceIn(0, items.lastIndex)
    GlasmioBottomTabs(
        items = items,
        selectedKey = items[safeIndex].key,
        onSelected = { key ->
            val index = items.indexOfFirst { it.key == key }
            if (index >= 0) currentCallback(index)
        },
        backdrop = backdrop,
        modifier = modifier,
    )
}