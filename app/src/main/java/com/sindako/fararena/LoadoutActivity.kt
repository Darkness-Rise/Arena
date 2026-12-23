package com.sindako.fararena

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/**
 * Pantalla de **Equipamiento** con 3 casillas:
 * 1. Arma principal (`PRIMARY`): selector por categorías (`Rifles de asalto`, `SMG`, `Escopetas`, `Francotiradores`)
 * 2. Arma secundaria (`SECONDARY`): selector por categorías (`Rifles de asalto`, `SMG`, `Escopetas`, `Francotiradores`)
 * 3. Cuerpo a cuerpo / Pistola (`MELEE_OR_PISTOL`): `Beretta`, `Puño limpio`, `Karambit`, `Cuchillo militar`
 *
 * Persiste en [LoadoutPrefs] (`far_arena_loadout`) manteniendo separación total de [SkinActivity].
 */
class LoadoutActivity : Activity() {

    private lateinit var currentSummary: TextView
    private lateinit var previewContainer: LinearLayout

    private lateinit var slot1Kind: TextView
    private lateinit var slot1Name: TextView
    private lateinit var slot1Stats: TextView
    private lateinit var btnSlot1Active: Button

    private lateinit var slot2Kind: TextView
    private lateinit var slot2Name: TextView
    private lateinit var slot2Stats: TextView
    private lateinit var btnSlot2Active: Button

    private lateinit var slot3Kind: TextView
    private lateinit var slot3Name: TextView
    private lateinit var slot3Stats: TextView
    private lateinit var btnSlot3Active: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContentView(R.layout.activity_loadout)

        currentSummary = findViewById(R.id.tv_loadout_current)
        previewContainer = findViewById(R.id.layout_loadout_preview)

        slot1Kind = findViewById(R.id.tv_slot1_kind)
        slot1Name = findViewById(R.id.tv_slot1_name)
        slot1Stats = findViewById(R.id.tv_slot1_stats)
        btnSlot1Active = findViewById(R.id.btn_slot1_active)

        slot2Kind = findViewById(R.id.tv_slot2_kind)
        slot2Name = findViewById(R.id.tv_slot2_name)
        slot2Stats = findViewById(R.id.tv_slot2_stats)
        btnSlot2Active = findViewById(R.id.btn_slot2_active)

        slot3Kind = findViewById(R.id.tv_slot3_kind)
        slot3Name = findViewById(R.id.tv_slot3_name)
        slot3Stats = findViewById(R.id.tv_slot3_stats)
        btnSlot3Active = findViewById(R.id.btn_slot3_active)

        findViewById<View>(R.id.card_slot_primary).setOnClickListener {
            openSlotPickerDialog(WeaponSlot.PRIMARY)
        }
        findViewById<Button>(R.id.btn_slot1_pick).setOnClickListener {
            openSlotPickerDialog(WeaponSlot.PRIMARY)
        }
        btnSlot1Active.setOnClickListener {
            LoadoutPrefs.setActiveSlot(this, WeaponSlot.PRIMARY.slotIndex)
            renderLoadout()
        }

        findViewById<View>(R.id.card_slot_secondary).setOnClickListener {
            openSlotPickerDialog(WeaponSlot.SECONDARY)
        }
        findViewById<Button>(R.id.btn_slot2_pick).setOnClickListener {
            openSlotPickerDialog(WeaponSlot.SECONDARY)
        }
        btnSlot2Active.setOnClickListener {
            LoadoutPrefs.setActiveSlot(this, WeaponSlot.SECONDARY.slotIndex)
            renderLoadout()
        }

        findViewById<View>(R.id.card_slot_melee_pistol).setOnClickListener {
            openSlotPickerDialog(WeaponSlot.MELEE_OR_PISTOL)
        }
        findViewById<Button>(R.id.btn_slot3_pick).setOnClickListener {
            openSlotPickerDialog(WeaponSlot.MELEE_OR_PISTOL)
        }
        btnSlot3Active.setOnClickListener {
            LoadoutPrefs.setActiveSlot(this, WeaponSlot.MELEE_OR_PISTOL.slotIndex)
            renderLoadout()
        }

