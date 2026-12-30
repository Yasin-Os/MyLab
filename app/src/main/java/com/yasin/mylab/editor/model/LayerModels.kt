package com.yasin.mylab.editor.model

import android.graphics.Color
import android.graphics.RectF
import android.graphics.Typeface
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

interface PainterLayer {
    val id: String
    var name: String
    var x: Float
    var y: Float
    var scale: Float
    var rotation: Float
    var opacity: Int // 0..255
    var isVisible: Boolean
    var isLocked: Boolean
    fun deepCopy(): PainterLayer
    fun measureLocalBounds(typefaceResolver: (TextLayer) -> Typeface): RectF
}

enum class BackgroundMode { SOLID, GRADIENT, IMAGE, TRANSPARENT }

enum class BgBlurMode(val label: String) {
    NONE("None"),
    GAUSSIAN("Gaussian"),
    MOTION("Motion"),
    PIXELATE("Pixelate"),
    FROSTED("Frosted")
}

data class BackgroundConfig(
    var mode: BackgroundMode = BackgroundMode.SOLID,
    var solidColor: Int = Color.parseColor("#0F1F1A"),
    var gradientColors: IntArray = intArrayOf(Color.parseColor("#0F2922"), Color.parseColor("#0A1210")),
    var gradientAngle: Float = 135f,
    var isRadialGradient: Boolean = false,
    var imagePath: String? = null,
    var blurMode: BgBlurMode = BgBlurMode.NONE,
    var blurStrength: Float = 0f, // 0..100
    var bgRotation: Float = 0f,   // 0, 90, 180, 270
    var bgFlipH: Boolean = false,
    var bgFlipV: Boolean = false
) {
    fun deepCopy() = copy(gradientColors = gradientColors.clone())
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BackgroundConfig) return false
        return mode == other.mode &&
            solidColor == other.solidColor &&
            gradientColors.contentEquals(other.gradientColors) &&
            gradientAngle == other.gradientAngle &&
            isRadialGradient == other.isRadialGradient &&
            imagePath == other.imagePath &&
            blurMode == other.blurMode &&
            blurStrength == other.blurStrength &&
            bgRotation == other.bgRotation &&
            bgFlipH == other.bgFlipH &&
            bgFlipV == other.bgFlipV
    }
    override fun hashCode(): Int {
        var r = mode.hashCode()
        r = 31 * r + solidColor
        r = 31 * r + gradientColors.contentHashCode()
        r = 31 * r + gradientAngle.hashCode()
        r = 31 * r + isRadialGradient.hashCode()
        r = 31 * r + (imagePath?.hashCode() ?: 0)
        r = 31 * r + blurMode.hashCode()
        r = 31 * r + blurStrength.hashCode()
        r = 31 * r + bgRotation.hashCode()
        r = 31 * r + bgFlipH.hashCode()
        r = 31 * r + bgFlipV.hashCode()
        return r
    }
}

data class CanvasFilterConfig(
    var brightness: Float = 0f,     // -1f .. +1f
    var contrast: Float = 1f,       // 0.4f .. 2f
    var saturation: Float = 1f,     // 0f .. 2f
    var warmth: Float = 0f,         // -1f .. +1f
    var sepia: Float = 0f,          // 0f .. 1f
    var grayscale: Boolean = false,
    var vignette: Float = 0f,       // 0f .. 1f
    var vignetteColor: Int = Color.BLACK,
    var noiseAmount: Float = 0f,    // 0f .. 1f
    var noiseMonochrome: Boolean = true,
    var stripesOpacity: Float = 0f, // 0f .. 1f
    var stripesSpacing: Float = 36f,
    var stripesWidth: Float = 10f,
    var stripesAngle: Float = 45f,
    var stripesColor: Int = Color.WHITE
) {
    fun hasColorAdjustments(): Boolean =
        brightness != 0f || contrast != 1f || saturation != 1f || warmth != 0f || sepia > 0f || grayscale
}

enum class StrokeStyle(val label: String) {
    SOLID("Solid"),
    DASHED("Dashed"),
    DOTTED("Dotted"),
    DASH_DOT("Dash-Dot"),
    DOUBLE("Double")
}

enum class BrushMode(val label: String) {
    NORMAL("Normal"),
    NEON("Neon"),
    BLUR("Blur"),
    DASHED("Dashed")
}

enum class ArrowHeadStyle(val label: String) {
    NONE("None"),
    TRIANGLE("Triangle"),
    OPEN("Open"),
    DIAMOND("Diamond"),
    CIRCLE("Circle"),
    BAR("Bar")
}

