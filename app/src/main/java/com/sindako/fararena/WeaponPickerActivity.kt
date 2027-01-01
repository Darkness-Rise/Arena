package com.sindako.fararena

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import com.sindako.fararena.render.PlayerRigRenderer

/**
 * Pantalla compartida de selección de arma estilo Blood Strike (API 19, paisaje) para:
 * - Ranura 1 (`PRIMARY`) y 2 (`SECONDARY`): todas las armas de [WeaponCatalog.ALL_WEAPONS]
 *   excepto pistolas (`WeaponKind.PISTOL`) y cuerpo a cuerpo (`WeaponKind.MELEE`).
 * - Ranura 3 (`MELEE_OR_PISTOL`): únicamente pistolas y armas cuerpo a cuerpo con rail
 *   rápido (`Todas`, `Pistolas`, `Melee`).
 *
 * Usa `ListView` con `ViewHolder` reciclado y escenario 3D [WeaponShowcase3dView] con
 * cero asignaciones por frame en `onDrawFrame`.
 */
class WeaponPickerActivity : Activity() {

    private var weaponStage: WeaponShowcase3dView? = null
    private var isStageResumed: Boolean = false

    private var slot: WeaponSlot = WeaponSlot.PRIMARY
    private var equippedId: String = WeaponCatalog.DEFAULT_PRIMARY_ID
    private var selectedId: String = WeaponCatalog.DEFAULT_PRIMARY_ID

    // Para ranuras 1 y 2: null = Todas, o WeaponCategory; para ranura 3: FILTER_*
    private var selectedCategoryFilter: WeaponCategory? = null
    private var selectedSlot3Filter: Int = FILTER_ALL
    private var modPanelOpen: Boolean = false

    private val railButtons = ArrayList<Button>(10)
    private val visibleWeapons = ArrayList<WeaponDefinition>(16)
    private lateinit var weaponAdapter: WeaponListAdapter

    private lateinit var slotTitleView: TextView
    private lateinit var slotSubtitleView: TextView
    private lateinit var confirmStatusView: TextView
    private lateinit var railContainer: LinearLayout
    private lateinit var weaponListView: ListView

    private lateinit var detailNameView: TextView
    private lateinit var detailCategoryTag: TextView
    private lateinit var detailModeTag: TextView
    private lateinit var detailEquippedBadge: TextView
    private lateinit var detailSummaryView: TextView

    private lateinit var pbDamage: ProgressBar
    private lateinit var pbRange: ProgressBar
    private lateinit var pbFireRate: ProgressBar
    private lateinit var pbControl: ProgressBar
    private lateinit var pbMobility: ProgressBar
    private lateinit var pbAccuracy: ProgressBar

    private lateinit var tvDamageVal: TextView
    private lateinit var tvRangeVal: TextView
    private lateinit var tvFireRateVal: TextView
    private lateinit var tvControlVal: TextView
    private lateinit var tvMobilityVal: TextView
    private lateinit var tvAccuracyVal: TextView

    private lateinit var modPanel: View
    private lateinit var modPanelTitle: TextView
    private lateinit var modPanelBody: TextView

    private lateinit var btnModify: Button
    private lateinit var btnEquip: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        SoundManager.acquire(this)
        setContentView(R.layout.activity_weapon_picker)

        val slotIndex = intent?.getIntExtra(EXTRA_SLOT_INDEX, 0) ?: 0
        slot = WeaponSlot.fromIndex(slotIndex)
        equippedId = currentEquippedForSlot(slot)
        selectedId = equippedId

        weaponStage = findViewById(R.id.picker_weapon_stage)
        // Desplazar el escenario 3D a la zona abierta derecha para librar el rail y la lista
        weaponStage?.setStageFraming(offsetX = 0.36f, offsetY = -0.05f, distanceMult = 1.24f)

        slotTitleView = findViewById(R.id.tv_picker_slot_title)
        slotSubtitleView = findViewById(R.id.tv_picker_slot_subtitle)
        confirmStatusView = findViewById(R.id.tv_picker_confirm_status)
        railContainer = findViewById(R.id.layout_picker_tabs)
        weaponListView = findViewById(R.id.lv_picker_weapons)

        detailNameView = findViewById(R.id.tv_detail_weapon_name)
        detailCategoryTag = findViewById(R.id.tv_detail_category_tag)
        detailModeTag = findViewById(R.id.tv_detail_mode_tag)
        detailEquippedBadge = findViewById(R.id.tv_detail_equipped_badge)
        detailSummaryView = findViewById(R.id.tv_detail_summary)

