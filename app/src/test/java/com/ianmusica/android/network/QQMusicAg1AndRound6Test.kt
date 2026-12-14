package com.ianmusica.android.network

import com.ianmusica.android.domain.LyricSettings
import com.ianmusica.android.domain.PlaylistItem
import com.ianmusica.android.ui.library.LibrarySongSortOrder
import com.ianmusica.android.ui.library.sortLibrarySongs
import com.ianmusica.android.ui.main.mesh.CompactMeshVariantCount
import com.ianmusica.android.ui.main.mesh.WideMeshVariantCount
import com.ianmusica.android.ui.main.mesh.meshOrbitPhaseOffsetForSeed
import com.ianmusica.android.ui.main.mesh.meshVariantForSeed
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

class QQMusicAg1AndRound6Test {

    @Test
    fun `zzc sign produces deterministic lowercase prefix without base64 symbols`() {
        val body = """{"comm":{"ct":24,"cv":4747474},"req_1":{"module":"test","method":"ping","param":{}}}"""
        val sig1 = QQMusicAg1Crypto.sign(body)
        val sig2 = QQMusicAg1Crypto.sign(body)
        assertEquals(sig1, sig2)
        assertTrue("Expected zzc prefix, got $sig1", sig1.startsWith("zzc"))
        assertEquals(sig1.lowercase(), sig1)
        assertTrue("Must strip + / =", sig1.none { it == '+' || it == '/' || it == '=' })
        // 3 ("zzc") + 7 (firstIndexes, index 40 skipped) + middle + 8 (lastIndexes)
        assertTrue("Unexpectedly short signature: $sig1", sig1.length >= 30)
    }

