package com.example

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class TemplateMatcherTest {

    @Test
    fun `finds large target center coordinates accurately`() {
        val screenW = 400
        val screenH = 400
        val screen = IntArray(screenW * screenH) { 0xFF1E293B.toInt() }

        val tplW = 60
        val tplH = 60
        val template = IntArray(tplW * tplH)
        for (y in 0 until tplH) {
            for (x in 0 until tplW) {
                val color = if ((x + y) % 2 == 0) 0xFFEF4444.toInt() else 0xFFFACC15.toInt()
                template[y * tplW + x] = color
            }
        }

        val topLeftX = 170
        val topLeftY = 210
        for (y in 0 until tplH) {
            for (x in 0 until tplW) {
                screen[(topLeftY + y) * screenW + (topLeftX + x)] = template[y * tplW + x]
            }
        }

        val match = TemplateMatcher.findTemplateInPixels(
            screenPixels = screen,
            screenW = screenW,
            screenH = screenH,
            templatePixels = template,
            templateW = tplW,
            templateH = tplH,
            minConfidence = 0.90f
        )

        assertNotNull(match)
        assertEquals(topLeftX + tplW / 2f, match!!.centerX, 1.0f)
        assertEquals(topLeftY + tplH / 2f, match.centerY, 1.0f)
    }

    @Test
    fun `returns null when target is absent from screen`() {
        val screenW = 200
        val screenH = 200
        val screen = IntArray(screenW * screenH) { 0xFF0F172A.toInt() }
        val template = IntArray(32 * 32) { 0xFF22C55E.toInt() }

        val match = TemplateMatcher.findTemplateInPixels(
            screenPixels = screen,
            screenW = screenW,
            screenH = screenH,
            templatePixels = template,
            templateW = 32,
            templateH = 32,
            minConfidence = 0.85f
        )

        assertNull(match)
    }
}
