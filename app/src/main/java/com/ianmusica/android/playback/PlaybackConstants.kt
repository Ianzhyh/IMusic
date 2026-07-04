package com.ianmusica.android.playback

object PlaybackConstants {
    const val PLACEHOLDER_URI_SCHEME = "ianmusic://songmid/"
    fun buildPlaceholderUri(songmid: String) = "${PLACEHOLDER_URI_SCHEME}${songmid}"
}
