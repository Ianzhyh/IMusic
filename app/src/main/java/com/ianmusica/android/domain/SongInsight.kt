package com.ianmusica.android.domain

/** 歌曲制作人署名（一个职责对应一行，如「作词：林怡凤」）。 */
data class ProducerCredit(
    val role: String,
    val names: String,
)

/**
 * 单曲的扩展资料，全部按需加载（打开「歌曲信息 / 关联」抽屉时才请求）：
 * - 收藏数、制作人、歌曲标签来自 QQ 音乐 `TrackRelationServer` / `KolWorksTag` / `SongFavRead`；
 * - 相似歌曲、其他版本、相关歌单对应 QQ 音乐详情页的三块内容。
 */
data class SongInsight(
    val songmid: String = "",
    val favCountText: String = "",
    val labels: List<String> = emptyList(),
    val producers: List<ProducerCredit> = emptyList(),
    val similar: List<Song> = emptyList(),
    val otherVersions: List<Song> = emptyList(),
    val relatedPlaylists: List<PlaylistPreview> = emptyList(),
    val relatedMvs: List<MvPreview> = emptyList(),
)

interface SongInsightRepository {
    /** 一次请求拿齐 [SongInsight]；任一子接口失败只丢该部分，不影响其余。 */
    suspend fun getInsight(songmid: String): SongInsight
}
