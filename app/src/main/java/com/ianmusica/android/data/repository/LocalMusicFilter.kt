package com.ianmusica.android.data.repository

/** Pure local-music inclusion policy. MediaStore IS_MUSIC is only a hint: Android/OEM indexers also put voice notes, recordings, ringtones and notification sounds there. */
internal object LocalMusicFilter {
    private val excludedMimePrefixes = listOf("audio/amr", "audio/3gpp", "audio/3gp", "audio/mp4a-latm", "audio/evrc", "audio/qcelp", "audio/g726", "audio/gsm")
    private val excludedMimeTokens = setOf("audio/amr-wb", "audio/amr-wb-plus", "audio/mpegurl", "audio/x-mpegurl")
    private val excludedDirNames = setOf(
        "recordings", "recording", "record", "ringtones", "notifications", "alarms", "podcasts",
        "录音", "录音文件", "语音", "语音备忘", "通话录音", "来电铃声", "通知音", "闹钟",
        "call recordings", "call_records", "screen recordings", "screenrecord", "screen_record",
        "voicememo", "voice memos", "voice_memos"
    )
    private val recordingTitleMarkers = listOf("录音", "通话录音", "语音备忘", "screen recording", "voice memo", "voice recording", "语音消息")
    private val recorderArtifactNames = setOf("mscdivalidatordat.mp3", "mscdivalidator.mp3", "mscdivalidat.dat")
    private val encryptedNameToken = Regex("(?:^|[.\\s_\\[])(qmc[0-9a-z]*|mflac[0-9a-z]*|mgg[0-9a-z]*|mmp4|tkm[0-9]*)(?:[.\\s_\\]]|$)", RegexOption.IGNORE_CASE)
    private val chatAttachmentDirs = setOf("download/qq/", "download/weixin/", "download/wechat/", "download/tencent/microMsg/weixin/".lowercase())
    private val chatAudioName = Regex("^(obj_[a-z0-9_]{20,}|[0-9]{4}年[0-9]{2}月[0-9]{2}日 [0-9]{2}点[0-9]{2}分|[0-9]{2}-[0-9]{2}-[0-9]{4} [0-9]{2}\\.[0-9]{2})\\.(m4a|amr|mp3|ogg)$", RegexOption.IGNORE_CASE)
    private val voipOrToneTitle = Regex("(电话铃声|来电铃声|ringtones?|notifications?|alarms?|语音消息|语音通话)", RegexOption.IGNORE_CASE)

    fun isMusic(mimeType: String?, relativePath: String?, title: String?, durationMs: Long, isMusicFlag: Boolean, displayName: String? = null): Boolean {
        if (!isMusicFlag) return false
        val mime = mimeType?.lowercase()?.trim().orEmpty()
        if (mime.isNotBlank()) {
            if (excludedMimePrefixes.any { mime.startsWith(it) }) return false
            if (mime in excludedMimeTokens) return false
            if (!mime.startsWith("audio/") && !mime.startsWith("application/ogg")) return false
        }
        val rawPath = relativePath?.replace('\\', '/')?.trimStart('/').orEmpty()
        val path = rawPath.lowercase()
        val segments = path.split('/').filter { it.isNotBlank() }
        if (segments.any { it in excludedDirNames || it.contains("recording") || it.contains("录音") || it.contains("铃声") || it.contains("通知音") || it.contains("语音备忘") || it == "_.mscdir" }) return false
        val name = displayName?.trim().orEmpty()
        val nameLower = name.lowercase()
        val titleLower = title?.trim().orEmpty().lowercase()
        if (nameLower in recorderArtifactNames) return false
        // QQ Music encrypted containers belong to the encrypted music panel, never to a raw MediaStore player.
        if (encryptedNameToken.containsMatchIn(nameLower)) return false
        if (path.endsWith("download/qq/") || path.endsWith("download/weixin/") || path.endsWith("download/wechat/")) {
            // QQ/WeChat save received voice/audio attachments as obj_*.m4a or timestamp-named .m4a; these are chat recordings, not music.
            if (chatAudioName.matches(name) || mime == "audio/mp4" || mime == "audio/amr") return false
        }
        val label = listOf(titleLower, nameLower).filter { it.isNotBlank() }.joinToString(" ")
        if (recordingTitleMarkers.any { label.contains(it) }) return false
        if (voipOrToneTitle.containsMatchIn(label)) return false
        return true
    }
}
