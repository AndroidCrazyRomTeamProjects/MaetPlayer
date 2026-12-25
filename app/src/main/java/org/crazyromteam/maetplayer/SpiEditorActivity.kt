package org.crazyromteam.maetplayer

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

class SpiEditorActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_SPI_PATH = "extra_spi_path"
        const val EXTRA_GRID_COLS = "extra_grid_cols"
        const val EXTRA_GRID_ROWS = "extra_grid_rows"
        private const val MAX_UNDO = 18
    }

    private enum class EditorTab {
        COLOR_SWITCH, ICONS, DRAW, ADJUST, TRANSFORM, PAN
    }

    private val maetDecoder = MaetDecoder()

    private lateinit var editorTitle: TextView
    private lateinit var editorSubtitle: TextView
    private lateinit var btnUndo: MaterialButton
    private lateinit var btnRedo: MaterialButton
    private lateinit var btnSourceMenu: MaterialButton
    private lateinit var btnExportSpi: MaterialButton

    private lateinit var editorCanvas: SpiEditorCanvasView
    private lateinit var floatingColorDot: View
    private lateinit var floatingHintText: TextView
    private lateinit var btnFitView: MaterialButton
    private lateinit var overlayFloatingBar: LinearLayout
    private lateinit var btnOverlayCancel: MaterialButton
    private lateinit var btnOverlayApply: MaterialButton
    private lateinit var btnOverlayApplyAll: MaterialButton

    private lateinit var editorFrameBar: View
    private lateinit var btnEditorPrevFrame: MaterialButton
    private lateinit var editorFrameLabel: TextView
    private lateinit var btnEditorNextFrame: MaterialButton
    private lateinit var btnEditorGrid: MaterialButton
    private lateinit var btnEditorSheetToggle: MaterialButton

    private lateinit var panelPan: View
    private lateinit var panelColorSwitch: View
    private lateinit var panelIcons: View
    private lateinit var panelDraw: View
    private lateinit var panelAdjust: View
    private lateinit var panelTransform: View

    private lateinit var paletteContainer: LinearLayout
    private lateinit var swatchFromColor: View
    private lateinit var labelFromHex: TextView
    private lateinit var swatchToColor: View
    private lateinit var labelToHex: TextView
    private lateinit var labelTolerance: TextView
    private lateinit var seekTolerance: SeekBar
    private lateinit var checkPreserveShading: CheckBox
    private lateinit var checkMakeTransparent: CheckBox
    private lateinit var checkSwitchAllFrames: CheckBox

    private lateinit var overlayControlsGroup: View
    private lateinit var seekOverlayScale: SeekBar
    private lateinit var seekOverlayAlpha: SeekBar
    private lateinit var seekOverlayRotate: SeekBar

    private lateinit var btnToolBrush: MaterialButton
    private lateinit var btnToolEraser: MaterialButton
    private lateinit var btnToolFill: MaterialButton
    private lateinit var swatchBrushColor: View
    private lateinit var labelBrushSize: TextView
    private lateinit var seekBrushSize: SeekBar

    private lateinit var labelHue: TextView
    private lateinit var seekHue: SeekBar
    private lateinit var labelSat: TextView
    private lateinit var seekSat: SeekBar
    private lateinit var labelBright: TextView
    private lateinit var seekBright: SeekBar

    private lateinit var tabColorSwitch: MaterialButton
    private lateinit var tabIcons: MaterialButton
    private lateinit var tabDraw: MaterialButton
    private lateinit var tabAdjust: MaterialButton
    private lateinit var tabTransform: MaterialButton
    private lateinit var tabPan: MaterialButton

    private var currentBitmap: Bitmap? = null
    private var adjustBaseBitmap: Bitmap? = null
    private var currentSourceName: String = "custom_spi"
    private var currentTab: EditorTab = EditorTab.COLOR_SWITCH

    private var frameList: MutableList<Bitmap> = mutableListOf()
    private var gridCols: Int = 1
    private var gridRows: Int = 1
    private var currentFrameIdx: Int = 0
    private var isSheetViewMode: Boolean = false

    private var fromColor: Int = Color.WHITE
    private var toColor: Int = Color.parseColor("#38BDF8")
    private var brushColor: Int = Color.parseColor("#38BDF8")
    private var drawSubTool: SpiEditorCanvasView.ToolMode = SpiEditorCanvasView.ToolMode.BRUSH

    private val undoStack = ArrayDeque<Bitmap>()
    private val redoStack = ArrayDeque<Bitmap>()

    private var pendingSafSpiBytes: ByteArray? = null
    private var pendingSafSummary: String = ""

    private val openSpiSafLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@registerForActivityResult
        loadSpiFromUri(uri)
    }

    private val importBaseImageLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri ?: return@registerForActivityResult
        loadImageAsBase(uri)
    }

    private val importCustomIconLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri ?: return@registerForActivityResult
        loadCustomIconOverlay(uri)
    }

    private val saveSpiSafLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val bytes = pendingSafSpiBytes ?: return@registerForActivityResult
        if (uri == null) return@registerForActivityResult
        Thread {
            try {
                contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                val verifyLoaded = SpiFrameSplitter.loadFramesFromBytes(maetDecoder, bytes)
                val verifyBmp = verifyLoaded?.frames?.firstOrNull() ?: maetDecoder.decodeSpiBytesToBitmap(bytes)
                runOnUiThread {
                    showEncodeResultDialog(
                        getString(R.string.editor_save_picker_success, pendingSafSummary),
                        bytes,
                        verifyBmp
                    )
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, getString(R.string.editor_error_save, e.message), Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private val savePngSafLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        val bmp = currentBitmap ?: return@registerForActivityResult
        if (uri == null) return@registerForActivityResult
        Thread {
            try {
                contentResolver.openOutputStream(uri)?.use {
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
                runOnUiThread {
                    Toast.makeText(this, getString(R.string.editor_png_exported_successfully), Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, getString(R.string.editor_error_export_png, e.message), Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_spi_editor)

        bindViews()
        setupListeners()
        updateColorSwatchesUi()
        selectTab(EditorTab.COLOR_SWITCH)

        val spiPath = intent.getStringExtra(EXTRA_SPI_PATH)
        val reqCols = intent.getIntExtra(EXTRA_GRID_COLS, 0)
        val reqRows = intent.getIntExtra(EXTRA_GRID_ROWS, 0)
        if (!spiPath.isNullOrBlank()) {
            loadSpiFromFile(File(spiPath), reqCols, reqRows)
        } else {
            createBlankCanvas(512, 512, Color.TRANSPARENT)
        }
    }

    private fun bindViews() {
        editorTitle = findViewById(R.id.editorTitle)
        editorSubtitle = findViewById(R.id.editorSubtitle)
        btnUndo = findViewById(R.id.btnUndo)
        btnRedo = findViewById(R.id.btnRedo)
        btnSourceMenu = findViewById(R.id.btnSourceMenu)
        btnExportSpi = findViewById(R.id.btnExportSpi)

        editorCanvas = findViewById(R.id.editorCanvas)
        floatingColorDot = findViewById(R.id.floatingColorDot)
        floatingHintText = findViewById(R.id.floatingHintText)
        btnFitView = findViewById(R.id.btnFitView)
        overlayFloatingBar = findViewById(R.id.overlayFloatingBar)
        btnOverlayCancel = findViewById(R.id.btnOverlayCancel)
        btnOverlayApply = findViewById(R.id.btnOverlayApply)
        btnOverlayApplyAll = findViewById(R.id.btnOverlayApplyAll)

        editorFrameBar = findViewById(R.id.editorFrameBar)
        btnEditorPrevFrame = findViewById(R.id.btnEditorPrevFrame)
        editorFrameLabel = findViewById(R.id.editorFrameLabel)
        btnEditorNextFrame = findViewById(R.id.btnEditorNextFrame)
        btnEditorGrid = findViewById(R.id.btnEditorGrid)
        btnEditorSheetToggle = findViewById(R.id.btnEditorSheetToggle)

        panelPan = findViewById(R.id.panelPan)
        panelColorSwitch = findViewById(R.id.panelColorSwitch)
        panelIcons = findViewById(R.id.panelIcons)
        panelDraw = findViewById(R.id.panelDraw)
        panelAdjust = findViewById(R.id.panelAdjust)
        panelTransform = findViewById(R.id.panelTransform)

        paletteContainer = findViewById(R.id.paletteContainer)
        swatchFromColor = findViewById(R.id.swatchFromColor)
        labelFromHex = findViewById(R.id.labelFromHex)
        swatchToColor = findViewById(R.id.swatchToColor)
        labelToHex = findViewById(R.id.labelToHex)
        labelTolerance = findViewById(R.id.labelTolerance)
        seekTolerance = findViewById(R.id.seekTolerance)
        checkPreserveShading = findViewById(R.id.checkPreserveShading)
        checkMakeTransparent = findViewById(R.id.checkMakeTransparent)
        checkSwitchAllFrames = findViewById(R.id.checkSwitchAllFrames)

        overlayControlsGroup = findViewById(R.id.overlayControlsGroup)
        seekOverlayScale = findViewById(R.id.seekOverlayScale)
        seekOverlayAlpha = findViewById(R.id.seekOverlayAlpha)
        seekOverlayRotate = findViewById(R.id.seekOverlayRotate)

        btnToolBrush = findViewById(R.id.btnToolBrush)
        btnToolEraser = findViewById(R.id.btnToolEraser)
        btnToolFill = findViewById(R.id.btnToolFill)
        swatchBrushColor = findViewById(R.id.swatchBrushColor)
        labelBrushSize = findViewById(R.id.labelBrushSize)
        seekBrushSize = findViewById(R.id.seekBrushSize)

        labelHue = findViewById(R.id.labelHue)
        seekHue = findViewById(R.id.seekHue)
        labelSat = findViewById(R.id.labelSat)
        seekSat = findViewById(R.id.seekSat)
        labelBright = findViewById(R.id.labelBright)
        seekBright = findViewById(R.id.seekBright)

        tabColorSwitch = findViewById(R.id.tabColorSwitch)
        tabIcons = findViewById(R.id.tabIcons)
        tabDraw = findViewById(R.id.tabDraw)
        tabAdjust = findViewById(R.id.tabAdjust)
        tabTransform = findViewById(R.id.tabTransform)
        tabPan = findViewById(R.id.tabPan)
    }

    private fun setupListeners() {
        findViewById<View>(R.id.btnEditorBack).setOnClickListener { finish() }

        btnUndo.setOnClickListener { performUndo() }
        btnRedo.setOnClickListener { performRedo() }
        btnFitView.setOnClickListener { editorCanvas.fitToView() }
        btnSourceMenu.setOnClickListener { showSourceMenuDialog() }
        btnExportSpi.setOnClickListener {
            if (editorCanvas.getActiveOverlay() != null) {
                editorCanvas.commitOverlay()
            }
            showEncodeExportDialog()
        }

        editorCanvas.onBeforeBitmapMutate = { pushUndoSnapshot() }
        editorCanvas.onBitmapMutated = { refreshPaletteAsync() }
        editorCanvas.onColorPicked = { color, x, y ->
            if (Color.alpha(color) > 0) {
                fromColor = Color.argb(255, Color.red(color), Color.green(color), Color.blue(color))
                updateColorSwatchesUi()
            }
            floatingColorDot.visibility = View.VISIBLE
            floatingColorDot.setBackgroundColor(color)
            floatingHintText.text = getString(R.string.editor_color_picked, x, y, colorToHex(color))
        }
        editorCanvas.onFloodFillTap = { x, y ->
            val bmp = currentBitmap
            if (bmp != null) {
                pushUndoSnapshot()
                val tol = seekTolerance.progress
                val out = SpiColorTools.floodFill(bmp, x, y, brushColor, tol)
                replaceWorkingBitmap(out, resetViewport = false)
            }
        }
        editorCanvas.onOverlayChanged = { ov ->
            val hasOv = ov != null
            overlayFloatingBar.visibility = if (hasOv) View.VISIBLE else View.GONE
            overlayControlsGroup.visibility = if (hasOv) View.VISIBLE else View.GONE
            btnOverlayApplyAll.visibility = if (hasOv && frameList.size > 1 && !isSheetViewMode) View.VISIBLE else View.GONE
            if (ov != null) {
                seekOverlayScale.progress = (ov.scale * 100f).toInt().coerceIn(5, 300)
                seekOverlayAlpha.progress = ov.alpha.coerceIn(0, 255)
                seekOverlayRotate.progress = (((ov.rotationDeg % 360f) + 360f) % 360f).toInt().let {
                    if (it > 180) it - 180 else it + 180
                }.coerceIn(0, 360)
                floatingColorDot.visibility = View.GONE
                floatingHintText.text = getString(R.string.editor_hint_overlay_place)
            } else {
                updateHintForTab(currentTab)
            }
        }

        // Overlay actions
        btnOverlayApply.setOnClickListener { editorCanvas.commitOverlay() }
        btnOverlayApplyAll.setOnClickListener { stampOverlayOnAllFrames() }
        btnOverlayCancel.setOnClickListener { editorCanvas.discardOverlay() }

        btnEditorPrevFrame.setOnClickListener {
            if (frameList.size > 1) {
                switchToFrame((currentFrameIdx - 1 + frameList.size) % frameList.size)
            }
        }
        btnEditorNextFrame.setOnClickListener {
            if (frameList.size > 1) {
                switchToFrame((currentFrameIdx + 1) % frameList.size)
            }
        }
        btnEditorGrid.setOnClickListener { showEditorGridDialog() }
        btnEditorSheetToggle.setOnClickListener { toggleSheetViewMode() }

        seekOverlayScale.setOnSeekBarChangeListener(simpleSeek { progress ->
            editorCanvas.updateOverlayProperties(scale = max(0.05f, progress / 100f))
        })
        seekOverlayAlpha.setOnSeekBarChangeListener(simpleSeek { progress ->
            editorCanvas.updateOverlayProperties(alpha = progress)
        })
        seekOverlayRotate.setOnSeekBarChangeListener(simpleSeek { progress ->
            editorCanvas.updateOverlayProperties(rotationDeg = (progress - 180).toFloat())
        })

        findViewById<View>(R.id.btnOverlayTint).setOnClickListener {
            val cur = editorCanvas.getActiveOverlay()?.tintColor ?: Color.parseColor("#38BDF8")
            showColorPickerDialog(getString(R.string.editor_overlay_tint_title), cur, allowAlpha = false) { c ->
                editorCanvas.updateOverlayProperties(tintColor = c)
            }
        }
        findViewById<View>(R.id.btnOverlayResetTint).setOnClickListener {
            editorCanvas.updateOverlayProperties(clearTint = true)
        }

        // Color Switch panel
        findViewById<View>(R.id.btnPickFromColor).setOnClickListener {
            showColorPickerDialog(getString(R.string.editor_source_color_title), fromColor, allowAlpha = false) { c ->
                fromColor = c
                updateColorSwatchesUi()
            }
        }
        findViewById<View>(R.id.btnPickToColor).setOnClickListener {
            showColorPickerDialog(getString(R.string.editor_target_color_title), toColor, allowAlpha = true) { c ->
                toColor = c
                updateColorSwatchesUi()
            }
        }
        findViewById<View>(R.id.btnEyedropperFrom).setOnClickListener {
            editorCanvas.toolMode = SpiEditorCanvasView.ToolMode.EYEDROPPER
            floatingColorDot.visibility = View.VISIBLE
            floatingColorDot.setBackgroundColor(fromColor)
            floatingHintText.text = getString(R.string.editor_hint_pick_source_color)
        }
        seekTolerance.setOnSeekBarChangeListener(simpleSeek { progress ->
            labelTolerance.text = getString(R.string.editor_tolerance_value, progress)
            editorCanvas.fillTolerance = progress
        })
        findViewById<View>(R.id.btnApplyColorSwitch).setOnClickListener {
            applyColorSwitchAction()
        }

        // Icons & Text panel
        findViewById<View>(R.id.btnImportCustomIcon).setOnClickListener {
            importCustomIconLauncher.launch("image/*")
        }
        findViewById<View>(R.id.btnBuiltInIcons).setOnClickListener {
            showBuiltInIconsDialog()
        }
        findViewById<View>(R.id.btnAddTextOverlay).setOnClickListener {
            showAddTextDialog()
        }

        // Draw / Fill panel
        btnToolBrush.setOnClickListener { setDrawSubTool(SpiEditorCanvasView.ToolMode.BRUSH) }
        btnToolEraser.setOnClickListener { setDrawSubTool(SpiEditorCanvasView.ToolMode.ERASER) }
        btnToolFill.setOnClickListener { setDrawSubTool(SpiEditorCanvasView.ToolMode.FILL) }
        findViewById<View>(R.id.btnBrushColor).setOnClickListener {
            showColorPickerDialog(getString(R.string.editor_brush_color_title), brushColor, allowAlpha = true) { c ->
                brushColor = c
                editorCanvas.brushColor = c
                updateColorSwatchesUi()
            }
        }
        seekBrushSize.setOnSeekBarChangeListener(simpleSeek { progress ->
            val sz = max(2, progress)
            labelBrushSize.text = getString(R.string.editor_brush_size_value, sz)
            editorCanvas.brushSizePx = sz.toFloat()
        })

        // Adjust panel
        val adjustListener = simpleSeek {
            previewAdjustmentLive()
        }
        seekHue.setOnSeekBarChangeListener(adjustListener)
        seekSat.setOnSeekBarChangeListener(adjustListener)
        seekBright.setOnSeekBarChangeListener(adjustListener)
        findViewById<View>(R.id.btnInvertColors).setOnClickListener {
            val bmp = currentBitmap ?: return@setOnClickListener
            pushUndoSnapshot()
            val out = SpiColorTools.applyAdjustments(bmp, 0f, 1f, 0f, invert = true)
            replaceWorkingBitmap(out, resetViewport = false)
            adjustBaseBitmap = out.copy(Bitmap.Config.ARGB_8888, false)
        }
        findViewById<View>(R.id.btnAdjustReset).setOnClickListener {
            resetAdjustSliders()
            adjustBaseBitmap?.let { base ->
                replaceWorkingBitmap(base.copy(Bitmap.Config.ARGB_8888, true), resetViewport = false)
            }
        }
        findViewById<View>(R.id.btnAdjustApply).setOnClickListener {
            val base = adjustBaseBitmap ?: return@setOnClickListener
            val preview = currentBitmap ?: return@setOnClickListener
            // Push base before the adjustment so Undo restores pre-adjust state cleanly
            undoStack.addLast(base.copy(Bitmap.Config.ARGB_8888, true))
            if (undoStack.size > MAX_UNDO) undoStack.removeFirst()
            redoStack.clear()
            adjustBaseBitmap = preview.copy(Bitmap.Config.ARGB_8888, false)
            resetAdjustSliders()
            updateUndoRedoButtons()
            refreshPaletteAsync()
            Toast.makeText(this, getString(R.string.editor_adjustments_applied), Toast.LENGTH_SHORT).show()
        }

        // Transform panel
        findViewById<View>(R.id.btnRotateL).setOnClickListener {
            val bmp = currentBitmap ?: return@setOnClickListener
            pushUndoSnapshot()
            replaceWorkingBitmap(SpiColorTools.rotateBitmap90(bmp, clockwise = false), resetViewport = true)
        }
        findViewById<View>(R.id.btnRotateR).setOnClickListener {
            val bmp = currentBitmap ?: return@setOnClickListener
            pushUndoSnapshot()
            replaceWorkingBitmap(SpiColorTools.rotateBitmap90(bmp, clockwise = true), resetViewport = true)
        }
        findViewById<View>(R.id.btnFlipH).setOnClickListener {
            val bmp = currentBitmap ?: return@setOnClickListener
            pushUndoSnapshot()
            replaceWorkingBitmap(SpiColorTools.flipBitmap(bmp, horizontal = true, vertical = false), resetViewport = false)
        }
        findViewById<View>(R.id.btnFlipV).setOnClickListener {
            val bmp = currentBitmap ?: return@setOnClickListener
            pushUndoSnapshot()
            replaceWorkingBitmap(SpiColorTools.flipBitmap(bmp, horizontal = false, vertical = true), resetViewport = false)
        }
        findViewById<View>(R.id.btnResizeCanvas).setOnClickListener { showResizeDialog() }
        findViewById<View>(R.id.btnFillBgColor).setOnClickListener {
            showColorPickerDialog(getString(R.string.editor_backdrop_color_title), Color.BLACK, allowAlpha = true) { c ->
                val bmp = currentBitmap ?: return@showColorPickerDialog
                pushUndoSnapshot()
                val out = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(out)
                canvas.drawColor(c)
                canvas.drawBitmap(bmp, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG))
                replaceWorkingBitmap(out, resetViewport = false)
            }
        }
        findViewById<View>(R.id.btnClearTransparent).setOnClickListener {
            val bmp = currentBitmap ?: return@setOnClickListener
            pushUndoSnapshot()
            val out = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
            replaceWorkingBitmap(out, resetViewport = false)
        }

        // Bottom tabs
        tabColorSwitch.setOnClickListener { selectTab(EditorTab.COLOR_SWITCH) }
        tabIcons.setOnClickListener { selectTab(EditorTab.ICONS) }
        tabDraw.setOnClickListener { selectTab(EditorTab.DRAW) }
        tabAdjust.setOnClickListener { selectTab(EditorTab.ADJUST) }
        tabTransform.setOnClickListener { selectTab(EditorTab.TRANSFORM) }
        tabPan.setOnClickListener { selectTab(EditorTab.PAN) }
    }

    private fun selectTab(tab: EditorTab) {
        if (currentTab == EditorTab.ADJUST && tab != EditorTab.ADJUST) {
            adjustBaseBitmap = currentBitmap?.copy(Bitmap.Config.ARGB_8888, false)
            resetAdjustSliders()
        }
        currentTab = tab

        panelPan.visibility = if (tab == EditorTab.PAN) View.VISIBLE else View.GONE
        panelColorSwitch.visibility = if (tab == EditorTab.COLOR_SWITCH) View.VISIBLE else View.GONE
        panelIcons.visibility = if (tab == EditorTab.ICONS) View.VISIBLE else View.GONE
        panelDraw.visibility = if (tab == EditorTab.DRAW) View.VISIBLE else View.GONE
        panelAdjust.visibility = if (tab == EditorTab.ADJUST) View.VISIBLE else View.GONE
        panelTransform.visibility = if (tab == EditorTab.TRANSFORM) View.VISIBLE else View.GONE

        if (tab == EditorTab.ADJUST) {
            adjustBaseBitmap = currentBitmap?.copy(Bitmap.Config.ARGB_8888, false)
            resetAdjustSliders()
        }

        val tabs = mapOf(
            EditorTab.COLOR_SWITCH to tabColorSwitch,
            EditorTab.ICONS to tabIcons,
            EditorTab.DRAW to tabDraw,
            EditorTab.ADJUST to tabAdjust,
            EditorTab.TRANSFORM to tabTransform,
            EditorTab.PAN to tabPan
        )
        for ((t, btn) in tabs) {
            val selected = t == tab
            btn.setTextColor(if (selected) 0xFF38BDF8.toInt() else 0xFF9CA3AF.toInt())
            btn.backgroundTintList = ColorStateList.valueOf(
                if (selected) 0x2238BDF8 else Color.TRANSPARENT
            )
        }

        when (tab) {
            EditorTab.COLOR_SWITCH -> {
                editorCanvas.toolMode = SpiEditorCanvasView.ToolMode.EYEDROPPER
            }
            EditorTab.ICONS -> {
                editorCanvas.toolMode = if (editorCanvas.getActiveOverlay() != null) {
                    SpiEditorCanvasView.ToolMode.OVERLAY
                } else {
                    SpiEditorCanvasView.ToolMode.PAN
                }
            }
            EditorTab.DRAW -> setDrawSubTool(drawSubTool)
            EditorTab.ADJUST, EditorTab.TRANSFORM, EditorTab.PAN -> {
                editorCanvas.toolMode = SpiEditorCanvasView.ToolMode.PAN
            }
        }
        updateHintForTab(tab)
    }

    private fun updateHintForTab(tab: EditorTab) {
        floatingColorDot.visibility = if (tab == EditorTab.COLOR_SWITCH) View.VISIBLE else View.GONE
        if (tab == EditorTab.COLOR_SWITCH) {
            floatingColorDot.setBackgroundColor(fromColor)
        }
        floatingHintText.text = when (tab) {
            EditorTab.COLOR_SWITCH -> getString(R.string.editor_hint_color_switch)
            EditorTab.ICONS -> getString(R.string.editor_hint_icons)
            EditorTab.DRAW -> getString(R.string.editor_hint_draw)
            EditorTab.ADJUST -> getString(R.string.editor_hint_adjust)
            EditorTab.TRANSFORM -> getString(R.string.editor_hint_transform)
            EditorTab.PAN -> getString(R.string.editor_hint_pan)
        }
    }

    private fun setDrawSubTool(mode: SpiEditorCanvasView.ToolMode) {
        drawSubTool = mode
        editorCanvas.toolMode = mode
        val activeColor = 0xFF2563EB.toInt()
        val idleColor = 0xFF27272A.toInt()
        btnToolBrush.backgroundTintList = ColorStateList.valueOf(if (mode == SpiEditorCanvasView.ToolMode.BRUSH) activeColor else idleColor)
        btnToolEraser.backgroundTintList = ColorStateList.valueOf(if (mode == SpiEditorCanvasView.ToolMode.ERASER) activeColor else idleColor)
        btnToolFill.backgroundTintList = ColorStateList.valueOf(if (mode == SpiEditorCanvasView.ToolMode.FILL) activeColor else idleColor)
    }

    private fun loadSpiFromFile(file: File, requestedCols: Int = 0, requestedRows: Int = 0) {
        editorTitle.text = file.name
        editorSubtitle.text = getString(R.string.editor_status_decoding)
        currentSourceName = file.nameWithoutExtension
        Thread {
            val loaded = SpiFrameSplitter.loadFramesFromSpi(maetDecoder, file.absolutePath)
            runOnUiThread {
                if (loaded != null && loaded.frames.isNotEmpty()) {
                    if (!loaded.isMultiChunk && requestedCols > 0 && requestedRows > 0 && (requestedCols > 1 || requestedRows > 1)) {
                        val customFrames = SpiFrameSplitter.sliceFrames(loaded.sheetBitmap, requestedCols, requestedRows)
                        setInitialFrames(customFrames, requestedCols, requestedRows, file.name)
                    } else {
                        setInitialFrames(loaded.frames, loaded.gridSpec.cols, loaded.gridSpec.rows, file.name)
                    }
                } else {
                    Toast.makeText(this, getString(R.string.editor_error_decode_file, file.name), Toast.LENGTH_LONG).show()
                    createBlankCanvas(512, 512, Color.TRANSPARENT)
                }
            }
        }.start()
    }

    private fun loadSpiFromUri(uri: Uri) {
        editorSubtitle.text = getString(R.string.editor_status_decoding_selection)
        Thread {
            try {
                val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
                val loaded = if (bytes != null) SpiFrameSplitter.loadFramesFromBytes(maetDecoder, bytes) else null
                runOnUiThread {
                    if (loaded != null && loaded.frames.isNotEmpty()) {
                        currentSourceName = "imported_spi"
                        setInitialFrames(loaded.frames, loaded.gridSpec.cols, loaded.gridSpec.rows, getString(R.string.editor_imported_spi))
                    } else {
                        Toast.makeText(this, getString(R.string.editor_error_decode_spi), Toast.LENGTH_LONG).show()
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, getString(R.string.editor_error_details, e.message), Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun loadImageAsBase(uri: Uri) {
        Thread {
            try {
                val decoded = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                val mutable = decoded?.copy(Bitmap.Config.ARGB_8888, true)
                runOnUiThread {
                    if (mutable != null) {
                        currentSourceName = "custom_image"
                        setInitialBitmap(mutable, getString(R.string.editor_imported_image))
                    } else {
                        Toast.makeText(this, getString(R.string.editor_error_decode_image), Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, getString(R.string.editor_error_details, e.message), Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun loadCustomIconOverlay(uri: Uri) {
        val base = currentBitmap ?: return
        Thread {
            try {
                val icon = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                    ?.copy(Bitmap.Config.ARGB_8888, false)
                runOnUiThread {
                    if (icon != null) {
                        placeOverlayBitmap(icon, null)
                    } else {
                        Toast.makeText(this, getString(R.string.editor_error_decode_icon), Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, getString(R.string.editor_error_load_icon, e.message), Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun placeOverlayBitmap(icon: Bitmap, tintColor: Int?) {
        val base = currentBitmap ?: return
        val targetSpan = min(base.width, base.height) * 0.42f
        val iconMax = max(icon.width, icon.height).toFloat().coerceAtLeast(1f)
        val initialScale = (targetSpan / iconMax).coerceIn(0.1f, 5f)
        val ov = SpiEditorCanvasView.ActiveOverlay(
            bitmap = icon,
            centerX = base.width / 2f,
            centerY = base.height / 2f,
            scale = initialScale,
            rotationDeg = 0f,
            alpha = 255,
            tintColor = tintColor
        )
        selectTab(EditorTab.ICONS)
        editorCanvas.setActiveOverlay(ov)
    }

    private fun createBlankCanvas(width: Int, height: Int, bgColor: Int) {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        if (bgColor != Color.TRANSPARENT) {
            Canvas(bmp).drawColor(bgColor)
        }
        currentSourceName = "custom_${width}x${height}"
        setInitialBitmap(bmp, getString(R.string.editor_new_canvas_name, width, height))
    }

    private fun setInitialBitmap(bmp: Bitmap, title: String) {
        setInitialFrames(listOf(bmp), 1, 1, title)
    }

    private fun setInitialFrames(frames: List<Bitmap>, cols: Int, rows: Int, title: String) {
        frameList = frames.map {
            if (it.isMutable && it.config == Bitmap.Config.ARGB_8888) it else it.copy(Bitmap.Config.ARGB_8888, true)
        }.toMutableList()
        gridCols = max(1, cols)
        gridRows = max(1, rows)
        currentFrameIdx = 0
        isSheetViewMode = false

        val active = frameList[0].copy(Bitmap.Config.ARGB_8888, true)
        undoStack.clear()
        redoStack.clear()
        currentBitmap = active
        adjustBaseBitmap = active.copy(Bitmap.Config.ARGB_8888, false)
        editorTitle.text = title
        editorSubtitle.text = getString(R.string.editor_image_info, active.width, active.height)
        editorCanvas.discardOverlay()
        editorCanvas.setBitmap(active, resetViewport = true)
        updateUndoRedoButtons()
        updateFrameBarUi()
        refreshPaletteAsync()
    }

    private fun syncCurrentCanvasToFrameList() {
        val cur = currentBitmap ?: return
        if (frameList.size <= 1) return
        if (isSheetViewMode) {
            val sliced = SpiFrameSplitter.sliceFrames(cur, gridCols, gridRows)
            frameList = sliced.toMutableList()
            currentFrameIdx = currentFrameIdx.coerceIn(0, frameList.lastIndex)
        } else {
            frameList[currentFrameIdx] = cur.copy(Bitmap.Config.ARGB_8888, true)
        }
    }

    private fun switchToFrame(newIdx: Int) {
        if (frameList.size <= 1) return
        if (editorCanvas.getActiveOverlay() != null) {
            editorCanvas.commitOverlay()
        }
        if (isSheetViewMode) {
            syncCurrentCanvasToFrameList()
            isSheetViewMode = false
        } else {
            currentBitmap?.let { frameList[currentFrameIdx] = it.copy(Bitmap.Config.ARGB_8888, true) }
        }
        currentFrameIdx = newIdx.coerceIn(0, frameList.lastIndex)
        val nextBmp = frameList[currentFrameIdx].copy(Bitmap.Config.ARGB_8888, true)
        undoStack.clear()
        redoStack.clear()
        currentBitmap = nextBmp
        adjustBaseBitmap = nextBmp.copy(Bitmap.Config.ARGB_8888, false)
        editorSubtitle.text = getString(R.string.editor_image_info, nextBmp.width, nextBmp.height)
        editorCanvas.setBitmap(nextBmp, resetViewport = true)
        updateUndoRedoButtons()
        updateFrameBarUi()
        refreshPaletteAsync()
    }

    private fun toggleSheetViewMode() {
        if (frameList.size <= 1) return
        if (editorCanvas.getActiveOverlay() != null) {
            editorCanvas.commitOverlay()
        }
        syncCurrentCanvasToFrameList()
        isSheetViewMode = !isSheetViewMode
        val bmp = if (isSheetViewMode) {
            SpiFrameSplitter.assembleSheet(frameList, gridCols, gridRows)
        } else {
            frameList[currentFrameIdx].copy(Bitmap.Config.ARGB_8888, true)
        }
        undoStack.clear()
        redoStack.clear()
        currentBitmap = bmp
        adjustBaseBitmap = bmp.copy(Bitmap.Config.ARGB_8888, false)
        editorSubtitle.text = getString(R.string.editor_image_info, bmp.width, bmp.height)
        editorCanvas.setBitmap(bmp, resetViewport = true)
        updateUndoRedoButtons()
        updateFrameBarUi()
        refreshPaletteAsync()
    }

    private fun updateFrameBarUi() {
        val multi = frameList.size > 1
        editorFrameBar.visibility = if (multi) View.VISIBLE else View.GONE
        checkSwitchAllFrames.visibility = if (multi && !isSheetViewMode) View.VISIBLE else View.GONE
        if (!multi) return

        val f = frameList[currentFrameIdx]
        btnEditorPrevFrame.isEnabled = !isSheetViewMode
        btnEditorNextFrame.isEnabled = !isSheetViewMode
        btnEditorGrid.text = getString(R.string.grid_dimensions, gridCols, gridRows)
        btnEditorSheetToggle.text = if (isSheetViewMode) getString(R.string.editor_frame) else getString(R.string.editor_sheet)
        editorFrameLabel.text = if (isSheetViewMode) {
            resources.getQuantityString(R.plurals.editor_sheet_info, frameList.size, frameList.size)
        } else {
            getString(R.string.editor_frame_info, currentFrameIdx + 1, frameList.size, f.width, f.height)
        }
    }

    private fun showEditorGridDialog() {
        if (editorCanvas.getActiveOverlay() != null) {
            editorCanvas.commitOverlay()
        }
        val fullSheet = buildBitmapForEncoding() ?: return
        val options = arrayOf(
            getString(R.string.grid_auto_detect),
            getString(R.string.grid_single_image_option, fullSheet.width, fullSheet.height),
            getString(R.string.grid_preset_5x5),
            getString(R.string.grid_preset_5x4),
            getString(R.string.grid_preset_4x5),
            getString(R.string.grid_preset_5x2),
            getString(R.string.grid_custom_option)
        )
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.grid_picker_title, fullSheet.width, fullSheet.height))
            .setItems(options) { _, which ->
                when (which) {
                    0 -> {
                        val g = SpiFrameSplitter.detectSpriteGrid(fullSheet)
                        setInitialFrames(SpiFrameSplitter.sliceFrames(fullSheet, g.cols, g.rows), g.cols, g.rows, editorTitle.text.toString())
                    }
                    1 -> setInitialFrames(listOf(fullSheet), 1, 1, editorTitle.text.toString())
                    2 -> setInitialFrames(SpiFrameSplitter.sliceFrames(fullSheet, 5, 5), 5, 5, editorTitle.text.toString())
                    3 -> setInitialFrames(SpiFrameSplitter.sliceFrames(fullSheet, 5, 4), 5, 4, editorTitle.text.toString())
                    4 -> setInitialFrames(SpiFrameSplitter.sliceFrames(fullSheet, 4, 5), 4, 5, editorTitle.text.toString())
                    5 -> setInitialFrames(SpiFrameSplitter.sliceFrames(fullSheet, 5, 2), 5, 2, editorTitle.text.toString())
                    6 -> showCustomEditorGridDialog(fullSheet)
                }
            }
            .show()
    }

    private fun showCustomEditorGridDialog(fullSheet: Bitmap) {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 12)
        }
        val etCols = EditText(this).apply {
            hint = getString(R.string.grid_columns_hint)
            setText(gridCols.toString())
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        val etRows = EditText(this).apply {
            hint = getString(R.string.grid_rows_hint)
            setText(gridRows.toString())
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        layout.addView(etCols)
        layout.addView(etRows)
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.grid_split_title))
            .setView(layout)
            .setPositiveButton(getString(R.string.action_apply)) { _, _ ->
                val c = (etCols.text.toString().toIntOrNull() ?: gridCols).coerceIn(1, 20)
                val r = (etRows.text.toString().toIntOrNull() ?: gridRows).coerceIn(1, 20)
                setInitialFrames(SpiFrameSplitter.sliceFrames(fullSheet, c, r), c, r, editorTitle.text.toString())
            }
            .setNegativeButton(getString(R.string.action_cancel), null)
            .show()
    }

    private fun stampOverlayOnAllFrames() {
        val ov = editorCanvas.getActiveOverlay() ?: return
        if (frameList.size <= 1 || isSheetViewMode) {
            editorCanvas.commitOverlay()
            return
        }
        syncCurrentCanvasToFrameList()
        val m = android.graphics.Matrix().apply {
            postTranslate(-ov.bitmap.width / 2f, -ov.bitmap.height / 2f)
            postScale(ov.scale, ov.scale)
            postRotate(ov.rotationDeg)
            postTranslate(ov.centerX, ov.centerY)
        }
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            alpha = ov.alpha
            ov.tintColor?.let { tint ->
                colorFilter = android.graphics.PorterDuffColorFilter(tint, android.graphics.PorterDuff.Mode.SRC_IN)
            }
        }
        for (i in frameList.indices) {
            val f = frameList[i]
            Canvas(f).drawBitmap(ov.bitmap, m, p)
        }
        editorCanvas.discardOverlay()
        val refreshed = frameList[currentFrameIdx].copy(Bitmap.Config.ARGB_8888, true)
        replaceWorkingBitmap(refreshed, resetViewport = false)
        Toast.makeText(this, resources.getQuantityString(R.plurals.editor_frames_stamped, frameList.size, frameList.size), Toast.LENGTH_SHORT).show()
    }

    private fun buildBitmapForEncoding(): Bitmap? {
        syncCurrentCanvasToFrameList()
        return if (frameList.size > 1) {
            SpiFrameSplitter.assembleSheet(frameList, gridCols, gridRows)
        } else {
            currentBitmap
        }
    }

    private fun replaceWorkingBitmap(bmp: Bitmap, resetViewport: Boolean) {
        val mutable = if (bmp.isMutable && bmp.config == Bitmap.Config.ARGB_8888) {
            bmp
        } else {
            bmp.copy(Bitmap.Config.ARGB_8888, true)
        }
        currentBitmap = mutable
        editorSubtitle.text = getString(R.string.editor_image_info, mutable.width, mutable.height)
        editorCanvas.setBitmap(mutable, resetViewport = resetViewport)
        refreshPaletteAsync()
    }

    private fun pushUndoSnapshot() {
        val cur = currentBitmap ?: return
        undoStack.addLast(cur.copy(Bitmap.Config.ARGB_8888, true))
        while (undoStack.size > MAX_UNDO) {
            undoStack.removeFirst()
        }
        redoStack.clear()
        updateUndoRedoButtons()
    }

    private fun performUndo() {
        if (undoStack.isEmpty()) return
        currentBitmap?.let { cur ->
            redoStack.addLast(cur.copy(Bitmap.Config.ARGB_8888, true))
        }
        val prev = undoStack.removeLast()
        replaceWorkingBitmap(prev, resetViewport = true)
        adjustBaseBitmap = prev.copy(Bitmap.Config.ARGB_8888, false)
        updateUndoRedoButtons()
    }

    private fun performRedo() {
        if (redoStack.isEmpty()) return
        currentBitmap?.let { cur ->
            undoStack.addLast(cur.copy(Bitmap.Config.ARGB_8888, true))
        }
        val next = redoStack.removeLast()
        replaceWorkingBitmap(next, resetViewport = true)
        adjustBaseBitmap = next.copy(Bitmap.Config.ARGB_8888, false)
        updateUndoRedoButtons()
    }

    private fun updateUndoRedoButtons() {
        btnUndo.isEnabled = undoStack.isNotEmpty()
        btnUndo.alpha = if (undoStack.isNotEmpty()) 1f else 0.35f
        btnRedo.isEnabled = redoStack.isNotEmpty()
        btnRedo.alpha = if (redoStack.isNotEmpty()) 1f else 0.35f
    }

    private fun refreshPaletteAsync() {
        val snapshot = currentBitmap?.copy(Bitmap.Config.ARGB_8888, false) ?: return
        Thread {
            val colors = SpiColorTools.extractDominantColors(snapshot, 12)
            runOnUiThread {
                paletteContainer.removeAllViews()
                if (colors.isEmpty()) {
                    val tv = TextView(this).apply {
                        text = getString(R.string.editor_palette_empty)
                        setTextColor(0xFF71717A.toInt())
                        textSize = 11f
                    }
                    paletteContainer.addView(tv)
                    return@runOnUiThread
                }
                for (c in colors) {
                    val swatch = View(this).apply {
                        val size = (30 * resources.displayMetrics.density).toInt()
                        layoutParams = LinearLayout.LayoutParams(size, size).apply {
                            marginEnd = (8 * resources.displayMetrics.density).toInt()
                        }
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
                            setColor(c)
                            setStroke(3, 0xFF3F3F46.toInt())
                        }
                        setOnClickListener {
                            fromColor = c
                            updateColorSwatchesUi()
                            Toast.makeText(this@SpiEditorActivity, getString(R.string.editor_source_color_picked, colorToHex(c)), Toast.LENGTH_SHORT).show()
                        }
                    }
                    paletteContainer.addView(swatch)
                }
            }
        }.start()
    }

    private fun applyColorSwitchAction() {
        val bmp = currentBitmap ?: return
        val tol = seekTolerance.progress
        val preserveShading = checkPreserveShading.isChecked
        val makeTransparent = checkMakeTransparent.isChecked
        val applyAll = frameList.size > 1 && !isSheetViewMode && checkSwitchAllFrames.isChecked
        val srcColor = fromColor
        val dstColor = toColor

        pushUndoSnapshot()
        if (applyAll) {
            syncCurrentCanvasToFrameList()
            val framesCopy = frameList.map { it.copy(Bitmap.Config.ARGB_8888, false) }
            Toast.makeText(this, resources.getQuantityString(R.plurals.editor_status_switching_colors, framesCopy.size, framesCopy.size), Toast.LENGTH_SHORT).show()
            Thread {
                val updated = framesCopy.map { frame ->
                    SpiColorTools.switchColor(
                        source = frame,
                        fromColor = srcColor,
                        toColor = dstColor,
                        tolerance = tol,
                        preserveShading = preserveShading,
                        makeTransparent = makeTransparent
                    )
                }.toMutableList()
                runOnUiThread {
                    frameList = updated
                    val active = frameList[currentFrameIdx].copy(Bitmap.Config.ARGB_8888, true)
                    replaceWorkingBitmap(active, resetViewport = false)
                    Toast.makeText(
                        this,
                        if (makeTransparent) resources.getQuantityString(R.plurals.editor_frames_transparent_applied, updated.size, updated.size) else resources.getQuantityString(R.plurals.editor_frames_color_switched, updated.size, updated.size),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }.start()
        } else {
            Thread {
                val result = SpiColorTools.switchColor(
                    source = bmp,
                    fromColor = srcColor,
                    toColor = dstColor,
                    tolerance = tol,
                    preserveShading = preserveShading,
                    makeTransparent = makeTransparent
                )
                runOnUiThread {
                    replaceWorkingBitmap(result, resetViewport = false)
                    Toast.makeText(
                        this,
                        if (makeTransparent) getString(R.string.editor_color_transparent_applied) else getString(R.string.editor_color_switched),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }.start()
        }
    }

    private fun previewAdjustmentLive() {
        val base = adjustBaseBitmap ?: return
        val hue = (seekHue.progress - 180).toFloat()
        val sat = seekSat.progress / 100f
        val bright = (seekBright.progress - 100).toFloat()
        labelHue.text = getString(R.string.editor_adjust_hue_value, hue.toInt())
        labelSat.text = getString(R.string.editor_adjust_saturation_value, seekSat.progress)
        labelBright.text = getString(R.string.editor_adjust_brightness_value, bright.toInt())

        val adjusted = SpiColorTools.applyAdjustments(
            source = base,
            hueShiftDeg = hue,
            satScale = sat,
            brightnessDelta = bright,
            invert = false
        )
        currentBitmap = adjusted
        editorCanvas.setBitmap(adjusted, resetViewport = false)
    }

    private fun resetAdjustSliders() {
        seekHue.progress = 180
        seekSat.progress = 100
        seekBright.progress = 100
        labelHue.text = getString(R.string.editor_adjust_hue_initial)
        labelSat.text = getString(R.string.editor_adjust_saturation_initial)
        labelBright.text = getString(R.string.editor_adjust_brightness_initial)
    }

    private fun updateColorSwatchesUi() {
        swatchFromColor.setBackgroundColor(fromColor)
        labelFromHex.text = colorToHex(fromColor)
        swatchToColor.setBackgroundColor(toColor)
        labelToHex.text = colorToHex(toColor)
        swatchBrushColor.setBackgroundColor(brushColor)
    }

    private fun showSourceMenuDialog() {
        val options = arrayOf(
            getString(R.string.editor_open_spi_option),
            getString(R.string.editor_open_image_option),
            getString(R.string.editor_open_blank_canvas_option),
            getString(R.string.editor_open_grid_option)
        )
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.editor_open_title))
            .setItems(options) { _, which ->
                when (which) {
                    0 -> openSpiSafLauncher.launch(arrayOf("*/*"))
                    1 -> importBaseImageLauncher.launch("image/*")
                    2 -> showNewCanvasDialog()
                    3 -> showEditorGridDialog()
                }
            }
            .show()
    }

    private fun showNewCanvasDialog() {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 12)
        }
        val etW = EditText(this).apply {
            hint = getString(R.string.editor_canvas_width_hint)
            setText("512")
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        val etH = EditText(this).apply {
            hint = getString(R.string.editor_canvas_height_hint)
            setText("512")
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        val presets = arrayOf(getString(R.string.editor_canvas_preset_small), getString(R.string.editor_canvas_preset_medium), getString(R.string.editor_canvas_preset_large), getString(R.string.editor_canvas_preset_portrait))
        val checkBlackBg = CheckBox(this).apply {
            text = getString(R.string.editor_canvas_black_background)
            isChecked = false
        }
        layout.addView(etW)
        layout.addView(etH)
        layout.addView(checkBlackBg)

        AlertDialog.Builder(this)
            .setTitle(getString(R.string.editor_new_canvas_title))
            .setView(layout)
            .setNeutralButton(getString(R.string.action_presets)) { _, _ ->
                AlertDialog.Builder(this)
                    .setTitle(getString(R.string.editor_canvas_preset_title))
                    .setItems(presets) { _, i ->
                        when (i) {
                            0 -> createBlankCanvas(256, 256, Color.TRANSPARENT)
                            1 -> createBlankCanvas(512, 512, Color.TRANSPARENT)
                            2 -> createBlankCanvas(1080, 1080, Color.TRANSPARENT)
                            3 -> createBlankCanvas(1080, 1920, Color.BLACK)
                        }
                    }
                    .show()
            }
            .setPositiveButton(getString(R.string.action_create)) { _, _ ->
                val w = (etW.text.toString().toIntOrNull() ?: 512).coerceIn(16, 4096)
                val h = (etH.text.toString().toIntOrNull() ?: 512).coerceIn(16, 4096)
                createBlankCanvas(w, h, if (checkBlackBg.isChecked) Color.BLACK else Color.TRANSPARENT)
            }
            .setNegativeButton(getString(R.string.action_cancel), null)
            .show()
    }

    private fun showResizeDialog() {
        val bmp = currentBitmap ?: return
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 12)
        }
        val etW = EditText(this).apply {
            hint = getString(R.string.editor_width)
            setText(bmp.width.toString())
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        val etH = EditText(this).apply {
            hint = getString(R.string.editor_height)
            setText(bmp.height.toString())
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        layout.addView(etW)
        layout.addView(etH)

        AlertDialog.Builder(this)
            .setTitle(getString(R.string.editor_resize_image))
            .setView(layout)
            .setPositiveButton(getString(R.string.action_resize)) { _, _ ->
                val nw = (etW.text.toString().toIntOrNull() ?: bmp.width).coerceIn(16, 4096)
                val nh = (etH.text.toString().toIntOrNull() ?: bmp.height).coerceIn(16, 4096)
                pushUndoSnapshot()
                replaceWorkingBitmap(SpiColorTools.resizeBitmap(bmp, nw, nh), resetViewport = true)
            }
            .setNegativeButton(getString(R.string.action_cancel), null)
            .show()
    }

    private fun showBuiltInIconsDialog() {
        var iconColor = toColor
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 20, 32, 12)
        }

        val colorRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 16)
        }
        val colorBox = View(this).apply {
            val s = (28 * resources.displayMetrics.density).toInt()
            layoutParams = LinearLayout.LayoutParams(s, s)
            setBackgroundColor(iconColor)
        }
        val colorLabel = TextView(this).apply {
            text = getString(R.string.editor_icon_color_value, colorToHex(iconColor))
            textSize = 13f
        }
        colorRow.addView(colorBox)
        colorRow.addView(colorLabel)
        container.addView(colorRow)

        val grid = GridLayout(this).apply {
            columnCount = 4
        }
        container.addView(grid)

        val dialog = AlertDialog.Builder(this)
            .setTitle(getString(R.string.editor_icon_picker_title))
            .setView(container)
            .setNegativeButton(getString(R.string.action_close), null)
            .create()

        fun rebuildGrid() {
            grid.removeAllViews()
            val dp = resources.displayMetrics.density
            for (def in SpiIconLibrary.icons) {
                val cell = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding((8 * dp).toInt(), (8 * dp).toInt(), (8 * dp).toInt(), (8 * dp).toInt())
                    layoutParams = GridLayout.LayoutParams().apply {
                        width = 0
                        columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    }
                }
                val img = ImageView(this).apply {
                    val sz = (40 * dp).toInt()
                    layoutParams = LinearLayout.LayoutParams(sz, sz)
                    setImageBitmap(SpiIconLibrary.renderIconBitmap(def.id, 128, iconColor))
                }
                val tv = TextView(this).apply {
                    setText(def.labelRes)
                    textSize = 10f
                    gravity = Gravity.CENTER
                }
                cell.addView(img)
                cell.addView(tv)
                cell.setOnClickListener {
                    val stampBmp = SpiIconLibrary.renderIconBitmap(def.id, 384, iconColor)
                    placeOverlayBitmap(stampBmp, null)
                    dialog.dismiss()
                }
                grid.addView(cell)
            }
        }

        colorRow.setOnClickListener {
            showColorPickerDialog(getString(R.string.editor_icon_color_title), iconColor, allowAlpha = false) { c ->
                iconColor = c
                colorBox.setBackgroundColor(c)
                colorLabel.text = getString(R.string.editor_icon_color_value, colorToHex(c))
                rebuildGrid()
            }
        }

        rebuildGrid()
        dialog.show()
    }

    private fun showAddTextDialog() {
        var textColor = toColor
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 12)
        }
        val etText = EditText(this).apply {
            hint = getString(R.string.editor_text_hint)
            setText(getString(R.string.editor_text_sample))
        }
        val checkBold = CheckBox(this).apply {
            text = getString(R.string.editor_bold_text)
            isChecked = true
        }
        val checkShadow = CheckBox(this).apply {
            text = getString(R.string.editor_drop_shadow)
            isChecked = true
        }
        val colorBtn = MaterialButton(this).apply {
            text = getString(R.string.editor_text_color_value, colorToHex(textColor))
            isAllCaps = false
        }
        colorBtn.setOnClickListener {
            showColorPickerDialog(getString(R.string.editor_text_color), textColor, allowAlpha = true) { c ->
                textColor = c
                colorBtn.text = getString(R.string.editor_text_color_value, colorToHex(c))
            }
        }
        layout.addView(etText)
        layout.addView(checkBold)
        layout.addView(checkShadow)
        layout.addView(colorBtn)

        AlertDialog.Builder(this)
            .setTitle(getString(R.string.editor_add_text_overlay))
            .setView(layout)
            .setPositiveButton(getString(R.string.action_place)) { _, _ ->
                val txt = etText.text.toString()
                val bmp = SpiIconLibrary.renderTextBitmap(txt, textColor, checkBold.isChecked, checkShadow.isChecked)
                placeOverlayBitmap(bmp, null)
            }
            .setNegativeButton(getString(R.string.action_cancel), null)
            .show()
    }

    private fun showColorPickerDialog(
        title: String,
        initialColor: Int,
        allowAlpha: Boolean,
        onPicked: (Int) -> Unit
    ) {
        val hsv = FloatArray(3)
        Color.colorToHSV(initialColor, hsv)
        var alpha = if (allowAlpha) Color.alpha(initialColor) else 255

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(42, 24, 42, 12)
        }

        val previewRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 20)
        }
        val previewBox = View(this).apply {
            val sz = (48 * resources.displayMetrics.density).toInt()
            layoutParams = LinearLayout.LayoutParams(sz, sz)
            setBackgroundColor(initialColor)
        }
        val etHex = EditText(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = 24
            }
            setText(colorToHex(initialColor))
            hint = getString(R.string.editor_color_hex_hint)
        }
        previewRow.addView(previewBox)
        previewRow.addView(etHex)
        root.addView(previewRow)

        fun currentColor(): Int = Color.HSVToColor(alpha, hsv)

        val seekH = SeekBar(this).apply { max = 360; progress = hsv[0].toInt() }
        val seekS = SeekBar(this).apply { max = 100; progress = (hsv[1] * 100).toInt() }
        val seekV = SeekBar(this).apply { max = 100; progress = (hsv[2] * 100).toInt() }
        val seekA = SeekBar(this).apply { max = 255; progress = alpha }

        fun addSlider(label: String, bar: SeekBar) {
            val tv = TextView(this).apply { text = label; textSize = 12f }
            root.addView(tv)
            root.addView(bar)
        }
        addSlider(getString(R.string.editor_hue), seekH)
        addSlider(getString(R.string.editor_saturation), seekS)
        addSlider(getString(R.string.editor_brightness), seekV)
        if (allowAlpha) addSlider(getString(R.string.editor_alpha_opacity), seekA)

        var updating = false
        val listener = simpleSeek {
            if (updating) return@simpleSeek
            hsv[0] = seekH.progress.toFloat()
            hsv[1] = seekS.progress / 100f
            hsv[2] = seekV.progress / 100f
            alpha = if (allowAlpha) seekA.progress else 255
            val c = currentColor()
            previewBox.setBackgroundColor(c)
            updating = true
            etHex.setText(colorToHex(c))
            updating = false
        }
        seekH.setOnSeekBarChangeListener(listener)
        seekS.setOnSeekBarChangeListener(listener)
        seekV.setOnSeekBarChangeListener(listener)
        seekA.setOnSeekBarChangeListener(listener)

        // Quick preset colors
        val presets = intArrayOf(
            0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0xFF38BDF8.toInt(), 0xFF2563EB.toInt(),
            0xFF10B981.toInt(), 0xFFF59E0B.toInt(), 0xFFEF4444.toInt(), 0xFFA855F7.toInt(),
            0xFFEC4899.toInt()
        )
        val presetRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 16, 0, 4)
        }
        for (p in presets) {
            val dot = View(this).apply {
                val sz = (26 * resources.displayMetrics.density).toInt()
                layoutParams = LinearLayout.LayoutParams(sz, sz).apply { marginEnd = 12 }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(p)
                    setStroke(2, 0xFF666666.toInt())
                }
                setOnClickListener {
                    Color.colorToHSV(p, hsv)
                    alpha = 255
                    updating = true
                    seekH.progress = hsv[0].toInt()
                    seekS.progress = (hsv[1] * 100).toInt()
                    seekV.progress = (hsv[2] * 100).toInt()
                    seekA.progress = 255
                    previewBox.setBackgroundColor(p)
                    etHex.setText(colorToHex(p))
                    updating = false
                }
            }
            presetRow.addView(dot)
        }
        root.addView(presetRow)

        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(root)
            .setPositiveButton(getString(R.string.editor_use_color)) { _, _ ->
                val parsed = try {
                    Color.parseColor(etHex.text.toString().trim())
                } catch (_: Exception) {
                    currentColor()
                }
                onPicked(if (allowAlpha) parsed else Color.argb(255, Color.red(parsed), Color.green(parsed), Color.blue(parsed)))
            }
            .setNegativeButton(getString(R.string.action_cancel), null)
            .show()
    }

    private fun showEncodeExportDialog() {
        val bmp = buildBitmapForEncoding() ?: return
        val timestamp = SimpleDateFormat("HHmmss", Locale.US).format(Date())
        val defaultName = "${currentSourceName}_edited_$timestamp.spi"

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(44, 24, 44, 12)
        }

        val etName = EditText(this).apply {
            hint = getString(R.string.editor_output_filename_hint)
            setText(defaultName)
        }
        layout.addView(etName)

        val tvQp = TextView(this).apply {
            text = getString(R.string.editor_encoder_quality_lossless)
            textSize = 12f
            setPadding(0, 18, 0, 4)
        }
        val seekQp = SeekBar(this).apply {
            max = 51
            progress = 0
        }
        seekQp.setOnSeekBarChangeListener(simpleSeek { p ->
            tvQp.text = when {
                p == 0 -> getString(R.string.editor_encoder_quality_lossless)
                p <= 15 -> getString(R.string.editor_encoder_quality_high, p)
                p <= 30 -> getString(R.string.editor_encoder_quality_balanced, p)
                else -> getString(R.string.editor_encoder_quality_compact, p)
            }
        })
        layout.addView(tvQp)
        layout.addView(seekQp)

        val switchShortSqh = Switch(this).apply {
            text = getString(R.string.editor_encoder_compact_header)
            isChecked = true
            setPadding(0, 12, 0, 8)
        }
        val switchSbac = Switch(this).apply {
            text = getString(R.string.editor_encoder_sbac)
            isChecked = true
            setPadding(0, 8, 0, 8)
        }
        layout.addView(switchShortSqh)
        layout.addView(switchSbac)

        val tvComp = TextView(this).apply {
            text = getString(R.string.editor_encoder_complexity_initial)
            textSize = 12f
            setPadding(0, 8, 0, 4)
        }
        val seekComp = SeekBar(this).apply {
            max = 4 // 0..4 mapped to 1..5
            progress = 2
        }
        seekComp.setOnSeekBarChangeListener(simpleSeek { p ->
            tvComp.text = getString(R.string.editor_encoder_complexity_value, p + 1)
        })
        layout.addView(tvComp)
        layout.addView(seekComp)

        AlertDialog.Builder(this)
            .setTitle(getString(R.string.editor_encode_title, bmp.width, bmp.height))
            .setView(layout)
            .setPositiveButton(getString(R.string.editor_save_to_documents)) { _, _ ->
                if (!checkStoragePermissions()) {
                    requestStoragePermissions()
                    return@setPositiveButton
                }
                val fname = ensureSpiExt(etName.text.toString().trim())
                runEncodeToDocuments(
                    bmp = bmp,
                    fileName = fname,
                    qp = seekQp.progress,
                    shortSqh = switchShortSqh.isChecked,
                    useSbac = switchSbac.isChecked,
                    complexity = seekComp.progress + 1
                )
            }
            .setNeutralButton(getString(R.string.editor_save_as)) { _, _ ->
                val fname = ensureSpiExt(etName.text.toString().trim())
                runEncodeForSaf(
                    bmp = bmp,
                    fileName = fname,
                    qp = seekQp.progress,
                    shortSqh = switchShortSqh.isChecked,
                    useSbac = switchSbac.isChecked,
                    complexity = seekComp.progress + 1
                )
            }
            .setNegativeButton(getString(R.string.editor_export_png)) { _, _ ->
                val pngName = ensureSpiExt(etName.text.toString().trim()).removeSuffix(".spi") + ".png"
                savePngSafLauncher.launch(pngName)
            }
            .show()
    }

    private fun runEncodeToDocuments(
        bmp: Bitmap,
        fileName: String,
        qp: Int,
        shortSqh: Boolean,
        useSbac: Boolean,
        complexity: Int
    ) {
        Toast.makeText(this, getString(R.string.editor_status_encoding), Toast.LENGTH_SHORT).show()
        val snapshot = bmp.copy(Bitmap.Config.ARGB_8888, false)
        Thread {
            val root = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
            val dir = File(root, "MaetPlayer/edited")
            if (!dir.exists() && !dir.mkdirs()) {
                runOnUiThread {
                    Toast.makeText(this, getString(R.string.editor_error_create_directory, dir.absolutePath), Toast.LENGTH_LONG).show()
                }
                return@Thread
            }
            val outFile = File(dir, fileName)
            val spiBytes = maetDecoder.encodeBitmapToSpiBytes(snapshot, qp, shortSqh, useSbac, complexity)
            if (spiBytes == null) {
                val status = maetDecoder.encodeBitmapToSpi(snapshot, outFile.absolutePath, qp, shortSqh, useSbac, complexity)
                runOnUiThread {
                    Toast.makeText(this, getString(R.string.editor_error_encode_details, status), Toast.LENGTH_LONG).show()
                }
                return@Thread
            }
            try {
                FileOutputStream(outFile).use { it.write(spiBytes) }
                val verifyLoaded = SpiFrameSplitter.loadFramesFromBytes(maetDecoder, spiBytes)
                val verifyBmp = verifyLoaded?.frames?.firstOrNull() ?: maetDecoder.decodeSpiBytesToBitmap(spiBytes)
                val frameInfo = if (verifyLoaded != null && verifyLoaded.frames.size > 1) {
                    resources.getQuantityString(R.plurals.editor_encode_frame_details, verifyLoaded.frames.size, verifyLoaded.frames.size, verifyLoaded.gridSpec.cols, verifyLoaded.gridSpec.rows)
                } else ""
                val summary = resources.getQuantityString(R.plurals.editor_encode_file_summary, spiBytes.size, outFile.absolutePath, spiBytes.size, qp, if (shortSqh) getString(R.string.editor_header_short) else getString(R.string.editor_header_standard), frameInfo)
                runOnUiThread {
                    showEncodeResultDialog(summary, spiBytes, verifyBmp)
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, getString(R.string.editor_error_write, e.message), Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun runEncodeForSaf(
        bmp: Bitmap,
        fileName: String,
        qp: Int,
        shortSqh: Boolean,
        useSbac: Boolean,
        complexity: Int
    ) {
        Toast.makeText(this, getString(R.string.editor_status_encoding), Toast.LENGTH_SHORT).show()
        val snapshot = bmp.copy(Bitmap.Config.ARGB_8888, false)
        Thread {
            val spiBytes = maetDecoder.encodeBitmapToSpiBytes(snapshot, qp, shortSqh, useSbac, complexity)
            runOnUiThread {
                if (spiBytes == null) {
                    Toast.makeText(this, getString(R.string.editor_error_encode), Toast.LENGTH_LONG).show()
                    return@runOnUiThread
                }
                pendingSafSpiBytes = spiBytes
                pendingSafSummary = resources.getQuantityString(R.plurals.editor_encode_summary, spiBytes.size, snapshot.width, snapshot.height, spiBytes.size, qp)
                saveSpiSafLauncher.launch(fileName)
            }
        }.start()
    }

    private fun showEncodeResultDialog(summary: String, spiBytes: ByteArray, decodedVerify: Bitmap?) {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 20, 36, 12)
        }
        val tv = TextView(this).apply {
            text = if (decodedVerify != null) {
                getString(R.string.editor_encode_result_verified, summary, decodedVerify.width, decodedVerify.height)
            } else {
                getString(R.string.editor_encode_result_unverified, summary)
            }
            textSize = 12f
        }
        layout.addView(tv)

        if (decodedVerify != null) {
            val iv = ImageView(this).apply {
                val maxH = (240 * resources.displayMetrics.density).toInt()
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, maxH).apply {
                    topMargin = 16
                }
                scaleType = ImageView.ScaleType.FIT_CENTER
                setBackgroundColor(0xFF1E1E24.toInt())
                setImageBitmap(decodedVerify)
            }
            layout.addView(iv)
        }

        AlertDialog.Builder(this)
            .setTitle(getString(R.string.editor_encode_result_title, spiBytes.size / 1024))
            .setView(layout)
            .setPositiveButton(getString(R.string.action_done), null)
            .show()
    }

    private fun checkStoragePermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            val write = ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
            val read = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE)
            write == PackageManager.PERMISSION_GRANTED && read == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun requestStoragePermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
                intent.data = Uri.parse("package:$packageName")
                startActivity(intent)
                Toast.makeText(this, getString(R.string.editor_storage_permission_message), Toast.LENGTH_LONG).show()
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        } else {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE),
                101
            )
        }
    }

    private fun ensureSpiExt(name: String): String {
        val base = name.ifBlank { "edited_icon" }
        return if (base.lowercase(Locale.US).endsWith(".spi")) base else "$base.spi"
    }

    private fun colorToHex(color: Int): String {
        return if (Color.alpha(color) == 255) {
            String.format(Locale.US, "#%06X", 0xFFFFFF and color)
        } else {
            String.format(Locale.US, "#%08X", color)
        }
    }

    private fun simpleSeek(onChanged: (Int) -> Unit): SeekBar.OnSeekBarChangeListener {
        return object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    onChanged(progress)
                }
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        }
    }
}