data class ImageLayer(
    override val id: String,
    override var name: String = "Image",
    override var x: Float = 540f,
    override var y: Float = 540f,
    override var scale: Float = 1f,
    override var rotation: Float = 0f,
    override var opacity: Int = 255,
    override var isVisible: Boolean = true,
    override var isLocked: Boolean = false,
    var imagePath: String,
    var baseWidth: Float = 560f,
    var baseHeight: Float = 560f,
    var cornerRadius: Float = 0f,
    var borderWidth: Float = 0f,
    var borderColor: Int = Color.WHITE,
    var flipH: Boolean = false,
    var flipV: Boolean = false
) : PainterLayer {
    override fun deepCopy() = copy()
    override fun measureLocalBounds(typefaceResolver: (TextLayer) -> Typeface): RectF =
        RectF(-baseWidth / 2f, -baseHeight / 2f, baseWidth / 2f, baseHeight / 2f)
}

data class StickerLayer(
    override val id: String,
    override var name: String = "Sticker",
    override var x: Float = 540f,
    override var y: Float = 540f,
    override var scale: Float = 1f,
    override var rotation: Float = 0f,
    override var opacity: Int = 255,
    override var isVisible: Boolean = true,
    override var isLocked: Boolean = false,
    var symbol: String = "⭐",
    var size: Float = 160f,
    var tintColor: Int? = null
) : PainterLayer {
    override fun deepCopy() = copy()
    override fun measureLocalBounds(typefaceResolver: (TextLayer) -> Typeface): RectF {
        val h = size * 0.62f
        return RectF(-h, -h, h, h)
    }
}

enum class ShapeType(val label: String) {
    RECT("Rectangle"),
    ROUNDED_RECT("Rounded"),
    CIRCLE("Circle"),
    HALF_CIRCLE("Half Circle"),
    QUARTER_CIRCLE("Quarter"),
    RING("Ring"),
    PILL("Pill"),
    TRIANGLE("Triangle"),
    RIGHT_TRIANGLE("Right Tri"),
    INVERTED_TRIANGLE("Down Tri"),
    DIAMOND("Diamond"),
    PARALLELOGRAM("Parallelogram"),
    TRAPEZOID("Trapezoid"),
    PENTAGON("Pentagon"),
    HEXAGON("Hexagon"),
    HEPTAGON("Heptagon"),
    OCTAGON("Octagon"),
    DECAGON("Decagon"),
    STAR("5-Star"),
    STAR_4("4-Star"),
    STAR_6("6-Star"),
    STAR_8("8-Star"),
    STAR_12("12-Burst"),
    HEART("Heart"),
    CRESCENT("Crescent"),
    CLOUD("Cloud"),
    DROPLET("Droplet"),
    LEAF("Leaf"),
    CROSS("Plus"),
    X_MARK("X Cross"),
    ARROW_RIGHT("Arrow Right"),
    ARROW_LEFT("Arrow Left"),
    ARROW_UP("Arrow Up"),
    ARROW_DOWN("Arrow Down"),
    DOUBLE_ARROW("Double Arrow"),
    CHEVRON("Chevron"),
    SPEECH_BUBBLE("Speech"),
    THOUGHT_BUBBLE("Callout"),
    BADGE("Badge"),
    SHIELD("Shield"),
    BANNER_TAG("Tag"),
    CROWN("Crown")
}

