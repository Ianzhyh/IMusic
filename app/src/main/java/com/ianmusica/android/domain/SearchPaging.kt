package com.ianmusica.android.domain

import androidx.compose.runtime.Immutable

/**
 * 类型搜索（`music.search.SearchCgiService.DoSearchForQQMusicMobile`）的分页结果信封。
 *
 * 老接口 `search_for_qq_cp` 没有页码语义（`n` 写死、`p` 不生效），
 * 所以单曲/专辑/歌手三个老方法只返回 `List`。CGI 类型搜索的服务端报文里
 * `meta` 直接给出 `searchid`（会话 ID）与 `nextpage`（下一页页码，`-1` 表示到底），
 * 调用方要能**连续翻页**就必须拿到这两个值，因此这里用信封把「条目 + 游标」一起回传。
 *
 * @param items 当前页条目
 * @param page 本次请求的页码（从 1 开始），回传给调用方便于做「第 N 页」展示
 * @param searchId 本次搜索会话 ID，下一页请求原样回传即可命中同一会话
 * @param nextPage 下一页页码；`-1`（或缺省）表示没有下一页
 * @param total 服务端给出该类型的结果总数（`meta.sum`），缺失时为 0
 */
data class SearchPage<T : Any>(
    val items: List<T> = emptyList(),
    val page: Int = 1,
    val searchId: String = "",
    val nextPage: Int = -1,
    val total: Int = 0,
) {
    /** 是否还有下一页。服务端用 `nextpage == -1` 表达「已经到底」。 */
    val hasNext: Boolean get() = nextPage > 0
}

/**
 * 用户搜索结果条目（`search_type=8` 的 `body.item_user[]`）。
 *
 * 不复用 [ArtistPreview] 的原因：用户桶的字段是 `uin`/`enc_uin`/`nick`/`head_url`/`fans_num`，
 * 与歌手桶的 `singerMID`/`singerName`/`singerPic` 完全不同源，硬塞进 [ArtistPreview]
 * 会让「歌手 mid」这个语义被用户 uin 污染（歌手页跳转会打到错误路由）。
 * 需要复用歌手卡片渲染时用 [toArtistPreview] 显式转换。
 *
 * @param id 用户标识：优先 `uin`，缺省回退 `enc_uin`
 * @param name 昵称
 * @param coverUrl 头像（已按 500 挡高清化）
 * @param fansCount 粉丝数
 * @param signature 个性签名/简介
 */
@Immutable
data class SearchUserPreview(
    val id: String,
    val name: String,
    val coverUrl: String = "",
    val fansCount: Long = 0L,
    val signature: String = "",
) {
    /** 转成歌手卡片模型（用户头像 + 昵称 → 卡片），供现有列表组件渲染。 */
    fun toArtistPreview(): ArtistPreview = ArtistPreview(
        id = id,
        name = name,
        coverUrl = coverUrl,
    )
}

/**
 * 歌词搜索结果条目（`search_type=7` 的 `body.item_song[]`）：
 * 保留真实可播 [Song] 及命中的歌词摘要片段 [lyricSnippet]，点击可直接起播对应歌曲。
 */
@Immutable
data class LyricSearchMatch(
    val song: Song,
    val lyricSnippet: String = "",
)