        findViewById<Button>(R.id.btn_loadout_reset).setOnClickListener {
            LoadoutPrefs.resetDefaults(this)
            renderLoadout()
            Toast.makeText(this, "Loadout restablecido (M16 · MP5K · Beretta)", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.btn_loadout_back).setOnClickListener {
            finish()
        }

        renderLoadout()
        applyImmersiveFullscreen()
    }

    private fun renderLoadout() {
        val snapshot = LoadoutPrefs.loadWeaponsSnapshot(this)
        val primary = snapshot.weaponForSlot(0)
        val secondary = snapshot.weaponForSlot(1)
        val slot3 = snapshot.weaponForSlot(2)
        val activeSlot = snapshot.activeSlot.coerceIn(0, 2)
        val activeDef = snapshot.weaponForSlot(activeSlot)

        currentSummary.text =
            "1) ${primary.displayName}  ·  2) ${secondary.displayName}  ·  3) ${slot3.displayName}"

        bindSlotCard(primary, slot1Kind, slot1Name, slot1Stats, btnSlot1Active, activeSlot == 0)
        bindSlotCard(secondary, slot2Kind, slot2Name, slot2Stats, btnSlot2Active, activeSlot == 1)
        bindSlotCard(slot3, slot3Kind, slot3Name, slot3Stats, btnSlot3Active, activeSlot == 2)

        renderPreviewCard(activeSlot, activeDef)
    }

    private fun bindSlotCard(
        weapon: WeaponDefinition,
        kindView: TextView,
        nameView: TextView,
        statsView: TextView,
        activeBtn: Button,
        isInitialActive: Boolean
    ) {
        kindView.text = weapon.badgeLabel()
        if (weapon.isMelee) {
            kindView.setBackgroundColor(Color.rgb(45, 43, 140))
            kindView.setTextColor(Color.WHITE)
        } else {
            kindView.setBackgroundColor(Color.rgb(32, 34, 48))
            kindView.setTextColor(Color.rgb(208, 214, 228))
        }
        nameView.text = weapon.displayName
        statsView.text = "${weapon.statsLabel()} · ${weapon.summary}"

        if (isInitialActive) {
            activeBtn.text = "INICIAL"
            activeBtn.setBackgroundResource(R.drawable.bg_menu_button_primary)
            activeBtn.setTextColor(Color.WHITE)
        } else {
            activeBtn.text = "Equipar al iniciar"
            activeBtn.setBackgroundResource(R.drawable.bg_menu_button_secondary)
            activeBtn.setTextColor(Color.rgb(208, 214, 228))
        }
    }

    private fun renderPreviewCard(activeSlot: Int, weapon: WeaponDefinition) {
        previewContainer.removeAllViews()

        previewContainer.addView(
            TextView(this).apply {
                text = "Casilla inicial al entrar a partida (${WeaponSlot.fromIndex(activeSlot).shortTag}): ${weapon.displayName}"
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            }
        )

        val dmgPct = (weapon.damage / 85f).coerceIn(0.15f, 1f)
        val fireRatePct = (0.09f / weapon.cooldownSec.coerceAtLeast(0.09f)).coerceIn(0.12f, 1f)
        val rangePct = (weapon.effectiveRange / 75f).coerceIn(0.10f, 1f)

        addStatBar(previewContainer, "Daño (${weapon.damage})", dmgPct, Color.rgb(228, 92, 82))
        addStatBar(previewContainer, "Cadencia", fireRatePct, Color.rgb(92, 168, 240))
        addStatBar(
            previewContainer,
            if (weapon.isMelee) "Alcance (${weapon.effectiveRange}m)" else "Alcance (${weapon.effectiveRange.toInt()}m)",
            rangePct,
            Color.rgb(122, 232, 148)
        )
    }

    private fun openSlotPickerDialog(slot: WeaponSlot) {
        if (isFinishing) return
        when (slot) {
            WeaponSlot.PRIMARY, WeaponSlot.SECONDARY -> openCategoryPickerDialog(slot)
            WeaponSlot.MELEE_OR_PISTOL -> openMeleeOrPistolPickerDialog()
        }
    }

