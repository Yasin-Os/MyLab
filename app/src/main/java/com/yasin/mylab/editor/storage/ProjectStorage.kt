package com.yasin.mylab.editor.storage

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.yasin.mylab.editor.model.ArrowHeadStyle
import com.yasin.mylab.editor.model.ArrowLayer
import com.yasin.mylab.editor.model.BackgroundConfig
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
import com.yasin.mylab.editor.model.ShapeType
import com.yasin.mylab.editor.model.StickerLayer
import com.yasin.mylab.editor.model.StrokeStyle
import com.yasin.mylab.editor.model.TableLayer
import com.yasin.mylab.editor.model.TextLayer
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

object ProjectStorage {

    private const val VERSION = 3
    private const val AUTOSAVE_FILE = "autosave_project.json"

    fun saveAutosave(context: Context, project: PainterProject): Boolean = runCatching {
        val file = File(context.filesDir, AUTOSAVE_FILE)
        file.writeText(projectToJson(project), Charsets.UTF_8)
        true
    }.getOrDefault(false)

    fun loadAutosave(context: Context): Pair<Long, PainterProject>? = runCatching {
        val file = File(context.filesDir, AUTOSAVE_FILE)
        if (!file.exists()) return null
        val proj = projectFromJson(file.readText(Charsets.UTF_8)) ?: return null
        file.lastModified() to proj
    }.getOrNull()

    fun hasAutosave(context: Context): Boolean = File(context.filesDir, AUTOSAVE_FILE).exists()

    fun projectToJson(project: PainterProject): String {
        val root = JSONObject().apply {
            put("version", VERSION)
            project.projectId?.let { put("projectId", it) }
            put("projectName", project.projectName)
            put("notes", project.notes)
            put("width", project.width)
            put("height", project.height)
            put("background", backgroundToJson(project.background))
            put("filters", filtersToJson(project.filters))
            val arr = JSONArray()
            project.layers.forEach { arr.put(layerToJson(it)) }
            put("layers", arr)
        }
        return root.toString(2)
    }

    fun projectFromJson(json: String): PainterProject? = runCatching {
        val root = JSONObject(json)
        val project = PainterProject(
            projectId = if (root.has("projectId")) root.optString("projectId") else null,
            projectName = root.optString("projectName", "Untitled Project"),
            notes = root.optString("notes", ""),
            width = root.optInt("width", 1080),
            height = root.optInt("height", 1080),
            background = backgroundFromJson(root.optJSONObject("background") ?: JSONObject()),
            filters = filtersFromJson(root.optJSONObject("filters") ?: JSONObject())
        )
        val arr = root.optJSONArray("layers") ?: JSONArray()
        for (i in 0 until arr.length()) {
            layerFromJson(arr.optJSONObject(i) ?: continue)?.let { project.layers.add(it) }
        }
        project
    }.getOrNull()

