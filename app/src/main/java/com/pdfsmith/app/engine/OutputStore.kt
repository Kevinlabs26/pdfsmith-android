package com.pdfsmith.app.engine

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File

/**
 * 结果落盘 + 分享。
 *
 * Android 10+：直接写公共 Downloads/PDF Smith（MediaStore，无需任何权限）。
 * Android 7–9：写应用专属目录，用 FileProvider 分享（避免 FileUriExposedException，
 *              也不需要 WRITE_EXTERNAL_STORAGE）。
 */
object OutputStore {

    private const val REL_DIR = "Download/PDF Smith"

    data class Saved(val uri: Uri, val displayName: String)

    fun save(context: Context, src: File, displayName: String): Saved {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
                put(MediaStore.MediaColumns.RELATIVE_PATH, REL_DIR)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("MediaStore 插入失败")
            resolver.openOutputStream(uri)?.use { out ->
                src.inputStream().use { it.copyTo(out, 64 * 1024) }
            } ?: throw IllegalStateException("无法写入 MediaStore")
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            return Saved(uri, displayName)
        }

        val dir = File(
            context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir,
            "PDF Smith"
        ).apply { mkdirs() }
        val dst = File(dir, displayName)
        src.copyTo(dst, overwrite = true)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", dst)
        return Saved(uri, displayName)
    }

    fun shareIntent(uri: Uri, displayName: String, mime: String = "application/pdf"): Intent {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri(displayName, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(send, displayName).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    fun openIntent(uri: Uri, mime: String = "application/pdf"): Intent =
        Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

    /** 不重名的文件名 */
    fun uniqueName(base: String, suffix: String = "", ext: String = "pdf"): String {
        val ts = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(java.util.Date())
        val clean = base.substringBeforeLast('.')
            .replace(Regex("[^\\p{L}\\p{N}_-]"), "_")
            .take(40)
            .ifBlank { "document" }
        return buildString {
            append(clean)
            if (suffix.isNotBlank()) append('_').append(suffix)
            append('_').append(ts)
            append('.').append(ext)
        }
    }
}
