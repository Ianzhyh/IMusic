package com.ianmusica.android.ui.library

import android.Manifest
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ianmusica.android.R
import com.ianmusica.android.domain.Song
import com.ianmusica.android.domain.toPlaylistItem
import com.ianmusica.android.ui.components.IanHomeRowHorizontalPadding
import com.ianmusica.android.ui.components.LocalShimmerProgress
import com.ianmusica.android.ui.components.SkeletonSongRow
import com.ianmusica.android.ui.components.rememberShimmerProgress
import com.ianmusica.android.ui.components.songListDividerColor
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.GlassEmphasis
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioButtonSize

internal fun LazyListScope.localMusicItems(
    songs: List<Song>,
    query: String = "",
    loading: Boolean,
    permissionGranted: Boolean,
    deniedBefore: Boolean,
    onGrantPermission: () -> Unit,
    onSongClick: (Song) -> Unit,
    onPlayAll: (List<Song>, Int) -> Unit,
) {
    val filtered = if (query.isBlank()) songs else {
        val q = query.lowercase()
        songs.filter { it.title.lowercase().contains(q) || it.artist.lowercase().contains(q) }
    }

    when {
        !permissionGranted && songs.isEmpty() -> {
            item(key = "local-permission") {
                PermissionPrompt(
                    onGrant = onGrantPermission,
                    deniedBefore = deniedBefore,
                )
            }
        }

        loading -> {
            item(key = "local-loading", contentType = "local_skeleton") {
                val shimmerProgress = rememberShimmerProgress()
                CompositionLocalProvider(LocalShimmerProgress provides shimmerProgress) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        repeat(8) { idx ->
                            SkeletonSongRow(
                                showDivider = idx < 7,
                                titleWidthFraction = if (idx % 2 == 0) 0.62f else 0.48f,
                                subtitleWidthFraction = if (idx % 2 == 0) 0.36f else 0.44f,
                            )
                        }
                    }
                }
            }
        }

        songs.isEmpty() -> {
            item(key = "local-empty") {
                EmptyState(message = stringResource(R.string.local_music_empty))
            }
        }

        filtered.isEmpty() -> {
            item(key = "local-no-match") {
                EmptyState(message = stringResource(R.string.lib_no_matching_songs))
            }
        }

        else -> {
            item(key = "local-header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = IanHomeRowHorizontalPadding, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.local_music_count, filtered.size),
                        style = IosTypography.subheadline,
                        color = LocalGlassColors.current.secondaryContent,
                    )
                    GlasmioButton(
                        onClick = { onPlayAll(filtered, 0) },
                        size = GlasmioButtonSize.Small,
                        emphasis = GlassEmphasis.Prominent,
                    ) {
                        SfIcon("play.fill", null, size = 12.dp)
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.browse_play_all))
                    }
                }
            }
            item(key = "local-top-divider") {
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = IanHomeRowHorizontalPadding),
                    thickness = 0.5.dp,
                    color = songListDividerColor(),
                )
            }
            itemsIndexed(
                items = filtered,
                key = { idx, song -> "local_${song.id}_$idx" },
            ) { index, song ->
                LibrarySongItem(
                    item = song.toPlaylistItem(),
                    onClick = { onSongClick(song) },
                    showDivider = index < filtered.lastIndex,
                )
            }
        }
    }
}

@Composable
private fun PermissionPrompt(onGrant: () -> Unit, deniedBefore: Boolean) {
    val colors = LocalGlassColors.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 48.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SfIcon(
                systemName = "music.note.list",
                contentDescription = null,
                tint = colors.tertiaryContent,
                size = 38.dp,
            )
            Text(
                text = stringResource(R.string.local_music_permission_title),
                style = IosTypography.headline,
                color = colors.content,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(
                    if (deniedBefore) R.string.local_music_permission_denied
                    else R.string.local_music_permission_desc,
                ),
                style = IosTypography.subheadline,
                color = colors.secondaryContent,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            GlasmioButton(
                onClick = onGrant,
                emphasis = GlassEmphasis.Prominent,
            ) {
                Text(stringResource(R.string.local_music_grant))
            }
        }
    }
}

internal val LOCAL_AUDIO_PERMISSIONS: List<String> = listOf(
    Manifest.permission.READ_MEDIA_AUDIO,
    Manifest.permission.READ_EXTERNAL_STORAGE,
)
