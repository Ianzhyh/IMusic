package com.ianmusica.android.domain

/**
 * 本地曲目 ID 统一判定工具。
 *
 * `LocalMusicRepository` 生成的本地曲目 ID 以 `"local:"` 为前缀，而部分历史/测试路径使用 `"local_"`。
 * 统一收口至此，杜绝某处只检查单一前缀导致本地歌曲穿透去请求 QQ 云端接口或污染离线同步队列。
 */
object LocalTrackIds {
    const val PREFIX_COLON = "local:"
    const val PREFIX_UNDERSCORE = "local_"
    const val PREFIX_ENCRYPTED = "localcrypto:"

    @JvmStatic
    fun isLocalTrackId(id: String?): Boolean {
        if (id.isNullOrBlank()) return false
        return id.startsWith(PREFIX_COLON) || id.startsWith(PREFIX_UNDERSCORE) || id.startsWith(PREFIX_ENCRYPTED)
    }
}
