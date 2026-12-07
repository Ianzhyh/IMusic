package com.ianmusica.android.utils

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 相对时间：评论面板与历史页共用。
 * 边界值是这段逻辑唯一的风险点（59s / 60s、59min / 60min、23h / 24h）。
 */
class TimeUtilsRelativeTimeTest {

    private val now = 1_700_000_000_000L // 固定「现在」，避免依赖真实时间

    private fun at(secondsAgo: Long) =
        TimeUtils.formatRelativeTime(now / 1000 - secondsAgo, now)

    @Test
    fun `一分钟内显示刚刚`() {
        assertEquals(TimeUtils.RelativeTime.JustNow, at(0))
        assertEquals(TimeUtils.RelativeTime.JustNow, at(59))
    }

    @Test
    fun `满一分钟进入分钟档`() {
        assertEquals(TimeUtils.RelativeTime.Minutes(1), at(60))
        assertEquals(TimeUtils.RelativeTime.Minutes(59), at(59 * 60))
    }

    @Test
    fun `满一小时进入小时档`() {
        assertEquals(TimeUtils.RelativeTime.Hours(1), at(3600))
        assertEquals(TimeUtils.RelativeTime.Hours(23), at(23 * 3600))
    }

    @Test
    fun `满一天进入天档`() {
        assertEquals(TimeUtils.RelativeTime.Days(1), at(86_400))
        assertEquals(TimeUtils.RelativeTime.Days(10), at(10 * 86_400L))
    }

    @Test
    fun `未来时间按刚刚处理而不是负数`() {
        val future = now / 1000 + 500
        assertEquals(TimeUtils.RelativeTime.JustNow, TimeUtils.formatRelativeTime(future, now))
    }
}
