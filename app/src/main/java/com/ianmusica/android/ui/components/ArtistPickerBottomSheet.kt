package com.ianmusica.android.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ianmusica.android.R
import com.ianmusica.android.domain.ArtistRef
import com.ianmusica.android.network.QqCoverUrlUtils
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioListRow
import io.github.neoruaa.glasmio.ui.rememberGlasmioSheetState

/**
 * 多歌手智能选择浮层（Apple Music / iOS 26 液态玻璃风格）：
 * 当一首歌存在 2 位及以上合作歌手时弹出，展示每位歌手的圆形高清头像与姓名，点击直达对应歌手主页。
 */
@Composable
fun ArtistPickerBottomSheet(
    artists: List<ArtistRef>,
    songTitle: String = "",
    onSelectArtist: (ArtistRef) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberGlasmioSheetState(skipPartiallyExpanded = true)
    val colors = LocalGlassColors.current
    val sheetTitle = stringResource(R.string.artist_picker_title)

    IanBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        skipPartiallyExpanded = true,
        fitContent = true,
        title = sheetTitle,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (songTitle.isNotBlank()) {
                Text(
                    text = songTitle,
                    style = IosTypography.footnote,
                    color = colors.secondaryContent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
            GlasmioGroupedList {
                artists.forEachIndexed { index, artist ->
                    val avatarUrl = if (artist.id.isNotBlank()) {
                        QqCoverUrlUtils.artistArtUrl(artist.id, 300)
                    } else ""
                    GlasmioListRow(
                        title = artist.name,
                        leading = {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(colors.content.copy(alpha = if (colors.isDark) 0.14f else 0.08f))
                                    .homeArtworkBorder(CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                SfIcon(
                                    systemName = "music.mic",
                                    contentDescription = null,
                                    tint = colors.secondaryContent,
                                    size = 16.dp,
                                )
                                if (avatarUrl.isNotBlank()) {
                                    IanAsyncImage(
                                        loadingSize = IanSmallArtworkLoadingSize,
                                        model = avatarUrl,
                                        contentDescription = artist.name,
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop,
                                    )
                                }
                            }
                        },
                        showTopSeparator = index > 0,
                        showDisclosure = true,
                        onClick = {
                            onDismiss()
                            onSelectArtist(artist)
                        },
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}
