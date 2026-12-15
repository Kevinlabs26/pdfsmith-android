package com.pdfsmith.app.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * 端上 OCR。
 *
 * 产出两种模式：
 *  - SEARCHABLE：在每页原图之上叠一层**不可见文字**（renderMode = 3），
 *    扫描件从此可搜索、可复制、可被 PDF 阅读器选中。视觉上完全不变。
 *  - TEXT_ONLY：只抽出纯文本，供复制/存 txt 用，不写回 PDF。
 *
 * 为什么不直接把页面转成图片再覆盖：那会丢掉原始矢量内容。
 * 这里用 PDFBox 在原页上追加文字层，原有的图片、链接、注释全部保留。
 */
object OcrEngine {

    private const val TAG = "OcrEngine"

    /** 渲染 DPI。太高会慢，太低 ML Kit 认不准。150 是实测平衡点。 */
    private const val RENDER_DPI = 150

    enum class Mode { SEARCHABLE, TEXT_ONLY }

    data class PageText(
        val pageIndex: Int,
        val text: String,
        val words: Int
    )

    data class Result(
        val file: File?,
        val pages: List<PageText>,
        val totalWords: Int,
        val mode: Mode
    ) {
        val plainText: String
            get() = pages.mapIndexed { i, p ->
                "--- Page ${i + 1} ---\n${p.text}"
            }.joinToString("\n\n")
    }

    /**
     * @param language 目前用拉丁语系（英文数字符号）。中文需换
     *                 TextRecognizerOptions 为 ChineseTextRecognizerOptions。
     */
    suspend fun run(
        context: Context,
        src: Uri,
        mode: Mode,
        outFile: File?,
        onProgress: (Float) -> Unit = {}
    ): Result = withContext(Dispatchers.IO) {
        val local = UriFiles.localCopy(context, src)
        val recognizer: TextRecognizer =
            TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

        val pageTexts = mutableListOf<PageText>()
        try {
            val sourcePdf = PDDocument.load(local)
            try {
                val pfd = ParcelFileDescriptor.open(
                    local, ParcelFileDescriptor.MODE_READ_ONLY
                )
                pfd.use { descriptor ->
                    PdfRenderer(descriptor).use { renderer ->
                        val count = renderer.pageCount
                        require(count > 0) { "PDF 没有页面" }

                        for (i in 0 until count) {
                            val pageResult = renderPageOcr(renderer, i, recognizer)
                            pageTexts += PageText(
                                pageIndex = i,
                                text = pageResult.text,
                                words = pageResult.wordCount
                            )

                            // SEARCHABLE 模式：把识别到的文字以不可见方式写进原页
                            if (mode == Mode.SEARCHABLE && pageResult.text.isNotBlank()) {
                                runCatching {
                                    appendInvisibleTextLayer(
                                        sourcePdf, i, pageResult.lines, renderer
                                    )
                                }.onFailure {
                                    Log.w(TAG, "page $i text layer failed", it)
                                }
                            }
                            onProgress((i + 1).toFloat() / count)
                        }
                    }
                }

                if (mode == Mode.SEARCHABLE && outFile != null) {
                    outFile.parentFile?.mkdirs()
                    sourcePdf.documentInformation.producer = "PDF Smith"
                    sourcePdf.save(outFile)
                }
            } finally {
                sourcePdf.close()
            }
        } finally {
            runCatching { recognizer.close() }
        }

        Result(
            file = if (mode == Mode.SEARCHABLE) outFile else null,
            pages = pageTexts,
            totalWords = pageTexts.sumOf { it.words },
            mode = mode
        )
    }

    private data class OcrLine(
        val text: String,
        /** 相对页面宽高的 0..1 归一化盒子 */
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float
    )

    private data class PageOcr(
        val text: String,
        val wordCount: Int,
        val lines: List<OcrLine>
    )

