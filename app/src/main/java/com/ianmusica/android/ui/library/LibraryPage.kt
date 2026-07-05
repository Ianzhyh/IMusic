package com.ianmusica.android.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Search
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ianmusica.android.R
import com.ianmusica.android.domain.PlaylistItem
import com.ianmusica.android.theme.IanMusicTheme
import com.ianmusica.android.theme.IanMusicTypography
import com.ianmusica.android.ui.components.AppleMusicSegmentedControl
import com.ianmusica.android.ui.components.LocalGlassBackdrop
import com.ianmusica.android.ui.components.LiquidIconButton
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop

@Composable
fun LibraryPage(
    libraryViewModel: LibraryViewModel,
    onSongClick: (PlaylistItem) -> Unit,
    onOpenDrawer: () -> Unit = {},
    onSearchClick: () -> Unit = {},
    onNavigateToPlaylist: (Long, String) -> Unit,
    bottomPadding: Dp = 0.dp,
    modifier: Modifier = Modifier
) {
    val recentSongs by libraryViewModel.recentSongsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val favoriteSongs by libraryViewModel.favoriteSongsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val customPlaylists by libraryViewModel.customPlaylists.collectAsStateWithLifecycle()
    var selectedTab by remember { mutableIntStateOf(0) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    var importStatus by remember { mutableStateOf("") }
    var isImporting by remember { mutableStateOf(false) }

    val tabs = listOf(stringResource(R.string.lib_recent), stringResource(R.string.lib_favorites), stringResource(R.string.lib_custom_playlists))

    val backdrop = rememberLayerBackdrop()
    Box(modifier = modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).layerBackdrop(backdrop))
        CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
            Column(
                modifier = Modifier.fillMaxSize()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp)
                        .statusBarsPadding(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LiquidIconButton(
                        onClick = onOpenDrawer,
                        backdrop = LocalGlassBackdrop.current,
                        size = 40.dp
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Menu,
                            contentDescription = "Menu",
                            tint = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Text(
                        text = stringResource(R.string.nav_library),
                        style = IanMusicTypography.Headline.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    LiquidIconButton(
                        onClick = onSearchClick,
                        backdrop = LocalGlassBackdrop.current,
                        size = 40.dp
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "Search",
                            tint = IanMusicTheme.extendedColors.textSecondary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                AppleMusicSegmentedControl(
                    tabs = tabs,
                    selectedIndex = selectedTab,
                    onTabSelected = { selectedTab = it }
                )

                Spacer(modifier = Modifier.height(8.dp))

                when (selectedTab) {
                    0 -> RecentSongsList(
                        songs = recentSongs,
                        onSongClick = onSongClick,
                        bottomPadding = bottomPadding
                    )
                    1 -> FavoriteSongsList(
                        songs = favoriteSongs,
                        onSongClick = onSongClick,
                        bottomPadding = bottomPadding
                    )
                    2 -> CustomPlaylistsList(
                        playlists = customPlaylists,
                        onCreateClick = { showCreatePlaylistDialog = true },
                        onImportClick = { showImportDialog = true },
                        onPlaylistClick = { playlist ->
                            onNavigateToPlaylist(playlist.id, playlist.name)
                        },
                        onDeletePlaylist = { id ->
                            libraryViewModel.deleteCustomPlaylist(id)
                            com.ianmusica.android.ui.components.AppToastManager.show("歌单已删除")
                        },
                        bottomPadding = bottomPadding
                    )
                }
            }

            if (showCreatePlaylistDialog) {
                CreatePlaylistDialog(
                    onDismiss = { showCreatePlaylistDialog = false },
                    onConfirm = { name ->
                        libraryViewModel.createCustomPlaylist(name)
                        showCreatePlaylistDialog = false
                    }
                )
            }

            if (showImportDialog) {
                ImportPlaylistDialog(
                    isImporting = isImporting,
                    importStatus = importStatus,
                    onDismiss = {
                        showImportDialog = false
                        importStatus = ""
                    },
                    onImport = { url ->
                        isImporting = true
                        importStatus = ""
                        libraryViewModel.importQQPlaylist(url) { name, count ->
                            isImporting = false
                            if (name != null && count > 0) {
                                importStatus = "导入成功：「$name」，共 $count 首歌曲"
                            } else {
                                importStatus = "导入失败，请检查链接是否正确"
                            }
                        }
                    }
                )
            }
        } // CompositionLocalProvider
    }
}
