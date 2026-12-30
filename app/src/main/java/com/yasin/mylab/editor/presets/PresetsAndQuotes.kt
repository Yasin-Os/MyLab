package com.yasin.mylab.editor.presets

import android.graphics.Color
import com.yasin.mylab.editor.model.BackgroundConfig
import com.yasin.mylab.editor.model.BackgroundMode
import com.yasin.mylab.editor.model.PainterProject
import com.yasin.mylab.editor.model.ShapeLayer
import com.yasin.mylab.editor.model.ShapeType
import com.yasin.mylab.editor.model.StickerLayer
import com.yasin.mylab.editor.model.TextLayer
import java.util.UUID

object PresetsAndQuotes {

    data class TextStylePreset(
        val id: String,
        val title: String,
        val applyTo: (TextLayer) -> Unit
    )

    data class TemplatePreset(
        val id: String,
        val title: String,
        val builder: () -> PainterProject
    )

    val textStylePresets: List<TextStylePreset> = listOf(
        TextStylePreset("emerald_gold", "এমারেল্ড গোল্ড") { t ->
            t.gradientColors = intArrayOf(Color.parseColor("#10B981"), Color.parseColor("#F59E0B"))
            t.strokeWidth = 3f
            t.strokeColor = Color.parseColor("#071510")
            t.shadowRadius = 12f
            t.shadowDx = 4f
            t.shadowDy = 6f
            t.bgEnabled = false
            t.presetId = "emerald_gold"
        },
        TextStylePreset("gold_royal", "রাজকীয় সোনা") { t ->
            t.gradientColors = intArrayOf(Color.parseColor("#FDE68A"), Color.parseColor("#D97706"))
            t.strokeWidth = 4f
            t.strokeColor = Color.parseColor("#451A03")
            t.shadowRadius = 16f
            t.bgEnabled = false
            t.presetId = "gold_royal"
        },
        TextStylePreset("neon_mint", "নিয়ন মিন্ট") { t ->
            t.gradientColors = null
            t.color = Color.parseColor("#6EE7B7")
            t.strokeWidth = 2f
            t.strokeColor = Color.parseColor("#064E3B")
            t.shadowRadius = 24f
            t.shadowDx = 0f
            t.shadowDy = 0f
            t.shadowColor = Color.parseColor("#10B981")
            t.bgEnabled = false
            t.presetId = "neon_mint"
        },
        TextStylePreset("box_badge", "বক্স ব্যাজ") { t ->
            t.gradientColors = null
            t.color = Color.WHITE
            t.strokeWidth = 0f
            t.shadowRadius = 0f
            t.bgEnabled = true
            t.bgColor = Color.argb(230, 6, 78, 59)
            t.bgPaddingH = 36f
            t.bgPaddingV = 20f
            t.bgCornerRadius = 24f
            t.presetId = "box_badge"
        },
        TextStylePreset("curve_banner", "বাঁকা ব্যানার") { t ->
            t.gradientColors = intArrayOf(Color.WHITE, Color.parseColor("#A7F3D0"))
            t.strokeWidth = 3f
            t.strokeColor = Color.parseColor("#065F46")
            t.curveStrength = 45f
            t.shadowRadius = 8f
            t.presetId = "curve_banner"
        }
    )

    val stickers: List<String> = listOf(
        "⭐", "✨", "🌙", "🕌", "💚", "💛", "🔥", "🎨", "🖌️", "📸",
        "❤️", "🌿", "🌸", "👑", "💎", "⚡", "🎯", "📌", "✅", "🎉"
    )

    val quotes: List<String> = listOf(
        "“সাফল্য তাদেরই, যারা ধৈর্য ধরে চেষ্টা চালিয়ে যায়।”",
        "“আজকের ছোট পদক্ষেপই আগামীর বড় অর্জন।”",
        "“নিজের উপর বিশ্বাস রাখো, পথ নিজেই তৈরি হবে।”",
        "“সময়ই সবচেয়ে মূল্যবান সম্পদ।”",
        "“কষ্টের পরেই স্বস্তি আসে।”",
        "“সৃজনশীলতাই তোমার পরিচয়।”"
    )

