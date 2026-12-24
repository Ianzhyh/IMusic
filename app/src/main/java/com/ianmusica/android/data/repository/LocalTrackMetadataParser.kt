package com.ianmusica.android.data.repository

import java.util.Locale

/**
 * 本地音频元数据纯清洗器：
 * - 递归剥离普通音频后缀（`.mp3/.flac/.m4a/.wav/.ogg/.aac/.opus/...`）与加密/第三方容器双后缀
 *   （`.mflac2.flac`、`.mgg.ogg`、`.qmcflac`、`.kgm.flac`、`.ncm` 等）；
 * - 清理 QQ 音乐移动端文件名附加标签（`[mqms2]`、`[mqms]`、`[SQ]`、`[HR]` 等）与前导曲目序号（`01. `、`01 - `）；
 * - 当系统 MediaStore 缺失歌手（空或 `<unknown>`）时，自动从 `歌手 - 歌名` 中拆分歌手与纯净歌名；
 * - 识别 QQ 音乐内部资源编码名（如 `F0M00039MnYb0qxYhV`、`C400...`），防止覆盖可读文件名。
 */
internal data class CleanedLocalMetadata(
    val title: String,
    val artist: String,
)

internal object LocalTrackMetadataParser {

    private val AUDIO_OR_CONTAINER_EXT_REGEX = Regex(
        """\.(?:mp3|flac|m4a|wav|ogg|aac|opus|wma|ape|alac|aiff|aif|mka|3gp|amr|dsf|dff|mp4|webm|mflac[0-9a-z]*|mgg[0-9a-z]*|qmc[0-9a-z]*|tkm[0-9]*|mmp4|kgm[a-z]?|ncm|kwm|vpr|bkc[a-z0-9]*)$""",
        RegexOption.IGNORE_CASE,
    )

    private val TRAILING_NOISE_TAG_REGEX = Regex(
        """(?:\s*[\[\(【（]\s*(?:mqms\d*|sq|hr|hq|hi-?res|flac|lossless|320k|128k|无损|母带|高品质)\s*[\]\)】）])+$""",
        RegexOption.IGNORE_CASE,
    )

    private val LEADING_TRACK_INDEX_REGEX = Regex("""^\d{1,2}\s*[.\-_、]\s+""")

    private val CRYPTIC_ASSET_NAME_REGEX = Regex(
        """^(?:(?:F0M0|AIM0|Q0M0|Q0M1|RSM1|V0M0|O8M0|O8M1|O6M0|O4M0|C400|C600|M500|M800|RS01|RS02)[A-Za-z0-9]{10,}|[0-9_]{10,}|[0-9a-f]{24,})$""",
        RegexOption.IGNORE_CASE,
    )

    private val UNKNOWN_ARTIST_TOKENS = setOf(
        "<unknown>",
        "unknown",
        "unknown artist",
        "未知",
        "未知歌手",
        "未知艺术家",
        "群星",
    )

    private val ARTIST_TITLE_SEPARATORS = listOf(" - ", " – ", " — ")

    /** 反复剥离末尾音频/加密后缀与 `[mqms2]` 等噪声标记，直到稳定。 */
    fun stripAudioExtensionsAndNoise(raw: String): String {
        val baseName = raw.trim().replace('\\', '/').substringAfterLast('/')
        if (baseName.isEmpty()) return ""
        var current = baseName
        repeat(8) {
            val prev = current
            current = current.replace(AUDIO_OR_CONTAINER_EXT_REGEX, "").trim()
            current = current.replace(TRAILING_NOISE_TAG_REGEX, "").trim()
            if (current == prev) return@repeat
        }
        // 剥离类似 "01. 晴天" 或 "02 - 七里香" 的前导编号（保留像 "1989" 或 "7 Years" 的正常歌名）
        val withoutTrackNum = current.replace(LEADING_TRACK_INDEX_REGEX, "").trim()
        if (withoutTrackNum.length >= 2 && withoutTrackNum != current) {
            current = withoutTrackNum
        }
        return current.ifBlank { baseName }
    }

    /** 判断名字是否是 QQ 内部资源码或纯数字串，不适合作为人眼歌名展示。 */
    fun isCrypticServerFileName(raw: String): Boolean {
        val stem = stripAudioExtensionsAndNoise(raw).trim()
        if (stem.isEmpty()) return true
        return CRYPTIC_ASSET_NAME_REGEX.matches(stem)
    }

