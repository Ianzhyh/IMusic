package com.ianmusica.android.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.ianmusica.android.ui.components.IanAsyncImage
import com.ianmusica.android.R
import com.ianmusica.android.domain.CloudPlaylist
import com.ianmusica.android.domain.PlaylistCard
import com.ianmusica.android.domain.UnifiedPlaylistMerger
import com.kyant.capsule.ContinuousRoundedRectangle
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonRole
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonSpec
import io.github.neoruaa.glasmio.ui.GlasmioAlertDialog
import io.github.neoruaa.glasmio.ui.GlasmioAlertFieldGroup
import io.github.neoruaa.glasmio.ui.GlasmioAlertTextField
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioListRow
import io.github.neoruaa.glasmio.ui.rememberGlasmioSheetState

private data class AddToPlaylistEntry(
    val title: String,
    val coverUrl: String,
    val songCount: Int,
    val onSelect: () -> Unit,
)

/**
 * 添加歌曲到歌单弹窗（基于 [GlasmioBottomSheet] + [GlasmioAlertDialog]）。
 * 登录态无缝展示统一自建歌单（自动去重本地副本）；未登录态展示本地自建歌单。
 */
@Composable
fun AddToPlaylistDialog(
    playlists: List<PlaylistCard>,
    onDismiss: () -> Unit,
    onPlaylistSelected: (Long) -> Unit,
    onCreatePlaylist: ((String) -> Unit)? = null,
    cloudPlaylists: List<CloudPlaylist> = emptyList(),
    isLoggedIn: Boolean = false,
    onCloudPlaylistSelected: ((CloudPlaylist) -> Unit)? = null,
) {
    val sheetState = rememberGlasmioSheetState(skipPartiallyExpanded = true)
    val colors = LocalGlassColors.current
    var creating by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf(TextFieldValue("")) }

    val sheetTitle = stringResource(R.string.player_add_to_playlist)
    val unified = remember(isLoggedIn, playlists, cloudPlaylists) {
        UnifiedPlaylistMerger.resolveVisiblePlaylists(
            isLoggedIn = isLoggedIn && onCloudPlaylistSelected != null,
            localPlaylists = playlists,
            // 旧实现额外按 `dirId > 0` 过滤，导致「在 QQ 音乐里建的自建歌单」在资料库可见、
            // 加歌弹窗却消失。dirId 缺失时仍要列出：写入会失败并 toast 提示，但不能让用户
            // 误以为「我没有歌单」。
            cloudCreated = cloudPlaylists.filter { it.isOwned },
            cloudCollected = emptyList(),
        )
    }
    val entries = remember(unified, onPlaylistSelected, onCloudPlaylistSelected) {
        buildList {
            unified.createdCloud.forEach { cloud ->
                add(
                    AddToPlaylistEntry(
                        title = cloud.title,
                        coverUrl = cloud.coverUrl,
                        songCount = cloud.songCount,
                        onSelect = { onCloudPlaylistSelected?.invoke(cloud) },
                    ),
                )
            }
            unified.unmergedLocal.forEach { local ->
                add(
                    AddToPlaylistEntry(
                        title = local.name,
                        coverUrl = local.coverUrl,
                        songCount = local.songCount,
                        onSelect = { onPlaylistSelected(local.id) },
                    ),
                )
            }
        }
    }

    IanBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        fitContent = true,
        title = sheetTitle,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Text(
                text = sheetTitle,
                style = IosTypography.title3,
                fontWeight = FontWeight.Bold,
                color = colors.content,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
            )

            if (onCreatePlaylist != null) {
                GlasmioGroupedList {
                    GlasmioListRow(
                        title = stringResource(R.string.lib_new_playlist),
                        leading = {
                            SfIcon("plus.circle.fill", null, tint = colors.accent, size = 20.dp)
                        },
                        showDisclosure = true,
                        onClick = {
                            newName = TextFieldValue("")
                            creating = true
                        },
                    )
                }
                Spacer(Modifier.height(12.dp))
            }

            if (entries.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.add_to_playlist_empty),
                        style = IosTypography.subheadline,
                        color = colors.secondaryContent,
                    )
                }
            } else {
                GlasmioGroupedList {
                    entries.forEachIndexed { index, entry ->
                        PlaylistOptionRow(
                            title = entry.title,
                            coverUrl = entry.coverUrl,
                            songCount = entry.songCount,
                            onSelect = {
                                entry.onSelect()
                                onDismiss()
                            },
                        )
                        if (index < entries.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                thickness = 0.5.dp,
                                color = colors.separator,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }

    if (creating && onCreatePlaylist != null) {
        val trimmed = newName.text.trim()
        GlasmioAlertDialog(
            onDismissRequest = { creating = false },
            title = stringResource(R.string.lib_new_playlist),
            visible = true,
            buttons = listOf(
                GlasmioAlertButtonSpec(
                    label = stringResource(R.string.action_cancel),
                    onClick = { creating = false },
                    role = GlasmioAlertButtonRole.Cancel,
                ),
                GlasmioAlertButtonSpec(
                    label = stringResource(R.string.action_confirm),
                    enabled = trimmed.isNotEmpty(),
                    onClick = {
                        if (trimmed.isNotEmpty()) {
                            creating = false
                            onCreatePlaylist(trimmed)
                        }
                    },
                ),
            ),
        ) {
            GlasmioAlertFieldGroup {
                GlasmioAlertTextField(
                    value = newName,
                    onValueChange = { next ->
                        if (next.text.length <= 30) newName = next
                    },
                    placeholder = stringResource(R.string.lib_enter_playlist_name),
                )
            }
        }
    }
}

@Composable
private fun PlaylistOptionRow(
    title: String,
    coverUrl: String,
    songCount: Int,
    onSelect: () -> Unit,
) {
    val colors = LocalGlassColors.current
    val coverShape = remember { ContinuousRoundedRectangle(8.dp) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onSelect)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(coverShape)
                .background(colors.secondaryContent.copy(alpha = if (colors.isDark) 0.16f else 0.10f))
                .homeArtworkBorder(coverShape),
            contentAlignment = Alignment.Center,
        ) {
            SfIcon(
                systemName = "music.note.list",
                contentDescription = null,
                tint = colors.secondaryContent.copy(alpha = 0.6f),
                size = 20.dp,
            )
            if (coverUrl.isNotEmpty()) {
                IanAsyncImage(
                    model = coverUrl,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = IosTypography.body,
                fontWeight = FontWeight.Medium,
                color = colors.content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.song_count_format, songCount),
                style = IosTypography.caption1,
                color = colors.secondaryContent,
            )
        }
    }
}
