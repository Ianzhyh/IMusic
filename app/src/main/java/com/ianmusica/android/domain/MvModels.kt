package com.ianmusica.android.domain

/**
 * MV 摘要（列表项 / 关联 MV / 歌手作品）。
 *
 * 与 [Song] 的区别：MV 用 `vid` 而不是 `songmid` 定位播放地址，
 * 且没有音质概念（只有分辨率与编码格式）。
 */
data class MvPreview(
    /** 视频 VID，取播放地址的唯一键。 */
    val vid: String,
    val title: String,
    /** 主唱/上传者展示名（歌手名或 UP 主昵称）。 */
    val artist: String = "",
    val coverUrl: String = "",
    /** 时长（秒）。 */
    val durationSeconds: Int = 0,
    val playCount: Long = 0L,
    /** 发布时间，格式 `YYYY-MM-DD`；上游缺失时为空串。 */
    val publishDate: String = "",
    /** 关联歌曲的 songmid（部分 MV 由歌曲页推荐而来）。 */
    val relatedSongMid: String = "",
    /** 是否已收藏。 */
    val isFavorite: Boolean = false,
)

/** MV 详情（比 [MvPreview] 多出简介与上传者信息）。 */
data class MvDetail(
    val vid: String,
    val title: String,
    val artist: String = "",
    val coverUrl: String = "",
    val durationSeconds: Int = 0,
    val playCount: Long = 0L,
    val publishDate: String = "",
    val description: String = "",
    val uploaderNick: String = "",
    val uploaderAvatarUrl: String = "",
) {
    /** 转成列表项，便于统一渲染。 */
    fun toPreview(isFavorite: Boolean = false): MvPreview = MvPreview(
        vid = vid,
        title = title,
        artist = artist,
        coverUrl = coverUrl,
        durationSeconds = durationSeconds,
        playCount = playCount,
        publishDate = publishDate,
        isFavorite = isFavorite,
    )
}

/**
 * MV 播放地址集合。
 *
 * QQ 音乐对同一 MV 会按不同清晰度/编码返回多条地址，播放器按顺序尝试：
 * 前一条不可用（403/404/编码不支持）时自动降级到后一条。
 */
data class MvStreamUrls(
    val vid: String,
    /** 按优先级排序的播放地址（已按清晰度从高到低）。 */
    val urls: List<String> = emptyList(),
    /** 与 [urls] 一一对应的清晰度标签，例如 `"1080P"` / `"720P"`。 */
    val qualities: List<String> = emptyList(),
) {
    val isEmpty: Boolean get() = urls.isEmpty()

    /** 首选地址；无可用地址时为 null。 */
    val primaryUrl: String? get() = urls.firstOrNull { it.isNotBlank() }

    /** 与 [primaryUrl] 对应的清晰度标签。 */
    val primaryQuality: String get() {
        val index = urls.indexOfFirst { it.isNotBlank() }
        return if (index >= 0 && index < qualities.size) qualities[index] else ""
    }
}

/**
 * MV 列表的分类筛选维度。
 *
 * 取值与上游一致（见 `qqmusic_api/modules/mv.py::get_mv_list`）：
 * - [area]：15=全部 / 8=内地 / 5=港台 / 6=欧美 / 7=韩国 / 4=日本
 * - [version]：7=全部 / 8=MV / 13=现场 / 14=翻唱 / 15=舞蹈 / 16=影视 / 17=综艺 / 18=儿歌
 */
object MvFilter {
    const val AREA_ALL = 15
    const val AREA_MAINLAND = 8
    const val AREA_HK_TW = 5
    const val AREA_WEST = 6
    const val AREA_KOREA = 7
    const val AREA_JAPAN = 4

    const val VERSION_ALL = 7
    const val VERSION_MV = 8
    const val VERSION_LIVE = 13
    const val VERSION_COVER = 14
    const val VERSION_DANCE = 15
    const val VERSION_FILM = 16
    const val VERSION_VARIETY = 17
    const val VERSION_KIDS = 18

    const val ORDER_LATEST = 0
    const val ORDER_HOT = 1
    /** 本地 UI 模式码：当前账号云端收藏的 MV（`music.musicasset.MVFavRead.getMyFavMV_v2`）。 */
    const val ORDER_FAVORITES = 2
}

/**
 * MV 数据源。
 *
 * 分页语义与其它仓库一致：调用方传 `page`（从 1 开始），
 * 空列表 + [hasMore] = false 视为到底。
 */
interface MvRepository {
    /** 分类列表（按地区/类型/排序分页）。 */
    suspend fun getMvList(
        area: Int = MvFilter.AREA_ALL,
        version: Int = MvFilter.VERSION_ALL,
        order: Int = MvFilter.ORDER_LATEST,
        page: Int = 1,
        pageSize: Int = 20,
    ): List<MvPreview>

    /** 批量详情。 */
    suspend fun getMvDetail(vids: List<String>): List<MvDetail>

    /** 播放地址（含多清晰度降级链）。 */
    suspend fun getMvStreamUrls(vid: String): MvStreamUrls?

    /** 当前登录账号的云端收藏 MV 列表（`music.musicasset.MVFavRead.getMyFavMV_v2`）。 */
    suspend fun getFavoriteMvs(
        encryptUin: String,
        page: Int = 1,
        pageSize: Int = 20,
    ): List<MvPreview> = emptyList()
}
