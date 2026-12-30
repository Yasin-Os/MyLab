package com.yasin.mylab.editor.model

import android.graphics.Color
import android.graphics.RectF
import android.graphics.Typeface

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

data class BackgroundConfig(
    var mode: BackgroundMode = BackgroundMode.SOLID,
    var solidColor: Int = Color.parseColor("#0F1F1A"),
    var gradientColors: IntArray = intArrayOf(Color.parseColor("#0F2922"), Color.parseColor("#0A1210")),
    var gradientAngle: Float = 135f,
    var imagePath: String? = null
) {
    fun deepCopy() = copy(gradientColors = gradientColors.clone())
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BackgroundConfig) return false
        return mode == other.mode &&
            solidColor == other.solidColor &&
            gradientColors.contentEquals(other.gradientColors) &&
            gradientAngle == other.gradientAngle &&
            imagePath == other.imagePath
    }
    override fun hashCode(): Int {
        var r = mode.hashCode()
        r = 31 * r + solidColor
        r = 31 * r + gradientColors.contentHashCode()
        r = 31 * r + gradientAngle.hashCode()
        r = 31 * r + (imagePath?.hashCode() ?: 0)
        return r
    }
}

data class CanvasFilterConfig(
    var brightness: Float = 0f,     // -1f .. +1f
    var contrast: Float = 1f,       // 0.4f .. 2f
    var saturation: Float = 1f,     // 0f .. 2f
    var sepia: Float = 0f,          // 0f .. 1f
    var grayscale: Boolean = false,
    var vignette: Float = 0f        // 0f .. 1f
) {
    fun hasColorAdjustments(): Boolean =
        brightness != 0f || contrast != 1f || saturation != 1f || sepia > 0f || grayscale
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
    var cornerRadius: Float = 0f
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

enum class ShapeType { RECT, ROUNDED_RECT, CIRCLE, TRIANGLE, STAR, BADGE }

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
    var fillColor: Int = Color.parseColor("#10B981"),
    var gradientColors: IntArray? = null,
    var strokeWidth: Float = 0f,
    var strokeColor: Int = Color.parseColor("#F59E0B"),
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
            fillColor == other.fillColor && gradientColors.contentEquals(other.gradientColors) &&
            strokeWidth == other.strokeWidth && strokeColor == other.strokeColor &&
            cornerRadius == other.cornerRadius
    }
    override fun hashCode(): Int {
        var r = id.hashCode()
        r = 31 * r + shapeType.hashCode()
        r = 31 * r + (gradientColors?.contentHashCode() ?: 0)
        return r
    }
}

data class DrawStroke(
    var points: MutableList<Pair<Float, Float>> = mutableListOf(),
    var color: Int = Color.parseColor("#10B981"),
    var size: Float = 18f,
    var isEraser: Boolean = false
) {
    fun deepCopy() = DrawStroke(points.toMutableList(), color, size, isEraser)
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

data class PainterProject(
    var projectId: String? = null,
    var projectName: String = "Untitled Project",
    var width: Int = 1080,
    var height: Int = 1080,
    var background: BackgroundConfig = BackgroundConfig(),
    var filters: CanvasFilterConfig = CanvasFilterConfig(),
    var layers: MutableList<PainterLayer> = mutableListOf()
) {
    fun deepCopy(): PainterProject = PainterProject(
        projectId = projectId,
        projectName = projectName,
        width = width,
        height = height,
        background = background.deepCopy(),
        filters = filters.copy(),
        layers = layers.map { it.deepCopy() }.toMutableList()
    )
}
