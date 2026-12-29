package com.ianmusica.android.playback

import com.ianmusica.android.data.repository.StreamUrlCacheRepository
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class StreamResolver @Inject constructor(
    private val streamUrlCacheRepository: StreamUrlCacheRepository
) {
    suspend fun resolve(
        songmid: String,
        mediaMid: String? = null,
        maxQualityOverride: com.ianmusica.android.domain.AudioQuality? = null,
        bypassCache: Boolean = false,
    ): String? {
        if (maxQualityOverride != null) {
            return streamUrlCacheRepository.getExactQualityStreamUrl(
                songmid = songmid,
                targetQuality = maxQualityOverride,
                mediaMid = mediaMid,
            )
        }
        return streamUrlCacheRepository.getStreamUrl(
            songmid = songmid,
            mediaMid = mediaMid,
            maxQualityOverride = maxQualityOverride,
            bypassCache = bypassCache,
        )
    }

    suspend fun resolveForDownload(
        songmid: String,
        mediaMid: String? = null,
        preferredQuality: com.ianmusica.android.domain.AudioQuality? = null,
    ): StreamUrlCacheRepository.ResolvedDownloadStream? =
        streamUrlCacheRepository.resolveForDownload(
            songmid = songmid,
            mediaMid = mediaMid,
            preferredQuality = preferredQuality,
        )

    fun isPlaceholderUri(uri: String): Boolean {
        return uri.startsWith(PlaybackConstants.PLACEHOLDER_URI_SCHEME)
    }

    fun extractSongmid(uri: String): String {
        return uri.substringAfterLast("/").substringBefore("?")
    }

    /** 从占位 URI 的 query 中取出 mediaMid；没有则返回 null。 */
    fun extractMediaMid(uri: String): String? {
        return uri.substringAfter("?", "")
            .split("&")
            .firstOrNull { it.startsWith("${PlaybackConstants.MEDIA_MID_QUERY}=") }
            ?.substringAfter("=")
            ?.takeIf { it.isNotEmpty() }
    }

    /** 占位 URI 携带的目标档位（仅手动选择时出现）；缺省表示使用当前全局音质偏好。 */
    fun extractMaxQualityOverride(uri: String): com.ianmusica.android.domain.AudioQuality? {
        if (!isPlaceholderUri(uri)) return null
        return uri.substringAfter("?", "")
            .split("&")
            .firstOrNull { it.startsWith("${PlaybackConstants.MAX_QUALITY_QUERY}=") }
            ?.substringAfter("=")
            ?.let { com.ianmusica.android.domain.AudioQuality.fromPrefKeyOrNull(it) }
    }

    /** 重载时仅增加媒体源版本，不把该版本混入歌曲缓存键或歌名。 */
    fun extractStreamRevision(uri: String): Long? {
        if (!isPlaceholderUri(uri)) return null
        return uri.substringAfter("?", "")
            .split("&")
            .firstOrNull { it.startsWith("${PlaybackConstants.STREAM_REVISION_QUERY}=") }
            ?.substringAfter("=")
            ?.toLongOrNull()
    }
}
