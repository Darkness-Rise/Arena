package com.sindako.fararena

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast

/**
 * Pantalla de armería a pantalla completa (API 19, paisaje dividido) para seleccionar y equipar
 * armas en las 3 ranuras del loadout (`PRIMARY`, `SECONDARY`, `MELEE_OR_PISTOL`), sin usar
 * `AlertDialog` del sistema.
 */
class WeaponPickerActivity : Activity() {

    private var slot: WeaponSlot = WeaponSlot.PRIMARY
    private var equippedId: String = WeaponCatalog.DEFAULT_PRIMARY_ID
    private var selectedId: String = WeaponCatalog.DEFAULT_PRIMARY_ID

    // Para slots 1 y 2: null = Todas, o WeaponCategory; para slot 3: FILTER_*
    private var selectedCategoryFilter: WeaponCategory? = null
    private var selectedSlot3Filter: Int = FILTER_ALL

    private lateinit var slotTitleView: TextView
    private lateinit var slotSubtitleView: TextView
    private lateinit var tabsContainer: LinearLayout
    private lateinit var listContainer: LinearLayout

    private lateinit var detailNameView: TextView
    private lateinit var detailCategoryTag: TextView
    private lateinit var detailEquippedBadge: TextView
    private lateinit var detailSummaryView: TextView

    private lateinit var pbDamage: ProgressBar
    private lateinit var pbFireRate: ProgressBar
    private lateinit var pbRange: ProgressBar
    private lateinit var pbAccuracy: ProgressBar
    private lateinit var pbControl: ProgressBar
    private lateinit var pbMobility: ProgressBar
    private lateinit var pbMagazine: ProgressBar

    private lateinit var tvDamageVal: TextView
    private lateinit var tvFireRateVal: TextView
    private lateinit var tvRangeVal: TextView
    private lateinit var tvAccuracyVal: TextView
    private lateinit var tvControlVal: TextView
    private lateinit var tvMobilityVal: TextView
    private lateinit var tvMagazineLabel: TextView
    private lateinit var tvMagazineVal: TextView

    private lateinit var confirmStatusView: TextView
    private lateinit var btnEquip: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContentView(R.layout.activity_weapon_picker)

        val slotIndex = intent?.getIntExtra(EXTRA_SLOT_INDEX, 0) ?: 0
        slot = WeaponSlot.fromIndex(slotIndex)
        equippedId = currentEquippedForSlot(slot)
        selectedId = equippedId

        slotTitleView = findViewById(R.id.tv_picker_slot_title)
        slotSubtitleView = findViewById(R.id.tv_picker_slot_subtitle)
        tabsContainer = findViewById(R.id.layout_picker_tabs)
        listContainer = findViewById(R.id.layout_picker_weapon_list)

        detailNameView = findViewById(R.id.tv_detail_weapon_name)
        detailCategoryTag = findViewById(R.id.tv_detail_category_tag)
        detailEquippedBadge = findViewById(R.id.tv_detail_equipped_badge)
        detailSummaryView = findViewById(R.id.tv_detail_summary)

        pbDamage = findViewById(R.id.pb_stat_damage)
        pbFireRate = findViewById(R.id.pb_stat_fire_rate)
        pbRange = findViewById(R.id.pb_stat_range)
        pbAccuracy = findViewById(R.id.pb_stat_accuracy)
        pbControl = findViewById(R.id.pb_stat_control)
        pbMobility = findViewById(R.id.pb_stat_mobility)
        pbMagazine = findViewById(R.id.pb_stat_magazine)

        tvDamageVal = findViewById(R.id.tv_val_damage)
        tvFireRateVal = findViewById(R.id.tv_val_fire_rate)
        tvRangeVal = findViewById(R.id.tv_val_range)
        tvAccuracyVal = findViewById(R.id.tv_val_accuracy)
        tvControlVal = findViewById(R.id.tv_val_control)
        tvMobilityVal = findViewById(R.id.tv_val_mobility)
        tvMagazineLabel = findViewById(R.id.tv_label_magazine)
        tvMagazineVal = findViewById(R.id.tv_val_magazine)

