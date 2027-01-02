package com.sindako.fararena

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Bundle
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

/**
 * Pantalla unificada de Ajustes (compatible con Android 4.4.2 / API 19).
 *
 * Lenguaje visual unificado:
 * - Selectores táctiles `< Valor >` (sin CheckBox, RadioButton ni grupos sueltos).
 * - Sliders (`SeekBar`) reservados exclusivamente para valores continuos (sensibilidades y volúmenes).
 * - Persistencia inmediata en [SettingsPrefs] con confirmación al restablecer valores.
 */
class SettingsActivity : Activity() {

    private class StepperBinding(
        val valueView: TextView,
        val prevBtn: Button,
        val nextBtn: Button,
        val rowView: View,
        val refresh: () -> Unit
    ) {
        fun setEnabledState(enabled: Boolean) {
            rowView.alpha = if (enabled) 1.0f else 0.45f
            prevBtn.isEnabled = enabled
            nextBtn.isEnabled = enabled
        }
    }

    private class SliderBinding(
        val seekBar: SeekBar,
        val valueView: TextView,
        val rowView: View,
        val refresh: () -> Unit
    ) {
        fun setEnabledState(enabled: Boolean) {
            rowView.alpha = if (enabled) 1.0f else 0.45f
            seekBar.isEnabled = enabled
        }
    }

    private lateinit var scrollView: ScrollView
    private lateinit var tabButtons: Array<Button>
    private lateinit var panels: Array<LinearLayout>

    private val refreshActions: ArrayList<() -> Unit> = ArrayList()
    private var gyroSensSlider: SliderBinding? = null
    private var gyroInvertYawStepper: StepperBinding? = null
    private var gyroInvertPitchStepper: StepperBinding? = null
    private var fxShellsStepper: StepperBinding? = null
    private var fxMuzzleStepper: StepperBinding? = null
    private var fxImpactsStepper: StepperBinding? = null
    private var debugContentContainer: LinearLayout? = null
    private var debugHeaderLabel: TextView? = null
    private var debugExpanded: Boolean = false
    private var hasGyroSensor: Boolean = false
    private var activeTabIndex: Int = 0
    private var density: Float = 1f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SoundManager.acquire(this)
        setContentView(R.layout.activity_settings)
        applyImmersiveFullscreen()

        density = resources.displayMetrics.density
        val sm = getSystemService(SENSOR_SERVICE) as? SensorManager
        hasGyroSensor = sm?.getDefaultSensor(Sensor.TYPE_GYROSCOPE) != null

        scrollView = findViewById(R.id.sv_settings_content)
        tabButtons = arrayOf(
            findViewById(R.id.tab_controls),
            findViewById(R.id.tab_graphics),
            findViewById(R.id.tab_hud),
            findViewById(R.id.tab_skills),
            findViewById(R.id.tab_network),
            findViewById(R.id.tab_audio),
            findViewById(R.id.tab_accessibility)
        )
        panels = arrayOf(
            findViewById(R.id.panel_controls),
            findViewById(R.id.panel_graphics),
            findViewById(R.id.panel_hud),
            findViewById(R.id.panel_skills),
            findViewById(R.id.panel_network),
            findViewById(R.id.panel_audio),
            findViewById(R.id.panel_accessibility)
        )

        findViewById<Button>(R.id.btn_settings_back).setOnClickListener {
            SoundManager.playUiClick()
            finish()
        }
        findViewById<Button>(R.id.btn_reset_settings).setOnClickListener {
            SoundManager.playUiClick()
            showResetConfirmationDialog()
        }

        for (i in tabButtons.indices) {
            val idx = i
            tabButtons[i].setOnClickListener {
                SoundManager.playUiClick()
                selectTab(idx)
            }
        }

        buildControlsTab(panels[TAB_CONTROLS])
        buildGraphicsTab(panels[TAB_GRAPHICS])
        buildHudTab(panels[TAB_HUD])
        buildSkillsTab(panels[TAB_SKILLS])
        buildNetworkTab(panels[TAB_NETWORK])
        buildAudioTab(panels[TAB_AUDIO])
        buildAccessibilityTab(panels[TAB_ACCESSIBILITY])

