package com.pdfsmith.app.engine

import android.content.Context
import android.graphics.Color
import android.net.Uri
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import java.io.File
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 水印 + 页码。
 *
 * 两个都是"一行业务代码 + 一堆排版细节"的功能，
 * 但正是这些东西让用户觉得工具"完整"。
 */
object StampEngine {

    data class WatermarkOptions(
        val text: String,
        /** 0..1 的不透明度 */
        val opacity: Float = 0.18f,
        /** 字号占页面宽度的比例，不是绝对字号 —— 换纸型才不会被挤爆 */
        val sizeRatio: Float = 0.08f,
        val rotationDeg: Float = 45f,
        val color: Int = Color.GRAY,
        /** true = 一页重复平铺；false = 页面正中一个 */
        val tiled: Boolean = false,
        val pages: Set<Int>? = null   // null = 全部页
    )

    data class PageNumberOptions(
        val format: String = "{n} / {total}",
        val position: Position = Position.BOTTOM_CENTER,
        val sizePt: Float = 9f,
        /** 距边缘的比例（相对页面高度） */
        val marginRatio: Float = 0.04f,
        /** 从第几页开始编号 */
        val startFrom: Int = 1,
        val skipFirstPage: Boolean = false,
        val pages: Set<Int>? = null
    )

    enum class Position(val label: String) {
        BOTTOM_CENTER("Bottom center"),
        BOTTOM_RIGHT("Bottom right"),
        TOP_CENTER("Top center"),
        TOP_RIGHT("Top right")
    }

    data class Result(val file: File, val pageCount: Int)

    // ------------------------------------------------------------ 水印

    suspend fun addWatermark(
        context: Context,
        src: Uri,
        options: WatermarkOptions,
        outFile: File
    ): Result = withContext(Dispatchers.IO) {
        require(options.text.isNotBlank()) { "水印文字不能为空" }

        val tmp = UriFiles.copyToCache(context, src, "wm")
        try {
            PDDocument.load(tmp).use { doc ->
                val total = doc.numberOfPages
                for (i in 0 until total) {
                    if (options.pages != null && i !in options.pages) continue
                    val page: PDPage = doc.getPage(i)
                    drawWatermark(doc, page, options)
                }
                doc.documentInformation.producer = "PDF Smith"
                outFile.parentFile?.mkdirs()
                doc.save(outFile)
                Result(outFile, total)
            }
        } finally {
            tmp.delete()
        }
    }

    private fun drawWatermark(doc: PDDocument, page: PDPage, o: WatermarkOptions) {
        val box = page.mediaBox
        val w = box.width
        val h = box.height
        val fontSize = (w * o.sizeRatio).coerceIn(8f, 160f)
        // PDType1Font 的 Helvetica 只有 WinAnsi 字符集，中文会抛异常。
        // 这里做一次预检，避免整页渲染失败。
        val safeText = sanitizeForWinAnsi(o.text)
        if (safeText.isBlank()) return

        PDPageContentStream(
            doc, page,
            PDPageContentStream.AppendMode.APPEND,
            true, true
        ).use { cs ->
            cs.setNonStrokingColor(
                Color.red(o.color),
                Color.green(o.color),
                Color.blue(o.color)
            )
            // PDFBox-Android 的 setNonStrokingColor 没有 alpha 重载，
            // 用 graphics state 的 CA/ca 实现透明度
            cs.setGraphicsStateParameters(
                com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState().apply {
                    nonStrokingAlphaConstant = o.opacity
                    strokingAlphaConstant = o.opacity
                }
            )

            if (o.tiled) {
                val stepX = w / 2.2f
                val stepY = h / 4f
                var y = stepY * 0.5f
                while (y < h) {
                    var x = stepX * 0.3f
                    while (x < w) {
                        drawRotatedText(cs, safeText, x, y, fontSize, o.rotationDeg)
                        x += stepX
                    }
                    y += stepY
                }
            } else {
                drawRotatedText(cs, safeText, w / 2f, h / 2f, fontSize, o.rotationDeg)
            }
        }
    }

