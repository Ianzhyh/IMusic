package com.ianmusica.android.playback.vendor

/**
 * vivo OriginOS 原子通知 SuperX 的本地 extras 载荷。
 *
 * 参考两个真机验证过的实现：
 * - MeloX `VivoAtomicIslandBridge`：`operation / showNotify / template / clickResp / scene / baseInfos`；
 * - origin-isle `PROTOCOL.md`：补充了被静默丢弃的硬性要求——`displays` 必须非 0、
 *   `island.superx.forceShow = true`、非空标题正文、channel 必须 IMPORTANCE_HIGH。
 *
 * 这里只产出纯数据，Bundle / PendingIntent 在 adapter 里组装。
 */
object VivoSuperXPayload {

    const val OPERATION_CREATE = 0
    const val OPERATION_UPDATE = 1
    const val OPERATION_REMOVE = 2

    /** 2 = 带进度的模板。 */
    const val TEMPLATE_PROGRESS = 2

    /** 音乐播放场景。origin-isle 实测其他 scene 会被静默丢弃，这里沿用 MeloX 已在真机生效的值。 */
    const val SCENE_MUSIC = "MUSIC_PLAYBACK"

    /** 触点掩码：通知(1) | 锁屏(16) | 状态栏(256) | 熄屏(65536)。0 表示任何地方都不显示。 */
    const val DISPLAYS_DEFAULT = 65809

    const val KEY_OPERATION = "notification.superx.operation"
    const val KEY_SHOW_NOTIFY = "notification.superx.showNotify"
    const val KEY_TEMPLATE = "notification.superx.template"
    const val KEY_CLICK_RESP = "notification.superx.clickResp"
    const val KEY_SCENE = "notification.superx.scene"
    const val KEY_DISPLAYS = "notification.superx.displays"
    const val KEY_BASE_INFOS = "notification.superx.baseInfos"
    const val KEY_BASE_ICON = "notification.superx.baseInfos.icon"
    const val KEY_BASE_TITLE = "notification.superx.baseInfos.title"
    const val KEY_BASE_CONTENT = "notification.superx.baseInfos.content"
    const val KEY_ISLAND = "notification.superx.island"
    const val KEY_ISLAND_FORCE_SHOW = "island.superx.forceShow"

    data class Fields(
        val operation: Int,
        val showNotify: Boolean,
        val template: Int,
        val scene: String,
        val displays: Int,
        val forceShow: Boolean,
        val title: String,
        val content: String,
        val progressPercent: Int,
    )

    /** 上岛 / 更新。标题必须是歌词或歌名，正文是「歌名 · 艺人」。 */
    fun build(snapshot: VendorIslandSnapshot, operation: Int): Fields {
        val title = snapshot.currentLyric.ifBlank { snapshot.title }.ifBlank { snapshot.artist }
        val content = when {
            snapshot.title.isNotBlank() && snapshot.artist.isNotBlank() -> "${snapshot.title} · ${snapshot.artist}"
            snapshot.title.isNotBlank() -> snapshot.title
            else -> snapshot.artist
        }
        return Fields(
            operation = operation,
            showNotify = true,
            template = TEMPLATE_PROGRESS,
            scene = SCENE_MUSIC,
            displays = DISPLAYS_DEFAULT,
            forceShow = true,
            title = title,
            content = content,
            progressPercent = snapshot.progressPercent.coerceIn(0, 100),
        )
    }

    /** 下岛。operation = 2，其余字段留空。 */
    fun remove(): Fields = Fields(
        operation = OPERATION_REMOVE,
        showNotify = false,
        template = TEMPLATE_PROGRESS,
        scene = SCENE_MUSIC,
        displays = DISPLAYS_DEFAULT,
        forceShow = false,
        title = "",
        content = "",
        progressPercent = 0,
    )
}
