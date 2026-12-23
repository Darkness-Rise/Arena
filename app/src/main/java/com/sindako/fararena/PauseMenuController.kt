package com.sindako.fararena

import android.app.Activity
import android.app.AlertDialog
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
    private val onConfirmExit: () -> Unit
) {

    var isVisible: Boolean = false
        private set

    init {
        overlayView.findViewById<Button>(R.id.btn_pause_resume).setOnClickListener {
            hide()
            onResume()
        }
        overlayView.findViewById<Button>(R.id.btn_pause_settings).setOnClickListener {
            onOpenSettings()
        }
        overlayView.findViewById<Button>(R.id.btn_pause_hud).setOnClickListener {
            onOpenHudEditor()
        }
        overlayView.findViewById<Button>(R.id.btn_pause_exit).setOnClickListener {
            showExitMatchConfirmation()
        }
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
