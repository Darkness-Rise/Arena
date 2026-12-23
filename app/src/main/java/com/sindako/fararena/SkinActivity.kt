package com.sindako.fararena

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/**
 * Pantalla independiente de Skins y Personaje (`SkinPrefs` -> `far_arena_skin`).
 *
 * Compatible con Android 4.4.2 (API 19): importa PNG `64x64`/`128x128`, alterna `CLASSIC`/`SLIM`,
 * habilita/deshabilita capa `overlay` y muestra vista previa del rig Minecraft reciclando bitmaps.
 */
class SkinActivity : Activity() {

    private lateinit var currentSummary: TextView
    private lateinit var previewImage: ImageView
    private lateinit var previewMeta: TextView
    private lateinit var armClassicBtn: Button
    private lateinit var armSlimBtn: Button
    private lateinit var overlayCheck: CheckBox
    private lateinit var itemsContainer: LinearLayout

    private val previewBitmaps: ArrayList<Bitmap> = ArrayList()
    private var rigPreviewBitmap: Bitmap? = null
    private var bindingOverlay: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContentView(R.layout.activity_skin)

        currentSummary = findViewById(R.id.tv_skin_current)
        previewImage = findViewById(R.id.iv_skin_rig_preview)
        previewMeta = findViewById(R.id.tv_skin_preview_meta)
        armClassicBtn = findViewById(R.id.btn_arm_classic)
        armSlimBtn = findViewById(R.id.btn_arm_slim)
        overlayCheck = findViewById(R.id.cb_skin_screen_overlay)
        itemsContainer = findViewById(R.id.layout_skin_items)

        findViewById<Button>(R.id.btn_skin_import).setOnClickListener {
            openSkinPicker()
        }
        findViewById<Button>(R.id.btn_skin_back).setOnClickListener {
            finish()
        }

        armClassicBtn.setOnClickListener {
            SkinPrefs.setArmModel(this, SkinPrefs.ARM_MODEL_CLASSIC)
            renderScreen()
        }
        armSlimBtn.setOnClickListener {
            SkinPrefs.setArmModel(this, SkinPrefs.ARM_MODEL_SLIM)
            renderScreen()
        }
        overlayCheck.setOnCheckedChangeListener { _, isChecked ->
            if (bindingOverlay) return@setOnCheckedChangeListener
            SkinPrefs.setOverlayEnabled(this, isChecked)
            SettingsPrefs.setOverlayEnabled(this, isChecked)
            renderScreen()
        }

