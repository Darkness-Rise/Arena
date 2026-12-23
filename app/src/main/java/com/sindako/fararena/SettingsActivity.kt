package com.sindako.fararena

import android.app.Activity
import android.os.Bundle
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.RadioGroup
import android.widget.SeekBar
import android.widget.TextView

class SettingsActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContentView(R.layout.activity_settings)

        val sensLabel = findViewById<TextView>(R.id.tv_sensitivity_label)
        val sensSeek = findViewById<SeekBar>(R.id.sb_sensitivity)
        val volLabel = findViewById<TextView>(R.id.tv_volume_label)
        val volSeek = findViewById<SeekBar>(R.id.sb_volume)
        val qualityGroup = findViewById<RadioGroup>(R.id.rg_quality)
        val fpsGroup = findViewById<RadioGroup>(R.id.rg_fps)

        val currentSensPct = GamePrefs.getSensitivityPct(this)
        sensSeek.progress = currentSensPct - 10
        sensLabel.text = "Sensibilidad de cámara: $currentSensPct%"

        sensSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val pct = progress + 10
                sensLabel.text = "Sensibilidad de cámara: $pct%"
                GamePrefs.setSensitivityPct(this@SettingsActivity, pct)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        val currentVolPct = GamePrefs.getVolumePct(this)
        volSeek.progress = currentVolPct
        volLabel.text = "Volumen: $currentVolPct%"

        volSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                volLabel.text = "Volumen: $progress%"
                GamePrefs.setVolumePct(this@SettingsActivity, progress)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        when (GamePrefs.getQuality(this)) {
            GamePrefs.QUALITY_LOW -> qualityGroup.check(R.id.rb_quality_low)
            GamePrefs.QUALITY_HIGH -> qualityGroup.check(R.id.rb_quality_high)
            else -> qualityGroup.check(R.id.rb_quality_medium)
        }
        qualityGroup.setOnCheckedChangeListener { _, checkedId ->
            val q = when (checkedId) {
                R.id.rb_quality_low -> GamePrefs.QUALITY_LOW
                R.id.rb_quality_high -> GamePrefs.QUALITY_HIGH
                else -> GamePrefs.QUALITY_MEDIUM
            }
            GamePrefs.setQuality(this, q)
        }

        if (GamePrefs.getTargetFps(this) == 30) {
            fpsGroup.check(R.id.rb_fps_30)
        } else {
            fpsGroup.check(R.id.rb_fps_60)
        }
        fpsGroup.setOnCheckedChangeListener { _, checkedId ->
            val fps = if (checkedId == R.id.rb_fps_30) 30 else 60
            GamePrefs.setTargetFps(this, fps)
        }

        val overlayCheck = findViewById<CheckBox>(R.id.cb_skin_overlay)
        overlayCheck.isChecked = LoadoutPrefs.isOverlayEnabled(this)
        overlayCheck.setOnCheckedChangeListener { _, isChecked ->
            LoadoutPrefs.setOverlayEnabled(this, isChecked)
        }

        val filterGroup = findViewById<RadioGroup>(R.id.rg_skin_filter)
        if (GamePrefs.isLinearSkinFilter(this)) {
            filterGroup.check(R.id.rb_filter_linear)
        } else {
            filterGroup.check(R.id.rb_filter_nearest)
        }
        filterGroup.setOnCheckedChangeListener { _, checkedId ->
            GamePrefs.setLinearSkinFilter(this, checkedId == R.id.rb_filter_linear)
        }

        val interpGroup = findViewById<RadioGroup>(R.id.rg_interp_delay)
        when (GamePrefs.getInterpDelayMs(this)) {
            50 -> interpGroup.check(R.id.rb_interp_50)
            150 -> interpGroup.check(R.id.rb_interp_150)
            else -> interpGroup.check(R.id.rb_interp_100)
        }
        interpGroup.setOnCheckedChangeListener { _, checkedId ->
            val ms = when (checkedId) {
                R.id.rb_interp_50 -> 50
                R.id.rb_interp_150 -> 150
                else -> 100
            }
            GamePrefs.setInterpDelayMs(this, ms)
        }

        val netDebugCheck = findViewById<CheckBox>(R.id.cb_net_debug)
        netDebugCheck.isChecked = GamePrefs.isNetDebugOverlayEnabled(this)
        netDebugCheck.setOnCheckedChangeListener { _, isChecked ->
            GamePrefs.setNetDebugOverlayEnabled(this, isChecked)
        }

        findViewById<Button>(R.id.btn_settings_back).setOnClickListener {
            finish()
        }

        applyImmersiveFullscreen()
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
}
