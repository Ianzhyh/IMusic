package com.ianmusica.android.playback

import android.os.Bundle
import com.ianmusica.android.domain.LyricLine

/**
 * vivo 锁屏卡片能力位。
 *
 * 位定义来自 LastWave `OriginOsMusicCard`（真机验证）：bit5 是自定义配色，
 * bit6 红心、bit7 循环模式、bit8~10 三类列表（需要 MediaBrowser，本项目未实现）。
 */
enum class VivoCapability(val bit: Long) {
    PLAY_CONTROL(1L),
    MUSIC_INFO(1L shl 1),
    MUSIC_IMAGE(1L shl 2),
    MUSIC_LRC(1L shl 3),
    SEEK_POSITION(1L shl 4),
    CUSTOM_COLOR(1L shl 5),
    FAVORITE(1L shl 6),
    LOOP_MODE(1L shl 7),
    LIST_CURRENT(1L shl 8),
    LIST_FAVORITE(1L shl 9),
    LIST_LOCAL(1L shl 10),
}

/**
 * vivo 原子岛 / 锁屏音乐卡片（系统应用 `com.vivo.musicwidgetmix`）的私有协议。
 *
 * vivo 只对自己名单里的音乐 App 开放完整卡片能力；名单外的 App 要上岛，需要两条：
 * 1. 媒体服务在清单里声明 [SERVICE_ACTION]（卡片开机时扫描一次）；
 * 2. 会话元数据里带 [KEY_SUPPORT_EVENT] 能力位，否则卡片会把所有功能关掉。
 * 歌词不走元数据，走会话 extras，且 key 里 vivo 自己把 media 拼成了 `meida`，必须照抄。
 *
 * 红心、循环模式、三类列表暂未声明：声明了但点击无响应比不声明更糟，
 * 等这些能力真正实现后再逐位加进 [IMPLEMENTED]。
 */
object VivoMusicCardProtocol {

    /** 卡片用来发现 App 的媒体浏览服务动作。 */
    const val SERVICE_ACTION = "com.vivo.musicwidgetmix.support.service"

    /** 能力位掩码，卡片不带它就会禁用一切功能。 */
    const val KEY_SUPPORT_EVENT = "vivomusicmix.media.metadata.support_event"

    /**
     * 真正实现了的能力集合。规则：**宁可少声明，不可多声明**——
     * 多声明会让卡片出现点了没反应的按钮或空白列表。
     */
    private val IMPLEMENTED: Set<VivoCapability> = setOf(
        VivoCapability.PLAY_CONTROL,
        VivoCapability.MUSIC_INFO,
        VivoCapability.MUSIC_IMAGE,
        VivoCapability.MUSIC_LRC,
        VivoCapability.SEEK_POSITION,
        VivoCapability.FAVORITE,
        VivoCapability.LOOP_MODE,
    )

    /** 当前声明支持的能力：播放控制、歌曲信息、封面、歌词、进度拖动、红心、循环模式。 */
    const val SUPPORT_EVENT: Long = 31L or (1L shl 6) or (1L shl 7)

    /** 供单测校验 [SUPPORT_EVENT] 与 [IMPLEMENTED] 保持一致。 */
    fun computedSupportEvent(): Long = IMPLEMENTED.fold(0L) { acc, capability -> acc or capability.bit }

    /** 循环模式：列表循环 / 单曲循环 / 随机播放，取自卡片自己的枚举。 */
    const val LOOP_MODE_LIST = 1
    const val LOOP_MODE_SINGLE = 2
    const val LOOP_MODE_RANDOM = 3

    /** 卡片读当前循环模式用的元数据键；它发切换指令时把新值放进同名 extra。 */
    const val KEY_LOOP_MODE = "vivomusicmix.media.metadata.LOOP_MODE"

    /** 卡片切换循环模式时发的自定义动作。 */
    const val ACTION_PLAY_MODE = "vivomusicmix.media.action.PLAY_MODE"

    /**
     * 播放器重复 / 随机模式换算成卡片循环模式。
     * 随机优先（随机 + 单曲循环在卡片里没有对应档位，随机更接近用户预期）。
     */
    fun loopModeOf(repeatModeOne: Boolean, shuffleEnabled: Boolean): Int = when {
        shuffleEnabled -> LOOP_MODE_RANDOM
        repeatModeOne -> LOOP_MODE_SINGLE
        else -> LOOP_MODE_LIST
    }

    // 卡片读取歌词的会话 extras，拼写沿用卡片本身（meida / meidia）。
    private const val EXTRA_ACTION = "vivomusicmix.meida.extra.key.action"
    private const val EXTRA_ACTION_LYRICS_CHANGED = "vivomusicmix.extra.lrc_change"
    private const val EXTRA_MEDIA_ID = "vivomusicmix.extra.key.meidia_id"
    private const val EXTRA_LYRICS = "vivomusicmix.extra.key.lyric"

    /** 写进 [androidx.media3.common.MediaMetadata.Builder.setExtras] 的元数据扩展。 */
    fun metadataExtras(loopMode: Int? = null): Bundle = Bundle().apply {
        putLong(KEY_SUPPORT_EVENT, SUPPORT_EVENT)
        if (loopMode != null) {
            putLong(KEY_LOOP_MODE, loopMode.toLong())
        }
    }

    /**
     * 写进会话 extras 的歌词负载。
     *
     * @param mediaId 必须与元数据里的媒体 id 一致，卡片会用它核对歌词属于哪首歌。
     */
    fun lyricsExtras(mediaId: String, lyrics: List<LyricLine>): Bundle = Bundle().apply {
        putString(EXTRA_ACTION, EXTRA_ACTION_LYRICS_CHANGED)
        putString(EXTRA_MEDIA_ID, mediaId)
        putString(EXTRA_LYRICS, toLrc(lyrics))
    }

    /** 把结构化歌词序列化成卡片认的 LRC（分钟固定两位）。 */
    fun toLrc(lyrics: List<LyricLine>): String = buildString {
        lyrics.forEach { line ->
            val timeMs = line.timeMs.coerceAtLeast(0L)
            append('[')
            append((timeMs / 60_000L).toString().padStart(2, '0'))
            append(':')
            append((timeMs % 60_000L / 1000L).toString().padStart(2, '0'))
            append('.')
            append((timeMs % 1000L / 10L).toString().padStart(2, '0'))
            append(']')
            append(line.text.replace('\n', ' '))
            append('\n')
        }
    }
}
