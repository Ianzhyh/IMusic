package com.ianmusica.android.playback.vendor

/**
 * 小米 HyperOS 焦点通知 / 超级岛的文案模型。
 *
 * 取值对齐 MeloX `HyperOsFocusBridge.publishPayload`（真机验证）：
 * ticker 用歌词、aodTitle 取歌词前 20 字、chatInfo 标题用歌词正文用「歌名 · 艺人」、
 * 岛左槽当前句、岛正文下一句。MeloX 没有放封面图，这里同样不放，避免图片负载带来的不确定性。
 */
object XiaomiFocusPayload {

    const val BUSINESS = "lyric_display"

    private const val AOD_MAX_CHARS = 20

    data class Model(
        val ticker: String,
        val aodTitle: String,
        val chatTitle: String,
        val chatContent: String,
        val islandCurrent: String,
        val islandNext: String,
        val progressPercent: Int,
        val sequence: Long,
    )

    fun build(snapshot: VendorIslandSnapshot): Model {
        val fallback = snapshot.title.ifBlank { snapshot.artist }
        val lyric = snapshot.currentLyric.ifBlank { fallback }
        val content = when {
            snapshot.title.isNotBlank() && snapshot.artist.isNotBlank() -> "${snapshot.title} · ${snapshot.artist}"
            snapshot.title.isNotBlank() -> snapshot.title
            else -> snapshot.artist
        }
        return Model(
            ticker = lyric,
            aodTitle = lyric.take(AOD_MAX_CHARS),
            chatTitle = lyric,
            chatContent = content.ifBlank { fallback },
            islandCurrent = snapshot.currentLyric.ifBlank { fallback },
            islandNext = snapshot.nextLyric.ifBlank { fallback },
            progressPercent = snapshot.progressPercent.coerceIn(0, 100),
            sequence = snapshot.sequence,
        )
    }
}
