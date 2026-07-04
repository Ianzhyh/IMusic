package com.ianmusica.android.domain

enum class AudioQuality(val label: String, val prefix: String, val ext: String, val level: Int) {
    LOSSLESS("无损", "F000", "flac", 4),
    VERY_HIGH("极高", "M800", "mp3", 3),
    HIGH("较高", "M500", "mp3", 2),
    STANDARD("标准", "C400", "m4a", 1),
    LOW("低", "C200", "m4a", 0),
    LOWEST("极低", "C100", "m4a", -1);

    companion object {
        val ALL_QUALITIES_DESC = entries.sortedByDescending { it.level }
    }
}
