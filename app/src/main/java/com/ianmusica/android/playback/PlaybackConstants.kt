package com.ianmusica.android.playback

object PlaybackConstants {
    const val PLACEHOLDER_URI_SCHEME = "ianmusic://songmid/"

    /** 占位 URI 上携带 mediaMid 的 query 名（用于解析时选到正确的音质档）。 */
    const val MEDIA_MID_QUERY = "mediaMid"

    /**
     * 构造占位 URI。
     *
     * 队列/恢复态里存放占位 URI 而非真实播放地址，让 [com.ianmusica.android.playback.StreamResolver]
     * 在**真正读取时**再解析出带签名的 url —— 腾讯的 vkey 有有效期，
     * 存下来的地址几小时后必然失效（这是重启续播过去会失败的根因）。
     *
     * @param mediaMid 可选。带上它才能在解析时选到与当初一致的音质档（如无损 F000）。
     */
    fun buildPlaceholderUri(songmid: String, mediaMid: String? = null): String =
        if (mediaMid.isNullOrEmpty()) {
            "$PLACEHOLDER_URI_SCHEME$songmid"
        } else {
            "$PLACEHOLDER_URI_SCHEME$songmid?$MEDIA_MID_QUERY=$mediaMid"
        }
}
