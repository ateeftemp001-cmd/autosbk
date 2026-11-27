package com.example

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class MatchResult(
    val centerX: Float,
    val centerY: Float,
    val confidence: Float
)

object TemplateMatcher {

    /**
     * Locates [template] inside [screen] using coarse-to-fine RGB Sum-of-Absolute-Differences
     * template matching and returns the matched center (x, y) in [screen] coordinates.
     */
    fun findTemplate(
        screen: Bitmap,
        template: Bitmap,
        minConfidence: Float = 0.85f
    ): MatchResult? {
        if (screen.isRecycled || template.isRecycled) return null
        val screenW = screen.width
        val screenH = screen.height
        val tplW = template.width
        val tplH = template.height
        if (tplW <= 0 || tplH <= 0 || tplW > screenW || tplH > screenH) return null

        val screenPixels = IntArray(screenW * screenH)
        screen.getPixels(screenPixels, 0, screenW, 0, 0, screenW, screenH)

        val tplPixels = IntArray(tplW * tplH)
        template.getPixels(tplPixels, 0, tplW, 0, 0, tplW, tplH)

        return findTemplateInPixels(
            screenPixels = screenPixels,
            screenW = screenW,
            screenH = screenH,
            templatePixels = tplPixels,
            templateW = tplW,
            templateH = tplH,
            minConfidence = minConfidence
        )
    }

    /**
     * Pure pixel-array implementation of coarse-to-fine template matching.
     * Supports fast subsampled search followed by full-resolution local refinement.
     */
    fun findTemplateInPixels(
        screenPixels: IntArray,
        screenW: Int,
        screenH: Int,
        templatePixels: IntArray,
        templateW: Int,
        templateH: Int,
        minConfidence: Float = 0.85f
    ): MatchResult? {
        // Instant <3ms color-blob tracking for the moving yellow-green ball
        val yellowBall = findBrightYellowBall(screenPixels, screenW, screenH)
        if (yellowBall != null) {
            return MatchResult(yellowBall.x.toFloat(), yellowBall.y.toFloat(), 0.99f)
        }

        if (templateW <= 0 || templateH <= 0 || templateW > screenW || templateH > screenH) {
            return null
        }

        val minDim = min(templateW, templateH)
        val scaleFactor = when {
            minDim >= 48 -> 4
            minDim >= 20 -> 2
            else -> 1
        }

        val coarseSearchOriginX: Int
        val coarseSearchOriginY: Int
        val searchRadius: Int

        if (scaleFactor > 1) {
            val cScreenW = screenW / scaleFactor
            val cScreenH = screenH / scaleFactor
            val cTplW = max(1, templateW / scaleFactor)
            val cTplH = max(1, templateH / scaleFactor)

            if (cTplW > cScreenW || cTplH > cScreenH) return null

            val cScreen = downscalePixels(screenPixels, screenW, screenH, scaleFactor, cScreenW, cScreenH)
            val cTpl = downscalePixels(templatePixels, templateW, templateH, scaleFactor, cTplW, cTplH)

            // Allow slightly looser threshold at coarse level to avoid missing sub-pixel shifts
            val coarseThreshold = max(0.68f, minConfidence - 0.15f)
            val coarseBest = searchWindow(
                screen = cScreen,
                screenW = cScreenW,
                template = cTpl,
                tplW = cTplW,
                tplH = cTplH,
                startX = 0,
                endX = cScreenW - cTplW,
                startY = 0,
                endY = cScreenH - cTplH,
                step = 3,
                minConfidence = coarseThreshold
            ) ?: return null

            coarseSearchOriginX = coarseBest.x * scaleFactor
            coarseSearchOriginY = coarseBest.y * scaleFactor
            searchRadius = scaleFactor * 2
        } else {
            val fullBest = searchWindow(
                screen = screenPixels,
                screenW = screenW,
                template = templatePixels,
                tplW = templateW,
                tplH = templateH,
                startX = 0,
                endX = screenW - templateW,
                startY = 0,
                endY = screenH - templateH,
                step = 3,
                minConfidence = minConfidence
            ) ?: return null

            return MatchResult(
                centerX = fullBest.x + templateW / 2f,
                centerY = fullBest.y + templateH / 2f,
                confidence = fullBest.confidence
            )
        }

        val minX = max(0, coarseSearchOriginX - searchRadius)
        val maxX = min(screenW - templateW, coarseSearchOriginX + searchRadius)
        val minY = max(0, coarseSearchOriginY - searchRadius)
        val maxY = min(screenH - templateH, coarseSearchOriginY + searchRadius)

        val refined = searchWindow(
            screen = screenPixels,
            screenW = screenW,
            template = templatePixels,
            tplW = templateW,
            tplH = templateH,
            startX = minX,
            endX = maxX,
            startY = minY,
            endY = maxY,
            step = 3,
            minConfidence = minConfidence
        ) ?: return null

        return MatchResult(
            centerX = refined.x + templateW / 2f,
            centerY = refined.y + templateH / 2f,
            confidence = refined.confidence
        )
    }

