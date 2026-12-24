package com.ianmusica.android.playback

import com.ianmusica.android.domain.PlaylistItem

/**
 * 决定一个队列条目在播放时应该用哪个 URI。
 *
 * - **本地文件**（`content://` / `file://` / 绝对路径）：直接用原 URI，
 *   由 `DefaultDataSource` 打开，不走网络。
 * - **在线歌曲**：用占位 URI，交给 `ResolvingDataSource` 在读取时解析成带签名的地址
 *   （腾讯 vkey 有有效期，存下来的地址会失效）。
 *
 * 抽成纯函数是为了可测：这是本地/在线两条播放路径唯一的判定点，
 * 判错会导致「本地歌被当成在线歌去解析」或反之。
 */
internal object MediaUriResolver {

    fun playbackUriFor(
        item: PlaylistItem,
        streamRevision: Long = 0L,
        maxQuality: com.ianmusica.android.domain.AudioQuality? = null,
    ): String {
        val local = item.streamUrl
        return if (isLocalUri(local)) {
            local
        } else {
            PlaybackConstants.buildPlaceholderUri(item.songmid, item.mediaMid, streamRevision, maxQuality)
        }
    }

    /** 是否是不需要网络解析的本地 URI。 */
    fun isLocalUri(uri: String): Boolean {
        if (uri.isEmpty()) return false
        return uri.startsWith("localcrypto://") ||
            uri.startsWith("content://") ||
            uri.startsWith("file://") ||
            uri.startsWith("asset://") ||
            uri.startsWith("android.resource://") ||
            uri.startsWith("/")
    }
}