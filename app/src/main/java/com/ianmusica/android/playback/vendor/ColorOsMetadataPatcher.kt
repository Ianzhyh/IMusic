package com.ianmusica.android.playback.vendor

import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.Rating
import android.os.Parcel

/**
 * 给平台 `MediaMetadata` 打 `lyricInfo` 补丁。
 *
 * 平台 `MediaSession` 没有 `getMetadata()`，只能从 controller 读回当前值；
 * 读回后必须按值类型逐个重建（[MediaMetadata.Builder] 没有拷贝构造），
 * 这样 Media3 推的其它字段（rating / 自定义 extras 等）不会丢。
 *
 * 移植自 MeloX `ColorOsLyricsPublisher.copyMetadata`（已在 ColorOS 真机验证）。
 */
object ColorOsMetadataPatcher {

    const val LYRIC_INFO_KEY = "lyricInfo"

    /** 平台 metadata 走 Binder，超过这个大小会抛 TransactionTooLarge。 */
    const val MAX_BYTES = 512 * 1024

    @Suppress("DEPRECATION")
    fun patch(original: MediaMetadata, lyricInfo: String?): MediaMetadata {
        val parcel = Parcel.obtain()
        val values = try {
            original.writeToParcel(parcel, 0)
            parcel.setDataPosition(0)
            requireNotNull(parcel.readBundle(MediaMetadata::class.java.classLoader))
        } finally {
            parcel.recycle()
        }
        val builder = MediaMetadata.Builder()
        values.keySet().forEach { key ->
            if (key == LYRIC_INFO_KEY) return@forEach
            when (val value = values.get(key)) {
                is Bitmap -> builder.putBitmap(key, value)
                is Rating -> builder.putRating(key, value)
                is Long -> builder.putLong(key, value)
                is CharSequence -> builder.putText(key, value)
                null -> when (key) {
                    MediaMetadata.METADATA_KEY_ART,
                    MediaMetadata.METADATA_KEY_ALBUM_ART,
                    MediaMetadata.METADATA_KEY_DISPLAY_ICON -> builder.putBitmap(key, null)
                    MediaMetadata.METADATA_KEY_RATING,
                    MediaMetadata.METADATA_KEY_USER_RATING -> builder.putRating(key, null)
                    else -> builder.putText(key, null)
                }
                else -> Unit // 未知类型直接跳过，宁可少一个字段也不要整次写入失败
            }
        }
        if (lyricInfo != null) builder.putString(LYRIC_INFO_KEY, lyricInfo)
        return builder.build()
    }

    /** 按 Parcel 实际序列化大小校验，参考值 512KB。 */
    fun fits(metadata: MediaMetadata, maxBytes: Int): Boolean {
        val parcel = Parcel.obtain()
        return try {
            metadata.writeToParcel(parcel, 0)
            parcel.dataSize() <= maxBytes
        } catch (e: Exception) {
            false
        } finally {
            parcel.recycle()
        }
    }
}
