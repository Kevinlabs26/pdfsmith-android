package com.pdfsmith.app.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

/**
 * 缩略图。
 *
 * PdfRenderer 是单线程的，且打开期间独占 fd，所以每次请求都自己开关一遍，
 * 绝不共享 renderer 实例 —— 否则并发渲染会抛 IllegalStateException。
 *
 * 注意：所有 `use { }` 内部都不要直接 `return`，那会从外层函数返回，
 * 编译器会报 "return is prohibited here" 或产生意外语义。
 * 统一改成「算出一个值，最后 return」。
 */
object PdfThumbs {

    private val cache = LruCache<String, Bitmap>(48)

    suspend fun render(
        context: Context,
        src: Uri,
        pageIndex: Int,
        widthPx: Int = 220
    ): Bitmap? = withContext(Dispatchers.IO) {
        val key = "${src}_${pageIndex}_$widthPx"
        cache.get(key)?.let { return@withContext it }

        val local = runCatching { UriFiles.localCopy(context, src) }.getOrNull()
            ?: return@withContext null

        var result: Bitmap? = null
        val pfd = runCatching {
            ParcelFileDescriptor.open(local, ParcelFileDescriptor.MODE_READ_ONLY)
        }.getOrNull()

        if (pfd != null) {
            try {
                PdfRenderer(pfd).use { renderer ->
                    if (pageIndex in 0 until renderer.pageCount) {
                        renderer.openPage(pageIndex).use { page ->
                            val ratio = page.height.toFloat() / page.width.toFloat()
                            val h = (widthPx * ratio).roundToInt().coerceAtLeast(1)
                            val bmp = Bitmap.createBitmap(
                                widthPx, h, Bitmap.Config.ARGB_8888
                            )
                            bmp.eraseColor(Color.WHITE)
                            page.render(
                                bmp, null, null,
                                PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY
                            )
                            result = bmp
                        }
                    }
                }
            } catch (t: Throwable) {
                result = null
            } finally {
                runCatching { pfd.close() }
            }
        }

        result?.let { cache.put(key, it) }
        result
    }

    /** 从本地缓存文件渲染（合并/拆分后的预览用） */
    suspend fun renderFile(file: File, pageIndex: Int, widthPx: Int = 220): Bitmap? =
        withContext(Dispatchers.IO) {
            var result: Bitmap? = null
            val pfd = runCatching {
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            }.getOrNull() ?: return@withContext null

            try {
                PdfRenderer(pfd).use { renderer ->
                    if (pageIndex in 0 until renderer.pageCount) {
                        renderer.openPage(pageIndex).use { page ->
                            val ratio = page.height.toFloat() / page.width.toFloat()
                            val bmp = Bitmap.createBitmap(
                                widthPx,
                                (widthPx * ratio).roundToInt().coerceAtLeast(1),
                                Bitmap.Config.ARGB_8888
                            )
                            bmp.eraseColor(Color.WHITE)
                            page.render(
                                bmp, null, null,
                                PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY
                            )
                            result = bmp
                        }
                    }
                }
            } catch (t: Throwable) {
                result = null
            } finally {
                runCatching { pfd.close() }
            }
            result
        }

    fun clear() = cache.evictAll()

    suspend fun countPages(context: Context, src: Uri): Int = withContext(Dispatchers.IO) {
        val local = runCatching { UriFiles.localCopy(context, src) }.getOrNull()
            ?: return@withContext 0
        val pfd = runCatching {
            ParcelFileDescriptor.open(local, ParcelFileDescriptor.MODE_READ_ONLY)
        }.getOrNull() ?: return@withContext 0

        var count = 0
        try {
            PdfRenderer(pfd).use { count = it.pageCount }
        } catch (t: Throwable) {
            count = 0
        } finally {
            runCatching { pfd.close() }
        }
        count
    }
}
