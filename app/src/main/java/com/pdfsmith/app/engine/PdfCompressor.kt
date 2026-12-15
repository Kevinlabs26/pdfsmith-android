package com.pdfsmith.app.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.roundToInt

/**
 * 端上压缩。
 *
 * 设计参考了 Folio 与 PaperKnife 的做法（见 recon 报告）：
 *  **质量档位是主旋钮，目标体积是可选约束。**
 *  用户选 Balanced，就是想要"质量还行、文件够小"；只有在撞到上传上限时
 *  才额外给一个"必须小于 2MB"的硬约束，此时引擎自动降档直到满足。
 *
 * 实现：PdfRenderer 把每页按目标 DPI 渲染成位图 → JPEG 编码 → PDFBox 以
 * DCT 图像嵌入新页面。体积主要掉在两处：
 *   1. 原 PDF 常塞入 3000px 手机原图，重渲染到 120 DPI 直接砍掉 85% 像素
 *   2. JPEG 有损编码比原始 Flate 无损小得多
 *
 * 代价：文字变图片，不可选中、不可搜索、链接失效。UI 必须明说。
 */
object PdfCompressor {

    private const val TAG = "PdfCompressor"

    /** 目标体积的上下界，与 UI 校验保持一致 */
    const val MIN_TARGET_BYTES = 50_000L        // 50 KB
    const val MAX_TARGET_BYTES = 50_000_000L    // 50 MB

    data class Config(val dpi: Int, val quality: Int, val tier: Tier) {
        override fun toString() = "${tier.label} · ${dpi}dpi q$quality"
    }

    enum class Tier(val label: String) {
        HIGH("High"),
        BALANCED("Balanced"),
        SMALL("Small"),
        NONE("Best effort")
    }

    /**
     * 从高画质到低画质。tier 决定从哪一档起步，之后逐档下调直到满足目标体积。
     * 档位间隔刻意做得密：宁可多跑一档，也不要一次降太多导致画质断崖。
     */
    private val LADDER = listOf(
        Config(180, 88, Tier.HIGH),
        Config(165, 84, Tier.HIGH),
        Config(150, 82, Tier.HIGH),   // ← HIGH 起点
        Config(140, 76, Tier.BALANCED),
        Config(130, 70, Tier.BALANCED),
        Config(120, 64, Tier.BALANCED), // ← BALANCED 起点
        Config(110, 58, Tier.SMALL),
        Config(100, 52, Tier.SMALL),
        Config(90, 46, Tier.SMALL),     // ← SMALL 起点
        Config(80, 40, Tier.NONE),
        Config(72, 34, Tier.NONE),
        Config(64, 30, Tier.NONE),
        Config(56, 26, Tier.NONE)
    )

    fun startIndexFor(tier: Tier): Int = when (tier) {
        Tier.HIGH -> 0
        Tier.BALANCED -> 3
        Tier.SMALL -> 6
        Tier.NONE -> 0
    }

    /** 刻意不叫 Result：会和 kotlin.Result 撞名，导致 `Result.success` 之类的解析歧义 */
    data class Output(
        val file: File,
        val bytes: Long,
        val config: Config,
        val pageCount: Int,
        val targetBytes: Long?,
        /**
         * 是否达标。**null 表示没有设定上限**，此时"达标"这个概念不适用。
         * 不要用 true 兜底 —— UI 会误报"已满足 2MB 限制"。
         */
        val metTarget: Boolean?,
        /** 纯文字 PDF 压不动时给出解释，UI 直接显示 */
        val alreadyOptimal: Boolean
    )

    /** 压缩前的预估结果，用于"先估算再执行"的交互 */
    data class Estimate(
        val estimatedBytes: Long,
        val inputBytes: Long,
        val sampledPages: Int,
        val totalPages: Int,
        val config: Config
    ) {
        val reductionPercent: Int
            get() = if (inputBytes <= 0) 0
            else (((inputBytes - estimatedBytes).toDouble() / inputBytes) * 100).roundToInt().coerceIn(0, 99)
    }

