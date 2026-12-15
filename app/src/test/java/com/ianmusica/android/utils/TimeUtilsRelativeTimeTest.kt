package com.ianmusica.android.utils

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * 评论/历史时间格式化边界单测：
 * - 7 天内相对时间（59s/60s、59min/60min、23h/24h、7天整）
 * - 超过 7 天且同年 → SameYearDate(month, day)
 * - 超过 7 天且跨年 → FullDate(year, month, day)
 * - 跨年但在 7 天内仍保持相对时间（如 1 月 2 日看 12 月 30 日 = 3 天前）
 * - 未来时间/非法时间戳安全兜底 JustNow
 */
class TimeUtilsRelativeTimeTest {

    private val zone = ZoneId.of("Asia/Shanghai")
    private val nowDateTime = ZonedDateTime.of(2026, 12, 14, 20, 0, 0, 0, zone)
    private val now = nowDateTime.toInstant().toEpochMilli()

    private fun at(secondsAgo: Long) =
        TimeUtils.formatRelativeTime(now / 1000L - secondsAgo, now, zone)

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
    fun `七天内进入天档`() {
        assertEquals(TimeUtils.RelativeTime.Days(1), at(86_400))
        assertEquals(TimeUtils.RelativeTime.Days(6), at(6 * 86_400L))
        assertEquals(TimeUtils.RelativeTime.Days(7), at(7 * 86_400L))
    }

    @Test
    fun `超过七天且同年显示月日`() {
        val nov23 = ZonedDateTime.of(2026, 11, 23, 12, 30, 0, 0, zone).toEpochSecond()
        assertEquals(
            TimeUtils.RelativeTime.SameYearDate(month = 11, day = 23),
            TimeUtils.formatRelativeTime(nov23, now, zone),
        )
        // 刚满 7 天 + 1 秒即进入同年日期档
        val justOverSevenDays = now / 1000L - (7L * 86_400L + 1L)
        assertEquals(
            TimeUtils.RelativeTime.SameYearDate(month = 12, day = 7),
            TimeUtils.formatRelativeTime(justOverSevenDays, now, zone),
        )
    }

    @Test
    fun `超过七天且跨年显示完整年月日`() {
        val pastYear = ZonedDateTime.of(2024, 8, 15, 9, 0, 0, 0, zone).toEpochSecond()
        assertEquals(
            TimeUtils.RelativeTime.FullDate(year = 2024, month = 8, day = 15),
            TimeUtils.formatRelativeTime(pastYear, now, zone),
        )
    }

    @Test
    fun `跨年但在七天内保持相对天数`() {
        val jan2 = ZonedDateTime.of(2027, 1, 2, 10, 0, 0, 0, zone).toInstant().toEpochMilli()
        val dec30 = ZonedDateTime.of(2026, 12, 30, 10, 0, 0, 0, zone).toEpochSecond()
        assertEquals(
            TimeUtils.RelativeTime.Days(3),
            TimeUtils.formatRelativeTime(dec30, jan2, zone),
        )
    }

    @Test
    fun `未来时间按刚刚处理而不是负数`() {
        val future = now / 1000L + 500
        assertEquals(TimeUtils.RelativeTime.JustNow, TimeUtils.formatRelativeTime(future, now, zone))
    }
}
