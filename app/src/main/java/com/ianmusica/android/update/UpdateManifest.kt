package com.ianmusica.android.update

import com.google.gson.annotations.SerializedName

/**
 * 远端更新清单（放在 Gitee 仓库里的 `update.json`，通过 raw 直链读取）。
 *
 * 示例：
 * ```json
 * {
 *   "versionCode": 2,
 *   "versionName": "1.1",
 *   "downloadUrl": "https://gitee.com/OWNER/REPO/releases/download/v1.1/IMusic-1.1.apk",
 *   "sha256": "7ab0b4db…",
 *   "size": 10496256,
 *   "force": false,
 *   "changelog": "修复搜索页键盘间距"
 * }
 * ```
 */
data class UpdateManifest(
    /** 必须大于当前 BuildConfig.VERSION_CODE 才算有新版本。 */
    @SerializedName("versionCode") val versionCode: Int = 0,
    /** 展示用版本名，如 "1.1"。 */
    @SerializedName("versionName") val versionName: String = "",
    /** APK 直链（Gitee Release 附件）。 */
    @SerializedName("downloadUrl") val downloadUrl: String = "",
    /** APK 的 SHA-256（十六进制，小写），下载完成后比对，不符则拒装。 */
    @SerializedName("sha256") val sha256: String = "",
    /** APK 字节数，用于进度条；0 表示未知（按 Content-Length 兜底）。 */
    @SerializedName("size") val size: Long = 0L,
    /** 是否强制更新（true 时弹窗不可取消）。 */
    @SerializedName("force") val force: Boolean = false,
    /** 更新日志，纯文本，按行展示。 */
    @SerializedName("changelog") val changelog: String = "",
) {
    /** 清单是否可用：版本号有效且下载直链非空。 */
    val isValid: Boolean
        get() = versionCode > 0 && downloadUrl.isNotBlank()
}
