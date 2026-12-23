package com.sindako.fararena

import android.app.Activity
import android.app.AlertDialog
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

        findViewById<Button>(R.id.btnPlay).setOnClickListener {
            val playIntent = Intent(this, PlayModeActivity::class.java)
            LoadoutPrefs.loadWeaponsSnapshot(this).writeToIntent(playIntent)
            SkinPrefs.loadSnapshot(this).writeToIntent(playIntent)
            startActivity(playIntent)
        }
        findViewById<Button>(R.id.btnLoadout).setOnClickListener {
            startActivity(Intent(this, LoadoutActivity::class.java))
        }
        findViewById<Button>(R.id.btnSkin).setOnClickListener {
            startActivity(Intent(this, SkinActivity::class.java))
        }
        findViewById<Button>(R.id.btnSettings).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        findViewById<Button>(R.id.btnExit).setOnClickListener {
            showExitConfirmationDialog()
        }

        applyImmersiveFullscreen()
    }

    override fun onResume() {
        super.onResume()
        applyImmersiveFullscreen()
        val weapons = LoadoutPrefs.loadWeaponsSnapshot(this)
        val skin = SkinPrefs.loadSnapshot(this)
        val activeSlot = WeaponSlot.fromIndex(weapons.activeSlot)
        val activeWeaponName = weapons.activeWeapon().displayName
        val skinName = SkinRepository.getSkinLabel(this)
        val armLabel = if (skin.armModel == SkinPrefs.ARM_MODEL_SLIM) "SLIM" else "CLASSIC"
        val fps = SettingsPrefs.getTargetFps(this)
        summaryView?.text = "${activeSlot.shortTag} $activeWeaponName · $skinName ($armLabel) · ${fps} FPS"
    }

    private fun showExitConfirmationDialog() {
        if (isFinishing) return
        AlertDialog.Builder(this)
            .setTitle("Salir de FAR: Arena FPS")
            .setMessage("¿Seguro que quieres cerrar la aplicación?")
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Salir") { _, _ ->
                finishAffinity()
            }
            .show()
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        showExitConfirmationDialog()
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
