package com.ianmusica.android.ui.components

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.SubcomposeAsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Precision
import com.ianmusica.android.R
import com.kyant.shapes.Capsule
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.glass.BottomNavigationContact
import io.github.neoruaa.glasmio.glass.GlassEmphasis
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.glass.GlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.rememberSharedGlassBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.layerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCanvasBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop
import io.github.neoruaa.glasmio.glass.trackBackdropPosition
import io.github.neoruaa.glasmio.icons.SfIcon
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * 全屏高清媒体查看器（歌曲封面长按放大 / 评论配图点开查看 + 一键保存到系统相册）：
 * - 支持双指缩放（1x–4x）、放大后拖拽平移、双击切换缩放、下滑或单击关闭；
 * - 顶部右上角采用原生 Glasmio [BottomNavigationContact] 液态玻璃双按钮（「保存到相册」+「关闭」），
 *   折射查看器内部局部背板；
 * - 保存采用 [MediaStore.Images.Media] Scoped Storage（API 31+ 免存储权限直接写入 `Pictures/IMusic`）。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FullscreenMediaViewerDialog(
    imageUrl: String,
    title: String = "",
    onDismiss: () -> Unit,
) {
    if (imageUrl.isBlank()) return

    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    val savedToast = stringResource(R.string.media_saved_gallery)
    val failedToast = stringResource(R.string.media_save_failed)
    var isSaving by remember { mutableStateOf(false) }

    val entryAnim = remember { Animatable(0f) }
    val scale = remember { Animatable(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    val dismissDragY = remember { Animatable(0f) }
    var isDismissing by remember { mutableStateOf(false) }

    LaunchedEffect(imageUrl) {
        entryAnim.snapTo(0f)
        entryAnim.animateTo(1f, SpringPresets.liquidSheet())
    }

    fun animateAndDismiss() {
        if (isDismissing) return
        isDismissing = true
        scope.launch {
            entryAnim.animateTo(0f, tween(180))
            onDismiss()
        }
    }

    val mediaBackdrop = rememberLayerBackdrop()
    val darkCanvasBackdrop = rememberCanvasBackdrop { drawRect(Color.Black) }
    val chromeBackdrop = rememberSharedGlassBackdrop(darkCanvasBackdrop, mediaBackdrop)

    val hdRequest = remember(imageUrl, context) {
        ImageRequest.Builder(context)
            .data(imageUrl)
            .size(1600, 1600)
            .precision(Precision.INEXACT)
            .crossfade(false)
            .build()
    }

    Dialog(
        onDismissRequest = ::animateAndDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val p = entryAnim.value.coerceIn(0f, 1f)
                    val dragFade = (1f - abs(dismissDragY.value) / 700f).coerceIn(0.35f, 1f)
                    alpha = p * dragFade
                }
                .background(Color.Black.copy(alpha = 0.94f)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .layerBackdrop(mediaBackdrop)
                    .trackBackdropPosition(mediaBackdrop)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { animateAndDismiss() },
                contentAlignment = Alignment.Center,
            ) {
                SubcomposeAsyncImage(
                    model = hdRequest,
                    contentDescription = title.ifBlank { null },
                    contentScale = ContentScale.Fit,
                    loading = {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            IanProgressIndicator(color = Color.White, size = 28.dp)
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp, vertical = 48.dp)
                        .graphicsLayer {
                            val p = entryAnim.value.coerceIn(0f, 1f)
                            val entryScale = 0.88f + 0.12f * p
                            val totalScale = scale.value * entryScale
                            scaleX = totalScale
                            scaleY = totalScale
                            translationX = offsetX
                            translationY = offsetY + dismissDragY.value
                        }
                        .pointerInput(imageUrl) {
                            detectTapGestures(
                                onTap = {
                                    if (scale.value > 1.05f) {
                                        scope.launch {
                                            scale.animateTo(1f, SpringPresets.liquidSheet())
                                            offsetX = 0f
                                            offsetY = 0f
                                        }
                                    } else {
                                        animateAndDismiss()
                                    }
                                },
                                onDoubleTap = {
                                    scope.launch {
                                        if (scale.value > 1.3f) {
                                            scale.animateTo(1f, SpringPresets.liquidSheet())
                                            offsetX = 0f
                                            offsetY = 0f
                                        } else {
                                            scale.animateTo(2.4f, SpringPresets.liquidSheet())
                                        }
                                    }
                                },
                            )
                        }
                        .pointerInput(imageUrl) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val nextScale = (scale.value * zoom).coerceIn(1f, 4f)
                                scope.launch { scale.snapTo(nextScale) }
                                if (nextScale > 1.02f) {
                                    val maxOffsetX = (size.width * (nextScale - 1f)) * 0.5f
                                    val maxOffsetY = (size.height * (nextScale - 1f)) * 0.5f
                                    offsetX = (offsetX + pan.x).coerceIn(-maxOffsetX, maxOffsetX)
                                    offsetY = (offsetY + pan.y).coerceIn(-maxOffsetY, maxOffsetY)
                                } else {
                                    offsetX = 0f
                                    offsetY = 0f
                                }
                            }
                        }
                        .pointerInput(imageUrl) {
                            detectVerticalDragGestures(
                                onDragEnd = {
                                    if (scale.value <= 1.02f) {
                                        if (abs(dismissDragY.value) > 180f) {
                                            animateAndDismiss()
                                        } else {
                                            scope.launch {
                                                dismissDragY.animateTo(0f, SpringPresets.liquidDroplet())
                                            }
                                        }
                                    }
                                },
                                onDragCancel = {
                                    scope.launch {
                                        dismissDragY.animateTo(0f, SpringPresets.liquidDroplet())
                                    }
                                },
                            ) { change, dragAmount ->
                                if (scale.value <= 1.02f) {
                                    change.consume()
                                    scope.launch {
                                        dismissDragY.snapTo((dismissDragY.value + dragAmount).coerceAtLeast(-220f))
                                    }
                                }
                            }
                        },
                )
            }

            // 顶部信息与右上角保存 / 关闭玻璃双球
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                if (title.isNotBlank()) {
                    Text(
                        text = title,
                        style = IosTypography.subheadline,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White.copy(alpha = 0.88f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp),
                    )
                } else {
                    Box(modifier = Modifier.weight(1f))
                }

                BottomNavigationContact(backdrop = chromeBackdrop) {
                    GlassSurface(
                        onClick = {
                            if (isSaving) return@GlassSurface
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            isSaving = true
                            scope.launch {
                                val ok = saveImageToGallery(context, imageUrl, title)
                                isSaving = false
                                AppToastManager.show(if (ok) savedToast else failedToast)
                            }
                        },
                        enabled = !isSaving,
                        backdrop = chromeBackdrop,
                        shape = Capsule(),
                        style = GlassSurfaceStyle.Navigation,
                        emphasis = GlassEmphasis.Regular,
                        nativeNavigationFlex = true,
                        modifier = Modifier.size(40.dp),
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            if (isSaving) {
                                IanProgressIndicator(color = Color.White, size = 16.dp)
                            } else {
                                SfIcon(
                                    systemName = "square.and.arrow.down",
                                    contentDescription = stringResource(R.string.media_save_gallery),
                                    tint = Color.White,
                                    size = 17.dp,
                                )
                            }
                        }
                    }

                    androidx.compose.foundation.layout.Spacer(Modifier.size(SpringPresets.LiquidContactRestingGap))

                    GlassSurface(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            animateAndDismiss()
                        },
                        backdrop = chromeBackdrop,
                        shape = Capsule(),
                        style = GlassSurfaceStyle.Navigation,
                        emphasis = GlassEmphasis.Regular,
                        nativeNavigationFlex = true,
                        modifier = Modifier.size(40.dp),
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            SfIcon(
                                systemName = "xmark",
                                contentDescription = stringResource(R.string.player_close),
                                tint = Color.White,
                                size = 16.dp,
                                weight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
    }
}

