package com.ianmusica.android.update

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.ianmusica.android.R
import com.ianmusica.android.ui.components.IanProgressIndicator
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.GlassEmphasis
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCanvasBackdrop
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonLayout
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonRole
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonSpec
import io.github.neoruaa.glasmio.ui.GlasmioAlertDialog

/**
 * 应用内更新弹窗：发现新版 → 下载（带进度）→ 安装。
 *
 * 全程复用 Glasmio `GlasmioAlertDialog`（iOS 27 液态玻璃弹窗），不使用 Material3 `AlertDialog`。
 * 强制更新（清单 `force = true`）时不可关闭、只有「立即更新」一个按钮。
 */
@Composable
fun AppUpdateDialog(
    state: UpdateUiState,
    currentVersionName: String,
    onDownload: (UpdateManifest) -> Unit,
    onCancelDownload: (UpdateManifest) -> Unit,
    onInstall: (UpdateManifest, java.io.File) -> Unit,
    onDismiss: () -> Unit,
    /**
     * 玻璃折射用的背板。
     *
     * 传 `null` 时退回 Canvas 实底（不折射，但安全）。要真玻璃效果必须由调用方传
     * `rememberSharedGlassBackdrop(staticGlassBackdrop, pageContentBackdrop)` 这类
     * 「静态底 + 页面内容层」的组合背板 —— 弹窗在 Dialog 窗口里，看不到宿主页面内容，
     * 所以不能自己 `rememberLayerBackdrop()` 去采（采不到 / 自采样都会出问题）。
     */
    backdrop: Backdrop? = null,
) {
    // GlasmioAlertDialog 默认采 LocalBlurBackdrop，而它没有默认值（未注入直接抛
    // "Blur glass must be hosted by the app backdrop provider"）。MainScreen 顶层并未提供它，
    // 所以这里必须显式传背板：优先用调用方给的页面玻璃背板（真折射），否则退回 Canvas 实底。
    val colors = LocalGlassColors.current
    val safeBackdrop = backdrop ?: rememberCanvasBackdrop {
        drawRect(if (colors.isDark) colors.groupedBackground else Color.White)
    }
    when (state) {
        is UpdateUiState.Idle,
        is UpdateUiState.Checking,
        is UpdateUiState.UpToDate,
        -> Unit

        is UpdateUiState.Error -> {
            GlasmioAlertDialog(
                onDismissRequest = onDismiss,
                backdrop = safeBackdrop,
                title = stringResource(R.string.update_failed_title),
                message = state.message,
                buttons = listOf(
                    GlasmioAlertButtonSpec(
                        label = stringResource(R.string.action_confirm),
                        onClick = onDismiss,
                        role = GlasmioAlertButtonRole.Cancel,
                    ),
                ),
            )
        }

        is UpdateUiState.Available -> {
            val manifest = state.manifest
            val buttons = buildList {
                if (!manifest.force) {
                    add(
                        GlasmioAlertButtonSpec(
                            label = stringResource(R.string.action_cancel),
                            onClick = onDismiss,
                            role = GlasmioAlertButtonRole.Cancel,
                        ),
                    )
                }
                add(
                    GlasmioAlertButtonSpec(
                        label = stringResource(R.string.update_now),
                        onClick = { onDownload(manifest) },
                    ),
                )
            }
            GlasmioAlertDialog(
                onDismissRequest = { if (!manifest.force) onDismiss() },
                backdrop = safeBackdrop,
                title = stringResource(R.string.update_found_title, manifest.versionName),
                // 强制更新时屏蔽返回键与点击外部关闭
                properties = DialogProperties(
                    dismissOnBackPress = !manifest.force,
                    dismissOnClickOutside = !manifest.force,
                    usePlatformDefaultWidth = false,
                ),
                buttonLayout = if (manifest.force) {
                    GlasmioAlertButtonLayout.Stacked
                } else {
                    GlasmioAlertButtonLayout.SideBySide
                },
                buttons = buttons,
            ) {
                // Glasmio 的 AlertSurface 只给 title/message 加内边距，content() 和 buttons
                // 都直接挂在外层 Column 上（仅 14dp 基础 padding）。所以内容区必须自己补
                // 水平 8dp（与标题对齐）和上下间距，否则文字贴边、按钮紧贴内容。
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp)
                        .padding(top = 2.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(
                            R.string.update_version_compare,
                            currentVersionName,
                            manifest.versionName,
                        ),
                        style = IosTypography.footnote,
                        color = LocalGlassColors.current.secondaryContent,
                    )
                    if (manifest.changelog.isNotBlank()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = stringResource(R.string.update_changelog),
                                style = IosTypography.footnote,
                                fontWeight = FontWeight.SemiBold,
                                color = LocalGlassColors.current.content,
                            )
                            Text(
                                text = manifest.changelog.trim(),
                                style = IosTypography.footnote.copy(lineHeight = 20.sp),
                                color = LocalGlassColors.current.secondaryContent,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 200.dp)
                                    .verticalScroll(rememberScrollState()),
                            )
                        }
                    }
                }
            }
        }

        is UpdateUiState.Downloading -> {
            val manifest = state.manifest
            val percent = state.fraction?.let { (it * 100).toInt() }
            GlasmioAlertDialog(
                onDismissRequest = { onCancelDownload(manifest) },
                backdrop = safeBackdrop,
                title = stringResource(R.string.update_downloading_title),
                buttonLayout = GlasmioAlertButtonLayout.Stacked,
                buttons = listOf(
                    GlasmioAlertButtonSpec(
                        label = stringResource(R.string.update_cancel_download),
                        onClick = { onCancelDownload(manifest) },
                        role = GlasmioAlertButtonRole.Cancel,
                    ),
                ),
            ) {
                // 同「发现新版本」：content() 不走 AlertSurface 的内边距，这里自己补
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp)
                        .padding(top = 2.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // 百分比 + 已下载/总量（左百分比、右字节数，与 iOS 下载弹窗一致）
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = if (percent != null) {
                                stringResource(R.string.update_download_percent, percent)
                            } else {
                                stringResource(R.string.update_downloading_title)
                            },
                            style = IosTypography.subheadline.copy(fontWeight = FontWeight.SemiBold),
                            color = LocalGlassColors.current.content,
                        )
                        Text(
                            text = stringResource(
                                R.string.update_download_size,
                                formatBytes(state.downloaded),
                                if (state.total > 0) formatBytes(state.total) else "--",
                            ),
                            style = IosTypography.footnote,
                            color = LocalGlassColors.current.secondaryContent,
                        )
                    }
                    UpdateProgressBar(fraction = state.fraction ?: 0f)
                }
            }
        }

        is UpdateUiState.ReadyToInstall -> {
            val manifest = state.manifest
            GlasmioAlertDialog(
                onDismissRequest = onDismiss,
                backdrop = safeBackdrop,
                title = stringResource(R.string.update_ready_title),
                message = stringResource(R.string.update_ready_message, manifest.versionName),
                buttonLayout = GlasmioAlertButtonLayout.Stacked,
                buttons = listOf(
                    GlasmioAlertButtonSpec(
                        label = stringResource(R.string.update_install_now),
                        onClick = { onInstall(manifest, state.apk) },
                    ),
                    GlasmioAlertButtonSpec(
                        label = stringResource(R.string.action_cancel),
                        onClick = onDismiss,
                        role = GlasmioAlertButtonRole.Cancel,
                    ),
                ),
            )
        }
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes <= 0L -> "0 MB"
    bytes >= 1024L * 1024L -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
    else -> String.format("%.0f KB", bytes / 1024.0)
}

/**
 * 下载进度条：细胶囊轨道 + 主题色填充。
 *
 * Glasmio 没有现成进度条组件，这里用 Canvas 画（4dp 高，与 iOS 弹窗里的下载条同构），
 * 不引入 Material3 `LinearProgressIndicator`。`fraction` 变化只触发重绘，不重组父级。
 */
@Composable
private fun UpdateProgressBar(
    fraction: Float,
    modifier: Modifier = Modifier,
) {
    val colors = LocalGlassColors.current
    val trackColor = colors.secondaryContent.copy(alpha = if (colors.isDark) 0.24f else 0.16f)
    val fillColor = colors.accent
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(4.dp),
    ) {
        val radius = size.height / 2f
        // 轨道
        drawRoundRect(
            color = trackColor,
            size = size,
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius, radius),
        )
        // 填充：至少留一个圆角宽度，避免 0% 时看不见、1% 时只剩一条细线
        val fillWidth = (size.width * fraction.coerceIn(0f, 1f)).coerceAtLeast(size.height)
        drawRoundRect(
            color = fillColor,
            size = androidx.compose.ui.geometry.Size(fillWidth, size.height),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius, radius),
        )
    }
}
