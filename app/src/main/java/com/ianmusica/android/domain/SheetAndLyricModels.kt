package com.ianmusica.android.domain

/**
 * 曲谱条目。
 *
 * QQ 音乐曲谱有三个来源（`song.get_sheet` 的 `ttype`）：
 * - 0：用户上传
 * - 1：引擎 / AI 生成的曲谱
 * - 2：虫虫钢琴（走独立 module `GetChongChongSheetMusic`，需签名）
 */
data class SheetMusic(
    /** 曲谱 MID，用于去重（同一首歌在三个来源里可能是同一份谱）。 */
    val scoreMid: String,
    val scoreName: String = "",
    /** 乐器类型文案，例如「吉他谱」「钢琴谱」。 */
    val instrumentType: String = "",
    /** 曲谱来源文案，例如「用户上传」「AI 生成」。 */
    val scoreType: String = "",
    /** 曲谱预览图或详情页地址。 */
    val previewUrl: String = "",
    val pageCount: Int = 0,
)

/** 曲谱存在性探测结果（`song.has_sheet`）。 */
data class SheetMusicAvailability(
    val hasGuitar: Boolean = false,
    val hasChongChong: Boolean = false,
    val hasMore: Boolean = false,
) {
    /** 任一来源有谱即为 true。 */
    val hasAny: Boolean get() = hasGuitar || hasChongChong || hasMore
}

/** 曲谱来源类型（对应上游 `ttype`）。 */
object SheetSource {
    const val USER_UPLOAD = 0
    const val ENGINE = 1
    const val CHONG_CHONG = 2
}

/**
 * 歌词增强能力（这些能力是 QQ 音乐独有的、普通 LRC 拿不到的数据）。
 *
 * - [multiStyleTranslations]：多风格翻译（诗意 / 粤语 / 方言等），每种风格一套完整歌词文本；
 * - [singingAnnotations]：助唱标注（谁唱哪一句、和声/伴唱标记）；
 * - [aiDict]：AI 歌词词典（逐句释义 / 生僻词注解）。
 */
data class MultiStyleTranslation(
    /** 风格标识，例如 `"poetic"` / `"cantonese"`。 */
    val styleId: String,
    /** 风格展示名，例如「诗意」。 */
    val styleName: String,
    /** 完整歌词文本（带时间戳的原格式，交给 [LyricParser] 解析）。 */
    val lyricText: String = "",
)

data class SingingAnnotation(
    /** 该标注所属歌词行的起始时间（毫秒）。 */
    val startMs: Long = 0L,
    /** 演唱者名，例如「周杰伦」。 */
    val singerName: String = "",
    /** 标注类型文案，例如「主唱」「和声」。 */
    val annotation: String = "",
)

data class AiDictEntry(
    /** 词条原文。 */
    val word: String,
    /** 释义。 */
    val meaning: String = "",
    /** 该词条在歌词中的出现时间（毫秒），0 表示不针对具体行。 */
    val startMs: Long = 0L,
)

/** 歌词增强数据源。 */
interface LyricEnhanceRepository {
    /** 多风格翻译；无数据返回空列表。 */
    suspend fun getMultiStyleTranslations(songId: Int): List<MultiStyleTranslation>

    /** 助唱标注；无数据返回空列表。 */
    suspend fun getSingingAnnotations(songId: Int): List<SingingAnnotation>

    /** 是否存在 AI 歌词词典。 */
    suspend fun hasAiDict(songId: Int): Boolean

    /** AI 歌词词典条目；不存在时返回空列表。 */
    suspend fun getAiDict(songId: Int): List<AiDictEntry>
}

/** 曲谱数据源。 */
interface SheetMusicRepository {
    /** 探测某首歌是否有曲谱。 */
    suspend fun checkAvailability(songMid: String): SheetMusicAvailability

    /**
     * 拉取曲谱。
     *
     * @param songMid 歌曲 MID
     * @param sources 需要拉取的来源，默认全部三种
     * @return 已按 `scoreMid` 去重的合并结果
     */
    suspend fun getSheets(
        songMid: String,
        sources: Set<Int> = setOf(SheetSource.USER_UPLOAD, SheetSource.ENGINE, SheetSource.CHONG_CHONG),
    ): List<SheetMusic>
}
