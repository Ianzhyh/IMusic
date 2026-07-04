package com.ianmusica.android.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.ianmusica.android.domain.ToplistPreview
import com.ianmusica.android.theme.IanMusicTheme
import com.ianmusica.android.theme.IanMusicTypography

@Composable
fun ToplistCard(
    toplist: ToplistPreview,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    staggerIndex: Int = 0
) {
    var hasAppeared by rememberSaveable { mutableStateOf(false) }

    if (hasAppeared) {
        ToplistCardContent(toplist, onClick, modifier)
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
            ToplistCardContent(toplist, onClick, modifier)
        }
    }
}

@Composable
private fun ToplistCardContent(
    toplist: ToplistPreview,
    onClick: () -> Unit,
    modifier: Modifier
) {
    Box(
        modifier = modifier
            .size(168.dp) // Square as per C8 specification
            .bounceClick { onClick() }
            .clip(RoundedCornerShape(14.dp))
            .border(0.5.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(14.dp))
    ) {
        val context = androidx.compose.ui.platform.LocalContext.current
        AsyncImage(
            model = coil.request.ImageRequest.Builder(context)
                .data(toplist.coverUrl)
                .crossfade(true)
                .build(),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop
        )

        // Dark Gradient Overlay for readability
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.1f),
                            Color.Black.copy(alpha = 0.3f),
                            Color.Black.copy(alpha = 0.85f)
                        ),
                        startY = 0f,
                        endY = Float.POSITIVE_INFINITY // You can adjust this to make it fade at bottom
                    )
                )
        )

        // Play Icon at Top Right
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(12.dp)
                .size(28.dp)
                .background(Color.Black.copy(alpha = 0.4f), RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = "Play",
                tint = Color.White,
                modifier = Modifier.size(16.dp)
            )
        }

        // Content at Bottom
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Text(
                text = toplist.title,
                style = IanMusicTypography.Headline,
                color = Color.White,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            
        }
    }
}
