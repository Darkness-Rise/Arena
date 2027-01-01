package com.sindako.fararena

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView

class SplashActivity : Activity() {

    private val handler: Handler = Handler(Looper.getMainLooper())
    private var combatView: SplashCombatView? = null
    private var progressFillView: View? = null
    private var statusView: TextView? = null
    private var percentView: TextView? = null
    private var skipButton: Button? = null

    private var navigated: Boolean = false
    private var isResumedState: Boolean = false
    private var isCombatResumed: Boolean = false
    private var skipVisible: Boolean = false
    @Volatile
    private var initComplete: Boolean = false
    @Volatile
    private var isDestroyedFlag: Boolean = false

    private var accumulatedActiveMs: Long = 0L
    private var resumeRealtimeMs: Long = 0L
    private var lastDisplayedPercent: Int = -1

    private val tickRunnable: Runnable = object : Runnable {
        override fun run() {
            if (!isResumedState || navigated || isFinishing || isDestroyedFlag) return

            val now = SystemClock.elapsedRealtime()
            val totalMs = accumulatedActiveMs + (now - resumeRealtimeMs)

            if (!skipVisible && totalMs >= SKIP_REVEAL_DELAY_MS) {
                skipVisible = true
                skipButton?.visibility = View.VISIBLE
            }

            val timeRatio = (totalMs.toFloat() / MIN_SPLASH_DURATION_MS.toFloat()).coerceIn(0f, 1f)
            val visualRatio = if (timeRatio >= 1f && !initComplete) 0.99f else timeRatio
            updateProgressUi(visualRatio)

            if (totalMs >= MIN_SPLASH_DURATION_MS && initComplete) {
                openMenuActivity()
                return
            }

            handler.postDelayed(this, TICK_INTERVAL_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        SkinRepository.ensureInitialized(this)
        setContentView(R.layout.activity_splash)
        combatView = findViewById(R.id.splash_combat_view)
        progressFillView = findViewById(R.id.view_splash_progress_fill)
        statusView = findViewById(R.id.tv_splash_status)
        percentView = findViewById(R.id.tv_splash_percent)
        skipButton = findViewById(R.id.btn_splash_skip)

        progressFillView?.let { bar ->
            bar.pivotX = 0f
            bar.scaleX = 0f
        }

        skipButton?.setOnClickListener {
            openMenuActivity()
        }

        startBackgroundWarmup()
        applyImmersiveFullscreen()
    }

    private fun startBackgroundWarmup() {
        val appCtx = applicationContext
        val warmupThread = Thread(
            Runnable {
                try {
                    if (!isDestroyedFlag) {
                        LoadoutPrefs.loadWeaponsSnapshot(appCtx)
                    }
                    if (!isDestroyedFlag) {
                        SkinPrefs.loadSnapshot(appCtx)
                    }
                    if (!isDestroyedFlag) {
                        SettingsPrefs.getTargetFps(appCtx)
                        GamePrefs.isLinearSkinFilter(appCtx)
                    }
                    if (!isDestroyedFlag) {
                        WeaponCatalog.ALL_WEAPONS.size
                        SkinRepository.getSkinLabel(appCtx)
                    }
                } catch (_: Exception) {
                    // Continúa sin bloquear la entrada al menú
                } finally {
                    initComplete = true
                }
            },
            "FarArenaWarmup"
        )
        warmupThread.isDaemon = true
        warmupThread.start()
    }

    override fun onResume() {
        super.onResume()
        applyImmersiveFullscreen()
        isResumedState = true
        resumeRealtimeMs = SystemClock.elapsedRealtime()
        if (!isCombatResumed) {
            combatView?.onResume()
            isCombatResumed = true
        }
        handler.removeCallbacks(tickRunnable)
        handler.post(tickRunnable)
    }

    override fun onPause() {
        if (isResumedState) {
            accumulatedActiveMs += (SystemClock.elapsedRealtime() - resumeRealtimeMs).coerceAtLeast(0L)
            isResumedState = false
        }
        handler.removeCallbacks(tickRunnable)
        if (isCombatResumed) {
            combatView?.onPause()
            isCombatResumed = false
        }
        super.onPause()
    }

    override fun onDestroy() {
        isDestroyedFlag = true
        handler.removeCallbacksAndMessages(null)
        combatView?.releaseResources()
        combatView = null
        progressFillView = null
        statusView = null
        percentView = null
        skipButton = null
        super.onDestroy()
    }

    private fun updateProgressUi(ratio: Float) {
        val clamped = ratio.coerceIn(0f, 1f)
        progressFillView?.let { bar ->
            if (bar.pivotX != 0f) {
                bar.pivotX = 0f
            }
            bar.scaleX = clamped
        }

        val pct = (clamped * 100f).toInt().coerceIn(0, 100)
        if (pct != lastDisplayedPercent) {
            lastDisplayedPercent = pct
            percentView?.text = PERCENT_LABELS[pct]
        }
    }

    private fun openMenuActivity() {
        if (navigated || isFinishing || isDestroyedFlag) return
        navigated = true
        isResumedState = false
        handler.removeCallbacksAndMessages(null)

        val intent = Intent(this, MenuActivity::class.java)
        startActivity(intent)
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
        finish()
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
        const val MIN_SPLASH_DURATION_MS: Long = 30_000L
        const val SKIP_REVEAL_DELAY_MS: Long = 3_000L
        const val TICK_INTERVAL_MS: Long = 40L

        val PERCENT_LABELS: Array<String> = Array(101) { "$it%" }
    }
}
