package com.ianmusica.android.data.repository

import com.ianmusica.android.data.AppPreferences
import com.ianmusica.android.data.local.MusicDao
import com.ianmusica.android.data.local.StreamUrlCache
import com.ianmusica.android.di.ApplicationScope
import com.ianmusica.android.domain.AudioQuality
import com.ianmusica.android.network.StreamProtocol
import com.ianmusica.android.network.StreamResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 流地址缓存仓库：从 Room 缓存读取流地址，缓存过期/缺失时网络获取并写入；
 * 同时维护 [currentActualQuality] 状态供 UI 读取实际命中的音质。
 */
@Singleton
class StreamUrlCacheRepository @Inject constructor(
    private val dao: MusicDao,
    private val streamProtocol: StreamProtocol,
    private val prefs: AppPreferences,
    @ApplicationScope private val scope: CoroutineScope
) {
    companion object {
        private const val STREAM_URL_CACHE_TTL_MS = 15 * 60 * 1000L
    }

    // 播放音质状态：由 getStreamUrl 在缓存命中/网络返回时写入，UI 层通过 currentActualQuality 读取。
    private val _currentActualQuality = MutableStateFlow(AudioQuality.LOSSLESS)
    val currentActualQuality: StateFlow<AudioQuality> = _currentActualQuality.asStateFlow()

    suspend fun getStreamUrl(songmid: String, mediaMid: String? = null): String? {
        val currentQuality = prefs.audioQualityStateFlow.value
        val effectiveMediaMid = mediaMid ?: songmid
        val cached = dao.getStreamUrlCache(songmid, effectiveMediaMid, currentQuality)
        var url: String? = null
        if (cached != null) {
            val ageMs = System.currentTimeMillis() - cached.fetchedAt
            if (ageMs < STREAM_URL_CACHE_TTL_MS) {
                url = cached.url
            }
        }

        if (url == null) {
            val result: StreamResult = streamProtocol.getStreamUrl(songmid, mediaMid)
            url = result.url
            _currentActualQuality.value = result.quality
            if (url != null) {
                dao.insertStreamUrl(
                    StreamUrlCache(
                        songmid = songmid,
                        mediaMid = effectiveMediaMid,
                        url = url,
                        quality = currentQuality,
                        fetchedAt = System.currentTimeMillis()
                    )
                )
            }
        } else {
            // 缓存命中：同步音质状态为当前目标音质（缓存按目标音质检索）
            _currentActualQuality.value = when (currentQuality) {
                "lossless" -> AudioQuality.LOSSLESS
                "high" -> AudioQuality.HIGH
                else -> AudioQuality.STANDARD
            }
        }

        // 异步清理过期缓存
        scope.launch { dao.clearExpiredStreamUrls(System.currentTimeMillis() - STREAM_URL_CACHE_TTL_MS) }

        return url
    }
}