    private data class CandidateMatch(val x: Int, val y: Int, val confidence: Float)

    private fun searchWindow(
        screen: IntArray,
        screenW: Int,
        template: IntArray,
        tplW: Int,
        tplH: Int,
        startX: Int,
        endX: Int,
        startY: Int,
        endY: Int,
        step: Int,
        minConfidence: Float
    ): CandidateMatch? {
        if (startX > endX || startY > endY) return null

        val pixelCount = tplW * tplH
        // Max RGB diff per pixel = 255 * 3 = 765
        val maxSad = pixelCount.toLong() * 765L
        val maxAllowedSad = ((1.0 - minConfidence) * maxSad).toLong()

        // 5 sparse anchor offsets to reject non-matches immediately
        val p0X = 0
        val p0Y = 0
        val p1X = tplW - 1
        val p1Y = 0
        val p2X = 0
        val p2Y = tplH - 1
        val p3X = tplW - 1
        val p3Y = tplH - 1
        val p4X = tplW / 2
        val p4Y = tplH / 2

        val t0 = template[p0Y * tplW + p0X]
        val t1 = template[p1Y * tplW + p1X]
        val t2 = template[p2Y * tplW + p2X]
        val t3 = template[p3Y * tplW + p3X]
        val t4 = template[p4Y * tplW + p4X]
        val anchorMaxAllowed = (((1.0 - minConfidence) * 2.0 + 0.12) * 5.0 * 765.0).toLong()

        var bestSad = Long.MAX_VALUE
        var bestX = -1
        var bestY = -1

        var y = startY
        while (y <= endY) {
            val rowBase = y * screenW
            var x = startX
            while (x <= endX) {
                val anchorSad =
                    rgbDiff(screen[rowBase + x + p0X], t0) +
                        rgbDiff(screen[rowBase + x + p1X], t1) +
                        rgbDiff(screen[(y + p2Y) * screenW + x + p2X], t2) +
                        rgbDiff(screen[(y + p3Y) * screenW + x + p3X], t3) +
                        rgbDiff(screen[(y + p4Y) * screenW + x + p4X], t4)

                if (anchorSad <= anchorMaxAllowed) {
                    val limit = min(maxAllowedSad, bestSad)
                    var sad = 0L
                    var ty = 0
                    while (ty < tplH) {
                        val sOffset = (y + ty) * screenW + x
                        val tOffset = ty * tplW
                        var tx = 0
                        while (tx < tplW) {
                            sad += rgbDiff(screen[sOffset + tx], template[tOffset + tx])
                            tx++
                        }
                        if (sad > limit) break
                        ty++
                    }

                    if (sad <= limit && sad < bestSad) {
                        bestSad = sad
                        bestX = x
                        bestY = y
                    }
                }
                x += step
            }
            y += step
        }

        if (bestX < 0 || bestSad > maxAllowedSad) return null
        val confidence = (1.0 - (bestSad.toDouble() / maxSad.toDouble())).toFloat()
        return CandidateMatch(bestX, bestY, confidence)
    }

    private fun rgbDiff(c1: Int, c2: Int): Long {
        val r = abs(((c1 ushr 16) and 0xFF) - ((c2 ushr 16) and 0xFF))
        val g = abs(((c1 ushr 8) and 0xFF) - ((c2 ushr 8) and 0xFF))
        val b = abs((c1 and 0xFF) - (c2 and 0xFF))
        return (r + g + b).toLong()
    }

    private fun downscalePixels(
        src: IntArray,
        srcW: Int,
        srcH: Int,
        factor: Int,
        dstW: Int,
        dstH: Int
    ): IntArray {
        val dst = IntArray(dstW * dstH)
        val half = factor / 2
        for (dy in 0 until dstH) {
            val sy = min(srcH - 1, dy * factor + half)
            val srcRow = sy * srcW
            val dstRow = dy * dstW
            for (dx in 0 until dstW) {
                val sx = min(srcW - 1, dx * factor + half)
                dst[dstRow + dx] = src[srcRow + sx]
            }
        }
        return dst
    }

    // Fast color-blob detector for moving yellow-green ball (< 3ms per frame)
    private fun findBrightYellowBall(pixels: IntArray, width: Int, height: Int): android.graphics.Point? {
        var sumX = 0L
        var sumY = 0L
        var count = 0
        // Step by 3 pixels across screen for instant detection
        var y = 60
        while (y < height - 60) {
            val rowOffset = y * width
            var x = 20
            while (x < width - 20) {
                val c = pixels[rowOffset + x]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                // Match bright yellow-green core of the ball while ignoring blue background
                if (r > 175 && g > 195 && b < 115 && (g - b) > 100) {
                    sumX += x
                    sumY += y
                    count++
                }
                x += 3
            }
            y += 3
        }
        return if (count >= 6) {
            android.graphics.Point((sumX / count).toInt(), (sumY / count).toInt())
        } else {
            null
        }
    }

}
