package com.yasin.mylab.editor.canvas

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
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
import com.yasin.mylab.editor.model.ArrowHeadStyle
import com.yasin.mylab.editor.model.ArrowLayer
import com.yasin.mylab.editor.model.BackgroundMode
import com.yasin.mylab.editor.model.BezierLayer
import com.yasin.mylab.editor.model.BezierNode
import com.yasin.mylab.editor.model.BgBlurMode
import com.yasin.mylab.editor.model.BrushMode
import com.yasin.mylab.editor.model.CanvasFilterConfig
import com.yasin.mylab.editor.model.DrawLayer
import com.yasin.mylab.editor.model.DrawStroke
import com.yasin.mylab.editor.model.ImageLayer
import com.yasin.mylab.editor.model.PainterLayer
import com.yasin.mylab.editor.model.PainterProject
import com.yasin.mylab.editor.model.ShapeLayer
import com.yasin.mylab.editor.model.StickerLayer
import com.yasin.mylab.editor.model.StrokeStyle
import com.yasin.mylab.editor.model.TableLayer
import com.yasin.mylab.editor.model.TextLayer
import java.io.File
import java.util.UUID
import kotlin.math.abs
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
            bgFxCache = null
            invalidate()
        }

    var selectedLayerId: String? = null
        set(value) {
            field = value
            onSelectionChanged?.invoke(getSelectedLayer())
            invalidate()
        }

    // Theme backdrop
    var canvasBackdropColor: Int = Color.parseColor("#0B110F")
        set(value) {
            field = value
            invalidate()
        }

    // Smart Guides & Grid
    var smartGuidesEnabled: Boolean = true
    var showGrid: Boolean = false
        set(value) {
            field = value
            invalidate()
        }
    var gridDivisions: Int = 3
        set(value) {
            field = value.coerceIn(2, 12)
            invalidate()
        }

    // Draw tool state
    var isDrawMode: Boolean = false
    var brushColor: Int = Color.parseColor("#10B981")
    var brushSize: Float = 18f
    var isEraser: Boolean = false
    var brushMode: BrushMode = BrushMode.NORMAL
    var brushBlurRadius: Float = 16f
    var brushAlpha: Int = 255

    // Bezier interactive edit mode
    var isBezierEditMode: Boolean = false
    var isBezierAddPointMode: Boolean = false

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
    private var bgFxCache: Pair<String, Bitmap>? = null
    private var noiseMonoTile: Bitmap? = null
    private var noiseColorTile: Bitmap? = null

    // Active smart snap lines (in canvas coords; null when not snapped)
    private var activeSnapX: Float? = null
    private var activeSnapY: Float? = null

    // Reusable paints
    private val checkerLight = Paint().apply { color = Color.parseColor("#2A302D") }
    private val checkerDark = Paint().apply { color = Color.parseColor("#1F2422") }
    private val canvasBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
        color = Color.parseColor("#374151")
    }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f
        color = Color.argb(105, 255, 255, 255)
        pathEffect = DashPathEffect(floatArrayOf(8f, 8f), 0f)
    }
    private val snapGuidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
        color = Color.parseColor("#EC4899")
    }
    private val selectionBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        color = Color.parseColor("#10B981")
        pathEffect = DashPathEffect(floatArrayOf(14f, 8f), 0f)
    }
    private val handleFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#F59E0B")
    }
    private val handleStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        color = Color.parseColor("#111827")
    }
    private val bezierGuidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
        color = Color.parseColor("#38BDF8")
        pathEffect = DashPathEffect(floatArrayOf(8f, 6f), 0f)
    }

    // Gesture state
    private enum class TouchAction { NONE, PAN_CANVAS, DRAG_LAYER, TRANSFORM_HANDLE, DRAW_STROKE, DRAG_BEZIER_NODE }
    private var currentAction = TouchAction.NONE
    private var lastTouchX = 0f
    private var lastTouchY = 0f
    private var initialLayerScale = 1f
    private var initialLayerRotation = 0f
    private var initialHandleDist = 1f
    private var initialHandleAngle = 0f
    private var activeStroke: DrawStroke? = null
    private var activeDrawLayerId: String? = null
    private var activeBezierNodeIndex: Int = -1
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

    fun invalidateBackgroundCache() {
        bgFxCache = null
        invalidate()
    }

    fun resetViewport() {
        if (width <= 0 || height <= 0) return
        val pad = 40f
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
        canvas.drawColor(canvasBackdropColor)

        canvas.save()
        canvas.translate(viewOffsetX, viewOffsetY)
        canvas.scale(viewScale, viewScale)

        // Clip to project bounds
        canvas.save()
        canvas.clipRect(0f, 0f, project.width.toFloat(), project.height.toFloat())

        drawBackground(canvas, transparentOverride = false)
        drawAllLayersWithFilters(canvas)

        // Optional Grid Overlay (editor-only, never exported)
        if (showGrid) {
            drawGridOverlay(canvas)
        }

        // Active Smart Snap Guide Lines (editor-only)
        drawSmartGuideLines(canvas)

        canvas.restore()

        // Border around logical canvas
        canvasBorderPaint.strokeWidth = 2f / viewScale.coerceAtLeast(0.25f)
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

    private fun drawGridOverlay(canvas: Canvas) {
        val w = project.width.toFloat()
        val h = project.height.toFloat()
        val inv = 1f / viewScale.coerceAtLeast(0.25f)
        gridPaint.strokeWidth = 1.4f * inv
        val stepX = w / gridDivisions
        val stepY = h / gridDivisions
        for (i in 1 until gridDivisions) {
            canvas.drawLine(stepX * i, 0f, stepX * i, h, gridPaint)
            canvas.drawLine(0f, stepY * i, w, stepY * i, gridPaint)
        }
    }

    private fun drawSmartGuideLines(canvas: Canvas) {
        val inv = 1f / viewScale.coerceAtLeast(0.25f)
        snapGuidePaint.strokeWidth = 2.4f * inv
        activeSnapX?.let { sx ->
            canvas.drawLine(sx, 0f, sx, project.height.toFloat(), snapGuidePaint)
        }
        activeSnapY?.let { sy ->
            canvas.drawLine(0f, sy, project.width.toFloat(), sy, snapGuidePaint)
        }
    }

    private fun drawAllLayersWithFilters(canvas: Canvas) {
        val w = project.width.toFloat()
        val h = project.height.toFloat()
        val filter = project.filters
        val hasMatrixFilter = filter.hasColorAdjustments()
        val saveId = if (hasMatrixFilter) {
            val p = Paint().apply {
                colorFilter = ColorMatrixColorFilter(buildColorMatrix(filter))
            }
            canvas.saveLayer(0f, 0f, w, h, p)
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

        // 1. Procedural Stripes Overlay
        if (filter.stripesOpacity > 0.01f) {
            BackgroundFxEngine.drawStripesOverlay(
                canvas = canvas,
                width = w,
                height = h,
                opacity = filter.stripesOpacity,
                spacing = filter.stripesSpacing,
                stripeWidth = filter.stripesWidth,
                angleDeg = filter.stripesAngle,
                color = filter.stripesColor
            )
        }

        // 2. Procedural Film Grain Noise Overlay
        if (filter.noiseAmount > 0.01f) {
            val tile = if (filter.noiseMonochrome) {
                noiseMonoTile ?: BackgroundFxEngine.createNoiseTile(true).also { noiseMonoTile = it }
            } else {
                noiseColorTile ?: BackgroundFxEngine.createNoiseTile(false).also { noiseColorTile = it }
            }
            val nPaint = Paint().apply {
                shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
                alpha = (filter.noiseAmount.coerceIn(0f, 1f) * 185f).toInt()
            }
            canvas.drawRect(0f, 0f, w, h, nPaint)
        }

        // 3. Tinted Vignette Overlay
        if (filter.vignette > 0.01f) {
            val cx = w / 2f
            val cy = h / 2f
            val radius = max(cx, cy) * 1.25f
            val alpha = (filter.vignette.coerceIn(0f, 1f) * 225).toInt()
            val vc = filter.vignetteColor
            val edgeColor = Color.argb(alpha, Color.red(vc), Color.green(vc), Color.blue(vc))
            val vPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    cx, cy, radius,
                    intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, edgeColor),
                    floatArrayOf(0f, 0.52f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, w, h, vPaint)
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

        // If Blur mode is active on any non-transparent background, render via cached FX bitmap
        if (bg.blurMode != BgBlurMode.NONE && bg.blurStrength > 0.5f) {
            val sig = "${bg.hashCode()}_${project.width}x${project.height}"
            val fxBmp = if (bgFxCache?.first == sig) {
                bgFxCache!!.second
            } else {
                val baseW = min(project.width, 480).coerceAtLeast(64)
                val baseH = (baseW * (h / w)).toInt().coerceIn(64, 480)
                val baseBmp = Bitmap.createBitmap(baseW, baseH, Bitmap.Config.ARGB_8888)
                val baseCanvas = Canvas(baseBmp)
                drawRawBackground(baseCanvas, baseW.toFloat(), baseH.toFloat())
                val processed = BackgroundFxEngine.applyBlurMode(baseBmp, bg.blurMode, bg.blurStrength)
                if (processed !== baseBmp) baseBmp.recycle()
                bgFxCache = sig to processed
                processed
            }
            val filterFlag = if (bg.blurMode == BgBlurMode.PIXELATE) 0 else Paint.FILTER_BITMAP_FLAG
            canvas.drawBitmap(fxBmp, null, RectF(0f, 0f, w, h), Paint(filterFlag))
            return
        }

        drawRawBackground(canvas, w, h)
    }

    private fun drawRawBackground(canvas: Canvas, w: Float, h: Float) {
        val bg = project.background
        canvas.save()
        if (bg.bgRotation != 0f || bg.bgFlipH || bg.bgFlipV) {
            canvas.translate(w / 2f, h / 2f)
            if (bg.bgFlipH || bg.bgFlipV) {
                canvas.scale(if (bg.bgFlipH) -1f else 1f, if (bg.bgFlipV) -1f else 1f)
            }
            if (bg.bgRotation != 0f) {
                canvas.rotate(bg.bgRotation)
            }
            canvas.translate(-w / 2f, -h / 2f)
        }

        when (bg.mode) {
            BackgroundMode.SOLID -> {
                val p = Paint().apply { color = bg.solidColor }
                canvas.drawRect(-w, -h, w * 2f, h * 2f, p)
            }
            BackgroundMode.GRADIENT -> {
                val colors = if (bg.gradientColors.size >= 2) bg.gradientColors else intArrayOf(bg.solidColor, Color.BLACK)
                val cx = w / 2f
                val cy = h / 2f
                val span = max(w, h) * 0.65f
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = if (bg.isRadialGradient) {
                        RadialGradient(cx, cy, span, colors, null, Shader.TileMode.CLAMP)
                    } else {
                        val rad = Math.toRadians(bg.gradientAngle.toDouble())
                        val dx = (cos(rad) * span).toFloat()
                        val dy = (sin(rad) * span).toFloat()
                        LinearGradient(cx - dx, cy - dy, cx + dx, cy + dy, colors, null, Shader.TileMode.CLAMP)
                    }
                }
                canvas.drawRect(-w, -h, w * 2f, h * 2f, p)
            }
            BackgroundMode.IMAGE -> {
                val bmp = bg.imagePath?.let { loadBitmapCached(it) }
                if (bmp != null) {
                    val rotSwap = (abs(bg.bgRotation % 180f) > 45f)
                    val targetW = if (rotSwap) h else w
                    val targetH = if (rotSwap) w else h
                    val scale = max(targetW / bmp.width, targetH / bmp.height)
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
        canvas.restore()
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
            is TableLayer -> renderTableLayer(canvas, layer)
            is BezierLayer -> renderBezierLayer(canvas, layer)
            is ArrowLayer -> renderArrowLayer(canvas, layer)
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

        canvas.save()
        if (layer.flipH || layer.flipV) {
            canvas.scale(if (layer.flipH) -1f else 1f, if (layer.flipV) -1f else 1f)
        }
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
        canvas.restore()

        if (layer.borderWidth > 0f) {
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = layer.borderWidth
                color = applyAlpha(layer.borderColor, layer.opacity)
            }
            if (layer.cornerRadius > 0f) {
                canvas.drawRoundRect(dst, layer.cornerRadius, layer.cornerRadius, borderPaint)
            } else {
                canvas.drawRect(dst, borderPaint)
            }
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
        val path = ShapeCatalog.buildPath(layer.shapeType, rect, layer.cornerRadius)

        if (layer.fillEnabled) {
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
        }

        if (layer.strokeWidth > 0f) {
            drawStyledStroke(canvas, path, layer.strokeColor, layer.strokeWidth, layer.strokeStyle, layer.opacity)
        }
    }

    private fun drawStyledStroke(
        canvas: Canvas,
        path: Path,
        color: Int,
        strokeWidth: Float,
        style: StrokeStyle,
        opacity: Int
    ) {
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            this.strokeWidth = strokeWidth
            this.strokeJoin = Paint.Join.ROUND
            this.strokeCap = Paint.Cap.ROUND
            this.color = applyAlpha(color, opacity)
            this.pathEffect = ShapeCatalog.createStrokePathEffect(style, strokeWidth)
        }
        if (style == StrokeStyle.DOUBLE) {
            strokePaint.strokeWidth = strokeWidth
            canvas.drawPath(path, strokePaint)
            val gapPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.style = Paint.Style.STROKE
                this.strokeWidth = (strokeWidth * 0.42f).coerceAtLeast(2f)
                this.strokeJoin = Paint.Join.ROUND
                this.color = applyAlpha(Color.argb(220, 13, 18, 16), opacity)
            }
            canvas.drawPath(path, gapPaint)
        } else {
            canvas.drawPath(path, strokePaint)
        }
    }

    private fun renderTableLayer(canvas: Canvas, layer: TableLayer) {
        layer.ensureGridSize()
        val halfW = layer.width / 2f
        val halfH = layer.height / 2f
        val cellW = layer.width / layer.cols
        val cellH = layer.height / layer.rows

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = layer.borderWidth
            color = applyAlpha(layer.borderColor, layer.opacity)
        }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            textSize = layer.textSize
            textAlign = Paint.Align.CENTER
        }

        for (r in 0 until layer.rows) {
            val isHeader = layer.headerRow && r == 0
            fillPaint.color = applyAlpha(
                when {
                    isHeader -> layer.headerBgColor
                    r % 2 == 1 -> layer.cellBgColor
                    else -> layer.altRowBgColor
                },
                layer.opacity
            )
            textPaint.color = applyAlpha(if (isHeader) layer.headerTextColor else layer.textColor, layer.opacity)
            textPaint.typeface = Typeface.create(Typeface.SANS_SERIF, if (isHeader) Typeface.BOLD else Typeface.NORMAL)
            val fm = textPaint.fontMetrics
            val baselineOffset = -(fm.ascent + fm.descent) / 2f

            for (c in 0 until layer.cols) {
                val left = -halfW + c * cellW
                val top = -halfH + r * cellH
                val cellRect = RectF(left, top, left + cellW, top + cellH)
                canvas.drawRect(cellRect, fillPaint)
                if (layer.borderWidth > 0f) {
                    canvas.drawRect(cellRect, borderPaint)
                }

                val txt = layer.cells.getOrNull(r)?.getOrNull(c).orEmpty()
                if (txt.isNotEmpty()) {
                    canvas.save()
                    canvas.clipRect(left + 6f, top + 4f, left + cellW - 6f, top + cellH - 4f)
                    canvas.drawText(txt, cellRect.centerX(), cellRect.centerY() + baselineOffset, textPaint)
                    canvas.restore()
                }
            }
        }
    }

    private fun buildBezierPath(layer: BezierLayer): Path {
        val path = Path()
        val pts = layer.points
        if (pts.size < 2) return path

        path.moveTo(pts[0].x, pts[0].y)
        if (!layer.isSmooth || pts.size == 2) {
            for (i in 1 until pts.size) {
                path.lineTo(pts[i].x, pts[i].y)
            }
            if (layer.isClosed) path.close()
            return path
        }

        val t = layer.tension.coerceIn(0.05f, 0.8f)
        val count = pts.size
        val segCount = if (layer.isClosed) count else count - 1
        for (i in 0 until segCount) {
            val p0 = pts[if (i == 0) (if (layer.isClosed) count - 1 else 0) else i - 1]
            val p1 = pts[i]
            val p2 = pts[(i + 1) % count]
            val p3 = pts[if (i + 2 >= count) (if (layer.isClosed) (i + 2) % count else count - 1) else i + 2]

            val c1x = p1.x + (p2.x - p0.x) * t * 0.5f
            val c1y = p1.y + (p2.y - p0.y) * t * 0.5f
            val c2x = p2.x - (p3.x - p1.x) * t * 0.5f
            val c2y = p2.y - (p3.y - p1.y) * t * 0.5f
            path.cubicTo(c1x, c1y, c2x, c2y, p2.x, p2.y)
        }
        if (layer.isClosed) path.close()
        return path
    }

    private fun renderBezierLayer(canvas: Canvas, layer: BezierLayer) {
        val path = buildBezierPath(layer)
        if (layer.fillEnabled && layer.points.size >= 3) {
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = applyAlpha(layer.fillColor, layer.opacity)
            }
            canvas.drawPath(path, fillPaint)
        }
        if (layer.strokeWidth > 0f) {
            drawStyledStroke(canvas, path, layer.strokeColor, layer.strokeWidth, layer.strokeStyle, layer.opacity)
        }
    }

    private fun renderArrowLayer(canvas: Canvas, layer: ArrowLayer) {
        val halfL = layer.length / 2f
        val startX = -halfL
        val startY = 0f
        val endX = halfL
        val endY = 0f
        val ctrlX = 0f
        val ctrlY = -layer.curveAmount

        val shaftPath = Path().apply {
            moveTo(startX, startY)
            quadTo(ctrlX, ctrlY, endX, endY)
        }

        val endAngle = atan2((endY - ctrlY).toDouble(), (endX - ctrlX).toDouble()).toFloat()
        val startAngle = atan2((startY - ctrlY).toDouble(), (startX - ctrlX).toDouble()).toFloat()

        if (layer.outlineWidth > 0f) {
            val outPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = layer.lineWidth + layer.outlineWidth * 2f
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                color = applyAlpha(layer.outlineColor, layer.opacity)
                pathEffect = ShapeCatalog.createStrokePathEffect(layer.strokeStyle, strokeWidth)
            }
            canvas.drawPath(shaftPath, outPaint)
        }

        drawStyledStroke(canvas, shaftPath, layer.color, layer.lineWidth, layer.strokeStyle, layer.opacity)

        drawArrowHead(canvas, endX, endY, endAngle, layer.endHead, layer.headSize, layer.lineWidth, layer.color, layer.outlineWidth, layer.outlineColor, layer.opacity)
        drawArrowHead(canvas, startX, startY, startAngle, layer.startHead, layer.headSize, layer.lineWidth, layer.color, layer.outlineWidth, layer.outlineColor, layer.opacity)
    }

    private fun drawArrowHead(
        canvas: Canvas,
        tipX: Float,
        tipY: Float,
        angleRad: Float,
        style: ArrowHeadStyle,
        headSize: Float,
        lineWidth: Float,
        color: Int,
        outlineWidth: Float,
        outlineColor: Int,
        opacity: Int
    ) {
        if (style == ArrowHeadStyle.NONE) return
        canvas.save()
        canvas.translate(tipX, tipY)
        canvas.rotate(Math.toDegrees(angleRad.toDouble()).toFloat())

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.FILL
            this.color = applyAlpha(color, opacity)
        }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            this.strokeWidth = lineWidth
            this.strokeCap = Paint.Cap.ROUND
            this.strokeJoin = Paint.Join.ROUND
            this.color = applyAlpha(color, opacity)
        }
        val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            this.strokeWidth = outlineWidth * 2f
            this.strokeJoin = Paint.Join.ROUND
            this.color = applyAlpha(outlineColor, opacity)
        }

        when (style) {
            ArrowHeadStyle.TRIANGLE -> {
                val p = Path().apply {
                    moveTo(headSize * 0.25f, 0f)
                    lineTo(-headSize, -headSize * 0.58f)
                    lineTo(-headSize * 0.72f, 0f)
                    lineTo(-headSize, headSize * 0.58f)
                    close()
                }
                if (outlineWidth > 0f) canvas.drawPath(p, outlinePaint)
                canvas.drawPath(p, fillPaint)
            }
            ArrowHeadStyle.OPEN -> {
                val p = Path().apply {
                    moveTo(-headSize * 0.85f, -headSize * 0.55f)
                    lineTo(0f, 0f)
                    lineTo(-headSize * 0.85f, headSize * 0.55f)
                }
                if (outlineWidth > 0f) {
                    outlinePaint.strokeWidth = lineWidth + outlineWidth * 2f
                    canvas.drawPath(p, outlinePaint)
                }
                canvas.drawPath(p, strokePaint)
            }
            ArrowHeadStyle.DIAMOND -> {
                val p = Path().apply {
                    moveTo(headSize * 0.45f, 0f)
                    lineTo(-headSize * 0.2f, -headSize * 0.45f)
                    lineTo(-headSize * 0.85f, 0f)
                    lineTo(-headSize * 0.2f, headSize * 0.45f)
                    close()
                }
                if (outlineWidth > 0f) canvas.drawPath(p, outlinePaint)
                canvas.drawPath(p, fillPaint)
            }
            ArrowHeadStyle.CIRCLE -> {
                val r = headSize * 0.42f
                if (outlineWidth > 0f) canvas.drawCircle(0f, 0f, r, outlinePaint)
                canvas.drawCircle(0f, 0f, r, fillPaint)
            }
            ArrowHeadStyle.BAR -> {
                val halfBar = headSize * 0.55f
                if (outlineWidth > 0f) {
                    outlinePaint.strokeWidth = lineWidth + outlineWidth * 2f
                    canvas.drawLine(0f, -halfBar, 0f, halfBar, outlinePaint)
                }
                canvas.drawLine(0f, -halfBar, 0f, halfBar, strokePaint)
            }
            ArrowHeadStyle.NONE -> Unit
        }
        canvas.restore()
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

        val path = Path()
        if (stroke.points.size == 1) {
            val pt = stroke.points[0]
            path.moveTo(pt.first, pt.second)
            path.lineTo(pt.first + 0.5f, pt.second + 0.5f)
        } else {
            path.moveTo(stroke.points[0].first, stroke.points[0].second)
            for (i in 1 until stroke.points.size) {
                val prev = stroke.points[i - 1]
                val curr = stroke.points[i]
                path.quadTo(prev.first, prev.second, (prev.first + curr.first) / 2f, (prev.second + curr.second) / 2f)
            }
            val last = stroke.points.last()
            path.lineTo(last.first, last.second)
        }

        paint.xfermode = null
        paint.maskFilter = null
        paint.pathEffect = null

        if (stroke.isEraser) {
            paint.strokeWidth = stroke.size
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
            paint.color = Color.TRANSPARENT
            canvas.drawPath(path, paint)
            paint.xfermode = null
            return
        }

        val strokeColor = applyAlpha(stroke.color, stroke.alpha)
        when (stroke.brushMode) {
            BrushMode.NORMAL -> {
                paint.strokeWidth = stroke.size
                paint.color = strokeColor
                canvas.drawPath(path, paint)
            }
            BrushMode.DASHED -> {
                paint.strokeWidth = stroke.size
                paint.color = strokeColor
                paint.pathEffect = DashPathEffect(floatArrayOf(stroke.size * 2.2f, stroke.size * 1.6f), 0f)
                canvas.drawPath(path, paint)
                paint.pathEffect = null
            }
            BrushMode.BLUR -> {
                paint.strokeWidth = stroke.size
                paint.color = strokeColor
                paint.maskFilter = BlurMaskFilter(stroke.blurRadius.coerceAtLeast(2f), BlurMaskFilter.Blur.NORMAL)
                canvas.drawPath(path, paint)
                paint.maskFilter = null
            }
            BrushMode.NEON -> {
                val glowR = max(stroke.blurRadius, stroke.size * 0.85f).coerceAtLeast(4f)
                paint.strokeWidth = stroke.size * 1.55f
                paint.color = strokeColor
                paint.maskFilter = BlurMaskFilter(glowR, BlurMaskFilter.Blur.NORMAL)
                canvas.drawPath(path, paint)
                paint.strokeWidth = stroke.size * 0.95f
                paint.maskFilter = BlurMaskFilter((glowR * 0.4f).coerceAtLeast(2f), BlurMaskFilter.Blur.SOLID)
                canvas.drawPath(path, paint)
                paint.maskFilter = null
                paint.strokeWidth = (stroke.size * 0.42f).coerceAtLeast(2f)
                paint.color = applyAlpha(Color.WHITE, stroke.alpha)
                canvas.drawPath(path, paint)
            }
        }
    }

    private fun drawSelectionOverlay(canvas: Canvas, layer: PainterLayer) {
        if (layer is DrawLayer) return
        val bounds = layer.measureLocalBounds(::resolveTypeface)

        canvas.save()
        canvas.translate(layer.x, layer.y)
        canvas.rotate(layer.rotation)
        canvas.scale(layer.scale, layer.scale)

        val invScale = 1f / (viewScale * layer.scale).coerceAtLeast(0.2f)
        selectionBorderPaint.strokeWidth = 3f * invScale
        selectionBorderPaint.color = if (layer.isLocked) Color.parseColor("#EF4444") else Color.parseColor("#10B981")
        canvas.drawRect(bounds, selectionBorderPaint)

        if (layer is BezierLayer && isBezierEditMode && !layer.isLocked) {
            bezierGuidePaint.strokeWidth = 2.5f * invScale
            for (i in 0 until layer.points.size - 1) {
                val a = layer.points[i]
                val b = layer.points[i + 1]
                canvas.drawLine(a.x, a.y, b.x, b.y, bezierGuidePaint)
            }
            val nodeR = 19f * invScale
            handleStrokePaint.strokeWidth = 3f * invScale
            layer.points.forEachIndexed { idx, pt ->
                handleFillPaint.color = if (idx == activeBezierNodeIndex) Color.parseColor("#38BDF8") else Color.parseColor("#F59E0B")
                canvas.drawCircle(pt.x, pt.y, nodeR, handleFillPaint)
                canvas.drawCircle(pt.x, pt.y, nodeR, handleStrokePaint)
            }
            handleFillPaint.color = Color.parseColor("#F59E0B")
        }

        if (!layer.isLocked) {
            // Mobile-friendly larger corner transform handle
            val handleRadius = 22f * invScale
            canvas.drawCircle(bounds.right, bounds.bottom, handleRadius, handleFillPaint)
            handleStrokePaint.strokeWidth = 3.5f * invScale
            canvas.drawCircle(bounds.right, bounds.bottom, handleRadius, handleStrokePaint)
        }
        canvas.restore()
    }

    private fun applySmartSnapping(layer: PainterLayer) {
        if (!smartGuidesEnabled) {
            activeSnapX = null
            activeSnapY = null
            return
        }
        val threshold = (18f / viewScale.coerceAtLeast(0.25f)).coerceIn(8f, 28f)
        val targetsX = mutableListOf(
            project.width / 2f,
            project.width * 0.1f,
            project.width * 0.9f
        )
        val targetsY = mutableListOf(
            project.height / 2f,
            project.height * 0.1f,
            project.height * 0.9f
        )
        for (other in project.layers) {
            if (other.id != layer.id && other.isVisible && other !is DrawLayer) {
                targetsX.add(other.x)
                targetsY.add(other.y)
            }
        }

        var snappedX: Float? = null
        var bestDx = threshold
        for (tx in targetsX) {
            val d = abs(layer.x - tx)
            if (d < bestDx) {
                bestDx = d
                snappedX = tx
            }
        }
        if (snappedX != null) layer.x = snappedX
        activeSnapX = snappedX

        var snappedY: Float? = null
        var bestDy = threshold
        for (ty in targetsY) {
            val d = abs(layer.y - ty)
            if (d < bestDy) {
                bestDy = d
                snappedY = ty
            }
        }
        if (snappedY != null) layer.y = snappedY
        activeSnapY = snappedY
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleGestureDetector.onTouchEvent(event)
        if (scaleGestureDetector.isInProgress || event.pointerCount > 1) {
            if (currentAction == TouchAction.DRAW_STROKE) {
                commitActiveStroke()
            }
            currentAction = TouchAction.NONE
            activeBezierNodeIndex = -1
            activeSnapX = null
            activeSnapY = null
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

                val sel = getSelectedLayer()
                if (sel is BezierLayer && isBezierEditMode && !sel.isLocked && sel.isVisible) {
                    val (lx, ly) = canvasToLayerLocal(sel, cx, cy)
                    val hitR = 54f / (viewScale * sel.scale).coerceAtLeast(0.2f)
                    val hitIdx = sel.points.indexOfFirst { hypot(lx - it.x, ly - it.y) <= hitR }
                    if (hitIdx >= 0) {
                        activeBezierNodeIndex = hitIdx
                        currentAction = TouchAction.DRAG_BEZIER_NODE
                        invalidate()
                        return true
                    }
                    if (isBezierAddPointMode) {
                        sel.points.add(BezierNode(lx, ly))
                        onProjectModified?.invoke(true)
                        invalidate()
                        return true
                    }
                }

                if (sel != null && !sel.isLocked && sel.isVisible && sel !is DrawLayer && isHitOnHandle(sel, cx, cy)) {
                    currentAction = TouchAction.TRANSFORM_HANDLE
                    initialLayerScale = sel.scale
                    initialLayerRotation = sel.rotation
                    initialHandleDist = max(hypot(cx - sel.x, cy - sel.y), 10f)
                    initialHandleAngle = Math.toDegrees(atan2((cy - sel.y).toDouble(), (cx - sel.x).toDouble())).toFloat()
                    return true
                }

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
                    TouchAction.DRAG_BEZIER_NODE -> {
                        val bez = getSelectedLayer() as? BezierLayer
                        if (bez != null && activeBezierNodeIndex in bez.points.indices) {
                            val (lx, ly) = canvasToLayerLocal(bez, cx, cy)
                            bez.points[activeBezierNodeIndex].x = lx
                            bez.points[activeBezierNodeIndex].y = ly
                            invalidate()
                        }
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
                            applySmartSnapping(sel)
                            invalidate()
                        }
                    }
                    TouchAction.TRANSFORM_HANDLE -> {
                        val sel = getSelectedLayer()
                        if (sel != null && !sel.isLocked) {
                            val dist = max(hypot(cx - sel.x, cy - sel.y), 10f)
                            val angle = Math.toDegrees(atan2((cy - sel.y).toDouble(), (cx - sel.x).toDouble())).toFloat()
                            sel.scale = (initialLayerScale * (dist / initialHandleDist)).coerceIn(0.15f, 8f)
                            var newRot = initialLayerRotation + (angle - initialHandleAngle)
                            // Gentle magnetic snap to 0/90/180/-90 when Smart Guides enabled
                            if (smartGuidesEnabled) {
                                val normalized = ((newRot % 360f) + 360f) % 360f
                                for (cardinal in listOf(0f, 90f, 180f, 270f, 360f)) {
                                    if (abs(normalized - cardinal) < 4f) {
                                        newRot = if (cardinal == 360f) 0f else cardinal
                                        break
                                    }
                                }
                            }
                            sel.rotation = newRot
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
                    TouchAction.DRAG_LAYER, TouchAction.TRANSFORM_HANDLE, TouchAction.DRAG_BEZIER_NODE -> {
                        onProjectModified?.invoke(true)
                    }
                    else -> Unit
                }
                currentAction = TouchAction.NONE
                activeBezierNodeIndex = -1
                activeSnapX = null
                activeSnapY = null
                invalidate()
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
                name = "Drawing"
            )
            project.layers.add(drawLayer)
            selectedLayerId = drawLayer.id
        }
        activeDrawLayerId = drawLayer.id
        activeStroke = DrawStroke(
            points = mutableListOf(cx to cy),
            color = brushColor,
            size = brushSize,
            isEraser = isEraser,
            brushMode = brushMode,
            blurRadius = brushBlurRadius,
            alpha = brushAlpha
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
        val pad = 22f / (viewScale * layer.scale).coerceAtLeast(0.2f)
        return lx >= bounds.left - pad && lx <= bounds.right + pad &&
            ly >= bounds.top - pad && ly <= bounds.bottom + pad
    }

    private fun isHitOnHandle(layer: PainterLayer, cx: Float, cy: Float): Boolean {
        val (lx, ly) = canvasToLayerLocal(layer, cx, cy)
        val bounds = layer.measureLocalBounds(::resolveTypeface)
        val hitR = 54f / (viewScale * layer.scale).coerceAtLeast(0.2f)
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

        val sat = if (f.grayscale) 0f else f.saturation
        val satMatrix = ColorMatrix().apply { setSaturation(sat) }
        cm.postConcat(satMatrix)

        // Warmth (red/blue balance)
        if (abs(f.warmth) > 0.01f) {
            val w = f.warmth.coerceIn(-1f, 1f) * 0.25f
            val warmMatrix = ColorMatrix(
                floatArrayOf(
                    1f + w, 0f, 0f, 0f, 0f,
                    0f, 1f + w * 0.15f, 0f, 0f, 0f,
                    0f, 0f, 1f - w, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            cm.postConcat(warmMatrix)
        }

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
