package com.ianmusica.android.utils

import java.time.Instant
import java.time.ZoneId
import java.util.Locale

object TimeUtils {
    /** 超过 7 天后切换为具体日历日期（同年显示月日，跨年补充年份）。 */
    const val RELATIVE_DAY_CUTOFF_SECONDS: Long = 7L * 86_400L

    private val ENGLISH_SHORT_MONTHS = arrayOf(
        "Jan", "Feb", "Mar", "Apr", "May", "Jun",
        "Jul", "Aug", "Sep", "Oct", "Nov", "Dec",
    )

    /**
     * 格式化秒数为 mm:ss 的字符串
     */
    fun formatInterval(intervalSeconds: Int): String {
        if (intervalSeconds < 0) return "00:00"
        val minutes = intervalSeconds / 60
        val seconds = intervalSeconds % 60
        return String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }

    /**
     * 格式化毫秒数为 mm:ss 的字符串
     */
    fun formatIntervalMs(intervalMs: Long): String {
        return formatInterval((intervalMs / 1000).toInt())
    }

    fun formatPlayCount(count: Int): String? {
        if (count <= 0) return null
        return when {
            count >= 100_000_000 -> "${(count / 10_000_000f).let { Math.round(it * 10) / 10f }}亿"
            count >= 10_000 -> "${(count / 1_000f).let { Math.round(it * 10) / 10f }}万"
            else -> count.toString()
        }
    }

    /**
     * 智能相对/日历时间：
     * - 7 天内：刚刚 / n 分钟前 / n 小时前 / n 天前（跨年但在 7 天内仍保持相对时间）；
     * - 超过 7 天且同年：[RelativeTime.SameYearDate]（如「11月23日」/「Nov 23」）；
     * - 超过 7 天且跨年：[RelativeTime.FullDate]（如「2024年8月15日」/「Aug 15, 2024」）；
     * - 未来时间（时钟回拨）安全钳制为 [RelativeTime.JustNow]。
     *
     * @param epochSeconds 目标时间的 Unix 秒
     * @param nowMillis    当前时间（毫秒），默认取系统时间，便于单测注入
     * @param zoneId       计算年/月/日边界的时区，默认系统时区，便于单测确定性校验
     */
    fun formatRelativeTime(
        epochSeconds: Long,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): RelativeTime {
        if (epochSeconds <= 0L) return RelativeTime.JustNow
        val diffSeconds = (nowMillis / 1000L) - epochSeconds
        return when {
            diffSeconds < 60L -> RelativeTime.JustNow
            diffSeconds < 3_600L -> RelativeTime.Minutes((diffSeconds / 60L).toInt())
            diffSeconds < 86_400L -> RelativeTime.Hours((diffSeconds / 3_600L).toInt())
            diffSeconds <= RELATIVE_DAY_CUTOFF_SECONDS -> RelativeTime.Days((diffSeconds / 86_400L).toInt())
            else -> {
                val targetDate = Instant.ofEpochSecond(epochSeconds).atZone(zoneId).toLocalDate()
                val nowDate = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
                if (targetDate.year == nowDate.year) {
                    RelativeTime.SameYearDate(month = targetDate.monthValue, day = targetDate.dayOfMonth)
                } else {
                    RelativeTime.FullDate(
                        year = targetDate.year,
                        month = targetDate.monthValue,
                        day = targetDate.dayOfMonth,
                    )
                }
            }
        }
    }

    /** 英文月份缩写（1..12 -> Jan..Dec），供非中文区域日期模板使用。 */
    fun shortEnglishMonth(month: Int): String =
        ENGLISH_SHORT_MONTHS.getOrElse(month - 1) { month.toString() }

    /** 相对/绝对时间的结构化结果，文案交给 UI 层用字符串资源渲染。 */
    sealed interface RelativeTime {
        data object JustNow : RelativeTime
        data class Minutes(val value: Int) : RelativeTime
        data class Hours(val value: Int) : RelativeTime
        data class Days(val value: Int) : RelativeTime
        data class SameYearDate(val month: Int, val day: Int) : RelativeTime
        data class FullDate(val year: Int, val month: Int, val day: Int) : RelativeTime
    }
}
