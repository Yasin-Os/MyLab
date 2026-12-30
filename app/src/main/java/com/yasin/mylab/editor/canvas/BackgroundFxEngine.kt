package com.yasin.mylab.editor.canvas

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.yasin.mylab.editor.model.BgBlurMode
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random

object BackgroundFxEngine {

    /**
     * Generates a blurred/pixelated/frosted copy of [source] using pure Kotlin pixel processing
     * on a compact working bitmap so it runs smoothly across API 24-35 with zero extra dependencies.
     */
    fun applyBlurMode(source: Bitmap, mode: BgBlurMode, strength: Float): Bitmap {
        if (mode == BgBlurMode.NONE || strength <= 0.5f) return source
        val clamped = strength.coerceIn(1f, 100f)

        return when (mode) {
            BgBlurMode.NONE -> source
            BgBlurMode.PIXELATE -> {
                val block = (3 + (clamped / 100f) * 34f).roundToInt().coerceAtLeast(3)
                val sw = (source.width / block).coerceAtLeast(8)
                val sh = (source.height / block).coerceAtLeast(8)
                val small = Bitmap.createScaledBitmap(source, sw, sh, true)
                val out = Bitmap.createScaledBitmap(small, source.width, source.height, false)
                if (small !== source) small.recycle()
                out
            }
            BgBlurMode.GAUSSIAN -> {
                val targetMax = 260
                val scale = min(1f, targetMax.toFloat() / max(source.width, source.height))
                val sw = (source.width * scale).roundToInt().coerceAtLeast(16)
                val sh = (source.height * scale).roundToInt().coerceAtLeast(16)
                val work = Bitmap.createScaledBitmap(source, sw, sh, true)
                val radius = (1 + (clamped / 100f) * 14f).roundToInt().coerceIn(1, 16)
                fastBoxBlurInPlace(work, radius, passes = 2)
                work
            }
            BgBlurMode.MOTION -> {
                val targetMax = 300
                val scale = min(1f, targetMax.toFloat() / max(source.width, source.height))
                val sw = (source.width * scale).roundToInt().coerceAtLeast(16)
                val sh = (source.height * scale).roundToInt().coerceAtLeast(16)
                val work = Bitmap.createScaledBitmap(source, sw, sh, true)
                val radius = (2 + (clamped / 100f) * 24f).roundToInt().coerceIn(2, 28)
                horizontalMotionBlurInPlace(work, radius)
                work
            }
            BgBlurMode.FROSTED -> {
                val targetMax = 260
                val scale = min(1f, targetMax.toFloat() / max(source.width, source.height))
                val sw = (source.width * scale).roundToInt().coerceAtLeast(16)
                val sh = (source.height * scale).roundToInt().coerceAtLeast(16)
                val work = Bitmap.createScaledBitmap(source, sw, sh, true)
                val radius = (2 + (clamped / 100f) * 12f).roundToInt().coerceIn(2, 14)
                fastBoxBlurInPlace(work, radius, passes = 2)
                val c = Canvas(work)
                val frostAlpha = (20 + (clamped / 100f) * 75f).toInt().coerceIn(20, 110)
                c.drawColor(Color.argb(frostAlpha, 235, 245, 255))
                work
            }
        }
    }

    private fun fastBoxBlurInPlace(bmp: Bitmap, radius: Int, passes: Int) {
        val w = bmp.width
        val h = bmp.height
        val pixels = IntArray(w * h)
        val tmp = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)
        val div = radius * 2 + 1

