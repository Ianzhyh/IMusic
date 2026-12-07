package com.ianmusica.android.ui.library

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.ianmusica.android.R
import com.ianmusica.android.theme.MelodixColors
import com.ianmusica.android.ui.components.IanProgressIndicator
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonRole
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonSpec
import io.github.neoruaa.glasmio.ui.GlasmioAlertDialog
import io.github.neoruaa.glasmio.ui.GlasmioAlertFieldGroup
import io.github.neoruaa.glasmio.ui.GlasmioAlertTextField

@Composable
internal fun CreatePlaylistDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var playlistName by remember { mutableStateOf(TextFieldValue("")) }
    val trimmed = playlistName.text.trim()

    GlasmioAlertDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.lib_new_playlist),
        visible = true,
        buttons = listOf(
            GlasmioAlertButtonSpec(
                label = stringResource(R.string.action_cancel),
                onClick = onDismiss,
                role = GlasmioAlertButtonRole.Cancel,
            ),
            GlasmioAlertButtonSpec(
                label = stringResource(R.string.action_confirm),
                enabled = trimmed.isNotEmpty(),
                onClick = {
                    if (trimmed.isNotEmpty()) onConfirm(trimmed)
                },
            ),
        ),
    ) {
        GlasmioAlertFieldGroup {
            GlasmioAlertTextField(
                value = playlistName,
                onValueChange = { next ->
                    if (next.text.length <= 40) playlistName = next
                },
                placeholder = stringResource(R.string.lib_enter_playlist_name),
            )
        }
    }
}

@Composable
internal fun ImportPlaylistDialog(
    isImporting: Boolean,
    importStatus: String,
    onDismiss: () -> Unit,
    onImport: (String) -> Unit,
) {
    val colors = LocalGlassColors.current
    var importUrl by remember { mutableStateOf(TextFieldValue("")) }
    val importQqPlaylistText = stringResource(R.string.lib_import_qq_playlist)
    val importQqHint = stringResource(R.string.lib_import_qq_hint)
    val importQqPlaceholder = stringResource(R.string.lib_import_qq_placeholder)
    val closeText = stringResource(R.string.action_close)
    val importActionText = stringResource(R.string.lib_import_action)

    GlasmioAlertDialog(
        onDismissRequest = { if (!isImporting) onDismiss() },
        title = importQqPlaylistText,
        message = importQqHint,
        visible = true,
        buttons = listOf(
            GlasmioAlertButtonSpec(
                label = closeText,
                enabled = !isImporting,
                onClick = { if (!isImporting) onDismiss() },
                role = GlasmioAlertButtonRole.Cancel,
            ),
            GlasmioAlertButtonSpec(
                label = importActionText,
                enabled = !isImporting && importUrl.text.isNotBlank(),
                onClick = { onImport(importUrl.text) },
            ),
        ),
    ) {
        GlasmioAlertFieldGroup {
            GlasmioAlertTextField(
                value = importUrl,
                onValueChange = { importUrl = it },
                placeholder = importQqPlaceholder,
                singleLine = false,
                maxLines = 3,
            )
        }

        if (isImporting) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IanProgressIndicator(size = 18.dp, color = colors.accent)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = importStatus.ifBlank { importActionText },
                    style = IosTypography.footnote,
                    color = colors.secondaryContent,
                )
            }
            Spacer(Modifier.height(12.dp))
        } else if (importStatus.isNotEmpty()) {
            val isSuccess = importStatus.startsWith("导入成功")
            val statusColor = if (isSuccess) MelodixColors.Success else colors.destructive
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SfIcon(
                    systemName = if (isSuccess) "checkmark.circle.fill" else "xmark.circle.fill",
                    contentDescription = null,
                    tint = statusColor,
                    size = 16.dp,
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = importStatus,
                    style = IosTypography.footnote,
                    color = statusColor,
                )
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}