        pbDamage = findViewById(R.id.pb_stat_damage)
        pbRange = findViewById(R.id.pb_stat_range)
        pbFireRate = findViewById(R.id.pb_stat_fire_rate)
        pbControl = findViewById(R.id.pb_stat_control)
        pbMobility = findViewById(R.id.pb_stat_mobility)
        pbAccuracy = findViewById(R.id.pb_stat_accuracy)

        tvDamageVal = findViewById(R.id.tv_val_damage)
        tvRangeVal = findViewById(R.id.tv_val_range)
        tvFireRateVal = findViewById(R.id.tv_val_fire_rate)
        tvControlVal = findViewById(R.id.tv_val_control)
        tvMobilityVal = findViewById(R.id.tv_val_mobility)
        tvAccuracyVal = findViewById(R.id.tv_val_accuracy)

        modPanel = findViewById(R.id.ll_picker_mod_panel)
        modPanelTitle = findViewById(R.id.tv_mod_panel_title)
        modPanelBody = findViewById(R.id.tv_mod_panel_body)

        btnModify = findViewById(R.id.btn_picker_modify)
        btnEquip = findViewById(R.id.btn_picker_equip)

        weaponAdapter = WeaponListAdapter()
        weaponListView.adapter = weaponAdapter
        weaponListView.setOnItemClickListener { _, _, position, _ ->
            if (position in visibleWeapons.indices) {
                SoundManager.playUiClick()
                val chosen = visibleWeapons[position]
                if (selectedId != chosen.id) {
                    selectedId = chosen.id
                    weaponAdapter.notifyDataSetChanged()
                    renderSelectedDetails()
                }
            }
        }

        findViewById<Button>(R.id.btn_picker_back).setOnClickListener {
            SoundManager.playUiClick()
            finish()
        }

        btnModify.setOnClickListener {
            SoundManager.playUiClick()
            modPanelOpen = !modPanelOpen
            modPanel.visibility = if (modPanelOpen) View.VISIBLE else View.GONE
            btnModify.setBackgroundResource(
                if (modPanelOpen) R.drawable.bg_armory_tab_selected else R.drawable.bg_armory_action_secondary
            )
            if (modPanelOpen) {
                renderModifyTelemetry(WeaponCatalog.resolveForSlot(slot, selectedId))
            }
        }

        btnEquip.setOnClickListener {
            SoundManager.playUiClick()
            val chosen = WeaponCatalog.resolveForSlot(slot, selectedId)
            if (chosen.id == equippedId) {
                Toast.makeText(
                    this,
                    "${chosen.displayName} ya está equipada en ${slot.shortTag}",
                    Toast.LENGTH_SHORT
                ).show()
                return@setOnClickListener
            }
            LoadoutPrefs.setWeaponForSlot(this, slot, chosen.id)
            equippedId = chosen.id
            setResult(RESULT_OK)
            renderHeader()
            weaponAdapter.notifyDataSetChanged()
            renderSelectedDetails()
            Toast.makeText(
                this,
                "${chosen.displayName} equipada en ${slot.title}",
                Toast.LENGTH_SHORT
            ).show()
        }

