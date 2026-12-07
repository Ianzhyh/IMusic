package com.ianmusica.android.domain

import androidx.compose.runtime.Immutable

/** QQ 音乐当前登录账号资料、等级与 VIP 状态。 */
@Immutable
data class QQUserProfile(
    val uin: String,
    val encryptUin: String = "",
    val nickname: String = "",
    val avatarUrl: String = "",
    val vipLabel: String = "",
    val vipIconUrl: String = "",
    val isVip: Boolean = false,
    val isSvip: Boolean = false,
    val vipLevel: Int = 0,
    val accountLevel: Int = 0,
    val signature: String = "",
    val followCount: Int = 0,
    val fansCount: Int = 0,
    val totalListenedSongs: Int = 0,
    val loginType: Int = 2,
)

/** 云端听歌排行单条曲目（来自 `music.individuation.ListenReportSvr.GetRank`）。 */
@Immutable
data class ListenRankEntry(
    val song: Song,
    val listenCount: Int,
)

/** 云端歌单（自建或收藏），保留 dirId（写操作）与 dissId（拉取歌曲列表）。 */
@Immutable
data class CloudPlaylist(
    val dissId: String,
    val dirId: Int = 0,
    val title: String,
    val coverUrl: String = "",
    val songCount: Int = 0,
    val creatorName: String = "",
    val isOwned: Boolean = true,
)

/** 云端收藏专辑。 */
@Immutable
data class CloudAlbum(
    val albumMid: String,
    val name: String,
    val artist: String = "",
    val coverUrl: String = "",
    val songCount: Int = 0,
)

/** 云端关注歌手。 */
@Immutable
data class CloudArtist(
    val singerMid: String,
    val name: String,
    val avatarUrl: String = "",
    val fanCount: Long = 0L,
)

/** 手机验证码发送结果（对应 `music.login.LoginServer.SendPhoneAuthCode`）。 */
sealed interface PhoneAuthCodeStatus {
    data object Sent : PhoneAuthCodeStatus
    data class CaptchaRequired(val securityUrl: String) : PhoneAuthCodeStatus
    data object FrequencyLimited : PhoneAuthCodeStatus
    data class Failed(val message: String, val code: Int = -1) : PhoneAuthCodeStatus
}

/** 真实首页聚合推荐流（`music.recommend.RecommendFeed.get_recommend_feed`）。 */
@Immutable
data class HomeFeedBundle(
    val recommendPlaylists: List<PlaylistPreview> = emptyList(),
    val dailySongs: List<Song> = emptyList(),
)

/** 发现页歌单分类（对应 QQ 音乐歌单广场真实 categoryId）。 */
@Immutable
data class DiscoverCategory(
    val id: Int,
    val name: String,
)
