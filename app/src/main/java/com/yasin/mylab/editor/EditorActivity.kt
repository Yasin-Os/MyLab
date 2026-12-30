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
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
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
import com.yasin.mylab.editor.canvas.ShapePreviewView
import com.yasin.mylab.editor.model.ArrowHeadStyle
import com.yasin.mylab.editor.model.ArrowLayer
import com.yasin.mylab.editor.model.BackgroundConfig
import com.yasin.mylab.editor.model.BackgroundMode
import com.yasin.mylab.editor.model.BezierLayer
import com.yasin.mylab.editor.model.BezierNode
import com.yasin.mylab.editor.model.BrushMode
import com.yasin.mylab.editor.model.CanvasFilterConfig
import com.yasin.mylab.editor.model.DrawLayer
import com.yasin.mylab.editor.model.ImageLayer
import com.yasin.mylab.editor.model.PainterLayer
import com.yasin.mylab.editor.model.PainterProject
import com.yasin.mylab.editor.model.ShapeLayer
import com.yasin.mylab.editor.model.ShapeType
import com.yasin.mylab.editor.model.StickerLayer
import com.yasin.mylab.editor.model.StrokeStyle
import com.yasin.mylab.editor.model.TableLayer
import com.yasin.mylab.editor.model.TextLayer
import com.yasin.mylab.editor.presets.PresetsAndQuotes
import com.yasin.mylab.editor.storage.ProjectMeta
import com.yasin.mylab.editor.storage.ProjectRepository
import com.yasin.mylab.editor.storage.ProjectStorage
import com.yasin.mylab.editor.storage.TextStyleStore
import com.yasin.mylab.editor.ui.MaxHeightScrollView
import com.yasin.mylab.editor.undo.UndoRedoManager
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class EditorActivity : AppCompatActivity() {

    private enum class BottomTab(val label: String, val icon: String) {
        HOME("Home", "⊞"),
        TEXT("Text", "A"),
        ADD("Add", "⬡"),
        BACKGROUND("Background", "◧"),
        SETTINGS("Settings", "⚙")
    }

    private enum class ActivePanel {
        HOME, TEXT, ADD, BACKGROUND, SETTINGS, LAYERS
    }

    private enum class AddSubTool(val label: String) {
        TABLE("Table"),
        STICKERS("Stickers"),
        IMPORT("Import"),
        DRAW("Draw"),
        SHAPES("Shapes"),
        BEZIER("Bezier"),
        ARROW("Arrow")
    }

    private lateinit var canvasView: PainterCanvasView
    private lateinit var optionsPanelContainer: LinearLayout
    private lateinit var optionsScroll: MaxHeightScrollView
    private lateinit var optionsContent: LinearLayout
    private lateinit var optionsTitle: TextView
    private lateinit var bottomTabsContainer: LinearLayout
    private lateinit var titleText: TextView
    private lateinit var btnUndo: ImageButton
    private lateinit var btnRedo: ImageButton
    private lateinit var btnLayers: TextView

    private val undoManager = UndoRedoManager()
    private var activePanel: ActivePanel? = null
    private var activeTextSubTab = 0 // 0=Font/Size, 1=Color, 2=Stroke/Shadow, 3=Curve/Space, 4=Box/Opacity
    private var activeAddTool = AddSubTool.SHAPES
    private var activeStickerCategoryIdx = 0
    private var activeBgSubTab = 0   // 0=Color/Grad, 1=Image/Size, 2=Filters/Effects
    private var projectSearchQuery: String = ""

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
        toast(if (ok) "Project JSON exported" else "Failed to export project")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_mp_editor)

        canvasView = findViewById(R.id.mp_canvas_view)
        optionsPanelContainer = findViewById(R.id.mp_options_panel)
        optionsScroll = findViewById(R.id.mp_options_scroll)
        optionsContent = findViewById(R.id.mp_options_content)
        optionsTitle = findViewById(R.id.mp_options_title)
        bottomTabsContainer = findViewById(R.id.mp_bottom_tabs)
        titleText = findViewById(R.id.mp_title_text)
        btnUndo = findViewById(R.id.mp_btn_undo)
        btnRedo = findViewById(R.id.mp_btn_redo)
        btnLayers = findViewById(R.id.mp_btn_layers)

        optionsScroll.maxHeightPx = (resources.displayMetrics.heightPixels * 0.42f).toInt().coerceAtLeast(dp(220))

        setupTopBar()
        setupBottomTabs()
        setupCanvasCallbacks()
        initStarterProject()
    }

    private fun setupTopBar() {
        findViewById<ImageButton>(R.id.mp_btn_menu).setOnClickListener { showMainMenu() }
        btnLayers.setOnClickListener { togglePanel(ActivePanel.LAYERS) }
        btnUndo.setOnClickListener {
            undoManager.undo(canvasView.project)?.let { restored ->
                canvasView.project = restored
                canvasView.selectedLayerId = restored.layers.lastOrNull()?.id
                updateTitleBar()
                refreshUndoRedoButtons()
                refreshActivePanel()
            }
        }
        btnRedo.setOnClickListener {
            undoManager.redo(canvasView.project)?.let { restored ->
                canvasView.project = restored
                canvasView.selectedLayerId = restored.layers.lastOrNull()?.id
                updateTitleBar()
                refreshUndoRedoButtons()
                refreshActivePanel()
            }
        }
        findViewById<TextView>(R.id.mp_btn_save).setOnClickListener { showSaveDialog() }
        findViewById<ImageButton>(R.id.mp_btn_close_panel).setOnClickListener {
            closeOptionsPanel()
        }
    }

    private fun setupCanvasCallbacks() {
        canvasView.onSelectionChanged = { layer ->
            if (activePanel == ActivePanel.ADD && !canvasView.isDrawMode) {
                when (layer) {
                    is TableLayer -> activeAddTool = AddSubTool.TABLE
                    is StickerLayer -> activeAddTool = AddSubTool.STICKERS
                    is ImageLayer -> activeAddTool = AddSubTool.IMPORT
                    is ShapeLayer -> activeAddTool = AddSubTool.SHAPES
                    is BezierLayer -> activeAddTool = AddSubTool.BEZIER
                    is ArrowLayer -> activeAddTool = AddSubTool.ARROW
                    else -> Unit
                }
            }
            if (layer !is BezierLayer) {
                canvasView.isBezierEditMode = false
                canvasView.isBezierAddPointMode = false
            }
            if (activePanel == ActivePanel.TEXT || activePanel == ActivePanel.ADD || activePanel == ActivePanel.LAYERS) {
                refreshActivePanel()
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
            projectName = "MyLab Starter",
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
                name = "Title",
                text = "New Text",
                textSize = 96f,
                x = 540f,
                y = 540f,
                gradientColors = intArrayOf(Color.parseColor("#10B981"), Color.parseColor("#F59E0B")),
                strokeWidth = 3f,
                strokeColor = Color.parseColor("#071510"),
                shadowRadius = 10f
            )
        )
        canvasView.project = project
        canvasView.selectedLayerId = project.layers.first().id
        undoManager.reset(project)
        updateTitleBar()
        refreshUndoRedoButtons()
    }

    private fun updateTitleBar() {
        val p = canvasView.project
        titleText.text = "${p.projectName} (${p.width}×${p.height})"
    }

    // ==================== PIXELLAB-STYLE 5 BOTTOM TABS ====================
    private fun setupBottomTabs() {
        bottomTabsContainer.removeAllViews()
        BottomTab.values().forEach { tab ->
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                setPadding(dp(2), dp(4), dp(2), dp(4))
                tag = tab
                setOnClickListener { onBottomTabClicked(tab) }
            }

            val iconView = TextView(this).apply {
                text = tab.icon
                textSize = 18f
                gravity = Gravity.CENTER
                setTextColor(colorTextSecondary)
                tag = "icon"
            }

            val labelView = TextView(this).apply {
                text = tab.label
                textSize = 10f
                gravity = Gravity.CENTER
                setTextColor(colorTextSecondary)
                maxLines = 1
                tag = "label"
            }

            val indicator = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(28), dp(2)).apply { topMargin = dp(2) }
                setBackgroundColor(Color.TRANSPARENT)
                tag = "indicator"
            }

            item.addView(iconView)
            item.addView(labelView)
            item.addView(indicator)
            bottomTabsContainer.addView(item)
        }
        updateBottomTabHighlights()
    }

    private fun onBottomTabClicked(tab: BottomTab) {
        val target = when (tab) {
            BottomTab.HOME -> ActivePanel.HOME
            BottomTab.TEXT -> ActivePanel.TEXT
            BottomTab.ADD -> ActivePanel.ADD
            BottomTab.BACKGROUND -> ActivePanel.BACKGROUND
            BottomTab.SETTINGS -> ActivePanel.SETTINGS
        }
        togglePanel(target)
    }

    private fun togglePanel(target: ActivePanel) {
        if (activePanel == target) {
            closeOptionsPanel()
            return
        }
        activePanel = target
        syncInteractiveCanvasModes()
        updateBottomTabHighlights()
        optionsPanelContainer.visibility = View.VISIBLE
        refreshActivePanel()
    }

    private fun closeOptionsPanel() {
        activePanel = null
        canvasView.isDrawMode = false
        canvasView.isBezierEditMode = false
        canvasView.isBezierAddPointMode = false
        optionsPanelContainer.visibility = View.GONE
        updateBottomTabHighlights()
        canvasView.invalidate()
    }

    private fun syncInteractiveCanvasModes() {
        canvasView.isDrawMode = (activePanel == ActivePanel.ADD && activeAddTool == AddSubTool.DRAW)
        if (activePanel != ActivePanel.ADD || activeAddTool != AddSubTool.BEZIER) {
            canvasView.isBezierEditMode = false
            canvasView.isBezierAddPointMode = false
        }
        canvasView.invalidate()
    }

    private fun updateBottomTabHighlights() {
        val selectedTab = when (activePanel) {
            ActivePanel.HOME -> BottomTab.HOME
            ActivePanel.TEXT -> BottomTab.TEXT
            ActivePanel.ADD -> BottomTab.ADD
            ActivePanel.BACKGROUND -> BottomTab.BACKGROUND
            ActivePanel.SETTINGS -> BottomTab.SETTINGS
            else -> null
        }

        for (i in 0 until bottomTabsContainer.childCount) {
            val item = bottomTabsContainer.getChildAt(i) as LinearLayout
            val tab = item.tag as BottomTab
            val isSelected = (tab == selectedTab)
            val iconView = item.findViewWithTag<TextView>("icon")
            val labelView = item.findViewWithTag<TextView>("label")
            val indicator = item.findViewWithTag<View>("indicator")

            if (isSelected) {
                iconView.setTextColor(colorEmerald)
                labelView.setTextColor(colorGold)
                indicator.setBackgroundColor(colorEmerald)
            } else {
                iconView.setTextColor(colorTextSecondary)
                labelView.setTextColor(colorTextSecondary)
                indicator.setBackgroundColor(Color.TRANSPARENT)
            }
        }
        btnLayers.setTextColor(if (activePanel == ActivePanel.LAYERS) colorGold else colorTextPrimary)
    }

    private fun refreshActivePanel() {
        val panel = activePanel ?: return
        optionsTitle.text = when (panel) {
            ActivePanel.HOME -> "Home & My Projects"
            ActivePanel.TEXT -> "Text"
            ActivePanel.ADD -> "Add • ${activeAddTool.label}"
            ActivePanel.BACKGROUND -> "Background & Effects"
            ActivePanel.SETTINGS -> "Settings"
            ActivePanel.LAYERS -> "Layers (${canvasView.project.layers.size})"
        }
        optionsContent.removeAllViews()

        when (panel) {
            ActivePanel.HOME -> buildHomePanel()
            ActivePanel.TEXT -> buildTextOptionsPanel()
            ActivePanel.ADD -> buildAddOptionsPanel()
            ActivePanel.BACKGROUND -> buildBackgroundOptionsPanel()
            ActivePanel.SETTINGS -> buildSettingsPanel()
            ActivePanel.LAYERS -> buildLayersOptionsPanel()
        }
    }

    // ==================== SHARED LAYER ACTIONS (COPY / FRONT / BACK / DELETE) ====================
    private fun duplicateLayer(layer: PainterLayer) {
        undoManager.pushSnapshot(canvasView.project)
        val clone = when (val c = layer.deepCopy()) {
            is TextLayer -> c.copy(id = UUID.randomUUID().toString(), name = "${c.name} Copy", x = c.x + 36f, y = c.y + 36f)
            is ImageLayer -> c.copy(id = UUID.randomUUID().toString(), name = "${c.name} Copy", x = c.x + 36f, y = c.y + 36f)
            is StickerLayer -> c.copy(id = UUID.randomUUID().toString(), name = "${c.name} Copy", x = c.x + 36f, y = c.y + 36f)
            is ShapeLayer -> c.copy(id = UUID.randomUUID().toString(), name = "${c.name} Copy", x = c.x + 36f, y = c.y + 36f)
            is TableLayer -> c.copy(id = UUID.randomUUID().toString(), name = "${c.name} Copy", x = c.x + 36f, y = c.y + 36f)
            is BezierLayer -> c.copy(id = UUID.randomUUID().toString(), name = "${c.name} Copy", x = c.x + 36f, y = c.y + 36f)
            is ArrowLayer -> c.copy(id = UUID.randomUUID().toString(), name = "${c.name} Copy", x = c.x + 36f, y = c.y + 36f)
            is DrawLayer -> c.copy(id = UUID.randomUUID().toString(), name = "${c.name} Copy")
            else -> return
        }
        canvasView.project.layers.add(clone)
        canvasView.selectedLayerId = clone.id
        canvasView.invalidate()
        refreshUndoRedoButtons()
        refreshActivePanel()
        toast("Layer copied")
    }

    private fun bringLayerToFront(layer: PainterLayer) {
        val list = canvasView.project.layers
        val idx = list.indexOfFirst { it.id == layer.id }
        if (idx in 0 until list.lastIndex) {
            undoManager.pushSnapshot(canvasView.project)
            val item = list.removeAt(idx)
            list.add(item)
            canvasView.invalidate()
            refreshUndoRedoButtons()
            refreshActivePanel()
            toast("Moved to front")
        }
    }

    private fun sendLayerToBack(layer: PainterLayer) {
        val list = canvasView.project.layers
        val idx = list.indexOfFirst { it.id == layer.id }
        if (idx > 0) {
            undoManager.pushSnapshot(canvasView.project)
            val item = list.removeAt(idx)
            list.add(0, item)
            canvasView.invalidate()
            refreshUndoRedoButtons()
            refreshActivePanel()
            toast("Sent to back")
        }
    }

    private fun deleteLayer(layer: PainterLayer) {
        val list = canvasView.project.layers
        val idx = list.indexOfFirst { it.id == layer.id }
        if (idx >= 0) {
            undoManager.pushSnapshot(canvasView.project)
            list.removeAt(idx)
            if (canvasView.selectedLayerId == layer.id) {
                canvasView.selectedLayerId = list.lastOrNull()?.id
            }
            canvasView.invalidate()
            refreshUndoRedoButtons()
            refreshActivePanel()
            toast("Removed layer")
        }
    }

    private fun appendLayerOrderActions(row: LinearLayout, layer: PainterLayer) {
        row.addView(pillButton("Copy", colorSurfaceAlt, colorTextPrimary) { duplicateLayer(layer) })
        row.addView(pillButton("To Front", colorSurfaceAlt, colorTextPrimary) { bringLayerToFront(layer) })
        row.addView(pillButton("To Back", colorSurfaceAlt, colorTextPrimary) { sendLayerToBack(layer) })
        row.addView(pillButton("Delete", colorSurfaceAlt, Color.parseColor("#F87171")) { deleteLayer(layer) })
    }

    // ==================== 1. HOME / MY PROJECTS PANEL ====================
    private fun buildHomePanel() {
        val actionsRow = horizontalRow().apply {
            addView(pillButton("+ New Project", colorEmerald, Color.BLACK) { showNewProjectDialog() })
            addView(pillButton("Save Project", colorGold, Color.BLACK) { showSaveToMyProjectsDialog() })
            addView(pillButton("All Projects", colorSurfaceAlt, colorTextPrimary) { showAllProjectsDialog() })
            addView(pillButton("Templates", colorSurfaceAlt, colorGold) { showTemplatesDialog() })
        }
        optionsContent.addView(wrapHScroll(actionsRow))

        optionsContent.addView(sectionTitle("Canvas Presets"))
        val presetRow = horizontalRow()
        PresetsAndQuotes.canvasPresets.forEach { preset ->
            val isCurrent = canvasView.project.width == preset.width && canvasView.project.height == preset.height
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(10), dp(6), dp(10), dp(6))
                background = roundRectDrawable(
                    if (isCurrent) Color.parseColor("#18362B") else colorSurfaceAlt,
                    if (isCurrent) colorEmerald else Color.parseColor("#2A3B34"),
                    if (isCurrent) 2 else 1,
                    10f
                )
                val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                lp.marginEnd = dp(8)
                layoutParams = lp
                setOnClickListener {
                    applyCanvasSize(preset.width, preset.height, preset.label)
                }
            }

            val maxBox = dp(24).toFloat()
            val ratio = preset.width.toFloat() / preset.height.toFloat()
            val boxW = if (ratio >= 1f) maxBox.toInt() else (maxBox * ratio).toInt().coerceAtLeast(dp(12))
            val boxH = if (ratio >= 1f) (maxBox / ratio).toInt().coerceAtLeast(dp(12)) else maxBox.toInt()
            val previewBox = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(boxW, boxH).apply { bottomMargin = dp(4) }
                background = roundRectDrawable(
                    Color.TRANSPARENT,
                    if (isCurrent) colorGold else colorTextSecondary,
                    1,
                    3f
                )
            }

            val ratioTv = TextView(this).apply {
                text = preset.label
                textSize = 12f
                setTextColor(if (isCurrent) colorGold else colorTextPrimary)
                gravity = Gravity.CENTER
            }
            val dimTv = TextView(this).apply {
                text = "${preset.width}×${preset.height}"
                textSize = 9.5f
                setTextColor(colorTextSecondary)
                gravity = Gravity.CENTER
            }
            card.addView(previewBox)
            card.addView(ratioTv)
            card.addView(dimTv)
            presetRow.addView(card)
        }
        optionsContent.addView(wrapHScroll(presetRow))

        optionsContent.addView(sectionTitle("My Projects"))

        val projectsListContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(4))
        }
        val emptyHint = infoText("No saved projects yet. Tap 'Save Project' to save your current design.")

        val searchBox = EditText(this).apply {
            hint = "Search projects by name or size..."
            setHintTextColor(colorTextSecondary)
            setTextColor(colorTextPrimary)
            textSize = 12.5f
            setText(projectSearchQuery)
            setSelection(projectSearchQuery.length)
            setPadding(dp(10), dp(7), dp(10), dp(7))
            background = roundRectDrawable(colorSurfaceAlt, Color.parseColor("#2A3B34"), 1, 10f)
            isSingleLine = true
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.bottomMargin = dp(6)
            layoutParams = lp
        }
        optionsContent.addView(searchBox)
        optionsContent.addView(emptyHint)
        optionsContent.addView(wrapHScroll(projectsListContainer))

        fun renderInlineProjects(query: String) {
            projectsListContainer.removeAllViews()
            val list = ProjectRepository.listProjects(this, query)
            emptyHint.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
            if (list.isEmpty() && query.isNotBlank()) {
                emptyHint.text = "No projects match \"$query\"."
            } else {
                emptyHint.text = "No saved projects yet. Tap 'Save Project' to save your current design."
            }
            list.forEach { meta ->
                projectsListContainer.addView(
                    buildProjectCard(meta, compact = true) {
                        renderInlineProjects(projectSearchQuery)
                    }
                )
            }
        }

        renderInlineProjects(projectSearchQuery)
        searchBox.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                projectSearchQuery = s?.toString().orEmpty()
                renderInlineProjects(projectSearchQuery)
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })
    }

    private fun buildProjectCard(
        meta: ProjectMeta,
        compact: Boolean,
        onRefresh: () -> Unit
    ): View {
        val isCurrent = canvasView.project.projectId == meta.id
        val cardW = if (compact) dp(156) else ViewGroup.LayoutParams.MATCH_PARENT
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = roundRectDrawable(
                if (isCurrent) Color.parseColor("#18362B") else colorSurfaceAlt,
                if (isCurrent) colorEmerald else Color.parseColor("#2A3B34"),
                1,
                10f
            )
            layoutParams = LinearLayout.LayoutParams(cardW, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                if (compact) marginEnd = dp(8) else bottomMargin = dp(8)
            }
        }

        val thumbView = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                if (compact) dp(84) else dp(128)
            ).apply { bottomMargin = dp(6) }
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundColor(colorBgDark)
            val bmp = ProjectRepository.loadThumbnailBitmap(meta.thumbPath)
            if (bmp != null) {
                setImageBitmap(bmp)
            } else {
                setImageResource(android.R.drawable.ic_menu_gallery)
            }
            setOnClickListener { openSavedProject(meta) }
        }

        val nameTv = TextView(this).apply {
            text = meta.name
            textSize = 12.5f
            setTextColor(if (isCurrent) colorGold else colorTextPrimary)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setOnClickListener { openSavedProject(meta) }
        }

        val dateFmt = SimpleDateFormat("MMM d, HH:mm", Locale.US)
        val infoTv = TextView(this).apply {
            text = "${meta.width}×${meta.height} • ${dateFmt.format(Date(meta.updatedAt))}"
            textSize = 10f
            setTextColor(colorTextSecondary)
            maxLines = 1
            setPadding(0, dp(2), 0, dp(6))
        }

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        btnRow.addView(miniCardBtn("Edit", colorEmerald, Color.BLACK) {
            openSavedProject(meta)
        })
        btnRow.addView(miniCardBtn("Dup", colorSurface, colorGold) {
            val dup = ProjectRepository.duplicateProject(this, meta.id)
            if (dup != null) {
                toast("Duplicated: ${dup.name}")
                onRefresh()
            } else {
                toast("Failed to duplicate project")
            }
        })
        btnRow.addView(miniCardBtn("Del", colorSurface, Color.parseColor("#F87171")) {
            confirmDeleteProject(meta, onRefresh)
        })

        card.addView(thumbView)
        card.addView(nameTv)
        card.addView(infoTv)
        card.addView(btnRow)
        return card
    }

    private fun miniCardBtn(label: String, bg: Int, fg: Int, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            textSize = 10.5f
            setTextColor(fg)
            gravity = Gravity.CENTER
            setPadding(dp(6), dp(4), dp(6), dp(4))
            background = roundRectDrawable(bg, Color.parseColor("#2A3B34"), 1, 8f)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(4)
            }
            setOnClickListener { onClick() }
        }

    private fun openSavedProject(meta: ProjectMeta) {
        val loaded = ProjectRepository.loadProject(this, meta.id)
        if (loaded != null) {
            val (_, project) = loaded
            canvasView.project = project
            canvasView.selectedLayerId = project.layers.lastOrNull()?.id
            canvasView.resetViewport()
            undoManager.reset(project)
            updateTitleBar()
            refreshUndoRedoButtons()
            refreshActivePanel()
            toast("Opened: ${meta.name}")
        } else {
            toast("Could not load project")
        }
    }

    private fun confirmDeleteProject(meta: ProjectMeta, onDeleted: () -> Unit) {
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Delete Project")
            .setMessage("Delete \"${meta.name}\"? This cannot be undone.")
            .setPositiveButton("Delete") { _, _ ->
                if (ProjectRepository.deleteProject(this, meta.id)) {
                    if (canvasView.project.projectId == meta.id) {
                        canvasView.project.projectId = null
                    }
                    toast("Deleted: ${meta.name}")
                    onDeleted()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showAllProjectsDialog() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(10))
            setBackgroundColor(colorBgDark)
        }

        var localQuery = projectSearchQuery
        val searchInput = EditText(this).apply {
            hint = "Search saved projects..."
            setHintTextColor(colorTextSecondary)
            setTextColor(colorTextPrimary)
            setText(localQuery)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = roundRectDrawable(colorSurfaceAlt, colorEmerald, 1, 10f)
            isSingleLine = true
        }
        root.addView(searchInput, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(10)
        })

        val listContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val scroll = ScrollView(this).apply {
            addView(listContainer)
        }
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(380)))

        fun populate(q: String) {
            listContainer.removeAllViews()
            val items = ProjectRepository.listProjects(this, q)
            if (items.isEmpty()) {
                listContainer.addView(infoText(if (q.isBlank()) "No saved projects yet." else "No projects match \"$q\"."))
                return
            }
            var i = 0
            while (i < items.size) {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                }
                val leftWrap = LinearLayout(this).apply {
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) }
                }
                val meta1 = items[i]
                leftWrap.addView(buildProjectCard(meta1, compact = false) {
                    populate(localQuery)
                    if (activePanel == ActivePanel.HOME) refreshActivePanel()
                })
                row.addView(leftWrap)

                val rightWrap = LinearLayout(this).apply {
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(6) }
                }
                if (i + 1 < items.size) {
                    val meta2 = items[i + 1]
                    rightWrap.addView(buildProjectCard(meta2, compact = false) {
                        populate(localQuery)
                        if (activePanel == ActivePanel.HOME) refreshActivePanel()
                    })
                }
                row.addView(rightWrap)
                listContainer.addView(row)
                i += 2
            }
        }

        populate(localQuery)
        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                localQuery = s?.toString().orEmpty()
                populate(localQuery)
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })

        val dialog = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("My Projects")
            .setView(root)
            .setPositiveButton("Save Current") { _, _ -> showSaveToMyProjectsDialog() }
            .setNegativeButton("Close", null)
            .show()
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun showSaveToMyProjectsDialog() {
        val input = EditText(this).apply {
            setText(canvasView.project.projectName)
            setTextColor(Color.WHITE)
            setHintTextColor(colorTextSecondary)
            hint = "Project name"
            setSelection(text.length)
        }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Save to My Projects")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                val name = input.text.toString().trim().ifEmpty { "Untitled Project" }
                val bmp = canvasView.exportToBitmap(transparentBackground = false)
                val meta = ProjectRepository.saveProject(
                    context = this,
                    project = canvasView.project,
                    name = name,
                    thumbnail = bmp,
                    existingId = canvasView.project.projectId
                )
                bmp.recycle()
                if (meta != null) {
                    updateTitleBar()
                    if (activePanel == ActivePanel.HOME) refreshActivePanel()
                    toast("Saved project: ${meta.name}")
                } else {
                    toast("Failed to save project")
                }
            }
            .setNeutralButton("Save as Copy") { _, _ ->
                val name = input.text.toString().trim().ifEmpty { "Untitled Project" }
                val bmp = canvasView.exportToBitmap(transparentBackground = false)
                val meta = ProjectRepository.saveProject(
                    context = this,
                    project = canvasView.project,
                    name = name,
                    thumbnail = bmp,
                    existingId = null
                )
                bmp.recycle()
                if (meta != null) {
                    updateTitleBar()
                    if (activePanel == ActivePanel.HOME) refreshActivePanel()
                    toast("Saved new copy: ${meta.name}")
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showNewProjectDialog() {
        val labels = PresetsAndQuotes.canvasPresets.map { "${it.label} — ${it.subtitle} (${it.width}×${it.height})" }.toTypedArray()
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("New Project — Choose Canvas Preset")
            .setItems(labels) { _, which ->
                val preset = PresetsAndQuotes.canvasPresets[which]
                val fresh = PainterProject(
                    projectName = "Project ${preset.label}",
                    width = preset.width,
                    height = preset.height
                )
                canvasView.project = fresh
                canvasView.selectedLayerId = null
                canvasView.resetViewport()
                undoManager.reset(fresh)
                updateTitleBar()
                refreshUndoRedoButtons()
                refreshActivePanel()
                toast("Created ${preset.label} canvas (${preset.width}×${preset.height})")
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun applyCanvasSize(newWidth: Int, newHeight: Int, label: String? = null) {
        undoManager.pushSnapshot(canvasView.project)
        canvasView.project.width = newWidth
        canvasView.project.height = newHeight
        canvasView.invalidateDrawCache()
        canvasView.resetViewport()
        updateTitleBar()
        refreshUndoRedoButtons()
        refreshActivePanel()
        val msg = if (label != null) "Canvas set to $label (${newWidth}×${newHeight})" else "Canvas resized to ${newWidth}×${newHeight}"
        toast(msg)
    }

    // ==================== 2. TEXT OPTIONS (PHASE 2 ENHANCED) ====================
    private fun buildTextOptionsPanel() {
        val textLayer = canvasView.getSelectedLayer() as? TextLayer

        // PixelLab Text Action Strip: + Add, Styles, Edit, Remover, Font Import, Copy, To Front, To Back, Quotes
        val topRow = horizontalRow().apply {
            addView(pillButton("+ Text", colorEmerald, Color.BLACK) { addNewTextLayer("New Text") })
            if (textLayer != null) {
                addView(pillButton("Styles", colorGold, Color.BLACK) { showTextStylesDialog(textLayer) })
                addView(pillButton("Edit", colorSurfaceAlt, colorGold) { showEditTextDialog(textLayer) })
                addView(pillButton("Remover", colorSurfaceAlt, Color.parseColor("#F87171")) { showTextRemoverDialog(textLayer) })
                addView(pillButton("Font Import", colorSurfaceAlt, colorEmerald) { launchFontImport() })
                addView(pillButton("Copy", colorSurfaceAlt, colorTextPrimary) { duplicateLayer(textLayer) })
                addView(pillButton("To Front", colorSurfaceAlt, colorTextPrimary) { bringLayerToFront(textLayer) })
                addView(pillButton("To Back", colorSurfaceAlt, colorTextPrimary) { sendLayerToBack(textLayer) })
            } else {
                addView(pillButton("Font Import", colorSurfaceAlt, colorEmerald) { launchFontImport() })
            }
            addView(pillButton("Quotes", colorSurfaceAlt, colorTextPrimary) { showQuotesDialog() })
        }
        optionsContent.addView(wrapHScroll(topRow))

        if (textLayer == null) {
            optionsContent.addView(infoText("Select a text layer on canvas or tap '+ Text' to edit text."))
            return
        }

        val tabs = listOf("Font & Size", "Color", "Stroke & Shadow", "Curve & Space", "Box & Opacity")
        val tabRow = horizontalRow()
        tabs.forEachIndexed { idx, title ->
            val selected = idx == activeTextSubTab
            tabRow.addView(
                pillButton(title, if (selected) colorGold else colorSurfaceAlt, if (selected) Color.BLACK else colorTextPrimary) {
                    activeTextSubTab = idx
                    refreshActivePanel()
                }
            )
        }
        optionsContent.addView(wrapHScroll(tabRow))

        when (activeTextSubTab) {
            0 -> {
                val fontRow = horizontalRow().apply {
                    addView(pillButton("+ Import (.ttf/.otf)", colorEmerald, Color.BLACK) { launchFontImport() })
                    listOf("sans" to "Sans", "serif" to "Serif", "mono" to "Mono").forEach { (key, name) ->
                        val active = textLayer.fontPath == null && textLayer.builtInFontKey == key
                        addView(pillButton(name, if (active) colorGold else colorSurfaceAlt, if (active) Color.BLACK else colorTextPrimary) {
                            mutateText(textLayer) { fontPath = null; builtInFontKey = key }
                            refreshActivePanel()
                        })
                    }
                    getImportedFonts().forEach { fontFile ->
                        val active = textLayer.fontPath == fontFile.absolutePath
                        val btn = pillButton(fontFile.nameWithoutExtension, if (active) colorGold else colorSurfaceAlt, if (active) Color.BLACK else colorTextPrimary) {
                            mutateText(textLayer) { fontPath = fontFile.absolutePath }
                            refreshActivePanel()
                        }
                        btn.setOnLongClickListener {
                            AlertDialog.Builder(this@EditorActivity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                                .setTitle("Delete Imported Font")
                                .setMessage("Remove \"${fontFile.name}\"?")
                                .setPositiveButton("Delete") { _, _ ->
                                    if (textLayer.fontPath == fontFile.absolutePath) {
                                        mutateText(textLayer) { fontPath = null }
                                    }
                                    fontFile.delete()
                                    toast("Removed font")
                                    refreshActivePanel()
                                }
                                .setNegativeButton("Cancel", null)
                                .show()
                            true
                        }
                        addView(btn)
                    }
                }
                optionsContent.addView(wrapHScroll(fontRow))

                optionsContent.addView(sliderRow("Font Size", textLayer.textSize.toInt(), 16, 240) { v ->
                    mutateText(textLayer, pushUndo = false) { textSize = v.toFloat() }
                })

                val styleRow = horizontalRow().apply {
                    addView(pillButton("B", if (textLayer.isBold) colorGold else colorSurfaceAlt, if (textLayer.isBold) Color.BLACK else colorTextPrimary) {
                        mutateText(textLayer) { isBold = !isBold }; refreshActivePanel()
                    })
                    addView(pillButton("I", if (textLayer.isItalic) colorGold else colorSurfaceAlt, if (textLayer.isItalic) Color.BLACK else colorTextPrimary) {
                        mutateText(textLayer) { isItalic = !isItalic }; refreshActivePanel()
                    })
                    addView(pillButton("U", if (textLayer.isUnderline) colorGold else colorSurfaceAlt, if (textLayer.isUnderline) Color.BLACK else colorTextPrimary) {
                        mutateText(textLayer) { isUnderline = !isUnderline }; refreshActivePanel()
                    })
                    addView(pillButton("S", if (textLayer.isStrikethrough) colorGold else colorSurfaceAlt, if (textLayer.isStrikethrough) Color.BLACK else colorTextPrimary) {
                        mutateText(textLayer) { isStrikethrough = !isStrikethrough }; refreshActivePanel()
                    })
                    addView(pillButton("Left", if (textLayer.align == Paint.Align.LEFT) colorEmerald else colorSurfaceAlt, if (textLayer.align == Paint.Align.LEFT) Color.BLACK else colorTextPrimary) {
                        mutateText(textLayer) { align = Paint.Align.LEFT }; refreshActivePanel()
                    })
                    addView(pillButton("Center", if (textLayer.align == Paint.Align.CENTER) colorEmerald else colorSurfaceAlt, if (textLayer.align == Paint.Align.CENTER) Color.BLACK else colorTextPrimary) {
                        mutateText(textLayer) { align = Paint.Align.CENTER }; refreshActivePanel()
                    })
                    addView(pillButton("Right", if (textLayer.align == Paint.Align.RIGHT) colorEmerald else colorSurfaceAlt, if (textLayer.align == Paint.Align.RIGHT) Color.BLACK else colorTextPrimary) {
                        mutateText(textLayer) { align = Paint.Align.RIGHT }; refreshActivePanel()
                    })
                }
                optionsContent.addView(wrapHScroll(styleRow))
            }

            1 -> {
                optionsContent.addView(infoText("Solid Color:"))
                optionsContent.addView(colorSwatchRow(PALETTE_COLORS) { chosen ->
                    mutateText(textLayer) { gradientColors = null; color = chosen }
                })
                optionsContent.addView(infoText("Gradient Presets:"))
                val gradRow = horizontalRow()
                GRADIENT_PRESETS.forEach { (name, pair) ->
                    gradRow.addView(pillButton(name, colorSurfaceAlt, colorGold) {
                        mutateText(textLayer) { gradientColors = pair }
                        refreshActivePanel()
                    })
                }
                optionsContent.addView(wrapHScroll(gradRow))
                if (textLayer.gradientColors != null) {
                    optionsContent.addView(sliderRow("Gradient Angle", textLayer.gradientAngle.toInt(), 0, 360) { v ->
                        mutateText(textLayer, pushUndo = false) { gradientAngle = v.toFloat() }
                    })
                }
            }

            2 -> {
                optionsContent.addView(sliderRow("Stroke Width", textLayer.strokeWidth.toInt(), 0, 28) { v ->
                    mutateText(textLayer, pushUndo = false) { strokeWidth = v.toFloat() }
                })
                optionsContent.addView(colorSwatchRow(PALETTE_COLORS) { chosen ->
                    mutateText(textLayer) { strokeColor = chosen }
                })
                optionsContent.addView(sliderRow("Shadow Blur", textLayer.shadowRadius.toInt(), 0, 35) { v ->
                    mutateText(textLayer, pushUndo = false) { shadowRadius = v.toFloat() }
                })
                optionsContent.addView(colorSwatchRow(PALETTE_COLORS) { chosen ->
                    mutateText(textLayer) { shadowColor = Color.argb(200, Color.red(chosen), Color.green(chosen), Color.blue(chosen)) }
                })
                optionsContent.addView(sliderRow("Shadow X", (textLayer.shadowDx + 25).toInt(), 0, 50) { v ->
                    mutateText(textLayer, pushUndo = false) { shadowDx = (v - 25).toFloat() }
                })
                optionsContent.addView(sliderRow("Shadow Y", (textLayer.shadowDy + 25).toInt(), 0, 50) { v ->
                    mutateText(textLayer, pushUndo = false) { shadowDy = (v - 25).toFloat() }
                })
            }

            3 -> {
                optionsContent.addView(sliderRow("Text Curve", (textLayer.curveStrength + 100).toInt(), 0, 200) { v ->
                    mutateText(textLayer, pushUndo = false) { curveStrength = (v - 100).toFloat() }
                })
                optionsContent.addView(sliderRow("Letter Spacing", ((textLayer.letterSpacing + 0.1f) * 100).toInt(), 0, 90) { v ->
                    mutateText(textLayer, pushUndo = false) { letterSpacing = (v / 100f) - 0.1f }
                })
                optionsContent.addView(sliderRow("Line Spacing", (textLayer.lineSpacingMultiplier * 100).toInt(), 80, 250) { v ->
                    mutateText(textLayer, pushUndo = false) { lineSpacingMultiplier = v / 100f }
                })
                optionsContent.addView(sliderRow("Rotation", (textLayer.rotation.toInt() + 180).coerceIn(0, 360), 0, 360) { v ->
                    mutateText(textLayer, pushUndo = false) { rotation = (v - 180).toFloat() }
                })
            }

            4 -> {
                optionsContent.addView(sliderRow("Opacity", textLayer.opacity, 15, 255) { v ->
                    mutateText(textLayer, pushUndo = false) { opacity = v }
                })
                optionsContent.addView(switchRow("Background Box", textLayer.bgEnabled) { checked ->
                    mutateText(textLayer) { bgEnabled = checked }
                    refreshActivePanel()
                })
                if (textLayer.bgEnabled) {
                    optionsContent.addView(colorSwatchRow(PALETTE_COLORS) { chosen ->
                        mutateText(textLayer) { bgColor = Color.argb(215, Color.red(chosen), Color.green(chosen), Color.blue(chosen)) }
                    })
                    optionsContent.addView(sliderRow("Box Padding", textLayer.bgPaddingH.toInt(), 8, 80) { v ->
                        mutateText(textLayer, pushUndo = false) {
                            bgPaddingH = v.toFloat()
                            bgPaddingV = v * 0.6f
                        }
                    })
                    optionsContent.addView(sliderRow("Corner Radius", textLayer.bgCornerRadius.toInt(), 0, 60) { v ->
                        mutateText(textLayer, pushUndo = false) { bgCornerRadius = v.toFloat() }
                    })
                }
            }
        }
    }

    private fun launchFontImport() {
        importFontLauncher.launch(arrayOf("font/ttf", "font/otf", "application/x-font-ttf", "application/octet-stream", "*/*"))
    }

    private fun showTextStylesDialog(layer: TextLayer) {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(10))
            setBackgroundColor(colorBgDark)
        }
        val listWrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply { addView(listWrap) }
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(340)))

        var dlg: AlertDialog? = null

        fun populateStyles() {
            listWrap.removeAllViews()
            listWrap.addView(sectionTitle("Built-in Styles"))
            PresetsAndQuotes.textStylePresets.forEach { preset ->
                val item = pillButton(preset.title, colorSurfaceAlt, colorGold) {
                    undoManager.pushSnapshot(canvasView.project)
                    preset.applyTo(layer)
                    canvasView.invalidate()
                    refreshUndoRedoButtons()
                    refreshActivePanel()
                    dlg?.dismiss()
                    toast("Applied style: ${preset.title}")
                }
                item.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(6)
                }
                listWrap.addView(item)
            }

            val saved = TextStyleStore.listStyles(this)
            listWrap.addView(sectionTitle("My Saved Styles (${saved.size})"))
            if (saved.isEmpty()) {
                listWrap.addView(infoText("Tap 'Save Current' below to save this text style for reuse."))
            } else {
                saved.forEach { style ->
                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(dp(10), dp(6), dp(8), dp(6))
                        background = roundRectDrawable(colorSurfaceAlt, colorEmerald, 1, 10f)
                        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                            bottomMargin = dp(6)
                        }
                    }
                    val tv = TextView(this).apply {
                        text = style.name
                        textSize = 13f
                        setTextColor(colorTextPrimary)
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        setOnClickListener {
                            undoManager.pushSnapshot(canvasView.project)
                            style.applyTo(layer)
                            canvasView.invalidate()
                            refreshUndoRedoButtons()
                            refreshActivePanel()
                            dlg?.dismiss()
                            toast("Applied: ${style.name}")
                        }
                    }
                    val del = smallActionBtn("🗑") {
                        TextStyleStore.deleteStyle(this, style.id)
                        populateStyles()
                        toast("Deleted saved style")
                    }
                    row.addView(tv)
                    row.addView(del)
                    listWrap.addView(row)
                }
            }
        }

        populateStyles()

        dlg = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Text Styles")
            .setView(root)
            .setPositiveButton("Save Current") { _, _ ->
                val nameInput = EditText(this).apply {
                    hint = "Style name"
                    setHintTextColor(colorTextSecondary)
                    setTextColor(Color.WHITE)
                    setText("Style ${TextStyleStore.listStyles(this@EditorActivity).size + 1}")
                }
                AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle("Save Text Style")
                    .setView(nameInput)
                    .setPositiveButton("Save") { _, _ ->
                        val saved = TextStyleStore.saveStyle(this, nameInput.text.toString(), layer)
                        toast("Saved style: ${saved.name}")
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showTextRemoverDialog(layer: TextLayer) {
        val options = arrayOf(
            "Reset All Text Formatting (Clean Style)",
            "Remove Stroke & Shadow",
            "Remove Background Box",
            "Reset Curve & Spacing",
            "Delete Text Layer"
        )
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Text Remover")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> {
                        mutateText(layer) { resetFormatting() }
                        refreshActivePanel()
                        toast("Text formatting cleared")
                    }
                    1 -> {
                        mutateText(layer) { strokeWidth = 0f; shadowRadius = 0f }
                        refreshActivePanel()
                        toast("Stroke & shadow removed")
                    }
                    2 -> {
                        mutateText(layer) { bgEnabled = false }
                        refreshActivePanel()
                        toast("Background box removed")
                    }
                    3 -> {
                        mutateText(layer) { curveStrength = 0f; letterSpacing = 0f; lineSpacingMultiplier = 1.15f }
                        refreshActivePanel()
                        toast("Curve & spacing reset")
                    }
                    4 -> deleteLayer(layer)
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ==================== 3. ADD OBJECTS PANEL (PHASE 2 COMPLETE) ====================
    private fun buildAddOptionsPanel() {
        val tabRow = horizontalRow()
        AddSubTool.values().forEach { tool ->
            val selected = tool == activeAddTool
            tabRow.addView(
                pillButton(tool.label, if (selected) colorGold else colorSurfaceAlt, if (selected) Color.BLACK else colorTextPrimary) {
                    activeAddTool = tool
                    syncInteractiveCanvasModes()
                    refreshActivePanel()
                }
            )
        }
        optionsContent.addView(wrapHScroll(tabRow))

        when (activeAddTool) {
            AddSubTool.TABLE -> buildTableOptionsPanel()
            AddSubTool.STICKERS -> buildStickerOptionsPanel()
            AddSubTool.IMPORT -> buildImageOptionsPanel()
            AddSubTool.DRAW -> buildDrawOptionsPanel()
            AddSubTool.SHAPES -> buildShapeOptionsPanel()
            AddSubTool.BEZIER -> buildBezierOptionsPanel()
            AddSubTool.ARROW -> buildArrowOptionsPanel()
        }
    }

    // ---------- 3A. TABLE TOOL ----------
    private fun buildTableOptionsPanel() {
        val table = canvasView.getSelectedLayer() as? TableLayer
        val topRow = horizontalRow().apply {
            addView(pillButton("+ Add Table", colorEmerald, Color.BLACK) {
                val layer = TableLayer(
                    id = UUID.randomUUID().toString(),
                    name = "Table",
                    x = canvasView.project.width / 2f,
                    y = canvasView.project.height / 2f
                )
                addLayerAndSelect(layer)
            })
            if (table != null) {
                addView(pillButton("Edit Cells", colorGold, Color.BLACK) { showEditTableCellsDialog(table) })
                addView(pillButton("Row +", colorSurfaceAlt, colorTextPrimary) {
                    if (table.rows < 10) {
                        undoManager.pushSnapshot(canvasView.project)
                        table.rows++
                        table.ensureGridSize()
                        canvasView.invalidate()
                        refreshUndoRedoButtons()
                        refreshActivePanel()
                    }
                })
                addView(pillButton("Row -", colorSurfaceAlt, colorTextPrimary) {
                    if (table.rows > 1) {
                        undoManager.pushSnapshot(canvasView.project)
                        table.rows--
                        table.ensureGridSize()
                        canvasView.invalidate()
                        refreshUndoRedoButtons()
                        refreshActivePanel()
                    }
                })
                addView(pillButton("Col +", colorSurfaceAlt, colorTextPrimary) {
                    if (table.cols < 8) {
                        undoManager.pushSnapshot(canvasView.project)
                        table.cols++
                        table.ensureGridSize()
                        canvasView.invalidate()
                        refreshUndoRedoButtons()
                        refreshActivePanel()
                    }
                })
                addView(pillButton("Col -", colorSurfaceAlt, colorTextPrimary) {
                    if (table.cols > 1) {
                        undoManager.pushSnapshot(canvasView.project)
                        table.cols--
                        table.ensureGridSize()
                        canvasView.invalidate()
                        refreshUndoRedoButtons()
                        refreshActivePanel()
                    }
                })
                appendLayerOrderActions(this, table)
            }
        }
        optionsContent.addView(wrapHScroll(topRow))

        if (table == null) {
            optionsContent.addView(infoText("Tap '+ Add Table' to insert a customizable table, or select a table on canvas."))
            return
        }

        optionsContent.addView(infoText("Grid: ${table.rows} rows × ${table.cols} columns"))
        optionsContent.addView(switchRow("Highlight Header Row", table.headerRow) { checked ->
            undoManager.pushSnapshot(canvasView.project)
            table.headerRow = checked
            canvasView.invalidate()
            refreshUndoRedoButtons()
        })
        optionsContent.addView(sliderRow("Width", table.width.toInt(), 200, 1040) { v ->
            table.width = v.toFloat(); canvasView.invalidate()
        })
        optionsContent.addView(sliderRow("Height", table.height.toInt(), 120, 960) { v ->
            table.height = v.toFloat(); canvasView.invalidate()
        })
        optionsContent.addView(sliderRow("Text Size", table.textSize.toInt(), 14, 72) { v ->
            table.textSize = v.toFloat(); canvasView.invalidate()
        })
        optionsContent.addView(sliderRow("Border Width", table.borderWidth.toInt(), 0, 14) { v ->
            table.borderWidth = v.toFloat(); canvasView.invalidate()
        })
        optionsContent.addView(infoText("Header Color:"))
        optionsContent.addView(colorSwatchRow(PALETTE_COLORS) { c ->
            undoManager.pushSnapshot(canvasView.project)
            table.headerBgColor = c
            canvasView.invalidate()
            refreshUndoRedoButtons()
        })
        optionsContent.addView(infoText("Border Color:"))
        optionsContent.addView(colorSwatchRow(PALETTE_COLORS) { c ->
            undoManager.pushSnapshot(canvasView.project)
            table.borderColor = c
            canvasView.invalidate()
            refreshUndoRedoButtons()
        })
        optionsContent.addView(infoText("Text Color:"))
        optionsContent.addView(colorSwatchRow(PALETTE_COLORS) { c ->
            undoManager.pushSnapshot(canvasView.project)
            table.textColor = c
            canvasView.invalidate()
            refreshUndoRedoButtons()
        })
    }

    private fun showEditTableCellsDialog(table: TableLayer) {
        table.ensureGridSize()
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setBackgroundColor(colorBgDark)
        }
        val inputs = mutableListOf<MutableList<EditText>>()
        for (r in 0 until table.rows) {
            container.addView(sectionTitle(if (table.headerRow && r == 0) "Header Row" else "Row ${r + 1}"))
            val rowLayout = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            val rowInputs = mutableListOf<EditText>()
            for (c in 0 until table.cols) {
                val et = EditText(this).apply {
                    setText(table.cells[r][c])
                    setTextColor(Color.WHITE)
                    setHintTextColor(colorTextSecondary)
                    hint = "R${r + 1}C${c + 1}"
                    textSize = 12f
                    isSingleLine = true
                    setPadding(dp(6), dp(6), dp(6), dp(6))
                    background = roundRectDrawable(colorSurfaceAlt, Color.parseColor("#2A3B34"), 1, 6f)
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginEnd = dp(4)
                    }
                }
                rowInputs.add(et)
                rowLayout.addView(et)
            }
            inputs.add(rowInputs)
            container.addView(rowLayout)
        }
        val scroll = ScrollView(this).apply { addView(container) }
        val dialog = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Edit Table Cells")
            .setView(scroll)
            .setPositiveButton("Apply") { _, _ ->
                undoManager.pushSnapshot(canvasView.project)
                for (r in 0 until table.rows) {
                    for (c in 0 until table.cols) {
                        table.cells[r][c] = inputs[r][c].text.toString()
                    }
                }
                canvasView.invalidate()
                refreshUndoRedoButtons()
                toast("Table updated")
            }
            .setNegativeButton("Cancel", null)
            .show()
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    // ---------- 3B. STICKERS CATEGORIES ----------
    private fun buildStickerOptionsPanel() {
        val cats = PresetsAndQuotes.stickerCategories
        val catRow = horizontalRow()
        cats.forEachIndexed { idx, cat ->
            val selected = idx == activeStickerCategoryIdx
            catRow.addView(
                pillButton("${cat.icon} ${cat.name}", if (selected) colorEmerald else colorSurfaceAlt, if (selected) Color.BLACK else colorTextPrimary) {
                    activeStickerCategoryIdx = idx
                    refreshActivePanel()
                }
            )
        }
        optionsContent.addView(wrapHScroll(catRow))

        val currentCat = cats.getOrElse(activeStickerCategoryIdx) { cats.first() }
        val stickerRow = horizontalRow()
        currentCat.items.forEach { symbol ->
            val btn = TextView(this).apply {
                text = symbol
                textSize = 26f
                setPadding(dp(11), dp(7), dp(11), dp(7))
                background = roundRectDrawable(colorSurfaceAlt, colorEmerald, 1, 12f)
                setOnClickListener {
                    val layer = StickerLayer(
                        id = UUID.randomUUID().toString(),
                        name = "${currentCat.name} $symbol",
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

        val sticker = canvasView.getSelectedLayer() as? StickerLayer ?: return
        val actRow = horizontalRow().apply { appendLayerOrderActions(this, sticker) }
        optionsContent.addView(wrapHScroll(actRow))
        optionsContent.addView(sliderRow("Size", sticker.size.toInt(), 48, 360) { v ->
            sticker.size = v.toFloat(); canvasView.invalidate()
        })
        optionsContent.addView(sliderRow("Opacity", sticker.opacity, 15, 255) { v ->
            sticker.opacity = v; canvasView.invalidate()
        })
    }

    // ---------- 3C. IMPORT IMAGE ----------
    private fun buildImageOptionsPanel() {
        val imgLayer = canvasView.getSelectedLayer() as? ImageLayer
        val row = horizontalRow().apply {
            addView(pillButton("+ Import from Gallery", colorEmerald, Color.BLACK) {
                pickImageLauncher.launch("image/*")
            })
            if (imgLayer != null) {
                addView(pillButton("Flip H", if (imgLayer.flipH) colorGold else colorSurfaceAlt, if (imgLayer.flipH) Color.BLACK else colorTextPrimary) {
                    undoManager.pushSnapshot(canvasView.project)
                    imgLayer.flipH = !imgLayer.flipH
                    canvasView.invalidate()
                    refreshUndoRedoButtons()
                    refreshActivePanel()
                })
                addView(pillButton("Flip V", if (imgLayer.flipV) colorGold else colorSurfaceAlt, if (imgLayer.flipV) Color.BLACK else colorTextPrimary) {
                    undoManager.pushSnapshot(canvasView.project)
                    imgLayer.flipV = !imgLayer.flipV
                    canvasView.invalidate()
                    refreshUndoRedoButtons()
                    refreshActivePanel()
                })
                appendLayerOrderActions(this, imgLayer)
            }
        }
        optionsContent.addView(wrapHScroll(row))

        if (imgLayer == null) {
            optionsContent.addView(infoText("Import photos, logos, or transparent PNGs from your gallery."))
            return
        }
        optionsContent.addView(sliderRow("Opacity", imgLayer.opacity, 15, 255) { v ->
            imgLayer.opacity = v; canvasView.invalidate()
        })
        optionsContent.addView(sliderRow("Corner Radius", imgLayer.cornerRadius.toInt(), 0, 180) { v ->
            imgLayer.cornerRadius = v.toFloat(); canvasView.invalidate()
        })
        optionsContent.addView(sliderRow("Border Width", imgLayer.borderWidth.toInt(), 0, 28) { v ->
            imgLayer.borderWidth = v.toFloat(); canvasView.invalidate()
        })
        if (imgLayer.borderWidth > 0f) {
            optionsContent.addView(colorSwatchRow(PALETTE_COLORS) { c ->
                undoManager.pushSnapshot(canvasView.project)
                imgLayer.borderColor = c
                canvasView.invalidate()
                refreshUndoRedoButtons()
            })
        }
    }

    // ---------- 3D. DRAW TOOL (NORMAL / NEON / BLUR / DASHED / ERASER) ----------
    private fun buildDrawOptionsPanel() {
        val modeRow = horizontalRow().apply {
            BrushMode.values().forEach { mode ->
                val active = !canvasView.isEraser && canvasView.brushMode == mode
                addView(pillButton(mode.label, if (active) colorEmerald else colorSurfaceAlt, if (active) Color.BLACK else colorTextPrimary) {
                    canvasView.isEraser = false
                    canvasView.brushMode = mode
                    refreshActivePanel()
                })
            }
            addView(pillButton("Eraser", if (canvasView.isEraser) colorGold else colorSurfaceAlt, if (canvasView.isEraser) Color.BLACK else colorTextPrimary) {
                canvasView.isEraser = true
                refreshActivePanel()
            })
            addView(pillButton("Undo Stroke", colorSurfaceAlt, colorTextPrimary) {
                val dl = canvasView.project.layers.lastOrNull { it is DrawLayer } as? DrawLayer
                if (dl != null && dl.strokes.isNotEmpty()) {
                    undoManager.pushSnapshot(canvasView.project)
                    dl.strokes.removeAt(dl.strokes.lastIndex)
                    canvasView.invalidateDrawCache(dl.id)
                    refreshUndoRedoButtons()
                }
            })
            addView(pillButton("Clear", colorSurfaceAlt, Color.parseColor("#F87171")) {
                val dl = canvasView.project.layers.lastOrNull { it is DrawLayer } as? DrawLayer
                if (dl != null && dl.strokes.isNotEmpty()) {
                    undoManager.pushSnapshot(canvasView.project)
                    dl.strokes.clear()
                    canvasView.invalidateDrawCache(dl.id)
                    refreshUndoRedoButtons()
                    toast("Drawing cleared")
                }
            })
        }
        optionsContent.addView(wrapHScroll(modeRow))

        optionsContent.addView(sliderRow("Brush Size", canvasView.brushSize.toInt(), 3, 96) { v ->
            canvasView.brushSize = v.toFloat()
        })
        if (!canvasView.isEraser) {
            if (canvasView.brushMode == BrushMode.NEON || canvasView.brushMode == BrushMode.BLUR) {
                val radiusLabel = if (canvasView.brushMode == BrushMode.NEON) "Neon Glow" else "Blur Radius"
                optionsContent.addView(sliderRow(radiusLabel, canvasView.brushBlurRadius.toInt(), 4, 48) { v ->
                    canvasView.brushBlurRadius = v.toFloat()
                })
            }
            optionsContent.addView(sliderRow("Opacity", canvasView.brushAlpha, 25, 255) { v ->
                canvasView.brushAlpha = v
            })
            optionsContent.addView(colorSwatchRow(PALETTE_COLORS) { chosen ->
                canvasView.brushColor = chosen
            })
        }
    }

    // ---------- 3E. SHAPES (~42 VECTOR SHAPES + STROKE STYLES) ----------
    private fun buildShapeOptionsPanel() {
        val shape = canvasView.getSelectedLayer() as? ShapeLayer
        val topRow = horizontalRow().apply {
            addView(pillButton("+ All ${ShapeType.values().size} Shapes", colorEmerald, Color.BLACK) {
                showShapePickerDialog(replaceTarget = null)
            })
            if (shape != null) {
                addView(pillButton("Change Shape", colorGold, Color.BLACK) {
                    showShapePickerDialog(replaceTarget = shape)
                })
                appendLayerOrderActions(this, shape)
            }
        }
        optionsContent.addView(wrapHScroll(topRow))

        // Quick shape strip (popular shapes)
        val quickRow = horizontalRow()
        listOf(
            ShapeType.RECT, ShapeType.ROUNDED_RECT, ShapeType.CIRCLE, ShapeType.TRIANGLE,
            ShapeType.STAR, ShapeType.HEART, ShapeType.HEXAGON, ShapeType.CRESCENT,
            ShapeType.SPEECH_BUBBLE, ShapeType.SHIELD, ShapeType.BADGE, ShapeType.CROWN
        ).forEach { type ->
            val chip = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(6), dp(4), dp(6), dp(4))
                background = roundRectDrawable(colorSurfaceAlt, Color.parseColor("#2A3B34"), 1, 8f)
                layoutParams = LinearLayout.LayoutParams(dp(56), ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = dp(6)
                }
                setOnClickListener { addShapeLayer(type) }
            }
            chip.addView(ShapePreviewView(this, type, colorEmerald, colorGold).apply {
                layoutParams = LinearLayout.LayoutParams(dp(34), dp(34))
            })
            chip.addView(TextView(this).apply {
                text = type.label
                textSize = 9f
                setTextColor(colorTextSecondary)
                maxLines = 1
                gravity = Gravity.CENTER
            })
            quickRow.addView(chip)
        }
        optionsContent.addView(wrapHScroll(quickRow))

        if (shape == null) {
            optionsContent.addView(infoText("Tap any shape or 'All ${ShapeType.values().size} Shapes' to add a vector shape."))
            return
        }

        optionsContent.addView(switchRow("Fill Shape", shape.fillEnabled) { checked ->
            undoManager.pushSnapshot(canvasView.project)
            shape.fillEnabled = checked
            canvasView.invalidate()
            refreshUndoRedoButtons()
            refreshActivePanel()
        })
        if (shape.fillEnabled) {
            optionsContent.addView(colorSwatchRow(PALETTE_COLORS) { chosen ->
                undoManager.pushSnapshot(canvasView.project)
                shape.gradientColors = null
                shape.fillColor = chosen
                canvasView.invalidate()
                refreshUndoRedoButtons()
            })
            val gradRow = horizontalRow()
            GRADIENT_PRESETS.forEach { (name, pair) ->
                gradRow.addView(pillButton(name, colorSurfaceAlt, colorGold) {
                    undoManager.pushSnapshot(canvasView.project)
                    shape.gradientColors = pair
                    canvasView.invalidate()
                    refreshUndoRedoButtons()
                })
            }
            optionsContent.addView(wrapHScroll(gradRow))
        }

        optionsContent.addView(sliderRow("Width", shape.width.toInt(), 60, 1040) { v ->
            shape.width = v.toFloat(); canvasView.invalidate()
        })
        optionsContent.addView(sliderRow("Height", shape.height.toInt(), 60, 1040) { v ->
            shape.height = v.toFloat(); canvasView.invalidate()
        })
        if (shape.shapeType == ShapeType.ROUNDED_RECT) {
            optionsContent.addView(sliderRow("Corner Radius", shape.cornerRadius.toInt(), 0, 180) { v ->
                shape.cornerRadius = v.toFloat(); canvasView.invalidate()
            })
        }
        optionsContent.addView(sliderRow("Opacity", shape.opacity, 15, 255) { v ->
            shape.opacity = v; canvasView.invalidate()
        })
        optionsContent.addView(sliderRow("Stroke Width", shape.strokeWidth.toInt(), 0, 32) { v ->
            shape.strokeWidth = v.toFloat(); canvasView.invalidate()
        })
        optionsContent.addView(infoText("Stroke Style:"))
        optionsContent.addView(strokeStyleRow(shape.strokeStyle) { st ->
            undoManager.pushSnapshot(canvasView.project)
            shape.strokeStyle = st
            if (shape.strokeWidth <= 0f) shape.strokeWidth = 6f
            canvasView.invalidate()
            refreshUndoRedoButtons()
            refreshActivePanel()
        })
        optionsContent.addView(infoText("Stroke Color:"))
        optionsContent.addView(colorSwatchRow(PALETTE_COLORS) { c ->
            undoManager.pushSnapshot(canvasView.project)
            shape.strokeColor = c
            if (shape.strokeWidth <= 0f) shape.strokeWidth = 6f
            canvasView.invalidate()
            refreshUndoRedoButtons()
        })
    }

    private fun addShapeLayer(type: ShapeType) {
        val isSquareish = type !in listOf(ShapeType.RECT, ShapeType.ROUNDED_RECT, ShapeType.PILL, ShapeType.BADGE, ShapeType.BANNER_TAG)
        val w = if (isSquareish) 360f else 520f
        val h = if (isSquareish) 360f else 280f
        val layer = ShapeLayer(
            id = UUID.randomUUID().toString(),
            name = type.label,
            shapeType = type,
            width = w,
            height = h,
            x = canvasView.project.width / 2f,
            y = canvasView.project.height / 2f,
            fillColor = colorEmerald
        )
        addLayerAndSelect(layer)
    }

    private fun showShapePickerDialog(replaceTarget: ShapeLayer?) {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(8))
            setBackgroundColor(colorBgDark)
        }
        val shapes = ShapeType.values()
        var dlg: AlertDialog? = null
        val cols = 4
        var i = 0
        while (i < shapes.size) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(8)
                }
            }
            for (c in 0 until cols) {
                if (i + c < shapes.size) {
                    val type = shapes[i + c]
                    val cell = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER
                        setPadding(dp(4), dp(6), dp(4), dp(6))
                        background = roundRectDrawable(colorSurfaceAlt, Color.parseColor("#2A3B34"), 1, 10f)
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                            marginEnd = if (c < cols - 1) dp(6) else 0
                        }
                        setOnClickListener {
                            if (replaceTarget != null) {
                                undoManager.pushSnapshot(canvasView.project)
                                replaceTarget.shapeType = type
                                replaceTarget.name = type.label
                                canvasView.invalidate()
                                refreshUndoRedoButtons()
                                refreshActivePanel()
                            } else {
                                addShapeLayer(type)
                            }
                            dlg?.dismiss()
                        }
                    }
                    cell.addView(ShapePreviewView(this, type, colorEmerald, colorGold).apply {
                        layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
                    })
                    cell.addView(TextView(this).apply {
                        text = type.label
                        textSize = 9.5f
                        setTextColor(colorTextPrimary)
                        maxLines = 1
                        gravity = Gravity.CENTER
                        setPadding(0, dp(3), 0, 0)
                    })
                    row.addView(cell)
                } else {
                    row.addView(View(this).apply {
                        layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
                    })
                }
            }
            root.addView(row)
            i += cols
        }
        val scroll = ScrollView(this).apply { addView(root) }
        dlg = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Shapes (${shapes.size} Vector Shapes)")
            .setView(scroll)
            .setNegativeButton("Close", null)
            .show()
        dlg.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    // ---------- 3F. BEZIER TOOL (INTERACTIVE CONTROL POINTS) ----------
    private fun buildBezierOptionsPanel() {
        val bez = canvasView.getSelectedLayer() as? BezierLayer
        val topRow = horizontalRow().apply {
            addView(pillButton("+ New Bezier", colorEmerald, Color.BLACK) {
                val layer = BezierLayer(
                    id = UUID.randomUUID().toString(),
                    name = "Bezier",
                    x = canvasView.project.width / 2f,
                    y = canvasView.project.height / 2f
                )
                canvasView.isBezierEditMode = true
                canvasView.isBezierAddPointMode = false
                addLayerAndSelect(layer)
            })
            if (bez != null) {
                addView(pillButton(
                    if (canvasView.isBezierEditMode) "Edit Points: ON" else "Edit Points",
                    if (canvasView.isBezierEditMode) colorGold else colorSurfaceAlt,
                    if (canvasView.isBezierEditMode) Color.BLACK else colorTextPrimary
                ) {
                    canvasView.isBezierEditMode = !canvasView.isBezierEditMode
                    if (!canvasView.isBezierEditMode) canvasView.isBezierAddPointMode = false
                    canvasView.invalidate()
                    refreshActivePanel()
                })
                addView(pillButton(
                    if (canvasView.isBezierAddPointMode) "Tap Canvas: ON" else "Tap to Add Pt",
                    if (canvasView.isBezierAddPointMode) colorEmerald else colorSurfaceAlt,
                    if (canvasView.isBezierAddPointMode) Color.BLACK else colorTextPrimary
                ) {
                    canvasView.isBezierEditMode = true
                    canvasView.isBezierAddPointMode = !canvasView.isBezierAddPointMode
                    canvasView.invalidate()
                    refreshActivePanel()
                })
                addView(pillButton("+ Point", colorSurfaceAlt, colorTextPrimary) {
                    undoManager.pushSnapshot(canvasView.project)
                    val last = bez.points.lastOrNull() ?: BezierNode(0f, 0f)
                    bez.points.add(BezierNode(last.x + 80f, last.y + (if (bez.points.size % 2 == 0) -70f else 70f)))
                    canvasView.invalidate()
                    refreshUndoRedoButtons()
                    refreshActivePanel()
                })
                addView(pillButton("- Point", colorSurfaceAlt, colorTextPrimary) {
                    if (bez.points.size > 2) {
                        undoManager.pushSnapshot(canvasView.project)
                        bez.points.removeAt(bez.points.lastIndex)
                        canvasView.invalidate()
                        refreshUndoRedoButtons()
                        refreshActivePanel()
                    }
                })
                appendLayerOrderActions(this, bez)
            }
        }
        optionsContent.addView(wrapHScroll(topRow))

        if (bez == null) {
            optionsContent.addView(infoText("Tap '+ New Bezier' to draw smooth editable vector curves. Drag gold handles on canvas to reshape."))
            return
        }

        optionsContent.addView(infoText("Points: ${bez.points.size} • ${if (canvasView.isBezierEditMode) "Drag gold points on canvas" else "Enable 'Edit Points' to drag nodes"}"))
        optionsContent.addView(switchRow("Smooth Curve", bez.isSmooth) { checked ->
            undoManager.pushSnapshot(canvasView.project)
            bez.isSmooth = checked
            canvasView.invalidate()
            refreshUndoRedoButtons()
        })
        optionsContent.addView(switchRow("Close Path", bez.isClosed) { checked ->
            undoManager.pushSnapshot(canvasView.project)
            bez.isClosed = checked
            canvasView.invalidate()
            refreshUndoRedoButtons()
        })
        optionsContent.addView(switchRow("Fill Area", bez.fillEnabled) { checked ->
            undoManager.pushSnapshot(canvasView.project)
            bez.fillEnabled = checked
            if (checked) bez.isClosed = true
            canvasView.invalidate()
            refreshUndoRedoButtons()
            refreshActivePanel()
        })
        if (bez.fillEnabled) {
            optionsContent.addView(infoText("Fill Color:"))
            optionsContent.addView(colorSwatchRow(PALETTE_COLORS) { c ->
                undoManager.pushSnapshot(canvasView.project)
                bez.fillColor = Color.argb(175, Color.red(c), Color.green(c), Color.blue(c))
                canvasView.invalidate()
                refreshUndoRedoButtons()
            })
        }
        optionsContent.addView(sliderRow("Stroke Width", bez.strokeWidth.toInt(), 0, 36) { v ->
            bez.strokeWidth = v.toFloat(); canvasView.invalidate()
        })
        optionsContent.addView(sliderRow("Curve Tension", (bez.tension * 100).toInt(), 10, 80) { v ->
            bez.tension = v / 100f; canvasView.invalidate()
        })
        optionsContent.addView(infoText("Stroke Style:"))
        optionsContent.addView(strokeStyleRow(bez.strokeStyle) { st ->
            undoManager.pushSnapshot(canvasView.project)
            bez.strokeStyle = st
            canvasView.invalidate()
            refreshUndoRedoButtons()
            refreshActivePanel()
        })
        optionsContent.addView(infoText("Stroke Color:"))
        optionsContent.addView(colorSwatchRow(PALETTE_COLORS) { c ->
            undoManager.pushSnapshot(canvasView.project)
            bez.strokeColor = c
            canvasView.invalidate()
            refreshUndoRedoButtons()
        })
    }

    // ---------- 3G. ARROW TOOL ----------
    private fun buildArrowOptionsPanel() {
        val arrow = canvasView.getSelectedLayer() as? ArrowLayer
        val topRow = horizontalRow().apply {
            addView(pillButton("+ New Arrow", colorEmerald, Color.BLACK) {
                val layer = ArrowLayer(
                    id = UUID.randomUUID().toString(),
                    name = "Arrow",
                    x = canvasView.project.width / 2f,
                    y = canvasView.project.height / 2f
                )
                addLayerAndSelect(layer)
            })
            if (arrow != null) {
                appendLayerOrderActions(this, arrow)
            }
        }
        optionsContent.addView(wrapHScroll(topRow))

        if (arrow == null) {
            optionsContent.addView(infoText("Tap '+ New Arrow' to add straight or curved customizable arrows."))
            return
        }

        optionsContent.addView(infoText("End Head Style:"))
        val endHeadRow = horizontalRow()
        ArrowHeadStyle.values().forEach { style ->
            val sel = arrow.endHead == style
            endHeadRow.addView(pillButton(style.label, if (sel) colorGold else colorSurfaceAlt, if (sel) Color.BLACK else colorTextPrimary) {
                undoManager.pushSnapshot(canvasView.project)
                arrow.endHead = style
                canvasView.invalidate()
                refreshUndoRedoButtons()
                refreshActivePanel()
            })
        }
        optionsContent.addView(wrapHScroll(endHeadRow))

        optionsContent.addView(infoText("Start Head Style:"))
        val startHeadRow = horizontalRow()
        ArrowHeadStyle.values().forEach { style ->
            val sel = arrow.startHead == style
            startHeadRow.addView(pillButton(style.label, if (sel) colorEmerald else colorSurfaceAlt, if (sel) Color.BLACK else colorTextPrimary) {
                undoManager.pushSnapshot(canvasView.project)
                arrow.startHead = style
                canvasView.invalidate()
                refreshUndoRedoButtons()
                refreshActivePanel()
            })
        }
        optionsContent.addView(wrapHScroll(startHeadRow))

        optionsContent.addView(sliderRow("Length", arrow.length.toInt(), 80, 960) { v ->
            arrow.length = v.toFloat(); canvasView.invalidate()
        })
        optionsContent.addView(sliderRow("Line Width", arrow.lineWidth.toInt(), 4, 48) { v ->
            arrow.lineWidth = v.toFloat(); canvasView.invalidate()
        })
        optionsContent.addView(sliderRow("Head Size", arrow.headSize.toInt(), 18, 140) { v ->
            arrow.headSize = v.toFloat(); canvasView.invalidate()
        })
        optionsContent.addView(sliderRow("Curve Bend", (arrow.curveAmount + 240).toInt(), 0, 480) { v ->
            arrow.curveAmount = (v - 240).toFloat(); canvasView.invalidate()
        })
        optionsContent.addView(sliderRow("Outline", arrow.outlineWidth.toInt(), 0, 16) { v ->
            arrow.outlineWidth = v.toFloat(); canvasView.invalidate()
        })
        optionsContent.addView(infoText("Stroke Style:"))
        optionsContent.addView(strokeStyleRow(arrow.strokeStyle) { st ->
            undoManager.pushSnapshot(canvasView.project)
            arrow.strokeStyle = st
            canvasView.invalidate()
            refreshUndoRedoButtons()
            refreshActivePanel()
        })
        optionsContent.addView(infoText("Arrow Color:"))
        optionsContent.addView(colorSwatchRow(PALETTE_COLORS) { c ->
            undoManager.pushSnapshot(canvasView.project)
            arrow.color = c
            canvasView.invalidate()
            refreshUndoRedoButtons()
        })
    }

    private fun strokeStyleRow(current: StrokeStyle, onSelect: (StrokeStyle) -> Unit): View {
        val row = horizontalRow()
        StrokeStyle.values().forEach { style ->
            val sel = current == style
            row.addView(pillButton(style.label, if (sel) colorGold else colorSurfaceAlt, if (sel) Color.BLACK else colorTextPrimary) {
                onSelect(style)
            })
        }
        return wrapHScroll(row)
    }

    // ==================== 4. BACKGROUND & EFFECTS PANEL ====================
    private fun buildBackgroundOptionsPanel() {
        val tabs = listOf("Color & Gradient", "Image & Size", "Filters")
        val tabRow = horizontalRow()
        tabs.forEachIndexed { idx, title ->
            val selected = idx == activeBgSubTab
            tabRow.addView(
                pillButton(title, if (selected) colorGold else colorSurfaceAlt, if (selected) Color.BLACK else colorTextPrimary) {
                    activeBgSubTab = idx
                    refreshActivePanel()
                }
            )
        }
        optionsContent.addView(wrapHScroll(tabRow))

        when (activeBgSubTab) {
            0 -> {
                val actionRow = horizontalRow().apply {
                    addView(pillButton("Transparent", colorSurfaceAlt, colorGold) {
                        undoManager.pushSnapshot(canvasView.project)
                        canvasView.project.background = BackgroundConfig(mode = BackgroundMode.TRANSPARENT)
                        canvasView.invalidate()
                        refreshUndoRedoButtons()
                    })
                }
                optionsContent.addView(wrapHScroll(actionRow))

                optionsContent.addView(infoText("Solid Color:"))
                optionsContent.addView(colorSwatchRow(PALETTE_COLORS) { chosen ->
                    undoManager.pushSnapshot(canvasView.project)
                    canvasView.project.background = BackgroundConfig(mode = BackgroundMode.SOLID, solidColor = chosen)
                    canvasView.invalidate()
                    refreshUndoRedoButtons()
                })

                optionsContent.addView(infoText("Gradient Presets:"))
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

            1 -> {
                val row = horizontalRow().apply {
                    addView(pillButton("From Gallery", colorEmerald, Color.BLACK) {
                        pickBgImageLauncher.launch("image/*")
                    })
                }
                optionsContent.addView(wrapHScroll(row))

                optionsContent.addView(infoText("Canvas Size Presets:"))
                val sizeRow = horizontalRow()
                PresetsAndQuotes.canvasPresets.forEach { preset ->
                    sizeRow.addView(pillButton("${preset.label} (${preset.width}×${preset.height})", colorSurfaceAlt, colorTextPrimary) {
                        applyCanvasSize(preset.width, preset.height, preset.label)
                    })
                }
                optionsContent.addView(wrapHScroll(sizeRow))
            }

            2 -> buildEffectsOptionsPanel()
        }
    }

    private fun buildEffectsOptionsPanel() {
        val f = canvasView.project.filters
        val presetRow = horizontalRow().apply {
            addView(pillButton("Normal", colorSurfaceAlt, colorTextPrimary) {
                applyFilterPreset(CanvasFilterConfig())
            })
            addView(pillButton("Cinematic", colorSurfaceAlt, colorGold) {
                applyFilterPreset(CanvasFilterConfig(contrast = 1.25f, saturation = 1.2f, vignette = 0.45f))
            })
            addView(pillButton("Vintage", colorSurfaceAlt, colorGold) {
                applyFilterPreset(CanvasFilterConfig(sepia = 0.6f, contrast = 1.1f, vignette = 0.35f))
            })
            addView(pillButton("B&W", colorSurfaceAlt, colorGold) {
                applyFilterPreset(CanvasFilterConfig(grayscale = true, contrast = 1.2f))
            })
        }
        optionsContent.addView(wrapHScroll(presetRow))

        optionsContent.addView(sliderRow("Brightness", ((f.brightness + 1f) * 50).toInt(), 0, 100) { v ->
            f.brightness = (v / 50f) - 1f; canvasView.invalidate()
        })
        optionsContent.addView(sliderRow("Contrast", (f.contrast * 100).toInt(), 40, 200) { v ->
            f.contrast = v / 100f; canvasView.invalidate()
        })
        optionsContent.addView(sliderRow("Saturation", (f.saturation * 100).toInt(), 0, 200) { v ->
            f.saturation = v / 100f; canvasView.invalidate()
        })
        optionsContent.addView(sliderRow("Vignette", (f.vignette * 100).toInt(), 0, 100) { v ->
            f.vignette = v / 100f; canvasView.invalidate()
        })
    }

    private fun applyFilterPreset(cfg: CanvasFilterConfig) {
        undoManager.pushSnapshot(canvasView.project)
        canvasView.project.filters = cfg
        canvasView.invalidate()
        refreshUndoRedoButtons()
        refreshActivePanel()
    }

    // ==================== 5. SETTINGS PANEL ====================
    private fun buildSettingsPanel() {
        val quickRow = horizontalRow().apply {
            addView(pillButton("Open Layers", colorEmerald, Color.BLACK) { togglePanel(ActivePanel.LAYERS) })
            addView(pillButton("Reset Zoom", colorSurfaceAlt, colorGold) { canvasView.resetViewport() })
            addView(pillButton("Save Project", colorSurfaceAlt, colorTextPrimary) { showSaveToMyProjectsDialog() })
            addView(pillButton("Export Image", colorSurfaceAlt, colorTextPrimary) { showSaveDialog() })
        }
        optionsContent.addView(wrapHScroll(quickRow))
        val p = canvasView.project
        optionsContent.addView(infoText("Project: ${p.projectName} • Canvas: ${p.width} × ${p.height} px • Layers: ${p.layers.size}"))
        optionsContent.addView(infoText("Tip: Double-tap any text layer on canvas to edit (supports English, Bengali & custom fonts)."))
    }

    // ==================== 6. LAYERS PANEL ====================
    private fun buildLayersOptionsPanel() {
        val layers = canvasView.project.layers
        if (layers.isEmpty()) {
            optionsContent.addView(infoText("No layers yet. Add text, tables, shapes, stickers, arrows, or images."))
            return
        }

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
                    refreshActivePanel()
                }
            }
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.bottomMargin = dp(6)

            val topLine = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val labelPrefix = when (layer) {
                is TextLayer -> "T: ${layer.text.take(18)}"
                is TableLayer -> "⊞ ${layer.name} (${layer.rows}×${layer.cols})"
                is BezierLayer -> "∿ ${layer.name}"
                is ArrowLayer -> "➔ ${layer.name}"
                else -> layer.name
            }
            val title = TextView(this).apply {
                text = labelPrefix
                setTextColor(if (selected) colorGold else colorTextPrimary)
                textSize = 13f
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            topLine.addView(title)

            topLine.addView(smallActionBtn("▲") {
                if (idx < layers.lastIndex) {
                    undoManager.pushSnapshot(canvasView.project)
                    layers.removeAt(idx)
                    layers.add(idx + 1, layer)
                    canvasView.invalidate()
                    refreshUndoRedoButtons()
                    refreshActivePanel()
                }
            })
            topLine.addView(smallActionBtn("▼") {
                if (idx > 0) {
                    undoManager.pushSnapshot(canvasView.project)
                    layers.removeAt(idx)
                    layers.add(idx - 1, layer)
                    canvasView.invalidate()
                    refreshUndoRedoButtons()
                    refreshActivePanel()
                }
            })
            topLine.addView(smallActionBtn(if (layer.isLocked) "🔒" else "🔓") {
                undoManager.pushSnapshot(canvasView.project)
                layer.isLocked = !layer.isLocked
                canvasView.invalidate()
                refreshUndoRedoButtons()
                refreshActivePanel()
            })
            topLine.addView(smallActionBtn(if (layer.isVisible) "👁" else "🚫") {
                undoManager.pushSnapshot(canvasView.project)
                layer.isVisible = !layer.isVisible
                canvasView.invalidate()
                refreshUndoRedoButtons()
                refreshActivePanel()
            })
            topLine.addView(smallActionBtn("🗑") {
                deleteLayer(layer)
            })

            card.addView(topLine)
            if (selected) {
                card.addView(sliderRow("Opacity", layer.opacity, 10, 255) { v ->
                    layer.opacity = v; canvasView.invalidate()
                })
            }
            optionsContent.addView(card, lp)
        }
    }

    // ==================== DIALOGS & IMPORT/EXPORT ====================
    private fun showMainMenu() {
        val items = arrayOf(
            "My Projects",
            "New Project",
            "Templates",
            "Quotes",
            "Open Project JSON",
            "Reset Zoom"
        )
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("MyLab Menu")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> showAllProjectsDialog()
                    1 -> showNewProjectDialog()
                    2 -> showTemplatesDialog()
                    3 -> showQuotesDialog()
                    4 -> openProjectLauncher.launch(arrayOf("application/json", "*/*"))
                    5 -> canvasView.resetViewport()
                }
            }
            .show()
    }

    private fun showTemplatesDialog() {
        val templates = PresetsAndQuotes.templates
        val names = templates.map { it.title }.toTypedArray()
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Choose Template")
            .setItems(names) { _, which ->
                val proj = templates[which].builder()
                canvasView.project = proj
                canvasView.selectedLayerId = proj.layers.lastOrNull()?.id
                canvasView.resetViewport()
                undoManager.pushSnapshot(proj)
                updateTitleBar()
                refreshUndoRedoButtons()
                refreshActivePanel()
            }
            .show()
    }

    private fun showQuotesDialog() {
        val quotes = PresetsAndQuotes.quotes
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Select Quote")
            .setItems(quotes.toTypedArray()) { _, which ->
                addNewTextLayer(quotes[which], size = 54f)
            }
            .show()
    }

    private fun showSaveDialog() {
        val options = arrayOf(
            "Save to My Projects",
            "Export PNG Image (Standard)",
            "Export PNG Image (Transparent Background)",
            "Export JPG Image (High Quality)",
            "Export Project JSON File"
        )
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Save / Export")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> showSaveToMyProjectsDialog()
                    1 -> exportImage(Bitmap.CompressFormat.PNG, transparent = false)
                    2 -> exportImage(Bitmap.CompressFormat.PNG, transparent = true)
                    3 -> exportImage(Bitmap.CompressFormat.JPEG, transparent = false)
                    4 -> saveProjectLauncher.launch("mylab_${System.currentTimeMillis()}.json")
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
        toast(if (saved) "Saved image to Gallery!" else "Failed to save image")
    }

    private fun showEditTextDialog(layer: TextLayer) {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(4))
        }
        val input = EditText(this).apply {
            setText(layer.text)
            setTextColor(Color.WHITE)
            setHintTextColor(colorTextSecondary)
            hint = "Enter text (English, Bengali, Unicode...)"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 3
            setSelection(text.length)
        }
        val helperRow = horizontalRow().apply {
            addView(pillButton("UPPER", colorSurfaceAlt, colorGold) {
                input.setText(input.text.toString().uppercase(Locale.getDefault()))
                input.setSelection(input.text.length)
            })
            addView(pillButton("lower", colorSurfaceAlt, colorTextPrimary) {
                input.setText(input.text.toString().lowercase(Locale.getDefault()))
                input.setSelection(input.text.length)
            })
            addView(pillButton("Clear", colorSurfaceAlt, Color.parseColor("#F87171")) {
                input.setText("")
            })
        }
        wrap.addView(input)
        wrap.addView(wrapHScroll(helperRow))

        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Edit Text")
            .setView(wrap)
            .setPositiveButton("OK") { _, _ ->
                mutateText(layer) {
                    text = input.text.toString().ifEmpty { " " }
                    name = text.take(16)
                }
                refreshActivePanel()
            }
            .setNegativeButton("Cancel", null)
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
        refreshActivePanel()
    }

    private fun importImageAsLayer(uri: Uri) {
        val copied = ProjectStorage.copyUriToInternalFile(this, uri, "images", "img_${System.currentTimeMillis()}.png")
        if (copied == null) {
            toast("Failed to load image")
            return
        }
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(copied.absolutePath, opts)
        val targetW = (canvasView.project.width * 0.65f).coerceAtLeast(200f)
        val ratio = if (opts.outWidth > 0) opts.outHeight.toFloat() / opts.outWidth else 1f
        val layer = ImageLayer(
            id = UUID.randomUUID().toString(),
            name = "Image",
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
            toast("Failed to load background image")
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
            toast("Failed to import font")
            return
        }
        val textLayer = canvasView.getSelectedLayer() as? TextLayer
        if (textLayer != null) {
            mutateText(textLayer) { fontPath = copied.absolutePath }
        }
        toast("Font imported: ${copied.nameWithoutExtension}")
        refreshActivePanel()
    }

    private fun loadProjectFromUri(uri: Uri) {
        val loaded = ProjectStorage.loadProjectFromUri(this, uri)
        if (loaded != null) {
            canvasView.project = loaded
            canvasView.selectedLayerId = loaded.layers.lastOrNull()?.id
            canvasView.resetViewport()
            undoManager.reset(loaded)
            updateTitleBar()
            refreshUndoRedoButtons()
            refreshActivePanel()
            toast("Project loaded")
        } else {
            toast("Could not read project JSON")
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

    private fun sectionTitle(text: String) = TextView(this).apply {
        this.text = text
        textSize = 11.5f
        setTextColor(colorGold)
        setPadding(0, dp(6), 0, dp(2))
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
            Color.parseColor("#10B981"),
            Color.parseColor("#F59E0B"),
            Color.parseColor("#EF4444"),
            Color.parseColor("#3B82F6"),
            Color.parseColor("#8B5CF6"),
            Color.parseColor("#EC4899"),
            Color.parseColor("#06B6D4"),
            Color.parseColor("#064E3B")
        )

        private val GRADIENT_PRESETS = listOf(
            "Emerald Gold" to intArrayOf(Color.parseColor("#10B981"), Color.parseColor("#F59E0B")),
            "Royal Gold" to intArrayOf(Color.parseColor("#FDE68A"), Color.parseColor("#D97706")),
            "Midnight Blue" to intArrayOf(Color.parseColor("#0F172A"), Color.parseColor("#1E3A8A")),
            "Sunset" to intArrayOf(Color.parseColor("#F97316"), Color.parseColor("#DB2777")),
            "Deep Forest" to intArrayOf(Color.parseColor("#064E3B"), Color.parseColor("#047857"))
        )
    }
}
