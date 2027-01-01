package com.sindako.fararena

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/**
 * Pantalla rediseñada de Skin / Personaje y Habilidades independientes estilo Free Fire.
 *
 * Compatible con Android 4.4.2 (API 19):
 * - Header con `Importar PNG (64/128)`, `← Volver` y pestañas `Skins` / `Habilidades`.
 * - Panel izquierdo con previsualizador 3D real (`MenuCharacterPreviewView`) sin arma,
 *   selector `CLASSIC 4px` / `SLIM 3px`, toggle `Capa overlay (API 19)` y tira fija de 3 slots.
 * - Persistencia independiente: `activeSkinId`, `passiveSkillIds[2]` y `activeSemiSkillId`.
 * - Cero asignaciones en `onDrawFrame`; literales ARGB `0x...` con `.toInt()`.
 */
class SkinActivity : Activity() {

    private lateinit var tabSkinsBtn: Button
    private lateinit var tabSkillsBtn: Button
    private lateinit var currentSummary: TextView
    private lateinit var characterPreview: MenuCharacterPreviewView
    private lateinit var previewMeta: TextView
    private lateinit var armClassicBtn: Button
    private lateinit var armSlimBtn: Button
    private lateinit var overlayCheck: CheckBox

    // Tira inferior fija de 3 slots de habilidad (visible en ambas pestañas)
    private lateinit var slotP1Box: LinearLayout
    private lateinit var slotP2Box: LinearLayout
    private lateinit var slotActBox: LinearLayout
    private lateinit var slotP1Tag: TextView
    private lateinit var slotP2Tag: TextView
    private lateinit var slotActTag: TextView
    private lateinit var slotP1Name: TextView
    private lateinit var slotP2Name: TextView
    private lateinit var slotActName: TextView

    // Contenedores de pestañas
    private lateinit var skinsScroll: ScrollView
    private lateinit var skinItemsContainer: LinearLayout
    private lateinit var skillsTabRoot: LinearLayout
    private lateinit var branchFiltersContainer: LinearLayout
    private lateinit var weaponFiltersScroll: HorizontalScrollView
    private lateinit var weaponFiltersContainer: LinearLayout
    private lateinit var skillTargetHint: TextView
    private lateinit var skillItemsContainer: LinearLayout

    private val previewBitmaps: ArrayList<Bitmap> = ArrayList()
    private val builtInHeadCache: Array<Bitmap?> = Array(GamePrefs.SKIN_NAMES.size) { null }
    private val passiveIdsScratch: IntArray = IntArray(2)
    private var activeTab: Int = TAB_SKINS
    private var activeCategory: SkillCatalog.SkillCategory = SkillCatalog.SkillCategory.ALL
    private var activeWeaponFilter: SkillCatalog.SkillWeaponFilter = SkillCatalog.SkillWeaponFilter.NONE
    private var targetPassiveSlot: Int = 0
    private var bindingOverlay: Boolean = false
    private var isPreviewResumed: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        SkinRepository.ensureInitialized(this)
        SoundManager.acquire(this)
        setContentView(R.layout.activity_skin)

        tabSkinsBtn = findViewById(R.id.btn_tab_skins)
        tabSkillsBtn = findViewById(R.id.btn_tab_skills)
        currentSummary = findViewById(R.id.tv_skin_current)
        characterPreview = findViewById(R.id.skin_character_preview)
        previewMeta = findViewById(R.id.tv_skin_preview_meta)
        armClassicBtn = findViewById(R.id.btn_arm_classic)
        armSlimBtn = findViewById(R.id.btn_arm_slim)
        overlayCheck = findViewById(R.id.cb_skin_screen_overlay)

        slotP1Box = findViewById(R.id.layout_skill_slot_p1)
        slotP2Box = findViewById(R.id.layout_skill_slot_p2)
        slotActBox = findViewById(R.id.layout_skill_slot_act)
        slotP1Tag = findViewById(R.id.tv_slot_p1_tag)
        slotP2Tag = findViewById(R.id.tv_slot_p2_tag)
        slotActTag = findViewById(R.id.tv_slot_act_tag)
        slotP1Name = findViewById(R.id.tv_slot_p1_name)
        slotP2Name = findViewById(R.id.tv_slot_p2_name)
        slotActName = findViewById(R.id.tv_slot_act_name)

        skinsScroll = findViewById(R.id.sv_skins_tab)
        skinItemsContainer = findViewById(R.id.layout_skin_items)
        skillsTabRoot = findViewById(R.id.layout_skills_tab)
        branchFiltersContainer = findViewById(R.id.layout_skill_branch_filters)
        weaponFiltersScroll = findViewById(R.id.hsv_skill_weapon_filters)
        weaponFiltersContainer = findViewById(R.id.layout_skill_weapon_filters)
        skillTargetHint = findViewById(R.id.tv_skill_target_hint)
        skillItemsContainer = findViewById(R.id.layout_skill_items)

