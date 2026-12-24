package com.ianmusica.android.utils

import java.time.Duration
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * 圣诞限定特效的时间窗（按设备本地时区计算，不持久化任何开关）：
 * 每年 12 月 24 日 00:00:00（含）至 12 月 26 日 00:00:00（不含）。
 * 窗口内自动飘雪并解锁圣诞惊喜；窗口结束即自动消失，无需手动清理。
 */
internal object ChristmasEasterEgg {
    private const val MONTH = 12
    private const val START_DAY = 24
    private const val END_DAY = 26

    /** 每次打开应用只飘一轮的开场雪时长（秒），45 秒后自动淡出停止，绝不整日循环。 */
    const val SNOW_BURST_SECONDS = 45f
    const val SNOW_FADE_IN_SECONDS = 0.55f
    const val SNOW_FADE_OUT_SECONDS = 1.6f

    /** 开场雪的淡入/保持/淡出音量包络（0..1）：两端为 0（自动退场），中段为 1。 */
    fun snowBurstAlpha(elapsedSeconds: Float): Float {
        if (elapsedSeconds <= 0f || elapsedSeconds >= SNOW_BURST_SECONDS) return 0f
        val fadeIn = (elapsedSeconds / SNOW_FADE_IN_SECONDS).coerceIn(0f, 1f)
        val fadeOut = ((SNOW_BURST_SECONDS - elapsedSeconds) / SNOW_FADE_OUT_SECONDS).coerceIn(0f, 1f)
        return minOf(smoothstep(fadeIn), smoothstep(fadeOut))
    }

    private fun smoothstep(value: Float): Float = value * value * (3f - 2f * value)

    fun isActive(now: ZonedDateTime): Boolean =
        !now.isBefore(windowStart(now.year, now.zone)) && now.isBefore(windowEndExclusive(now.year, now.zone))

    /** 下一次状态切换时刻：窗口前 → 本次开场；窗口内 → 本次结束；窗口后 → 次年开场。 */
    fun nextBoundary(now: ZonedDateTime): ZonedDateTime {
        val start = windowStart(now.year, now.zone)
        val end = windowEndExclusive(now.year, now.zone)
        return when {
            now.isBefore(start) -> start
            now.isBefore(end) -> end
            else -> windowStart(now.year + 1, now.zone)
        }
    }

    /** 距离下一次状态切换的毫秒数（至少 1ms，避免提前进入忙等）。 */
    fun millisUntilBoundary(now: ZonedDateTime): Long =
        Duration.between(now, nextBoundary(now)).toMillis().coerceAtLeast(1L)

    private fun windowStart(year: Int, zone: ZoneId): ZonedDateTime =
        ZonedDateTime.of(year, MONTH, START_DAY, 0, 0, 0, 0, zone)

    private fun windowEndExclusive(year: Int, zone: ZoneId): ZonedDateTime =
        ZonedDateTime.of(year, MONTH, END_DAY, 0, 0, 0, 0, zone)
}
