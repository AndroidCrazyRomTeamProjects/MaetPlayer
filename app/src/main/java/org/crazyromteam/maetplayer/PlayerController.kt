package org.crazyromteam.maetplayer

import android.app.Activity
import android.widget.Button
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.DocumentsContract
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatDelegate
import androidx.constraintlayout.widget.ConstraintLayout
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

internal class PlayerController(activity: Activity, private val chrome: PlayerChrome) : UiController(activity) {

    private var selectedFile: File? = null
    private var selectedButtonView: View? = null
    private var customFolder: File? = null
    private var currentDestination = R.id.navLibrary
    private var searchQuery = ""

    private lateinit var previewImageView: ImageView
    private lateinit var previewPlaceholder: View
    private lateinit var selectedFileTitle: TextView
    private lateinit var statusText: TextView
    private lateinit var fileCountText: TextView
    private lateinit var framePlayerBar: View
    private lateinit var btnPrevFrame: android.widget.ImageButton
    private lateinit var btnPlayPause: android.widget.ImageButton
    private lateinit var btnNextFrame: android.widget.ImageButton
    private lateinit var frameInfoText: TextView
    private lateinit var btnGridMode: Button
    private lateinit var btnBatchConvert: Button
    private lateinit var btnConvert: Button
    private lateinit var btnEditSpi: Button
    private lateinit var btnRefresh: Button

    private lateinit var btnCustomSpiPath: Button
    private lateinit var btnOpenEditor: Button
    private lateinit var fileListContainer: LinearLayout

    private val maetDecoder by lazy { MaetDecoder() }
    private val animHandler = Handler(Looper.getMainLooper())
    private var previewFrames: List<Bitmap> = emptyList()
    private var previewSheetBitmap: Bitmap? = null
    private var previewCols = 1
    private var previewRows = 1
    private var previewIsMultiChunk = false
    private var currentFrameIndex = 0
    private var isPlaying = false
    @Volatile private var renderRequestId = 0

    private val animRunnable = object : Runnable {
        override fun run() {
            if (!isPlaying || previewFrames.size <= 1) return
            currentFrameIndex = (currentFrameIndex + 1) % previewFrames.size
            showCurrentFrame()
            animHandler.postDelayed(this, 90L)
        }
    }

