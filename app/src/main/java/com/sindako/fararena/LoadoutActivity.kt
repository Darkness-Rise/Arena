package com.sindako.fararena

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.Button
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast

/**
 * Pantalla general de **Equipamiento** con estética táctica flotante estilo Blood Strike
 * sobre el visor 3D interactivo ([WeaponShowcase3dView]).
 *
 * Sincroniza directamente con [LoadoutPrefs] (`far_arena_loadout`), el botón `CAMBIAR ARMA`
 * del HUD, la casilla inicial (`1, 2, 3`) y el perfil LAN.
 */
class LoadoutActivity : Activity() {

    private var weaponStage: WeaponShowcase3dView? = null
    private var isStageResumed: Boolean = false
    private var focusedSlot: Int = 0

    private lateinit var tvSummary: TextView
    private lateinit var btnBack: Button
    private lateinit var btnReset: Button

    private lateinit var cardSlot1: View
    private lateinit var accentSlot1: View
    private lateinit var silSlot1: WeaponSilhouetteView
    private lateinit var slot1Initial: TextView
    private lateinit var slot1Name: TextView
    private lateinit var slot1Stats: TextView

    private lateinit var cardSlot2: View
    private lateinit var accentSlot2: View
    private lateinit var silSlot2: WeaponSilhouetteView
    private lateinit var slot2Initial: TextView
    private lateinit var slot2Name: TextView
    private lateinit var slot2Stats: TextView

    private lateinit var cardSlot3: View
    private lateinit var accentSlot3: View
    private lateinit var silSlot3: WeaponSilhouetteView
    private lateinit var slot3Initial: TextView
    private lateinit var slot3Name: TextView
    private lateinit var slot3Stats: TextView

    private lateinit var btnQuickSlot1: Button
    private lateinit var btnQuickSlot2: Button
    private lateinit var btnQuickSlot3: Button

    private lateinit var rowQuickPreview1: View
    private lateinit var rowQuickPreview2: View
    private lateinit var rowQuickPreview3: View
    private lateinit var tvQuickPreview1: TextView
    private lateinit var tvQuickPreview2: TextView
    private lateinit var tvQuickPreview3: TextView

    private lateinit var tvFocusTitle: TextView
    private lateinit var pbFocusDamage: ProgressBar
    private lateinit var pbFocusFireRate: ProgressBar
    private lateinit var pbFocusRange: ProgressBar
    private lateinit var tvFocusDamage: TextView
    private lateinit var tvFocusFireRate: TextView
    private lateinit var tvFocusRange: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        SoundManager.acquire(this)
        setContentView(R.layout.activity_loadout)

        weaponStage = findViewById(R.id.loadout_weapon_stage)
        // Encuadrar el arma justo en el hueco central libre entre la columna izq y el panel der
        weaponStage?.setStageFraming(offsetX = 0.07f, offsetY = 0.0f, distanceMult = 1.38f)

        tvSummary = findViewById(R.id.tv_loadout_current)
        btnReset = findViewById(R.id.btn_loadout_reset)
        btnBack = findViewById(R.id.btn_loadout_back)

        cardSlot1 = findViewById(R.id.card_slot_primary)
        accentSlot1 = findViewById(R.id.view_slot1_accent)
        silSlot1 = findViewById(R.id.sil_slot1)
        slot1Initial = findViewById(R.id.tv_slot1_initial)
        slot1Name = findViewById(R.id.tv_slot1_name)
        slot1Stats = findViewById(R.id.tv_slot1_stats)

        cardSlot2 = findViewById(R.id.card_slot_secondary)
        accentSlot2 = findViewById(R.id.view_slot2_accent)
        silSlot2 = findViewById(R.id.sil_slot2)
        slot2Initial = findViewById(R.id.tv_slot2_initial)
        slot2Name = findViewById(R.id.tv_slot2_name)
        slot2Stats = findViewById(R.id.tv_slot2_stats)

        cardSlot3 = findViewById(R.id.card_slot_melee_pistol)
        accentSlot3 = findViewById(R.id.view_slot3_accent)
        silSlot3 = findViewById(R.id.sil_slot3)
        slot3Initial = findViewById(R.id.tv_slot3_initial)
        slot3Name = findViewById(R.id.tv_slot3_name)
        slot3Stats = findViewById(R.id.tv_slot3_stats)

        btnQuickSlot1 = findViewById(R.id.btn_quick_slot_1)
        btnQuickSlot2 = findViewById(R.id.btn_quick_slot_2)
        btnQuickSlot3 = findViewById(R.id.btn_quick_slot_3)

