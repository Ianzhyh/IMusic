package com.ianmusica.android.data.repository

import com.ianmusica.android.data.AppPreferences
import com.ianmusica.android.data.local.MusicDao
import com.ianmusica.android.data.local.StreamUrlCache
import com.ianmusica.android.di.ApplicationScope
import com.ianmusica.android.domain.AudioQuality
import com.ianmusica.android.network.StreamProtocol
import com.ianmusica.android.network.StreamResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 流地址缓存仓库：从 Room 缓存读取流地址，缓存过期/缺失时网络获取并写入；
 * 按曲目 `songmid` 记录从真实流地址前缀反推的实际命中音质，避免下一首预缓冲或缓存命中覆盖错乱。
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

    // 最近一次解析的音质与按 songmid 精确索引的真实音质
    private val _currentActualQuality = MutableStateFlow(AudioQuality.LOSSLESS)
    val currentActualQuality: StateFlow<AudioQuality> = _currentActualQuality.asStateFlow()

    private val actualQualityBySongmid = ConcurrentHashMap<String, AudioQuality>()
    private val _qualityUpdates = MutableSharedFlow<Pair<String, AudioQuality>>(extraBufferCapacity = 16)
    val qualityUpdates: SharedFlow<Pair<String, AudioQuality>> = _qualityUpdates.asSharedFlow()

    /** songmid → 这首歌实际支持的档位（由上游文件尺寸推导）。 */
    private val availableQualitiesBySongmid = ConcurrentHashMap<String, List<AudioQuality>>()
    private val _availableQualityUpdates =
        MutableSharedFlow<Pair<String, List<AudioQuality>>>(extraBufferCapacity = 16)

    fun getActualQuality(songmid: String): AudioQuality? = actualQualityBySongmid[songmid]

    /**
     * 每首歌实际支持的音质（来自上游 `file.size_*`）。
     *
     * UI 的音质菜单按此过滤：用户选了全景声，但这首歌只有 128k 时，
     * 菜单里只应出现这首歌真的能放的档位。
     * 未取过流的歌没有记录 → 返回 null，UI 按「信息未知」处理（显示全部档位）。
     */
    fun getAvailableQualities(songmid: String): List<AudioQuality>? = availableQualitiesBySongmid[songmid]

    /** 可用音质变化的通知流（songmid → 档位列表），供 UI 就地刷新菜单。 */
    val availableQualityUpdates: SharedFlow<Pair<String, List<AudioQuality>>> =
        _availableQualityUpdates.asSharedFlow()

    /** 播放失败或音质降级前清除该曲目的流地址缓存，避免重试命中同一条坏链接。 */
    suspend fun invalidateCache(songmid: String) {
        if (songmid.isBlank()) return
        actualQualityBySongmid.remove(songmid)
        availableQualitiesBySongmid.remove(songmid)
        runCatching { dao.deleteStreamUrlCacheForSong(songmid) }
    }

    suspend fun getStreamUrl(
        songmid: String,
        mediaMid: String? = null,
        maxQualityOverride: AudioQuality? = null,
        bypassCache: Boolean = false,
    ): String? {
        val cacheQualityKey = maxQualityOverride?.prefKey ?: prefs.audioQualityStateFlow.value
        val effectiveMediaMid = mediaMid ?: songmid
        var url: String? = null
        if (!bypassCache && maxQualityOverride == null) {
            val cached = dao.getStreamUrlCache(songmid, effectiveMediaMid, cacheQualityKey)
            if (cached != null) {
                val ageMs = System.currentTimeMillis() - cached.fetchedAt
                if (ageMs < STREAM_URL_CACHE_TTL_MS) {
                    url = cached.url
                }
            }
        }

        if (url == null) {
            val result: StreamResult = streamProtocol.getStreamUrl(
                songmid = songmid,
                mediaMid = mediaMid,
                maxQualityOverride = maxQualityOverride,
            )
            url = result.url
            val actualQuality = AudioQuality.fromStreamUrl(url) ?: result.quality
            actualQualityBySongmid[songmid] = actualQuality
            _currentActualQuality.value = actualQuality
            _qualityUpdates.tryEmit(songmid to actualQuality)
            // 记录这首歌实际支持的档位：菜单据此过滤，避免列出放不出来的音质。
            availableQualitiesBySongmid[songmid] = result.availableQualities
            _availableQualityUpdates.tryEmit(songmid to result.availableQualities)
            if (url != null) {
                val now = System.currentTimeMillis()
                dao.insertStreamUrl(
                    StreamUrlCache(
                        songmid = songmid,
                        mediaMid = effectiveMediaMid,
                        url = url,
                        quality = actualQuality.prefKey,
                        fetchedAt = now
                    )
                )
                // 当用户偏好高于本曲最高可用档（例如偏好 master 但本曲最高 lossless）时，
                // 同步写入一条请求偏好键索引，避免每次重播 100% 穿透缓存重发 3 次网络请求；
                // 命中后仍由 AudioQuality.fromStreamUrl(url) 还原真实音质铭牌，绝不误标高档位。
                if (maxQualityOverride == null && cacheQualityKey != actualQuality.prefKey) {
                    dao.insertStreamUrl(
                        StreamUrlCache(
                            songmid = songmid,
                            mediaMid = effectiveMediaMid,
                            url = url,
                            quality = cacheQualityKey,
                            fetchedAt = now
                        )
                    )
                }
            }
        } else {
            // 缓存命中：优先从缓存流地址文件名前缀解析真实落盘音质，再回退到 prefKey 映射
            val actualQuality = AudioQuality.fromStreamUrl(url) ?: AudioQuality.fromPrefKey(cacheQualityKey)
            actualQualityBySongmid[songmid] = actualQuality
            _currentActualQuality.value = actualQuality
            _qualityUpdates.tryEmit(songmid to actualQuality)
        }

        // 异步清理过期缓存
        scope.launch { dao.clearExpiredStreamUrls(System.currentTimeMillis() - STREAM_URL_CACHE_TTL_MS) }

        return url
    }
}
