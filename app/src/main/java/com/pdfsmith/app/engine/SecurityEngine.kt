package com.pdfsmith.app.engine

import android.content.Context
import android.net.Uri
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * PDF 加密 / 解密。
 *
 * 用 PDFBox 的 StandardProtectionPolicy（AES-128）。
 *
 * 为什么不自己加密字节：PDF 的加密是**结构性**的 —— 每个字符串和流单独加密，
 * 密钥从密码派生。自己套一层文件加密，任何 PDF 阅读器都打不开。
 *
 * AES-128 而不是 AES-256：PDFBox-Android 2.0.x 的 AES-256 支持依赖
 * BouncyCastle 的较新实现，体积和兼容性都不划算。对"防止随手打开"这个
 * 真实需求，AES-128 已经完全够用 —— 说明白比假装更强重要。
 */
object SecurityEngine {

    /** PDF 标准定义的权限位 */
    data class Permissions(
        val allowPrint: Boolean = true,
        val allowCopy: Boolean = false,
        val allowModify: Boolean = false,
        val allowAnnotate: Boolean = true
    )

    data class Result(
        val file: File,
        val pageCount: Int
    )

    /**
     * 加密。
     *
     * @param userPassword 打开文档要输的密码
     * @param ownerPassword 限制权限用的密码（可空，默认与 user 相同）
     */
    suspend fun encrypt(
        context: Context,
        src: Uri,
        userPassword: String,
        ownerPassword: String?,
        permissions: Permissions,
        outFile: File
    ): Result = withContext(Dispatchers.IO) {
        require(userPassword.isNotBlank()) { "密码不能为空" }

        val tmp = UriFiles.copyToCache(context, src, "enc")
        try {
            PDDocument.load(tmp).use { doc ->
                // PDFBox-Android 2.0.x 的 AccessPermission 用 setCanXxx(boolean)，
                // 没有 disallowXxx() 这类方法（那是别的库的 API 风格）。
                val ap = AccessPermission().apply {
                    setCanPrint(permissions.allowPrint)
                    setCanExtractContent(permissions.allowCopy)
                    setCanModify(permissions.allowModify)
                    setCanModifyAnnotations(permissions.allowAnnotate)
                    setCanFillInForm(permissions.allowAnnotate)
                    // 允许打印时必须同时允许降级打印，否则部分阅读器直接禁用打印
                    setCanPrintDegraded(permissions.allowPrint)
                }

                // 注意：permissions 是 val，只能在构造时传一次；
                // 后面再写 policy.permissions = ap 会报 "'val' cannot be reassigned"。
                val policy = StandardProtectionPolicy(
                    ownerPassword?.takeIf { it.isNotBlank() } ?: userPassword,
                    userPassword,
                    ap
                ).apply {
                    encryptionKeyLength = 128
                }

                doc.protect(policy)
                doc.documentInformation.producer = "PDF Smith"
                outFile.parentFile?.mkdirs()
                doc.save(outFile)
                Result(outFile, doc.numberOfPages)
            }
        } finally {
            tmp.delete()
        }
    }

    /**
     * 解密。密码错会抛 InvalidPasswordException。
     */
    suspend fun decrypt(
        context: Context,
        src: Uri,
        password: String,
        outFile: File
    ): Result = withContext(Dispatchers.IO) {
        val tmp = UriFiles.copyToCache(context, src, "dec")
        try {
            PDDocument.load(tmp, password).use { doc ->
                // 写出时不带任何保护策略 = 彻底解密
                doc.isAllSecurityToBeRemoved = true
                doc.documentInformation.producer = "PDF Smith"
                outFile.parentFile?.mkdirs()
                doc.save(outFile)
                Result(outFile, doc.numberOfPages)
            }
        } finally {
            tmp.delete()
        }
    }

    /**
     * 检测是否加密。加密的 PDF 在未给密码时 numberOfPages 会抛异常，
     * 所以这里用一个更轻的探测：尝试加载并读第一页。
     */
    suspend fun isEncrypted(context: Context, src: Uri): Boolean = withContext(Dispatchers.IO) {
        val tmp = runCatching { UriFiles.copyToCache(context, src, "probe") }.getOrNull()
            ?: return@withContext false
        try {
            PDDocument.load(tmp).use { doc ->
                // 能不加密码打开就不是用户密码保护的
                doc.numberOfPages
                false
            }
        } catch (t: Throwable) {
            // InvalidPasswordException 或其他读取失败
            true
        } finally {
            tmp.delete()
        }
    }

    /** 密码强度提示，用于 UI 的实时反馈 */
    fun strengthOf(password: String): Strength {
        if (password.isEmpty()) return Strength.EMPTY
        var score = 0
        if (password.length >= 8) score++
        if (password.length >= 12) score++
        if (password.any { it.isDigit() }) score++
        if (password.any { it.isLowerCase() } && password.any { it.isUpperCase() }) score++
        if (password.any { !it.isLetterOrDigit() }) score++
        return when {
            password.length < 4 -> Strength.WEAK
            score <= 1 -> Strength.WEAK
            score <= 3 -> Strength.FAIR
            else -> Strength.STRONG
        }
    }

    enum class Strength { EMPTY, WEAK, FAIR, STRONG }
}
