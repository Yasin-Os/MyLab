package com.yasin.mylab.editor.canvas

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathEffect
import android.graphics.RectF
import android.view.View
import com.yasin.mylab.editor.model.ShapeType
import com.yasin.mylab.editor.model.StrokeStyle
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

object ShapeCatalog {

    fun createStrokePathEffect(style: StrokeStyle, strokeWidth: Float): PathEffect? {
        val sw = strokeWidth.coerceAtLeast(3f)
        return when (style) {
            StrokeStyle.SOLID, StrokeStyle.DOUBLE -> null
            StrokeStyle.DASHED -> DashPathEffect(floatArrayOf(sw * 3.2f, sw * 2.0f), 0f)
            StrokeStyle.DOTTED -> DashPathEffect(floatArrayOf(sw * 0.7f, sw * 1.8f), 0f)
            StrokeStyle.DASH_DOT -> DashPathEffect(floatArrayOf(sw * 3.2f, sw * 1.4f, sw * 0.7f, sw * 1.4f), 0f)
        }
    }

    fun buildPath(type: ShapeType, rect: RectF, cornerRadius: Float = 32f): Path {
        val path = Path()
        val w = rect.width()
        val h = rect.height()
        val cx = rect.centerX()
        val cy = rect.centerY()
        val r = min(w, h) / 2f

        when (type) {
            ShapeType.RECT -> path.addRect(rect, Path.Direction.CW)

            ShapeType.ROUNDED_RECT -> {
                val cr = cornerRadius.coerceIn(0f, min(w, h) / 2f)
                path.addRoundRect(rect, cr, cr, Path.Direction.CW)
            }

            ShapeType.CIRCLE -> path.addOval(rect, Path.Direction.CW)

            ShapeType.HALF_CIRCLE -> {
                val arcRect = RectF(rect.left, rect.top, rect.right, rect.bottom + h)
                path.addArc(arcRect, 180f, 180f)
                path.close()
            }

            ShapeType.QUARTER_CIRCLE -> {
                val arcRect = RectF(rect.left - w, rect.top, rect.right, rect.bottom + h)
                path.moveTo(rect.left, rect.bottom)
                path.lineTo(rect.left, rect.top)
                path.arcTo(arcRect, 270f, 90f, false)
                path.close()
            }

            ShapeType.RING -> {
                path.fillType = Path.FillType.EVEN_ODD
                path.addOval(rect, Path.Direction.CW)
                val inset = min(w, h) * 0.24f
                val inner = RectF(rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset)
                if (inner.width() > 4f && inner.height() > 4f) {
                    path.addOval(inner, Path.Direction.CCW)
                }
            }

            ShapeType.PILL -> {
                val cr = min(w, h) / 2f
                path.addRoundRect(rect, cr, cr, Path.Direction.CW)
            }

            ShapeType.TRIANGLE -> {
                path.moveTo(cx, rect.top)
                path.lineTo(rect.right, rect.bottom)
                path.lineTo(rect.left, rect.bottom)
                path.close()
            }

            ShapeType.RIGHT_TRIANGLE -> {
                path.moveTo(rect.left, rect.top)
                path.lineTo(rect.right, rect.bottom)
                path.lineTo(rect.left, rect.bottom)
                path.close()
            }

            ShapeType.INVERTED_TRIANGLE -> {
                path.moveTo(rect.left, rect.top)
                path.lineTo(rect.right, rect.top)
                path.lineTo(cx, rect.bottom)
                path.close()
            }

            ShapeType.DIAMOND -> {
                path.moveTo(cx, rect.top)
                path.lineTo(rect.right, cy)
                path.lineTo(cx, rect.bottom)
                path.lineTo(rect.left, cy)
                path.close()
            }

            ShapeType.PARALLELOGRAM -> {
                val skew = w * 0.22f
                path.moveTo(rect.left + skew, rect.top)
                path.lineTo(rect.right, rect.top)
                path.lineTo(rect.right - skew, rect.bottom)
                path.lineTo(rect.left, rect.bottom)
                path.close()
            }

            ShapeType.TRAPEZOID -> {
                val inset = w * 0.2f
                path.moveTo(rect.left + inset, rect.top)
                path.lineTo(rect.right - inset, rect.top)
                path.lineTo(rect.right, rect.bottom)
                path.lineTo(rect.left, rect.bottom)
                path.close()
            }

            ShapeType.PENTAGON -> addRegularPolygon(path, cx, cy, w / 2f, h / 2f, 5, -90.0)
            ShapeType.HEXAGON -> addRegularPolygon(path, cx, cy, w / 2f, h / 2f, 6, -90.0)
            ShapeType.HEPTAGON -> addRegularPolygon(path, cx, cy, w / 2f, h / 2f, 7, -90.0)
            ShapeType.OCTAGON -> addRegularPolygon(path, cx, cy, w / 2f, h / 2f, 8, -67.5)
            ShapeType.DECAGON -> addRegularPolygon(path, cx, cy, w / 2f, h / 2f, 10, -90.0)

            ShapeType.STAR -> addStar(path, cx, cy, r, r * 0.44f, 5)
            ShapeType.STAR_4 -> addStar(path, cx, cy, r, r * 0.34f, 4)
            ShapeType.STAR_6 -> addStar(path, cx, cy, r, r * 0.52f, 6)
            ShapeType.STAR_8 -> addStar(path, cx, cy, r, r * 0.55f, 8)
            ShapeType.STAR_12 -> addStar(path, cx, cy, r, r * 0.70f, 12)

            ShapeType.HEART -> {
                val topY = rect.top + h * 0.28f
                path.moveTo(cx, rect.bottom)
                path.cubicTo(rect.left - w * 0.05f, cy + h * 0.12f, rect.left, rect.top - h * 0.05f, cx, topY)
                path.cubicTo(rect.right, rect.top - h * 0.05f, rect.right + w * 0.05f, cy + h * 0.12f, cx, rect.bottom)
                path.close()
            }

            ShapeType.CRESCENT -> {
                val outer = Path().apply { addCircle(cx, cy, r, Path.Direction.CW) }
                val cut = Path().apply { addCircle(cx + r * 0.42f, cy - r * 0.14f, r * 0.84f, Path.Direction.CW) }
                outer.op(cut, Path.Op.DIFFERENCE)
                path.set(outer)
            }

            ShapeType.CLOUD -> {
                val base = Path()
                base.addRoundRect(
                    RectF(rect.left + w * 0.08f, cy, rect.right - w * 0.08f, rect.bottom),
                    h * 0.25f, h * 0.25f, Path.Direction.CW
                )
                val c1 = Path().apply { addCircle(rect.left + w * 0.28f, cy + h * 0.04f, min(w, h) * 0.27f, Path.Direction.CW) }
                val c2 = Path().apply { addCircle(cx, rect.top + h * 0.36f, min(w, h) * 0.33f, Path.Direction.CW) }
                val c3 = Path().apply { addCircle(rect.right - w * 0.27f, cy + h * 0.06f, min(w, h) * 0.26f, Path.Direction.CW) }
                base.op(c1, Path.Op.UNION)
                base.op(c2, Path.Op.UNION)
                base.op(c3, Path.Op.UNION)
                path.set(base)
            }

            ShapeType.DROPLET -> {
                path.moveTo(cx, rect.top)
                path.cubicTo(rect.right + w * 0.08f, cy + h * 0.1f, rect.right - w * 0.08f, rect.bottom, cx, rect.bottom)
                path.cubicTo(rect.left + w * 0.08f, rect.bottom, rect.left - w * 0.08f, cy + h * 0.1f, cx, rect.top)
                path.close()
            }

            ShapeType.LEAF -> {
                path.moveTo(rect.left, rect.bottom)
                path.cubicTo(rect.left, rect.top + h * 0.12f, rect.right - w * 0.15f, rect.top, rect.right, rect.top)
                path.cubicTo(rect.right, rect.bottom - h * 0.12f, rect.left + w * 0.15f, rect.bottom, rect.left, rect.bottom)
                path.close()
            }

            ShapeType.CROSS -> {
                val armW = w * 0.32f
                val armH = h * 0.32f
                val p1 = Path().apply { addRect(cx - armW / 2f, rect.top, cx + armW / 2f, rect.bottom, Path.Direction.CW) }
                val p2 = Path().apply { addRect(rect.left, cy - armH / 2f, rect.right, cy + armH / 2f, Path.Direction.CW) }
                p1.op(p2, Path.Op.UNION)
                path.set(p1)
            }

            ShapeType.X_MARK -> {
                val t = min(w, h) * 0.17f
                path.moveTo(rect.left + t, rect.top)
                path.lineTo(cx, cy - t)
                path.lineTo(rect.right - t, rect.top)
                path.lineTo(rect.right, rect.top + t)
                path.lineTo(cx + t, cy)
                path.lineTo(rect.right, rect.bottom - t)
                path.lineTo(rect.right - t, rect.bottom)
                path.lineTo(cx, cy + t)
                path.lineTo(rect.left + t, rect.bottom)
                path.lineTo(rect.left, rect.bottom - t)
                path.lineTo(cx - t, cy)
                path.lineTo(rect.left, rect.top + t)
                path.close()
            }

            ShapeType.ARROW_RIGHT -> {
                val shaftTop = cy - h * 0.22f
                val shaftBot = cy + h * 0.22f
                val headX = rect.left + w * 0.58f
                path.moveTo(rect.left, shaftTop)
                path.lineTo(headX, shaftTop)
                path.lineTo(headX, rect.top)
                path.lineTo(rect.right, cy)
                path.lineTo(headX, rect.bottom)
                path.lineTo(headX, shaftBot)
                path.lineTo(rect.left, shaftBot)
                path.close()
            }

            ShapeType.ARROW_LEFT -> {
                val shaftTop = cy - h * 0.22f
                val shaftBot = cy + h * 0.22f
                val headX = rect.right - w * 0.58f
                path.moveTo(rect.right, shaftTop)
                path.lineTo(headX, shaftTop)
                path.lineTo(headX, rect.top)
                path.lineTo(rect.left, cy)
                path.lineTo(headX, rect.bottom)
                path.lineTo(headX, shaftBot)
                path.lineTo(rect.right, shaftBot)
                path.close()
            }

            ShapeType.ARROW_UP -> {
                val shaftL = cx - w * 0.22f
                val shaftR = cx + w * 0.22f
                val headY = rect.bottom - h * 0.58f
                path.moveTo(shaftL, rect.bottom)
                path.lineTo(shaftL, headY)
                path.lineTo(rect.left, headY)
                path.lineTo(cx, rect.top)
                path.lineTo(rect.right, headY)
                path.lineTo(shaftR, headY)
                path.lineTo(shaftR, rect.bottom)
                path.close()
            }

            ShapeType.ARROW_DOWN -> {
                val shaftL = cx - w * 0.22f
                val shaftR = cx + w * 0.22f
                val headY = rect.top + h * 0.58f
                path.moveTo(shaftL, rect.top)
                path.lineTo(shaftL, headY)
                path.lineTo(rect.left, headY)
                path.lineTo(cx, rect.bottom)
                path.lineTo(rect.right, headY)
                path.lineTo(shaftR, headY)
                path.lineTo(shaftR, rect.top)
                path.close()
            }

            ShapeType.DOUBLE_ARROW -> {
                val shaftTop = cy - h * 0.2f
                val shaftBot = cy + h * 0.2f
                val leftHead = rect.left + w * 0.28f
                val rightHead = rect.right - w * 0.28f
                path.moveTo(rect.left, cy)
                path.lineTo(leftHead, rect.top)
                path.lineTo(leftHead, shaftTop)
                path.lineTo(rightHead, shaftTop)
                path.lineTo(rightHead, rect.top)
                path.lineTo(rect.right, cy)
                path.lineTo(rightHead, rect.bottom)
                path.lineTo(rightHead, shaftBot)
                path.lineTo(leftHead, shaftBot)
                path.lineTo(leftHead, rect.bottom)
                path.close()
            }

            ShapeType.CHEVRON -> {
                val depth = w * 0.28f
                path.moveTo(rect.left, rect.top)
                path.lineTo(rect.right - depth, rect.top)
                path.lineTo(rect.right, cy)
                path.lineTo(rect.right - depth, rect.bottom)
                path.lineTo(rect.left, rect.bottom)
                path.lineTo(rect.left + depth, cy)
                path.close()
            }

            ShapeType.SPEECH_BUBBLE -> {
                val body = Path().apply {
                    addRoundRect(RectF(rect.left, rect.top, rect.right, rect.bottom - h * 0.22f), h * 0.16f, h * 0.16f, Path.Direction.CW)
                }
                val tail = Path().apply {
                    moveTo(rect.left + w * 0.22f, rect.bottom - h * 0.24f)
                    lineTo(rect.left + w * 0.14f, rect.bottom)
                    lineTo(rect.left + w * 0.38f, rect.bottom - h * 0.24f)
                    close()
                }
                body.op(tail, Path.Op.UNION)
                path.set(body)
            }

            ShapeType.THOUGHT_BUBBLE -> {
                val body = Path().apply {
                    addRoundRect(RectF(rect.left, rect.top, rect.right, rect.bottom - h * 0.22f), h * 0.34f, h * 0.34f, Path.Direction.CW)
                }
                val tail = Path().apply {
                    moveTo(cx - w * 0.1f, rect.bottom - h * 0.24f)
                    lineTo(cx, rect.bottom)
                    lineTo(cx + w * 0.1f, rect.bottom - h * 0.24f)
                    close()
                }
                body.op(tail, Path.Op.UNION)
                path.set(body)
            }

            ShapeType.BADGE -> {
                val notch = w * 0.14f
                path.moveTo(rect.left, rect.top)
                path.lineTo(rect.right, rect.top)
                path.lineTo(rect.right - notch, cy)
                path.lineTo(rect.right, rect.bottom)
                path.lineTo(rect.left, rect.bottom)
                path.lineTo(rect.left + notch, cy)
                path.close()
            }

            ShapeType.SHIELD -> {
                path.moveTo(cx, rect.top)
                path.lineTo(rect.right, rect.top + h * 0.16f)
                path.lineTo(rect.right, cy + h * 0.08f)
                path.cubicTo(rect.right, rect.bottom - h * 0.14f, cx + w * 0.18f, rect.bottom - h * 0.04f, cx, rect.bottom)
                path.cubicTo(cx - w * 0.18f, rect.bottom - h * 0.04f, rect.left, rect.bottom - h * 0.14f, rect.left, cy + h * 0.08f)
                path.lineTo(rect.left, rect.top + h * 0.16f)
                path.close()
            }

            ShapeType.BANNER_TAG -> {
                val tip = w * 0.22f
                path.moveTo(rect.left, rect.top)
                path.lineTo(rect.right - tip, rect.top)
                path.lineTo(rect.right, cy)
                path.lineTo(rect.right - tip, rect.bottom)
                path.lineTo(rect.left, rect.bottom)
                path.close()
            }

            ShapeType.CROWN -> {
                path.moveTo(rect.left, rect.bottom)
                path.lineTo(rect.left + w * 0.06f, rect.top + h * 0.24f)
                path.lineTo(rect.left + w * 0.30f, cy + h * 0.08f)
                path.lineTo(cx, rect.top)
                path.lineTo(rect.right - w * 0.30f, cy + h * 0.08f)
                path.lineTo(rect.right - w * 0.06f, rect.top + h * 0.24f)
                path.lineTo(rect.right, rect.bottom)
                path.close()
            }
        }
        return path
    }