    private suspend fun renderPageOcr(
        renderer: PdfRenderer,
        pageIndex: Int,
        recognizer: TextRecognizer
    ): PageOcr {
        var bitmap: Bitmap? = null
        var pageW = 1
        var pageH = 1

        renderer.openPage(pageIndex).use { page ->
            pageW = page.width
            pageH = page.height
            val px = maxOf(1, (pageW * RENDER_DPI / 72f).roundToInt())
            val py = maxOf(1, (pageH * RENDER_DPI / 72f).roundToInt())
            bitmap = Bitmap.createBitmap(px, py, Bitmap.Config.ARGB_8888).apply {
                eraseColor(Color.WHITE)
                page.render(this, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            }
        }

        val bmp = bitmap ?: return PageOcr("", 0, emptyList())
        try {
            val image = InputImage.fromBitmap(bmp, 0)
            val text = recognizer.process(image).await()

            val lines = mutableListOf<OcrLine>()
            var words = 0
            for (block in text.textBlocks) {
                for (line in block.lines) {
                    val box = line.boundingBox ?: continue
                    words += line.text.split(Regex("\\s+")).count { it.isNotBlank() }
                    lines += OcrLine(
                        text = line.text,
                        left = box.left.toFloat() / bmp.width,
                        top = box.top.toFloat() / bmp.height,
                        right = box.right.toFloat() / bmp.width,
                        bottom = box.bottom.toFloat() / bmp.height
                    )
                }
            }
            return PageOcr(text.text, words, lines)
        } catch (t: Throwable) {
            Log.w(TAG, "OCR page $pageIndex failed", t)
            return PageOcr("", 0, emptyList())
        } finally {
            bmp.recycle()
        }
    }

    /**
     * 在页面上叠加不可见文字层。
     *
     * 关键点：
     *  1. renderMode = 3（NEITHER）让文字不可见但可被搜索/选中。
     *  2. PDF 坐标原点在左下，屏幕坐标原点在左上 —— y 必须翻转。
     *  3. 字号按行高反推；行高不够时文字会重叠，所以用一个安全的 0.8 系数。
     *  4. 单行文字过宽会被 PDF 裁掉，超宽时缩小字号而不是截断。
     */
    private fun appendInvisibleTextLayer(
        doc: PDDocument,
        pageIndex: Int,
        lines: List<OcrLine>,
        renderer: PdfRenderer
    ) {
        val page: PDPage = doc.getPage(pageIndex)
        val mediaBox = page.mediaBox
        val boxW = mediaBox.width
        val boxH = mediaBox.height

        PDPageContentStream(
            doc, page,
            PDPageContentStream.AppendMode.APPEND,
            true,   // compress
            true    // resetContext
        ).use { cs ->
            cs.beginText()
            cs.setFont(PDType1Font.HELVETICA, 8f)
            // RenderingMode 在 graphics.state 包里，不是 PDPageContentStream 的嵌套类
            cs.setRenderingMode(
                com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode.NEITHER
            )

            for (line in lines) {
                val text = line.text
                    .replace("\u0000", "")
                    .replace(Regex("[\\p{Cntrl}]"), "")
                if (text.isBlank()) continue

                val x = line.left * boxW
                // 归一化的 top 是距页顶的比例；PDF 的 y 从页底算起
                val yTop = boxH - (line.top * boxH)
                val lineH = (line.bottom - line.top) * boxH
                if (lineH <= 0.5f) continue

                var fontSize = (lineH * 0.8f).coerceIn(4f, 24f)

                // 用 Helvetica 字宽粗算，估算超宽就缩字号
                val targetW = (line.right - line.left) * boxW
                if (targetW > 1f) {
                    val approx = text.length * fontSize * 0.5f
                    if (approx > targetW && approx > 0f) {
                        fontSize = (fontSize * targetW / approx).coerceIn(3f, 24f)
                    }
                }

                cs.setFont(PDType1Font.HELVETICA, fontSize)
                // 基线在盒子底部略上方
                cs.newLineAtOffset(
                    x,
                    (yTop - fontSize).coerceAtLeast(0f)
                )
                runCatching { cs.showText(text) }
                // 回到原点，下一次 newLineAtOffset 才是指向绝对位置
                cs.newLineAtOffset(-x, -(yTop - fontSize).coerceAtLeast(0f))
            }

            cs.endText()
        }
    }
}