        renderScreen()
        applyImmersiveFullscreen()
    }

    private fun renderScreen() {
        itemsContainer.removeAllViews()
        recycleListPreviewBitmaps()

        val snap = SkinPrefs.loadSnapshot(this)
        val selectedPreset = snap.presetSkinIndex
        val customPath = snap.resolveCustomSkinPath(this)
        val isSlim = snap.armModel == SkinPrefs.ARM_MODEL_SLIM
        val armLabel = if (isSlim) "SLIM 3px" else "CLASSIC 4px"
        val skinLabel = SkinRepository.getSkinLabel(this)
        val overlayLabel = if (snap.overlayEnabled) "Overlay ON" else "Overlay OFF"

        currentSummary.text = "Activa: $skinLabel  ·  Brazos: $armLabel  ·  $overlayLabel"

        val dims = if (customPath.isNotEmpty()) SkinRepository.readPngDimensions(customPath) else null
        val dimText = if (dims != null) "${dims[0]}x${dims[1]} px" else "64x64 px"
        val shortHash = SkinPrefs.shortHash(snap.customSkinHash)
        previewMeta.text = if (shortHash.isNotEmpty()) {
            "$skinLabel\n$dimText · SHA $shortHash"
        } else {
            "$skinLabel\n$dimText · $armLabel"
        }

        armClassicBtn.setBackgroundColor(if (!isSlim) COLOR_ARM_ACTIVE else COLOR_SURFACE)
        armClassicBtn.setTextColor(if (!isSlim) Color.WHITE else COLOR_MUTED)
        armSlimBtn.setBackgroundColor(if (isSlim) COLOR_ARM_ACTIVE else COLOR_SURFACE)
        armSlimBtn.setTextColor(if (isSlim) Color.WHITE else COLOR_MUTED)

        bindingOverlay = true
        overlayCheck.isChecked = snap.overlayEnabled
        bindingOverlay = false

        // Actualizar vista previa completa del rig Minecraft reciclando el bitmap previo
        val nextRig = SkinRepository.createRigPreviewBitmap(
            customSkinPath = if (customPath.isNotEmpty()) customPath else null,
            fallbackSkinId = selectedPreset,
            slimArms = isSlim,
            overlayEnabled = snap.overlayEnabled,
            pixelScale = 8
        )
        previewImage.setImageBitmap(nextRig)
        rigPreviewBitmap?.let { old ->
            if (!old.isRecycled && old !== nextRig) {
                old.recycle()
            }
        }
        rigPreviewBitmap = nextRig

        // Skins personalizadas importadas
        val customSkins = SkinRepository.listSavedSkins(this)
        if (customSkins.isNotEmpty()) {
            addSectionHeader("Skins PNG importadas (files/skins/)")
            for (skin in customSkins) {
                val isSelected = snap.isCustomSkin &&
                    (snap.skinId == skin.file.name || customPath == skin.path)
                val headBmp = SkinRepository.createHeadPreviewBitmap(skin.path, selectedPreset, 68)
                previewBitmaps.add(headBmp)
                val skinHash = SkinPrefs.shortHash(SkinRepository.computeFileSha256Hex(skin.file))
                val hashPart = if (skinHash.isNotEmpty()) " · SHA $skinHash" else ""
                addSkinCard(
                    title = skin.displayName,
                    subtitle = "${skin.width}x${skin.height} px$hashPart",
                    selected = isSelected,
                    previewBitmap = headBmp,
                    onDelete = {
                        val wasSelected = snap.skinId == skin.file.name || customPath == skin.path
                        SkinRepository.deleteSavedSkin(this, skin.path)
                        if (wasSelected) {
                            SkinPrefs.selectPresetSkin(this, 0)
                        }
                        renderScreen()
                    }
                ) {
                    val fullHash = SkinRepository.computeFileSha256Hex(skin.file)
                    SkinPrefs.selectCustomSkin(this, skin.file, fullHash)
                    renderScreen()
                }
            }
        }

        // Skins predefinidas (PRESET · 64x64)
        addSectionHeader("Skins predefinidas (PRESET · 64x64)")
        for (i in GamePrefs.SKIN_NAMES.indices) {
            val isSelected = !snap.isCustomSkin && i == selectedPreset
            val headBmp = SkinRepository.createHeadPreviewBitmap(null, i, 68)
            previewBitmaps.add(headBmp)
            addSkinCard(
                title = GamePrefs.SKIN_NAMES[i],
                subtitle = "${GamePrefs.SKIN_DESCS[i]} · Base 64x64",
                selected = isSelected,
                previewBitmap = headBmp,
                onDelete = null
            ) {
                SkinPrefs.selectPresetSkin(this, i)
                renderScreen()
            }
        }
    }

    private fun addSectionHeader(label: String) {
        val tv = TextView(this).apply {
            text = label
            setTextColor(Color.rgb(156, 168, 194))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            val padV = dpToPx(4f)
            setPadding(0, padV, 0, padV)
        }
        itemsContainer.addView(tv)
    }

    private fun addSkinCard(
        title: String,
        subtitle: String,
        selected: Boolean,
        previewBitmap: Bitmap,
        onDelete: (() -> Unit)?,
        onSelect: () -> Unit
    ) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(if (selected) Color.rgb(30, 30, 68) else COLOR_SURFACE)
            val padH = dpToPx(12f)
            val padV = dpToPx(9f)
            setPadding(padH, padV, padH, padV)
            setOnClickListener { onSelect() }
        }

        val iv = ImageView(this).apply {
            setImageBitmap(previewBitmap)
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.rgb(12, 12, 14))
        }
        val size = dpToPx(38f)
        row.addView(
            iv,
            LinearLayout.LayoutParams(size, size).apply { rightMargin = dpToPx(10f) }
        )

        val textCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        textCol.addView(
            TextView(this).apply {
                text = title
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            }
        )
        textCol.addView(
            TextView(this).apply {
                text = subtitle
                setTextColor(Color.rgb(168, 178, 198))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            }
        )
        row.addView(textCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val badge = TextView(this).apply {
            text = if (selected) "ACTIVA" else "ELEGIR"
            setTextColor(if (selected) Color.rgb(122, 232, 148) else Color.rgb(200, 208, 224))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        }
        row.addView(badge)

        if (onDelete != null) {
            val delBtn = Button(this).apply {
                text = "X"
                isAllCaps = false
                setTextColor(Color.rgb(255, 130, 120))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                setBackgroundColor(Color.rgb(42, 24, 24))
                val padH = dpToPx(8f)
                val padV = dpToPx(4f)
                setPadding(padH, padV, padH, padV)
                setOnClickListener { onDelete() }
            }
            row.addView(
                delBtn,
                LinearLayout.LayoutParams(dpToPx(32f), dpToPx(28f)).apply { leftMargin = dpToPx(8f) }
            )
        }

        itemsContainer.addView(
            row,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dpToPx(8f) }
        )
    }

    private fun openSkinPicker() {
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "image/png"
            addCategory(Intent.CATEGORY_OPENABLE)
        }
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(
                Intent.createChooser(intent, "Selecciona una skin PNG (64x64 o 128x128)"),
                REQ_PICK_SKIN_PNG
            )
        } catch (_: Exception) {
            Toast.makeText(
                this,
                "No se encontró un selector de archivos en el dispositivo.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_PICK_SKIN_PNG || resultCode != RESULT_OK) return
        val uri: Uri = data?.data ?: return
        val displayName = queryDisplayName(uri)

        when (val result = SkinRepository.importSkinFromUri(this, uri, displayName)) {
            is SkinRepository.ImportResult.Success -> {
                val sha256 = SkinRepository.computeFileSha256Hex(result.skin.file)
                SkinPrefs.selectCustomSkin(this, result.skin.file, sha256)
                Toast.makeText(
                    this,
                    "Skin importada (${result.skin.width}x${result.skin.height}): ${result.skin.displayName}",
                    Toast.LENGTH_SHORT
                ).show()
                renderScreen()
            }
            is SkinRepository.ImportResult.Error -> {
                Toast.makeText(this, result.message, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        return try {
            val cursor = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            cursor?.use {
                if (it.moveToFirst()) {
                    val idx = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) return it.getString(idx)
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun recycleListPreviewBitmaps() {
        for (i in 0 until previewBitmaps.size) {
            val bmp = previewBitmaps[i]
            if (!bmp.isRecycled) {
                bmp.recycle()
            }
        }
        previewBitmaps.clear()
    }

    private fun dpToPx(dp: Float): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dp,
            resources.displayMetrics
        ).toInt()
    }

    override fun onResume() {
        super.onResume()
        applyImmersiveFullscreen()
        renderScreen()
    }

    override fun onDestroy() {
        if (::previewImage.isInitialized) {
            previewImage.setImageDrawable(null)
        }
        if (::itemsContainer.isInitialized) {
            itemsContainer.removeAllViews()
        }
        rigPreviewBitmap?.let {
            if (!it.isRecycled) it.recycle()
        }
        rigPreviewBitmap = null
        recycleListPreviewBitmaps()
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    private fun applyImmersiveFullscreen() {
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            )
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            applyImmersiveFullscreen()
        }
    }

    private companion object {
        const val REQ_PICK_SKIN_PNG: Int = 2042
        val COLOR_SURFACE: Int = Color.rgb(26, 27, 24)
        val COLOR_MUTED: Int = Color.rgb(208, 214, 228)
        val COLOR_ARM_ACTIVE: Int = Color.rgb(44, 96, 68)
    }
}