    private fun addRegularPolygon(
        path: Path,
        cx: Float,
        cy: Float,
        rx: Float,
        ry: Float,
        sides: Int,
        startAngleDeg: Double
    ) {
        for (i in 0 until sides) {
            val angle = Math.toRadians(startAngleDeg + (360.0 / sides) * i)
            val px = (cx + rx * cos(angle)).toFloat()
            val py = (cy + ry * sin(angle)).toFloat()
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
    }

    private fun addStar(
        path: Path,
        cx: Float,
        cy: Float,
        outerR: Float,
        innerR: Float,
        points: Int
    ) {
        val total = points * 2
        val step = 360.0 / total
        for (i in 0 until total) {
            val r = if (i % 2 == 0) outerR else innerR
            val angle = Math.toRadians(i * step - 90.0)
            val px = (cx + r * cos(angle)).toFloat()
            val py = (cy + r * sin(angle)).toFloat()
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
    }
}

class ShapePreviewView(
    context: Context,
    private val shapeType: ShapeType,
    private val fillColor: Int = Color.parseColor("#10B981"),
    private val strokeColor: Int = Color.parseColor("#F59E0B")
) : View(context) {

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = fillColor
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
        color = strokeColor
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val pad = 8f
        val rect = RectF(pad, pad, width - pad, height - pad)
        if (rect.width() <= 4f || rect.height() <= 4f) return
        val path = ShapeCatalog.buildPath(shapeType, rect, min(rect.width(), rect.height()) * 0.22f)
        canvas.drawPath(path, fillPaint)
        canvas.drawPath(path, strokePaint)
    }
}
