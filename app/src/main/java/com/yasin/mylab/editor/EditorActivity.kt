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
import com.yasin.mylab.editor.storage.ProjectMeta
import com.yasin.mylab.editor.storage.ProjectRepository
import com.yasin.mylab.editor.storage.ProjectStorage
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
    private var activeTextSubTab = 0 // 0=Font/Size, 1=Color/Gradient, 2=Stroke/Shadow, 3=Curve/Space, 4=Box/Presets
    private var activeAddSubTab = 0  // 0=Stickers, 1=Import, 2=Shapes, 3=Draw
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
        canvasView.onSelectionChanged = { _ ->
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
        canvasView.isDrawMode = (target == ActivePanel.ADD && activeAddSubTab == 3)
        canvasView.invalidate()
        updateBottomTabHighlights()
        optionsPanelContainer.visibility = View.VISIBLE
        refreshActivePanel()
    }

    private fun closeOptionsPanel() {
        activePanel = null
        canvasView.isDrawMode = false
        optionsPanelContainer.visibility = View.GONE
        updateBottomTabHighlights()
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
            ActivePanel.ADD -> "Add Objects"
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

    // ==================== 1. HOME / MY PROJECTS PANEL ====================
    private fun buildHomePanel() {
        // Quick actions row
        val actionsRow = horizontalRow().apply {
            addView(pillButton("+ New Project", colorEmerald, Color.BLACK) { showNewProjectDialog() })
            addView(pillButton("Save Project", colorGold, Color.BLACK) { showSaveToMyProjectsDialog() })
            addView(pillButton("All Projects", colorSurfaceAlt, colorTextPrimary) { showAllProjectsDialog() })
            addView(pillButton("Templates", colorSurfaceAlt, colorGold) { showTemplatesDialog() })
        }
        optionsContent.addView(wrapHScroll(actionsRow))

        // Canvas Presets (16:9, 3:2, 3:4, 4:3, 4:5, 1:1, 9:16)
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

            // Proportional ratio badge box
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

        // My Projects section with Search + Thumbnails + Duplicate/Edit/Delete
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

        var dialog: AlertDialog? = null

        fun populate(q: String) {
            listContainer.removeAllViews()
            val items = ProjectRepository.listProjects(this, q)
            if (items.isEmpty()) {
                listContainer.addView(infoText(if (q.isBlank()) "No saved projects yet." else "No projects match \"$q\"."))
                return
            }
            // 2-column grid rows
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

        dialog = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("My Projects")
            .setView(root)
            .setPositiveButton("Save Current") { _, _ -> showSaveToMyProjectsDialog() }
            .setNegativeButton("Close", null)
            .show()
        dialog?.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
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

    // ==================== 2. TEXT OPTIONS ====================
    private fun buildTextOptionsPanel() {
        val textLayer = canvasView.getSelectedLayer() as? TextLayer

        val topRow = horizontalRow().apply {
            addView(pillButton("+ Add Text", colorEmerald, Color.BLACK) { addNewTextLayer("New Text") })
            if (textLayer != null) {
                addView(pillButton("Edit", colorSurfaceAlt, colorGold) { showEditTextDialog(textLayer) })
            }
            addView(pillButton("Quotes", colorSurfaceAlt, colorTextPrimary) { showQuotesDialog() })
        }
        optionsContent.addView(wrapHScroll(topRow))

        if (textLayer == null) {
            optionsContent.addView(infoText("Select a text layer on canvas or tap '+ Add Text' to edit text."))
            return
        }

        val tabs = listOf("Font & Size", "Color", "Stroke & Shadow", "Curve & Space", "Box & Styles")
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
                    addView(pillButton("Import Font (.ttf/.otf)", colorEmerald, Color.BLACK) {
                        importFontLauncher.launch(arrayOf("font/ttf", "font/otf", "application/x-font-ttf", "application/octet-stream", "*/*"))
                    })
                    listOf("sans" to "Sans", "serif" to "Serif", "mono" to "Mono").forEach { (key, name) ->
                        val active = textLayer.fontPath == null && textLayer.builtInFontKey == key
                        addView(pillButton(name, if (active) colorGold else colorSurfaceAlt, if (active) Color.BLACK else colorTextPrimary) {
                            mutateText(textLayer) { fontPath = null; builtInFontKey = key }
                            refreshActivePanel()
                        })
                    }
                    getImportedFonts().forEach { fontFile ->
                        val active = textLayer.fontPath == fontFile.absolutePath
                        addView(pillButton(fontFile.nameWithoutExtension, if (active) colorGold else colorSurfaceAlt, if (active) Color.BLACK else colorTextPrimary) {
                            mutateText(textLayer) { fontPath = fontFile.absolutePath }
                            refreshActivePanel()
                        })
                    }
                }
                optionsContent.addView(wrapHScroll(fontRow))

                optionsContent.addView(sliderRow("Font Size", textLayer.textSize.toInt(), 20, 220) { v ->
                    mutateText(textLayer, pushUndo = false) { textSize = v.toFloat() }
                })

                val styleRow = horizontalRow().apply {
                    addView(pillButton("B (Bold)", if (textLayer.isBold) colorGold else colorSurfaceAlt, if (textLayer.isBold) Color.BLACK else colorTextPrimary) {
                        mutateText(textLayer) { isBold = !isBold }; refreshActivePanel()
                    })
                    addView(pillButton("I (Italic)", if (textLayer.isItalic) colorGold else colorSurfaceAlt, if (textLayer.isItalic) Color.BLACK else colorTextPrimary) {
                        mutateText(textLayer) { isItalic = !isItalic }; refreshActivePanel()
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
            }

            4 -> {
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
                optionsContent.addView(infoText("Style Presets:"))
                val presetRow = horizontalRow()
                PresetsAndQuotes.textStylePresets.forEach { preset ->
                    presetRow.addView(pillButton(preset.title, colorSurfaceAlt, colorGold) {
                        undoManager.pushSnapshot(canvasView.project)
                        preset.applyTo(textLayer)
                        canvasView.invalidate()
                        refreshUndoRedoButtons()
                        refreshActivePanel()
                    })
                }
                optionsContent.addView(wrapHScroll(presetRow))
            }
        }
    }

    // ==================== 3. ADD OBJECTS PANEL ====================
    private fun buildAddOptionsPanel() {
        val tabs = listOf("Stickers", "Import", "Shapes", "Draw")
        val tabRow = horizontalRow()
        tabs.forEachIndexed { idx, title ->
            val selected = idx == activeAddSubTab
            tabRow.addView(
                pillButton(title, if (selected) colorGold else colorSurfaceAlt, if (selected) Color.BLACK else colorTextPrimary) {
                    activeAddSubTab = idx
                    canvasView.isDrawMode = (idx == 3)
                    canvasView.invalidate()
                    refreshActivePanel()
                }
            )
        }
        optionsContent.addView(wrapHScroll(tabRow))

        when (activeAddSubTab) {
            0 -> buildStickerOptionsPanel()
            1 -> buildImageOptionsPanel()
            2 -> buildShapeOptionsPanel()
            3 -> buildDrawOptionsPanel()
        }
    }

    private fun buildImageOptionsPanel() {
        val row = horizontalRow().apply {
            addView(pillButton("+ Import from Gallery", colorEmerald, Color.BLACK) {
                pickImageLauncher.launch("image/*")
            })
        }
        optionsContent.addView(wrapHScroll(row))

        val imgLayer = canvasView.getSelectedLayer() as? ImageLayer
        if (imgLayer != null) {
            optionsContent.addView(sliderRow("Opacity", imgLayer.opacity, 20, 255) { v ->
                imgLayer.opacity = v; canvasView.invalidate()
            })
            optionsContent.addView(sliderRow("Corner Radius", imgLayer.cornerRadius.toInt(), 0, 120) { v ->
                imgLayer.cornerRadius = v.toFloat(); canvasView.invalidate()
            })
        }
    }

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
                        name = "Sticker $symbol",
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

    private fun buildShapeOptionsPanel() {
        val typesRow = horizontalRow()
        listOf(
            ShapeType.RECT to "Rectangle",
            ShapeType.ROUNDED_RECT to "Rounded",
            ShapeType.CIRCLE to "Circle",
            ShapeType.TRIANGLE to "Triangle",
            ShapeType.STAR to "Star",
            ShapeType.BADGE to "Badge"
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
        optionsContent.addView(infoText("Shape Color:"))
        optionsContent.addView(colorSwatchRow(PALETTE_COLORS) { chosen ->
            undoManager.pushSnapshot(canvasView.project)
            shape.gradientColors = null
            shape.fillColor = chosen
            canvasView.invalidate()
            refreshUndoRedoButtons()
        })
        optionsContent.addView(sliderRow("Stroke Width", shape.strokeWidth.toInt(), 0, 24) { v ->
            shape.strokeWidth = v.toFloat(); canvasView.invalidate()
        })
    }

    private fun buildDrawOptionsPanel() {
        val modeRow = horizontalRow().apply {
            addView(pillButton("Brush", if (!canvasView.isEraser) colorEmerald else colorSurfaceAlt, if (!canvasView.isEraser) Color.BLACK else colorTextPrimary) {
                canvasView.isEraser = false; refreshActivePanel()
            })
            addView(pillButton("Eraser", if (canvasView.isEraser) colorGold else colorSurfaceAlt, if (canvasView.isEraser) Color.BLACK else colorTextPrimary) {
                canvasView.isEraser = true; refreshActivePanel()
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
        }
        optionsContent.addView(wrapHScroll(modeRow))
        optionsContent.addView(sliderRow("Brush Size", canvasView.brushSize.toInt(), 4, 90) { v ->
            canvasView.brushSize = v.toFloat()
        })
        if (!canvasView.isEraser) {
            optionsContent.addView(colorSwatchRow(PALETTE_COLORS) { chosen ->
                canvasView.brushColor = chosen
            })
        }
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
        optionsContent.addView(infoText("Tip: Double-tap any text layer on the canvas to edit text (English, Bengali, or any Unicode font)."))
    }

    // ==================== 6. LAYERS PANEL ====================
    private fun buildLayersOptionsPanel() {
        val layers = canvasView.project.layers
        if (layers.isEmpty()) {
            optionsContent.addView(infoText("No layers yet. Add text, shapes, stickers, or images."))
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
            val title = TextView(this).apply {
                text = if (layer is TextLayer) "T: ${layer.text.take(18)}" else layer.name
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
                undoManager.pushSnapshot(canvasView.project)
                layers.removeAt(idx)
                if (canvasView.selectedLayerId == layer.id) {
                    canvasView.selectedLayerId = layers.lastOrNull()?.id
                }
                canvasView.invalidate()
                refreshUndoRedoButtons()
                refreshActivePanel()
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
        val input = EditText(this).apply {
            setText(layer.text)
            setTextColor(Color.WHITE)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 3
            setSelection(text.length)
        }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Edit Text")
            .setView(input)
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
            "Emerald Gold" to intArrayOf(Color.parseColor("#10B981"), Color.parseColor("#F59E0B")),
            "Royal Gold" to intArrayOf(Color.parseColor("#FDE68A"), Color.parseColor("#D97706")),
            "Midnight Blue" to intArrayOf(Color.parseColor("#0F172A"), Color.parseColor("#1E3A8A")),
            "Sunset" to intArrayOf(Color.parseColor("#F97316"), Color.parseColor("#DB2777")),
            "Deep Forest" to intArrayOf(Color.parseColor("#064E3B"), Color.parseColor("#047857"))
        )
    }
}
