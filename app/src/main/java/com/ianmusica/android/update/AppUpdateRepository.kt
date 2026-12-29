package com.ianmusica.android.update

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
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
import java.util.Locale
import java.util.TimeZone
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

private val CHINA_MAINLAND_TIMEZONE_IDS = setOf(
    "Asia/Shanghai",
    "Asia/Chongqing",
    "Asia/Chungking",
    "Asia/Harbin",
    "Asia/Urumqi",
    "Asia/Kashgar",
    "PRC",
    "CTT",
)

/**
 * 判断当前网络环境是否应优先使用 GitHub 镜像：
 * - 处于活跃 VPN / 外网代理时优先 GitHub；
 * - 时区位于中国大陆（`Asia/Shanghai` 等）且区域为 CN 且未开 VPN → 优先 Gitee（中国直连）；
 * - 其他海外地区/时区 → 默认优先 GitHub。
 * 任一源不可用或 Gitee 尚未上传 APK 时，都会自动无缝回退到另一源。
 */
internal fun shouldPreferGitHubMirror(
    countryCode: String,
    timeZoneId: String,
    hasActiveVpn: Boolean,
): Boolean {
    if (hasActiveVpn) return true
    val isChinaTz = timeZoneId in CHINA_MAINLAND_TIMEZONE_IDS
    val isChinaCountry = countryCode.equals("CN", ignoreCase = true)
    return !(isChinaTz && (isChinaCountry || countryCode.isBlank()))
}

/** 按首选源生成更新清单拉取顺序（主源失败自动回退备用源）。 */
internal fun orderedManifestUrls(preferGitHub: Boolean): List<String> =
    if (preferGitHub) {
        listOf(
            AppUpdateRepository.GITHUB_MANIFEST_URL,
            AppUpdateRepository.UPDATE_MANIFEST_URL,
        )
    } else {
        listOf(
            AppUpdateRepository.UPDATE_MANIFEST_URL,
            AppUpdateRepository.GITHUB_MANIFEST_URL,
        )
    }

/**
 * 判断响应 Content-Type 是否明确为 HTML 错误/登录页而非 APK 二进制流
 * （Gitee 附件未上传或 404 跳转页偶尔会以 HTTP 200 返回 text/html）。
 */
internal fun isInvalidApkContentType(contentType: String?): Boolean {
    if (contentType.isNullOrBlank()) return false
    val lower = contentType.lowercase(Locale.ROOT)
    return lower.contains("text/html") || lower.contains("application/xhtml")
}

/**
 * 应用内更新（支持 Gitee + GitHub 智能双源路由与自动兜底）：
 * - 中国网络默认走 Gitee 直连，若 Gitee 尚未上传 APK 或不可达则自动无缝切换至 GitHub APK；
 * - 外网 / 活跃 VPN 用户默认走 GitHub，若不可达自动回退 Gitee；
 * - 必须用独立 OkHttpClient，**绝不能复用 HttpTransport.okHttpClient** —— 后者会给任意请求追加用户的 QQ Cookie。
 * - 安装走 `FileProvider` + `ACTION_VIEW`，需要 `REQUEST_INSTALL_PACKAGES` 权限（Manifest 已声明）。
 */
@Singleton
class AppUpdateRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    companion object {
        private const val TAG = "AppUpdateRepository"

        /** 国内主清单地址：Gitee 仓库根目录 `update.json` raw 直链。 */
        const val UPDATE_MANIFEST_URL =
            "https://gitee.com/Ianzhyh/IMusic/raw/master/update.json"

        /** 海外/兜底清单地址：GitHub 仓库根目录 `update.json` raw 直链。 */
        const val GITHUB_MANIFEST_URL =
            "https://raw.githubusercontent.com/Ianzhyh/IMusic/master/update.json"

        /** Gitee Release 附件直链模板。 */
        const val RELEASE_DOWNLOAD_TEMPLATE =
            "https://gitee.com/Ianzhyh/IMusic/releases/download/%1\$s/%2\$s"

        /** GitHub Release 附件直链模板。 */
        const val GITHUB_RELEASE_DOWNLOAD_TEMPLATE =
            "https://github.com/Ianzhyh/IMusic/releases/download/%1\$s/%2\$s"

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

    /** 最近一次清单拉取命中的镜像倾向（若主源挂掉而副源成功，下载阶段直接沿用可用源）。 */
    @Volatile
    private var lastSucceededWithGitHub: Boolean? = null

    /** 当前安装的版本号（与 [BuildConfig.VERSION_CODE] 一致）。 */
    val currentVersionCode: Int get() = BuildConfig.VERSION_CODE
    val currentVersionName: String get() = BuildConfig.VERSION_NAME

    /** 地址是否还是占位符（未配置时直接短路，不去请求一个必然 404 的地址）。 */
    val isConfigured: Boolean
        get() = !UPDATE_MANIFEST_URL.contains("OWNER/REPO")

