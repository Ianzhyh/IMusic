package com.ianmusica.android.update

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 更新清单解析契约：远端 `update.json` 字段名与本地 [UpdateManifest] 必须一一对应，
 * 否则 R8 混淆或字段改名会让「检查更新」静默失效（永远解析不出可用清单）。
 */
class UpdateManifestTest {

    private val gson = Gson()

    @Test
    fun `完整清单解析出全部字段`() {
        val json = """
            {
              "versionCode": 12,
              "versionName": "1.2",
              "downloadUrl": "https://gitee.com/o/r/releases/download/v1.2/IMusic-1.2.apk",
              "sha256": "7ab0b4db6b700dc6d2a704a92d8d893c558b308fc84b8cadf849c72e498cecf7",
              "size": 10496256,
              "force": true,
              "changelog": "修复搜索页键盘间距\n统一加载图标"
            }
        """.trimIndent()

        val manifest = gson.fromJson(json, UpdateManifest::class.java)

        assertEquals(12, manifest.versionCode)
        assertEquals("1.2", manifest.versionName)
        assertTrue(manifest.downloadUrl.endsWith("IMusic-1.2.apk"))
        assertEquals(10496256L, manifest.size)
        assertTrue(manifest.force)
        assertTrue(manifest.changelog.contains("键盘间距"))
        assertTrue(manifest.isValid)
    }

    @Test
    fun `缺 versionCode 或 downloadUrl 时清单不可用`() {
        val noVersion = gson.fromJson(
            """{"versionName":"1.2","downloadUrl":"https://x/y.apk"}""",
            UpdateManifest::class.java,
        )
        val noUrl = gson.fromJson(
            """{"versionCode":2,"versionName":"1.1"}""",
            UpdateManifest::class.java,
        )
        val blankUrl = gson.fromJson(
            """{"versionCode":2,"downloadUrl":"  "}""",
            UpdateManifest::class.java,
        )

        assertFalse(noVersion.isValid)
        assertFalse(noUrl.isValid)
        assertFalse(blankUrl.isValid)
    }

    @Test
    fun `缺省字段取默认值且不影响可用性`() {
        val manifest = gson.fromJson(
            """{"versionCode":3,"downloadUrl":"https://x/y.apk"}""",
            UpdateManifest::class.java,
        )

        assertEquals("", manifest.versionName)
        assertEquals("", manifest.sha256)
        assertEquals(0L, manifest.size)
        assertFalse(manifest.force)
        assertTrue(manifest.isValid)
    }

    @Test
    fun `空 JSON 解析出零值清单`() {
        val manifest = gson.fromJson("{}", UpdateManifest::class.java)
        assertFalse(manifest.isValid)
        assertEquals(0, manifest.versionCode)
    }
}
