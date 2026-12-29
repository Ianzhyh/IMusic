package com.ianmusica.android.ui.components

import android.graphics.Bitmap
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.os.Build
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.kyant.capsule.ContinuousRoundedRectangle
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.createProgressiveBackdropBlurRenderEffect
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol
import kotlin.math.ceil
import kotlin.math.max

private val PortraitRecommendShape = ContinuousRoundedRectangle(20.dp)

/**
 * MeiloX 风格竖版推荐主视觉卡片（3:4 黄金比例）：
 * - 上方为 1:1 高清专辑封面，下方 1/3 通过提取封面底边像素并施加 1.5x 饱和度与
 *   Glasmio 原生渐进高斯模糊（`createProgressiveBackdropBlurRenderEffect`）自然延展出流光色彩底板；
 * - 叠加柔和底部暗角与清晰双行白色文案 + 右下角轻盈播放徽章。
 */
@Composable
fun PortraitRecommendCard(
    coverUrl: String,
    eyebrow: String,
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    cardWidth: Dp = 216.dp,
    cardHeight: Dp = 288.dp,
    showPlayBadge: Boolean = true,
) {
    val context = LocalContext.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val colors = LocalGlassColors.current
    val coverModel = coverUrl.takeIf { it.isNotBlank() }
    val decodeSizePx = remember(cardWidth, density) {
        with(density) { cardWidth.roundToPx().coerceIn(160, 560) }
    }
    val coverRequest = remember(context, coverModel, decodeSizePx) {
        coverModel?.let {
            ImageRequest.Builder(context)
                .data(it)
                .size(decodeSizePx, decodeSizePx)
                .crossfade(false)
                .allowHardware(false)
                .build()
        }
    }
    val currentCoverModel = rememberUpdatedState(coverModel)
    var loadedBitmap by remember(coverModel) { mutableStateOf<Bitmap?>(null) }

    val clearArtworkHeight = cardWidth
    val reflectionHeight = (cardHeight - clearArtworkHeight).coerceAtLeast(48.dp)
    val reflectionLayerHeight = cardHeight / 3

    Box(
        modifier = modifier
            .size(cardWidth, cardHeight)
            .dropShadow(
                shape = PortraitRecommendShape,
                shadow = Shadow(
                    radius = 16.dp,
                    color = Color.Black.copy(alpha = if (colors.isDark) 0.36f else 0.14f),
                    offset = DpOffset(0.dp, 6.dp),
                ),
            )
            .clip(PortraitRecommendShape)
            .homeArtworkBorder(PortraitRecommendShape)
            .background(Color(0xFF2B2B30))
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        if (coverRequest != null) {
            AsyncImage(
                model = coverRequest,
                contentDescription = null,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .size(cardWidth, clearArtworkHeight),
                contentScale = ContentScale.Crop,
                onLoading = {
                    if (currentCoverModel.value == coverModel) {
                        loadedBitmap = null
                    }
                },
                onSuccess = { state ->
                    if (currentCoverModel.value == coverModel) {
                        loadedBitmap = (state.result.drawable as? BitmapDrawable)?.bitmap
                    }
                },
                onError = {
                    if (currentCoverModel.value == coverModel) {
                        loadedBitmap = null
                    }
                },
            )
        } else {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .size(cardWidth, clearArtworkHeight)
                    .background(Color(0xFF3A3A42)),
                contentAlignment = Alignment.Center,
            ) {
                SfIcon(
                    symbol = SfSymbol.MusicNote,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.4f),
                    size = 44.dp,
                )
            }
        }

        val bmp = loadedBitmap
        if (bmp != null && !bmp.isRecycled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            RecommendationArtworkExtension(
                bitmap = bmp,
                clearArtworkHeight = clearArtworkHeight,
                reflectionHeight = reflectionHeight,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .size(cardWidth, reflectionLayerHeight),
            )
        }

        // 柔和底纹暗角确保白字在浅色封面上同样锐利可读
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .height(reflectionLayerHeight + 28.dp)
                .drawWithCache {
                    val scrim = Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.45f to Color.Black.copy(alpha = 0.28f),
                        1.0f to Color.Black.copy(alpha = 0.62f),
                    )
                    onDrawBehind { drawRect(scrim) }
                },
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(
                    start = 15.dp,
                    end = if (showPlayBadge) 54.dp else 15.dp,
                    bottom = 15.dp,
                ),
        ) {
            if (eyebrow.isNotBlank()) {
                Text(
                    text = eyebrow,
                    color = Color.White.copy(alpha = 0.84f),
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
            }
            Text(
                text = title,
                color = Color.White,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (showPlayBadge) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(14.dp)
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.90f)),
                contentAlignment = Alignment.Center,
            ) {
                SfIcon(
                    systemName = "play.fill",
                    contentDescription = null,
                    tint = Color.Black,
                    size = 13.dp,
                    modifier = Modifier.offset(x = 1.dp),
                )
            }
        }
    }
}