        refreshAllBindings()
        selectTab(TAB_CONTROLS)
    }

    override fun onStart() {
        super.onStart()
        SoundManager.onMenuActivityStarted()
    }

    override fun onResume() {
        super.onResume()
        applyImmersiveFullscreen()
        SoundManager.onMenuActivityResumed(this)
        refreshAllBindings()
    }

    override fun onPause() {
        SoundManager.onMenuActivityPaused()
        super.onPause()
    }

    override fun onStop() {
        SoundManager.onMenuActivityStopped()
        super.onStop()
    }

    override fun onDestroy() {
        SoundManager.releaseRef()
        super.onDestroy()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            applyImmersiveFullscreen()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyImmersiveFullscreen()
    }

    private fun selectTab(index: Int) {
        activeTabIndex = index.coerceIn(0, panels.lastIndex)
        for (i in panels.indices) {
            val selected = i == activeTabIndex
            panels[i].visibility = if (selected) View.VISIBLE else View.GONE
            tabButtons[i].setBackgroundResource(
                if (selected) R.drawable.bg_settings_tab_selected else R.drawable.bg_settings_tab_normal
            )
            tabButtons[i].setTextColor(if (selected) COLOR_TEXT_PRIMARY else COLOR_TEXT_SECONDARY)
        }
        scrollView.scrollTo(0, 0)
    }

    private fun showResetConfirmationDialog() {
        AlertDialog.Builder(this)
            .setTitle("Restablecer valores")
            .setMessage("¿Deseas restaurar todos los ajustes a sus valores por defecto?")
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Restablecer") { _, _ ->
                SettingsPrefs.resetDefaults(this)
                SoundManager.reloadPreferences(this)
                SoundManager.playUiClick()
                refreshAllBindings()
            }
            .show()
    }

    private fun refreshAllBindings() {
        for (i in refreshActions.indices) {
            refreshActions[i].invoke()
        }
        syncGyroEnabledState()
    }

    private fun syncGyroEnabledState() {
        val enabled = SettingsPrefs.isGyroEnabled(this) && hasGyroSensor
        gyroSensSlider?.setEnabledState(enabled)
        gyroInvertYawStepper?.setEnabledState(enabled)
        gyroInvertPitchStepper?.setEnabledState(enabled)
    }

    // ============================================================
    // Pestaña 1: Controles
    // ============================================================
    private fun buildControlsTab(container: LinearLayout) {
        addSectionTitle(container, "Disparo y apuntado")

        addStepperRow(
            container = container,
            title = "Botón de disparo principal",
            subtitle = "DISP 2 siempre dispara desde cadera sin forzar ADS.",
            getLabel = {
                if (SettingsPrefs.getMainFireMode(this) == SettingsPrefs.FIRE_MODE_HIP_ONLY) {
                    "Solo disparar"
                } else {
                    "Apuntar y disparar"
                }
            },
            onStep = { _ ->
                val cur = SettingsPrefs.getMainFireMode(this)
                val next = if (cur == SettingsPrefs.FIRE_MODE_HIP_ONLY) {
                    SettingsPrefs.FIRE_MODE_ADS_AND_FIRE
                } else {
                    SettingsPrefs.FIRE_MODE_HIP_ONLY
                }
                SettingsPrefs.setMainFireMode(this, next)
            }
        )

        addStepperRow(
            container = container,
            title = "Modo ADS (Mira)",
            subtitle = "Cómo se activa el botón dedicado de apuntado.",
            getLabel = {
                if (SettingsPrefs.getAdsMode(this) == SettingsPrefs.ADS_MODE_TOGGLE) {
                    "Alternar"
                } else {
                    "Mantener"
                }
            },
            onStep = { _ ->
                val cur = SettingsPrefs.getAdsMode(this)
                val next = if (cur == SettingsPrefs.ADS_MODE_TOGGLE) {
                    SettingsPrefs.ADS_MODE_HOLD
                } else {
                    SettingsPrefs.ADS_MODE_TOGGLE
                }
                SettingsPrefs.setAdsMode(this, next)
            }
        )

        addStepperRow(
            container = container,
            title = "Curva del joystick",
            subtitle = "Respuesta de aceleración del movimiento táctil.",
            getLabel = {
                when (SettingsPrefs.getJoystickCurve(this)) {
                    SettingsPrefs.JOY_CURVE_PRECISE -> "Precisa"
                    SettingsPrefs.JOY_CURVE_FAST -> "Rápida"
                    else -> "Lineal"
                }
            },
            onStep = { delta ->
                val next = cycleIndex(SettingsPrefs.getJoystickCurve(this), 3, delta)
                SettingsPrefs.setJoystickCurve(this, next)
            }
        )

        addSectionTitle(container, "Sensibilidad y joystick")

        addSliderRow(
            container = container,
            title = "Sensibilidad general",
            min = 10,
            max = 100,
            getValue = { SettingsPrefs.getGeneralSensitivityPct(this) },
            setValue = { SettingsPrefs.setGeneralSensitivityPct(this, it) },
            formatValue = { "$it%" }
        )

        addSliderRow(
            container = container,
            title = "Sensibilidad ADS (mira)",
            min = 10,
            max = 100,
            getValue = { SettingsPrefs.getAdsSensitivityPct(this) },
            setValue = { SettingsPrefs.setAdsSensitivityPct(this, it) },
            formatValue = { "$it%" }
        )

        addSliderRow(
            container = container,
            title = "Multiplicador SMG / Carabina / Rifle",
            min = 50,
            max = 150,
            getValue = { SettingsPrefs.getSensMultSmgCarbinePct(this) },
            setValue = { SettingsPrefs.setSensMultSmgCarbinePct(this, it) },
            formatValue = { "$it%" }
        )

        addSliderRow(
            container = container,
            title = "Multiplicador Pistola",
            min = 50,
            max = 150,
            getValue = { SettingsPrefs.getSensMultPistolPct(this) },
            setValue = { SettingsPrefs.setSensMultPistolPct(this, it) },
            formatValue = { "$it%" }
        )

        addSliderRow(
            container = container,
            title = "Multiplicador DMR / Francotirador",
            min = 50,
            max = 150,
            getValue = { SettingsPrefs.getSensMultDmrSniperPct(this) },
            setValue = { SettingsPrefs.setSensMultDmrSniperPct(this, it) },
            formatValue = { "$it%" }
        )

        addSliderRow(
            container = container,
            title = "Multiplicador Cuerpo a cuerpo (Melee)",
            min = 50,
            max = 150,
            getValue = { SettingsPrefs.getSensMultMeleePct(this) },
            setValue = { SettingsPrefs.setSensMultMeleePct(this, it) },
            formatValue = { "$it%" }
        )

        addSliderRow(
            container = container,
            title = "Zona muerta del joystick",
            min = (TouchHudLayout.MIN_DEAD_ZONE * 100f).toInt(),
            max = (TouchHudLayout.MAX_DEAD_ZONE * 100f).toInt(),
            getValue = { Math.round(SettingsPrefs.getJoystickDeadZone(this) * 100f) },
            setValue = { SettingsPrefs.setJoystickDeadZone(this, it / 100f) },
            formatValue = { "$it%" }
        )

        addSectionTitle(container, "Giroscopio")

        addStepperRow(
            container = container,
            title = "Giroscopio",
            subtitle = if (hasGyroSensor) "Sensor disponible en este dispositivo." else "No detectado en este dispositivo.",
            getLabel = {
                if (hasGyroSensor && SettingsPrefs.isGyroEnabled(this)) "ON" else "OFF"
            },
            onStep = { _ ->
                if (hasGyroSensor) {
                    SettingsPrefs.setGyroEnabled(this, !SettingsPrefs.isGyroEnabled(this))
                    syncGyroEnabledState()
                }
            },
            enabled = hasGyroSensor
        )

        gyroSensSlider = addSliderRow(
            container = container,
            title = "Sensibilidad giroscopio",
            min = 10,
            max = 100,
            getValue = { SettingsPrefs.getGyroSensitivityPct(this) },
            setValue = { SettingsPrefs.setGyroSensitivityPct(this, it) },
            formatValue = { "$it%" }
        )

        gyroInvertYawStepper = addStepperRow(
            container = container,
            title = "Invertir Yaw (horizontal)",
            subtitle = null,
            getLabel = { onOffLabel(SettingsPrefs.isGyroInvertYaw(this)) },
            onStep = { _ -> SettingsPrefs.setGyroInvertYaw(this, !SettingsPrefs.isGyroInvertYaw(this)) }
        )

        gyroInvertPitchStepper = addStepperRow(
            container = container,
            title = "Invertir Pitch (vertical)",
            subtitle = null,
            getLabel = { onOffLabel(SettingsPrefs.isGyroInvertPitch(this)) },
            onStep = { _ -> SettingsPrefs.setGyroInvertPitch(this, !SettingsPrefs.isGyroInvertPitch(this)) }
        )

        addSectionTitle(container, "Distribución táctil")

        val hudEditorBtn = Button(this).apply {
            text = "Personalizar HUD táctil"
            isAllCaps = false
            setTextColor(COLOR_TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
            setBackgroundResource(R.drawable.bg_settings_tab_selected)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(42)
            ).apply {
                topMargin = dp(4)
                bottomMargin = dp(4)
            }
            setOnClickListener {
                SoundManager.playUiClick()
                startActivity(Intent(this@SettingsActivity, HudEditorActivity::class.java))
            }
        }
        container.addView(hudEditorBtn)
    }

    // ============================================================
    // Pestaña 2: Gráficos
    // ============================================================
    private fun buildGraphicsTab(container: LinearLayout) {
        addSectionTitle(container, "Rendimiento y cámara")

        addStepperRow(
            container = container,
            title = "Calidad gráfica",
            subtitle = "Ajuste optimizado para Android 4.4.2 (API 19).",
            getLabel = {
                when (SettingsPrefs.getQuality(this)) {
                    GamePrefs.QUALITY_LOW -> "Baja (API 19)"
                    GamePrefs.QUALITY_HIGH -> "Alta"
                    else -> "Media"
                }
            },
            onStep = { delta ->
                val next = cycleIndex(SettingsPrefs.getQuality(this), 3, delta)
                SettingsPrefs.setQuality(this, next)
            }
        )

        addStepperRow(
            container = container,
            title = "Límite de FPS",
            subtitle = "30 ahorra batería · 60 estándar · 90 máxima fluidez.",
            getLabel = { "${SettingsPrefs.getTargetFps(this)} FPS" },
            onStep = { delta ->
                val cur = SettingsPrefs.getTargetFps(this)
                val next = if (delta >= 0) {
                    when (cur) {
                        30 -> 60
                        60 -> 90
                        else -> 30
                    }
                } else {
                    when (cur) {
                        30 -> 90
                        90 -> 60
                        else -> 30
                    }
                }
                SettingsPrefs.setTargetFps(this, next)
            }
        )

        addStepperRow(
            container = container,
            title = "Mostrar FPS",
            subtitle = "Muestra los FPS en la esquina superior derecha durante la partida.",
            getLabel = { if (SettingsPrefs.isShowFpsEnabled(this)) "ON" else "OFF" },
            onStep = { _ ->
                SettingsPrefs.setShowFpsEnabled(this, !SettingsPrefs.isShowFpsEnabled(this))
            }
        )

        addStepperRow(
            container = container,
            title = "FOV 1P",
            subtitle = "Ángulo base de cámara en primera persona (pasos de 5°).",
            getLabel = { "${SettingsPrefs.getFov1pDeg(this)}\u00B0" },
            onStep = { delta ->
                val cur = SettingsPrefs.getFov1pDeg(this)
                val step = if (delta >= 0) SettingsPrefs.FOV_STEP_DEG else -SettingsPrefs.FOV_STEP_DEG
                var next = cur + step
                if (next > SettingsPrefs.MAX_FOV_1P_DEG) next = SettingsPrefs.MIN_FOV_1P_DEG
                if (next < SettingsPrefs.MIN_FOV_1P_DEG) next = SettingsPrefs.MAX_FOV_1P_DEG
                SettingsPrefs.setFov1pDeg(this, next)
            }
        )

        addStepperRow(
            container = container,
            title = "FOV 3P",
            subtitle = "Ángulo base de cámara en tercera persona (pasos de 5°).",
            getLabel = { "${SettingsPrefs.getFov3pDeg(this)}\u00B0" },
            onStep = { delta ->
                val cur = SettingsPrefs.getFov3pDeg(this)
                val step = if (delta >= 0) SettingsPrefs.FOV_STEP_DEG else -SettingsPrefs.FOV_STEP_DEG
                var next = cur + step
                if (next > SettingsPrefs.MAX_FOV_3P_DEG) next = SettingsPrefs.MIN_FOV_3P_DEG
                if (next < SettingsPrefs.MIN_FOV_3P_DEG) next = SettingsPrefs.MAX_FOV_3P_DEG
                SettingsPrefs.setFov3pDeg(this, next)
            }
        )

        addStepperRow(
            container = container,
            title = "FOV dinámico",
            subtitle = "Amplía suavemente el campo al correr, deslizarse o activar impulso.",
            getLabel = { if (SettingsPrefs.isDynamicFovEnabled(this)) "ON" else "OFF" },
            onStep = { _ ->
                SettingsPrefs.setDynamicFovEnabled(this, !SettingsPrefs.isDynamicFovEnabled(this))
            }
        )

        addStepperRow(
            container = container,
            title = "Escala de resolución",
            subtitle = "Reduce carga GPU en dispositivos de gama baja.",
            getLabel = {
                when (SettingsPrefs.getResolutionScale(this)) {
                    SettingsPrefs.RES_SCALE_LOW -> "Baja"
                    SettingsPrefs.RES_SCALE_MEDIUM -> "Media"
                    else -> "Nativa"
                }
            },
            onStep = { delta ->
                val next = cycleIndex(SettingsPrefs.getResolutionScale(this), 3, delta)
                SettingsPrefs.setResolutionScale(this, next)
            }
        )

        addSectionTitle(container, "Skins y texturas")

        addStepperRow(
            container = container,
            title = "Filtro de textura de skins",
            subtitle = "NEAREST mantiene estilo voxel nítido; LINEAR suaviza.",
            getLabel = { SettingsPrefs.getTextureFilter(this) },
            onStep = { _ ->
                val next = if (SettingsPrefs.isLinearTextureFilter(this)) {
                    SettingsPrefs.FILTER_NEAREST
                } else {
                    SettingsPrefs.FILTER_LINEAR
                }
                SettingsPrefs.setTextureFilter(this, next)
            }
        )

        addStepperRow(
            container = container,
            title = "Capa overlay de skin (API 19)",
            subtitle = "Muestra sombreros, chaquetas y accesorios 3D.",
            getLabel = { onOffLabel(SettingsPrefs.isOverlayEnabled(this)) },
            onStep = { _ -> SettingsPrefs.setOverlayEnabled(this, !SettingsPrefs.isOverlayEnabled(this)) }
        )

        addSectionTitle(container, "Efectos de combate")

        addStepperRow(
            container = container,
            title = "Nivel de efectos",
            subtitle = "Control maestro del pool de partículas y trazadores.",
            getLabel = {
                when (SettingsPrefs.getEffectsLevel(this)) {
                    SettingsPrefs.EFFECTS_OFF -> "OFF"
                    SettingsPrefs.EFFECTS_LOW -> "Bajo"
                    else -> "Alto"
                }
            },
            onStep = { delta ->
                val next = cycleIndex(SettingsPrefs.getEffectsLevel(this), 3, delta)
                SettingsPrefs.setEffectsLevel(this, next)
                fxShellsStepper?.refresh?.invoke()
                fxMuzzleStepper?.refresh?.invoke()
                fxImpactsStepper?.refresh?.invoke()
            }
        )

        fxShellsStepper = addStepperRow(
            container = container,
            title = "Casquillos",
            subtitle = null,
            getLabel = { onOffLabel(SettingsPrefs.isFxShellsEnabled(this)) },
            onStep = { _ -> SettingsPrefs.setFxShellsEnabled(this, !SettingsPrefs.isFxShellsEnabled(this)) }
        )

        fxMuzzleStepper = addStepperRow(
            container = container,
            title = "Fogonazo",
            subtitle = null,
            getLabel = { onOffLabel(SettingsPrefs.isFxMuzzleFlashEnabled(this)) },
            onStep = { _ -> SettingsPrefs.setFxMuzzleFlashEnabled(this, !SettingsPrefs.isFxMuzzleFlashEnabled(this)) }
        )

        fxImpactsStepper = addStepperRow(
            container = container,
            title = "Impactos / Trazadores",
            subtitle = null,
            getLabel = { onOffLabel(SettingsPrefs.isFxImpactsTracersEnabled(this)) },
            onStep = { _ -> SettingsPrefs.setFxImpactsTracersEnabled(this, !SettingsPrefs.isFxImpactsTracersEnabled(this)) }
        )

        // Subsección desplegable Debug separada visualmente
        val debugHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(R.drawable.bg_settings_row)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(10)
                bottomMargin = dp(4)
            }
        }
        val debugTitle = TextView(this).apply {
            text = "Debug"
            setTextColor(COLOR_WARN_ACCENT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val debugChevron = TextView(this).apply {
            text = "Mostrar +"
            setTextColor(COLOR_TEXT_SECONDARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.DEFAULT_BOLD
        }
        debugHeaderLabel = debugChevron
        debugHeader.addView(debugTitle)
        debugHeader.addView(debugChevron)

        val debugBody = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        debugContentContainer = debugBody

        debugHeader.setOnClickListener {
            SoundManager.playUiClick()
            debugExpanded = !debugExpanded
            debugBody.visibility = if (debugExpanded) View.VISIBLE else View.GONE
            debugHeaderLabel?.text = if (debugExpanded) "Ocultar -" else "Mostrar +"
        }

        addStepperRow(
            container = debugBody,
            title = "Wireframe Hitboxes (6 extremidades)",
            subtitle = "Dibuja las cajas de colisión de cabeza, torso y extremidades.",
            getLabel = { onOffLabel(SettingsPrefs.isHitboxDebugWireframeEnabled(this)) },
            onStep = { _ ->
                SettingsPrefs.setHitboxDebugWireframeEnabled(
                    this,
                    !SettingsPrefs.isHitboxDebugWireframeEnabled(this)
                )
            }
        )

        container.addView(debugHeader)
        container.addView(debugBody)
    }

    // ============================================================
    // Pestaña 3: HUD / Jugabilidad
    // ============================================================
    private fun buildHudTab(container: LinearLayout) {
        addSectionTitle(container, "Información en combate")

        addStepperRow(
            container = container,
            title = "Formato de killfeed",
            subtitle = "Narrativo incluye el arma y calavera (con fallback API 19).",
            getLabel = {
                when (SettingsPrefs.getKillfeedFormat(this)) {
                    SettingsPrefs.KILLFEED_COMPACT -> "Compacto"
                    SettingsPrefs.KILLFEED_HIDDEN -> "Oculto"
                    else -> "Narrativo + HS"
                }
            },
            onStep = { delta ->
                val next = cycleIndex(SettingsPrefs.getKillfeedFormat(this), 3, delta)
                SettingsPrefs.setKillfeedFormat(this, next)
            }
        )

        addStepperRow(
            container = container,
            title = "Contador de placas",
            subtitle = "Muestra barra segmentada de blindaje y estado en botón.",
            getLabel = { onOffLabel(SettingsPrefs.isPlateCounterShown(this)) },
            onStep = { _ -> SettingsPrefs.setPlateCounterShown(this, !SettingsPrefs.isPlateCounterShown(this)) }
        )

        addStepperRow(
            container = container,
            title = "Hitmarker de headshot",
            subtitle = "Resalta con doble marca los impactos críticos en la cabeza.",
            getLabel = { onOffLabel(SettingsPrefs.isHeadshotHitmarkerShown(this)) },
            onStep = { _ ->
                SettingsPrefs.setHeadshotHitmarkerShown(this, !SettingsPrefs.isHeadshotHitmarkerShown(this))
            }
        )
    }

    // ============================================================
    // Pestaña 4: Habilidades
    // ============================================================
    private fun buildSkillsTab(container: LinearLayout) {
        addSectionTitle(container, "Avisos del sistema de habilidades")

        addStepperRow(
            container = container,
            title = "Indicador de cooldown en HUD",
            subtitle = "Muestra estado y tiempo restante de la habilidad activa.",
            getLabel = { onOffLabel(SettingsPrefs.isSkillCooldownHudShown(this)) },
            onStep = { _ ->
                SettingsPrefs.setSkillCooldownHudShown(this, !SettingsPrefs.isSkillCooldownHudShown(this))
            }
        )

        addStepperRow(
            container = container,
            title = "Alerta de Maestría de Arma activa",
            subtitle = "Indica cuando el arma equipada recibe bono de rama.",
            getLabel = { onOffLabel(SettingsPrefs.isWeaponMasteryAlertShown(this)) },
            onStep = { _ ->
                SettingsPrefs.setWeaponMasteryAlertShown(this, !SettingsPrefs.isWeaponMasteryAlertShown(this))
            }
        )

        addStepperRow(
            container = container,
            title = "Aviso visual de ranura activa",
            subtitle = "Notifica brevemente al activar tu habilidad del slot 3.",
            getLabel = { onOffLabel(SettingsPrefs.isActiveSkillNoticeShown(this)) },
            onStep = { _ ->
                SettingsPrefs.setActiveSkillNoticeShown(this, !SettingsPrefs.isActiveSkillNoticeShown(this))
            }
        )
    }

    // ============================================================
    // Pestaña 5: Red LAN / Online
    // ============================================================
    private fun buildNetworkTab(container: LinearLayout) {
        addSectionTitle(container, "Sincronización UDP y telemetría")

        addStepperRow(
            container = container,
            title = "Retardo de interpolación UDP",
            subtitle = "Más bajo reduce latencia; más alto suaviza movimientos (< 50 / 100 / 150 ms >).",
            getLabel = { "${SettingsPrefs.getInterpDelayMs(this)} ms" },
            onStep = { delta ->
                val options = INTERP_OPTIONS_MS
                val cur = SettingsPrefs.getInterpDelayMs(this)
                val curIdx = options.indexOf(cur).let { if (it < 0) 1 else it }
                val nextIdx = cycleIndex(curIdx, options.size, delta)
                SettingsPrefs.setInterpDelayMs(this, options[nextIdx])
            }
        )

        addStepperRow(
            container = container,
            title = "Estadísticas de red en partida",
            subtitle = "Muestra RTT, jitter, paquetes descartados e interpolación.",
            getLabel = { onOffLabel(SettingsPrefs.isNetStatsOverlayEnabled(this)) },
            onStep = { _ ->
                SettingsPrefs.setNetStatsOverlayEnabled(this, !SettingsPrefs.isNetStatsOverlayEnabled(this))
            }
        )

        addSectionTitle(container, "Modo de red y Relay Online")

        addStepperRow(
            container = container,
            title = "Modo de red",
            subtitle = "Elige LAN local UDP o salas Online con código corto vía relay.",
            getLabel = {
                if (SettingsPrefs.getNetworkModeReserved(this) == SettingsPrefs.NET_MODE_ONLINE) {
                    "Online"
                } else {
                    "LAN"
                }
            },
            onStep = { _ ->
                val cur = SettingsPrefs.getNetworkModeReserved(this)
                val next = if (cur == SettingsPrefs.NET_MODE_ONLINE) {
                    SettingsPrefs.NET_MODE_LAN
                } else {
                    SettingsPrefs.NET_MODE_ONLINE
                }
                SettingsPrefs.setNetworkModeReserved(this, next)
            }
        )

        addRelayEndpointRow(container)
    }

    private fun addRelayEndpointRow(container: LinearLayout) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(R.drawable.bg_settings_row)
            setPadding(dp(12), dp(8), dp(10), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(6)
            }
        }

        val leftCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = dp(10)
            }
        }
        val titleTv = TextView(this).apply {
            text = "Servidor Online (Avanzado)"
            setTextColor(COLOR_TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
        }
        val subTv = TextView(this).apply {
            text = "Por defecto: ${SettingsPrefs.DEFAULT_ONLINE_SERVER_URL}. Solo modifica si usas un servidor o relay UDP propio."
            setTextColor(COLOR_TEXT_MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(1)
            }
        }
        leftCol.addView(titleTv)
        leftCol.addView(subTv)

        val advancedWrap = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(dp(12), dp(6), dp(10), dp(6))
            setBackgroundResource(R.drawable.bg_settings_row)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(6)
            }
        }
        val advLabel = TextView(this).apply {
            text = "Endpoint personalizado"
            setTextColor(COLOR_TEXT_MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val editBtn = Button(this).apply {
            setTextColor(COLOR_VALUE_TEXT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.DEFAULT_BOLD
            setBackgroundResource(R.drawable.bg_settings_stepper_value)
            isAllCaps = false
            setSingleLine(true)
            setPadding(dp(12), 0, dp(12), 0)
            minWidth = dp(170)
            minHeight = 0
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                dp(36)
            )
        }
        val refreshRelayBtn = {
            val url = SettingsPrefs.getOnlineServerUrl(this)
            editBtn.text = if (com.sindako.fararena.network.OnlineRelayTransport.isHttpOrWsEndpoint(url)) {
                com.sindako.fararena.network.OnlineRelayTransport.displayHost(url)
            } else {
                "$url:${SettingsPrefs.getOnlineRelayPort(this)}"
            }
        }
        refreshRelayBtn()
        refreshActions.add(refreshRelayBtn)

        editBtn.setOnClickListener {
            SoundManager.playUiClick()
            showRelayConfigDialog(refreshRelayBtn)
        }
        advancedWrap.addView(advLabel)
        advancedWrap.addView(editBtn)

        val toggleBtn = Button(this).apply {
            text = "Avanzado"
            setTextColor(COLOR_VALUE_TEXT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.DEFAULT_BOLD
            setBackgroundResource(R.drawable.bg_settings_stepper_value)
            isAllCaps = false
            setPadding(dp(12), 0, dp(12), 0)
            minHeight = 0
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                dp(34)
            )
            setOnClickListener {
                SoundManager.playUiClick()
                val show = advancedWrap.visibility != View.VISIBLE
                advancedWrap.visibility = if (show) View.VISIBLE else View.GONE
                text = if (show) "Ocultar" else "Avanzado"
            }
        }

        row.addView(leftCol)
        row.addView(toggleBtn)
        container.addView(row)
        container.addView(advancedWrap)
    }

    private fun showRelayConfigDialog(onUpdated: () -> Unit) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(10), dp(18), dp(4))
        }
        val hostInput = EditText(this).apply {
            hint = "URL HTTPS/WSS o host UDP manual"
            setText(SettingsPrefs.getOnlineServerUrl(this@SettingsActivity))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine(true)
        }
        val portInput = EditText(this).apply {
            hint = "Puerto (443 HTTPS o ej. 45460 UDP)"
            setText(SettingsPrefs.getOnlineRelayPort(this@SettingsActivity).toString())
            inputType = InputType.TYPE_CLASS_NUMBER
            setSingleLine(true)
        }
        box.addView(hostInput)
        box.addView(portInput)

        AlertDialog.Builder(this)
            .setTitle("Servidor Online (Avanzado)")
            .setView(box)
            .setNeutralButton("Por defecto") { _, _ ->
                SettingsPrefs.setOnlineServerUrl(this, SettingsPrefs.DEFAULT_ONLINE_SERVER_URL)
                SettingsPrefs.setOnlineRelayHost(this, SettingsPrefs.DEFAULT_ONLINE_SERVER_URL)
                SettingsPrefs.setOnlineRelayPort(this, SettingsPrefs.DEFAULT_ONLINE_RELAY_PORT)
                onUpdated()
            }
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Guardar") { _, _ ->
                val cleanHost = hostInput.text.toString().trim()
                val parsedPort = portInput.text.toString().trim().toIntOrNull()
                    ?: SettingsPrefs.DEFAULT_ONLINE_RELAY_PORT
                if (cleanHost.isEmpty()) {
                    Toast.makeText(this, "Ingresa una URL o host válido", Toast.LENGTH_SHORT).show()
                } else {
                    SettingsPrefs.setOnlineServerUrl(this, cleanHost)
                    SettingsPrefs.setOnlineRelayHost(this, cleanHost)
                    SettingsPrefs.setOnlineRelayPort(this, parsedPort)
                    onUpdated()
                }
            }
            .show()
    }

    // ============================================================
    // Pestaña 6: Audio
    // ============================================================
    private fun buildAudioTab(container: LinearLayout) {
        addSectionTitle(container, "Volúmenes")

        addSliderRow(
            container = container,
            title = "Volumen maestro",
            min = 0,
            max = 100,
            getValue = { SettingsPrefs.getMasterVolume(this) },
            setValue = {
                SettingsPrefs.setMasterVolume(this, it)
                SoundManager.reloadPreferences(this)
            },
            formatValue = { "$it%" }
        )

        addSliderRow(
            container = container,
            title = "Música de menú",
            min = 0,
            max = 100,
            getValue = { SettingsPrefs.getMusicVolume(this) },
            setValue = {
                SettingsPrefs.setMusicVolume(this, it)
                SoundManager.reloadPreferences(this)
            },
            formatValue = { "$it%" }
        )

        addSliderRow(
            container = container,
            title = "Efectos (SFX)",
            min = 0,
            max = 100,
            getValue = { SettingsPrefs.getSfxVolume(this) },
            setValue = {
                SettingsPrefs.setSfxVolume(this, it)
                SoundManager.reloadPreferences(this)
            },
            formatValue = { "$it%" }
        )

        addSliderRow(
            container = container,
            title = "Interfaz / HUD",
            min = 0,
            max = 100,
            getValue = { SettingsPrefs.getHudVolume(this) },
            setValue = {
                SettingsPrefs.setHudVolume(this, it)
                SoundManager.reloadPreferences(this)
            },
            formatValue = { "$it%" }
        )

        addSliderRow(
            container = container,
            title = "Pasos y alertas",
            min = 0,
            max = 100,
            getValue = { SettingsPrefs.getFootstepsAlertsVolume(this) },
            setValue = {
                SettingsPrefs.setFootstepsAlertsVolume(this, it)
                SoundManager.reloadPreferences(this)
            },
            formatValue = { "$it%" }
        )

        addSectionTitle(container, "Salida")

        addStepperRow(
            container = container,
            title = "Modo de salida",
            subtitle = "Estéreo recomendado para posicionar sonidos en arena.",
            getLabel = {
                if (SettingsPrefs.getAudioOutputMode(this) == SettingsPrefs.AUDIO_OUTPUT_MONO) {
                    "Mono"
                } else {
                    "Estéreo"
                }
            },
            onStep = { _ ->
                val cur = SettingsPrefs.getAudioOutputMode(this)
                val next = if (cur == SettingsPrefs.AUDIO_OUTPUT_MONO) {
                    SettingsPrefs.AUDIO_OUTPUT_STEREO
                } else {
                    SettingsPrefs.AUDIO_OUTPUT_MONO
                }
                SettingsPrefs.setAudioOutputMode(this, next)
                SoundManager.reloadPreferences(this)
            }
        )
    }

    // ============================================================
    // Pestaña 7: Accesibilidad
    // ============================================================
    private fun buildAccessibilityTab(container: LinearLayout) {
        addSectionTitle(container, "Lectura y contraste")

        addStepperRow(
            container = container,
            title = "Escala de fuente del HUD",
            subtitle = "Ajusta tamaño de etiquetas, munición y killfeed.",
            getLabel = {
                when (SettingsPrefs.getHudFontScale(this)) {
                    SettingsPrefs.FONT_SCALE_LARGE -> "Grande (115%)"
                    SettingsPrefs.FONT_SCALE_XLARGE -> "Muy grande (130%)"
                    else -> "Normal (100%)"
                }
            },
            onStep = { delta ->
                val next = cycleIndex(SettingsPrefs.getHudFontScale(this), 3, delta)
                SettingsPrefs.setHudFontScale(this, next)
            }
        )

        addStepperRow(
            container = container,
            title = "Modo daltonismo (hitmarkers)",
            subtitle = "Adapta paleta de marcas de impacto y críticos.",
            getLabel = {
                when (SettingsPrefs.getColorblindMode(this)) {
                    SettingsPrefs.COLORBLIND_PROTANOPIA -> "Protanopia"
                    SettingsPrefs.COLORBLIND_DEUTERANOPIA -> "Deuteranopia"
                    SettingsPrefs.COLORBLIND_TRITANOPIA -> "Tritanopia"
                    else -> "Ninguno"
                }
            },
            onStep = { delta ->
                val next = cycleIndex(SettingsPrefs.getColorblindMode(this), 4, delta)
                SettingsPrefs.setColorblindMode(this, next)
            }
        )

        addSectionTitle(container, "Respuesta táctil")

        addStepperRow(
            container = container,
            title = "Vibración háptica suave",
            subtitle = "Pulso táctil ligero al disparar y activar acciones.",
            getLabel = { onOffLabel(SettingsPrefs.isHapticFeedbackEnabled(this)) },
            onStep = { _ ->
                SettingsPrefs.setHapticFeedbackEnabled(this, !SettingsPrefs.isHapticFeedbackEnabled(this))
            }
        )
    }

    // ============================================================
    // Componentes unificados (< Valor > Stepper y SeekBar)
    // ============================================================
    private fun addSectionTitle(container: LinearLayout, text: String) {
        val tv = TextView(this).apply {
            this.text = text.uppercase()
            setTextColor(COLOR_SECTION_LABEL)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = if (container.childCount == 0) dp(2) else dp(12)
                bottomMargin = dp(5)
            }
        }
        container.addView(tv)
    }

    private fun addStepperRow(
        container: LinearLayout,
        title: String,
        subtitle: String?,
        getLabel: () -> String,
        onStep: (delta: Int) -> Unit,
        enabled: Boolean = true
    ): StepperBinding {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(R.drawable.bg_settings_row)
            setPadding(dp(12), dp(8), dp(10), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(6)
            }
        }

        val leftCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = dp(10)
            }
        }
        val titleTv = TextView(this).apply {
            text = title
            setTextColor(COLOR_TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
        }
        leftCol.addView(titleTv)

        if (!subtitle.isNullOrEmpty()) {
            val subTv = TextView(this).apply {
                text = subtitle
                setTextColor(COLOR_TEXT_MUTED)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = dp(1)
                }
            }
            leftCol.addView(subTv)
        }

        val stepperGroup = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val prevBtn = Button(this).apply {
            text = "<"
            setTextColor(COLOR_TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.DEFAULT_BOLD
            setBackgroundResource(R.drawable.bg_stepper_btn)
            minWidth = 0
            minHeight = 0
            setPadding(0, 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(34))
        }

        val valueTv = TextView(this).apply {
            gravity = Gravity.CENTER
            setTextColor(COLOR_VALUE_TEXT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.DEFAULT_BOLD
            setBackgroundResource(R.drawable.bg_settings_stepper_value)
            setSingleLine(true)
            setPadding(dp(8), 0, dp(8), 0)
            minWidth = dp(126)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                dp(34)
            ).apply {
                leftMargin = dp(4)
                rightMargin = dp(4)
            }
        }

        val nextBtn = Button(this).apply {
            text = ">"
            setTextColor(COLOR_TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.DEFAULT_BOLD
            setBackgroundResource(R.drawable.bg_stepper_btn)
            minWidth = 0
            minHeight = 0
            setPadding(0, 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(34))
        }

        val refreshFn: () -> Unit = {
            valueTv.text = getLabel()
        }
        prevBtn.setOnClickListener {
            onStep(-1)
            refreshFn()
            SoundManager.playUiClick()
        }
        nextBtn.setOnClickListener {
            onStep(1)
            refreshFn()
            SoundManager.playUiClick()
        }

        stepperGroup.addView(prevBtn)
        stepperGroup.addView(valueTv)
        stepperGroup.addView(nextBtn)

        row.addView(leftCol)
        row.addView(stepperGroup)
        container.addView(row)

        val binding = StepperBinding(valueTv, prevBtn, nextBtn, row, refreshFn)
        binding.setEnabledState(enabled)
        refreshActions.add(refreshFn)
        return binding
    }

    private fun addSliderRow(
        container: LinearLayout,
        title: String,
        min: Int,
        max: Int,
        getValue: () -> Int,
        setValue: (Int) -> Unit,
        formatValue: (Int) -> String
    ): SliderBinding {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_settings_row)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(6)
            }
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val titleTv = TextView(this).apply {
            text = title
            setTextColor(COLOR_TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val valueTv = TextView(this).apply {
            setTextColor(COLOR_VALUE_TEXT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.END
            minWidth = dp(52)
        }

        header.addView(titleTv)
        header.addView(valueTv)

        val range = (max - min).coerceAtLeast(1)
        val seekBar = SeekBar(this).apply {
            this.max = range
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(4)
            }
        }

        var updatingFromCode = false
        val refreshFn: () -> Unit = {
            val v = getValue().coerceIn(min, max)
            updatingFromCode = true
            seekBar.progress = v - min
            valueTv.text = formatValue(v)
            updatingFromCode = false
        }

        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                if (updatingFromCode) return
                val v = (min + progress).coerceIn(min, max)
                valueTv.text = formatValue(v)
                if (fromUser) {
                    setValue(v)
                }
            }

            override fun onStartTrackingTouch(sb: SeekBar?) {
                // Sin uso
            }

            override fun onStopTrackingTouch(sb: SeekBar?) {
                if (activeTabIndex == TAB_AUDIO) {
                    SoundManager.playUiClick()
                }
            }
        })

        row.addView(header)
        row.addView(seekBar)
        container.addView(row)

        val binding = SliderBinding(seekBar, valueTv, row, refreshFn)
        refreshActions.add(refreshFn)
        return binding
    }

    private fun cycleIndex(current: Int, size: Int, delta: Int): Int {
        if (size <= 0) return 0
        var next = (current + delta) % size
        if (next < 0) next += size
        return next
    }

    private fun onOffLabel(enabled: Boolean): String = if (enabled) "ON" else "OFF"

    private fun dp(value: Int): Int = (value * density + 0.5f).toInt()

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

    private companion object {
        const val TAB_CONTROLS: Int = 0
        const val TAB_GRAPHICS: Int = 1
        const val TAB_HUD: Int = 2
        const val TAB_SKILLS: Int = 3
        const val TAB_NETWORK: Int = 4
        const val TAB_AUDIO: Int = 5
        const val TAB_ACCESSIBILITY: Int = 6

        val INTERP_OPTIONS_MS: IntArray = intArrayOf(50, 100, 150)

        val COLOR_TEXT_PRIMARY: Int = 0xFFF2F5FC.toInt()
        val COLOR_TEXT_SECONDARY: Int = 0xFFC2CCE2.toInt()
        val COLOR_TEXT_MUTED: Int = 0xFF8C97B4.toInt()
        val COLOR_SECTION_LABEL: Int = 0xFF8F9CF5.toInt()
        val COLOR_VALUE_TEXT: Int = 0xFFD9E6FF.toInt()
        val COLOR_WARN_ACCENT: Int = 0xFFF5B856.toInt()
    }
}