data class ShapeLayer(
    override val id: String,
    override var name: String = "Shape",
    override var x: Float = 540f,
    override var y: Float = 540f,
    override var scale: Float = 1f,
    override var rotation: Float = 0f,
    override var opacity: Int = 255,
    override var isVisible: Boolean = true,
    override var isLocked: Boolean = false,
    var shapeType: ShapeType = ShapeType.ROUNDED_RECT,
    var width: Float = 520f,
    var height: Float = 280f,
    var fillEnabled: Boolean = true,
    var fillColor: Int = Color.parseColor("#10B981"),
    var gradientColors: IntArray? = null,
    var strokeWidth: Float = 0f,
    var strokeColor: Int = Color.parseColor("#F59E0B"),
    var strokeStyle: StrokeStyle = StrokeStyle.SOLID,
    var cornerRadius: Float = 36f
) : PainterLayer {
    override fun deepCopy() = copy(gradientColors = gradientColors?.clone())
    override fun measureLocalBounds(typefaceResolver: (TextLayer) -> Typeface): RectF =
        RectF(-width / 2f, -height / 2f, width / 2f, height / 2f)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ShapeLayer) return false
        return id == other.id && name == other.name && x == other.x && y == other.y &&
            scale == other.scale && rotation == other.rotation && opacity == other.opacity &&
            isVisible == other.isVisible && isLocked == other.isLocked &&
            shapeType == other.shapeType && width == other.width && height == other.height &&
            fillEnabled == other.fillEnabled &&
            fillColor == other.fillColor && gradientColors.contentEquals(other.gradientColors) &&
            strokeWidth == other.strokeWidth && strokeColor == other.strokeColor &&
            strokeStyle == other.strokeStyle && cornerRadius == other.cornerRadius
    }
    override fun hashCode(): Int {
        var r = id.hashCode()
        r = 31 * r + shapeType.hashCode()
        r = 31 * r + strokeStyle.hashCode()
        r = 31 * r + (gradientColors?.contentHashCode() ?: 0)
        return r
    }
}

data class DrawStroke(
    var points: MutableList<Pair<Float, Float>> = mutableListOf(),
    var color: Int = Color.parseColor("#10B981"),
    var size: Float = 18f,
    var isEraser: Boolean = false,
    var brushMode: BrushMode = BrushMode.NORMAL,
    var blurRadius: Float = 14f,
    var alpha: Int = 255
) {
    fun deepCopy() = DrawStroke(
        points = points.toMutableList(),
        color = color,
        size = size,
        isEraser = isEraser,
        brushMode = brushMode,
        blurRadius = blurRadius,
        alpha = alpha
    )
}

data class DrawLayer(
    override val id: String,
    override var name: String = "Drawing",
    override var x: Float = 0f,
    override var y: Float = 0f,
    override var scale: Float = 1f,
    override var rotation: Float = 0f,
    override var opacity: Int = 255,
    override var isVisible: Boolean = true,
    override var isLocked: Boolean = false,
    var strokes: MutableList<DrawStroke> = mutableListOf()
) : PainterLayer {
    override fun deepCopy() = copy(strokes = strokes.map { it.deepCopy() }.toMutableList())
    override fun measureLocalBounds(typefaceResolver: (TextLayer) -> Typeface): RectF =
        RectF(0f, 0f, 1080f, 1080f)
}

data class TableLayer(
    override val id: String,
    override var name: String = "Table",
    override var x: Float = 540f,
    override var y: Float = 540f,
    override var scale: Float = 1f,
    override var rotation: Float = 0f,
    override var opacity: Int = 255,
    override var isVisible: Boolean = true,
    override var isLocked: Boolean = false,
    var rows: Int = 3,
    var cols: Int = 3,
    var width: Float = 720f,
    var height: Float = 360f,
    var cells: MutableList<MutableList<String>> = defaultCells(3, 3),
    var headerRow: Boolean = true,
    var headerBgColor: Int = Color.parseColor("#065F46"),
    var cellBgColor: Int = Color.parseColor("#14221D"),
    var altRowBgColor: Int = Color.parseColor("#1B2D26"),
    var borderColor: Int = Color.parseColor("#10B981"),
    var borderWidth: Float = 3f,
    var textColor: Int = Color.WHITE,
    var headerTextColor: Int = Color.parseColor("#FDE68A"),
    var textSize: Float = 30f
) : PainterLayer {

    fun ensureGridSize() {
        val rCount = rows.coerceIn(1, 10)
        val cCount = cols.coerceIn(1, 8)
        rows = rCount
        cols = cCount
        while (cells.size < rCount) {
            val rIdx = cells.size
            cells.add(MutableList(cCount) { cIdx -> if (rIdx == 0) "Col ${cIdx + 1}" else "R${rIdx}C${cIdx + 1}" })
        }
        while (cells.size > rCount) {
            cells.removeAt(cells.lastIndex)
        }
        for (r in 0 until rCount) {
            val row = cells[r]
            while (row.size < cCount) {
                val cIdx = row.size
                row.add(if (r == 0) "Col ${cIdx + 1}" else "R${r}C${cIdx + 1}")
            }
            while (row.size > cCount) {
                row.removeAt(row.lastIndex)
            }
        }
    }

    override fun deepCopy(): TableLayer = copy(
        cells = cells.map { it.toMutableList() }.toMutableList()
    )

    override fun measureLocalBounds(typefaceResolver: (TextLayer) -> Typeface): RectF =
        RectF(-width / 2f, -height / 2f, width / 2f, height / 2f)

    companion object {
        fun defaultCells(rows: Int, cols: Int): MutableList<MutableList<String>> =
            MutableList(rows) { r ->
                MutableList(cols) { c ->
                    if (r == 0) "Header ${c + 1}" else "Item $r.${c + 1}"
                }
            }
    }
}

