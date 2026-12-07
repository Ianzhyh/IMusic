package com.ianmusica.android.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.shapes.Capsule
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.glass.GlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.LocalBlurBackdrop
import io.github.neoruaa.glasmio.glass.render.Backdrop
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ToastMessage(val id: Long, val text: String)

object AppToastManager {
    private val _message = MutableStateFlow<ToastMessage?>(null)
    val message: StateFlow<ToastMessage?> = _message.asStateFlow()

    private val counter = java.util.concurrent.atomic.AtomicLong(0L)

    fun show(msg: String) {
        _message.value = ToastMessage(counter.incrementAndGet(), msg)
    }

    fun clear() {
        _message.value = null
    }
}

@Composable
fun AppToastHost(
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = null,
) {
    val message by AppToastManager.message.collectAsStateWithLifecycle()
    var currentMsg by remember { mutableStateOf("") }

    LaunchedEffect(message) {
        val current = message
        if (current != null) {
            currentMsg = current.text
            delay(TOAST_DURATION_MS)
            AppToastManager.clear()
        }
    }

    val resolvedBackdrop = backdrop ?: LocalBlurBackdrop.current
    val colors = LocalGlassColors.current

    Box(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(top = 12.dp, start = 24.dp, end = 24.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        AnimatedVisibility(
            visible = message != null,
            enter = slideInVertically(
                animationSpec = SpringPresets.standard(),
                initialOffsetY = { -it },
            ) + fadeIn(animationSpec = SpringPresets.standard()),
            exit = slideOutVertically(
                animationSpec = SpringPresets.standard(),
                targetOffsetY = { -it },
            ) + fadeOut(animationSpec = SpringPresets.standard()),
        ) {
            GlassSurface(
                backdrop = resolvedBackdrop,
                shape = Capsule(),
                style = GlassSurfaceStyle.Navigation,
            ) {
                Text(
                    text = currentMsg,
                    style = IosTypography.subheadline.copy(fontWeight = FontWeight.Medium),
                    color = colors.content,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                )
            }
        }
    }
}

private const val TOAST_DURATION_MS = 3000L
