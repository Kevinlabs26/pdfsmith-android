package com.pdfsmith.app.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * 真涂黑（Redaction）。
 *
 * **这是整份竞品逆向报告里唯一没人做对的功能。** 7 个样本里没有一个实现真正的遮盖。
 *
 * 为什么"画个黑块"是错的：在 PDF 矢量层画一个黑色矩形，**下面的文字仍在文件里**。
 * 用任何 PDF 阅读器选中、复制，或者 `pdftotext`，都能把被遮住的身份证号读出来。
 * 这不是理论问题 —— 真实世界因此泄露过大量敏感文件。
 *
 * 正确做法只有一个：**把页面栅格化**。
 *   1. 按高 DPI 把整页渲染成位图
 *   2. 在位图上把敏感区域刷成纯黑
 *   3. **彻底删掉页面原有的所有内容流**，只把这张位图塞回去
 *
 * 第 3 步是关键。只叠加图片、不删原内容，等于没涂。
 *
 * 代价：该页变成图片，文字不可选中。这是安全性的必然成本，
 * 必须在 UI 里明确告诉用户 —— 不告诉，用户会以为是 bug。
 */
object RedactEngine {

    private const val TAG = "RedactEngine"

    /** 栅格化 DPI。低了看不清，高了文件爆炸。200 是打印可用与体积的平衡点。 */
    private const val FLATTEN_DPI = 200

    data class Result(
        val file: File,
        val pageCount: Int,
        val redactedPages: Set<Int>,
        val regionCount: Int
    )

    /**
     * 手工框选涂黑。
     *
     * @param regions 所有页的所有区域；内部按页归组
     * @param flattenAll true = 所有页栅格化（更安全，但文件更大）；false = 只栅格化被涂的页
     */
    suspend fun redact(
        context: Context,
        src: Uri,
        regions: List<RedactRegion>,
        outFile: File,
        flattenAll: Boolean = false,
        onProgress: (Float) -> Unit = {}
    ): Result = withContext(Dispatchers.IO) {
        require(regions.isNotEmpty()) { "没有要涂黑的区域" }
        val valid = regions.filter { it.isValid }
        require(valid.isNotEmpty()) { "涂黑区域太小" }

        val byPage = valid.groupBy { it.pageIndex }
        val local = UriFiles.localCopy(context, src)
        val pfd = ParcelFileDescriptor.open(local, ParcelFileDescriptor.MODE_READ_ONLY)
        val doc = PDDocument.load(local)

        try {
            pfd.use { descriptor ->
                PdfRenderer(descriptor).use { renderer ->
                    val total = renderer.pageCount
                    require(total > 0) { "PDF 没有页面" }
                    doc.numberOfPages

                    for (i in 0 until total) {
                        val pageRegions = byPage[i]
                        if (pageRegions.isNullOrEmpty() && !flattenAll) {
                            onProgress((i + 1).toFloat() / total)
                            continue
                        }

                        flattenPage(renderer, doc, i, pageRegions.orEmpty())
                        onProgress((i + 1).toFloat() / total)
                    }
                }
            }

            outFile.parentFile?.mkdirs()
            doc.documentInformation.producer = "PDF Smith"
            doc.save(outFile)
        } finally {
            runCatching { doc.close() }
        }

        Result(
            file = outFile,
            pageCount = doc.numberOfPages,
            redactedPages = byPage.keys,
            regionCount = valid.size
        )
    }

    /**
     * 按文字搜索涂黑：OCR 识别每一页，把匹配到的词涂掉。
     *
     * 场景：一份合同里 "甲方身份证号 110101199001011234" 出现 5 次，
     * 手工框 5 次容易漏。搜一次全涂掉。
     */
    suspend fun redactByText(
        context: Context,
        src: Uri,
        query: String,
        outFile: File,
        caseSensitive: Boolean = false,
        onProgress: (Float) -> Unit = {}
    ): Result = withContext(Dispatchers.IO) {
        require(query.isNotBlank()) { "搜索内容不能为空" }

        val local = UriFiles.localCopy(context, src)
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val found = mutableListOf<RedactRegion>()

        try {
            val pfd = ParcelFileDescriptor.open(local, ParcelFileDescriptor.MODE_READ_ONLY)
            pfd.use { descriptor ->
                PdfRenderer(descriptor).use { renderer ->
                    val total = renderer.pageCount
                    for (i in 0 until total) {
                        val hits = findMatches(
                            renderer, i, query, caseSensitive, recognizer
                        )
                        found += hits
                        // OCR 阶段占进度的一半，栅格化占另一半
                        onProgress((i + 1).toFloat() / total * 0.5f)
                    }
                }
            }
        } finally {
            runCatching { recognizer.close() }
        }

        if (found.isEmpty()) {
            return@withContext Result(
                file = outFile, pageCount = 0,
                redactedPages = emptySet(), regionCount = 0
            )
        }

        // 复用手工涂黑的栅格化流程
        redact(
            context = context,
            src = src,
            regions = found,
            outFile = outFile,
            flattenAll = false
        ) { p -> onProgress(0.5f + p * 0.5f) }
    }

    // ------------------------------------------------------------ 内部

