package com.pdfsmith.app.engine

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 手写签名的持久化。
 *
 * 设计参考 PdfCraft：**全名签名和首字母分开存**，各自可清除、可复用。
 * 签合同要全名，翻页小签只要缩写（"J.S."）。
 *
 * 存储：用 Android Keystore 里的 AES-GCM 密钥加密后落 SharedPreferences。
 * 签名图是敏感生物特征类数据，不该明文躺在磁盘上，也不该进云备份
 * （backup_rules.xml 里已排除 entitlement.xml，这里用独立文件名同样排除）。
 */
object SignatureStore {

    private const val TAG = "SignatureStore"
    private const val PREF = "signatures"
    private const val KEY_SIG = "signature_png"
    private const val KEY_INITIALS = "initials_png"

    private const val KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "pdfsmith_sig_v1"
    private const val GCM_TAG_BITS = 128

    enum class Kind(val prefKey: String) {
        SIGNATURE(KEY_SIG),
        INITIALS(KEY_INITIALS)
    }

    fun save(context: Context, kind: Kind, png: ByteArray) {
        val encrypted = runCatching { encrypt(png) }.getOrNull()
        if (encrypted == null) {
            // Keystore 不可用时降级为不存，而不是明文落盘
            Log.w(TAG, "keystore unavailable, signature not persisted")
            return
        }
        val editor = context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
        editor.putString(kind.prefKey, Base64.encodeToString(encrypted, Base64.NO_WRAP))
        editor.apply()
    }

    fun load(context: Context, kind: Kind): ByteArray? {
        val encoded = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .getString(kind.prefKey, null) ?: return null
        return runCatching {
            decrypt(Base64.decode(encoded, Base64.NO_WRAP))
        }.getOrNull()
    }

    fun has(context: Context, kind: Kind): Boolean =
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .contains(kind.prefKey)

    fun clear(context: Context, kind: Kind) {
        // 注意：不能写成 .edit().remove(k).apply() —— Kotlin 会把它解析成
        // 作用域函数 apply { block }，报 "no value passed for parameter 'block'"。
        val editor = context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
        editor.remove(kind.prefKey)
        editor.apply()
    }

    fun clearAll(context: Context) {
        val editor = context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
        editor.clear()
        editor.apply()
    }

    // ------------------------------------------------------------ AES-GCM

    private fun secretKey(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (ks.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let {
            return it.secretKey
        }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        gen.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return gen.generateKey()
    }

    private fun encrypt(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val iv = cipher.iv
        val body = cipher.doFinal(plain)
        // 前 12 字节放 IV，后面是密文
        return iv + body
    }

    private fun decrypt(data: ByteArray): ByteArray {
        require(data.size > 12) { "ciphertext too short" }
        val iv = data.copyOfRange(0, 12)
        val body = data.copyOfRange(12, data.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE, secretKey(),
            GCMParameterSpec(GCM_TAG_BITS, iv)
        )
        return cipher.doFinal(body)
    }
}
