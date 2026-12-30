package com.yasin.mylab.editor.storage

import android.content.Context
import android.graphics.Color
import com.yasin.mylab.editor.model.TextLayer
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class SavedTextStyle(
    val id: String,
    val name: String,
    val color: Int,
    val gradientColors: IntArray?,
    val gradientAngle: Float,
    val fontPath: String?,
    val builtInFontKey: String,
    val isBold: Boolean,
    val isItalic: Boolean,
    val isUnderline: Boolean,
    val isStrikethrough: Boolean,
    val strokeWidth: Float,
    val strokeColor: Int,
    val shadowRadius: Float,
    val shadowDx: Float,
    val shadowDy: Float,
    val shadowColor: Int,
    val curveStrength: Float,
    val letterSpacing: Float,
    val lineSpacingMultiplier: Float,
    val bgEnabled: Boolean,
    val bgColor: Int,
    val bgPaddingH: Float,
    val bgPaddingV: Float,
    val bgCornerRadius: Float
) {
    fun applyTo(t: TextLayer) {
        t.color = color
        t.gradientColors = gradientColors?.clone()
        t.gradientAngle = gradientAngle
        t.fontPath = fontPath
        t.builtInFontKey = builtInFontKey
        t.isBold = isBold
        t.isItalic = isItalic
        t.isUnderline = isUnderline
        t.isStrikethrough = isStrikethrough
        t.strokeWidth = strokeWidth
        t.strokeColor = strokeColor
        t.shadowRadius = shadowRadius
        t.shadowDx = shadowDx
        t.shadowDy = shadowDy
        t.shadowColor = shadowColor
        t.curveStrength = curveStrength
        t.letterSpacing = letterSpacing
        t.lineSpacingMultiplier = lineSpacingMultiplier
        t.bgEnabled = bgEnabled
        t.bgColor = bgColor
        t.bgPaddingH = bgPaddingH
        t.bgPaddingV = bgPaddingV
        t.bgCornerRadius = bgCornerRadius
        t.presetId = id
    }
}

object TextStyleStore {

    private const val FILE_NAME = "custom_text_styles.json"

