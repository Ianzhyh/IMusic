package com.ianmusica.android.playback

import android.os.Bundle
import com.ianmusica.android.domain.LyricLine

/**
 * vivo 原子岛 / 锁屏音乐卡片（系统应用 `com.vivo.musicwidgetmix`）的私有协议。
 *
 * vivo 只对自己名单里的音乐 App 开放完整卡片能力；名单外的 App 要上岛，需要两条：
 * 1. 媒体服务在清单里声明 [SERVICE_ACTION]（卡片开机时扫描一次）；
 * 2. 会话元数据里带 [KEY_SUPPORT_EVENT] 能力位，否则卡片会把所有功能关掉。
 * 歌词不走元数据，走会话 extras，且 key 里 vivo 自己把 media 拼成了 `meida`，必须照抄。
 *
 * 红心、循环模式、三类列表（待播/收藏/下载）暂未声明：Media3 没有直接改平台元数据的接口，
 * 这几项需要额外重建当前 MediaItem，等岛确认能亮之后再单独做。
 */
object VivoMusicCardProtocol {

    /** 卡片用来发现 App 的媒体浏览服务动作。 */
    const val SERVICE_ACTION = "com.vivo.musicwidgetmix.support.service"

    /** 能力位掩码，卡片不带它就会禁用一切功能。 */
    const val KEY_SUPPORT_EVENT = "vivomusicmix.media.metadata.support_event"

    private const val EVENT_PLAY_CONTROL = 1L
    private const val EVENT_MUSIC_INFO = 1L shl 1
    private const val EVENT_MUSIC_IMAGE = 1L shl 2
    private const val EVENT_MUSIC_LRC = 1L shl 3
    private const val EVENT_SEEK_POSITION = 1L shl 4

    /** 当前声明支持的能力：播放控制、歌曲信息、封面、歌词、进度拖动。 */
    const val SUPPORT_EVENT: Long =
        EVENT_PLAY_CONTROL or EVENT_MUSIC_INFO or EVENT_MUSIC_IMAGE or
            EVENT_MUSIC_LRC or EVENT_SEEK_POSITION

    // 卡片读取歌词的会话 extras，拼写沿用卡片本身（meida / meidia）。
    private const val EXTRA_ACTION = "vivomusicmix.meida.extra.key.action"
    private const val EXTRA_ACTION_LYRICS_CHANGED = "vivomusicmix.extra.lrc_change"
    private const val EXTRA_MEDIA_ID = "vivomusicmix.extra.key.meidia_id"
    private const val EXTRA_LYRICS = "vivomusicmix.extra.key.lyric"

    /** 写进 [androidx.media3.common.MediaMetadata.Builder.setExtras] 的元数据扩展。 */
    fun metadataExtras(): Bundle = Bundle().apply {
        putLong(KEY_SUPPORT_EVENT, SUPPORT_EVENT)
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
