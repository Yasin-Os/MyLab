package com.yasin.mylab.editor

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.yasin.mylab.R
import com.yasin.mylab.editor.canvas.PainterCanvasView
import com.yasin.mylab.editor.model.BackgroundConfig
import com.yasin.mylab.editor.model.BackgroundMode
import com.yasin.mylab.editor.model.CanvasFilterConfig
import com.yasin.mylab.editor.model.DrawLayer
import com.yasin.mylab.editor.model.ImageLayer
import com.yasin.mylab.editor.model.PainterLayer
import com.yasin.mylab.editor.model.PainterProject
import com.yasin.mylab.editor.model.ShapeLayer
import com.yasin.mylab.editor.model.ShapeType
import com.yasin.mylab.editor.model.StickerLayer
import com.yasin.mylab.editor.model.TextLayer
import com.yasin.mylab.editor.presets.PresetsAndQuotes
import com.yasin.mylab.editor.storage.ProjectStorage
import com.yasin.mylab.editor.undo.UndoRedoManager
import java.io.File
import java.util.UUID

class EditorActivity : AppCompatActivity() {

    private enum class ToolType(val label: String, val icon: String) {
        TEXT("টেক্সট", "T"),
        IMAGE("ছবি", "🖼"),
        STICKER("স্টিকার", "✨"),
        SHAPE("শেপ", "⬟"),
        DRAW("আঁকা", "✎"),
        BACKGROUND("ব্যাকগ্রাউন্ড", "◧"),
        EFFECTS("ইফেক্ট", "✦"),
        LAYERS("লেয়ার", "☰")
    }

    private lateinit var canvasView: PainterCanvasView
    private lateinit var optionsPanelContainer: LinearLayout
    private lateinit var optionsContent: LinearLayout
    private lateinit var optionsTitle: TextView
    private lateinit var toolBarContainer: LinearLayout
    private lateinit var btnUndo: ImageButton
    private lateinit var btnRedo: ImageButton

    private val undoManager = UndoRedoManager()
    private var activeTool: ToolType? = null
    private var activeTextSubTab = 0 // 0=প্রধান, 1=রঙ, 2=স্ট্রোক/শ্যাডো, 3=বাঁকা/স্পেস, 4=বক্স/প্রিসেট

    // Palette
    private val colorBgDark by lazy { ContextCompat.getColor(this, R.color.mp_bg_dark) }
    private val colorSurface by lazy { ContextCompat.getColor(this, R.color.mp_surface) }
    private val colorSurfaceAlt by lazy { ContextCompat.getColor(this, R.color.mp_surface_elevated) }
    private val colorEmerald by lazy { ContextCompat.getColor(this, R.color.mp_emerald) }
    private val colorGold by lazy { ContextCompat.getColor(this, R.color.mp_gold) }
    private val colorTextPrimary by lazy { ContextCompat.getColor(this, R.color.mp_text_primary) }
    private val colorTextSecondary by lazy { ContextCompat.getColor(this, R.color.mp_text_secondary) }

