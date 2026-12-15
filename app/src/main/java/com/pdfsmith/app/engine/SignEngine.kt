package com.pdfsmith.app.engine

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * 表单填写 + 手写签名盖章。
 *
 * 签名设计参考 PdfCraft：区分 **signature（全名）** 与 **initials（首字母）**，
 * 两者分别持久化、分别复用。签合同要全名，翻页小签只要缩写 —— 这是欧美市场的真实需求。
 *
 * 放置方式：坐标用 0..1 归一化，UI 传相对位置，这里换算成 PDF 点。
 * PDF 原点在左下角，所以 y 要翻转。
 */
object SignEngine {

    /** 一个已放置的条目：签名或首字母 + 归一化位置与宽度 */
    data class Placement(
        val pageIndex: Int,
        /** 0..1，距页面左边 */
        val x: Float,
        /** 0..1，距页面**顶边** */
        val y: Float,
        /** 0..1，占页面宽度比例 */
        val widthRatio: Float,
        /** PNG 字节（透明底黑笔迹） */
        val pngBytes: ByteArray
    )

    data class FormValue(
        val fieldName: String,
        val value: String,
        val checked: Boolean = false
    )

    /**
     * 一次性写回：填表单字段 + 盖签名。
     *
     * 表单字段在 PDFBox 里改完必须 refreshAppearances()，
     * 否则阅读器打开看到的还是空白（值在但没渲染）。
     */
    fun apply(
        context: Context,
        src: Uri,
        formValues: List<FormValue>,
        placements: List<Placement>,
        out: File
    ): Int {
        val tmp = UriFiles.copyToCache(context, src, "sign")
        return try {
            PDDocument.load(tmp).use { doc ->
                // 1) 表单字段
                if (formValues.isNotEmpty()) {
                    val acroForm = doc.documentCatalog.acroForm
                    if (acroForm != null) {
                        formValues.forEach { fv ->
                            val field = acroForm.getField(fv.fieldName) ?: return@forEach
                            applyField(field, fv)
                        }
                        runCatching { acroForm.refreshAppearances() }
                    }
                }

                // 2) 签名/首字母
                placements.forEach { p ->
                    if (p.pageIndex in 0 until doc.numberOfPages) {
                        stampImage(doc, p)
                    }
                }

                doc.documentInformation.producer = "PDF Smith"
                out.parentFile?.mkdirs()
                doc.save(out)
                // use{} 的最后一行就是 lambda 的返回值，不要在这里写 return
                doc.numberOfPages
            }
        } finally {
            tmp.delete()
        }
    }

    private fun applyField(
        field: com.tom_roush.pdfbox.pdmodel.interactive.form.PDField,
        fv: FormValue
    ) {
        when (field) {
            is com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField ->
                field.value = fv.value

            is com.tom_roush.pdfbox.pdmodel.interactive.form.PDCheckBox -> {
                if (fv.checked) runCatching { field.check() }
                else runCatching { field.unCheck() }
            }

            // PDComboBox / PDListBox 都继承 PDChoice。
            // getOptions() 返回 List<String>（不是带 displayValue 的对象），
            // setValue 有 String 和 List<String> 两个重载。
            is com.tom_roush.pdfbox.pdmodel.interactive.form.PDComboBox ->
                runCatching { field.setValue(fv.value) }

            is com.tom_roush.pdfbox.pdmodel.interactive.form.PDListBox -> {
                // 显示值和导出值可能不同，优先按导出值匹配，找不到就用原字符串
                val display: List<String> = field.optionsDisplayValues ?: emptyList<String>()
                val export: List<String> = field.optionsExportValues ?: emptyList<String>()
                val idx = display.indexOf(fv.value)
                val target = if (idx >= 0 && idx < export.size) export[idx] else fv.value
                runCatching { field.setValue(target) }
            }

            is com.tom_roush.pdfbox.pdmodel.interactive.form.PDRadioButton -> {
                if (fv.checked) runCatching { field.setValue(fv.value) }
            }

            else -> Unit
        }
    }

