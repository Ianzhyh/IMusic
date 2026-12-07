package com.mocharealm.accompanist.lyrics.ui.utils

/**
 * 文字脚本判定。
 *
 * 上游是 Kotlin Multiplatform 工程，用 `expect` / `actual` 分离 common 与 android。
 * 本项目是单模块 Android App，没有 MPP 编译单元，`expect` / `actual` 会直接编译失败，
 * 因此这里合并成一份普通实现（逻辑与上游 androidMain 版本一致，只把
 * `Character.UnicodeBlock` 的静态引用换成按名字解析，见下）。
 */

/** 按名字解析 Unicode Block，找不到返回 null（早期 Android 上扩展区可能不存在）。 */
private fun unicodeBlockOrNull(name: String): Character.UnicodeBlock? =
    runCatching { Character.UnicodeBlock.forName(name) }.getOrNull()

private val cjkBlocks: Set<Character.UnicodeBlock> by lazy {
    buildSet {
        listOf(
            "CJK_UNIFIED_IDEOGRAPHS",
            "CJK_UNIFIED_IDEOGRAPHS_EXTENSION_A",
            "CJK_UNIFIED_IDEOGRAPHS_EXTENSION_B",
            "CJK_UNIFIED_IDEOGRAPHS_EXTENSION_C",
            "CJK_UNIFIED_IDEOGRAPHS_EXTENSION_D",
            "CJK_COMPATIBILITY_IDEOGRAPHS",
            "CJK_SYMBOLS_AND_PUNCTUATION",
            "HIRAGANA",
            "KATAKANA",
            "HANGUL_SYLLABLES",
            "HANGUL_JAMO",
            "HANGUL_COMPATIBILITY_JAMO",
            // Unicode 15 起新增的扩展区；老系统上 forName 失败会自动跳过
            "CJK_UNIFIED_IDEOGRAPHS_EXTENSION_E",
            "CJK_UNIFIED_IDEOGRAPHS_EXTENSION_F",
            "CJK_UNIFIED_IDEOGRAPHS_EXTENSION_G",
            "CJK_UNIFIED_IDEOGRAPHS_EXTENSION_H",
        ).forEach { name -> unicodeBlockOrNull(name)?.let(::add) }
    }
}

private val arabicBlocks: Set<Character.UnicodeBlock> by lazy {
    buildSet {
        listOf(
            "ARABIC",
            "ARABIC_SUPPLEMENT",
            "ARABIC_EXTENDED_A",
            "ARABIC_PRESENTATION_FORMS_A",
            "ARABIC_PRESENTATION_FORMS_B",
            "ARABIC_EXTENDED_B",
        ).forEach { name -> unicodeBlockOrNull(name)?.let(::add) }
    }
}

private val devanagariBlocks: Set<Character.UnicodeBlock> by lazy {
    buildSet {
        listOf("DEVANAGARI", "DEVANAGARI_EXTENDED")
            .forEach { name -> unicodeBlockOrNull(name)?.let(::add) }
    }
}

private fun Char.blockOrNull(): Character.UnicodeBlock? = Character.UnicodeBlock.of(this)

fun Char.isCjk(): Boolean {
    val block = blockOrNull() ?: return false
    return block in cjkBlocks
}

fun Char.isArabic(): Boolean {
    val block = blockOrNull() ?: return false
    return block in arabicBlocks
}

fun Char.isDevanagari(): Boolean {
    val block = blockOrNull() ?: return false
    return block in devanagariBlocks
}

fun Char.isJapanese(): Boolean {
    return this.code in 0x3040..0x309F || this.code in 0x30A0..0x30FF || this.code in 0xFF66..0xFF9F
}

fun Char.isKorean(): Boolean {
    return this.code in 0xAC00..0xD7AF || this.code in 0x1100..0x11FF
}

fun String.isPureCjk(): Boolean {
    val cleanedStr = this.filter { it != ' ' && it != ',' && it != '\n' && it != '\r' }
    if (cleanedStr.isEmpty()) {
        return false
    }
    return cleanedStr.all { it.isCjk() }
}

fun String.containsJapanese(): Boolean = any { it.isJapanese() }

fun String.containsKorean(): Boolean = any { it.isKorean() }

fun String.isRtl(): Boolean = any { it.isArabic() }

private val punctuationSet: Set<Char> = setOf(
    '…', '—', '–', '-', '、', '。', '，', '！', '？', '；', '：',
    '“', '”', '‘', '’', '（', '）', '【', '】', '《', '》', '～', '·',
)

private val punctuationCategories: Set<Int> = setOf(
    Character.CONNECTOR_PUNCTUATION.toInt(),
    Character.DASH_PUNCTUATION.toInt(),
    Character.END_PUNCTUATION.toInt(),
    Character.FINAL_QUOTE_PUNCTUATION.toInt(),
    Character.INITIAL_QUOTE_PUNCTUATION.toInt(),
    Character.OTHER_PUNCTUATION.toInt(),
    Character.START_PUNCTUATION.toInt(),
)

fun String.isPunctuation(): Boolean {
    if (isEmpty()) return false
    return all { char ->
        char.isWhitespace() ||
            char in ".,!?;:\"'()[]{}" ||
            char in punctuationSet ||
            Character.getType(char).toInt() in punctuationCategories
    }
}