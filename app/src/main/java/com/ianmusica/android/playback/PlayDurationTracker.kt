package com.ianmusica.android.playback

import android.util.Log
import com.ianmusica.android.di.ApplicationScope
import com.ianmusica.android.network.AndroidSessionProvider
import com.ianmusica.android.network.PlayDurationReporter
import com.ianmusica.android.network.QQMusicJsonParser
import com.ianmusica.android.network.StreamProtocol
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 听歌流水上报调度器。
 *
 * QQ 音乐只统计它自己客户端的播放（实测 `todayLT` 恒为 0），第三方客户端必须主动上报。
 * 这里在**切歌 / 播完 / 停止**时把上一首的实际收听时长提交到 `imusic_tj` 网关。
 *
 * 计时口径：**暂停、缓冲与拖动不计入**，仅在真实处于播放态（`isPlaying == true`）时累计。
 * - 切歌开始时不假定正在播放（由 `isPlaying` 决定是否起段），并在 `STATE_READY` 时更新真实曲长
 * - 暂停时把已播时长累加进 [accumulatedMs] 并清空当前段
 * - 恢复时重新起段
 * - 结束时用「累加值 + 当前段」上报
 */
@Singleton
class PlayDurationTracker @Inject constructor(
    private val reporter: PlayDurationReporter,
    private val streamProtocol: StreamProtocol,
    private val jsonParser: QQMusicJsonParser,
    private val sessionProvider: AndroidSessionProvider,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private companion object {
        const val TAG = "PlayDurationTracker"
        /** 低于该时长不上报：切歌过快 / 误触没有统计意义。 */
        const val MIN_REPORT_SECONDS = 5
    }

    private data class Session(
        val songmid: String,
        val songId: Long,
        var audioTimeMs: Long,
        val singerId: Long,
        val coSinger: String,
        /** 已结算的播放时长（暂停前各段之和）。 */
        var accumulatedMs: Long = 0L,
        /** 当前连续播放段的起点；暂停或缓冲未播时为 0。 */
        var segmentStartMs: Long = 0L,
    )

    @Volatile
    private var session: Session? = null

    /** 开始（或切换到）一首新歌。上报上一首的收听时长。 */
    @Synchronized
    fun start(
        songmid: String,
        audioTimeMs: Long,
        singerId: Long = 0L,
        coSinger: String = "",
        isPlaying: Boolean = false,
    ) {
        finish()
        if (songmid.isBlank()) return
        val songId = jsonParser.getCachedSongId(songmid)?.toLong() ?: 0L
        session = Session(
            songmid = songmid,
            songId = songId,
            audioTimeMs = audioTimeMs.coerceAtLeast(0L),
            singerId = singerId,
            coSinger = coSinger,
            segmentStartMs = if (isPlaying) System.currentTimeMillis() else 0L,
        )
    }

    /** 播放器进入 STATE_READY 后回填真实的曲目总时长（避免沿用上一首的 durationMs）。 */
    @Synchronized
    fun updateAudioTime(audioTimeMs: Long) {
        val current = session ?: return
        if (audioTimeMs > 0L) {
            current.audioTimeMs = audioTimeMs
        }
    }

    /** 暂停：结算当前段，停止计时。 */
    @Synchronized
    fun pause() {
        val current = session ?: return
        if (current.segmentStartMs > 0L) {
            current.accumulatedMs += (System.currentTimeMillis() - current.segmentStartMs).coerceAtLeast(0L)
            current.segmentStartMs = 0L
        }
    }

    /** 恢复播放：重新起段。 */
    @Synchronized
    fun resume() {
        val current = session ?: return
        if (current.segmentStartMs == 0L) current.segmentStartMs = System.currentTimeMillis()
    }

    /** 结束当前曲目并上报。 */
    @Synchronized
    fun finish() {
        val current = session ?: return
        session = null
        val playedMs = current.accumulatedMs + if (current.segmentStartMs > 0L) {
            (System.currentTimeMillis() - current.segmentStartMs).coerceAtLeast(0L)
        } else {
            0L
        }
        val playSeconds = (playedMs / 1000L).toInt()
        if (playSeconds < MIN_REPORT_SECONDS) {
            Log.i(TAG, "skip ${current.songmid}: played ${playSeconds}s < $MIN_REPORT_SECONDS s")
            return
        }
        val audioTimeSnapshot = current.audioTimeMs
        // 独立协程发出上报，避免快速切歌时取消上一首的在途上报；
        // 且在短暂延迟后二次回查 songId，解决首播曲目 start() 时 StreamProtocol 尚未写入缓存的问题。
        scope.launch {
            delay(300)
            val resolvedSongId = current.songId.takeIf { it > 0L }
                ?: jsonParser.getCachedSongId(current.songmid)?.toLong()
                ?: 0L
            val vkey = streamProtocol.cachedVkey(current.songmid)
            // uid 来自官方匿名会话：上报网关用它关联本次播放，缺它会变成无归属流水。
            val sessionUid = try {
                sessionProvider.ensure()?.uid.orEmpty()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                ""
            }
            val ok = reporter.report(
                songmid = current.songmid,
                songId = resolvedSongId,
                audioTimeMs = audioTimeSnapshot,
                playSeconds = playSeconds,
                vkey = vkey,
                singerId = current.singerId,
                coSinger = current.coSinger,
                uid = sessionUid,
            )
            Log.i(
                TAG,
                "reported ${current.songmid} ${playSeconds}s ok=$ok " +
                    "songId=$resolvedSongId vkeyBlank=${vkey.isBlank()} uidBlank=${sessionUid.isBlank()}",
            )
        }
    }
}
