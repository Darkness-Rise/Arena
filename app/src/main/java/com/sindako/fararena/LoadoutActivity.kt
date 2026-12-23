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

class LoadoutActivity : Activity() {

    private var showingWeapons: Boolean = true
    private lateinit var tabWeaponsBtn: Button
    private lateinit var tabSkinsBtn: Button
    private lateinit var currentSummary: TextView
    private lateinit var itemsContainer: LinearLayout

    // Rastrea Bitmaps de vista previa para reciclarlos y evitar fugas en API 19
    private val previewBitmaps: ArrayList<Bitmap> = ArrayList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContentView(R.layout.activity_loadout)

        tabWeaponsBtn = findViewById(R.id.btn_tab_weapons)
        tabSkinsBtn = findViewById(R.id.btn_tab_skins)
        currentSummary = findViewById(R.id.tv_loadout_current)
        itemsContainer = findViewById(R.id.layout_loadout_items)

        tabWeaponsBtn.setOnClickListener {
            showingWeapons = true
            renderTab()
        }
        tabSkinsBtn.setOnClickListener {
            showingWeapons = false
            renderTab()
        }
        findViewById<Button>(R.id.btn_loadout_back).setOnClickListener {
            finish()
        }

        renderTab()
        applyImmersiveFullscreen()
    }

    private fun renderTab() {
        itemsContainer.removeAllViews()
        recyclePreviewBitmaps()

        val snapshot = LoadoutPrefs.loadSnapshot(this)
        val selectedWeaponIdx = snapshot.weaponIndex
        val selectedSecondaryIdx = snapshot.secondaryIndex
        val selectedPresetSkin = snapshot.presetSkinIndex
        val customSkinPath = snapshot.resolveCustomSkinPath(this)
        val armLabel = if (snapshot.armModel == LoadoutPrefs.ARM_MODEL_SLIM) "SLIM 3px" else "CLASSIC 4px"
        val skinLabel = SkinRepository.getSkinLabel(this)
        val secondaryLabel = LoadoutPrefs.SECONDARY_WEAPON_NAMES[selectedSecondaryIdx]

        if (showingWeapons) {
            tabWeaponsBtn.setBackgroundColor(COLOR_ACCENT)
            tabWeaponsBtn.setTextColor(Color.WHITE)
            tabSkinsBtn.setBackgroundColor(COLOR_SURFACE)
            tabSkinsBtn.setTextColor(COLOR_MUTED)
        } else {
            tabWeaponsBtn.setBackgroundColor(COLOR_SURFACE)
            tabWeaponsBtn.setTextColor(COLOR_MUTED)
            tabSkinsBtn.setBackgroundColor(COLOR_ACCENT)
            tabSkinsBtn.setTextColor(Color.WHITE)
        }

        currentSummary.text =
            "Principal: ${GamePrefs.WEAPON_NAMES[selectedWeaponIdx]}  ·  Secundaria: $secondaryLabel  ·  Skin: $skinLabel ($armLabel)"

        if (showingWeapons) {
            addWeaponPreviewCard(selectedWeaponIdx, selectedSecondaryIdx)
            addSectionHeader("Arma principal activa")
            for (i in LoadoutPrefs.PRIMARY_WEAPON_IDS.indices) {
                val id = LoadoutPrefs.PRIMARY_WEAPON_IDS[i]
                addSelectableCard(
                    title = GamePrefs.WEAPON_NAMES[i],
                    subtitle = GamePrefs.WEAPON_STATS[i],
                    selected = snapshot.weaponId == id,
                    previewBitmap = null,
                    onDelete = null
                ) {
                    LoadoutPrefs.setWeaponId(this, id)
                    renderTab()
                }
            }

            addSectionHeader("Arma secundaria (opcional)")
            for (i in LoadoutPrefs.SECONDARY_WEAPON_IDS.indices) {
                val secId = LoadoutPrefs.SECONDARY_WEAPON_IDS[i]
                addSelectableCard(
                    title = LoadoutPrefs.SECONDARY_WEAPON_NAMES[i],
                    subtitle = LoadoutPrefs.SECONDARY_WEAPON_STATS[i],
                    selected = snapshot.secondaryWeaponId == secId,
                    previewBitmap = null,
                    onDelete = null
                ) {
                    LoadoutPrefs.setSecondaryWeaponId(this, secId)
                    renderTab()
                }
            }
        } else {
            addSkinToolsBar(snapshot)

            val customSkins = SkinRepository.listSavedSkins(this)
            if (customSkins.isNotEmpty()) {
                addSectionHeader("Skins PNG importadas (files/skins/)")
                for (skin in customSkins) {
                    val isSelected = snapshot.isCustomSkin &&
                        (snapshot.skinId == skin.file.name || customSkinPath == skin.path)
                    val preview = SkinRepository.createHeadPreviewBitmap(skin.path, selectedPresetSkin, 72)
                    previewBitmaps.add(preview)
                    val shortHash = LoadoutPrefs.shortHash(SkinRepository.computeFileSha256Hex(skin.file))
                    val hashLabel = if (shortHash.isNotEmpty()) " · SHA $shortHash" else ""
                    addSelectableCard(
                        title = skin.displayName,
                        subtitle = "${skin.width}x${skin.height} px$hashLabel",
                        selected = isSelected,
                        previewBitmap = preview,
                        onDelete = {
                            val wasSelected = snapshot.skinId == skin.file.name
                            SkinRepository.deleteSavedSkin(this, skin.path)
                            if (wasSelected) {
                                LoadoutPrefs.selectPresetSkin(this, 0)
                            }
                            renderTab()
                        }
                    ) {
                        val fullHash = SkinRepository.computeFileSha256Hex(skin.file)
                        LoadoutPrefs.selectCustomSkin(this, skin.file, fullHash)
                        renderTab()
                    }
                }
            }

            addSectionHeader("Skins predefinidas (PRESET · 64x64)")
            for (i in GamePrefs.SKIN_NAMES.indices) {
                val isSelected = !snapshot.isCustomSkin && i == selectedPresetSkin
                val preview = SkinRepository.createHeadPreviewBitmap(null, i, 72)
                previewBitmaps.add(preview)
                addSelectableCard(
                    title = GamePrefs.SKIN_NAMES[i],
                    subtitle = "${GamePrefs.SKIN_DESCS[i]} · Base 64x64",
                    selected = isSelected,
                    previewBitmap = preview,
                    onDelete = null
                ) {
                    LoadoutPrefs.selectPresetSkin(this, i)
                    renderTab()
                }
            }
        }
    }

    private fun addWeaponPreviewCard(primaryIdx: Int, secondaryIdx: Int) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(18, 19, 26))
            val padH = dpToPx(14f)
            val padV = dpToPx(12f)
            setPadding(padH, padV, padH, padV)
        }

        val header = TextView(this).apply {
            text = "Vista previa: ${GamePrefs.WEAPON_NAMES[primaryIdx]}  +  ${LoadoutPrefs.SECONDARY_WEAPON_NAMES[secondaryIdx]}"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        }
        card.addView(header)

        // Indicadores ligeros de daño y cadencia (sin bitmaps pesados para API 19)
        val dmgPct = (GamePrefs.WEAPON_DAMAGES[primaryIdx] / 50f).coerceIn(0.15f, 1f)
        val fireRatePct = (0.13f / GamePrefs.WEAPON_COOLDOWNS[primaryIdx]).coerceIn(0.2f, 1f)

        addStatBar(card, "Daño (${GamePrefs.WEAPON_DAMAGES[primaryIdx]})", dmgPct, Color.rgb(228, 92, 82))
        addStatBar(card, "Cadencia", fireRatePct, Color.rgb(92, 168, 240))

        itemsContainer.addView(
            card,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dpToPx(10f) }
        )
    }

    private fun addStatBar(parent: LinearLayout, label: String, ratio: Float, barColor: Int) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val tv = TextView(this).apply {
            text = label
            setTextColor(Color.rgb(168, 178, 198))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        }
        row.addView(tv, LinearLayout.LayoutParams(dpToPx(92f), LinearLayout.LayoutParams.WRAP_CONTENT))

        val track = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.rgb(38, 40, 48))
        }
        val fill = View(this).apply { setBackgroundColor(barColor) }
        val rest = View(this)
        track.addView(fill, LinearLayout.LayoutParams(0, dpToPx(6f), ratio))
        track.addView(rest, LinearLayout.LayoutParams(0, dpToPx(6f), (1f - ratio).coerceAtLeast(0.01f)))
        row.addView(track, LinearLayout.LayoutParams(0, dpToPx(6f), 1f))

        parent.addView(
            row,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dpToPx(6f) }
        )
    }

    private fun addSkinToolsBar(snapshot: LoadoutPrefs.LoadoutSnapshot) {
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(18, 19, 24))
            val padH = dpToPx(12f)
            val padV = dpToPx(10f)
            setPadding(padH, padV, padH, padV)
        }

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val importBtn = Button(this).apply {
            text = "Subir skin (64x64 / 128x128)"
            isAllCaps = false
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setBackgroundColor(COLOR_ACCENT)
            val padH = dpToPx(12f)
            val padV = dpToPx(8f)
            setPadding(padH, padV, padH, padV)
            setOnClickListener { openSkinPicker() }
        }
        row.addView(importBtn)

        val isClassic = snapshot.armModel == LoadoutPrefs.ARM_MODEL_CLASSIC
        val classicBtn = Button(this).apply {
            text = "CLASSIC (4px)"
            isAllCaps = false
            setTextColor(if (isClassic) Color.WHITE else COLOR_MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setBackgroundColor(if (isClassic) Color.rgb(44, 96, 68) else COLOR_SURFACE)
            val padH = dpToPx(10f)
            val padV = dpToPx(8f)
            setPadding(padH, padV, padH, padV)
            setOnClickListener {
                LoadoutPrefs.setArmModel(this@LoadoutActivity, LoadoutPrefs.ARM_MODEL_CLASSIC)
                renderTab()
            }
        }
        row.addView(
            classicBtn,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = dpToPx(10f) }
        )

        val isSlim = snapshot.armModel == LoadoutPrefs.ARM_MODEL_SLIM
        val slimBtn = Button(this).apply {
            text = "SLIM (3px)"
            isAllCaps = false
            setTextColor(if (isSlim) Color.WHITE else COLOR_MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setBackgroundColor(if (isSlim) Color.rgb(44, 96, 68) else COLOR_SURFACE)
            val padH = dpToPx(10f)
            val padV = dpToPx(8f)
            setPadding(padH, padV, padH, padV)
            setOnClickListener {
                LoadoutPrefs.setArmModel(this@LoadoutActivity, LoadoutPrefs.ARM_MODEL_SLIM)
                renderTab()
            }
        }
        row.addView(
            slimBtn,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = dpToPx(6f) }
        )

        wrapper.addView(row)

        val overlayCheck = CheckBox(this).apply {
            text = "Capa overlay (casco / chaqueta) — desactivar para más FPS en API 19"
            isChecked = snapshot.overlayEnabled
            setTextColor(Color.rgb(208, 214, 228))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setOnCheckedChangeListener { _, isChecked ->
                LoadoutPrefs.setOverlayEnabled(this@LoadoutActivity, isChecked)
            }
        }
        wrapper.addView(
            overlayCheck,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dpToPx(6f) }
        )

        itemsContainer.addView(
            wrapper,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dpToPx(10f) }
        )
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
                LoadoutPrefs.selectCustomSkin(this, result.skin.file, sha256)
                Toast.makeText(
                    this,
                    "Skin importada (${result.skin.width}x${result.skin.height}): ${result.skin.displayName}",
                    Toast.LENGTH_SHORT
                ).show()
                showingWeapons = false
                renderTab()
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

    private fun addSelectableCard(
        title: String,
        subtitle: String,
        selected: Boolean,
        previewBitmap: Bitmap?,
        onDelete: (() -> Unit)?,
        onSelect: () -> Unit
    ) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(if (selected) Color.rgb(30, 30, 68) else COLOR_SURFACE)
            val padH = dpToPx(14f)
            val padV = dpToPx(10f)
            setPadding(padH, padV, padH, padV)
            setOnClickListener { onSelect() }
        }

        if (previewBitmap != null) {
            val iv = ImageView(this).apply {
                setImageBitmap(previewBitmap)
                scaleType = ImageView.ScaleType.FIT_CENTER
                setBackgroundColor(Color.rgb(12, 12, 14))
            }
            val size = dpToPx(40f)
            row.addView(
                iv,
                LinearLayout.LayoutParams(size, size).apply {
                    rightMargin = dpToPx(12f)
                }
            )
        }

        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val titleTv = TextView(this).apply {
            text = title
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        }
        val subTv = TextView(this).apply {
            text = subtitle
            setTextColor(Color.rgb(168, 178, 198))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        }
        textCol.addView(titleTv)
        textCol.addView(subTv)

        row.addView(
            textCol,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )

        val badge = TextView(this).apply {
            text = if (selected) "EQUIPADO" else "ELEGIR"
            setTextColor(if (selected) Color.rgb(122, 232, 148) else Color.rgb(200, 208, 224))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        }
        row.addView(badge)

        if (onDelete != null) {
            val delBtn = Button(this).apply {
                text = "X"
                isAllCaps = false
                setTextColor(Color.rgb(255, 130, 120))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setBackgroundColor(Color.rgb(42, 24, 24))
                val padH = dpToPx(10f)
                val padV = dpToPx(4f)
                setPadding(padH, padV, padH, padV)
                setOnClickListener { onDelete() }
            }
            row.addView(
                delBtn,
                LinearLayout.LayoutParams(
                    dpToPx(34f),
                    dpToPx(30f)
                ).apply { leftMargin = dpToPx(10f) }
            )
        }

        itemsContainer.addView(
            row,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dpToPx(8f)
            }
        )
    }

    private fun recyclePreviewBitmaps() {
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
    }

    override fun onDestroy() {
        if (::itemsContainer.isInitialized) {
            itemsContainer.removeAllViews()
        }
        recyclePreviewBitmaps()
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
        const val REQ_PICK_SKIN_PNG: Int = 2041
        val COLOR_ACCENT: Int = Color.rgb(45, 43, 140)
        val COLOR_SURFACE: Int = Color.rgb(26, 27, 24)
        val COLOR_MUTED: Int = Color.rgb(208, 214, 228)
    }
}