    private fun stampImage(doc: PDDocument, p: Placement) {
        val bitmap = android.graphics.BitmapFactory
            .decodeByteArray(p.pngBytes, 0, p.pngBytes.size)
            ?: return
        try {
            val page: PDPage = doc.getPage(p.pageIndex)
            val box = page.mediaBox
            val boxW = box.width
            val boxH = box.height

            val drawW = (p.widthRatio.coerceIn(0.05f, 1f)) * boxW
            val ratio = bitmap.height.toFloat() / bitmap.width.toFloat()
            val drawH = drawW * ratio

            val x = p.x.coerceIn(0f, 1f) * boxW
            // y 是距页顶比例，PDF 从页底算起，且绘制时 y 是图片左下角
            val yTop = boxH - (p.y.coerceIn(0f, 1f) * boxH)
            val y = (yTop - drawH).coerceAtLeast(0f)

            val pdImage = LosslessFactory.createFromImage(doc, bitmap)

            PDPageContentStream(
                doc, page,
                PDPageContentStream.AppendMode.APPEND,
                true, true
            ).use { cs ->
                cs.drawImage(pdImage, x, y, drawW, drawH)
            }
        } finally {
            bitmap.recycle()
        }
    }

    // ---------------------------------------------------------------- 表单读取

    data class Field(
        val name: String,
        /** TEXT / CHECKBOX / RADIO / COMBO / LIST / OTHER */
        val type: String,
        val currentValue: String,
        val options: List<String> = emptyList()
    )

    fun listFields(context: Context, src: Uri): List<Field> {
        val tmp = UriFiles.copyToCache(context, src, "fields")
        return try {
            PDDocument.load(tmp).use { doc ->
                val form = doc.documentCatalog.acroForm ?: return emptyList()
                // PDFieldTree 实现 Iterable<PDField>，不是 Iterator
                form.fieldTree.map { node ->
                    when (node) {
                        is com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField ->
                            Field(node.fullyQualifiedName, "TEXT", node.valueAsString ?: "")

                        is com.tom_roush.pdfbox.pdmodel.interactive.form.PDCheckBox ->
                            Field(
                                node.fullyQualifiedName, "CHECKBOX",
                                if (node.isChecked) (node.valueAsString ?: "") else ""
                            )

                        is com.tom_roush.pdfbox.pdmodel.interactive.form.PDRadioButton ->
                            Field(node.fullyQualifiedName, "RADIO", node.value ?: "")

                        is com.tom_roush.pdfbox.pdmodel.interactive.form.PDComboBox ->
                            Field(
                                node.fullyQualifiedName, "COMBO",
                                node.valueAsString ?: "",
                                node.options ?: emptyList<String>()
                            )

                        is com.tom_roush.pdfbox.pdmodel.interactive.form.PDListBox ->
                            Field(
                                node.fullyQualifiedName, "LIST",
                                node.valueAsString ?: "",
                                node.optionsDisplayValues ?: emptyList<String>()
                            )

                        else -> Field(node.fullyQualifiedName, "OTHER", "")
                    }
                }
            }
        } finally {
            tmp.delete()
        }
    }

    // -------------------------------------------------------------- 笔迹转 PNG

    /**
     * 把手写笔迹位图转成透明底 PNG 字节。
     *
     * 输入通常是白底黑笔迹的 Bitmap（Compose Canvas 截图）。
     * 这里把接近白的像素变全透明，只留笔迹 —— 盖到 PDF 上才不会带一块白方块。
     */
    fun strokesToPng(bitmap: Bitmap): ByteArray {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

        for (i in pixels.indices) {
            val p = pixels[i]
            val a = (p ushr 24) and 0xFF
            val r = (p ushr 16) and 0xFF
            val g = (p ushr 8) and 0xFF
            val b = p and 0xFF
            val luminance = (r * 0.299f + g * 0.587f + b * 0.114f) / 255f

            // 越白越透明，越黑越不透明
            val outAlpha = (a * (1f - luminance).coerceIn(0f, 1f)).toInt()
            pixels[i] = if (outAlpha < 8) {
                0
            } else {
                // 保持笔迹为纯黑，避免灰边
                (outAlpha shl 24)
            }
        }

        val out = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
        val bos = ByteArrayOutputStream()
        out.compress(Bitmap.CompressFormat.PNG, 100, bos)
        if (out !== bitmap) out.recycle()
        return bos.toByteArray()
    }
}