    /**
     * 在 (cx, cy) 处画一行旋转文字。
     *
     * PDFBox 没有"以某点为中心旋转文字"的 API，必须自己算矩阵：
     * 把原点平移到目标点 → 旋转 → 按文字宽度回退一半（居中）→ 写文字。
     */
    private fun drawRotatedText(
        cs: PDPageContentStream,
        text: String,
        cx: Float,
        cy: Float,
        fontSize: Float,
        rotationDeg: Float
    ) {
        val rad = Math.toRadians(rotationDeg.toDouble())
        val cosA = cos(rad).toFloat()
        val sinA = sin(rad).toFloat()

        // 粗略估算文字宽度：Helvetica 平均字宽约 0.5em
        val textWidth = text.length * fontSize * 0.5f
        val halfW = textWidth / 2f

        cs.beginText()
        cs.setFont(PDType1Font.HELVETICA_BOLD, fontSize)
        cs.setTextMatrix(
            com.tom_roush.pdfbox.util.Matrix(
                cosA, sinA,
                -sinA, cosA,
                cx - halfW * cosA,
                cy - halfW * sinA
            )
        )
        runCatching { cs.showText(text) }
        cs.endText()
    }

    // ------------------------------------------------------------ 页码

    suspend fun addPageNumbers(
        context: Context,
        src: Uri,
        options: PageNumberOptions,
        outFile: File
    ): Result = withContext(Dispatchers.IO) {
        val tmp = UriFiles.copyToCache(context, src, "pn")
        try {
            PDDocument.load(tmp).use { doc ->
                val total = doc.numberOfPages
                for (i in 0 until total) {
                    if (options.pages != null && i !in options.pages) continue
                    if (options.skipFirstPage && i == 0) continue

                    val displayNumber = i - (if (options.skipFirstPage) 1 else 0) + options.startFrom
                    val text = options.format
                        .replace("{n}", displayNumber.toString())
                        .replace("{total}", total.toString())
                        .replace("{n-}", (displayNumber - 1).toString())   // for "n of total" styles

                    val page: PDPage = doc.getPage(i)
                    drawPageNumber(doc, page, text, options)
                }
                doc.documentInformation.producer = "PDF Smith"
                outFile.parentFile?.mkdirs()
                doc.save(outFile)
                Result(outFile, total)
            }
        } finally {
            tmp.delete()
        }
    }

    private fun drawPageNumber(
        doc: PDDocument,
        page: PDPage,
        text: String,
        o: PageNumberOptions
    ) {
        val box = page.mediaBox
        val w = box.width
        val h = box.height
        val safe = sanitizeForWinAnsi(text)
        if (safe.isBlank()) return

        val margin = h * o.marginRatio
        // 同样粗估宽度，用于右对齐和居中
        val textWidth = safe.length * o.sizePt * 0.5f

        val x = when (o.position) {
            Position.BOTTOM_CENTER, Position.TOP_CENTER -> (w - textWidth) / 2f
            Position.BOTTOM_RIGHT, Position.TOP_RIGHT -> w - margin - textWidth
        }
        val y = when (o.position) {
            Position.BOTTOM_CENTER, Position.BOTTOM_RIGHT -> margin
            Position.TOP_CENTER, Position.TOP_RIGHT -> h - margin - o.sizePt
        }

        PDPageContentStream(
            doc, page,
            PDPageContentStream.AppendMode.APPEND,
            true, true
        ).use { cs ->
            cs.beginText()
            cs.setFont(PDType1Font.HELVETICA, o.sizePt)
            cs.setNonStrokingColor(90, 90, 90)
            cs.newLineAtOffset(x, y)
            runCatching { cs.showText(safe) }
            cs.endText()
        }
    }

    // ------------------------------------------------------------ 工具

    /**
     * PDType1Font 只能用 WinAnsi 编码。
     * 直接 showText("中文") 会抛 IllegalArgumentException 并让整页失败。
     * 这里把不支持的字符换成 '?'，保证功能不崩。
     *
     * 想做中文水印必须嵌 TrueType 字体 —— 那要额外几百 KB 的字体文件，
     * 第一版不做，UI 里说明即可。
     */
    private fun sanitizeForWinAnsi(text: String): String = buildString {
        for (ch in text) {
            if (ch.code in 32..126 || ch.code in 160..255) append(ch)
            else append('?')
        }
    }

    fun supportsText(text: String): Boolean =
        text.all { it.code in 32..126 || it.code in 160..255 }
}
