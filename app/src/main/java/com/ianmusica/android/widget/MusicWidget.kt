package com.ianmusica.android.widget

import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.ianmusica.android.R
import com.ianmusica.android.playback.IanMusicService

class MusicWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val prefs = currentState<Preferences>()
            val title = prefs[WidgetSync.titleKey] ?: "Not Playing"
            val artist = prefs[WidgetSync.artistKey] ?: "IMusic"
            val isPlaying = prefs[WidgetSync.isPlayingKey] ?: false
            val albumArtPath = prefs[WidgetSync.coverPathKey]

            Box(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(Color(0xFF1E1E1E))
                    .padding(8.dp)
            ) {
                Row(
                    modifier = GlanceModifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Album Art —— 直接在组件刷新时解码本地文件为 Bitmap
                    // 使用 inSampleSize 降采样，避免大图导致 Widget 进程 OOM
                    val reqSize = (48 * Resources.getSystem().displayMetrics.density).toInt()
                    val bitmap = if (!albumArtPath.isNullOrEmpty()) {
                        try {
                            decodeSampledBitmapFromFile(albumArtPath, reqSize, reqSize)
                        } catch (e: Exception) {
                            Log.w("MusicWidget", "Bitmap解码失败", e)
                            null
                        }
                    } else null

                    if (bitmap != null) {
                        Image(
                            provider = ImageProvider(bitmap),
                            contentDescription = "Album Art",
                            contentScale = ContentScale.Crop,
                            modifier = GlanceModifier
                                .size(48.dp)
                                .background(Color.DarkGray)
                        )
                    } else {
                        Box(modifier = GlanceModifier.size(48.dp).background(Color.DarkGray)) {}
                    }

                    Spacer(modifier = GlanceModifier.width(12.dp))

                    // Text Info
                    Column(
                        modifier = GlanceModifier.defaultWeight()
                    ) {
                        Text(
                            text = title,
                            style = TextStyle(
                                color = androidx.glance.unit.ColorProvider(Color.White),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1
                        )
                        Text(
                            text = artist,
                            style = TextStyle(
                                color = androidx.glance.unit.ColorProvider(Color.LightGray),
                                fontSize = 12.sp
                            ),
                            maxLines = 1
                        )
                    }

                    Spacer(modifier = GlanceModifier.width(8.dp))

                    // Controls
                    Row(
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Image(
                            provider = ImageProvider(R.drawable.ic_widget_prev),
                            contentDescription = "Previous",
                            modifier = GlanceModifier
                                .size(32.dp)
                                .padding(4.dp)
                                .clickable(actionRunCallback<PrevAction>())
                        )
                        Spacer(modifier = GlanceModifier.width(4.dp))
                        Image(
                            provider = ImageProvider(if (isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play),
                            contentDescription = "Play/Pause",
                            modifier = GlanceModifier
                                .size(40.dp)
                                .padding(4.dp)
                                .clickable(actionRunCallback<PlayPauseAction>())
                        )
                        Spacer(modifier = GlanceModifier.width(4.dp))
                        Image(
                            provider = ImageProvider(R.drawable.ic_widget_next),
                            contentDescription = "Next",
                            modifier = GlanceModifier
                                .size(32.dp)
                                .padding(4.dp)
                                .clickable(actionRunCallback<NextAction>())
                        )
                    }
                }
            }
        }
    }

    private fun decodeSampledBitmapFromFile(path: String, reqWidth: Int, reqHeight: Int): Bitmap? {
        // 第一步：仅解码尺寸
        val options = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        BitmapFactory.decodeFile(path, options)

        // 第二步：计算 inSampleSize
        options.inSampleSize = calculateInSampleSize(options, reqWidth, reqHeight)

        // 第三步：实际解码
        options.inJustDecodeBounds = false
        return BitmapFactory.decodeFile(path, options)
    }

    private fun calculateInSampleSize(options: BitmapFactory.Options, reqWidth: Int, reqHeight: Int): Int {
        val (height, width) = options.outHeight to options.outWidth
        var inSampleSize = 1
        if (height > reqHeight || width > reqWidth) {
            val halfHeight = height / 2
            val halfWidth = width / 2
            while (halfHeight / inSampleSize >= reqHeight && halfWidth / inSampleSize >= reqWidth) {
                inSampleSize *= 2
            }
        }
        return inSampleSize
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
abstract class BaseMusicAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val intent = Intent(context, IanMusicService::class.java).apply {
            action = actionString()
        }
        context.startService(intent)
    }
    protected abstract fun actionString(): String
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlayPauseAction : BaseMusicAction() {
    override fun actionString() = IanMusicService.ACTION_TOGGLE_PLAY
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class NextAction : BaseMusicAction() {
    override fun actionString() = IanMusicService.ACTION_NEXT
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PrevAction : BaseMusicAction() {
    override fun actionString() = IanMusicService.ACTION_PREV
}
