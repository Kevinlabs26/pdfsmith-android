package com.pdfsmith.app.engine

/**
 * RedactRegion 的纯逻辑测试。
 *
 * 不依赖 Android，可以脱离设备直接编译运行。
 * 几何计算是最容易写错、又最难在真机上肉眼发现的部分。
 */
object RedactRegionSelfTest {

    fun run(): Int {
        var pass = 0
        var fail = 0

        fun check(name: String, actual: Any?, expected: Any?) {
            if (actual == expected) {
                pass++
                println("  PASS  $name  -> $actual")
            } else {
                fail++
                println("  FAIL  $name  actual=$actual expected=$expected")
            }
        }

        /**
         * 浮点必须用容差比较。
         * 0.6f - 0.2f 在 IEEE 754 里等于 0.40000004，不是 0.4f。
         * 这不是 bug，是规格 —— 测试写死 equals 才是 bug。
         */
        fun checkClose(name: String, actual: Float, expected: Float, eps: Float = 1e-5f) {
            if (kotlin.math.abs(actual - expected) <= eps) {
                pass++
                println("  PASS  $name  -> $actual (≈$expected)")
            } else {
                fail++
                println("  FAIL  $name  actual=$actual expected=$expected")
            }
        }

        // ---- isValid ----
        check("normal box valid", RedactRegion(0, 0.1f, 0.1f, 0.5f, 0.3f).isValid, true)
        check("hairline width invalid", RedactRegion(0, 0.1f, 0.1f, 0.1005f, 0.3f).isValid, false)
        check("hairline height invalid", RedactRegion(0, 0.1f, 0.1f, 0.5f, 0.1005f).isValid, false)
        check("zero area invalid", RedactRegion(0, 0.2f, 0.2f, 0.2f, 0.2f).isValid, false)
        check("reversed coords invalid", RedactRegion(0, 0.6f, 0.6f, 0.3f, 0.3f).isValid, false)
        check("full page valid", RedactRegion(0, 0f, 0f, 1f, 1f).isValid, true)

        // ---- normalized ----
        val rev = RedactRegion(2, 0.6f, 0.7f, 0.2f, 0.3f).normalized()
        check("normalized left", rev.left, 0.2f)
        check("normalized top", rev.top, 0.3f)
        check("normalized right", rev.right, 0.6f)
        check("normalized bottom", rev.bottom, 0.7f)
        check("normalized becomes valid", rev.isValid, true)
        check("normalized keeps page", rev.pageIndex, 2)

        // ---- 越界钳制 ----
        val clamped = RedactRegion(0, -0.5f, -0.2f, 1.8f, 1.9f).normalized()
        check("clamp left", clamped.left, 0f)
        check("clamp top", clamped.top, 0f)
        check("clamp right", clamped.right, 1f)
        check("clamp bottom", clamped.bottom, 1f)

        // ---- 比例 ----
        val r = RedactRegion(0, 0.25f, 0.20f, 0.75f, 0.60f)
        checkClose("width ratio", r.widthRatio, 0.5f)
        checkClose("height ratio", r.heightRatio, 0.4f)
        checkClose("area ratio", r.areaRatio, 0.2f)

        // ---- fromDrag ----
        val drag = RedactRegion.fromDrag(1, 80f, 40f, 20f, 100f, 200, 400)
        check("drag left", drag?.left, 0.1f)
        check("drag top", drag?.top, 0.1f)
        check("drag right", drag?.right, 0.4f)
        check("drag bottom", drag?.bottom, 0.25f)
        check("drag page", drag?.pageIndex, 1)

        check(
            "drag too small returns null",
            RedactRegion.fromDrag(0, 10f, 10f, 10.1f, 10.1f, 1000, 1000),
            null
        )
        check(
            "drag on zero canvas returns null",
            RedactRegion.fromDrag(0, 0f, 0f, 10f, 10f, 0, 0),
            null
        )

        println("\n==== redact region: $pass passed, $fail failed ====")
        return fail
    }
}

fun main() {
    val failures = RedactRegionSelfTest.run()
    if (failures > 0) kotlin.system.exitProcess(1)
}
