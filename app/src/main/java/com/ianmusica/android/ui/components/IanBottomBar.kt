package com.ianmusica.android.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.ui.CompactBottomControlSize
import io.github.neoruaa.glasmio.ui.GlasmioNavigationBar
import io.github.neoruaa.glasmio.ui.GlasmioTabItem

/**
 * 底部导航条 —— Glasmio [GlasmioNavigationBar] 原生实现，带**滚动压缩**。
 *
 * 两个形态由 `compactProgress` 驱动（0 = 展开，1 = 压缩）：
 * ```
 * 展开态    ┌──────────────────────────┐   ⬤
 *          │ 首页  发现  资料库  设置  │  搜索
 *          └──────────────────────────┘
 *
 * 压缩态    ⬤          ▭▭▭▭▭          ⬤
 *         首页球     mini player     搜索球
 * ```
 * 压缩态由 [IanBottomBarLayout] 负责排布：左侧是 tabs 压缩成的球（可点开），
 * 中间留给 mini player，右侧是独立的搜索球。
 *
 * @param compactProgress 0f..1f 的压缩进度；由调用方从 scroll state 传入，
 *   传入 `rememberAlwaysExpanded()` 则始终展开
 * @param onExpand 压缩态点击 tabs 球要展开时调用（应把 compactProgress 拉回 0）
 */
@Composable
fun <T> IanBottomBar(
    items: List<GlasmioTabItem<T>>,
    selectedKey: T,
    onSelected: (T) -> Unit,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    compactProgress: State<Float>,
    onExpand: () -> Unit,
) {
    GlasmioNavigationBar(
        items = items,
        selectedKey = selectedKey,
        onSelected = onSelected,
        onExpand = onExpand,
        compactProgress = compactProgress,
        compactSize = CompactBottomControlSize,
        modifier = modifier.fillMaxWidth(),
        backdrop = backdrop,
    )
}

/** 搜索项的特殊 key：不参与 tab 下标映射。 */
object SearchKey

/** 始终展开（0f）的压缩状态。 */
@Composable
fun rememberAlwaysExpanded(): State<Float> = remember { mutableFloatStateOf(0f) }

/**
 * 按筛选后的 items 驱动 [IanBottomBar]；[selectedIndex] 只对前 `tabCount` 项有效。
 */
@Composable
fun <T> IanBottomBarByIndex(
    items: List<GlasmioTabItem<T>>,
    selectedIndex: Int,
    onTabSelected: (index: Int) -> Unit,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    tabCount: Int = items.size,
    onSearchClick: (() -> Unit)? = null,
    compactProgress: State<Float> = rememberAlwaysExpanded(),
    onExpand: () -> Unit = {},
) {
    val safeIndex = selectedIndex.coerceIn(0, (tabCount - 1).coerceAtLeast(0))
    IanBottomBar(
        items = items,
        selectedKey = items[safeIndex].key,
        onSelected = { key ->
            if (key === SearchKey) {
                onSearchClick?.invoke()
            } else {
                val index = items.indexOfFirst { it.key === key || it.key == key }
                if (index in 0 until tabCount) onTabSelected(index)
            }
        },
        backdrop = backdrop,
        modifier = modifier,
        compactProgress = compactProgress,
        onExpand = onExpand,
    )
}