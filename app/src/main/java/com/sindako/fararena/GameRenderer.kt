package com.sindako.fararena

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.os.SystemClock
import com.sindako.fararena.render.MinecraftSkinMapper.ArmModel
import com.sindako.fararena.render.PlayerAnimator
import com.sindako.fararena.render.PlayerRig
import com.sindako.fararena.render.PlayerRigRenderer
import com.sindako.fararena.render.WeaponMeshBank
import com.sindako.fararena.render.WeaponViewRenderer
import com.sindako.fararena.render.WeaponVisualRegistry
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class GameRenderer(
    private val networkManager: NetworkManager,
    private val hudOverlay: HudOverlayView
) : GLSurfaceView.Renderer {

    // Shader sólido para escenario (suelo, paredes, sombras, arma)
    private var solidProgramHandle: Int = 0
    private var solidMvpHandle: Int = 0
    private var solidModelHandle: Int = 0
    private var solidColorHandle: Int = 0
    private var solidAlphaHandle: Int = 0
    private var solidLightDirHandle: Int = 0
    private var solidPosHandle: Int = 0
    private var solidNormalHandle: Int = 0

    // Shader texturizado para modelos Minecraft (64x64 / 128x128 + alpha discard para overlay)
    private var rigProgramHandle: Int = 0
    private var rigMvpHandle: Int = 0
    private var rigModelHandle: Int = 0
    private var rigLightDirHandle: Int = 0
    private var rigTextureHandle: Int = 0
    private var rigTintHandle: Int = 0
    private var rigPosHandle: Int = 0
    private var rigNormalHandle: Int = 0
    private var rigTexCoordHandle: Int = 0

    // Shader de armas modulares con color por vértice + iluminación direccional (9 floats/vértice)
    private var weaponProgramHandle: Int = 0
    private var weaponMvpHandle: Int = 0
    private var weaponModelHandle: Int = 0
    private var weaponLightDirHandle: Int = 0
    private var weaponTintHandle: Int = 0
    private var weaponPosHandle: Int = 0
    private var weaponNormalHandle: Int = 0
    private var weaponColorHandle: Int = 0

    // Shader plano ligero para wireframe de hitboxes OBB (solo cuando debug está activo)
    private var wireProgramHandle: Int = 0
    private var wireMvpHandle: Int = 0
    private var wireColorHandle: Int = 0
    private var wirePosHandle: Int = 0

    // VBO estático propio: [0] contact shadow disc
    private val vboIds: IntArray = IntArray(1)

    // Renderizador de la arena táctica de 3 carriles (VBOs GL_STATIC_DRAW propios)
    private val arenaRenderer: ArenaRenderer = ArenaRenderer()

    // Geometría preasignada fuera de onDrawFrame
    private val shadowBuffer: FloatBuffer

    // Rig articulado tipo Minecraft, banco de mallas de armas y renderizadores 1P/3P
    private val playerRig: PlayerRig = PlayerRig()
    private val weaponMeshBank: WeaponMeshBank = WeaponMeshBank()
    private val weaponViewRenderer: WeaponViewRenderer = WeaponViewRenderer(playerRig, weaponMeshBank)
    private val playerRigRenderer: PlayerRigRenderer = PlayerRigRenderer(playerRig, weaponMeshBank)
    private val localAnimator: PlayerAnimator = PlayerAnimator()
    private val offlineAnimator: PlayerAnimator = PlayerAnimator()
    private val remoteAnimators: Array<PlayerAnimator> =
        Array(PlayerState.MAX_PLAYERS) { PlayerAnimator() }

    // Texturas cacheadas en GPU (cargadas solo en onSurfaceCreated)
    private val builtInSkinTexIds: IntArray = IntArray(GamePrefs.SKIN_NAMES.size)
    private var localCustomSkinTexId: Int = 0

    // Matrices preasignadas reutilizadas cada frame (cero allocations en onDrawFrame)
    private val projectionMatrix: FloatArray = FloatArray(16)
    private val viewMatrix: FloatArray = FloatArray(16)
    private val modelMatrix: FloatArray = FloatArray(16)
    private val vpMatrix: FloatArray = FloatArray(16)
    private val mvpMatrix: FloatArray = FloatArray(16)

    // Scratch arrays y resultado de raycast reutilizables (cero allocs por disparo ni colisión)
    private val inputScratch: FloatArray = FloatArray(4)
    private val respawnScratch: FloatArray = FloatArray(3)
    private val reconcileScratch: FloatArray = FloatArray(3)
    private val movePosScratch: FloatArray = FloatArray(3)
    private val camPosScratch: FloatArray = FloatArray(3)
    private val raycastHit: PlayerHitboxRig.RaycastHit = PlayerHitboxRig.RaycastHit()

    // Error residual para reconciliación suave host/cliente
    private var reconcileErrX: Float = 0f
    private var reconcileErrY: Float = 0f
    private var reconcileErrZ: Float = 0f

    // Roster preasignado para snapshots UDP
    private val renderPlayers: Array<PlayerState> = Array(PlayerState.MAX_PLAYERS) { PlayerState() }
    private val offlineTarget: PlayerState = PlayerState().apply {
        set(1, true, 0f, 0f, -2.6f, 0f, 0f, PlayerState.MAX_HP, false)
    }

    // Luz direccional normalizada
    private val lightDirX: Float
    private val lightDirY: Float
    private val lightDirZ: Float

    // Controlador contextual de movimiento (STAND, CROUCH, SLIDE, sprint, ADS FOV)
    private val movementController: MovementController = MovementController()

    // Estado físico y cámara local
    private var playerX: Float = 0f
    private var playerY: Float = 0f
    private var playerZ: Float = 14.2f
    private var playerVelY: Float = 0f
    private var isGrounded: Boolean = true
    private var localPosture: Int = PlayerState.POSTURE_STAND
    private var isAdsActive: Boolean = false
    private var adsBlend: Float = 0f
    private var aspectRatio: Float = 16f / 9f
    private var lastAppliedFov: Float = -1f
    private var cameraYaw: Float = 0f
    private var cameraPitch: Float = -0.04f
    private var lookDirX: Float = 0f
    private var lookDirY: Float = 0f
    private var lookDirZ: Float = -1f

    // Temporizadores y disparo
    private var lastFrameNanos: Long = 0L
    private var deltaTime: Float = 0f
    private var fireCooldown: Float = 0f
    private var localMuzzleFlash: Float = 0f
    private var offlineTargetPhase: Float = 0f
    private var offlineFireTimer: Float = 0f
    private var shieldPulsePhase: Float = 0f
    private var swapAnimTimer: Float = 0f

    // Fuente única de verdad para la recarga (SystemClock.elapsedRealtime())
    private val reloadLock: Any = Any()

    @Volatile
    var isReloading: Boolean = false
        private set

    @Volatile
    var reloadStartMs: Long = 0L
        private set

    @Volatile
    var reloadDurationMs: Long = 0L
        private set

    @Volatile
    var reloadSlot: Int = -1
        private set

    @Volatile
    private var isPaused: Boolean = false

    // Configuración de arsenal de 3 casillas preasignado (cero allocations por frame)
    private var primaryWeaponId: Int = 0
    private var activeSlot: Int = 0
    private var weaponId: Int = 0
    private var weaponCooldownSec: Float = 0.19f
    private var weaponDamage: Int = 24
    private var weaponEffectiveRange: Float = 42f
    private var weaponIsMelee: Boolean = false

    private val slotAmmo: IntArray = intArrayOf(30, 30, 15)
    private val slotMaxAmmo: IntArray = intArrayOf(30, 30, 15)
    private val slotDamages: IntArray = intArrayOf(24, 16, 20)
    private val slotCooldowns: FloatArray = floatArrayOf(0.19f, 0.11f, 0.17f)
    private val slotReloadSecs: FloatArray = floatArrayOf(1.45f, 1.25f, 1.10f)
    private val slotRanges: FloatArray = floatArrayOf(42f, 30f, 28f)
    private val slotIsMelee: BooleanArray = booleanArrayOf(false, false, false)
    private val slotColorR: FloatArray = floatArrayOf(0.22f, 0.28f, 0.34f)
    private val slotColorG: FloatArray = floatArrayOf(0.24f, 0.30f, 0.36f)
    private val slotColorB: FloatArray = floatArrayOf(0.30f, 0.42f, 0.42f)
    private val slotLegacyWeaponIds: IntArray = intArrayOf(0, 1, 0)
    private val slotCatalogIndices: IntArray = intArrayOf(0, 0, 0)

    // Snapshot ligero leído por el HUD de MainActivity cada 150 ms
    @Volatile
    var hudAmmoCurrent: Int = 30
        private set

    @Volatile
    var hudAmmoMax: Int = 30
        private set

    @Volatile
    var hudIsReloading: Boolean = false
        private set

    @Volatile
    var hudUsingSecondary: Boolean = false
        private set

    @Volatile
    var hudActiveSlot: Int = 0
        private set

    @Volatile
    var hudIsMelee: Boolean = false
        private set

    private var localSkinId: Int = 0
    private var localCustomSkinPath: String = ""
    private var localArmModel: ArmModel = ArmModel.CLASSIC
    @Volatile
    private var overlayEnabled: Boolean = true
    @Volatile
    private var useLinearSkinFilter: Boolean = false
    @Volatile
    private var pendingTexFilterUpdate: Boolean = false
    @Volatile
    private var qualityLevel: Int = GamePrefs.QUALITY_MEDIUM
    @Volatile
    private var minFrameTimeNanos: Long = 0L

    @Volatile
    private var thirdPersonView: Boolean = false

    @Volatile
    private var debugHitboxesEnabled: Boolean = false

    @Volatile
    private var networkSnapshotStopped: Boolean = false

    @Volatile
    private var activeMapId: MapId = MapId.ARENA_CORE

    fun stopNetworkSnapshots() {
        networkSnapshotStopped = true
    }

    fun configure(
        weaponId: Int,
        skinId: Int,
        quality: Int,
        targetFps: Int,
        customSkinPath: String = "",
        armModelCode: Int = GamePrefs.ARM_CLASSIC,
        overlayEnabled: Boolean = true,
        linearSkinFilter: Boolean = false,
        secondaryWeaponIndex: Int = 0,
        debugHitboxes: Boolean = false,
        primaryWeaponIdStr: String = "",
        secondaryWeaponIdStr: String = "",
        meleeOrPistolIdStr: String = "",
        initialActiveSlot: Int = 0,
        mapIdCode: Int = MapId.ARENA_CORE.wireCode
    ) {
        val selectedMap = MapId.fromCode(mapIdCode)
        activeMapId = selectedMap
        arenaRenderer.setMapId(selectedMap)
        ArenaCollider.setActiveMap(selectedMap)

        val primaryDef = if (primaryWeaponIdStr.isNotEmpty()) {
            WeaponCatalog.resolveForSlot(WeaponSlot.PRIMARY, primaryWeaponIdStr)
        } else {
            val list = WeaponCatalog.entriesForSlot(WeaponSlot.PRIMARY)
            list[weaponId.coerceIn(0, list.size - 1)]
        }
        val secondaryDef = if (secondaryWeaponIdStr.isNotEmpty()) {
            WeaponCatalog.resolveForSlot(WeaponSlot.SECONDARY, secondaryWeaponIdStr)
        } else {
            val list = WeaponCatalog.entriesForSlot(WeaponSlot.SECONDARY)
            list[secondaryWeaponIndex.coerceIn(0, list.size - 1)]
        }
        val slot3Def = WeaponCatalog.resolveForSlot(WeaponSlot.MELEE_OR_PISTOL, meleeOrPistolIdStr)

        assignSlotDefinition(0, primaryDef)
        assignSlotDefinition(1, secondaryDef)
        assignSlotDefinition(2, slot3Def)

        primaryWeaponId = WeaponCatalog.legacyPrimaryIndex(primaryDef.id)
        activeSlot = initialActiveSlot.coerceIn(0, 2)
        isPaused = false
        cancelReload()
        swapAnimTimer = 0f
        applyActiveWeaponStats()
        networkManager.updateLocalWeaponSlot(activeSlot, slotCatalogIndices[activeSlot])
        SpawnManager.activateShield(offlineTarget, System.currentTimeMillis())
        localSkinId = skinId.coerceIn(0, GamePrefs.SKIN_NAMES.size - 1)
        localCustomSkinPath = customSkinPath
        localArmModel = ArmModel.fromCode(armModelCode)
        this.overlayEnabled = overlayEnabled
        useLinearSkinFilter = linearSkinFilter
        pendingTexFilterUpdate = false
        networkSnapshotStopped = false
        qualityLevel = quality.coerceIn(GamePrefs.QUALITY_LOW, GamePrefs.QUALITY_HIGH)
        minFrameTimeNanos = if (targetFps == 30) 33_333_333L else 0L
        debugHitboxesEnabled = debugHitboxes
    }

    private fun assignSlotDefinition(slotIndex: Int, def: WeaponDefinition) {
        slotMaxAmmo[slotIndex] = def.magSize
        slotAmmo[slotIndex] = def.magSize
        slotDamages[slotIndex] = def.damage
        slotCooldowns[slotIndex] = def.cooldownSec
        slotReloadSecs[slotIndex] = def.reloadSec
        slotRanges[slotIndex] = def.effectiveRange
        slotIsMelee[slotIndex] = def.isMelee
        slotColorR[slotIndex] = def.colorR
        slotColorG[slotIndex] = def.colorG
        slotColorB[slotIndex] = def.colorB
        slotCatalogIndices[slotIndex] = WeaponCatalog.indexOfId(def.id)
        slotLegacyWeaponIds[slotIndex] = when (slotIndex) {
            0 -> WeaponCatalog.legacyPrimaryIndex(def.id)
            1 -> 1
            else -> 0
        }
    }

    /**
     * Aplica ajustes en vivo sin recrear el contexto OpenGL ES 2.0 ni asignar memoria por frame.
     */
    fun applyLiveSettings(
        quality: Int,
        targetFps: Int,
        overlayEnabled: Boolean,
        linearSkinFilter: Boolean,
        debugHitboxes: Boolean
    ) {
        qualityLevel = quality.coerceIn(GamePrefs.QUALITY_LOW, GamePrefs.QUALITY_HIGH)
        minFrameTimeNanos = if (targetFps == 30) 33_333_333L else 0L
        this.overlayEnabled = overlayEnabled
        debugHitboxesEnabled = debugHitboxes
        if (useLinearSkinFilter != linearSkinFilter) {
            useLinearSkinFilter = linearSkinFilter
            pendingTexFilterUpdate = true
        }
    }

    fun setDebugHitboxesEnabled(enabled: Boolean) {
        debugHitboxesEnabled = enabled
    }

    fun setPaused(paused: Boolean) {
        isPaused = paused
        if (paused) {
            cancelReload()
        }
    }

    fun cancelReload() {
        synchronized(reloadLock) {
            cancelReloadLocked()
        }
        hudIsReloading = false
    }

    private fun cancelReloadLocked() {
        isReloading = false
        reloadStartMs = 0L
        reloadDurationMs = 0L
        reloadSlot = -1
    }

    private fun startReloadLocked(slot: Int, nowElapsedMs: Long): Boolean {
        if (isReloading) return false
        val s = slot.coerceIn(0, 2)
        if (slotIsMelee[s]) return false
        val maxMag = slotMaxAmmo[s]
        val curMag = slotAmmo[s]
        val durMs = (slotReloadSecs[s] * 1000f).toLong()
        if (maxMag <= 0 || curMag >= maxMag || durMs <= 0L) return false
        isReloading = true
        reloadStartMs = nowElapsedMs
        reloadDurationMs = durMs
        reloadSlot = s
        return true
    }

    private fun applyActiveWeaponStats() {
        val s = activeSlot.coerceIn(0, 2)
        weaponId = slotLegacyWeaponIds[s]
        weaponCooldownSec = slotCooldowns[s]
        weaponDamage = slotDamages[s]
        weaponEffectiveRange = slotRanges[s]
        weaponIsMelee = slotIsMelee[s]
        hudAmmoCurrent = slotAmmo[s]
        hudAmmoMax = slotMaxAmmo[s]
        hudActiveSlot = s
        hudUsingSecondary = s == 1
        hudIsMelee = weaponIsMelee
        hudIsReloading = isReloading && reloadSlot == s
    }

    fun setThirdPersonView(enabled: Boolean) {
        thirdPersonView = enabled
    }

    fun isThirdPersonView(): Boolean = thirdPersonView

    init {
        val rawLx = 0.45f
        val rawLy = 0.85f
        val rawLz = 0.35f
        val invLen = 1.0f / sqrt(rawLx * rawLx + rawLy * rawLy + rawLz * rawLz)
        lightDirX = rawLx * invLen
        lightDirY = rawLy * invLen
        lightDirZ = rawLz * invLen

        shadowBuffer = toFloatBuffer(createShadowDiscVertices(0.46f, 10))
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.08f, 0.09f, 0.13f, 1.0f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthFunc(GLES20.GL_LEQUAL)
        GLES20.glEnable(GLES20.GL_CULL_FACE)
        GLES20.glCullFace(GLES20.GL_BACK)
        GLES20.glFrontFace(GLES20.GL_CCW)

        solidProgramHandle = buildProgram(SOLID_VERTEX_SHADER, SOLID_FRAGMENT_SHADER)
        solidMvpHandle = GLES20.glGetUniformLocation(solidProgramHandle, "uMvpMatrix")
        solidModelHandle = GLES20.glGetUniformLocation(solidProgramHandle, "uModelMatrix")
        solidColorHandle = GLES20.glGetUniformLocation(solidProgramHandle, "uColor")
        solidAlphaHandle = GLES20.glGetUniformLocation(solidProgramHandle, "uAlpha")
        solidLightDirHandle = GLES20.glGetUniformLocation(solidProgramHandle, "uLightDir")
        solidPosHandle = GLES20.glGetAttribLocation(solidProgramHandle, "aPosition")
        solidNormalHandle = GLES20.glGetAttribLocation(solidProgramHandle, "aNormal")

        rigProgramHandle = buildProgram(RIG_VERTEX_SHADER, RIG_FRAGMENT_SHADER)
        rigMvpHandle = GLES20.glGetUniformLocation(rigProgramHandle, "uMvpMatrix")
        rigModelHandle = GLES20.glGetUniformLocation(rigProgramHandle, "uModelMatrix")
        rigLightDirHandle = GLES20.glGetUniformLocation(rigProgramHandle, "uLightDir")
        rigTextureHandle = GLES20.glGetUniformLocation(rigProgramHandle, "uTexture")
        rigTintHandle = GLES20.glGetUniformLocation(rigProgramHandle, "uTint")
        rigPosHandle = GLES20.glGetAttribLocation(rigProgramHandle, "aPosition")
        rigNormalHandle = GLES20.glGetAttribLocation(rigProgramHandle, "aNormal")
        rigTexCoordHandle = GLES20.glGetAttribLocation(rigProgramHandle, "aTexCoord")

        weaponProgramHandle = buildProgram(WEAPON_VERTEX_SHADER, WEAPON_FRAGMENT_SHADER)
        weaponMvpHandle = GLES20.glGetUniformLocation(weaponProgramHandle, "uMvpMatrix")
        weaponModelHandle = GLES20.glGetUniformLocation(weaponProgramHandle, "uModelMatrix")
        weaponLightDirHandle = GLES20.glGetUniformLocation(weaponProgramHandle, "uLightDir")
        weaponTintHandle = GLES20.glGetUniformLocation(weaponProgramHandle, "uTint")
        weaponPosHandle = GLES20.glGetAttribLocation(weaponProgramHandle, "aPosition")
        weaponNormalHandle = GLES20.glGetAttribLocation(weaponProgramHandle, "aNormal")
        weaponColorHandle = GLES20.glGetAttribLocation(weaponProgramHandle, "aColor")

        wireProgramHandle = buildProgram(WIRE_VERTEX_SHADER, WIRE_FRAGMENT_SHADER)
        wireMvpHandle = GLES20.glGetUniformLocation(wireProgramHandle, "uMvpMatrix")
        wireColorHandle = GLES20.glGetUniformLocation(wireProgramHandle, "uColor")
        wirePosHandle = GLES20.glGetAttribLocation(wireProgramHandle, "aPosition")

        arenaRenderer.onSurfaceCreated()
        GLES20.glGenBuffers(1, vboIds, 0)
        uploadStaticVbo(vboIds[VBO_SHADOW], shadowBuffer)

        playerRig.uploadToGpu()
        weaponMeshBank.uploadToGpu()
        uploadCachedSkinTextures()

        localAnimator.reset()
        offlineAnimator.reset()
        for (i in 0 until remoteAnimators.size) {
            remoteAnimators[i].reset()
        }
        lastFrameNanos = 0L
    }

    private fun uploadCachedSkinTextures() {
        for (i in 0 until builtInSkinTexIds.size) {
            builtInSkinTexIds[i] = SkinRepository.loadBuiltInSkinTexture(i, useLinearSkinFilter)
        }
        localCustomSkinTexId = if (localCustomSkinPath.isNotEmpty()) {
            SkinRepository.loadSkinTexture(localCustomSkinPath, localSkinId, useLinearSkinFilter)
        } else {
            0
        }
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        val safeWidth = if (width > 0) width else 1
        val safeHeight = if (height > 0) height else 1
        GLES20.glViewport(0, 0, safeWidth, safeHeight)

        val ratio = safeWidth.toFloat() / safeHeight.toFloat()
        aspectRatio = ratio
        lastAppliedFov = movementController.currentFovDeg
        Matrix.perspectiveM(projectionMatrix, 0, lastAppliedFov, ratio, 0.12f, 80f)
    }

    private fun applyTextureFilterInPlace(linear: Boolean) {
        val mode = if (linear) GLES20.GL_LINEAR else GLES20.GL_NEAREST
        for (i in 0 until builtInSkinTexIds.size) {
            val texId = builtInSkinTexIds[i]
            if (texId > 0) {
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, mode)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, mode)
            }
        }
        val customTex = localCustomSkinTexId
        if (customTex > 0) {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, customTex)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, mode)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, mode)
        }
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
    }

    override fun onDrawFrame(gl: GL10?) {
        if (pendingTexFilterUpdate) {
            pendingTexFilterUpdate = false
            applyTextureFilterInPlace(useLinearSkinFilter)
        }
        val nowNanos = System.nanoTime()
        if (lastFrameNanos == 0L) {
            deltaTime = 0f
        } else {
            deltaTime = (nowNanos - lastFrameNanos) * 1.0e-9f
            if (deltaTime > MAX_DELTA_TIME) {
                deltaTime = MAX_DELTA_TIME
            }
        }
        lastFrameNanos = nowNanos

        if (fireCooldown > 0f) fireCooldown -= deltaTime
        if (localMuzzleFlash > 0f) localMuzzleFlash -= deltaTime
        shieldPulsePhase += deltaTime * 9.0f
        if (shieldPulsePhase > TWO_PI) shieldPulsePhase -= TWO_PI
        val shieldPulse = 0.5f + 0.5f * sin(shieldPulsePhase.toDouble()).toFloat()
        val netMap = networkManager.mapId
        if (netMap != activeMapId) {
            activeMapId = netMap
            arenaRenderer.setMapId(netMap)
            ArenaCollider.setActiveMap(netMap)
        }
        val nowMs = System.currentTimeMillis()
        val nowElapsedMs = SystemClock.elapsedRealtime()

        if (networkManager.consumePendingRespawn(respawnScratch)) {
            playerX = respawnScratch[0]
            playerZ = respawnScratch[1]
            playerY = 0f
            playerVelY = 0f
            isGrounded = true
            cameraYaw = respawnScratch[2]
            cameraPitch = -0.04f
            reconcileErrX = 0f
            reconcileErrY = 0f
            reconcileErrZ = 0f
            localPosture = PlayerState.POSTURE_STAND
            movementController.reset()
            slotAmmo[0] = slotMaxAmmo[0]
            slotAmmo[1] = slotMaxAmmo[1]
            slotAmmo[2] = slotMaxAmmo[2]
            cancelReload()
            applyActiveWeaponStats()
            localAnimator.reset()
        }

        // Reconciliación suave si el host corrigió la posición local (evita teleports bruscos)
        if (networkManager.consumeLocalCorrection(reconcileScratch)) {
            val dx = reconcileScratch[0]
            val dy = reconcileScratch[1]
            val dz = reconcileScratch[2]
            val distSq = dx * dx + dy * dy + dz * dz
            if (distSq > RECONCILE_SNAP_DIST_SQ) {
                playerX += dx
                playerY += dy
                playerZ += dz
                if (playerY < 0f) playerY = 0f
                reconcileErrX = 0f
                reconcileErrY = 0f
                reconcileErrZ = 0f
            } else {
                reconcileErrX = dx
                reconcileErrY = dy
                reconcileErrZ = dz
            }
        }
        if (reconcileErrX != 0f || reconcileErrY != 0f || reconcileErrZ != 0f) {
            val blend = (deltaTime * RECONCILE_SMOOTH_SPEED).coerceIn(0f, 1f)
            val stepX = reconcileErrX * blend
            val stepY = reconcileErrY * blend
            val stepZ = reconcileErrZ * blend
            playerX += stepX
            playerY += stepY
            playerZ += stepZ
            if (playerY < 0f) playerY = 0f
            reconcileErrX -= stepX
            reconcileErrY -= stepY
            reconcileErrZ -= stepZ
            if (abs(reconcileErrX) < 0.004f) reconcileErrX = 0f
            if (abs(reconcileErrY) < 0.004f) reconcileErrY = 0f
            if (abs(reconcileErrZ) < 0.004f) reconcileErrZ = 0f
        }

        val isOffline = networkManager.role == NetworkManager.Role.OFFLINE
        val netActive = !networkSnapshotStopped && !networkManager.isSessionClosed
        val curPhase = networkManager.matchPhase
        val isPrepPhase = curPhase == MatchState.PHASE_ROUND_PREP
        val matchLocked = curPhase != MatchState.PHASE_ACTIVE
        if (isOffline && curPhase != MatchState.PHASE_ENDED) {
            networkManager.stepOfflineTimer(deltaTime)
        }

        val localLife = networkManager.localLifeState
        val localAlive = !matchLocked && networkManager.localHp > 0 && localLife == PlayerLifeState.ALIVE.code
        val localPrepAlive = isPrepPhase && networkManager.localHp > 0 && localLife == PlayerLifeState.ALIVE.code
        val localKnocked = !matchLocked && networkManager.localHp > 0 && localLife == PlayerLifeState.KNOCKED.code
        val localCanMove = localAlive || localKnocked || localPrepAlive
        val canControlGear = localAlive || localPrepAlive

        // Entradas multitáctiles (cero allocations)
        val wantFire = hudOverlay.consumeInputs(inputScratch)
        val actionFlags = hudOverlay.consumeActionFlags()
        val wantJump = canControlGear && (actionFlags and HudOverlayView.FLAG_JUMP) != 0
        val crouchHeld = canControlGear && (actionFlags and HudOverlayView.FLAG_CROUCH) != 0
        val wantAds = canControlGear && (actionFlags and HudOverlayView.FLAG_ADS) != 0
        val wantReload = canControlGear && (actionFlags and HudOverlayView.FLAG_RELOAD) != 0
        val wantSwap = canControlGear && (actionFlags and HudOverlayView.FLAG_SWAP_WEAPON) != 0

        isAdsActive = wantAds
        val targetAdsBlend = if (isAdsActive) 1f else 0f
        adsBlend += (targetAdsBlend - adsBlend) * (deltaTime * 14f).coerceIn(0f, 1f)

        if (swapAnimTimer > 0f) {
            swapAnimTimer -= deltaTime
            if (swapAnimTimer < 0f) swapAnimTimer = 0f
        }

        // Cambio cíclico entre las 3 casillas del loadout (0 -> 1 -> 2 -> 0)
        if (wantSwap) {
            cancelReload()
            activeSlot = (activeSlot + 1) % 3
            fireCooldown = 0.20f
            swapAnimTimer = 0.22f
            applyActiveWeaponStats()
            networkManager.updateLocalWeaponSlot(activeSlot, slotCatalogIndices[activeSlot])
        }

        // Recarga centralizada con fuente única de verdad (SystemClock.elapsedRealtime())
        val canReloadState = !isPaused &&
            curPhase == MatchState.PHASE_ACTIVE &&
            localLife == PlayerLifeState.ALIVE.code &&
            networkManager.localHp > 0
        synchronized(reloadLock) {
            if (isReloading) {
                if (!canReloadState || reloadSlot != activeSlot || reloadDurationMs <= 0L) {
                    cancelReloadLocked()
                } else if ((nowElapsedMs - reloadStartMs) >= reloadDurationMs) {
                    slotAmmo[reloadSlot] = slotMaxAmmo[reloadSlot]
                    cancelReloadLocked()
                }
            }
            if (wantReload && !wantSwap && canReloadState && !isReloading) {
                startReloadLocked(activeSlot, nowElapsedMs)
            }
        }
        hudAmmoCurrent = slotAmmo[activeSlot]
        hudIsReloading = isReloading && reloadSlot == activeSlot

        val moveX = if (localCanMove) inputScratch[0] else 0f
        val moveY = if (localCanMove) inputScratch[1] else 0f
        if (!matchLocked || isPrepPhase) {
            cameraYaw += inputScratch[2]
            cameraPitch -= inputScratch[3]
            if (cameraPitch > MAX_PITCH_RAD) cameraPitch = MAX_PITCH_RAD
            if (cameraPitch < MIN_PITCH_RAD) cameraPitch = MIN_PITCH_RAD
        }

        val sinYaw = sin(cameraYaw.toDouble()).toFloat()
        val cosYaw = cos(cameraYaw.toDouble()).toFloat()
        val cosPitch = cos(cameraPitch.toDouble()).toFloat()
        lookDirX = sinYaw * cosPitch
        lookDirY = sin(cameraPitch.toDouble()).toFloat()
        lookDirZ = -cosYaw * cosPitch

        // Movimiento contextual y colisión 3D contra cobertura/muros de la arena (STAND / CROUCH / SLIDE / KNOCKED)
        var localSpeed = 0f
        if (localCanMove) {
            val prevY = playerY
            movementController.step(
                moveX = moveX,
                moveY = moveY,
                sinYaw = sinYaw,
                cosYaw = cosYaw,
                grounded = isGrounded,
                crouchHeld = crouchHeld,
                adsActive = isAdsActive,
                wantJump = wantJump,
                dt = deltaTime,
                isKnocked = localKnocked
            )
            localPosture = movementController.posture
            localSpeed = movementController.horizSpeed

            playerX += movementController.outVelX * deltaTime
            playerZ += movementController.outVelZ * deltaTime

            if (wantJump && isGrounded) {
                playerVelY = JUMP_VELOCITY
                isGrounded = false
            }
            if (!isGrounded) {
                playerVelY -= GRAVITY * deltaTime
                playerY += playerVelY * deltaTime
            }

            movePosScratch[0] = playerX
            movePosScratch[1] = playerY
            movePosScratch[2] = playerZ
            val supportY = ArenaCollider.resolvePlayerMovement(
                inOutPos = movePosScratch,
                radius = ArenaCollider.PLAYER_RADIUS,
                playerHeight = PlayerState.hitboxHeightForPosture(localPosture),
                prevY = prevY
            )
            if (isPrepPhase && networkManager.gameMode.allowsTeams) {
                ArenaCollider.clampToSpawnZone(
                    inOutPos = movePosScratch,
                    radius = ArenaCollider.PLAYER_RADIUS,
                    team = networkManager.localTeam
                )
            }
            playerX = movePosScratch[0]
            playerY = movePosScratch[1]
            playerZ = movePosScratch[2]

            if (playerY <= supportY + 0.001f && playerVelY <= 0f) {
                playerY = supportY
                playerVelY = 0f
                isGrounded = true
            } else if (playerY > supportY + 0.02f) {
                isGrounded = false
            }
        } else {
            localPosture = if (localLife == PlayerLifeState.KNOCKED.code) {
                PlayerState.POSTURE_KNOCKED
            } else {
                PlayerState.POSTURE_STAND
            }
        }

        // Actualizar FOV dinámico (ADS / sprint / slide) solo cuando cambia
        val desiredFov = movementController.currentFovDeg
        if (abs(desiredFov - lastAppliedFov) > 0.08f) {
            lastAppliedFov = desiredFov
            Matrix.perspectiveM(projectionMatrix, 0, desiredFov, aspectRatio, 0.12f, 80f)
        }

        val localId = networkManager.localPlayerId
        if (isOffline) {
            if (!matchLocked) {
                updateOfflineTarget(deltaTime, nowMs)
            } else {
                networkManager.syncOfflineBotVital(offlineTarget)
            }
            if (offlineTarget.hp > 0 && offlineTarget.lifeState != PlayerLifeState.ELIMINATED.code) {
                offlineAnimator.updateFromWorldPos(
                    offlineTarget.x, offlineTarget.y, offlineTarget.z,
                    crouching = offlineTarget.posture == PlayerState.POSTURE_CROUCH,
                    firing = offlineTarget.fired && offlineTarget.lifeState == PlayerLifeState.ALIVE.code,
                    dt = deltaTime,
                    posture = offlineTarget.posture
                )
                offlineAnimator.computeMatrices(
                    offlineTarget.x, offlineTarget.y, offlineTarget.z,
                    offlineTarget.yaw, 0f,
                    ArmModel.CLASSIC
                )
            }
        } else if (netActive) {
            networkManager.sampleInterpolatedPlayers(renderPlayers, nowMs)
            for (i in 0 until PlayerState.MAX_PLAYERS) {
                val p = renderPlayers[i]
                if (!p.active || p.id == localId || p.hp <= 0 || p.lifeState == PlayerLifeState.ELIMINATED.code) continue
                val anim = remoteAnimators[i]
                val remoteArmModel = ArmModel.fromCode(p.armModel)
                anim.updateFromWorldPos(
                    p.x, p.y, p.z,
                    crouching = p.posture == PlayerState.POSTURE_CROUCH,
                    firing = p.fired && p.lifeState == PlayerLifeState.ALIVE.code,
                    dt = deltaTime,
                    posture = p.posture
                )
                anim.computeMatrices(p.x, p.y, p.z, p.yaw, p.pitch, remoteArmModel)
            }
        } else {
            for (i in 0 until PlayerState.MAX_PLAYERS) {
                renderPlayers[i].active = false
            }
        }

        // Disparo / ataque cuerpo a cuerpo raycast Ray-vs-OBB contra las 6 extremidades reales del rig
        val eyeY = playerY + PlayerState.EYE_HEIGHT + movementController.currentEyeOffset
        var didShootThisFrame = false
        if (!isPaused && localAlive && wantFire && fireCooldown <= 0f && !isReloading) {
            if (!weaponIsMelee && slotAmmo[activeSlot] <= 0) {
                synchronized(reloadLock) {
                    if (canReloadState) {
                        startReloadLocked(activeSlot, nowElapsedMs)
                    }
                }
                hudIsReloading = isReloading && reloadSlot == activeSlot
            } else {
                if (!weaponIsMelee) {
                    slotAmmo[activeSlot]--
                    hudAmmoCurrent = slotAmmo[activeSlot]
                    localMuzzleFlash = 0.08f
                } else {
                    localMuzzleFlash = 0f
                }
                fireCooldown = weaponCooldownSec
                didShootThisFrame = true
                localAnimator.triggerShot()
                if (isOffline) {
                    networkManager.clearLocalSpawnShield()
                }
                val didHit = performShotRaycast(
                    playerX, eyeY, playerZ,
                    lookDirX, lookDirY, lookDirZ,
                    isOffline, localId,
                    weaponEffectiveRange
                )
                if (didHit) {
                    val tid = raycastHit.targetId
                    val targetShielded = if (isOffline) {
                        SpawnManager.hasActiveShield(offlineTarget, nowMs)
                    } else {
                        tid in 0 until PlayerState.MAX_PLAYERS && renderPlayers[tid].shieldActive
                    }
                    val finalDmg = CombatSystem.applyZoneDamage(raycastHit, weaponDamage, targetShielded)
                    if (isOffline) {
                        if (tid == offlineTarget.id) {
                            if (targetShielded &&
                                offlineTarget.active &&
                                offlineTarget.hp > 0 &&
                                offlineTarget.lifeState == PlayerLifeState.ALIVE.code
                            ) {
                                networkManager.triggerLocalHitMarker(HitKind.SHIELD)
                            } else if (finalDmg > 0) {
                                val hitKind = if (raycastHit.zone.isHead) HitKind.HEAD else HitKind.BODY
                                if (networkManager.gameMode.isRoundBased) {
                                    val dealt = networkManager.applyOfflineBotHit(
                                        damage = finalDmg,
                                        weaponIndex = slotCatalogIndices[activeSlot],
                                        isHeadshot = raycastHit.zone.isHead,
                                        isMelee = weaponIsMelee
                                    )
                                    networkManager.syncOfflineBotVital(offlineTarget)
                                    if (dealt > 0) {
                                        networkManager.triggerLocalHitMarker(hitKind)
                                    }
                                } else {
                                    val nextHp = offlineTarget.hp - finalDmg
                                    if (nextHp <= 0) {
                                        offlineTarget.hp = 0
                                        offlineTarget.respawnTimer = PlayerState.RESPAWN_SECONDS
                                        SpawnManager.cancelShield(offlineTarget)
                                        networkManager.updateOfflineBotStatus(0, false)
                                        networkManager.recordOfflineKill(
                                            killerId = 0,
                                            victimId = offlineTarget.id,
                                            weaponIndex = slotCatalogIndices[activeSlot],
                                            isHeadshot = raycastHit.zone.isHead
                                        )
                                    } else {
                                        offlineTarget.hp = nextHp
                                        networkManager.updateOfflineBotStatus(nextHp, offlineTarget.shieldActive)
                                    }
                                    networkManager.triggerLocalHitMarker(hitKind)
                                }
                            }
                        }
                    } else if (netActive) {
                        networkManager.recordLocalShot(
                            raycastHit.targetId,
                            weaponDamage,
                            raycastHit.zone,
                            slotCatalogIndices[activeSlot]
                        )
                    }
                } else if (!isOffline && netActive) {
                    networkManager.recordLocalShot(
                        NetworkManager.NO_TARGET,
                        weaponDamage,
                        HitboxZone.NONE,
                        slotCatalogIndices[activeSlot]
                    )
                }
            }
        }

        // Retroalimentación unificada para el HUD multitáctil (cero allocations)
        val snapReloading: Boolean
        val snapReloadStartMs: Long
        val snapReloadDurMs: Long
        val snapReloadSlot: Int
        synchronized(reloadLock) {
            snapReloading = isReloading
            snapReloadStartMs = reloadStartMs
            snapReloadDurMs = reloadDurationMs
            snapReloadSlot = reloadSlot
        }
        hudOverlay.updateHudFeedback(
            posture = localPosture,
            isReloading = snapReloading,
            reloadStartMs = snapReloadStartMs,
            reloadDurationMs = snapReloadDurMs,
            reloadSlot = snapReloadSlot,
            hitEventSeq = networkManager.hitEventSeq,
            hitKind = networkManager.lastHitKind,
            hitExpireAtMs = networkManager.hitExpireAtMs,
            secondaryActive = activeSlot == 1,
            sprinting = movementController.isSprinting && localSpeed >= MovementController.SLIDE_MIN_SPEED,
            activeSlot = activeSlot
        )

        // Actualizar animador local (incluye CROUCH / SLIDE)
        localAnimator.update(
            horizontalSpeed = localSpeed,
            verticalVelocity = playerVelY,
            grounded = isGrounded,
            crouching = localPosture == PlayerState.POSTURE_CROUCH,
            firing = didShootThisFrame,
            dt = deltaTime,
            posture = localPosture
        )
        localAnimator.computeMatrices(
            playerX, playerY, playerZ,
            cameraYaw, cameraPitch,
            localArmModel
        )

        // Sincronizar con NetworkManager (20 Hz UDP incluyendo postura CROUCH/SLIDE)
        if (netActive) {
            networkManager.updateLocalState(playerX, playerY, playerZ, cameraYaw, cameraPitch, localPosture)
        }

        // Cámara: 1P (ojos + ligero roll durante slide) o 3P
        val rollRad = movementController.slideCameraRollDeg * 0.017453292f
        val upX = sin(rollRad.toDouble()).toFloat() * cosYaw
        val upY = cos(rollRad.toDouble()).toFloat()
        val upZ = sin(rollRad.toDouble()).toFloat() * sinYaw

        if (thirdPersonView) {
            val camDist = 2.9f
            ArenaCollider.clampThirdPersonCamera(
                pivotX = playerX,
                pivotY = eyeY,
                pivotZ = playerZ,
                desiredCamX = playerX - sinYaw * camDist,
                desiredCamY = eyeY + 0.55f,
                desiredCamZ = playerZ + cosYaw * camDist,
                outCamPos = camPosScratch
            )
            Matrix.setLookAtM(
                viewMatrix, 0,
                camPosScratch[0], camPosScratch[1], camPosScratch[2],
                playerX + lookDirX * 1.6f, eyeY + lookDirY * 0.5f, playerZ + lookDirZ * 1.6f,
                0f, 1f, 0f
            )
        } else {
            Matrix.setLookAtM(
                viewMatrix, 0,
                playerX, eyeY, playerZ,
                playerX + lookDirX, eyeY + lookDirY, playerZ + lookDirZ,
                upX, upY, upZ
            )
        }
        Matrix.multiplyMM(vpMatrix, 0, projectionMatrix, 0, viewMatrix, 0)

        // Fondo de arena
        if (localMuzzleFlash > 0f) {
            GLES20.glClearColor(0.18f, 0.19f, 0.23f, 1.0f)
        } else if (localLife == PlayerLifeState.KNOCKED.code) {
            GLES20.glClearColor(0.22f + 0.06f * shieldPulse, 0.08f, 0.08f, 1.0f)
        } else if (networkManager.localHp <= 0 || localLife == PlayerLifeState.ELIMINATED.code) {
            GLES20.glClearColor(0.18f, 0.08f, 0.09f, 1.0f)
        } else if (qualityLevel == GamePrefs.QUALITY_LOW) {
            GLES20.glClearColor(0.043f, 0.043f, 0.039f, 1.0f)
        } else if (qualityLevel == GamePrefs.QUALITY_HIGH) {
            GLES20.glClearColor(0.07f, 0.08f, 0.16f, 1.0f)
        } else {
            GLES20.glClearColor(0.043f, 0.043f, 0.048f, 1.0f)
        }
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        // --- PASADA 1: Arena de 3 carriles (VBOs GL_STATIC_DRAW, cero allocs) ---
        GLES20.glUseProgram(solidProgramHandle)
        GLES20.glUniform3f(solidLightDirHandle, lightDirX, lightDirY, lightDirZ)
        GLES20.glUniform1f(solidAlphaHandle, 1.0f)
        GLES20.glEnableVertexAttribArray(solidPosHandle)
        GLES20.glEnableVertexAttribArray(solidNormalHandle)

        arenaRenderer.draw(
            vpMatrix = vpMatrix,
            solidModelHandle = solidModelHandle,
            solidMvpHandle = solidMvpHandle,
            solidColorHandle = solidColorHandle,
            solidPosHandle = solidPosHandle,
            solidNormalHandle = solidNormalHandle,
            showTeamZoneAccents = networkManager.gameMode.allowsTeams
        )

        // Sombras de contacto circulares en el suelo (bajo coste en API 19)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glDepthMask(false)
        bindSolidVbo(vboIds[VBO_SHADOW])
        GLES20.glUniform3f(solidColorHandle, 0.02f, 0.02f, 0.03f)
        GLES20.glUniform1f(solidAlphaHandle, 0.45f)
        if (networkManager.localHp > 0 && localLife != PlayerLifeState.ELIMINATED.code) {
            drawShadowAt(playerX, playerZ, playerY)
        }
        if (isOffline) {
            if (offlineTarget.hp > 0 && offlineTarget.lifeState != PlayerLifeState.ELIMINATED.code) {
                drawShadowAt(offlineTarget.x, offlineTarget.z, offlineTarget.y)
            }
        } else {
            for (i in 0 until PlayerState.MAX_PLAYERS) {
                val p = renderPlayers[i]
                if (!p.active || p.id == localId || p.hp <= 0 || p.lifeState == PlayerLifeState.ELIMINATED.code) continue
                drawShadowAt(p.x, p.z, p.y)
            }
        }
        GLES20.glDepthMask(true)
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glDisableVertexAttribArray(solidNormalHandle)
        GLES20.glDisableVertexAttribArray(solidPosHandle)

        // --- PASADA 2: Jugadores articulados tipo Minecraft (texturizados) ---
        val localTexId = if (localCustomSkinTexId != 0) {
            localCustomSkinTexId
        } else {
            builtInSkinTexIds[localSkinId]
        }

        GLES20.glUseProgram(rigProgramHandle)
        GLES20.glUniform3f(rigLightDirHandle, lightDirX, lightDirY, lightDirZ)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glUniform1i(rigTextureHandle, 0)
        GLES20.glEnableVertexAttribArray(rigPosHandle)
        GLES20.glEnableVertexAttribArray(rigNormalHandle)
        GLES20.glEnableVertexAttribArray(rigTexCoordHandle)

        // Render de jugadores remotos / blanco offline (matrices ya calculadas antes del raycast)
        if (isOffline) {
            if (offlineTarget.hp > 0 && offlineTarget.lifeState != PlayerLifeState.ELIMINATED.code) {
                val targetTex = builtInSkinTexIds[offlineTarget.skinId.coerceIn(0, builtInSkinTexIds.size - 1)]
                val hitKindNow = networkManager.lastHitKind
                val hitFlash = (hitKindNow == HitKind.BODY || hitKindNow == HitKind.HEAD) &&
                    nowElapsedMs < networkManager.hitExpireAtMs
                val botKnocked = offlineTarget.lifeState == PlayerLifeState.KNOCKED.code
                val botShield = offlineTarget.shieldActive
                val botTintR = when {
                    hitFlash -> 1.45f
                    botKnocked -> 1.28f
                    botShield -> 0.74f + 0.16f * shieldPulse
                    else -> 1.0f
                }
                val botTintG = when {
                    hitFlash -> 1.35f
                    botKnocked -> 0.72f + 0.16f * shieldPulse
                    botShield -> 0.92f + 0.18f * shieldPulse
                    else -> 1.0f
                }
                val botTintB = when {
                    hitFlash -> 0.90f
                    botKnocked -> 0.44f
                    botShield -> 1.42f + 0.22f * shieldPulse
                    else -> 1.0f
                }
                playerRigRenderer.drawCharacter(
                    animator = offlineAnimator,
                    armModel = ArmModel.CLASSIC,
                    textureId = targetTex,
                    drawOverlay = overlayEnabled,
                    tintR = botTintR,
                    tintG = botTintG,
                    tintB = botTintB,
                    vpMatrix = vpMatrix,
                    rigModelHandle = rigModelHandle,
                    rigMvpHandle = rigMvpHandle,
                    rigTintHandle = rigTintHandle,
                    rigPosHandle = rigPosHandle,
                    rigNormalHandle = rigNormalHandle,
                    rigTexCoordHandle = rigTexCoordHandle
                )
            }
        } else {
            for (i in 0 until PlayerState.MAX_PLAYERS) {
                val p = renderPlayers[i]
                if (!p.active || p.id == localId || p.hp <= 0 || p.lifeState == PlayerLifeState.ELIMINATED.code) continue
                val anim = remoteAnimators[i]
                val remoteArmModel = ArmModel.fromCode(p.armModel)
                val sIdx = p.skinId.coerceIn(0, builtInSkinTexIds.size - 1)
                // Si el cliente remoto no tiene la skin personalizada localmente, usa fallback base sin bloqueo
                val remoteTexId = builtInSkinTexIds[sIdx]
                val hpTint = 0.65f + 0.35f * (p.hp * 0.01f)
                val isTeamMode = networkManager.gameMode.allowsTeams
                val isMate = isTeamMode && networkManager.isTeammate(p.id)
                val isKnocked = p.lifeState == PlayerLifeState.KNOCKED.code
                val shieldOn = p.shieldActive
                val tintR = when {
                    isKnocked -> 1.28f
                    p.fired -> 1.35f
                    shieldOn -> 0.74f + 0.16f * shieldPulse
                    isMate -> 0.78f * hpTint
                    isTeamMode -> 1.12f * hpTint
                    else -> hpTint
                }
                val tintG = when {
                    isKnocked -> 0.72f + 0.16f * shieldPulse
                    p.fired -> 1.15f
                    shieldOn -> 0.92f + 0.18f * shieldPulse
                    isMate -> 0.94f * hpTint
                    isTeamMode -> 0.85f * hpTint
                    else -> hpTint
                }
                val tintB = when {
                    isKnocked -> 0.44f
                    p.fired -> 0.85f
                    shieldOn -> 1.42f + 0.22f * shieldPulse
                    isMate -> 1.24f * hpTint
                    isTeamMode -> 0.85f * hpTint
                    else -> hpTint
                }
                playerRigRenderer.drawCharacter(
                    animator = anim,
                    armModel = remoteArmModel,
                    textureId = remoteTexId,
                    drawOverlay = overlayEnabled,
                    tintR = tintR,
                    tintG = tintG,
                    tintB = tintB,
                    vpMatrix = vpMatrix,
                    rigModelHandle = rigModelHandle,
                    rigMvpHandle = rigMvpHandle,
                    rigTintHandle = rigTintHandle,
                    rigPosHandle = rigPosHandle,
                    rigNormalHandle = rigNormalHandle,
                    rigTexCoordHandle = rigTexCoordHandle
                )
            }
        }

        // Jugador local completo en tercera persona
        if (thirdPersonView && networkManager.localHp > 0 && localLife != PlayerLifeState.ELIMINATED.code) {
            val localShield = networkManager.localShieldActive
            playerRigRenderer.drawCharacter(
                animator = localAnimator,
                armModel = localArmModel,
                textureId = localTexId,
                drawOverlay = overlayEnabled,
                tintR = if (localKnocked) 1.28f else if (localShield) 0.76f + 0.14f * shieldPulse else 1.0f,
                tintG = if (localKnocked) 0.72f + 0.16f * shieldPulse else if (localShield) 0.92f + 0.18f * shieldPulse else 1.0f,
                tintB = if (localKnocked) 0.44f else if (localShield) 1.40f + 0.20f * shieldPulse else 1.0f,
                vpMatrix = vpMatrix,
                rigModelHandle = rigModelHandle,
                rigMvpHandle = rigMvpHandle,
                rigTintHandle = rigTintHandle,
                rigPosHandle = rigPosHandle,
                rigNormalHandle = rigNormalHandle,
                rigTexCoordHandle = rigTexCoordHandle
            )
        }

        GLES20.glDisableVertexAttribArray(rigTexCoordHandle)
        GLES20.glDisableVertexAttribArray(rigNormalHandle)
        GLES20.glDisableVertexAttribArray(rigPosHandle)

        // --- PASADA 3: Armas modulares en tercera persona ---
        val localWeaponSpec = WeaponVisualRegistry.resolveForIndex(slotCatalogIndices[activeSlot.coerceIn(0, 2)])
        GLES20.glUseProgram(weaponProgramHandle)
        GLES20.glUniform3f(weaponLightDirHandle, lightDirX, lightDirY, lightDirZ)
        GLES20.glEnableVertexAttribArray(weaponPosHandle)
        GLES20.glEnableVertexAttribArray(weaponNormalHandle)
        GLES20.glEnableVertexAttribArray(weaponColorHandle)

        if (isOffline && offlineTarget.hp > 0 && offlineTarget.lifeState == PlayerLifeState.ALIVE.code) {
            val botSpec = WeaponVisualRegistry.resolveForIndex(offlineTarget.weaponIndex)
            playerRigRenderer.drawThirdPersonWeapon(
                handWeaponMatrix = offlineAnimator.weaponMatrix,
                spec = botSpec,
                muzzleFlash = false,
                vpMatrix = vpMatrix,
                weaponModelHandle = weaponModelHandle,
                weaponMvpHandle = weaponMvpHandle,
                weaponTintHandle = weaponTintHandle,
                weaponPosHandle = weaponPosHandle,
                weaponNormalHandle = weaponNormalHandle,
                weaponColorHandle = weaponColorHandle
            )
        } else {
            for (i in 0 until PlayerState.MAX_PLAYERS) {
                val p = renderPlayers[i]
                if (!p.active || p.id == localId || p.hp <= 0 || p.lifeState != PlayerLifeState.ALIVE.code) continue
                val remoteSpec = WeaponVisualRegistry.resolveForIndex(networkManager.getPlayerWeaponIndex(p.id))
                playerRigRenderer.drawThirdPersonWeapon(
                    handWeaponMatrix = remoteAnimators[i].weaponMatrix,
                    spec = remoteSpec,
                    muzzleFlash = p.fired,
                    vpMatrix = vpMatrix,
                    weaponModelHandle = weaponModelHandle,
                    weaponMvpHandle = weaponMvpHandle,
                    weaponTintHandle = weaponTintHandle,
                    weaponPosHandle = weaponPosHandle,
                    weaponNormalHandle = weaponNormalHandle,
                    weaponColorHandle = weaponColorHandle
                )
            }
        }
        if (thirdPersonView && networkManager.localHp > 0 && localLife == PlayerLifeState.ALIVE.code) {
            playerRigRenderer.drawThirdPersonWeapon(
                handWeaponMatrix = localAnimator.weaponMatrix,
                spec = localWeaponSpec,
                muzzleFlash = localMuzzleFlash > 0f,
                vpMatrix = vpMatrix,
                weaponModelHandle = weaponModelHandle,
                weaponMvpHandle = weaponMvpHandle,
                weaponTintHandle = weaponTintHandle,
                weaponPosHandle = weaponPosHandle,
                weaponNormalHandle = weaponNormalHandle,
                weaponColorHandle = weaponColorHandle
            )
        }

        GLES20.glDisableVertexAttribArray(weaponColorHandle)
        GLES20.glDisableVertexAttribArray(weaponNormalHandle)
        GLES20.glDisableVertexAttribArray(weaponPosHandle)

        // --- PASADA 3B (opcional): Wireframe de las 6 hitboxes OBB para depuración ---
        if (debugHitboxesEnabled) {
            drawDebugHitboxes(isOffline, localId)
        }

        // --- PASADA 4: Viewmodel FPS (brazos Minecraft + arma modular equipada) ---
        if (!thirdPersonView && networkManager.localHp > 0 && localLife == PlayerLifeState.ALIVE.code) {
            val shotCycleProgress = if (fireCooldown > 0f && weaponCooldownSec > 0.05f) {
                (fireCooldown / weaponCooldownSec).coerceIn(0f, 1f)
            } else {
                0f
            }
            weaponViewRenderer.draw(
                spec = localWeaponSpec,
                animator = localAnimator,
                armModel = localArmModel,
                skinTexId = localTexId,
                overlayEnabled = overlayEnabled,
                adsBlend = adsBlend,
                swapAnimTimer = swapAnimTimer,
                isReloading = isReloading,
                muzzleFlash = localMuzzleFlash > 0f,
                shieldActive = networkManager.localShieldActive,
                shieldPulse = shieldPulse,
                projectionMatrix = projectionMatrix,
                rigProgramHandle = rigProgramHandle,
                rigMvpHandle = rigMvpHandle,
                rigModelHandle = rigModelHandle,
                rigLightDirHandle = rigLightDirHandle,
                rigTextureHandle = rigTextureHandle,
                rigTintHandle = rigTintHandle,
                rigPosHandle = rigPosHandle,
                rigNormalHandle = rigNormalHandle,
                rigTexCoordHandle = rigTexCoordHandle,
                weaponProgramHandle = weaponProgramHandle,
                weaponMvpHandle = weaponMvpHandle,
                weaponModelHandle = weaponModelHandle,
                weaponLightDirHandle = weaponLightDirHandle,
                weaponTintHandle = weaponTintHandle,
                weaponPosHandle = weaponPosHandle,
                weaponNormalHandle = weaponNormalHandle,
                weaponColorHandle = weaponColorHandle,
                shotCycleProgress = shotCycleProgress
            )
        }

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)

        // Limitador opcional 30 FPS para Android 4.4.2
        if (minFrameTimeNanos > 0L) {
            val frameElapsedNanos = System.nanoTime() - nowNanos
            val remainNanos = minFrameTimeNanos - frameElapsedNanos
            if (remainNanos > 1_000_000L) {
                try {
                    Thread.sleep(remainNanos / 1_000_000L)
                } catch (_: InterruptedException) {
                }
            }
        }
    }

    private fun drawShadowAt(x: Float, z: Float, surfaceY: Float = 0f) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, x, surfaceY + 0.015f, z)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(solidModelHandle, 1, false, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(solidMvpHandle, 1, false, mvpMatrix, 0)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, SHADOW_VERTEX_COUNT)
    }

    private fun updateOfflineTarget(dt: Float, nowMs: Long) {
        if (networkManager.gameMode.isRoundBased) {
            networkManager.syncOfflineBotVital(offlineTarget)
            if (offlineTarget.lifeState == PlayerLifeState.ELIMINATED.code || offlineTarget.hp <= 0) {
                offlineTarget.fired = false
                return
            }
            if (offlineTarget.lifeState == PlayerLifeState.KNOCKED.code) {
                offlineTarget.fired = false
                SpawnManager.cancelShield(offlineTarget)
                return
            }
        } else if (offlineTarget.hp <= 0) {
            offlineTarget.respawnTimer -= dt
            if (offlineTarget.respawnTimer <= 0f) {
                offlineTarget.hp = PlayerState.MAX_HP
                offlineTarget.respawnTimer = 0f
                SpawnManager.activateShield(offlineTarget, nowMs)
                networkManager.updateOfflineBotStatus(PlayerState.MAX_HP, true)
                offlineAnimator.reset()
            }
            return
        }
        offlineTargetPhase += dt * 0.95f
        if (offlineTargetPhase > TWO_PI) {
            offlineTargetPhase -= TWO_PI
        }
        offlineFireTimer += dt
        offlineTarget.fired = offlineFireTimer > 2.8f
        if (offlineFireTimer > 3.05f) offlineFireTimer = 0f

        if (offlineTarget.fired) {
            SpawnManager.cancelShield(offlineTarget)
        } else {
            SpawnManager.refreshShield(offlineTarget, nowMs)
        }
        networkManager.updateOfflineBotStatus(
            offlineTarget.hp,
            offlineTarget.shieldActive,
            offlineTarget.lifeState,
            offlineTarget.posture
        )

        val pd = offlineTargetPhase.toDouble()
        val nextX = 3.3f * sin(pd).toFloat()
        val nextZ = -2.6f + 0.65f * cos(pd * 2.0).toFloat()
        val dx = nextX - offlineTarget.x
        val dz = nextZ - offlineTarget.z
        offlineTarget.x = nextX
        offlineTarget.z = nextZ
        offlineTarget.y = 0f
        if (dx * dx + dz * dz > 1e-6f) {
            offlineTarget.yaw = kotlin.math.atan2(dx.toDouble(), (-dz).toDouble()).toFloat()
        }
    }

    private fun drawDebugHitboxes(isOffline: Boolean, localId: Int) {
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        GLES20.glUseProgram(wireProgramHandle)
        GLES20.glEnableVertexAttribArray(wirePosHandle)
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)

        if (isOffline) {
            if (offlineTarget.hp > 0 && offlineTarget.lifeState != PlayerLifeState.ELIMINATED.code) {
                PlayerHitboxRig.drawDebugWireframe(
                    offlineAnimator, ArmModel.CLASSIC, vpMatrix,
                    wirePosHandle, wireMvpHandle, wireColorHandle
                )
            }
        } else {
            for (i in 0 until PlayerState.MAX_PLAYERS) {
                val p = renderPlayers[i]
                if (!p.active || p.id == localId || p.hp <= 0 || p.lifeState == PlayerLifeState.ELIMINATED.code) continue
                PlayerHitboxRig.drawDebugWireframe(
                    remoteAnimators[i], ArmModel.fromCode(p.armModel), vpMatrix,
                    wirePosHandle, wireMvpHandle, wireColorHandle
                )
            }
        }
        if (thirdPersonView && networkManager.localHp > 0 && networkManager.localLifeState != PlayerLifeState.ELIMINATED.code) {
            PlayerHitboxRig.drawDebugWireframe(
                localAnimator, localArmModel, vpMatrix,
                wirePosHandle, wireMvpHandle, wireColorHandle
            )
        }

        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDisableVertexAttribArray(wirePosHandle)
    }

    private fun performShotRaycast(
        ox: Float, oy: Float, oz: Float,
        dx: Float, dy: Float, dz: Float,
        isOffline: Boolean,
        localId: Int,
        maxRange: Float
    ): Boolean {
        // Oclusión autoritativa contra paredes y coberturas de la arena de 3 carriles
        val worldDist = ArenaCollider.raycastWorld(ox, oy, oz, dx, dy, dz, maxRange)
        raycastHit.reset(worldDist)

        if (isOffline) {
            if (offlineTarget.hp > 0 && offlineTarget.lifeState != PlayerLifeState.ELIMINATED.code) {
                PlayerHitboxRig.raycastAgainstAnimator(
                    ox, oy, oz, dx, dy, dz,
                    offlineTarget.id,
                    offlineAnimator,
                    ArmModel.CLASSIC,
                    raycastHit
                )
            }
            return raycastHit.hit
        }

        for (i in 0 until PlayerState.MAX_PLAYERS) {
            val p = renderPlayers[i]
            if (!p.active || p.id == localId || p.hp <= 0 || p.lifeState == PlayerLifeState.ELIMINATED.code) continue
            // Sin fuego amigo en TEAM_DEATHMATCH (4v4)
            if (networkManager.isTeammate(p.id)) continue
            PlayerHitboxRig.raycastAgainstAnimator(
                ox, oy, oz, dx, dy, dz,
                p.id,
                remoteAnimators[i],
                ArmModel.fromCode(p.armModel),
                raycastHit
            )
        }
        return raycastHit.hit
    }

    private fun bindSolidVbo(vboId: Int) {
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)
        GLES20.glVertexAttribPointer(solidPosHandle, 3, GLES20.GL_FLOAT, false, SOLID_STRIDE_BYTES, 0)
        GLES20.glVertexAttribPointer(solidNormalHandle, 3, GLES20.GL_FLOAT, false, SOLID_STRIDE_BYTES, SOLID_NORMAL_OFFSET_BYTES)
    }

    private fun uploadStaticVbo(vboId: Int, data: FloatBuffer) {
        data.position(0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, data.capacity() * BYTES_PER_FLOAT, data, GLES20.GL_STATIC_DRAW)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
    }

    private fun toFloatBuffer(vertices: FloatArray): FloatBuffer {
        val bb = ByteBuffer.allocateDirect(vertices.size * BYTES_PER_FLOAT)
        bb.order(ByteOrder.nativeOrder())
        val fb = bb.asFloatBuffer()
        fb.put(vertices)
        fb.position(0)
        return fb
    }

    private fun buildProgram(vertexSource: String, fragmentSource: String): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vertexSource)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentSource)
        val program = GLES20.glCreateProgram()
        if (program == 0) throw RuntimeException("No se pudo crear el programa OpenGL ES 2.0")
        GLES20.glAttachShader(program, vs)
        GLES20.glAttachShader(program, fs)
        GLES20.glLinkProgram(program)
        val status = IntArray(1)
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES20.glGetProgramInfoLog(program)
            GLES20.glDeleteProgram(program)
            GLES20.glDeleteShader(vs)
            GLES20.glDeleteShader(fs)
            throw RuntimeException("Error al enlazar programa GLSL: $log")
        }
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        return program
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        if (shader == 0) throw RuntimeException("No se pudo crear el shader tipo $type")
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES20.glGetShaderInfoLog(shader)
            GLES20.glDeleteShader(shader)
            throw RuntimeException("Error al compilar shader tipo $type: $log")
        }
        return shader
    }

    private fun createShadowDiscVertices(radius: Float, segments: Int): FloatArray {
        val out = FloatArray(segments * 3 * 6)
        var i = 0
        for (s in 0 until segments) {
            val a0 = (s.toDouble() / segments.toDouble()) * TWO_PI
            val a1 = ((s + 1).toDouble() / segments.toDouble()) * TWO_PI
            val x0 = cos(a0).toFloat() * radius
            val z0 = sin(a0).toFloat() * radius
            val x1 = cos(a1).toFloat() * radius
            val z1 = sin(a1).toFloat() * radius
            // Centro
            out[i++] = 0f; out[i++] = 0f; out[i++] = 0f; out[i++] = 0f; out[i++] = 1f; out[i++] = 0f
            // Vértice 1 (CCW mirando desde +Y)
            out[i++] = x1; out[i++] = 0f; out[i++] = z1; out[i++] = 0f; out[i++] = 1f; out[i++] = 0f
            // Vértice 0
            out[i++] = x0; out[i++] = 0f; out[i++] = z0; out[i++] = 0f; out[i++] = 1f; out[i++] = 0f
        }
        return out
    }

    private companion object {
        const val BYTES_PER_FLOAT: Int = 4
        const val SOLID_STRIDE_BYTES: Int = 6 * BYTES_PER_FLOAT
        const val SOLID_NORMAL_OFFSET_BYTES: Int = 3 * BYTES_PER_FLOAT

        const val VBO_SHADOW: Int = 0

        const val JUMP_VELOCITY: Float = 6.2f
        const val GRAVITY: Float = 16.5f

        const val SHADOW_VERTEX_COUNT: Int = 30 // 10 triángulos

        const val MAX_DELTA_TIME: Float = 0.05f
        const val RECONCILE_SMOOTH_SPEED: Float = 9.0f
        const val RECONCILE_SNAP_DIST_SQ: Float = 12.25f // >3.5 m => snap directo (teleport)
        const val MAX_RAY_DIST: Float = 40.0f
        const val MIN_PITCH_RAD: Float = -1.15f
        const val MAX_PITCH_RAD: Float = 1.15f
        const val TWO_PI: Float = 6.2831855f

        const val SOLID_VERTEX_SHADER: String = """
            uniform mat4 uMvpMatrix;
            uniform mat4 uModelMatrix;
            attribute vec3 aPosition;
            attribute vec3 aNormal;
            varying mediump vec3 vNormal;
            void main() {
                vNormal = (uModelMatrix * vec4(aNormal, 0.0)).xyz;
                gl_Position = uMvpMatrix * vec4(aPosition, 1.0);
            }
        """

        const val SOLID_FRAGMENT_SHADER: String = """
            precision mediump float;
            uniform vec3 uColor;
            uniform float uAlpha;
            uniform vec3 uLightDir;
            varying mediump vec3 vNormal;
            void main() {
                vec3 n = normalize(vNormal);
                float diffuse = max(dot(n, uLightDir), 0.0);
                float lighting = 0.44 + 0.56 * diffuse;
                gl_FragColor = vec4(uColor * lighting, uAlpha);
            }
        """

        const val RIG_VERTEX_SHADER: String = """
            uniform mat4 uMvpMatrix;
            uniform mat4 uModelMatrix;
            attribute vec3 aPosition;
            attribute vec3 aNormal;
            attribute vec2 aTexCoord;
            varying mediump vec3 vNormal;
            varying mediump vec2 vTexCoord;
            void main() {
                vNormal = (uModelMatrix * vec4(aNormal, 0.0)).xyz;
                vTexCoord = aTexCoord;
                gl_Position = uMvpMatrix * vec4(aPosition, 1.0);
            }
        """

        const val RIG_FRAGMENT_SHADER: String = """
            precision mediump float;
            uniform sampler2D uTexture;
            uniform vec3 uLightDir;
            uniform vec3 uTint;
            varying mediump vec3 vNormal;
            varying mediump vec2 vTexCoord;
            void main() {
                vec4 texel = texture2D(uTexture, vTexCoord);
                if (texel.a < 0.1) discard;
                vec3 n = normalize(vNormal);
                float diffuse = max(dot(n, uLightDir), 0.0);
                float lighting = 0.48 + 0.52 * diffuse;
                gl_FragColor = vec4(texel.rgb * uTint * lighting, 1.0);
            }
        """

        const val WEAPON_VERTEX_SHADER: String = """
            uniform mat4 uMvpMatrix;
            uniform mat4 uModelMatrix;
            attribute vec3 aPosition;
            attribute vec3 aNormal;
            attribute vec3 aColor;
            varying mediump vec3 vNormal;
            varying mediump vec3 vColor;
            void main() {
                vNormal = (uModelMatrix * vec4(aNormal, 0.0)).xyz;
                vColor = aColor;
                gl_Position = uMvpMatrix * vec4(aPosition, 1.0);
            }
        """

        const val WEAPON_FRAGMENT_SHADER: String = """
            precision mediump float;
            uniform vec3 uLightDir;
            uniform vec3 uTint;
            varying mediump vec3 vNormal;
            varying mediump vec3 vColor;
            void main() {
                vec3 n = normalize(vNormal);
                float diffuse = max(dot(n, uLightDir), 0.0);
                float lighting = 0.46 + 0.54 * diffuse;
                gl_FragColor = vec4(vColor * uTint * lighting, 1.0);
            }
        """

        const val WIRE_VERTEX_SHADER: String = """
            uniform mat4 uMvpMatrix;
            attribute vec3 aPosition;
            void main() {
                gl_Position = uMvpMatrix * vec4(aPosition, 1.0);
            }
        """

        const val WIRE_FRAGMENT_SHADER: String = """
            precision mediump float;
            uniform vec3 uColor;
            void main() {
                gl_FragColor = vec4(uColor, 1.0);
            }
        """
    }
}
