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
}
