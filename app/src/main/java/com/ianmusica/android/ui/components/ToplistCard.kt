package com.ianmusica.android.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.ianmusica.android.R
import com.ianmusica.android.domain.ToplistPreview
import com.ianmusica.android.ui.listen.LocalHomeCardRadius
import com.kyant.capsule.ContinuousRoundedRectangle
import io.github.neoruaa.glasmio.icons.SfIcon

@Composable
fun ToplistCard(
    toplist: ToplistPreview,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @Suppress("UNUSED_PARAMETER") staggerIndex: Int = 0,
    size: Dp = 168.dp,
    onPlayClick: (() -> Unit)? = null,
) {
    val cardRadius = LocalHomeCardRadius.current
    val shape = remember(cardRadius) { ContinuousRoundedRectangle(cardRadius) }
    val playLabel = stringResource(R.string.browse_play_all)
    val context = LocalContext.current
    val colors = io.github.neoruaa.glasmio.core.LocalGlassColors.current
    val placeholderBg = colors.secondaryContent.copy(alpha = if (colors.isDark) 0.14f else 0.08f)
    val coverRequest = remember(toplist.coverUrl, context) {
        ImageRequest.Builder(context)
            .data(toplist.coverUrl)
            .crossfade(false)
            .build()
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(placeholderBg)
            .homeArtworkBorder(shape)
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        AsyncImage(
            model = coverRequest,
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Black.copy(alpha = 0.08f),
                        0.45f to Color.Black.copy(alpha = 0.40f),
                        1.0f to Color.Black.copy(alpha = 0.86f),
                    ),
                ),
        )

        if (onPlayClick != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.88f))
                    .clickable(role = Role.Button, onClick = onPlayClick),
                contentAlignment = Alignment.Center,
            ) {
                SfIcon(
                    systemName = "play.fill",
                    contentDescription = playLabel,
                    tint = Color.Black,
                    size = 13.dp,
                    modifier = Modifier.offset(x = 1.dp),
                )
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Text(
                text = toplist.title,
                fontSize = 15.sp,
                lineHeight = 19.sp,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            toplist.topSongs.take(3).forEachIndexed { index, line ->
                Spacer(modifier = Modifier.height(if (index == 0) 4.dp else 2.dp))
                Text(
                    text = "${index + 1}. $line",
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    color = Color.White.copy(alpha = 0.84f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
