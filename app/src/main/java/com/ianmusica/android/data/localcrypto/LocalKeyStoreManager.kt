package com.ianmusica.android.data.localcrypto

import android.content.Context
import com.ianmusica.android.di.ApplicationScope
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** 读取历史导入过的离线密钥库（只读、静默生效），用于自动解得 STag / musicex 等需要 ekey 的文件。 */
@Singleton
class LocalKeyStoreManager @Inject constructor(
    @ApplicationContext private val context: Context,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val jsonFile = File(context.filesDir, "local_ekeys.json")

    @Volatile private var records: List<LocalKeyRecord> = emptyList()

    init { scope.launch(Dispatchers.IO) { loadPersisted() } }

    private fun loadPersisted() {
        val list = ArrayList<LocalKeyRecord>()
        runCatching {
            if (jsonFile.exists()) {
                val root = org.json.JSONObject(jsonFile.readText(Charsets.UTF_8))
                val arr = root.optJSONArray("records") ?: org.json.JSONArray()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    list.add(LocalKeyRecord(o.optString("p", ""), o.optString("k", "")))
                }
            }
        }
        records = list
    }

    fun findEkey(track: EncryptedTrack): String? = LocalKeyStoreMatcher.match(track, records)
}