        confirmStatusView = findViewById(R.id.tv_picker_confirm_status)
        btnEquip = findViewById(R.id.btn_picker_equip)

        findViewById<Button>(R.id.btn_picker_back).setOnClickListener {
            finish()
        }

        btnEquip.setOnClickListener {
            val chosen = WeaponCatalog.resolveForSlot(slot, selectedId)
            LoadoutPrefs.setWeaponForSlot(this, slot, chosen.id)
            equippedId = chosen.id
            confirmStatusView.text = "Equipada en ${slot.title}: ${chosen.displayName}"
            Toast.makeText(
                this,
                "${chosen.displayName} equipada en ${slot.title}",
                Toast.LENGTH_SHORT
            ).show()
            setResult(RESULT_OK)
            finish()
        }

        renderHeader()
        renderCategoryTabs()
        renderWeaponList()
        renderSelectedDetails()
        applyImmersiveFullscreen()
    }

    private fun currentEquippedForSlot(targetSlot: WeaponSlot): String {
        return when (targetSlot) {
            WeaponSlot.PRIMARY -> LoadoutPrefs.getPrimaryWeaponId(this)
            WeaponSlot.SECONDARY -> LoadoutPrefs.getSecondaryWeaponId(this)
            WeaponSlot.MELEE_OR_PISTOL -> LoadoutPrefs.getMeleeOrPistolId(this)
        }
    }

    private fun renderHeader() {
        val eq = WeaponCatalog.resolveForSlot(slot, equippedId)
        slotTitleView.text = slot.title
        slotSubtitleView.text = "Armería táctica · Equipada actualmente: ${eq.displayName}"
    }

    private fun renderCategoryTabs() {
        tabsContainer.removeAllViews()

        if (slot == WeaponSlot.MELEE_OR_PISTOL) {
            addTabButton("Todas", selectedSlot3Filter == FILTER_ALL) {
                selectedSlot3Filter = FILTER_ALL
                ensureValidSelectionForFilter()
                renderCategoryTabs()
                renderWeaponList()
                renderSelectedDetails()
            }
            addTabButton("Pistolas", selectedSlot3Filter == FILTER_PISTOL) {
                selectedSlot3Filter = FILTER_PISTOL
                ensureValidSelectionForFilter()
                renderCategoryTabs()
                renderWeaponList()
                renderSelectedDetails()
            }
            addTabButton("Cuerpo a cuerpo", selectedSlot3Filter == FILTER_MELEE) {
                selectedSlot3Filter = FILTER_MELEE
                ensureValidSelectionForFilter()
                renderCategoryTabs()
                renderWeaponList()
                renderSelectedDetails()
            }
            return
        }

        addTabButton("Todas", selectedCategoryFilter == null) {
            selectedCategoryFilter = null
            ensureValidSelectionForFilter()
            renderCategoryTabs()
            renderWeaponList()
            renderSelectedDetails()
        }
        for (cat in WeaponCategory.ALL) {
            val isActive = selectedCategoryFilter == cat
            addTabButton(cat.displayName, isActive) {
                selectedCategoryFilter = cat
                ensureValidSelectionForFilter()
                renderCategoryTabs()
                renderWeaponList()
                renderSelectedDetails()
            }
        }
    }

    private fun addTabButton(label: String, selected: Boolean, onClick: () -> Unit) {
        val btn = Button(this).apply {
            text = label
            setAllCaps(false)
            minimumHeight = dpToPx(48f)
            minHeight = dpToPx(48f)
            minimumWidth = 0
            minWidth = 0
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(if (selected) Color.WHITE else Color.rgb(208, 214, 228))
            setBackgroundResource(
                if (selected) R.drawable.bg_armory_tab_selected else R.drawable.bg_armory_tab_normal
            )
            val padH = dpToPx(12f)
            setPadding(padH, 0, padH, 0)
            setOnClickListener { onClick() }
        }
        tabsContainer.addView(
            btn,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                dpToPx(48f)
            ).apply { rightMargin = dpToPx(6f) }
        )
    }

    private fun ensureValidSelectionForFilter() {
        val visible = visibleWeaponsForCurrentFilter()
        if (visible.isEmpty()) return
        for (w in visible) {
            if (w.id == selectedId) return
        }
        selectedId = visible[0].id
    }

    private fun visibleWeaponsForCurrentFilter(): List<WeaponDefinition> {
        if (slot == WeaponSlot.MELEE_OR_PISTOL) {
            return when (selectedSlot3Filter) {
                FILTER_PISTOL -> WeaponCatalog.MELEE_OR_PISTOL_WEAPONS.filter { it.kind == WeaponKind.PISTOL }
                FILTER_MELEE -> WeaponCatalog.MELEE_OR_PISTOL_WEAPONS.filter { it.kind == WeaponKind.MELEE }
                else -> WeaponCatalog.MELEE_OR_PISTOL_WEAPONS
            }
        }
        val filterCat = selectedCategoryFilter
        return if (filterCat == null) {
            WeaponCatalog.FIREARM_WEAPONS
        } else {
            WeaponCatalog.entriesForCategory(filterCat)
        }
    }

    private fun renderWeaponList() {
        listContainer.removeAllViews()

        if (slot == WeaponSlot.MELEE_OR_PISTOL) {
            if (selectedSlot3Filter == FILTER_ALL || selectedSlot3Filter == FILTER_PISTOL) {
                val pistols = WeaponCatalog.MELEE_OR_PISTOL_WEAPONS.filter { it.kind == WeaponKind.PISTOL }
                if (pistols.isNotEmpty()) {
                    addCategoryHeader("Pistolas")
                    for (w in pistols) addWeaponRow(w)
                }
            }
            if (selectedSlot3Filter == FILTER_ALL || selectedSlot3Filter == FILTER_MELEE) {
                val melees = WeaponCatalog.MELEE_OR_PISTOL_WEAPONS.filter { it.kind == WeaponKind.MELEE }
                if (melees.isNotEmpty()) {
                    addCategoryHeader("Cuerpo a cuerpo")
                    for (w in melees) addWeaponRow(w)
                }
            }
            return
        }

        val categoriesToShow = if (selectedCategoryFilter == null) {
            WeaponCategory.ALL.toList()
        } else {
            listOf(selectedCategoryFilter!!)
        }
        for (cat in categoriesToShow) {
            val weapons = WeaponCatalog.entriesForCategory(cat)
            if (weapons.isEmpty()) continue
            addCategoryHeader(cat.displayName)
            for (w in weapons) {
                addWeaponRow(w)
            }
        }
    }

    private fun addCategoryHeader(title: String) {
        val tv = TextView(this).apply {
            text = title.uppercase()
            setTextColor(Color.rgb(150, 147, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            paint.isFakeBoldText = true
            setPadding(dpToPx(4f), dpToPx(6f), dpToPx(4f), dpToPx(4f))
        }
        listContainer.addView(tv)
    }

    private fun addWeaponRow(weapon: WeaponDefinition) {
        val isSelected = weapon.id == selectedId
        val isEquipped = weapon.id == equippedId

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dpToPx(48f)
            setPadding(dpToPx(10f), dpToPx(8f), dpToPx(10f), dpToPx(8f))
            setBackgroundResource(
                when {
                    isSelected -> R.drawable.bg_armory_item_selected
                    isEquipped -> R.drawable.bg_armory_item_equipped
                    else -> R.drawable.bg_armory_item_normal
                }
            )
            setOnClickListener {
                selectedId = weapon.id
                renderWeaponList()
                renderSelectedDetails()
            }
        }

        // Indicador lateral #2D2B8C si está seleccionada o equipada
        val accentBar = View(this).apply {
            setBackgroundColor(
                when {
                    isSelected -> Color.rgb(122, 119, 240)
                    isEquipped -> Color.rgb(45, 43, 140)
                    else -> Color.rgb(42, 45, 58)
                }
            )
        }
        row.addView(
            accentBar,
            LinearLayout.LayoutParams(dpToPx(4f), dpToPx(28f)).apply { rightMargin = dpToPx(8f) }
        )

        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        textCol.addView(
            TextView(this).apply {
                text = weapon.displayName
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                paint.isFakeBoldText = true
            }
        )
        textCol.addView(
            TextView(this).apply {
                text = if (weapon.isMelee) {
                    "Daño ${weapon.damageBase} · Alcance ${weapon.effectiveRange}m"
                } else {
                    "Daño ${weapon.damageBase} · ${weapon.fireRateRpm} RPM · Carg. ${weapon.magSize}"
                }
                setTextColor(Color.rgb(156, 168, 194))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            }
        )
        row.addView(textCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        if (isEquipped) {
            row.addView(
                TextView(this).apply {
                    text = getString(R.string.badge_equipped)
                    setBackgroundColor(Color.rgb(45, 43, 140))
                    setTextColor(Color.WHITE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                    paint.isFakeBoldText = true
                    setPadding(dpToPx(6f), dpToPx(2f), dpToPx(6f), dpToPx(2f))
                },
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { leftMargin = dpToPx(6f) }
            )
        } else if (isSelected) {
            row.addView(
                TextView(this).apply {
                    text = "ACTIVA"
                    setBackgroundColor(Color.rgb(34, 36, 56))
                    setTextColor(Color.rgb(190, 198, 255))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                    paint.isFakeBoldText = true
                    setPadding(dpToPx(6f), dpToPx(2f), dpToPx(6f), dpToPx(2f))
                },
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { leftMargin = dpToPx(6f) }
            )
        }

        listContainer.addView(
            row,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dpToPx(6f) }
        )
    }

    private fun renderSelectedDetails() {
        val weapon = WeaponCatalog.resolveForSlot(slot, selectedId)
        val isEquipped = weapon.id == equippedId

        detailNameView.text = weapon.displayName
        detailCategoryTag.text = weapon.badgeLabel()
        detailEquippedBadge.visibility = if (isEquipped) View.VISIBLE else View.GONE
        detailSummaryView.text = weapon.summary

        pbDamage.progress = weapon.statDamage.coerceIn(0, 100)
        tvDamageVal.text = "${weapon.damageBase}"

        pbFireRate.progress = weapon.statFireRate.coerceIn(0, 100)
        tvFireRateVal.text = if (weapon.isMelee) "${weapon.fireRateRpm}/min" else "${weapon.fireRateRpm} RPM"

        pbRange.progress = weapon.statRange.coerceIn(0, 100)
        tvRangeVal.text = if (weapon.isMelee) "${weapon.effectiveRange} m" else "${weapon.effectiveRange.toInt()} m"

        pbAccuracy.progress = weapon.statAccuracy.coerceIn(0, 100)
        tvAccuracyVal.text = "${weapon.statAccuracy}"

        pbControl.progress = weapon.statControl.coerceIn(0, 100)
        tvControlVal.text = "${weapon.statControl}"

        pbMobility.progress = weapon.statMobility.coerceIn(0, 100)
        tvMobilityVal.text = "${weapon.statMobility}"

        if (weapon.isMelee) {
            tvMagazineLabel.text = "Munición"
            pbMagazine.progress = weapon.magStatPercent()
            tvMagazineVal.text = "Ilimitado"
        } else {
            tvMagazineLabel.text = getString(R.string.stat_magazine)
            pbMagazine.progress = weapon.magStatPercent()
            tvMagazineVal.text = "${weapon.magSize} balas"
        }

        if (isEquipped) {
            confirmStatusView.text = "${weapon.displayName} ya está equipada en ${slot.title}"
            btnEquip.text = "Mantener equipada"
        } else {
            confirmStatusView.text = "Seleccionada: ${weapon.displayName} → ${slot.title}"
            btnEquip.text = getString(R.string.btn_equip_weapon)
        }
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

    companion object {
        const val EXTRA_SLOT_INDEX: String = "picker_slot_index"
        private const val FILTER_ALL: Int = 0
        private const val FILTER_PISTOL: Int = 1
        private const val FILTER_MELEE: Int = 2
    }
}
