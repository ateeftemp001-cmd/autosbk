package com.example

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.sqrt

data class MatchResult(
    val centerX: Float,
    val centerY: Float,
    val confidence: Float
)

object TemplateMatcher {
    // High strictness (0.90) so plain colors never trigger false clicks
    @Volatile
    var minConfidence: Float = 0.90f

    fun findTemplate(screen: Bitmap, template: Bitmap, minConfidence: Float = 0.90f): MatchResult? {
        val sw = screen.width
        val sh = screen.height
        val tw = template.width
        val th = template.height
        if (tw < 8 || th < 8 || tw >= sw || th >= sh) return null

        // Sample dense grid (every 2px) across the entire cropped image so exact details & text are checked
        val stepX = if (tw > 60) 3 else 2
        val stepY = if (th > 60) 3 else 2

        val xs = ArrayList<Int>()
        val ys = ArrayList<Int>()
        val tR = ArrayList<Int>()
        val tG = ArrayList<Int>()
        val tB = ArrayList<Int>()

        var sumR = 0L
        var sumG = 0L
        var sumB = 0L

        var y = 0
        while (y < th) {
            var x = 0
            while (x < tw) {
                val p = template.getPixel(x, y)
                val alpha = (p ushr 24) and 0xFF
                if (alpha > 200) {
                    val r = (p shr 16) and 0xFF
                    val g = (p shr 8) and 0xFF
                    val b = p and 0xFF
                    xs.add(x)
                    ys.add(y)
                    tR.add(r)
                    tG.add(g)
                    tB.add(b)
                    sumR += r
                    sumG += g
                    sumB += b
                }
                x += stepX
            }
            y += stepY
        }

        val n = xs.size
        if (n < 16) return null

        // Check variance so flat single-color crops are rejected
        val meanR = sumR.toDouble() / n
        val meanG = sumG.toDouble() / n
        val meanB = sumB.toDouble() / n
        var variance = 0.0
        for (i in 0 until n) {
            val dr = tR[i] - meanR
            val dg = tG[i] - meanG
            val db = tB[i] - meanB
            variance += dr * dr + dg * dg + db * db
        }
        if (variance < 350.0 * n) return null

        val screenPixels = IntArray(sw * sh)
        screen.getPixels(screenPixels, 0, sw, 0, 0, sw, sh)

        val maxX = sw - tw
        val maxY = sh - th
        val coarseStep = 3

        var bestScore = 0.0
        var bestX = -1
        var bestY = -1

        // Strict per-pixel RGB similarity: every sampled pixel must closely match the uploaded image
        fun matchScoreAt(ox: Int, oy: Int): Double {
            // 5-point instant rejection (4 corners + center)
            val probeIdx = intArrayOf(0, n / 5, n / 2, (4 * n) / 5, n - 1)
            for (idx in probeIdx) {
                val sp = screenPixels[(oy + ys[idx]) * sw + (ox + xs[idx])]
                val dr = abs(((sp shr 16) and 0xFF) - tR[idx])
                val dg = abs(((sp shr 8) and 0xFF) - tG[idx])
                val db = abs((sp and 0xFF) - tB[idx])
                if (dr > 32 || dg > 32 || db > 32) return 0.0
            }

            var matchedPixels = 0
            var totalChannelError = 0L
            val maxAllowedError = n * 3L * 255L

            for (i in 0 until n) {
                val sp = screenPixels[(oy + ys[i]) * sw + (ox + xs[i])]
                val dr = abs(((sp shr 16) and 0xFF) - tR[i])
                val dg = abs(((sp shr 8) and 0xFF) - tG[i])
                val db = abs((sp and 0xFF) - tB[i])
                val err = dr + dg + db
                totalChannelError += err
                if (dr <= 28 && dg <= 28 && db <= 28) {
                    matchedPixels++
                }
            }

            val inlierRatio = matchedPixels.toDouble() / n.toDouble()
            // Require at least 82% of pixels inside the image to match within tight RGB tolerance
            if (inlierRatio < 0.82) return 0.0

            val pixelAccuracy = 1.0 - (totalChannelError.toDouble() / maxAllowedError.toDouble())
            return (inlierRatio * 0.60) + (pixelAccuracy * 0.40)
        }

        var oy = 0
        while (oy <= maxY) {
            var ox = 0
            while (ox <= maxX) {
                val score = matchScoreAt(ox, oy)
                if (score > bestScore) {
                    bestScore = score
                    bestX = ox
                    bestY = oy
                }
                ox += coarseStep
            }
            oy += coarseStep
        }

        if (bestX < 0 || bestScore < (minConfidence - 0.06f)) return null

        // Fine 1px search around best match
        val startX = (bestX - coarseStep).coerceAtLeast(0)
        val endX = (bestX + coarseStep).coerceAtMost(maxX)
        val startY = (bestY - coarseStep).coerceAtLeast(0)
        val endY = (bestY + coarseStep).coerceAtMost(maxY)

        for (ry in startY..endY) {
            for (rx in startX..endX) {
                val score = matchScoreAt(rx, ry)
                if (score > bestScore) {
                    bestScore = score
                    bestX = rx
                    bestY = ry
                }
            }
        }

        if (bestScore < minConfidence) return null

        return MatchResult(
            centerX = bestX + (tw / 2f),
            centerY = bestY + (th / 2f),
            confidence = bestScore.toFloat().coerceIn(0f, 1f)
        )
    }
}
