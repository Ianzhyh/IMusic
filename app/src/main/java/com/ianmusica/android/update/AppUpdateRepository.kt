package com.ianmusica.android.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.content.FileProvider
import com.google.gson.Gson
import com.ianmusica.android.BuildConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext

/** 更新检查结果。 */
sealed interface UpdateCheckResult {
    /** 清单拉到了，但没有比当前版本更新的版本。 */
    data object UpToDate : UpdateCheckResult

    /** 有新版本。 */
    data class Available(val manifest: UpdateManifest) : UpdateCheckResult

    /** 检查失败（网络 / 清单格式 / 地址未配置）。 */
    data class Failed(val message: String) : UpdateCheckResult
}

/** 下载进度回调：已下载字节 / 总字节（总字节未知时为 0）。 */
typealias DownloadProgress = (downloaded: Long, total: Long) -> Unit

/**
 * 应用内更新：读 Gitee 仓库里的 `update.json` 清单 → 下载 Release 附件 APK → SHA-256 校验 → 调系统安装器。
 *
 * - 清单与 APK 都走 Gitee 公开直链，**免鉴权、免验证码**（实测附件直链用 OkHttp UA 可直接取到二进制）。
 * - 必须用独立 OkHttpClient，**绝不能复用 HttpTransport.okHttpClient** —— 后者会给任意请求追加用户的 QQ Cookie。
 * - 安装走 `FileProvider` + `ACTION_VIEW`，需要 `REQUEST_INSTALL_PACKAGES` 权限（Manifest 已声明）。
 */
@Singleton
class AppUpdateRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    companion object {
        private const val TAG = "AppUpdateRepository"

        /**
         * 更新清单地址：Gitee 仓库根目录 `update.json` 的 raw 直链（公开仓库免鉴权）。
         *
         * 发版流程：把新 APK 传到 Gitee Release → 改仓库根目录 `update.json` 的
         * versionCode / versionName / downloadUrl / sha256 → 推送即可，无需改代码重新打包。
         */
        const val UPDATE_MANIFEST_URL =
            "https://gitee.com/Ianzhyh/IMusic/raw/master/update.json"

        /** Gitee Release 附件直链模板（填清单里的 downloadUrl 时用）。 */
        const val RELEASE_DOWNLOAD_TEMPLATE =
            "https://gitee.com/Ianzhyh/IMusic/releases/download/%1\$s/%2\$s"

        private const val DOWNLOAD_DIR = "update"
        private const val APK_FILE_NAME = "IMusic-update.apk"
    }

    private val gson = Gson()

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    /** 当前安装的版本号（与 [BuildConfig.VERSION_CODE] 一致）。 */
    val currentVersionCode: Int get() = BuildConfig.VERSION_CODE
    val currentVersionName: String get() = BuildConfig.VERSION_NAME

    /** 地址是否还是占位符（未配置时直接短路，不去请求一个必然 404 的地址）。 */
    val isConfigured: Boolean
        get() = !UPDATE_MANIFEST_URL.contains("OWNER/REPO")

    /** 拉清单并判断是否有新版本。 */
    suspend fun checkForUpdate(): UpdateCheckResult = withContext(Dispatchers.IO) {
        if (!isConfigured) {
            return@withContext UpdateCheckResult.Failed("更新地址未配置")
        }
        runCatching {
            val request = Request.Builder()
                .url(UPDATE_MANIFEST_URL)
                // Gitee raw 直链对 UA 不敏感，但显式带上可避免个别 CDN 返回 HTML 验证页
                .header("User-Agent", "IMusic/${BuildConfig.VERSION_NAME} (Android)")
                .header("Accept", "application/json")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@use UpdateCheckResult.Failed("清单请求失败：HTTP ${response.code}")
                }
                val body = response.body?.string().orEmpty()
                if (body.isBlank()) {
                    return@use UpdateCheckResult.Failed("清单为空")
                }
                val manifest = runCatching { gson.fromJson(body, UpdateManifest::class.java) }
                    .getOrNull()
                    ?: return@use UpdateCheckResult.Failed("清单解析失败")
                if (!manifest.isValid) {
                    return@use UpdateCheckResult.Failed("清单缺少 versionCode 或 downloadUrl")
                }
                if (manifest.versionCode > currentVersionCode) {
                    UpdateCheckResult.Available(manifest)
                } else {
                    UpdateCheckResult.UpToDate
                }
            }
        }.getOrElse { error ->
            Log.w(TAG, "checkForUpdate failed", error)
            UpdateCheckResult.Failed(error.message ?: "检查更新失败")
        }
    }

    /**
     * 下载 APK 到应用私有目录并校验 SHA-256。
     *
     * @return 校验通过的 APK 文件；失败时抛异常（调用方负责提示）。
     */
    suspend fun downloadApk(
        manifest: UpdateManifest,
        onProgress: DownloadProgress = { _, _ -> },
    ): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, DOWNLOAD_DIR).apply { mkdirs() }
        // 旧包先删，避免残留文件被当成新下载
        dir.listFiles()?.forEach { it.delete() }
        val target = File(dir, APK_FILE_NAME)

        val request = Request.Builder()
            .url(manifest.downloadUrl)
            .header("User-Agent", "IMusic/${BuildConfig.VERSION_NAME} (Android)")
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                error("下载失败：HTTP ${response.code}")
            }
            val body = response.body ?: error("下载失败：响应为空")
            val total = body.contentLength().takeIf { it > 0 } ?: manifest.size
            var downloaded = 0L
            body.byteStream().use { input ->
                FileOutputStream(target).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        // 支持协程取消（用户取消下载时立刻中断）
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        onProgress(downloaded, total)
                    }
                    output.flush()
                }
            }
        }

        // SHA-256 校验：清单给了就必须匹配，防止 CDN 劫持或下载损坏装不上
        if (manifest.sha256.isNotBlank()) {
            val actual = sha256(target)
            if (!actual.equals(manifest.sha256.trim(), ignoreCase = true)) {
                target.delete()
                error("校验失败：APK 与清单 SHA-256 不一致")
            }
        }
        target
    }

    /**
     * 调系统安装器安装 APK。
     *
     * Android 8.0+ 需要用户授予「安装未知应用」权限，未授予时返回 false，调用方应引导用户去设置页开启。
     */
    fun install(context: Context, apk: File): Boolean {
        if (!apk.exists() || apk.length() <= 0L) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            return false
        }
        val uri: Uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apk,
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrElse { error ->
            Log.w(TAG, "install failed", error)
            false
        }
    }

    /** 引导用户开启「安装未知应用」权限。 */
    fun openInstallPermissionSettings(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val intent = Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
