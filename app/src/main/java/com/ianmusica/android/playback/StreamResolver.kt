package com.ianmusica.android.playback

import com.ianmusica.android.data.repository.StreamUrlCacheRepository
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class StreamResolver @Inject constructor(
    private val streamUrlCacheRepository: StreamUrlCacheRepository
) {
    suspend fun resolve(songmid: String, mediaMid: String? = null): String? {
        return streamUrlCacheRepository.getStreamUrl(songmid, mediaMid)
    }

    fun isPlaceholderUri(uri: String): Boolean {
        return uri.startsWith(PlaybackConstants.PLACEHOLDER_URI_SCHEME)
    }

    fun extractSongmid(uri: String): String {
        return uri.substringAfterLast("/").substringBefore("?")
    }
}