    private fun detectPreferGitHub(): Boolean {
        val hasVpn = runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val active = cm?.activeNetwork
            val caps = active?.let { cm.getNetworkCapabilities(it) }
            caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        }.getOrDefault(false)
        val country = Locale.getDefault().country.orEmpty()
        val tzId = TimeZone.getDefault().id.orEmpty()
        return shouldPreferGitHubMirror(country, tzId, hasVpn)
    }

    /** 拉清单并判断是否有新版本（按中国网/外网智能选源，主源失败自动回退另一源）。 */
    suspend fun checkForUpdate(): UpdateCheckResult = withContext(Dispatchers.IO) {
        if (!isConfigured) {
            return@withContext UpdateCheckResult.Failed("更新地址未配置")
        }
        val preferGitHub = detectPreferGitHub()
        val urls = orderedManifestUrls(preferGitHub)
        var lastError = "检查更新失败"

        for (manifestUrl in urls) {
            coroutineContext.ensureActive()
            val attempt = runCatching {
                val request = Request.Builder()
                    .url(manifestUrl)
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
                    lastSucceededWithGitHub = manifestUrl.contains("githubusercontent.com", ignoreCase = true)
                    if (manifest.versionCode > currentVersionCode) {
                        UpdateCheckResult.Available(manifest)
                    } else {
                        UpdateCheckResult.UpToDate
                    }
                }
            }.getOrElse { error ->
                Log.w(TAG, "checkForUpdate failed for $manifestUrl", error)
                UpdateCheckResult.Failed(error.message ?: "检查更新失败")
            }

            if (attempt !is UpdateCheckResult.Failed) {
                return@withContext attempt
            }
            lastError = attempt.message
            Log.i(TAG, "Manifest mirror failed ($manifestUrl): $lastError, trying fallback")
        }

        UpdateCheckResult.Failed(lastError)
    }

    /**
     * 下载 APK 到应用私有目录并校验 SHA-256：
     * - 中国网络默认优先 Gitee，若 Gitee 未上传（404 / HTML 页 / 超时）自动无缝回退 GitHub；
     * - 外网 / 活跃 VPN 用户默认优先 GitHub，若不可达自动回退 Gitee。
     *
     * @return 校验通过的 APK 文件；全部候选源失败时抛异常（调用方负责提示）。
     */
    suspend fun downloadApk(
        manifest: UpdateManifest,
        onProgress: DownloadProgress = { _, _ -> },
    ): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, DOWNLOAD_DIR).apply { mkdirs() }
        // 旧包先删，避免残留文件被当成新下载
        dir.listFiles()?.forEach { it.delete() }
        val target = File(dir, APK_FILE_NAME)

        val preferGitHub = lastSucceededWithGitHub ?: detectPreferGitHub()
        val candidateUrls = manifest.candidateDownloadUrls(preferGitHub)
        if (candidateUrls.isEmpty()) {
            error("下载失败：无有效下载地址")
        }

        var lastFailure: Exception? = null
        for ((index, url) in candidateUrls.withIndex()) {
            coroutineContext.ensureActive()
            if (target.exists()) target.delete()
            if (index > 0) {
                // 切到备用源时归零进度条，避免 UI 停留在上一次失败的残余进度
                onProgress(0L, manifest.size)
            }
            try {
                downloadSingleUrl(url, manifest, target, onProgress)
                return@withContext target
            } catch (e: kotlinx.coroutines.CancellationException) {
                target.delete()
                throw e
            } catch (e: Exception) {
                target.delete()
                lastFailure = e
                Log.w(TAG, "APK mirror failed ($url): ${e.message}, remaining=${candidateUrls.lastIndex - index}")
            }
        }
        throw lastFailure ?: IllegalStateException("下载失败")
    }

    private suspend fun downloadSingleUrl(
        url: String,
        manifest: UpdateManifest,
        target: File,
        onProgress: DownloadProgress,
    ) {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "IMusic/${BuildConfig.VERSION_NAME} (Android)")
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                error("下载失败：HTTP ${response.code}")
            }
            val contentType = response.header("Content-Type")
            if (isInvalidApkContentType(contentType)) {
                error("下载失败：远端返回网页而非安装包（附件可能尚未上传）")
            }
            val body = response.body ?: error("下载失败：响应为空")
            val total = body.contentLength().takeIf { it > 0 } ?: manifest.size
            var downloaded = 0L
            body.byteStream().use { input ->
                FileOutputStream(target).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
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

        if (!target.exists() || target.length() <= 0L) {
            error("下载失败：安装包为空")
        }

        // SHA-256 校验：清单给了就必须匹配，防止 CDN 劫持、未上传错误页或下载损坏
        if (manifest.sha256.isNotBlank()) {
            val actual = sha256(target)
            if (!actual.equals(manifest.sha256.trim(), ignoreCase = true)) {
                target.delete()
                error("校验失败：APK 与清单 SHA-256 不一致")
            }
        }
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
