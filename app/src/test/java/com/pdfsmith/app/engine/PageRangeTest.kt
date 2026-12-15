package com.pdfsmith.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PageRange 是纯 Kotlin，不依赖 Android，所以这些测试不跑 Robolectric 也能过。
 *
 * 注意：`9,11,99` 在 10 页的文档上只返回 [9] —— 11 和 99 都超出范围，被丢弃。
 * 这是刻意的：拆分时静默忽略越界页码，比直接报错更符合用户预期。
 */
class PageRangeTest {

    @Test
    fun `range, single and open ended`() {
        assertEquals(listOf(1, 2, 3, 7, 9, 10), PageRange.parse("1-3,7,9-", 10))
    }

    @Test
    fun `reversed range is normalized`() {
        assertEquals(listOf(2, 3, 4, 5), PageRange.parse("5-2", 10))
    }

    @Test
    fun `out of bounds pages are dropped`() {
        assertEquals(listOf(9), PageRange.parse("9,11,99", 10))
    }

    @Test
    fun `duplicates collapse`() {
        assertEquals(listOf(1, 2, 3), PageRange.parse("1-3,2,2,1", 10))
    }

    @Test
    fun `chinese full width comma works`() {
        assertEquals(listOf(1, 5), PageRange.parse("1，5", 10))
    }

    @Test
    fun `blank yields nothing`() {
        assertTrue(PageRange.parse("  ", 10).isEmpty())
    }

    @Test
    fun `spaces around dash are tolerated`() {
        assertEquals(listOf(1, 2, 3, 7), PageRange.parse("1 - 3, 7", 10))
    }

    @Test
    fun `lone dash means all pages`() {
        assertEquals(listOf(1, 2, 3, 4), PageRange.parse("-", 4))
    }

    @Test
    fun `single page`() {
        assertEquals(listOf(5), PageRange.parse("5", 10))
    }

    @Test
    fun `zero page document yields nothing`() {
        assertTrue(PageRange.parse("1-3", 0).isEmpty())
    }

    @Test
    fun `garbage yields nothing`() {
        assertTrue(PageRange.parse("abc", 10).isEmpty())
    }

    @Test
    fun `compress merges consecutive runs`() {
        assertEquals("1-3,7,9-11", PageRange.compress("1-3,7,9-11", 20))
    }

    @Test
    fun `compress single page`() {
        assertEquals("5", PageRange.compress("5", 20))
    }

    @Test
    fun `compress sorts unsorted input`() {
        assertEquals("1-3,7", PageRange.compress("7,1-3", 20))
    }

    @Test
    fun `parse then compress roundtrip`() {
        val pages = PageRange.parse("1-3,7,9-", 10)
        assertEquals("1-3,7,9-10", PageRange.compress(pages.joinToString(","), 10))
    }
}
