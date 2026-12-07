package com.ianmusica.android.playback

import com.ianmusica.android.domain.Song
import kotlin.random.Random

/**
 * 相似歌曲电台的选曲逻辑，对齐桌面端 `pickRadioSong`。
 *
 * 抽成纯函数是为了可测：随机 + 排除集是这段逻辑里唯一有分支风险的地方。
 */
internal object RadioPicker {

    /**
     * 从 [pool] 中随机挑一首，排除当前曲 [currentSongmid] 与最近播过的 [recent]。
     *
     * @return 候选全部被排除时返回 null（调用方应停止续播而不是重播当前曲）
     */
    fun pick(
        pool: List<Song>,
        currentSongmid: String,
        recent: Collection<String>,
        random: Random = Random.Default
    ): Song? {
        if (pool.isEmpty()) return null
        val excluded = recent.toSet() + currentSongmid
        val candidates = pool.filter { it.id.isNotEmpty() && it.id !in excluded }
        if (candidates.isEmpty()) return null
        return candidates[random.nextInt(candidates.size)]
    }
}