        buildCategoryRailOnce()
        refreshFilteredList()
        renderHeader()
        renderCategoryRailState()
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
        slotSubtitleView.text = if (slot == WeaponSlot.MELEE_OR_PISTOL) {
            "Pistolas y cuerpo a cuerpo · ${visibleWeapons.size} disponibles"
        } else {
            "Armas de fuego · ${visibleWeapons.size} disponibles"
        }
        confirmStatusView.text = "Equipada: ${eq.displayName}"
    }

    private fun buildCategoryRailOnce() {
        railContainer.removeAllViews()
        railButtons.clear()

        if (slot == WeaponSlot.MELEE_OR_PISTOL) {
            addRailButton("Todas", FILTER_ALL) {
                selectedSlot3Filter = FILTER_ALL
                onFilterChanged()
            }
            addRailButton("Pistolas", FILTER_PISTOL) {
                selectedSlot3Filter = FILTER_PISTOL
                onFilterChanged()
            }
            addRailButton("Melee", FILTER_MELEE) {
                selectedSlot3Filter = FILTER_MELEE
                onFilterChanged()
            }
            return
        }

        addRailButton("Todas", RAIL_TAG_ALL) {
            selectedCategoryFilter = null
            onFilterChanged()
        }
        for (cat in WeaponCategory.ALL) {
            if (!hasFirearmsInCategory(cat)) continue
            addRailButton(shortCategoryLabel(cat), cat.ordinal) {
                selectedCategoryFilter = cat
                onFilterChanged()
            }
        }
    }

    private fun addRailButton(label: String, filterTag: Int, onClick: () -> Unit) {
        val btn = Button(this).apply {
            text = label
            tag = filterTag
            setAllCaps(false)
            minimumHeight = dpToPx(34f)
            minHeight = dpToPx(34f)
            minimumWidth = 0
            minWidth = 0
            isSingleLine = true
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            setPadding(dpToPx(6f), 0, dpToPx(6f), 0)
            setOnClickListener {
                SoundManager.playUiClick()
                onClick()
            }
        }
        railButtons.add(btn)
        railContainer.addView(
            btn,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dpToPx(34f)
            ).apply { bottomMargin = dpToPx(5f) }
        )
    }

    private fun onFilterChanged() {
        refreshFilteredList()
        renderHeader()
        renderCategoryRailState()
        renderSelectedDetails()
    }

    private fun renderCategoryRailState() {
        val activeTag = if (slot == WeaponSlot.MELEE_OR_PISTOL) {
            selectedSlot3Filter
        } else {
            selectedCategoryFilter?.ordinal ?: RAIL_TAG_ALL
        }
        for (i in railButtons.indices) {
            val btn = railButtons[i]
            val selected = (btn.tag as? Int) == activeTag
            btn.setBackgroundResource(
                if (selected) R.drawable.bg_armory_tab_selected else R.drawable.bg_armory_tab_normal
            )
            btn.setTextColor(if (selected) Color.WHITE else Color.rgb(198, 206, 224))
            btn.paint.isFakeBoldText = selected
        }
    }

    /**
     * Filtro estricto derivado directamente de [WeaponCatalog.ALL_WEAPONS]:
     * - Ranuras 1 y 2 (`PRIMARY`/`SECONDARY`): excluye pistolas y armas cuerpo a cuerpo.
     * - Ranura 3 (`MELEE_OR_PISTOL`): incluye únicamente pistolas y armas cuerpo a cuerpo.
     */
    private fun refreshFilteredList() {
        visibleWeapons.clear()
        val catalog = WeaponCatalog.ALL_WEAPONS
        for (i in catalog.indices) {
            val w = catalog[i]
            if (slot == WeaponSlot.MELEE_OR_PISTOL) {
                val isSlot3Family = w.kind == WeaponKind.PISTOL || w.kind == WeaponKind.MELEE
                if (!isSlot3Family) continue
                val matches = when (selectedSlot3Filter) {
                    FILTER_PISTOL -> w.kind == WeaponKind.PISTOL
                    FILTER_MELEE -> w.kind == WeaponKind.MELEE
                    else -> true
                }
                if (matches) visibleWeapons.add(w)
            } else {
                val isMainFamily = w.isFirearm &&
                    w.kind != WeaponKind.PISTOL &&
                    w.kind != WeaponKind.MELEE
                if (!isMainFamily) continue
                val catFilter = selectedCategoryFilter
                if (catFilter == null || w.category == catFilter) {
                    visibleWeapons.add(w)
                }
            }
        }

        if (visibleWeapons.isNotEmpty()) {
            var found = false
            for (i in visibleWeapons.indices) {
                if (visibleWeapons[i].id == selectedId) {
                    found = true
                    break
                }
            }
            if (!found) {
                selectedId = visibleWeapons[0].id
            }
        }
        weaponAdapter.notifyDataSetChanged()
    }

    private fun hasFirearmsInCategory(category: WeaponCategory): Boolean {
        val catalog = WeaponCatalog.ALL_WEAPONS
        for (i in catalog.indices) {
            val w = catalog[i]
            if (w.isFirearm &&
                w.kind != WeaponKind.PISTOL &&
                w.kind != WeaponKind.MELEE &&
                w.category == category
            ) {
                return true
            }
        }
        return false
    }

    private fun renderSelectedDetails() {
        val weapon = WeaponCatalog.resolveForSlot(slot, selectedId)
        val isEquipped = weapon.id == equippedId

        detailNameView.text = weapon.displayName
        detailCategoryTag.text = weapon.badgeLabel()
        detailModeTag.text = resolveModeTag(weapon)
        detailEquippedBadge.visibility = if (isEquipped) View.VISIBLE else View.GONE
        detailSummaryView.text = buildCompactDetailFooter(weapon)

        pbDamage.progress = weapon.statDamage.coerceIn(0, 100)
        tvDamageVal.text = "${weapon.damageBase}"

        pbRange.progress = weapon.statRange.coerceIn(0, 100)
        tvRangeVal.text = if (weapon.isMelee) "${weapon.effectiveRange}m" else "${weapon.effectiveRange.toInt()}m"

        pbFireRate.progress = weapon.statFireRate.coerceIn(0, 100)
        tvFireRateVal.text = "${weapon.fireRateRpm}"

        pbControl.progress = weapon.statControl.coerceIn(0, 100)
        tvControlVal.text = "${weapon.statControl}"

        pbMobility.progress = weapon.statMobility.coerceIn(0, 100)
        tvMobilityVal.text = "${weapon.statMobility}"

        pbAccuracy.progress = weapon.statAccuracy.coerceIn(0, 100)
        tvAccuracyVal.text = "${weapon.statAccuracy}"

        if (isEquipped) {
            btnEquip.text = "Equipado"
            btnEquip.setBackgroundResource(R.drawable.bg_armory_action_equipped)
            btnEquip.setTextColor(Color.rgb(198, 255, 232))
        } else {
            btnEquip.text = getString(R.string.btn_equip_weapon)
            btnEquip.setBackgroundResource(R.drawable.bg_menu_button_primary)
            btnEquip.setTextColor(Color.WHITE)
        }

        if (modPanelOpen) {
            renderModifyTelemetry(weapon)
        }

        weaponStage?.setWeapon(weapon.id)
    }

    private fun renderModifyTelemetry(weapon: WeaponDefinition) {
        modPanelTitle.text = "FICHA TÁCTICA · ${weapon.displayName}"
        val movePct = Math.round(weapon.moveSpeedMult * 100f)
        val sprintPct = Math.round(weapon.sprintSpeedMult * 100f)
        val adsPct = Math.round(weapon.adsSpeedMult * 100f)
        val tpScaleLabel = String.format(java.util.Locale.US, "%.2fx", PlayerRigRenderer.THIRD_PERSON_WEAPON_SCALE)

        val sb = StringBuilder(160)
        if (weapon.isMelee) {
            sb.append("Alcance golpe: ").append(weapon.effectiveRange).append(" m\n")
            sb.append("Cadencia: ").append(weapon.fireRateRpm).append(" golpes/min · Sin munición\n")
        } else {
            sb.append("Cargador: ").append(weapon.magSize).append(" balas · Recarga: ")
                .append(String.format(java.util.Locale.US, "%.2fs", weapon.reloadSec)).append('\n')
            if (weapon.pelletCount > 1) {
                sb.append("Perdigones: ").append(weapon.pelletCount)
                    .append(" × ").append(weapon.damageBase).append(" dmg\n")
            }
            if (weapon.burnDurationSec > 0f) {
                sb.append("Efecto ígneo: ").append(weapon.burnTickDamage)
                    .append(" dmg / ").append(weapon.burnTickIntervalSec).append("s\n")
            }
            sb.append("Mira ADS FOV: ").append(weapon.adsFovDeg.toInt()).append("°\n")
        }
        sb.append("Mov: ").append(movePct).append("% · Sprint: ").append(sprintPct)
            .append("% · ADS: ").append(adsPct).append("%\n")
        sb.append("Escala 3P sincronizada: ").append(tpScaleLabel)
        modPanelBody.text = sb.toString()
    }

    private fun buildCompactDetailFooter(weapon: WeaponDefinition): String {
        return if (weapon.isMelee) {
            "NV.1 · Sin munición · ${weapon.summary}"
        } else {
            "NV.1 · Carg. ${weapon.magSize} · Recarga ${String.format(java.util.Locale.US, "%.2fs", weapon.reloadSec)} · ${weapon.summary}"
        }
    }

    private fun resolveModeTag(weapon: WeaponDefinition): String {
        return when {
            weapon.isMelee -> "MELEE"
            weapon.isAutomatic -> "AUTO"
            weapon.category == WeaponCategory.SNIPER || weapon.category == WeaponCategory.MARKSMAN -> "CERROJO"
            else -> "SEMI"
        }
    }

    private fun shortCategoryLabel(cat: WeaponCategory): String {
        return when (cat) {
            WeaponCategory.ASSAULT_RIFLE -> "AR"
            WeaponCategory.CARBINE -> "Carabina"
            WeaponCategory.SMG -> "SMG"
            WeaponCategory.LMG -> "LMG"
            WeaponCategory.SHOTGUN -> "Escopeta"
            WeaponCategory.MARKSMAN -> "Tirador"
            WeaponCategory.SNIPER -> "Sniper"
            WeaponCategory.SPECIAL -> "Especial"
        }
    }

    private fun dpToPx(dp: Float): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dp,
            resources.displayMetrics
        ).toInt()
    }

    private class WeaponRowViewHolder(
        val accentBar: View,
        val silhouette: WeaponSilhouetteView,
        val nameView: TextView,
        val metaView: TextView,
        val stateBadge: TextView
    )

    private inner class WeaponListAdapter : BaseAdapter() {
        private val inflater: LayoutInflater = LayoutInflater.from(this@WeaponPickerActivity)

        override fun getCount(): Int = visibleWeapons.size

        override fun getItem(position: Int): WeaponDefinition = visibleWeapons[position]

        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val rowView: View
            val holder: WeaponRowViewHolder
            if (convertView == null) {
                rowView = inflater.inflate(R.layout.item_armory_weapon, parent, false)
                holder = WeaponRowViewHolder(
                    accentBar = rowView.findViewById(R.id.view_item_accent),
                    silhouette = rowView.findViewById(R.id.sil_item_weapon),
                    nameView = rowView.findViewById(R.id.tv_item_weapon_name),
                    metaView = rowView.findViewById(R.id.tv_item_weapon_meta),
                    stateBadge = rowView.findViewById(R.id.tv_item_weapon_state)
                )
                rowView.tag = holder
            } else {
                rowView = convertView
                holder = rowView.tag as WeaponRowViewHolder
            }

            val weapon = visibleWeapons[position]
            val isSelected = weapon.id == selectedId
            val isEquipped = weapon.id == equippedId

            rowView.setBackgroundResource(
                when {
                    isSelected -> R.drawable.bg_armory_item_selected
                    isEquipped -> R.drawable.bg_armory_item_equipped
                    else -> R.drawable.bg_armory_item_normal
                }
            )
            holder.accentBar.setBackgroundColor(
                when {
                    isSelected -> Color.rgb(122, 119, 240)
                    isEquipped -> Color.rgb(58, 219, 166)
                    else -> Color.rgb(58, 66, 96)
                }
            )
            holder.silhouette.setWeapon(weapon, highlighted = isSelected || isEquipped)
            holder.nameView.text = weapon.displayName
            holder.metaView.text = if (weapon.isMelee) {
                "NV.1 · ${weapon.damageBase} DMG · ${weapon.effectiveRange}m"
            } else {
                "NV.1 · ${weapon.damageBase} DMG · ${weapon.fireRateRpm} RPM"
            }

            when {
                isEquipped -> {
                    holder.stateBadge.text = "EQUIP."
                    holder.stateBadge.setBackgroundColor(Color.rgb(22, 107, 82))
                    holder.stateBadge.setTextColor(Color.WHITE)
                    holder.stateBadge.visibility = View.VISIBLE
                }
                isSelected -> {
                    holder.stateBadge.text = "VER"
                    holder.stateBadge.setBackgroundColor(Color.rgb(54, 52, 184))
                    holder.stateBadge.setTextColor(Color.WHITE)
                    holder.stateBadge.visibility = View.VISIBLE
                }
                else -> {
                    holder.stateBadge.visibility = View.GONE
                }
            }

            return rowView
        }
    }

    override fun onStart() {
        super.onStart()
        SoundManager.onMenuActivityStarted()
    }

    override fun onResume() {
        super.onResume()
        applyImmersiveFullscreen()
        SoundManager.onMenuActivityResumed(this)
        if (!isStageResumed) {
            weaponStage?.onResume()
            isStageResumed = true
        }
    }

    override fun onPause() {
        SoundManager.onMenuActivityPaused()
        if (isStageResumed) {
            weaponStage?.onPause()
            isStageResumed = false
        }
        super.onPause()
    }

    override fun onStop() {
        SoundManager.onMenuActivityStopped()
        super.onStop()
    }

    override fun onDestroy() {
        weaponStage?.releaseResources()
        weaponStage = null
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

    companion object {
        const val EXTRA_SLOT_INDEX: String = "picker_slot_index"
        private const val RAIL_TAG_ALL: Int = -1
        private const val FILTER_ALL: Int = 0
        private const val FILTER_PISTOL: Int = 1
        private const val FILTER_MELEE: Int = 2
    }
}