    fun saveProjectToUri(context: Context, uri: Uri, project: PainterProject): Boolean = runCatching {
        context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
            out.write(projectToJson(project).toByteArray(Charsets.UTF_8))
        } ?: return false
        true
    }.getOrDefault(false)

    fun loadProjectFromUri(context: Context, uri: Uri): PainterProject? = runCatching {
        val text = context.contentResolver.openInputStream(uri)?.use { input ->
            input.readBytes().toString(Charsets.UTF_8)
        } ?: return null
        projectFromJson(text)
    }.getOrNull()

    fun copyUriToInternalFile(context: Context, uri: Uri, subDir: String, fileName: String): File? = runCatching {
        val dir = File(context.filesDir, subDir)
        if (!dir.exists()) dir.mkdirs()
        val safeName = fileName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val outFile = File(dir, safeName)
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(outFile).use { output -> input.copyTo(output) }
        } ?: return null
        outFile
    }.getOrNull()

    fun saveBitmapToGallery(
        context: Context,
        bitmap: Bitmap,
        displayName: String,
        format: Bitmap.CompressFormat,
        quality: Int = 96
    ): Boolean {
        val mime = if (format == Bitmap.CompressFormat.PNG) "image/png" else "image/jpeg"
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
                    put(MediaStore.Images.Media.MIME_TYPE, mime)
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/MyLab")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return false
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    bitmap.compress(format, quality, out)
                } ?: return false
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                context.contentResolver.update(uri, values, null, null)
                true
            }.getOrDefault(false)
        } else {
            runCatching {
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                    "MyLab"
                )
                if (!dir.exists()) dir.mkdirs()
                val file = File(dir, displayName)
                FileOutputStream(file).use { out -> bitmap.compress(format, quality, out) }
                @Suppress("DEPRECATION")
                context.sendBroadcast(
                    android.content.Intent(android.content.Intent.ACTION_MEDIA_SCANNER_SCAN_FILE, Uri.fromFile(file))
                )
                true
            }.getOrDefault(false)
        }
    }

    // ---------------- JSON Helpers ----------------
    private fun backgroundToJson(bg: BackgroundConfig) = JSONObject().apply {
        put("mode", bg.mode.name)
        put("solidColor", bg.solidColor)
        put("gradientColors", intArrayToJson(bg.gradientColors))
        put("gradientAngle", bg.gradientAngle.toDouble())
        put("isRadialGradient", bg.isRadialGradient)
        bg.imagePath?.let { put("imagePath", it) }
        put("blurMode", bg.blurMode.name)
        put("blurStrength", bg.blurStrength.toDouble())
        put("bgRotation", bg.bgRotation.toDouble())
        put("bgFlipH", bg.bgFlipH)
        put("bgFlipV", bg.bgFlipV)
    }

    private fun backgroundFromJson(o: JSONObject): BackgroundConfig {
        val mode = runCatching { BackgroundMode.valueOf(o.optString("mode", "SOLID")) }
            .getOrDefault(BackgroundMode.SOLID)
        val blurMode = runCatching { BgBlurMode.valueOf(o.optString("blurMode", "NONE")) }
            .getOrDefault(BgBlurMode.NONE)
        return BackgroundConfig(
            mode = mode,
            solidColor = o.optInt("solidColor", Color.parseColor("#0F1F1A")),
            gradientColors = jsonToIntArray(o.optJSONArray("gradientColors"))
                ?: intArrayOf(Color.parseColor("#0F2922"), Color.parseColor("#0A1210")),
            gradientAngle = o.optDouble("gradientAngle", 135.0).toFloat(),
            isRadialGradient = o.optBoolean("isRadialGradient", false),
            imagePath = if (o.has("imagePath")) o.optString("imagePath") else null,
            blurMode = blurMode,
            blurStrength = o.optDouble("blurStrength", 0.0).toFloat(),
            bgRotation = o.optDouble("bgRotation", 0.0).toFloat(),
            bgFlipH = o.optBoolean("bgFlipH", false),
            bgFlipV = o.optBoolean("bgFlipV", false)
        )
    }

    private fun filtersToJson(f: CanvasFilterConfig) = JSONObject().apply {
        put("brightness", f.brightness.toDouble())
        put("contrast", f.contrast.toDouble())
        put("saturation", f.saturation.toDouble())
        put("warmth", f.warmth.toDouble())
        put("sepia", f.sepia.toDouble())
        put("grayscale", f.grayscale)
        put("vignette", f.vignette.toDouble())
        put("vignetteColor", f.vignetteColor)
        put("noiseAmount", f.noiseAmount.toDouble())
        put("noiseMonochrome", f.noiseMonochrome)
        put("stripesOpacity", f.stripesOpacity.toDouble())
        put("stripesSpacing", f.stripesSpacing.toDouble())
        put("stripesWidth", f.stripesWidth.toDouble())
        put("stripesAngle", f.stripesAngle.toDouble())
        put("stripesColor", f.stripesColor)
    }

    private fun filtersFromJson(o: JSONObject) = CanvasFilterConfig(
        brightness = o.optDouble("brightness", 0.0).toFloat(),
        contrast = o.optDouble("contrast", 1.0).toFloat(),
        saturation = o.optDouble("saturation", 1.0).toFloat(),
        warmth = o.optDouble("warmth", 0.0).toFloat(),
        sepia = o.optDouble("sepia", 0.0).toFloat(),
        grayscale = o.optBoolean("grayscale", false),
        vignette = o.optDouble("vignette", 0.0).toFloat(),
        vignetteColor = o.optInt("vignetteColor", Color.BLACK),
        noiseAmount = o.optDouble("noiseAmount", 0.0).toFloat(),
        noiseMonochrome = o.optBoolean("noiseMonochrome", true),
        stripesOpacity = o.optDouble("stripesOpacity", 0.0).toFloat(),
        stripesSpacing = o.optDouble("stripesSpacing", 36.0).toFloat(),
        stripesWidth = o.optDouble("stripesWidth", 10.0).toFloat(),
        stripesAngle = o.optDouble("stripesAngle", 45.0).toFloat(),
        stripesColor = o.optInt("stripesColor", Color.WHITE)
    )

    private fun baseLayerJson(layer: PainterLayer, type: String) = JSONObject().apply {
        put("type", type)
        put("id", layer.id)
        put("name", layer.name)
        put("x", layer.x.toDouble())
        put("y", layer.y.toDouble())
        put("scale", layer.scale.toDouble())
        put("rotation", layer.rotation.toDouble())
        put("opacity", layer.opacity)
        put("visible", layer.isVisible)
        put("locked", layer.isLocked)
    }

    private fun layerToJson(layer: PainterLayer): JSONObject = when (layer) {
        is TextLayer -> baseLayerJson(layer, "text").apply {
            put("text", layer.text)
            put("textSize", layer.textSize.toDouble())
            put("color", layer.color)
            layer.gradientColors?.let { put("gradientColors", intArrayToJson(it)) }
            put("gradientAngle", layer.gradientAngle.toDouble())
            layer.fontPath?.let { put("fontPath", it) }
            put("builtInFontKey", layer.builtInFontKey)
            put("bold", layer.isBold)
            put("italic", layer.isItalic)
            put("underline", layer.isUnderline)
            put("strikethrough", layer.isStrikethrough)
            put("align", layer.align.name)
            put("strokeWidth", layer.strokeWidth.toDouble())
            put("strokeColor", layer.strokeColor)
            put("shadowRadius", layer.shadowRadius.toDouble())
            put("shadowDx", layer.shadowDx.toDouble())
            put("shadowDy", layer.shadowDy.toDouble())
            put("shadowColor", layer.shadowColor)
            put("curveStrength", layer.curveStrength.toDouble())
            put("letterSpacing", layer.letterSpacing.toDouble())
            put("lineSpacing", layer.lineSpacingMultiplier.toDouble())
            put("bgEnabled", layer.bgEnabled)
            put("bgColor", layer.bgColor)
            put("bgPaddingH", layer.bgPaddingH.toDouble())
            put("bgPaddingV", layer.bgPaddingV.toDouble())
            put("bgCornerRadius", layer.bgCornerRadius.toDouble())
            layer.presetId?.let { put("presetId", it) }
        }
        is ImageLayer -> baseLayerJson(layer, "image").apply {
            put("imagePath", layer.imagePath)
            put("baseWidth", layer.baseWidth.toDouble())
            put("baseHeight", layer.baseHeight.toDouble())
            put("cornerRadius", layer.cornerRadius.toDouble())
            put("borderWidth", layer.borderWidth.toDouble())
            put("borderColor", layer.borderColor)
            put("flipH", layer.flipH)
            put("flipV", layer.flipV)
        }
        is StickerLayer -> baseLayerJson(layer, "sticker").apply {
            put("symbol", layer.symbol)
            put("size", layer.size.toDouble())
            layer.tintColor?.let { put("tintColor", it) }
        }
        is ShapeLayer -> baseLayerJson(layer, "shape").apply {
            put("shapeType", layer.shapeType.name)
            put("width", layer.width.toDouble())
            put("height", layer.height.toDouble())
            put("fillEnabled", layer.fillEnabled)
            put("fillColor", layer.fillColor)
            layer.gradientColors?.let { put("gradientColors", intArrayToJson(it)) }
            put("strokeWidth", layer.strokeWidth.toDouble())
            put("strokeColor", layer.strokeColor)
            put("strokeStyle", layer.strokeStyle.name)
            put("cornerRadius", layer.cornerRadius.toDouble())
        }
        is DrawLayer -> baseLayerJson(layer, "draw").apply {
            val arr = JSONArray()
            layer.strokes.forEach { s ->
                val so = JSONObject().apply {
                    put("color", s.color)
                    put("size", s.size.toDouble())
                    put("eraser", s.isEraser)
                    put("brushMode", s.brushMode.name)
                    put("blurRadius", s.blurRadius.toDouble())
                    put("alpha", s.alpha)
                    val pts = JSONArray()
                    s.points.forEach { (px, py) ->
                        pts.put(JSONArray().put(px.toDouble()).put(py.toDouble()))
                    }
                    put("points", pts)
                }
                arr.put(so)
            }
            put("strokes", arr)
        }
        is TableLayer -> baseLayerJson(layer, "table").apply {
            put("rows", layer.rows)
            put("cols", layer.cols)
            put("width", layer.width.toDouble())
            put("height", layer.height.toDouble())
            put("headerRow", layer.headerRow)
            put("headerBgColor", layer.headerBgColor)
            put("cellBgColor", layer.cellBgColor)
            put("altRowBgColor", layer.altRowBgColor)
            put("borderColor", layer.borderColor)
            put("borderWidth", layer.borderWidth.toDouble())
            put("textColor", layer.textColor)
            put("headerTextColor", layer.headerTextColor)
            put("textSize", layer.textSize.toDouble())
            val rowsArr = JSONArray()
            layer.cells.forEach { row ->
                val colArr = JSONArray()
                row.forEach { colArr.put(it) }
                rowsArr.put(colArr)
            }
            put("cells", rowsArr)
        }
        is BezierLayer -> baseLayerJson(layer, "bezier").apply {
            put("isSmooth", layer.isSmooth)
            put("isClosed", layer.isClosed)
            put("tension", layer.tension.toDouble())
            put("strokeColor", layer.strokeColor)
            put("strokeWidth", layer.strokeWidth.toDouble())
            put("strokeStyle", layer.strokeStyle.name)
            put("fillEnabled", layer.fillEnabled)
            put("fillColor", layer.fillColor)
            val pts = JSONArray()
            layer.points.forEach { n ->
                pts.put(JSONArray().put(n.x.toDouble()).put(n.y.toDouble()))
            }
            put("points", pts)
        }
        is ArrowLayer -> baseLayerJson(layer, "arrow").apply {
            put("length", layer.length.toDouble())
            put("lineWidth", layer.lineWidth.toDouble())
            put("headSize", layer.headSize.toDouble())
            put("curveAmount", layer.curveAmount.toDouble())
            put("startHead", layer.startHead.name)
            put("endHead", layer.endHead.name)
            put("strokeStyle", layer.strokeStyle.name)
            put("color", layer.color)
            put("outlineWidth", layer.outlineWidth.toDouble())
            put("outlineColor", layer.outlineColor)
        }
        else -> baseLayerJson(layer, "unknown")
    }

    private fun layerFromJson(o: JSONObject): PainterLayer? {
        val id = o.optString("id").ifEmpty { return null }
        val name = o.optString("name", "Layer")
        val x = o.optDouble("x", 540.0).toFloat()
        val y = o.optDouble("y", 540.0).toFloat()
        val scale = o.optDouble("scale", 1.0).toFloat()
        val rotation = o.optDouble("rotation", 0.0).toFloat()
        val opacity = o.optInt("opacity", 255)
        val visible = o.optBoolean("visible", true)
        val locked = o.optBoolean("locked", false)

        return when (o.optString("type")) {
            "text" -> TextLayer(
                id = id, name = name, x = x, y = y, scale = scale, rotation = rotation,
                opacity = opacity, isVisible = visible, isLocked = locked,
                text = o.optString("text", "Text"),
                textSize = o.optDouble("textSize", 72.0).toFloat(),
                color = o.optInt("color", Color.WHITE),
                gradientColors = jsonToIntArray(o.optJSONArray("gradientColors")),
                gradientAngle = o.optDouble("gradientAngle", 45.0).toFloat(),
                fontPath = if (o.has("fontPath")) o.optString("fontPath") else null,
                builtInFontKey = o.optString("builtInFontKey", "sans"),
                isBold = o.optBoolean("bold", true),
                isItalic = o.optBoolean("italic", false),
                isUnderline = o.optBoolean("underline", false),
                isStrikethrough = o.optBoolean("strikethrough", false),
                align = runCatching { Paint.Align.valueOf(o.optString("align", "CENTER")) }
                    .getOrDefault(Paint.Align.CENTER),
                strokeWidth = o.optDouble("strokeWidth", 0.0).toFloat(),
                strokeColor = o.optInt("strokeColor", Color.BLACK),
                shadowRadius = o.optDouble("shadowRadius", 0.0).toFloat(),
                shadowDx = o.optDouble("shadowDx", 4.0).toFloat(),
                shadowDy = o.optDouble("shadowDy", 4.0).toFloat(),
                shadowColor = o.optInt("shadowColor", Color.argb(180, 0, 0, 0)),
                curveStrength = o.optDouble("curveStrength", 0.0).toFloat(),
                letterSpacing = o.optDouble("letterSpacing", 0.0).toFloat(),
                lineSpacingMultiplier = o.optDouble("lineSpacing", 1.15).toFloat(),
                bgEnabled = o.optBoolean("bgEnabled", false),
                bgColor = o.optInt("bgColor", Color.argb(200, 16, 185, 129)),
                bgPaddingH = o.optDouble("bgPaddingH", 28.0).toFloat(),
                bgPaddingV = o.optDouble("bgPaddingV", 16.0).toFloat(),
                bgCornerRadius = o.optDouble("bgCornerRadius", 18.0).toFloat(),
                presetId = if (o.has("presetId")) o.optString("presetId") else null
            )
            "image" -> ImageLayer(
                id = id, name = name, x = x, y = y, scale = scale, rotation = rotation,
                opacity = opacity, isVisible = visible, isLocked = locked,
                imagePath = o.optString("imagePath"),
                baseWidth = o.optDouble("baseWidth", 560.0).toFloat(),
                baseHeight = o.optDouble("baseHeight", 560.0).toFloat(),
                cornerRadius = o.optDouble("cornerRadius", 0.0).toFloat(),
                borderWidth = o.optDouble("borderWidth", 0.0).toFloat(),
                borderColor = o.optInt("borderColor", Color.WHITE),
                flipH = o.optBoolean("flipH", false),
                flipV = o.optBoolean("flipV", false)
            )
            "sticker" -> StickerLayer(
                id = id, name = name, x = x, y = y, scale = scale, rotation = rotation,
                opacity = opacity, isVisible = visible, isLocked = locked,
                symbol = o.optString("symbol", "⭐"),
                size = o.optDouble("size", 160.0).toFloat(),
                tintColor = if (o.has("tintColor")) o.optInt("tintColor") else null
            )
            "shape" -> ShapeLayer(
                id = id, name = name, x = x, y = y, scale = scale, rotation = rotation,
                opacity = opacity, isVisible = visible, isLocked = locked,
                shapeType = runCatching { ShapeType.valueOf(o.optString("shapeType", "ROUNDED_RECT")) }
                    .getOrDefault(ShapeType.ROUNDED_RECT),
                width = o.optDouble("width", 520.0).toFloat(),
                height = o.optDouble("height", 280.0).toFloat(),
                fillEnabled = o.optBoolean("fillEnabled", true),
                fillColor = o.optInt("fillColor", Color.parseColor("#10B981")),
                gradientColors = jsonToIntArray(o.optJSONArray("gradientColors")),
                strokeWidth = o.optDouble("strokeWidth", 0.0).toFloat(),
                strokeColor = o.optInt("strokeColor", Color.parseColor("#F59E0B")),
                strokeStyle = runCatching { StrokeStyle.valueOf(o.optString("strokeStyle", "SOLID")) }
                    .getOrDefault(StrokeStyle.SOLID),
                cornerRadius = o.optDouble("cornerRadius", 36.0).toFloat()
            )
            "draw" -> {
                val layer = DrawLayer(
                    id = id, name = name, x = x, y = y, scale = scale, rotation = rotation,
                    opacity = opacity, isVisible = visible, isLocked = locked
                )
                val strokes = o.optJSONArray("strokes") ?: JSONArray()
                for (i in 0 until strokes.length()) {
                    val so = strokes.optJSONObject(i) ?: continue
                    val ptsArr = so.optJSONArray("points") ?: JSONArray()
                    val pts = mutableListOf<Pair<Float, Float>>()
                    for (j in 0 until ptsArr.length()) {
                        val pair = ptsArr.optJSONArray(j) ?: continue
                        pts.add(pair.optDouble(0).toFloat() to pair.optDouble(1).toFloat())
                    }
                    layer.strokes.add(
                        DrawStroke(
                            points = pts,
                            color = so.optInt("color", Color.parseColor("#10B981")),
                            size = so.optDouble("size", 18.0).toFloat(),
                            isEraser = so.optBoolean("eraser", false),
                            brushMode = runCatching { BrushMode.valueOf(so.optString("brushMode", "NORMAL")) }
                                .getOrDefault(BrushMode.NORMAL),
                            blurRadius = so.optDouble("blurRadius", 14.0).toFloat(),
                            alpha = so.optInt("alpha", 255)
                        )
                    )
                }
                layer
            }
            "table" -> {
                val rows = o.optInt("rows", 3).coerceIn(1, 10)
                val cols = o.optInt("cols", 3).coerceIn(1, 8)
                val cells = mutableListOf<MutableList<String>>()
                val rowsArr = o.optJSONArray("cells")
                if (rowsArr != null) {
                    for (r in 0 until rowsArr.length()) {
                        val colArr = rowsArr.optJSONArray(r) ?: continue
                        val rowList = mutableListOf<String>()
                        for (c in 0 until colArr.length()) {
                            rowList.add(colArr.optString(c, ""))
                        }
                        cells.add(rowList)
                    }
                }
                TableLayer(
                    id = id, name = name, x = x, y = y, scale = scale, rotation = rotation,
                    opacity = opacity, isVisible = visible, isLocked = locked,
                    rows = rows, cols = cols,
                    width = o.optDouble("width", 720.0).toFloat(),
                    height = o.optDouble("height", 360.0).toFloat(),
                    cells = if (cells.isEmpty()) TableLayer.defaultCells(rows, cols) else cells,
                    headerRow = o.optBoolean("headerRow", true),
                    headerBgColor = o.optInt("headerBgColor", Color.parseColor("#065F46")),
                    cellBgColor = o.optInt("cellBgColor", Color.parseColor("#14221D")),
                    altRowBgColor = o.optInt("altRowBgColor", Color.parseColor("#1B2D26")),
                    borderColor = o.optInt("borderColor", Color.parseColor("#10B981")),
                    borderWidth = o.optDouble("borderWidth", 3.0).toFloat(),
                    textColor = o.optInt("textColor", Color.WHITE),
                    headerTextColor = o.optInt("headerTextColor", Color.parseColor("#FDE68A")),
                    textSize = o.optDouble("textSize", 30.0).toFloat()
                ).apply { ensureGridSize() }
            }
            "bezier" -> {
                val pts = mutableListOf<BezierNode>()
                val arr = o.optJSONArray("points")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val pair = arr.optJSONArray(i) ?: continue
                        pts.add(BezierNode(pair.optDouble(0).toFloat(), pair.optDouble(1).toFloat()))
                    }
                }
                BezierLayer(
                    id = id, name = name, x = x, y = y, scale = scale, rotation = rotation,
                    opacity = opacity, isVisible = visible, isLocked = locked,
                    points = if (pts.size >= 2) pts else mutableListOf(
                        BezierNode(-260f, 60f), BezierNode(-90f, -130f),
                        BezierNode(90f, 130f), BezierNode(260f, -60f)
                    ),
                    isSmooth = o.optBoolean("isSmooth", true),
                    isClosed = o.optBoolean("isClosed", false),
                    tension = o.optDouble("tension", 0.35).toFloat(),
                    strokeColor = o.optInt("strokeColor", Color.parseColor("#F59E0B")),
                    strokeWidth = o.optDouble("strokeWidth", 12.0).toFloat(),
                    strokeStyle = runCatching { StrokeStyle.valueOf(o.optString("strokeStyle", "SOLID")) }
                        .getOrDefault(StrokeStyle.SOLID),
                    fillEnabled = o.optBoolean("fillEnabled", false),
                    fillColor = o.optInt("fillColor", Color.argb(140, 16, 185, 129))
                )
            }
            "arrow" -> ArrowLayer(
                id = id, name = name, x = x, y = y, scale = scale, rotation = rotation,
                opacity = opacity, isVisible = visible, isLocked = locked,
                length = o.optDouble("length", 440.0).toFloat(),
                lineWidth = o.optDouble("lineWidth", 14.0).toFloat(),
                headSize = o.optDouble("headSize", 52.0).toFloat(),
                curveAmount = o.optDouble("curveAmount", 0.0).toFloat(),
                startHead = runCatching { ArrowHeadStyle.valueOf(o.optString("startHead", "NONE")) }
                    .getOrDefault(ArrowHeadStyle.NONE),
                endHead = runCatching { ArrowHeadStyle.valueOf(o.optString("endHead", "TRIANGLE")) }
                    .getOrDefault(ArrowHeadStyle.TRIANGLE),
                strokeStyle = runCatching { StrokeStyle.valueOf(o.optString("strokeStyle", "SOLID")) }
                    .getOrDefault(StrokeStyle.SOLID),
                color = o.optInt("color", Color.parseColor("#F59E0B")),
                outlineWidth = o.optDouble("outlineWidth", 0.0).toFloat(),
                outlineColor = o.optInt("outlineColor", Color.BLACK)
            )
            else -> null
        }
    }

    private fun intArrayToJson(arr: IntArray): JSONArray {
        val out = JSONArray()
        arr.forEach { out.put(it) }
        return out
    }

    private fun jsonToIntArray(arr: JSONArray?): IntArray? {
        if (arr == null || arr.length() == 0) return null
        return IntArray(arr.length()) { arr.optInt(it) }
    }
}
