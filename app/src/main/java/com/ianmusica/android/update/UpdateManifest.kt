package com.ianmusica.android.update

import com.google.gson.annotations.SerializedName

/**
 * 远端更新清单（放在仓库根目录 `update.json`，支持 Gitee / GitHub 双源读取）。
 *
 * 示例：
 * ```json
 * {
 *   "versionCode": 9,
 *   "versionName": "1.0.8",
 *   "downloadUrl": "https://gitee.com/Ianzhyh/IMusic/releases/download/v1.0.8/IMusic-1.0.8.apk",
 *   "githubDownloadUrl": "https://github.com/Ianzhyh/IMusic/releases/download/v1.0.8/IMusic-1.0.8.apk",
 *   "sha256": "7ab0b4db…",
 *   "size": 12529358,
 *   "force": false,
 *   "changelog": "本次更新说明"
 * }
 * ```
 */
data class UpdateManifest(
    /** 必须大于当前 BuildConfig.VERSION_CODE 才算有新版本。 */
    @SerializedName("versionCode") val versionCode: Int = 0,
    /** 展示用版本名，如 "1.0.8"。 */
    @SerializedName("versionName") val versionName: String = "",
    /** 国内优先 APK 直链（Gitee Release 附件；兼容旧版本客户端字段名）。 */
    @SerializedName("downloadUrl") val downloadUrl: String = "",
    /** 海外/兜底 APK 直链（GitHub Release 附件；未填写时自动按同路径/版本号推导）。 */
    @SerializedName("githubDownloadUrl") val githubDownloadUrl: String = "",
    /** APK 的 SHA-256（十六进制，小写），下载完成后比对，不符则拒装。 */
    @SerializedName("sha256") val sha256: String = "",
    /** APK 字节数，用于进度条；0 表示未知（按 Content-Length 兜底）。 */
    @SerializedName("size") val size: Long = 0L,
    /** 是否强制更新（true 时弹窗不可取消）。 */
    @SerializedName("force") val force: Boolean = false,
    /** 更新日志，纯文本，按行展示。 */
    @SerializedName("changelog") val changelog: String = "",
) {
    /** 清单是否可用：版本号有效且至少存在一个有效下载直链。 */
    val isValid: Boolean
        get() = versionCode > 0 && (downloadUrl.isNotBlank() || githubDownloadUrl.isNotBlank())

    /** 推导 GitHub Release 兜底直链（优先取显式字段，其次从 Gitee 直链或 versionName 自动映射）。 */
    fun resolvedGithubDownloadUrl(): String {
        val explicit = githubDownloadUrl.trim()
        if (explicit.isNotBlank()) return explicit
        val primary = downloadUrl.trim()
        if (primary.contains("github.com/", ignoreCase = true)) return primary
        if (primary.contains("gitee.com/", ignoreCase = true) && primary.contains("/releases/download/")) {
            return primary.replace("https://gitee.com/", "https://github.com/", ignoreCase = true)
        }
        val ver = versionName.trim().removePrefix("v").removePrefix("V")
        if (ver.isNotBlank()) {
            return AppUpdateRepository.GITHUB_RELEASE_DOWNLOAD_TEMPLATE.format("v$ver", "IMusic-$ver.apk")
        }
        return ""
    }

    /** 推导 Gitee Release 国内直链（优先取 downloadUrl，否则从 GitHub 直链反向映射）。 */
    fun resolvedGiteeDownloadUrl(): String {
        val primary = downloadUrl.trim()
        if (primary.contains("gitee.com/", ignoreCase = true)) return primary
        val gh = githubDownloadUrl.trim().ifBlank { primary }
        if (gh.contains("github.com/", ignoreCase = true) && gh.contains("/releases/download/")) {
            return gh.replace("https://github.com/", "https://gitee.com/", ignoreCase = true)
        }
        return primary
    }

    /**
     * 按网络区域生成有序候选下载链接列表（自动去重）：
     * - 外网/代理 (`preferGitHub == true`)：GitHub 优先，失败自动回退 Gitee；
     * - 中国网络 (`preferGitHub == false`)：Gitee 优先，Gitee 未上传/不可用时自动回退 GitHub。
     */
    fun candidateDownloadUrls(preferGitHub: Boolean): List<String> {
        val gitee = resolvedGiteeDownloadUrl()
        val github = resolvedGithubDownloadUrl()
        val raw = if (preferGitHub) {
            listOf(github, gitee, downloadUrl.trim())
        } else {
            listOf(gitee, github, downloadUrl.trim())
        }
        return raw.filter { it.isNotBlank() }.distinct()
    }
}
