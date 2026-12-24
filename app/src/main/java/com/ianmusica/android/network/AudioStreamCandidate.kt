package com.ianmusica.android.network

import com.ianmusica.android.domain.AudioQuality
import java.net.URI

enum class StreamSource {
    NONE,
    OFFICIAL,
    VKEYS,
    TANG,
    XUNHUI,
    OTHER,
}

data class AudioCandidateCheck(
    val accepted: Boolean,
    val rejectedAsTrial: Boolean = false,
    val rejectedForHost: Boolean = false,
)

/** 歌曲的曲库时长只用于截断兜底；长曲的短试听才判，不能把短歌按比例误杀。 */
internal fun catalogDurationMatchesAudio(expectedDurationMs: Long, actualDurationMs: Long): Boolean {
    if (expectedDurationMs < 60_000L || actualDurationMs <= 0L) return true
    return actualDurationMs > 90_000L && actualDurationMs * 100L > expectedDurationMs * 55L
}

/** vkeys 返回的 `code=110001` 表示其匿名凭据被风控；不是单曲无货，不能继续按曲耗尽重试。 */
internal fun isVkeysAuthOrRiskFailure(code: Int, message: String): Boolean {
    if (code == 110001) return true
    val normalized = message.trim().lowercase()
    return code == 110000 && ("风控" in normalized || "音源获取失败" in normalized || "未知错误" in normalized)
}

/** 320kbps AAC 仍归标准 AAC 档；不把后端营销名升级为无损/HQ，也不把 AAC 标成 MP3。 */
internal fun audioQualityLabel(quality: AudioQuality, actualUrl: String?): String {
    val file = actualUrl?.substringBefore('?')?.substringAfterLast('/').orEmpty()
    return if (quality == AudioQuality.STANDARD && file.startsWith("C600", ignoreCase = true)) {
        "AAC 高品质"
    } else quality.label
}

/**
 * 只对 QQ 官方域名返回的地址按结构化 URL 核对；不接受 userinfo、畸形端口、
 * 编码绕过或第三方主机。CDN 是否仍接受票据由播放器 HTTP 状态兜底。
 */
internal object AudioStreamCandidate {
    private val officialStreamSuffixes = listOf(
        ".stream.qqmusic.qq.com",
        ".stream.tencentmusic.com",
    )
    private val officialStreamHosts = setOf(
        "stream.qqmusic.qq.com",
        "aqqmusic.tc.qq.com",
    )

    /** 公开给原生取流测试，拒绝任意第三方域名和额外子域。 */
    fun isTrustedHost(host: String): Boolean {
        val normalized = host.trim().lowercase()
        if (normalized.isEmpty() || normalized.endsWith('.')) return false
        if (normalized in officialStreamHosts) return true
        return officialStreamSuffixes.any { suffix ->
            normalized.length > suffix.length && normalized.endsWith(suffix) &&
                normalized.dropLast(suffix.length).matches(Regex("[a-z0-9](?:[a-z0-9-]*[a-z0-9])?"))
        }
    }

    /** JSON 的试听标志既可能是 1/0，也可能是 true/false 或字符串，不让错误类型误判成整曲。 */
    fun isTruthyFlag(value: Any?): Boolean = when (value) {
        is Boolean -> value
        is Number -> value.toDouble() != 0.0
        is String -> value.trim().lowercase() in setOf("1", "true", "yes")
        else -> false
    }

    fun isVkeysAuthOrRiskFailure(code: Int, message: String): Boolean =
        com.ianmusica.android.network.isVkeysAuthOrRiskFailure(code, message)

    fun acceptsCandidate(
        rawUrl: String?,
        requireOfficialHost: Boolean,
        trialFlag: Boolean = false,
    ): AudioCandidateCheck {
        val text = rawUrl?.trim().orEmpty()
        if (text.isEmpty() || titleTrial(text)) return AudioCandidateCheck(false, rejectedAsTrial = true)
        if (trialFlag) return AudioCandidateCheck(false, rejectedAsTrial = true)
        if (!requireOfficialHost) return AudioCandidateCheck(true)
        val uri = runCatching { URI(text) }.getOrNull()
            ?: return AudioCandidateCheck(false, rejectedForHost = true)
        val host = uri.host?.lowercase()
        if (
            uri.isOpaque || uri.rawUserInfo != null || !isTrustedHost(host.orEmpty()) ||
            uri.port != -1 || (uri.scheme != "http" && uri.scheme != "https")
        ) {
            return AudioCandidateCheck(false, rejectedForHost = true)
        }
        return AudioCandidateCheck(true)
    }

    /**
     * 试听对象不只靠黑名单返回码：官方会返回完整前缀的试听 URL，也可能加 is_trial/isTry。
     * RS01 是真 Hi-Res 前缀；RS/TS 在音质报错且带音质专用参数时才是试听，不能按两个字母就误杀普通 MP3。
     * O802 是 Qtunes API 试听 OGG；O801 / O8M1 是完整无损，不按前缀相似度拦截。
     */
    fun isTrialFile(filename: String): Boolean {
        val name = filename.substringBefore('?').substringBefore('#').substringAfterLast('/').trim()
        if (name.isEmpty()) return false
        val base = name.substringBeforeLast('.')
        return base.startsWith("O802", ignoreCase = true) && base.length > 4 ||
            (base.length > 4 && !base.startsWith("RS01", ignoreCase = true) && Regex("(?i)^(RS|TS)\\d{2}").containsMatchIn(base.take(4)))
    }

    private fun titleTrial(url: String): Boolean {
        val noQuery = url.substringBefore('?').substringBefore('#')
        return isTrialFile(noQuery)
    }

    /**
     * 独立解析源可能为不存在的 mid 合成别的歌。要求返回的官方详情链接中的 mid 与请求完全一致，
     * 媒体路径中的 mediaMid 也必须与目录匹配；目录只给了旧 mediaMid 时，匹配媒体文件名本身。
     * 不接受无详情链接、他曲链接、任意其他域名，或目录里明确没有所返回档位的伪链接。
     */
    fun matchesCatalogMedia(
        rawUrl: String?,
        requestedSongmid: String,
        expectedMediaMid: String?,
        availableQualities: List<AudioQuality>?,
        providerLink: String?,
    ): Boolean {
        val mid = requestedSongmid.trim()
        val link = providerLink?.trim().orEmpty()
        if (mid.isEmpty() || link.isEmpty() || !acceptsCandidate(rawUrl, requireOfficialHost = true).accepted) return false
        val providerUri = runCatching { URI(link) }.getOrNull() ?: return false
        val providerHost = providerUri.host?.lowercase().orEmpty()
        if (providerUri.scheme != "https" && providerUri.scheme != "http") return false
        if (providerUri.rawUserInfo != null || providerUri.port != -1) return false
        if (providerHost != "y.qq.com" && providerHost != "i.y.qq.com" && providerHost != "c.y.qq.com") return false
        val detailMid = providerUri.path?.trimEnd('/')?.substringAfterLast('/').orEmpty()
        if (detailMid != mid) return false
        val url = rawUrl!!.trim()
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        val file = uri.path?.substringAfterLast('/').orEmpty()
        val media = expectedMediaMid?.trim().orEmpty()
        if (media.isNotEmpty() && !file.contains(media)) return false
        if (availableQualities.isNullOrEmpty()) return true
        val actual = AudioQuality.fromStreamUrl(url) ?: return false
        return availableQualities.contains(actual)
    }
}
