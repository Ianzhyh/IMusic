package com.ianmusica.android.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.isSystemInDarkTheme
import android.os.Build
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ianmusica.android.theme.IanMusicTheme
import com.ianmusica.android.theme.IanMusicTypography
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object AppToastManager {
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun show(msg: String) {
        _message.value = msg
    }

    fun clear() {
        _message.value = null
    }
}

@Composable
fun AppToastHost(modifier: Modifier = Modifier, backdrop: Backdrop? = null) {
    val message by AppToastManager.message.collectAsStateWithLifecycle()

    var currentMsg by remember { mutableStateOf("") }

    LaunchedEffect(message) {
        if (message != null) {
            currentMsg = message!!
            delay(2500) // Show for 2.5s
            AppToastManager.clear()
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 48.dp, start = 24.dp, end = 24.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        AnimatedVisibility(
            visible = message != null,
            enter = slideInVertically(
                animationSpec = spring(dampingRatio = 0.8f, stiffness = 400f),
                initialOffsetY = { -it }
            ) + fadeIn(),
            exit = slideOutVertically(
                animationSpec = spring(dampingRatio = 0.8f, stiffness = 400f),
                targetOffsetY = { -it }
            ) + fadeOut()
        ) {
            val isLightTheme = !isSystemInDarkTheme()
            val containerColor =
                if (isLightTheme) Color(0xFFFAFAFA).copy(0.6f)
                else Color(0xFF121212).copy(0.4f)
            val contentColor = if (isLightTheme) Color.Black else Color.White

            Box(
                modifier = Modifier
                    .then(
                        if (backdrop != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            Modifier.drawBackdrop(
                                backdrop = backdrop,
                                shape = { RoundedCornerShape(48f.dp) },
                                effects = {
                                    colorControls(
                                        brightness = if (isLightTheme) 0.2f else 0f,
                                        saturation = 1.5f
                                    )
                                    blur(if (isLightTheme) 16f.dp.toPx() else 8f.dp.toPx())
                                    lens(24f.dp.toPx(), 48f.dp.toPx(), depthEffect = true)
                                },
                                highlight = { com.kyant.backdrop.highlight.Highlight.Plain },
                                onDrawSurface = { drawRect(containerColor) }
                            )
                        } else {
                            Modifier
                                .shadow(24.dp, RoundedCornerShape(32.dp), spotColor = Color.Black.copy(alpha = 0.15f))
                                .clip(RoundedCornerShape(32.dp))
                                .background(IanMusicTheme.extendedColors.surfaceSecondary.copy(alpha = 0.9f))
                                .border(0.5.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(32.dp))
                        }
                    )
                    .padding(horizontal = 24.dp, vertical = 12.dp)
            ) {
                Text(
                    text = currentMsg,
                    style = IanMusicTypography.Headline,
                    color = contentColor,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
