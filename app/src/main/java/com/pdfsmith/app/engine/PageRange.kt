package com.pdfsmith.app.engine

/** "1-3,7,9-" 这种页码范围解析，页码从 1 开始，末尾的 "-" 表示到最后一页 */
object PageRange {

    fun parse(expr: String, totalPages: Int): List<Int> {
        if (totalPages <= 0) return emptyList()
        // 注意：第二个参数必须是空字符串 ""，不能是空字符 ''（Kotlin 无空字符字面量）
        val cleaned = expr.replace('，', ',').replace(" ", "")
        if (cleaned.isBlank()) return emptyList()
        val out = LinkedHashSet<Int>()
        cleaned.split(',').filter { it.isNotBlank() }.forEach { token ->
            when {
                token == "-" -> (1..totalPages).forEach { out += it }
                token.contains('-') -> {
                    val parts = token.split('-')
                    val startRaw = parts.getOrNull(0)?.toIntOrNull()
                    val endRaw = parts.getOrNull(1)?.toIntOrNull()
                    val start = (startRaw ?: 1).coerceIn(1, totalPages)
                    val end = (endRaw ?: totalPages).coerceIn(1, totalPages)
                    if (start <= end) (start..end).forEach { out += it } else (end..start).forEach { out += it }
                }
                else -> token.toIntOrNull()?.let { if (it in 1..totalPages) out += it }
            }
        }
        return out.sorted()
    }

    fun compress(expr: String, totalPages: Int): String {
        val pages = parse(expr, totalPages)
        if (pages.isEmpty()) return ""
        val sb = StringBuilder()
        var runStart = pages.first()
        var prev = runStart
        pages.drop(1).forEach { p ->
            if (p == prev + 1) {
                prev = p
            } else {
                sb.appendRun(runStart, prev)
                runStart = p
                prev = p
            }
        }
        sb.appendRun(runStart, prev)
        return sb.toString()
    }

    private fun StringBuilder.appendRun(a: Int, b: Int) {
        if (isNotEmpty()) append(',')
        append(if (a == b) "$a" else "$a-$b")
    }
}