    // Activity Result Launchers
    private val pickImageLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri ?: return@registerForActivityResult
        importImageAsLayer(uri)
    }

    private val pickBgImageLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri ?: return@registerForActivityResult
        importBackgroundImage(uri)
    }

    private val importFontLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@registerForActivityResult
        importCustomFont(uri)
    }

    private val openProjectLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@registerForActivityResult
        loadProjectFromUri(uri)
    }

    private val saveProjectLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        uri ?: return@registerForActivityResult
        val ok = ProjectStorage.saveProjectToUri(this, uri, canvasView.project)
        toast(if (ok) "প্রজেক্ট JSON সেভ হয়েছে" else "প্রজেক্ট সেভ ব্যর্থ হয়েছে")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_mp_editor)

        canvasView = findViewById(R.id.mp_canvas_view)
        optionsPanelContainer = findViewById(R.id.mp_options_panel)
        optionsContent = findViewById(R.id.mp_options_content)
        optionsTitle = findViewById(R.id.mp_options_title)
        toolBarContainer = findViewById(R.id.mp_tool_bar)
        btnUndo = findViewById(R.id.mp_btn_undo)
        btnRedo = findViewById(R.id.mp_btn_redo)

        setupTopBar()
        setupBottomToolBar()
        setupCanvasCallbacks()
        initStarterProject()
    }

    private fun setupTopBar() {
        findViewById<ImageButton>(R.id.mp_btn_menu).setOnClickListener { showMainMenu() }
        btnUndo.setOnClickListener {
            undoManager.undo(canvasView.project)?.let { restored ->
                canvasView.project = restored
                canvasView.selectedLayerId = restored.layers.lastOrNull()?.id
                refreshUndoRedoButtons()
                refreshActiveToolPanel()
            }
        }
        btnRedo.setOnClickListener {
            undoManager.redo(canvasView.project)?.let { restored ->
                canvasView.project = restored
                canvasView.selectedLayerId = restored.layers.lastOrNull()?.id
                refreshUndoRedoButtons()
                refreshActiveToolPanel()
            }
        }
        findViewById<TextView>(R.id.mp_btn_save).setOnClickListener { showSaveDialog() }
        findViewById<ImageButton>(R.id.mp_btn_close_panel).setOnClickListener {
            closeOptionsPanel()
        }
    }

    private fun setupCanvasCallbacks() {
        canvasView.onSelectionChanged = { layer ->
            if (activeTool == ToolType.TEXT || activeTool == ToolType.SHAPE || activeTool == ToolType.LAYERS) {
                refreshActiveToolPanel()
            }
            if (layer is TextLayer && activeTool == null) {
                // Keep canvas unobstructed until user taps tool
            }
        }
        canvasView.onProjectModified = { pushUndo ->
            if (pushUndo) {
                undoManager.pushSnapshot(canvasView.project)
                refreshUndoRedoButtons()
            }
        }
        canvasView.onTextDoubleTap = { textLayer ->
            showEditTextDialog(textLayer)
        }
    }

    private fun initStarterProject() {
        val project = PainterProject(
            width = 1080,
            height = 1080,
            background = BackgroundConfig(
                mode = BackgroundMode.GRADIENT,
                gradientColors = intArrayOf(Color.parseColor("#0F2922"), Color.parseColor("#0A1210")),
                gradientAngle = 135f
            )
        )
        project.layers.add(
            TextLayer(
                id = UUID.randomUUID().toString(),
                name = "শিরোনাম",
                text = "আমার পেইন্টার",
                textSize = 92f,
                x = 540f,
                y = 510f,
                gradientColors = intArrayOf(Color.parseColor("#10B981"), Color.parseColor("#F59E0B")),
                strokeWidth = 3f,
                strokeColor = Color.parseColor("#071510"),
                shadowRadius = 10f
            )
        )
        canvasView.project = project
        canvasView.selectedLayerId = project.layers.first().id
        undoManager.reset(project)
        refreshUndoRedoButtons()
    }

    private fun setupBottomToolBar() {
        toolBarContainer.removeAllViews()
        ToolType.values().forEach { tool ->
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(4), dp(8), dp(4))
                layoutParams = LinearLayout.LayoutParams(dp(72), ViewGroup.LayoutParams.WRAP_CONTENT)
                tag = tool
                setOnClickListener { onToolClicked(tool) }
            }

            val circle = TextView(this).apply {
                text = tool.icon
                textSize = 17f
                gravity = Gravity.CENTER
                setTextColor(colorGold)
                layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
                background = circleDrawable(colorSurfaceAlt, colorEmerald, 1)
                tag = "circle"
            }

            val label = TextView(this).apply {
                text = tool.label
                textSize = 10.5f
                gravity = Gravity.CENTER
                setTextColor(colorTextSecondary)
                setPadding(0, dp(4), 0, 0)
                maxLines = 1
                tag = "label"
            }

            item.addView(circle)
            item.addView(label)
            toolBarContainer.addView(item)
        }
        updateToolBarHighlights()
    }

    private fun onToolClicked(tool: ToolType) {
        if (activeTool == tool) {
            closeOptionsPanel()
            return
        }
        activeTool = tool
        canvasView.isDrawMode = (tool == ToolType.DRAW)
        canvasView.invalidate()
        updateToolBarHighlights()
        optionsPanelContainer.visibility = View.VISIBLE
        refreshActiveToolPanel()
    }

    private fun closeOptionsPanel() {
        activeTool = null
        canvasView.isDrawMode = false
        optionsPanelContainer.visibility = View.GONE
        updateToolBarHighlights()
        canvasView.invalidate()
    }

    private fun updateToolBarHighlights() {
        for (i in 0 until toolBarContainer.childCount) {
            val item = toolBarContainer.getChildAt(i) as LinearLayout
            val tool = item.tag as ToolType
            val isSelected = (tool == activeTool)
            val circle = item.findViewWithTag<TextView>("circle")
            val label = item.findViewWithTag<TextView>("label")

            if (isSelected) {
                circle.background = circleDrawable(colorEmerald, colorGold, 2)
                circle.setTextColor(Color.BLACK)
                label.setTextColor(colorGold)
            } else {
                circle.background = circleDrawable(colorSurfaceAlt, Color.parseColor("#2A3B34"), 1)
                circle.setTextColor(colorGold)
                label.setTextColor(colorTextSecondary)
            }
        }
    }

    private fun refreshActiveToolPanel() {
        val tool = activeTool ?: return
        optionsTitle.text = tool.label
        optionsContent.removeAllViews()

        when (tool) {
            ToolType.TEXT -> buildTextOptionsPanel()
            ToolType.IMAGE -> buildImageOptionsPanel()
            ToolType.STICKER -> buildStickerOptionsPanel()
            ToolType.SHAPE -> buildShapeOptionsPanel()
            ToolType.DRAW -> buildDrawOptionsPanel()
            ToolType.BACKGROUND -> buildBackgroundOptionsPanel()
            ToolType.EFFECTS -> buildEffectsOptionsPanel()
            ToolType.LAYERS -> buildLayersOptionsPanel()
        }
    }

    // ==================== 1. TEXT OPTIONS ====================
    private fun buildTextOptionsPanel() {
        val textLayer = canvasView.getSelectedLayer() as? TextLayer

        // Action row: Add, Edit, Quotes
        val topRow = horizontalRow().apply {
            addView(pillButton("+ নতুন টেক্সট", colorEmerald, Color.BLACK) { addNewTextLayer("নতুন টেক্সট") })
            if (textLayer != null) {
                addView(pillButton("সম্পাদনা", colorSurfaceAlt, colorGold) { showEditTextDialog(textLayer) })
            }
            addView(pillButton("উক্তি যোগ", colorSurfaceAlt, colorTextPrimary) { showQuotesDialog() })
        }
        optionsContent.addView(wrapHScroll(topRow))

        if (textLayer == null) {
            optionsContent.addView(infoText("সম্পাদনার জন্য একটি টেক্সট লেয়ার নির্বাচন করুন বা '+ নতুন টেক্সট' চাপুন।"))
            return
        }

        // Sub-tabs
        val tabs = listOf("ফন্ট ও আকার", "রঙ/গ্রেডিয়েন্ট", "স্ট্রোক ও শ্যাডো", "বাঁকা ও স্পেস", "বক্স ও প্রিসেট")
        val tabRow = horizontalRow()
        tabs.forEachIndexed { idx, title ->
            val selected = idx == activeTextSubTab
            tabRow.addView(
                pillButton(title, if (selected) colorGold else colorSurfaceAlt, if (selected) Color.BLACK else colorTextPrimary) {
                    activeTextSubTab = idx
                    refreshActiveToolPanel()
                }
            )
        }
        optionsContent.addView(wrapHScroll(tabRow))

        when (activeTextSubTab) {
            0 -> { // Font & Size & Align
                val fontRow = horizontalRow().apply {
                    addView(pillButton("ফন্ট ইমপোর্ট (.ttf)", colorEmerald, Color.BLACK) {
                        importFontLauncher.launch(arrayOf("font/ttf", "font/otf", "application/x-font-ttf", "application/octet-stream", "*/*"))
                    })
                    listOf("sans" to "স্যান্স", "serif" to "সেরিফ", "mono" to "মনো").forEach { (key, name) ->
                        val active = textLayer.fontPath == null && textLayer.builtInFontKey == key
                        addView(pillButton(name, if (active) colorGold else colorSurfaceAlt, if (active) Color.BLACK else colorTextPrimary) {
                            mutateText(textLayer) { fontPath = null; builtInFontKey = key }
                            refreshActiveToolPanel()
                        })
                    }
                    // Show previously imported fonts
                    getImportedFonts().forEach { fontFile ->
                        val active = textLayer.fontPath == fontFile.absolutePath
                        addView(pillButton(fontFile.nameWithoutExtension, if (active) colorGold else colorSurfaceAlt, if (active) Color.BLACK else colorTextPrimary) {
                            mutateText(textLayer) { fontPath = fontFile.absolutePath }
                            refreshActiveToolPanel()
                        })
                    }
                }
                optionsContent.addView(wrapHScroll(fontRow))

                optionsContent.addView(sliderRow("ফন্ট সাইজ", textLayer.textSize.toInt(), 20, 220) { v ->
                    mutateText(textLayer, pushUndo = false) { textSize = v.toFloat() }
                })

                val styleRow = horizontalRow().apply {
                    addView(pillButton("B (বোল্ড)", if (textLayer.isBold) colorGold else colorSurfaceAlt, if (textLayer.isBold) Color.BLACK else colorTextPrimary) {
                        mutateText(textLayer) { isBold = !isBold }; refreshActiveToolPanel()
                    })
                    addView(pillButton("I (ইটালিক)", if (textLayer.isItalic) colorGold else colorSurfaceAlt, if (textLayer.isItalic) Color.BLACK else colorTextPrimary) {
                        mutateText(textLayer) { isItalic = !isItalic }; refreshActiveToolPanel()
                    })
                    addView(pillButton("বাম", if (textLayer.align == Paint.Align.LEFT) colorEmerald else colorSurfaceAlt, colorTextPrimary) {
                        mutateText(textLayer) { align = Paint.Align.LEFT }; refreshActiveToolPanel()
                    })
                    addView(pillButton("মাঝে", if (textLayer.align == Paint.Align.CENTER) colorEmerald else colorSurfaceAlt, colorTextPrimary) {
                        mutateText(textLayer) { align = Paint.Align.CENTER }; refreshActiveToolPanel()
                    })
                    addView(pillButton("ডান", if (textLayer.align == Paint.Align.RIGHT) colorEmerald else colorSurfaceAlt, colorTextPrimary) {
                        mutateText(textLayer) { align = Paint.Align.RIGHT }; refreshActiveToolPanel()
                    })
                }
                optionsContent.addView(wrapHScroll(styleRow))
            }

            1 -> { // Color & Gradient
                optionsContent.addView(infoText("সলিড রঙ:"))
                optionsContent.addView(colorSwatchRow(PALETTE_COLORS) { chosen ->
                    mutateText(textLayer) { gradientColors = null; color = chosen }
                })
                optionsContent.addView(infoText("গ্রেডিয়েন্ট প্রিসেট:"))
                val gradRow = horizontalRow()
                GRADIENT_PRESETS.forEach { (name, pair) ->
                    gradRow.addView(pillButton(name, colorSurfaceAlt, colorGold) {
                        mutateText(textLayer) { gradientColors = pair }
                    })
                }
                optionsContent.addView(wrapHScroll(gradRow))
                if (textLayer.gradientColors != null) {
                    optionsContent.addView(sliderRow("গ্রেডিয়েন্ট কোণ", textLayer.gradientAngle.toInt(), 0, 360) { v ->
                        mutateText(textLayer, pushUndo = false) { gradientAngle = v.toFloat() }
                    })
                }
            }

            2 -> { // Stroke & Shadow
                optionsContent.addView(sliderRow("স্ট্রোক প্রস্থ", textLayer.strokeWidth.toInt(), 0, 28) { v ->
                    mutateText(textLayer, pushUndo = false) { strokeWidth = v.toFloat() }
                })
                optionsContent.addView(colorSwatchRow(PALETTE_COLORS) { chosen ->
                    mutateText(textLayer) { strokeColor = chosen }
                })
                optionsContent.addView(sliderRow("শ্যাডো ব্লার", textLayer.shadowRadius.toInt(), 0, 35) { v ->
                    mutateText(textLayer, pushUndo = false) { shadowRadius = v.toFloat() }
                })
                optionsContent.addView(sliderRow("শ্যাডো X", (textLayer.shadowDx + 25).toInt(), 0, 50) { v ->
                    mutateText(textLayer, pushUndo = false) { shadowDx = (v - 25).toFloat() }
                })
                optionsContent.addView(sliderRow("শ্যাডো Y", (textLayer.shadowDy + 25).toInt(), 0, 50) { v ->
                    mutateText(textLayer, pushUndo = false) { shadowDy = (v - 25).toFloat() }
                })
            }

            3 -> { // Curve & Spacing
                optionsContent.addView(sliderRow("টেক্সট বাঁকা (Curve)", (textLayer.curveStrength + 100).toInt(), 0, 200) { v ->
                    mutateText(textLayer, pushUndo = false) { curveStrength = (v - 100).toFloat() }
                })
                optionsContent.addView(sliderRow("অক্ষর স্পেসিং", ((textLayer.letterSpacing + 0.1f) * 100).toInt(), 0, 90) { v ->
                    mutateText(textLayer, pushUndo = false) { letterSpacing = (v / 100f) - 0.1f }
                })
                optionsContent.addView(sliderRow("লাইন স্পেসিং", (textLayer.lineSpacingMultiplier * 100).toInt(), 80, 250) { v ->
                    mutateText(textLayer, pushUndo = false) { lineSpacingMultiplier = v / 100f }
                })
            }

            4 -> { // Background Box & Style Presets
                optionsContent.addView(switchRow("ব্যাকগ্রাউন্ড বক্স", textLayer.bgEnabled) { checked ->
                    mutateText(textLayer) { bgEnabled = checked }
                    refreshActiveToolPanel()
                })
                if (textLayer.bgEnabled) {
                    optionsContent.addView(colorSwatchRow(PALETTE_COLORS) { chosen ->
                        mutateText(textLayer) { bgColor = Color.argb(215, Color.red(chosen), Color.green(chosen), Color.blue(chosen)) }
                    })
                    optionsContent.addView(sliderRow("বক্স প্যাডিং", textLayer.bgPaddingH.toInt(), 8, 80) { v ->
                        mutateText(textLayer, pushUndo = false) {
                            bgPaddingH = v.toFloat()
                            bgPaddingV = v * 0.6f
                        }
                    })
                    optionsContent.addView(sliderRow("কোনা গোল", textLayer.bgCornerRadius.toInt(), 0, 60) { v ->
                        mutateText(textLayer, pushUndo = false) { bgCornerRadius = v.toFloat() }
                    })
                }
                optionsContent.addView(infoText("স্টাইল প্রিসেট:"))
                val presetRow = horizontalRow()
                PresetsAndQuotes.textStylePresets.forEach { preset ->
                    presetRow.addView(pillButton(preset.title, colorSurfaceAlt, colorGold) {
                        undoManager.pushSnapshot(canvasView.project)
                        preset.applyTo(textLayer)
                        canvasView.invalidate()
                        refreshUndoRedoButtons()
                        refreshActiveToolPanel()
                    })
                }
                optionsContent.addView(wrapHScroll(presetRow))
            }
        }
    }

    // ==================== 2. IMAGE OPTIONS ====================
    private fun buildImageOptionsPanel() {
        val row = horizontalRow().apply {
            addView(pillButton("+ গ্যালারি থেকে ছবি", colorEmerald, Color.BLACK) {
                pickImageLauncher.launch("image/*")
            })
        }
        optionsContent.addView(wrapHScroll(row))

        val imgLayer = canvasView.getSelectedLayer() as? ImageLayer
        if (imgLayer != null) {
            optionsContent.addView(sliderRow("অস্বচ্ছতা (Opacity)", imgLayer.opacity, 20, 255) { v ->
                imgLayer.opacity = v; canvasView.invalidate()
            })
            optionsContent.addView(sliderRow("কোনা গোল", imgLayer.cornerRadius.toInt(), 0, 120) { v ->
                imgLayer.cornerRadius = v.toFloat(); canvasView.invalidate()
            })
        }
    }

    // ==================== 3. STICKER OPTIONS ====================
    private fun buildStickerOptionsPanel() {
        val stickerRow = horizontalRow()
        PresetsAndQuotes.stickers.forEach { symbol ->
            val btn = TextView(this).apply {
                text = symbol
                textSize = 26f
                setPadding(dp(12), dp(8), dp(12), dp(8))
                background = roundRectDrawable(colorSurfaceAlt, colorEmerald, 1, 12f)
                setOnClickListener {
                    val layer = StickerLayer(
                        id = UUID.randomUUID().toString(),
                        name = "স্টিকার $symbol",
                        symbol = symbol,
                        x = canvasView.project.width / 2f,
                        y = canvasView.project.height / 2f
                    )
                    addLayerAndSelect(layer)
                }
            }
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.marginEnd = dp(8)
            stickerRow.addView(btn, lp)
        }
        optionsContent.addView(wrapHScroll(stickerRow))
    }

    // ==================== 4. SHAPE OPTIONS ====================
    private fun buildShapeOptionsPanel() {
        val typesRow = horizontalRow()
        listOf(
            ShapeType.RECT to "আয়ত",
            ShapeType.ROUNDED_RECT to "গোল-কোনা",
            ShapeType.CIRCLE to "বৃত্ত",
            ShapeType.TRIANGLE to "ত্রিভুজ",
            ShapeType.STAR to "তারা",
            ShapeType.BADGE to "ব্যাজ"
        ).forEach { (type, title) ->
            typesRow.addView(pillButton("+ $title", colorSurfaceAlt, colorGold) {
                val layer = ShapeLayer(
                    id = UUID.randomUUID().toString(),
                    name = title,
                    shapeType = type,
                    x = canvasView.project.width / 2f,
                    y = canvasView.project.height / 2f,
                    fillColor = colorEmerald
                )
                addLayerAndSelect(layer)
            })
        }
        optionsContent.addView(wrapHScroll(typesRow))

        val shape = canvasView.getSelectedLayer() as? ShapeLayer ?: return
        optionsContent.addView(infoText("শেপ রঙ:"))
        optionsContent.addView(colorSwatchRow(PALETTE_COLORS) { chosen ->
            undoManager.pushSnapshot(canvasView.project)
            shape.gradientColors = null
            shape.fillColor = chosen
            canvasView.invalidate()
            refreshUndoRedoButtons()
        })
        optionsContent.addView(sliderRow("বর্ডার (Stroke)", shape.strokeWidth.toInt(), 0, 24) { v ->
            shape.strokeWidth = v.toFloat(); canvasView.invalidate()
        })
    }

    // ==================== 5. DRAW OPTIONS ====================
    private fun buildDrawOptionsPanel() {
        val modeRow = horizontalRow().apply {
            addView(pillButton("ব্রাশ", if (!canvasView.isEraser) colorEmerald else colorSurfaceAlt, if (!canvasView.isEraser) Color.BLACK else colorTextPrimary) {
                canvasView.isEraser = false; refreshActiveToolPanel()
            })
            addView(pillButton("ইরেজার", if (canvasView.isEraser) colorGold else colorSurfaceAlt, if (canvasView.isEraser) Color.BLACK else colorTextPrimary) {
                canvasView.isEraser = true; refreshActiveToolPanel()
            })
            addView(pillButton("শেষ স্ট্রোক মুছুন", colorSurfaceAlt, colorTextPrimary) {
                val dl = canvasView.project.layers.lastOrNull { it is DrawLayer } as? DrawLayer
                if (dl != null && dl.strokes.isNotEmpty()) {
                    undoManager.pushSnapshot(canvasView.project)
                    dl.strokes.removeAt(dl.strokes.lastIndex)
                    canvasView.invalidateDrawCache(dl.id)
                    refreshUndoRedoButtons()
                }
            })
        }
        optionsContent.addView(wrapHScroll(modeRow))
        optionsContent.addView(sliderRow("ব্রাশ সাইজ", canvasView.brushSize.toInt(), 4, 90) { v ->
            canvasView.brushSize = v.toFloat()
        })
        if (!canvasView.isEraser) {
            optionsContent.addView(colorSwatchRow(PALETTE_COLORS) { chosen ->
                canvasView.brushColor = chosen
            })
        }
    }

    // ==================== 6. BACKGROUND OPTIONS ====================
    private fun buildBackgroundOptionsPanel() {
        val actionRow = horizontalRow().apply {
            addView(pillButton("স্বচ্ছ (Transparent)", colorSurfaceAlt, colorGold) {
                undoManager.pushSnapshot(canvasView.project)
                canvasView.project.background = BackgroundConfig(mode = BackgroundMode.TRANSPARENT)
                canvasView.invalidate()
                refreshUndoRedoButtons()
            })
            addView(pillButton("গ্যালারি ছবি", colorEmerald, Color.BLACK) {
                pickBgImageLauncher.launch("image/*")
            })
            listOf("১:১" to (1080 to 1080), "১৬:৯" to (1280 to 720), "৯:১৬" to (1080 to 1920), "৪:৫" to (1080 to 1350)).forEach { (label, dim) ->
                addView(pillButton(label, colorSurfaceAlt, colorTextPrimary) {
                    undoManager.pushSnapshot(canvasView.project)
                    canvasView.project.width = dim.first
                    canvasView.project.height = dim.second
                    canvasView.invalidateDrawCache()
                    canvasView.resetViewport()
                    refreshUndoRedoButtons()
                })
            }
        }
        optionsContent.addView(wrapHScroll(actionRow))

        optionsContent.addView(infoText("ব্যাকগ্রাউন্ড সলিড রঙ:"))
        optionsContent.addView(colorSwatchRow(PALETTE_COLORS) { chosen ->
            undoManager.pushSnapshot(canvasView.project)
            canvasView.project.background = BackgroundConfig(mode = BackgroundMode.SOLID, solidColor = chosen)
            canvasView.invalidate()
            refreshUndoRedoButtons()
        })

        optionsContent.addView(infoText("গ্রেডিয়েন্ট:"))
        val gradRow = horizontalRow()
        GRADIENT_PRESETS.forEach { (name, pair) ->
            gradRow.addView(pillButton(name, colorSurfaceAlt, colorGold) {
                undoManager.pushSnapshot(canvasView.project)
                canvasView.project.background = BackgroundConfig(mode = BackgroundMode.GRADIENT, gradientColors = pair, gradientAngle = 135f)
                canvasView.invalidate()
                refreshUndoRedoButtons()
            })
        }
        optionsContent.addView(wrapHScroll(gradRow))
    }

    // ==================== 7. EFFECTS OPTIONS ====================
    private fun buildEffectsOptionsPanel() {
        val f = canvasView.project.filters
        val presetRow = horizontalRow().apply {
            addView(pillButton("নরমাল", colorSurfaceAlt, colorTextPrimary) {
                applyFilterPreset(CanvasFilterConfig())
            })
            addView(pillButton("সিনেমাটিক", colorSurfaceAlt, colorGold) {
                applyFilterPreset(CanvasFilterConfig(contrast = 1.25f, saturation = 1.2f, vignette = 0.45f))
            })
            addView(pillButton("ভিন্টেজ", colorSurfaceAlt, colorGold) {
                applyFilterPreset(CanvasFilterConfig(sepia = 0.6f, contrast = 1.1f, vignette = 0.35f))
            })
            addView(pillButton("সাদাকালো", colorSurfaceAlt, colorGold) {
                applyFilterPreset(CanvasFilterConfig(grayscale = true, contrast = 1.2f))
            })
        }
        optionsContent.addView(wrapHScroll(presetRow))

        optionsContent.addView(sliderRow("উজ্জ্বলতা", ((f.brightness + 1f) * 50).toInt(), 0, 100) { v ->
            f.brightness = (v / 50f) - 1f; canvasView.invalidate()
        })
        optionsContent.addView(sliderRow("কনট্রাস্ট", (f.contrast * 100).toInt(), 40, 200) { v ->
            f.contrast = v / 100f; canvasView.invalidate()
        })
        optionsContent.addView(sliderRow("স্যাচুরেশন", (f.saturation * 100).toInt(), 0, 200) { v ->
            f.saturation = v / 100f; canvasView.invalidate()
        })
        optionsContent.addView(sliderRow("ভিনিয়েট", (f.vignette * 100).toInt(), 0, 100) { v ->
            f.vignette = v / 100f; canvasView.invalidate()
        })
    }

    private fun applyFilterPreset(cfg: CanvasFilterConfig) {
        undoManager.pushSnapshot(canvasView.project)
        canvasView.project.filters = cfg
        canvasView.invalidate()
        refreshUndoRedoButtons()
        refreshActiveToolPanel()
    }

    // ==================== 8. LAYERS PANEL ====================
    private fun buildLayersOptionsPanel() {
        val layers = canvasView.project.layers
        if (layers.isEmpty()) {
            optionsContent.addView(infoText("কোনো লেয়ার নেই।"))
            return
        }

        // Top-most rendered layer shown first
        for (idx in layers.indices.reversed()) {
            val layer = layers[idx]
            val selected = layer.id == canvasView.selectedLayerId

            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(10), dp(8), dp(10), dp(8))
                background = roundRectDrawable(
                    if (selected) Color.parseColor("#18362B") else colorSurfaceAlt,
                    if (selected) colorEmerald else Color.parseColor("#2A3631"),
                    1, 10f
                )
                setOnClickListener {
                    canvasView.selectedLayerId = layer.id
                    refreshActiveToolPanel()
                }
            }
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.bottomMargin = dp(6)

            val topLine = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val title = TextView(this).apply {
                text = if (layer is TextLayer) "T: ${layer.text.take(18)}" else layer.name
                setTextColor(if (selected) colorGold else colorTextPrimary)
                textSize = 13f
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            topLine.addView(title)

            // Up (bring forward)
            topLine.addView(smallActionBtn("▲") {
                if (idx < layers.lastIndex) {
                    undoManager.pushSnapshot(canvasView.project)
                    layers.removeAt(idx)
                    layers.add(idx + 1, layer)
                    canvasView.invalidate()
                    refreshUndoRedoButtons()
                    refreshActiveToolPanel()
                }
            })
            // Down (send backward)
            topLine.addView(smallActionBtn("▼") {
                if (idx > 0) {
                    undoManager.pushSnapshot(canvasView.project)
                    layers.removeAt(idx)
                    layers.add(idx - 1, layer)
                    canvasView.invalidate()
                    refreshUndoRedoButtons()
                    refreshActiveToolPanel()
                }
            })
            // Lock
            topLine.addView(smallActionBtn(if (layer.isLocked) "🔒" else "🔓") {
                undoManager.pushSnapshot(canvasView.project)
                layer.isLocked = !layer.isLocked
                canvasView.invalidate()
                refreshUndoRedoButtons()
                refreshActiveToolPanel()
            })
            // Visibility
            topLine.addView(smallActionBtn(if (layer.isVisible) "👁" else "🚫") {
                undoManager.pushSnapshot(canvasView.project)
                layer.isVisible = !layer.isVisible
                canvasView.invalidate()
                refreshUndoRedoButtons()
                refreshActiveToolPanel()
            })
            // Delete
            topLine.addView(smallActionBtn("🗑") {
                undoManager.pushSnapshot(canvasView.project)
                layers.removeAt(idx)
                if (canvasView.selectedLayerId == layer.id) {
                    canvasView.selectedLayerId = layers.lastOrNull()?.id
                }
                canvasView.invalidate()
                refreshUndoRedoButtons()
                refreshActiveToolPanel()
            })

            card.addView(topLine)
            if (selected) {
                card.addView(sliderRow("অস্বচ্ছতা", layer.opacity, 10, 255) { v ->
                    layer.opacity = v; canvasView.invalidate()
                })
            }
            optionsContent.addView(card, lp)
        }
    }

    // ==================== DIALOGS & IMPORT/EXPORT ====================
    private fun showMainMenu() {
        val items = arrayOf(
            "নতুন প্রজেক্ট (১:১)",
            "টেমপ্লেট গ্যালারি",
            "উক্তি (Quotes)",
            "প্রজেক্ট JSON খুলুন",
            "জুম রিসেট করুন"
        )
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("MyLab মেনু")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> {
                        val fresh = PainterProject()
                        canvasView.project = fresh
                        canvasView.selectedLayerId = null
                        canvasView.resetViewport()
                        undoManager.reset(fresh)
                        refreshUndoRedoButtons()
                    }
                    1 -> showTemplatesDialog()
                    2 -> showQuotesDialog()
                    3 -> openProjectLauncher.launch(arrayOf("application/json", "*/*"))
                    4 -> canvasView.resetViewport()
                }
            }
            .show()
    }

    private fun showTemplatesDialog() {
        val templates = PresetsAndQuotes.templates
        val names = templates.map { it.title }.toTypedArray()
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("টেমপ্লেট বাছুন")
            .setItems(names) { _, which ->
                val proj = templates[which].builder()
                canvasView.project = proj
                canvasView.selectedLayerId = proj.layers.lastOrNull()?.id
                canvasView.resetViewport()
                undoManager.pushSnapshot(proj)
                refreshUndoRedoButtons()
                refreshActiveToolPanel()
            }
            .show()
    }

    private fun showQuotesDialog() {
        val quotes = PresetsAndQuotes.quotes
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("উক্তি নির্বাচন করুন")
            .setItems(quotes.toTypedArray()) { _, which ->
                addNewTextLayer(quotes[which], size = 56f)
            }
            .show()
    }

    private fun showSaveDialog() {
        val options = arrayOf(
            "PNG ইমেজ সেভ (স্বাভাবিক)",
            "PNG ইমেজ সেভ (স্বচ্ছ ব্যাকগ্রাউন্ড)",
            "JPG ইমেজ সেভ (উচ্চ মান)",
            "প্রজেক্ট JSON সেভ করুন"
        )
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("এক্সপোর্ট / সেভ")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> exportImage(Bitmap.CompressFormat.PNG, transparent = false)
                    1 -> exportImage(Bitmap.CompressFormat.PNG, transparent = true)
                    2 -> exportImage(Bitmap.CompressFormat.JPEG, transparent = false)
                    3 -> saveProjectLauncher.launch("mylab_${System.currentTimeMillis()}.json")
                }
            }
            .show()
    }

    private fun exportImage(format: Bitmap.CompressFormat, transparent: Boolean) {
        val bmp = canvasView.exportToBitmap(transparentBackground = transparent)
        val ext = if (format == Bitmap.CompressFormat.PNG) "png" else "jpg"
        val saved = ProjectStorage.saveBitmapToGallery(
            this,
            bmp,
            "MyLab_${System.currentTimeMillis()}.$ext",
            format
        )
        bmp.recycle()
        toast(if (saved) "গ্যালারিতে সেভ হয়েছে!" else "সেভ করতে সমস্যা হয়েছে")
    }

    private fun showEditTextDialog(layer: TextLayer) {
        val input = EditText(this).apply {
            setText(layer.text)
            setTextColor(Color.WHITE)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 3
            setSelection(text.length)
        }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("টেক্সট সম্পাদনা")
            .setView(input)
            .setPositiveButton("ঠিক আছে") { _, _ ->
                mutateText(layer) {
                    text = input.text.toString().ifEmpty { " " }
                    name = text.take(16)
                }
                refreshActiveToolPanel()
            }
            .setNegativeButton("বাতিল", null)
            .show()
    }

    private fun addNewTextLayer(initialText: String, size: Float = 72f) {
        val layer = TextLayer(
            id = UUID.randomUUID().toString(),
            name = initialText.take(16),
            text = initialText,
            textSize = size,
            x = canvasView.project.width / 2f,
            y = canvasView.project.height / 2f
        )
        addLayerAndSelect(layer)
    }

    private fun addLayerAndSelect(layer: PainterLayer) {
        undoManager.pushSnapshot(canvasView.project)
        canvasView.project.layers.add(layer)
        canvasView.selectedLayerId = layer.id
        canvasView.invalidate()
        refreshUndoRedoButtons()
        refreshActiveToolPanel()
    }

    private fun importImageAsLayer(uri: Uri) {
        val copied = ProjectStorage.copyUriToInternalFile(this, uri, "images", "img_${System.currentTimeMillis()}.png")
        if (copied == null) {
            toast("ছবি লোড করা যায়নি")
            return
        }
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(copied.absolutePath, opts)
        val targetW = (canvasView.project.width * 0.65f).coerceAtLeast(200f)
        val ratio = if (opts.outWidth > 0) opts.outHeight.toFloat() / opts.outWidth else 1f
        val layer = ImageLayer(
            id = UUID.randomUUID().toString(),
            name = "ছবি",
            imagePath = copied.absolutePath,
            baseWidth = targetW,
            baseHeight = targetW * ratio,
            x = canvasView.project.width / 2f,
            y = canvasView.project.height / 2f
        )
        addLayerAndSelect(layer)
    }

    private fun importBackgroundImage(uri: Uri) {
        val copied = ProjectStorage.copyUriToInternalFile(this, uri, "images", "bg_${System.currentTimeMillis()}.png")
        if (copied == null) {
            toast("ছবি লোড করা যায়নি")
            return
        }
        undoManager.pushSnapshot(canvasView.project)
        canvasView.project.background = BackgroundConfig(
            mode = BackgroundMode.IMAGE,
            imagePath = copied.absolutePath
        )
        canvasView.invalidate()
        refreshUndoRedoButtons()
    }

    private fun importCustomFont(uri: Uri) {
        runCatching {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val fileName = queryDisplayName(uri) ?: "font_${System.currentTimeMillis()}.ttf"
        val copied = ProjectStorage.copyUriToInternalFile(this, uri, "fonts", fileName)
        if (copied == null) {
            toast("ফন্ট ইমপোর্ট ব্যর্থ হয়েছে")
            return
        }
        val textLayer = canvasView.getSelectedLayer() as? TextLayer
        if (textLayer != null) {
            mutateText(textLayer) { fontPath = copied.absolutePath }
        }
        toast("ফন্ট যুক্ত হয়েছে: ${copied.nameWithoutExtension}")
        refreshActiveToolPanel()
    }

    private fun loadProjectFromUri(uri: Uri) {
        val loaded = ProjectStorage.loadProjectFromUri(this, uri)
        if (loaded != null) {
            canvasView.project = loaded
            canvasView.selectedLayerId = loaded.layers.lastOrNull()?.id
            canvasView.resetViewport()
            undoManager.reset(loaded)
            refreshUndoRedoButtons()
            refreshActiveToolPanel()
            toast("প্রজেক্ট লোড হয়েছে")
        } else {
            toast("প্রজেক্ট JSON পড়া যায়নি")
        }
    }

    private fun getImportedFonts(): List<File> {
        val dir = File(filesDir, "fonts")
        return dir.listFiles()?.filter { it.isFile }?.sortedBy { it.name } ?: emptyList()
    }

    private fun queryDisplayName(uri: Uri): String? {
        contentResolver.query(uri, null, null, null, null)?.use { c ->
            val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && c.moveToFirst()) return c.getString(idx)
        }
        return null
    }

    private inline fun mutateText(layer: TextLayer, pushUndo: Boolean = true, block: TextLayer.() -> Unit) {
        if (pushUndo) undoManager.pushSnapshot(canvasView.project)
        layer.block()
        canvasView.invalidate()
        if (pushUndo) refreshUndoRedoButtons()
    }

    private fun refreshUndoRedoButtons() {
        btnUndo.alpha = if (undoManager.canUndo()) 1f else 0.35f
        btnUndo.isEnabled = undoManager.canUndo()
        btnRedo.alpha = if (undoManager.canRedo()) 1f else 0.35f
        btnRedo.isEnabled = undoManager.canRedo()
    }

    // ==================== COMPACT UI BUILDER HELPERS ====================
    private fun horizontalRow() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, dp(4), 0, dp(4))
    }

    private fun wrapHScroll(child: View) = HorizontalScrollView(this).apply {
        isHorizontalScrollBarEnabled = false
        addView(child)
    }

    private fun pillButton(text: String, bg: Int, fg: Int, onClick: () -> Unit) = TextView(this).apply {
        this.text = text
        textSize = 12f
        setTextColor(fg)
        setPadding(dp(12), dp(7), dp(12), dp(7))
        background = roundRectDrawable(bg, Color.parseColor("#2A3B34"), 1, 18f)
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.marginEnd = dp(8)
        layoutParams = lp
        setOnClickListener { onClick() }
    }

    private fun smallActionBtn(text: String, onClick: () -> Unit) = TextView(this).apply {
        this.text = text
        textSize = 13f
        setTextColor(colorTextPrimary)
        setPadding(dp(7), dp(4), dp(7), dp(4))
        setOnClickListener { onClick() }
    }

    private fun infoText(msg: String) = TextView(this).apply {
        text = msg
        textSize = 12f
        setTextColor(colorTextSecondary)
        setPadding(0, dp(4), 0, dp(4))
    }

    private fun sliderRow(label: String, current: Int, min: Int, max: Int, onChange: (Int) -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(4))
        }
        val tv = TextView(this).apply {
            text = label
            textSize = 12f
            setTextColor(colorTextPrimary)
            layoutParams = LinearLayout.LayoutParams(dp(110), ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        val sb = SeekBar(this).apply {
            this.max = max - min
            progress = (current - min).coerceIn(0, this.max)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) onChange(min + progress)
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {
                    undoManager.pushSnapshot(canvasView.project)
                }
                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    refreshUndoRedoButtons()
                }
            })
        }
        row.addView(tv)
        row.addView(sb)
        return row
    }

    private fun switchRow(label: String, checked: Boolean, onToggle: (Boolean) -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(4))
        }
        val tv = TextView(this).apply {
            text = label
            textSize = 13f
            setTextColor(colorTextPrimary)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val sw = Switch(this).apply {
            isChecked = checked
            setOnCheckedChangeListener { _, isChecked -> onToggle(isChecked) }
        }
        row.addView(tv)
        row.addView(sw)
        return row
    }

    private fun colorSwatchRow(colors: IntArray, onPick: (Int) -> Unit): View {
        val row = horizontalRow()
        colors.forEach { c ->
            val v = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(30), dp(30)).apply { marginEnd = dp(8) }
                background = circleDrawable(c, Color.parseColor("#4B5563"), 1)
                setOnClickListener { onPick(c) }
            }
            row.addView(v)
        }
        return wrapHScroll(row)
    }

    private fun circleDrawable(fill: Int, stroke: Int, strokeDp: Int) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(fill)
        setStroke(dp(strokeDp), stroke)
    }

    private fun roundRectDrawable(fill: Int, stroke: Int, strokeDp: Int, radiusDp: Float) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(radiusDp.toInt()).toFloat()
        setColor(fill)
        setStroke(dp(strokeDp), stroke)
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    companion object {
        private val PALETTE_COLORS = intArrayOf(
            Color.WHITE,
            Color.BLACK,
            Color.parseColor("#10B981"), // Emerald
            Color.parseColor("#F59E0B"), // Gold
            Color.parseColor("#EF4444"), // Red
            Color.parseColor("#3B82F6"), // Blue
            Color.parseColor("#8B5CF6"), // Violet
            Color.parseColor("#EC4899"), // Pink
            Color.parseColor("#06B6D4"), // Cyan
            Color.parseColor("#064E3B")  // Deep Emerald
        )

        private val GRADIENT_PRESETS = listOf(
            "এমারেল্ড-গোল্ড" to intArrayOf(Color.parseColor("#10B981"), Color.parseColor("#F59E0B")),
            "সোনালি" to intArrayOf(Color.parseColor("#FDE68A"), Color.parseColor("#D97706")),
            "রাত-নীল" to intArrayOf(Color.parseColor("#0F172A"), Color.parseColor("#1E3A8A")),
            "সূর্যাস্ত" to intArrayOf(Color.parseColor("#F97316"), Color.parseColor("#DB2777")),
            "গভীর সবুজ" to intArrayOf(Color.parseColor("#064E3B"), Color.parseColor("#047857"))
        )
    }
}