        findViewById<Button>(R.id.btn_skin_import).setOnClickListener {
            SoundManager.playUiClick()
            openSkinPicker()
        }
        findViewById<Button>(R.id.btn_skin_back).setOnClickListener {
            SoundManager.playUiClick()
            finish()
        }

        tabSkinsBtn.setOnClickListener {
            SoundManager.playUiClick()
            if (activeTab != TAB_SKINS) {
                activeTab = TAB_SKINS
                renderScreen()
            }
        }
        tabSkillsBtn.setOnClickListener {
            SoundManager.playUiClick()
            if (activeTab != TAB_SKINS) {
                return@setOnClickListener
            }
            activeTab = TAB_SKILLS
            renderScreen()
        }

        armClassicBtn.setOnClickListener {
            SoundManager.playUiClick()
            SkinPrefs.setArmModel(this, SkinPrefs.ARM_MODEL_CLASSIC)
            renderScreen()
        }
        armSlimBtn.setOnClickListener {
            SoundManager.playUiClick()
            SkinPrefs.setArmModel(this, SkinPrefs.ARM_MODEL_SLIM)
            renderScreen()
        }
        overlayCheck.setOnCheckedChangeListener { _, isChecked ->
            if (bindingOverlay) return@setOnCheckedChangeListener
            SoundManager.playUiClick()
            SkinPrefs.setOverlayEnabled(this, isChecked)
            SettingsPrefs.setOverlayEnabled(this, isChecked)
            renderScreen()
        }

        // Slots inferiores interactivos (visible en ambas pestañas)
        slotP1Box.setOnClickListener {
            SoundManager.playUiClick()
            targetPassiveSlot = 0
            activeTab = TAB_SKILLS
            renderScreen()
        }
        slotP2Box.setOnClickListener {
            SoundManager.playUiClick()
            targetPassiveSlot = 1
            activeTab = TAB_SKILLS
            renderScreen()
        }
        slotActBox.setOnClickListener {
            SoundManager.playUiClick()
            activeTab = TAB_SKILLS
            renderScreen()
        }