    fun listStyles(context: Context): List<SavedTextStyle> = runCatching {
        val file = File(context.filesDir, FILE_NAME)
        if (!file.exists()) return emptyList()
        val arr = JSONArray(file.readText(Charsets.UTF_8))
        val out = mutableListOf<SavedTextStyle>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val gradArr = o.optJSONArray("gradientColors")
            val grad = if (gradArr != null && gradArr.length() >= 2) {
                IntArray(gradArr.length()) { gradArr.optInt(it) }
            } else null
            out.add(
                SavedTextStyle(
                    id = o.optString("id", UUID.randomUUID().toString()),
                    name = o.optString("name", "Custom Style"),
                    color = o.optInt("color", Color.WHITE),
                    gradientColors = grad,
                    gradientAngle = o.optDouble("gradientAngle", 45.0).toFloat(),
                    fontPath = if (o.has("fontPath")) o.optString("fontPath") else null,
                    builtInFontKey = o.optString("builtInFontKey", "sans"),
                    isBold = o.optBoolean("isBold", true),
                    isItalic = o.optBoolean("isItalic", false),
                    isUnderline = o.optBoolean("isUnderline", false),
                    isStrikethrough = o.optBoolean("isStrikethrough", false),
                    strokeWidth = o.optDouble("strokeWidth", 0.0).toFloat(),
                    strokeColor = o.optInt("strokeColor", Color.BLACK),
                    shadowRadius = o.optDouble("shadowRadius", 0.0).toFloat(),
                    shadowDx = o.optDouble("shadowDx", 4.0).toFloat(),
                    shadowDy = o.optDouble("shadowDy", 4.0).toFloat(),
                    shadowColor = o.optInt("shadowColor", Color.argb(180, 0, 0, 0)),
                    curveStrength = o.optDouble("curveStrength", 0.0).toFloat(),
                    letterSpacing = o.optDouble("letterSpacing", 0.0).toFloat(),
                    lineSpacingMultiplier = o.optDouble("lineSpacingMultiplier", 1.15).toFloat(),
                    bgEnabled = o.optBoolean("bgEnabled", false),
                    bgColor = o.optInt("bgColor", Color.argb(200, 16, 185, 129)),
                    bgPaddingH = o.optDouble("bgPaddingH", 28.0).toFloat(),
                    bgPaddingV = o.optDouble("bgPaddingV", 16.0).toFloat(),
                    bgCornerRadius = o.optDouble("bgCornerRadius", 18.0).toFloat()
                )
            )
        }
        out
    }.getOrDefault(emptyList())

    fun saveStyle(context: Context, name: String, layer: TextLayer): SavedTextStyle {
        val current = listStyles(context).toMutableList()
        val entry = SavedTextStyle(
            id = UUID.randomUUID().toString(),
            name = name.trim().ifEmpty { "My Style ${current.size + 1}" },
            color = layer.color,
            gradientColors = layer.gradientColors?.clone(),
            gradientAngle = layer.gradientAngle,
            fontPath = layer.fontPath,
            builtInFontKey = layer.builtInFontKey,
            isBold = layer.isBold,
            isItalic = layer.isItalic,
            isUnderline = layer.isUnderline,
            isStrikethrough = layer.isStrikethrough,
            strokeWidth = layer.strokeWidth,
            strokeColor = layer.strokeColor,
            shadowRadius = layer.shadowRadius,
            shadowDx = layer.shadowDx,
            shadowDy = layer.shadowDy,
            shadowColor = layer.shadowColor,
            curveStrength = layer.curveStrength,
            letterSpacing = layer.letterSpacing,
            lineSpacingMultiplier = layer.lineSpacingMultiplier,
            bgEnabled = layer.bgEnabled,
            bgColor = layer.bgColor,
            bgPaddingH = layer.bgPaddingH,
            bgPaddingV = layer.bgPaddingV,
            bgCornerRadius = layer.bgCornerRadius
        )
        current.add(0, entry)
        writeAll(context, current)
        return entry
    }

    fun deleteStyle(context: Context, id: String) {
        val remaining = listStyles(context).filterNot { it.id == id }
        writeAll(context, remaining)
    }

    private fun writeAll(context: Context, styles: List<SavedTextStyle>) {
        val arr = JSONArray()
        styles.forEach { s ->
            val o = JSONObject().apply {
                put("id", s.id)
                put("name", s.name)
                put("color", s.color)
                s.gradientColors?.let { g ->
                    val ga = JSONArray()
                    g.forEach { ga.put(it) }
                    put("gradientColors", ga)
                }
                put("gradientAngle", s.gradientAngle.toDouble())
                s.fontPath?.let { put("fontPath", it) }
                put("builtInFontKey", s.builtInFontKey)
                put("isBold", s.isBold)
                put("isItalic", s.isItalic)
                put("isUnderline", s.isUnderline)
                put("isStrikethrough", s.isStrikethrough)
                put("strokeWidth", s.strokeWidth.toDouble())
                put("strokeColor", s.strokeColor)
                put("shadowRadius", s.shadowRadius.toDouble())
                put("shadowDx", s.shadowDx.toDouble())
                put("shadowDy", s.shadowDy.toDouble())
                put("shadowColor", s.shadowColor)
                put("curveStrength", s.curveStrength.toDouble())
                put("letterSpacing", s.letterSpacing.toDouble())
                put("lineSpacingMultiplier", s.lineSpacingMultiplier.toDouble())
                put("bgEnabled", s.bgEnabled)
                put("bgColor", s.bgColor)
                put("bgPaddingH", s.bgPaddingH.toDouble())
                put("bgPaddingV", s.bgPaddingV.toDouble())
                put("bgCornerRadius", s.bgCornerRadius.toDouble())
            }
            arr.put(o)
        }
        File(context.filesDir, FILE_NAME).writeText(arr.toString(2), Charsets.UTF_8)
    }
}
