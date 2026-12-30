package com.yasin.mylab.editor

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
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
import com.yasin.mylab.R
import com.yasin.mylab.editor.canvas.CanvasTransformHelper
import com.yasin.mylab.editor.canvas.PainterCanvasView
import com.yasin.mylab.editor.canvas.ShapePreviewView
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
import com.yasin.mylab.editor.ui.AppThemes
import com.yasin.mylab.editor.ui.ColorPickerDialogHelper
import com.yasin.mylab.editor.ui.EditorPrefs
import com.yasin.mylab.editor.ui.MaxHeightScrollView
import com.yasin.mylab.editor.ui.StudioTheme
import com.yasin.mylab.editor.undo.UndoRedoManager
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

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

    private enum class SizeUnit(val label: String, val pxPerUnit: Float) {
        PX("px", 1f),
        IN("in", 300f),
        CM("cm", 300f / 2.54f),
        MM("mm", 300f / 25.4f)
    }

    private lateinit var rootContainer: LinearLayout
    private lateinit var topBar: LinearLayout
    private lateinit var topDivider: View
    private lateinit var bottomDivider: View
    private lateinit var canvasView: PainterCanvasView
    private lateinit var optionsPanelContainer: LinearLayout
    private lateinit var optionsScroll: MaxHeightScrollView
    private lateinit var optionsContent: LinearLayout
    private lateinit var optionsTitle: TextView
    private lateinit var bottomTabsContainer: LinearLayout
    private lateinit var titleText: TextView
    private lateinit var btnMenu: ImageButton
    private lateinit var btnUndo: ImageButton
    private lateinit var btnRedo: ImageButton
    private lateinit var btnLayers: TextView
    private lateinit var btnGridToggle: TextView
    private lateinit var btnNudge: TextView
    private lateinit var btnSave: TextView
    private lateinit var btnClosePanel: ImageButton
    private lateinit var btnExitFullscreen: TextView

    private val undoManager = UndoRedoManager()
    private lateinit var currentTheme: StudioTheme
    private var activePanel: ActivePanel? = null
    private var activeTextSubTab = 0       // 0=Font/Size, 1=Color, 2=Stroke/Shadow, 3=Curve/Space, 4=Box/Opacity
    private var activeAddTool = AddSubTool.SHAPES
    private var activeStickerCategoryIdx = 0
    private var activeBgSubTab = 0         // 0=Color, 1=Blur, 2=Filters, 3=Size, 4=Crop/Rotate, 5=Vignette/Noise/Stripes
    private var activeSettingsSubTab = 0   // 0=Themes, 1=Smart Guides, 2=Resources, 3=Notes
    private var selectedSizeUnit = SizeUnit.PX
    private var lockAspectOnResize = false
    private var isFullscreen = false
    private var nudgeStepPx = 10f
    private var projectSearchQuery: String = ""

    // Theme-backed color properties
    private val colorBgDark get() = currentTheme.bgDark
    private val colorSurface get() = currentTheme.surface
    private val colorSurfaceAlt get() = currentTheme.surfaceElevated
    private val colorEmerald get() = currentTheme.accentPrimary
    private val colorGold get() = currentTheme.accentSecondary
    private val colorTextPrimary get() = currentTheme.textPrimary
    private val colorTextSecondary get() = currentTheme.textSecondary
    private val colorDivider get() = currentTheme.divider
    private val colorSelectedCard get() = currentTheme.selectedCardBg

    private fun dialogThemeRes(): Int =
        if (currentTheme.isLight) android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
        else android.R.style.Theme_DeviceDefault_Dialog_Alert

    private fun newDialog(): AlertDialog.Builder = AlertDialog.Builder(this, dialogThemeRes())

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
        currentTheme = AppThemes.byId(EditorPrefs.getThemeId(this))
        setContentView(R.layout.activity_mp_editor)

        rootContainer = findViewById(R.id.mp_root_container)
        topBar = findViewById(R.id.mp_top_bar)
        topDivider = findViewById(R.id.mp_top_divider)
        bottomDivider = findViewById(R.id.mp_bottom_divider)
        canvasView = findViewById(R.id.mp_canvas_view)
        optionsPanelContainer = findViewById(R.id.mp_options_panel)
        optionsScroll = findViewById(R.id.mp_options_scroll)
        optionsContent = findViewById(R.id.mp_options_content)
        optionsTitle = findViewById(R.id.mp_options_title)
        bottomTabsContainer = findViewById(R.id.mp_bottom_tabs)
        titleText = findViewById(R.id.mp_title_text)
        btnMenu = findViewById(R.id.mp_btn_menu)
        btnUndo = findViewById(R.id.mp_btn_undo)
        btnRedo = findViewById(R.id.mp_btn_redo)
        btnLayers = findViewById(R.id.mp_btn_layers)
        btnGridToggle = findViewById(R.id.mp_btn_grid_toggle)
        btnNudge = findViewById(R.id.mp_btn_nudge)
        btnSave = findViewById(R.id.mp_btn_save)
        btnClosePanel = findViewById(R.id.mp_btn_close_panel)
        btnExitFullscreen = findViewById(R.id.mp_btn_exit_fullscreen)

        optionsScroll.maxHeightPx = (resources.displayMetrics.heightPixels * 0.44f).toInt().coerceAtLeast(dp(230))

        // Restore persisted smart guides & grid settings
        canvasView.smartGuidesEnabled = EditorPrefs.isSmartGuidesEnabled(this)
        canvasView.showGrid = EditorPrefs.isShowGrid(this)
        canvasView.gridDivisions = EditorPrefs.getGridDivisions(this)

        setupTopBar()
        setupBottomTabs()
        setupCanvasCallbacks()
        applyThemeToChrome()
        initStarterProject()
    }

    override fun onPause() {
        super.onPause()
        if (EditorPrefs.isAutoSaveEnabled(this)) {
            ProjectStorage.saveAutosave(this, canvasView.project)
        }
    }

    private fun triggerAutosave() {
        if (EditorPrefs.isAutoSaveEnabled(this)) {
            ProjectStorage.saveAutosave(this, canvasView.project)
        }
    }

    private fun applyThemeToChrome() {
        rootContainer.setBackgroundColor(colorBgDark)
        topBar.setBackgroundColor(colorSurface)
        topDivider.setBackgroundColor(colorDivider)
        bottomDivider.setBackgroundColor(colorDivider)
        optionsPanelContainer.setBackgroundColor(colorSurface)
        bottomTabsContainer.setBackgroundColor(colorSurface)
        canvasView.canvasBackdropColor = colorBgDark

        titleText.setTextColor(colorTextPrimary)
        optionsTitle.setTextColor(colorGold)
        btnMenu.setColorFilter(colorGold)
        btnUndo.setColorFilter(colorTextPrimary)
        btnRedo.setColorFilter(colorTextPrimary)
        btnClosePanel.setColorFilter(colorTextSecondary)
        btnSave.background = roundRectDrawable(colorEmerald, colorEmerald, 0, 18f)
        btnSave.setTextColor(Color.BLACK)
        btnExitFullscreen.background = roundRectDrawable(
            Color.argb(220, Color.red(colorSurface), Color.green(colorSurface), Color.blue(colorSurface)),
            colorGold, 1, 20f
        )
        btnExitFullscreen.setTextColor(colorGold)

        updateTopBarIndicators()
        updateBottomTabHighlights()
        refreshActivePanel()
    }

    private fun updateTopBarIndicators() {
        btnGridToggle.setTextColor(if (canvasView.showGrid) colorEmerald else colorTextSecondary)
        btnNudge.setTextColor(if (canvasView.getSelectedLayer() != null) colorGold else colorTextSecondary)
        btnLayers.setTextColor(if (activePanel == ActivePanel.LAYERS) colorGold else colorTextPrimary)
    }

    private fun setupTopBar() {
        btnMenu.setOnClickListener { showMainMenu() }
        btnLayers.setOnClickListener { togglePanel(ActivePanel.LAYERS) }
        btnGridToggle.setOnClickListener {
            canvasView.showGrid = !canvasView.showGrid
            EditorPrefs.setShowGrid(this, canvasView.showGrid)
            updateTopBarIndicators()
            if (activePanel == ActivePanel.SETTINGS) refreshActivePanel()
            toast(if (canvasView.showGrid) "Grid overlay ON" else "Grid overlay OFF")
        }
        btnNudge.setOnClickListener { showAlignAndNudgeDialog() }
        btnUndo.setOnClickListener {
            undoManager.undo(canvasView.project)?.let { restored ->
                canvasView.project = restored
                canvasView.selectedLayerId = restored.layers.lastOrNull()?.id
                updateTitleBar()
                refreshUndoRedoButtons()
                refreshActivePanel()
                triggerAutosave()
            }
        }
        btnRedo.setOnClickListener {
            undoManager.redo(canvasView.project)?.let { restored ->
                canvasView.project = restored
                canvasView.selectedLayerId = restored.layers.lastOrNull()?.id
                updateTitleBar()
                refreshUndoRedoButtons()
                refreshActivePanel()
                triggerAutosave()
            }
        }
        btnSave.setOnClickListener { showSaveDialog() }
        btnClosePanel.setOnClickListener { closeOptionsPanel() }
        btnExitFullscreen.setOnClickListener { setFullscreenMode(false) }
    }

    private fun setupCanvasCallbacks() {
        canvasView.onSelectionChanged = { layer ->
            updateTopBarIndicators()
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
                triggerAutosave()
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
        updateTopBarIndicators()
        refreshUndoRedoButtons()
    }

    private fun updateTitleBar() {
        val p = canvasView.project
        titleText.text = "${p.projectName} (${p.width}×${p.height})"
    }

    // ==================== FULLSCREEN MODE ====================
    private fun setFullscreenMode(enable: Boolean) {
        isFullscreen = enable
        if (enable) {
            closeOptionsPanel()
            topBar.visibility = View.GONE
            topDivider.visibility = View.GONE
            bottomDivider.visibility = View.GONE
            bottomTabsContainer.visibility = View.GONE
            btnExitFullscreen.visibility = View.VISIBLE
            hideSystemBars(true)
        } else {
            topBar.visibility = View.VISIBLE
            topDivider.visibility = View.VISIBLE
            bottomDivider.visibility = View.VISIBLE
            bottomTabsContainer.visibility = View.VISIBLE
            btnExitFullscreen.visibility = View.GONE
            hideSystemBars(false)
        }
        canvasView.post { canvasView.resetViewport() }
    }

    @Suppress("DEPRECATION")
    private fun hideSystemBars(hide: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val ctrl = window.insetsController ?: return
            if (hide) {
                ctrl.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                ctrl.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            } else {
                ctrl.show(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
            }
        } else {
            window.decorView.systemUiVisibility = if (hide) {
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            } else {
                View.SYSTEM_UI_FLAG_VISIBLE
            }
        }
    }

    // ==================== PIXELLAB-STYLE 5 BOTTOM TABS ====================
    private fun setupBottomTabs() {
        bottomTabsContainer.removeAllViews()
        BottomTab.values().forEach { tab ->
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                    setMargins(dp(2), dp(5), dp(2), dp(5))
                }
                setPadding(dp(2), dp(4), dp(2), dp(4))
                tag = tab
                setOnClickListener { onBottomTabClicked(tab) }
            }

            val iconView = TextView(this).apply {
                text = tab.icon
                textSize = 19f
                gravity = Gravity.CENTER
                setTextColor(colorTextSecondary)
                tag = "icon"
            }

            val labelView = TextView(this).apply {
                text = tab.label
                textSize = 10.5f
                gravity = Gravity.CENTER
                setTextColor(colorTextSecondary)
                maxLines = 1
                tag = "label"
            }

            item.addView(iconView)
            item.addView(labelView)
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
        updateTopBarIndicators()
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
        updateTopBarIndicators()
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

            if (isSelected) {
                item.background = roundRectDrawable(colorSelectedCard, colorEmerald, 1, 12f)
                iconView.setTextColor(colorEmerald)
                labelView.setTextColor(colorGold)
            } else {
                item.background = null
                iconView.setTextColor(colorTextSecondary)
                labelView.setTextColor(colorTextSecondary)
            }
        }
    }

    private fun refreshActivePanel() {
        val panel = activePanel ?: return
        optionsTitle.text = when (panel) {
            ActivePanel.HOME -> "Home & My Projects"
            ActivePanel.TEXT -> "Text Studio"
            ActivePanel.ADD -> "Add • ${activeAddTool.label}"
            ActivePanel.BACKGROUND -> "Background & Studio FX"
            ActivePanel.SETTINGS -> "Settings & Workspace"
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

    // ==================== PRECISION ALIGN & NUDGE DIALOG ====================
    private fun showAlignAndNudgeDialog() {
        val layer = canvasView.getSelectedLayer()
        if (layer == null || layer is DrawLayer) {
            toast("Select a movable layer on canvas first")
            return
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(10))
            setBackgroundColor(colorBgDark)
        }
        val posLabel = TextView(this).apply {
            textSize = 12.5f
            setTextColor(colorGold)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(8))
        }
        fun refreshPos() {
            posLabel.text = "${layer.name} • X: ${layer.x.roundToInt()}  Y: ${layer.y.roundToInt()}  Rot: ${layer.rotation.roundToInt()}°"
        }
        refreshPos()
        root.addView(posLabel)

        root.addView(sectionTitle("Quick Align to Canvas"))
        val alignRow1 = horizontalRow().apply {
            addView(pillButton("Center Both", colorEmerald, Color.BLACK) {
                undoManager.pushSnapshot(canvasView.project)
                layer.x = canvasView.project.width / 2f
                layer.y = canvasView.project.height / 2f
                canvasView.invalidate(); refreshUndoRedoButtons(); refreshPos(); triggerAutosave()
            })
            addView(pillButton("Center H", colorSurfaceAlt, colorTextPrimary) {
                undoManager.pushSnapshot(canvasView.project)
                layer.x = canvasView.project.width / 2f
                canvasView.invalidate(); refreshUndoRedoButtons(); refreshPos(); triggerAutosave()
            })
            addView(pillButton("Center V", colorSurfaceAlt, colorTextPrimary) {
                undoManager.pushSnapshot(canvasView.project)
                layer.y = canvasView.project.height / 2f
                canvasView.invalidate(); refreshUndoRedoButtons(); refreshPos(); triggerAutosave()
            })
        }
        val alignRow2 = horizontalRow().apply {
            addView(pillButton("Left", colorSurfaceAlt, colorTextPrimary) {
                undoManager.pushSnapshot(canvasView.project)
                layer.x = canvasView.project.width * 0.18f
                canvasView.invalidate(); refreshUndoRedoButtons(); refreshPos(); triggerAutosave()
            })
            addView(pillButton("Right", colorSurfaceAlt, colorTextPrimary) {
                undoManager.pushSnapshot(canvasView.project)
                layer.x = canvasView.project.width * 0.82f
                canvasView.invalidate(); refreshUndoRedoButtons(); refreshPos(); triggerAutosave()
            })
            addView(pillButton("Top", colorSurfaceAlt, colorTextPrimary) {
                undoManager.pushSnapshot(canvasView.project)
                layer.y = canvasView.project.height * 0.16f
                canvasView.invalidate(); refreshUndoRedoButtons(); refreshPos(); triggerAutosave()
            })
            addView(pillButton("Bottom", colorSurfaceAlt, colorTextPrimary) {
                undoManager.pushSnapshot(canvasView.project)
                layer.y = canvasView.project.height * 0.84f
                canvasView.invalidate(); refreshUndoRedoButtons(); refreshPos(); triggerAutosave()
            })
            addView(pillButton("0° Rot", colorSurfaceAlt, colorGold) {
                undoManager.pushSnapshot(canvasView.project)
                layer.rotation = 0f
                canvasView.invalidate(); refreshUndoRedoButtons(); refreshPos(); triggerAutosave()
            })
        }
        root.addView(wrapHScroll(alignRow1))
        root.addView(wrapHScroll(alignRow2))

        root.addView(sectionTitle("Precision Nudge Step"))
        val stepRow = horizontalRow()
        listOf(1f to "1 px", 5f to "5 px", 10f to "10 px", 25f to "25 px").forEach { (step, lbl) ->
            val sel = nudgeStepPx == step
            stepRow.addView(pillButton(lbl, if (sel) colorGold else colorSurfaceAlt, if (sel) Color.BLACK else colorTextPrimary) {
                nudgeStepPx = step
                toast("Nudge step: $lbl")
            })
        }
        root.addView(wrapHScroll(stepRow))

        val nudgeRow = horizontalRow().apply {
            gravity = Gravity.CENTER
            addView(pillButton("◀ Left", colorSurfaceAlt, colorTextPrimary) {
                undoManager.pushSnapshot(canvasView.project)
                layer.x -= nudgeStepPx; canvasView.invalidate(); refreshUndoRedoButtons(); refreshPos(); triggerAutosave()
            })
            addView(pillButton("▲ Up", colorSurfaceAlt, colorTextPrimary) {
                undoManager.pushSnapshot(canvasView.project)
                layer.y -= nudgeStepPx; canvasView.invalidate(); refreshUndoRedoButtons(); refreshPos(); triggerAutosave()
            })
            addView(pillButton("▼ Down", colorSurfaceAlt, colorTextPrimary) {
                undoManager.pushSnapshot(canvasView.project)
                layer.y += nudgeStepPx; canvasView.invalidate(); refreshUndoRedoButtons(); refreshPos(); triggerAutosave()
            })
            addView(pillButton("Right ▶", colorSurfaceAlt, colorTextPrimary) {
                undoManager.pushSnapshot(canvasView.project)
                layer.x += nudgeStepPx; canvasView.invalidate(); refreshUndoRedoButtons(); refreshPos(); triggerAutosave()
            })
        }
        root.addView(wrapHScroll(nudgeRow))

        newDialog()
            .setTitle("Align & Precision Nudge")
            .setView(root)
            .setPositiveButton("Done", null)
            .show()
    }

    // ==================== SHARED LAYER ACTIONS ====================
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
        triggerAutosave()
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
            triggerAutosave()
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
            triggerAutosave()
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
            triggerAutosave()
            toast("Removed layer")
        }
    }

    private fun appendLayerOrderActions(row: LinearLayout, layer: PainterLayer) {
        row.addView(pillButton("Copy", colorSurfaceAlt, colorTextPrimary) { duplicateLayer(layer) })
        row.addView(pillButton("To Front", colorSurfaceAlt, colorTextPrimary) { bringLayerToFront(layer) })
        row.addView(pillButton("To Back", colorSurfaceAlt, colorTextPrimary) { sendLayerToBack(layer) })
        row.addView(pillButton("Align", colorSurfaceAlt, colorGold) { showAlignAndNudgeDialog() })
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
        PresetsAndQuotes.canvasPresets.take(7).forEach { preset ->
            val isCurrent = canvasView.project.width == preset.width && canvasView.project.height == preset.height
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(11), dp(7), dp(11), dp(7))
                background = roundRectDrawable(
                    if (isCurrent) colorSelectedCard else colorSurfaceAlt,
                    if (isCurrent) colorEmerald else colorDivider,
                    if (isCurrent) 2 else 1,
                    12f
                )
                val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                lp.marginEnd = dp(8)
                layoutParams = lp
                setOnClickListener { applyCanvasSize(preset.width, preset.height, preset.label) }
            }

            val maxBox = dp(26).toFloat()
            val ratio = preset.width.toFloat() / preset.height.toFloat()
            val boxW = if (ratio >= 1f) maxBox.toInt() else (maxBox * ratio).toInt().coerceAtLeast(dp(12))
            val boxH = if (ratio >= 1f) (maxBox / ratio).toInt().coerceAtLeast(dp(12)) else maxBox.toInt()
            val previewBox = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(boxW, boxH).apply { bottomMargin = dp(4) }
                background = roundRectDrawable(Color.TRANSPARENT, if (isCurrent) colorGold else colorTextSecondary, 1, 3f)
            }

            val ratioTv = TextView(this).apply {
                text = preset.label
                textSize = 12.5f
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
            textSize = 13f
            setText(projectSearchQuery)
            setSelection(projectSearchQuery.length)
            setPadding(dp(12), dp(9), dp(12), dp(9))
            background = roundRectDrawable(colorSurfaceAlt, colorDivider, 1, 12f)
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
            emptyHint.text = if (list.isEmpty() && query.isNotBlank()) {
                "No projects match \"$query\"."
            } else {
                "No saved projects yet. Tap 'Save Project' to save your current design."
            }
            list.forEach { meta ->
                projectsListContainer.addView(
                    buildProjectCard(meta, compact = true) { renderInlineProjects(projectSearchQuery) }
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
        val cardW = if (compact) dp(164) else ViewGroup.LayoutParams.MATCH_PARENT
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = roundRectDrawable(
                if (isCurrent) colorSelectedCard else colorSurfaceAlt,
                if (isCurrent) colorEmerald else colorDivider,
                1,
                12f
            )
            layoutParams = LinearLayout.LayoutParams(cardW, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                if (compact) marginEnd = dp(8) else bottomMargin = dp(8)
            }
        }

        val thumbView = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                if (compact) dp(88) else dp(132)
            ).apply { bottomMargin = dp(6) }
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundColor(colorBgDark)
            val bmp = ProjectRepository.loadThumbnailBitmap(meta.thumbPath)
            if (bmp != null) setImageBitmap(bmp) else setImageResource(android.R.drawable.ic_menu_gallery)
            setOnClickListener { openSavedProject(meta) }
        }

        val nameTv = TextView(this).apply {
            text = meta.name
            textSize = 13f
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

        btnRow.addView(miniCardBtn("Edit", colorEmerald, Color.BLACK) { openSavedProject(meta) })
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
            textSize = 11f
            setTextColor(fg)
            gravity = Gravity.CENTER
            setPadding(dp(6), dp(6), dp(6), dp(6))
            background = roundRectDrawable(bg, colorDivider, 1, 8f)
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
            updateTopBarIndicators()
            refreshUndoRedoButtons()
            refreshActivePanel()
            triggerAutosave()
            toast("Opened: ${meta.name}")
        } else {
            toast("Could not load project")
        }
    }

    private fun confirmDeleteProject(meta: ProjectMeta, onDeleted: () -> Unit) {
        newDialog()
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
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = roundRectDrawable(colorSurfaceAlt, colorEmerald, 1, 12f)
            isSingleLine = true
        }
        root.addView(searchInput, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(10)
        })

        val listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply { addView(listContainer) }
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
                leftWrap.addView(buildProjectCard(items[i], compact = false) {
                    populate(localQuery)
                    if (activePanel == ActivePanel.HOME) refreshActivePanel()
                })
                row.addView(leftWrap)

                val rightWrap = LinearLayout(this).apply {
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(6) }
                }
                if (i + 1 < items.size) {
                    rightWrap.addView(buildProjectCard(items[i + 1], compact = false) {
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

        val dialog = newDialog()
            .setTitle("My Projects")
            .setView(root)
            .setPositiveButton("Save Current") { _, _ -> showSaveToMyProjectsDialog() }
            .setNegativeButton("Close", null)
            .show()
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun showSaveToMyProjectsDialog(onSaved: (() -> Unit)? = null) {
        val input = EditText(this).apply {
            setText(canvasView.project.projectName)
            setTextColor(colorTextPrimary)
            setHintTextColor(colorTextSecondary)
            hint = "Project name"
            setSelection(text.length)
        }
        newDialog()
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
                    onSaved?.invoke()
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
                    onSaved?.invoke()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showNewProjectDialog() {
        val labels = PresetsAndQuotes.canvasPresets.map { "${it.label} — ${it.subtitle} (${it.width}×${it.height})" }.toTypedArray()
        newDialog()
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
                updateTopBarIndicators()
                refreshUndoRedoButtons()
                refreshActivePanel()
                triggerAutosave()
                toast("Created ${preset.label} canvas (${preset.width}×${preset.height})")
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun applyCanvasSize(newWidth: Int, newHeight: Int, label: String? = null) {
        val w = newWidth.coerceIn(64, 4096)
        val h = newHeight.coerceIn(64, 4096)
        undoManager.pushSnapshot(canvasView.project)
        canvasView.project.width = w
        canvasView.project.height = h
        canvasView.invalidateDrawCache()
        canvasView.invalidateBackgroundCache()
        canvasView.resetViewport()
        updateTitleBar()
        refreshUndoRedoButtons()
        refreshActivePanel()
        triggerAutosave()
        val msg = if (label != null) "Canvas set to $label (${w}×${h})" else "Canvas resized to ${w}×${h}"
        toast(msg)
    }

    // ==================== 2. TEXT OPTIONS ====================
    private fun buildTextOptionsPanel() {
        val textLayer = canvasView.getSelectedLayer() as? TextLayer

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
                addView(pillButton("Align", colorSurfaceAlt, colorGold) { showAlignAndNudgeDialog() })
            } else {
                addView(pillButton("Font Import", colorSurfaceAlt, colorEmerald) { launchFontImport() })
            }
            addView(pillButton("Quotes", colorSurfaceAlt, colorTextPrimary) { showQuotesDialog() })
        }
        optionsContent.addView(wrapHScroll(topRow))

        if (textLayer == null) {
            optionsContent.addView(infoText("Select a text layer on canvas or tap '+ Text' to start typing."))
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
                            confirmDeleteImportedFont(fontFile)
                            true
                        }
                        addView(btn)
                    }
                }
                optionsContent.addView(wrapHScroll(fontRow))

                optionsContent.addView(sliderRow("Font Size", textLayer.textSize.toInt(), 16, 240, "px") { v ->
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
                optionsContent.addView(colorSwatchRow(PALETTE_COLORS, textLayer.color) { chosen ->
                    mutateText(textLayer) { gradientColors = null; color = chosen }
                })
                optionsContent.addView(infoText("Gradient Presets:"))
                val gradRow = horizontalRow()
                GRADIENT_PRESETS.forEach { (name, pair) ->
                    gradRow.addView(pillButton(name, colorSurfaceAlt, colorGold) {
                        mutateText(textLayer) { gradientColors = pair.clone() }
                        refreshActivePanel()
                    })
                }
                optionsContent.addView(wrapHScroll(gradRow))
                if (textLayer.gradientColors != null) {
                    optionsContent.addView(sliderRow("Gradient Angle", textLayer.gradientAngle.toInt(), 0, 360, "°") { v ->
                        mutateText(textLayer, pushUndo = false) { gradientAngle = v.toFloat() }
                    })
                }
            }

            2 -> {
                optionsContent.addView(sliderRow("Stroke Width", textLayer.strokeWidth.toInt(), 0, 28, "px") { v ->
                    mutateText(textLayer, pushUndo = false) { strokeWidth = v.toFloat() }
                })
                optionsContent.addView(colorSwatchRow(PALETTE_COLORS, textLayer.strokeColor) { chosen ->
                    mutateText(textLayer) { strokeColor = chosen }
                })
                optionsContent.addView(sliderRow("Shadow Blur", textLayer.shadowRadius.toInt(), 0, 35, "px") { v ->
                    mutateText(textLayer, pushUndo = false) { shadowRadius = v.toFloat() }
                })
                optionsContent.addView(colorSwatchRow(PALETTE_COLORS, textLayer.shadowColor) { chosen ->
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
                optionsContent.addView(sliderRow("Letter Space", ((textLayer.letterSpacing + 0.1f) * 100).toInt(), 0, 90) { v ->
                    mutateText(textLayer, pushUndo = false) { letterSpacing = (v / 100f) - 0.1f }
                })
                optionsContent.addView(sliderRow("Line Spacing", (textLayer.lineSpacingMultiplier * 100).toInt(), 80, 250, "%") { v ->
                    mutateText(textLayer, pushUndo = false) { lineSpacingMultiplier = v / 100f }
                })
                optionsContent.addView(sliderRow("Rotation", (textLayer.rotation.toInt() + 180).coerceIn(0, 360), 0, 360, "°") { v ->
                    mutateText(textLayer, pushUndo = false) { rotation = (v - 180).toFloat() }
                })
            }

            4 -> {
                optionsContent.addView(sliderRow("Opacity", (textLayer.opacity * 100 / 255), 5, 100, "%") { v ->
                    mutateText(textLayer, pushUndo = false) { opacity = (v * 255 / 100).coerceIn(10, 255) }
                })
                optionsContent.addView(switchRow("Background Box", textLayer.bgEnabled) { checked ->
                    mutateText(textLayer) { bgEnabled = checked }
                    refreshActivePanel()
                })
                if (textLayer.bgEnabled) {
                    optionsContent.addView(colorSwatchRow(PALETTE_COLORS, textLayer.bgColor) { chosen ->
                        mutateText(textLayer) { bgColor = Color.argb(215, Color.red(chosen), Color.green(chosen), Color.blue(chosen)) }
                    })
                    optionsContent.addView(sliderRow("Box Padding", textLayer.bgPaddingH.toInt(), 8, 80, "px") { v ->
                        mutateText(textLayer, pushUndo = false) {
                            bgPaddingH = v.toFloat()
                            bgPaddingV = v * 0.6f
                        }
                    })
                    optionsContent.addView(sliderRow("Corner Radius", textLayer.bgCornerRadius.toInt(), 0, 60, "px") { v ->
                        mutateText(textLayer, pushUndo = false) { bgCornerRadius = v.toFloat() }
                    })
                }
            }
        }
    }

    private fun launchFontImport() {
        importFontLauncher.launch(arrayOf("font/ttf", "font/otf", "application/x-font-ttf", "application/octet-stream", "*/*"))
    }

    private fun confirmDeleteImportedFont(fontFile: File) {
        newDialog()
            .setTitle("Delete Imported Font")
            .setMessage("Remove \"${fontFile.name}\"?")
            .setPositiveButton("Delete") { _, _ ->
                canvasView.project.layers.filterIsInstance<TextLayer>().forEach { t ->
                    if (t.fontPath == fontFile.absolutePath) t.fontPath = null
                }
                fontFile.delete()
                canvasView.invalidate()
                toast("Removed font")
                refreshActivePanel()
            }
            .setNegativeButton("Cancel", null)
            .show()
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
                    triggerAutosave()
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
                        setPadding(dp(12), dp(8), dp(8), dp(8))
                        background = roundRectDrawable(colorSurfaceAlt, colorEmerald, 1, 10f)
                        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                            bottomMargin = dp(6)
                        }
                    }
                    val tv = TextView(this).apply {
                        text = style.name
                        textSize = 13.5f
                        setTextColor(colorTextPrimary)
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        setOnClickListener {
                            undoManager.pushSnapshot(canvasView.project)
                            style.applyTo(layer)
                            canvasView.invalidate()
                            refreshUndoRedoButtons()
                            refreshActivePanel()
                            triggerAutosave()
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

        dlg = newDialog()
            .setTitle("Text Styles")
            .setView(root)
            .setPositiveButton("Save Current") { _, _ ->
                val nameInput = EditText(this).apply {
                    hint = "Style name"
                    setHintTextColor(colorTextSecondary)
                    setTextColor(colorTextPrimary)
                    setText("Style ${TextStyleStore.listStyles(this@EditorActivity).size + 1}")
                }
                newDialog()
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
        newDialog()
            .setTitle("Text Remover")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> { mutateText(layer) { resetFormatting() }; refreshActivePanel(); toast("Text formatting cleared") }
                    1 -> { mutateText(layer) { strokeWidth = 0f; shadowRadius = 0f }; refreshActivePanel(); toast("Stroke & shadow removed") }
                    2 -> { mutateText(layer) { bgEnabled = false }; refreshActivePanel(); toast("Background box removed") }
                    3 -> { mutateText(layer) { curveStrength = 0f; letterSpacing = 0f; lineSpacingMultiplier = 1.15f }; refreshActivePanel(); toast("Curve & spacing reset") }
                    4 -> deleteLayer(layer)
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ==================== 3. ADD OBJECTS PANEL ====================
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
                        table.rows++; table.ensureGridSize(); canvasView.invalidate()
                        refreshUndoRedoButtons(); refreshActivePanel(); triggerAutosave()
                    }
                })
                addView(pillButton("Row -", colorSurfaceAlt, colorTextPrimary) {
                    if (table.rows > 1) {
                        undoManager.pushSnapshot(canvasView.project)
                        table.rows--; table.ensureGridSize(); canvasView.invalidate()
                        refreshUndoRedoButtons(); refreshActivePanel(); triggerAutosave()
                    }
                })
                addView(pillButton("Col +", colorSurfaceAlt, colorTextPrimary) {
                    if (table.cols < 8) {
                        undoManager.pushSnapshot(canvasView.project)
                        table.cols++; table.ensureGridSize(); canvasView.invalidate()
                        refreshUndoRedoButtons(); refreshActivePanel(); triggerAutosave()
                    }
                })
                addView(pillButton("Col -", colorSurfaceAlt, colorTextPrimary) {
                    if (table.cols > 1) {
                        undoManager.pushSnapshot(canvasView.project)
                        table.cols--; table.ensureGridSize(); canvasView.invalidate()
                        refreshUndoRedoButtons(); refreshActivePanel(); triggerAutosave()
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
            table.headerRow = checked; canvasView.invalidate(); refreshUndoRedoButtons(); triggerAutosave()
        })
        optionsContent.addView(sliderRow("Width", table.width.toInt(), 200, 1040, "px") { v ->
            table.width = v.toFloat(); canvasView.invalidate()
        })
        optionsContent.addView(sliderRow("Height", table.height.toInt(), 120, 960, "px") { v ->
            table.height = v.toFloat(); canvasView.invalidate()
        })
        optionsContent.addView(sliderRow("Text Size", table.textSize.toInt(), 14, 72, "px") { v ->
            table.textSize = v.toFloat(); canvasView.invalidate()
        })
        optionsContent.addView(sliderRow("Border Width", table.borderWidth.toInt(), 0, 14, "px") { v ->
            table.borderWidth = v.toFloat(); canvasView.invalidate()
        })
        optionsContent.addView(infoText("Header Color:"))
        optionsContent.addView(colorSwatchRow(PALETTE_COLORS, table.headerBgColor) { c ->
            undoManager.pushSnapshot(canvasView.project)
            table.headerBgColor = c; canvasView.invalidate(); refreshUndoRedoButtons(); triggerAutosave()
        })
        optionsContent.addView(infoText("Border Color:"))
        optionsContent.addView(colorSwatchRow(PALETTE_COLORS, table.borderColor) { c ->
            undoManager.pushSnapshot(canvasView.project)
            table.borderColor = c; canvasView.invalidate(); refreshUndoRedoButtons(); triggerAutosave()
        })
        optionsContent.addView(infoText("Text Color:"))
        optionsContent.addView(colorSwatchRow(PALETTE_COLORS, table.textColor) { c ->
            undoManager.pushSnapshot(canvasView.project)
            table.textColor = c; canvasView.invalidate(); refreshUndoRedoButtons(); triggerAutosave()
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
            val rowLayout = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            val rowInputs = mutableListOf<EditText>()
            for (c in 0 until table.cols) {
                val et = EditText(this).apply {
                    setText(table.cells[r][c])
                    setTextColor(colorTextPrimary)
                    setHintTextColor(colorTextSecondary)
                    hint = "R${r + 1}C${c + 1}"
                    textSize = 13f
                    isSingleLine = true
                    setPadding(dp(8), dp(8), dp(8), dp(8))
                    background = roundRectDrawable(colorSurfaceAlt, colorDivider, 1, 8f)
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
        val dialog = newDialog()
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
                triggerAutosave()
                toast("Table updated")
            }
            .setNegativeButton("Cancel", null)
            .show()
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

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
                textSize = 28f
                setPadding(dp(12), dp(8), dp(12), dp(8))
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
        optionsContent.addView(sliderRow("Size", sticker.size.toInt(), 48, 360, "px") { v ->
            sticker.size = v.toFloat(); canvasView.invalidate()
        })
        optionsContent.addView(sliderRow("Opacity", (sticker.opacity * 100 / 255), 5, 100, "%") { v ->
            sticker.opacity = (v * 255 / 100).coerceIn(10, 255); canvasView.invalidate()
        })
    }

    private fun buildImageOptionsPanel() {
        val imgLayer = canvasView.getSelectedLayer() as? ImageLayer
        val row = horizontalRow().apply {
            addView(pillButton("+ Import from Gallery", colorEmerald, Color.BLACK) {
                pickImageLauncher.launch("image/*")
            })
            if (imgLayer != null) {
                addView(pillButton("Flip H", if (imgLayer.flipH) colorGold else colorSurfaceAlt, if (imgLayer.flipH) Color.BLACK else colorTextPrimary) {
                    undoManager.pushSnapshot(canvasView.project)
                    imgLayer.flipH = !imgLayer.flipH; canvasView.invalidate(); refreshUndoRedoButtons(); refreshActivePanel(); triggerAutosave()
                })
                addView(pillButton("Flip V", if (imgLayer.flipV) colorGold else colorSurfaceAlt, if (imgLayer.flipV) Color.BLACK else colorTextPrimary) {
                    undoManager.pushSnapshot(canvasView.project)
                    imgLayer.flipV = !imgLayer.flipV; canvasView.invalidate(); refreshUndoRedoButtons(); refreshActivePanel(); triggerAutosave()
                })
                appendLayerOrderActions(this, imgLayer)
            }
        }
        optionsContent.addView(wrapHScroll(row))

        if (imgLayer == null) {
            optionsContent.addView(infoText("Import photos, logos, or transparent PNGs from your gallery."))
            return
        }
        optionsContent.addView(sliderRow("Opacity", (imgLayer.opacity * 100 / 255), 5, 100, "%") { v ->
            imgLayer.opacity = (v * 255 / 100).coerceIn(10, 255); canvasView.invalidate()
        })
        optionsContent.addView(sliderRow("Corner Radius", imgLayer.cornerRadius.toInt(), 0, 180, "px") { v ->
            imgLayer.cornerRadius = v.toFloat(); canvasView.invalidate()
        })
        optionsContent.addView(sliderRow("Border Width", imgLayer.borderWidth.toInt(), 0, 28, "px") { v ->
            imgLayer.borderWidth = v.toFloat(); canvasView.invalidate()
        })
        if (imgLayer.borderWidth > 0f) {
            optionsContent.addView(colorSwatchRow(PALETTE_COLORS, imgLayer.borderColor) { c ->
                undoManager.pushSnapshot(canvasView.project)
                imgLayer.borderColor = c; canvasView.invalidate(); refreshUndoRedoButtons(); triggerAutosave()
            })
        }
    }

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
                    refreshUndoRedoButtons(); triggerAutosave()
                }
            })
            addView(pillButton("Clear", colorSurfaceAlt, Color.parseColor("#F87171")) {
                val dl = canvasView.project.layers.lastOrNull { it is DrawLayer } as? DrawLayer
                if (dl != null && dl.strokes.isNotEmpty()) {
                    undoManager.pushSnapshot(canvasView.project)
                    dl.strokes.clear()
                    canvasView.invalidateDrawCache(dl.id)
                    refreshUndoRedoButtons(); triggerAutosave()
                    toast("Drawing cleared")
                }
            })
        }
        optionsContent.addView(wrapHScroll(modeRow))

        optionsContent.addView(sliderRow("Brush Size", canvasView.brushSize.toInt(), 3, 96, "px") { v ->
            canvasView.brushSize = v.toFloat()
        })
        if (!canvasView.isEraser) {
            if (canvasView.brushMode == BrushMode.NEON || canvasView.brushMode == BrushMode.BLUR) {
                val radiusLabel = if (canvasView.brushMode == BrushMode.NEON) "Neon Glow" else "Blur Radius"
                optionsContent.addView(sliderRow(radiusLabel, canvasView.brushBlurRadius.toInt(), 4, 48, "px") { v ->
                    canvasView.brushBlurRadius = v.toFloat()
                })
            }
            optionsContent.addView(sliderRow("Opacity", (canvasView.brushAlpha * 100 / 255), 10, 100, "%") { v ->
                canvasView.brushAlpha = (v * 255 / 100).coerceIn(20, 255)
            })
            optionsContent.addView(colorSwatchRow(PALETTE_COLORS, canvasView.brushColor) { chosen ->
                canvasView.brushColor = chosen
            })
        }
    }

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

        val quickRow = horizontalRow()
        listOf(
            ShapeType.RECT, ShapeType.ROUNDED_RECT, ShapeType.CIRCLE, ShapeType.TRIANGLE,
            ShapeType.STAR, ShapeType.HEART, ShapeType.HEXAGON, ShapeType.CRESCENT,
            ShapeType.SPEECH_BUBBLE, ShapeType.SHIELD, ShapeType.BADGE, ShapeType.CROWN
        ).forEach { type ->
            val chip = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(7), dp(5), dp(7), dp(5))
                background = roundRectDrawable(colorSurfaceAlt, colorDivider, 1, 10f)
                layoutParams = LinearLayout.LayoutParams(dp(60), ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = dp(6)
                }
                setOnClickListener { addShapeLayer(type) }
            }
            chip.addView(ShapePreviewView(this, type, colorEmerald, colorGold).apply {
                layoutParams = LinearLayout.LayoutParams(dp(36), dp(36))
            })
            chip.addView(TextView(this).apply {
                text = type.label
                textSize = 9.5f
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
            shape.fillEnabled = checked; canvasView.invalidate(); refreshUndoRedoButtons(); refreshActivePanel(); triggerAutosave()
        })
        if (shape.fillEnabled) {
            optionsContent.addView(colorSwatchRow(PALETTE_COLORS, shape.fillColor) { chosen ->
                undoManager.pushSnapshot(canvasView.project)
                shape.gradientColors = null; shape.fillColor = chosen; canvasView.invalidate(); refreshUndoRedoButtons(); triggerAutosave()
            })
            val gradRow = horizontalRow()
            GRADIENT_PRESETS.forEach { (name, pair) ->
                gradRow.addView(pillButton(name, colorSurfaceAlt, colorGold) {
                    undoManager.pushSnapshot(canvasView.project)
                    shape.gradientColors = pair.clone(); canvasView.invalidate(); refreshUndoRedoButtons(); triggerAutosave()
                })
            }
            optionsContent.addView(wrapHScroll(gradRow))
        }

        optionsContent.addView(sliderRow("Width", shape.width.toInt(), 60, 1040, "px") { v ->
            shape.width = v.toFloat(); canvasView.invalidate()
        })
        optionsContent.addView(sliderRow("Height", shape.height.toInt(), 60, 1040, "px") { v ->
            shape.height = v.toFloat(); canvasView.invalidate()
        })
        if (shape.shapeType == ShapeType.ROUNDED_RECT) {
            optionsContent.addView(sliderRow("Corner Radius", shape.cornerRadius.toInt(), 0, 180, "px") { v ->
                shape.cornerRadius = v.toFloat(); canvasView.invalidate()
            })
        }
        optionsContent.addView(sliderRow("Opacity", (shape.opacity * 100 / 255), 5, 100, "%") { v ->
            shape.opacity = (v * 255 / 100).coerceIn(10, 255); canvasView.invalidate()
        })
        optionsContent.addView(sliderRow("Stroke Width", shape.strokeWidth.toInt(), 0, 32, "px") { v ->
            shape.strokeWidth = v.toFloat(); canvasView.invalidate()
        })
        optionsContent.addView(infoText("Stroke Style:"))
        optionsContent.addView(strokeStyleRow(shape.strokeStyle) { st ->
            undoManager.pushSnapshot(canvasView.project)
            shape.strokeStyle = st
            if (shape.strokeWidth <= 0f) shape.strokeWidth = 6f
            canvasView.invalidate(); refreshUndoRedoButtons(); refreshActivePanel(); triggerAutosave()
        })
        optionsContent.addView(infoText("Stroke Color:"))
        optionsContent.addView(colorSwatchRow(PALETTE_COLORS, shape.strokeColor) { c ->
            undoManager.pushSnapshot(canvasView.project)
            shape.strokeColor = c
            if (shape.strokeWidth <= 0f) shape.strokeWidth = 6f
            canvasView.invalidate(); refreshUndoRedoButtons(); triggerAutosave()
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
                        setPadding(dp(4), dp(8), dp(4), dp(8))
                        background = roundRectDrawable(colorSurfaceAlt, colorDivider, 1, 10f)
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                            marginEnd = if (c < cols - 1) dp(6) else 0
                        }
                        setOnClickListener {
                            if (replaceTarget != null) {
                                undoManager.pushSnapshot(canvasView.project)
                                replaceTarget.shapeType = type
                                replaceTarget.name = type.label
                                canvasView.invalidate(); refreshUndoRedoButtons(); refreshActivePanel(); triggerAutosave()
                            } else {
                                addShapeLayer(type)
                            }
                            dlg?.dismiss()
                        }
                    }
                    cell.addView(ShapePreviewView(this, type, colorEmerald, colorGold).apply {
                        layoutParams = LinearLayout.LayoutParams(dp(46), dp(46))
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
                    row.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
                }
            }
            root.addView(row)
            i += cols
        }
        val scroll = ScrollView(this).apply { addView(root) }
        dlg = newDialog()
            .setTitle("Shapes (${shapes.size} Vector Shapes)")
            .setView(scroll)
            .setNegativeButton("Close", null)
            .show()
        dlg.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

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
                    canvasView.invalidate(); refreshActivePanel()
                })
                addView(pillButton(
                    if (canvasView.isBezierAddPointMode) "Tap Canvas: ON" else "Tap to Add Pt",
                    if (canvasView.isBezierAddPointMode) colorEmerald else colorSurfaceAlt,
                    if (canvasView.isBezierAddPointMode) Color.BLACK else colorTextPrimary
                ) {
                    canvasView.isBezierEditMode = true
                    canvasView.isBezierAddPointMode = !canvasView.isBezierAddPointMode
                    canvasView.invalidate(); refreshActivePanel()
                })
                addView(pillButton("+ Point", colorSurfaceAlt, colorTextPrimary) {
                    undoManager.pushSnapshot(canvasView.project)
                    val last = bez.points.lastOrNull() ?: BezierNode(0f, 0f)
                    bez.points.add(BezierNode(last.x + 80f, last.y + (if (bez.points.size % 2 == 0) -70f else 70f)))
                    canvasView.invalidate(); refreshUndoRedoButtons(); refreshActivePanel(); triggerAutosave()
                })
                addView(pillButton("- Point", colorSurfaceAlt, colorTextPrimary) {
                    if (bez.points.size > 2) {
                        undoManager.pushSnapshot(canvasView.project)
                        bez.points.removeAt(bez.points.lastIndex)
                        canvasView.invalidate(); refreshUndoRedoButtons(); refreshActivePanel(); triggerAutosave()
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
            bez.isSmooth = checked; canvasView.invalidate(); refreshUndoRedoButtons(); triggerAutosave()
        })
        optionsContent.addView(switchRow("Close Path", bez.isClosed) { checked ->
            undoManager.pushSnapshot(canvasView.project)
            bez.isClosed = checked; canvasView.invalidate(); refreshUndoRedoButtons(); triggerAutosave()
        })
        optionsContent.addView(switchRow("Fill Area", bez.fillEnabled) { checked ->
            undoManager.pushSnapshot(canvasView.project)
            bez.fillEnabled = checked
            if (checked) bez.isClosed = true
            canvasView.invalidate(); refreshUndoRedoButtons(); refreshActivePanel(); triggerAutosave()
        })
        if (bez.fillEnabled) {
            optionsContent.addView(infoText("Fill Color:"))
            optionsContent.addView(colorSwatchRow(PALETTE_COLORS, bez.fillColor) { c ->
                undoManager.pushSnapshot(canvasView.project)
                bez.fillColor = Color.argb(175, Color.red(c), Color.green(c), Color.blue(c))
                canvasView.invalidate(); refreshUndoRedoButtons(); triggerAutosave()
            })
        }
        optionsContent.addView(sliderRow("Stroke Width", bez.strokeWidth.toInt(), 0, 36, "px") { v ->
            bez.strokeWidth = v.toFloat(); canvasView.invalidate()
        })
        optionsContent.addView(sliderRow("Tension", (bez.tension * 100).toInt(), 10, 80, "%") { v ->
            bez.tension = v / 100f; canvasView.invalidate()
        })
        optionsContent.addView(infoText("Stroke Style:"))
        optionsContent.addView(strokeStyleRow(bez.strokeStyle) { st ->
            undoManager.pushSnapshot(canvasView.project)
            bez.strokeStyle = st; canvasView.invalidate(); refreshUndoRedoButtons(); refreshActivePanel(); triggerAutosave()
        })
        optionsContent.addView(infoText("Stroke Color:"))
        optionsContent.addView(colorSwatchRow(PALETTE_COLORS, bez.strokeColor) { c ->
            undoManager.pushSnapshot(canvasView.project)
            bez.strokeColor = c; canvasView.invalidate(); refreshUndoRedoButtons(); triggerAutosave()
        })
    }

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
                arrow.endHead = style; canvasView.invalidate(); refreshUndoRedoButtons(); refreshActivePanel(); triggerAutosave()
            })
        }
        optionsContent.addView(wrapHScroll(endHeadRow))

        optionsContent.addView(infoText("Start Head Style:"))
        val startHeadRow = horizontalRow()
        ArrowHeadStyle.values().forEach { style ->
            val sel = arrow.startHead == style
            startHeadRow.addView(pillButton(style.label, if (sel) colorEmerald else colorSurfaceAlt, if (sel) Color.BLACK else colorTextPrimary) {
                undoManager.pushSnapshot(canvasView.project)
                arrow.startHead = style; canvasView.invalidate(); refreshUndoRedoButtons(); refreshActivePanel(); triggerAutosave()
            })
        }
        optionsContent.addView(wrapHScroll(startHeadRow))

        optionsContent.addView(sliderRow("Length", arrow.length.toInt(), 80, 960, "px") { v ->
            arrow.length = v.toFloat(); canvasView.invalidate()
        })
        optionsContent.addView(sliderRow("Line Width", arrow.lineWidth.toInt(), 4, 48, "px") { v ->
            arrow.lineWidth = v.toFloat(); canvasView.invalidate()
        })
        optionsContent.addView(sliderRow("Head Size", arrow.headSize.toInt(), 18, 140, "px") { v ->
            arrow.headSize = v.toFloat(); canvasView.invalidate()
        })
        optionsContent.addView(sliderRow("Curve Bend", (arrow.curveAmount + 240).toInt(), 0, 480) { v ->
            arrow.curveAmount = (v - 240).toFloat(); canvasView.invalidate()
        })
        optionsContent.addView(sliderRow("Outline", arrow.outlineWidth.toInt(), 0, 16, "px") { v ->
            arrow.outlineWidth = v.toFloat(); canvasView.invalidate()
        })
        optionsContent.addView(infoText("Stroke Style:"))
        optionsContent.addView(strokeStyleRow(arrow.strokeStyle) { st ->
            undoManager.pushSnapshot(canvasView.project)
            arrow.strokeStyle = st; canvasView.invalidate(); refreshUndoRedoButtons(); refreshActivePanel(); triggerAutosave()
        })
        optionsContent.addView(infoText("Arrow Color:"))
        optionsContent.addView(colorSwatchRow(PALETTE_COLORS, arrow.color) { c ->
            undoManager.pushSnapshot(canvasView.project)
            arrow.color = c; canvasView.invalidate(); refreshUndoRedoButtons(); triggerAutosave()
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

    // ==================== 4. BACKGROUND & STUDIO FX PANEL (PHASE 3 COMPLETE) ====================
    private fun buildBackgroundOptionsPanel() {
        val tabs = listOf("Color", "Blur", "Filters", "Size", "Crop & Rotate", "FX Overlay")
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
            0 -> buildBgColorSubPanel()
            1 -> buildBgBlurSubPanel()
            2 -> buildEffectsOptionsPanel()
            3 -> buildBgSizeUnitsSubPanel()
            4 -> buildBgCropRotateSubPanel()
            5 -> buildBgOverlayFxSubPanel()
        }
    }

    private fun buildBgColorSubPanel() {
        val bg = canvasView.project.background
        val actionRow = horizontalRow().apply {
            addView(pillButton(
                "Transparent",
                if (bg.mode == BackgroundMode.TRANSPARENT) colorEmerald else colorSurfaceAlt,
                if (bg.mode == BackgroundMode.TRANSPARENT) Color.BLACK else colorGold
            ) {
                undoManager.pushSnapshot(canvasView.project)
                canvasView.project.background.mode = BackgroundMode.TRANSPARENT
                canvasView.invalidateBackgroundCache(); refreshUndoRedoButtons(); refreshActivePanel(); triggerAutosave()
            })
            addView(pillButton("From Gallery", colorEmerald, Color.BLACK) {
                pickBgImageLauncher.launch("image/*")
            })
            if (bg.mode == BackgroundMode.GRADIENT) {
                addView(pillButton(
                    if (bg.isRadialGradient) "Radial" else "Linear",
                    colorGold, Color.BLACK
                ) {
                    undoManager.pushSnapshot(canvasView.project)
                    bg.isRadialGradient = !bg.isRadialGradient
                    canvasView.invalidateBackgroundCache(); refreshUndoRedoButtons(); refreshActivePanel(); triggerAutosave()
                })
                addView(pillButton("Color 1", colorSurfaceAlt, colorTextPrimary) {
                    val cur = bg.gradientColors.getOrElse(0) { colorEmerald }
                    ColorPickerDialogHelper.show(this@EditorActivity, cur, currentTheme, "Gradient Start Color") { picked ->
                        undoManager.pushSnapshot(canvasView.project)
                        val c2 = bg.gradientColors.getOrElse(1) { Color.BLACK }
                        bg.gradientColors = intArrayOf(picked, c2)
                        canvasView.invalidateBackgroundCache(); refreshUndoRedoButtons(); triggerAutosave()
                    }
                })
                addView(pillButton("Color 2", colorSurfaceAlt, colorTextPrimary) {
                    val cur = bg.gradientColors.getOrElse(1) { Color.BLACK }
                    ColorPickerDialogHelper.show(this@EditorActivity, cur, currentTheme, "Gradient End Color") { picked ->
                        undoManager.pushSnapshot(canvasView.project)
                        val c1 = bg.gradientColors.getOrElse(0) { colorEmerald }
                        bg.gradientColors = intArrayOf(c1, picked)
                        canvasView.invalidateBackgroundCache(); refreshUndoRedoButtons(); triggerAutosave()
                    }
                })
            }
        }
        optionsContent.addView(wrapHScroll(actionRow))

        optionsContent.addView(infoText("Solid Color (+ for Custom Hex/RGB):"))
        optionsContent.addView(colorSwatchRow(PALETTE_COLORS, bg.solidColor) { chosen ->
            undoManager.pushSnapshot(canvasView.project)
            bg.mode = BackgroundMode.SOLID
            bg.solidColor = chosen
            canvasView.invalidateBackgroundCache(); refreshUndoRedoButtons(); refreshActivePanel(); triggerAutosave()
        })

        optionsContent.addView(infoText("Studio Gradients:"))
        val gradRow = horizontalRow()
        GRADIENT_PRESETS.forEach { (name, pair) ->
            gradRow.addView(pillButton(name, colorSurfaceAlt, colorGold) {
                undoManager.pushSnapshot(canvasView.project)
                bg.mode = BackgroundMode.GRADIENT
                bg.gradientColors = pair.clone()
                canvasView.invalidateBackgroundCache(); refreshUndoRedoButtons(); refreshActivePanel(); triggerAutosave()
            })
        }
        optionsContent.addView(wrapHScroll(gradRow))

        if (bg.mode == BackgroundMode.GRADIENT && !bg.isRadialGradient) {
            optionsContent.addView(sliderRow("Grad Angle", bg.gradientAngle.toInt(), 0, 360, "°") { v ->
                bg.gradientAngle = v.toFloat(); canvasView.invalidateBackgroundCache()
            })
        }
    }

    private fun buildBgBlurSubPanel() {
        val bg = canvasView.project.background
        optionsContent.addView(infoText("Background Blur Mode (works on images & gradients):"))
        val modeRow = horizontalRow()
        BgBlurMode.values().forEach { mode ->
            val sel = bg.blurMode == mode
            modeRow.addView(pillButton(mode.label, if (sel) colorEmerald else colorSurfaceAlt, if (sel) Color.BLACK else colorTextPrimary) {
                undoManager.pushSnapshot(canvasView.project)
                bg.blurMode = mode
                if (mode != BgBlurMode.NONE && bg.blurStrength < 10f) bg.blurStrength = 35f
                canvasView.invalidateBackgroundCache(); refreshUndoRedoButtons(); refreshActivePanel(); triggerAutosave()
            })
        }
        optionsContent.addView(wrapHScroll(modeRow))

        if (bg.blurMode != BgBlurMode.NONE) {
            optionsContent.addView(sliderRow("Blur Strength", bg.blurStrength.toInt(), 0, 100, "%") { v ->
                bg.blurStrength = v.toFloat()
                canvasView.invalidateBackgroundCache()
            })
        } else {
            optionsContent.addView(infoText("Select Gaussian, Motion, Pixelate, or Frosted to blur the background."))
        }
    }

    private fun buildEffectsOptionsPanel() {
        val f = canvasView.project.filters
        val presets = listOf(
            "Normal" to CanvasFilterConfig(vignette = f.vignette, vignetteColor = f.vignetteColor, noiseAmount = f.noiseAmount, noiseMonochrome = f.noiseMonochrome, stripesOpacity = f.stripesOpacity, stripesSpacing = f.stripesSpacing, stripesWidth = f.stripesWidth, stripesAngle = f.stripesAngle, stripesColor = f.stripesColor),
            "Cinematic" to f.copy(brightness = -0.04f, contrast = 1.25f, saturation = 1.18f, warmth = 0.15f, sepia = 0f, grayscale = false, vignette = 0.42f),
            "Vintage" to f.copy(brightness = 0.04f, contrast = 1.08f, saturation = 0.85f, warmth = 0.25f, sepia = 0.55f, grayscale = false, vignette = 0.35f),
            "B&W" to f.copy(brightness = 0f, contrast = 1.22f, saturation = 0f, warmth = 0f, sepia = 0f, grayscale = true),
            "Warm Gold" to f.copy(brightness = 0.05f, contrast = 1.12f, saturation = 1.25f, warmth = 0.55f, sepia = 0.18f, grayscale = false),
            "Cool Cyber" to f.copy(brightness = 0f, contrast = 1.22f, saturation = 1.3f, warmth = -0.55f, sepia = 0f, grayscale = false),
            "Vivid Pop" to f.copy(brightness = 0.05f, contrast = 1.28f, saturation = 1.55f, warmth = 0.08f, sepia = 0f, grayscale = false),
            "Matte Fade" to f.copy(brightness = 0.12f, contrast = 0.82f, saturation = 0.78f, warmth = 0.1f, sepia = 0.12f, grayscale = false),
            "Noir" to f.copy(brightness = -0.08f, contrast = 1.55f, saturation = 0f, warmth = 0f, sepia = 0f, grayscale = true, vignette = 0.58f)
        )
        val presetRow = horizontalRow()
        presets.forEach { (title, cfg) ->
            presetRow.addView(pillButton(title, colorSurfaceAlt, colorGold) { applyFilterPreset(cfg) })
        }
        optionsContent.addView(wrapHScroll(presetRow))

        optionsContent.addView(sliderRow("Brightness", ((f.brightness + 1f) * 50).toInt(), 0, 100) { v ->
            f.brightness = (v / 50f) - 1f; canvasView.invalidate()
        })
        optionsContent.addView(sliderRow("Contrast", (f.contrast * 100).toInt(), 40, 200, "%") { v ->
            f.contrast = v / 100f; canvasView.invalidate()
        })
        optionsContent.addView(sliderRow("Saturation", (f.saturation * 100).toInt(), 0, 200, "%") { v ->
            f.saturation = v / 100f; canvasView.invalidate()
        })
        optionsContent.addView(sliderRow("Warmth", ((f.warmth + 1f) * 50).toInt(), 0, 100) { v ->
            f.warmth = (v / 50f) - 1f; canvasView.invalidate()
        })
        optionsContent.addView(sliderRow("Sepia", (f.sepia * 100).toInt(), 0, 100, "%") { v ->
            f.sepia = v / 100f; canvasView.invalidate()
        })
    }

    private fun applyFilterPreset(cfg: CanvasFilterConfig) {
        undoManager.pushSnapshot(canvasView.project)
        canvasView.project.filters = cfg
        canvasView.invalidate()
        refreshUndoRedoButtons()
        refreshActivePanel()
        triggerAutosave()
    }

    private fun buildBgSizeUnitsSubPanel() {
        val p = canvasView.project

        // Units selector: px | in | cm | mm (at 300 DPI)
        val unitRow = horizontalRow().apply {
            addView(infoText("Unit: "))
            SizeUnit.values().forEach { u ->
                val sel = u == selectedSizeUnit
                addView(pillButton(u.label, if (sel) colorEmerald else colorSurfaceAlt, if (sel) Color.BLACK else colorTextPrimary) {
                    selectedSizeUnit = u
                    refreshActivePanel()
                })
            }
        }
        optionsContent.addView(wrapHScroll(unitRow))

        fun fmtUnit(px: Int): String =
            if (selectedSizeUnit == SizeUnit.PX) px.toString()
            else String.format(Locale.US, "%.2f", px / selectedSizeUnit.pxPerUnit)

        val dimRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(4))
        }
        val aspectRatio = p.width.toFloat() / p.height.toFloat().coerceAtLeast(1f)
        var updatingDim = false

        val wInput = EditText(this).apply {
            setText(fmtUnit(p.width))
            setTextColor(colorTextPrimary)
            setHintTextColor(colorTextSecondary)
            hint = "Width"
            textSize = 13f
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            isSingleLine = true
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = roundRectDrawable(colorSurfaceAlt, colorDivider, 1, 10f)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) }
        }
        val hInput = EditText(this).apply {
            setText(fmtUnit(p.height))
            setTextColor(colorTextPrimary)
            setHintTextColor(colorTextSecondary)
            hint = "Height"
            textSize = 13f
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            isSingleLine = true
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = roundRectDrawable(colorSurfaceAlt, colorDivider, 1, 10f)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) }
        }

        wInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (!lockAspectOnResize || updatingDim) return
                val wVal = s?.toString()?.toFloatOrNull() ?: return
                updatingDim = true
                val newH = wVal / aspectRatio
                hInput.setText(if (selectedSizeUnit == SizeUnit.PX) newH.roundToInt().toString() else String.format(Locale.US, "%.2f", newH))
                updatingDim = false
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })

        val applyBtn = pillButton("Apply", colorGold, Color.BLACK) {
            val wVal = wInput.text.toString().toFloatOrNull()
            val hVal = hInput.text.toString().toFloatOrNull()
            if (wVal == null || hVal == null || wVal <= 0f || hVal <= 0f) {
                toast("Enter valid width and height")
                return@pillButton
            }
            val pxW = (wVal * selectedSizeUnit.pxPerUnit).roundToInt().coerceIn(64, 4096)
            val pxH = (hVal * selectedSizeUnit.pxPerUnit).roundToInt().coerceIn(64, 4096)
            applyCanvasSize(pxW, pxH)
        }

        dimRow.addView(wInput)
        dimRow.addView(TextView(this).apply { text = "× "; setTextColor(colorTextSecondary); textSize = 14f })
        dimRow.addView(hInput)
        dimRow.addView(applyBtn)
        optionsContent.addView(dimRow)

        optionsContent.addView(switchRow("Lock Aspect Ratio (300 DPI for in/cm/mm)", lockAspectOnResize) { checked ->
            lockAspectOnResize = checked
        })

        optionsContent.addView(sectionTitle("Size Presets"))
        val sizeRow = horizontalRow()
        PresetsAndQuotes.canvasPresets.forEach { preset ->
            val sel = p.width == preset.width && p.height == preset.height
            sizeRow.addView(
                pillButton("${preset.label} (${preset.width}×${preset.height})", if (sel) colorEmerald else colorSurfaceAlt, if (sel) Color.BLACK else colorTextPrimary) {
                    applyCanvasSize(preset.width, preset.height, preset.label)
                }
            )
        }
        optionsContent.addView(wrapHScroll(sizeRow))
    }

    private fun buildBgCropRotateSubPanel() {
        optionsContent.addView(sectionTitle("Crop Canvas"))
        val cropRow = horizontalRow().apply {
            addView(pillButton("Custom Crop...", colorGold, Color.BLACK) { showCustomCropDialog() })
            listOf(
                "1:1" to (1f to 1f),
                "16:9" to (16f to 9f),
                "4:5" to (4f to 5f),
                "3:4" to (3f to 4f),
                "4:3" to (4f to 3f),
                "3:2" to (3f to 2f)
            ).forEach { (lbl, ratio) ->
                addView(pillButton("Crop $lbl", colorSurfaceAlt, colorTextPrimary) {
                    undoManager.pushSnapshot(canvasView.project)
                    CanvasTransformHelper.cropToAspectRatio(canvasView.project, ratio.first, ratio.second)
                    canvasView.invalidateDrawCache()
                    canvasView.invalidateBackgroundCache()
                    canvasView.resetViewport()
                    updateTitleBar(); refreshUndoRedoButtons(); refreshActivePanel(); triggerAutosave()
                    toast("Cropped canvas to $lbl (${canvasView.project.width}×${canvasView.project.height})")
                })
            }
        }
        optionsContent.addView(wrapHScroll(cropRow))

        optionsContent.addView(sectionTitle("Rotate & Flip Canvas"))
        val rotRow = horizontalRow().apply {
            addView(pillButton("↻ Rotate 90° CW", colorEmerald, Color.BLACK) {
                undoManager.pushSnapshot(canvasView.project)
                CanvasTransformHelper.rotateCanvas90(canvasView.project, clockwise = true)
                canvasView.invalidateDrawCache(); canvasView.invalidateBackgroundCache(); canvasView.resetViewport()
                updateTitleBar(); refreshUndoRedoButtons(); triggerAutosave()
                toast("Rotated 90° clockwise")
            })
            addView(pillButton("↺ Rotate 90° CCW", colorSurfaceAlt, colorGold) {
                undoManager.pushSnapshot(canvasView.project)
                CanvasTransformHelper.rotateCanvas90(canvasView.project, clockwise = false)
                canvasView.invalidateDrawCache(); canvasView.invalidateBackgroundCache(); canvasView.resetViewport()
                updateTitleBar(); refreshUndoRedoButtons(); triggerAutosave()
                toast("Rotated 90° counter-clockwise")
            })
            addView(pillButton("Rotate 180°", colorSurfaceAlt, colorTextPrimary) {
                undoManager.pushSnapshot(canvasView.project)
                CanvasTransformHelper.rotateCanvas180(canvasView.project)
                canvasView.invalidateDrawCache(); canvasView.invalidateBackgroundCache()
                refreshUndoRedoButtons(); triggerAutosave()
                toast("Rotated 180°")
            })
            addView(pillButton("Flip H", colorSurfaceAlt, colorTextPrimary) {
                undoManager.pushSnapshot(canvasView.project)
                CanvasTransformHelper.flipCanvasHorizontal(canvasView.project)
                canvasView.invalidateDrawCache(); canvasView.invalidateBackgroundCache()
                refreshUndoRedoButtons(); triggerAutosave()
                toast("Flipped canvas horizontally")
            })
            addView(pillButton("Flip V", colorSurfaceAlt, colorTextPrimary) {
                undoManager.pushSnapshot(canvasView.project)
                CanvasTransformHelper.flipCanvasVertical(canvasView.project)
                canvasView.invalidateDrawCache(); canvasView.invalidateBackgroundCache()
                refreshUndoRedoButtons(); triggerAutosave()
                toast("Flipped canvas vertically")
            })
        }
        optionsContent.addView(wrapHScroll(rotRow))
    }

    private fun showCustomCropDialog() {
        val p = canvasView.project
        var trimL = 0
        var trimR = 0
        var trimT = 0
        var trimB = 0

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(10))
            setBackgroundColor(colorBgDark)
        }
        val previewTv = TextView(this).apply {
            textSize = 13f
            setTextColor(colorGold)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(8))
        }
        fun updatePreview() {
            val lPx = (p.width * trimL / 100f).roundToInt()
            val rPx = (p.width * (100 - trimR) / 100f).roundToInt()
            val tPx = (p.height * trimT / 100f).roundToInt()
            val bPx = (p.height * (100 - trimB) / 100f).roundToInt()
            val nw = (rPx - lPx).coerceAtLeast(64)
            val nh = (bPx - tPx).coerceAtLeast(64)
            previewTv.text = "Result Size: $nw × $nh px (from ${p.width} × ${p.height})"
        }
        updatePreview()
        root.addView(previewTv)
        root.addView(sliderRow("Trim Left", 0, 0, 40, "%") { trimL = it; updatePreview() })
        root.addView(sliderRow("Trim Right", 0, 0, 40, "%") { trimR = it; updatePreview() })
        root.addView(sliderRow("Trim Top", 0, 0, 40, "%") { trimT = it; updatePreview() })
        root.addView(sliderRow("Trim Bottom", 0, 0, 40, "%") { trimB = it; updatePreview() })

        newDialog()
            .setTitle("Custom Crop Canvas")
            .setView(root)
            .setPositiveButton("Crop") { _, _ ->
                val lPx = (p.width * trimL / 100f).roundToInt()
                val rPx = (p.width * (100 - trimR) / 100f).roundToInt()
                val tPx = (p.height * trimT / 100f).roundToInt()
                val bPx = (p.height * (100 - trimB) / 100f).roundToInt()
                undoManager.pushSnapshot(canvasView.project)
                CanvasTransformHelper.cropCanvas(canvasView.project, lPx, tPx, rPx, bPx)
                canvasView.invalidateDrawCache(); canvasView.invalidateBackgroundCache(); canvasView.resetViewport()
                updateTitleBar(); refreshUndoRedoButtons(); refreshActivePanel(); triggerAutosave()
                toast("Cropped to ${canvasView.project.width}×${canvasView.project.height}")
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun buildBgOverlayFxSubPanel() {
        val f = canvasView.project.filters

        // 1. Vignette
        optionsContent.addView(sectionTitle("Vignette"))
        optionsContent.addView(sliderRow("Vignette", (f.vignette * 100).toInt(), 0, 100, "%") { v ->
            f.vignette = v / 100f; canvasView.invalidate()
        })
        optionsContent.addView(colorSwatchRow(PALETTE_COLORS, f.vignetteColor) { c ->
            undoManager.pushSnapshot(canvasView.project)
            f.vignetteColor = c
            if (f.vignette < 0.05f) f.vignette = 0.4f
            canvasView.invalidate(); refreshUndoRedoButtons(); refreshActivePanel(); triggerAutosave()
        })

        // 2. Noise (Film Grain)
        optionsContent.addView(sectionTitle("Noise (Film Grain)"))
        optionsContent.addView(sliderRow("Noise", (f.noiseAmount * 100).toInt(), 0, 100, "%") { v ->
            f.noiseAmount = v / 100f; canvasView.invalidate()
        })
        optionsContent.addView(switchRow("Monochrome Grain", f.noiseMonochrome) { checked ->
            undoManager.pushSnapshot(canvasView.project)
            f.noiseMonochrome = checked; canvasView.invalidate(); refreshUndoRedoButtons(); triggerAutosave()
        })

        // 3. Stripes
        optionsContent.addView(sectionTitle("Stripes Overlay"))
        optionsContent.addView(sliderRow("Opacity", (f.stripesOpacity * 100).toInt(), 0, 100, "%") { v ->
            f.stripesOpacity = v / 100f; canvasView.invalidate()
        })
        optionsContent.addView(sliderRow("Spacing", f.stripesSpacing.toInt(), 12, 120, "px") { v ->
            f.stripesSpacing = v.toFloat(); canvasView.invalidate()
        })
        optionsContent.addView(sliderRow("Stripe Width", f.stripesWidth.toInt(), 2, 40, "px") { v ->
            f.stripesWidth = v.toFloat(); canvasView.invalidate()
        })
        optionsContent.addView(sliderRow("Angle", f.stripesAngle.toInt(), 0, 180, "°") { v ->
            f.stripesAngle = v.toFloat(); canvasView.invalidate()
        })
        optionsContent.addView(colorSwatchRow(PALETTE_COLORS, f.stripesColor) { c ->
            undoManager.pushSnapshot(canvasView.project)
            f.stripesColor = c
            if (f.stripesOpacity < 0.05f) f.stripesOpacity = 0.25f
            canvasView.invalidate(); refreshUndoRedoButtons(); refreshActivePanel(); triggerAutosave()
        })
    }

    // ==================== 5. SETTINGS PANEL (PHASE 3 COMPLETE) ====================
    private fun buildSettingsPanel() {
        val tabs = listOf("Themes", "Smart Guides", "Resources", "Notes")
        val tabRow = horizontalRow()
        tabs.forEachIndexed { idx, title ->
            val selected = idx == activeSettingsSubTab
            tabRow.addView(
                pillButton(title, if (selected) colorGold else colorSurfaceAlt, if (selected) Color.BLACK else colorTextPrimary) {
                    activeSettingsSubTab = idx
                    refreshActivePanel()
                }
            )
        }
        optionsContent.addView(wrapHScroll(tabRow))

        when (activeSettingsSubTab) {
            0 -> buildSettingsThemesPanel()
            1 -> buildSettingsSmartGuidesPanel()
            2 -> buildSettingsResourcesPanel()
            3 -> buildSettingsNotesPanel()
        }
    }

    private fun buildSettingsThemesPanel() {
        optionsContent.addView(infoText("Choose Studio Theme (applies immediately):"))
        val themeRow = horizontalRow()
        AppThemes.all.forEach { theme ->
            val isCurrent = theme.id == currentTheme.id
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(10), dp(12), dp(10))
                background = roundRectDrawable(
                    theme.surface,
                    if (isCurrent) theme.accentPrimary else theme.divider,
                    if (isCurrent) 2 else 1,
                    12f
                )
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = dp(8)
                }
                setOnClickListener {
                    currentTheme = theme
                    EditorPrefs.setThemeId(this@EditorActivity, theme.id)
                    applyThemeToChrome()
                    toast("Theme applied: ${theme.name}")
                }
            }

            val dotsRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, dp(6))
            }
            listOf(theme.bgDark, theme.accentPrimary, theme.accentSecondary).forEach { col ->
                dotsRow.addView(View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(16), dp(16)).apply { marginEnd = dp(4) }
                    background = circleDrawable(col, theme.divider, 1)
                })
            }
            val lbl = TextView(this).apply {
                text = if (isCurrent) "✓ ${theme.name}" else theme.name
                textSize = 12f
                setTextColor(theme.textPrimary)
            }
            card.addView(dotsRow)
            card.addView(lbl)
            themeRow.addView(card)
        }
        optionsContent.addView(wrapHScroll(themeRow))
    }

    private fun buildSettingsSmartGuidesPanel() {
        optionsContent.addView(switchRow("Smart Snap Guides (center, edges, layers)", canvasView.smartGuidesEnabled) { checked ->
            canvasView.smartGuidesEnabled = checked
            EditorPrefs.setSmartGuidesEnabled(this, checked)
            toast(if (checked) "Smart Guides ON" else "Smart Guides OFF")
        })
        optionsContent.addView(switchRow("Show Grid Overlay", canvasView.showGrid) { checked ->
            canvasView.showGrid = checked
            EditorPrefs.setShowGrid(this, checked)
            updateTopBarIndicators()
            refreshActivePanel()
        })
        if (canvasView.showGrid) {
            optionsContent.addView(sliderRow("Grid Lines", canvasView.gridDivisions, 2, 12) { v ->
                canvasView.gridDivisions = v
                EditorPrefs.setGridDivisions(this, v)
            })
        }
        optionsContent.addView(switchRow("Auto-Save Recovery Snapshot", EditorPrefs.isAutoSaveEnabled(this)) { checked ->
            EditorPrefs.setAutoSaveEnabled(this, checked)
            if (checked) ProjectStorage.saveAutosave(this, canvasView.project)
            toast(if (checked) "Auto-save enabled" else "Auto-save disabled")
        })
        val utilRow = horizontalRow().apply {
            addView(pillButton("Save Recovery Now", colorEmerald, Color.BLACK) {
                val ok = ProjectStorage.saveAutosave(this@EditorActivity, canvasView.project)
                toast(if (ok) "Recovery snapshot saved" else "Failed to save snapshot")
            })
            addView(pillButton("Reset Zoom", colorSurfaceAlt, colorGold) { canvasView.resetViewport() })
            addView(pillButton("Fullscreen", colorSurfaceAlt, colorTextPrimary) { setFullscreenMode(true) })
        }
        optionsContent.addView(wrapHScroll(utilRow))
    }

    private fun buildSettingsResourcesPanel() {
        val projectsCount = ProjectRepository.listProjects(this).size
        val fonts = getImportedFonts()
        val stylesCount = TextStyleStore.listStyles(this).size
        val imagesDir = File(filesDir, "images")
        val imageFiles = imagesDir.listFiles()?.filter { it.isFile } ?: emptyList()
        val totalKb = (
            (File(filesDir, "mylab_projects").walkTopDown().filter { it.isFile }.sumOf { it.length() }) +
                (File(filesDir, "fonts").walkTopDown().filter { it.isFile }.sumOf { it.length() }) +
                (imagesDir.walkTopDown().filter { it.isFile }.sumOf { it.length() })
            ) / 1024L

        optionsContent.addView(infoText("Projects: $projectsCount • Fonts: ${fonts.size} • Saved Styles: $stylesCount • Images: ${imageFiles.size} • Disk: ${totalKb} KB"))

        val resRow = horizontalRow().apply {
            addView(pillButton("+ Import Font", colorEmerald, Color.BLACK) { launchFontImport() })
            addView(pillButton("+ Import Image", colorSurfaceAlt, colorGold) { pickImageLauncher.launch("image/*") })
            addView(pillButton("Manage Fonts", colorSurfaceAlt, colorTextPrimary) { showManageFontsDialog() })
            addView(pillButton("Clean Unused Images", colorSurfaceAlt, Color.parseColor("#F87171")) {
                val removed = cleanUnusedCachedImages()
                toast(if (removed > 0) "Cleaned $removed unused image(s)" else "No unused images found")
                refreshActivePanel()
            })
        }
        optionsContent.addView(wrapHScroll(resRow))
    }

    private fun showManageFontsDialog() {
        val fonts = getImportedFonts()
        if (fonts.isEmpty()) {
            newDialog()
                .setTitle("Imported Fonts")
                .setMessage("No custom fonts imported yet. Tap 'Import Font' to add .ttf or .otf fonts (including Bengali fonts!).")
                .setPositiveButton("Import Font") { _, _ -> launchFontImport() }
                .setNegativeButton("Close", null)
                .show()
            return
        }
        val names = fonts.map { "${it.nameWithoutExtension} (${(it.length() / 1024).coerceAtLeast(1)} KB)" }.toTypedArray()
        newDialog()
            .setTitle("Imported Fonts (Tap to Delete)")
            .setItems(names) { _, which -> confirmDeleteImportedFont(fonts[which]) }
            .setPositiveButton("Import More") { _, _ -> launchFontImport() }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun cleanUnusedCachedImages(): Int {
        val imagesDir = File(filesDir, "images")
        val allImgs = imagesDir.listFiles()?.filter { it.isFile } ?: return 0
        val referenced = HashSet<String>()

        fun collectRefs(proj: PainterProject) {
            proj.background.imagePath?.let { referenced.add(it) }
            proj.layers.filterIsInstance<ImageLayer>().forEach { referenced.add(it.imagePath) }
        }
        collectRefs(canvasView.project)
        ProjectRepository.listProjects(this).forEach { meta ->
            ProjectRepository.loadProject(this, meta.id)?.second?.let { collectRefs(it) }
        }
        ProjectStorage.loadAutosave(this)?.second?.let { collectRefs(it) }

        var removed = 0
        for (f in allImgs) {
            if (f.absolutePath !in referenced && f.delete()) removed++
        }
        return removed
    }

    private fun buildSettingsNotesPanel() {
        val projNote = canvasView.project.notes
        val globalNote = EditorPrefs.getGlobalNotes(this)

        val row = horizontalRow().apply {
            addView(pillButton("Edit Project Notes", colorEmerald, Color.BLACK) { showNotesEditorDialog(isGlobal = false) })
            addView(pillButton("Global Scratchpad", colorGold, Color.BLACK) { showNotesEditorDialog(isGlobal = true) })
        }
        optionsContent.addView(wrapHScroll(row))
        optionsContent.addView(infoText("Project Notes: ${if (projNote.isBlank()) "(empty)" else projNote.take(80)}"))
        optionsContent.addView(infoText("Global Scratchpad: ${if (globalNote.isBlank()) "(empty)" else globalNote.take(80)}"))
    }

    private fun showNotesEditorDialog(isGlobal: Boolean) {
        val input = EditText(this).apply {
            setText(if (isGlobal) EditorPrefs.getGlobalNotes(this@EditorActivity) else canvasView.project.notes)
            setTextColor(colorTextPrimary)
            setHintTextColor(colorTextSecondary)
            hint = "Write design notes, hex codes, Bengali/English copy, or client briefs..."
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 6
            gravity = Gravity.TOP or Gravity.START
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        newDialog()
            .setTitle(if (isGlobal) "Global Scratchpad" else "Project Notes — ${canvasView.project.projectName}")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                val txt = input.text.toString()
                if (isGlobal) {
                    EditorPrefs.setGlobalNotes(this, txt)
                    toast("Global scratchpad saved")
                } else {
                    canvasView.project.notes = txt
                    triggerAutosave()
                    toast("Project notes saved")
                }
                if (activePanel == ActivePanel.SETTINGS) refreshActivePanel()
            }
            .setNegativeButton("Cancel", null)
            .show()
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
                    if (selected) colorSelectedCard else colorSurfaceAlt,
                    if (selected) colorEmerald else colorDivider,
                    1, 12f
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
                textSize = 13.5f
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            topLine.addView(title)

            topLine.addView(smallActionBtn("▲") {
                if (idx < layers.lastIndex) {
                    undoManager.pushSnapshot(canvasView.project)
                    layers.removeAt(idx); layers.add(idx + 1, layer)
                    canvasView.invalidate(); refreshUndoRedoButtons(); refreshActivePanel(); triggerAutosave()
                }
            })
            topLine.addView(smallActionBtn("▼") {
                if (idx > 0) {
                    undoManager.pushSnapshot(canvasView.project)
                    layers.removeAt(idx); layers.add(idx - 1, layer)
                    canvasView.invalidate(); refreshUndoRedoButtons(); refreshActivePanel(); triggerAutosave()
                }
            })
            topLine.addView(smallActionBtn(if (layer.isLocked) "🔒" else "🔓") {
                undoManager.pushSnapshot(canvasView.project)
                layer.isLocked = !layer.isLocked
                canvasView.invalidate(); refreshUndoRedoButtons(); refreshActivePanel(); triggerAutosave()
            })
            topLine.addView(smallActionBtn(if (layer.isVisible) "👁" else "🚫") {
                undoManager.pushSnapshot(canvasView.project)
                layer.isVisible = !layer.isVisible
                canvasView.invalidate(); refreshUndoRedoButtons(); refreshActivePanel(); triggerAutosave()
            })
            topLine.addView(smallActionBtn("🗑") { deleteLayer(layer) })

            card.addView(topLine)
            if (selected) {
                card.addView(sliderRow("Opacity", (layer.opacity * 100 / 255), 5, 100, "%") { v ->
                    layer.opacity = (v * 255 / 100).coerceIn(10, 255); canvasView.invalidate()
                })
            }
            optionsContent.addView(card, lp)
        }
    }

    // ==================== MAIN MENU & DIALOGS (PHASE 3 COMPLETE) ====================
    private fun showMainMenu() {
        val items = arrayOf(
            "My Projects",
            "New Project",
            "Templates",
            "Quotes",
            "Open Project JSON",
            if (isFullscreen) "Exit Fullscreen" else "Fullscreen",
            "Recover Autosave",
            "Align & Precision Nudge",
            "Reset Zoom",
            "About MyLab",
            "Exit"
        )
        newDialog()
            .setTitle("MyLab Studio Menu")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> showAllProjectsDialog()
                    1 -> showNewProjectDialog()
                    2 -> showTemplatesDialog()
                    3 -> showQuotesDialog()
                    4 -> openProjectLauncher.launch(arrayOf("application/json", "*/*"))
                    5 -> setFullscreenMode(!isFullscreen)
                    6 -> showRecoverAutosaveDialog()
                    7 -> showAlignAndNudgeDialog()
                    8 -> canvasView.resetViewport()
                    9 -> showAboutDialog()
                    10 -> showExitDialog()
                }
            }
            .show()
    }

    private fun showRecoverAutosaveDialog() {
        val data = ProjectStorage.loadAutosave(this)
        if (data == null) {
            newDialog()
                .setTitle("Recover Autosave")
                .setMessage("No autosave snapshot found yet. Auto-save automatically stores your latest edits when enabled in Settings.")
                .setPositiveButton("OK", null)
                .show()
            return
        }
        val (timestamp, recovered) = data
        val fmt = SimpleDateFormat("MMM d, yyyy • HH:mm:ss", Locale.US)
        newDialog()
            .setTitle("Recover Autosave")
            .setMessage("Restore \"${recovered.projectName}\" (${recovered.width}×${recovered.height}, ${recovered.layers.size} layers)\nSaved: ${fmt.format(Date(timestamp))}?")
            .setPositiveButton("Recover") { _, _ ->
                undoManager.pushSnapshot(canvasView.project)
                canvasView.project = recovered
                canvasView.selectedLayerId = recovered.layers.lastOrNull()?.id
                canvasView.resetViewport()
                updateTitleBar()
                updateTopBarIndicators()
                refreshUndoRedoButtons()
                refreshActivePanel()
                toast("Autosave recovered!")
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showAboutDialog() {
        val info = """
            MyLab Studio v1.0.0

            Lightweight, high-performance mobile graphics & typography studio.

            Highlights:
            • Full English UI with complete Bengali & Unicode text input + custom .ttf/.otf font import
            • My Projects manager with search, thumbnails, duplicate & presets
            • 42 procedural vector shapes + 5 stroke styles
            • Interactive Bezier curves, Tables, customizable curved Arrows, 8 Sticker categories, Neon & Blur brushes
            • Background Blur modes, 9 Studio Filters, Vignette, Film Noise, Stripes, Crop & Rotate, Size Units (px/in/cm/mm)
            • 5 Studio Themes, Smart Snap Guides, Grid, Precision Nudge, Notes & Auto-Save Recovery
        """.trimIndent()
        newDialog()
            .setTitle("About MyLab")
            .setMessage(info)
            .setPositiveButton("OK", null)
            .show()
    }

    private fun showExitDialog() {
        newDialog()
            .setTitle("Exit MyLab")
            .setMessage("Do you want to save your project before exiting?")
            .setPositiveButton("Save & Exit") { _, _ ->
                showSaveToMyProjectsDialog { finish() }
            }
            .setNeutralButton("Exit") { _, _ ->
                triggerAutosave()
                finish()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showTemplatesDialog() {
        val templates = PresetsAndQuotes.templates
        val names = templates.map { it.title }.toTypedArray()
        newDialog()
            .setTitle("Choose Template")
            .setItems(names) { _, which ->
                val proj = templates[which].builder()
                canvasView.project = proj
                canvasView.selectedLayerId = proj.layers.lastOrNull()?.id
                canvasView.resetViewport()
                undoManager.pushSnapshot(proj)
                updateTitleBar()
                updateTopBarIndicators()
                refreshUndoRedoButtons()
                refreshActivePanel()
                triggerAutosave()
            }
            .show()
    }

    private fun showQuotesDialog() {
        val quotes = PresetsAndQuotes.quotes
        newDialog()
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
        newDialog()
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
            setTextColor(colorTextPrimary)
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

        newDialog()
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
        triggerAutosave()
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
        canvasView.project.background.mode = BackgroundMode.IMAGE
        canvasView.project.background.imagePath = copied.absolutePath
        canvasView.invalidateBackgroundCache()
        refreshUndoRedoButtons()
        refreshActivePanel()
        triggerAutosave()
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
            updateTopBarIndicators()
            refreshUndoRedoButtons()
            refreshActivePanel()
            triggerAutosave()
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
        if (pushUndo) {
            refreshUndoRedoButtons()
            triggerAutosave()
        }
    }

    private fun refreshUndoRedoButtons() {
        btnUndo.alpha = if (undoManager.canUndo()) 1f else 0.35f
        btnUndo.isEnabled = undoManager.canUndo()
        btnRedo.alpha = if (undoManager.canRedo()) 1f else 0.35f
        btnRedo.isEnabled = undoManager.canRedo()
    }

    // ==================== MOBILE-FRIENDLY UI BUILDER HELPERS ====================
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
        textSize = 12f
        setTextColor(colorGold)
        setPadding(0, dp(6), 0, dp(3))
    }

    private fun pillButton(text: String, bg: Int, fg: Int, onClick: () -> Unit) = TextView(this).apply {
        this.text = text
        textSize = 12.5f
        setTextColor(fg)
        gravity = Gravity.CENTER
        minHeight = dp(38)
        setPadding(dp(14), dp(8), dp(14), dp(8))
        background = roundRectDrawable(bg, colorDivider, 1, 20f)
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.marginEnd = dp(8)
        layoutParams = lp
        setOnClickListener { onClick() }
    }

    private fun smallActionBtn(text: String, onClick: () -> Unit) = TextView(this).apply {
        this.text = text
        textSize = 15f
        setTextColor(colorTextPrimary)
        setPadding(dp(9), dp(6), dp(9), dp(6))
        setOnClickListener { onClick() }
    }

    private fun infoText(msg: String) = TextView(this).apply {
        text = msg
        textSize = 12f
        setTextColor(colorTextSecondary)
        setPadding(0, dp(4), 0, dp(4))
    }

    private fun sliderRow(
        label: String,
        current: Int,
        min: Int,
        max: Int,
        unit: String = "",
        onChange: (Int) -> Unit
    ): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(5), 0, dp(5))
        }
        val tv = TextView(this).apply {
            text = label
            textSize = 12.5f
            setTextColor(colorTextPrimary)
            layoutParams = LinearLayout.LayoutParams(dp(102), ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        val valTv = TextView(this).apply {
            text = "$current$unit"
            textSize = 11.5f
            gravity = Gravity.END
            setTextColor(colorGold)
            layoutParams = LinearLayout.LayoutParams(dp(46), ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        val sb = SeekBar(this).apply {
            this.max = max - min
            progress = (current - min).coerceIn(0, this.max)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val value = min + progress
                    valTv.text = "$value$unit"
                    if (fromUser) onChange(value)
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {
                    undoManager.pushSnapshot(canvasView.project)
                }
                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    refreshUndoRedoButtons()
                    triggerAutosave()
                }
            })
        }
        row.addView(tv)
        row.addView(sb)
        row.addView(valTv)
        return row
    }

    private fun switchRow(label: String, checked: Boolean, onToggle: (Boolean) -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(42)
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

    private fun colorSwatchRow(
        colors: IntArray,
        currentColor: Int = Color.WHITE,
        onPick: (Int) -> Unit
    ): View {
        val row = horizontalRow()
        // Custom RGB/Hex Color Picker button (+)
        val customBtn = TextView(this).apply {
            text = "+"
            textSize = 18f
            gravity = Gravity.CENTER
            setTextColor(colorGold)
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginEnd = dp(8) }
            background = circleDrawable(colorSurfaceAlt, colorGold, 2)
            setOnClickListener {
                ColorPickerDialogHelper.show(this@EditorActivity, currentColor, currentTheme) { picked ->
                    onPick(picked)
                }
            }
        }
        row.addView(customBtn)

        colors.forEach { c ->
            val v = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginEnd = dp(8) }
                background = circleDrawable(c, colorDivider, 1)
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
        if (strokeDp > 0) setStroke(dp(strokeDp), stroke)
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
            Color.parseColor("#FDE68A"),
            Color.parseColor("#1E293B"),
            Color.parseColor("#064E3B")
        )

        private val GRADIENT_PRESETS = listOf(
            "Emerald Gold" to intArrayOf(Color.parseColor("#10B981"), Color.parseColor("#F59E0B")),
            "Royal Gold" to intArrayOf(Color.parseColor("#FDE68A"), Color.parseColor("#D97706")),
            "Midnight Blue" to intArrayOf(Color.parseColor("#0F172A"), Color.parseColor("#1E3A8A")),
            "Sunset" to intArrayOf(Color.parseColor("#F97316"), Color.parseColor("#DB2777")),
            "Aurora" to intArrayOf(Color.parseColor("#06B6D4"), Color.parseColor("#8B5CF6")),
            "Crimson Night" to intArrayOf(Color.parseColor("#991B1B"), Color.parseColor("#111827")),
            "Deep Forest" to intArrayOf(Color.parseColor("#064E3B"), Color.parseColor("#047857")),
            "Clean Ice" to intArrayOf(Color.parseColor("#E0F2FE"), Color.parseColor("#38BDF8"))
        )
    }
}
