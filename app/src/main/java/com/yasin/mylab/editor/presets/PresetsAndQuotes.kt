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

    data class CanvasPreset(
        val label: String,
        val subtitle: String,
        val width: Int,
        val height: Int
    )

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

    val canvasPresets: List<CanvasPreset> = listOf(
        CanvasPreset("1:1", "Square", 1080, 1080),
        CanvasPreset("16:9", "YouTube / HD", 1280, 720),
        CanvasPreset("3:2", "Classic Photo", 1200, 800),
        CanvasPreset("3:4", "Portrait", 900, 1200),
        CanvasPreset("4:3", "Standard", 1200, 900),
        CanvasPreset("4:5", "Social Post", 1080, 1350),
        CanvasPreset("9:16", "Story / Reel", 1080, 1920),
        CanvasPreset("YT Banner", "2560×1440", 2560, 1440),
        CanvasPreset("FB Cover", "1640×624", 1640, 624),
        CanvasPreset("A4 Print", "1240×1754", 1240, 1754),
        CanvasPreset("Biz Card", "1050×600", 1050, 600)
    )

    val textStylePresets: List<TextStylePreset> = listOf(
        TextStylePreset("emerald_gold", "Emerald Gold") { t ->
            t.gradientColors = intArrayOf(Color.parseColor("#10B981"), Color.parseColor("#F59E0B"))
            t.strokeWidth = 3f
            t.strokeColor = Color.parseColor("#071510")
            t.shadowRadius = 12f
            t.shadowDx = 4f
            t.shadowDy = 6f
            t.shadowColor = Color.argb(180, 0, 0, 0)
            t.bgEnabled = false
            t.curveStrength = 0f
            t.presetId = "emerald_gold"
        },
        TextStylePreset("gold_royal", "Royal Gold") { t ->
            t.gradientColors = intArrayOf(Color.parseColor("#FDE68A"), Color.parseColor("#D97706"))
            t.strokeWidth = 4f
            t.strokeColor = Color.parseColor("#451A03")
            t.shadowRadius = 16f
            t.shadowDx = 4f
            t.shadowDy = 6f
            t.shadowColor = Color.argb(190, 0, 0, 0)
            t.bgEnabled = false
            t.curveStrength = 0f
            t.presetId = "gold_royal"
        },
        TextStylePreset("neon_mint", "Neon Mint") { t ->
            t.gradientColors = null
            t.color = Color.parseColor("#6EE7B7")
            t.strokeWidth = 2f
            t.strokeColor = Color.parseColor("#064E3B")
            t.shadowRadius = 24f
            t.shadowDx = 0f
            t.shadowDy = 0f
            t.shadowColor = Color.parseColor("#10B981")
            t.bgEnabled = false
            t.curveStrength = 0f
            t.presetId = "neon_mint"
        },
        TextStylePreset("neon_pink", "Neon Cyber") { t ->
            t.gradientColors = intArrayOf(Color.parseColor("#F472B6"), Color.parseColor("#60A5FA"))
            t.strokeWidth = 2f
            t.strokeColor = Color.parseColor("#1E1B4B")
            t.shadowRadius = 22f
            t.shadowDx = 0f
            t.shadowDy = 0f
            t.shadowColor = Color.parseColor("#EC4899")
            t.bgEnabled = false
            t.curveStrength = 0f
            t.presetId = "neon_pink"
        },
        TextStylePreset("box_badge", "Box Badge") { t ->
            t.gradientColors = null
            t.color = Color.WHITE
            t.strokeWidth = 0f
            t.shadowRadius = 0f
            t.bgEnabled = true
            t.bgColor = Color.argb(230, 6, 78, 59)
            t.bgPaddingH = 36f
            t.bgPaddingV = 20f
            t.bgCornerRadius = 24f
            t.curveStrength = 0f
            t.presetId = "box_badge"
        },
        TextStylePreset("bold_poster", "Bold Poster") { t ->
            t.gradientColors = null
            t.color = Color.parseColor("#FEF08A")
            t.strokeWidth = 8f
            t.strokeColor = Color.BLACK
            t.shadowRadius = 10f
            t.shadowDx = 8f
            t.shadowDy = 8f
            t.shadowColor = Color.argb(220, 0, 0, 0)
            t.bgEnabled = false
            t.curveStrength = 0f
            t.presetId = "bold_poster"
        },
        TextStylePreset("curve_banner", "Curved Banner") { t ->
            t.gradientColors = intArrayOf(Color.WHITE, Color.parseColor("#A7F3D0"))
            t.strokeWidth = 3f
            t.strokeColor = Color.parseColor("#065F46")
            t.curveStrength = 45f
            t.shadowRadius = 8f
            t.shadowColor = Color.argb(170, 0, 0, 0)
            t.bgEnabled = false
            t.presetId = "curve_banner"
        },
        TextStylePreset("clean_minimal", "Clean Minimal") { t ->
            t.gradientColors = null
            t.color = Color.WHITE
            t.strokeWidth = 0f
            t.shadowRadius = 4f
            t.shadowDx = 2f
            t.shadowDy = 2f
            t.shadowColor = Color.argb(120, 0, 0, 0)
            t.bgEnabled = false
            t.curveStrength = 0f
            t.presetId = "clean_minimal"
        }
    )

    data class StickerCategory(
        val name: String,
        val icon: String,
        val items: List<String>
    )

    val stickerCategories: List<StickerCategory> = listOf(
        StickerCategory(
            "Popular", "⭐",
            listOf("⭐", "✨", "🔥", "💎", "👑", "⚡", "🎯", "🎉", "✅", "📌", "🏆", "🚀", "💡", "💥", "🌟", "💯")
        ),
        StickerCategory(
            "Festive", "🌙",
            listOf("🌙", "🕌", "☪️", "🪔", "🏮", "🎆", "🎇", "🎁", "🎈", "🎊", "🎂", "🕯️", "☪", "📿", "🤲", "✨")
        ),
        StickerCategory(
            "Badges", "🏅",
            listOf("🏅", "🎖️", "🥇", "🥈", "🥉", "🏷️", "🔖", "🎗️", "🎫", "🎟️", "🛡️", "🔰", "⚜️", "♻️", "🆕", "🆓")
        ),
        StickerCategory(
            "Arrows", "➡️",
            listOf("➡️", "⬅️", "⬆️", "⬇️", "↗️", "↘️", "↙️", "↖️", "↔️", "↕️", "🔄", "↪️", "↩️", "⏩", "⏪", "🔺")
        ),
        StickerCategory(
            "Hearts", "❤️",
            listOf("❤️", "🧡", "💛", "💚", "💙", "💜", "🖤", "🤍", "💖", "💝", "💘", "💓", "💞", "💕", "❣️", "🫶")
        ),
        StickerCategory(
            "Nature", "🌿",
            listOf("🌿", "🌸", "🌺", "🌻", "🌹", "🌷", "🍀", "🍁", "🍂", "🌴", "🌲", "☀️", "🌈", "☁️", "❄️", "🌊")
        ),
        StickerCategory(
            "Creative", "🎨",
            listOf("🎨", "🖌️", "✏️", "✒️", "📸", "🎬", "🎧", "🎵", "🎸", "📱", "💻", "🖥️", "📊", "📈", "📣", "🔔")
        ),
        StickerCategory(
            "Symbols", "✦",
            listOf("✦", "✧", "❖", "◈", "◆", "◇", "●", "○", "▲", "△", "★", "☆", "✚", "✖", "∞", "§")
        )
    )

    val stickers: List<String> = stickerCategories.flatMap { it.items }

    val quotes: List<String> = listOf(
        "\"Success belongs to those who keep going with patience.\"",
        "\"Small steps today build great achievements tomorrow.\"",
        "\"Believe in yourself and the path will appear.\"",
        "\"Time is the most valuable asset you own.\"",
        "\"After every hardship comes ease.\"",
        "\"Creativity is intelligence having fun.\"",
        "\"Design is thinking made visual.\"",
        "\"Stay focused, stay humble, work hard.\""
    )

    val templates: List<TemplatePreset> = listOf(
        TemplatePreset("greeting_card", "Greeting Card (1:1)") {
            val p = PainterProject(
                projectName = "Greeting Card",
                width = 1080, height = 1080,
                background = BackgroundConfig(
                    mode = BackgroundMode.GRADIENT,
                    gradientColors = intArrayOf(Color.parseColor("#064E3B"), Color.parseColor("#022C22")),
                    gradientAngle = 135f
                )
            )
            p.layers.add(
                StickerLayer(
                    id = UUID.randomUUID().toString(), name = "Moon",
                    symbol = "🌙", size = 170f, x = 540f, y = 260f
                )
            )
            p.layers.add(
                TextLayer(
                    id = UUID.randomUUID().toString(), name = "Headline",
                    text = "Alhamdulillah", textSize = 96f, x = 540f, y = 520f,
                    gradientColors = intArrayOf(Color.parseColor("#FDE68A"), Color.parseColor("#F59E0B")),
                    strokeWidth = 3f, strokeColor = Color.parseColor("#022C22"), shadowRadius = 14f
                )
            )
            p.layers.add(
                TextLayer(
                    id = UUID.randomUUID().toString(), name = "Subtitle",
                    text = "Gratitude turns what we have into enough", textSize = 40f, x = 540f, y = 660f,
                    color = Color.parseColor("#D1FAE5")
                )
            )
            p
        },
        TemplatePreset("quote_card", "Quote Card (4:5)") {
            val p = PainterProject(
                projectName = "Quote Card",
                width = 1080, height = 1350,
                background = BackgroundConfig(
                    mode = BackgroundMode.GRADIENT,
                    gradientColors = intArrayOf(Color.parseColor("#111827"), Color.parseColor("#0F2922")),
                    gradientAngle = 90f
                )
            )
            p.layers.add(
                ShapeLayer(
                    id = UUID.randomUUID().toString(), name = "Card Frame",
                    shapeType = ShapeType.ROUNDED_RECT, width = 880f, height = 760f,
                    x = 540f, y = 675f, fillColor = Color.argb(160, 16, 36, 30),
                    strokeWidth = 3f, strokeColor = Color.parseColor("#F59E0B"), cornerRadius = 48f
                )
            )
            p.layers.add(
                TextLayer(
                    id = UUID.randomUUID().toString(), name = "Quote",
                    text = "\"Believe in\nYourself\"", textSize = 84f, x = 540f, y = 640f,
                    color = Color.WHITE, shadowRadius = 10f
                )
            )
            p.layers.add(
                TextLayer(
                    id = UUID.randomUUID().toString(), name = "Author",
                    text = "— MyLab Studio", textSize = 38f, x = 540f, y = 900f,
                    color = Color.parseColor("#F59E0B")
                )
            )
            p
        },
        TemplatePreset("sale_banner", "Promo Banner (16:9)") {
            val p = PainterProject(
                projectName = "Promo Banner",
                width = 1280, height = 720,
                background = BackgroundConfig(
                    mode = BackgroundMode.GRADIENT,
                    gradientColors = intArrayOf(Color.parseColor("#7C2D12"), Color.parseColor("#111827")),
                    gradientAngle = 0f
                )
            )
            p.layers.add(
                ShapeLayer(
                    id = UUID.randomUUID().toString(), name = "Badge",
                    shapeType = ShapeType.BADGE, width = 420f, height = 140f,
                    x = 300f, y = 220f,
                    gradientColors = intArrayOf(Color.parseColor("#F59E0B"), Color.parseColor("#EF4444"))
                )
            )
            p.layers.add(
                TextLayer(
                    id = UUID.randomUUID().toString(), name = "Discount",
                    text = "50% OFF!", textSize = 68f, x = 300f, y = 220f, color = Color.WHITE
                )
            )
            p.layers.add(
                TextLayer(
                    id = UUID.randomUUID().toString(), name = "Headline",
                    text = "SPECIAL OFFER\nSHOP NOW", textSize = 84f, x = 820f, y = 380f,
                    color = Color.WHITE, shadowRadius = 12f
                )
            )
            p
        },
        TemplatePreset("youtube_thumb", "Thumbnail (16:9)") {
            val p = PainterProject(
                projectName = "Thumbnail",
                width = 1280, height = 720,
                background = BackgroundConfig(
                    mode = BackgroundMode.GRADIENT,
                    gradientColors = intArrayOf(Color.parseColor("#0F172A"), Color.parseColor("#1E3A8A")),
                    gradientAngle = 45f
                )
            )
            p.layers.add(
                ShapeLayer(
                    id = UUID.randomUUID().toString(), name = "Accent Bar",
                    shapeType = ShapeType.ROUNDED_RECT, width = 620f, height = 130f,
                    x = 640f, y = 510f, fillColor = Color.parseColor("#F59E0B"), cornerRadius = 24f
                )
            )
            p.layers.add(
                TextLayer(
                    id = UUID.randomUUID().toString(), name = "Main Title",
                    text = "PRO DESIGN", textSize = 112f, x = 640f, y = 290f,
                    color = Color.WHITE, strokeWidth = 6f, strokeColor = Color.BLACK, shadowRadius = 14f
                )
            )
            p.layers.add(
                TextLayer(
                    id = UUID.randomUUID().toString(), name = "CTA",
                    text = "WATCH FULL GUIDE", textSize = 52f, x = 640f, y = 510f,
                    color = Color.BLACK
                )
            )
            p
        }
    )
}
