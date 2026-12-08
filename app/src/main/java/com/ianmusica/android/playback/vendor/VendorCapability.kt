package com.ianmusica.android.playback.vendor

/**
 * 本项目实现了的厂商岛能力。
 *
 * 只列 GitHub 上已有开源实现真机验证过的方案；OPPO Pantanal 流体云（商务定邀）、
 * 荣耀灵动胶囊（无公开 API）、华为实况窗（仅 ArkTS）没有进这个枚举。
 */
enum class VendorId {
    /** 小米 HyperOS 焦点通知（V2）/ 超级岛（V3）。 */
    XIAOMI,

    /** vivo OriginOS 原子通知 SuperX（`notification.superx.*`）。 */
    VIVO_SUPERX,

    /** vivo 锁屏音乐卡片 / 原子岛歌词（`com.vivo.musicwidgetmix`）。 */
    VIVO_MUSIC_CARD,

    /** OPPO / 一加 / realme 锁屏歌词（`lyricInfo`）。 */
    OPLUS_LOCK_SCREEN_LYRICS,

    /** 魅族 Flyme 实况通知（`notification.live.*` 隐藏 extras）。 */
    MEIZU,

    /** Android 16 Live Updates，原生与三星 Now Bar / ColorOS 16 共用。 */
    AOSP_LIVE_UPDATE,
}

/**
 * 厂商能力判定。字符串归一化做成纯函数，[android.os.Build] 的读取留在薄壳里，方便单测。
 */
object VendorCapability {

    /** Android 16（API 36）才有 promoted ongoing 通知。 */
    const val LIVE_UPDATE_MIN_SDK = 36

    private val XIAOMI = setOf("xiaomi", "redmi", "poco")
    private val VIVO = setOf("vivo", "iqoo")
    private val OPLUS = setOf("oppo", "oneplus", "realme", "oplus")
    private val MEIZU = setOf("meizu")

    fun detect(manufacturer: String, brand: String, sdkInt: Int): Set<VendorId> {
        val tokens = listOf(manufacturer, brand)
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
        val result = mutableSetOf<VendorId>()
        if (tokens.any { token -> XIAOMI.any { token.contains(it) } }) result += VendorId.XIAOMI
        if (tokens.any { token -> VIVO.any { token.contains(it) } }) {
            result += VendorId.VIVO_SUPERX
            result += VendorId.VIVO_MUSIC_CARD
        }
        if (tokens.any { token -> OPLUS.any { token.contains(it) } }) {
            result += VendorId.OPLUS_LOCK_SCREEN_LYRICS
        }
        if (tokens.any { token -> MEIZU.any { token.contains(it) } }) result += VendorId.MEIZU
        if (sdkInt >= LIVE_UPDATE_MIN_SDK) result += VendorId.AOSP_LIVE_UPDATE
        return result
    }
}
