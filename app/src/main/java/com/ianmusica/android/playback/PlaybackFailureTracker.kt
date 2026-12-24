package com.ianmusica.android.playback

import javax.inject.Inject
import javax.inject.Singleton

/**
 * 播放失败的**有界重试 + 健康判定**跟踪器（对照 MeiloX 的 `PlaybackFailureTracker`）。
 *
 * 解决两个真实问题：
 *
 * 1. **无限跳歌**：旧实现只要「成功播放」就 `resetSkipCounter()`，但「成功播放」
 *    往往只是 `onIsPlayingChanged(true)` 触发了一次——某些坏流会先短暂 PLAYING
 *    再立刻失败，于是计数器永远清不掉，一首接一首地跳下去。
 * 2. **误判恢复**：切换歌曲、Seek、预加载都会触发状态回调，不能都当成「恢复健康」。
 *
 * 判定规则：
 * - 只有**同一首曲目**、**连续播放超过 [healthyPlaybackDurationMs]** 且进度在推进，
 *   才算真正恢复健康并清零计数；
 * - 失败就累加；达到 [maximumFailures] 视为「连这片区域的网络/解码都不可用」，
 *   应当停止而不是继续跳；
 * - 用户主动切歌（非自动跳过）时才无条件清零。
 *
 * 纯逻辑、无 Android 依赖，可直接单测。
 */
@Singleton
class PlaybackFailureTracker @Inject constructor() {

    /**
     * 主构造：便于单测直接指定阈值。
     *
     * Dagger 无法注入 `Int` / `Long` 这类基本类型，因此把可配置项做成
     * 可变属性，生产用默认值（由 [@Inject] 无参构造创建），测试直接赋值。
     */
    var maximumFailures: Int = DEFAULT_MAX_FAILURES
    var healthyPlaybackDurationMs: Long = DEFAULT_HEALTHY_DURATION_MS

    /** 测试用构造：显式指定阈值。 */
    internal constructor(maximumFailures: Int, healthyPlaybackDurationMs: Long) : this() {
        this.maximumFailures = maximumFailures
        this.healthyPlaybackDurationMs = healthyPlaybackDurationMs
    }

    companion object {
        const val DEFAULT_MAX_FAILURES = 5
        const val DEFAULT_HEALTHY_DURATION_MS = 2_000L
    }

    /** 连续失败次数（只读，供上层展示/断言）。 */
    var consecutiveFailures: Int = 0
        private set

    /** 当前正在判定健康的曲目。 */
    private var progressEntryId: String? = null
    private var progressStartedAtMs: Long = 0L
    private var previousPositionMs: Long = 0L

    /** 记录一次失败。返回 true 表示已达上限，调用方应停止播放。 */
    fun recordFailure(): Boolean {
        resetProgress()
        consecutiveFailures++
        return consecutiveFailures >= maximumFailures
    }

    /** 记录一次失败并返回当前计数，供有界恢复判断是否继续重试或切下一曲。 */
    fun recordFailureCount(): Int {
        recordFailure()
        return consecutiveFailures
    }

    /** 无条件清零（仅用于用户主动切歌 / 手动重试）。 */
    fun reset() {
        consecutiveFailures = 0
        resetProgress()
    }

    /** 曲目切换：自动跳过的场景不清零，其余（用户主动）清零。 */
    fun onMediaItemTransition(entryId: String?, isAutomaticSkip: Boolean) {
        resetProgress()
        if (!isAutomaticSkip) reset()
    }

    /** Seek 后重新计时，避免把「跳到中间立刻失败」算成健康播放。 */
    fun resetProgress() {
        progressEntryId = null
        progressStartedAtMs = 0L
        previousPositionMs = 0L
    }

    /**
     * 每次进度回调时喂入当前状态。
     *
     * @param entryId 当前曲目标识
     * @param positionMs 当前播放位置
     * @param realtimeMs 单调时间（`SystemClock.elapsedRealtime()`）
     * @param isPlaying 是否正在播放
     * @return true 表示刚刚「确认健康」并清空了失败计数
     */
    fun recordProgress(
        entryId: String?,
        positionMs: Long,
        realtimeMs: Long,
        isPlaying: Boolean,
    ): Boolean {
        if (!isPlaying || entryId == null || consecutiveFailures == 0) {
            if (!isPlaying) resetProgress()
            return false
        }
        if (progressEntryId != entryId || positionMs <= previousPositionMs) {
            // 换歌或进度回退（Seek）：重新开始计时
            progressEntryId = entryId
            progressStartedAtMs = realtimeMs
            previousPositionMs = positionMs
            return false
        }
        previousPositionMs = positionMs
        if (realtimeMs - progressStartedAtMs >= healthyPlaybackDurationMs) {
            reset()
            return true
        }
        return false
    }
}
