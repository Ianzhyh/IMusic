package com.ianmusica.android.playback

object PlaybackConstants {
    const val PLACEHOLDER_URI_SCHEME = "ianmusic://songmid/"

    /** 占位 URI 上携带 mediaMid 的 query 名（用于解析时选到正确的音质档）。 */
    const val MEDIA_MID_QUERY = "mediaMid"
    /** 换音质/重载的递增版本；只改变播放器媒体源身份，不改变取流缓存键。 */
    const val STREAM_REVISION_QUERY = "streamRevision"
    /** 手动音质切换的会话级目标档位；只影响当前播放条目，不把过期选择写进历史队列。 */
    const val MAX_QUALITY_QUERY = "maxQuality"

    /**
     * 构造占位 URI。
     *
     * 队列/恢复态里存放占位 URI 而非真实播放地址，让 [com.ianmusica.android.playback.StreamResolver]
     * 在**真正读取时**再解析出带签名的 url —— 腾讯的 vkey 有有效期，
     * 存下来的地址几小时后必然失效（这是重启续播过去会失败的根因）。
     *
     * @param mediaMid 可选。带上它才能在解析时选到与当初一致的音质档（如无损 F000）。
     */
    fun buildPlaceholderUri(
        songmid: String,
        mediaMid: String? = null,
        streamRevision: Long = 0L,
        maxQuality: com.ianmusica.android.domain.AudioQuality? = null,
    ): String {
        val query = buildList {
            if (!mediaMid.isNullOrEmpty()) add("$MEDIA_MID_QUERY=$mediaMid")
            if (streamRevision > 0L) add("$STREAM_REVISION_QUERY=$streamRevision")
            if (maxQuality != null) add("$MAX_QUALITY_QUERY=${maxQuality.prefKey}")
        }
        return if (query.isEmpty()) {
            "$PLACEHOLDER_URI_SCHEME$songmid"
        } else {
            "$PLACEHOLDER_URI_SCHEME$songmid?${query.joinToString("&")}"
        }
    }
}
