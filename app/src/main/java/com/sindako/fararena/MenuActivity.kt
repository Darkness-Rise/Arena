package com.sindako.fararena

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView

class MenuActivity : Activity() {

    private var summaryView: TextView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContentView(R.layout.activity_menu)
        summaryView = findViewById(R.id.tv_menu_summary)

        findViewById<Button>(R.id.btn_menu_play).setOnClickListener {
            val playIntent = Intent(this, PlayModeActivity::class.java)
            LoadoutPrefs.loadSnapshot(this).writeToIntent(playIntent)
            startActivity(playIntent)
        }
        findViewById<Button>(R.id.btn_menu_loadout).setOnClickListener {
            startActivity(Intent(this, LoadoutActivity::class.java))
        }
        findViewById<Button>(R.id.btn_menu_settings).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }

        applyImmersiveFullscreen()
    }

    override fun onResume() {
        super.onResume()
        applyImmersiveFullscreen()
        val snapshot = LoadoutPrefs.loadSnapshot(this)
        val weaponName = GamePrefs.WEAPON_NAMES[snapshot.weaponIndex]
        val skinName = SkinRepository.getSkinLabel(this)
        val armLabel = if (snapshot.armModel == LoadoutPrefs.ARM_MODEL_SLIM) "SLIM" else "CLASSIC"
        val fps = GamePrefs.getTargetFps(this)
        summaryView?.text = "$weaponName · $skinName ($armLabel) · ${fps} FPS"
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
