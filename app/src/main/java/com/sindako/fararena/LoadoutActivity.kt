package com.sindako.fararena

import android.app.Activity
import android.content.Intent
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
 * Pantalla de **Equipamiento** horizontal (API 19) con 3 casillas:
 * 1. Arma principal (`PRIMARY`)
 * 2. Arma secundaria (`SECONDARY`)
 * 3. Cuerpo a cuerpo / Pistola (`MELEE_OR_PISTOL`)
 *
 * Al pulsar **Cambiar** (o cualquier tarjeta) abre [WeaponPickerActivity] a pantalla completa.
 * Persiste en [LoadoutPrefs] (`far_arena_loadout`) manteniendo separación total de [SkinActivity].
 */
class LoadoutActivity : Activity() {

    private lateinit var tvSummary: TextView
    private lateinit var previewContainer: LinearLayout
    private lateinit var btnBack: Button
    private lateinit var btnReset: Button

    private lateinit var cardSlot1: View
    private lateinit var accentSlot1: View
    private lateinit var slot1Kind: TextView
    private lateinit var slot1Initial: TextView
    private lateinit var slot1Name: TextView
    private lateinit var slot1Stats: TextView

    private lateinit var cardSlot2: View
    private lateinit var accentSlot2: View
    private lateinit var slot2Kind: TextView
    private lateinit var slot2Initial: TextView
    private lateinit var slot2Name: TextView
    private lateinit var slot2Stats: TextView

    private lateinit var cardSlot3: View
    private lateinit var accentSlot3: View
    private lateinit var slot3Kind: TextView
    private lateinit var slot3Initial: TextView
    private lateinit var slot3Name: TextView
    private lateinit var slot3Stats: TextView

    private lateinit var btnQuickSlot1: Button
    private lateinit var btnQuickSlot2: Button
    private lateinit var btnQuickSlot3: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContentView(R.layout.activity_loadout)

        tvSummary = findViewById(R.id.tv_loadout_current)
        previewContainer = findViewById(R.id.layout_loadout_preview)
        btnReset = findViewById(R.id.btn_loadout_reset)
        btnBack = findViewById(R.id.btn_loadout_back)

        cardSlot1 = findViewById(R.id.card_slot_primary)
        accentSlot1 = findViewById(R.id.view_slot1_accent)
        slot1Kind = findViewById(R.id.tv_slot1_kind)
        slot1Initial = findViewById(R.id.tv_slot1_initial)
        slot1Name = findViewById(R.id.tv_slot1_name)
        slot1Stats = findViewById(R.id.tv_slot1_stats)

        cardSlot2 = findViewById(R.id.card_slot_secondary)
        accentSlot2 = findViewById(R.id.view_slot2_accent)
        slot2Kind = findViewById(R.id.tv_slot2_kind)
        slot2Initial = findViewById(R.id.tv_slot2_initial)
        slot2Name = findViewById(R.id.tv_slot2_name)
        slot2Stats = findViewById(R.id.tv_slot2_stats)

        cardSlot3 = findViewById(R.id.card_slot_melee_pistol)
        accentSlot3 = findViewById(R.id.view_slot3_accent)
        slot3Kind = findViewById(R.id.tv_slot3_kind)
        slot3Initial = findViewById(R.id.tv_slot3_initial)
        slot3Name = findViewById(R.id.tv_slot3_name)
        slot3Stats = findViewById(R.id.tv_slot3_stats)

        btnQuickSlot1 = findViewById(R.id.btn_quick_slot_1)
        btnQuickSlot2 = findViewById(R.id.btn_quick_slot_2)
        btnQuickSlot3 = findViewById(R.id.btn_quick_slot_3)

        cardSlot1.setOnClickListener { openWeaponPicker(WeaponSlot.PRIMARY) }
        findViewById<Button>(R.id.btn_slot1_pick).setOnClickListener { openWeaponPicker(WeaponSlot.PRIMARY) }

