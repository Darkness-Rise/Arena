package com.sindako.fararena

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.RadioGroup
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

/**
 * Pantalla centralizada de Ajustes con 4 secciones (`Controles`, `Gráficos`, `Red LAN`, `Audio`)
 * respaldada por [SettingsPrefs]. Compatible con Android 4.4.2 (API 19).
 */
class SettingsActivity : Activity() {

    private lateinit var tabControls: Button
    private lateinit var tabGraphics: Button
    private lateinit var tabNetwork: Button
    private lateinit var tabAudio: Button

    private lateinit var sectionControls: View
    private lateinit var sectionGraphics: View
    private lateinit var sectionNetwork: View
    private lateinit var sectionAudio: View

    private lateinit var sensLabel: TextView
    private lateinit var sensSeek: SeekBar
    private lateinit var adsSensLabel: TextView
    private lateinit var adsSensSeek: SeekBar
    private lateinit var dzLabel: TextView
    private lateinit var dzSeek: SeekBar
    private lateinit var gyroCheck: CheckBox
    private lateinit var gyroSensLabel: TextView
    private lateinit var gyroSensSeek: SeekBar

    private lateinit var qualityGroup: RadioGroup
    private lateinit var fpsGroup: RadioGroup
    private lateinit var filterGroup: RadioGroup
    private lateinit var overlayCheck: CheckBox
    private lateinit var hitboxDebugCheck: CheckBox
    private lateinit var fxLevelHighBtn: Button
    private lateinit var fxLevelLowBtn: Button
    private lateinit var fxLevelOffBtn: Button
    private lateinit var fxShellsBtn: Button
    private lateinit var fxMuzzleBtn: Button
    private lateinit var fxImpactsBtn: Button

    private lateinit var interpGroup: RadioGroup
    private lateinit var netDebugCheck: CheckBox

    private lateinit var volLabel: TextView
    private lateinit var volSeek: SeekBar
    private lateinit var sfxLabel: TextView
    private lateinit var sfxSeek: SeekBar

    private var bindingUi: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContentView(R.layout.activity_settings)

        tabControls = findViewById(R.id.tab_settings_controls)
        tabGraphics = findViewById(R.id.tab_settings_graphics)
        tabNetwork = findViewById(R.id.tab_settings_network)
        tabAudio = findViewById(R.id.tab_settings_audio)

        sectionControls = findViewById(R.id.section_controls)
        sectionGraphics = findViewById(R.id.section_graphics)
        sectionNetwork = findViewById(R.id.section_network)
        sectionAudio = findViewById(R.id.section_audio)

        sensLabel = findViewById(R.id.tv_sensitivity_label)
        sensSeek = findViewById(R.id.sb_sensitivity)
        adsSensLabel = findViewById(R.id.tv_ads_sens_label)
        adsSensSeek = findViewById(R.id.sb_ads_sens)
        dzLabel = findViewById(R.id.tv_dead_zone_label)
        dzSeek = findViewById(R.id.sb_dead_zone)
        gyroCheck = findViewById(R.id.cb_gyro_enabled)
        gyroSensLabel = findViewById(R.id.tv_gyro_sens_label)
        gyroSensSeek = findViewById(R.id.sb_gyro_sens)

        qualityGroup = findViewById(R.id.rg_quality)
        fpsGroup = findViewById(R.id.rg_fps)
        filterGroup = findViewById(R.id.rg_skin_filter)
        overlayCheck = findViewById(R.id.cb_skin_overlay)
        hitboxDebugCheck = findViewById(R.id.cb_debug_hitboxes)
        fxLevelHighBtn = findViewById(R.id.btn_fx_level_high)
        fxLevelLowBtn = findViewById(R.id.btn_fx_level_low)
        fxLevelOffBtn = findViewById(R.id.btn_fx_level_off)
        fxShellsBtn = findViewById(R.id.btn_fx_toggle_shells)
        fxMuzzleBtn = findViewById(R.id.btn_fx_toggle_muzzle)
        fxImpactsBtn = findViewById(R.id.btn_fx_toggle_impacts)

        interpGroup = findViewById(R.id.rg_interp_delay)
        netDebugCheck = findViewById(R.id.cb_net_debug)