        applyImmersiveFullscreen()
    }

    private fun renderScreen() {
        val snap = SkinPrefs.loadSnapshot(this)
        val selectedPreset = snap.presetSkinIndex
        val customPath = snap.resolveCustomSkinPath(this)
        val isSlim = snap.armModel == SkinPrefs.ARM_MODEL_SLIM
        val armLabel = if (isSlim) "SLIM 3px" else "CLASSIC 4px"
        val skinLabel = SkinRepository.getSkinLabel(this)
        val overlayLabel = if (snap.overlayEnabled) "Overlay ON" else "Overlay OFF"
        snap.writePassiveSkillIds(passiveIdsScratch)

        val p0Name = SkillCatalog.shortNameForId(passiveIdsScratch[0])
        val p1Name = SkillCatalog.shortNameForId(passiveIdsScratch[1])
        val actName = SkillCatalog.shortNameForId(snap.activeSemiSkillId)
        currentSummary.text = "Skin: $skinLabel · $armLabel · $overlayLabel  |  $p0Name · $p1Name · $actName"

        val dims = if (customPath.isNotEmpty()) SkinRepository.readPngDimensions(customPath) else null
        val dimText = when {
            dims != null -> "${dims[0]}×${dims[1]}"
            !snap.isCustomSkin -> SkinRepository.getBuiltInResolutionLabel(selectedPreset)
            else -> "64×64"
        }
        val shortHash = SkinPrefs.shortHash(snap.customSkinHash)
        previewMeta.text = if (shortHash.isNotEmpty()) {
            "$skinLabel · $dimText · ${shortHash.take(8)}"
        } else {
            "$skinLabel · $dimText · Arrastra para rotar"
        }

        // Actualizar previsualizador 3D real SIN arma equipada
        val useLinear = GamePrefs.isLinearSkinFilter(this)
        characterPreview.updateConfig(
            customSkinPath = if (snap.isCustomSkin) customPath else "",
            fallbackSkinId = selectedPreset,
            armModelCode = snap.armModelCode,
            overlayEnabled = snap.overlayEnabled,
            weaponId = WeaponCatalog.DEFAULT_PRIMARY_ID,
            useLinearFiltering = useLinear,
            showWeapon = false
        )

        // Estado de controles del panel izquierdo
        armClassicBtn.setBackgroundResource(
            if (!isSlim) R.drawable.bg_armory_tab_selected else R.drawable.bg_armory_tab_normal
        )
        armClassicBtn.setTextColor(if (!isSlim) COLOR_TEXT_PRIMARY else COLOR_TEXT_SECONDARY)
        armSlimBtn.setBackgroundResource(
            if (isSlim) R.drawable.bg_armory_tab_selected else R.drawable.bg_armory_tab_normal
        )
        armSlimBtn.setTextColor(if (isSlim) COLOR_TEXT_PRIMARY else COLOR_TEXT_SECONDARY)

        bindingOverlay = true
        overlayCheck.isChecked = snap.overlayEnabled
        bindingOverlay = false

        // Tira inferior de los 3 slots equipados (siempre visible)
        bindBottomSkillStrip(snap)

        // Pestañas superiores
        val isSkinsTab = activeTab == TAB_SKINS
        tabSkinsBtn.setBackgroundResource(
            if (isSkinsTab) R.drawable.bg_armory_tab_selected else R.drawable.bg_armory_tab_normal
        )
        tabSkinsBtn.setTextColor(if (isSkinsTab) COLOR_TEXT_PRIMARY else COLOR_TEXT_SECONDARY)
        tabSkillsBtn.setBackgroundResource(
            if (!isSkinsTab) R.drawable.bg_armory_tab_selected else R.drawable.bg_armory_tab_normal
        )
        tabSkillsBtn.setTextColor(if (!isSkinsTab) COLOR_TEXT_PRIMARY else COLOR_TEXT_SECONDARY)

        if (isSkinsTab) {
            skinsScroll.visibility = View.VISIBLE
            skillsTabRoot.visibility = View.GONE
            renderSkinsCatalog(snap, selectedPreset, customPath)
        } else {
            skinsScroll.visibility = View.GONE
            skillsTabRoot.visibility = View.VISIBLE
            renderSkillsCatalog(snap)
        }
    }

    private fun bindBottomSkillStrip(snap: SkinPrefs.SkinSnapshot) {
        val p0Def = SkillCatalog.findById(snap.passiveSkillId0)
        val p1Def = SkillCatalog.findById(snap.passiveSkillId1)
        val actDef = SkillCatalog.findById(snap.activeSemiSkillId)

        slotP1Tag.text = "S1 · PASIVA"
        slotP1Tag.setTextColor(p0Def?.category?.accentColor ?: COLOR_TEXT_MUTED)
        slotP1Name.text = p0Def?.shortName ?: "Vacío"
        slotP1Box.setBackgroundResource(
            if (activeTab == TAB_SKILLS && targetPassiveSlot == 0) {
                R.drawable.bg_skill_slot_selected
            } else {
                R.drawable.bg_skill_slot
            }
        )

        slotP2Tag.text = "S2 · PASIVA"
        slotP2Tag.setTextColor(p1Def?.category?.accentColor ?: COLOR_TEXT_MUTED)
        slotP2Name.text = p1Def?.shortName ?: "Vacío"
        slotP2Box.setBackgroundResource(
            if (activeTab == TAB_SKILLS && targetPassiveSlot == 1) {
                R.drawable.bg_skill_slot_selected
            } else {
                R.drawable.bg_skill_slot
            }
        )

        slotActTag.text = "S3 · ACTIVA"
        slotActTag.setTextColor(actDef?.category?.accentColor ?: COLOR_TEXT_MUTED)
        slotActName.text = actDef?.shortName ?: "Vacío"
        slotActBox.setBackgroundResource(R.drawable.bg_skill_slot)
    }

    private fun renderSkinsCatalog(
        snap: SkinPrefs.SkinSnapshot,
        selectedPreset: Int,
        customPath: String
    ) {
        skinItemsContainer.removeAllViews()
        recycleListPreviewBitmaps()

        val customSkins = SkinRepository.listSavedSkins(this)
        if (customSkins.isNotEmpty()) {
            addSectionHeader(skinItemsContainer, "SKINS PNG IMPORTADAS (${customSkins.size})")
            for (skin in customSkins) {
                val isSelected = snap.isCustomSkin &&
                    (snap.activeSkinId == skin.file.name || customPath == skin.path)
                val headBmp = SkinRepository.createHeadPreviewBitmap(skin.path, selectedPreset, 72)
                previewBitmaps.add(headBmp)
                val skinHash = SkinPrefs.shortHash(SkinRepository.computeFileSha256Hex(skin.file))
                val subtitle = if (skinHash.isNotEmpty()) "PNG personalizada · SHA ${skinHash.take(10)}" else "PNG personalizada"
                addSkinCard(
                    title = skin.displayName,
                    subtitle = subtitle,
                    resolutionBadge = "${skin.width}×${skin.height}",
                    state = if (isSelected) SKIN_STATE_ACTIVE else SKIN_STATE_SELECT,
                    previewBitmap = headBmp,
                    onDelete = {
                        val wasSelected = snap.activeSkinId == skin.file.name || customPath == skin.path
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

        addSectionHeader(skinItemsContainer, "SKINS INTEGRADAS")
        for (i in GamePrefs.SKIN_NAMES.indices) {
            val isSelected = !snap.isCustomSkin && i == selectedPreset
            val isUnlocked = SkinPrefs.isSkinUnlocked(this, i)
            val cached = builtInHeadCache[i]
            val headBmp = if (cached != null && !cached.isRecycled) {
                cached
            } else {
                SkinRepository.createHeadPreviewBitmap(null, i, 72).also {
                    builtInHeadCache[i] = it
                }
            }
            val resBadge = SkinRepository.getBuiltInResolutionLabel(i)
            val state = when {
                !isUnlocked -> SKIN_STATE_CODE
                isSelected -> SKIN_STATE_ACTIVE
                else -> SKIN_STATE_SELECT
            }
            val desc = if (isUnlocked) {
                GamePrefs.SKIN_DESCS[i]
            } else {
                "${GamePrefs.SKIN_DESCS[i]} · Desbloqueo por código"
            }
            addSkinCard(
                title = GamePrefs.SKIN_NAMES[i],
                subtitle = desc,
                resolutionBadge = resBadge,
                state = state,
                previewBitmap = headBmp,
                onDelete = null
            ) {
                if (SkinPrefs.isSkinUnlocked(this, i)) {
                    SkinPrefs.selectPresetSkin(this, i)
                    renderScreen()
                } else {
                    promptUnlockCodeDialog(i)
                }
            }
        }
    }

    private fun renderSkillsCatalog(snap: SkinPrefs.SkinSnapshot) {
        branchFiltersContainer.removeAllViews()
        weaponFiltersContainer.removeAllViews()
        skillItemsContainer.removeAllViews()

        // Fila superior: 9 ramas oficiales (+ Todas)
        for (category in SkillCatalog.FILTER_CATEGORIES) {
            val selected = category == activeCategory
            val chip = Button(this).apply {
                text = category.label
                isAllCaps = false
                minHeight = 0
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                setTypeface(null, if (selected) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(if (selected) Color.WHITE else COLOR_TEXT_SECONDARY)
                val padH = dpToPx(10f)
                setPadding(padH, 0, padH, 0)
                background = makeChipDrawable(
                    fillColor = if (selected) COLOR_FILTER_ACTIVE_BG else COLOR_FILTER_IDLE_BG,
                    strokeColor = if (selected) category.accentColor else COLOR_BORDER_SUBTLE,
                    radiusDp = 4f
                )
                setOnClickListener {
                    SoundManager.playUiClick()
                    if (activeCategory != category) {
                        activeCategory = category
                        if (category != SkillCatalog.SkillCategory.MAESTRIA_ARMA) {
                            activeWeaponFilter = SkillCatalog.SkillWeaponFilter.NONE
                        }
                        renderSkillsCatalog(SkinPrefs.loadSnapshot(this@SkinActivity))
                    }
                }
            }
            branchFiltersContainer.addView(
                chip,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    dpToPx(28f)
                ).apply { rightMargin = dpToPx(6f) }
            )
        }

        // Fila secundaria: filtro por clase de arma (SOLO cuando MAESTRIA_ARMA está seleccionada)
        val showWeaponFilters = activeCategory == SkillCatalog.SkillCategory.MAESTRIA_ARMA
        weaponFiltersScroll.visibility = if (showWeaponFilters) View.VISIBLE else View.GONE
        if (showWeaponFilters) {
            for (wf in SkillCatalog.WEAPON_FILTERS) {
                val selected = wf == activeWeaponFilter
                val chip = Button(this).apply {
                    text = wf.label
                    isAllCaps = false
                    minHeight = 0
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                    setTypeface(null, if (selected) Typeface.BOLD else Typeface.NORMAL)
                    setTextColor(if (selected) Color.WHITE else COLOR_TEXT_SECONDARY)
                    val padH = dpToPx(8f)
                    setPadding(padH, 0, padH, 0)
                    background = makeChipDrawable(
                        fillColor = if (selected) COLOR_WEAPON_FILTER_ACTIVE_BG else COLOR_FILTER_IDLE_BG,
                        strokeColor = if (selected) SkillCatalog.SkillCategory.MAESTRIA_ARMA.accentColor else COLOR_BORDER_SUBTLE,
                        radiusDp = 4f
                    )
                    setOnClickListener {
                        SoundManager.playUiClick()
                        if (activeWeaponFilter != wf) {
                            activeWeaponFilter = wf
                            renderSkillsCatalog(SkinPrefs.loadSnapshot(this@SkinActivity))
                        }
                    }
                }
                weaponFiltersContainer.addView(
                    chip,
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        dpToPx(24f)
                    ).apply { rightMargin = dpToPx(5f) }
                )
            }
        }

        val slotLabel = if (targetPassiveSlot == 0) "Slot 1 (Pasiva 1)" else "Slot 2 (Pasiva 2)"
        skillTargetHint.text = "Independientes de la skin · Destino pasiva: $slotLabel · Toca equipada para quitar"

        // Sección 1: Pasivas (2 slots, sin duplicados)
        addSectionHeader(skillItemsContainer, "PASIVAS · EQUIPA HASTA 2 (SIN DUPLICADOS)")
        var passiveCount = 0
        for (skill in SkillCatalog.ALL_SKILLS) {
            if (skill.type != SkillCatalog.SkillType.PASSIVE) continue
            if (activeCategory != SkillCatalog.SkillCategory.ALL && skill.category != activeCategory) continue
            if (showWeaponFilters && activeWeaponFilter != SkillCatalog.SkillWeaponFilter.NONE &&
                skill.weaponCategoryFilter != activeWeaponFilter
            ) {
                continue
            }
            passiveCount++
            val slotIndex = when (skill.id) {
                snap.passiveSkillId0 -> 0
                snap.passiveSkillId1 -> 1
                else -> -1
            }
            addSkillCard(
                skill = skill,
                equippedSlotIndex = slotIndex,
                isActiveSemiEquipped = false
            ) {
                if (slotIndex == 0 || slotIndex == 1) {
                    SkinPrefs.unequipPassiveSlot(this, slotIndex)
                    targetPassiveSlot = slotIndex
                } else {
                    val destSlot = when {
                        snap.passiveSkillId0 == SkillCatalog.SKILL_ID_NONE -> 0
                        snap.passiveSkillId1 == SkillCatalog.SKILL_ID_NONE -> 1
                        else -> targetPassiveSlot
                    }
                    SkinPrefs.setPassiveSkillId(this, destSlot, skill.id)
                    targetPassiveSlot = 1 - destSlot
                }
                renderScreen()
            }
        }
        if (passiveCount == 0) {
            addEmptyHint(skillItemsContainer, "No hay pasivas para este filtro.")
        }

        // Sección 2: Activas / Semipasivas (1 slot)
        addSectionHeader(skillItemsContainer, "ACTIVAS / SEMIPASIVAS · SLOT 3 (EQUIPA 1)")
        var activeCount = 0
        for (skill in SkillCatalog.ALL_SKILLS) {
            if (!skill.type.isActiveOrSemi) continue
            if (activeCategory != SkillCatalog.SkillCategory.ALL && skill.category != activeCategory) continue
            if (showWeaponFilters && activeWeaponFilter != SkillCatalog.SkillWeaponFilter.NONE &&
                skill.weaponCategoryFilter != activeWeaponFilter
            ) {
                continue
            }
            activeCount++
            val isEquipped = skill.id == snap.activeSemiSkillId
            addSkillCard(
                skill = skill,
                equippedSlotIndex = -1,
                isActiveSemiEquipped = isEquipped
            ) {
                if (isEquipped) {
                    SkinPrefs.unequipActiveSemiSkill(this)
                } else {
                    SkinPrefs.setActiveSemiSkillId(this, skill.id)
                }
                renderScreen()
            }
        }
        if (activeCount == 0) {
            addEmptyHint(skillItemsContainer, "No hay activas/semipasivas para este filtro.")
        }
    }

    private fun addSectionHeader(container: LinearLayout, label: String) {
        val tv = TextView(this).apply {
            text = label
            setTextColor(COLOR_SECTION_HEADER)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            setTypeface(null, Typeface.BOLD)
            setPadding(dpToPx(2f), dpToPx(6f), 0, dpToPx(4f))
        }
        container.addView(tv)
    }

    private fun addEmptyHint(container: LinearLayout, text: String) {
        val tv = TextView(this).apply {
            this.text = text
            setTextColor(COLOR_TEXT_MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setPadding(dpToPx(6f), dpToPx(6f), dpToPx(6f), dpToPx(6f))
        }
        container.addView(tv)
    }

    private fun addSkinCard(
        title: String,
        subtitle: String,
        resolutionBadge: String,
        state: Int,
        previewBitmap: Bitmap,
        onDelete: (() -> Unit)?,
        onSelect: () -> Unit
    ) {
        val isActive = state == SKIN_STATE_ACTIVE
        val isCodeLocked = state == SKIN_STATE_CODE

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(
                if (isActive) R.drawable.bg_loadout_card_active else R.drawable.bg_loadout_card
            )
            val padH = dpToPx(9f)
            val padV = dpToPx(7f)
            setPadding(padH, padV, padH, padV)
            isClickable = true
            isFocusable = true
            setOnClickListener {
                SoundManager.playUiClick()
                onSelect()
            }
        }

        // Marco oscuro para la cabeza de la skin
        val headFrame = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            setBackgroundResource(R.drawable.bg_skin_head_frame)
            val pad = dpToPx(3f)
            setPadding(pad, pad, pad, pad)
        }
        val iv = ImageView(this).apply {
            setImageBitmap(previewBitmap)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        val headSize = dpToPx(36f)
        headFrame.addView(iv, LinearLayout.LayoutParams(headSize, headSize))
        row.addView(
            headFrame,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = dpToPx(9f) }
        )

        // Información + badge de resolución
        val textCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        titleRow.addView(
            TextView(this).apply {
                text = title
                setTextColor(COLOR_TEXT_PRIMARY)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setTypeface(null, Typeface.BOLD)
                setSingleLine(true)
                ellipsize = TextUtils.TruncateAt.END
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        titleRow.addView(
            TextView(this).apply {
                text = resolutionBadge
                setTextColor(COLOR_BADGE_RES_TEXT)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
                setTypeface(null, Typeface.BOLD)
                setBackgroundResource(R.drawable.bg_skin_badge)
                setPadding(dpToPx(5f), dpToPx(1f), dpToPx(5f), dpToPx(1f))
                setSingleLine(true)
            },
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = dpToPx(6f) }
        )
        textCol.addView(titleRow)

        textCol.addView(
            TextView(this).apply {
                text = subtitle
                setTextColor(COLOR_TEXT_MUTED)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            },
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dpToPx(2f) }
        )
        row.addView(textCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        // Badge de estado consistente: ACTIVA / ELEGIR / CÓDIGO
        val stateBadge = TextView(this).apply {
            text = when {
                isActive -> "ACTIVA"
                isCodeLocked -> "CÓDIGO"
                else -> "ELEGIR"
            }
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            setTypeface(null, Typeface.BOLD)
            setSingleLine(true)
            gravity = Gravity.CENTER
            val fill = when {
                isActive -> COLOR_BADGE_ACTIVE_BG
                isCodeLocked -> COLOR_BADGE_CODE_BG
                else -> COLOR_BADGE_SELECT_BG
            }
            val stroke = when {
                isActive -> COLOR_BADGE_ACTIVE_TEXT
                isCodeLocked -> COLOR_BADGE_CODE_TEXT
                else -> COLOR_BORDER_SUBTLE
            }
            setTextColor(
                when {
                    isActive -> COLOR_BADGE_ACTIVE_TEXT
                    isCodeLocked -> COLOR_BADGE_CODE_TEXT
                    else -> COLOR_TEXT_SECONDARY
                }
            )
            background = makeChipDrawable(fill, stroke, 4f)
            setPadding(dpToPx(8f), dpToPx(4f), dpToPx(8f), dpToPx(4f))
        }
        row.addView(
            stateBadge,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = dpToPx(8f) }
        )

        if (onDelete != null) {
            val delBtn = Button(this).apply {
                text = "X"
                isAllCaps = false
                minHeight = 0
                minWidth = 0
                setTextColor(COLOR_DELETE_TEXT)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                setTypeface(null, Typeface.BOLD)
                background = makeChipDrawable(COLOR_DELETE_BG, COLOR_DELETE_STROKE, 4f)
                setPadding(0, 0, 0, 0)
                setOnClickListener {
                    SoundManager.playUiClick()
                    onDelete()
                }
            }
            row.addView(
                delBtn,
                LinearLayout.LayoutParams(dpToPx(28f), dpToPx(26f)).apply { leftMargin = dpToPx(6f) }
            )
        }

        skinItemsContainer.addView(
            row,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dpToPx(6f) }
        )
    }

    private fun addSkillCard(
        skill: SkillCatalog.SkillDef,
        equippedSlotIndex: Int,
        isActiveSemiEquipped: Boolean,
        onClick: () -> Unit
    ) {
        val isEquipped = equippedSlotIndex >= 0 || isActiveSemiEquipped
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(
                if (isEquipped) R.drawable.bg_loadout_card_active else R.drawable.bg_loadout_card
            )
            val padH = dpToPx(9f)
            val padV = dpToPx(7f)
            setPadding(padH, padV, padH, padV)
            isClickable = true
            isFocusable = true
            setOnClickListener {
                SoundManager.playUiClick()
                onClick()
            }
        }

        // Indicador vertical de rama
        val accentBar = View(this).apply {
            setBackgroundColor(skill.category.accentColor)
        }
        card.addView(
            accentBar,
            LinearLayout.LayoutParams(dpToPx(3f), dpToPx(38f)).apply { rightMargin = dpToPx(8f) }
        )

        val textCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        topRow.addView(
            TextView(this).apply {
                text = skill.name
                setTextColor(COLOR_TEXT_PRIMARY)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTypeface(null, Typeface.BOLD)
                setSingleLine(true)
                ellipsize = TextUtils.TruncateAt.END
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        if (skill.weaponCategoryFilter != SkillCatalog.SkillWeaponFilter.NONE) {
            topRow.addView(
                TextView(this).apply {
                    text = skill.weaponCategoryFilter.shortLabel
                    setTextColor(COLOR_BADGE_RES_TEXT)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 8.5f)
                    setTypeface(null, Typeface.BOLD)
                    setSingleLine(true)
                    background = makeChipDrawable(COLOR_FILTER_IDLE_BG, COLOR_BADGE_RES_TEXT, 3f)
                    setPadding(dpToPx(5f), dpToPx(1f), dpToPx(5f), dpToPx(1f))
                },
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { leftMargin = dpToPx(4f) }
            )
        }
        topRow.addView(
            TextView(this).apply {
                text = skill.category.shortLabel
                setTextColor(skill.category.accentColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 8.5f)
                setTypeface(null, Typeface.BOLD)
                setSingleLine(true)
                background = makeChipDrawable(COLOR_FILTER_IDLE_BG, skill.category.accentColor, 3f)
                setPadding(dpToPx(5f), dpToPx(1f), dpToPx(5f), dpToPx(1f))
            },
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = dpToPx(4f) }
        )
        topRow.addView(
            TextView(this).apply {
                text = skill.type.badgeLabel
                setTextColor(COLOR_TEXT_SECONDARY)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 8.5f)
                setTypeface(null, Typeface.BOLD)
                setSingleLine(true)
                setBackgroundResource(R.drawable.bg_skin_badge)
                setPadding(dpToPx(5f), dpToPx(1f), dpToPx(5f), dpToPx(1f))
            },
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = dpToPx(4f) }
        )
        textCol.addView(topRow)

        val bottomRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        bottomRow.addView(
            TextView(this).apply {
                text = skill.shortDesc
                setTextColor(COLOR_TEXT_MUTED)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        val timingStat = if (skill.type.isActiveOrSemi && skill.cooldownSec > 0f) {
            val durStr = if (skill.durationSec > 0f) "${formatSecCompact(skill.durationSec)} · " else ""
            "${durStr}CD ${formatSecCompact(skill.cooldownSec)}"
        } else {
            skill.statBadge
        }
        bottomRow.addView(
            TextView(this).apply {
                text = timingStat
                setTextColor(COLOR_STAT_TEXT)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                setTypeface(null, Typeface.BOLD)
                setSingleLine(true)
            },
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = dpToPx(6f) }
        )
        textCol.addView(
            bottomRow,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dpToPx(2f) }
        )
        card.addView(textCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val badgeText = when {
            isActiveSemiEquipped -> "ACTIVA · QUITAR"
            equippedSlotIndex == 0 -> "S1 · QUITAR"
            equippedSlotIndex == 1 -> "S2 · QUITAR"
            else -> "EQUIPAR"
        }
        val stateBadge = TextView(this).apply {
            text = badgeText
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.0f)
            setTypeface(null, Typeface.BOLD)
            setSingleLine(true)
            setTextColor(if (isEquipped) COLOR_BADGE_ACTIVE_TEXT else COLOR_TEXT_SECONDARY)
            background = makeChipDrawable(
                fillColor = if (isEquipped) COLOR_BADGE_ACTIVE_BG else COLOR_BADGE_SELECT_BG,
                strokeColor = if (isEquipped) COLOR_BADGE_ACTIVE_TEXT else COLOR_BORDER_SUBTLE,
                radiusDp = 4f
            )
            setPadding(dpToPx(7f), dpToPx(4f), dpToPx(7f), dpToPx(4f))
        }
        card.addView(
            stateBadge,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = dpToPx(8f) }
        )

        skillItemsContainer.addView(
            card,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dpToPx(6f) }
        )
    }

    private fun formatSecCompact(sec: Float): String {
        val rounded = sec.toInt()
        return if (sec - rounded.toFloat() < 0.05f) {
            "${rounded}s"
        } else {
            "${sec}s"
        }
    }

    private fun makeChipDrawable(fillColor: Int, strokeColor: Int, radiusDp: Float): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(fillColor)
            setStroke(dpToPx(1f), strokeColor)
            cornerRadius = dpToPx(radiusDp).toFloat()
        }
    }

    private fun promptUnlockCodeDialog(skinIndex: Int) {
        val input = EditText(this).apply {
            hint = "Contraseña de desbloqueo"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true)
            val pad = dpToPx(12f)
            setPadding(pad, pad, pad, pad)
            setBackgroundColor(COLOR_DIALOG_INPUT_BG)
            setTextColor(Color.WHITE)
            setHintTextColor(COLOR_TEXT_MUTED)
        }
        AlertDialog.Builder(this)
            .setTitle("Desbloquear ${GamePrefs.SKIN_NAMES.getOrNull(skinIndex) ?: "Skin"}")
            .setMessage("Introduce la contraseña para desbloquear esta skin:")
            .setView(input)
            .setPositiveButton("Desbloquear") { _, _ ->
                val code = input.text.toString()
                if (SkinPrefs.unlockSkinWithCode(this, code)) {
                    Toast.makeText(this, "Skin desbloqueada", Toast.LENGTH_SHORT).show()
                    SkinPrefs.selectPresetSkin(this, skinIndex)
                    renderScreen()
                } else {
                    Toast.makeText(this, "Contraseña incorrecta", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun openSkinPicker() {
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "image/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/png", "image/x-png", "image/*"))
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
                activeTab = TAB_SKINS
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

    override fun onStart() {
        super.onStart()
        SoundManager.onMenuActivityStarted()
    }

    override fun onResume() {
        super.onResume()
        applyImmersiveFullscreen()
        SoundManager.onMenuActivityResumed(this)
        renderScreen()
        if (!isPreviewResumed) {
            characterPreview.onResume()
            isPreviewResumed = true
        }
    }

    override fun onPause() {
        SoundManager.onMenuActivityPaused()
        if (isPreviewResumed) {
            characterPreview.onPause()
            isPreviewResumed = false
        }
        super.onPause()
    }

    override fun onStop() {
        SoundManager.onMenuActivityStopped()
        super.onStop()
    }

    override fun onDestroy() {
        if (::characterPreview.isInitialized) {
            characterPreview.releaseResources()
        }
        if (::skinItemsContainer.isInitialized) {
            skinItemsContainer.removeAllViews()
        }
        if (::skillItemsContainer.isInitialized) {
            skillItemsContainer.removeAllViews()
        }
        recycleListPreviewBitmaps()
        for (i in builtInHeadCache.indices) {
            val bmp = builtInHeadCache[i]
            if (bmp != null && !bmp.isRecycled) {
                bmp.recycle()
            }
            builtInHeadCache[i] = null
        }
        SoundManager.releaseRef()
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
        const val TAB_SKINS: Int = 0
        const val TAB_SKILLS: Int = 1

        const val SKIN_STATE_SELECT: Int = 0
        const val SKIN_STATE_ACTIVE: Int = 1
        const val SKIN_STATE_CODE: Int = 2

        val COLOR_TEXT_PRIMARY: Int = 0xFFF2F4F8.toInt()
        val COLOR_TEXT_SECONDARY: Int = 0xFFD0D6E4.toInt()
        val COLOR_TEXT_MUTED: Int = 0xFF9CA8C2.toInt()
        val COLOR_SECTION_HEADER: Int = 0xFF8E9BBE.toInt()
        val COLOR_BORDER_SUBTLE: Int = 0x55586592.toInt()

        val COLOR_FILTER_ACTIVE_BG: Int = 0xCC2A297A.toInt()
        val COLOR_WEAPON_FILTER_ACTIVE_BG: Int = 0xCC4B2452.toInt()
        val COLOR_FILTER_IDLE_BG: Int = 0x99151926.toInt()

        val COLOR_BADGE_RES_TEXT: Int = 0xFFC7D2FE.toInt()
        val COLOR_BADGE_ACTIVE_BG: Int = 0xCC183A2A.toInt()
        val COLOR_BADGE_ACTIVE_TEXT: Int = 0xFF7AE894.toInt()
        val COLOR_BADGE_SELECT_BG: Int = 0xAA1B2032.toInt()
        val COLOR_BADGE_CODE_BG: Int = 0xCC3B2A14.toInt()
        val COLOR_BADGE_CODE_TEXT: Int = 0xFFF5C469.toInt()
        val COLOR_STAT_TEXT: Int = 0xFF9DD8FF.toInt()

        val COLOR_DELETE_BG: Int = 0xCC2E191B.toInt()
        val COLOR_DELETE_STROKE: Int = 0xFF7A3A40.toInt()
        val COLOR_DELETE_TEXT: Int = 0xFFF5827D.toInt()
        val COLOR_DIALOG_INPUT_BG: Int = 0xFF161822.toInt()
    }
}