    val templates: List<TemplatePreset> = listOf(
        TemplatePreset("islamic_post", "ইসলামিক পোস্ট (১:১)") {
            val p = PainterProject(
                width = 1080, height = 1080,
                background = BackgroundConfig(
                    mode = BackgroundMode.GRADIENT,
                    gradientColors = intArrayOf(Color.parseColor("#064E3B"), Color.parseColor("#022C22")),
                    gradientAngle = 135f
                )
            )
            p.layers.add(
                StickerLayer(
                    id = UUID.randomUUID().toString(), name = "চাঁদ",
                    symbol = "🌙", size = 170f, x = 540f, y = 260f
                )
            )
            p.layers.add(
                TextLayer(
                    id = UUID.randomUUID().toString(), name = "শিরোনাম",
                    text = "আলহামদুলিল্লাহ", textSize = 96f, x = 540f, y = 520f,
                    gradientColors = intArrayOf(Color.parseColor("#FDE68A"), Color.parseColor("#F59E0B")),
                    strokeWidth = 3f, strokeColor = Color.parseColor("#022C22"), shadowRadius = 14f
                )
            )
            p.layers.add(
                TextLayer(
                    id = UUID.randomUUID().toString(), name = "সাবটাইটেল",
                    text = "সব প্রশংসা আল্লাহর জন্য", textSize = 44f, x = 540f, y = 660f,
                    color = Color.parseColor("#D1FAE5")
                )
            )
            p
        },
        TemplatePreset("quote_card", "উক্তি কার্ড (৪:৫)") {
            val p = PainterProject(
                width = 1080, height = 1350,
                background = BackgroundConfig(
                    mode = BackgroundMode.GRADIENT,
                    gradientColors = intArrayOf(Color.parseColor("#111827"), Color.parseColor("#0F2922")),
                    gradientAngle = 90f
                )
            )
            p.layers.add(
                ShapeLayer(
                    id = UUID.randomUUID().toString(), name = "কার্ড",
                    shapeType = ShapeType.ROUNDED_RECT, width = 880f, height = 760f,
                    x = 540f, y = 675f, fillColor = Color.argb(160, 16, 36, 30),
                    strokeWidth = 3f, strokeColor = Color.parseColor("#F59E0B"), cornerRadius = 48f
                )
            )
            p.layers.add(
                TextLayer(
                    id = UUID.randomUUID().toString(), name = "উক্তি",
                    text = "“নিজের উপর\nবিশ্বাস রাখো”", textSize = 82f, x = 540f, y = 640f,
                    color = Color.WHITE, shadowRadius = 10f
                )
            )
            p.layers.add(
                TextLayer(
                    id = UUID.randomUUID().toString(), name = "স্বাক্ষর",
                    text = "— MyLab", textSize = 38f, x = 540f, y = 900f,
                    color = Color.parseColor("#F59E0B")
                )
            )
            p
        },
        TemplatePreset("sale_banner", "অফার ব্যানার (১৬:৯)") {
            val p = PainterProject(
                width = 1280, height = 720,
                background = BackgroundConfig(
                    mode = BackgroundMode.GRADIENT,
                    gradientColors = intArrayOf(Color.parseColor("#7C2D12"), Color.parseColor("#111827")),
                    gradientAngle = 0f
                )
            )
            p.layers.add(
                ShapeLayer(
                    id = UUID.randomUUID().toString(), name = "ব্যাজ",
                    shapeType = ShapeType.BADGE, width = 420f, height = 140f,
                    x = 300f, y = 220f,
                    gradientColors = intArrayOf(Color.parseColor("#F59E0B"), Color.parseColor("#EF4444"))
                )
            )
            p.layers.add(
                TextLayer(
                    id = UUID.randomUUID().toString(), name = "অফার",
                    text = "৫০% ছাড়!", textSize = 72f, x = 300f, y = 220f, color = Color.WHITE
                )
            )
            p.layers.add(
                TextLayer(
                    id = UUID.randomUUID().toString(), name = "শিরোনাম",
                    text = "বিশেষ অফার\nআজই কিনুন", textSize = 88f, x = 800f, y = 380f,
                    color = Color.WHITE, shadowRadius = 12f
                )
            )
            p
        }
    )
}
