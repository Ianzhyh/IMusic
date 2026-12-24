package com.ianmusica.android.data.localcrypto

data class LocalKeyRecord(val filePath: String, val ekey: String) {
    val baseName: String get() = filePath.replace('\\', '/').substringAfterLast('/')
}

/** Pure matcher for local QQ Music ekey databases. Never talks to a server. */
internal object LocalKeyStoreMatcher {
    fun normalize(s: String): String = s.trim().replace('\\', '/').lowercase(java.util.Locale.ROOT)

    /** Find best matching ekey for an encrypted track from imported local key records. */
    fun match(track: EncryptedTrack, records: List<LocalKeyRecord>): String? {
        val valid = records.filter { it.ekey.length >= 64 && it.ekey.all { c -> c.isLetterOrDigit() || c == '+' || c == '/' || c == '=' || c == ',' } }
        if (valid.isEmpty()) return null
        val fileNorm = normalize(track.fileName)
        val baseNorm = normalize(fileNorm.substringAfterLast('/'))
        val cleanBase = cleanFileStem(baseNorm)

        // 1. Exact basename match (e.g. F0M0xxxx.mflac or xxx.mflac2.flac)
        valid.lastOrNull { normalize(it.baseName) == baseNorm }?.let { return it.ekey }
        // 2. Media mid / resource token present in the stored file_path (STag third field is the media id).
        val mid = track.mid.trim().lowercase(java.util.Locale.ROOT)
        if (mid.length >= 8) {
            valid.lastOrNull { normalize(it.filePath).contains(mid) }?.let { return it.ekey }
        }
        // 3. Cleaned filename stem (strip [mqms2] / .mflac2 / .flac wrappers) match
        if (cleanBase.length >= 3) {
            valid.lastOrNull { cleanFileStem(normalize(it.baseName)) == cleanBase }?.let { return it.ekey }
        }
        return null
    }

    fun cleanFileStem(name: String): String {
        var s = name.trim()
        // Strip trailing container extensions (.flac, .mflac, .mflac2, .mgg, .ogg etc.) repeatedly
        val extRe = Regex("\\.(flac|mp3|ogg|m4a|mflac[0-9a-z]*|mgg[0-9a-z]*|qmc[0-9a-z]*)$", RegexOption.IGNORE_CASE)
        while (true) { val n = s.replace(extRe, ""); if (n == s) break; s = n }
        // Strip [mqms2] or [mqms] tag
        s = s.replace(Regex("\\[(mqms2|mqms)\\]", RegexOption.IGNORE_CASE), "").trim()
        // Strip common quality prefixes on server filenames (F0M0, AIM0, Q0M0, O8M1...) only if matching a token.
        s = s.replace(Regex("^(F0M0|AIM0|Q0M0|O8M1|O4M0|C400|M500|M800|C600)"), "")
        return s.trim().lowercase(java.util.Locale.ROOT)
    }
}