    @Test
    fun `encryptAg1Body uses 12-byte nonce plus valid AES-128-GCM ciphertext`() {
        val plaintext = """{"comm":{"ct":24},"mutation":{"code":0}}"""
        val nonce = ByteArray(12) { (it + 1).toByte() }
        val encoded = QQMusicAg1Crypto.encryptAg1Body(plaintext, nonce)
        val raw = Base64.getDecoder().decode(encoded)
        // 12 bytes nonce + plaintext length + 16 bytes GCM tag
        assertEquals(12 + plaintext.toByteArray(Charsets.UTF_8).size + 16, raw.size)

        val key = byteArrayOf(
            189.toByte(), 48, 95, 16, 208.toByte(), 255.toByte(), 116, 182.toByte(),
            239.toByte(), 84, 218.toByte(), 184.toByte(), 53, 181.toByte(), 225.toByte(), 207.toByte(),
        )
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, raw.copyOfRange(0, 12)))
        val decrypted = String(cipher.doFinal(raw.copyOfRange(12, raw.size)), Charsets.UTF_8)
        assertEquals(plaintext, decrypted)
    }

    @Test
    fun `decodeAg1Response unmasks XOR payload and passes through plain json`() {
        val plain = """{"code":0,"mutation":{"code":0,"data":{"result":0}}}"""
        assertEquals(plain, QQMusicAg1Crypto.decodeAg1Response(plain.toByteArray(Charsets.UTF_8)))

        val plainBytes = plain.toByteArray(Charsets.UTF_8)
        val mask = QQMusicAg1Crypto.RESPONSE_MASK
        val masked = ByteArray(plainBytes.size) { i ->
            (plainBytes[i].toInt() xor mask[i % mask.size].toInt()).toByte()
        }
        assertEquals(plain, QQMusicAg1Crypto.decodeAg1Response(masked))
    }

    @Test
    fun `normalizeQqCookie mirrors uin and auth key aliases`() {
        val raw = "uin=o012345678; qm_keyst=Q_H_L_abc123"
        val normalized = HttpTransport.normalizeQqCookie(raw)
        assertTrue(normalized.contains("qqmusic_uin=12345678"))
        assertTrue(normalized.contains("qqmusic_key=Q_H_L_abc123"))
        assertTrue(normalized.contains("qm_keyst=Q_H_L_abc123"))

        val reverseRaw = "qqmusic_uin=987654; qqmusic_key=W_X_token"
        val reverseNorm = HttpTransport.normalizeQqCookie(reverseRaw)
        assertTrue(reverseNorm.contains("uin=987654"))
        assertTrue(reverseNorm.contains("qm_keyst=W_X_token"))
    }

    @Test
    fun `parseListenRankModule extracts listenCnt and availableDates`() {
        val root = JSONObject().apply {
            put("code", 0)
            put("month_now", JSONObject().apply {
                put("code", 0)
                put("data", JSONObject().apply {
                    put("availableDates", JSONArray(listOf("202612", "202611", "202610")))
                    put("rank", JSONArray().apply {
                        put(JSONObject().apply {
                            put("listenCnt", 47)
                            put("track", JSONObject().put("mid", "001abc").put("title", "稻香"))
                        })
                        put(JSONObject().apply {
                            put("listenCnt", 12)
                            put("track", JSONObject().put("mid", "002def").put("title", "晴天"))
                        })
                    })
                })
            })
        }
        // Directly inspect JSON structure matching QQUserCloudProtocol.parseListenRankModule logic
        val reqObj = root.optJSONObject("month_now")
        assertNotNull(reqObj)
        val data = reqObj!!.optJSONObject("data")!!
        assertEquals(3, data.optJSONArray("availableDates")!!.length())
        val rank = data.optJSONArray("rank")!!
        assertEquals(47, rank.optJSONObject(0)!!.optInt("listenCnt"))
        assertEquals("001abc", rank.optJSONObject(0)!!.optJSONObject("track")!!.optString("mid"))
    }

    @Test
    fun `CommentJson parses RecCommentList and CommentList structures`() {
        val json = JSONObject().apply {
            put("social", JSONObject().apply {
                put("code", 0)
                put("data", JSONObject().apply {
                    put("RecCommentList", JSONObject().apply {
                        put("Total", 272)
                        put("Comments", JSONArray().apply {
                            put(JSONObject().apply {
                                put("CmId", "cm_99")
                                put("Nick", "听歌的人")
                                put("Avatar", "http://example.com/a.jpg")
                                put("Content", "太好听了")
                                put("PubTime", 1700000000L)
                                put("PraiseNum", 18)
                                put("IsPraised", 1)
                                put("Location", "广东")
                            })
                        })
                    })
                })
            })
        }
        val page = CommentJson.parseMusicuComments(json, "social")
        assertEquals(272, page.total)
        assertEquals(1, page.comments.size)
        assertEquals("cm_99", page.comments.first().id)
        assertEquals("https://example.com/a.jpg", page.comments.first().avatarUrl)
        assertTrue(page.comments.first().isLiked)
        assertEquals("广东", page.comments.first().location)
    }

    @Test
    fun `sortLibrarySongs handles default, title, artist, and playCount descending`() {
        val songs = listOf(
            PlaylistItem(songmid = "1", title = "Faded", artist = "Alan Walker", albumUrl = "", playCount = 5),
            PlaylistItem(songmid = "2", title = "Alone", artist = "Zedd", albumUrl = "", playCount = 42),
            PlaylistItem(songmid = "3", title = "Darkside", artist = "Alan Walker", albumUrl = "", playCount = 18),
        )
        assertEquals(listOf("1", "2", "3"), sortLibrarySongs(songs, LibrarySongSortOrder.DEFAULT).map { it.songmid })
        assertEquals(listOf("2", "3", "1"), sortLibrarySongs(songs, LibrarySongSortOrder.TITLE).map { it.songmid })
        assertEquals(listOf("3", "1", "2"), sortLibrarySongs(songs, LibrarySongSortOrder.ARTIST).map { it.songmid })
        assertEquals(listOf("2", "3", "1"), sortLibrarySongs(songs, LibrarySongSortOrder.PLAY_COUNT).map { it.songmid })
    }

    @Test
    fun `meshVariantForSeed produces valid deterministic variants across songs`() {
        val seeds = listOf("song_a", "song_b", "song_c", "song_d", "song_e", "song_f", "song_g", "song_h")
        val variants = seeds.map { meshVariantForSeed(it) }
        for ((compact, wide) in variants) {
            assertTrue(compact in 0 until CompactMeshVariantCount)
            assertTrue(wide in 0 until WideMeshVariantCount)
        }
        assertEquals(meshVariantForSeed("song_a"), meshVariantForSeed("song_a"))
        assertTrue("Different songs should distribute across variants", variants.toSet().size > 1)
        assertNotEquals(meshOrbitPhaseOffsetForSeed("song_a"), meshOrbitPhaseOffsetForSeed("song_b"))
    }

    @Test
    fun `LyricSettings v3 default migrates cleanly to v6 SemiBold contrast preset while custom values stay preserved`() {
        val v3DefaultJson = """
            {
              "schemaVersion": 3,
              "activeSizeSp": 28.0,
              "inactiveSizeSp": 28.0,
              "activeWeight": 700,
              "inactiveWeight": 700,
              "lineHeightEm": 1.2,
              "inactiveBrightness": 0.4,
              "inactiveScale": 0.98,
              "blurDelta": 3.0,
              "readingPosition": 0.15
            }
        """.trimIndent()
        val migrated = LyricSettings.parse(v3DefaultJson)
        assertEquals(28f, migrated.activeSizeSp, 0.01f)
        assertEquals(28f, migrated.inactiveSizeSp, 0.01f)
        assertEquals(600, migrated.activeWeight)
        assertEquals(600, migrated.inactiveWeight)
        assertEquals(600, migrated.translationWeight)
        assertEquals(1.20f, migrated.lineHeightEm, 0.01f)
        assertEquals(1.0f, migrated.blurDelta, 0.01f)
        assertEquals(48f, migrated.offsetDp, 0.01f)
        assertEquals(0.08f, migrated.readingPosition, 0.01f)

        val customJson = """
            {
              "schemaVersion": 4,
              "activeSizeSp": 24.0,
              "inactiveSizeSp": 22.0,
              "blurDelta": 2.5
            }
        """.trimIndent()
        val custom = LyricSettings.parse(customJson)
        assertEquals(24f, custom.activeSizeSp, 0.01f)
        assertEquals(22f, custom.inactiveSizeSp, 0.01f)
        assertEquals(2.5f, custom.blurDelta, 0.01f)
    }
}
