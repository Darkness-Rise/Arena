package com.sindako.fararena

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.view.View
import android.widget.Button

/**
 * Controlador ligero del menú de pausa en partida (API 19).
 *
 * Mantiene `GLSurfaceView` intacto para permitir abrir Ajustes y aplicar cambios en vivo
 * sin recrear el contexto OpenGL ES 2.0.
 */
class PauseMenuController(
    private val activity: Activity,
    private val overlayView: View,
    private val onResume: () -> Unit,
    private val onOpenSettings: () -> Unit,
    private val onOpenHudEditor: () -> Unit,
    private val onConfirmExit: () -> Unit,
    isOfflinePractice: Boolean = false,
    initialBotDifficulty: Int = PracticeBotAi.DEFAULT_DIFFICULTY_CODE,
    private val onBotDifficultyChanged: ((Int) -> Unit)? = null
) {

    var isVisible: Boolean = false
        private set

    private val botSection: View = overlayView.findViewById(R.id.ll_pause_bot_difficulty)
    private val btnBotEasy: Button = overlayView.findViewById(R.id.btn_bot_easy)
    private val btnBotMedium: Button = overlayView.findViewById(R.id.btn_bot_medium)
    private val btnBotHard: Button = overlayView.findViewById(R.id.btn_bot_hard)

    init {
        botSection.visibility = if (isOfflinePractice) View.VISIBLE else View.GONE
        updateBotDifficultyButtons(initialBotDifficulty)

        btnBotEasy.setOnClickListener {
            SoundManager.playUiClick()
            selectBotDifficulty(PracticeBotAi.BotDifficulty.EASY.code)
        }
        btnBotMedium.setOnClickListener {
            SoundManager.playUiClick()
            selectBotDifficulty(PracticeBotAi.BotDifficulty.MEDIUM.code)
        }
        btnBotHard.setOnClickListener {
            SoundManager.playUiClick()
            selectBotDifficulty(PracticeBotAi.BotDifficulty.HARD.code)
        }

        overlayView.findViewById<Button>(R.id.btn_pause_resume).setOnClickListener {
            SoundManager.playUiClick()
            hide()
            onResume()
        }
        overlayView.findViewById<Button>(R.id.btn_pause_settings).setOnClickListener {
            SoundManager.playUiClick()
            onOpenSettings()
        }
        overlayView.findViewById<Button>(R.id.btn_pause_hud).setOnClickListener {
            SoundManager.playUiClick()
            onOpenHudEditor()
        }
        overlayView.findViewById<Button>(R.id.btn_pause_exit).setOnClickListener {
            SoundManager.playUiClick()
            showExitMatchConfirmation()
        }
    }

    private fun selectBotDifficulty(code: Int) {
        val safe = PracticeBotAi.BotDifficulty.fromCode(code).code
        updateBotDifficultyButtons(safe)
        onBotDifficultyChanged?.invoke(safe)
    }

    private fun updateBotDifficultyButtons(activeCode: Int) {
        val safe = PracticeBotAi.BotDifficulty.fromCode(activeCode).code
        styleBotBtn(btnBotEasy, safe == PracticeBotAi.BotDifficulty.EASY.code)
        styleBotBtn(btnBotMedium, safe == PracticeBotAi.BotDifficulty.MEDIUM.code)
        styleBotBtn(btnBotHard, safe == PracticeBotAi.BotDifficulty.HARD.code)
    }

    private fun styleBotBtn(btn: Button, selected: Boolean) {
        btn.setBackgroundColor(if (selected) Color.rgb(45, 43, 140) else Color.rgb(34, 36, 48))
        btn.setTextColor(if (selected) Color.WHITE else Color.rgb(198, 206, 222))
    }

    fun show() {
        isVisible = true
        overlayView.visibility = View.VISIBLE
    }

    fun hide() {
        isVisible = false
        overlayView.visibility = View.GONE
    }

    fun toggle() {
        if (isVisible) {
            hide()
            onResume()
        } else {
            show()
        }
    }

    fun showExitMatchConfirmation() {
        if (activity.isFinishing) return
        AlertDialog.Builder(activity)
            .setTitle("Salir de la partida")
            .setMessage("¿Seguro que quieres abandonar la partida actual y volver al menú principal?")
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Salir") { _, _ ->
                hide()
                onConfirmExit()
            }
            .show()
    }
}
