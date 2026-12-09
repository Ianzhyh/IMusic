package com.ianmusica.android.update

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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.ianmusica.android.R
import com.ianmusica.android.ui.components.IanProgressIndicator
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.GlassEmphasis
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
) {
    when (state) {
        is UpdateUiState.Idle,
        is UpdateUiState.Checking,
        is UpdateUiState.UpToDate,
        -> Unit

        is UpdateUiState.Error -> {
            GlasmioAlertDialog(
                onDismissRequest = onDismiss,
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
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.update_changelog),
                        style = IosTypography.footnote,
                        fontWeight = FontWeight.SemiBold,
                        color = LocalGlassColors.current.content,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = manifest.changelog.trim(),
                        style = IosTypography.footnote,
                        color = LocalGlassColors.current.secondaryContent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 180.dp)
                            .verticalScroll(rememberScrollState()),
                    )
                }
            }
        }

        is UpdateUiState.Downloading -> {
            val manifest = state.manifest
            val percent = state.fraction?.let { (it * 100).toInt() }
            GlasmioAlertDialog(
                onDismissRequest = { onCancelDownload(manifest) },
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    IanProgressIndicator(
                        color = LocalGlassColors.current.accent,
                        size = 22.dp,
                    )
                    Text(
                        text = if (percent != null) {
                            stringResource(R.string.update_download_percent, percent)
                        } else {
                            stringResource(R.string.update_downloading_title)
                        },
                        style = IosTypography.subheadline,
                        color = LocalGlassColors.current.content,
                    )
                }
                Spacer(Modifier.height(8.dp))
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
        }

        is UpdateUiState.ReadyToInstall -> {
            val manifest = state.manifest
            GlasmioAlertDialog(
                onDismissRequest = onDismiss,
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
