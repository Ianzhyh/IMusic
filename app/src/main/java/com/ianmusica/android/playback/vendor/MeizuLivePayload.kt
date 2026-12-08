package com.ianmusica.android.playback.vendor

/**
 * 魅族 Flyme 实况通知（隐藏 extras，零门槛）。
 *
 * 来源：`Ruyue-Kinsenka/Flyme-Live-Notification-Demo` 的社区实证。
 * 注意 `notification.live.capsuleType` 在 demo README 里写 1、源码里是 5，
 * 这里以源码为准；其余枚举值域没有公开资料，保持与 demo 完全一致。
 */
object MeizuLivePayload {

    const val KEY_IS_LIVE = "is_live"
    const val KEY_OPERATION = "notification.live.operation"
    const val KEY_TYPE = "notification.live.type"
    const val KEY_CAPSULE = "notification.live.capsule"
    const val KEY_CAPSULE_STATUS = "notification.live.capsuleStatus"
    const val KEY_CAPSULE_TYPE = "notification.live.capsuleType"
    const val KEY_CAPSULE_CONTENT = "notification.live.capsuleContent"
    const val KEY_CAPSULE_ICON = "notification.live.capsuleIcon"
    const val KEY_CAPSULE_BG_COLOR = "notification.live.capsuleBgColor"
    const val KEY_CAPSULE_CONTENT_COLOR = "notification.live.capsuleContentColor"
    const val KEY_CAPSULE_REMOTE_VIEW = "notification.live.capsule.content.remote.view"

    const val OPERATION_CREATE = 0
    const val TYPE_LIVE = 2
    const val CAPSULE_STATUS_SHOW = 1
    /** demo 源码里的值，README 写 1 是笔误。 */
    const val CAPSULE_TYPE_DEFAULT = 5

    data class Fields(
        val capsuleText: String,
        val title: String,
        val subtitle: String,
        val bgColor: String,
        val contentColor: String,
    )

    fun build(snapshot: VendorIslandSnapshot): Fields {
        val fallback = snapshot.title.ifBlank { snapshot.artist }
        val capsule = snapshot.currentLyric.ifBlank { fallback }
        val subtitle = when {
            snapshot.title.isNotBlank() && snapshot.artist.isNotBlank() -> "${snapshot.title} · ${snapshot.artist}"
            snapshot.title.isNotBlank() -> snapshot.title
            else -> snapshot.artist
        }
        return Fields(
            // 胶囊显示宽度很小，截到 12 个字避免被系统裁切
            capsuleText = capsule.take(12),
            title = snapshot.title.ifBlank { fallback },
            subtitle = subtitle,
            bgColor = BG_COLOR,
            contentColor = CONTENT_COLOR,
        )
    }

    private const val BG_COLOR = "#FF1F1F1F"
    private const val CONTENT_COLOR = "#FFFFFFFF"
}
