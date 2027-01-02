package com.sindako.fararena

import android.annotation.TargetApi
import android.app.Activity
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Display
import android.view.Surface
import android.view.SurfaceHolder
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.Toast
import com.sindako.fararena.network.LanProtocol

class MainActivity : Activity() {

    private lateinit var networkManager: NetworkManager
    private var gameSurfaceView: GameSurfaceView? = null
    private var hudOverlayView: HudOverlayView? = null
    private var gameRendererRef: GameRenderer? = null
    private var pauseMenuController: PauseMenuController? = null
    private var matchHudController: MatchHudController? = null
    private var roundEndController: RoundEndController? = null
    private var showNetDebug: Boolean = false
    private var inGameView: Boolean = false
    private var isExiting: Boolean = false
    private var currentWeaponId: Int = 0
    private val slotDisplayNames: Array<String> = arrayOf("", "", "")
    private var deniedShown: Boolean = false
    private var lastAppliedResScale: Int = -1
    private var nativeSurfaceW: Int = 0
    private var nativeSurfaceH: Int = 0

    private val hudHandler: Handler = Handler(Looper.getMainLooper())
    private val hudRunnable: Runnable = object : Runnable {
        override fun run() {
            if (!inGameView) return
            updateHudOverlay()
            hudHandler.postDelayed(this, HUD_REFRESH_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        SkinRepository.ensureInitialized(this)
        SoundManager.acquire(this)
        SoundManager.setInMatch(true)
        startMatchFromIntent()
    }

    private fun startMatchFromIntent() {
        val roleName = intent.getStringExtra(GamePrefs.EXTRA_ROLE)
            ?: intent.getStringExtra("role")
        val isHostExtra = intent.getBooleanExtra(GamePrefs.EXTRA_IS_HOST, false)
        val role = when {
            roleName == NetworkManager.Role.HOST.name || isHostExtra -> NetworkManager.Role.HOST
            roleName == NetworkManager.Role.CLIENT.name -> NetworkManager.Role.CLIENT
            else -> NetworkManager.Role.OFFLINE
        }

        val hostIp = intent.getStringExtra(GamePrefs.EXTRA_HOST_IP)
            ?: intent.getStringExtra("hostIp")
        val hostPort = intent.getIntExtra(GamePrefs.EXTRA_HOST_PORT, GamePrefs.DEFAULT_HOST_PORT)
        val roomName = intent.getStringExtra(GamePrefs.EXTRA_ROOM_NAME) ?: "Sala FAR"
        val roundMinutes = if (intent.hasExtra(GamePrefs.EXTRA_ROUND_MINUTES)) {
            intent.getIntExtra(GamePrefs.EXTRA_ROUND_MINUTES, GamePrefs.DEFAULT_ROUND_MINUTES)
        } else {
            intent.getIntExtra("roundMinutes", GamePrefs.DEFAULT_ROUND_MINUTES)
        }
        val passwordHash = intent.getStringExtra(GamePrefs.EXTRA_PASSWORD_HASH) ?: ""
        val selectedMode = if (intent.hasExtra(GamePrefs.EXTRA_GAME_MODE)) {
            GameMode.fromCode(intent.getIntExtra(GamePrefs.EXTRA_GAME_MODE, GameMode.FFA_SKIRMISH.wireCode))
        } else {
            GameMode.fromWireName(intent.getStringExtra("gameMode"))
        }
        val selectedMapId = if (intent.hasExtra(GamePrefs.EXTRA_MAP_ID)) {
            MapId.fromCode(intent.getIntExtra(GamePrefs.EXTRA_MAP_ID, MapId.SUN_ARENA.wireCode))
        } else {
            MapId.fromWireName(intent.getStringExtra("mapId"))
        }
        val selectedKillLimit = intent.getIntExtra(GamePrefs.EXTRA_KILL_LIMIT, selectedMode.defaultKillLimit)
            .coerceIn(1, 100)

        val weapons = LoadoutPrefs.WeaponsSnapshot.fromIntent(intent, this)
        val persistedSkin = SkinPrefs.loadSnapshot(this)
        val skin = SkinPrefs.SkinSnapshot.fromIntent(intent, this).copy(
            passiveSkillId0 = persistedSkin.passiveSkillId0,
            passiveSkillId1 = persistedSkin.passiveSkillId1,
            passiveSkillLevel0 = persistedSkin.passiveSkillLevel0,
            passiveSkillLevel1 = persistedSkin.passiveSkillLevel1,
            activeSemiSkillId = persistedSkin.activeSemiSkillId,
            activeSemiSkillLevel = persistedSkin.activeSemiSkillLevel
        )
        val snapshot = LoadoutPrefs.LoadoutSnapshot.compose(weapons, skin)
        val isDebuggableBuild = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        if (isDebuggableBuild) {
            Log.d(
                "FarArenaSkills",
                "MainActivity role=$role S1=${skin.passiveSkillId0}(${SkillCatalog.shortNameForId(skin.passiveSkillId0)}) " +
                    "S2=${skin.passiveSkillId1}(${SkillCatalog.shortNameForId(skin.passiveSkillId1)}) " +
                    "S3=${skin.activeSemiSkillId}(${SkillCatalog.shortNameForId(skin.activeSemiSkillId)})"
            )
        }
        val rawWeaponId = if (intent.hasExtra(LoadoutPrefs.EXTRA_LOADOUT_WEAPON_ID)) {
            weapons.weaponIndex
        } else if (intent.hasExtra(GamePrefs.EXTRA_WEAPON_ID)) {
            intent.getIntExtra(GamePrefs.EXTRA_WEAPON_ID, weapons.weaponIndex)
        } else {
            intent.getIntExtra("weaponId", weapons.weaponIndex)
        }
        val rawSkinId = if (intent.hasExtra(SkinPrefs.EXTRA_SKIN_ID) || intent.hasExtra(LoadoutPrefs.EXTRA_LOADOUT_SKIN_ID)) {
            skin.presetSkinIndex
        } else if (intent.hasExtra(GamePrefs.EXTRA_SKIN_ID)) {
            intent.getIntExtra(GamePrefs.EXTRA_SKIN_ID, skin.presetSkinIndex)
        } else {
            intent.getIntExtra("skinId", skin.presetSkinIndex)
        }
        val weaponId = rawWeaponId.coerceIn(0, GamePrefs.WEAPON_NAMES.size - 1)
        val skinId = if (rawSkinId in 0 until GamePrefs.SKIN_NAMES.size) rawSkinId else 0
        val customSkinPath = intent.getStringExtra(GamePrefs.EXTRA_CUSTOM_SKIN_PATH)
            ?.takeIf { it.isNotEmpty() }
            ?: skin.resolveCustomSkinPath(this)
        val armModel = skin.armModelCode
        val overlayEnabled = if (intent.hasExtra(SkinPrefs.EXTRA_SKIN_OVERLAY) || intent.hasExtra(LoadoutPrefs.EXTRA_LOADOUT_OVERLAY)) {
            skin.overlayEnabled
        } else {
            SettingsPrefs.isOverlayEnabled(this)
        }
        val linearFilter = if (intent.hasExtra(GamePrefs.EXTRA_LINEAR_FILTER)) {
            intent.getBooleanExtra(GamePrefs.EXTRA_LINEAR_FILTER, SettingsPrefs.isLinearTextureFilter(this))
        } else {
            SettingsPrefs.isLinearTextureFilter(this)
        }
        val weaponDamage = weapons.activeWeapon().damage
        slotDisplayNames[0] = weapons.weaponForSlot(0).displayName
        slotDisplayNames[1] = weapons.weaponForSlot(1).displayName
        slotDisplayNames[2] = weapons.weaponForSlot(2).displayName
        val sensitivity = SettingsPrefs.getGeneralSensitivityRadians(this)
        val adsSensitivity = SettingsPrefs.getAdsSensitivityRadians(this)
        val quality = SettingsPrefs.getQuality(this)
        val targetFps = SettingsPrefs.getTargetFps(this)
        applyPreferredRefreshRate(targetFps)
        val interpDelayMs = SettingsPrefs.getInterpDelayMs(this).toLong()
        showNetDebug = SettingsPrefs.isNetStatsOverlayEnabled(this)
        currentWeaponId = weaponId
        deniedShown = false
        isExiting = false

        val useOnlineRelay = intent.getBooleanExtra(GamePrefs.EXTRA_USE_ONLINE, false)
        val onlineRoomCode = intent.getStringExtra(GamePrefs.EXTRA_ROOM_CODE).orEmpty()
        val relayHost = intent.getStringExtra(GamePrefs.EXTRA_RELAY_HOST)
            ?.trim()?.takeIf { it.isNotEmpty() }
            ?: SettingsPrefs.getOnlineRelayHost(this)
        val relayPort = intent.getIntExtra(
            GamePrefs.EXTRA_RELAY_PORT,
            SettingsPrefs.getOnlineRelayPort(this)
        ).coerceIn(1024, 65535)

        val adoptedHost = if (role == NetworkManager.Role.HOST) LanHostSession.consume() else null
        val adoptedClient = if (role == NetworkManager.Role.CLIENT) LanHostSession.consumeClient() else null
        networkManager = adoptedHost ?: adoptedClient ?: NetworkManager(this)
        networkManager.setInterpDelayMs(interpDelayMs)
        networkManager.setLocalProfile(weapons, skin)
        when (role) {
            NetworkManager.Role.HOST -> {
                if (adoptedHost == null) {
                    networkManager.startHost(
                        name = roomName,
                        roundMins = roundMinutes,
                        passwordHashHex = passwordHash,
                        skinId = skinId,
                        weaponDamage = weaponDamage,
                        port = hostPort,
                        mode = selectedMode,
                        customKillLimit = selectedKillLimit,
                        selectedMap = selectedMapId,
                        preferredHostTeam = intent.getIntExtra(GamePrefs.EXTRA_HOST_TEAM_ID, GameMode.TEAM_ALPHA),
                        useOnlineRelay = useOnlineRelay,
                        onlineRoomCode = onlineRoomCode,
                        relayHost = relayHost,
                        relayPort = relayPort
                    )
                }
            }
            NetworkManager.Role.CLIENT -> {
                if (adoptedClient == null) {
                    networkManager.startClient(
                        manualHostIp = hostIp,
                        hostPort = hostPort,
                        passwordHashHex = passwordHash,
                        skinId = skinId,
                        weaponDamage = weaponDamage,
                        mode = selectedMode,
                        selectedMap = selectedMapId,
                        useOnlineRelay = useOnlineRelay,
                        onlineRoomCode = onlineRoomCode,
                        relayHost = relayHost,
                        relayPort = relayPort
                    )
                }
            }
            NetworkManager.Role.OFFLINE -> {
                val teamRespawn = intent.getBooleanExtra(GamePrefs.EXTRA_OFFLINE_TEAM_RESPAWN, false)
                val maxBotsForMode = if (selectedMode.isRoundBased && !teamRespawn) {
                    SettingsPrefs.MAX_PRACTICE_BOTS_NO_RESPAWN
                } else {
                    SettingsPrefs.MAX_PRACTICE_BOTS_FFA
                }
                val practiceBotCount = intent.getIntExtra(
                    GamePrefs.EXTRA_OFFLINE_BOT_COUNT,
                    SettingsPrefs.getPracticeBotCount(this)
                ).coerceIn(SettingsPrefs.MIN_PRACTICE_BOTS, maxBotsForMode)
                networkManager.startOffline(
                    skinId = skinId,
                    weaponDamage = weaponDamage,
                    roundMins = roundMinutes,
                    mode = selectedMode,
                    customKillLimit = selectedKillLimit,
                    selectedMap = selectedMapId,
                    unlimitedTime = intent.getBooleanExtra(GamePrefs.EXTRA_OFFLINE_TIME_UNLIMITED, false),
                    teamRespawn = teamRespawn,
                    botCount = practiceBotCount
                )
            }
        }

        setContentView(R.layout.activity_game)

        val glContainer = findViewById<FrameLayout>(R.id.game_gl_container)
        val hudOverlay = HudOverlayView(this).apply {
            setLookSensitivity(sensitivity)
            setAdsSensitivity(adsSensitivity)
        }
        hudOverlayView = hudOverlay

        val debugHitboxes = SettingsPrefs.isHitboxDebugWireframeEnabled(this)
        val offlineTeamRespawn = intent.getBooleanExtra(GamePrefs.EXTRA_OFFLINE_TEAM_RESPAWN, false)
        val maxBotsForRenderer = if (selectedMode.isRoundBased && !offlineTeamRespawn) {
            SettingsPrefs.MAX_PRACTICE_BOTS_NO_RESPAWN
        } else {
            SettingsPrefs.MAX_PRACTICE_BOTS_FFA
        }
        val practiceBotCountForRenderer = intent.getIntExtra(
            GamePrefs.EXTRA_OFFLINE_BOT_COUNT,
            SettingsPrefs.getPracticeBotCount(this)
        ).coerceIn(SettingsPrefs.MIN_PRACTICE_BOTS, maxBotsForRenderer)
        val renderer = GameRenderer(networkManager, hudOverlay).apply {
            setFovSettings(
                fov1pDeg = SettingsPrefs.getFov1pDeg(this@MainActivity),
                fov3pDeg = SettingsPrefs.getFov3pDeg(this@MainActivity),
                dynamicFovEnabled = SettingsPrefs.isDynamicFovEnabled(this@MainActivity)
            )
            setPracticeBotCount(practiceBotCountForRenderer)
            setPracticeBotDifficulty(SettingsPrefs.getPracticeBotDifficulty(this@MainActivity))
            setPracticeBotOptions(
                fireEnabled = SettingsPrefs.isPracticeBotFireEnabled(this@MainActivity),
                reloadScale = SettingsPrefs.getPracticeBotReloadScale(this@MainActivity)
            )
            configure(
                weaponId = weaponId,
                skinId = skinId,
                quality = quality,
                targetFps = targetFps,
                customSkinPath = customSkinPath,
                armModelCode = armModel,
                overlayEnabled = overlayEnabled,
                linearSkinFilter = linearFilter,
                secondaryWeaponIndex = snapshot.secondaryIndex,
                debugHitboxes = debugHitboxes,
                primaryWeaponIdStr = weapons.primaryWeaponId,
                secondaryWeaponIdStr = weapons.secondaryWeaponId,
                meleeOrPistolIdStr = weapons.meleeOrPistolId,
                initialActiveSlot = weapons.activeSlot,
                mapIdCode = (adoptedHost?.mapId ?: adoptedClient?.mapId ?: selectedMapId).wireCode,
                effectsLevel = SettingsPrefs.getEffectsLevel(this@MainActivity),
                fxShellsEnabled = SettingsPrefs.isFxShellsEnabled(this@MainActivity),
                fxMuzzleFlashEnabled = SettingsPrefs.isFxMuzzleFlashEnabled(this@MainActivity),
                fxImpactsTracersEnabled = SettingsPrefs.isFxImpactsTracersEnabled(this@MainActivity),
                skillPassive1Id = skin.passiveSkillId0,
                skillPassive2Id = skin.passiveSkillId1,
                skillActiveSemiId = skin.activeSemiSkillId,
                debugLogSkills = isDebuggableBuild
            )
        }
        gameRendererRef = renderer
        val glView = GameSurfaceView(this, renderer)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            registerSurfaceFrameRateCallbackR(glView)
        }
        gameSurfaceView = glView
        inGameView = true
        networkManager.setRemoteSkinReadyListener {
            val targetView = gameSurfaceView
            val targetRenderer = gameRendererRef
            if (targetView != null && targetRenderer != null) {
                targetView.queueEvent(targetRenderer.uploadPendingRemoteSkinsRunnable)
            }
        }

        glContainer.addView(
            glView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        glContainer.addView(
            hudOverlay,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        val rootView = findViewById<View>(android.R.id.content)
        matchHudController = MatchHudController(
            activity = this,
            rootView = rootView,
            networkManager = networkManager,
            slotDisplayNames = slotDisplayNames,
            onScoreboardVisibilityChanged = { visible ->
                if (!visible) {
                    applyImmersiveFullscreen()
                }
            }
        ).apply {
            setShowNetDebug(showNetDebug)
            setShowFps(SettingsPrefs.isShowFpsEnabled(this@MainActivity))
            applyHudSettings(
                killfeedFormat = SettingsPrefs.getKillfeedFormat(this@MainActivity),
                showPlateCounter = SettingsPrefs.isPlateCounterShown(this@MainActivity),
                showReloadBlockedAlert = SettingsPrefs.isReloadBlockedAlertShown(this@MainActivity),
                showSkillCooldownHud = SettingsPrefs.isSkillCooldownHudShown(this@MainActivity),
                showWeaponMasteryAlert = SettingsPrefs.isWeaponMasteryAlertShown(this@MainActivity),
                showActiveSkillNotice = SettingsPrefs.isActiveSkillNoticeShown(this@MainActivity),
                hudFontScaleCode = SettingsPrefs.getHudFontScale(this@MainActivity)
            )
        }

        val endOverlay = findViewById<View>(R.id.match_end_overlay)
        roundEndController = RoundEndController(
            overlayView = endOverlay,
            networkManager = networkManager,
            onReturnToRoom = {
                exitMatch(toMenu = false)
            },
            onExitToMenu = {
                exitMatch(toMenu = true)
            }
        )

        val pauseOverlay = findViewById<View>(R.id.pause_menu_overlay)
        pauseMenuController = PauseMenuController(
            activity = this,
            overlayView = pauseOverlay,
            onResume = {
                renderer.setPaused(false)
                if (roundEndController?.isVisible != true &&
                    matchHudController?.isScoreboardVisible() != true
                ) {
                    hudOverlayView?.onHostResume()
                }
                applyImmersiveFullscreen()
            },
            onOpenSettings = {
                startActivity(Intent(this@MainActivity, SettingsActivity::class.java))
            },
            onOpenHudEditor = {
                startActivity(Intent(this@MainActivity, HudEditorActivity::class.java))
            },
            onConfirmExit = {
                exitMatch(toMenu = true)
            },
            isOfflinePractice = networkManager.role == NetworkManager.Role.OFFLINE,
            initialBotDifficulty = SettingsPrefs.getPracticeBotDifficulty(this),
            onBotDifficultyChanged = { diffCode ->
                SettingsPrefs.setPracticeBotDifficulty(this@MainActivity, diffCode)
                gameRendererRef?.setPracticeBotDifficulty(diffCode)
            }
        )

        findViewById<View>(R.id.btn_game_pause).setOnClickListener {
            SoundManager.playUiClick()
            if (roundEndController?.isVisible != true) {
                openPauseMenu()
            }
        }

        findViewById<Button>(R.id.btn_spectator_prev).setOnClickListener {
            SoundManager.playUiClick()
            gameRendererRef?.requestCycleSpectator(-1)
        }
        findViewById<Button>(R.id.btn_spectator_next).setOnClickListener {
            SoundManager.playUiClick()
            gameRendererRef?.requestCycleSpectator(1)
        }

        applyImmersiveFullscreen()
        startHudUpdates()
    }

    private fun openPauseMenu() {
        matchHudController?.hideScoreboard()
        gameRendererRef?.setPaused(true)
        hudOverlayView?.clearReloadFeedback()
        pauseMenuController?.show()
        hudOverlayView?.onHostPause()
    }

    /**
     * Recarga en vivo los valores de [SettingsPrefs] al volver de Ajustes o del Editor de HUD
     * sin destruir ni recrear el `GLSurfaceView`.
     */
    private fun applyLiveSettingsFromPrefs() {
        SoundManager.reloadPreferences(this)
        hudOverlayView?.reloadConfig(this)
        networkManager.setInterpDelayMs(SettingsPrefs.getInterpDelayMs(this).toLong())
        showNetDebug = SettingsPrefs.isNetStatsOverlayEnabled(this)
        matchHudController?.setShowNetDebug(showNetDebug)
        matchHudController?.setShowFps(SettingsPrefs.isShowFpsEnabled(this))
        matchHudController?.applyHudSettings(
            killfeedFormat = SettingsPrefs.getKillfeedFormat(this),
            showPlateCounter = SettingsPrefs.isPlateCounterShown(this),
            showReloadBlockedAlert = SettingsPrefs.isReloadBlockedAlertShown(this),
            showSkillCooldownHud = SettingsPrefs.isSkillCooldownHudShown(this),
            showWeaponMasteryAlert = SettingsPrefs.isWeaponMasteryAlertShown(this),
            showActiveSkillNotice = SettingsPrefs.isActiveSkillNoticeShown(this),
            hudFontScaleCode = SettingsPrefs.getHudFontScale(this)
        )
        gameRendererRef?.setFovSettings(
            fov1pDeg = SettingsPrefs.getFov1pDeg(this),
            fov3pDeg = SettingsPrefs.getFov3pDeg(this),
            dynamicFovEnabled = SettingsPrefs.isDynamicFovEnabled(this)
        )
        val liveTargetFps = SettingsPrefs.getTargetFps(this)
        applyPreferredRefreshRate(liveTargetFps)
        applyResolutionScale(SettingsPrefs.getResolutionScale(this))
        gameRendererRef?.applyLiveSettings(
            quality = SettingsPrefs.getQuality(this),
            targetFps = liveTargetFps,
            overlayEnabled = SettingsPrefs.isOverlayEnabled(this),
            linearSkinFilter = SettingsPrefs.isLinearTextureFilter(this),
            debugHitboxes = SettingsPrefs.isHitboxDebugWireframeEnabled(this),
            effectsLevel = SettingsPrefs.getEffectsLevel(this),
            fxShellsEnabled = SettingsPrefs.isFxShellsEnabled(this),
            fxMuzzleFlashEnabled = SettingsPrefs.isFxMuzzleFlashEnabled(this),
            fxImpactsTracersEnabled = SettingsPrefs.isFxImpactsTracersEnabled(this)
        )
    }

    private fun applyPreferredRefreshRate(targetFps: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            applyPreferredDisplayModeMarshmallow(targetFps)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val surface = gameSurfaceView?.holder?.surface
            if (surface != null && surface.isValid) {
                applySurfaceFrameRateR(surface, targetFps)
            }
        }
    }

    @TargetApi(Build.VERSION_CODES.M)
    @Suppress("DEPRECATION")
    private fun applyPreferredDisplayModeMarshmallow(targetFps: Int) {
        try {
            val display = windowManager.defaultDisplay ?: return
            val modes: Array<Display.Mode> = display.supportedModes ?: return
            if (modes.isEmpty()) return
            val currentMode = display.mode ?: modes[0]
            val targetW = currentMode.physicalWidth
            val targetH = currentMode.physicalHeight
            val desiredHz = targetFps.toFloat()
            var bestMode: Display.Mode? = null
            var bestScore = Float.MAX_VALUE
            for (i in modes.indices) {
                val mode = modes[i]
                if (mode.physicalWidth != targetW || mode.physicalHeight != targetH) continue
                val hz = mode.refreshRate
                val diff = if (hz >= desiredHz) hz - desiredHz else desiredHz - hz
                // Evita bajar de frecuencia si existe un modo igual o superior (p. ej. 90 o 120 Hz)
                val penalty = if (hz < desiredHz - 1f) 1000f else 0f
                val score = diff + penalty
                if (score < bestScore) {
                    bestScore = score
                    bestMode = mode
                }
            }
            val chosen = bestMode ?: return
            val attrs = window.attributes
            if (attrs.preferredDisplayModeId != chosen.modeId) {
                attrs.preferredDisplayModeId = chosen.modeId
                window.attributes = attrs
            }
        } catch (_: Exception) {
        }
    }

    @TargetApi(Build.VERSION_CODES.R)
    private fun registerSurfaceFrameRateCallbackR(glView: GameSurfaceView) {
        glView.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) {
                val surface = holder.surface
                if (surface != null && surface.isValid) {
                    applySurfaceFrameRateR(surface, SettingsPrefs.getTargetFps(this@MainActivity))
                }
            }
            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit
            override fun surfaceDestroyed(holder: SurfaceHolder) = Unit
        })
    }

    @TargetApi(Build.VERSION_CODES.R)
    private fun applySurfaceFrameRateR(surface: Surface, targetFps: Int) {
        try {
            surface.setFrameRate(
                targetFps.toFloat(),
                Surface.FRAME_RATE_COMPATIBILITY_DEFAULT
            )
        } catch (_: Exception) {
        }
    }

    private fun applyResolutionScale(scaleCode: Int) {
        val glView = gameSurfaceView ?: return
        if (nativeSurfaceW <= 0 || nativeSurfaceH <= 0) {
            val dm = resources.displayMetrics
            nativeSurfaceW = dm.widthPixels.coerceAtLeast(320)
            nativeSurfaceH = dm.heightPixels.coerceAtLeast(240)
        }
        if (scaleCode == lastAppliedResScale) return
        lastAppliedResScale = scaleCode
        if (scaleCode == SettingsPrefs.RES_SCALE_NATIVE) {
            glView.holder.setSizeFromLayout()
        } else {
            val factor = SettingsPrefs.resolutionScaleFactor(scaleCode)
            val sw = (nativeSurfaceW * factor).toInt().coerceAtLeast(320)
            val sh = (nativeSurfaceH * factor).toInt().coerceAtLeast(240)
            glView.holder.setFixedSize(sw, sh)
        }
    }

    private fun updateHudOverlay() {
        val endedMsg = networkManager.sessionEndedMessage ?: networkManager.joinDeniedMessage
        if (endedMsg != null && !deniedShown) {
            deniedShown = true
            gameRendererRef?.stopNetworkSnapshots()
            Toast.makeText(this, endedMsg, Toast.LENGTH_LONG).show()
            exitMatch(toMenu = false, reason = LanProtocol.REASON_TIMEOUT)
            return
        }

        val rendererRef = gameRendererRef
        if (rendererRef != null && rendererRef.hasPendingRemoteSkinUpload()) {
            gameSurfaceView?.queueEvent(rendererRef.uploadPendingRemoteSkinsRunnable)
        }

        matchHudController?.update(rendererRef)
        if (roundEndController?.checkAndRender() == true) {
            matchHudController?.hideScoreboard()
            pauseMenuController?.hide()
            hudOverlayView?.onHostPause()
        }
    }

    private fun exitMatch(
        toMenu: Boolean,
        reason: Int = if (networkManager.role == NetworkManager.Role.HOST) {
            LanProtocol.REASON_HOST_LEFT
        } else {
            LanProtocol.REASON_VOLUNTARY
        }
    ) {
        if (isExiting) return
        isExiting = true
        stopHudUpdates()
        inGameView = false
        networkManager.setRemoteSkinReadyListener(null)
        networkManager.setLocalReviveHeld(false)
        gameRendererRef?.stopNetworkSnapshots()
        hudOverlayView?.onHostPause()
        gameSurfaceView?.onPause()
        networkManager.closeSession(reason)
        SoundManager.setInMatch(false)
        if (toMenu) {
            val menuIntent = Intent(this, MenuActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            startActivity(menuIntent)
        }
        finish()
    }

    private fun startHudUpdates() {
        stopHudUpdates()
        updateHudOverlay()
        hudHandler.postDelayed(hudRunnable, HUD_REFRESH_MS)
    }

    private fun stopHudUpdates() {
        hudHandler.removeCallbacks(hudRunnable)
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
            if (!isExiting && pauseMenuController?.isVisible != true && roundEndController?.isVisible != true) {
                gameRendererRef?.setAudioFocusLost(false)
            }
        } else if (!isExiting) {
            gameRendererRef?.setAudioFocusLost(true)
        }
    }

    override fun onResume() {
        super.onResume()
        applyImmersiveFullscreen()
        applyLiveSettingsFromPrefs()
        if (!isExiting) {
            SoundManager.setInMatch(true)
            if (hasWindowFocus()) {
                gameRendererRef?.setAudioFocusLost(false)
            }
        }
        if (pauseMenuController?.isVisible != true && roundEndController?.isVisible != true) {
            gameRendererRef?.setPaused(false)
        }
        gameSurfaceView?.onResume()
        if (inGameView) {
            if (pauseMenuController?.isVisible != true &&
                matchHudController?.isScoreboardVisible() != true &&
                roundEndController?.isVisible != true
            ) {
                hudOverlayView?.onHostResume()
            }
            startHudUpdates()
        }
    }

    override fun onPause() {
        stopHudUpdates()
        networkManager.setLocalReviveHeld(false)
        gameRendererRef?.setPaused(true)
        hudOverlayView?.clearReloadFeedback()
        hudOverlayView?.onHostPause()
        gameSurfaceView?.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        stopHudUpdates()
        inGameView = false
        networkManager.setRemoteSkinReadyListener(null)
        gameRendererRef?.stopNetworkSnapshots()
        hudOverlayView?.onHostPause()
        val reason = if (networkManager.role == NetworkManager.Role.HOST) {
            LanProtocol.REASON_HOST_LEFT
        } else {
            LanProtocol.REASON_VOLUNTARY
        }
        networkManager.closeSession(reason)
        SoundManager.setInMatch(false)
        SoundManager.releaseRef()
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (roundEndController?.isVisible == true) {
            exitMatch(toMenu = false)
            return
        }
        if (matchHudController?.isScoreboardVisible() == true) {
            matchHudController?.hideScoreboard()
            return
        }
        val controller = pauseMenuController
        if (inGameView && controller != null) {
            if (!controller.isVisible) {
                openPauseMenu()
            } else {
                controller.showExitMatchConfirmation()
            }
        } else {
            exitMatch(toMenu = false)
        }
    }

    private companion object {
        const val HUD_REFRESH_MS: Long = 100L
    }
}
