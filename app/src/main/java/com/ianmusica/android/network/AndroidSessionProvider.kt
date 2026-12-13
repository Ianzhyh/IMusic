package com.ianmusica.android.network

import android.content.Context
import android.util.Log
import com.ianmusica.android.di.ApplicationScope
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Android 设备匿名会话（`uid` + `sid`）管理器。
 *
 * 对齐 `qqmusic_api/utils/android_session.py::AndroidSessionManager`：
 * - 首次请求用 `caller=2`，跨自然日保活刷新用 `caller=1`；
 * - 会话按自然日过期（不是 24 小时滚动），跨日后刷新一次；
 * - 落 SharedPreferences 持久化，进程重启后仍可复用；
 * - 刷新并发安全（Mutex + 双检），失败静默返回旧值。
 *
 * 这个东西是「听歌流水上报能不能被官方记到账」的关键之一：`stat6` 侧用 `uid`
 * 关联本次播放行为，缺了它服务端只能看到一条无归属的流水。
 */
@Singleton
class AndroidSessionProvider @Inject constructor(
    @ApplicationContext private val context: Context,
    private val qimeiProvider: QimeiProvider,
    private val jsonParser: QQMusicJsonParser,
    @ApplicationScope private val scope: CoroutineScope,
) {

    companion object {
        private const val TAG = "AndroidSession"
        private const val PREFS = "ianmusic_device"
        private const val KEY_UID = "session_uid"
        private const val KEY_SID = "session_sid"
        private const val KEY_SAVED_AT = "session_saved_at"
        private const val SESSION_URL = "https://u.y.qq.com/cgi-bin/musicu.fcg"

        /** 首次获取会话时的官方 caller 值。 */
        const val CALLER_FIRST = 2

        /** 跨日保活刷新时的官方 caller 值。 */
        const val CALLER_REFRESH = 1
    }

    /** 不可变会话值。 */
    data class AndroidSession(
        val uid: String,
        val sid: String,
        val savedAtSeconds: Long,
    ) {
        /** 是否在「当前自然日」获取或刷新。 */
        fun savedToday(nowMillis: Long = System.currentTimeMillis()): Boolean =
            dayKey(savedAtSeconds * 1000L) == dayKey(nowMillis)

        private fun dayKey(millis: Long): String =
            SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(millis))
    }

    private val prefs by lazy { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }
    private val lock = Mutex()
    private val refreshing = AtomicBoolean(false)

    @Volatile
    private var cached: AndroidSession? = null

    init {
        val uid = prefs.getString(KEY_UID, "").orEmpty()
        val sid = prefs.getString(KEY_SID, "").orEmpty()
        val savedAt = prefs.getLong(KEY_SAVED_AT, 0L)
        if (uid.isNotEmpty() && sid.isNotEmpty() && savedAt > 0L) {
            cached = AndroidSession(uid, sid, savedAt)
            jsonParser.updateAndroidSession(uid, sid)
        }
        scope.launch { ensure() }
    }

    /** 最近一次可用的会话（可能为 null，例如首次启动且网络不可用）。 */
    val current: AndroidSession? get() = cached

    /** 上报等场景只需要 uid，缺省返回空串。 */
    val uidOrEmpty: String get() = cached?.uid.orEmpty()

    /**
     * 确保会话可用：当天缓存直接复用，跨日刷新一次。
     *
     * 失败时返回旧值（可能为 null），不抛异常。
     */
    suspend fun ensure(): AndroidSession? {
        cached?.takeIf { it.savedToday() }?.let { return it }
        if (!refreshing.compareAndSet(false, true)) return cached
        try {
            lock.withLock {
                cached?.takeIf { it.savedToday() }?.let { return it }
                val stale = cached
                return runCatching {
                    fetch(stale, if (stale == null) CALLER_FIRST else CALLER_REFRESH)
                }.onFailure { Log.w(TAG, "会话刷新失败, 沿用旧值", it) }
                    .getOrNull() ?: stale
            }
        } finally {
            refreshing.set(false)
        }
    }

    private suspend fun fetch(stale: AndroidSession?, caller: Int): AndroidSession =
        withContext(Dispatchers.IO) {
            // 与上游 android_session.py:131 一致：冷启动先等待 QIMEI 刷新，避免无指纹发 GetSession。
            runCatching { qimeiProvider.refreshIfNeeded() }
            val device = qimeiProvider.device
            val body = JSONObject().apply {
                put(
                    "comm",
                    jsonParser.buildAndroidCommJson().apply {
                        put("ct", "11")
                        put("cv", "20090008")
                        put("v", "20090008")
                        put("chid", "10003505")
                        put("tmeAppID", "qqmusic")
                        // 会话获取阶段不能带已有会话，否则服务端会直接回旧 sid。
                        remove("uid")
                        remove("sid")
                    },
                )
                put("req_0", JSONObject().apply {
                    put("module", "music.getSession.session")
                    put("method", "GetSession")
                    put("param", JSONObject().apply {
                        put("uid", stale?.uid.orEmpty())
                        put("vkey", 0)
                        put("caller", caller)
                    })
                })
            }

            val connection = (URL(SESSION_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = 15_000
                doOutput = true
                setRequestProperty("User-Agent", device.userAgent)
                setRequestProperty("Referer", "https://y.qq.com/")
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
            val text = try {
                connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                val stream = if (connection.responseCode in 200..299) connection.inputStream else connection.errorStream
                stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            } finally {
                connection.disconnect()
            }
            if (text.isBlank()) throw IllegalStateException("GetSession 响应为空")

            val session = JSONObject(text)
                .optJSONObject("req_0")
                ?.optJSONObject("data")
                ?.optJSONObject("session")
                ?: throw IllegalStateException("GetSession 响应缺少 session")

            val uid = session.opt("uid").let { value ->
                when (value) {
                    is Int -> value.toString()
                    is Long -> value.toString()
                    is String -> value
                    else -> null
                }
            }?.takeIf { it.isNotEmpty() && it != "0" }
                ?: throw IllegalStateException("GetSession 响应缺少有效 uid")
            val sid = session.optString("sid", "").takeIf { it.isNotEmpty() }
                ?: throw IllegalStateException("GetSession 响应缺少有效 sid")

            val savedAt = System.currentTimeMillis() / 1000L
            AndroidSession(uid, sid, savedAt).also {
                cached = it
                jsonParser.updateAndroidSession(uid, sid)
                prefs.edit()
                    .putString(KEY_UID, uid)
                    .putString(KEY_SID, sid)
                    .putLong(KEY_SAVED_AT, savedAt)
                    .apply()
                Log.i(TAG, "会话刷新成功 uid=${uid.take(6)}… caller=$caller")
            }
        }
}