private suspend fun saveImageToGallery(
    context: Context,
    imageUrl: String,
    title: String,
): Boolean = withContext(Dispatchers.IO) {
    try {
        val request = ImageRequest.Builder(context)
            .data(imageUrl)
            .size(1600, 1600)
            .allowHardware(false)
            .build()
        val result = context.imageLoader.execute(request) as? SuccessResult ?: return@withContext false
        val bitmap = (result.drawable as? BitmapDrawable)?.bitmap ?: return@withContext false
        val hasAlpha = bitmap.hasAlpha()
        val mime = if (hasAlpha) "image/png" else "image/jpeg"
        val ext = if (hasAlpha) "png" else "jpg"
        val safeBase = title
            .replace(Regex("""[\\/:*?"<>|\s]+"""), "_")
            .trim('_')
            .take(40)
            .ifBlank { "cover" }
        val fileName = "${safeBase}_${System.currentTimeMillis()}.$ext"

        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, mime)
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/IMusic")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: return@withContext false

        var committed = false
        try {
            resolver.openOutputStream(uri)?.use { out ->
                val format = if (hasAlpha) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
                val quality = if (hasAlpha) 100 else 96
                if (!bitmap.compress(format, quality, out)) {
                    throw IllegalStateException("Bitmap compress failed")
                }
            } ?: return@withContext false

            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            committed = true
            true
        } finally {
            if (!committed) {
                runCatching { resolver.delete(uri, null, null) }
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }
}
