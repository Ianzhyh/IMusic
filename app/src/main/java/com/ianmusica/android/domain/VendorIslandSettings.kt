package com.ianmusica.android.domain

import org.json.JSONObject

/**
 * 厂商岛适配设置。
 *
 * 默认全部开启：各 adapter 自己有能力探测与降级，开关只是给用户一个关掉某家的出口。
 * 默认值全部为 true 是为了让升级后的老用户不必手动打开——现有的 vivo 卡片行为保持不变。
 */
data class VendorIslandSettings(
    /** 总开关，关闭后所有厂商通知都不再发布。 */
    val enabled: Boolean = true,
    /** 小米 HyperOS 焦点通知 / 超级岛（受系统 scope=20032 鉴权限制，默认关闭）。 */
    val xiaomi: Boolean = false,
    /** vivo OriginOS 原子通知 SuperX。 */
    val vivoSuperX: Boolean = true,
    /** vivo 锁屏音乐卡片 / 原子岛歌词（musicwidgetmix）。 */
    val vivoMusicCard: Boolean = true,
    /** OPPO / 一加 / realme 锁屏歌词。 */
    val oplusLyrics: Boolean = true,
    /** 魅族实况通知。 */
    val meizu: Boolean = true,
    /** Android 16 Live Updates。 */
    val liveUpdate: Boolean = true,
    /** 影子模式：只构造负载并打日志，不真正发通知，用于无真机验证链路。 */
    val dryRun: Boolean = false,
    /** 详细日志（`IanVendor` tag）。 */
    val verboseLog: Boolean = false,
) {
    fun toJson(): String = JSONObject().apply {
        put("enabled", enabled)
        put("xiaomi", xiaomi)
        put("vivoSuperX", vivoSuperX)
        put("vivoMusicCard", vivoMusicCard)
        put("oplusLyrics", oplusLyrics)
        put("meizu", meizu)
        put("liveUpdate", liveUpdate)
        put("dryRun", dryRun)
        put("verboseLog", verboseLog)
    }.toString()

    companion object {
        fun parse(raw: String?): VendorIslandSettings {
            if (raw.isNullOrBlank()) return VendorIslandSettings()
            return try {
                val o = JSONObject(raw)
                val defaults = VendorIslandSettings()
                VendorIslandSettings(
                    enabled = o.optBoolean("enabled", defaults.enabled),
                    xiaomi = o.optBoolean("xiaomi", defaults.xiaomi),
                    vivoSuperX = o.optBoolean("vivoSuperX", defaults.vivoSuperX),
                    vivoMusicCard = o.optBoolean("vivoMusicCard", defaults.vivoMusicCard),
                    oplusLyrics = o.optBoolean("oplusLyrics", defaults.oplusLyrics),
                    meizu = o.optBoolean("meizu", defaults.meizu),
                    liveUpdate = o.optBoolean("liveUpdate", defaults.liveUpdate),
                    dryRun = o.optBoolean("dryRun", defaults.dryRun),
                    verboseLog = o.optBoolean("verboseLog", defaults.verboseLog),
                )
            } catch (e: Exception) {
                VendorIslandSettings()
            }
        }
    }
}
