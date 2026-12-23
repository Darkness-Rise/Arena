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
import android.widget.TextView

class LoadoutActivity : Activity() {

    private var showingWeapons: Boolean = true
    private lateinit var tabWeaponsBtn: Button
    private lateinit var tabSkinsBtn: Button
    private lateinit var currentSummary: TextView
    private lateinit var itemsContainer: LinearLayout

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
        val selectedWeapon = GamePrefs.getWeaponId(this)
        val selectedSkin = GamePrefs.getSkinId(this)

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
            "Equipado: ${GamePrefs.WEAPON_NAMES[selectedWeapon]}  ·  ${GamePrefs.SKIN_NAMES[selectedSkin]}"

        itemsContainer.removeAllViews()
        if (showingWeapons) {
            for (i in GamePrefs.WEAPON_NAMES.indices) {
                addSelectableCard(
                    title = GamePrefs.WEAPON_NAMES[i],
                    subtitle = GamePrefs.WEAPON_STATS[i],
                    selected = i == selectedWeapon,
                    swatchColor = null
                ) {
                    GamePrefs.setWeaponId(this, i)
                    renderTab()
                }
            }
        } else {
            for (i in GamePrefs.SKIN_NAMES.indices) {
                val swatch = Color.rgb(
                    (GamePrefs.SKIN_R[i] * 255f).toInt(),
                    (GamePrefs.SKIN_G[i] * 255f).toInt(),
                    (GamePrefs.SKIN_B[i] * 255f).toInt()
                )
                addSelectableCard(
                    title = GamePrefs.SKIN_NAMES[i],
                    subtitle = GamePrefs.SKIN_DESCS[i],
                    selected = i == selectedSkin,
                    swatchColor = swatch
                ) {
                    GamePrefs.setSkinId(this, i)
                    renderTab()
                }
            }
        }
    }

    private fun addSelectableCard(
        title: String,
        subtitle: String,
        selected: Boolean,
        swatchColor: Int?,
        onSelect: () -> Unit
    ) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(if (selected) Color.rgb(30, 30, 68) else COLOR_SURFACE)
            val padH = dpToPx(14f)
            val padV = dpToPx(12f)
            setPadding(padH, padV, padH, padV)
            setOnClickListener { onSelect() }
        }

        if (swatchColor != null) {
            val swatch = View(this).apply {
                setBackgroundColor(swatchColor)
            }
            val size = dpToPx(34f)
            row.addView(
                swatch,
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

    private companion object {
        val COLOR_ACCENT: Int = Color.rgb(45, 43, 140)
        val COLOR_SURFACE: Int = Color.rgb(26, 27, 24)
        val COLOR_MUTED: Int = Color.rgb(208, 214, 228)
    }
}
