package com.ianmusica.android.playback

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * vivo 音乐卡片只认**图片本身**：它读的是元数据里的 `ALBUM_ART` 位图，
 * 封面地址只有在是设备本地文件时才会去打开。我们的封面是网络地址，
 * 所以必须自己下载、解码、缩到卡片能画的尺寸再塞回元数据。
 *
 * 输出用 JPEG：卡片只需要能 draw，PNG 会让同一张封面大三四倍。
 */
internal object VivoMusicCardCoverLoader {

    /** 卡片是卡片尺寸显示，512 足够清晰，也不会让元数据被大图拖慢。 */
    private const val MAX_SIZE = 512
    private const val JPEG_QUALITY = 85
    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 8_000

    suspend fun load(url: String): ByteArray? = withContext(Dispatchers.IO) {
        if (url.isBlank()) return@withContext null
        val raw = runCatching { download(url) }.getOrNull() ?: return@withContext null
        val bitmap = runCatching { decodeScaled(raw) }.getOrNull() ?: return@withContext null
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
        bitmap.recycle()
        out.toByteArray()
    }

    private fun download(url: String): ByteArray {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = CONNECT_TIMEOUT_MS
        connection.readTimeout = READ_TIMEOUT_MS
        connection.instanceFollowRedirects = true
        return try {
            connection.inputStream.use { it.readBytes() }
        } finally {
            connection.disconnect()
        }
    }

    private fun decodeScaled(raw: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(raw, 0, raw.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sampleSize = 1
        while (bounds.outWidth / (sampleSize * 2) >= MAX_SIZE || bounds.outHeight / (sampleSize * 2) >= MAX_SIZE) {
            sampleSize *= 2
        }
        val decoded = BitmapFactory.decodeByteArray(
            raw,
            0,
            raw.size,
            BitmapFactory.Options().apply { inSampleSize = sampleSize },
        ) ?: return null

        val longest = maxOf(decoded.width, decoded.height)
        if (longest <= MAX_SIZE) return decoded
        val scale = MAX_SIZE.toFloat() / longest
        val scaled = Bitmap.createScaledBitmap(
            decoded,
            (decoded.width * scale).toInt().coerceAtLeast(1),
            (decoded.height * scale).toInt().coerceAtLeast(1),
            true,
        )
        if (scaled != decoded) decoded.recycle()
        return scaled
    }
}
