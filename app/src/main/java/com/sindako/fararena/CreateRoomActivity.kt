package com.sindako.fararena

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioGroup

class CreateRoomActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContentView(R.layout.activity_create_room)

        val roomNameInput = findViewById<EditText>(R.id.et_room_name)
        val roundGroup = findViewById<RadioGroup>(R.id.rg_round_time)
        val passwordInput = findViewById<EditText>(R.id.et_room_password)
        val futureOptionsContainer = findViewById<LinearLayout>(R.id.layout_future_options)

        roomNameInput.setText(GamePrefs.getLastRoomName(this))

        // TODO: opciones futuras de partida (modos, límite de bajas, fuego amigo, mapas)
        futureOptionsContainer.visibility = View.GONE

        findViewById<Button>(R.id.btn_create_back).setOnClickListener {
            finish()
        }

        findViewById<Button>(R.id.btn_start_room).setOnClickListener {
            val roomName = GamePrefs.sanitizeRoomName(roomNameInput.text.toString())
            GamePrefs.setLastRoomName(this, roomName)

            val roundMinutes = when (roundGroup.checkedRadioButtonId) {
                R.id.rb_round_3 -> 3
                R.id.rb_round_10 -> 10
                else -> 5
            }

            val rawPassword = passwordInput.text.toString()
            val hasPassword = rawPassword.isNotEmpty()
            val passwordHash = if (hasPassword) GamePrefs.sha256Hex(rawPassword) else ""

            val weapons = LoadoutPrefs.WeaponsSnapshot.fromIntent(this@CreateRoomActivity.intent, this@CreateRoomActivity)
            val skin = SkinPrefs.SkinSnapshot.fromIntent(this@CreateRoomActivity.intent, this@CreateRoomActivity)
            val intent = Intent(this, MainActivity::class.java).apply {
                putExtra(GamePrefs.EXTRA_ROLE, NetworkManager.Role.HOST.name)
                putExtra(GamePrefs.EXTRA_IS_HOST, true)
                putExtra(GamePrefs.EXTRA_HOST_PORT, NetworkManager.HOST_PORT)
                putExtra(GamePrefs.EXTRA_ROOM_NAME, roomName)
                putExtra(GamePrefs.EXTRA_ROUND_MINUTES, roundMinutes)
                putExtra(GamePrefs.EXTRA_HAS_PASSWORD, hasPassword)
                putExtra(GamePrefs.EXTRA_PASSWORD_HASH, passwordHash)
                putExtra(GamePrefs.EXTRA_CUSTOM_SKIN_PATH, skin.resolveCustomSkinPath(this@CreateRoomActivity))
                putExtra(GamePrefs.EXTRA_LINEAR_FILTER, SettingsPrefs.isLinearTextureFilter(this@CreateRoomActivity))
            }
            weapons.writeToIntent(intent)
            skin.writeToIntent(intent)
            startActivity(intent)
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
