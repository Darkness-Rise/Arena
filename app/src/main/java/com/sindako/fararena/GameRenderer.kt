package com.sindako.fararena

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.os.SystemClock
import android.util.Log
import com.sindako.fararena.render.CombatEffectsPool
import com.sindako.fararena.render.MinecraftSkinMapper.ArmModel
import com.sindako.fararena.render.PlayerAnimator
import com.sindako.fararena.render.PlayerRig
import com.sindako.fararena.render.PlayerRigRenderer
import com.sindako.fararena.render.SkyDomeRenderer
import com.sindako.fararena.render.SniperScopeOverlayRenderer
import com.sindako.fararena.render.WeaponMeshBank
import com.sindako.fararena.render.WeaponViewRenderer
import com.sindako.fararena.render.WeaponVisualRegistry
import com.sindako.fararena.render.WeaponVisualSpec
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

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
    private var solidAmbientHandle: Int = 0
    private var solidSunColorHandle: Int = 0
    private var solidFogColorHandle: Int = 0
    private var solidFogStartHandle: Int = 0
    private var solidFogEndHandle: Int = 0
    private var solidPosHandle: Int = 0
    private var solidNormalHandle: Int = 0

    // Shader texturizado para modelos Minecraft (64x64 / 128x128 + alpha discard para overlay)
    private var rigProgramHandle: Int = 0
    private var rigMvpHandle: Int = 0
    private var rigModelHandle: Int = 0
    private var rigLightDirHandle: Int = 0
    private var rigAmbientHandle: Int = 0
    private var rigSunColorHandle: Int = 0
    private var rigFogColorHandle: Int = 0
    private var rigFogStartHandle: Int = 0
    private var rigFogEndHandle: Int = 0
    private var rigTextureHandle: Int = 0
    private var rigTintHandle: Int = 0
    private var rigCameraPosHandle: Int = 0
    private var rigTeamGlowHandle: Int = 0
    private var rigPosHandle: Int = 0
    private var rigNormalHandle: Int = 0
    private var rigTexCoordHandle: Int = 0

    // Shader de armas modulares y mapa colorido con color por vértice + niebla sincronizada (9 floats/vértice)
    private var weaponProgramHandle: Int = 0
    private var weaponMvpHandle: Int = 0
    private var weaponModelHandle: Int = 0
    private var weaponLightDirHandle: Int = 0
    private var weaponAmbientHandle: Int = 0
    private var weaponSunColorHandle: Int = 0
    private var weaponFogColorHandle: Int = 0
    private var weaponFogStartHandle: Int = 0
    private var weaponFogEndHandle: Int = 0
    private var weaponTintHandle: Int = 0
    private var weaponPosHandle: Int = 0
    private var weaponNormalHandle: Int = 0
    private var weaponColorHandle: Int = 0

    // Shader plano ligero para wireframe de hitboxes OBB (solo cuando debug está activo)
    private var wireProgramHandle: Int = 0
    private var wireMvpHandle: Int = 0
    private var wireColorHandle: Int = 0
    private var wirePosHandle: Int = 0

    // Shader aditivo/alfa sin niebla ni iluminación para fogonazos, trazadores cortos e impactos
    private var fxProgramHandle: Int = 0
    private var fxMvpHandle: Int = 0
    private var fxColorScaleHandle: Int = 0
    private var fxPosHandle: Int = 0
    private var fxColorHandle: Int = 0

    // VBO estático propio: [0] contact shadow disc
    private val vboIds: IntArray = IntArray(1)

    // Renderizadores de arena, skybox estilizado y piscina fija de efectos de combate (VBOs GL_STATIC_DRAW)
    private val arenaRenderer: ArenaRenderer = ArenaRenderer()
    private val skyDomeRenderer: SkyDomeRenderer = SkyDomeRenderer()
    private val combatEffectsPool: CombatEffectsPool = CombatEffectsPool()
    private val sniperScopeOverlayRenderer: SniperScopeOverlayRenderer = SniperScopeOverlayRenderer()

    // Geometría preasignada fuera de onDrawFrame
    private val shadowBuffer: FloatBuffer

    // Rig articulado tipo Minecraft, banco de mallas de armas y renderizadores 1P/3P
    private val playerRig: PlayerRig = PlayerRig()
    private val weaponMeshBank: WeaponMeshBank = WeaponMeshBank()
    private val weaponViewRenderer: WeaponViewRenderer = WeaponViewRenderer(playerRig, weaponMeshBank)
    private val playerRigRenderer: PlayerRigRenderer = PlayerRigRenderer(playerRig, weaponMeshBank)
    private val localAnimator: PlayerAnimator = PlayerAnimator()
    private val offlineAnimators: Array<PlayerAnimator> = Array(SettingsPrefs.MAX_PRACTICE_BOTS) { PlayerAnimator() }
    private val remoteAnimators: Array<PlayerAnimator> =
        Array(PlayerState.MAX_PLAYERS) { PlayerAnimator() }

    // Texturas cacheadas en GPU (cargadas solo en onSurfaceCreated o vía GLSurfaceView.queueEvent fuera de onDrawFrame)
    private val builtInSkinTexIds: IntArray = IntArray(GamePrefs.SKIN_NAMES.size)
    private var localCustomSkinTexId: Int = 0
    private val remoteCustomSkinTexIds: IntArray = IntArray(NetworkManager.MAX_CACHED_REMOTE_SKINS)
    private var remoteCustomSkinCount: Int = 0
    private val texDeleteScratch: IntArray = IntArray(1)
    @Volatile
    private var hasGlSurface: Boolean = false
    @Volatile
    private var lastUploadedRemoteSkinVersion: Int = -1
    val uploadPendingRemoteSkinsRunnable: Runnable = Runnable {
        uploadPendingRemoteSkinsOnGlThread()
    }

    // Matrices preasignadas reutilizadas cada frame (cero allocations en onDrawFrame)
    private val projectionMatrix: FloatArray = FloatArray(16)
    private val vmProjectionMatrix: FloatArray = FloatArray(16)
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
    private val worldImpactNormalScratch: FloatArray = FloatArray(3)
    private val ejectLocalScratch: FloatArray = FloatArray(3)
    private val camMuzzleScratch: FloatArray = FloatArray(3)
    private val camEjectScratch: FloatArray = FloatArray(3)
    private val localVec4Scratch: FloatArray = FloatArray(4)
    private val outVec4Scratch: FloatArray = FloatArray(4)
    private val tpWeaponScratchMatrix: FloatArray = FloatArray(16)
    private val remotePrevFired: BooleanArray = BooleanArray(PlayerState.MAX_PLAYERS)
    private val raycastHit: PlayerHitboxRig.RaycastHit = PlayerHitboxRig.RaycastHit()
    private var lastWorldHitDist: Float = ArenaMapData.DEFAULT_CAMERA_FAR_PLANE
    private var cameraFarPlane: Float = ArenaMapData.DEFAULT_CAMERA_FAR_PLANE
    private var tpCamEyeX: Float = 0f
    private var tpCamEyeY: Float = PlayerState.EYE_HEIGHT
    private var tpCamEyeZ: Float = 0f
    private var slideFxTimer: Float = 0f
    private var remoteSlideFxTimer: Float = 0f
    private val damageFxState: DamageFxState = DamageFxState()
    private val dmgFxEventInts: IntArray = IntArray(3)
    private val dmgFxEventFloats: FloatArray = FloatArray(4)
    private val tintRgbScratch: FloatArray = FloatArray(3)
    private val hudArcAnglesScratch: FloatArray = FloatArray(DamageFxState.MAX_DIR_ARCS)
    private val hudArcAlphasScratch: FloatArray = FloatArray(DamageFxState.MAX_DIR_ARCS)
    private val hudArcTypesScratch: IntArray = IntArray(DamageFxState.MAX_DIR_ARCS)

    // Efecto de muerte (cubitos con paleta de skin), ocultamiento inmediato y cámara espectador por equipo (cero allocs)
    private val deathSpectatorState: DeathSpectatorState = DeathSpectatorState()
    private val builtInSkinPalettes: Array<FloatArray> =
        Array(GamePrefs.SKIN_NAMES.size) { FloatArray(SkinRepository.REGION_PALETTE_FLOATS) }
    private val localCustomSkinPalette: FloatArray = FloatArray(SkinRepository.REGION_PALETTE_FLOATS)
    private var hasLocalCustomPalette: Boolean = false
    private val remoteCustomSkinPalettes: Array<FloatArray> =
        Array(NetworkManager.MAX_CACHED_REMOTE_SKINS) { FloatArray(SkinRepository.REGION_PALETTE_FLOATS) }
    private val remoteCustomSkinHasPalette: BooleanArray = BooleanArray(NetworkManager.MAX_CACHED_REMOTE_SKINS)
    private val localCustomSummaryScratch: IntArray = IntArray(4)
    private val deathFxEventInts: IntArray = IntArray(7)
    private val deathFxEventFloats: FloatArray = FloatArray(3)
    private val deathMeshHideUntilMs: LongArray = LongArray(PlayerState.MAX_ROSTER_SLOTS)
    private var specCamInitialized: Boolean = false
    private var specLastTargetId: Int = -1
    private var specCamEyeX: Float = 0f
    private var specCamEyeY: Float = 2.0f
    private var specCamEyeZ: Float = 0f
    private var specCamLookX: Float = 0f
    private var specCamLookY: Float = 1.5f
    private var specCamLookZ: Float = -1f
    private val specEyeOutScratch: FloatArray = FloatArray(3)

    // Error residual para reconciliación suave host/cliente
    private var reconcileErrX: Float = 0f
    private var reconcileErrY: Float = 0f
    private var reconcileErrZ: Float = 0f

    // Roster preasignado para snapshots UDP
    private val renderPlayers: Array<PlayerState> = Array(PlayerState.MAX_PLAYERS) { PlayerState() }
    private val offlineTargets: Array<PlayerState> = Array(SettingsPrefs.MAX_PRACTICE_BOTS) { idx ->
        PlayerState().apply {
            set(idx + 1, idx == 0, 0f, 0f, -2.6f, 0f, 0f, PlayerState.MAX_HP, false)
        }
    }
    private val offlineBotLastDeathX: FloatArray = FloatArray(SettingsPrefs.MAX_PRACTICE_BOTS)
    private val offlineBotLastDeathZ: FloatArray = FloatArray(SettingsPrefs.MAX_PRACTICE_BOTS)
    private val offlineBotHasLastDeath: BooleanArray = BooleanArray(SettingsPrefs.MAX_PRACTICE_BOTS)
    private val offlineBotLastSpawnIdx: IntArray = IntArray(SettingsPrefs.MAX_PRACTICE_BOTS) { -1 }
    private var offlineBotRespawnSeed: Int = 1
    private val botRespawnScratch: FloatArray = FloatArray(3)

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
    private var localWantPlating: Boolean = false
    private var plateCamDipY: Float = 0f
    private var plateCamRollDeg: Float = 0f
    private var plateCamPitchDeg: Float = 0f
    private val offlinePlatingProgress: FloatArray = FloatArray(SettingsPrefs.MAX_PRACTICE_BOTS)
    private val remotePlatingProgress: FloatArray = FloatArray(PlayerState.MAX_PLAYERS)
    private var aspectRatio: Float = 16f / 9f
    private var lastAppliedFov: Float = -1f
    private var currentFov: Float = MovementController.DEFAULT_FOV_1P_DEG
    private var targetFov: Float = MovementController.DEFAULT_FOV_1P_DEG
    private var cameraYaw: Float = 0f
    private var cameraPitch: Float = -0.04f
    private var lookDirX: Float = 0f
    private var lookDirY: Float = 0f
    private var lookDirZ: Float = -1f

    // Acumulador de retroceso y dispersión dinámica en primitivos (separado de cameraYaw/cameraPitch)
    private var recoilPitch: Float = 0f
    private var recoilYaw: Float = 0f
    private var recoilHoldTimer: Float = 0f
    private var vmKickZ: Float = 0f
    private var vmKickPitchDeg: Float = 0f
    private var vmKickX: Float = 0f
    private var recoilBloomDeg: Float = 0f
    private var currentSpreadDeg: Float = 0f
    private var shotDirX: Float = 0f
    private var shotDirY: Float = 0f
    private var shotDirZ: Float = -1f
    private var spreadRngState: Int = 0x5A3C7E19

    // Temporizadores y disparo
    private var lastFrameNanos: Long = 0L
    private var deltaTime: Float = 0f
    private var fireCooldown: Float = 0f
    private var localMuzzleFlash: Float = 0f
    private var localMuzzleFlashRollDeg: Float = 0f
    private val offlineBotMuzzleFlashes: FloatArray = FloatArray(SettingsPrefs.MAX_PRACTICE_BOTS)
    private val practiceBotAis: Array<PracticeBotAi> = Array(SettingsPrefs.MAX_PRACTICE_BOTS) { idx ->
        PracticeBotAi().apply {
            setRngSeed(0x3F9A2C75 xor ((idx + 1) * 0x45D9F3B))
        }
    }
    private val botRaycastHit: PlayerHitboxRig.RaycastHit = PlayerHitboxRig.RaycastHit()
    @Volatile
    private var practiceBotCount: Int = SettingsPrefs.DEFAULT_PRACTICE_BOT_COUNT
    @Volatile
    private var practiceBotDifficultyCode: Int = PracticeBotAi.DEFAULT_DIFFICULTY_CODE
    @Volatile
    private var practiceBotFireEnabled: Boolean = true
    @Volatile
    private var practiceBotReloadScale: Float = 1.0f
    private var shieldPulsePhase: Float = 0f
    private var swapAnimTimer: Float = 0f
    private var fistsSwingPending: Boolean = false
    private var fistsSwingHitResolved: Boolean = false
    private var fistsSwingDurationSec: Float = PlayerAnimator.FISTS_PUNCH_DURATION_SEC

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

    @Volatile
    private var audioFocusLost: Boolean = false

    // Configuración de arsenal de 3 casillas preasignado (cero allocations por frame)
    private var primaryWeaponId: Int = 0
    private var activeSlot: Int = 0
    private var weaponId: Int = 0
    private var weaponCooldownSec: Float = 0.095f
    private var weaponDamage: Int = 23
    private var weaponEffectiveRange: Float = 35f
    private var weaponIsMelee: Boolean = false
    private var weaponPelletCount: Int = 1
    private var weaponProjectileSpeed: Float = 0f
    private var weaponProjectileGravity: Float = 0f
    private var weaponAdsFovDeg: Float = MovementController.ADS_FOV_DEG
    private var weaponMoveSpeedMult: Float = 0.96f
    private var weaponSprintSpeedMult: Float = 0.96f
    private var weaponAdsSpeedMult: Float = 0.92f

    private val slotAmmo: IntArray = intArrayOf(20, 30, 15)
    private val slotMaxAmmo: IntArray = intArrayOf(20, 30, 15)
    private val slotDamages: IntArray = intArrayOf(23, 17, 22)
    private val slotCooldowns: FloatArray = floatArrayOf(0.095f, 0.077f, 0.17f)
    private val slotReloadSecs: FloatArray = floatArrayOf(1.45f, 1.25f, 1.10f)
    private val slotRanges: FloatArray = floatArrayOf(35f, 24f, 22f)
    private val slotAdsFovs: FloatArray = floatArrayOf(52f, 58f, 60f)
    private val slotMoveSpeedMults: FloatArray = floatArrayOf(0.96f, 1.02f, 1.07f)
    private val slotSprintSpeedMults: FloatArray = floatArrayOf(0.96f, 1.02f, 1.08f)
    private val slotAdsSpeedMults: FloatArray = floatArrayOf(0.92f, 0.98f, 1.03f)
    private val slotIsMelee: BooleanArray = booleanArrayOf(false, false, false)
    private val slotPelletCounts: IntArray = intArrayOf(1, 1, 1)
    private val slotProjectileSpeeds: FloatArray = floatArrayOf(0f, 0f, 0f)
    private val slotProjectileGravities: FloatArray = floatArrayOf(0f, 0f, 0f)
    private val pelletDirScratch: FloatArray = FloatArray(3)
    private val projectilePool: CombatSystem.ProjectilePool = CombatSystem.ProjectilePool()
    private val projRaycastHit: PlayerHitboxRig.RaycastHit = PlayerHitboxRig.RaycastHit()
    private val projModelMatrix: FloatArray = FloatArray(16)
    private val projMvpMatrix: FloatArray = FloatArray(16)
    private val slotRecoilProfiles: Array<WeaponRecoilProfile> = arrayOf(
        WeaponRecoilProfile.M16,
        WeaponRecoilProfile.MP5K,
        WeaponRecoilProfile.BERETTA
    )
    private var activeRecoilProfile: WeaponRecoilProfile = WeaponRecoilProfile.M16
    private val slotColorR: FloatArray = floatArrayOf(0.22f, 0.28f, 0.34f)
    private val slotColorG: FloatArray = floatArrayOf(0.24f, 0.30f, 0.36f)
    private val slotColorB: FloatArray = floatArrayOf(0.30f, 0.42f, 0.42f)
    private val slotLegacyWeaponIds: IntArray = intArrayOf(0, 1, 0)
    private val slotCatalogIndices: IntArray = intArrayOf(0, 0, 0)
    private val slotWeaponDefs: Array<WeaponDefinition> = Array(3) {
        WeaponCatalog.entriesForSlot(WeaponSlot.PRIMARY)[0]
    }
    private val skillRuntime: SkillRuntime = SkillRuntime()
    @Volatile
    var hudActiveSkillId: Int = SkillCatalog.SKILL_ID_NONE
        private set
    @Volatile
    var hudActiveSkillState: Int = SkillRuntime.STATE_READY
        private set
    @Volatile
    var hudActiveSkillDurationLeftSec: Float = 0f
        private set
    @Volatile
    var hudActiveSkillDurationMaxSec: Float = 0f
        private set
    @Volatile
    var hudActiveSkillCooldownLeftSec: Float = 0f
        private set
    @Volatile
    var hudActiveSkillCooldownMaxSec: Float = 0f
        private set
    @Volatile
    var hudActiveSkillCategoryCode: Int = SkillCatalog.SkillCategory.ALL.code
        private set
    @Volatile
    var hudActiveSkillCategoryColor: Int = SkillCatalog.SkillCategory.ALL.accentColor
        private set
    @Volatile
    var hudActiveSkillActive: Boolean = false
        private set
    @Volatile
    var hudActiveSkillActivatedSeq: Int = 0
        private set
    @Volatile
    var hudActiveWeaponMasteryMatch: Boolean = false
        private set
    @Volatile
    var hudReloadBlockedSeq: Int = 0
        private set
    @Volatile
    var hudMeasuredFps: Int = 0
        private set
    private var fpsWindowStartNanos: Long = 0L
    private var fpsWindowFrames: Int = 0
    private var skillPrevLocalHp: Int = PlayerState.MAX_HP
    private var skillPrevLocalArmor: Int = 0
    private var skillTrackedVitalInit: Boolean = false
    private var skillPrevLocalKills: Int = 0
    private var skillTrackedKillsInit: Boolean = false
    private var skillAdsHoldSec: Float = 0f
    private var skillRespawnGraceSec: Float = 0.6f
    private var lastObservedHitSeqForSkill: Int = 0
    private var sfxTrackedArmorInit: Boolean = false
    private var sfxPrevLocalArmor: Int = 0
    private var sfxPrevLocalPlating: Boolean = false
    private var sfxPrevHitSeq: Int = 0
    private var sfxTrackedKillsInit: Boolean = false
    private var sfxPrevLocalKills: Int = 0
    private var sfxPrevReviveActive: Boolean = false
    private var sfxPrevBeingRevived: Boolean = false
    private var sfxPrevRevivePct: Int = 0
    private var sfxLastRevivePulsePct: Int = 0
    private var sfxPrevLocalLife: Int = PlayerLifeState.ALIVE.code
    private var sfxPrevSkillState: Int = SkillRuntime.STATE_READY
    private var sfxFootstepDistAccum: Float = 0f
    private val sfxPrevRemoteFired: BooleanArray = BooleanArray(PlayerState.MAX_PLAYERS)
    private val sfxPrevRemotePosInit: BooleanArray = BooleanArray(PlayerState.MAX_PLAYERS)
    private val sfxPrevRemoteX: FloatArray = FloatArray(PlayerState.MAX_PLAYERS)
    private val sfxPrevRemoteZ: FloatArray = FloatArray(PlayerState.MAX_PLAYERS)
    private val sfxRemoteFootstepAccum: FloatArray = FloatArray(PlayerState.MAX_PLAYERS)
    @Volatile
    var hudActiveWeaponSensCategory: Int = SettingsPrefs.SENS_CAT_SMG_CARBINE
        private set
    // Gancho limpio para inventario de reserva en un futuro modo Battle Royale (FFA/TDM usan UNLIMITED_RESERVE_AMMO)
    private val slotReserveAmmo: IntArray = intArrayOf(
        GameMode.UNLIMITED_RESERVE_AMMO,
        GameMode.UNLIMITED_RESERVE_AMMO,
        GameMode.UNLIMITED_RESERVE_AMMO
    )

    // Snapshot ligero leído por el HUD de MainActivity cada 150 ms
    @Volatile
    var hudAmmoCurrent: Int = 20
        private set

    @Volatile
    var hudAmmoMax: Int = 20
        private set

    @Volatile
    var hudAmmoReserve: Int = GameMode.UNLIMITED_RESERVE_AMMO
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
    private var effectsLevel: Int = SettingsPrefs.EFFECTS_HIGH

    @Volatile
    private var fxShellsEnabled: Boolean = true

    @Volatile
    private var fxMuzzleFlashEnabled: Boolean = true

    @Volatile
    private var fxImpactsTracersEnabled: Boolean = true

    @Volatile
    private var networkSnapshotStopped: Boolean = false

    @Volatile
    private var activeMapId: MapId = MapId.SUN_ARENA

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
        mapIdCode: Int = MapId.SUN_ARENA.wireCode,
        effectsLevel: Int = SettingsPrefs.EFFECTS_HIGH,
        fxShellsEnabled: Boolean = true,
        fxMuzzleFlashEnabled: Boolean = true,
        fxImpactsTracersEnabled: Boolean = true,
        skillPassive1Id: Int = SkillCatalog.SKILL_ID_NONE,
        skillPassive2Id: Int = SkillCatalog.SKILL_ID_NONE,
        skillActiveSemiId: Int = SkillCatalog.SKILL_ID_NONE,
        debugLogSkills: Boolean = false
    ) {
        val selectedMap = MapId.fromCode(mapIdCode)
        activeMapId = selectedMap
        arenaRenderer.setMapId(selectedMap)
        ArenaCollider.setActiveMap(selectedMap)
        cameraFarPlane = ArenaMapData.specFor(selectedMap).farPlane
        CombatSystem.updateMaxRenderHitDistance(cameraFarPlane)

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
        localWantPlating = false
        plateCamDipY = 0f
        plateCamRollDeg = 0f
        plateCamPitchDeg = 0f
        for (i in 0 until SettingsPrefs.MAX_PRACTICE_BOTS) {
            offlinePlatingProgress[i] = 0f
            offlineBotMuzzleFlashes[i] = 0f
            offlineBotHasLastDeath[i] = false
            offlineBotLastDeathX[i] = 0f
            offlineBotLastDeathZ[i] = 0f
            offlineBotLastSpawnIdx[i] = -1
        }
        networkManager.setLocalPlatingDesired(false)
        swapAnimTimer = 0f
        combatEffectsPool.clear()
        projectilePool.clear()
        skillRuntime.configure(skillPassive1Id, skillPassive2Id, skillActiveSemiId)
        val configuredActDef = SkillCatalog.findById(skillRuntime.activeSemiId)
        if (debugLogSkills) {
            Log.d(
                "FarArenaSkills",
                "Spawn configure role=${networkManager.role} S1=${skillRuntime.passive1Id}(${SkillCatalog.shortNameForId(skillRuntime.passive1Id)}) " +
                    "S2=${skillRuntime.passive2Id}(${SkillCatalog.shortNameForId(skillRuntime.passive2Id)}) " +
                    "S3=${skillRuntime.activeSemiId}(${configuredActDef?.name ?: "Ninguna"})"
            )
        }
        hudActiveSkillCategoryCode = configuredActDef?.category?.code ?: SkillCatalog.SkillCategory.ALL.code
        hudActiveSkillCategoryColor = configuredActDef?.category?.accentColor ?: SkillCatalog.SkillCategory.ALL.accentColor
        skillPrevLocalHp = PlayerState.MAX_HP
        skillPrevLocalArmor = 0
        skillTrackedVitalInit = false
        skillPrevLocalKills = networkManager.localKills
        skillTrackedKillsInit = true
        skillAdsHoldSec = 0f
        skillRespawnGraceSec = 0.6f
        lastObservedHitSeqForSkill = networkManager.hitEventSeq
        sfxTrackedArmorInit = false
        sfxPrevLocalArmor = 0
        sfxPrevLocalPlating = false
        sfxPrevHitSeq = networkManager.hitEventSeq
        sfxPrevLocalKills = networkManager.localKills
        sfxTrackedKillsInit = true
        sfxPrevReviveActive = false
        sfxPrevBeingRevived = false
        sfxPrevRevivePct = 0
        sfxLastRevivePulsePct = 0
        sfxPrevLocalLife = PlayerLifeState.ALIVE.code
        sfxPrevSkillState = skillRuntime.skillState
        sfxFootstepDistAccum = 0f
        for (i in 0 until PlayerState.MAX_PLAYERS) {
            sfxPrevRemoteFired[i] = false
            sfxPrevRemotePosInit[i] = false
            sfxRemoteFootstepAccum[i] = 0f
        }
        syncHudSkillSnapshot()
        applyActiveWeaponStats()
        networkManager.updateLocalWeaponSlot(activeSlot, slotCatalogIndices[activeSlot])
        val isOfflineCfg = networkManager.role == NetworkManager.Role.OFFLINE
        val maxCfgBots = if (isOfflineCfg && networkManager.gameMode.isRoundBased && !networkManager.isOfflineTeamRespawn) {
            SettingsPrefs.MAX_PRACTICE_BOTS_NO_RESPAWN
        } else {
            SettingsPrefs.MAX_PRACTICE_BOTS_FFA
        }
        val activeBots = if (isOfflineCfg) {
            networkManager.offlineBotCount.coerceIn(SettingsPrefs.MIN_PRACTICE_BOTS, maxCfgBots)
        } else {
            practiceBotCount.coerceIn(SettingsPrefs.MIN_PRACTICE_BOTS, SettingsPrefs.MAX_PRACTICE_BOTS)
        }
        practiceBotCount = activeBots
        val cfgNowMs = System.currentTimeMillis()
        for (bIdx in 0 until SettingsPrefs.MAX_PRACTICE_BOTS) {
            val bot = offlineTargets[bIdx]
            val ai = practiceBotAis[bIdx]
            ai.setRngSeed((cfgNowMs.toInt() xor 0x3F9A2C75) + (bIdx + 1) * 0x45D9F3B)
            ai.setDifficultyCode(practiceBotDifficultyCode)
            ai.fireEnabled = practiceBotFireEnabled
            ai.reloadTimeScale = practiceBotReloadScale
            if (bIdx < activeBots) {
                val botId = bIdx + 1
                if (isOfflineCfg) {
                    networkManager.syncOfflineBotInitialState(bot, botId)
                }
                val initialBotWeapon = ai.assignInitialLoadout(bIdx)
                bot.weaponIndex = initialBotWeapon
                if (isOfflineCfg) {
                    networkManager.setOfflineBotWeaponIndex(initialBotWeapon, botId)
                }
                ai.reset(initialBotWeapon)
                offlineAnimators[bIdx].reset()
                SpawnManager.activateShield(bot, cfgNowMs)
            } else {
                bot.active = false
                bot.hp = 0
                ai.reset(0)
                offlineAnimators[bIdx].reset()
            }
        }
        localSkinId = if (skinId in 0 until GamePrefs.SKIN_NAMES.size) skinId else 0
        localCustomSkinPath = customSkinPath
        localArmModel = ArmModel.fromCode(armModelCode)
        this.overlayEnabled = overlayEnabled
        useLinearSkinFilter = linearSkinFilter
        pendingTexFilterUpdate = false
        networkSnapshotStopped = false
        qualityLevel = quality.coerceIn(GamePrefs.QUALITY_LOW, GamePrefs.QUALITY_HIGH)
        minFrameTimeNanos = frameTimeNanosForFps(targetFps)
        debugHitboxesEnabled = debugHitboxes
        this.effectsLevel = effectsLevel.coerceIn(SettingsPrefs.EFFECTS_OFF, SettingsPrefs.EFFECTS_HIGH)
        this.fxShellsEnabled = fxShellsEnabled
        this.fxMuzzleFlashEnabled = fxMuzzleFlashEnabled
        this.fxImpactsTracersEnabled = fxImpactsTracersEnabled
    }

    private fun assignSlotDefinition(slotIndex: Int, def: WeaponDefinition) {
        slotMaxAmmo[slotIndex] = def.magSize
        slotAmmo[slotIndex] = def.magSize
        slotDamages[slotIndex] = def.damage
        slotCooldowns[slotIndex] = def.cooldownSec
        slotReloadSecs[slotIndex] = def.reloadSec
        slotRanges[slotIndex] = def.effectiveRange
        slotAdsFovs[slotIndex] = def.adsFovDeg
        slotMoveSpeedMults[slotIndex] = def.moveSpeedMult
        slotSprintSpeedMults[slotIndex] = def.sprintSpeedMult
        slotAdsSpeedMults[slotIndex] = def.adsSpeedMult
        slotIsMelee[slotIndex] = def.isMelee
        slotPelletCounts[slotIndex] = def.pelletCount.coerceIn(1, CombatSystem.MAX_PELLETS_PER_SHOT)
        slotProjectileSpeeds[slotIndex] = def.projectileSpeedMps.coerceAtLeast(0f)
        slotProjectileGravities[slotIndex] = def.projectileGravity.coerceAtLeast(0f)
        slotRecoilProfiles[slotIndex] = WeaponRecoilProfile.forWeaponId(def.id)
        slotColorR[slotIndex] = def.colorR
        slotColorG[slotIndex] = def.colorG
        slotColorB[slotIndex] = def.colorB
        slotCatalogIndices[slotIndex] = WeaponCatalog.indexOfId(def.id)
        slotWeaponDefs[slotIndex] = def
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
        debugHitboxes: Boolean,
        effectsLevel: Int = this.effectsLevel,
        fxShellsEnabled: Boolean = this.fxShellsEnabled,
        fxMuzzleFlashEnabled: Boolean = this.fxMuzzleFlashEnabled,
        fxImpactsTracersEnabled: Boolean = this.fxImpactsTracersEnabled
    ) {
        qualityLevel = quality.coerceIn(GamePrefs.QUALITY_LOW, GamePrefs.QUALITY_HIGH)
        minFrameTimeNanos = frameTimeNanosForFps(targetFps)
        this.overlayEnabled = overlayEnabled
        debugHitboxesEnabled = debugHitboxes
        this.effectsLevel = effectsLevel.coerceIn(SettingsPrefs.EFFECTS_OFF, SettingsPrefs.EFFECTS_HIGH)
        this.fxShellsEnabled = fxShellsEnabled
        this.fxMuzzleFlashEnabled = fxMuzzleFlashEnabled
        this.fxImpactsTracersEnabled = fxImpactsTracersEnabled
        if (this.effectsLevel == SettingsPrefs.EFFECTS_OFF) {
            combatEffectsPool.clear()
        }
        if (useLinearSkinFilter != linearSkinFilter) {
            useLinearSkinFilter = linearSkinFilter
            pendingTexFilterUpdate = true
        }
    }

    fun setDebugHitboxesEnabled(enabled: Boolean) {
        debugHitboxesEnabled = enabled
    }

    fun setFovSettings(fov1pDeg: Int, fov3pDeg: Int, dynamicFovEnabled: Boolean) {
        movementController.setFovSettings(
            fov1pDeg = fov1pDeg.toFloat(),
            fov3pDeg = fov3pDeg.toFloat(),
            dynamicEnabled = dynamicFovEnabled
        )
        lastAppliedFov = -1f
    }

    fun setBaseFovDeg(fovDeg: Int) {
        movementController.setBaseFovDeg(fovDeg.toFloat())
        lastAppliedFov = -1f
    }

    fun setPracticeBotCount(count: Int) {
        val maxBots = if (networkManager.role == NetworkManager.Role.OFFLINE &&
            networkManager.gameMode.isRoundBased &&
            !networkManager.isOfflineTeamRespawn
        ) {
            SettingsPrefs.MAX_PRACTICE_BOTS_NO_RESPAWN
        } else {
            SettingsPrefs.MAX_PRACTICE_BOTS_FFA
        }
        practiceBotCount = count.coerceIn(SettingsPrefs.MIN_PRACTICE_BOTS, maxBots)
    }

    fun setPracticeBotDifficulty(code: Int) {
        practiceBotDifficultyCode = PracticeBotAi.BotDifficulty.fromCode(code).code
    }

    fun setPracticeBotOptions(fireEnabled: Boolean, reloadScale: Float) {
        practiceBotFireEnabled = fireEnabled
        practiceBotReloadScale = reloadScale.coerceIn(0.25f, 3.0f)
    }

    fun setPaused(paused: Boolean) {
        isPaused = paused
        if (paused) {
            cancelReload()
            localWantPlating = false
            plateCamDipY = 0f
            plateCamRollDeg = 0f
            plateCamPitchDeg = 0f
            networkManager.setLocalPlatingDesired(false)
        }
    }

    fun setAudioFocusLost(lost: Boolean) {
        audioFocusLost = lost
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
        val durMs = (slotReloadSecs[s] * skillRuntime.reloadTimeMult * 1000f).toLong().coerceAtLeast(250L)
        if (maxMag <= 0 || curMag >= maxMag || durMs <= 0L) return false
        isReloading = true
        reloadStartMs = nowElapsedMs
        reloadDurationMs = durMs
        reloadSlot = s
        if (!isPaused && !audioFocusLost) {
            if (!isPaused && !audioFocusLost) {
            SoundManager.playReloadStart()
        }
        }
        return true
    }

    private fun applyActiveSkillMultipliersToStats() {
        val s = activeSlot.coerceIn(0, 2)
        skillRuntime.recomputeForWeapon(slotWeaponDefs[s])
        weaponCooldownSec = (slotCooldowns[s] * skillRuntime.fireCooldownMult).coerceAtLeast(0.035f)
        weaponDamage = if (slotDamages[s] > 0) {
            (slotDamages[s].toFloat() * skillRuntime.damageMult + 0.5f).toInt().coerceAtLeast(1)
        } else {
            0
        }
        weaponEffectiveRange = slotRanges[s] * skillRuntime.rangeMult
        weaponMoveSpeedMult = slotMoveSpeedMults[s] * skillRuntime.moveSpeedMult
        weaponSprintSpeedMult = slotSprintSpeedMults[s] * skillRuntime.sprintSpeedMult
        weaponAdsSpeedMult = slotAdsSpeedMults[s] * skillRuntime.adsSpeedMult
        movementController.setWeaponSpeedMultipliers(
            weaponMoveSpeedMult,
            weaponSprintSpeedMult,
            weaponAdsSpeedMult
        )
        movementController.setSkillSlideSpeedMult(skillRuntime.slideSpeedMult)
    }

    private fun syncHudSkillSnapshot() {
        hudActiveSkillId = skillRuntime.activeSemiId
        hudActiveSkillState = skillRuntime.skillState
        hudActiveSkillDurationLeftSec = skillRuntime.activeDurationLeftSec
        hudActiveSkillDurationMaxSec = skillRuntime.activeDurationMaxSec
        hudActiveSkillCooldownLeftSec = skillRuntime.cooldownRemainingSec
        hudActiveSkillCooldownMaxSec = skillRuntime.activeCooldownMaxSec
        hudActiveSkillActive = skillRuntime.isSkillActive
    }

    private fun hasAliveEnemyWithinSq(
        maxDistSq: Float,
        isOffline: Boolean,
        netActive: Boolean,
        localId: Int
    ): Boolean {
        val allowsTeams = networkManager.gameMode.allowsTeams
        val myTeam = networkManager.localTeam
        if (isOffline) {
            val botCount = practiceBotCount
            for (i in 0 until botCount) {
                val b = offlineTargets[i]
                if (!b.active || b.hp <= 0 || b.lifeState != PlayerLifeState.ALIVE.code) continue
                if (allowsTeams && b.team == myTeam) continue
                val dx = b.x - playerX
                val dz = b.z - playerZ
                if (dx * dx + dz * dz <= maxDistSq) return true
            }
            return false
        }
        if (!netActive) return false
        for (i in 0 until PlayerState.MAX_PLAYERS) {
            val p = renderPlayers[i]
            if (!p.active || p.id == localId || p.hp <= 0 || p.lifeState != PlayerLifeState.ALIVE.code) continue
            if (allowsTeams && p.team == myTeam) continue
            val dx = p.x - playerX
            val dz = p.z - playerZ
            if (dx * dx + dz * dz <= maxDistSq) return true
        }
        return false
    }

    private fun evaluateAutoTriggerActiveSkill(
        activeSlotIdx: Int,
        localShotFiredNow: Boolean,
        localIsFirearm: Boolean,
        localSpeed: Float,
        tookDamageThisTick: Boolean,
        didLandHitNow: Boolean,
        gotKillThisTick: Boolean,
        curHp: Int,
        curArmor: Int,
        isOffline: Boolean,
        netActive: Boolean,
        localId: Int
    ) {
        if (!skillRuntime.canActivate) return
        if (skillRuntime.activeSemiId == SkillCatalog.ID_SUPPORT_STIM_PULSE) {
            if (gotKillThisTick) {
                triggerActiveSkill()
            }
            return
        }
        if (skillRespawnGraceSec > 0f) return
        val s = activeSlotIdx.coerceIn(0, 2)
        val activeWeaponDef = slotWeaponDefs[s]
        val shouldActivate = when (skillRuntime.activeSemiId) {
            SkillCatalog.ID_ASSAULT_OVERDRIVE ->
                (localShotFiredNow && localIsFirearm) || didLandHitNow
            SkillCatalog.ID_MOBILITY_DASH ->
                (movementController.isSprinting && localSpeed >= 3.2f) ||
                    localPosture == PlayerState.POSTURE_SLIDE ||
                    (tookDamageThisTick && localSpeed > 0.8f)
            SkillCatalog.ID_DEFENSE_NANO_PULSE ->
                tookDamageThisTick && (curArmor < PlayerState.MAX_ARMOR || curHp < PlayerState.MAX_HP)
            SkillCatalog.ID_RECON_SCANNER ->
                didLandHitNow || hasAliveEnemyWithinSq(196f, isOffline, netActive, localId)
            SkillCatalog.ID_STEALTH_CLOAK ->
                (localPosture == PlayerState.POSTURE_CROUCH && localSpeed > 0.4f) ||
                    (tookDamageThisTick && localSpeed > 1.0f) ||
                    (skillAdsHoldSec >= 0.35f && localSpeed > 0.5f)
            SkillCatalog.ID_RANGE_FOCUS ->
                localIsFirearm && ((isAdsActive && localShotFiredNow) || skillAdsHoldSec >= 0.40f)
            SkillCatalog.ID_MELEE_RAGE ->
                (localShotFiredNow && weaponIsMelee) ||
                    (hasAliveEnemyWithinSq(42.25f, isOffline, netActive, localId) && (localSpeed >= 2.2f || weaponIsMelee))
            SkillCatalog.ID_MASTERY_AR_STABILIZE ->
                SkillCatalog.SkillWeaponFilter.AR.matches(activeWeaponDef) &&
                    (localShotFiredNow || (isAdsActive && didLandHitNow))
            SkillCatalog.ID_MASTERY_SMG_SURGE ->
                SkillCatalog.SkillWeaponFilter.SMG.matches(activeWeaponDef) &&
                    (localShotFiredNow || (movementController.isSprinting && localSpeed >= 3.0f))
            SkillCatalog.ID_MASTERY_DMR_PRECISION ->
                SkillCatalog.SkillWeaponFilter.DMR.matches(activeWeaponDef) &&
                    (localShotFiredNow || skillAdsHoldSec >= 0.30f)
            SkillCatalog.ID_MASTERY_SNIPER_BREATH ->
                SkillCatalog.SkillWeaponFilter.FRANCOTIRADOR.matches(activeWeaponDef) &&
                    (skillAdsHoldSec >= 0.25f || localShotFiredNow)
            else ->
                localShotFiredNow || tookDamageThisTick
        }
        if (shouldActivate) {
            triggerActiveSkill()
        }
    }

    fun triggerActiveSkill(): Boolean {
        if (skillRuntime.activeSemiId == SkillCatalog.SKILL_ID_NONE) return false
        val s = activeSlot.coerceIn(0, 2)
        if (!skillRuntime.tryActivate(slotWeaponDefs[s])) return false
        applyActiveSkillMultipliersToStats()
        hudActiveSkillActivatedSeq++
        if (!isPaused && !audioFocusLost) {
            if (!isPaused && !audioFocusLost) {
            SoundManager.playSkillActivate(skillRuntime.activeSemiId)
        }
        }
        sfxPrevSkillState = skillRuntime.skillState
        networkManager.notifyLocalSkillActivated(skillRuntime.activeSemiId)
        syncHudSkillSnapshot()
        return true
    }

    private fun applyActiveWeaponStats() {
        val s = activeSlot.coerceIn(0, 2)
        fistsSwingPending = false
        fistsSwingHitResolved = false
        weaponId = slotLegacyWeaponIds[s]
        weaponAdsFovDeg = slotAdsFovs[s]
        applyActiveSkillMultipliersToStats()
        hudActiveWeaponMasteryMatch = skillRuntime.hasActiveWeaponMasteryMatch
        val catCode = SettingsPrefs.sensitivityCategoryFor(slotWeaponDefs[s])
        hudActiveWeaponSensCategory = catCode
        hudOverlay.setActiveWeaponSensitivityCategory(catCode)
        weaponIsMelee = slotIsMelee[s]
        weaponPelletCount = slotPelletCounts[s]
        weaponProjectileSpeed = slotProjectileSpeeds[s]
        weaponProjectileGravity = slotProjectileGravities[s]
        activeRecoilProfile = slotRecoilProfiles[s]
        resetRecoilAndSpread()
        hudAmmoCurrent = slotAmmo[s]
        hudAmmoMax = slotMaxAmmo[s]
        hudAmmoReserve = if (networkManager.gameMode.hasInfiniteReserveAmmo) {
            GameMode.UNLIMITED_RESERVE_AMMO
        } else {
            slotReserveAmmo[s]
        }
        hudActiveSlot = s
        hudUsingSecondary = s == 1
        hudIsMelee = weaponIsMelee
        hudIsReloading = isReloading && reloadSlot == s
    }

    /**
     * Gancho limpio para un futuro modo Battle Royale que lea munición de reserva del inventario.
     * En modos con `hasInfiniteReserveAmmo == true` (FFA/TDM), el HUD continúa mostrando `∞`.
     */
    fun setSlotReserveAmmo(slot: Int, reserve: Int) {
        val s = slot.coerceIn(0, 2)
        slotReserveAmmo[s] = if (reserve < 0) GameMode.UNLIMITED_RESERVE_AMMO else reserve
        if (s == activeSlot) {
            hudAmmoReserve = if (networkManager.gameMode.hasInfiniteReserveAmmo) {
                GameMode.UNLIMITED_RESERVE_AMMO
            } else {
                slotReserveAmmo[s]
            }
        }
    }

    fun setThirdPersonView(enabled: Boolean) {
        thirdPersonView = enabled
    }

    fun isThirdPersonView(): Boolean = thirdPersonView

    fun getDeathSpectatorState(): DeathSpectatorState = deathSpectatorState

    fun requestCycleSpectator(direction: Int) {
        deathSpectatorState.requestCycleSpectator(direction)
    }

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
        solidAmbientHandle = GLES20.glGetUniformLocation(solidProgramHandle, "uAmbientColor")
        solidSunColorHandle = GLES20.glGetUniformLocation(solidProgramHandle, "uSunColor")
        solidFogColorHandle = GLES20.glGetUniformLocation(solidProgramHandle, "uFogColor")
        solidFogStartHandle = GLES20.glGetUniformLocation(solidProgramHandle, "uFogStart")
        solidFogEndHandle = GLES20.glGetUniformLocation(solidProgramHandle, "uFogEnd")
        solidPosHandle = GLES20.glGetAttribLocation(solidProgramHandle, "aPosition")
        solidNormalHandle = GLES20.glGetAttribLocation(solidProgramHandle, "aNormal")

        rigProgramHandle = buildProgram(RIG_VERTEX_SHADER, RIG_FRAGMENT_SHADER)
        rigMvpHandle = GLES20.glGetUniformLocation(rigProgramHandle, "uMvpMatrix")
        rigModelHandle = GLES20.glGetUniformLocation(rigProgramHandle, "uModelMatrix")
        rigLightDirHandle = GLES20.glGetUniformLocation(rigProgramHandle, "uLightDir")
        rigAmbientHandle = GLES20.glGetUniformLocation(rigProgramHandle, "uAmbientColor")
        rigSunColorHandle = GLES20.glGetUniformLocation(rigProgramHandle, "uSunColor")
        rigFogColorHandle = GLES20.glGetUniformLocation(rigProgramHandle, "uFogColor")
        rigFogStartHandle = GLES20.glGetUniformLocation(rigProgramHandle, "uFogStart")
        rigFogEndHandle = GLES20.glGetUniformLocation(rigProgramHandle, "uFogEnd")
        rigTextureHandle = GLES20.glGetUniformLocation(rigProgramHandle, "uTexture")
        rigTintHandle = GLES20.glGetUniformLocation(rigProgramHandle, "uTint")
        rigCameraPosHandle = GLES20.glGetUniformLocation(rigProgramHandle, "uCameraPos")
        rigTeamGlowHandle = GLES20.glGetUniformLocation(rigProgramHandle, "uTeamGlow")
        rigPosHandle = GLES20.glGetAttribLocation(rigProgramHandle, "aPosition")
        rigNormalHandle = GLES20.glGetAttribLocation(rigProgramHandle, "aNormal")
        rigTexCoordHandle = GLES20.glGetAttribLocation(rigProgramHandle, "aTexCoord")

        weaponProgramHandle = buildProgram(WEAPON_VERTEX_SHADER, WEAPON_FRAGMENT_SHADER)
        weaponMvpHandle = GLES20.glGetUniformLocation(weaponProgramHandle, "uMvpMatrix")
        weaponModelHandle = GLES20.glGetUniformLocation(weaponProgramHandle, "uModelMatrix")
        weaponLightDirHandle = GLES20.glGetUniformLocation(weaponProgramHandle, "uLightDir")
        weaponAmbientHandle = GLES20.glGetUniformLocation(weaponProgramHandle, "uAmbientColor")
        weaponSunColorHandle = GLES20.glGetUniformLocation(weaponProgramHandle, "uSunColor")
        weaponFogColorHandle = GLES20.glGetUniformLocation(weaponProgramHandle, "uFogColor")
        weaponFogStartHandle = GLES20.glGetUniformLocation(weaponProgramHandle, "uFogStart")
        weaponFogEndHandle = GLES20.glGetUniformLocation(weaponProgramHandle, "uFogEnd")
        weaponTintHandle = GLES20.glGetUniformLocation(weaponProgramHandle, "uTint")
        weaponPosHandle = GLES20.glGetAttribLocation(weaponProgramHandle, "aPosition")
        weaponNormalHandle = GLES20.glGetAttribLocation(weaponProgramHandle, "aNormal")
        weaponColorHandle = GLES20.glGetAttribLocation(weaponProgramHandle, "aColor")

        wireProgramHandle = buildProgram(WIRE_VERTEX_SHADER, WIRE_FRAGMENT_SHADER)
        wireMvpHandle = GLES20.glGetUniformLocation(wireProgramHandle, "uMvpMatrix")
        wireColorHandle = GLES20.glGetUniformLocation(wireProgramHandle, "uColor")
        wirePosHandle = GLES20.glGetAttribLocation(wireProgramHandle, "aPosition")

        fxProgramHandle = buildProgram(FX_VERTEX_SHADER, FX_FRAGMENT_SHADER)
        fxMvpHandle = GLES20.glGetUniformLocation(fxProgramHandle, "uMvpMatrix")
        fxColorScaleHandle = GLES20.glGetUniformLocation(fxProgramHandle, "uColorScale")
        fxPosHandle = GLES20.glGetAttribLocation(fxProgramHandle, "aPosition")
        fxColorHandle = GLES20.glGetAttribLocation(fxProgramHandle, "aColor")

        arenaRenderer.onSurfaceCreated()
        skyDomeRenderer.uploadToGpu()
        GLES20.glGenBuffers(1, vboIds, 0)
        uploadStaticVbo(vboIds[VBO_SHADOW], shadowBuffer)

        playerRig.uploadToGpu()
        playerRigRenderer.uploadToGpu()
        weaponMeshBank.uploadToGpu()
        combatEffectsPool.uploadToGpu()
        sniperScopeOverlayRenderer.uploadToGpu()
        hasGlSurface = true
        uploadCachedSkinTextures()

        localAnimator.reset()
        for (i in 0 until SettingsPrefs.MAX_PRACTICE_BOTS) {
            offlineAnimators[i].reset()
        }
        for (i in 0 until remoteAnimators.size) {
            remoteAnimators[i].reset()
            remotePrevFired[i] = false
            if (i < remotePlatingProgress.size) remotePlatingProgress[i] = 0f
        }
        damageFxState.reset()
        deathSpectatorState.reset()
        specCamInitialized = false
        specLastTargetId = -1
        for (i in 0 until deathMeshHideUntilMs.size) {
            deathMeshHideUntilMs[i] = 0L
        }
        lastFrameNanos = 0L
    }

    private fun uploadCachedSkinTextures() {
        for (i in 0 until builtInSkinTexIds.size) {
            builtInSkinTexIds[i] = SkinRepository.loadBuiltInSkinTextureWithPalette(
                skinId = i,
                useLinearFiltering = useLinearSkinFilter,
                outPaletteRgb48 = builtInSkinPalettes[i]
            )
        }
        hasLocalCustomPalette = false
        localCustomSkinTexId = if (localCustomSkinPath.isNotEmpty()) {
            val tex = SkinRepository.loadSkinTextureWithPalette(
                customSkinPath = localCustomSkinPath,
                fallbackSkinId = localSkinId,
                useLinearFiltering = useLinearSkinFilter,
                outPaletteRgb48 = localCustomSkinPalette
            )
            hasLocalCustomPalette = true
            SkinRepository.computeRegionSummaryRgb(localCustomSkinPalette, localCustomSummaryScratch)
            networkManager.setLocalCustomSkinSummaryRgb(
                localCustomSummaryScratch[0],
                localCustomSummaryScratch[1],
                localCustomSummaryScratch[2],
                localCustomSummaryScratch[3]
            )
            tex
        } else {
            0
        }
        val count = networkManager.getCachedRemoteSkinCount()
            .coerceIn(0, remoteCustomSkinTexIds.size)
        remoteCustomSkinCount = count
        for (i in 0 until remoteCustomSkinTexIds.size) {
            remoteCustomSkinTexIds[i] = 0
            remoteCustomSkinHasPalette[i] = false
        }
        for (i in 0 until count) {
            val pendingBmp = networkManager.consumePendingRemoteSkinBitmap(i)
            val path = networkManager.getCachedRemoteSkinPath(i)
            if (pendingBmp != null) {
                if (localCustomSkinTexId > 0 && path.isNotEmpty() && path == localCustomSkinPath) {
                    pendingBmp.recycle()
                    remoteCustomSkinTexIds[i] = localCustomSkinTexId
                    if (hasLocalCustomPalette) {
                        System.arraycopy(
                            localCustomSkinPalette, 0,
                            remoteCustomSkinPalettes[i], 0,
                            SkinRepository.REGION_PALETTE_FLOATS
                        )
                        remoteCustomSkinHasPalette[i] = true
                    }
                } else {
                    remoteCustomSkinTexIds[i] = SkinRepository.uploadPredecodedBitmapToGlWithPalette(
                        bitmap = pendingBmp,
                        useLinearFiltering = useLinearSkinFilter,
                        outPaletteRgb48 = remoteCustomSkinPalettes[i]
                    )
                    remoteCustomSkinHasPalette[i] = remoteCustomSkinTexIds[i] > 0
                }
            } else if (path.isNotEmpty()) {
                if (localCustomSkinTexId > 0 && path == localCustomSkinPath) {
                    remoteCustomSkinTexIds[i] = localCustomSkinTexId
                    if (hasLocalCustomPalette) {
                        System.arraycopy(
                            localCustomSkinPalette, 0,
                            remoteCustomSkinPalettes[i], 0,
                            SkinRepository.REGION_PALETTE_FLOATS
                        )
                        remoteCustomSkinHasPalette[i] = true
                    }
                } else {
                    remoteCustomSkinTexIds[i] = SkinRepository.loadSkinTextureWithPalette(
                        customSkinPath = path,
                        fallbackSkinId = 0,
                        useLinearFiltering = useLinearSkinFilter,
                        outPaletteRgb48 = remoteCustomSkinPalettes[i]
                    )
                    remoteCustomSkinHasPalette[i] = remoteCustomSkinTexIds[i] > 0
                }
            }
        }
        lastUploadedRemoteSkinVersion = networkManager.getCachedRemoteSkinVersion()
    }

    fun hasPendingRemoteSkinUpload(): Boolean {
        return hasGlSurface && networkManager.getCachedRemoteSkinVersion() != lastUploadedRemoteSkinVersion
    }

    private fun uploadPendingRemoteSkinsOnGlThread() {
        if (!hasGlSurface) return
        val version = networkManager.getCachedRemoteSkinVersion()
        val count = networkManager.getCachedRemoteSkinCount()
            .coerceIn(0, remoteCustomSkinTexIds.size)
        remoteCustomSkinCount = count
        for (i in 0 until count) {
            val pendingBmp = networkManager.consumePendingRemoteSkinBitmap(i) ?: continue
            val path = networkManager.getCachedRemoteSkinPath(i)
            if (localCustomSkinTexId > 0 && path.isNotEmpty() && path == localCustomSkinPath) {
                pendingBmp.recycle()
                remoteCustomSkinTexIds[i] = localCustomSkinTexId
                if (hasLocalCustomPalette) {
                    System.arraycopy(
                        localCustomSkinPalette, 0,
                        remoteCustomSkinPalettes[i], 0,
                        SkinRepository.REGION_PALETTE_FLOATS
                    )
                    remoteCustomSkinHasPalette[i] = true
                }
            } else {
                val prevTex = remoteCustomSkinTexIds[i]
                if (prevTex > 0 && prevTex != localCustomSkinTexId) {
                    texDeleteScratch[0] = prevTex
                    GLES20.glDeleteTextures(1, texDeleteScratch, 0)
                }
                remoteCustomSkinTexIds[i] = SkinRepository.uploadPredecodedBitmapToGlWithPalette(
                    bitmap = pendingBmp,
                    useLinearFiltering = useLinearSkinFilter,
                    outPaletteRgb48 = remoteCustomSkinPalettes[i]
                )
                remoteCustomSkinHasPalette[i] = remoteCustomSkinTexIds[i] > 0
            }
        }
        lastUploadedRemoteSkinVersion = version
    }

    private fun resolveSkinTextureHandle(rawSkinId: Int, customSlot: Int): Int {
        if (customSlot in 0 until remoteCustomSkinCount) {
            val customTex = remoteCustomSkinTexIds[customSlot]
            if (customTex > 0) return customTex
        }
        val safeIdx = if (rawSkinId in 0 until builtInSkinTexIds.size) rawSkinId else 0
        val texId = builtInSkinTexIds[safeIdx]
        return if (texId > 0) texId else builtInSkinTexIds[0]
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        val safeWidth = if (width > 0) width else 1
        val safeHeight = if (height > 0) height else 1
        GLES20.glViewport(0, 0, safeWidth, safeHeight)

        val ratio = safeWidth.toFloat() / safeHeight.toFloat()
        aspectRatio = ratio
        lastAppliedFov = movementController.currentFovDeg
        cameraFarPlane = ArenaMapData.specFor(activeMapId).farPlane
        CombatSystem.updateMaxRenderHitDistance(cameraFarPlane)
        Matrix.perspectiveM(projectionMatrix, 0, lastAppliedFov, ratio, 0.12f, cameraFarPlane)
        Matrix.perspectiveM(vmProjectionMatrix, 0, lastAppliedFov, ratio, 0.02f, 10f)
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
        for (i in 0 until remoteCustomSkinCount) {
            val remoteTex = remoteCustomSkinTexIds[i]
            if (remoteTex > 0 && remoteTex != customTex) {
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, remoteTex)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, mode)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, mode)
            }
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
        if (fpsWindowStartNanos == 0L) {
            fpsWindowStartNanos = nowNanos
            fpsWindowFrames = 0
        } else {
            fpsWindowFrames++
            val fpsElapsedNanos = nowNanos - fpsWindowStartNanos
            if (fpsElapsedNanos >= FPS_SAMPLE_WINDOW_NANOS) {
                hudMeasuredFps = ((fpsWindowFrames.toLong() * 1_000_000_000L) / fpsElapsedNanos).toInt().coerceIn(0, 120)
                fpsWindowStartNanos = nowNanos
                fpsWindowFrames = 0
            }
        }

        if (fireCooldown > 0f) fireCooldown -= deltaTime
        if (localMuzzleFlash > 0f) {
            localMuzzleFlash -= deltaTime
            if (localMuzzleFlash < 0f) localMuzzleFlash = 0f
        }
        for (i in 0 until SettingsPrefs.MAX_PRACTICE_BOTS) {
            if (offlineBotMuzzleFlashes[i] > 0f) {
                offlineBotMuzzleFlashes[i] -= deltaTime
                if (offlineBotMuzzleFlashes[i] < 0f) offlineBotMuzzleFlashes[i] = 0f
            }
        }
        shieldPulsePhase += deltaTime * 9.0f
        if (shieldPulsePhase > TWO_PI) shieldPulsePhase -= TWO_PI
        val shieldPulse = 0.5f + 0.5f * sin(shieldPulsePhase.toDouble()).toFloat()
        val netMap = networkManager.mapId
        if (netMap != activeMapId) {
            activeMapId = netMap
            arenaRenderer.setMapId(netMap)
            ArenaCollider.setActiveMap(netMap)
            cameraFarPlane = ArenaMapData.specFor(netMap).farPlane
            CombatSystem.updateMaxRenderHitDistance(cameraFarPlane)
            Matrix.perspectiveM(projectionMatrix, 0, lastAppliedFov, aspectRatio, 0.12f, cameraFarPlane)
        }
        val fxLevel = effectsLevel
        val fxMasterOn = fxLevel != SettingsPrefs.EFFECTS_OFF
        val fxReduced = fxLevel == SettingsPrefs.EFFECTS_LOW
        val allowMuzzleFlash = fxMasterOn && fxMuzzleFlashEnabled
        val allowShells = fxMasterOn && fxShellsEnabled
        val allowImpactsTracers = fxMasterOn && fxImpactsTracersEnabled

        if (!isPaused) {
            combatEffectsPool.step(deltaTime, activeMapId, stepCombatFx = fxMasterOn)
        }

        val nowMs = System.currentTimeMillis()
        val nowElapsedMs = SystemClock.elapsedRealtime()
        val localId = networkManager.localPlayerId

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
            isAdsActive = false
            adsBlend = 0f
            localWantPlating = false
            plateCamDipY = 0f
            plateCamRollDeg = 0f
            plateCamPitchDeg = 0f
            networkManager.setLocalPlatingDesired(false)
            movementController.reset()
            slotAmmo[0] = slotMaxAmmo[0]
            slotAmmo[1] = slotMaxAmmo[1]
            slotAmmo[2] = slotMaxAmmo[2]
            cancelReload()
            skillRuntime.resetTimers(slotWeaponDefs[activeSlot.coerceIn(0, 2)])
            skillPrevLocalHp = PlayerState.MAX_HP
            skillPrevLocalArmor = 0
            skillTrackedVitalInit = false
            skillPrevLocalKills = networkManager.localKills
            skillTrackedKillsInit = true
            skillAdsHoldSec = 0f
            skillRespawnGraceSec = 0.6f
            lastObservedHitSeqForSkill = networkManager.hitEventSeq
            sfxTrackedArmorInit = false
            sfxPrevLocalArmor = 0
            sfxPrevLocalPlating = false
            sfxPrevHitSeq = networkManager.hitEventSeq
            sfxPrevLocalKills = networkManager.localKills
            sfxTrackedKillsInit = true
            sfxPrevReviveActive = false
            sfxPrevBeingRevived = false
            sfxPrevRevivePct = 0
            sfxLastRevivePulsePct = 0
            sfxPrevLocalLife = PlayerLifeState.ALIVE.code
            sfxPrevSkillState = skillRuntime.skillState
            sfxFootstepDistAccum = 0f
            syncHudSkillSnapshot()
            applyActiveWeaponStats()
            localAnimator.reset()
            damageFxState.resetLocalEffects()
            deathSpectatorState.resetLocalDeathAndSpectator()
            specCamInitialized = false
            specLastTargetId = -1
            val localPid = if (localId in 0 until deathMeshHideUntilMs.size) localId else 0
            deathMeshHideUntilMs[localPid] = 0L
            damageFxState.clearThirdPersonPlayer(localPid)
            combatEffectsPool.clear(clearDeathCubes = false)
            projectilePool.clear()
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

        val audioBlocked = isPaused || audioFocusLost
        val localLife = networkManager.localLifeState
        val isLocalDead = networkManager.localHp <= 0 || localLife == PlayerLifeState.ELIMINATED.code
        val localStandingAlive = networkManager.localHp > 0 && localLife == PlayerLifeState.ALIVE.code
        val localAlive = !matchLocked && localStandingAlive
        val localPrepAlive = isPrepPhase && localStandingAlive
        val localKnocked = !matchLocked && networkManager.localHp > 0 && localLife == PlayerLifeState.KNOCKED.code
        val localCanMove = localAlive || localKnocked || localPrepAlive
        val canControlGear = localAlive || localPrepAlive

        // Entradas multitáctiles (cero allocations)
        val wantFire = hudOverlay.consumeInputs(inputScratch)
        val actionFlags = hudOverlay.consumeActionFlags()
        val wantJump = canControlGear && (actionFlags and HudOverlayView.FLAG_JUMP) != 0
        val crouchHeld = canControlGear && (actionFlags and HudOverlayView.FLAG_CROUCH) != 0
        val wantReload = canControlGear && (actionFlags and HudOverlayView.FLAG_RELOAD) != 0
        val wantSwap = canControlGear && (actionFlags and HudOverlayView.FLAG_SWAP_WEAPON) != 0
        val wantPlateToggle = canControlGear && (actionFlags and HudOverlayView.FLAG_ARMOR_PLATE) != 0
        if (!isLocalDead && (actionFlags and HudOverlayView.FLAG_CAMERA_TOGGLE) != 0) {
            thirdPersonView = !thirdPersonView
        }

        if (swapAnimTimer > 0f) {
            swapAnimTimer -= deltaTime
            if (swapAnimTimer < 0f) swapAnimTimer = 0f
        }

        // Cambio cíclico entre las 3 casillas del loadout (0 -> 1 -> 2 -> 0)
        if (wantSwap) {
            cancelReload()
            localWantPlating = false
            fistsSwingPending = false
            fistsSwingHitResolved = false
            activeSlot = (activeSlot + 1) % 3
            fireCooldown = 0.20f
            swapAnimTimer = 0.22f
            applyActiveWeaponStats()
            networkManager.updateLocalWeaponSlot(activeSlot, slotCatalogIndices[activeSlot])
            if (!audioBlocked) {
                SoundManager.playWeaponSwap()
            }
        }

        if (!isPaused) {
            if (skillRuntime.step(deltaTime, slotWeaponDefs[activeSlot.coerceIn(0, 2)])) {
                applyActiveSkillMultipliersToStats()
            }
            val curSkillState = skillRuntime.skillState
            if (sfxPrevSkillState == SkillRuntime.STATE_COOLDOWN &&
                curSkillState == SkillRuntime.STATE_READY &&
                localStandingAlive &&
                !audioBlocked
            ) {
                SoundManager.playSkillReady()
            }
            sfxPrevSkillState = curSkillState
            syncHudSkillSnapshot()
        }

        val activeCatalogIndex = slotCatalogIndices[activeSlot.coerceIn(0, 2)]
        val activeLocalWeaponSpec = WeaponVisualRegistry.resolveForIndex(activeCatalogIndex)
        val canFireActiveWhilePlating = WeaponCatalog.canFireWhilePlating(activeCatalogIndex)
        val canReloadActiveWhilePlating = WeaponCatalog.canReloadWhilePlating(activeCatalogIndex)
        val canFireActiveWhileReviving = WeaponCatalog.canFireWhileReviving(activeCatalogIndex)

        val localCanRevive = curPhase == MatchState.PHASE_ACTIVE &&
            !isPaused && localAlive &&
            networkManager.gameMode.isRoundBased &&
            networkManager.canReviveTeammate
        val localReviveHeld = localCanRevive && hudOverlay.isReviveHeld()
        networkManager.setLocalReviveHeld(localReviveHeld)
        val localRevivingActive = localCanRevive && (networkManager.localIsReviving || localReviveHeld)
        val localBeingRevived = localKnocked && networkManager.localBeingRevived
        val localReviveProgress = if (localRevivingActive || localBeingRevived) {
            (networkManager.localRevivePct.coerceIn(0, 100) * 0.01f)
        } else {
            0f
        }

        // Sistema de placas de blindaje (1 mano con cualquier arma; deshabilitado cuando el botón actúa como REANIMAR)
        if (wantPlateToggle && !localCanRevive && !localRevivingActive && !isPaused && canControlGear && (!matchLocked || isPrepPhase)) {
            if (networkManager.localArmor < PlayerState.MAX_ARMOR) {
                localWantPlating = !localWantPlating
                if (localWantPlating && isReloading && !canReloadActiveWhilePlating) {
                    cancelReload()
                }
            } else {
                localWantPlating = false
            }
        }
        if (!canControlGear || isPaused || (matchLocked && !isPrepPhase) ||
            networkManager.localArmor >= PlayerState.MAX_ARMOR || wantSwap || localReviveHeld || localRevivingActive
        ) {
            localWantPlating = false
        }
        networkManager.setLocalPlatingDesired(localWantPlating)
        networkManager.stepClientPlatingTimer(deltaTime)
        val localPlatingActive = networkManager.localIsPlating &&
            networkManager.localArmor < PlayerState.MAX_ARMOR &&
            canControlGear && !isPaused && !localRevivingActive
        localWantPlating = localPlatingActive
        val localHeavyBlocked = (localPlatingActive && !canFireActiveWhilePlating) ||
            (localRevivingActive && !canFireActiveWhileReviving)

        // Recarga centralizada con fuente única de verdad (SystemClock.elapsedRealtime())
        // Regla: bloqueada para todas las categorías mientras isPlating == true EXCEPTO PISTOLAS.
        val canReloadState = !isPaused &&
            curPhase == MatchState.PHASE_ACTIVE &&
            localLife == PlayerLifeState.ALIVE.code &&
            networkManager.localHp > 0
        synchronized(reloadLock) {
            if (isReloading) {
                if (!canReloadState ||
                    reloadSlot != activeSlot ||
                    reloadDurationMs <= 0L ||
                    (localPlatingActive && !canReloadActiveWhilePlating)
                ) {
                    cancelReloadLocked()
                } else if ((nowElapsedMs - reloadStartMs) >= reloadDurationMs) {
                    slotAmmo[reloadSlot] = slotMaxAmmo[reloadSlot]
                    cancelReloadLocked()
                    if (!audioBlocked) {
                        if (!audioBlocked) {
                        SoundManager.playReloadFinish()
                    }
                    }
                }
            }
            if (wantReload && !wantSwap && canReloadState && !isReloading) {
                if (!localPlatingActive || canReloadActiveWhilePlating) {
                    startReloadLocked(activeSlot, nowElapsedMs)
                } else {
                    hudReloadBlockedSeq++
                }
            }
        }

        val allowAdsWhileReviving = !localRevivingActive || canFireActiveWhileReviving
        val wantAds = canControlGear && !localPlatingActive && allowAdsWhileReviving && (actionFlags and HudOverlayView.FLAG_ADS) != 0

        // ADS condicional estilo CODM desde 3P:
        // - Armas estándar y francotiradores entran a 1P ADS (mira de hierro o retícula sniper) y vuelven a 3P al soltar.
        // - Cuerpo a cuerpo (puños / cuchillos) y colocación de placas permanecen sin activar mira ni zoom.
        val allowAdsForGear = !(thirdPersonView && weaponIsMelee) && !localPlatingActive && allowAdsWhileReviving
        isAdsActive = wantAds && allowAdsForGear
        val targetAdsBlend = if (isAdsActive) 1f else 0f
        adsBlend += (targetAdsBlend - adsBlend) * (deltaTime * 14f).coerceIn(0f, 1f)
        if (!allowAdsForGear && adsBlend < 0.01f) {
            adsBlend = 0f
        }
        val renderThirdPerson = thirdPersonView && !(isAdsActive && !weaponIsMelee)

        hudAmmoCurrent = slotAmmo[activeSlot]
        hudIsReloading = isReloading && reloadSlot == activeSlot

        val moveX = if (localCanMove) inputScratch[0] else 0f
        val moveY = if (localCanMove) inputScratch[1] else 0f
        if (isLocalDead) {
            if (deathSpectatorState.spectatorActive && deathSpectatorState.spectatorFreeCam) {
                deathSpectatorState.addFreeCamLook(inputScratch[2], inputScratch[3])
            }
        } else if (!matchLocked || isPrepPhase) {
            cameraYaw += inputScratch[2]
            cameraPitch -= inputScratch[3]
            if (cameraPitch > MAX_PITCH_RAD) cameraPitch = MAX_PITCH_RAD
            if (cameraPitch < MIN_PITCH_RAD) cameraPitch = MIN_PITCH_RAD
        }

        val baseSinYaw = sin(cameraYaw.toDouble()).toFloat()
        val baseCosYaw = cos(cameraYaw.toDouble()).toFloat()
        val baseCosPitch = cos(cameraPitch.toDouble()).toFloat()
        lookDirX = baseSinYaw * baseCosPitch
        lookDirY = sin(cameraPitch.toDouble()).toFloat()
        lookDirZ = -baseCosYaw * baseCosPitch

        // Movimiento contextual y colisión 3D contra cobertura/muros de la arena (STAND / CROUCH / SLIDE / KNOCKED)
        var localSpeed = 0f
        if (localCanMove) {
            val prevY = playerY
            val mobilityBoostActive = skillRuntime.isSkillActive && (
                skillRuntime.moveSpeedMult > 1.01f ||
                    skillRuntime.sprintSpeedMult > 1.01f ||
                    skillRuntime.slideSpeedMult > 1.01f
                )
            movementController.step(
                moveX = moveX,
                moveY = moveY,
                sinYaw = baseSinYaw,
                cosYaw = baseCosYaw,
                grounded = isGrounded,
                crouchHeld = crouchHeld,
                adsActive = isAdsActive,
                wantJump = wantJump,
                dt = deltaTime,
                isKnocked = localKnocked,
                adsFovDeg = weaponAdsFovDeg,
                isThirdPerson = renderThirdPerson,
                mobilityBoostActive = mobilityBoostActive,
                isReviving = localRevivingActive
            )
            localPosture = movementController.posture
            localSpeed = movementController.horizSpeed

            val prevX = playerX
            val prevZ = playerZ
            playerX += movementController.outVelX * deltaTime
            playerZ += movementController.outVelZ * deltaTime
            val wantDx = playerX - prevX
            val wantDz = playerZ - prevZ

            if (wantJump && isGrounded && !localRevivingActive) {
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
                playerHeight = PlayerState.hitboxHeightForPosture(localPosture, movementController.slideProgress),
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

            movementController.notifyCollisionResult(
                wantDx = wantDx,
                wantDz = wantDz,
                actualDx = playerX - prevX,
                actualDz = playerZ - prevZ,
                dt = deltaTime
            )
            localPosture = movementController.posture
            if (!audioBlocked && localStandingAlive && isGrounded &&
                localPosture != PlayerState.POSTURE_SLIDE &&
                localSpeed > 0.65f
            ) {
                sfxFootstepDistAccum += localSpeed * deltaTime
                val strideM = when {
                    localPosture == PlayerState.POSTURE_CROUCH -> 1.35f
                    movementController.isSprinting -> 2.15f
                    else -> 1.80f
                }
                if (sfxFootstepDistAccum >= strideM) {
                    sfxFootstepDistAccum -= strideM
                    SoundManager.playLocalFootstep(
                        isSprinting = movementController.isSprinting,
                        isCrouching = localPosture == PlayerState.POSTURE_CROUCH
                    )
                }
            } else if (localSpeed <= 0.3f || !isGrounded) {
                sfxFootstepDistAccum = 0f
            }

            val earlyEffYaw = cameraYaw + recoilYaw
            val earlyEffPitch = (cameraPitch + recoilPitch).coerceIn(MIN_PITCH_RAD, MAX_PITCH_RAD)
            networkManager.syncAuthoritativeLocalTransform(
                playerX,
                playerY,
                playerZ,
                earlyEffYaw,
                earlyEffPitch,
                localPosture
            )

            if (playerY <= supportY + 0.001f && playerVelY <= 0f) {
                val impactSpeed = if (!isGrounded) -playerVelY else 0f
                playerY = supportY
                playerVelY = 0f
                isGrounded = true
                if (impactSpeed > 0f) {
                    networkManager.syncAuthoritativeLocalTransform(
                        playerX,
                        playerY,
                        playerZ,
                        earlyEffYaw,
                        earlyEffPitch,
                        localPosture
                    )
                }
                if (impactSpeed > 11.5f && localAlive && !matchLocked && !isPaused) {
                    val fallDmg = (((impactSpeed - 11.5f) * 7.5f).toInt()).coerceIn(6, 75)
                    networkManager.applyLocalFallDamage(fallDmg, impactSpeed)
                } else if (impactSpeed > 4.2f) {
                    damageFxState.triggerSoftLandingDip(impactSpeed)
                }
            } else if (playerY > supportY + 0.02f) {
                isGrounded = false
            }
        } else {
            movementController.cancelSlide(toCrouch = false)
            movementController.stepFovOnly(renderThirdPerson, deltaTime)
            localPosture = if (localLife == PlayerLifeState.KNOCKED.code) {
                PlayerState.POSTURE_KNOCKED
            } else {
                PlayerState.POSTURE_STAND
            }
        }

        // Actualizar FOV (1P / 3P / dinámico / ADS) reusando primitivos sin asignaciones
        targetFov = movementController.targetFovDeg
        currentFov = movementController.currentFovDeg
        if (abs(currentFov - lastAppliedFov) > 0.04f) {
            lastAppliedFov = currentFov
            Matrix.perspectiveM(projectionMatrix, 0, currentFov, aspectRatio, 0.12f, cameraFarPlane)
            Matrix.perspectiveM(vmProjectionMatrix, 0, currentFov, aspectRatio, 0.02f, 10f)
        }

        val localIsFists = activeLocalWeaponSpec.meshId == WeaponVisualRegistry.MESH_FISTS
        val localIsFirearm = !weaponIsMelee && WeaponVisualRegistry.isFirearmMesh(activeLocalWeaponSpec.meshId)

        // Actualizar dirección efectiva de mira separando ángulo base (input) + acumulador de recoil
        val effYaw = cameraYaw + recoilYaw
        var effPitch = cameraPitch + recoilPitch
        if (effPitch > MAX_PITCH_RAD) effPitch = MAX_PITCH_RAD
        if (effPitch < MIN_PITCH_RAD) effPitch = MIN_PITCH_RAD
        val sinYaw = sin(effYaw.toDouble()).toFloat()
        val cosYaw = cos(effYaw.toDouble()).toFloat()
        val cosPitch = cos(effPitch.toDouble()).toFloat()
        val sinPitch = sin(effPitch.toDouble()).toFloat()
        lookDirX = sinYaw * cosPitch
        lookDirY = sinPitch
        lookDirZ = -cosYaw * cosPitch

        val revivedEyeLift = if (localBeingRevived) {
            val rp = localReviveProgress
            (rp * rp * (3f - 2f * rp)) * 0.26f
        } else {
            0f
        }
        val eyeY = playerY + PlayerState.EYE_HEIGHT + movementController.currentEyeOffset + revivedEyeLift
        // Precalcular cámara 3P semi-lateral (estilo CODM) antes del disparo para convergencia exacta sin lag
        if (renderThirdPerson) {
            updateThirdPersonCameraPosition(eyeY, sinYaw, cosYaw)
        }

        // Actualizar dispersión dinámica actual (primitivos, sin allocations)
        currentSpreadDeg = if (localIsFirearm) {
            computeCurrentSpreadDeg(activeRecoilProfile, localSpeed, localPlatingActive)
        } else {
            0f
        }

        if (isOffline) {
            val activeBotCount = practiceBotCount
            syncOfflineBotDifficulty(activeBotCount)
            updateOfflineTargets(activeBotCount, deltaTime, nowMs, combatActive = !matchLocked)
            for (bIdx in 0 until activeBotCount) {
                val bot = offlineTargets[bIdx]
                if (!bot.active || bot.hp <= 0 ||
                    bot.lifeState == PlayerLifeState.ELIMINATED.code ||
                    isDeathMeshHidden(bot.id, nowMs)
                ) {
                    offlinePlatingProgress[bIdx] = 0f
                    continue
                }
                val ai = practiceBotAis[bIdx]
                if (!audioBlocked && ai.footstepThisTick) {
                    SoundManager.playRemoteFootstep(
                        dx = bot.x - playerX,
                        dz = bot.z - playerZ,
                        listenerSinYaw = sinYaw,
                        listenerCosYaw = cosYaw
                    )
                }
                val anim = offlineAnimators[bIdx]
                val botSpec = WeaponVisualRegistry.resolveForIndex(bot.weaponIndex)
                val botAiming = ((ai.state == PracticeBotAi.STATE_ENGAGE && ai.isBotAdsNow) || bot.fired) &&
                    !bot.isPlating &&
                    bot.lifeState == PlayerLifeState.ALIVE.code
                val botReloading = ai.isReloading &&
                    bot.lifeState == PlayerLifeState.ALIVE.code
                val botReloadProgress = if (botReloading) ai.reloadProgress else 0f
                if (bot.isPlating && bot.lifeState == PlayerLifeState.ALIVE.code) {
                    var prog = offlinePlatingProgress[bIdx] + deltaTime / (PlayerState.PLATE_DURATION_MS.toFloat() * 0.001f)
                    if (prog >= 1f) prog -= 1f
                    offlinePlatingProgress[bIdx] = prog
                } else {
                    offlinePlatingProgress[bIdx] = 0f
                }
                anim.updateFromWorldPos(
                    bot.x, bot.y, bot.z,
                    crouching = bot.posture == PlayerState.POSTURE_CROUCH,
                    firing = bot.fired && bot.lifeState == PlayerLifeState.ALIVE.code,
                    dt = deltaTime,
                    posture = bot.posture,
                    fistsActive = botSpec.meshId == WeaponVisualRegistry.MESH_FISTS,
                    thirdPersonGrip = botSpec.thirdPersonGrip,
                    plating = bot.isPlating,
                    aiming = botAiming,
                    adsBlendInput = if (botAiming) 1.0f else 0f,
                    stanceClass = PlayerAnimator.resolveThirdPersonStance(botSpec.meshId),
                    slideProgress = if (bot.posture == PlayerState.POSTURE_SLIDE) bot.slideProgress else 0f,
                    reloading = botReloading,
                    reloadProgress = botReloadProgress,
                    platingProgress = offlinePlatingProgress[bIdx],
                    reviving = bot.isReviving && bot.lifeState == PlayerLifeState.ALIVE.code,
                    revivingProgress = (bot.revivePct.coerceIn(0, 100) * 0.01f),
                    beingRevived = bot.isBeingRevived && bot.lifeState == PlayerLifeState.KNOCKED.code
                )
                anim.computeMatrices(
                    bot.x, bot.y, bot.z,
                    bot.yaw, bot.pitch,
                    ArmModel.CLASSIC,
                    botSpec.thirdPersonForegripY,
                    botSpec.thirdPersonForegripZ
                )
            }
        } else if (netActive) {
            networkManager.sampleInterpolatedPlayers(renderPlayers, nowMs)
            for (i in 0 until PlayerState.MAX_PLAYERS) {
                val p = renderPlayers[i]
                if (p.id in 0 until deathMeshHideUntilMs.size && p.active && p.hp > 0 &&
                    p.lifeState != PlayerLifeState.ELIMINATED.code &&
                    (p.shieldActive || (p.hp >= PlayerState.MAX_HP && curPhase == MatchState.PHASE_ROUND_PREP))
                ) {
                    deathMeshHideUntilMs[p.id] = 0L
                }
                if (!p.active || p.id == localId || p.hp <= 0 ||
                    p.lifeState == PlayerLifeState.ELIMINATED.code ||
                    isDeathMeshHidden(p.id, nowMs)
                ) {
                    sfxPrevRemoteFired[i] = false
                    sfxPrevRemotePosInit[i] = false
                    sfxRemoteFootstepAccum[i] = 0f
                    continue
                }
                val anim = remoteAnimators[i]
                val remoteArmModel = ArmModel.fromCode(p.armModel)
                val remoteWeaponIdx = networkManager.getPlayerWeaponIndex(p.id)
                val remoteSpec = WeaponVisualRegistry.resolveForIndex(remoteWeaponIdx)
                val remoteFiring = p.fired && p.lifeState == PlayerLifeState.ALIVE.code
                if (!audioBlocked) {
                    if (remoteFiring && !sfxPrevRemoteFired[i]) {
                        val weapons = WeaponCatalog.ALL_WEAPONS
                        val wDef = if (remoteWeaponIdx in weapons.indices) weapons[remoteWeaponIdx] else null
                        SoundManager.playRemoteWeaponShot(
                            weaponDef = wDef,
                            dx = p.x - playerX,
                            dz = p.z - playerZ,
                            listenerSinYaw = sinYaw,
                            listenerCosYaw = cosYaw
                        )
                    }
                    if (sfxPrevRemotePosInit[i] &&
                        p.lifeState == PlayerLifeState.ALIVE.code &&
                        p.posture != PlayerState.POSTURE_SLIDE
                    ) {
                        val rdx = p.x - sfxPrevRemoteX[i]
                        val rdz = p.z - sfxPrevRemoteZ[i]
                        val rDistSq = rdx * rdx + rdz * rdz
                        if (rDistSq > 1e-5f && rDistSq < 16f) {
                            sfxRemoteFootstepAccum[i] += sqrt(rDistSq)
                            if (sfxRemoteFootstepAccum[i] >= 1.95f) {
                                sfxRemoteFootstepAccum[i] -= 1.95f
                                SoundManager.playRemoteFootstep(
                                    dx = p.x - playerX,
                                    dz = p.z - playerZ,
                                    listenerSinYaw = sinYaw,
                                    listenerCosYaw = cosYaw
                                )
                            }
                        }
                    }
                    sfxPrevRemoteX[i] = p.x
                    sfxPrevRemoteZ[i] = p.z
                    sfxPrevRemotePosInit[i] = true
                }
                sfxPrevRemoteFired[i] = remoteFiring
                val remoteAiming = p.isAiming && p.lifeState == PlayerLifeState.ALIVE.code && !p.isPlating
                val remoteAdsBlend = if (remoteAiming) {
                    if (p.adsFactor > 0f) p.adsFactor else 1f
                } else {
                    0f
                }
                if (p.isPlating && p.lifeState == PlayerLifeState.ALIVE.code) {
                    remotePlatingProgress[i] += deltaTime / (PlayerState.PLATE_DURATION_MS.toFloat() * 0.001f)
                    if (remotePlatingProgress[i] >= 1f) remotePlatingProgress[i] -= 1f
                } else {
                    remotePlatingProgress[i] = 0f
                }
                anim.updateFromWorldPos(
                    p.x, p.y, p.z,
                    crouching = p.posture == PlayerState.POSTURE_CROUCH,
                    firing = remoteFiring,
                    dt = deltaTime,
                    posture = p.posture,
                    fistsActive = remoteSpec.meshId == WeaponVisualRegistry.MESH_FISTS,
                    thirdPersonGrip = remoteSpec.thirdPersonGrip,
                    plating = p.isPlating,
                    aiming = remoteAiming,
                    adsBlendInput = remoteAdsBlend,
                    stanceClass = PlayerAnimator.resolveThirdPersonStance(remoteSpec.meshId),
                    slideProgress = if (p.posture == PlayerState.POSTURE_SLIDE) p.slideProgress else 0f,
                    reloading = p.isReloading && p.lifeState == PlayerLifeState.ALIVE.code,
                    reloadProgress = if (p.isReloading) p.reloadProgress else 0f,
                    platingProgress = remotePlatingProgress[i],
                    reviving = p.isReviving && p.lifeState == PlayerLifeState.ALIVE.code,
                    revivingProgress = (p.revivePct.coerceIn(0, 100) * 0.01f),
                    beingRevived = p.isBeingRevived && p.lifeState == PlayerLifeState.KNOCKED.code
                )
                anim.computeMatrices(
                    p.x, p.y, p.z,
                    p.yaw, p.pitch,
                    remoteArmModel,
                    remoteSpec.thirdPersonForegripY,
                    remoteSpec.thirdPersonForegripZ
                )
            }
        } else {
            for (i in 0 until PlayerState.MAX_PLAYERS) {
                renderPlayers[i].active = false
            }
        }

        // Disparo / ataque cuerpo a cuerpo: primero resuelve disparo y actualiza animador local para que
        // `localAnimator.weaponMatrix` tenga exactamente el encare 3P final antes de leer el anchor de boca.
        var didShootThisFrame = false
        var localShotFiredNow = false
        if (!isPaused && localAlive && wantFire && !localHeavyBlocked && fireCooldown <= 0f && !isReloading) {
            if (!weaponIsMelee && slotAmmo[activeSlot] <= 0) {
                synchronized(reloadLock) {
                    if (canReloadState && (!localPlatingActive || canReloadActiveWhilePlating)) {
                        startReloadLocked(activeSlot, nowElapsedMs)
                    }
                }
                hudIsReloading = isReloading && reloadSlot == activeSlot
            } else {
                val localHasMuzzleFlash = allowMuzzleFlash &&
                    !weaponIsMelee &&
                    WeaponVisualRegistry.hasMuzzleFlashMesh(activeLocalWeaponSpec.meshId)
                if (!weaponIsMelee && WeaponVisualRegistry.isFirearmMesh(activeLocalWeaponSpec.meshId)) {
                    slotAmmo[activeSlot]--
                    hudAmmoCurrent = slotAmmo[activeSlot]
                    if (localHasMuzzleFlash) {
                        localMuzzleFlash = MUZZLE_FLASH_DURATION_SEC
                        localMuzzleFlashRollDeg = (localMuzzleFlashRollDeg + 47f) % 360f
                    } else {
                        localMuzzleFlash = 0f
                    }
                } else {
                    localMuzzleFlash = 0f
                }
                fireCooldown = weaponCooldownSec
                didShootThisFrame = true
                localShotFiredNow = true
                localAnimator.triggerShot()
                if (isOffline) {
                    networkManager.clearLocalSpawnShield()
                }
            }
        }

        // Actualizar animador local (sincronizado con effYaw/effPitch y disparo actual) antes de anclar trazadores/fogonazos
        val localReloadingNow: Boolean
        val localReloadProgressNow: Float
        synchronized(reloadLock) {
            localReloadingNow = localAlive && isReloading && reloadSlot == activeSlot && reloadDurationMs > 0L
            localReloadProgressNow = if (localReloadingNow) {
                ((nowElapsedMs - reloadStartMs).toFloat() / reloadDurationMs.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
        }
        localAnimator.update(
            horizontalSpeed = localSpeed,
            verticalVelocity = playerVelY,
            grounded = isGrounded,
            crouching = localPosture == PlayerState.POSTURE_CROUCH,
            firing = didShootThisFrame,
            dt = deltaTime,
            posture = localPosture,
            fistsActive = localIsFists,
            thirdPersonGrip = activeLocalWeaponSpec.thirdPersonGrip,
            plating = localPlatingActive,
            aiming = isAdsActive && localAlive,
            adsBlendInput = if (localAlive) adsBlend else 0f,
            stanceClass = PlayerAnimator.resolveThirdPersonStance(activeLocalWeaponSpec.meshId),
            slideProgress = if (localPosture == PlayerState.POSTURE_SLIDE) movementController.slideProgress else 0f,
            slideRollSign = movementController.slideRollSign,
            reloading = localReloadingNow,
            reloadProgress = localReloadProgressNow,
            platingProgress = if (localPlatingActive) networkManager.localPlatingProgress else -1f,
            reviving = localRevivingActive,
            revivingProgress = localReviveProgress,
            beingRevived = localBeingRevived
        )
        localAnimator.computeMatrices(
            playerX, playerY, playerZ,
            effYaw, effPitch,
            localArmModel,
            activeLocalWeaponSpec.thirdPersonForegripY,
            activeLocalWeaponSpec.thirdPersonForegripZ
        )

        if (localShotFiredNow) {
            if (!audioBlocked) {
                SoundManager.playLocalWeaponShot(slotWeaponDefs[activeSlot.coerceIn(0, 2)])
            }
            val localEjectsShells = allowShells &&
                !weaponIsMelee &&
                WeaponVisualRegistry.ejectsCasingsMesh(activeLocalWeaponSpec.meshId)
            if (localIsFists) {
                fistsSwingPending = true
                fistsSwingHitResolved = false
                fistsSwingDurationSec = if (weaponCooldownSec > 0.05f) {
                    weaponCooldownSec
                } else {
                    PlayerAnimator.FISTS_PUNCH_DURATION_SEC
                }
            } else {
                    val baseDirX: Float
                    val baseDirY: Float
                    val baseDirZ: Float
                    if (renderThirdPerson) {
                        computeThirdPersonConvergedBaseDir(eyeY, isOffline, localId)
                        baseDirX = outVec4Scratch[0]
                        baseDirY = outVec4Scratch[1]
                        baseDirZ = outVec4Scratch[2]
                    } else {
                        baseDirX = lookDirX
                        baseDirY = lookDirY
                        baseDirZ = lookDirZ
                    }
                    val pelletCount = if (localIsFirearm) weaponPelletCount else 1
                    val rightX = cosYaw
                    val rightY = 0f
                    val rightZ = sinYaw
                    val upBasisX = -sinYaw * sinPitch
                    val upBasisY = cosPitch
                    val upBasisZ = cosYaw * sinPitch

                    var muzzleX = playerX
                    var muzzleY = eyeY
                    var muzzleZ = playerZ
                    var ejectX = playerX
                    var ejectY = eyeY
                    var ejectZ = playerZ
                    if (localIsFirearm && (localEjectsShells || allowImpactsTracers || weaponProjectileSpeed > 0f)) {
                        WeaponVisualRegistry.writeEjectOffset(activeLocalWeaponSpec.meshId, ejectLocalScratch)
                        if (!renderThirdPerson) {
                            weaponViewRenderer.writeCameraShotAnchors(
                                spec = activeLocalWeaponSpec,
                                adsBlend = adsBlend,
                                ejectLocalOffset = ejectLocalScratch,
                                outMuzzleCam = camMuzzleScratch,
                                outEjectCam = camEjectScratch
                            )
                            muzzleX = playerX + rightX * camMuzzleScratch[0] + upBasisX * camMuzzleScratch[1] - lookDirX * camMuzzleScratch[2]
                            muzzleY = eyeY + rightY * camMuzzleScratch[0] + upBasisY * camMuzzleScratch[1] - lookDirY * camMuzzleScratch[2]
                            muzzleZ = playerZ + rightZ * camMuzzleScratch[0] + upBasisZ * camMuzzleScratch[1] - lookDirZ * camMuzzleScratch[2]
                            ejectX = playerX + rightX * camEjectScratch[0] + upBasisX * camEjectScratch[1] - lookDirX * camEjectScratch[2]
                            ejectY = eyeY + rightY * camEjectScratch[0] + upBasisY * camEjectScratch[1] - lookDirY * camEjectScratch[2]
                            ejectZ = playerZ + rightZ * camEjectScratch[0] + upBasisZ * camEjectScratch[1] - lookDirZ * camEjectScratch[2]
                        } else {
                            playerRigRenderer.computeThirdPersonWeaponWorldMatrix(
                                localAnimator.weaponMatrix,
                                activeLocalWeaponSpec,
                                tpWeaponScratchMatrix
                            )
                            localVec4Scratch[0] = activeLocalWeaponSpec.muzzleOffsetX
                            localVec4Scratch[1] = activeLocalWeaponSpec.muzzleOffsetY
                            localVec4Scratch[2] = activeLocalWeaponSpec.muzzleOffsetZ
                            localVec4Scratch[3] = 1f
                            Matrix.multiplyMV(outVec4Scratch, 0, tpWeaponScratchMatrix, 0, localVec4Scratch, 0)
                            muzzleX = outVec4Scratch[0]
                            muzzleY = outVec4Scratch[1]
                            muzzleZ = outVec4Scratch[2]

                            localVec4Scratch[0] = ejectLocalScratch[0]
                            localVec4Scratch[1] = ejectLocalScratch[1]
                            localVec4Scratch[2] = ejectLocalScratch[2]
                            localVec4Scratch[3] = 1f
                            Matrix.multiplyMV(outVec4Scratch, 0, tpWeaponScratchMatrix, 0, localVec4Scratch, 0)
                            ejectX = outVec4Scratch[0]
                            ejectY = outVec4Scratch[1]
                            ejectZ = outVec4Scratch[2]
                        }
                    }

                    val highPresence = WeaponVisualRegistry.isHighPresenceTracerMesh(activeLocalWeaponSpec.meshId)
                    val maxShotRange = CombatSystem.effectiveHitRange(weaponEffectiveRange, cameraFarPlane)
                    if (pelletCount > 1) {
                        var anyPelletHit = false
                        for (pIdx in 0 until pelletCount) {
                            spreadRngState = CombatSystem.writePelletDirection(
                                baseDirX = baseDirX,
                                baseDirY = baseDirY,
                                baseDirZ = baseDirZ,
                                rightX = rightX,
                                rightY = rightY,
                                rightZ = rightZ,
                                upX = upBasisX,
                                upY = upBasisY,
                                upZ = upBasisZ,
                                spreadDeg = currentSpreadDeg,
                                rngState = spreadRngState,
                                outDir = pelletDirScratch
                            )
                            val px = pelletDirScratch[0]
                            val py = pelletDirScratch[1]
                            val pz = pelletDirScratch[2]
                            val didHitPellet = resolveAttackRaycastAndHit(
                                eyeY = eyeY,
                                isOffline = isOffline,
                                netActive = netActive,
                                localId = localId,
                                nowMs = nowMs,
                                sendMissReport = false,
                                dirX = px,
                                dirY = py,
                                dirZ = pz
                            )
                            if (didHitPellet) anyPelletHit = true
                            if (allowImpactsTracers && (!fxReduced || pIdx < 3)) {
                                val impactDist = if (didHitPellet) raycastHit.distance else lastWorldHitDist
                                val hitX = playerX + px * impactDist
                                val hitY = eyeY + py * impactDist
                                val hitZ = playerZ + pz * impactDist
                                combatEffectsPool.spawnTracer(
                                    startX = muzzleX, startY = muzzleY, startZ = muzzleZ,
                                    endX = hitX, endY = hitY, endZ = hitZ,
                                    highPresence = highPresence
                                )
                                if (!didHitPellet && lastWorldHitDist < maxShotRange) {
                                    combatEffectsPool.spawnImpact(
                                        hitX = hitX, hitY = hitY, hitZ = hitZ,
                                        nx = worldImpactNormalScratch[0],
                                        ny = worldImpactNormalScratch[1],
                                        nz = worldImpactNormalScratch[2],
                                        reducedMode = fxReduced
                                    )
                                }
                            }
                        }
                        if (!anyPelletHit && !isOffline && netActive) {
                            networkManager.recordLocalShot(
                                NetworkManager.NO_TARGET,
                                weaponDamage,
                                HitboxZone.NONE,
                                slotCatalogIndices[activeSlot]
                            )
                        }
                    } else {
                        if (localIsFirearm) {
                            computeShotDirectionWithSpread(
                                sinYaw = sinYaw,
                                cosYaw = cosYaw,
                                sinPitch = sinPitch,
                                cosPitch = cosPitch,
                                spreadDeg = currentSpreadDeg,
                                baseDirX = baseDirX,
                                baseDirY = baseDirY,
                                baseDirZ = baseDirZ
                            )
                        } else {
                            shotDirX = baseDirX
                            shotDirY = baseDirY
                            shotDirZ = baseDirZ
                        }
                        val spawnedProjectile = localIsFirearm &&
                            weaponProjectileSpeed > 0f &&
                            projectilePool.enabled &&
                            projectilePool.spawn(
                                originX = playerX,
                                originY = eyeY,
                                originZ = playerZ,
                                dirX = shotDirX,
                                dirY = shotDirY,
                                dirZ = shotDirZ,
                                speedMps = weaponProjectileSpeed,
                                gravity = weaponProjectileGravity,
                                maxRange = maxShotRange,
                                weaponIndex = slotCatalogIndices[activeSlot],
                                baseDamage = weaponDamage,
                                shooterId = localId,
                                fromBot = false,
                                cosmeticOnly = false,
                                muzzleX = muzzleX,
                                muzzleY = muzzleY,
                                muzzleZ = muzzleZ
                            )
                        if (!spawnedProjectile) {
                            val didHitPlayer = resolveAttackRaycastAndHit(
                                eyeY = eyeY,
                                isOffline = isOffline,
                                netActive = netActive,
                                localId = localId,
                                nowMs = nowMs,
                                sendMissReport = !isOffline && netActive,
                                dirX = shotDirX,
                                dirY = shotDirY,
                                dirZ = shotDirZ
                            )
                            if (localIsFirearm && allowImpactsTracers && weaponProjectileSpeed <= 0f) {
                                val impactDist = if (didHitPlayer) raycastHit.distance else lastWorldHitDist
                                val hitX = playerX + shotDirX * impactDist
                                val hitY = eyeY + shotDirY * impactDist
                                val hitZ = playerZ + shotDirZ * impactDist
                                if (!fxReduced || highPresence) {
                                    combatEffectsPool.spawnTracer(
                                        startX = muzzleX, startY = muzzleY, startZ = muzzleZ,
                                        endX = hitX, endY = hitY, endZ = hitZ,
                                        highPresence = highPresence
                                    )
                                }
                                if (!didHitPlayer && lastWorldHitDist < maxShotRange) {
                                    combatEffectsPool.spawnImpact(
                                        hitX = hitX, hitY = hitY, hitZ = hitZ,
                                        nx = worldImpactNormalScratch[0],
                                        ny = worldImpactNormalScratch[1],
                                        nz = worldImpactNormalScratch[2],
                                        reducedMode = fxReduced
                                    )
                                }
                            }
                        }
                    }
                    if (localIsFirearm) {
                        applyWeaponRecoilKick(activeRecoilProfile, localPlatingActive)
                        if (localEjectsShells) {
                            combatEffectsPool.spawnShell(
                                x = ejectX, y = ejectY, z = ejectZ,
                                rightX = rightX, rightY = rightY, rightZ = rightZ,
                                upX = upBasisX, upY = upBasisY, upZ = upBasisZ,
                                fwdX = lookDirX, fwdY = lookDirY, fwdZ = lookDirZ,
                                isShotgun = WeaponVisualRegistry.isShotgunMesh(activeLocalWeaponSpec.meshId),
                                yawRad = effYaw
                            )
                        }
                    }
            }
        }

        // Recuperación suave del retroceso y bloom hacia 0f (sin modificar cameraYaw/cameraPitch base)
        updateRecoilRecovery(activeRecoilProfile, localIsFirearm, didShootThisFrame, wantFire)

        // Ventana de impacto sincronizada para Puño limpio (raycast + hitEventSeq en el pico del golpe)
        if (fistsSwingPending) {
            if (!localAlive || !localIsFists || isPaused) {
                fistsSwingPending = false
                fistsSwingHitResolved = false
            } else {
                val swingElapsed = (1f - (fireCooldown / fistsSwingDurationSec)).coerceIn(0f, 1f)
                if (!fistsSwingHitResolved && swingElapsed >= PlayerAnimator.FISTS_HIT_WINDOW_START) {
                    if (swingElapsed <= PlayerAnimator.FISTS_HIT_WINDOW_END) {
                        val connected = resolveAttackRaycastAndHit(
                            eyeY = eyeY,
                            isOffline = isOffline,
                            netActive = netActive,
                            localId = localId,
                            nowMs = nowMs,
                            sendMissReport = false
                        )
                        if (connected) {
                            fistsSwingHitResolved = true
                            fistsSwingPending = false
                        }
                    } else {
                        // Respaldo ante caída de FPS si un frame saltó la ventana activa
                        resolveAttackRaycastAndHit(
                            eyeY = eyeY,
                            isOffline = isOffline,
                            netActive = netActive,
                            localId = localId,
                            nowMs = nowMs,
                            sendMissReport = !isOffline && netActive
                        )
                        fistsSwingPending = false
                        fistsSwingHitResolved = false
                    }
                }
                if (fistsSwingPending && swingElapsed > PlayerAnimator.FISTS_HIT_WINDOW_END) {
                    if (!fistsSwingHitResolved && !isOffline && netActive) {
                        networkManager.recordLocalShot(
                            NetworkManager.NO_TARGET,
                            weaponDamage,
                            HitboxZone.NONE,
                            slotCatalogIndices[activeSlot]
                        )
                    }
                    fistsSwingPending = false
                    fistsSwingHitResolved = false
                }
            }
        }

        // Auto-activación táctica de habilidad activa-semipasiva según condición de la habilidad equipada (cero allocs)
        val curLocalHp = networkManager.localHp
        val curLocalArmor = networkManager.localArmor
        val tookDamageForSkill = skillTrackedVitalInit &&
            localAlive &&
            curPhase == MatchState.PHASE_ACTIVE &&
            (curLocalHp < skillPrevLocalHp || curLocalArmor < skillPrevLocalArmor)
        if (localAlive && curPhase == MatchState.PHASE_ACTIVE) {
            skillPrevLocalHp = curLocalHp
            skillPrevLocalArmor = curLocalArmor
            skillTrackedVitalInit = true
            if (!isPaused && skillRespawnGraceSec > 0f) {
                skillRespawnGraceSec -= deltaTime
                if (skillRespawnGraceSec < 0f) skillRespawnGraceSec = 0f
            }
            if (!isPaused && isAdsActive) {
                skillAdsHoldSec += deltaTime
            } else {
                skillAdsHoldSec = 0f
            }
        } else {
            skillTrackedVitalInit = false
            skillAdsHoldSec = 0f
            if (skillRespawnGraceSec < 0.35f) {
                skillRespawnGraceSec = 0.35f
            }
        }
        val curHitSeqForSkill = networkManager.hitEventSeq
        val didLandHitNow = curHitSeqForSkill != lastObservedHitSeqForSkill
        lastObservedHitSeqForSkill = curHitSeqForSkill
        val curLocalKills = networkManager.localKills
        val gotKillForSkill = skillTrackedKillsInit &&
            localAlive &&
            curPhase == MatchState.PHASE_ACTIVE &&
            curLocalKills > skillPrevLocalKills
        if (!skillTrackedKillsInit || curLocalKills != skillPrevLocalKills) {
            skillPrevLocalKills = curLocalKills
            skillTrackedKillsInit = true
        }
        if (!isPaused &&
            localAlive &&
            curPhase == MatchState.PHASE_ACTIVE &&
            skillRuntime.canActivate &&
            (skillRespawnGraceSec <= 0f || gotKillForSkill)
        ) {
            evaluateAutoTriggerActiveSkill(
                activeSlotIdx = activeSlot,
                localShotFiredNow = localShotFiredNow,
                localIsFirearm = localIsFirearm,
                localSpeed = localSpeed,
                tookDamageThisTick = tookDamageForSkill,
                didLandHitNow = didLandHitNow,
                gotKillThisTick = gotKillForSkill,
                curHp = curLocalHp,
                curArmor = curLocalArmor,
                isOffline = isOffline,
                netActive = netActive,
                localId = localId
            )
        }
        syncHudSkillSnapshot()

        // Eventos SFX de combate/supervivencia/reanimación (cero allocs, detección por transición)
        if (!audioBlocked && localStandingAlive) {
            if (localPlatingActive && !sfxPrevLocalPlating) {
                SoundManager.playPlateStart()
            }
            if (sfxTrackedArmorInit) {
                if (curLocalArmor < sfxPrevLocalArmor) {
                    SoundManager.playArmorDamage(broken = curLocalArmor <= 0 && sfxPrevLocalArmor > 0)
                } else if (curLocalArmor > sfxPrevLocalArmor && sfxPrevLocalPlating) {
                    SoundManager.playPlateFinish()
                }
            }
            sfxPrevLocalArmor = curLocalArmor
            sfxTrackedArmorInit = true
            sfxPrevLocalPlating = localPlatingActive
        } else {
            sfxTrackedArmorInit = false
            sfxPrevLocalPlating = false
        }

        val gotKillForSfx = sfxTrackedKillsInit &&
            localStandingAlive &&
            curLocalKills > sfxPrevLocalKills
        if (!sfxTrackedKillsInit || curLocalKills != sfxPrevLocalKills) {
            sfxPrevLocalKills = curLocalKills
            sfxTrackedKillsInit = true
        }
        val curHitKindForSfx = networkManager.lastHitKind
        val didHitForSfx = curHitSeqForSkill != sfxPrevHitSeq && curHitKindForSfx != HitKind.NONE
        sfxPrevHitSeq = curHitSeqForSkill
        if (!audioBlocked) {
            if (gotKillForSfx) {
                SoundManager.playHitmarker(isKill = true)
            } else if (didHitForSfx) {
                SoundManager.playHitmarker(isKill = false, isHeadshot = curHitKindForSfx == HitKind.HEAD)
            }
        }

        val curAnyReviveForSfx = !audioBlocked && (localRevivingActive || localBeingRevived)
        val curRevPctForSfx = networkManager.localRevivePct.coerceIn(0, 100)
        if (curAnyReviveForSfx && !(sfxPrevReviveActive || sfxPrevBeingRevived)) {
            SoundManager.playReviveStart()
            sfxLastRevivePulsePct = curRevPctForSfx
        } else if (curAnyReviveForSfx && curRevPctForSfx >= sfxLastRevivePulsePct + 25 && curRevPctForSfx < 100) {
            SoundManager.playRevivePulse()
            sfxLastRevivePulsePct = curRevPctForSfx
        }
        val localReviveFinishedSfx = !audioBlocked &&
            localStandingAlive &&
            sfxPrevBeingRevived &&
            sfxPrevLocalLife == PlayerLifeState.KNOCKED.code
        val allyReviveFinishedSfx = !audioBlocked &&
            localStandingAlive &&
            sfxPrevReviveActive &&
            sfxPrevRevivePct >= 75 &&
            !localRevivingActive &&
            !networkManager.canReviveTeammate
        if (localReviveFinishedSfx || allyReviveFinishedSfx) {
            SoundManager.playReviveComplete()
        }
        sfxPrevReviveActive = localRevivingActive
        sfxPrevBeingRevived = localBeingRevived
        sfxPrevRevivePct = if (curAnyReviveForSfx) curRevPctForSfx else 0
        sfxPrevLocalLife = localLife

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
            activeSlot = activeSlot,
            adsActive = isAdsActive,
            zoomSensScale = MovementController.computeAdsSensitivityScale(
                movementController.currentFovDeg,
                movementController.baseFovDeg
            ),
            thirdPersonView = thirdPersonView,
            isMelee = weaponIsMelee,
            isPlating = localPlatingActive,
            platingProgress = networkManager.localPlatingProgress,
            armor = networkManager.localArmor,
            heavyWeaponBlocked = localHeavyBlocked,
            canRevive = localCanRevive,
            isReviving = localRevivingActive,
            reviveProgress = localReviveProgress,
            isBeingRevived = localBeingRevived
        )

        if (isOffline && !isPaused && !matchLocked) {
            val activeBotCount = practiceBotCount
            for (bIdx in 0 until activeBotCount) {
                val bot = offlineTargets[bIdx]
                if (practiceBotAis[bIdx].firedThisTick &&
                    bot.active &&
                    bot.hp > 0 &&
                    bot.lifeState == PlayerLifeState.ALIVE.code
                ) {
                    resolveOfflineBotShot(
                        botIdx = bIdx,
                        nowMs = nowMs,
                        allowMuzzleFlash = allowMuzzleFlash,
                        allowShells = allowShells,
                        allowImpactsTracers = allowImpactsTracers,
                        fxReduced = fxReduced,
                        listenerSinYaw = sinYaw,
                        listenerCosYaw = cosYaw
                    )
                }
            }
        }

        if (!isPaused && !matchLocked && projectilePool.hasAnyActive()) {
            stepProjectiles(
                dt = deltaTime,
                isOffline = isOffline,
                netActive = netActive,
                localId = localId,
                nowMs = nowMs,
                allowImpacts = allowImpactsTracers,
                fxReduced = fxReduced
            )
        }

        // Polvo / chispas sutiles de slide en 3P (respeta effectsLevel sin leer prefs en onDrawFrame)
        if (!isPaused && renderThirdPerson && isGrounded && localPosture == PlayerState.POSTURE_SLIDE &&
            movementController.slideProgress < 0.85f &&
            fxMasterOn && allowImpactsTracers
        ) {
            slideFxTimer -= deltaTime
            if (slideFxTimer <= 0f) {
                slideFxTimer = SLIDE_FX_INTERVAL_SEC
                combatEffectsPool.spawnSlideDust(
                    x = playerX,
                    y = playerY,
                    z = playerZ,
                    fwdX = sinYaw,
                    fwdZ = -cosYaw,
                    reducedMode = fxReduced
                )
            }
        } else {
            slideFxTimer = 0f
        }

        // Procesa eventos de daño 1P/3P (bala, melee, quemadura, explosión, caída) sin asignaciones
        while (networkManager.pollDamageFxEvent(dmgFxEventInts, dmgFxEventFloats)) {
            val victimId = dmgFxEventInts[0]
            val attackerId = dmgFxEventInts[1]
            val dmgTypeCode = dmgFxEventInts[2]
            val intensity = dmgFxEventFloats[0]
            val relX = dmgFxEventFloats[1]
            val relY = dmgFxEventFloats[2]
            val relZ = dmgFxEventFloats[3]

            var vx = 0f
            var vy = 0f
            var vz = 0f
            var vYaw = 0f
            var vActive = false
            var victimAnim: PlayerAnimator? = null
            if (victimId == localId) {
                vx = playerX; vy = playerY; vz = playerZ; vYaw = effYaw
                vActive = networkManager.localHp > 0 && localLife != PlayerLifeState.ELIMINATED.code
                victimAnim = localAnimator
            } else if (isOffline && victimId in 1..practiceBotCount) {
                val bIdx = victimId - 1
                val bot = offlineTargets[bIdx]
                vx = bot.x; vy = bot.y; vz = bot.z; vYaw = bot.yaw
                vActive = bot.active && bot.hp > 0 && bot.lifeState != PlayerLifeState.ELIMINATED.code
                victimAnim = offlineAnimators[bIdx]
            } else if (!isOffline && victimId in 0 until PlayerState.MAX_PLAYERS) {
                val p = renderPlayers[victimId]
                vx = p.x; vy = p.y; vz = p.z; vYaw = p.yaw
                vActive = p.active && p.hp > 0 && p.lifeState != PlayerLifeState.ELIMINATED.code
                victimAnim = remoteAnimators[victimId]
            }

            // Dirección hacia el atacante (en red usa posición viva; respaldo por vector relativo)
            var toAtkX = -relX
            var toAtkZ = -relZ
            if (isOffline && attackerId in 1..practiceBotCount) {
                val atkBot = offlineTargets[attackerId - 1]
                if (atkBot.active) {
                    toAtkX = atkBot.x - vx
                    toAtkZ = atkBot.z - vz
                }
            } else if (isOffline && attackerId == 0) {
                toAtkX = playerX - vx
                toAtkZ = playerZ - vz
            } else if (!isOffline && attackerId == localId) {
                toAtkX = playerX - vx
                toAtkZ = playerZ - vz
            } else if (!isOffline && attackerId in 0 until PlayerState.MAX_PLAYERS) {
                val atk = renderPlayers[attackerId]
                if (atk.active) {
                    toAtkX = atk.x - vx
                    toAtkZ = atk.z - vz
                }
            }

            if (victimId == localId) {
                damageFxState.triggerLocalHit(
                    damageTypeCode = dmgTypeCode,
                    intensity = intensity,
                    attackerId = attackerId,
                    fallbackDirX = toAtkX,
                    fallbackDirZ = toAtkZ,
                    victimSinYaw = sinYaw,
                    victimCosYaw = cosYaw
                )
            }

            if (vActive) {
                damageFxState.triggerThirdPersonFlash(victimId, dmgTypeCode, intensity)
                if (dmgTypeCode == DamageType.BULLET.code ||
                    dmgTypeCode == DamageType.MELEE.code ||
                    dmgTypeCode == DamageType.EXPLOSIVE.code
                ) {
                    val vSin = sin(vYaw.toDouble()).toFloat()
                    val vCos = cos(vYaw.toDouble()).toFloat()
                    val dirLocalX = toAtkX * vCos + toAtkZ * vSin
                    val dirLocalZ = -(toAtkX * vSin - toAtkZ * vCos)
                    victimAnim?.triggerHitStagger(
                        dirLocalX = dirLocalX,
                        dirLocalZ = dirLocalZ,
                        strength = intensity,
                        isMelee = dmgTypeCode == DamageType.MELEE.code,
                        isExplosive = dmgTypeCode == DamageType.EXPLOSIVE.code
                    )
                }
                val showThirdPersonParticles = (victimId != localId || renderThirdPerson) &&
                    fxMasterOn && allowImpactsTracers
                if (showThirdPersonParticles) {
                    var outDirX = toAtkX
                    var outDirZ = toAtkZ
                    val dSq = outDirX * outDirX + outDirZ * outDirZ
                    if (dSq > 0.0004f) {
                        val inv = 1f / sqrt(dSq)
                        outDirX *= inv
                        outDirZ *= inv
                    } else {
                        outDirX = 0f
                        outDirZ = 1f
                    }
                    combatEffectsPool.spawnDamageImpact(
                        damageTypeCode = dmgTypeCode,
                        hitX = vx + relX,
                        hitY = vy + relY,
                        hitZ = vz + relZ,
                        dirX = outDirX,
                        dirY = 0.25f,
                        dirZ = outDirZ,
                        intensity = intensity,
                        reducedMode = fxReduced
                    )
                }
            }
        }

        // Procesa eventos de muerte sincronizados (explosión en cubitos de skin + ocultamiento inmediato)
        while (networkManager.pollDeathFxEvent(deathFxEventInts, deathFxEventFloats)) {
            val victimId = deathFxEventInts[0]
            if (victimId in 0 until deathMeshHideUntilMs.size) {
                deathMeshHideUntilMs[victimId] = nowMs + DEATH_MESH_HIDE_MS
                if (isOffline && victimId in 1..practiceBotCount) {
                    val bIdx = victimId - 1
                    val bot = offlineTargets[bIdx]
                    bot.burnTimeLeft = 0f
                    SpawnManager.cancelShield(bot)
                    offlineBotLastDeathX[bIdx] = deathFxEventFloats[0]
                    offlineBotLastDeathZ[bIdx] = deathFxEventFloats[2]
                    offlineBotHasLastDeath[bIdx] = true
                }
            }
            val deathPalette = resolveDeathPalette(
                victimId = victimId,
                localId = localId,
                skinId = deathFxEventInts[2],
                isOffline = isOffline
            )
            combatEffectsPool.spawnDeathExplosion(
                x = deathFxEventFloats[0],
                y = deathFxEventFloats[1],
                z = deathFxEventFloats[2],
                posture = deathFxEventInts[1],
                paletteRgb48 = deathPalette,
                headRgb = deathFxEventInts[3],
                torsoRgb = deathFxEventInts[4],
                armRgb = deathFxEventInts[5],
                legRgb = deathFxEventInts[6],
                reducedMode = fxReduced || !fxMasterOn
            )
        }

        // Emisores continuos de brasas/humo en 3P mientras el estado BURN está activo
        if (!isPaused && fxMasterOn && allowImpactsTracers) {
            if (isOffline) {
                val activeBotCount = practiceBotCount
                for (bIdx in 0 until activeBotCount) {
                    val bot = offlineTargets[bIdx]
                    val botBurning = bot.active &&
                        bot.hp > 0 &&
                        bot.lifeState != PlayerLifeState.ELIMINATED.code &&
                        !isDeathMeshHidden(bot.id, nowMs) &&
                        bot.burnTimeLeft > 0f
                    if (damageFxState.shouldEmitBurnStep(bot.id, deltaTime, botBurning, fxReduced)) {
                        combatEffectsPool.spawnBurnEmberStep(
                            x = bot.x,
                            y = bot.y,
                            z = bot.z,
                            bodyHeight = PlayerState.hitboxHeightForPosture(bot.posture, bot.slideProgress),
                            reducedMode = fxReduced
                        )
                    }
                }
            } else {
                for (i in 0 until PlayerState.MAX_PLAYERS) {
                    val p = renderPlayers[i]
                    if (!p.active || p.id == localId) continue
                    val pBurning = p.hp > 0 &&
                        p.lifeState != PlayerLifeState.ELIMINATED.code &&
                        !isDeathMeshHidden(p.id, nowMs) &&
                        p.burnTimeLeft > 0f
                    if (damageFxState.shouldEmitBurnStep(p.id, deltaTime, pBurning, fxReduced)) {
                        combatEffectsPool.spawnBurnEmberStep(
                            x = p.x,
                            y = p.y,
                            z = p.z,
                            bodyHeight = PlayerState.hitboxHeightForPosture(p.posture, p.slideProgress),
                            reducedMode = fxReduced
                        )
                    }
                }
            }
            val localBurnVis = renderThirdPerson &&
                !isLocalDead &&
                !isDeathMeshHidden(localId, nowMs) &&
                networkManager.localBurnTimeLeft > 0f
            if (damageFxState.shouldEmitBurnStep(localId, deltaTime, localBurnVis, fxReduced)) {
                combatEffectsPool.spawnBurnEmberStep(
                    x = playerX,
                    y = playerY,
                    z = playerZ,
                    bodyHeight = PlayerState.hitboxHeightForPosture(localPosture, movementController.slideProgress),
                    reducedMode = fxReduced
                )
            }
        }

        if (!isPaused) {
            damageFxState.stepThirdPerson(deltaTime)
            val activeBurnSec = if (!isLocalDead) {
                networkManager.localBurnTimeLeft
            } else {
                0f
            }
            damageFxState.stepLocal(deltaTime, activeBurnSec)
        }

        deathSpectatorState.stepLocalDeathAndSpectator(
            dt = deltaTime,
            isLocalDead = isLocalDead,
            isNoRespawnMode = networkManager.isNoRespawnMatch(),
            matchPhase = curPhase,
            localId = localId,
            localTeam = networkManager.localTeam,
            allowsTeams = networkManager.gameMode.allowsTeams,
            playerX = playerX,
            playerY = playerY,
            playerZ = playerZ,
            cameraYaw = effYaw,
            isOffline = isOffline,
            renderPlayers = renderPlayers,
            networkManager = networkManager,
            offlineTargets = offlineTargets,
            offlineBotCount = practiceBotCount
        )
        hudOverlay.updateDeathSpectatorState(
            blackAlpha = deathSpectatorState.deathBlackAlpha,
            deadOrSpectating = isLocalDead || deathSpectatorState.spectatorActive,
            spectatorFreeCam = deathSpectatorState.spectatorActive && deathSpectatorState.spectatorFreeCam
        )

        val hudArcCount = if (!isLocalDead && !deathSpectatorState.spectatorActive) {
            damageFxState.writeDirectionalArcs(
                localX = playerX,
                localZ = playerZ,
                cameraYawRad = effYaw,
                playersSource = renderPlayers,
                offlineTargets = offlineTargets,
                offlineBotCount = practiceBotCount,
                isOffline = isOffline,
                outAnglesRad = hudArcAnglesScratch,
                outAlphas = hudArcAlphasScratch,
                outTypes = hudArcTypesScratch
            )
        } else {
            0
        }
        hudOverlay.updateDamageHudState(
            bulletVignette = if (isLocalDead) 0f else damageFxState.bulletVignette,
            meleeVignette = if (isLocalDead) 0f else damageFxState.meleeVignette,
            burnVignette = if (isLocalDead) 0f else damageFxState.burnVignette,
            explosiveVignette = if (isLocalDead) 0f else damageFxState.explosiveVignette,
            fallVignette = if (isLocalDead) 0f else damageFxState.fallVignette,
            arcCount = hudArcCount,
            arcAnglesRad = hudArcAnglesScratch,
            arcAlphas = hudArcAlphasScratch,
            arcTypes = hudArcTypesScratch
        )

        // Sincronizar con NetworkManager (20 Hz UDP incluyendo postura CROUCH/SLIDE, progreso y estado ADS)
        if (netActive) {
            val localCanAimNow = localAlive && !localPlatingActive && allowAdsWhileReviving && !weaponIsMelee
            val localSendAiming = isAdsActive && localCanAimNow
            val localSendAdsFactor = if (localSendAiming) adsBlend else 0f
            val localSendSlideProgress = if (localAlive && localPosture == PlayerState.POSTURE_SLIDE) {
                movementController.slideProgress
            } else {
                0f
            }
            networkManager.updateLocalState(
                playerX,
                playerY,
                playerZ,
                effYaw,
                effPitch,
                localPosture,
                localSendAiming,
                localSendAdsFactor,
                localSendSlideProgress,
                localReloadingNow,
                localReloadProgressNow
            )
        }

        val skipSceneRender = deathSpectatorState.deathBlackAlpha >= 0.998f
        if (skipSceneRender) {
            GLES20.glClearColor(0f, 0f, 0f, 1.0f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        } else {

        // Cámara: espectador por equipo, 1P (ojos + ligero roll durante slide + sacudida/roll/dip de daño) o 3P semi-lateral (estilo CODM)
        val camEyeX: Float
        val camEyeY: Float
        val camEyeZ: Float
        if (deathSpectatorState.spectatorActive) {
            updateSpectatorCameraView(specEyeOutScratch)
            camEyeX = specEyeOutScratch[0]
            camEyeY = specEyeOutScratch[1]
            camEyeZ = specEyeOutScratch[2]
        } else {
            // Dip/inclinación/cabeceo sutiles de cámara 1P durante la inserción de placa (suavizados, sin alterar raycast)
            val plateCamBlend = (deltaTime * 16f).coerceIn(0f, 1f)
            if (localPlatingActive && !renderThirdPerson && !isLocalDead) {
                val pProg = networkManager.localPlatingProgress
                plateCamDipY += (WeaponViewRenderer.samplePlatingCameraDipY(pProg) - plateCamDipY) * plateCamBlend
                plateCamRollDeg += (WeaponViewRenderer.samplePlatingCameraRollDeg(pProg) - plateCamRollDeg) * plateCamBlend
                plateCamPitchDeg += (WeaponViewRenderer.samplePlatingCameraPitchDeg(pProg) - plateCamPitchDeg) * plateCamBlend
            } else {
                plateCamDipY += (0f - plateCamDipY) * plateCamBlend
                plateCamRollDeg += (0f - plateCamRollDeg) * plateCamBlend
                plateCamPitchDeg += (0f - plateCamPitchDeg) * plateCamBlend
            }

            val fxCamScale = if (renderThirdPerson) 0.45f else 1.0f
            val totalRollDeg = movementController.slideCameraRollDeg +
                damageFxState.camShakeRollDeg * fxCamScale +
                (if (renderThirdPerson) 0f else plateCamRollDeg)
            val rollRad = totalRollDeg * 0.017453292f
            val upX = sin(rollRad.toDouble()).toFloat() * cosYaw
            val upY = cos(rollRad.toDouble()).toFloat()
            val upZ = sin(rollRad.toDouble()).toFloat() * sinYaw
            val shakeWorldX = damageFxState.camShakeX * fxCamScale * cosYaw
            val shakeWorldY = (damageFxState.camShakeY + damageFxState.camFallDipY) * fxCamScale +
                (if (renderThirdPerson) 0f else plateCamDipY)
            val shakeWorldZ = damageFxState.camShakeX * fxCamScale * sinYaw

            if (renderThirdPerson) {
                camEyeX = tpCamEyeX + shakeWorldX
                val minTpEyeY = playerY + 0.35f
                camEyeY = (tpCamEyeY + shakeWorldY).let { if (it < minTpEyeY) minTpEyeY else it }
                camEyeZ = tpCamEyeZ + shakeWorldZ
                Matrix.setLookAtM(
                    viewMatrix, 0,
                    camEyeX, camEyeY, camEyeZ,
                    camEyeX + lookDirX * 20.0f, camEyeY + lookDirY * 20.0f, camEyeZ + lookDirZ * 20.0f,
                    upX, upY, upZ
                )
            } else {
                camEyeX = playerX + shakeWorldX
                val min1pEyeY = playerY + 0.35f
                camEyeY = (eyeY + shakeWorldY).let { if (it < min1pEyeY) min1pEyeY else it }
                camEyeZ = playerZ + shakeWorldZ
                val viewPitch = (effPitch + plateCamPitchDeg * 0.017453292f).coerceIn(MIN_PITCH_RAD, MAX_PITCH_RAD)
                val vCosPitch = cos(viewPitch.toDouble()).toFloat()
                val vLookX = sinYaw * vCosPitch
                val vLookY = sin(viewPitch.toDouble()).toFloat()
                val vLookZ = -cosYaw * vCosPitch
                Matrix.setLookAtM(
                    viewMatrix, 0,
                    camEyeX, camEyeY, camEyeZ,
                    camEyeX + vLookX, camEyeY + vLookY, camEyeZ + vLookZ,
                    upX, upY, upZ
                )
            }
        }
        Matrix.multiplyMM(vpMatrix, 0, projectionMatrix, 0, viewMatrix, 0)

        val isSunArena = activeMapId == MapId.SUN_ARENA
        val isOpenField = activeMapId == MapId.OPEN_FIELD
        val isNexterra = activeMapId == MapId.NEXTERRA_BASIN
        val isDaylightMap = isSunArena || isOpenField || isNexterra
        val ambR = if (isDaylightMap) 0.68f else 0.48f
        val ambG = if (isDaylightMap) 0.72f else 0.48f
        val ambB = if (isDaylightMap) 0.78f else 0.52f
        val sunR = if (isDaylightMap) 0.48f else 0.54f
        val sunG = if (isDaylightMap) 0.44f else 0.54f
        val sunB = if (isDaylightMap) 0.35f else 0.54f
        val fogR = if (isNexterra) 0.720f else if (isOpenField) 0.765f else if (isSunArena) 0.961f else 0.043f
        val fogG = if (isNexterra) 0.870f else if (isOpenField) 0.855f else if (isSunArena) 0.761f else 0.048f
        val fogB = if (isNexterra) 0.960f else if (isOpenField) 0.945f else if (isSunArena) 0.545f else 0.072f
        val fogStart = if (isNexterra) 95.0f else if (isOpenField) 68.0f else if (isSunArena) 28.0f else 36.0f
        val fogEnd = if (isNexterra) 235.0f else if (isOpenField) 175.0f else if (isSunArena) 68.0f else 84.0f

        // Fondo de arena limpio (sin flash global en cielo ni pantalla al disparar)
        if (!deathSpectatorState.spectatorActive && localLife == PlayerLifeState.KNOCKED.code) {
            GLES20.glClearColor(0.22f + 0.06f * shieldPulse, 0.08f, 0.08f, 1.0f)
        } else if (!deathSpectatorState.spectatorActive && isLocalDead) {
            GLES20.glClearColor(0.06f, 0.04f, 0.05f, 1.0f)
        } else if (isDaylightMap) {
            GLES20.glClearColor(0.231f, 0.549f, 0.886f, 1.0f)
        } else if (qualityLevel == GamePrefs.QUALITY_LOW) {
            GLES20.glClearColor(0.043f, 0.043f, 0.039f, 1.0f)
        } else if (qualityLevel == GamePrefs.QUALITY_HIGH) {
            GLES20.glClearColor(0.07f, 0.08f, 0.16f, 1.0f)
        } else {
            GLES20.glClearColor(0.043f, 0.043f, 0.048f, 1.0f)
        }
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        // --- PASADA 0: Skybox diurno para SUN_ARENA y OPEN_FIELD (cero allocs) ---
        if (isDaylightMap) {
            skyDomeRenderer.draw(vpMatrix, camEyeX, camEyeY, camEyeZ)
        }

        // --- PASADA 1: Arena modular (VBOs GL_STATIC_DRAW, cero allocs) ---
        val isColoredMap = isSunArena || isOpenField || isNexterra
        if (isColoredMap) {
            GLES20.glUseProgram(weaponProgramHandle)
            GLES20.glUniform3f(weaponLightDirHandle, lightDirX, lightDirY, lightDirZ)
            GLES20.glUniform3f(weaponAmbientHandle, ambR, ambG, ambB)
            GLES20.glUniform3f(weaponSunColorHandle, sunR, sunG, sunB)
            GLES20.glUniform3f(weaponFogColorHandle, fogR, fogG, fogB)
            GLES20.glUniform1f(weaponFogStartHandle, fogStart)
            GLES20.glUniform1f(weaponFogEndHandle, fogEnd)
            GLES20.glEnableVertexAttribArray(weaponPosHandle)
            GLES20.glEnableVertexAttribArray(weaponNormalHandle)
            GLES20.glEnableVertexAttribArray(weaponColorHandle)

            arenaRenderer.drawColoredMap(
                vpMatrix = vpMatrix,
                modelHandle = weaponModelHandle,
                mvpHandle = weaponMvpHandle,
                tintHandle = weaponTintHandle,
                posHandle = weaponPosHandle,
                normalHandle = weaponNormalHandle,
                colorHandle = weaponColorHandle,
                showTeamZoneAccents = networkManager.gameMode.allowsTeams
            )

            GLES20.glDisableVertexAttribArray(weaponColorHandle)
            GLES20.glDisableVertexAttribArray(weaponNormalHandle)
            GLES20.glDisableVertexAttribArray(weaponPosHandle)
        }

        GLES20.glUseProgram(solidProgramHandle)
        GLES20.glUniform3f(solidLightDirHandle, lightDirX, lightDirY, lightDirZ)
        GLES20.glUniform3f(solidAmbientHandle, ambR, ambG, ambB)
        GLES20.glUniform3f(solidSunColorHandle, sunR, sunG, sunB)
        GLES20.glUniform3f(solidFogColorHandle, fogR, fogG, fogB)
        GLES20.glUniform1f(solidFogStartHandle, fogStart)
        GLES20.glUniform1f(solidFogEndHandle, fogEnd)
        GLES20.glUniform1f(solidAlphaHandle, 1.0f)
        GLES20.glEnableVertexAttribArray(solidPosHandle)
        GLES20.glEnableVertexAttribArray(solidNormalHandle)

        if (!isColoredMap) {
            arenaRenderer.draw(
                vpMatrix = vpMatrix,
                solidModelHandle = solidModelHandle,
                solidMvpHandle = solidMvpHandle,
                solidColorHandle = solidColorHandle,
                solidPosHandle = solidPosHandle,
                solidNormalHandle = solidNormalHandle,
                showTeamZoneAccents = networkManager.gameMode.allowsTeams
            )
        }

        // Sombras de contacto circulares en el suelo (bajo coste en API 19)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glDepthMask(false)
        bindSolidVbo(vboIds[VBO_SHADOW])
        GLES20.glUniform3f(solidColorHandle, 0.02f, 0.02f, 0.03f)
        GLES20.glUniform1f(solidAlphaHandle, if (isDaylightMap) 0.34f else 0.45f)
        if (!isLocalDead && !isDeathMeshHidden(localId, nowMs)) {
            drawShadowAt(playerX, playerZ, playerY, cameraYaw, localPosture == PlayerState.POSTURE_SLIDE)
        }
        if (isOffline) {
            val activeBotCount = practiceBotCount
            for (bIdx in 0 until activeBotCount) {
                val bot = offlineTargets[bIdx]
                if (!bot.active || bot.hp <= 0 ||
                    bot.lifeState == PlayerLifeState.ELIMINATED.code ||
                    isDeathMeshHidden(bot.id, nowMs)
                ) {
                    continue
                }
                drawShadowAt(
                    bot.x, bot.z, bot.y,
                    bot.yaw, bot.posture == PlayerState.POSTURE_SLIDE
                )
            }
        } else {
            for (i in 0 until PlayerState.MAX_PLAYERS) {
                val p = renderPlayers[i]
                if (!p.active || p.id == localId || p.hp <= 0 ||
                    p.lifeState == PlayerLifeState.ELIMINATED.code ||
                    isDeathMeshHidden(p.id, nowMs)
                ) {
                    continue
                }
                drawShadowAt(p.x, p.z, p.y, p.yaw, p.posture == PlayerState.POSTURE_SLIDE)
            }
        }
        GLES20.glDepthMask(true)
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glDisableVertexAttribArray(solidNormalHandle)
        GLES20.glDisableVertexAttribArray(solidPosHandle)

        // --- PASADA 2: Jugadores articulados tipo Minecraft (texturizados) ---
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthFunc(GLES20.GL_LEQUAL)
        GLES20.glDepthMask(true)
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glEnable(GLES20.GL_CULL_FACE)
        GLES20.glCullFace(GLES20.GL_BACK)
        GLES20.glFrontFace(GLES20.GL_CCW)

        val localTexId = if (localCustomSkinTexId > 0) {
            localCustomSkinTexId
        } else {
            resolveSkinTextureHandle(localSkinId, -1)
        }

        GLES20.glUseProgram(rigProgramHandle)
        GLES20.glUniform3f(rigLightDirHandle, lightDirX, lightDirY, lightDirZ)
        GLES20.glUniform3f(rigAmbientHandle, ambR, ambG, ambB)
        GLES20.glUniform3f(rigSunColorHandle, sunR, sunG, sunB)
        GLES20.glUniform3f(rigFogColorHandle, fogR, fogG, fogB)
        GLES20.glUniform1f(rigFogStartHandle, fogStart)
        GLES20.glUniform1f(rigFogEndHandle, fogEnd)
        GLES20.glUniform3f(rigCameraPosHandle, camEyeX, camEyeY, camEyeZ)
        GLES20.glUniform4f(rigTeamGlowHandle, 0f, 0f, 0f, 0f)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glUniform1i(rigTextureHandle, 0)
        playerRigRenderer.resetTextureCache()
        GLES20.glEnableVertexAttribArray(rigPosHandle)
        GLES20.glEnableVertexAttribArray(rigNormalHandle)
        GLES20.glEnableVertexAttribArray(rigTexCoordHandle)

        val isTeamModePass = networkManager.gameMode.allowsTeams

        // Render de jugadores remotos / blanco offline (matrices ya calculadas antes del raycast)
        val fxTimeSec = nowElapsedMs * 0.001f
        if (isOffline) {
            val activeBotCount = practiceBotCount
            for (bIdx in 0 until activeBotCount) {
                val bot = offlineTargets[bIdx]
                if (!bot.active || bot.hp <= 0 ||
                    bot.lifeState == PlayerLifeState.ELIMINATED.code ||
                    isDeathMeshHidden(bot.id, nowMs)
                ) {
                    continue
                }
                val targetTex = resolveSkinTextureHandle(bot.skinId, -1)
                val botKnocked = bot.lifeState == PlayerLifeState.KNOCKED.code
                val botShield = bot.shieldActive
                val baseBotR = when {
                    botKnocked -> 1.28f
                    botShield -> 0.74f + 0.16f * shieldPulse
                    else -> 1.0f
                }
                val baseBotG = when {
                    botKnocked -> 0.72f + 0.16f * shieldPulse
                    botShield -> 0.92f + 0.18f * shieldPulse
                    else -> 1.0f
                }
                val baseBotB = when {
                    botKnocked -> 0.44f
                    botShield -> 1.42f + 0.22f * shieldPulse
                    else -> 1.0f
                }
                damageFxState.writePlayerTint(
                    playerId = bot.id,
                    baseR = baseBotR,
                    baseG = baseBotG,
                    baseB = baseBotB,
                    burnTimeLeft = bot.burnTimeLeft,
                    timeSec = fxTimeSec,
                    outRgb = tintRgbScratch
                )
                val botIsMate = isTeamModePass && networkManager.isTeammate(bot.id)
                val botGlowR = if (botIsMate) TEAM_ALLY_R else TEAM_ENEMY_R
                val botGlowG = if (botIsMate) TEAM_ALLY_G else TEAM_ENEMY_G
                val botGlowB = if (botIsMate) TEAM_ALLY_B else TEAM_ENEMY_B
                val botGlowA = when {
                    !isTeamModePass -> 0f
                    botKnocked -> if (botIsMate) TEAM_GLOW_ALPHA_KNOCKED_ALLY else TEAM_GLOW_ALPHA_KNOCKED_ENEMY
                    botShield -> TEAM_GLOW_ALPHA_SHIELD
                    botIsMate -> TEAM_GLOW_ALPHA_ALLY
                    else -> TEAM_GLOW_ALPHA_ENEMY
                }
                playerRigRenderer.drawCharacter(
                    animator = offlineAnimators[bIdx],
                    armModel = ArmModel.CLASSIC,
                    textureId = targetTex,
                    drawOverlay = overlayEnabled,
                    tintR = tintRgbScratch[0],
                    tintG = tintRgbScratch[1],
                    tintB = tintRgbScratch[2],
                    vpMatrix = vpMatrix,
                    rigModelHandle = rigModelHandle,
                    rigMvpHandle = rigMvpHandle,
                    rigTintHandle = rigTintHandle,
                    rigPosHandle = rigPosHandle,
                    rigNormalHandle = rigNormalHandle,
                    rigTexCoordHandle = rigTexCoordHandle,
                    rigTeamGlowHandle = rigTeamGlowHandle,
                    teamGlowR = botGlowR,
                    teamGlowG = botGlowG,
                    teamGlowB = botGlowB,
                    teamGlowA = botGlowA
                )
            }
        } else {
            for (i in 0 until PlayerState.MAX_PLAYERS) {
                val p = renderPlayers[i]
                if (!p.active || p.id == localId || p.hp <= 0 ||
                    p.lifeState == PlayerLifeState.ELIMINATED.code ||
                    isDeathMeshHidden(p.id, nowMs)
                ) {
                    continue
                }
                val anim = remoteAnimators[i]
                val remoteArmModel = ArmModel.fromCode(p.armModel)
                val remoteSkinId = if (p.skinId in 0 until builtInSkinTexIds.size) {
                    p.skinId
                } else {
                    networkManager.getPlayerSkinId(p.id)
                }
                val remoteTexId = resolveSkinTextureHandle(
                    remoteSkinId,
                    networkManager.getPlayerSkinSlot(p.id)
                )
                val hpNorm = (p.hp.toFloat() / PlayerState.MAX_HP.toFloat()).coerceIn(0f, 1f)
                val hpTint = 0.65f + 0.35f * hpNorm
                val isMate = isTeamModePass && networkManager.isTeammate(p.id)
                val isKnocked = p.lifeState == PlayerLifeState.KNOCKED.code
                val shieldOn = p.shieldActive
                val baseR = when {
                    isKnocked -> 1.28f
                    p.fired -> 1.35f
                    shieldOn -> 0.74f + 0.16f * shieldPulse
                    else -> hpTint
                }
                val baseG = when {
                    isKnocked -> 0.72f + 0.16f * shieldPulse
                    p.fired -> 1.15f
                    shieldOn -> 0.92f + 0.18f * shieldPulse
                    else -> hpTint
                }
                val baseB = when {
                    isKnocked -> 0.44f
                    p.fired -> 0.85f
                    shieldOn -> 1.42f + 0.22f * shieldPulse
                    else -> hpTint
                }
                damageFxState.writePlayerTint(
                    playerId = p.id,
                    baseR = baseR,
                    baseG = baseG,
                    baseB = baseB,
                    burnTimeLeft = p.burnTimeLeft,
                    timeSec = fxTimeSec,
                    outRgb = tintRgbScratch
                )
                val glowR = if (isMate) TEAM_ALLY_R else TEAM_ENEMY_R
                val glowG = if (isMate) TEAM_ALLY_G else TEAM_ENEMY_G
                val glowB = if (isMate) TEAM_ALLY_B else TEAM_ENEMY_B
                val glowA = when {
                    !isTeamModePass -> 0f
                    isKnocked -> if (isMate) TEAM_GLOW_ALPHA_KNOCKED_ALLY else TEAM_GLOW_ALPHA_KNOCKED_ENEMY
                    shieldOn -> TEAM_GLOW_ALPHA_SHIELD
                    isMate -> TEAM_GLOW_ALPHA_ALLY
                    else -> TEAM_GLOW_ALPHA_ENEMY
                }
                playerRigRenderer.drawCharacter(
                    animator = anim,
                    armModel = remoteArmModel,
                    textureId = remoteTexId,
                    drawOverlay = overlayEnabled,
                    tintR = tintRgbScratch[0],
                    tintG = tintRgbScratch[1],
                    tintB = tintRgbScratch[2],
                    vpMatrix = vpMatrix,
                    rigModelHandle = rigModelHandle,
                    rigMvpHandle = rigMvpHandle,
                    rigTintHandle = rigTintHandle,
                    rigPosHandle = rigPosHandle,
                    rigNormalHandle = rigNormalHandle,
                    rigTexCoordHandle = rigTexCoordHandle,
                    rigTeamGlowHandle = rigTeamGlowHandle,
                    teamGlowR = glowR,
                    teamGlowG = glowG,
                    teamGlowB = glowB,
                    teamGlowA = glowA
                )
            }
        }

        // Jugador local completo en tercera persona (indicador de bando desactivado)
        if (renderThirdPerson && !isLocalDead && !isDeathMeshHidden(localId, nowMs)) {
            val localShield = networkManager.localShieldActive
            val baseLocalR = if (localKnocked) 1.28f else if (localShield) 0.76f + 0.14f * shieldPulse else 1.0f
            val baseLocalG = if (localKnocked) 0.72f + 0.16f * shieldPulse else if (localShield) 0.92f + 0.18f * shieldPulse else 1.0f
            val baseLocalB = if (localKnocked) 0.44f else if (localShield) 1.40f + 0.20f * shieldPulse else 1.0f
            damageFxState.writePlayerTint(
                playerId = localId,
                baseR = baseLocalR,
                baseG = baseLocalG,
                baseB = baseLocalB,
                burnTimeLeft = networkManager.localBurnTimeLeft,
                timeSec = fxTimeSec,
                outRgb = tintRgbScratch
            )
            playerRigRenderer.drawCharacter(
                animator = localAnimator,
                armModel = localArmModel,
                textureId = localTexId,
                drawOverlay = overlayEnabled,
                tintR = tintRgbScratch[0],
                tintG = tintRgbScratch[1],
                tintB = tintRgbScratch[2],
                vpMatrix = vpMatrix,
                rigModelHandle = rigModelHandle,
                rigMvpHandle = rigMvpHandle,
                rigTintHandle = rigTintHandle,
                rigPosHandle = rigPosHandle,
                rigNormalHandle = rigNormalHandle,
                rigTexCoordHandle = rigTexCoordHandle,
                rigTeamGlowHandle = rigTeamGlowHandle,
                teamGlowR = 0f,
                teamGlowG = 0f,
                teamGlowB = 0f,
                teamGlowA = 0f
            )
        }

        GLES20.glDisableVertexAttribArray(rigTexCoordHandle)
        GLES20.glDisableVertexAttribArray(rigNormalHandle)
        GLES20.glDisableVertexAttribArray(rigPosHandle)

        // --- PASADA 2B: Indicadores luminosos de bando en hombros/pecho (agnóstico a skin, cero allocs) ---
        if (isTeamModePass && playerRigRenderer.isTeamIndicatorReady()) {
            val beaconPulse = 0.92f + 0.08f * shieldPulse
            GLES20.glUseProgram(wireProgramHandle)
            GLES20.glEnableVertexAttribArray(wirePosHandle)
            GLES20.glDisable(GLES20.GL_CULL_FACE)
            playerRigRenderer.bindTeamIndicatorBuffer(wirePosHandle)
            if (isOffline) {
                val activeBotCount = practiceBotCount
                for (bIdx in 0 until activeBotCount) {
                    val bot = offlineTargets[bIdx]
                    if (!bot.active || bot.hp <= 0 ||
                        bot.lifeState == PlayerLifeState.ELIMINATED.code ||
                        isDeathMeshHidden(bot.id, nowMs)
                    ) {
                        continue
                    }
                    val botIsMate = networkManager.isTeammate(bot.id)
                    val botScale = if (bot.lifeState == PlayerLifeState.KNOCKED.code) {
                        beaconPulse * TEAM_BEACON_KNOCKED_SCALE
                    } else {
                        beaconPulse
                    }
                    val br = (if (botIsMate) TEAM_ALLY_R else TEAM_ENEMY_R) * botScale
                    val bg = (if (botIsMate) TEAM_ALLY_G else TEAM_ENEMY_G) * botScale
                    val bb = (if (botIsMate) TEAM_ALLY_B else TEAM_ENEMY_B) * botScale
                    val botBodyH = PlayerState.hitboxHeightForPosture(bot.posture, bot.slideProgress)
                    playerRigRenderer.drawTeamIndicators(
                        animator = offlineAnimators[bIdx],
                        armModel = ArmModel.CLASSIC,
                        colorR = br,
                        colorG = bg,
                        colorB = bb,
                        vpMatrix = vpMatrix,
                        mvpHandle = wireMvpHandle,
                        colorHandle = wireColorHandle,
                        showOverheadMarker = botIsMate,
                        markerWorldX = bot.x,
                        markerWorldY = bot.y + botBodyH + 0.36f,
                        markerWorldZ = bot.z
                    )
                }
            } else {
                for (i in 0 until PlayerState.MAX_PLAYERS) {
                    val p = renderPlayers[i]
                    if (!p.active || p.id == localId || p.hp <= 0 ||
                        p.lifeState == PlayerLifeState.ELIMINATED.code ||
                        isDeathMeshHidden(p.id, nowMs)
                    ) {
                        continue
                    }
                    val isMate = networkManager.isTeammate(p.id)
                    val isKnocked = p.lifeState == PlayerLifeState.KNOCKED.code
                    val scale = if (isKnocked) beaconPulse * TEAM_BEACON_KNOCKED_SCALE else beaconPulse
                    val br = (if (isMate) TEAM_ALLY_R else TEAM_ENEMY_R) * scale
                    val bg = (if (isMate) TEAM_ALLY_G else TEAM_ENEMY_G) * scale
                    val bb = (if (isMate) TEAM_ALLY_B else TEAM_ENEMY_B) * scale
                    val bodyH = PlayerState.hitboxHeightForPosture(p.posture, p.slideProgress)
                    playerRigRenderer.drawTeamIndicators(
                        animator = remoteAnimators[i],
                        armModel = ArmModel.fromCode(p.armModel),
                        colorR = br,
                        colorG = bg,
                        colorB = bb,
                        vpMatrix = vpMatrix,
                        mvpHandle = wireMvpHandle,
                        colorHandle = wireColorHandle,
                        showOverheadMarker = isMate,
                        markerWorldX = p.x,
                        markerWorldY = p.y + bodyH + 0.36f,
                        markerWorldZ = p.z
                    )
                }
            }
            GLES20.glEnable(GLES20.GL_CULL_FACE)
            GLES20.glDisableVertexAttribArray(wirePosHandle)
        }

        // --- PASADA 3: Armas modulares en tercera persona ---
        val localWeaponSpec = WeaponVisualRegistry.resolveForIndex(slotCatalogIndices[activeSlot.coerceIn(0, 2)])
        GLES20.glUseProgram(weaponProgramHandle)
        GLES20.glUniform3f(weaponLightDirHandle, lightDirX, lightDirY, lightDirZ)
        GLES20.glUniform3f(weaponAmbientHandle, ambR, ambG, ambB)
        GLES20.glUniform3f(weaponSunColorHandle, sunR, sunG, sunB)
        GLES20.glUniform3f(weaponFogColorHandle, fogR, fogG, fogB)
        GLES20.glUniform1f(weaponFogStartHandle, fogStart)
        GLES20.glUniform1f(weaponFogEndHandle, fogEnd)
        GLES20.glEnableVertexAttribArray(weaponPosHandle)
        GLES20.glEnableVertexAttribArray(weaponNormalHandle)
        GLES20.glEnableVertexAttribArray(weaponColorHandle)

        val localFlashIntensity = if (allowMuzzleFlash && localMuzzleFlash > 0f) {
            (localMuzzleFlash / MUZZLE_FLASH_DURATION_SEC).coerceIn(0f, 1f)
        } else {
            0f
        }

        if (isOffline) {
            val activeBotCount = practiceBotCount
            for (bIdx in 0 until activeBotCount) {
                val bot = offlineTargets[bIdx]
                if (!bot.active || bot.hp <= 0 ||
                    bot.lifeState != PlayerLifeState.ALIVE.code ||
                    isDeathMeshHidden(bot.id, nowMs)
                ) {
                    continue
                }
                val botSpec = WeaponVisualRegistry.resolveForIndex(bot.weaponIndex)
                val botFlashTimer = offlineBotMuzzleFlashes[bIdx]
                val botFlashIntensity = if (allowMuzzleFlash && botFlashTimer > 0f) {
                    (botFlashTimer / MUZZLE_FLASH_DURATION_SEC).coerceIn(0f, 1f)
                } else {
                    0f
                }
                playerRigRenderer.drawThirdPersonWeapon(
                    handWeaponMatrix = offlineAnimators[bIdx].weaponMatrix,
                    spec = botSpec,
                    muzzleFlash = botFlashIntensity > 0f,
                    vpMatrix = vpMatrix,
                    weaponModelHandle = weaponModelHandle,
                    weaponMvpHandle = weaponMvpHandle,
                    weaponTintHandle = weaponTintHandle,
                    weaponPosHandle = weaponPosHandle,
                    weaponNormalHandle = weaponNormalHandle,
                    weaponColorHandle = weaponColorHandle,
                    weaponProgramHandle = weaponProgramHandle,
                    fxProgramHandle = fxProgramHandle,
                    fxMvpHandle = fxMvpHandle,
                    fxColorScaleHandle = fxColorScaleHandle,
                    fxPosHandle = fxPosHandle,
                    fxColorHandle = fxColorHandle,
                    muzzleFlashIntensity = botFlashIntensity
                )
            }
        } else {
            remoteSlideFxTimer -= deltaTime
            val emitRemoteSlideFx = !isPaused && fxMasterOn && allowImpactsTracers && remoteSlideFxTimer <= 0f
            var anyRemoteSliding = false
            for (i in 0 until PlayerState.MAX_PLAYERS) {
                val p = renderPlayers[i]
                if (!p.active || p.id == localId || p.hp <= 0 ||
                    p.lifeState != PlayerLifeState.ALIVE.code ||
                    isDeathMeshHidden(p.id, nowMs)
                ) {
                    remotePrevFired[i] = false
                    continue
                }
                if (p.posture == PlayerState.POSTURE_SLIDE && p.y <= 0.06f && p.slideProgress < 0.85f) {
                    anyRemoteSliding = true
                    if (emitRemoteSlideFx) {
                        val rYawD = p.yaw.toDouble()
                        combatEffectsPool.spawnSlideDust(
                            x = p.x,
                            y = p.y,
                            z = p.z,
                            fwdX = sin(rYawD).toFloat(),
                            fwdZ = -cos(rYawD).toFloat(),
                            reducedMode = fxReduced
                        )
                    }
                }
                val remoteSpec = WeaponVisualRegistry.resolveForIndex(networkManager.getPlayerWeaponIndex(p.id))
                val remoteFirearm = WeaponVisualRegistry.isFirearmMesh(remoteSpec.meshId)
                val remoteHasFlash = WeaponVisualRegistry.hasMuzzleFlashMesh(remoteSpec.meshId)
                val remoteEjectsShell = allowShells && WeaponVisualRegistry.ejectsCasingsMesh(remoteSpec.meshId)
                val remoteIsProjectile = WeaponVisualRegistry.isProjectileMesh(remoteSpec.meshId)
                if (p.fired && !remotePrevFired[i] && remoteFirearm &&
                    (remoteEjectsShell || (allowImpactsTracers && !fxReduced) || remoteIsProjectile)
                ) {
                    spawnRemoteShotEffects(p, remoteAnimators[i].weaponMatrix, remoteSpec, remoteEjectsShell, allowImpactsTracers && !fxReduced)
                }
                remotePrevFired[i] = p.fired
                playerRigRenderer.drawThirdPersonWeapon(
                    handWeaponMatrix = remoteAnimators[i].weaponMatrix,
                    spec = remoteSpec,
                    muzzleFlash = allowMuzzleFlash && remoteHasFlash && p.fired,
                    vpMatrix = vpMatrix,
                    weaponModelHandle = weaponModelHandle,
                    weaponMvpHandle = weaponMvpHandle,
                    weaponTintHandle = weaponTintHandle,
                    weaponPosHandle = weaponPosHandle,
                    weaponNormalHandle = weaponNormalHandle,
                    weaponColorHandle = weaponColorHandle,
                    weaponProgramHandle = weaponProgramHandle,
                    fxProgramHandle = fxProgramHandle,
                    fxMvpHandle = fxMvpHandle,
                    fxColorScaleHandle = fxColorScaleHandle,
                    fxPosHandle = fxPosHandle,
                    fxColorHandle = fxColorHandle,
                    muzzleFlashIntensity = 0.85f
                )
            }
            if (anyRemoteSliding && emitRemoteSlideFx) {
                remoteSlideFxTimer = SLIDE_FX_INTERVAL_SEC
            } else if (!anyRemoteSliding) {
                remoteSlideFxTimer = 0f
            }
        }
        if (renderThirdPerson &&
            !isLocalDead &&
            localLife == PlayerLifeState.ALIVE.code &&
            !isDeathMeshHidden(localId, nowMs)
        ) {
            playerRigRenderer.drawThirdPersonWeapon(
                handWeaponMatrix = localAnimator.weaponMatrix,
                spec = localWeaponSpec,
                muzzleFlash = localFlashIntensity > 0f,
                vpMatrix = vpMatrix,
                weaponModelHandle = weaponModelHandle,
                weaponMvpHandle = weaponMvpHandle,
                weaponTintHandle = weaponTintHandle,
                weaponPosHandle = weaponPosHandle,
                weaponNormalHandle = weaponNormalHandle,
                weaponColorHandle = weaponColorHandle,
                weaponProgramHandle = weaponProgramHandle,
                fxProgramHandle = fxProgramHandle,
                fxMvpHandle = fxMvpHandle,
                fxColorScaleHandle = fxColorScaleHandle,
                fxPosHandle = fxPosHandle,
                fxColorHandle = fxColorHandle,
                muzzleFlashIntensity = localFlashIntensity
            )
        }

        if (allowShells) {
            combatEffectsPool.drawCasings(
                vpMatrix = vpMatrix,
                weaponModelHandle = weaponModelHandle,
                weaponMvpHandle = weaponMvpHandle,
                weaponTintHandle = weaponTintHandle,
                weaponPosHandle = weaponPosHandle,
                weaponNormalHandle = weaponNormalHandle,
                weaponColorHandle = weaponColorHandle
            )
        }

        if (projectilePool.hasAnyActive()) {
            drawActiveProjectiles()
        }

        GLES20.glDisableVertexAttribArray(weaponColorHandle)
        GLES20.glDisableVertexAttribArray(weaponNormalHandle)
        GLES20.glDisableVertexAttribArray(weaponPosHandle)

        // --- PASADA 3C: Cubitos de desintegración de muerte con paleta de skin ---
        if (combatEffectsPool.hasActiveDeathCubes() && solidProgramHandle != 0) {
            GLES20.glUseProgram(solidProgramHandle)
            GLES20.glUniform3f(solidLightDirHandle, lightDirX, lightDirY, lightDirZ)
            GLES20.glUniform3f(solidAmbientHandle, ambR, ambG, ambB)
            GLES20.glUniform3f(solidSunColorHandle, sunR, sunG, sunB)
            GLES20.glUniform3f(solidFogColorHandle, fogR, fogG, fogB)
            GLES20.glUniform1f(solidFogStartHandle, fogStart)
            GLES20.glUniform1f(solidFogEndHandle, fogEnd)
            GLES20.glEnableVertexAttribArray(solidPosHandle)
            GLES20.glEnableVertexAttribArray(solidNormalHandle)
            combatEffectsPool.drawDeathCubes(
                vpMatrix = vpMatrix,
                solidModelHandle = solidModelHandle,
                solidMvpHandle = solidMvpHandle,
                solidColorHandle = solidColorHandle,
                solidAlphaHandle = solidAlphaHandle,
                solidPosHandle = solidPosHandle,
                solidNormalHandle = solidNormalHandle
            )
            GLES20.glDisableVertexAttribArray(solidNormalHandle)
            GLES20.glDisableVertexAttribArray(solidPosHandle)
        }

        // --- PASADA 3A: Trazadores cortos e impactos (chispas aditivas + polvo) ---
        if (allowImpactsTracers) {
            combatEffectsPool.drawEffects(
                vpMatrix = vpMatrix,
                fxProgramHandle = fxProgramHandle,
                fxMvpHandle = fxMvpHandle,
                fxColorScaleHandle = fxColorScaleHandle,
                fxPosHandle = fxPosHandle,
                fxColorHandle = fxColorHandle
            )
        }

        // --- PASADA 3B (opcional): Wireframe de las 10 hitboxes OBB para depuración ---
        if (debugHitboxesEnabled) {
            drawDebugHitboxes(isOffline, localId, renderThirdPerson)
        }

        // --- PASADA 4: Viewmodel FPS (brazos Minecraft + arma modular) o mira óptica de francotirador ---
        if (!renderThirdPerson && !isLocalDead && !deathSpectatorState.spectatorActive && localLife == PlayerLifeState.ALIVE.code) {
            val localIsSniper = WeaponVisualRegistry.isSniperMesh(localWeaponSpec.meshId)
            val sniperScopeEngaged = isAdsActive &&
                localIsSniper &&
                adsBlend >= SNIPER_SCOPE_THRESHOLD &&
                swapAnimTimer <= 0.02f
            if (sniperScopeEngaged) {
                sniperScopeOverlayRenderer.draw(aspectRatio, 1.0f)
            } else {
                val shotCycleProgress = if (fireCooldown > 0f && weaponCooldownSec > 0.05f) {
                    (fireCooldown / weaponCooldownSec).coerceIn(0f, 1f)
                } else {
                    0f
                }
                val reloadProgress = if (snapReloading && snapReloadSlot == activeSlot && snapReloadDurMs > 0L) {
                    ((nowElapsedMs - snapReloadStartMs).toFloat() / snapReloadDurMs.toFloat()).coerceIn(0f, 1f)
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
                muzzleFlash = localFlashIntensity > 0f,
                shieldActive = networkManager.localShieldActive,
                shieldPulse = shieldPulse,
                projectionMatrix = vmProjectionMatrix,
                rigProgramHandle = rigProgramHandle,
                rigMvpHandle = rigMvpHandle,
                rigModelHandle = rigModelHandle,
                rigLightDirHandle = rigLightDirHandle,
                rigTextureHandle = rigTextureHandle,
                rigTintHandle = rigTintHandle,
                rigPosHandle = rigPosHandle,
                rigNormalHandle = rigNormalHandle,
                rigTexCoordHandle = rigTexCoordHandle,
                rigTeamGlowHandle = rigTeamGlowHandle,
                weaponProgramHandle = weaponProgramHandle,
                weaponMvpHandle = weaponMvpHandle,
                weaponModelHandle = weaponModelHandle,
                weaponLightDirHandle = weaponLightDirHandle,
                weaponTintHandle = weaponTintHandle,
                weaponPosHandle = weaponPosHandle,
                weaponNormalHandle = weaponNormalHandle,
                weaponColorHandle = weaponColorHandle,
                shotCycleProgress = shotCycleProgress,
                hitEventSeq = networkManager.hitEventSeq,
                fxProgramHandle = fxProgramHandle,
                fxMvpHandle = fxMvpHandle,
                fxColorScaleHandle = fxColorScaleHandle,
                fxPosHandle = fxPosHandle,
                fxColorHandle = fxColorHandle,
                    muzzleFlashIntensity = localFlashIntensity,
                    muzzleFlashRollDeg = localMuzzleFlashRollDeg,
                    extraRecoilZ = vmKickZ,
                    extraRecoilPitchDeg = vmKickPitchDeg,
                    extraRecoilX = vmKickX,
                    slideBlend = movementController.slideBlend,
                    slideRollSign = movementController.slideRollSign,
                    isPlating = localPlatingActive,
                    platingProgress = networkManager.localPlatingProgress,
                    isHeavyBlocked = localHeavyBlocked,
                    reloadProgress = reloadProgress,
                    isReviving = localRevivingActive,
                    reviveProgress = localReviveProgress,
                    isBeingRevived = localBeingRevived
                )
            }
        }

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        } // end !skipSceneRender

        // Limitador de FPS (30 / 60 FPS); en 90 FPS VSync/EGL marca el ritmo sin jitter de Thread.sleep
        val targetFrameNanos = minFrameTimeNanos
        if (targetFrameNanos > 0L) {
            val frameElapsedNanos = System.nanoTime() - nowNanos
            val remainNanos = targetFrameNanos - frameElapsedNanos
            // Margen de 2 ms para evitar que la latencia del scheduler se pase del VSync
            if (remainNanos > 2_500_000L) {
                val sleepNanos = remainNanos - 2_000_000L
                try {
                    Thread.sleep(sleepNanos / 1_000_000L, (sleepNanos % 1_000_000L).toInt())
                } catch (_: InterruptedException) {
                }
            }
        }
    }

    private fun drawShadowAt(
        x: Float,
        z: Float,
        surfaceY: Float = 0f,
        yawRad: Float = 0f,
        isSliding: Boolean = false
    ) {
        Matrix.setIdentityM(modelMatrix, 0)
        val yOffset = if (isSliding) 0.022f else 0.015f
        Matrix.translateM(modelMatrix, 0, x, surfaceY + yOffset, z)
        if (isSliding) {
            Matrix.rotateM(modelMatrix, 0, -yawRad * RAD_TO_DEG, 0f, 1f, 0f)
            Matrix.scaleM(modelMatrix, 0, 1.12f, 1.0f, 1.62f)
        }
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(solidModelHandle, 1, false, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(solidMvpHandle, 1, false, mvpMatrix, 0)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, SHADOW_VERTEX_COUNT)
    }

    private fun syncOfflineBotDifficulty(activeBotCount: Int) {
        val targetDiff = PracticeBotAi.BotDifficulty.fromCode(practiceBotDifficultyCode)
        for (bIdx in 0 until activeBotCount) {
            val ai = practiceBotAis[bIdx]
            if (ai.difficulty == targetDiff) continue
            val bot = offlineTargets[bIdx]
            val wasForced = ai.difficulty.profile.forcedWeaponIndex >= 0
            ai.setDifficulty(targetDiff)
            val nextWeapon = ai.resolveLoadoutForDifficultyChange(
                wasForced = wasForced,
                botIndex = bIdx
            )
            if (nextWeapon != bot.weaponIndex) {
                bot.weaponIndex = nextWeapon
                networkManager.setOfflineBotWeaponIndex(nextWeapon, bot.id)
                offlineBotMuzzleFlashes[bIdx] = 0f
            }
        }
    }

    private fun updateOfflineTargets(
        activeBotCount: Int,
        dt: Float,
        nowMs: Long,
        combatActive: Boolean = true
    ) {
        val localLife = networkManager.localLifeState
        val playerTargetable = networkManager.localHp > 0 &&
            localLife != PlayerLifeState.ELIMINATED.code
        val playerTeam = networkManager.localTeam
        val allowsTeams = networkManager.gameMode.allowsTeams
        val roundBasedNoRespawn = networkManager.gameMode.isRoundBased && !networkManager.isOfflineTeamRespawn

        for (bIdx in 0 until activeBotCount) {
            val bot = offlineTargets[bIdx]
            val ai = practiceBotAis[bIdx]
            val anim = offlineAnimators[bIdx]
            ai.fireEnabled = practiceBotFireEnabled && combatActive
            ai.reloadTimeScale = practiceBotReloadScale

            if (networkManager.consumeOfflineBotRoundReset(bot, bot.id)) {
                val resetWeapon = ai.restoreLoadoutOnRespawn()
                bot.weaponIndex = resetWeapon
                networkManager.setOfflineBotWeaponIndex(resetWeapon, bot.id)
                offlineBotHasLastDeath[bIdx] = false
                offlineBotLastSpawnIdx[bIdx] = -1
                offlinePlatingProgress[bIdx] = 0f
                anim.reset()
                offlineBotMuzzleFlashes[bIdx] = 0f
                if (bot.id in 0 until deathMeshHideUntilMs.size) {
                    deathMeshHideUntilMs[bot.id] = 0L
                }
                damageFxState.clearThirdPersonPlayer(bot.id)
                networkManager.updateOfflineBotStatus(
                    hp = bot.hp,
                    shieldActive = bot.shieldActive,
                    lifeState = bot.lifeState,
                    posture = bot.posture,
                    x = bot.x,
                    y = bot.y,
                    z = bot.z,
                    yaw = bot.yaw,
                    pitch = bot.pitch,
                    slideProgress = 0f,
                    botId = bot.id
                )
                continue
            }

            if (networkManager.syncOfflineBotVital(bot, bot.id)) {
                offlineBotLastDeathX[bIdx] = bot.x
                offlineBotLastDeathZ[bIdx] = bot.z
                offlineBotHasLastDeath[bIdx] = true
            }

            if (!combatActive) {
                bot.fired = false
                bot.isPlating = false
                continue
            }

            if (roundBasedNoRespawn) {
                if (bot.lifeState == PlayerLifeState.ELIMINATED.code || bot.hp <= 0) {
                    bot.fired = false
                    continue
                }
                if (bot.lifeState == PlayerLifeState.KNOCKED.code) {
                    bot.fired = false
                    SpawnManager.cancelShield(bot)
                    ai.stepKnockedCrawl(
                        bot = bot,
                        playerX = playerX,
                        playerZ = playerZ,
                        playerTeam = playerTeam,
                        playerLifeState = localLife,
                        bots = offlineTargets,
                        botCount = activeBotCount,
                        dt = dt,
                        mapId = activeMapId
                    )
                    networkManager.updateOfflineBotStatus(
                        hp = bot.hp,
                        shieldActive = false,
                        lifeState = bot.lifeState,
                        posture = PlayerState.POSTURE_KNOCKED,
                        x = bot.x,
                        y = bot.y,
                        z = bot.z,
                        yaw = bot.yaw,
                        pitch = bot.pitch,
                        slideProgress = 0f,
                        botId = bot.id,
                        wantRevive = false
                    )
                    continue
                }
            } else if (bot.hp <= 0) {
                if (!offlineBotHasLastDeath[bIdx]) {
                    offlineBotLastDeathX[bIdx] = bot.x
                    offlineBotLastDeathZ[bIdx] = bot.z
                    offlineBotHasLastDeath[bIdx] = true
                }
                bot.fired = false
                bot.respawnTimer -= dt
                if (bot.respawnTimer <= 0f) {
                    val chosenSpawnIdx = SpawnManager.selectSafeBotRespawn(
                        mode = networkManager.gameMode,
                        botTeam = bot.team,
                        hasLastDeath = offlineBotHasLastDeath[bIdx],
                        lastDeathX = offlineBotLastDeathX[bIdx],
                        lastDeathZ = offlineBotLastDeathZ[bIdx],
                        lastSpawnIndex = offlineBotLastSpawnIdx[bIdx],
                        playerX = playerX,
                        playerZ = playerZ,
                        bots = offlineTargets,
                        botCount = activeBotCount,
                        selfIndex = bIdx,
                        seedCounter = (++offlineBotRespawnSeed) + bIdx * 5,
                        outSpawn = botRespawnScratch,
                        mapId = activeMapId,
                        playerTeam = playerTeam
                    )
                    offlineBotLastSpawnIdx[bIdx] = chosenSpawnIdx
                    bot.x = botRespawnScratch[0]
                    bot.y = 0f
                    bot.z = botRespawnScratch[1]
                    bot.yaw = botRespawnScratch[2]
                    bot.pitch = 0f

                    val respawnWeapon = ai.restoreLoadoutOnRespawn()
                    bot.active = true
                    bot.hp = PlayerState.MAX_HP
                    bot.armor = 0
                    bot.isPlating = false
                    bot.respawnTimer = 0f
                    bot.burnTimeLeft = 0f
                    bot.burnTickAccum = 0f
                    bot.lifeState = PlayerLifeState.ALIVE.code
                    bot.posture = PlayerState.POSTURE_STAND
                    bot.slideProgress = 0f
                    bot.fired = false
                    bot.weaponIndex = respawnWeapon
                    networkManager.setOfflineBotWeaponIndex(respawnWeapon, bot.id)
                    SpawnManager.activateShield(bot, nowMs)
                    if (bot.id in 0 until deathMeshHideUntilMs.size) {
                        deathMeshHideUntilMs[bot.id] = 0L
                    }
                    damageFxState.clearThirdPersonPlayer(bot.id)
                    networkManager.updateOfflineBotStatus(
                        hp = PlayerState.MAX_HP,
                        shieldActive = true,
                        lifeState = PlayerLifeState.ALIVE.code,
                        posture = PlayerState.POSTURE_STAND,
                        x = bot.x,
                        y = bot.y,
                        z = bot.z,
                        yaw = bot.yaw,
                        pitch = bot.pitch,
                        slideProgress = 0f,
                        botId = bot.id
                    )
                    offlinePlatingProgress[bIdx] = 0f
                    anim.reset()
                    offlineBotMuzzleFlashes[bIdx] = 0f
                }
                continue
            }

            val prevBotWeapon = bot.weaponIndex
            ai.step(
                bot = bot,
                playerX = playerX,
                playerY = playerY,
                playerZ = playerZ,
                playerPosture = localPosture,
                playerAlive = playerTargetable,
                dt = dt,
                mapId = activeMapId,
                maxRenderHitDist = cameraFarPlane,
                nowMs = nowMs,
                playerTeam = playerTeam,
                playerLifeState = localLife,
                bots = offlineTargets,
                botCount = activeBotCount,
                allowsTeams = allowsTeams,
                gameMode = networkManager.gameMode,
                playerHp = networkManager.localHp
            )
            if (bot.weaponIndex != prevBotWeapon) {
                networkManager.setOfflineBotWeaponIndex(bot.weaponIndex, bot.id)
                offlineBotMuzzleFlashes[bIdx] = 0f
            }
            networkManager.updateOfflineBotStatus(
                hp = bot.hp,
                shieldActive = bot.shieldActive,
                lifeState = bot.lifeState,
                posture = bot.posture,
                x = bot.x,
                y = bot.y,
                z = bot.z,
                yaw = bot.yaw,
                pitch = bot.pitch,
                slideProgress = if (bot.posture == PlayerState.POSTURE_SLIDE) bot.slideProgress else 0f,
                botId = bot.id,
                wantRevive = ai.wantRevive,
                wantPlating = ai.wantPlating
            )
        }
    }

    private fun resolveOfflineBotShot(
        botIdx: Int,
        nowMs: Long,
        allowMuzzleFlash: Boolean,
        allowShells: Boolean,
        allowImpactsTracers: Boolean,
        fxReduced: Boolean,
        listenerSinYaw: Float,
        listenerCosYaw: Float
    ) {
        val bot = offlineTargets[botIdx]
        val ai = practiceBotAis[botIdx]
        val anim = offlineAnimators[botIdx]
        val weapons = WeaponCatalog.ALL_WEAPONS
        val botWeaponDef = if (bot.weaponIndex in weapons.indices) weapons[bot.weaponIndex] else null
        if (!isPaused && !audioFocusLost) {
            SoundManager.playRemoteWeaponShot(
                weaponDef = botWeaponDef,
                dx = bot.x - playerX,
                dz = bot.z - playerZ,
                listenerSinYaw = listenerSinYaw,
                listenerCosYaw = listenerCosYaw
            )
        }
        val botSpec = WeaponVisualRegistry.resolveForIndex(bot.weaponIndex)
        val botHasFlash = allowMuzzleFlash && WeaponVisualRegistry.hasMuzzleFlashMesh(botSpec.meshId)
        val botEjectsShells = allowShells &&
            !ai.activeWeaponIsMelee &&
            WeaponVisualRegistry.ejectsCasingsMesh(botSpec.meshId)
        offlineBotMuzzleFlashes[botIdx] = if (botHasFlash) MUZZLE_FLASH_DURATION_SEC else 0f
        val dirX = ai.shotDirX
        val dirY = ai.shotDirY
        val dirZ = ai.shotDirZ
        val eyeX = bot.x
        val eyeY = bot.y + PlayerState.EYE_HEIGHT
        val eyeZ = bot.z
        val maxShotRange = CombatSystem.effectiveHitRange(ai.activeWeaponEffectiveRange, cameraFarPlane)
        val pelletCount = if (ai.activeWeaponIsMelee) 1 else ai.activeWeaponPelletCount

        val sinYaw = sin(bot.yaw.toDouble()).toFloat()
        val cosYaw = cos(bot.yaw.toDouble()).toFloat()
        val cosPitch = cos(bot.pitch.toDouble()).toFloat()
        val sinPitch = sin(bot.pitch.toDouble()).toFloat()
        val rightX = cosYaw
        val rightZ = sinYaw
        val upX = -sinYaw * sinPitch
        val upY = cosPitch
        val upZ = cosYaw * sinPitch

        var muzzleX = eyeX
        var muzzleY = eyeY
        var muzzleZ = eyeZ
        val botProjSpeed = ai.activeWeaponProjectileSpeedMps
        val botProjGravity = ai.activeWeaponProjectileGravity
        if (botEjectsShells || allowImpactsTracers || botProjSpeed > 0f) {
            playerRigRenderer.computeThirdPersonWeaponWorldMatrix(
                anim.weaponMatrix,
                botSpec,
                tpWeaponScratchMatrix
            )
            if (botEjectsShells) {
                WeaponVisualRegistry.writeEjectOffset(botSpec.meshId, ejectLocalScratch)
                localVec4Scratch[0] = ejectLocalScratch[0]
                localVec4Scratch[1] = ejectLocalScratch[1]
                localVec4Scratch[2] = ejectLocalScratch[2]
                localVec4Scratch[3] = 1f
                Matrix.multiplyMV(outVec4Scratch, 0, tpWeaponScratchMatrix, 0, localVec4Scratch, 0)
                combatEffectsPool.spawnShell(
                    x = outVec4Scratch[0], y = outVec4Scratch[1], z = outVec4Scratch[2],
                    rightX = rightX, rightY = 0f, rightZ = rightZ,
                    upX = upX, upY = upY, upZ = upZ,
                    fwdX = dirX, fwdY = dirY, fwdZ = dirZ,
                    isShotgun = WeaponVisualRegistry.isShotgunMesh(botSpec.meshId),
                    yawRad = bot.yaw
                )
            }
            if ((allowImpactsTracers || botProjSpeed > 0f) && !ai.activeWeaponIsMelee) {
                localVec4Scratch[0] = botSpec.muzzleOffsetX
                localVec4Scratch[1] = botSpec.muzzleOffsetY
                localVec4Scratch[2] = botSpec.muzzleOffsetZ
                localVec4Scratch[3] = 1f
                Matrix.multiplyMV(outVec4Scratch, 0, tpWeaponScratchMatrix, 0, localVec4Scratch, 0)
                muzzleX = outVec4Scratch[0]
                muzzleY = outVec4Scratch[1]
                muzzleZ = outVec4Scratch[2]
            }
        }

        if (pelletCount == 1 && !ai.activeWeaponIsMelee && botProjSpeed > 0f && projectilePool.enabled) {
            val spawned = projectilePool.spawn(
                originX = eyeX,
                originY = eyeY,
                originZ = eyeZ,
                dirX = dirX,
                dirY = dirY,
                dirZ = dirZ,
                speedMps = botProjSpeed,
                gravity = botProjGravity,
                maxRange = maxShotRange,
                weaponIndex = ai.activeWeaponIndex,
                baseDamage = ai.activeWeaponDamage,
                shooterId = bot.id,
                fromBot = true,
                cosmeticOnly = false,
                muzzleX = muzzleX,
                muzzleY = muzzleY,
                muzzleZ = muzzleZ
            )
            if (spawned) return
        }

        val activeMode = networkManager.gameMode
        val localTeam = networkManager.localTeam
        val activeBotCount = practiceBotCount
        val highPresence = WeaponVisualRegistry.isHighPresenceTracerMesh(botSpec.meshId)
        for (pIdx in 0 until pelletCount) {
            val px: Float
            val py: Float
            val pz: Float
            if (pelletCount > 1) {
                spreadRngState = CombatSystem.writePelletDirection(
                    baseDirX = dirX,
                    baseDirY = dirY,
                    baseDirZ = dirZ,
                    rightX = rightX,
                    rightY = 0f,
                    rightZ = rightZ,
                    upX = upX,
                    upY = upY,
                    upZ = upZ,
                    spreadDeg = ai.activeShotSpreadDeg,
                    rngState = spreadRngState,
                    outDir = pelletDirScratch
                )
                px = pelletDirScratch[0]
                py = pelletDirScratch[1]
                pz = pelletDirScratch[2]
            } else {
                px = dirX
                py = dirY
                pz = dirZ
            }

            val worldDist = ArenaCollider.raycastWorldWithNormal(
                eyeX, eyeY, eyeZ,
                px, py, pz,
                maxShotRange,
                worldImpactNormalScratch,
                activeMapId
            )
            botRaycastHit.reset(worldDist)

            val canHitPlayer = GameMode.canAttackTarget(activeMode, bot.id, bot.team, 0, localTeam) &&
                networkManager.localHp > 0 &&
                networkManager.localLifeState != PlayerLifeState.ELIMINATED.code
            if (canHitPlayer) {
                PlayerHitboxRig.raycastAgainstAnimator(
                    eyeX, eyeY, eyeZ,
                    px, py, pz,
                    0,
                    localAnimator,
                    localArmModel,
                    botRaycastHit
                )
            }
            for (otherIdx in 0 until activeBotCount) {
                if (otherIdx == botIdx) continue
                val other = offlineTargets[otherIdx]
                if (!other.active || other.hp <= 0 || other.lifeState == PlayerLifeState.ELIMINATED.code) {
                    continue
                }
                if (!GameMode.canAttackTarget(activeMode, bot.id, bot.team, other.id, other.team)) {
                    continue
                }
                PlayerHitboxRig.raycastAgainstAnimator(
                    eyeX, eyeY, eyeZ,
                    px, py, pz,
                    other.id,
                    offlineAnimators[otherIdx],
                    ArmModel.CLASSIC,
                    botRaycastHit
                )
            }

            val didHitTarget = botRaycastHit.hit
            if (didHitTarget) {
                val hitId = botRaycastHit.targetId
                if (hitId == 0) {
                    val finalDmg = CombatSystem.applyZoneDamage(
                        botRaycastHit,
                        ai.activeWeaponDamage,
                        networkManager.localShieldActive
                    )
                    if (finalDmg > 0) {
                        val hitRelX = (eyeX + px * botRaycastHit.distance) - playerX
                        val hitRelY = (eyeY + py * botRaycastHit.distance) - playerY
                        val hitRelZ = (eyeZ + pz * botRaycastHit.distance) - playerZ
                        networkManager.applyOfflinePlayerHit(
                            damage = finalDmg,
                            weaponIndex = ai.activeWeaponIndex,
                            isHeadshot = botRaycastHit.zone.isHead,
                            isMelee = ai.activeWeaponIsMelee,
                            relX = hitRelX,
                            relY = hitRelY,
                            relZ = hitRelZ,
                            attackerBotId = bot.id
                        )
                    }
                } else if (hitId in 1..activeBotCount) {
                    val victimIdx = hitId - 1
                    val victimBot = offlineTargets[victimIdx]
                    val victimShield = SpawnManager.hasActiveShield(victimBot, nowMs)
                    val finalDmg = CombatSystem.applyZoneDamage(
                        botRaycastHit,
                        ai.activeWeaponDamage,
                        victimShield
                    )
                    if (finalDmg > 0) {
                        val hitRelX = (eyeX + px * botRaycastHit.distance) - victimBot.x
                        val hitRelY = (eyeY + py * botRaycastHit.distance) - victimBot.y
                        val hitRelZ = (eyeZ + pz * botRaycastHit.distance) - victimBot.z
                        networkManager.applyOfflineBotHit(
                            damage = finalDmg,
                            weaponIndex = ai.activeWeaponIndex,
                            isHeadshot = botRaycastHit.zone.isHead,
                            isMelee = ai.activeWeaponIsMelee,
                            relX = hitRelX,
                            relY = hitRelY,
                            relZ = hitRelZ,
                            botX = victimBot.x,
                            botY = victimBot.y,
                            botZ = victimBot.z,
                            botPosture = victimBot.posture,
                            botId = victimBot.id,
                            attackerId = bot.id
                        )
                        networkManager.syncOfflineBotVital(victimBot, victimBot.id)
                        if ((!networkManager.gameMode.isRoundBased || networkManager.isOfflineTeamRespawn) &&
                            victimBot.hp <= 0
                        ) {
                            offlineBotLastDeathX[victimIdx] = victimBot.x
                            offlineBotLastDeathZ[victimIdx] = victimBot.z
                            offlineBotHasLastDeath[victimIdx] = true
                            victimBot.respawnTimer = PlayerState.RESPAWN_SECONDS
                            SpawnManager.cancelShield(victimBot)
                        }
                    }
                }
            }

            if (allowImpactsTracers && !ai.activeWeaponIsMelee && botProjSpeed <= 0f && (!fxReduced || pIdx < 3)) {
                val endDist = if (didHitTarget) botRaycastHit.distance else worldDist
                val hitX = eyeX + px * endDist
                val hitY = eyeY + py * endDist
                val hitZ = eyeZ + pz * endDist
                combatEffectsPool.spawnTracer(
                    startX = muzzleX, startY = muzzleY, startZ = muzzleZ,
                    endX = hitX, endY = hitY, endZ = hitZ,
                    highPresence = highPresence
                )
                if (!didHitTarget && worldDist < maxShotRange) {
                    combatEffectsPool.spawnImpact(
                        hitX = hitX, hitY = hitY, hitZ = hitZ,
                        nx = worldImpactNormalScratch[0],
                        ny = worldImpactNormalScratch[1],
                        nz = worldImpactNormalScratch[2],
                        reducedMode = fxReduced
                    )
                }
            }
        }
    }

    private fun drawDebugHitboxes(isOffline: Boolean, localId: Int, renderThirdPerson: Boolean) {
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        GLES20.glUseProgram(wireProgramHandle)
        GLES20.glEnableVertexAttribArray(wirePosHandle)
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)

        if (isOffline) {
            val activeBotCount = practiceBotCount
            for (bIdx in 0 until activeBotCount) {
                val bot = offlineTargets[bIdx]
                if (!bot.active || bot.hp <= 0 || bot.lifeState == PlayerLifeState.ELIMINATED.code) continue
                PlayerHitboxRig.drawDebugWireframe(
                    offlineAnimators[bIdx], ArmModel.CLASSIC, vpMatrix,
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
        if (renderThirdPerson && networkManager.localHp > 0 && networkManager.localLifeState != PlayerLifeState.ELIMINATED.code) {
            PlayerHitboxRig.drawDebugWireframe(
                localAnimator, localArmModel, vpMatrix,
                wirePosHandle, wireMvpHandle, wireColorHandle
            )
        }

        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDisableVertexAttribArray(wirePosHandle)
    }

    private fun resolveAttackRaycastAndHit(
        eyeY: Float,
        isOffline: Boolean,
        netActive: Boolean,
        localId: Int,
        nowMs: Long,
        sendMissReport: Boolean,
        dirX: Float = lookDirX,
        dirY: Float = lookDirY,
        dirZ: Float = lookDirZ
    ): Boolean {
        val maxShotRange = CombatSystem.effectiveHitRange(weaponEffectiveRange, cameraFarPlane)
        val didHit = performShotRaycast(
            playerX, eyeY, playerZ,
            dirX, dirY, dirZ,
            isOffline, localId,
            maxShotRange
        )
        if (didHit) {
            applyLocalShotHitResult(
                hit = raycastHit,
                weaponBaseDamage = weaponDamage,
                weaponCatalogIndex = slotCatalogIndices[activeSlot],
                isWeaponMelee = weaponIsMelee,
                isOffline = isOffline,
                netActive = netActive,
                nowMs = nowMs,
                shotOriginX = playerX,
                shotOriginY = eyeY,
                shotOriginZ = playerZ,
                shotDirX = dirX,
                shotDirY = dirY,
                shotDirZ = dirZ
            )
            return true
        } else if (sendMissReport && !isOffline && netActive) {
            networkManager.recordLocalShot(
                NetworkManager.NO_TARGET,
                weaponDamage,
                HitboxZone.NONE,
                slotCatalogIndices[activeSlot]
            )
        }
        return false
    }

    private fun applyLocalShotHitResult(
        hit: PlayerHitboxRig.RaycastHit,
        weaponBaseDamage: Int,
        weaponCatalogIndex: Int,
        isWeaponMelee: Boolean,
        isOffline: Boolean,
        netActive: Boolean,
        nowMs: Long,
        shotOriginX: Float,
        shotOriginY: Float,
        shotOriginZ: Float,
        shotDirX: Float,
        shotDirY: Float,
        shotDirZ: Float
    ) {
        val tid = hit.targetId
        val targetBotIdx = if (isOffline && tid in 1..practiceBotCount) tid - 1 else -1
        val targetShielded = if (isOffline) {
            targetBotIdx >= 0 && SpawnManager.hasActiveShield(offlineTargets[targetBotIdx], nowMs)
        } else {
            tid in 0 until PlayerState.MAX_PLAYERS && renderPlayers[tid].shieldActive
        }
        val finalDmg = CombatSystem.applyZoneDamage(hit, weaponBaseDamage, targetShielded)
        val hitWorldX = shotOriginX + shotDirX * hit.distance
        val hitWorldY = shotOriginY + shotDirY * hit.distance
        val hitWorldZ = shotOriginZ + shotDirZ * hit.distance
        if (isOffline) {
            if (targetBotIdx >= 0) {
                val bot = offlineTargets[targetBotIdx]
                if (targetShielded &&
                    bot.active &&
                    bot.hp > 0 &&
                    bot.lifeState == PlayerLifeState.ALIVE.code
                ) {
                    networkManager.triggerLocalHitMarker(HitKind.SHIELD)
                } else if (finalDmg > 0) {
                    val hitKind = if (hit.zone.isHead) HitKind.HEAD else HitKind.BODY
                    val relX = hitWorldX - bot.x
                    val relY = hitWorldY - bot.y
                    val relZ = hitWorldZ - bot.z
                    val dealt = networkManager.applyOfflineBotHit(
                        damage = finalDmg,
                        weaponIndex = weaponCatalogIndex,
                        isHeadshot = hit.zone.isHead,
                        isMelee = isWeaponMelee,
                        relX = relX,
                        relY = relY,
                        relZ = relZ,
                        botX = bot.x,
                        botY = bot.y,
                        botZ = bot.z,
                        botPosture = bot.posture,
                        botId = bot.id
                    )
                    networkManager.syncOfflineBotVital(bot, bot.id)
                    if ((!networkManager.gameMode.isRoundBased || networkManager.isOfflineTeamRespawn) && bot.hp <= 0) {
                        offlineBotLastDeathX[targetBotIdx] = bot.x
                        offlineBotLastDeathZ[targetBotIdx] = bot.z
                        offlineBotHasLastDeath[targetBotIdx] = true
                        bot.respawnTimer = PlayerState.RESPAWN_SECONDS
                        SpawnManager.cancelShield(bot)
                    }
                    if (dealt > 0) {
                        networkManager.triggerLocalHitMarker(hitKind)
                    }
                }
            }
        } else if (netActive) {
            var relX = 0f
            var relY = 1.15f
            var relZ = 0f
            var hasOffset = false
            if (tid in 0 until PlayerState.MAX_PLAYERS && renderPlayers[tid].active) {
                val victim = renderPlayers[tid]
                relX = hitWorldX - victim.x
                relY = hitWorldY - victim.y
                relZ = hitWorldZ - victim.z
                hasOffset = true
            }
            networkManager.recordLocalShot(
                hitTargetId = hit.targetId,
                baseDamage = weaponBaseDamage,
                hitZone = hit.zone,
                weaponIndex = weaponCatalogIndex,
                relHitX = relX,
                relHitY = relY,
                relHitZ = relZ,
                hasHitOffset = hasOffset
            )
        }
    }

    private fun stepProjectiles(
        dt: Float,
        isOffline: Boolean,
        netActive: Boolean,
        localId: Int,
        nowMs: Long,
        allowImpacts: Boolean,
        fxReduced: Boolean
    ) {
        if (dt <= 0f) return
        val maxSlots = CombatSystem.ProjectilePool.MAX_PROJECTILES
        for (i in 0 until maxSlots) {
            if (!projectilePool.active[i]) continue
            val px = projectilePool.posX[i]
            val py = projectilePool.posY[i]
            val pz = projectilePool.posZ[i]
            val vx = projectilePool.velX[i]
            val vyNew = projectilePool.velY[i] - projectilePool.gravities[i] * dt
            val vz = projectilePool.velZ[i]

            val nx = px + vx * dt
            val ny = py + vyNew * dt
            val nz = pz + vz * dt
            val sdx = nx - px
            val sdy = ny - py
            val sdz = nz - pz
            val segLen = sqrt(sdx * sdx + sdy * sdy + sdz * sdz)
            val remaining = projectilePool.maxRanges[i] - projectilePool.traveledDists[i]
            if (remaining <= 0.001f || segLen <= 1e-6f) {
                if (!projectilePool.isFromBot[i] && !projectilePool.isCosmetic[i] && !isOffline && netActive) {
                    networkManager.recordLocalShot(
                        NetworkManager.NO_TARGET,
                        projectilePool.baseDamages[i],
                        HitboxZone.NONE,
                        projectilePool.weaponIndices[i]
                    )
                }
                projectilePool.active[i] = false
                continue
            }

            val sweepLen = if (segLen < remaining) segLen else remaining
            val invSeg = 1f / segLen
            val dirX = sdx * invSeg
            val dirY = sdy * invSeg
            val dirZ = sdz * invSeg

            val worldDist = ArenaCollider.raycastWorldWithNormal(
                px, py, pz,
                dirX, dirY, dirZ,
                sweepLen,
                worldImpactNormalScratch,
                activeMapId
            )
            projRaycastHit.reset(worldDist)

            var hitCharacter = false
            if (!projectilePool.isCosmetic[i]) {
                if (projectilePool.isFromBot[i]) {
                    val shooterId = projectilePool.shooterIds[i]
                    val activeMode = networkManager.gameMode
                    val shooterTeam = if (isOffline && shooterId in 1..practiceBotCount) {
                        offlineTargets[shooterId - 1].team
                    } else {
                        GameMode.TEAM_NONE
                    }
                    val localTeam = networkManager.localTeam
                    val canHitLocal = GameMode.canAttackTarget(activeMode, shooterId, shooterTeam, 0, localTeam) &&
                        networkManager.localHp > 0 &&
                        networkManager.localLifeState != PlayerLifeState.ELIMINATED.code
                    if (canHitLocal && PlayerHitboxRig.raycastAgainstAnimator(
                            px, py, pz,
                            dirX, dirY, dirZ,
                            0,
                            localAnimator,
                            localArmModel,
                            projRaycastHit
                        )
                    ) {
                        hitCharacter = true
                    }
                    if (isOffline) {
                        val activeBotCount = practiceBotCount
                        for (bIdx in 0 until activeBotCount) {
                            val bot = offlineTargets[bIdx]
                            if (!bot.active || bot.hp <= 0 || bot.lifeState == PlayerLifeState.ELIMINATED.code) continue
                            if (!GameMode.canAttackTarget(activeMode, shooterId, shooterTeam, bot.id, bot.team)) {
                                continue
                            }
                            if (PlayerHitboxRig.raycastAgainstAnimator(
                                    px, py, pz,
                                    dirX, dirY, dirZ,
                                    bot.id,
                                    offlineAnimators[bIdx],
                                    ArmModel.CLASSIC,
                                    projRaycastHit
                                )
                            ) {
                                hitCharacter = true
                            }
                        }
                    }
                    if (hitCharacter && projRaycastHit.hit) {
                        val hitId = projRaycastHit.targetId
                        if (hitId == 0) {
                            val finalDmg = CombatSystem.applyZoneDamage(
                                projRaycastHit,
                                projectilePool.baseDamages[i],
                                networkManager.localShieldActive
                            )
                            if (finalDmg > 0) {
                                val hitRelX = (px + dirX * projRaycastHit.distance) - playerX
                                val hitRelY = (py + dirY * projRaycastHit.distance) - playerY
                                val hitRelZ = (pz + dirZ * projRaycastHit.distance) - playerZ
                                networkManager.applyOfflinePlayerHit(
                                    damage = finalDmg,
                                    weaponIndex = projectilePool.weaponIndices[i],
                                    isHeadshot = projRaycastHit.zone.isHead,
                                    isMelee = false,
                                    relX = hitRelX,
                                    relY = hitRelY,
                                    relZ = hitRelZ,
                                    attackerBotId = shooterId
                                )
                            }
                        } else if (isOffline && hitId in 1..practiceBotCount) {
                            val victimIdx = hitId - 1
                            val victimBot = offlineTargets[victimIdx]
                            val victimShield = SpawnManager.hasActiveShield(victimBot, nowMs)
                            val finalDmg = CombatSystem.applyZoneDamage(
                                projRaycastHit,
                                projectilePool.baseDamages[i],
                                victimShield
                            )
                            if (finalDmg > 0) {
                                val hitRelX = (px + dirX * projRaycastHit.distance) - victimBot.x
                                val hitRelY = (py + dirY * projRaycastHit.distance) - victimBot.y
                                val hitRelZ = (pz + dirZ * projRaycastHit.distance) - victimBot.z
                                networkManager.applyOfflineBotHit(
                                    damage = finalDmg,
                                    weaponIndex = projectilePool.weaponIndices[i],
                                    isHeadshot = projRaycastHit.zone.isHead,
                                    isMelee = false,
                                    relX = hitRelX,
                                    relY = hitRelY,
                                    relZ = hitRelZ,
                                    botX = victimBot.x,
                                    botY = victimBot.y,
                                    botZ = victimBot.z,
                                    botPosture = victimBot.posture,
                                    botId = victimBot.id,
                                    attackerId = shooterId
                                )
                                networkManager.syncOfflineBotVital(victimBot, victimBot.id)
                                if ((!networkManager.gameMode.isRoundBased || networkManager.isOfflineTeamRespawn) &&
                                    victimBot.hp <= 0
                                ) {
                                    offlineBotLastDeathX[victimIdx] = victimBot.x
                                    offlineBotLastDeathZ[victimIdx] = victimBot.z
                                    offlineBotHasLastDeath[victimIdx] = true
                                    victimBot.respawnTimer = PlayerState.RESPAWN_SECONDS
                                    SpawnManager.cancelShield(victimBot)
                                }
                            }
                        }
                        projectilePool.active[i] = false
                        continue
                    }
                } else {
                    if (isOffline) {
                        val activeBotCount = practiceBotCount
                        for (bIdx in 0 until activeBotCount) {
                            val bot = offlineTargets[bIdx]
                            if (!bot.active || bot.hp <= 0 || bot.lifeState == PlayerLifeState.ELIMINATED.code) continue
                            if (!networkManager.canLocalAttack(bot.id)) continue
                            if (PlayerHitboxRig.raycastAgainstAnimator(
                                    px, py, pz,
                                    dirX, dirY, dirZ,
                                    bot.id,
                                    offlineAnimators[bIdx],
                                    ArmModel.CLASSIC,
                                    projRaycastHit
                                )
                            ) {
                                hitCharacter = true
                            }
                        }
                    } else {
                        for (pIdx in 0 until PlayerState.MAX_PLAYERS) {
                            val p = renderPlayers[pIdx]
                            if (!p.active || p.id == localId || p.hp <= 0 || p.lifeState == PlayerLifeState.ELIMINATED.code) continue
                            if (!networkManager.canLocalAttack(p.id)) continue
                            if (PlayerHitboxRig.raycastAgainstAnimator(
                                    px, py, pz,
                                    dirX, dirY, dirZ,
                                    p.id,
                                    remoteAnimators[pIdx],
                                    ArmModel.fromCode(p.armModel),
                                    projRaycastHit
                                )
                            ) {
                                hitCharacter = true
                            }
                        }
                    }
                    if (hitCharacter) {
                        applyLocalShotHitResult(
                            hit = projRaycastHit,
                            weaponBaseDamage = projectilePool.baseDamages[i],
                            weaponCatalogIndex = projectilePool.weaponIndices[i],
                            isWeaponMelee = false,
                            isOffline = isOffline,
                            netActive = netActive,
                            nowMs = nowMs,
                            shotOriginX = px,
                            shotOriginY = py,
                            shotOriginZ = pz,
                            shotDirX = dirX,
                            shotDirY = dirY,
                            shotDirZ = dirZ
                        )
                        projectilePool.active[i] = false
                        continue
                    }
                }
            } else {
                val shooter = projectilePool.shooterIds[i]
                if (!isOffline) {
                    val activeMode = networkManager.gameMode
                    val shooterTeam = networkManager.getPlayerTeam(shooter)
                    for (pIdx in 0 until PlayerState.MAX_PLAYERS) {
                        val p = renderPlayers[pIdx]
                        if (!p.active || p.hp <= 0 || p.lifeState == PlayerLifeState.ELIMINATED.code) continue
                        if (!GameMode.canAttackTarget(activeMode, shooter, shooterTeam, p.id, p.team)) continue
                        if (PlayerHitboxRig.raycastAgainstAnimator(
                                px, py, pz,
                                dirX, dirY, dirZ,
                                p.id,
                                remoteAnimators[pIdx],
                                ArmModel.fromCode(p.armModel),
                                projRaycastHit
                            )
                        ) {
                            hitCharacter = true
                        }
                    }
                    if (!hitCharacter &&
                        GameMode.canAttackTarget(activeMode, shooter, shooterTeam, localId, networkManager.localTeam) &&
                        networkManager.localHp > 0 && networkManager.localLifeState != PlayerLifeState.ELIMINATED.code
                    ) {
                        hitCharacter = PlayerHitboxRig.raycastAgainstAnimator(
                            px, py, pz,
                            dirX, dirY, dirZ,
                            localId,
                            localAnimator,
                            localArmModel,
                            projRaycastHit
                        )
                    }
                    if (hitCharacter) {
                        projectilePool.active[i] = false
                        continue
                    }
                }
            }

            if (worldDist < sweepLen) {
                if (allowImpacts) {
                    combatEffectsPool.spawnImpact(
                        hitX = px + dirX * worldDist,
                        hitY = py + dirY * worldDist,
                        hitZ = pz + dirZ * worldDist,
                        nx = worldImpactNormalScratch[0],
                        ny = worldImpactNormalScratch[1],
                        nz = worldImpactNormalScratch[2],
                        reducedMode = fxReduced
                    )
                }
                if (!projectilePool.isFromBot[i] && !projectilePool.isCosmetic[i] && !isOffline && netActive) {
                    networkManager.recordLocalShot(
                        NetworkManager.NO_TARGET,
                        projectilePool.baseDamages[i],
                        HitboxZone.NONE,
                        projectilePool.weaponIndices[i]
                    )
                }
                projectilePool.active[i] = false
                continue
            }

            if (sweepLen >= remaining) {
                if (!projectilePool.isFromBot[i] && !projectilePool.isCosmetic[i] && !isOffline && netActive) {
                    networkManager.recordLocalShot(
                        NetworkManager.NO_TARGET,
                        projectilePool.baseDamages[i],
                        HitboxZone.NONE,
                        projectilePool.weaponIndices[i]
                    )
                }
                projectilePool.active[i] = false
                continue
            }

            projectilePool.posX[i] = nx
            projectilePool.posY[i] = ny
            projectilePool.posZ[i] = nz
            projectilePool.velY[i] = vyNew
            projectilePool.traveledDists[i] += sweepLen
            projectilePool.ages[i] += dt
        }
    }

    private fun drawActiveProjectiles() {
        GLES20.glUniform3f(weaponTintHandle, 1.0f, 1.0f, 1.0f)
        val maxSlots = CombatSystem.ProjectilePool.MAX_PROJECTILES
        val convergeSec = CombatSystem.ProjectilePool.VISUAL_CONVERGE_SEC
        for (i in 0 until maxSlots) {
            if (!projectilePool.active[i]) continue
            val age = projectilePool.ages[i]
            val visBlend = if (age < convergeSec) (1.0f - age / convergeSec) else 0f
            val drawX = projectilePool.posX[i] + projectilePool.visOffX[i] * visBlend
            val drawY = projectilePool.posY[i] + projectilePool.visOffY[i] * visBlend
            val drawZ = projectilePool.posZ[i] + projectilePool.visOffZ[i] * visBlend

            val vx = projectilePool.velX[i]
            val vy = projectilePool.velY[i]
            val vz = projectilePool.velZ[i]
            val horiz = sqrt(vx * vx + vz * vz).coerceAtLeast(1e-4f)
            val yawDeg = atan2(-vx.toDouble(), (-vz).toDouble()).toFloat() * RAD_TO_DEG
            val pitchDeg = atan2(vy.toDouble(), horiz.toDouble()).toFloat() * RAD_TO_DEG

            Matrix.setIdentityM(projModelMatrix, 0)
            Matrix.translateM(projModelMatrix, 0, drawX, drawY, drawZ)
            Matrix.rotateM(projModelMatrix, 0, yawDeg, 0f, 1f, 0f)
            Matrix.rotateM(projModelMatrix, 0, pitchDeg, 1f, 0f, 0f)
            Matrix.multiplyMM(projMvpMatrix, 0, vpMatrix, 0, projModelMatrix, 0)
            GLES20.glUniformMatrix4fv(weaponModelHandle, 1, false, projModelMatrix, 0)
            GLES20.glUniformMatrix4fv(weaponMvpHandle, 1, false, projMvpMatrix, 0)
            weaponMeshBank.bindAndDraw(
                WeaponVisualRegistry.MESH_ARROW_BOLT,
                weaponPosHandle,
                weaponNormalHandle,
                weaponColorHandle
            )
        }
    }

    private fun spawnRemoteShotEffects(
        p: PlayerState,
        weaponMatrix: FloatArray,
        spec: WeaponVisualSpec,
        spawnShell: Boolean,
        spawnTracer: Boolean
    ) {
        val sinYaw = sin(p.yaw.toDouble()).toFloat()
        val cosYaw = cos(p.yaw.toDouble()).toFloat()
        val cosPitch = cos(p.pitch.toDouble()).toFloat()
        val sinPitch = sin(p.pitch.toDouble()).toFloat()
        val dirX = sinYaw * cosPitch
        val dirY = sinPitch
        val dirZ = -cosYaw * cosPitch

        playerRigRenderer.computeThirdPersonWeaponWorldMatrix(weaponMatrix, spec, tpWeaponScratchMatrix)

        if (spawnShell) {
            WeaponVisualRegistry.writeEjectOffset(spec.meshId, ejectLocalScratch)
            localVec4Scratch[0] = ejectLocalScratch[0]
            localVec4Scratch[1] = ejectLocalScratch[1]
            localVec4Scratch[2] = ejectLocalScratch[2]
            localVec4Scratch[3] = 1f
            Matrix.multiplyMV(outVec4Scratch, 0, tpWeaponScratchMatrix, 0, localVec4Scratch, 0)
            combatEffectsPool.spawnShell(
                x = outVec4Scratch[0], y = outVec4Scratch[1], z = outVec4Scratch[2],
                rightX = cosYaw, rightY = 0f, rightZ = sinYaw,
                upX = -sinYaw * sinPitch, upY = cosPitch, upZ = cosYaw * sinPitch,
                fwdX = dirX, fwdY = dirY, fwdZ = dirZ,
                isShotgun = WeaponVisualRegistry.isShotgunMesh(spec.meshId),
                yawRad = p.yaw
            )
        }

        val isProj = WeaponVisualRegistry.isProjectileMesh(spec.meshId)
        if (isProj && projectilePool.enabled) {
            localVec4Scratch[0] = spec.muzzleOffsetX
            localVec4Scratch[1] = spec.muzzleOffsetY
            localVec4Scratch[2] = spec.muzzleOffsetZ
            localVec4Scratch[3] = 1f
            Matrix.multiplyMV(outVec4Scratch, 0, tpWeaponScratchMatrix, 0, localVec4Scratch, 0)
            val weaponIdx = networkManager.getPlayerWeaponIndex(p.id)
            val wDef = if (weaponIdx in WeaponCatalog.ALL_WEAPONS.indices) {
                WeaponCatalog.ALL_WEAPONS[weaponIdx]
            } else {
                null
            }
            val speedMps = if (wDef != null && wDef.projectileSpeedMps > 0f) wDef.projectileSpeedMps else 85f
            val gravity = if (wDef != null && wDef.projectileSpeedMps > 0f) wDef.projectileGravity else 4.2f
            val range = CombatSystem.effectiveHitRange(wDef?.effectiveRange ?: 45f, cameraFarPlane)
            projectilePool.spawn(
                originX = p.x,
                originY = p.y + PlayerState.EYE_HEIGHT,
                originZ = p.z,
                dirX = dirX,
                dirY = dirY,
                dirZ = dirZ,
                speedMps = speedMps,
                gravity = gravity,
                maxRange = range,
                weaponIndex = weaponIdx,
                baseDamage = 0,
                shooterId = p.id,
                fromBot = false,
                cosmeticOnly = true,
                muzzleX = outVec4Scratch[0],
                muzzleY = outVec4Scratch[1],
                muzzleZ = outVec4Scratch[2]
            )
        } else if (spawnTracer) {
            localVec4Scratch[0] = spec.muzzleOffsetX
            localVec4Scratch[1] = spec.muzzleOffsetY
            localVec4Scratch[2] = spec.muzzleOffsetZ
            localVec4Scratch[3] = 1f
            Matrix.multiplyMV(outVec4Scratch, 0, tpWeaponScratchMatrix, 0, localVec4Scratch, 0)
            val eyeY = p.y + PlayerState.EYE_HEIGHT
            val worldDist = ArenaCollider.raycastWorldWithNormal(
                p.x, eyeY, p.z,
                dirX, dirY, dirZ,
                cameraFarPlane,
                worldImpactNormalScratch,
                activeMapId
            )
            val hitX = p.x + dirX * worldDist
            val hitY = eyeY + dirY * worldDist
            val hitZ = p.z + dirZ * worldDist
            combatEffectsPool.spawnTracer(
                startX = outVec4Scratch[0], startY = outVec4Scratch[1], startZ = outVec4Scratch[2],
                endX = hitX, endY = hitY, endZ = hitZ,
                highPresence = WeaponVisualRegistry.isHighPresenceTracerMesh(spec.meshId)
            )
        }
    }

    private fun performShotRaycast(
        ox: Float, oy: Float, oz: Float,
        dx: Float, dy: Float, dz: Float,
        isOffline: Boolean,
        localId: Int,
        maxRange: Float
    ): Boolean {
        // Oclusión autoritativa contra paredes, coberturas y vehículos de la arena
        val worldDist = ArenaCollider.raycastWorldWithNormal(
            ox, oy, oz,
            dx, dy, dz,
            maxRange,
            worldImpactNormalScratch
        )
        lastWorldHitDist = worldDist
        raycastHit.reset(worldDist)

        if (isOffline) {
            val activeBotCount = practiceBotCount
            for (bIdx in 0 until activeBotCount) {
                val bot = offlineTargets[bIdx]
                if (!bot.active || bot.hp <= 0 || bot.lifeState == PlayerLifeState.ELIMINATED.code) continue
                if (!networkManager.canLocalAttack(bot.id)) continue
                PlayerHitboxRig.raycastAgainstAnimator(
                    ox, oy, oz, dx, dy, dz,
                    bot.id,
                    offlineAnimators[bIdx],
                    ArmModel.CLASSIC,
                    raycastHit
                )
            }
            return raycastHit.hit
        }

        for (i in 0 until PlayerState.MAX_PLAYERS) {
            val p = renderPlayers[i]
            if (!p.active || p.id == localId || p.hp <= 0 || p.lifeState == PlayerLifeState.ELIMINATED.code) continue
            if (!networkManager.canLocalAttack(p.id)) continue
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
        const val FPS_SAMPLE_WINDOW_NANOS: Long = 500_000_000L
        const val FRAME_TIME_30_FPS_NANOS: Long = 33_333_333L
        const val FRAME_TIME_60_FPS_NANOS: Long = 16_666_667L
        const val FRAME_TIME_90_FPS_NANOS: Long = 11_111_111L

        fun frameTimeNanosForFps(targetFps: Int): Long = when (targetFps) {
            30 -> FRAME_TIME_30_FPS_NANOS
            90 -> 0L // 90 Hz guiado por VSync/EGL para evitar micro-tirones a ~80 FPS
            else -> FRAME_TIME_60_FPS_NANOS
        }
        const val MUZZLE_FLASH_DURATION_SEC: Float = 0.050f
        const val SLIDE_FX_INTERVAL_SEC: Float = 0.060f
        const val RECONCILE_SMOOTH_SPEED: Float = 9.0f
        const val RECONCILE_SNAP_DIST_SQ: Float = 12.25f // >3.5 m => snap directo (teleport)
        const val MAX_RAY_DIST: Float = 40.0f
        const val TP_FOLLOW_DIST: Float = 2.65f
        const val TP_SIDE_OFFSET: Float = 0.62f
        const val TP_HEIGHT_OFFSET: Float = 0.34f
        const val TP_ADS_FOLLOW_DIST: Float = 1.72f
        const val TP_ADS_SIDE_OFFSET: Float = 0.52f
        const val TP_ADS_HEIGHT_OFFSET: Float = 0.20f
        const val MIN_PITCH_RAD: Float = -1.15f
        const val MAX_PITCH_RAD: Float = 1.15f
        const val TWO_PI: Float = 6.2831855f
        const val RAD_TO_DEG: Float = 57.29578f
        const val DEATH_MESH_HIDE_MS: Long = 350L

        const val SOLID_VERTEX_SHADER: String = """
            uniform mat4 uMvpMatrix;
            uniform mat4 uModelMatrix;
            attribute vec3 aPosition;
            attribute vec3 aNormal;
            varying mediump vec3 vNormal;
            varying mediump float vFogDist;
            void main() {
                vNormal = (uModelMatrix * vec4(aNormal, 0.0)).xyz;
                vec4 clipPos = uMvpMatrix * vec4(aPosition, 1.0);
                vFogDist = clipPos.w;
                gl_Position = clipPos;
            }
        """

        const val SOLID_FRAGMENT_SHADER: String = """
            precision mediump float;
            uniform vec3 uColor;
            uniform float uAlpha;
            uniform vec3 uLightDir;
            uniform vec3 uAmbientColor;
            uniform vec3 uSunColor;
            uniform vec3 uFogColor;
            uniform float uFogStart;
            uniform float uFogEnd;
            varying mediump vec3 vNormal;
            varying mediump float vFogDist;
            void main() {
                vec3 n = normalize(vNormal);
                float diffuse = max(dot(n, uLightDir), 0.0);
                vec3 lighting = uAmbientColor + uSunColor * diffuse;
                vec3 litColor = uColor * lighting;
                float fogFactor = clamp((vFogDist - uFogStart) / max(uFogEnd - uFogStart, 0.001), 0.0, 1.0);
                gl_FragColor = vec4(mix(litColor, uFogColor, fogFactor), uAlpha);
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
            varying mediump float vFogDist;
            varying mediump vec3 vWorldPos;
            void main() {
                vec4 worldPos = uModelMatrix * vec4(aPosition, 1.0);
                vWorldPos = worldPos.xyz;
                vNormal = (uModelMatrix * vec4(aNormal, 0.0)).xyz;
                vTexCoord = aTexCoord;
                vec4 clipPos = uMvpMatrix * vec4(aPosition, 1.0);
                vFogDist = clipPos.w;
                gl_Position = clipPos;
            }
        """

        const val RIG_FRAGMENT_SHADER: String = """
            precision mediump float;
            uniform sampler2D uTexture;
            uniform vec3 uLightDir;
            uniform vec3 uAmbientColor;
            uniform vec3 uSunColor;
            uniform vec3 uFogColor;
            uniform float uFogStart;
            uniform float uFogEnd;
            uniform vec3 uTint;
            uniform vec3 uCameraPos;
            uniform vec4 uTeamGlow;
            varying mediump vec3 vNormal;
            varying mediump vec2 vTexCoord;
            varying mediump float vFogDist;
            varying mediump vec3 vWorldPos;
            void main() {
                vec4 texel = texture2D(uTexture, vTexCoord);
                if (texel.a < 0.1) discard;
                vec3 baseRgb = texel.rgb / max(texel.a, 0.1);
                vec3 n = normalize(vNormal);
                float diffuse = max(dot(n, uLightDir), 0.0);
                vec3 lighting = uAmbientColor + uSunColor * diffuse;
                vec3 litColor = baseRgb * uTint * lighting;
                if (uTeamGlow.a > 0.001) {
                    vec3 toCam = uCameraPos - vWorldPos;
                    float camDist = sqrt(max(dot(toCam, toCam), 0.0001));
                    vec3 viewDir = toCam / camDist;
                    float ndv = clamp(abs(dot(n, viewDir)), 0.0, 1.0);
                    float fresnel = 1.0 - ndv;
                    float rim = fresnel * fresnel * (0.45 + 0.55 * fresnel);
                    float shoulderLift = clamp(0.65 + 0.35 * max(n.y, 0.0), 0.65, 1.0);
                    float glowWeight = (0.10 + rim * 0.90) * shoulderLift * uTeamGlow.a;
                    litColor = litColor + uTeamGlow.rgb * glowWeight;
                }
                float fogFactor = clamp((vFogDist - uFogStart) / max(uFogEnd - uFogStart, 0.001), 0.0, 1.0);
                gl_FragColor = vec4(mix(litColor, uFogColor, fogFactor), 1.0);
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
            varying mediump float vFogDist;
            void main() {
                vNormal = (uModelMatrix * vec4(aNormal, 0.0)).xyz;
                vColor = aColor;
                vec4 clipPos = uMvpMatrix * vec4(aPosition, 1.0);
                vFogDist = clipPos.w;
                gl_Position = clipPos;
            }
        """

        const val WEAPON_FRAGMENT_SHADER: String = """
            precision mediump float;
            uniform vec3 uLightDir;
            uniform vec3 uAmbientColor;
            uniform vec3 uSunColor;
            uniform vec3 uFogColor;
            uniform float uFogStart;
            uniform float uFogEnd;
            uniform vec3 uTint;
            varying mediump vec3 vNormal;
            varying mediump vec3 vColor;
            varying mediump float vFogDist;
            void main() {
                vec3 n = normalize(vNormal);
                float diffuse = max(dot(n, uLightDir), 0.0);
                vec3 lighting = uAmbientColor + uSunColor * diffuse;
                vec3 litColor = vColor * uTint * lighting;
                float fogFactor = clamp((vFogDist - uFogStart) / max(uFogEnd - uFogStart, 0.001), 0.0, 1.0);
                gl_FragColor = vec4(mix(litColor, uFogColor, fogFactor), 1.0);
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

        const val FX_VERTEX_SHADER: String = """
            uniform mat4 uMvpMatrix;
            attribute vec3 aPosition;
            attribute vec3 aColor;
            varying mediump vec3 vColor;
            void main() {
                vColor = aColor;
                gl_Position = uMvpMatrix * vec4(aPosition, 1.0);
            }
        """

        const val FX_FRAGMENT_SHADER: String = """
            precision mediump float;
            uniform vec4 uColorScale;
            varying mediump vec3 vColor;
            void main() {
                gl_FragColor = vec4(vColor * uColorScale.rgb, uColorScale.a);
            }
        """

        private const val SNIPER_SCOPE_THRESHOLD: Float = 0.55f
        private const val ADS_LASER_THRESHOLD: Float = 0.70f
        private const val DEG_TO_RAD: Float = 0.017453292f
        private const val MAX_RECOIL_PITCH_RAD: Float = 14.0f * DEG_TO_RAD
        private const val MAX_RECOIL_YAW_RAD: Float = 7.0f * DEG_TO_RAD
        private const val MAX_SPREAD_DEG: Float = 32.0f
        private const val RECOIL_HOLD_SEC: Float = 0.055f
        private const val VM_KICK_RECOVERY_SPEED: Float = 15.0f

        // Indicadores luminosos de bando estilo CODM (agnósticos a la skin)
        private const val TEAM_ENEMY_R: Float = 1.00f
        private const val TEAM_ENEMY_G: Float = 0.14f
        private const val TEAM_ENEMY_B: Float = 0.12f
        private const val TEAM_ALLY_R: Float = 0.16f
        private const val TEAM_ALLY_G: Float = 0.56f
        private const val TEAM_ALLY_B: Float = 1.00f
        private const val TEAM_GLOW_ALPHA_ENEMY: Float = 0.62f
        private const val TEAM_GLOW_ALPHA_ALLY: Float = 0.46f
        private const val TEAM_GLOW_ALPHA_KNOCKED_ENEMY: Float = 0.40f
        private const val TEAM_GLOW_ALPHA_KNOCKED_ALLY: Float = 0.30f
        private const val TEAM_GLOW_ALPHA_SHIELD: Float = 0.30f
        private const val TEAM_BEACON_KNOCKED_SCALE: Float = 0.68f
    }

    private fun resetRecoilAndSpread() {
        recoilPitch = 0f
        recoilYaw = 0f
        recoilHoldTimer = 0f
        vmKickZ = 0f
        vmKickPitchDeg = 0f
        vmKickX = 0f
        recoilBloomDeg = 0f
        currentSpreadDeg = 0f
    }

    private fun computeCurrentSpreadDeg(
        profile: WeaponRecoilProfile,
        horizSpeed: Float,
        isPlating: Boolean = false
    ): Float {
        if (profile.spreadHip <= 0f && profile.spreadAds <= 0f) return 0f
        if (profile.zeroSpreadInAds && adsBlend >= ADS_LASER_THRESHOLD && !isPlating) return 0f
        val baseSpread = profile.spreadHip + (profile.spreadAds - profile.spreadHip) * adsBlend
        val speedNorm = ((horizSpeed - 0.35f) / (MovementController.SPRINT_SPEED - 0.35f)).coerceIn(0f, 1f)
        val moveFactor = 1.0f + (profile.moveSpreadMult - 1.0f) * speedNorm
        val crouchFactor = if (localPosture == PlayerState.POSTURE_CROUCH) profile.crouchSpreadMult else 1.0f
        val slideFactor = 1.0f + (profile.slideSpreadMult - 1.0f) * movementController.slideBlend * (1.0f - adsBlend * 0.45f)
        val plateSpreadMult = if (isPlating) 1.65f else 1.0f
        val airPenalty = if (!isGrounded) profile.airSpreadPenalty else 0f
        val rawSpread = (baseSpread + recoilBloomDeg) * moveFactor * crouchFactor * slideFactor * plateSpreadMult + airPenalty
        val adsFade = if (profile.zeroSpreadInAds && !isPlating) {
            (1.0f - adsBlend / ADS_LASER_THRESHOLD).coerceIn(0f, 1f)
        } else {
            1.0f
        }
        return (rawSpread * adsFade * skillRuntime.spreadMult).coerceIn(0f, MAX_SPREAD_DEG)
    }

    private fun applyWeaponRecoilKick(profile: WeaponRecoilProfile, isPlating: Boolean = false) {
        if (profile.recoilPitchKick <= 0f && profile.viewmodelKickZ <= 0f) return
        if (profile.zeroRecoilInAds && adsBlend >= ADS_LASER_THRESHOLD && !isPlating) return
        val adsScale = (1.0f + (profile.adsRecoilScale - 1.0f) * adsBlend).coerceAtLeast(0f)
        val vmAdsScale = (1.0f + (profile.adsViewmodelKickScale - 1.0f) * adsBlend).coerceAtLeast(0f)
        val plateScale = if (isPlating) 1.45f else 1.0f
        val skillRecoil = skillRuntime.recoilMult
        val pitchKickRad = profile.recoilPitchKick * adsScale * plateScale * skillRecoil * DEG_TO_RAD
        val yawRand = nextSignedFloat()
        val yawKickRad = yawRand * profile.recoilYawRange * adsScale * plateScale * skillRecoil * DEG_TO_RAD

        recoilPitch = (recoilPitch + pitchKickRad).coerceIn(0f, MAX_RECOIL_PITCH_RAD)
        recoilYaw = (recoilYaw + yawKickRad).coerceIn(-MAX_RECOIL_YAW_RAD, MAX_RECOIL_YAW_RAD)
        recoilHoldTimer = if (adsScale > 0.001f) RECOIL_HOLD_SEC else 0f

        vmKickZ = (vmKickZ + profile.viewmodelKickZ * vmAdsScale * plateScale * skillRecoil).coerceAtMost(0.18f)
        vmKickPitchDeg = (vmKickPitchDeg + profile.recoilPitchKick * 2.15f * vmAdsScale * plateScale * skillRecoil).coerceAtMost(14.5f)
        // Desplazamiento lateral coherente con el puerto derecho de eyección de casquillos (+X)
        vmKickX = (vmKickX + (profile.viewmodelKickZ * 0.18f + yawRand * profile.recoilYawRange * 0.008f) * vmAdsScale)
            .coerceIn(-0.025f, 0.032f)

        if (profile.maxBloomDeg > 0f) {
            val bloomAdsScale = (1.0f + (profile.adsBloomGain - 1.0f) * adsBlend).coerceAtLeast(0f)
            val bloomStep = profile.bloomPerShotDeg * bloomAdsScale * (if (isPlating) 1.50f else 1.0f)
            if (bloomStep > 0f) {
                recoilBloomDeg = (recoilBloomDeg + bloomStep).coerceIn(0f, profile.maxBloomDeg)
            }
        }
    }

    private fun updateRecoilRecovery(
        profile: WeaponRecoilProfile,
        isFirearm: Boolean,
        didShootThisFrame: Boolean,
        wantFire: Boolean
    ) {
        if (!isFirearm || profile.recoverySpeed <= 0f) {
            resetRecoilAndSpread()
            return
        }
        val dt = deltaTime
        if (recoilHoldTimer > 0f) {
            recoilHoldTimer -= dt
            if (recoilHoldTimer < 0f) recoilHoldTimer = 0f
        } else {
            val recAlpha = (dt * profile.recoverySpeed).coerceIn(0f, 1f)
            recoilPitch += (0f - recoilPitch) * recAlpha
            recoilYaw += (0f - recoilYaw) * recAlpha
            if (abs(recoilPitch) < 0.0001f) recoilPitch = 0f
            if (abs(recoilYaw) < 0.0001f) recoilYaw = 0f
        }

        val vmAlpha = (dt * VM_KICK_RECOVERY_SPEED).coerceIn(0f, 1f)
        vmKickZ += (0f - vmKickZ) * vmAlpha
        vmKickPitchDeg += (0f - vmKickPitchDeg) * vmAlpha
        vmKickX += (0f - vmKickX) * vmAlpha
        if (abs(vmKickZ) < 0.0001f) vmKickZ = 0f
        if (abs(vmKickPitchDeg) < 0.01f) vmKickPitchDeg = 0f
        if (abs(vmKickX) < 0.0001f) vmKickX = 0f

        if (!didShootThisFrame && recoilBloomDeg > 0f) {
            val bloomRec = if (wantFire && fireCooldown > 0f) {
                profile.bloomRecoverySpeed * 0.35f
            } else {
                profile.bloomRecoverySpeed
            }
            recoilBloomDeg -= bloomRec * dt
            if (recoilBloomDeg < 0f) recoilBloomDeg = 0f
        }
    }

    /**
     * Calcula la posición de cámara 3P sobre el hombro derecho (estilo CODM) con colisión en 2 etapas
     * contra AABB del mapa activo (1: desplazamiento lateral/elevación, 2: retroceso tras el hombro).
     */
    private fun updateThirdPersonCameraPosition(eyeY: Float, sinYaw: Float, cosYaw: Float) {
        val followDist = TP_FOLLOW_DIST + (TP_ADS_FOLLOW_DIST - TP_FOLLOW_DIST) * adsBlend
        val sideOffset = TP_SIDE_OFFSET + (TP_ADS_SIDE_OFFSET - TP_SIDE_OFFSET) * adsBlend
        val heightOffset = TP_HEIGHT_OFFSET + (TP_ADS_HEIGHT_OFFSET - TP_HEIGHT_OFFSET) * adsBlend

        // Etapa 1: hombro desplazado a la derecha del jugador (libera el centro de la retícula)
        ArenaCollider.clampThirdPersonCamera(
            pivotX = playerX,
            pivotY = eyeY,
            pivotZ = playerZ,
            desiredCamX = playerX + cosYaw * sideOffset,
            desiredCamY = eyeY + heightOffset,
            desiredCamZ = playerZ + sinYaw * sideOffset,
            outCamPos = camPosScratch
        )
        val shoulderX = camPosScratch[0]
        val shoulderY = camPosScratch[1]
        val shoulderZ = camPosScratch[2]

        // Etapa 2: distancia hacia atrás a lo largo de -lookDir con anti-clipping contra paredes/cobertura
        ArenaCollider.clampThirdPersonCamera(
            pivotX = shoulderX,
            pivotY = shoulderY,
            pivotZ = shoulderZ,
            desiredCamX = shoulderX - lookDirX * followDist,
            desiredCamY = shoulderY - lookDirY * followDist,
            desiredCamZ = shoulderZ - lookDirZ * followDist,
            outCamPos = camPosScratch
        )
        tpCamEyeX = camPosScratch[0]
        tpCamEyeY = camPosScratch[1]
        tpCamEyeZ = camPosScratch[2]
    }

    private fun isDeathMeshHidden(playerId: Int, nowMs: Long): Boolean {
        return playerId in 0 until deathMeshHideUntilMs.size && nowMs < deathMeshHideUntilMs[playerId]
    }

    private fun resolveDeathPalette(
        victimId: Int,
        localId: Int,
        skinId: Int,
        isOffline: Boolean
    ): FloatArray? {
        if (victimId == localId) {
            if (hasLocalCustomPalette) return localCustomSkinPalette
            if (localSkinId in 0 until builtInSkinPalettes.size) return builtInSkinPalettes[localSkinId]
        } else if (!isOffline && victimId in 0 until PlayerState.MAX_PLAYERS) {
            val slot = networkManager.getPlayerSkinSlot(victimId)
            if (slot in 0 until remoteCustomSkinHasPalette.size && remoteCustomSkinHasPalette[slot]) {
                return remoteCustomSkinPalettes[slot]
            }
        }
        return if (skinId in 0 until builtInSkinPalettes.size) builtInSkinPalettes[skinId] else null
    }

    private fun updateSpectatorCameraView(outEyePos: FloatArray) {
        val tid = deathSpectatorState.spectatedPlayerId
        val isOfflineView = networkManager.role == NetworkManager.Role.OFFLINE
        val target = if (!deathSpectatorState.spectatorFreeCam) {
            if (isOfflineView && tid in 1..practiceBotCount) {
                offlineTargets[tid - 1]
            } else if (!isOfflineView && tid in 0 until PlayerState.MAX_PLAYERS) {
                renderPlayers[tid]
            } else {
                null
            }
        } else {
            null
        }
        val followAlive = target != null &&
            target.active &&
            target.hp > 0 &&
            target.lifeState != PlayerLifeState.ELIMINATED.code

        val desiredEyeX: Float
        val desiredEyeY: Float
        val desiredEyeZ: Float
        val desiredLookX: Float
        val desiredLookY: Float
        val desiredLookZ: Float
        val activeTargetKey: Int

        if (followAlive && target != null) {
            activeTargetKey = tid
            val bodyH = PlayerState.hitboxHeightForPosture(target.posture, target.slideProgress)
            val pivotY = target.y + (bodyH * 0.84f).coerceIn(0.65f, PlayerState.EYE_HEIGHT)
            val tYaw = target.yaw.toDouble()
            val tPitch = target.pitch.coerceIn(MIN_PITCH_RAD, MAX_PITCH_RAD).toDouble()
            val tSinY = sin(tYaw).toFloat()
            val tCosY = cos(tYaw).toFloat()
            val tCosP = cos(tPitch).toFloat()
            val tSinP = sin(tPitch).toFloat()
            val tLookX = tSinY * tCosP
            val tLookY = tSinP
            val tLookZ = -tCosY * tCosP

            ArenaCollider.clampThirdPersonCamera(
                pivotX = target.x,
                pivotY = pivotY,
                pivotZ = target.z,
                desiredCamX = target.x + tCosY * 0.54f,
                desiredCamY = pivotY + 0.32f,
                desiredCamZ = target.z + tSinY * 0.54f,
                outCamPos = camPosScratch
            )
            val sx = camPosScratch[0]
            val sy = camPosScratch[1]
            val sz = camPosScratch[2]

            ArenaCollider.clampThirdPersonCamera(
                pivotX = sx,
                pivotY = sy,
                pivotZ = sz,
                desiredCamX = sx - tLookX * 2.85f,
                desiredCamY = sy - tLookY * 2.85f,
                desiredCamZ = sz - tLookZ * 2.85f,
                outCamPos = camPosScratch
            )
            desiredEyeX = camPosScratch[0]
            desiredEyeY = camPosScratch[1]
            desiredEyeZ = camPosScratch[2]
            desiredLookX = sx + tLookX * 16.0f
            desiredLookY = sy + tLookY * 16.0f
            desiredLookZ = sz + tLookZ * 16.0f
        } else {
            activeTargetKey = -2
            val ax = deathSpectatorState.getDeathAnchorX()
            val ay = deathSpectatorState.getDeathAnchorY() + 1.40f
            val az = deathSpectatorState.getDeathAnchorZ()
            val fYaw = deathSpectatorState.getFreeCamYaw().toDouble()
            val fPitch = deathSpectatorState.getFreeCamPitch().toDouble()
            val fSinY = sin(fYaw).toFloat()
            val fCosY = cos(fYaw).toFloat()
            val fCosP = cos(fPitch).toFloat()
            val fSinP = sin(fPitch).toFloat()
            val fDirX = fSinY * fCosP
            val fDirY = fSinP
            val fDirZ = -fCosY * fCosP

            ArenaCollider.clampThirdPersonCamera(
                pivotX = ax,
                pivotY = ay,
                pivotZ = az,
                desiredCamX = ax - fDirX * 4.8f,
                desiredCamY = (ay - fDirY * 4.8f + 1.85f).coerceAtLeast(ay + 0.8f),
                desiredCamZ = az - fDirZ * 4.8f,
                outCamPos = camPosScratch
            )
            desiredEyeX = camPosScratch[0]
            desiredEyeY = camPosScratch[1]
            desiredEyeZ = camPosScratch[2]
            desiredLookX = ax
            desiredLookY = ay + 0.25f
            desiredLookZ = az
        }

        if (!specCamInitialized || specLastTargetId != activeTargetKey) {
            specCamInitialized = true
            specLastTargetId = activeTargetKey
            specCamEyeX = desiredEyeX
            specCamEyeY = desiredEyeY
            specCamEyeZ = desiredEyeZ
            specCamLookX = desiredLookX
            specCamLookY = desiredLookY
            specCamLookZ = desiredLookZ
        } else {
            val blend = (deltaTime * 14f).coerceIn(0f, 1f)
            specCamEyeX += (desiredEyeX - specCamEyeX) * blend
            specCamEyeY += (desiredEyeY - specCamEyeY) * blend
            specCamEyeZ += (desiredEyeZ - specCamEyeZ) * blend
            specCamLookX += (desiredLookX - specCamLookX) * blend
            specCamLookY += (desiredLookY - specCamLookY) * blend
            specCamLookZ += (desiredLookZ - specCamLookZ) * blend
        }

        outEyePos[0] = specCamEyeX
        outEyePos[1] = specCamEyeY
        outEyePos[2] = specCamEyeZ
        Matrix.setLookAtM(
            viewMatrix, 0,
            specCamEyeX, specCamEyeY, specCamEyeZ,
            specCamLookX, specCamLookY, specCamLookZ,
            0f, 1f, 0f
        )
    }

    /**
     * Convergencia de mira 3P (cero allocs): lanza el rayo desde la cámara saltando la espalda del jugador
     * y devuelve en `outVec4Scratch[0..2]` la dirección normalizada desde `(playerX, eyeY, playerZ)`
     * hacia el punto exacto bajo la retícula.
     */
    private fun computeThirdPersonConvergedBaseDir(eyeY: Float, isOffline: Boolean, localId: Int) {
        val tPlayer = (playerX - tpCamEyeX) * lookDirX +
            (eyeY - tpCamEyeY) * lookDirY +
            (playerZ - tpCamEyeZ) * lookDirZ
        val startT = if (tPlayer > -0.25f) tPlayer + 0.25f else 0f
        val startX = tpCamEyeX + lookDirX * startT
        val startY = tpCamEyeY + lookDirY * startT
        val startZ = tpCamEyeZ + lookDirZ * startT

        val maxShotRange = CombatSystem.effectiveHitRange(weaponEffectiveRange, cameraFarPlane)
        val hitPlayer = performShotRaycast(
            startX, startY, startZ,
            lookDirX, lookDirY, lookDirZ,
            isOffline, localId,
            maxShotRange
        )
        val aimDist = if (hitPlayer) {
            raycastHit.distance
        } else {
            lastWorldHitDist.coerceIn(1.5f, maxShotRange)
        }
        val aimX = startX + lookDirX * aimDist
        val aimY = startY + lookDirY * aimDist
        val aimZ = startZ + lookDirZ * aimDist

        val vx = aimX - playerX
        val vy = aimY - eyeY
        val vz = aimZ - playerZ
        val len = sqrt(vx * vx + vy * vy + vz * vz)
        if (len > 0.001f) {
            val invLen = 1.0f / len
            outVec4Scratch[0] = vx * invLen
            outVec4Scratch[1] = vy * invLen
            outVec4Scratch[2] = vz * invLen
        } else {
            outVec4Scratch[0] = lookDirX
            outVec4Scratch[1] = lookDirY
            outVec4Scratch[2] = lookDirZ
        }
    }

    private fun computeShotDirectionWithSpread(
        sinYaw: Float,
        cosYaw: Float,
        sinPitch: Float,
        cosPitch: Float,
        spreadDeg: Float,
        baseDirX: Float = lookDirX,
        baseDirY: Float = lookDirY,
        baseDirZ: Float = lookDirZ
    ) {
        if (spreadDeg <= 0.001f) {
            shotDirX = baseDirX
            shotDirY = baseDirY
            shotDirZ = baseDirZ
            return
        }
        var sx = nextSignedFloat()
        var sy = nextSignedFloat()
        val r2 = sx * sx + sy * sy
        if (r2 > 1.0f) {
            val invR = 1.0f / sqrt(r2)
            sx *= invR
            sy *= invR
        }
        val spreadTan = tan((spreadDeg * DEG_TO_RAD).toDouble()).toFloat()
        val rightX = cosYaw
        val rightZ = sinYaw
        val upX = -sinYaw * sinPitch
        val upY = cosPitch
        val upZ = cosYaw * sinPitch

        val dx = baseDirX + (rightX * sx + upX * sy) * spreadTan
        val dy = baseDirY + (upY * sy) * spreadTan
        val dz = baseDirZ + (rightZ * sx + upZ * sy) * spreadTan
        val len = sqrt(dx * dx + dy * dy + dz * dz)
        if (len > 0.0001f) {
            val invLen = 1.0f / len
            shotDirX = dx * invLen
            shotDirY = dy * invLen
            shotDirZ = dz * invLen
        } else {
            shotDirX = baseDirX
            shotDirY = baseDirY
            shotDirZ = baseDirZ
        }
    }

    private fun nextSignedFloat(): Float {
        var x = spreadRngState
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        spreadRngState = x
        val positive = (x and 0x00FFFFFF)
        return (positive.toFloat() / 8388607.5f) - 1.0f
    }
}