    private suspend fun findMatches(
        renderer: PdfRenderer,
        pageIndex: Int,
        query: String,
        caseSensitive: Boolean,
        recognizer: com.google.mlkit.vision.text.TextRecognizer
    ): List<RedactRegion> {
        var bmp: Bitmap? = null
        renderer.openPage(pageIndex).use { page ->
            val px = maxOf(1, (page.width * FLATTEN_DPI / 72f).roundToInt())
            val py = maxOf(1, (page.height * FLATTEN_DPI / 72f).roundToInt())
            bmp = Bitmap.createBitmap(px, py, Bitmap.Config.ARGB_8888).apply {
                eraseColor(Color.WHITE)
                page.render(this, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            }
        }
        val bitmap = bmp ?: return emptyList()

        return try {
            val text = recognizer.process(InputImage.fromBitmap(bitmap, 0)).await()
            val out = mutableListOf<RedactRegion>()
            val needle = if (caseSensitive) query else query.lowercase()

            for (block in text.textBlocks) {
                for (line in block.lines) {
                    // 先在整行里判断有没有，避免逐词比对的 substring 误判
                    val hay = if (caseSensitive) line.text else line.text.lowercase()
                    if (!hay.contains(needle)) continue

                    for (element in line.elements) {
                        val eText = if (caseSensitive) element.text else element.text.lowercase()
                        // 逐词匹配；也处理 query 跨越词的情况（退化为整行涂）
                        val hit = eText.contains(needle)
                        if (!hit && needle.length > eText.length) continue
                        if (!hit) continue

                        val box = element.boundingBox ?: continue
                        out += RedactRegion(
                            pageIndex = pageIndex,
                            left = (box.left.toFloat() / bitmap.width).coerceIn(0f, 1f),
                            top = (box.top.toFloat() / bitmap.height).coerceIn(0f, 1f),
                            right = (box.right.toFloat() / bitmap.width).coerceIn(0f, 1f),
                            bottom = (box.bottom.toFloat() / bitmap.height).coerceIn(0f, 1f)
                        )
                    }
                }
            }
            out
        } catch (t: Throwable) {
            Log.w(TAG, "text search on page $pageIndex failed", t)
            emptyList()
        } finally {
            bitmap.recycle()
        }
    }

    /**
     * 把一页彻底栅格化，并在位图上刷黑指定区域。
     *
     * **关键在 `removeItem(COSName.CONTENTS)`**：
     * 不做这一步，原文字还在文件里，涂黑等于白涂。
     */
    private fun flattenPage(
        renderer: PdfRenderer,
        doc: PDDocument,
        pageIndex: Int,
        regions: List<RedactRegion>
    ) {
        var bitmap: Bitmap? = null
        var wPt = 0f
        var hPt = 0f

        renderer.openPage(pageIndex).use { page ->
            wPt = page.width.toFloat()
            hPt = page.height.toFloat()
            val px = maxOf(1, (wPt * FLATTEN_DPI / 72f).roundToInt())
            val py = maxOf(1, (hPt * FLATTEN_DPI / 72f).roundToInt())
            bitmap = Bitmap.createBitmap(px, py, Bitmap.Config.ARGB_8888).apply {
                eraseColor(Color.WHITE)
                page.render(this, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            }

            // 在位图上刷黑。
            // 注意：不能用 this.bitmap —— use{} 的 lambda 接收者是 page，
            // this 指向错误的对象。必须用捕获的局部变量 bitmap。
            val target = bitmap
            if (target != null) {
                val canvas = android.graphics.Canvas(target)
                val paint = Paint().apply {
                    color = Color.BLACK
                    style = Paint.Style.FILL
                    isAntiAlias = false
                }
                regions.forEach { r ->
                    canvas.drawRect(
                        r.left * px,
                        r.top * py,
                        r.right * px,
                        r.bottom * py,
                        paint
                    )
                }
            }
        }

        val bmp = bitmap ?: return
        try {
            val target: PDPage = doc.getPage(pageIndex)

            // 1) 抹掉原有全部内容流 —— 这是"真涂黑"和"假涂黑"的分界线
            target.cosObject.removeItem(COSName.CONTENTS)
            // 顺带清掉注释和表单，它们也可能含敏感文本
            // MutableList.remove(T) 在 Kotlin 里会被解析到已弃用的 remove(index: Int) 重载，
            // 显式用 removeAt 或先收集再删。
            runCatching {
                val toRemove = mutableListOf<com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotation>()
                target.annotations.forEach { toRemove.add(it) }
                toRemove.forEach { target.annotations.remove(it) }
            }
            runCatching { target.cosObject.removeItem(COSName.ANNOTS) }

            // 2) 把涂改后的位图作为唯一内容写回去
            val image = LosslessFactory.createFromImage(doc, bmp)
            PDPageContentStream(doc, target, PDPageContentStream.AppendMode.OVERWRITE, true, true)
                .use { cs ->
                    cs.drawImage(image, 0f, 0f, wPt, hPt)
                }
        } finally {
            bmp.recycle()
        }
    }

    /**
     * 仅用于 UI 预览：在缩略图上叠加区域，让用户确认位置对不对。
     * 不产生任何文件。
     */
    suspend fun previewWithRegions(
        context: Context,
        src: Uri,
        pageIndex: Int,
        regions: List<RedactRegion>,
        widthPx: Int = 900
    ): Bitmap? = withContext(Dispatchers.IO) {
        val base = PdfThumbs.render(context, src, pageIndex, widthPx) ?: return@withContext null
        val mutable = base.copy(Bitmap.Config.ARGB_8888, true)
        if (mutable != base) base.recycle()

        val canvas = android.graphics.Canvas(mutable)
        val paint = Paint().apply {
            color = Color.BLACK
            style = Paint.Style.FILL
        }
        regions.forEach { r ->
            canvas.drawRect(
                r.left * mutable.width,
                r.top * mutable.height,
                r.right * mutable.width,
                r.bottom * mutable.height,
                paint
            )
        }
        mutable
    }
}