private class ArtworkExtensionCache {
    var bitmap: Bitmap? = null
    var size: IntSize = IntSize.Zero
    var density: Float = Float.NaN
    var clearHeight: Dp = Dp.Unspecified
    var reflectionHeight: Dp = Dp.Unspecified
    var direction: LayoutDirection? = null
}

@Composable
private fun RecommendationArtworkExtension(
    bitmap: Bitmap,
    clearArtworkHeight: Dp,
    reflectionHeight: Dp,
    modifier: Modifier = Modifier,
) {
    val cardHeight = clearArtworkHeight + reflectionHeight
    val paint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(1.45f) })
        }
    }
    val sourceLayer = rememberGraphicsLayer()
    val cachedLayer = rememberGraphicsLayer()
    val cache = remember { ArtworkExtensionCache() }

    Box(
        modifier.drawBehind {
            if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return@drawBehind
            val layerSize = IntSize(
                ceil(size.width).toInt().coerceAtLeast(1),
                ceil(size.height).toInt().coerceAtLeast(1),
            )
            val blurSize = IntSize(
                ceil(size.width * 0.5f).toInt().coerceAtLeast(1),
                ceil(size.height * 0.5f).toInt().coerceAtLeast(1),
            )
            val needsRecord = cache.bitmap !== bitmap ||
                cache.size != layerSize ||
                cache.density != density ||
                cache.clearHeight != clearArtworkHeight ||
                cache.reflectionHeight != reflectionHeight ||
                cache.direction != layoutDirection
            if (needsRecord) {
                val drawSize = size
                val blurDrawSize = Size(blurSize.width.toFloat(), blurSize.height.toFloat())
                val scaleX = blurDrawSize.width / drawSize.width
                val scaleY = blurDrawSize.height / drawSize.height
                val clearHeightPx = clearArtworkHeight.roundToPx().toFloat()
                val cardHeightPx = cardHeight.roundToPx().toFloat()
                val layerTop = cardHeightPx - drawSize.height
                val scale = max(drawSize.width / bitmap.width, clearHeightPx / bitmap.height)
                val width = bitmap.width * scale
                val height = bitmap.height * scale
                val left = (drawSize.width - width) / 2f
                val top = (clearHeightPx - height) / 2f
                val artworkBounds = RectF(left, top, left + width, top + height)
                val edgeY = kotlin.math.floor((clearHeightPx - top) / scale - 0.5f)
                    .toInt().coerceIn(0, bitmap.height - 1)
                sourceLayer.clip = true
                sourceLayer.renderEffect = createProgressiveBackdropBlurRenderEffect(
                    size = blurDrawSize,
                    maxRadius = 100.dp.toPx().coerceAtMost(150f) * scaleY,
                    startYFraction = ((cardHeight.toPx() * 2f / 3f - layerTop) / drawSize.height).coerceIn(0f, 0.9f),
                    endYFraction = 1f,
                    startIntensity = 0f,
                    endIntensity = 1f,
                )
                sourceLayer.record(this, layoutDirection, blurSize) {
                    drawIntoCanvas { canvas ->
                        val nativeCanvas = canvas.nativeCanvas
                        val save = nativeCanvas.save()
                        nativeCanvas.scale(scaleX, scaleY)
                        nativeCanvas.translate(0f, -layerTop)

                        val transitionSave = nativeCanvas.save()
                        nativeCanvas.clipRect(0f, layerTop, drawSize.width, clearHeightPx)
                        nativeCanvas.drawBitmap(bitmap, null, artworkBounds, paint)
                        nativeCanvas.restoreToCount(transitionSave)

                        nativeCanvas.clipRect(0f, clearHeightPx, drawSize.width, cardHeightPx)
                        nativeCanvas.drawBitmap(
                            bitmap,
                            Rect(0, edgeY, bitmap.width, edgeY + 1),
                            RectF(left, clearHeightPx, left + width, cardHeightPx),
                            paint,
                        )
                        nativeCanvas.restoreToCount(save)
                    }
                }
                val mask = Brush.verticalGradient(
                    colors = listOf(Color.Transparent, Color.Black),
                    startY = ((cardHeight.toPx() * 2f / 3f - layerTop) * scaleY).coerceAtLeast(0f),
                    endY = ((clearArtworkHeight.toPx() - layerTop) * scaleY).coerceAtLeast(1f),
                )
                cachedLayer.clip = true
                cachedLayer.compositingStrategy =
                    androidx.compose.ui.graphics.layer.CompositingStrategy.Offscreen
                cachedLayer.record(this, layoutDirection, blurSize) {
                    drawLayer(sourceLayer)
                    drawRect(mask, blendMode = BlendMode.DstIn)
                }
                cache.bitmap = bitmap
                cache.size = layerSize
                cache.density = density
                cache.clearHeight = clearArtworkHeight
                cache.reflectionHeight = reflectionHeight
                cache.direction = layoutDirection
            }
            scale(
                scaleX = size.width / blurSize.width.toFloat(),
                scaleY = size.height / blurSize.height.toFloat(),
                pivot = Offset.Zero,
            ) {
                drawLayer(cachedLayer)
            }
        },
    )
}
