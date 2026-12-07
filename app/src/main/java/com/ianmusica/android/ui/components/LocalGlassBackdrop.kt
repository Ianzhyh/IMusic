package com.ianmusica.android.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop as GlasmioLocalGlassBackdrop
import io.github.neoruaa.glasmio.glass.render.Backdrop

/**
 * 兼容旧版可空 backdrop local。
 *
 * 新版架构对齐 MeiloX：
 * - 页面内部玻璃控件读 Glasmio 的 `LocalGlassBackdrop`（由 MainScreen 提供静态画布 `staticGlassBackdrop`）；
 * - 底部导航、迷你播放器、弹窗/菜单/Sheet 读 Glasmio 的 `LocalBlurBackdrop`（由 MainScreen 提供 `bottomControlsBackdrop = rememberSharedGlassBackdrop(staticGlassBackdrop, pageContentBackdrop)`）。
 */
val LocalGlassBackdrop = compositionLocalOf<Backdrop?> { null }

/**
 * 提供应用级 backdrop local；[backdrop] 为 null 时仅置空旧版 [LocalGlassBackdrop]，
 * 不再覆盖 Glasmio 原生 `LocalGlassBackdrop` / `LocalBlurBackdrop`，避免破坏静态/共享采样链。
 */
@Composable
fun GlasmioGlassBackdropHost(
    backdrop: Backdrop?,
    content: @Composable () -> Unit,
) {
    if (backdrop != null) {
        CompositionLocalProvider(
            LocalGlassBackdrop provides backdrop,
            GlasmioLocalGlassBackdrop provides backdrop,
            content = content,
        )
    } else {
        CompositionLocalProvider(
            LocalGlassBackdrop provides null,
            content = content,
        )
    }
}