    /** 清洗歌手名（把 `<unknown>` / `未知歌手` 等占位值归一化为空串）。 */
    fun cleanArtist(rawArtist: String): String {
        val trimmed = rawArtist.trim()
        if (trimmed.isEmpty()) return ""
        return if (trimmed.lowercase(Locale.ROOT) in UNKNOWN_ARTIST_TOKENS) "" else trimmed
    }

    /** 从 `"歌手 - 歌名"` 中安全拆分歌手与歌名（不误拆连字符英文歌名如 `Spider-Man`）。 */
    fun splitArtistAndTitle(raw: String): Pair<String, String> {
        val trimmed = raw.trim()
        for (sep in ARTIST_TITLE_SEPARATORS) {
            val idx = trimmed.indexOf(sep)
            if (idx > 0 && idx + sep.length < trimmed.length) {
                val left = trimmed.substring(0, idx).trim()
                val right = trimmed.substring(idx + sep.length).trim()
                if (left.isNotEmpty() && right.isNotEmpty()) {
                    return left to right
                }
            }
        }
        return "" to trimmed
    }

    /**
     * 清洗普通 MediaStore 本地曲目标题与歌手：
     * - 剥离 `.mp3/.flac/.m4a/...` 等所有后缀与 `[mqms2]` 标签；
     * - 若 MediaStore `ARTIST` 为空或 `<unknown>`，尝试从 `歌手 - 歌名` 自动拆分；
     * - 若已有明确歌手且标题以 `"歌手 - "` 重复开头，自动去掉冗余前缀。
     */
    fun cleanLocalMetadata(
        rawTitle: String,
        rawArtist: String,
        displayName: String? = null,
    ): CleanedLocalMetadata {
        val cleanedArtist = cleanArtist(rawArtist)
        val cleanedFromTitle = stripAudioExtensionsAndNoise(rawTitle)
        val cleanedFromDisplay = displayName?.let(::stripAudioExtensionsAndNoise).orEmpty()

        val chosenRaw = when {
            cleanedFromTitle.isNotBlank() && !isCrypticServerFileName(cleanedFromTitle) -> cleanedFromTitle
            cleanedFromDisplay.isNotBlank() && !isCrypticServerFileName(cleanedFromDisplay) -> cleanedFromDisplay
            else -> cleanedFromTitle.ifBlank { cleanedFromDisplay }
        }

        if (chosenRaw.isBlank()) {
            return CleanedLocalMetadata(title = rawTitle.trim(), artist = cleanedArtist)
        }

        if (cleanedArtist.isEmpty()) {
            val (parsedArtist, parsedTitle) = splitArtistAndTitle(chosenRaw)
            if (parsedArtist.isNotEmpty() && parsedTitle.isNotEmpty()) {
                return CleanedLocalMetadata(title = parsedTitle, artist = cleanArtist(parsedArtist))
            }
            return CleanedLocalMetadata(title = chosenRaw, artist = "")
        }

        // 若标题重复包含 "歌手 - 歌名"，去掉冗余前缀让列表与播放器更干净
        val (maybeArtist, maybeTitle) = splitArtistAndTitle(chosenRaw)
        if (maybeArtist.isNotEmpty() &&
            maybeTitle.isNotEmpty() &&
            maybeArtist.equals(cleanedArtist, ignoreCase = true)
        ) {
            return CleanedLocalMetadata(title = maybeTitle, artist = cleanedArtist)
        }

        return CleanedLocalMetadata(title = chosenRaw, artist = cleanedArtist)
    }

    /**
     * 清洗本地加密音频（`.mflac2.flac` / `.mgg` / `.qmc*`）的标题与歌手：
     * 优先采用可读文件名，绝不用 `F0M0xxxx.mflac` 覆盖真实中文歌名，彻底消除残留后缀。
     */
    fun cleanEncryptedTrackTitle(
        layoutFileName: String,
        displayFileName: String,
    ): CleanedLocalMetadata {
        val candidate = when {
            layoutFileName.isNotBlank() && !isCrypticServerFileName(layoutFileName) -> layoutFileName
            displayFileName.isNotBlank() -> displayFileName
            else -> layoutFileName
        }
        val cleaned = stripAudioExtensionsAndNoise(candidate)
        val (artist, title) = splitArtistAndTitle(cleaned)
        return CleanedLocalMetadata(
            title = title.ifBlank { cleaned.ifBlank { displayFileName } },
            artist = cleanArtist(artist),
        )
    }
}
