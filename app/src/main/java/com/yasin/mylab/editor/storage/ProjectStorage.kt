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
import com.yasin.mylab.editor.model.BackgroundConfig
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
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

object ProjectStorage {

    private const val VERSION = 1

    fun projectToJson(project: PainterProject): String {
        val root = JSONObject().apply {
            put("version", VERSION)
            project.projectId?.let { put("projectId", it) }
            put("projectName", project.projectName)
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
        bg.imagePath?.let { put("imagePath", it) }
    }

    private fun backgroundFromJson(o: JSONObject): BackgroundConfig {
        val mode = runCatching { BackgroundMode.valueOf(o.optString("mode", "SOLID")) }
            .getOrDefault(BackgroundMode.SOLID)
        return BackgroundConfig(
            mode = mode,
            solidColor = o.optInt("solidColor", Color.parseColor("#0F1F1A")),
            gradientColors = jsonToIntArray(o.optJSONArray("gradientColors"))
                ?: intArrayOf(Color.parseColor("#0F2922"), Color.parseColor("#0A1210")),
            gradientAngle = o.optDouble("gradientAngle", 135.0).toFloat(),
            imagePath = if (o.has("imagePath")) o.optString("imagePath") else null
        )
    }

    private fun filtersToJson(f: CanvasFilterConfig) = JSONObject().apply {
        put("brightness", f.brightness.toDouble())
        put("contrast", f.contrast.toDouble())
        put("saturation", f.saturation.toDouble())
        put("sepia", f.sepia.toDouble())
        put("grayscale", f.grayscale)
        put("vignette", f.vignette.toDouble())
    }

    private fun filtersFromJson(o: JSONObject) = CanvasFilterConfig(
        brightness = o.optDouble("brightness", 0.0).toFloat(),
        contrast = o.optDouble("contrast", 1.0).toFloat(),
        saturation = o.optDouble("saturation", 1.0).toFloat(),
        sepia = o.optDouble("sepia", 0.0).toFloat(),
        grayscale = o.optBoolean("grayscale", false),
        vignette = o.optDouble("vignette", 0.0).toFloat()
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
            put("fillColor", layer.fillColor)
            layer.gradientColors?.let { put("gradientColors", intArrayToJson(it)) }
            put("strokeWidth", layer.strokeWidth.toDouble())
            put("strokeColor", layer.strokeColor)
            put("cornerRadius", layer.cornerRadius.toDouble())
        }
        is DrawLayer -> baseLayerJson(layer, "draw").apply {
            val arr = JSONArray()
            layer.strokes.forEach { s ->
                val so = JSONObject().apply {
                    put("color", s.color)
                    put("size", s.size.toDouble())
                    put("eraser", s.isEraser)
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
                cornerRadius = o.optDouble("cornerRadius", 0.0).toFloat()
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
                fillColor = o.optInt("fillColor", Color.parseColor("#10B981")),
                gradientColors = jsonToIntArray(o.optJSONArray("gradientColors")),
                strokeWidth = o.optDouble("strokeWidth", 0.0).toFloat(),
                strokeColor = o.optInt("strokeColor", Color.parseColor("#F59E0B")),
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
                            isEraser = so.optBoolean("eraser", false)
                        )
                    )
                }
                layer
            }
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
