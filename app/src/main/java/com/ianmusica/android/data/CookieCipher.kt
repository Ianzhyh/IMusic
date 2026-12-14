package com.ianmusica.android.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Log
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * QQ 音乐登录 Cookie 的本地加密存储。
 *
 * QQ 音乐 Cookie 等价于账号票据（`qm_keyst` 可直接调用写接口），不能明文落盘。
 * 这里用 Android Keystore 里的 AES-256-GCM 密钥加密后再写入 DataStore：
 *
 * - 密钥由 TEE/StrongBox 托管，**不随备份导出**，`allowBackup` 也不会泄露；
 * - 每条密文自带 12 字节随机 IV，前缀 `v1:` 标记格式，便于后续换算法与平滑迁移；
 * - Keystore 不可用（部分模拟器 / 纯 JVM 单测 / 少数异常设备）时**降级为明文**并记日志，
 *   保证「宁可降级可用，也不能让用户登不进去」——旧值本身就是明文，读取路径天然兼容。
 *
 * 线程安全：无状态（密钥句柄按需从 KeyStore 取），可并发调用。
 */
@Singleton
class CookieCipher @Inject constructor() {

    companion object {
        private const val TAG = "CookieCipher"
        private const val KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "ianmusic_cookie_key"
        private const val CIPHER = "AES/GCM/NoPadding"
        private const val IV_BYTES = 12
        private const val TAG_BITS = 128

        /** 密文格式前缀；不带前缀的值一律视为历史明文。 */
        private const val PREFIX = "v1:"

        /**
         * 加密后的载荷形态：`v1:{base64(iv || ciphertext+tag)}`。
         *
         * 抽成纯函数便于单测断言「带前缀 / 可解回」。
         */
        fun isEncrypted(value: String): Boolean = value.startsWith(PREFIX)

        /** 明文 → 可写入 DataStore 的字符串（Keystore 不可用时原样返回）。 */
        fun encodeWithPrefix(value: String): String = "$PREFIX$value"
    }

    @Volatile
    private var cachedKey: SecretKey? = null

    /** 加密；失败或 Keystore 不可用时返回明文（调用方无需区分）。 */
    fun encrypt(plain: String): String {
        if (plain.isEmpty()) return ""
        return try {
            val key = obtainKey() ?: return plain
            val cipher = Cipher.getInstance(CIPHER)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val body = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            val packed = ByteArray(iv.size + body.size)
            iv.copyInto(packed, 0)
            body.copyInto(packed, iv.size)
            PREFIX + Base64.getEncoder().encodeToString(packed)
        } catch (e: Exception) {
            cachedKey = null
            Log.w(TAG, "Cookie 加密失败, 降级为明文存储", e)
            plain
        }
    }

    /** 解密；非本格式（历史明文）或解密失败时原样返回。 */
    fun decrypt(stored: String): String {
        if (stored.isEmpty() || !isEncrypted(stored)) return stored
        return try {
            // 密文存在但密钥句柄取不到（Keystore 不可用 / 密钥被清）→ 无法恢复，只能当无凭证。
            val key = obtainKey() ?: return ""
            val packed = Base64.getDecoder().decode(stored.removePrefix(PREFIX))
            if (packed.size <= IV_BYTES) return ""
            val iv = packed.copyOfRange(0, IV_BYTES)
            val body = packed.copyOfRange(IV_BYTES, packed.size)
            val cipher = Cipher.getInstance(CIPHER)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
            String(cipher.doFinal(body), Charsets.UTF_8)
        } catch (e: Exception) {
            cachedKey = null
            // 典型场景：用户清了应用数据 / 恢复备份导致 Keystore 密钥丢失。
            // 此时密文不可恢复，只能丢弃并要求重新登录，绝不能把乱码当 Cookie 用。
            Log.w(TAG, "Cookie 解密失败, 视为无凭证", e)
            ""
        }
    }

    /** 串行化 Keystore 首次建钥与查询，杜绝并发首启时互相覆盖 AES 密钥导致密文永久损坏。 */
    @Synchronized
    private fun obtainKey(): SecretKey? {
        cachedKey?.let { return it }
        return try {
            val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
            val key = (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey
                ?: generateKey()
            cachedKey = key
            key
        } catch (e: Exception) {
            Log.w(TAG, "Keystore 不可用, 使用明文存储", e)
            null
        }
    }

    private fun generateKey(): SecretKey {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                // 不要求用户认证：后台自动续期时无法弹指纹/密码。
                .setUserAuthenticationRequired(false)
                .build(),
        )
        return generator.generateKey()
    }
}
