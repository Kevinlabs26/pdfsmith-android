package com.pdfsmith.app.engine

/**
 * 一块要涂黑的区域，坐标归一化到 0..1。
 *
 * **刻意放在独立文件里，不依赖任何 Android 类** —— 这样它能脱离设备编译和测试，
 * 和 PageRange 一样。几何计算是最容易写错又最难在真机上发现的部分，
 * 值得为它保持可测性。
 */
data class RedactRegion(
    val pageIndex: Int,
    /** 距页面左边，0..1 */
    val left: Float,
    /** 距页面**顶边**，0..1。注意 PDF 原点在左下，转换在渲染层做 */
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    /** 太小的框是误触，不该产生一个看不见的涂黑 */
    val isValid: Boolean
        get() = right - left > MIN_WIDTH && bottom - top > MIN_HEIGHT

    /** 归一化并修正反向拖动（从右下往左上拖） */
    fun normalized(): RedactRegion = RedactRegion(
        pageIndex = pageIndex,
        left = minOf(left, right).coerceIn(0f, 1f),
        top = minOf(top, bottom).coerceIn(0f, 1f),
        right = maxOf(left, right).coerceIn(0f, 1f),
        bottom = maxOf(top, bottom).coerceIn(0f, 1f)
    )

    val widthRatio: Float get() = (right - left).coerceAtLeast(0f)
    val heightRatio: Float get() = (bottom - top).coerceAtLeast(0f)
    val areaRatio: Float get() = widthRatio * heightRatio

    companion object {
        const val MIN_WIDTH = 0.002f
        const val MIN_HEIGHT = 0.001f

        /** 从画布拖动坐标构造，自动排序左右上下 */
        fun fromDrag(
            pageIndex: Int,
            x1: Float,
            y1: Float,
            x2: Float,
            y2: Float,
            canvasWidth: Int,
            canvasHeight: Int
        ): RedactRegion? {
            if (canvasWidth <= 0 || canvasHeight <= 0) return null
            val r = RedactRegion(
                pageIndex = pageIndex,
                left = (minOf(x1, x2) / canvasWidth).coerceIn(0f, 1f),
                top = (minOf(y1, y2) / canvasHeight).coerceIn(0f, 1f),
                right = (maxOf(x1, x2) / canvasWidth).coerceIn(0f, 1f),
                bottom = (maxOf(y1, y2) / canvasHeight).coerceIn(0f, 1f)
            )
            return if (r.isValid) r else null
        }
    }
}