    /**
     * @param tier 画质档位，决定起始 DPI/质量
     * @param targetBytes 体积上限；null 表示不限制
     * @param onProgress 0f..1f
     */
    fun compress(
        context: Context,
        src: Uri,
        tier: Tier,
        targetBytes: Long?,
        outFile: File,
        onProgress: (Float) -> Unit = {}
    ): Output {
        outFile.parentFile?.mkdirs()
        requireNotNull(outFile.parentFile) { "输出目录不可用" }

        val local = UriFiles.localCopy(context, src)
        val inputBytes = runCatching { local.length() }.getOrDefault(0L)
        val pfd = ParcelFileDescriptor.open(local, ParcelFileDescriptor.MODE_READ_ONLY)

        var best: Output? = null
        val start = startIndexFor(tier)
        val span = (LADDER.size - start).toFloat()

        pfd.use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                require(renderer.pageCount > 0) { "PDF 没有页面" }

                var index = start
                while (index < LADDER.size) {
                    if (best?.metTarget == true) break
                    val cfg = LADDER[index]

                    val candidate = File(
                        outFile.parentFile,
                        "${outFile.nameWithoutExtension}.t${cfg.dpi}_q${cfg.quality}.pdf"
                    )
                    try {
                        val pages = buildPdf(renderer, cfg, candidate) { frac ->
                            onProgress(((index - start) + frac) / span)
                        }
                        val size = candidate.length()
                        // 只有用户给了上限才谈"达标"；没给上限就是 null，不是 true
                        val met: Boolean? = targetBytes?.let { size <= it }

                        val current = best
                        if (current == null || size < current.bytes) {
                            current?.file?.delete()
                            best = Output(
                                file = candidate,
                                bytes = size,
                                config = cfg,
                                pageCount = pages,
                                targetBytes = targetBytes,
                                metTarget = met,
                                alreadyOptimal = false
                            )
                        } else {
                            candidate.delete()
                        }
                        if (met == true) break
                        if (targetBytes == null && index == start) break  // 无上限：跑首选档位就够
                    } catch (t: Throwable) {
                        Log.w(TAG, "ladder step $cfg failed", t)
                        candidate.delete()
                    }
                    index++
                }
            }
        }

        val raw = best ?: throw IllegalStateException("压缩失败：所有档位都没能产出文件")

        if (raw.file != outFile) {
            raw.file.copyTo(outFile, overwrite = true)
            raw.file.delete()
        }
        onProgress(1f)

        // "压不动"的判定：首选档位的产出反而比原文件大，或只小了不到 2%
        val ineffective = inputBytes > 0 && raw.bytes >= inputBytes * 0.98

        return raw.copy(file = outFile, alreadyOptimal = ineffective)
    }

    /**
     * 压缩前的体积估算。
     *
     * 只渲染前 N 页（默认 2 页）并按页数外推。扫描件每页内容相似，
     * 误差通常在 ±15% 以内，足以让用户决定"值不值得压"。
     * 纯文字 PDF 估出来的值会明显偏大——这正是我们想要的信号。
     */
    fun estimate(
        context: Context,
        src: Uri,
        tier: Tier,
        targetBytes: Long?,
        samplePages: Int = 2
    ): Estimate? {
        val local = runCatching { UriFiles.localCopy(context, src) }.getOrNull() ?: return null
        val inputBytes = local.length()
        val pfd = runCatching {
            ParcelFileDescriptor.open(local, ParcelFileDescriptor.MODE_READ_ONLY)
        }.getOrNull() ?: return null

        return pfd.use { descriptor ->
            runCatching {
                PdfRenderer(descriptor).use { renderer ->
                    val total = renderer.pageCount
                    if (total <= 0) return@use null

                    // 采样页：开头和结尾各取一页，比只取首页更准
                    val picks = if (total <= samplePages) (0 until total).toList()
                    else listOf(0, total - 1).take(samplePages)

                    var bestCfg = LADDER[startIndexFor(tier)]
                    var bestTotal = Long.MAX_VALUE

                    var idx = startIndexFor(tier)
                    while (idx < LADDER.size) {
                        val cfg = LADDER[idx]
                        var sum = 0L
                        for (p in picks) {
                            renderer.openPage(p).use { page ->
                                val px = maxOf(1, (page.width.toFloat() * cfg.dpi / 72f).roundToInt())
                                val py = maxOf(1, (page.height.toFloat() * cfg.dpi / 72f).roundToInt())
                                val bmp = Bitmap.createBitmap(px, py, Bitmap.Config.ARGB_8888)
                                bmp.eraseColor(Color.WHITE)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                val os = ByteArrayOutputStream(px * py / 8)
                                bmp.compress(Bitmap.CompressFormat.JPEG, cfg.quality, os)
                                bmp.recycle()
                                sum += os.size()
                            }
                        }
                        // 按采样比例外推到整份文件，再加 3% 的 PDF 容器开销
                        val projected = (sum.toDouble() / picks.size * total * 1.03).toLong()

                        if (projected < bestTotal) {
                            bestTotal = projected
                            bestCfg = cfg
                        }
                        if (targetBytes != null && projected <= targetBytes) {
                            bestTotal = projected
                            bestCfg = cfg
                            break
                        }
                        idx++
                    }

                    Estimate(
                        estimatedBytes = bestTotal,
                        inputBytes = inputBytes,
                        sampledPages = picks.size,
                        totalPages = total,
                        config = bestCfg
                    )
                }
            }.getOrNull()
        }
    }

    private fun buildPdf(
        renderer: PdfRenderer,
        cfg: Config,
        outFile: File,
        onPageProgress: (Float) -> Unit
    ): Int {
        val doc = PDDocument()
        try {
            val count = renderer.pageCount
            for (i in 0 until count) {
                renderer.openPage(i).use { page ->
                    // page.width/height 单位是 point（1/72 inch）
                    val wPt = page.width.toFloat()
                    val hPt = page.height.toFloat()
                    val px = maxOf(1, (wPt * cfg.dpi / 72f).roundToInt())
                    val py = maxOf(1, (hPt * cfg.dpi / 72f).roundToInt())

                    val bmp = Bitmap.createBitmap(px, py, Bitmap.Config.ARGB_8888)
                    // 透明底编码成 JPEG 会变黑，必须先填白
                    bmp.eraseColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                    val jpeg = ByteArrayOutputStream(px * py / 8).use { bos ->
                        bmp.compress(Bitmap.CompressFormat.JPEG, cfg.quality, bos)
                        bmp.recycle()
                        bos.toByteArray()
                    }

                    val pdPage = PDPage(PDRectangle(wPt, hPt))
                    doc.addPage(pdPage)

                    val image = JPEGFactory.createFromStream(doc, ByteArrayInputStream(jpeg))
                    PDPageContentStream(doc, pdPage).use { cs ->
                        cs.drawImage(image, 0f, 0f, wPt, hPt)
                    }
                }
                onPageProgress((i + 1).toFloat() / count)
            }
            doc.save(outFile)
            return count
        } finally {
            // 必须 close，否则 native 资源累积，压几个大文件就 OOM
            doc.close()
        }
    }

    /** 读页数，用于 UI 展示与档位预估，不产生输出 */
    fun pageCount(context: Context, src: Uri): Int {
        val local = runCatching { UriFiles.localCopy(context, src) }.getOrNull() ?: return 0
        val pfd = ParcelFileDescriptor.open(local, ParcelFileDescriptor.MODE_READ_ONLY)
        return pfd.use { PdfRenderer(it).use { r -> r.pageCount } }
    }
}
