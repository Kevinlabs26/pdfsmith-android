package com.pdfsmith.app.engine

import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File

object UriFiles {

    fun displayName(context: Context, uri: Uri): String {
        var name: String? = null
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
            ?.use { c: Cursor ->
                if (c.moveToFirst()) {
                    val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (ni >= 0) name = c.getString(ni)
                }
            }
        val fallback = uri.lastPathSegment?.substringAfterLast('/') ?: "document.pdf"
        val resolved = (name ?: fallback).let { if (it.lowercase().endsWith(".pdf")) it else "$it.pdf" }
        return resolved.ifBlank { "document.pdf" }
    }

    fun sizeOf(context: Context, uri: Uri): Long {
        // 注意：不能在 use { } 的 lambda 里直接 return —— 那会从外层函数返回，
        // 在表达式体里编译器会报 "return is prohibited here"。先取值再返回。
        var value = -1L
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val si = c.getColumnIndex(OpenableColumns.SIZE)
                if (si >= 0 && !c.isNull(si)) value = c.getLong(si)
            }
        }
        return value
    }

    /**
     * 把 content Uri 复制到私有缓存。PDFBox 只吃 File，PdfRenderer 也最好用本地文件。
     * 用 cacheDir 而不是 filesDir：任务失败时可以直接清掉。
     */
    fun copyToCache(context: Context, uri: Uri, prefix: String = "src"): File {
        val dir = File(context.cacheDir, "in").apply { mkdirs() }
        val out = File(dir, "${prefix}_${System.currentTimeMillis()}_${(0..9999).random()}.pdf")
        context.contentResolver.openInputStream(uri)?.use { input ->
            out.outputStream().use { output -> input.copyTo(output, 64 * 1024) }
        } ?: throw IllegalStateException("Cannot read $uri")
        return out
    }

    fun outputDir(context: Context): File =
        File(context.getExternalFilesDir(null) ?: context.filesDir, "output").apply { mkdirs() }

    /**
     * Uri 的本地副本（同 Uri 复用同一份）。
     * PdfRenderer 要求 fd 可 seek；云盘（Drive / OneDrive）返回的 content fd 常常不可 seek，
     * 直接丢给 PdfRenderer 会抛 IOException。所以一律先落地。
     */
    fun localCopy(context: Context, uri: Uri): File {
        val dir = File(context.cacheDir, "local").apply { mkdirs() }
        val key = (uri.toString() + "|" + sizeOf(context, uri)).hashCode().toUInt().toString(16)
        val existing = File(dir, "$key.pdf")
        if (existing.exists() && existing.length() > 0) return existing
        val tmp = File(dir, "$key.part")
        context.contentResolver.openInputStream(uri)?.use { input ->
            tmp.outputStream().use { output -> input.copyTo(output, 64 * 1024) }
        } ?: throw IllegalStateException("Cannot read $uri")
        // 原子替换，避免并发读到半个文件
        if (!tmp.renameTo(existing)) {
            tmp.copyTo(existing, overwrite = true)
            tmp.delete()
        }
        return existing
    }

    fun humanBytes(bytes: Long): String {
        if (bytes < 0) return "?"
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return String.format("%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024) return String.format("%.2f MB", mb)
        return String.format("%.2f GB", mb / 1024.0)
    }
}
