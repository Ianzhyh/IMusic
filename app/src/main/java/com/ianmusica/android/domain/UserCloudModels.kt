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
    val vipExpireDate: String = "",
    val vipScore: Int = 0,
    val backgroundImageUrl: String = "",
    val maxCloudPlaylists: Int = 0,
    val maxCloudSongs: Int = 0,
)

/** 听歌勋章条目（来自 `music.medalHall.MedalHallEntrySrv.GetSoundPowerEntry`）。 */
@Immutable
data class SoundPowerMedal(
    val picUrl: String,
    val scheme: String = "",
)

/** QQ 音乐音响力等级、今日听歌时长与听歌勋章概览。 */
@Immutable
data class SoundPowerProfile(
    val level: Int,
    val levelName: String,
    val levelIconUrl: String = "",
    val totalValue: Int = 0,
    val currentLevelValue: Int = 0,
    val nextLevelValue: Int = 0,
    val reachMaxLevel: Boolean = false,
    val isHugeVipBoost: Boolean = false,
    val todayListenSeconds: Int = 0,
    val medalCount: Int = 0,
    val medals: List<SoundPowerMedal> = emptyList(),
)

/** 个人音乐基因标签与听歌报告摘要（来自 `music.recommend.UserProfileSettingSvr.GetProfileReport`）。 */
@Immutable
data class UserMusicGeneSummary(
    val tags: List<String> = emptyList(),
    val reportHighlights: List<Pair<String, String>> = emptyList(),
)

/** 推荐屏蔽 / 不喜欢分类（对照 `music.feedback.FeedbackBlack`）。 */
enum class DislikeCategory(val idType: Int, val queryCmd: Int) {
    SONGS(idType = 1, queryCmd = 3),
    ARTISTS(idType = 2, queryCmd = 2),
    STYLES(idType = 3, queryCmd = 4),
}

/** 单条不喜欢 / 推荐屏蔽项。 */
@Immutable
data class DislikeEntry(
    val id: Long,
    val title: String,
    val subtitle: String = "",
    val coverUrl: String = "",
    val category: DislikeCategory,
)

/** 不喜欢内容三分类聚合状态。 */
@Immutable
data class DislikeOverview(
    val songs: List<DislikeEntry> = emptyList(),
    val artists: List<DislikeEntry> = emptyList(),
    val styles: List<DislikeEntry> = emptyList(),
) {
    fun itemsFor(category: DislikeCategory): List<DislikeEntry> = when (category) {
        DislikeCategory.SONGS -> songs
        DislikeCategory.ARTISTS -> artists
        DislikeCategory.STYLES -> styles
    }

    val totalCount: Int
        get() = songs.size + artists.size + styles.size
}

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

/** 真实 QQ 音乐首页推荐流卡片（来自 `RecommendFeed.get_recommend_feed` 的精选歌单/场景卡）。 */
@Immutable
data class HomeFeedCard(
    val id: String,
    val title: String,
    val subtitle: String = "",
    val badge: String = "",
    val coverUrl: String,
    val playlistId: String = "",
    val playCount: Long = 0L,
    val shelfTitle: String = "",
)

/** 单页私人雷达结果（透传服务端 `HasMore` 以便准确按页拉足目标曲目数）。 */
@Immutable
data class RadarPageResult(
    val songs: List<Song>,
    val hasMore: Boolean,
)

/** 发现页歌单分类（对应 QQ 音乐歌单广场真实 categoryId）。 */
@Immutable
data class DiscoverCategory(
    val id: Int,
    val name: String,
)

/** 关注用户 / 粉丝列表单条（`music.concern.RelationList.GetFollowUserList` / `GetFansList`）。 */
@Immutable
data class CloudRelationUser(
    val mid: String,
    val encUin: String,
    val name: String,
    val desc: String = "",
    val avatarUrl: String = "",
    val fanCount: Int = 0,
    val isFollow: Boolean = false,
)

/** 关注 / 粉丝列表分页结果。 */
@Immutable
data class CloudRelationPage(
    val users: List<CloudRelationUser> = emptyList(),
    val total: Int = 0,
    val hasMore: Boolean = false,
)

/** 好友听歌日榜单条（`music.activeCenter.FriendRankSvr.GetRank`）。 */
@Immutable
data class FriendListenRankEntry(
    val uin: String,
    val nickname: String,
    val avatarUrl: String = "",
    val playSeconds: Int = 0,
    val likeCount: Int = 0,
    val isLiked: Boolean = false,
    val rankNo: Int = 0,
    val levelName: String = "",
)

/** 好友听歌日榜快照。 */
@Immutable
data class FriendListenRankSnapshot(
    val entries: List<FriendListenRankEntry> = emptyList(),
    val myRankNo: Int = 0,
    val myPlaySeconds: Int = 0,
    val myLikeCount: Int = 0,
    val hasMore: Boolean = false,
    val rankBatchNo: Int = 0,
)

/** 音响力成长任务单条（`music.activeCenter.ActTaskNewSvr.GetTaskModules`）。 */
@Immutable
data class SoundPowerTaskItem(
    val id: String,
    val title: String,
    val subtitle: String = "",
    val rewardText: String = "",
    val currentCount: Int = 0,
    val targetCount: Int = 0,
    val completed: Boolean = false,
)

/** QQ 音乐私信 / 音乐人消息会话摘要（`music.privateMsg.PrivateMsgRead.GetSessionList`）。 */
@Immutable
data class PrivateMessageSessionSummary(
    val sessionId: String,
    val userId: String,
    val encryptUin: String = "",
    val nickname: String,
    val avatarUrl: String = "",
    val previewText: String = "",
    val unreadCount: Int = 0,
    val timestampSec: Long = 0L,
    val isMusician: Boolean = false,
)

/** QQ 音乐单条私信 / 音乐人新歌卡片消息（`music.privateMsg.PrivateMsgRead.GetMessage`）。 */
@Immutable
data class PrivateMessageItem(
    val id: String,
    val senderName: String,
    val senderAvatar: String = "",
    val isSelf: Boolean = false,
    val title: String = "",
    val content: String = "",
    val coverUrl: String = "",
    val timestampSec: Long = 0L,
    val msgType: Int = 0,
    val showType: Int = 0,
    val sequence: Long = 0L,
)

/** QQ 音乐私信发送结果（`music.privateMsg.PrivateMsgWrite.SendMessageAsync`）。 */
@Immutable
data class PrivateMessageSendResult(
    val success: Boolean,
    val sentMessage: PrivateMessageItem? = null,
    val tip: String = "",
)
