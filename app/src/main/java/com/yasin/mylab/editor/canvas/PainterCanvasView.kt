package com.yasin.mylab.editor.canvas

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import com.yasin.mylab.editor.model.BackgroundMode
import com.yasin.mylab.editor.model.CanvasFilterConfig
import com.yasin.mylab.editor.model.DrawLayer
import com.yasin.mylab.editor.model.DrawStroke
import com.yasin.mylab.editor.model.ImageLayer
import com.yasin.mylab.editor.model.PainterLayer
import com.yasin.mylab.editor.model.PainterProject
import com.yasin.mylab.editor.model.ShapeLayer
import com.yasin.mylab.editor.model.ShapeType
import com.yasin.mylab.editor.model.StickerLayer
import com.yasin.mylab.editor.model.TextLayer
import java.io.File
import java.util.UUID
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

class PainterCanvasView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var project: PainterProject = PainterProject()
        set(value) {
            field = value
            bitmapCache.clear()
            drawLayerBitmapCache.clear()
            invalidate()
        }

    var selectedLayerId: String? = null
        set(value) {
            field = value
            onSelectionChanged?.invoke(getSelectedLayer())
            invalidate()
        }

    // Draw tool state
    var isDrawMode: Boolean = false
    var brushColor: Int = Color.parseColor("#10B981")
    var brushSize: Float = 18f
    var isEraser: Boolean = false

    // Callbacks
    var onSelectionChanged: ((PainterLayer?) -> Unit)? = null
    var onProjectModified: ((pushUndo: Boolean) -> Unit)? = null
    var onTextDoubleTap: ((TextLayer) -> Unit)? = null

    // Viewport transform (canvas space -> view space)
    private var viewScale = 1f
    private var viewOffsetX = 0f
    private var viewOffsetY = 0f
    private var hasInitializedViewport = false

    // Caches
    private val typefaceCache = HashMap<String, Typeface>()
    private val bitmapCache = HashMap<String, Bitmap>()
    private val drawLayerBitmapCache = HashMap<String, Pair<Int, Bitmap>>()

    // Reusable paints
    private val checkerLight = Paint().apply { color = Color.parseColor("#2A302D") }
    private val checkerDark = Paint().apply { color = Color.parseColor("#1F2422") }
    private val canvasBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
        color = Color.parseColor("#374151")
    }
    private val selectionBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        color = Color.parseColor("#10B981") // Emerald
        pathEffect = DashPathEffect(floatArrayOf(14f, 8f), 0f)
    }
    private val handleFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#F59E0B") // Gold
    }
    private val handleStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        color = Color.parseColor("#111827")
    }

    // Gesture state
    private enum class TouchAction { NONE, PAN_CANVAS, DRAG_LAYER, TRANSFORM_HANDLE, DRAW_STROKE }
    private var currentAction = TouchAction.NONE
    private var lastTouchX = 0f
    private var lastTouchY = 0f
    private var initialLayerScale = 1f
    private var initialLayerRotation = 0f
    private var initialHandleDist = 1f
    private var initialHandleAngle = 0f
    private var activeStroke: DrawStroke? = null
    private var activeDrawLayerId: String? = null
    private var lastTapTime = 0L
    private var lastTapLayerId: String? = null

    private val scaleGestureDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val factor = detector.scaleFactor
                val newScale = (viewScale * factor).coerceIn(0.2f, 6f)
                val ratio = newScale / viewScale
                viewOffsetX = detector.focusX - (detector.focusX - viewOffsetX) * ratio
                viewOffsetY = detector.focusY - (detector.focusY - viewOffsetY) * ratio
                viewScale = newScale
                invalidate()
                return true
            }
        }
    )

    fun getSelectedLayer(): PainterLayer? =
        project.layers.firstOrNull { it.id == selectedLayerId }

    fun resetViewport() {
        if (width <= 0 || height <= 0) return
        val pad = 48f
        val availW = max(width - pad * 2f, 100f)
        val availH = max(height - pad * 2f, 100f)
        val fitScale = min(availW / project.width, availH / project.height)
        viewScale = fitScale
        viewOffsetX = (width - project.width * viewScale) / 2f
        viewOffsetY = (height - project.height * viewScale) / 2f
        hasInitializedViewport = true
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (!hasInitializedViewport && w > 0 && h > 0) {
            resetViewport()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(Color.parseColor("#0D1210"))

        canvas.save()
        canvas.translate(viewOffsetX, viewOffsetY)
        canvas.scale(viewScale, viewScale)

        // Clip to project bounds
        canvas.save()
        canvas.clipRect(0f, 0f, project.width.toFloat(), project.height.toFloat())

        drawBackground(canvas, transparentOverride = false)
        drawAllLayersWithFilters(canvas)

        canvas.restore()

        // Border around logical canvas
        canvas.drawRect(0f, 0f, project.width.toFloat(), project.height.toFloat(), canvasBorderPaint)

        // Selection handles (never exported)
        if (!isDrawMode) {
            getSelectedLayer()?.let { layer ->
                if (layer.isVisible) {
                    drawSelectionOverlay(canvas, layer)
                }
            }
        }

        canvas.restore()
    }

    private fun drawAllLayersWithFilters(canvas: Canvas) {
        val filter = project.filters
        val hasMatrixFilter = filter.hasColorAdjustments()
        val saveId = if (hasMatrixFilter) {
            val p = Paint().apply {
                colorFilter = ColorMatrixColorFilter(buildColorMatrix(filter))
            }
            canvas.saveLayer(0f, 0f, project.width.toFloat(), project.height.toFloat(), p)
        } else {
            -1
        }

        for (layer in project.layers) {
            if (!layer.isVisible) continue
            renderLayer(canvas, layer)
        }

        if (saveId != -1) {
            canvas.restoreToCount(saveId)
        }

        // Vignette overlay
        if (filter.vignette > 0.01f) {
            val cx = project.width / 2f
            val cy = project.height / 2f
            val radius = max(cx, cy) * 1.25f
            val alpha = (filter.vignette.coerceIn(0f, 1f) * 210).toInt()
            val vPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    cx, cy, radius,
                    intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.argb(alpha, 0, 0, 0)),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, project.width.toFloat(), project.height.toFloat(), vPaint)
        }
    }

    private fun drawBackground(canvas: Canvas, transparentOverride: Boolean) {
        val w = project.width.toFloat()
        val h = project.height.toFloat()
        val bg = project.background

        if (transparentOverride || bg.mode == BackgroundMode.TRANSPARENT) {
            if (!transparentOverride) {
                val cell = 32f
                var row = 0
                var y = 0f
                while (y < h) {
                    var col = 0
                    var x = 0f
                    while (x < w) {
                        val paint = if ((row + col) % 2 == 0) checkerLight else checkerDark
                        canvas.drawRect(x, y, min(x + cell, w), min(y + cell, h), paint)
                        x += cell
                        col++
                    }
                    y += cell
                    row++
                }
            }
            return
        }

        when (bg.mode) {
            BackgroundMode.SOLID -> {
                val p = Paint().apply { color = bg.solidColor }
                canvas.drawRect(0f, 0f, w, h, p)
            }
            BackgroundMode.GRADIENT -> {
                val colors = if (bg.gradientColors.size >= 2) bg.gradientColors else intArrayOf(bg.solidColor, Color.BLACK)
                val rad = Math.toRadians(bg.gradientAngle.toDouble())
                val cx = w / 2f
                val cy = h / 2f
                val span = max(w, h) / 2f
                val dx = (cos(rad) * span).toFloat()
                val dy = (sin(rad) * span).toFloat()
                val p = Paint().apply {
                    shader = LinearGradient(cx - dx, cy - dy, cx + dx, cy + dy, colors, null, Shader.TileMode.CLAMP)
                }
                canvas.drawRect(0f, 0f, w, h, p)
            }
            BackgroundMode.IMAGE -> {
                val bmp = bg.imagePath?.let { loadBitmapCached(it) }
                if (bmp != null) {
                    val scale = max(w / bmp.width, h / bmp.height)
                    val dw = bmp.width * scale
                    val dh = bmp.height * scale
                    val dst = RectF((w - dw) / 2f, (h - dh) / 2f, (w + dw) / 2f, (h + dh) / 2f)
                    canvas.drawBitmap(bmp, null, dst, Paint(Paint.FILTER_BITMAP_FLAG))
                } else {
                    canvas.drawRect(0f, 0f, w, h, Paint().apply { color = bg.solidColor })
                }
            }
            BackgroundMode.TRANSPARENT -> Unit
        }
    }

    private fun renderLayer(canvas: Canvas, layer: PainterLayer) {
        if (layer is DrawLayer) {
            renderDrawLayer(canvas, layer)
            return
        }

        canvas.save()
        canvas.translate(layer.x, layer.y)
        canvas.rotate(layer.rotation)
        canvas.scale(layer.scale, layer.scale)

        when (layer) {
            is TextLayer -> layer.render(canvas, ::resolveTypeface)
            is ImageLayer -> renderImageLayer(canvas, layer)
            is StickerLayer -> renderStickerLayer(canvas, layer)
            is ShapeLayer -> renderShapeLayer(canvas, layer)
            is DrawLayer -> Unit
        }

        canvas.restore()
    }

    private fun renderImageLayer(canvas: Canvas, layer: ImageLayer) {
        val bmp = loadBitmapCached(layer.imagePath)
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            alpha = layer.opacity
        }
        val halfW = layer.baseWidth / 2f
        val halfH = layer.baseHeight / 2f
        val dst = RectF(-halfW, -halfH, halfW, halfH)
        if (bmp != null) {
            if (layer.cornerRadius > 0f) {
                val path = Path().apply {
                    addRoundRect(dst, layer.cornerRadius, layer.cornerRadius, Path.Direction.CW)
                }
                canvas.save()
                canvas.clipPath(path)
                canvas.drawBitmap(bmp, null, dst, p)
                canvas.restore()
            } else {
                canvas.drawBitmap(bmp, null, dst, p)
            }
        } else {
            p.color = Color.DKGRAY
            canvas.drawRect(dst, p)
        }
    }

    private fun renderStickerLayer(canvas: Canvas, layer: StickerLayer) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = layer.size
            textAlign = Paint.Align.CENTER
            alpha = layer.opacity
            color = layer.tintColor ?: Color.WHITE
        }
        val fm = paint.fontMetrics
        val baseline = -(fm.ascent + fm.descent) / 2f
        canvas.drawText(layer.symbol, 0f, baseline, paint)
    }

    private fun renderShapeLayer(canvas: Canvas, layer: ShapeLayer) {
        val halfW = layer.width / 2f
        val halfH = layer.height / 2f
        val rect = RectF(-halfW, -halfH, halfW, halfH)
        val path = buildShapePath(layer.shapeType, rect, layer.cornerRadius)

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            val grad = layer.gradientColors
            if (grad != null && grad.size >= 2) {
                val tinted = grad.map { applyAlpha(it, layer.opacity) }.toIntArray()
                shader = LinearGradient(-halfW, -halfH, halfW, halfH, tinted, null, Shader.TileMode.CLAMP)
            } else {
                color = applyAlpha(layer.fillColor, layer.opacity)
            }
        }
        canvas.drawPath(path, fillPaint)

        if (layer.strokeWidth > 0f) {
            val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = layer.strokeWidth
                strokeJoin = Paint.Join.ROUND
                color = applyAlpha(layer.strokeColor, layer.opacity)
            }
            canvas.drawPath(path, strokePaint)
        }
    }

    private fun buildShapePath(type: ShapeType, rect: RectF, cornerRadius: Float): Path {
        val path = Path()
        when (type) {
            ShapeType.RECT -> path.addRect(rect, Path.Direction.CW)
            ShapeType.ROUNDED_RECT -> path.addRoundRect(rect, cornerRadius, cornerRadius, Path.Direction.CW)
            ShapeType.CIRCLE -> path.addOval(rect, Path.Direction.CW)
            ShapeType.TRIANGLE -> {
                path.moveTo(0f, rect.top)
                path.lineTo(rect.right, rect.bottom)
                path.lineTo(rect.left, rect.bottom)
                path.close()
            }
            ShapeType.STAR -> {
                val cx = 0f
                val cy = 0f
                val outerR = min(rect.width(), rect.height()) / 2f
                val innerR = outerR * 0.45f
                for (i in 0 until 10) {
                    val r = if (i % 2 == 0) outerR else innerR
                    val angle = Math.toRadians((i * 36 - 90).toDouble())
                    val px = (cx + r * cos(angle)).toFloat()
                    val py = (cy + r * sin(angle)).toFloat()
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                path.close()
            }
            ShapeType.BADGE -> {
                val w = rect.width()
                val h = rect.height()
                val notch = w * 0.14f
                path.moveTo(rect.left, rect.top)
                path.lineTo(rect.right, rect.top)
                path.lineTo(rect.right - notch, 0f)
                path.lineTo(rect.right, rect.bottom)
                path.lineTo(rect.left, rect.bottom)
                path.lineTo(rect.left + notch, 0f)
                path.close()
            }
        }
        return path
    }

    private fun renderDrawLayer(canvas: Canvas, layer: DrawLayer) {
        val strokeSignature = layer.strokes.hashCode()
        val cached = drawLayerBitmapCache[layer.id]
        val bmp = if (cached != null && cached.first == strokeSignature && activeDrawLayerId != layer.id) {
            cached.second
        } else {
            val fresh = Bitmap.createBitmap(project.width, project.height, Bitmap.Config.ARGB_8888)
            val offCanvas = Canvas(fresh)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            for (s in layer.strokes) {
                drawSingleStroke(offCanvas, s, p)
            }
            if (activeDrawLayerId == layer.id) {
                activeStroke?.let { drawSingleStroke(offCanvas, it, p) }
            } else {
                drawLayerBitmapCache[layer.id] = strokeSignature to fresh
            }
            fresh
        }

        val drawPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            alpha = layer.opacity
        }
        canvas.drawBitmap(bmp, 0f, 0f, drawPaint)
    }

    private fun drawSingleStroke(canvas: Canvas, stroke: DrawStroke, paint: Paint) {
        if (stroke.points.isEmpty()) return
        paint.strokeWidth = stroke.size
        if (stroke.isEraser) {
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
            paint.color = Color.TRANSPARENT
        } else {
            paint.xfermode = null
            paint.color = stroke.color
        }

        if (stroke.points.size == 1) {
            val pt = stroke.points[0]
            canvas.drawPoint(pt.first, pt.second, paint)
            return
        }

        val path = Path()
        path.moveTo(stroke.points[0].first, stroke.points[0].second)
        for (i in 1 until stroke.points.size) {
            val prev = stroke.points[i - 1]
            val curr = stroke.points[i]
            path.quadTo(prev.first, prev.second, (prev.first + curr.first) / 2f, (prev.second + curr.second) / 2f)
        }
        val last = stroke.points.last()
        path.lineTo(last.first, last.second)
        canvas.drawPath(path, paint)
        paint.xfermode = null
    }

    private fun drawSelectionOverlay(canvas: Canvas, layer: PainterLayer) {
        if (layer is DrawLayer) return
        val bounds = layer.measureLocalBounds(::resolveTypeface)

        canvas.save()
        canvas.translate(layer.x, layer.y)
        canvas.rotate(layer.rotation)
        canvas.scale(layer.scale, layer.scale)

        selectionBorderPaint.strokeWidth = 3f / (viewScale * layer.scale).coerceAtLeast(0.2f)
        selectionBorderPaint.color = if (layer.isLocked) Color.parseColor("#EF4444") else Color.parseColor("#10B981")
        canvas.drawRect(bounds, selectionBorderPaint)

        if (!layer.isLocked) {
            val handleRadius = 18f / (viewScale * layer.scale).coerceAtLeast(0.25f)
            canvas.drawCircle(bounds.right, bounds.bottom, handleRadius, handleFillPaint)
            handleStrokePaint.strokeWidth = 3f / (viewScale * layer.scale).coerceAtLeast(0.25f)
            canvas.drawCircle(bounds.right, bounds.bottom, handleRadius, handleStrokePaint)
        }
        canvas.restore()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleGestureDetector.onTouchEvent(event)
        if (scaleGestureDetector.isInProgress || event.pointerCount > 1) {
            if (currentAction == TouchAction.DRAW_STROKE) {
                commitActiveStroke()
            }
            currentAction = TouchAction.NONE
            return true
        }

        val (cx, cy) = viewToCanvas(event.x, event.y)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastTouchX = event.x
                lastTouchY = event.y

                if (isDrawMode) {
                    startDrawingStroke(cx, cy)
                    return true
                }

                // 1. Check scale/rotate handle on selected unlocked layer
                val sel = getSelectedLayer()
                if (sel != null && !sel.isLocked && sel.isVisible && sel !is DrawLayer && isHitOnHandle(sel, cx, cy)) {
                    currentAction = TouchAction.TRANSFORM_HANDLE
                    initialLayerScale = sel.scale
                    initialLayerRotation = sel.rotation
                    initialHandleDist = max(hypot(cx - sel.x, cy - sel.y), 10f)
                    initialHandleAngle = Math.toDegrees(atan2((cy - sel.y).toDouble(), (cx - sel.x).toDouble())).toFloat()
                    return true
                }

                // 2. Check drag on selected unlocked layer
                if (sel != null && !sel.isLocked && sel.isVisible && sel !is DrawLayer && isPointInLayer(sel, cx, cy)) {
                    val now = System.currentTimeMillis()
                    if (sel is TextLayer && lastTapLayerId == sel.id && now - lastTapTime < 300L) {
                        onTextDoubleTap?.invoke(sel)
                        lastTapTime = 0L
                        return true
                    }
                    lastTapTime = now
                    lastTapLayerId = sel.id
                    currentAction = TouchAction.DRAG_LAYER
                    return true
                }

                // 3. Hit-test top-most unlocked visible layer
                val hit = project.layers.asReversed().firstOrNull {
                    it.isVisible && !it.isLocked && it !is DrawLayer && isPointInLayer(it, cx, cy)
                }
                if (hit != null) {
                    selectedLayerId = hit.id
                    lastTapTime = System.currentTimeMillis()
                    lastTapLayerId = hit.id
                    currentAction = TouchAction.DRAG_LAYER
                } else {
                    selectedLayerId = null
                    currentAction = TouchAction.PAN_CANVAS
                }
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                when (currentAction) {
                    TouchAction.DRAW_STROKE -> {
                        activeStroke?.points?.add(cx to cy)
                        invalidate()
                    }
                    TouchAction.PAN_CANVAS -> {
                        viewOffsetX += (event.x - lastTouchX)
                        viewOffsetY += (event.y - lastTouchY)
                        invalidate()
                    }
                    TouchAction.DRAG_LAYER -> {
                        val sel = getSelectedLayer()
                        if (sel != null && !sel.isLocked) {
                            sel.x += (event.x - lastTouchX) / viewScale
                            sel.y += (event.y - lastTouchY) / viewScale
                            invalidate()
                        }
                    }
                    TouchAction.TRANSFORM_HANDLE -> {
                        val sel = getSelectedLayer()
                        if (sel != null && !sel.isLocked) {
                            val dist = max(hypot(cx - sel.x, cy - sel.y), 10f)
                            val angle = Math.toDegrees(atan2((cy - sel.y).toDouble(), (cx - sel.x).toDouble())).toFloat()
                            sel.scale = (initialLayerScale * (dist / initialHandleDist)).coerceIn(0.15f, 8f)
                            sel.rotation = initialLayerRotation + (angle - initialHandleAngle)
                            invalidate()
                        }
                    }
                    TouchAction.NONE -> Unit
                }
                lastTouchX = event.x
                lastTouchY = event.y
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                when (currentAction) {
                    TouchAction.DRAW_STROKE -> commitActiveStroke()
                    TouchAction.DRAG_LAYER, TouchAction.TRANSFORM_HANDLE -> onProjectModified?.invoke(true)
                    else -> Unit
                }
                currentAction = TouchAction.NONE
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun startDrawingStroke(cx: Float, cy: Float) {
        var drawLayer = getSelectedLayer() as? DrawLayer
            ?: project.layers.lastOrNull { it is DrawLayer && !it.isLocked && it.isVisible } as? DrawLayer

        if (drawLayer == null) {
            drawLayer = DrawLayer(
                id = UUID.randomUUID().toString(),
                name = "আঁকা লেয়ার"
            )
            project.layers.add(drawLayer)
            selectedLayerId = drawLayer.id
        }
        activeDrawLayerId = drawLayer.id
        activeStroke = DrawStroke(
            points = mutableListOf(cx to cy),
            color = brushColor,
            size = brushSize,
            isEraser = isEraser
        )
        currentAction = TouchAction.DRAW_STROKE
        invalidate()
    }

    private fun commitActiveStroke() {
        val stroke = activeStroke ?: return
        val layer = project.layers.firstOrNull { it.id == activeDrawLayerId } as? DrawLayer
        if (layer != null && stroke.points.isNotEmpty()) {
            layer.strokes.add(stroke)
            drawLayerBitmapCache.remove(layer.id)
            onProjectModified?.invoke(true)
        }
        activeStroke = null
        activeDrawLayerId = null
        invalidate()
    }

    private fun viewToCanvas(vx: Float, vy: Float): Pair<Float, Float> {
        return ((vx - viewOffsetX) / viewScale) to ((vy - viewOffsetY) / viewScale)
    }

    private fun canvasToLayerLocal(layer: PainterLayer, cx: Float, cy: Float): Pair<Float, Float> {
        val matrix = Matrix().apply {
            postTranslate(-layer.x, -layer.y)
            postRotate(-layer.rotation)
            val invScale = 1f / layer.scale.coerceAtLeast(0.05f)
            postScale(invScale, invScale)
        }
        val pts = floatArrayOf(cx, cy)
        matrix.mapPoints(pts)
        return pts[0] to pts[1]
    }

    private fun isPointInLayer(layer: PainterLayer, cx: Float, cy: Float): Boolean {
        val (lx, ly) = canvasToLayerLocal(layer, cx, cy)
        val bounds = layer.measureLocalBounds(::resolveTypeface)
        val pad = 16f / (viewScale * layer.scale).coerceAtLeast(0.2f)
        return lx >= bounds.left - pad && lx <= bounds.right + pad &&
            ly >= bounds.top - pad && ly <= bounds.bottom + pad
    }

    private fun isHitOnHandle(layer: PainterLayer, cx: Float, cy: Float): Boolean {
        val (lx, ly) = canvasToLayerLocal(layer, cx, cy)
        val bounds = layer.measureLocalBounds(::resolveTypeface)
        val hitR = 44f / (viewScale * layer.scale).coerceAtLeast(0.2f)
        return hypot(lx - bounds.right, ly - bounds.bottom) <= hitR
    }

    fun resolveTypeface(layer: TextLayer): Typeface {
        val style = when {
            layer.isBold && layer.isItalic -> Typeface.BOLD_ITALIC
            layer.isBold -> Typeface.BOLD
            layer.isItalic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        val key = "${layer.fontPath ?: layer.builtInFontKey}_$style"
        typefaceCache[key]?.let { return it }

        val base = layer.fontPath?.let { path ->
            val file = File(path)
            if (file.exists()) runCatching { Typeface.createFromFile(file) }.getOrNull() else null
        } ?: when (layer.builtInFontKey) {
            "serif" -> Typeface.SERIF
            "mono" -> Typeface.MONOSPACE
            else -> Typeface.SANS_SERIF
        }
        val created = Typeface.create(base, style)
        typefaceCache[key] = created
        return created
    }

    private fun loadBitmapCached(path: String): Bitmap? {
        bitmapCache[path]?.let { if (!it.isRecycled) return it }
        val file = File(path)
        if (!file.exists()) return null
        val opts = BitmapFactory.Options().apply { inMutable = false }
        val bmp = BitmapFactory.decodeFile(path, opts) ?: return null
        bitmapCache[path] = bmp
        return bmp
    }

    fun invalidateDrawCache(layerId: String? = null) {
        if (layerId == null) drawLayerBitmapCache.clear()
        else drawLayerBitmapCache.remove(layerId)
        invalidate()
    }

    fun exportToBitmap(transparentBackground: Boolean = false): Bitmap {
        val out = Bitmap.createBitmap(project.width, project.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        drawBackground(canvas, transparentOverride = transparentBackground)
        drawAllLayersWithFilters(canvas)
        return out
    }

    private fun buildColorMatrix(f: CanvasFilterConfig): ColorMatrix {
        val cm = ColorMatrix()

        // Saturation & Grayscale
        val sat = if (f.grayscale) 0f else f.saturation
        val satMatrix = ColorMatrix().apply { setSaturation(sat) }
        cm.postConcat(satMatrix)

        // Sepia
        if (f.sepia > 0.01f) {
            val s = f.sepia.coerceIn(0f, 1f)
            val inv = 1f - s
            val sepia = ColorMatrix(
                floatArrayOf(
                    inv + 0.393f * s, 0.769f * s, 0.189f * s, 0f, 0f,
                    0.349f * s, inv + 0.686f * s, 0.168f * s, 0f, 0f,
                    0.272f * s, 0.534f * s, inv + 0.131f * s, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            cm.postConcat(sepia)
        }

        // Contrast & Brightness
        val c = f.contrast
        val t = (1f - c) * 128f + (f.brightness * 128f)
        val cb = ColorMatrix(
            floatArrayOf(
                c, 0f, 0f, 0f, t,
                0f, c, 0f, 0f, t,
                0f, 0f, c, 0f, t,
                0f, 0f, 0f, 1f, 0f
            )
        )
        cm.postConcat(cb)
        return cm
    }

    private fun applyAlpha(argb: Int, opacity: Int): Int {
        val a = (Color.alpha(argb) * opacity) / 255
        return Color.argb(a, Color.red(argb), Color.green(argb), Color.blue(argb))
    }
}