data class BezierNode(
    var x: Float,
    var y: Float
) {
    fun deepCopy() = BezierNode(x, y)
}

data class BezierLayer(
    override val id: String,
    override var name: String = "Bezier",
    override var x: Float = 540f,
    override var y: Float = 540f,
    override var scale: Float = 1f,
    override var rotation: Float = 0f,
    override var opacity: Int = 255,
    override var isVisible: Boolean = true,
    override var isLocked: Boolean = false,
    var points: MutableList<BezierNode> = mutableListOf(
        BezierNode(-260f, 60f),
        BezierNode(-90f, -130f),
        BezierNode(90f, 130f),
        BezierNode(260f, -60f)
    ),
    var isSmooth: Boolean = true,
    var isClosed: Boolean = false,
    var tension: Float = 0.35f,
    var strokeColor: Int = Color.parseColor("#F59E0B"),
    var strokeWidth: Float = 12f,
    var strokeStyle: StrokeStyle = StrokeStyle.SOLID,
    var fillEnabled: Boolean = false,
    var fillColor: Int = Color.argb(140, 16, 185, 129)
) : PainterLayer {
    override fun deepCopy(): BezierLayer = copy(
        points = points.map { it.deepCopy() }.toMutableList()
    )

    override fun measureLocalBounds(typefaceResolver: (TextLayer) -> Typeface): RectF {
        if (points.isEmpty()) return RectF(-120f, -120f, 120f, 120f)
        var minX = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        for (p in points) {
            minX = min(minX, p.x)
            maxX = max(maxX, p.x)
            minY = min(minY, p.y)
            maxY = max(maxY, p.y)
        }
        val pad = max(strokeWidth, 28f)
        val w = max(maxX - minX, 80f)
        val h = max(maxY - minY, 80f)
        val cx = (minX + maxX) / 2f
        val cy = (minY + maxY) / 2f
        return RectF(cx - w / 2f - pad, cy - h / 2f - pad, cx + w / 2f + pad, cy + h / 2f + pad)
    }
}

data class ArrowLayer(
    override val id: String,
    override var name: String = "Arrow",
    override var x: Float = 540f,
    override var y: Float = 540f,
    override var scale: Float = 1f,
    override var rotation: Float = 0f,
    override var opacity: Int = 255,
    override var isVisible: Boolean = true,
    override var isLocked: Boolean = false,
    var length: Float = 440f,
    var lineWidth: Float = 14f,
    var headSize: Float = 52f,
    var curveAmount: Float = 0f, // -240..+240
    var startHead: ArrowHeadStyle = ArrowHeadStyle.NONE,
    var endHead: ArrowHeadStyle = ArrowHeadStyle.TRIANGLE,
    var strokeStyle: StrokeStyle = StrokeStyle.SOLID,
    var color: Int = Color.parseColor("#F59E0B"),
    var outlineWidth: Float = 0f,
    var outlineColor: Int = Color.BLACK
) : PainterLayer {
    override fun deepCopy(): ArrowLayer = copy()

    override fun measureLocalBounds(typefaceResolver: (TextLayer) -> Typeface): RectF {
        val halfW = length / 2f + headSize + outlineWidth + 16f
        val curveHalf = abs(curveAmount) * 0.6f
        val halfH = max(headSize, lineWidth) + curveHalf + outlineWidth + 24f
        return RectF(-halfW, -halfH, halfW, halfH)
    }
}

data class PainterProject(
    var projectId: String? = null,
    var projectName: String = "Untitled Project",
    var notes: String = "",
    var width: Int = 1080,
    var height: Int = 1080,
    var background: BackgroundConfig = BackgroundConfig(),
    var filters: CanvasFilterConfig = CanvasFilterConfig(),
    var layers: MutableList<PainterLayer> = mutableListOf()
) {
    fun deepCopy(): PainterProject = PainterProject(
        projectId = projectId,
        projectName = projectName,
        notes = notes,
        width = width,
        height = height,
        background = background.deepCopy(),
        filters = filters.copy(),
        layers = layers.map { it.deepCopy() }.toMutableList()
    )
}
