package com.fazo.vr

import android.graphics.Bitmap
import kotlin.math.abs

/**
 * Lightweight global image-shift estimator for a phone without a gyroscope.
 * It downsamples camera frames and searches for the best translational match.
 * This gives a rough rotational-look fallback, not 6DoF room tracking.
 */
class SceneMotionEstimator {
    private val width = 64
    private val height = 48
    private var previous: IntArray? = null

    fun reset() { previous = null }

    fun update(bitmap: Bitmap): Pair<Float, Float>? {
        val scaled = Bitmap.createScaledBitmap(bitmap, width, height, true)
        val pixels = IntArray(width * height)
        scaled.getPixels(pixels, 0, width, 0, 0, width, height)
        if (scaled !== bitmap) scaled.recycle()

        val gray = IntArray(pixels.size)
        for (i in pixels.indices) {
            val color = pixels[i]
            val r = (color shr 16) and 0xff
            val g = (color shr 8) and 0xff
            val b = color and 0xff
            gray[i] = (r * 3 + g * 6 + b) / 10
        }

        val old = previous
        previous = gray
        if (old == null) return null

        var bestDx = 0
        var bestDy = 0
        var bestCost = Long.MAX_VALUE
        for (dy in -4..4) for (dx in -5..5) {
            var cost = 0L
            var samples = 0
            for (y in 6 until height - 6 step 3) {
                val py = y + dy
                for (x in 6 until width - 6 step 3) {
                    val px = x + dx
                    cost += abs(gray[y * width + x] - old[py * width + px])
                    samples++
                }
            }
            if (samples > 0) {
                val mean = cost / samples
                if (mean < bestCost) { bestCost = mean; bestDx = dx; bestDy = dy }
            }
        }
        if (bestCost > 34L || (bestDx == 0 && bestDy == 0)) return null
        return Pair(bestDx.toFloat(), bestDy.toFloat())
    }
}