        rowQuickPreview1 = findViewById(R.id.row_quick_preview_1)
        rowQuickPreview2 = findViewById(R.id.row_quick_preview_2)
        rowQuickPreview3 = findViewById(R.id.row_quick_preview_3)
        tvQuickPreview1 = findViewById(R.id.tv_quick_preview_1)
        tvQuickPreview2 = findViewById(R.id.tv_quick_preview_2)
        tvQuickPreview3 = findViewById(R.id.tv_quick_preview_3)

        tvFocusTitle = findViewById(R.id.tv_focus_weapon_title)
        pbFocusDamage = findViewById(R.id.pb_focus_damage)
        pbFocusFireRate = findViewById(R.id.pb_focus_fire_rate)
        pbFocusRange = findViewById(R.id.pb_focus_range)
        tvFocusDamage = findViewById(R.id.tv_focus_damage)
        tvFocusFireRate = findViewById(R.id.tv_focus_fire_rate)
        tvFocusRange = findViewById(R.id.tv_focus_range)

        focusedSlot = LoadoutPrefs.getActiveSlot(this)

        cardSlot1.setOnClickListener { SoundManager.playUiClick(); openWeaponPicker(WeaponSlot.PRIMARY) }
        findViewById<Button>(R.id.btn_slot1_pick).setOnClickListener { SoundManager.playUiClick(); openWeaponPicker(WeaponSlot.PRIMARY) }

        cardSlot2.setOnClickListener { SoundManager.playUiClick(); openWeaponPicker(WeaponSlot.SECONDARY) }
        findViewById<Button>(R.id.btn_slot2_pick).setOnClickListener { SoundManager.playUiClick(); openWeaponPicker(WeaponSlot.SECONDARY) }

        cardSlot3.setOnClickListener { SoundManager.playUiClick(); openWeaponPicker(WeaponSlot.MELEE_OR_PISTOL) }
        findViewById<Button>(R.id.btn_slot3_pick).setOnClickListener { SoundManager.playUiClick(); openWeaponPicker(WeaponSlot.MELEE_OR_PISTOL) }

        btnQuickSlot1.setOnClickListener { SoundManager.playUiClick(); selectInitialSlot(WeaponSlot.PRIMARY.slotIndex) }
        btnQuickSlot2.setOnClickListener { SoundManager.playUiClick(); selectInitialSlot(WeaponSlot.SECONDARY.slotIndex) }
        btnQuickSlot3.setOnClickListener { SoundManager.playUiClick(); selectInitialSlot(WeaponSlot.MELEE_OR_PISTOL.slotIndex) }

        rowQuickPreview1.setOnClickListener { SoundManager.playUiClick(); focusSlotPreview(0) }
        rowQuickPreview2.setOnClickListener { SoundManager.playUiClick(); focusSlotPreview(1) }
        rowQuickPreview3.setOnClickListener { SoundManager.playUiClick(); focusSlotPreview(2) }

        btnReset.setOnClickListener {
            SoundManager.playUiClick()
            LoadoutPrefs.resetDefaults(this)
            focusedSlot = 0
            renderLoadout()
            Toast.makeText(this, "Loadout restablecido (M16 · MP5K · Beretta)", Toast.LENGTH_SHORT).show()
        }
        btnBack.setOnClickListener {
            SoundManager.playUiClick()
            finish()
        }