    private val openDirectoryLauncher = registerForActivityResult(DocumentContracts.OpenDocumentTree()) { uri ->
        uri?.let {
            // Persist access permissions
            contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION)

            val path = getPathFromUri(it)
            if (path != null) {
                val dir = File(path)
                if (dir.exists() && dir.isDirectory) {
                    customFolder = dir
                    getSharedPreferences("library", MODE_PRIVATE).edit().putString("folder", dir.absolutePath).apply()
                    populateFiles()
                    Toast.makeText(this, getString(R.string.main_folder_changed, dir.absolutePath), Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, getString(R.string.main_error_invalid_directory), Toast.LENGTH_SHORT).show()
                }
            } else {
                Toast.makeText(this, getString(R.string.main_error_resolve_path), Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {

        previewImageView = findViewById(R.id.previewImageView)
        previewPlaceholder = findViewById(R.id.previewPlaceholder)
        selectedFileTitle = findViewById(R.id.selectedFileTitle)
        statusText = findViewById(R.id.statusText)
        fileCountText = findViewById(R.id.fileCountText)
        framePlayerBar = findViewById(R.id.framePlayerBar)
        btnPrevFrame = findViewById(R.id.btnPrevFrame)
        btnPlayPause = findViewById(R.id.btnPlayPause)
        btnNextFrame = findViewById(R.id.btnNextFrame)
        frameInfoText = findViewById(R.id.frameInfoText)
        btnGridMode = findViewById(R.id.btnGridMode)
        btnBatchConvert = findViewById(R.id.btnBatchConvert)
        btnConvert = findViewById(R.id.btnConvert)
        btnEditSpi = findViewById(R.id.btnEditSpi)
        btnRefresh = findViewById(R.id.btnRefresh)
        btnCustomSpiPath = findViewById(R.id.customSpiPath)
        btnOpenEditor = findViewById(R.id.btnOpenEditor)

        fileListContainer = findViewById(R.id.fileListContainer)
        customFolder = getSharedPreferences("library", MODE_PRIVATE).getString("folder", null)
            ?.let(::File)?.takeIf { it.isDirectory }
        searchQuery = savedInstanceState?.getString("query").orEmpty()
        chrome.configureSearch(searchQuery) { query -> searchQuery = query; filterFiles() }
        chrome.onDestinationSelected { showDestination(it) }
        findViewById<View>(R.id.btnAppearance).visibility = if (OneUiAppearance.isOneUi) View.VISIBLE else View.GONE
        findViewById<Button>(R.id.btnAppearance).setOnClickListener { showAppearancePicker() }
        findViewById<Button>(R.id.btnAppearance).setText(when (OneUiAppearance.mode(this)) {
            AppCompatDelegate.MODE_NIGHT_NO -> R.string.appearance_light
            AppCompatDelegate.MODE_NIGHT_YES -> R.string.appearance_dark
            else -> R.string.appearance_system
        })
        findViewById<Button>(R.id.btnSystemFolder).setOnClickListener {
            customFolder = null
            getSharedPreferences("library", MODE_PRIVATE).edit().remove("folder").apply()
            populateFiles()
        }
        findViewById<Button>(R.id.btnStorageAccess).setOnClickListener { requestStoragePermissions() }
        btnBatchConvert.setOnClickListener {
            if (checkStoragePermissions()) {
                chrome.selectDestination(R.id.navLibrary)
                findViewById<View>(R.id.previewSection).visibility = View.VISIBLE
                startBatchConversion()
            } else {
                requestStoragePermissions()
            }
        }

        btnConvert.setOnClickListener {
            if (!checkStoragePermissions()) {
                requestStoragePermissions()
                return@setOnClickListener
            }
            if (previewFrames.size > 1) {
                showConvertOptionsDialog()
            } else {
                startConversion()
            }
        }

        btnPrevFrame.setOnClickListener {
            if (previewFrames.isEmpty()) return@setOnClickListener
            stopPlayback()
            currentFrameIndex = (currentFrameIndex - 1 + previewFrames.size) % previewFrames.size
            showCurrentFrame()
        }

        btnNextFrame.setOnClickListener {
            if (previewFrames.isEmpty()) return@setOnClickListener
            stopPlayback()
            currentFrameIndex = (currentFrameIndex + 1) % previewFrames.size
            showCurrentFrame()
        }

        btnPlayPause.setOnClickListener {
            if (previewFrames.size <= 1) return@setOnClickListener
            if (isPlaying) {
                stopPlayback()
            } else {
                startPlayback()
            }
        }

        btnGridMode.setOnClickListener {
            if (previewSheetBitmap != null && !previewIsMultiChunk) {
                showGridPickerDialog()
            }
        }

        btnRefresh.setOnClickListener {
            populateFiles()
        }

        btnCustomSpiPath.setOnClickListener {
            openDirectoryLauncher.launch(null)
        }

        btnOpenEditor.setOnClickListener {
            val intent = editorIntent()
            selectedFile?.let {
                intent.putExtra(EditorController.EXTRA_SPI_PATH, it.absolutePath)
                if (!previewIsMultiChunk && (previewCols > 1 || previewRows > 1)) {
                    intent.putExtra(EditorController.EXTRA_GRID_COLS, previewCols)
                    intent.putExtra(EditorController.EXTRA_GRID_ROWS, previewRows)
                }
            }
            startActivity(intent)
        }

        btnEditSpi.setOnClickListener {
            val file = selectedFile ?: return@setOnClickListener
            val intent = editorIntent()
            intent.putExtra(EditorController.EXTRA_SPI_PATH, file.absolutePath)
            if (!previewIsMultiChunk && (previewCols > 1 || previewRows > 1)) {
                intent.putExtra(EditorController.EXTRA_GRID_COLS, previewCols)
                intent.putExtra(EditorController.EXTRA_GRID_ROWS, previewRows)
            }
            startActivity(intent)
        }

        populateFiles()
        savedInstanceState?.getString("selected_file")?.let { path ->
            for (index in 0 until fileListContainer.childCount) {
                val card = fileListContainer.getChildAt(index)
                if ((card.tag as? File)?.absolutePath == path) card.performClick()
            }
        }
        val destination = savedInstanceState?.getInt("destination", R.id.navLibrary) ?: R.id.navLibrary
        chrome.selectDestination(destination)
        showDestination(destination, false)
    }

    override fun onBackPressed(): Boolean {
        if (currentDestination == R.id.navLibrary) return false
        chrome.selectDestination(R.id.navLibrary)
        return true
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("destination", currentDestination)
        outState.putString("query", searchQuery)
        outState.putString("selected_file", selectedFile?.absolutePath)
    }

    private fun showDestination(destination: Int, animateTransition: Boolean = true) {
        if (destination == R.id.navEditor) {
            btnOpenEditor.performClick()
            // The editor is a full-screen activity; restore the originating tab on return.
            findViewById<View>(R.id.toolbarLayout).post { chrome.selectDestination(currentDestination) }
            return
        }
        if (destination != R.id.navLibrary) stopPlayback()
        currentDestination = destination
        val sections = mapOf(R.id.navLibrary to R.id.librarySection, R.id.navTools to R.id.toolsSection)
        sections.forEach { (tab, section) ->
            findViewById<View>(section).apply {
                visibility = if (tab == destination) View.VISIBLE else View.GONE
                if (tab == destination && animateTransition) {
                    alpha = 0f
                    animate().alpha(1f).setDuration(180).start()
                }
            }
        }
        val title = when (destination) {
            R.id.navTools -> R.string.nav_tools
            else -> R.string.nav_library
        }
        chrome.setTitle(getString(title))
        chrome.setExpanded(true, animateTransition)
        findViewById<View>(R.id.contentScroll).scrollTo(0, 0)
        if (destination == R.id.navLibrary && previewFrames.size > 1) startPlayback()
    }

    private fun showAppearancePicker() {
        val labels = arrayOf(getString(R.string.appearance_system), getString(R.string.appearance_light), getString(R.string.appearance_dark))
        val modes = intArrayOf(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM, AppCompatDelegate.MODE_NIGHT_NO, AppCompatDelegate.MODE_NIGHT_YES)
        UiDialogBuilder(this).setTitle(R.string.appearance_heading)
            .setSingleChoiceItems(labels, modes.indexOf(OneUiAppearance.mode(this))) { dialog, index ->
                dialog.dismiss()
                OneUiAppearance.setMode(this, modes[index])
            }.setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun filterFiles() {
        var matches = 0
        for (index in 0 until fileListContainer.childCount) {
            val card = fileListContainer.getChildAt(index)
            val file = card.tag as? File ?: continue
            val visible = file.name.contains(searchQuery, ignoreCase = true)
            card.visibility = if (visible) View.VISIBLE else View.GONE
            if (visible) matches++
        }
        fileCountText.text = if (matches == 0 && searchQuery.isNotBlank()) getString(R.string.search_empty)
            else resources.getQuantityString(R.plurals.main_file_count, matches, matches)
    }

    private fun uiColor(id: Int) = OneUiAppearance.color(this, id)
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    override fun onPause() {
        stopPlayback()
    }

    override fun onDestroy() {
        ++renderRequestId
        animHandler.removeCallbacks(animRunnable)
    }

    private fun startPlayback() {
        if (previewFrames.size <= 1) return
        isPlaying = true
        btnPlayPause.setImageResource(dev.oneuiproject.oneui.R.drawable.ic_oui_control_pause)
        btnPlayPause.contentDescription = getString(R.string.pause_animation_description)
        animHandler.removeCallbacks(animRunnable)
        animHandler.postDelayed(animRunnable, 90L)
    }

    private fun stopPlayback() {
        isPlaying = false
        btnPlayPause.setImageResource(dev.oneuiproject.oneui.R.drawable.ic_oui_control_play)
        btnPlayPause.contentDescription = getString(R.string.play_animation_description)
        animHandler.removeCallbacks(animRunnable)
    }

    private fun showCurrentFrame() {
        if (previewFrames.isEmpty()) return
        val idx = currentFrameIndex.coerceIn(0, previewFrames.lastIndex)
        currentFrameIndex = idx
        val frame = previewFrames[idx]
        previewImageView.setImageBitmap(frame)
        frameInfoText.text = getString(R.string.main_frame_info, idx + 1, previewFrames.size, frame.width, frame.height)
    }

    private fun applyPreviewGrid(cols: Int, rows: Int) {
        val sheet = previewSheetBitmap ?: return
        stopPlayback()
        previewCols = cols.coerceAtLeast(1)
        previewRows = rows.coerceAtLeast(1)
        previewFrames = SpiFrameSplitter.sliceFrames(sheet, previewCols, previewRows)
        currentFrameIndex = 0
        val first = previewFrames.firstOrNull() ?: sheet
        val params = previewImageView.layoutParams as ConstraintLayout.LayoutParams
        params.dimensionRatio = "${first.width}:${first.height}"
        previewImageView.layoutParams = params

        btnGridMode.text = if (previewIsMultiChunk) getString(R.string.main_chunk_count, previewFrames.size) else getString(R.string.grid_dimensions, previewCols, previewRows)
        btnPrevFrame.isEnabled = previewFrames.size > 1
        btnNextFrame.isEnabled = previewFrames.size > 1
        btnPlayPause.isEnabled = previewFrames.size > 1

        showCurrentFrame()
        if (previewFrames.size > 1) {
            statusText.text = resources.getQuantityString(R.plurals.main_status_playing_frames, previewFrames.size, previewFrames.size, first.width, first.height, sheet.width, sheet.height)
            startPlayback()
        } else {
            statusText.text = getString(R.string.main_status_preview_full_sheet, sheet.width, sheet.height)
        }
    }

    private fun showGridPickerDialog() {
        val sheet = previewSheetBitmap ?: return
        val options = arrayOf(
            getString(R.string.grid_auto_detect),
            getString(R.string.grid_full_sheet_option, sheet.width, sheet.height),
            getString(R.string.grid_preset_new_level),
            getString(R.string.grid_preset_charging_level),
            getString(R.string.grid_preset_5x4),
            getString(R.string.grid_preset_4x5),
            getString(R.string.grid_preset_5x2),
            getString(R.string.grid_preset_percentage),
            getString(R.string.grid_custom_option)
        )
        UiDialogBuilder(this)
            .setTitle(getString(R.string.grid_picker_title, sheet.width, sheet.height))
            .setItems(options) { _, which ->
                when (which) {
                    0 -> {
                        val detected = SpiFrameSplitter.detectSpriteGrid(sheet, selectedFile?.name)
                        applyPreviewGrid(detected.cols, detected.rows)
                    }
                    1 -> applyPreviewGrid(1, 1)
                    2 -> applyPreviewGrid(5, 5)
                    3 -> applyPreviewGrid(11, 4)
                    4 -> applyPreviewGrid(5, 4)
                    5 -> applyPreviewGrid(4, 5)
                    6 -> applyPreviewGrid(5, 2)
                    7 -> applyPreviewGrid(10, 1)
                    8 -> showCustomGridDialog()
                }
            }
            .show()
    }

    private fun showCustomGridDialog() {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 12)
        }
        val etCols = UiWidgets.editText(this).apply {
            hint = getString(R.string.grid_columns_hint)
            setText(previewCols.toString())
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        val etRows = UiWidgets.editText(this).apply {
            hint = getString(R.string.grid_rows_hint)
            setText(previewRows.toString())
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        layout.addView(etCols)
        layout.addView(etRows)
        UiDialogBuilder(this)
            .setTitle(getString(R.string.grid_custom_title))
            .setView(layout)
            .setPositiveButton(getString(R.string.action_apply)) { _, _ ->
                val c = (etCols.text.toString().toIntOrNull() ?: previewCols).coerceIn(1, 20)
                val r = (etRows.text.toString().toIntOrNull() ?: previewRows).coerceIn(1, 20)
                applyPreviewGrid(c, r)
            }
            .setNegativeButton(getString(R.string.action_cancel), null)
            .show()
    }

    private fun showConvertOptionsDialog() {
        val file = selectedFile ?: return
        val options = arrayOf(
            resources.getQuantityString(R.plurals.main_export_all_frames_option, previewFrames.size, previewFrames.size),
            getString(R.string.main_export_current_frame_option, currentFrameIndex + 1),
            getString(R.string.main_export_full_sheet_option)
        )
        UiDialogBuilder(this)
            .setTitle(getString(R.string.main_convert_title, file.name))
            .setItems(options) { _, which ->
                when (which) {
                    0 -> exportAllFramesToPng(file)
                    1 -> exportSingleBitmapPng(file, previewFrames[currentFrameIndex], "_f${String.format(Locale.US, "%02d", currentFrameIndex + 1)}")
                    2 -> startConversion()
                }
            }
            .show()
    }

    private fun exportSingleBitmapPng(file: File, bmp: Bitmap, suffix: String) {
        statusText.text = getString(R.string.main_status_exporting_frame)
        Thread {
            try {
                val root = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
                val dir = File(root, "MaetPlayer")
                if (!dir.exists()) dir.mkdirs()
                val outFile = File(dir, "${file.nameWithoutExtension}$suffix.png")
                FileOutputStream(outFile).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                runOnUiThread {
                    statusText.text = getString(R.string.main_status_frame_saved, outFile.absolutePath)
                }
            } catch (e: Exception) {
                runOnUiThread { statusText.text = getString(R.string.main_error_export, e.message) }
            }
        }.start()
    }

    private fun exportAllFramesToPng(file: File) {
        val framesSnapshot = previewFrames.toList()
        statusText.text = resources.getQuantityString(R.plurals.main_status_exporting_frames, framesSnapshot.size, framesSnapshot.size)
        Thread {
            try {
                val root = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
                val dir = File(root, "MaetPlayer/${file.nameWithoutExtension}_frames")
                if (!dir.exists()) dir.mkdirs()
                framesSnapshot.forEachIndexed { idx, frame ->
                    val outFile = File(dir, "${file.nameWithoutExtension}_${String.format(Locale.US, "%02d", idx + 1)}.png")
                    FileOutputStream(outFile).use { frame.compress(Bitmap.CompressFormat.PNG, 100, it) }
                }
                runOnUiThread {
                    statusText.text = resources.getQuantityString(R.plurals.main_status_frames_exported, framesSnapshot.size, framesSnapshot.size, dir.absolutePath)
                }
            } catch (e: Exception) {
                runOnUiThread { statusText.text = getString(R.string.main_error_export, e.message) }
            }
        }.start()
    }

    private fun renderPreview(file: File) {
        val reqId = ++renderRequestId
        stopPlayback()
        previewFrames = emptyList()
        previewSheetBitmap = null
        previewImageView.setImageDrawable(null)
        btnConvert.isEnabled = false
        btnEditSpi.isEnabled = false
        findViewById<View>(R.id.previewProgress).visibility = View.VISIBLE
        statusText.text = getString(R.string.main_status_decoding)
        previewPlaceholder.visibility = View.GONE
        framePlayerBar.visibility = View.GONE

        Thread {
            try {
                val loaded = SpiFrameSplitter.loadFramesFromSpi(maetDecoder, file.absolutePath)
                if (reqId != renderRequestId) return@Thread

                if (loaded != null && loaded.frames.isNotEmpty()) {
                    runOnUiThread {
                        if (reqId != renderRequestId) return@runOnUiThread
                        previewSheetBitmap = loaded.sheetBitmap
                        previewIsMultiChunk = loaded.isMultiChunk
                        previewCols = loaded.gridSpec.cols
                        previewRows = loaded.gridSpec.rows
                        previewFrames = loaded.frames
                        btnConvert.isEnabled = true
                        btnEditSpi.isEnabled = true
                        currentFrameIndex = 0

                        val first = loaded.frames[0]
                        val params = previewImageView.layoutParams as ConstraintLayout.LayoutParams
                        params.dimensionRatio = "${first.width}:${first.height}"
                        previewImageView.layoutParams = params

                        framePlayerBar.visibility = View.VISIBLE
                        btnGridMode.isEnabled = !loaded.isMultiChunk
                        btnGridMode.text = if (loaded.isMultiChunk) {
                            getString(R.string.main_chunk_count, loaded.frames.size)
                        } else {
                            getString(R.string.grid_dimensions, previewCols, previewRows)
                        }
                        btnPrevFrame.isEnabled = loaded.frames.size > 1
                        btnNextFrame.isEnabled = loaded.frames.size > 1
                        btnPlayPause.isEnabled = loaded.frames.size > 1

                        showCurrentFrame()
                        if (loaded.frames.size > 1) {
                            statusText.text = if (loaded.isMultiChunk) {
                                resources.getQuantityString(R.plurals.main_status_playing_chunks, loaded.frames.size, loaded.frames.size, first.width, first.height)
                            } else {
                                resources.getQuantityString(R.plurals.main_status_playing_frames, loaded.frames.size, loaded.frames.size, first.width, first.height, loaded.sheetBitmap.width, loaded.sheetBitmap.height)
                            }
                            if (currentDestination == R.id.navLibrary) startPlayback()
                        } else {
                            statusText.text = getString(R.string.main_status_preview_grid_hint, first.width, first.height)
                        }
                    }
                } else {
                    runOnUiThread {
                        if (reqId != renderRequestId) return@runOnUiThread
                        previewPlaceholder.visibility = View.VISIBLE
                        statusText.text = getString(R.string.main_error_preview_decode)
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    if (reqId != renderRequestId) return@runOnUiThread
                    previewPlaceholder.visibility = View.VISIBLE
                    statusText.text = getString(R.string.main_error_preview_exception, e.message)
                }
            } finally {
                runOnUiThread {
                    if (reqId == renderRequestId) findViewById<View>(R.id.previewProgress).visibility = View.GONE
                }
            }
        }.start()
    }

    private fun populateFiles() {
        ++renderRequestId
        findViewById<View>(R.id.previewProgress).visibility = View.GONE
        stopPlayback()
        previewFrames = emptyList()
        previewSheetBitmap = null
        framePlayerBar.visibility = View.GONE
        previewImageView.setImageDrawable(null)
        previewPlaceholder.visibility = View.VISIBLE

        fileListContainer.removeAllViews()
        selectedButtonView = null
        findViewById<View>(R.id.previewSection).visibility = View.GONE
        selectedFile = null
        btnConvert.isEnabled = false
        btnEditSpi.isEnabled = false
        selectedFileTitle.text = getString(R.string.main_no_file_selected)
        statusText.text = getString(R.string.main_status_select_file)

        val files = loadFiles()
        findViewById<TextView>(R.id.sourceFolderText).text = customFolder?.absolutePath ?: getString(R.string.source_system)
        findViewById<View>(R.id.btnSystemFolder).visibility = if (customFolder != null) View.VISIBLE else View.GONE
        btnBatchConvert.isEnabled = files.isNotEmpty()
        fileCountText.text = resources.getQuantityString(R.plurals.main_file_count, files.size, files.size)

        if (files.isEmpty()) {
            val emptyCard = ArtworkCard(this).apply {
                radius = dp(26).toFloat()
                setCardBackgroundColor(uiColor(androidx.appcompat.R.attr.colorBackgroundFloating))
                strokeWidth = 0
            }
            val emptyText = TextView(this).apply {
                text = getString(R.string.empty_library_title) + "\n\n" + getString(R.string.empty_library_description)
                setTextColor(uiColor(android.R.attr.textColorSecondary))
                gravity = Gravity.CENTER
                setPadding(dp(24), dp(40), dp(24), dp(40))
                textSize = 16f
            }
            emptyCard.addView(emptyText)
            fileListContainer.addView(emptyCard)
            return
        }

        for (file in files) {
            val card = ArtworkCard(this).apply {
                tag = file
                radius = dp(24).toFloat()
                cardElevation = 0f
                setCardBackgroundColor(uiColor(androidx.appcompat.R.attr.colorBackgroundFloating))
                strokeColor = uiColor(androidx.appcompat.R.attr.colorControlNormal)
                strokeWidth = 0
                isClickable = true
                isFocusable = true
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = dp(8)
                }
            }

            val itemLayout = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(20), dp(20), dp(20), dp(20))
            }

            val iconText = ImageView(this).apply {
                setImageResource(dev.oneuiproject.oneui.R.drawable.ic_oui_image)
                imageTintList = android.content.res.ColorStateList.valueOf(OneUiAppearance.accent(this@PlayerController))
                layoutParams = LinearLayout.LayoutParams(dp(40), dp(40)).apply { marginEnd = dp(16) }
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }

            val textLayout = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val nameView = TextView(this).apply {
                text = file.name
                setTextColor(uiColor(android.R.attr.textColorPrimary))
                textSize = 17f
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
                typeface = android.graphics.Typeface.DEFAULT_BOLD
            }

            val sizeKb = file.length() / 1024
            val subView = TextView(this).apply {
                text = getString(R.string.main_file_details, sizeKb, file.parent)
                setTextColor(uiColor(android.R.attr.textColorSecondary))
                textSize = 13f
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
            }

            textLayout.addView(nameView)
            textLayout.addView(subView)

            itemLayout.addView(iconText)
            itemLayout.addView(textLayout)
            card.addView(itemLayout)

            card.setOnClickListener {
                // Highlight selected item
                (selectedButtonView as? ArtworkCard)?.strokeWidth = 0
                (selectedButtonView as? ArtworkCard)?.setCardBackgroundColor(uiColor(androidx.appcompat.R.attr.colorBackgroundFloating))

                card.strokeColor = OneUiAppearance.accent(this)
                card.strokeWidth = dp(2)
                card.setCardBackgroundColor(uiColor(androidx.appcompat.R.attr.colorControlHighlight))
                selectedButtonView = card

                selectedFile = file
                selectedFileTitle.text = file.name
                statusText.text = getString(R.string.main_status_file_selected, file.length() / 1024)
                btnConvert.isEnabled = true
                btnEditSpi.isEnabled = true

                // Auto render preview when tapped
                findViewById<View>(R.id.previewSection).visibility = View.VISIBLE
                renderPreview(file)
                chrome.selectDestination(R.id.navLibrary)
                findViewById<View>(R.id.previewSection).post {
                    val preview = findViewById<View>(R.id.previewSection)
                    preview.requestRectangleOnScreen(android.graphics.Rect(0, 0, preview.width, preview.height), false)
                }
            }

            fileListContainer.addView(card)
        }
        filterFiles()
    }

    private fun startConversion(fileToConvert: File? = null) {
        val file = fileToConvert ?: selectedFile ?: return

        if (fileToConvert == null) {
            statusText.text = getString(R.string.main_status_converting, file.name)
        }

        btnConvert.isEnabled = false
        btnBatchConvert.isEnabled = false

        val task = Runnable {
            try {
                val root = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
                val dir = File(root, "MaetPlayer")
                if (!dir.exists() && !dir.mkdirs()) {
                    runOnUiThread {
                        statusText.text = getString(R.string.main_error_create_output_directory, dir.absolutePath)
                        btnConvert.isEnabled = true
                        btnBatchConvert.isEnabled = true
                    }
                    return@Runnable
                }

                val outFile = File(dir, "${file.nameWithoutExtension}.png")
                val result = maetDecoder.decodeSpi(file.absolutePath, outFile.absolutePath)

                runOnUiThread {
                    if (fileToConvert == null) {
                        statusText.text = getString(R.string.main_status_conversion_saved, result, outFile.absolutePath)
                        btnConvert.isEnabled = selectedFile != null
                        btnBatchConvert.isEnabled = true
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    if (fileToConvert == null) {
                        statusText.text = getString(R.string.main_error_exception, e.message)
                        btnConvert.isEnabled = selectedFile != null
                        btnBatchConvert.isEnabled = true
                    }
                }
            }
        }

        if (fileToConvert == null) {
            Thread(task).start()
        } else {
            task.run()
        }
    }

    private fun startBatchConversion() {
        val files = loadFiles()
        if (files.isEmpty()) return

        btnConvert.isEnabled = false
        btnBatchConvert.isEnabled = false
        statusText.text = resources.getQuantityString(R.plurals.main_status_batch_starting, files.size, files.size)

        Thread {
            var count = 0
            val startTime = System.currentTimeMillis()

            for (file in files) {
                count++
                val currentCount = count
                runOnUiThread {
                    statusText.text = getString(R.string.main_status_batch_progress, currentCount, files.size, file.name)
                }
                startConversion(file)
            }

            val duration = (System.currentTimeMillis() - startTime) / 1000
            runOnUiThread {
                statusText.text = resources.getQuantityString(R.plurals.main_status_batch_complete, count, count, duration)
                btnConvert.isEnabled = selectedFile != null
                btnBatchConvert.isEnabled = true
                Toast.makeText(this, getString(R.string.main_batch_conversion_finished), Toast.LENGTH_SHORT).show()
            }
        }.start()
    }

    private fun checkStoragePermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            val write = OneUiAppearance.checkPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
            val read = OneUiAppearance.checkPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE)
            write == PackageManager.PERMISSION_GRANTED && read == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun requestStoragePermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
                intent.addCategory("android.intent.category.DEFAULT")
                intent.data = Uri.parse("package:$packageName")
                startActivity(intent)
                Toast.makeText(this, getString(R.string.main_storage_permission_message), Toast.LENGTH_LONG).show()
            } catch (e: Exception) {
                val intent = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                startActivity(intent)
            }
        } else {
            OneUiAppearance.requestPermissions(
                activity,
                arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE),
                100
            )
        }
    }

    private fun loadFiles(): List<File> {
        val dirs = mutableListOf<File>()

        if (customFolder != null) {
            dirs.add(customFolder!!)
        } else {
            dirs.addAll(listOf(
                File("/system/media"),
                File("/system/omc/VZW/res/media"),
                File("/odm/omc/VZW/res/media"),
                File("/product/omc/VZW/res/media")
            ))
        }

        val files = mutableListOf<File>()
        for (dir in dirs) {
            if (dir.exists() && dir.isDirectory) {
                dir.listFiles { _, name -> name.lowercase().endsWith(".spi") }?.let {
                    files.addAll(it)
                }
            }
        }
        return files.sortedBy { it.name }
    }

    private fun getPathFromUri(uri: Uri): String? {
        if (uri.scheme == "content" && uri.pathSegments.firstOrNull() == "tree") {
            val treeId = DocumentsContract.getTreeDocumentId(uri)
            val split = treeId.split(":")
            if (split.size < 2) return null
            val type = split[0]
            val path = split[1]
            return if ("primary".equals(type, ignoreCase = true)) {
                Environment.getExternalStorageDirectory().toString() + "/" + path
            } else {
                "/storage/$type/$path"
            }
        }
        return null
    }

    private fun Float.spToPx(): Float = this * resources.displayMetrics.scaledDensity
}