        volLabel = findViewById(R.id.tv_volume_label)
        volSeek = findViewById(R.id.sb_volume)
        sfxLabel = findViewById(R.id.tv_sfx_volume_label)
        sfxSeek = findViewById(R.id.sb_sfx_volume)

        tabControls.setOnClickListener { selectTab(TAB_CONTROLS) }
        tabGraphics.setOnClickListener { selectTab(TAB_GRAPHICS) }
        tabNetwork.setOnClickListener { selectTab(TAB_NETWORK) }
        tabAudio.setOnClickListener { selectTab(TAB_AUDIO) }

        loadValuesIntoUi()
        bindListeners()

        findViewById<Button>(R.id.btn_open_hud_editor).setOnClickListener {
            startActivity(Intent(this, HudEditorActivity::class.java))
        }
        findViewById<Button>(R.id.btn_settings_reset).setOnClickListener {
            showResetConfirmDialog()
        }
        findViewById<Button>(R.id.btn_settings_back).setOnClickListener {
            finish()
        }

        selectTab(TAB_CONTROLS)
        applyImmersiveFullscreen()
    }

    private fun selectTab(tab: Int) {
        sectionControls.visibility = if (tab == TAB_CONTROLS) View.VISIBLE else View.GONE
        sectionGraphics.visibility = if (tab == TAB_GRAPHICS) View.VISIBLE else View.GONE
        sectionNetwork.visibility = if (tab == TAB_NETWORK) View.VISIBLE else View.GONE
        sectionAudio.visibility = if (tab == TAB_AUDIO) View.VISIBLE else View.GONE

        styleTab(tabControls, tab == TAB_CONTROLS)
        styleTab(tabGraphics, tab == TAB_GRAPHICS)
        styleTab(tabNetwork, tab == TAB_NETWORK)
        styleTab(tabAudio, tab == TAB_AUDIO)
    }

    private fun styleTab(btn: Button, active: Boolean) {
        btn.setBackgroundColor(if (active) COLOR_ACCENT else COLOR_SURFACE)
        btn.setTextColor(if (active) Color.WHITE else COLOR_TEXT_MUTED)
    }

    private fun loadValuesIntoUi() {
        bindingUi = true

        // Controles
        val genPct = SettingsPrefs.getGeneralSensitivityPct(this)
        sensSeek.progress = genPct - 10
        sensLabel.text = "Sensibilidad general: $genPct%"

        val adsPct = SettingsPrefs.getAdsSensitivityPct(this)
        adsSensSeek.progress = adsPct - 10
        adsSensLabel.text = "Sensibilidad ADS (apuntado): $adsPct%"

        val dzPct = (SettingsPrefs.getJoystickDeadZone(this) * 100f).toInt().coerceIn(4, 35)
        dzSeek.progress = dzPct - 4
        dzLabel.text = "Zona muerta del joystick: $dzPct%"

        val gyroOn = SettingsPrefs.isGyroEnabled(this)
        gyroCheck.isChecked = gyroOn
        gyroSensSeek.isEnabled = gyroOn

        val gyroPct = SettingsPrefs.getGyroSensitivityPct(this)
        gyroSensSeek.progress = gyroPct - 10
        gyroSensLabel.text = "Sensibilidad de giroscopio: $gyroPct%"

        // Gráficos
        when (SettingsPrefs.getQuality(this)) {
            GamePrefs.QUALITY_LOW -> qualityGroup.check(R.id.rb_quality_low)
            GamePrefs.QUALITY_HIGH -> qualityGroup.check(R.id.rb_quality_high)
            else -> qualityGroup.check(R.id.rb_quality_medium)
        }
        if (SettingsPrefs.getTargetFps(this) == 30) {
            fpsGroup.check(R.id.rb_fps_30)
        } else {
            fpsGroup.check(R.id.rb_fps_60)
        }
        if (SettingsPrefs.isLinearTextureFilter(this)) {
            filterGroup.check(R.id.rb_filter_linear)
        } else {
            filterGroup.check(R.id.rb_filter_nearest)
        }
        overlayCheck.isChecked = SettingsPrefs.isOverlayEnabled(this)
        hitboxDebugCheck.isChecked = SettingsPrefs.isHitboxDebugWireframeEnabled(this)
        refreshEffectsUi()

        // Red LAN
        when (SettingsPrefs.getInterpDelayMs(this)) {
            50 -> interpGroup.check(R.id.rb_interp_50)
            150 -> interpGroup.check(R.id.rb_interp_150)
            else -> interpGroup.check(R.id.rb_interp_100)
        }
        netDebugCheck.isChecked = SettingsPrefs.isNetStatsOverlayEnabled(this)

        // Audio
        val masterVol = SettingsPrefs.getMasterVolume(this)
        volSeek.progress = masterVol
        volLabel.text = "Volumen maestro: $masterVol%"

        val sfxVol = SettingsPrefs.getSfxVolume(this)
        sfxSeek.progress = sfxVol
        sfxLabel.text = "Volumen de efectos (SFX): $sfxVol%"

        bindingUi = false
    }

    private fun bindListeners() {
        sensSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (bindingUi) return
                val pct = 10 + progress
                sensLabel.text = "Sensibilidad general: $pct%"
                SettingsPrefs.setGeneralSensitivityPct(this@SettingsActivity, pct)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        adsSensSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (bindingUi) return
                val pct = 10 + progress
                adsSensLabel.text = "Sensibilidad ADS (apuntado): $pct%"
                SettingsPrefs.setAdsSensitivityPct(this@SettingsActivity, pct)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        dzSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (bindingUi) return
                val pct = 4 + progress
                dzLabel.text = "Zona muerta del joystick: $pct%"
                SettingsPrefs.setJoystickDeadZone(this@SettingsActivity, pct / 100f)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        gyroCheck.setOnCheckedChangeListener { _, isChecked ->
            if (bindingUi) return@setOnCheckedChangeListener
            gyroSensSeek.isEnabled = isChecked
            SettingsPrefs.setGyroEnabled(this, isChecked)
        }

        gyroSensSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (bindingUi) return
                val pct = 10 + progress
                gyroSensLabel.text = "Sensibilidad de giroscopio: $pct%"
                SettingsPrefs.setGyroSensitivityPct(this@SettingsActivity, pct)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        qualityGroup.setOnCheckedChangeListener { _, checkedId ->
            if (bindingUi) return@setOnCheckedChangeListener
            val q = when (checkedId) {
                R.id.rb_quality_low -> GamePrefs.QUALITY_LOW
                R.id.rb_quality_high -> GamePrefs.QUALITY_HIGH
                else -> GamePrefs.QUALITY_MEDIUM
            }
            SettingsPrefs.setQuality(this, q)
        }

        fpsGroup.setOnCheckedChangeListener { _, checkedId ->
            if (bindingUi) return@setOnCheckedChangeListener
            SettingsPrefs.setTargetFps(this, if (checkedId == R.id.rb_fps_30) 30 else 60)
        }

        filterGroup.setOnCheckedChangeListener { _, checkedId ->
            if (bindingUi) return@setOnCheckedChangeListener
            SettingsPrefs.setTextureFilter(
                this,
                if (checkedId == R.id.rb_filter_linear) SettingsPrefs.FILTER_LINEAR else SettingsPrefs.FILTER_NEAREST
            )
        }

        overlayCheck.setOnCheckedChangeListener { _, isChecked ->
            if (bindingUi) return@setOnCheckedChangeListener
            SettingsPrefs.setOverlayEnabled(this, isChecked)
        }

        hitboxDebugCheck.setOnCheckedChangeListener { _, isChecked ->
            if (bindingUi) return@setOnCheckedChangeListener
            SettingsPrefs.setHitboxDebugWireframeEnabled(this, isChecked)
        }

        fxLevelHighBtn.setOnClickListener {
            SettingsPrefs.setEffectsLevel(this, SettingsPrefs.EFFECTS_HIGH)
            refreshEffectsUi()
        }
        fxLevelLowBtn.setOnClickListener {
            SettingsPrefs.setEffectsLevel(this, SettingsPrefs.EFFECTS_LOW)
            refreshEffectsUi()
        }
        fxLevelOffBtn.setOnClickListener {
            SettingsPrefs.setEffectsLevel(this, SettingsPrefs.EFFECTS_OFF)
            refreshEffectsUi()
        }
        fxShellsBtn.setOnClickListener {
            toggleIndividualEffect(
                current = SettingsPrefs.isFxShellsEnabled(this),
                setter = { SettingsPrefs.setFxShellsEnabled(this, it) }
            )
        }
        fxMuzzleBtn.setOnClickListener {
            toggleIndividualEffect(
                current = SettingsPrefs.isFxMuzzleFlashEnabled(this),
                setter = { SettingsPrefs.setFxMuzzleFlashEnabled(this, it) }
            )
        }
        fxImpactsBtn.setOnClickListener {
            toggleIndividualEffect(
                current = SettingsPrefs.isFxImpactsTracersEnabled(this),
                setter = { SettingsPrefs.setFxImpactsTracersEnabled(this, it) }
            )
        }

        interpGroup.setOnCheckedChangeListener { _, checkedId ->
            if (bindingUi) return@setOnCheckedChangeListener
            val ms = when (checkedId) {
                R.id.rb_interp_50 -> 50
                R.id.rb_interp_150 -> 150
                else -> 100
            }
            SettingsPrefs.setInterpDelayMs(this, ms)
        }

        netDebugCheck.setOnCheckedChangeListener { _, isChecked ->
            if (bindingUi) return@setOnCheckedChangeListener
            SettingsPrefs.setNetStatsOverlayEnabled(this, isChecked)
        }

        volSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (bindingUi) return
                volLabel.text = "Volumen maestro: $progress%"
                SettingsPrefs.setMasterVolume(this@SettingsActivity, progress)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        sfxSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (bindingUi) return
                sfxLabel.text = "Volumen de efectos (SFX): $progress%"
                SettingsPrefs.setSfxVolume(this@SettingsActivity, progress)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
    }

    private fun toggleIndividualEffect(current: Boolean, setter: (Boolean) -> Unit) {
        val next = !current
        setter(next)
        if (next && SettingsPrefs.getEffectsLevel(this) == SettingsPrefs.EFFECTS_OFF) {
            SettingsPrefs.setEffectsLevel(this, SettingsPrefs.EFFECTS_HIGH)
        } else if (!SettingsPrefs.isFxShellsEnabled(this) &&
            !SettingsPrefs.isFxMuzzleFlashEnabled(this) &&
            !SettingsPrefs.isFxImpactsTracersEnabled(this)
        ) {
            SettingsPrefs.setEffectsLevel(this, SettingsPrefs.EFFECTS_OFF)
        }
        refreshEffectsUi()
    }

    private fun refreshEffectsUi() {
        val level = SettingsPrefs.getEffectsLevel(this)
        styleTab(fxLevelHighBtn, level == SettingsPrefs.EFFECTS_HIGH)
        styleTab(fxLevelLowBtn, level == SettingsPrefs.EFFECTS_LOW)
        styleTab(fxLevelOffBtn, level == SettingsPrefs.EFFECTS_OFF)

        val masterOn = level != SettingsPrefs.EFFECTS_OFF
        styleToggleButton(fxShellsBtn, masterOn && SettingsPrefs.isFxShellsEnabled(this))
        styleToggleButton(fxMuzzleBtn, masterOn && SettingsPrefs.isFxMuzzleFlashEnabled(this))
        styleToggleButton(fxImpactsBtn, masterOn && SettingsPrefs.isFxImpactsTracersEnabled(this))
    }

    private fun styleToggleButton(btn: Button, enabled: Boolean) {
        btn.text = if (enabled) "ON" else "OFF"
        btn.setBackgroundColor(if (enabled) COLOR_ACCENT else COLOR_SURFACE)
        btn.setTextColor(if (enabled) Color.WHITE else COLOR_TEXT_MUTED)
    }

    private fun showResetConfirmDialog() {
        AlertDialog.Builder(this)
            .setTitle("Restablecer ajustes")
            .setMessage("¿Restaurar controles, gráficos, red LAN y audio a los valores por defecto?")
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Restablecer") { _, _ ->
                SettingsPrefs.resetDefaults(this)
                loadValuesIntoUi()
                Toast.makeText(this, "Valores restablecidos", Toast.LENGTH_SHORT).show()
            }
            .show()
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
        const val TAB_CONTROLS: Int = 0
        const val TAB_GRAPHICS: Int = 1
        const val TAB_NETWORK: Int = 2
        const val TAB_AUDIO: Int = 3

        val COLOR_ACCENT: Int = Color.rgb(45, 43, 140)
        val COLOR_SURFACE: Int = Color.rgb(26, 27, 24)
        val COLOR_TEXT_MUTED: Int = Color.rgb(208, 214, 228)
    }
}