        repeat(passes) {
            // Horizontal pass
            for (y in 0 until h) {
                var rSum = 0
                var gSum = 0
                var bSum = 0
                val rowOff = y * w
                for (i in -radius..radius) {
                    val px = pixels[rowOff + i.coerceIn(0, w - 1)]
                    rSum += (px shr 16) and 0xFF
                    gSum += (px shr 8) and 0xFF
                    bSum += px and 0xFF
                }
                for (x in 0 until w) {
                    tmp[rowOff + x] = (0xFF shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
                    val oldPx = pixels[rowOff + (x - radius).coerceIn(0, w - 1)]
                    val newPx = pixels[rowOff + (x + radius + 1).coerceIn(0, w - 1)]
                    rSum += ((newPx shr 16) and 0xFF) - ((oldPx shr 16) and 0xFF)
                    gSum += ((newPx shr 8) and 0xFF) - ((oldPx shr 8) and 0xFF)
                    bSum += (newPx and 0xFF) - (oldPx and 0xFF)
                }
            }
            // Vertical pass
            for (x in 0 until w) {
                var rSum = 0
                var gSum = 0
                var bSum = 0
                for (i in -radius..radius) {
                    val px = tmp[i.coerceIn(0, h - 1) * w + x]
                    rSum += (px shr 16) and 0xFF
                    gSum += (px shr 8) and 0xFF
                    bSum += px and 0xFF
                }
                for (y in 0 until h) {
                    pixels[y * w + x] = (0xFF shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
                    val oldPx = tmp[(y - radius).coerceIn(0, h - 1) * w + x]
                    val newPx = tmp[(y + radius + 1).coerceIn(0, h - 1) * w + x]
                    rSum += ((newPx shr 16) and 0xFF) - ((oldPx shr 16) and 0xFF)
                    gSum += ((newPx shr 8) and 0xFF) - ((oldPx shr 8) and 0xFF)
                    bSum += (newPx and 0xFF) - (oldPx and 0xFF)
                }
            }
        }
        bmp.setPixels(pixels, 0, w, 0, 0, w, h)
    }

    private fun horizontalMotionBlurInPlace(bmp: Bitmap, radius: Int) {
        val w = bmp.width
        val h = bmp.height
        val pixels = IntArray(w * h)
        val out = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)
        val div = radius * 2 + 1
        for (y in 0 until h) {
            var rSum = 0
            var gSum = 0
            var bSum = 0
            val rowOff = y * w
            for (i in -radius..radius) {
                val px = pixels[rowOff + i.coerceIn(0, w - 1)]
                rSum += (px shr 16) and 0xFF
                gSum += (px shr 8) and 0xFF
                bSum += px and 0xFF
            }
            for (x in 0 until w) {
                out[rowOff + x] = (0xFF shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
                val oldPx = pixels[rowOff + (x - radius).coerceIn(0, w - 1)]
                val newPx = pixels[rowOff + (x + radius + 1).coerceIn(0, w - 1)]
                rSum += ((newPx shr 16) and 0xFF) - ((oldPx shr 16) and 0xFF)
                gSum += ((newPx shr 8) and 0xFF) - ((oldPx shr 8) and 0xFF)
                bSum += (newPx and 0xFF) - (oldPx and 0xFF)
            }
        }
        bmp.setPixels(out, 0, w, 0, 0, w, h)
    }

    /**
     * Generates a reusable 160x160 procedural film grain noise tile.
     */
    fun createNoiseTile(monochrome: Boolean): Bitmap {
        val size = 160
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(size * size)
        val rng = Random(4207)
        for (i in pixels.indices) {
            val alpha = rng.nextInt(35, 195)
            if (monochrome) {
                val v = if (rng.nextBoolean()) 255 else 0
                pixels[i] = Color.argb(alpha, v, v, v)
            } else {
                pixels[i] = Color.argb(alpha, rng.nextInt(256), rng.nextInt(256), rng.nextInt(256))
            }
        }
        bmp.setPixels(pixels, 0, size, 0, 0, size, size)
        return bmp
    }

    /**
     * Draws procedural stripes overlay across a canvas of [width] x [height].
     */
    fun drawStripesOverlay(
        canvas: Canvas,
        width: Float,
        height: Float,
        opacity: Float,
        spacing: Float,
        stripeWidth: Float,
        angleDeg: Float,
        color: Int
    ) {
        if (opacity <= 0.01f) return
        val alpha = (opacity.coerceIn(0f, 1f) * 200f).toInt()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            this.color = Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))
        }
        val step = max(spacing, stripeWidth + 4f).coerceAtLeast(10f)
        val diag = hypot(width, height)
        val half = diag / 2f + step

        canvas.save()
        canvas.clipRect(0f, 0f, width, height)
        canvas.translate(width / 2f, height / 2f)
        canvas.rotate(angleDeg)
        var y = -half
        val count = ceil((half * 2f) / step).toInt().coerceAtMost(400)
        for (i in 0..count) {
            canvas.drawRect(RectF(-half, y, half, y + stripeWidth), paint)
            y += step
        }
        canvas.restore()
    }
}