        renderLoadout()
        applyImmersiveFullscreen()
    }

    private fun selectInitialSlot(slotIndex: Int) {
        LoadoutPrefs.setActiveSlot(this, slotIndex)
        focusedSlot = slotIndex.coerceIn(0, 2)
        renderLoadout()
    }

    private fun focusSlotPreview(slotIndex: Int) {
        focusedSlot = slotIndex.coerceIn(0, 2)
        renderLoadout()
    }

    private fun renderLoadout() {
        val snapshot = LoadoutPrefs.loadWeaponsSnapshot(this)
        val primary = snapshot.weaponForSlot(0)
        val secondary = snapshot.weaponForSlot(1)
        val slot3 = snapshot.weaponForSlot(2)
        val activeSlot = snapshot.activeSlot.coerceIn(0, 2)
        val safeFocus = focusedSlot.coerceIn(0, 2)

        tvSummary.text =
            "1 · ${primary.displayName}  |  2 · ${secondary.displayName}  |  3 · ${slot3.displayName}"

        bindSlotCard(primary, cardSlot1, accentSlot1, silSlot1, slot1Initial, slot1Name, slot1Stats, activeSlot == 0, safeFocus == 0)
        bindSlotCard(secondary, cardSlot2, accentSlot2, silSlot2, slot2Initial, slot2Name, slot2Stats, activeSlot == 1, safeFocus == 1)
        bindSlotCard(slot3, cardSlot3, accentSlot3, silSlot3, slot3Initial, slot3Name, slot3Stats, activeSlot == 2, safeFocus == 2)

        bindQuickSlotButton(btnQuickSlot1, activeSlot == 0)
        bindQuickSlotButton(btnQuickSlot2, activeSlot == 1)
        bindQuickSlotButton(btnQuickSlot3, activeSlot == 2)

        bindQuickPreviewRow(rowQuickPreview1, tvQuickPreview1, primary.displayName, safeFocus == 0, activeSlot == 0)
        bindQuickPreviewRow(rowQuickPreview2, tvQuickPreview2, secondary.displayName, safeFocus == 1, activeSlot == 1)
        bindQuickPreviewRow(rowQuickPreview3, tvQuickPreview3, slot3.displayName, safeFocus == 2, activeSlot == 2)

        val focusedWeapon = when (safeFocus) {
            1 -> secondary
            2 -> slot3
            else -> primary
        }
        val focusSlotTag = WeaponSlot.fromIndex(safeFocus).shortTag
        tvFocusTitle.text = "$focusSlotTag · ${focusedWeapon.displayName}"
        pbFocusDamage.progress = focusedWeapon.statDamage.coerceIn(0, 100)
        tvFocusDamage.text = "${focusedWeapon.damageBase}"

        pbFocusFireRate.progress = focusedWeapon.statFireRate.coerceIn(0, 100)
        tvFocusFireRate.text = "${focusedWeapon.fireRateRpm}"

        pbFocusRange.progress = focusedWeapon.statRange.coerceIn(0, 100)
        tvFocusRange.text = if (focusedWeapon.isMelee) {
            "${focusedWeapon.effectiveRange}m"
        } else {
            "${focusedWeapon.effectiveRange.toInt()}m"
        }

        weaponStage?.setWeapon(focusedWeapon.id)
    }

    private fun bindSlotCard(
        weapon: WeaponDefinition,
        cardView: View,
        accentView: View,
        silhouette: WeaponSilhouetteView,
        initialBadge: TextView,
        nameView: TextView,
        statsView: TextView,
        isInitialActive: Boolean,
        isFocused: Boolean
    ) {
        cardView.setBackgroundResource(
            if (isInitialActive || isFocused) R.drawable.bg_loadout_card_active else R.drawable.bg_loadout_card
        )
        accentView.setBackgroundColor(
            when {
                isInitialActive -> Color.rgb(122, 119, 240)
                isFocused -> Color.rgb(92, 168, 240)
                else -> Color.rgb(58, 66, 96)
            }
        )
        silhouette.setWeapon(weapon, highlighted = isInitialActive || isFocused)
        initialBadge.visibility = if (isInitialActive) View.VISIBLE else View.GONE
        nameView.text = weapon.displayName
        statsView.text = if (weapon.isMelee) {
            "${weapon.badgeLabel()} · ${weapon.damageBase} DMG · ${weapon.effectiveRange}m"
        } else {
            "${weapon.badgeLabel()} · ${weapon.damageBase} DMG · ${weapon.magSize} balas"
        }
    }

    private fun bindQuickSlotButton(btn: Button, selected: Boolean) {
        btn.setBackgroundResource(
            if (selected) R.drawable.bg_armory_tab_selected else R.drawable.bg_armory_tab_normal
        )
        btn.setTextColor(if (selected) Color.WHITE else Color.rgb(208, 214, 228))
    }

    private fun bindQuickPreviewRow(
        row: View,
        nameView: TextView,
        weaponName: String,
        isFocused: Boolean,
        isInitial: Boolean
    ) {
        row.setBackgroundResource(
            when {
                isFocused -> R.drawable.bg_armory_item_selected
                isInitial -> R.drawable.bg_armory_item_equipped
                else -> R.drawable.bg_armory_item_normal
            }
        )
        nameView.text = weaponName
        nameView.setTextColor(if (isFocused || isInitial) Color.WHITE else Color.rgb(208, 214, 228))
    }

    private fun openWeaponPicker(slot: WeaponSlot) {
        if (isFinishing) return
        focusedSlot = slot.slotIndex
        val intent = Intent(this, WeaponPickerActivity::class.java).apply {
            putExtra(WeaponPickerActivity.EXTRA_SLOT_INDEX, slot.slotIndex)
        }
        startActivity(intent)
    }

    override fun onStart() {
        super.onStart()
        SoundManager.onMenuActivityStarted()
    }

    override fun onResume() {
        super.onResume()
        applyImmersiveFullscreen()
        SoundManager.onMenuActivityResumed(this)
        renderLoadout()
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
}
