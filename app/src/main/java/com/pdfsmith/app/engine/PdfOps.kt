package com.pdfsmith.app.engine

import android.content.Context
import android.net.Uri
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDCheckBox
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDComboBox
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDField
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDRadioButton
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import java.io.File

/**
 * 基于 PDFBox-Android 的矢量级操作：合并、拆分、表单读取/填充、基础优化。
 * 全部本地执行，零网络。
 */
object PdfOps {

    /** 合并多个 PDF。pages 为 null 表示整份文件。 */
    fun merge(inputs: List<Pair<Uri, IntRange?>>, context: Context, out: File): Int {
        val doc = PDDocument()
        try {
            inputs.forEach { (uri, range) ->
                val tmp = UriFiles.copyToCache(context, uri, "merge")
                try {
                    PDDocument.load(tmp).use { src ->
                        val indices = range?.toList() ?: (0 until src.numberOfPages).toList()
                        indices.forEach { i ->
                            if (i in 0 until src.numberOfPages) {
                                doc.importPage(src.getPage(i))
                            }
                        }
                    }
                } finally {
                    tmp.delete()
                }
            }
            doc.save(out)
            return doc.numberOfPages
        } finally {
            doc.close()
        }
    }

    /** 拆分：pages 从 1 开始，与用户看到的页码一致 */
    fun extractPages(context: Context, src: Uri, pages: List<Int>, out: File): Int {
        val tmp = UriFiles.copyToCache(context, src, "split")
        return try {
            PDDocument.load(tmp).use { doc ->
                val total = doc.numberOfPages
                val outDoc = PDDocument()
                try {
                    pages.distinct().sorted()
                        .filter { it in 1..total }
                        .forEach { p -> outDoc.importPage(doc.getPage(p - 1)) }
                    outDoc.save(out)
                    outDoc.numberOfPages
                } finally {
                    outDoc.close()
                }
            }
        } finally {
            tmp.delete()
        }
    }

    /** 把所有页重排成 newOrder（0 基），可选旋转，用于 Organize 页 */
    fun reorganize(context: Context, src: Uri, newOrder: List<Int>, rotateDeg: Map<Int, Int>, out: File): Int {
        val tmp = UriFiles.copyToCache(context, src, "reorder")
        return try {
            PDDocument.load(tmp).use { doc ->
                val outDoc = PDDocument()
                try {
                    newOrder.forEach { i ->
                        if (i in 0 until doc.numberOfPages) {
                            val p = outDoc.importPage(doc.getPage(i))
                            rotateDeg[i]?.let { deg ->
                                p.rotation = (p.rotation + deg) % 360
                            }
                        }
                    }
                    outDoc.save(out)
                    outDoc.numberOfPages
                } finally {
                    outDoc.close()
                }
            }
        } finally {
            tmp.delete()
        }
    }

    data class FormField(
        val name: String,
        val type: String,      // TEXT | CHECKBOX | RADIO | COMBO
        val value: String,
        val options: List<String> = emptyList()
    )

    fun listFormFields(context: Context, src: Uri): List<FormField> {
        val tmp = UriFiles.copyToCache(context, src, "form")
        return try {
            PDDocument.load(tmp).use { doc ->
                val form = doc.documentCatalog.acroForm
                if (form == null) emptyList()
                else {
                    // PDFieldTree 是 Iterable<PDField>，直接 for-in；
                    // 它不是 Iterator，所以 hasNext()/next() 不存在。
                    form.fieldTree.map { node: PDField ->
                        when (node) {
                            is PDTextField -> FormField(
                                node.fullyQualifiedName, "TEXT",
                                node.valueAsString ?: ""
                            )
                            is PDCheckBox -> FormField(
                                node.fullyQualifiedName, "CHECKBOX",
                                if (node.isChecked) node.valueAsString ?: "" else ""
                            )
                            is PDRadioButton -> FormField(
                                node.fullyQualifiedName, "RADIO",
                                node.valueAsString ?: ""
                            )
                            is PDComboBox -> FormField(
                                node.fullyQualifiedName, "COMBO",
                                node.valueAsString ?: "", node.options
                            )
                            else -> FormField(node.fullyQualifiedName, "OTHER", "")
                        }
                    }
                }
            }
        } finally {
            tmp.delete()
        }
    }

    fun fillForm(context: Context, src: Uri, values: Map<String, String>, out: File): Unit {
        val tmp = UriFiles.copyToCache(context, src, "fill")
        try {
            PDDocument.load(tmp).use { doc ->
                val form = doc.documentCatalog.acroForm
                    ?: throw IllegalStateException("这份 PDF 没有可填表单")
                values.forEach { (name, value) ->
                    val field = form.getField(name) ?: return@forEach
                    when (field) {
                        is PDTextField -> field.value = value
                        is PDCheckBox -> if (value == "on" || value == "true") {
                            runCatching { field.check() }
                        } else {
                            runCatching { field.unCheck() }
                        }
                        // PDComboBox 继承 PDChoice，setValue 只有 String 和 List<String> 两个重载，
                        // Kotlin 里 field.value = x 会被解析成 getter，所以必须显式调 setValue。
                        is PDComboBox -> runCatching { field.setValue(value) }
                        else -> Unit
                    }
                }
                runCatching { form.refreshAppearances() }
                doc.save(out)
            }
        } finally {
            tmp.delete()
        }
    }

    /** 无损优化尝试：去掉元数据 + 重新保存。体积通常只降 2–10%。 */
    fun optimizeLossless(context: Context, src: Uri, out: File): Long {
        val tmp = UriFiles.copyToCache(context, src, "opt")
        return try {
            PDDocument.load(tmp).use { doc ->
                doc.documentInformation.title = ""
                doc.documentInformation.author = ""
                doc.documentInformation.subject = ""
                doc.documentInformation.keywords = ""
                doc.documentInformation.creator = ""
                doc.documentInformation.producer = "PDF Smith"
                doc.save(out)
            }
            out.length()
        } finally {
            tmp.delete()
        }
    }
}