        cardSlot2.setOnClickListener { openWeaponPicker(WeaponSlot.SECONDARY) }
        findViewById<Button>(R.id.btn_slot2_pick).setOnClickListener { openWeaponPicker(WeaponSlot.SECONDARY) }

        cardSlot3.setOnClickListener { openWeaponPicker(WeaponSlot.MELEE_OR_PISTOL) }
        findViewById<Button>(R.id.btn_slot3_pick).setOnClickListener { openWeaponPicker(WeaponSlot.MELEE_OR_PISTOL) }

        btnQuickSlot1.setOnClickListener { selectInitialSlot(WeaponSlot.PRIMARY.slotIndex) }
        btnQuickSlot2.setOnClickListener { selectInitialSlot(WeaponSlot.SECONDARY.slotIndex) }
        btnQuickSlot3.setOnClickListener { selectInitialSlot(WeaponSlot.MELEE_OR_PISTOL.slotIndex) }

        btnReset.setOnClickListener {
            LoadoutPrefs.resetDefaults(this)
            renderLoadout()
            Toast.makeText(this, "Loadout restablecido (M16 · MP5K · Beretta)", Toast.LENGTH_SHORT).show()
        }
        btnBack.setOnClickListener {
            finish()
        }

        renderLoadout()
        applyImmersiveFullscreen()
    }

    private fun selectInitialSlot(slotIndex: Int) {
        LoadoutPrefs.setActiveSlot(this, slotIndex)
        renderLoadout()
    }

    private fun renderLoadout() {
        val snapshot = LoadoutPrefs.loadWeaponsSnapshot(this)
        val primary = snapshot.weaponForSlot(0)
        val secondary = snapshot.weaponForSlot(1)
        val slot3 = snapshot.weaponForSlot(2)
        val activeSlot = snapshot.activeSlot.coerceIn(0, 2)

        tvSummary.text =
            "1 · ${primary.displayName}   |   2 · ${secondary.displayName}   |   3 · ${slot3.displayName}"

        bindSlotCard(
            weapon = primary,
            cardView = cardSlot1,
            accentView = accentSlot1,
            kindView = slot1Kind,
            initialBadge = slot1Initial,
            nameView = slot1Name,
            statsView = slot1Stats,
            isInitialActive = activeSlot == 0
        )
        bindSlotCard(
            weapon = secondary,
            cardView = cardSlot2,
            accentView = accentSlot2,
            kindView = slot2Kind,
            initialBadge = slot2Initial,
            nameView = slot2Name,
            statsView = slot2Stats,
            isInitialActive = activeSlot == 1
        )
        bindSlotCard(
            weapon = slot3,
            cardView = cardSlot3,
            accentView = accentSlot3,
            kindView = slot3Kind,
            initialBadge = slot3Initial,
            nameView = slot3Name,
            statsView = slot3Stats,
            isInitialActive = activeSlot == 2
        )

        bindQuickSlotButton(btnQuickSlot1, activeSlot == 0)
        bindQuickSlotButton(btnQuickSlot2, activeSlot == 1)
        bindQuickSlotButton(btnQuickSlot3, activeSlot == 2)

        renderRightSummaryPanel(activeSlot, primary, secondary, slot3)
    }

    private fun bindSlotCard(
        weapon: WeaponDefinition,
        cardView: View,
        accentView: View,
        kindView: TextView,
        initialBadge: TextView,
        nameView: TextView,
        statsView: TextView,
        isInitialActive: Boolean
    ) {
        cardView.setBackgroundResource(
            if (isInitialActive) R.drawable.bg_loadout_card_active else R.drawable.bg_loadout_card
        )
        accentView.setBackgroundColor(
            if (isInitialActive) Color.rgb(45, 43, 140) else Color.rgb(38, 40, 54)
        )
        initialBadge.visibility = if (isInitialActive) View.VISIBLE else View.GONE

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
    }

    private fun bindQuickSlotButton(btn: Button, selected: Boolean) {
        btn.setBackgroundResource(
            if (selected) R.drawable.bg_armory_tab_selected else R.drawable.bg_armory_tab_normal
        )
        btn.setTextColor(if (selected) Color.WHITE else Color.rgb(208, 214, 228))
    }

    private fun renderRightSummaryPanel(
        activeSlot: Int,
        primary: WeaponDefinition,
        secondary: WeaponDefinition,
        slot3: WeaponDefinition
    ) {
        previewContainer.removeAllViews()

        val activeDef = when (activeSlot) {
            1 -> secondary
            2 -> slot3
            else -> primary
        }

        previewContainer.addView(
            TextView(this).apply {
                text = "SET ACTIVO (${WeaponSlot.fromIndex(activeSlot).shortTag}: ${activeDef.displayName})"
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                paint.isFakeBoldText = true
            }
        )

        addSetLine("1·P", primary.displayName, activeSlot == 0)
        addSetLine("2·S", secondary.displayName, activeSlot == 1)
        addSetLine("3·C", slot3.displayName, activeSlot == 2)

        addStatBar("Daño (${activeDef.damageBase})", activeDef.statDamage / 100f, Color.rgb(228, 92, 82))
        addStatBar("Cadencia", activeDef.statFireRate / 100f, Color.rgb(92, 168, 240))
        addStatBar(
            if (activeDef.isMelee) "Alcance (${activeDef.effectiveRange}m)" else "Alcance (${activeDef.effectiveRange.toInt()}m)",
            activeDef.statRange / 100f,
            Color.rgb(122, 232, 148)
        )
    }

    private fun addSetLine(slotTag: String, weaponName: String, isActive: Boolean) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpToPx(6f), dpToPx(3f), dpToPx(6f), dpToPx(3f))
            setBackgroundColor(if (isActive) Color.rgb(27, 28, 52) else Color.rgb(22, 23, 30))
        }
        row.addView(
            TextView(this).apply {
                text = slotTag
                setTextColor(if (isActive) Color.rgb(150, 147, 255) else Color.rgb(156, 168, 194))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                paint.isFakeBoldText = true
            },
            LinearLayout.LayoutParams(dpToPx(34f), LinearLayout.LayoutParams.WRAP_CONTENT)
        )
        row.addView(
            TextView(this).apply {
                text = weaponName
                setTextColor(if (isActive) Color.WHITE else Color.rgb(208, 214, 228))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                paint.isFakeBoldText = isActive
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        previewContainer.addView(
            row,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dpToPx(4f) }
        )
    }

    private fun addStatBar(label: String, ratio: Float, barColor: Int) {
        val safeRatio = ratio.coerceIn(0.08f, 1f)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(
            TextView(this).apply {
                text = label
                setTextColor(Color.rgb(168, 178, 198))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            },
            LinearLayout.LayoutParams(dpToPx(92f), LinearLayout.LayoutParams.WRAP_CONTENT)
        )

        val track = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.rgb(34, 36, 48))
        }
        track.addView(View(this).apply { setBackgroundColor(barColor) }, LinearLayout.LayoutParams(0, dpToPx(6f), safeRatio))
        track.addView(View(this), LinearLayout.LayoutParams(0, dpToPx(6f), (1f - safeRatio).coerceAtLeast(0.01f)))
        row.addView(track, LinearLayout.LayoutParams(0, dpToPx(6f), 1f))

        previewContainer.addView(
            row,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dpToPx(6f) }
        )
    }

    private fun openWeaponPicker(slot: WeaponSlot) {
        if (isFinishing) return
        val intent = Intent(this, WeaponPickerActivity::class.java).apply {
            putExtra(WeaponPickerActivity.EXTRA_SLOT_INDEX, slot.slotIndex)
        }
        startActivity(intent)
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
