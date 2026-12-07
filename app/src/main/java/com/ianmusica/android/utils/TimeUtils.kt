package com.ianmusica.android.utils

object TimeUtils {
    /**
     * 格式化秒数为 mm:ss 的字符串
     */
    fun formatInterval(intervalSeconds: Int): String {
        if (intervalSeconds < 0) return "00:00"
        val minutes = intervalSeconds / 60
        val seconds = intervalSeconds % 60
        return String.format("%02d:%02d", minutes, seconds)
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
     * 相对时间（对齐桌面端评论/历史的 刚刚 / n 分钟前 / n 小时前 / n 天前）。
     *
     * @param epochSeconds 目标时间的 Unix 秒
     * @param nowMillis    当前时间（毫秒），默认取系统时间，便于单测注入
     * @return 相对时间文案；未来时间按「刚刚」处理
     */
    fun formatRelativeTime(
        epochSeconds: Long,
        nowMillis: Long = System.currentTimeMillis()
    ): RelativeTime {
        val diffSeconds = (nowMillis / 1000) - epochSeconds
        return when {
            diffSeconds < 60 -> RelativeTime.JustNow
            diffSeconds < 3600 -> RelativeTime.Minutes((diffSeconds / 60).toInt())
            diffSeconds < 86_400 -> RelativeTime.Hours((diffSeconds / 3600).toInt())
            else -> RelativeTime.Days((diffSeconds / 86_400).toInt())
        }
    }

    /** 相对时间的结构化结果，文案交给 UI 层用字符串资源渲染。 */
    sealed interface RelativeTime {
        data object JustNow : RelativeTime
        data class Minutes(val value: Int) : RelativeTime
        data class Hours(val value: Int) : RelativeTime
        data class Days(val value: Int) : RelativeTime
    }
}