    private fun openCategoryPickerDialog(slot: WeaponSlot) {
        if (isFinishing) return
        val currentId = when (slot) {
            WeaponSlot.PRIMARY -> LoadoutPrefs.getPrimaryWeaponId(this)
            WeaponSlot.SECONDARY -> LoadoutPrefs.getSecondaryWeaponId(this)
            WeaponSlot.MELEE_OR_PISTOL -> LoadoutPrefs.getMeleeOrPistolId(this)
        }
        val currentWeapon = WeaponCatalog.resolveForSlot(slot, currentId)
        val categories = WeaponCategory.ALL

        val labels = Array(categories.size) { idx ->
            val cat = categories[idx]
            val mark = if (currentWeapon.category == cat) "✓ " else ""
            val weapons = WeaponCatalog.entriesForCategory(cat)
            val preview = weapons.joinToString(" / ") { it.displayName }
            "$mark${cat.displayName}\n$preview"
        }

        AlertDialog.Builder(this)
            .setTitle("${slot.title} · Categorías")
            .setItems(labels) { _, which ->
                openCategoryWeaponsDialog(slot, categories[which])
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun openCategoryWeaponsDialog(slot: WeaponSlot, category: WeaponCategory) {
        if (isFinishing) return
        val options = WeaponCatalog.entriesForCategory(category)
        val currentId = when (slot) {
            WeaponSlot.PRIMARY -> LoadoutPrefs.getPrimaryWeaponId(this)
            WeaponSlot.SECONDARY -> LoadoutPrefs.getSecondaryWeaponId(this)
            WeaponSlot.MELEE_OR_PISTOL -> LoadoutPrefs.getMeleeOrPistolId(this)
        }

        val labels = Array(options.size) { idx ->
            val w = options[idx]
            val mark = if (w.id == currentId) "✓ " else ""
            "$mark${w.displayName}\nDaño ${w.damage} · Cargador ${w.magSize} · Alcance ${w.effectiveRange.toInt()}m"
        }

        AlertDialog.Builder(this)
            .setTitle("${slot.title} · ${category.displayName}")
            .setItems(labels) { _, which ->
                val chosen = options[which]
                LoadoutPrefs.setWeaponForSlot(this, slot, chosen.id)
                renderLoadout()
            }
            .setNeutralButton("Categorías") { _, _ ->
                openCategoryPickerDialog(slot)
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun openMeleeOrPistolPickerDialog() {
        if (isFinishing) return
        val options = WeaponCatalog.MELEE_OR_PISTOL_WEAPONS
        val currentId = LoadoutPrefs.getMeleeOrPistolId(this)

        val labels = Array(options.size) { idx ->
            val w = options[idx]
            val mark = if (w.id == currentId) "✓ " else ""
            "$mark${w.displayName}\n${w.statsLabel()}"
        }

        AlertDialog.Builder(this)
            .setTitle(WeaponSlot.MELEE_OR_PISTOL.title)
            .setItems(labels) { _, which ->
                val chosen = options[which]
                LoadoutPrefs.setMeleeOrPistolId(this, chosen.id)
                renderLoadout()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun addStatBar(parent: LinearLayout, label: String, ratio: Float, barColor: Int) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(
            TextView(this).apply {
                text = label
                setTextColor(Color.rgb(168, 178, 198))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            },
            LinearLayout.LayoutParams(dpToPx(112f), LinearLayout.LayoutParams.WRAP_CONTENT)
        )

        val track = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.rgb(38, 40, 48))
        }
        track.addView(View(this).apply { setBackgroundColor(barColor) }, LinearLayout.LayoutParams(0, dpToPx(6f), ratio))
        track.addView(View(this), LinearLayout.LayoutParams(0, dpToPx(6f), (1f - ratio).coerceAtLeast(0.01f)))
        row.addView(track, LinearLayout.LayoutParams(0, dpToPx(6f), 1f))

        parent.addView(
            row,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dpToPx(6f) }
        )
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
        renderLoadout()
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
}
