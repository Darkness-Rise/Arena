package com.sindako.fararena

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.Button
import android.widget.RadioGroup

class PlayModeActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContentView(R.layout.activity_play_mode)

        val snapshot = LoadoutPrefs.LoadoutSnapshot.fromIntent(intent, this)
        val offlineModeGroup = findViewById<RadioGroup>(R.id.rg_offline_mode)

        findViewById<Button>(R.id.btn_mode_create).setOnClickListener {
            val next = Intent(this, CreateRoomActivity::class.java)
            snapshot.writeToIntent(next)
            startActivity(next)
        }
        findViewById<Button>(R.id.btn_mode_join).setOnClickListener {
            val next = Intent(this, JoinRoomActivity::class.java)
            snapshot.writeToIntent(next)
            startActivity(next)
        }
        findViewById<Button>(R.id.btn_mode_offline).setOnClickListener {
            val selectedMode = if (offlineModeGroup.checkedRadioButtonId == R.id.rb_offline_tdm) {
                GameMode.TEAM_DEATHMATCH
            } else {
                GameMode.FFA_SKIRMISH
            }
            val lastMap = GamePrefs.getLastMapId(this)
            val next = Intent(this, MainActivity::class.java).apply {
                putExtra(GamePrefs.EXTRA_ROLE, NetworkManager.Role.OFFLINE.name)
                putExtra(GamePrefs.EXTRA_IS_HOST, false)
                putExtra(GamePrefs.EXTRA_ROUND_MINUTES, GamePrefs.DEFAULT_ROUND_MINUTES)
                putExtra(GamePrefs.EXTRA_GAME_MODE, selectedMode.wireCode)
                putExtra(GamePrefs.EXTRA_MAP_ID, lastMap.wireCode)
                putExtra("mapId", lastMap.name)
                putExtra(
                    GamePrefs.EXTRA_KILL_LIMIT,
                    if (selectedMode.isRoundBased) selectedMode.defaultKillLimit else 10
                )
            }
            snapshot.writeToIntent(next)
            startActivity(next)
        }
        findViewById<Button>(R.id.btn_mode_back).setOnClickListener {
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
