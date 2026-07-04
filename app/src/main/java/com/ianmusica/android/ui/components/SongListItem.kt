package com.ianmusica.android.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.ianmusica.android.domain.Song
import com.ianmusica.android.theme.IanMusicTheme
import com.ianmusica.android.theme.IanMusicTypography

@Composable
fun SongListItem(
    song: Song,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    index: Int? = null,
    staggerIndex: Int = 0,
    onLongClick: (() -> Unit)? = null,
    onAddToPlaylistClick: (() -> Unit)? = null,
    titleColor: Color = IanMusicTheme.extendedColors.textPrimary,
    subtitleColor: Color = IanMusicTheme.extendedColors.textSecondary,
    indexColor: Color = IanMusicTheme.extendedColors.textTertiary,
    trailingIconColor: Color = IanMusicTheme.extendedColors.textSecondary
) {
    var hasAppeared by rememberSaveable { mutableStateOf(false) }

    if (hasAppeared) {
        SongListItemContent(song, onClick, modifier, index, onLongClick, onAddToPlaylistClick, titleColor, subtitleColor, indexColor, trailingIconColor)
    } else {
        val isVisible = remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            kotlinx.coroutines.delay(StaggerAnimations.delayForIndex(staggerIndex))
            isVisible.value = true
        }

        AnimatedVisibility(
            visible = isVisible.value,
            enter = fadeIn(animationSpec = tween(300)) +
                    slideInVertically(initialOffsetY = { it / 20 }, animationSpec = tween(300))
        ) {
            if (isVisible.value) {
                hasAppeared = true
            }
            SongListItemContent(song, onClick, modifier, index, onLongClick, onAddToPlaylistClick, titleColor, subtitleColor, indexColor, trailingIconColor)
        }
    }
}

@Composable
private fun SongListItemContent(
    song: Song,
    onClick: () -> Unit,
    modifier: Modifier,
    index: Int?,
    onLongClick: (() -> Unit)?,
    onAddToPlaylistClick: (() -> Unit)?,
    titleColor: Color,
    subtitleColor: Color,
    indexColor: Color,
    trailingIconColor: Color
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(72.dp)
            .clip(RoundedCornerShape(12.dp))
            .bounceClick { onClick() }
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (index != null) {
            Text(
                text = "${index + 1}",
                style = IanMusicTypography.Footnote,
                color = indexColor,
                modifier = Modifier.width(28.dp)
            )
        }
        AsyncImage(
            model = song.albumUrl,
            contentDescription = null,
            modifier = Modifier
                .size(if (index != null) 48.dp else 50.dp)
                .clip(RoundedCornerShape(8.dp))
                .border(0.5.dp, IanMusicTheme.extendedColors.borderImage, RoundedCornerShape(8.dp)),
            contentScale = ContentScale.Crop
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.title,
                style = IanMusicTypography.Body,
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = song.artist,
                style = IanMusicTypography.Subheadline,
                color = subtitleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        
        if (onAddToPlaylistClick != null) {
            Spacer(modifier = Modifier.width(8.dp))
            LiquidIconButton(
                onClick = onAddToPlaylistClick,
                backdrop = LocalGlassBackdrop.current,
                size = 36.dp
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "添加到歌单",
                    tint = trailingIconColor,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
