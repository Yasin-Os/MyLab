package com.yasin.mylab.editor.model

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

data class TextLayer(
    override val id: String,
    override var name: String = "Text",
    override var x: Float = 540f,
    override var y: Float = 540f,
    override var scale: Float = 1f,
    override var rotation: Float = 0f,
    override var opacity: Int = 255,
    override var isVisible: Boolean = true,
    override var isLocked: Boolean = false,
    var text: String = "New Text",
    var textSize: Float = 76f,
    var color: Int = Color.WHITE,
    var gradientColors: IntArray? = null,
    var gradientAngle: Float = 45f,
    var fontPath: String? = null,
    var builtInFontKey: String = "sans",
    var isBold: Boolean = true,
    var isItalic: Boolean = false,
    var isUnderline: Boolean = false,
    var isStrikethrough: Boolean = false,
    var align: Paint.Align = Paint.Align.CENTER,
    var strokeWidth: Float = 0f,
    var strokeColor: Int = Color.BLACK,
    var shadowRadius: Float = 0f,
    var shadowDx: Float = 4f,
    var shadowDy: Float = 4f,
    var shadowColor: Int = Color.argb(180, 0, 0, 0),
    var curveStrength: Float = 0f, // -100f .. +100f
    var letterSpacing: Float = 0f,
    var lineSpacingMultiplier: Float = 1.15f,
    var bgEnabled: Boolean = false,
    var bgColor: Int = Color.argb(200, 16, 185, 129),
    var bgPaddingH: Float = 28f,
    var bgPaddingV: Float = 16f,
    var bgCornerRadius: Float = 18f,
    var presetId: String? = null
) : PainterLayer {

    override fun deepCopy(): TextLayer = copy(
        gradientColors = gradientColors?.clone()
    )

    fun resetFormatting() {
        color = Color.WHITE
        gradientColors = null
        gradientAngle = 45f
        fontPath = null
        builtInFontKey = "sans"
        isBold = false
        isItalic = false
        isUnderline = false
        isStrikethrough = false
        align = Paint.Align.CENTER
        strokeWidth = 0f
        strokeColor = Color.BLACK
        shadowRadius = 0f
        shadowDx = 4f
        shadowDy = 4f
        shadowColor = Color.argb(180, 0, 0, 0)
        curveStrength = 0f
        letterSpacing = 0f
        lineSpacingMultiplier = 1.15f
        bgEnabled = false
        presetId = null
        opacity = 255
    }

    private fun buildPaint(typeface: Typeface): Paint {
        return Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            this.textSize = this@TextLayer.textSize
            this.typeface = typeface
            this.letterSpacing = this@TextLayer.letterSpacing
            this.textAlign = this@TextLayer.align
            this.isUnderlineText = this@TextLayer.isUnderline
            this.isStrikeThruText = this@TextLayer.isStrikethrough
        }
    }

    override fun measureLocalBounds(typefaceResolver: (TextLayer) -> Typeface): RectF {
        val paint = buildPaint(typefaceResolver(this))
        val lines = text.ifEmpty { " " }.split("\n")
        val fm = paint.fontMetrics
        val singleLineH = fm.descent - fm.ascent
        val stepY = singleLineH * lineSpacingMultiplier

        var maxW = 0f
        for (line in lines) {
            maxW = max(maxW, paint.measureText(line))
        }
        maxW = max(maxW, 40f)
        val totalH = max(singleLineH + (lines.size - 1) * stepY, 40f)

        val padH = if (bgEnabled) bgPaddingH else 0f
        val padV = if (bgEnabled) bgPaddingV else 0f
        val extraStroke = strokeWidth

        val halfW = maxW / 2f + padH + extraStroke + 12f
        val halfH = totalH / 2f + padV + extraStroke + (abs(curveStrength) * 0.9f) + 12f
        return RectF(-halfW, -halfH, halfW, halfH)
    }

    fun render(canvas: Canvas, typefaceResolver: (TextLayer) -> Typeface) {
        val paint = buildPaint(typefaceResolver(this))
        val lines = text.ifEmpty { " " }.split("\n")
        val fm = paint.fontMetrics
        val singleLineH = fm.descent - fm.ascent
        val stepY = singleLineH * lineSpacingMultiplier

        var maxW = 0f
        for (line in lines) {
            maxW = max(maxW, paint.measureText(line))
        }
        maxW = max(maxW, 20f)
        val totalH = singleLineH + (lines.size - 1) * stepY

        // 1. Optional Background Box
        if (bgEnabled) {
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = applyOpacity(bgColor, opacity)
            }
            val rect = RectF(
                -maxW / 2f - bgPaddingH,
                -totalH / 2f - bgPaddingV,
                maxW / 2f + bgPaddingH,
                totalH / 2f + bgPaddingV
            )
            canvas.drawRoundRect(rect, bgCornerRadius, bgCornerRadius, bgPaint)
        }

        // 2. Curved or Straight Rendering
        if (abs(curveStrength) >= 2f) {
            drawCurvedLines(canvas, paint, lines, maxW, totalH, singleLineH, stepY, fm)
        } else {
            drawStraightLines(canvas, paint, lines, maxW, totalH, stepY, fm)
        }
    }

    private fun drawStraightLines(
        canvas: Canvas,
        paint: Paint,
        lines: List<String>,
        maxW: Float,
        totalH: Float,
        stepY: Float,
        fm: Paint.FontMetrics
    ) {
        val startBaseline = -totalH / 2f - fm.ascent
        val xPos = when (align) {
            Paint.Align.LEFT -> -maxW / 2f
            Paint.Align.CENTER -> 0f
            Paint.Align.RIGHT -> maxW / 2f
        }

        if (strokeWidth > 0f) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = strokeWidth
            paint.strokeJoin = Paint.Join.ROUND
            paint.strokeCap = Paint.Cap.ROUND
            paint.shader = null
            paint.color = applyOpacity(strokeColor, opacity)
            applyShadow(paint)

            lines.forEachIndexed { idx, line ->
                canvas.drawText(line, xPos, startBaseline + idx * stepY, paint)
            }
            paint.clearShadowLayer()
        }

        paint.style = Paint.Style.FILL
        paint.strokeWidth = 0f
        if (strokeWidth <= 0f) applyShadow(paint) else paint.clearShadowLayer()
        applyFillOrGradient(paint, maxW, totalH)

        lines.forEachIndexed { idx, line ->
            canvas.drawText(line, xPos, startBaseline + idx * stepY, paint)
        }
        paint.clearShadowLayer()
        paint.shader = null
    }

    private fun drawCurvedLines(
        canvas: Canvas,
        paint: Paint,
        lines: List<String>,
        maxW: Float,
        totalH: Float,
        singleLineH: Float,
        stepY: Float,
        fm: Paint.FontMetrics
    ) {
        val maxAngleRad = (abs(curveStrength).coerceIn(2f, 100f) / 100f) * (Math.PI.toFloat() * 1.35f)
        val baseRadius = max(maxW / maxAngleRad, 48f)
        val sweepDeg = Math.toDegrees(maxAngleRad.toDouble()).toFloat()

        lines.forEachIndexed { idx, line ->
            val lineOffset = (idx - (lines.size - 1) / 2f) * stepY
            val path = Path()

            if (curveStrength > 0f) {
                val r = max(baseRadius - lineOffset, 24f)
                val cy = r - totalH / 2f + singleLineH * 0.5f
                val arcRect = RectF(-r, cy - r, r, cy + r)
                path.addArc(arcRect, -90f - sweepDeg / 2f, sweepDeg)
            } else {
                val r = max(baseRadius + lineOffset, 24f)
                val cy = -r + totalH / 2f - singleLineH * 0.5f
                val arcRect = RectF(-r, cy - r, r, cy + r)
                path.addArc(arcRect, 90f + sweepDeg / 2f, -sweepDeg)
            }

            val pathLen = PathMeasure(path, false).length
            val hOffset = when (align) {
                Paint.Align.LEFT -> 0f
                Paint.Align.CENTER -> pathLen / 2f
                Paint.Align.RIGHT -> pathLen
            }
            val vOffset = -(fm.ascent + fm.descent) / 2f

            if (strokeWidth > 0f) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = strokeWidth
                paint.strokeJoin = Paint.Join.ROUND
                paint.shader = null
                paint.color = applyOpacity(strokeColor, opacity)
                applyShadow(paint)
                canvas.drawTextOnPath(line, path, hOffset, vOffset, paint)
                paint.clearShadowLayer()
            }

            paint.style = Paint.Style.FILL
            if (strokeWidth <= 0f) applyShadow(paint) else paint.clearShadowLayer()
            applyFillOrGradient(paint, maxW, totalH)
            canvas.drawTextOnPath(line, path, hOffset, vOffset, paint)
            paint.clearShadowLayer()
            paint.shader = null
        }
    }

    private fun applyShadow(paint: Paint) {
        if (shadowRadius > 0f) {
            paint.setShadowLayer(
                shadowRadius,
                shadowDx,
                shadowDy,
                applyOpacity(shadowColor, opacity)
            )
        } else {
            paint.clearShadowLayer()
        }
    }

    private fun applyFillOrGradient(paint: Paint, width: Float, height: Float) {
        val grad = gradientColors
        if (grad != null && grad.size >= 2) {
            val rad = Math.toRadians(gradientAngle.toDouble())
            val halfSpan = max(width, height) / 2f
            val dx = (cos(rad) * halfSpan).toFloat()
            val dy = (sin(rad) * halfSpan).toFloat()
            val tinted = grad.map { applyOpacity(it, opacity) }.toIntArray()
            paint.shader = LinearGradient(
                -dx, -dy, dx, dy,
                tinted,
                null,
                Shader.TileMode.CLAMP
            )
            paint.alpha = 255
        } else {
            paint.shader = null
            paint.color = applyOpacity(color, opacity)
        }
    }

    private fun applyOpacity(argb: Int, layerOpacity: Int): Int {
        val origAlpha = Color.alpha(argb)
        val combined = (origAlpha * layerOpacity) / 255
        return Color.argb(combined, Color.red(argb), Color.green(argb), Color.blue(argb))
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TextLayer) return false
        return id == other.id &&
            name == other.name &&
            x == other.x &&
            y == other.y &&
            scale == other.scale &&
            rotation == other.rotation &&
            opacity == other.opacity &&
            isVisible == other.isVisible &&
            isLocked == other.isLocked &&
            text == other.text &&
            textSize == other.textSize &&
            color == other.color &&
            gradientColors.contentEquals(other.gradientColors) &&
            gradientAngle == other.gradientAngle &&
            fontPath == other.fontPath &&
            builtInFontKey == other.builtInFontKey &&
            isBold == other.isBold &&
            isItalic == other.isItalic &&
            isUnderline == other.isUnderline &&
            isStrikethrough == other.isStrikethrough &&
            align == other.align &&
            strokeWidth == other.strokeWidth &&
            strokeColor == other.strokeColor &&
            shadowRadius == other.shadowRadius &&
            shadowDx == other.shadowDx &&
            shadowDy == other.shadowDy &&
            shadowColor == other.shadowColor &&
            curveStrength == other.curveStrength &&
            letterSpacing == other.letterSpacing &&
            lineSpacingMultiplier == other.lineSpacingMultiplier &&
            bgEnabled == other.bgEnabled &&
            bgColor == other.bgColor &&
            bgPaddingH == other.bgPaddingH &&
            bgPaddingV == other.bgPaddingV &&
            bgCornerRadius == other.bgCornerRadius &&
            presetId == other.presetId
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + text.hashCode()
        result = 31 * result + (gradientColors?.contentHashCode() ?: 0)
        return result
    }
}
