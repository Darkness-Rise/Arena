package com.sindako.fararena

import android.content.Context
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.os.SystemClock
import android.util.AttributeSet
import com.sindako.fararena.render.MinecraftSkinMapper.ArmModel
import com.sindako.fararena.render.PlayerAnimator
import com.sindako.fararena.render.PlayerRig
import com.sindako.fararena.render.PlayerRigRenderer
import com.sindako.fararena.render.SkyDomeRenderer
import com.sindako.fararena.render.SunArenaMesh
import com.sindako.fararena.render.WeaponMeshBank
import com.sindako.fararena.render.WeaponVisualRegistry
import com.sindako.fararena.render.WeaponVisualSpec
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Escena animada de combate 3D para el Splash en el mapa real **Sun Arena**.
 *
 * - Reutiliza estrictamente [SkyDomeRenderer], [SunArenaMesh], [PlayerRig], [WeaponMeshBank],
 *   [PlayerRigRenderer] y únicamente 2 skins base del Splash (indices 1 Ashura y 4 Arthur; nunca Artem).
 * - Orientación 3P corregida según la convención real de [PlayerAnimator]: frente local `-Z`,
 *   `yawDeg = -yawRad * RAD_TO_DEG` ⇒ `yawRad = atan2(+dx, -dz)` (idéntico a `PracticeBotAi`).
 * - Recorrido largo de ~55 m alrededor de todo el perímetro despejado de Sun Arena durante ~30 s,
 *   con cambios de ritmo, *slide* replicado, asomos agachados, ráfagas alternadas, recargas 3P
 *   y cámara de seguimiento/paneo suave sin oclusiones.
 * - Cero asignaciones por frame en `onDrawFrame`; compatible con OpenGL ES 2.0 (`minSdkVersion 19`).
 */
class SplashCombatView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : GLSurfaceView(context, attrs) {

    private val rendererImpl = SplashCombatRenderer()

    init {
        SkinRepository.ensureInitialized(context)
        setEGLContextClientVersion(2)
        setEGLConfigChooser(8, 8, 8, 8, 16, 0)
        setRenderer(rendererImpl)
        renderMode = RENDERMODE_CONTINUOUSLY
        isFocusable = false
        isFocusableInTouchMode = false
    }

    fun releaseResources() {
        queueEvent {
            rendererImpl.releaseGlResources()
        }
    }

    private class SplashCombatRenderer : Renderer {

        // Reutilización estricta de recursos oficiales ya existentes
        private val skyDomeRenderer = SkyDomeRenderer()
        private val sunArenaMesh = SunArenaMesh()
        private val playerRig = PlayerRig()
        private val weaponMeshBank = WeaponMeshBank()
        private val playerRigRenderer = PlayerRigRenderer(playerRig, weaponMeshBank)
        private val sunSpec = ArenaMapData.SUN_SPEC

        // Exactamente 2 combatientes y 2 skins existentes del Splash (0 = Rojo, 1 = Azul)
        private val animators = Array(SOLDIER_COUNT) { PlayerAnimator() }
        private val weaponSpecs = Array(SOLDIER_COUNT) {
            WeaponVisualRegistry.resolveForId(SOLDIER_WEAPON_IDS[it])
        }
        private val stanceClasses = IntArray(SOLDIER_COUNT) {
            PlayerAnimator.resolveThirdPersonStance(weaponSpecs[it].meshId)
        }
        private val soldierTeam = intArrayOf(TEAM_RED, TEAM_BLUE)
        private val soldierSkinIdx = intArrayOf(1, 4) // Ashura (128x128) vs Arthur (64x64); nunca Artem (8)
        private val soldierArmModel = arrayOf(ArmModel.CLASSIC, ArmModel.CLASSIC)

        // Estado dinámico primitivo de ambos personajes
        private val sx = FloatArray(SOLDIER_COUNT)
        private val sy = FloatArray(SOLDIER_COUNT)
        private val sz = FloatArray(SOLDIER_COUNT)
        private val syaw = FloatArray(SOLDIER_COUNT)
        private val spitch = FloatArray(SOLDIER_COUNT)
        private val sFlashTimer = FloatArray(SOLDIER_COUNT)
        private val sFireCooldown = FloatArray(SOLDIER_COUNT)
        private val sBurstLeft = IntArray(SOLDIER_COUNT)
        private val sFiring = BooleanArray(SOLDIER_COUNT)
        private val sJustFired = BooleanArray(SOLDIER_COUNT)
        private val sPosture = IntArray(SOLDIER_COUNT)
        private val sSlideProg = FloatArray(SOLDIER_COUNT)
        private val sSlideRollSign = FloatArray(SOLDIER_COUNT)
        private val sReloading = BooleanArray(SOLDIER_COUNT)
        private val sReloadProg = FloatArray(SOLDIER_COUNT)
        private val sDustTimer = FloatArray(SOLDIER_COUNT)
        private val sRecoilKick = FloatArray(SOLDIER_COUNT)
        private val posOutScratch = FloatArray(4)

        // Ring buffer preasignado para trazadores frontales cruzados (2 quads cruzados = 12 vértices)
        private val trActive = BooleanArray(MAX_TRACERS)
        private val trX0 = FloatArray(MAX_TRACERS)
        private val trY0 = FloatArray(MAX_TRACERS)
        private val trZ0 = FloatArray(MAX_TRACERS)
        private val trDx = FloatArray(MAX_TRACERS)
        private val trDy = FloatArray(MAX_TRACERS)
        private val trDz = FloatArray(MAX_TRACERS)
        private val trAge = FloatArray(MAX_TRACERS)
        private val trLife = FloatArray(MAX_TRACERS)
        private val trR = FloatArray(MAX_TRACERS)
        private val trG = FloatArray(MAX_TRACERS)
        private val trB = FloatArray(MAX_TRACERS)
        private var trCursor: Int = 0

        // Ring buffer preasignado para chispas de impacto (1 billboard quad = 6 vértices)
        private val spActive = BooleanArray(MAX_SPARKS)
        private val spX = FloatArray(MAX_SPARKS)
        private val spY = FloatArray(MAX_SPARKS)
        private val spZ = FloatArray(MAX_SPARKS)
        private val spVx = FloatArray(MAX_SPARKS)
        private val spVy = FloatArray(MAX_SPARKS)
        private val spVz = FloatArray(MAX_SPARKS)
        private val spAge = FloatArray(MAX_SPARKS)
        private val spLife = FloatArray(MAX_SPARKS)
        private var spCursor: Int = 0

        // Ring buffer preasignado para humo ligero de cañón y polvo de deslizamiento
        private val smActive = BooleanArray(MAX_SMOKE)
        private val smX = FloatArray(MAX_SMOKE)
        private val smY = FloatArray(MAX_SMOKE)
        private val smZ = FloatArray(MAX_SMOKE)
        private val smVx = FloatArray(MAX_SMOKE)
        private val smVy = FloatArray(MAX_SMOKE)
        private val smVz = FloatArray(MAX_SMOKE)
        private val smAge = FloatArray(MAX_SMOKE)
        private val smLife = FloatArray(MAX_SMOKE)
        private val smStartSize = FloatArray(MAX_SMOKE)
        private val smEndSize = FloatArray(MAX_SMOKE)
        private val smR = FloatArray(MAX_SMOKE)
        private val smG = FloatArray(MAX_SMOKE)
        private val smB = FloatArray(MAX_SMOKE)
        private val smAlpha = FloatArray(MAX_SMOKE)
        private var smCursor: Int = 0

        // Matrices y arrays auxiliares preasignados (cero allocs en onDrawFrame)
        private val viewMatrix = FloatArray(16)
        private val projMatrix = FloatArray(16)
        private val vpMatrix = FloatArray(16)
        private val weaponWorldScratch = FloatArray(16)
        private val vecInScratch = FloatArray(4)
        private val vecOutScratch = FloatArray(4)
        private val vboScratch = IntArray(1)
        private val texScratch = IntArray(SOLDIER_COUNT)
        private val statusScratch = IntArray(1)

        // Buffer dinámico único compartido entre humo (alfa) y trazadores/chispas (aditivo)
        private val maxFxVerts = (MAX_TRACERS * 12 + MAX_SPARKS * 6).coerceAtLeast(MAX_SMOKE * 6)
        private val fxScratchFloats = FloatArray(maxFxVerts * FX_FLOATS_PER_VERTEX)
        private val fxBuffer: FloatBuffer = ByteBuffer
            .allocateDirect(fxScratchFloats.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
        private var fxVboId: Int = 0

        // Texturas de las 2 skins base del Splash (indices 1 Ashura y 4 Arthur; nunca Artem)
        private val skinTexIds = IntArray(SOLDIER_COUNT)

        // Shaders y handles
        private var rigProgram: Int = 0
        private var rigMvpHandle: Int = -1
        private var rigModelHandle: Int = -1
        private var rigPosHandle: Int = -1
        private var rigNormalHandle: Int = -1
        private var rigTexCoordHandle: Int = -1
        private var rigTextureHandle: Int = -1
        private var rigLightDirHandle: Int = -1
        private var rigAmbientHandle: Int = -1
        private var rigSunColorHandle: Int = -1
        private var rigTintHandle: Int = -1
        private var rigCameraPosHandle: Int = -1
        private var rigTeamGlowHandle: Int = -1

        private var weaponProgram: Int = 0
        private var weaponMvpHandle: Int = -1
        private var weaponModelHandle: Int = -1
        private var weaponPosHandle: Int = -1
        private var weaponNormalHandle: Int = -1
        private var weaponColorHandle: Int = -1
        private var weaponLightDirHandle: Int = -1
        private var weaponAmbientHandle: Int = -1
        private var weaponSunColorHandle: Int = -1
        private var weaponTintHandle: Int = -1
        private var weaponFogColorHandle: Int = -1
        private var weaponFogStartHandle: Int = -1
        private var weaponFogEndHandle: Int = -1

        private var fxProgram: Int = 0
        private var fxMvpHandle: Int = -1
        private var fxColorScaleHandle: Int = -1
        private var fxPosHandle: Int = -1
        private var fxColorHandle: Int = -1

        private val sunDirX: Float
        private val sunDirY: Float
        private val sunDirZ: Float

        private var lastFrameMs: Long = 0L
        private var sceneTimeSec: Float = 0f
        private var cameraShake: Float = 0f
        private var cameraInitialized: Boolean = false
        private var rngState: Int = 0x5A17C9E3
        private var camX: Float = -10.3f
        private var camY: Float = 3.9f
        private var camZ: Float = 16.7f
        private var lookX: Float = 0f
        private var lookY: Float = 1.15f
        private var lookZ: Float = 14.9f

        init {
            // Dirección solar sincronizada con SkyDomeRenderer (0.45, 0.68, 0.35)
            val rawX = 0.45f
            val rawY = 0.68f
            val rawZ = 0.35f
            val inv = 1f / sqrt((rawX * rawX + rawY * rawY + rawZ * rawZ).toDouble()).toFloat()
            sunDirX = rawX * inv
            sunDirY = rawY * inv
            sunDirZ = rawZ * inv
            resetCombatState()
        }

        private fun nextRand01(): Float {
            var x = rngState
            x = x xor (x shl 13)
            x = x xor (x ushr 17)
            x = x xor (x shl 5)
            rngState = x
            return (x and 0x7FFFFFFF).toFloat() * (1f / 2147483647f)
        }

        private fun resetCombatState() {
            sceneTimeSec = 0f
            cameraShake = 0f
            cameraInitialized = false
            lastFrameMs = 0L
            trCursor = 0
            spCursor = 0
            smCursor = 0
            for (i in 0 until SOLDIER_COUNT) {
                animators[i].reset()
                sFlashTimer[i] = 0f
                sFireCooldown[i] = if (i == 0) 0.25f else 0.70f
                sBurstLeft[i] = 3
                sFiring[i] = false
                sJustFired[i] = false
                sPosture[i] = PlayerState.POSTURE_STAND
                sSlideProg[i] = 0f
                sSlideRollSign[i] = if (i == 0) 1f else -1f
                sReloading[i] = false
                sReloadProg[i] = 0f
                sDustTimer[i] = 0f
                sRecoilKick[i] = 0f
            }
            for (i in 0 until MAX_TRACERS) trActive[i] = false
            for (i in 0 until MAX_SPARKS) spActive[i] = false
            for (i in 0 until MAX_SMOKE) smActive[i] = false
        }

        override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
            // Azul cielo brillante de Sun Arena (#3B8CE2)
            GLES20.glClearColor(0.231f, 0.549f, 0.886f, 1.0f)
            GLES20.glEnable(GLES20.GL_DEPTH_TEST)
            GLES20.glDepthFunc(GLES20.GL_LEQUAL)
            GLES20.glDisable(GLES20.GL_CULL_FACE)

            releaseGlResources()
            resetCombatState()

            buildShaders()
            skyDomeRenderer.uploadToGpu()
            sunArenaMesh.uploadToGpu()
            playerRig.uploadToGpu()
            weaponMeshBank.uploadToGpu()
            playerRigRenderer.uploadToGpu()
            playerRigRenderer.resetTextureCache()
            uploadDynamicFxVbo()

            for (i in 0 until SOLDIER_COUNT) {
                skinTexIds[i] = SkinRepository.loadBuiltInSkinTexture(soldierSkinIdx[i], false)
            }
        }

        override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
            val safeW = if (width <= 0) 1 else width
            val safeH = if (height <= 0) 1 else height
            GLES20.glViewport(0, 0, safeW, safeH)
            val aspect = safeW.toFloat() / safeH.toFloat()
            Matrix.perspectiveM(projMatrix, 0, 50f, aspect, 0.3f, 120f)
        }

        override fun onDrawFrame(gl: GL10?) {
            val nowMs = SystemClock.uptimeMillis()
            val dt = if (lastFrameMs == 0L) {
                0.016f
            } else {
                val raw = (nowMs - lastFrameMs) * 0.001f
                if (raw > 0.05f) 0.05f else if (raw < 0f) 0f else raw
            }
            lastFrameMs = nowMs
            sceneTimeSec += dt

            updateFighters(dt)
            updateTracersSparksAndSmoke(dt)
            updateCamera(dt)

            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

            // 1. Cielo diurno y nubes estilizadas de Sun Arena
            skyDomeRenderer.draw(vpMatrix, camX, camY, camZ)
            GLES20.glDisable(GLES20.GL_CULL_FACE)

            // 2. Entorno real de Sun Arena (terreno diurno, contenedores, cajas y torres de madera)
            if (weaponProgram != 0) {
                GLES20.glUseProgram(weaponProgram)
                GLES20.glUniform3f(weaponLightDirHandle, sunDirX, sunDirY, sunDirZ)
                GLES20.glUniform3f(weaponAmbientHandle, 0.56f, 0.58f, 0.62f)
                GLES20.glUniform3f(weaponSunColorHandle, 0.66f, 0.62f, 0.52f)
                GLES20.glUniform3f(weaponFogColorHandle, SUN_FOG_R, SUN_FOG_G, SUN_FOG_B)
                GLES20.glUniform1f(weaponFogStartHandle, SUN_FOG_START)
                GLES20.glUniform1f(weaponFogEndHandle, SUN_FOG_END)
                GLES20.glEnableVertexAttribArray(weaponPosHandle)
                GLES20.glEnableVertexAttribArray(weaponNormalHandle)
                GLES20.glEnableVertexAttribArray(weaponColorHandle)

                sunArenaMesh.draw(
                    vpMatrix = vpMatrix,
                    modelHandle = weaponModelHandle,
                    mvpHandle = weaponMvpHandle,
                    tintHandle = weaponTintHandle,
                    posHandle = weaponPosHandle,
                    normalHandle = weaponNormalHandle,
                    colorHandle = weaponColorHandle,
                    showTeamZoneAccents = false
                )

                GLES20.glDisableVertexAttribArray(weaponPosHandle)
                GLES20.glDisableVertexAttribArray(weaponNormalHandle)
                GLES20.glDisableVertexAttribArray(weaponColorHandle)
            }

            // 3. Únicamente 2 personajes low-poly en duelo frente a frente (Rojo vs Azul, sin Artem)
            if (rigProgram != 0) {
                GLES20.glDisable(GLES20.GL_CULL_FACE)
                GLES20.glUseProgram(rigProgram)
                GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
                GLES20.glUniform1i(rigTextureHandle, 0)
                GLES20.glUniform3f(rigLightDirHandle, sunDirX, sunDirY, sunDirZ)
                GLES20.glUniform3f(rigAmbientHandle, 0.58f, 0.59f, 0.63f)
                GLES20.glUniform3f(rigSunColorHandle, 0.64f, 0.60f, 0.54f)
                GLES20.glUniform3f(rigCameraPosHandle, camX, camY, camZ)
                GLES20.glEnableVertexAttribArray(rigPosHandle)
                GLES20.glEnableVertexAttribArray(rigNormalHandle)
                GLES20.glEnableVertexAttribArray(rigTexCoordHandle)
                playerRigRenderer.resetTextureCache()

                for (i in 0 until SOLDIER_COUNT) {
                    val texId = skinTexIds[i]
                    if (texId == 0) continue
                    val isBlue = soldierTeam[i] == TEAM_BLUE
                    val glowR = if (isBlue) 0.16f else 0.98f
                    val glowG = if (isBlue) 0.56f else 0.20f
                    val glowB = if (isBlue) 1.00f else 0.18f
                    playerRigRenderer.drawCharacter(
                        animator = animators[i],
                        armModel = soldierArmModel[i],
                        textureId = texId,
                        drawOverlay = true,
                        tintR = 1.0f,
                        tintG = 1.0f,
                        tintB = 1.0f,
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
                        teamGlowA = 0.68f
                    )
                }

                GLES20.glDisableVertexAttribArray(rigPosHandle)
                GLES20.glDisableVertexAttribArray(rigNormalHandle)
                GLES20.glDisableVertexAttribArray(rigTexCoordHandle)
            }

            // 4. Armas 3P (escala unificada THIRD_PERSON_WEAPON_SCALE = 1.50f) y destellos frontales
            if (weaponProgram != 0) {
                GLES20.glDisable(GLES20.GL_CULL_FACE)
                GLES20.glUseProgram(weaponProgram)
                GLES20.glUniform3f(weaponLightDirHandle, sunDirX, sunDirY, sunDirZ)
                GLES20.glUniform3f(weaponAmbientHandle, 0.56f, 0.58f, 0.62f)
                GLES20.glUniform3f(weaponSunColorHandle, 0.70f, 0.66f, 0.58f)
                GLES20.glUniform3f(weaponFogColorHandle, SUN_FOG_R, SUN_FOG_G, SUN_FOG_B)
                GLES20.glUniform1f(weaponFogStartHandle, SUN_FOG_START)
                GLES20.glUniform1f(weaponFogEndHandle, SUN_FOG_END)
                GLES20.glEnableVertexAttribArray(weaponPosHandle)
                GLES20.glEnableVertexAttribArray(weaponNormalHandle)
                GLES20.glEnableVertexAttribArray(weaponColorHandle)

                for (i in 0 until SOLDIER_COUNT) {
                    GLES20.glDisable(GLES20.GL_CULL_FACE)
                    val flashI = if (sFlashTimer[i] > 0f && !sReloading[i]) {
                        (sFlashTimer[i] / MUZZLE_FLASH_DUR_SEC).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    playerRigRenderer.drawThirdPersonWeapon(
                        handWeaponMatrix = animators[i].weaponMatrix,
                        spec = weaponSpecs[i],
                        muzzleFlash = flashI > 0.02f,
                        vpMatrix = vpMatrix,
                        weaponModelHandle = weaponModelHandle,
                        weaponMvpHandle = weaponMvpHandle,
                        weaponTintHandle = weaponTintHandle,
                        weaponPosHandle = weaponPosHandle,
                        weaponNormalHandle = weaponNormalHandle,
                        weaponColorHandle = weaponColorHandle,
                        weaponProgramHandle = weaponProgram,
                        fxProgramHandle = fxProgram,
                        fxMvpHandle = fxMvpHandle,
                        fxColorScaleHandle = fxColorScaleHandle,
                        fxPosHandle = fxPosHandle,
                        fxColorHandle = fxColorHandle,
                        muzzleFlashIntensity = flashI
                    )
                }

                GLES20.glDisableVertexAttribArray(weaponPosHandle)
                GLES20.glDisableVertexAttribArray(weaponNormalHandle)
                GLES20.glDisableVertexAttribArray(weaponColorHandle)
                GLES20.glDisable(GLES20.GL_CULL_FACE)
            }

            // 5. Humo ligero / polvo de deslizamiento (mezcla alfa) + trazadores cruzados y chispas (aditivo)
            drawSmokeBatch()
            drawAdditiveFxBatch()

            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        }

        /**
         * Muestrea el corredor despejado perimetral de **Sun Arena** (100.8 m de vuelta completa):
         * Sur (`z=+14.9`) -> Este (`x=+10.3`) -> Norte (`z=-14.9`) -> Oeste (`x=-10.3`).
         * Escribe `(x, z, tangentX, tangentZ)` en [out] sin asignaciones.
         */
        private fun sampleSunArenaLoop(distMeters: Float, out: FloatArray) {
            val w = LOOP_HALF_X * 2f
            val l = LOOP_HALF_Z * 2f
            val perim = 2f * (w + l)
            var s = distMeters % perim
            if (s < 0f) s += perim
            when {
                s < w -> {
                    out[0] = -LOOP_HALF_X + s
                    out[1] = LOOP_HALF_Z
                    out[2] = 1f
                    out[3] = 0f
                }
                s < w + l -> {
                    val d = s - w
                    out[0] = LOOP_HALF_X
                    out[1] = LOOP_HALF_Z - d
                    out[2] = 0f
                    out[3] = -1f
                }
                s < 2f * w + l -> {
                    val d = s - (w + l)
                    out[0] = LOOP_HALF_X - d
                    out[1] = -LOOP_HALF_Z
                    out[2] = -1f
                    out[3] = 0f
                }
                else -> {
                    val d = s - (2f * w + l)
                    out[0] = -LOOP_HALF_X
                    out[1] = -LOOP_HALF_Z + d
                    out[2] = 0f
                    out[3] = 1f
                }
            }
        }

        private fun updateFighters(dt: Float) {
            val t = sceneTimeSec

            // Recorrido largo (~55 m en 30 s) con cambios de ritmo y separación táctica dinámica
            val baseDist = 3.0f + t * 1.80f + sin((t * 0.45f).toDouble()).toFloat() * 1.30f
            val gap = 6.20f + sin((t * 0.62f).toDouble()).toFloat() * 1.35f

            // Personaje 0 (Aliado / Rojo, AK-47) lidera retrocediendo/encarando hacia Azul
            sampleSunArenaLoop(baseDist + gap, posOutScratch)
            sx[0] = posOutScratch[0]
            sz[0] = posOutScratch[1]
            sy[0] = 0f

            // Personaje 1 (Enemigo / Azul, M16) avanza/presiona en el mismo corredor abierto
            sampleSunArenaLoop(baseDist, posOutScratch)
            sx[1] = posOutScratch[0]
            sz[1] = posOutScratch[1]
            sy[1] = 0f

            // Ciclos alternados de SLIDE, asomos agachados y recarga 3P breve (sin quedar paralizados)
            val c0 = t % 8.4f
            val reload0 = c0 in 6.45f..7.65f
            val slide0 = !reload0 && ((c0 in 1.15f..2.05f) || (c0 in 4.65f..5.50f))
            val crouch0 = !reload0 && !slide0 && (c0 in 2.05f..3.15f)
            sReloading[0] = reload0
            sReloadProg[0] = if (reload0) ((c0 - 6.45f) / 1.20f).coerceIn(0f, 1f) else 0f
            sPosture[0] = when {
                slide0 -> PlayerState.POSTURE_SLIDE
                crouch0 -> PlayerState.POSTURE_CROUCH
                else -> PlayerState.POSTURE_STAND
            }
            sSlideProg[0] = when {
                c0 in 1.15f..2.05f -> ((c0 - 1.15f) / 0.90f).coerceIn(0f, 1f)
                c0 in 4.65f..5.50f -> ((c0 - 4.65f) / 0.85f).coerceIn(0f, 1f)
                else -> 0f
            }
            sSlideRollSign[0] = if (c0 < 3.5f) 1f else -1f

            val c1 = (t + 3.6f) % 9.2f
            val reload1 = c1 in 7.10f..8.30f
            val slide1 = !reload1 && (c1 in 2.10f..2.95f)
            val crouch1 = !reload1 && !slide1 && (c1 in 4.85f..6.05f)
            sReloading[1] = reload1
            sReloadProg[1] = if (reload1) ((c1 - 7.10f) / 1.20f).coerceIn(0f, 1f) else 0f
            sPosture[1] = when {
                slide1 -> PlayerState.POSTURE_SLIDE
                crouch1 -> PlayerState.POSTURE_CROUCH
                else -> PlayerState.POSTURE_STAND
            }
            sSlideProg[1] = if (slide1) ((c1 - 2.10f) / 0.85f).coerceIn(0f, 1f) else 0f
            sSlideRollSign[1] = -1f

            // PASADA 1: orientación exacta hacia el oponente real, disparo y cálculo de matrices 3P actuales
            for (i in 0 until SOLDIER_COUNT) {
                val other = 1 - i
                val dx = sx[other] - sx[i]
                val dz = sz[other] - sz[i]
                val distXZ = sqrt((dx * dx + dz * dz).toDouble()).toFloat().coerceAtLeast(0.01f)

                val myAimY = fighterChestHeight(sPosture[i])
                val targetChestY = fighterChestHeight(sPosture[other])
                if (sRecoilKick[i] > 0f) {
                    sRecoilKick[i] -= dt * 0.42f
                    if (sRecoilKick[i] < 0f) sRecoilKick[i] = 0f
                }

                // Convención real de PlayerAnimator: frente local -Z y yawDeg = -yawRad * RAD_TO_DEG
                // ⇒ fwd = (+sin(yawRad), 0, -cos(yawRad)) ⇒ yawRad = atan2(+dx, -dz)
                syaw[i] = atan2(dx.toDouble(), (-dz).toDouble()).toFloat()
                spitch[i] = atan2((targetChestY - myAimY).toDouble(), distXZ.toDouble()).toFloat() +
                    if (sReloading[i]) 0f else sRecoilKick[i]

                if (sPosture[i] == PlayerState.POSTURE_SLIDE) {
                    sDustTimer[i] -= dt
                    if (sDustTimer[i] <= 0f) {
                        sDustTimer[i] = 0.085f
                        spawnSlideDust(sx[i], sz[i], dx / distXZ, dz / distXZ)
                    }
                } else {
                    sDustTimer[i] = 0f
                }

                if (sFlashTimer[i] > 0f) {
                    sFlashTimer[i] -= dt
                    if (sFlashTimer[i] < 0f) sFlashTimer[i] = 0f
                }

                sJustFired[i] = false
                if (sReloading[i]) {
                    sFiring[i] = false
                    sFireCooldown[i] = 0.18f
                } else {
                    sFireCooldown[i] -= dt
                    if (sFireCooldown[i] <= 0f) {
                        val clearLos = hasLineOfSight(sx[i], myAimY, sz[i], sx[other], targetChestY, sz[other])
                        if (clearLos) {
                            sFiring[i] = true
                            sJustFired[i] = true
                            sFlashTimer[i] = MUZZLE_FLASH_DUR_SEC
                            sRecoilKick[i] = 0.036f
                            animators[i].triggerShot()
                            cameraShake = (cameraShake + 0.028f).coerceAtMost(0.085f)

                            if (sBurstLeft[i] > 1) {
                                sBurstLeft[i]--
                                sFireCooldown[i] = if (i == 0) 0.13f else 0.11f
                            } else {
                                sBurstLeft[i] = 3 + (nextRand01() * 3f).toInt()
                                sFireCooldown[i] = 0.56f + nextRand01() * 0.62f
                            }
                        } else {
                            sFiring[i] = false
                            sFireCooldown[i] = 0.12f
                        }
                    } else {
                        sFiring[i] = sFlashTimer[i] > 0.01f
                    }
                }

                val spec = weaponSpecs[i]
                animators[i].updateFromWorldPos(
                    x = sx[i],
                    y = sy[i],
                    z = sz[i],
                    crouching = sPosture[i] == PlayerState.POSTURE_CROUCH,
                    firing = sFiring[i],
                    dt = dt,
                    posture = sPosture[i],
                    fistsActive = false,
                    thirdPersonGrip = spec.thirdPersonGrip,
                    plating = false,
                    aiming = !sReloading[i],
                    adsBlendInput = if (sReloading[i]) 0f else 1.0f,
                    stanceClass = stanceClasses[i],
                    slideProgress = sSlideProg[i],
                    slideRollSign = sSlideRollSign[i],
                    reloading = sReloading[i],
                    reloadProgress = sReloadProg[i]
                )
                animators[i].computeMatrices(
                    x = sx[i],
                    y = sy[i],
                    z = sz[i],
                    yawRad = syaw[i],
                    pitchRad = spitch[i],
                    armModel = soldierArmModel[i],
                    foregripOffsetY = spec.thirdPersonForegripY,
                    foregripOffsetZ = spec.thirdPersonForegripZ
                )
            }

            // PASADA 2: emitir trazadores, humo de cañón y chispas desde el muzzle ACTUAL de este frame
            for (i in 0 until SOLDIER_COUNT) {
                if (!sJustFired[i]) continue
                val other = 1 - i
                spawnShotFromFighter(i, other, fighterChestHeight(sPosture[other]))
            }
        }

        private fun hasLineOfSight(
            x0: Float, y0: Float, z0: Float,
            x1: Float, y1: Float, z1: Float
        ): Boolean {
            val minXArr = sunSpec.aabbMinX
            val maxXArr = sunSpec.aabbMaxX
            val minYArr = sunSpec.aabbMinY
            val maxYArr = sunSpec.aabbMaxY
            val minZArr = sunSpec.aabbMinZ
            val maxZArr = sunSpec.aabbMaxZ
            val count = sunSpec.obstacleCount
            val steps = 16
            val pad = 0.08f
            for (k in 1 until steps) {
                val frac = k.toFloat() / steps.toFloat()
                val px = x0 + (x1 - x0) * frac
                val py = y0 + (y1 - y0) * frac
                val pz = z0 + (z1 - z0) * frac
                for (o in 0 until count) {
                    if (py >= minYArr[o] && py <= maxYArr[o] &&
                        px >= minXArr[o] - pad && px <= maxXArr[o] + pad &&
                        pz >= minZArr[o] - pad && pz <= maxZArr[o] + pad
                    ) {
                        return false
                    }
                }
            }
            return true
        }

        private fun fighterChestHeight(posture: Int): Float {
            return when (posture) {
                PlayerState.POSTURE_SLIDE -> 0.72f
                PlayerState.POSTURE_CROUCH -> 0.94f
                else -> 1.24f
            }
        }

        private fun spawnShotFromFighter(shooterIdx: Int, targetIdx: Int, targetChestY: Float) {
            val spec: WeaponVisualSpec = weaponSpecs[shooterIdx]
            playerRigRenderer.computeThirdPersonWeaponWorldMatrix(
                animators[shooterIdx].weaponMatrix,
                spec,
                weaponWorldScratch
            )
            vecInScratch[0] = spec.muzzleOffsetX
            vecInScratch[1] = spec.muzzleOffsetY
            vecInScratch[2] = spec.muzzleOffsetZ
            vecInScratch[3] = 1f
            Matrix.multiplyMV(vecOutScratch, 0, weaponWorldScratch, 0, vecInScratch, 0)
            val mx = vecOutScratch[0]
            val my = vecOutScratch[1]
            val mz = vecOutScratch[2]

            // Dispersión cerrada para impacto visual coherente hacia el cuerpo del oponente real
            val spreadX = (nextRand01() - 0.5f) * 0.24f
            val spreadY = (nextRand01() - 0.5f) * 0.20f
            val spreadZ = (nextRand01() - 0.5f) * 0.24f
            val tx = sx[targetIdx] + spreadX
            val ty = targetChestY + spreadY
            val tz = sz[targetIdx] + spreadZ

            val slot = trCursor
            trCursor = (trCursor + 1) % MAX_TRACERS
            trActive[slot] = true
            trX0[slot] = mx
            trY0[slot] = my
            trZ0[slot] = mz
            trDx[slot] = tx - mx
            trDy[slot] = ty - my
            trDz[slot] = tz - mz
            trAge[slot] = 0f
            trLife[slot] = 0.13f + nextRand01() * 0.05f

            val isBlue = soldierTeam[shooterIdx] == TEAM_BLUE
            if (isBlue) {
                trR[slot] = 0.35f; trG[slot] = 0.80f; trB[slot] = 1.00f
            } else {
                trR[slot] = 1.00f; trG[slot] = 0.54f; trB[slot] = 0.20f
            }

            // Humo ligero saliendo del muzzle actual
            spawnSmokePuff(
                x = mx,
                y = my,
                z = mz,
                vx = trDx[slot] * 0.09f + (nextRand01() - 0.5f) * 0.24f,
                vy = 0.45f + nextRand01() * 0.34f,
                vz = trDz[slot] * 0.09f + (nextRand01() - 0.5f) * 0.24f,
                life = 0.42f + nextRand01() * 0.18f,
                startSize = 0.09f,
                endSize = 0.30f,
                r = 0.90f,
                g = 0.87f,
                b = 0.82f,
                alpha = 0.30f
            )

            // 3 chispas cálidas en la zona del impacto cercana al rival
            for (k in 0 until 3) {
                val sp = spCursor
                spCursor = (spCursor + 1) % MAX_SPARKS
                spActive[sp] = true
                spX[sp] = tx
                spY[sp] = ty
                spZ[sp] = tz
                spVx[sp] = (nextRand01() - 0.5f) * 4.4f
                spVy[sp] = 0.9f + nextRand01() * 2.8f
                spVz[sp] = (nextRand01() - 0.5f) * 4.4f
                spAge[sp] = 0f
                spLife[sp] = 0.20f + nextRand01() * 0.18f
            }
        }

        private fun spawnSlideDust(px: Float, pz: Float, dirX: Float, dirZ: Float) {
            spawnSmokePuff(
                x = px - dirX * 0.22f + (nextRand01() - 0.5f) * 0.24f,
                y = 0.14f,
                z = pz - dirZ * 0.22f + (nextRand01() - 0.5f) * 0.24f,
                vx = -dirX * 0.55f + (nextRand01() - 0.5f) * 0.40f,
                vy = 0.55f + nextRand01() * 0.35f,
                vz = -dirZ * 0.55f + (nextRand01() - 0.5f) * 0.40f,
                life = 0.55f + nextRand01() * 0.25f,
                startSize = 0.16f,
                endSize = 0.44f,
                r = 0.84f,
                g = 0.76f,
                b = 0.62f,
                alpha = 0.36f
            )
        }

        private fun spawnSmokePuff(
            x: Float, y: Float, z: Float,
            vx: Float, vy: Float, vz: Float,
            life: Float,
            startSize: Float,
            endSize: Float,
            r: Float, g: Float, b: Float,
            alpha: Float
        ) {
            val s = smCursor
            smCursor = (smCursor + 1) % MAX_SMOKE
            smActive[s] = true
            smX[s] = x
            smY[s] = y
            smZ[s] = z
            smVx[s] = vx
            smVy[s] = vy
            smVz[s] = vz
            smAge[s] = 0f
            smLife[s] = life
            smStartSize[s] = startSize
            smEndSize[s] = endSize
            smR[s] = r
            smG[s] = g
            smB[s] = b
            smAlpha[s] = alpha
        }

        private fun updateTracersSparksAndSmoke(dt: Float) {
            for (i in 0 until MAX_TRACERS) {
                if (!trActive[i]) continue
                trAge[i] += dt
                if (trAge[i] >= trLife[i]) trActive[i] = false
            }
            for (i in 0 until MAX_SPARKS) {
                if (!spActive[i]) continue
                spAge[i] += dt
                if (spAge[i] >= spLife[i]) {
                    spActive[i] = false
                    continue
                }
                spX[i] += spVx[i] * dt
                spY[i] += spVy[i] * dt
                spZ[i] += spVz[i] * dt
                spVy[i] -= 8.8f * dt
                if (spY[i] < 0.04f) {
                    spY[i] = 0.04f
                    spVy[i] *= -0.35f
                }
            }
            for (i in 0 until MAX_SMOKE) {
                if (!smActive[i]) continue
                smAge[i] += dt
                if (smAge[i] >= smLife[i]) {
                    smActive[i] = false
                    continue
                }
                smX[i] += smVx[i] * dt
                smY[i] += smVy[i] * dt
                smZ[i] += smVz[i] * dt
                smVx[i] *= 0.94f
                smVz[i] *= 0.94f
                smVy[i] *= 0.97f
            }
        }

        private fun updateCamera(dt: Float) {
            if (cameraShake > 0f) {
                cameraShake -= dt * 0.55f
                if (cameraShake < 0f) cameraShake = 0f
            }
            val t = sceneTimeSec
            val baseDist = 3.0f + t * 1.80f + sin((t * 0.45f).toDouble()).toFloat() * 1.30f

            // Seguimiento/paneo exterior elevado detrás de la pareja (0 oclusiones en los 30 s)
            sampleSunArenaLoop(baseDist - 7.20f, posOutScratch)
            val px = posOutScratch[0]
            val pz = posOutScratch[1]
            val ptx = posOutScratch[2]
            val ptz = posOutScratch[3]

            val targetCamX = (px + ptz * 1.80f).coerceIn(-14.6f, 14.6f)
            val targetCamZ = (pz - ptx * 1.80f).coerceIn(-17.6f, 17.6f)
            val targetCamY = 3.90f + sin((t * 0.28f).toDouble()).toFloat() * 0.16f

            val targetLookX = (sx[0] + sx[1]) * 0.5f
            val targetLookY = 1.15f
            val targetLookZ = (sz[0] + sz[1]) * 0.5f

            if (!cameraInitialized) {
                cameraInitialized = true
                camX = targetCamX
                camY = targetCamY
                camZ = targetCamZ
                lookX = targetLookX
                lookY = targetLookY
                lookZ = targetLookZ
            } else {
                val followAlpha = (dt * 4.5f).coerceIn(0.04f, 0.22f)
                val lookAlpha = (dt * 6.0f).coerceIn(0.06f, 0.28f)
                camX += (targetCamX - camX) * followAlpha
                camY += (targetCamY - camY) * followAlpha
                camZ += (targetCamZ - camZ) * followAlpha
                lookX += (targetLookX - lookX) * lookAlpha
                lookY += (targetLookY - lookY) * lookAlpha
                lookZ += (targetLookZ - lookZ) * lookAlpha
            }

            val shakeX = sin((t * 53f).toDouble()).toFloat() * cameraShake * 0.30f
            val shakeY = cos((t * 47f).toDouble()).toFloat() * cameraShake * 0.22f

            Matrix.setLookAtM(
                viewMatrix, 0,
                camX + shakeX, camY + shakeY, camZ,
                lookX, lookY, lookZ,
                0f, 1f, 0f
            )
            Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)
        }

        private fun drawSmokeBatch() {
            if (fxProgram == 0 || fxVboId == 0) return
            val rx = viewMatrix[0]
            val ry = viewMatrix[4]
            val rz = viewMatrix[8]
            val ux = viewMatrix[1]
            val uy = viewMatrix[5]
            val uz = viewMatrix[9]

            var out = 0
            for (i in 0 until MAX_SMOKE) {
                if (!smActive[i]) continue
                val norm = (smAge[i] / smLife[i]).coerceIn(0f, 1f)
                val fade = (1f - norm) * (0.65f + 0.35f * (1f - norm))
                val a = smAlpha[i] * fade
                if (a <= 0.01f) continue
                val szHalf = (smStartSize[i] + (smEndSize[i] - smStartSize[i]) * norm) * 0.5f
                val cx = smX[i]
                val cy = smY[i]
                val cz = smZ[i]
                val rX = rx * szHalf; val rY = ry * szHalf; val rZ = rz * szHalf
                val uX = ux * szHalf; val uY = uy * szHalf; val uZ = uz * szHalf

                out = putFxQuadRawAlpha(
                    out,
                    cx - rX - uX, cy - rY - uY, cz - rZ - uZ,
                    cx - rX + uX, cy - rY + uY, cz - rZ + uZ,
                    cx + rX + uX, cy + rY + uY, cz + rZ + uZ,
                    cx + rX - uX, cy + rY - uY, cz + rZ - uZ,
                    smR[i], smG[i], smB[i], a
                )
            }

            val vertCount = out / FX_FLOATS_PER_VERTEX
            if (vertCount <= 0) return

            fxBuffer.position(0)
            fxBuffer.put(fxScratchFloats, 0, out)
            fxBuffer.position(0)

            GLES20.glUseProgram(fxProgram)
            GLES20.glUniformMatrix4fv(fxMvpHandle, 1, false, vpMatrix, 0)
            GLES20.glUniform4f(fxColorScaleHandle, 1f, 1f, 1f, 1f)

            GLES20.glEnable(GLES20.GL_BLEND)
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            GLES20.glDepthMask(false)
            GLES20.glDisable(GLES20.GL_CULL_FACE)

            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, fxVboId)
            GLES20.glBufferSubData(GLES20.GL_ARRAY_BUFFER, 0, out * 4, fxBuffer)
            GLES20.glEnableVertexAttribArray(fxPosHandle)
            GLES20.glEnableVertexAttribArray(fxColorHandle)
            GLES20.glVertexAttribPointer(fxPosHandle, 3, GLES20.GL_FLOAT, false, FX_STRIDE_BYTES, 0)
            GLES20.glVertexAttribPointer(fxColorHandle, 4, GLES20.GL_FLOAT, false, FX_STRIDE_BYTES, 3 * 4)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, vertCount)
            GLES20.glDisableVertexAttribArray(fxPosHandle)
            GLES20.glDisableVertexAttribArray(fxColorHandle)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)

            GLES20.glDepthMask(true)
            GLES20.glDisable(GLES20.GL_BLEND)
        }

        private fun drawAdditiveFxBatch() {
            if (fxProgram == 0 || fxVboId == 0) return
            val rx = viewMatrix[0]
            val ry = viewMatrix[4]
            val rz = viewMatrix[8]
            val ux = viewMatrix[1]
            val uy = viewMatrix[5]
            val uz = viewMatrix[9]

            var out = 0

            // Trazadores cruzados 3D (2 ribbons perpendiculares por disparo)
            for (i in 0 until MAX_TRACERS) {
                if (!trActive[i]) continue
                val norm = trAge[i] / trLife[i]
                val headT = (norm * 1.48f).coerceIn(0f, 1f)
                val tailT = (headT - 0.36f).coerceIn(0f, 1f)
                val alpha = (1f - norm) * 0.96f
                val ax = trX0[i] + trDx[i] * tailT
                val ay = trY0[i] + trDy[i] * tailT
                val az = trZ0[i] + trDz[i] * tailT
                val bx = trX0[i] + trDx[i] * headT
                val by = trY0[i] + trDy[i] * headT
                val bz = trZ0[i] + trDz[i] * headT
                val r = trR[i]
                val g = trG[i]
                val b = trB[i]

                out = putFxQuadPremul(
                    out,
                    ax, ay - TRACER_HALF_W, az,
                    ax, ay + TRACER_HALF_W, az,
                    bx, by + TRACER_HALF_W, bz,
                    bx, by - TRACER_HALF_W, bz,
                    r, g, b, alpha * 0.16f, alpha
                )
                val lenXZ = sqrt((trDx[i] * trDx[i] + trDz[i] * trDz[i]).toDouble()).toFloat()
                val invLen = if (lenXZ > 0.001f) 1f / lenXZ else 0f
                val px = -trDz[i] * invLen * TRACER_HALF_W
                val pz = trDx[i] * invLen * TRACER_HALF_W
                out = putFxQuadPremul(
                    out,
                    ax - px, ay, az - pz,
                    ax + px, ay, az + pz,
                    bx + px, by, bz + pz,
                    bx - px, by, bz - pz,
                    r, g, b, alpha * 0.16f, alpha
                )
            }

            // Chispas de impacto orientadas a cámara
            for (i in 0 until MAX_SPARKS) {
                if (!spActive[i]) continue
                val alpha = (1f - spAge[i] / spLife[i]).coerceIn(0f, 1f)
                val s = 0.068f * alpha + 0.024f
                val cx = spX[i]
                val cy = spY[i]
                val cz = spZ[i]
                val rX = rx * s; val rY = ry * s; val rZ = rz * s
                val uX = ux * s; val uY = uy * s; val uZ = uz * s

                out = putFxQuadPremul(
                    out,
                    cx - rX - uX, cy - rY - uY, cz - rZ - uZ,
                    cx - rX + uX, cy - rY + uY, cz - rZ + uZ,
                    cx + rX + uX, cy + rY + uY, cz + rZ + uZ,
                    cx + rX - uX, cy + rY - uY, cz + rZ - uZ,
                    1.0f, 0.74f, 0.24f, alpha, alpha
                )
            }

            val vertCount = out / FX_FLOATS_PER_VERTEX
            if (vertCount <= 0) return

            fxBuffer.position(0)
            fxBuffer.put(fxScratchFloats, 0, out)
            fxBuffer.position(0)

            GLES20.glUseProgram(fxProgram)
            GLES20.glUniformMatrix4fv(fxMvpHandle, 1, false, vpMatrix, 0)
            GLES20.glUniform4f(fxColorScaleHandle, 1f, 1f, 1f, 1f)

            GLES20.glEnable(GLES20.GL_BLEND)
            GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE)
            GLES20.glDepthMask(false)
            GLES20.glDisable(GLES20.GL_CULL_FACE)

            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, fxVboId)
            GLES20.glBufferSubData(GLES20.GL_ARRAY_BUFFER, 0, out * 4, fxBuffer)
            GLES20.glEnableVertexAttribArray(fxPosHandle)
            GLES20.glEnableVertexAttribArray(fxColorHandle)
            GLES20.glVertexAttribPointer(fxPosHandle, 3, GLES20.GL_FLOAT, false, FX_STRIDE_BYTES, 0)
            GLES20.glVertexAttribPointer(fxColorHandle, 4, GLES20.GL_FLOAT, false, FX_STRIDE_BYTES, 3 * 4)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, vertCount)
            GLES20.glDisableVertexAttribArray(fxPosHandle)
            GLES20.glDisableVertexAttribArray(fxColorHandle)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)

            GLES20.glDepthMask(true)
            GLES20.glDisable(GLES20.GL_BLEND)
        }

        private fun putFxQuadPremul(
            offset: Int,
            x0: Float, y0: Float, z0: Float,
            x1: Float, y1: Float, z1: Float,
            x2: Float, y2: Float, z2: Float,
            x3: Float, y3: Float, z3: Float,
            r: Float, g: Float, b: Float,
            tailAlpha: Float, headAlpha: Float
        ): Int {
            var o = offset
            o = putFxVertPremul(o, x0, y0, z0, r, g, b, tailAlpha)
            o = putFxVertPremul(o, x1, y1, z1, r, g, b, tailAlpha)
            o = putFxVertPremul(o, x2, y2, z2, r, g, b, headAlpha)
            o = putFxVertPremul(o, x0, y0, z0, r, g, b, tailAlpha)
            o = putFxVertPremul(o, x2, y2, z2, r, g, b, headAlpha)
            o = putFxVertPremul(o, x3, y3, z3, r, g, b, headAlpha)
            return o
        }

        private fun putFxVertPremul(
            offset: Int,
            x: Float, y: Float, z: Float,
            r: Float, g: Float, b: Float, a: Float
        ): Int {
            val arr = fxScratchFloats
            arr[offset] = x
            arr[offset + 1] = y
            arr[offset + 2] = z
            arr[offset + 3] = r * a
            arr[offset + 4] = g * a
            arr[offset + 5] = b * a
            arr[offset + 6] = a
            return offset + FX_FLOATS_PER_VERTEX
        }

        private fun putFxQuadRawAlpha(
            offset: Int,
            x0: Float, y0: Float, z0: Float,
            x1: Float, y1: Float, z1: Float,
            x2: Float, y2: Float, z2: Float,
            x3: Float, y3: Float, z3: Float,
            r: Float, g: Float, b: Float, a: Float
        ): Int {
            var o = offset
            o = putFxVertRaw(o, x0, y0, z0, r, g, b, a)
            o = putFxVertRaw(o, x1, y1, z1, r, g, b, a)
            o = putFxVertRaw(o, x2, y2, z2, r, g, b, a)
            o = putFxVertRaw(o, x0, y0, z0, r, g, b, a)
            o = putFxVertRaw(o, x2, y2, z2, r, g, b, a)
            o = putFxVertRaw(o, x3, y3, z3, r, g, b, a)
            return o
        }

        private fun putFxVertRaw(
            offset: Int,
            x: Float, y: Float, z: Float,
            r: Float, g: Float, b: Float, a: Float
        ): Int {
            val arr = fxScratchFloats
            arr[offset] = x
            arr[offset + 1] = y
            arr[offset + 2] = z
            arr[offset + 3] = r
            arr[offset + 4] = g
            arr[offset + 5] = b
            arr[offset + 6] = a
            return offset + FX_FLOATS_PER_VERTEX
        }

        private fun buildShaders() {
            rigProgram = compileAndLink(SPLASH_RIG_VS, SPLASH_RIG_FS)
            if (rigProgram != 0) {
                rigMvpHandle = GLES20.glGetUniformLocation(rigProgram, "uMvpMatrix")
                rigModelHandle = GLES20.glGetUniformLocation(rigProgram, "uModelMatrix")
                rigPosHandle = GLES20.glGetAttribLocation(rigProgram, "aPosition")
                rigNormalHandle = GLES20.glGetAttribLocation(rigProgram, "aNormal")
                rigTexCoordHandle = GLES20.glGetAttribLocation(rigProgram, "aTexCoord")
                rigTextureHandle = GLES20.glGetUniformLocation(rigProgram, "uTexture")
                rigLightDirHandle = GLES20.glGetUniformLocation(rigProgram, "uLightDir")
                rigAmbientHandle = GLES20.glGetUniformLocation(rigProgram, "uAmbientColor")
                rigSunColorHandle = GLES20.glGetUniformLocation(rigProgram, "uSunColor")
                rigTintHandle = GLES20.glGetUniformLocation(rigProgram, "uTint")
                rigCameraPosHandle = GLES20.glGetUniformLocation(rigProgram, "uCameraPos")
                rigTeamGlowHandle = GLES20.glGetUniformLocation(rigProgram, "uTeamGlow")
            }

            weaponProgram = compileAndLink(SPLASH_WEAPON_VS, SPLASH_WEAPON_FS)
            if (weaponProgram != 0) {
                weaponMvpHandle = GLES20.glGetUniformLocation(weaponProgram, "uMvpMatrix")
                weaponModelHandle = GLES20.glGetUniformLocation(weaponProgram, "uModelMatrix")
                weaponPosHandle = GLES20.glGetAttribLocation(weaponProgram, "aPosition")
                weaponNormalHandle = GLES20.glGetAttribLocation(weaponProgram, "aNormal")
                weaponColorHandle = GLES20.glGetAttribLocation(weaponProgram, "aColor")
                weaponLightDirHandle = GLES20.glGetUniformLocation(weaponProgram, "uLightDir")
                weaponAmbientHandle = GLES20.glGetUniformLocation(weaponProgram, "uAmbientColor")
                weaponSunColorHandle = GLES20.glGetUniformLocation(weaponProgram, "uSunColor")
                weaponTintHandle = GLES20.glGetUniformLocation(weaponProgram, "uTint")
                weaponFogColorHandle = GLES20.glGetUniformLocation(weaponProgram, "uFogColor")
                weaponFogStartHandle = GLES20.glGetUniformLocation(weaponProgram, "uFogStart")
                weaponFogEndHandle = GLES20.glGetUniformLocation(weaponProgram, "uFogEnd")
            }

            fxProgram = compileAndLink(SPLASH_FX_VS, SPLASH_FX_FS)
            if (fxProgram != 0) {
                fxMvpHandle = GLES20.glGetUniformLocation(fxProgram, "uMvpMatrix")
                fxColorScaleHandle = GLES20.glGetUniformLocation(fxProgram, "uColorScale")
                fxPosHandle = GLES20.glGetAttribLocation(fxProgram, "aPosition")
                fxColorHandle = GLES20.glGetAttribLocation(fxProgram, "aColor")
            }
        }

        private fun compileAndLink(vsSource: String, fsSource: String): Int {
            val vs = compileShader(GLES20.GL_VERTEX_SHADER, vsSource)
            if (vs == 0) return 0
            val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fsSource)
            if (fs == 0) {
                GLES20.glDeleteShader(vs)
                return 0
            }
            val prog = GLES20.glCreateProgram()
            if (prog == 0) {
                GLES20.glDeleteShader(vs)
                GLES20.glDeleteShader(fs)
                return 0
            }
            GLES20.glAttachShader(prog, vs)
            GLES20.glAttachShader(prog, fs)
            GLES20.glLinkProgram(prog)
            GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, statusScratch, 0)
            GLES20.glDeleteShader(vs)
            GLES20.glDeleteShader(fs)
            if (statusScratch[0] == 0) {
                GLES20.glDeleteProgram(prog)
                return 0
            }
            return prog
        }

        private fun compileShader(type: Int, source: String): Int {
            val shader = GLES20.glCreateShader(type)
            if (shader == 0) return 0
            GLES20.glShaderSource(shader, source)
            GLES20.glCompileShader(shader)
            GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, statusScratch, 0)
            if (statusScratch[0] == 0) {
                GLES20.glDeleteShader(shader)
                return 0
            }
            return shader
        }

        private fun uploadDynamicFxVbo() {
            if (fxVboId != 0) {
                vboScratch[0] = fxVboId
                GLES20.glDeleteBuffers(1, vboScratch, 0)
                fxVboId = 0
            }
            GLES20.glGenBuffers(1, vboScratch, 0)
            fxVboId = vboScratch[0]
            if (fxVboId == 0) return
            fxBuffer.position(0)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, fxVboId)
            GLES20.glBufferData(
                GLES20.GL_ARRAY_BUFFER,
                fxScratchFloats.size * 4,
                null,
                GLES20.GL_DYNAMIC_DRAW
            )
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        }

        fun releaseGlResources() {
            var hasTex = false
            for (i in 0 until SOLDIER_COUNT) {
                texScratch[i] = skinTexIds[i]
                if (skinTexIds[i] != 0) hasTex = true
                skinTexIds[i] = 0
            }
            if (hasTex) {
                GLES20.glDeleteTextures(SOLDIER_COUNT, texScratch, 0)
            }
            if (fxVboId != 0) {
                vboScratch[0] = fxVboId
                GLES20.glDeleteBuffers(1, vboScratch, 0)
                fxVboId = 0
            }
            if (rigProgram != 0) {
                GLES20.glDeleteProgram(rigProgram)
                rigProgram = 0
            }
            if (weaponProgram != 0) {
                GLES20.glDeleteProgram(weaponProgram)
                weaponProgram = 0
            }
            if (fxProgram != 0) {
                GLES20.glDeleteProgram(fxProgram)
                fxProgram = 0
            }
            sunArenaMesh.release()
            skyDomeRenderer.release()
            playerRigRenderer.release()
            weaponMeshBank.release()
            playerRig.release()
        }
    }

    companion object {
        private const val SOLDIER_COUNT: Int = 2
        private const val TEAM_RED: Int = 0
        private const val TEAM_BLUE: Int = 1

        // Corredor perimetral despejado de Sun Arena (Sur -> Este -> Norte -> Oeste, 100.8 m)
        private const val LOOP_HALF_X: Float = 10.30f
        private const val LOOP_HALF_Z: Float = 14.90f

        private const val MAX_TRACERS: Int = 18
        private const val MAX_SPARKS: Int = 36
        private const val MAX_SMOKE: Int = 32
        private const val MUZZLE_FLASH_DUR_SEC: Float = 0.085f
        private const val TRACER_HALF_W: Float = 0.036f

        private const val FX_FLOATS_PER_VERTEX: Int = 7
        private const val FX_STRIDE_BYTES: Int = FX_FLOATS_PER_VERTEX * 4

        // Niebla cálida del horizonte de Sun Arena (#F5C28B)
        private const val SUN_FOG_R: Float = 0.961f
        private const val SUN_FOG_G: Float = 0.761f
        private const val SUN_FOG_B: Float = 0.545f
        private const val SUN_FOG_START: Float = 30.0f
        private const val SUN_FOG_END: Float = 82.0f

        private val SOLDIER_WEAPON_IDS: Array<String> = arrayOf("ak47", "m16")

        private const val SPLASH_RIG_VS: String = """
            uniform mat4 uMvpMatrix;
            uniform mat4 uModelMatrix;
            attribute vec3 aPosition;
            attribute vec3 aNormal;
            attribute vec2 aTexCoord;
            varying mediump vec3 vNormal;
            varying mediump vec2 vTexCoord;
            varying mediump vec3 vWorldPos;
            void main() {
                vec4 worldPos = uModelMatrix * vec4(aPosition, 1.0);
                vWorldPos = worldPos.xyz;
                vNormal = (uModelMatrix * vec4(aNormal, 0.0)).xyz;
                vTexCoord = aTexCoord;
                gl_Position = uMvpMatrix * vec4(aPosition, 1.0);
            }
        """

        private const val SPLASH_RIG_FS: String = """
            precision mediump float;
            uniform sampler2D uTexture;
            uniform vec3 uLightDir;
            uniform vec3 uAmbientColor;
            uniform vec3 uSunColor;
            uniform vec3 uTint;
            uniform vec3 uCameraPos;
            uniform vec4 uTeamGlow;
            varying mediump vec3 vNormal;
            varying mediump vec2 vTexCoord;
            varying mediump vec3 vWorldPos;
            void main() {
                vec4 texel = texture2D(uTexture, vTexCoord);
                if (texel.a < 0.1) discard;
                vec3 baseRgb = texel.rgb / max(texel.a, 0.1);
                vec3 n = normalize(vNormal);
                float diffuse = max(dot(n, uLightDir), 0.0);
                vec3 litColor = baseRgb * uTint * (uAmbientColor + uSunColor * diffuse);
                if (uTeamGlow.a > 0.001) {
                    vec3 toCam = uCameraPos - vWorldPos;
                    float camDist = sqrt(max(dot(toCam, toCam), 0.0001));
                    vec3 viewDir = toCam / camDist;
                    float ndv = clamp(abs(dot(n, viewDir)), 0.0, 1.0);
                    float fresnel = 1.0 - ndv;
                    float rim = fresnel * fresnel * (0.45 + 0.55 * fresnel);
                    litColor = litColor + uTeamGlow.rgb * ((0.08 + rim * 0.85) * uTeamGlow.a);
                }
                gl_FragColor = vec4(litColor, 1.0);
            }
        """

        private const val SPLASH_WEAPON_VS: String = """
            uniform mat4 uMvpMatrix;
            uniform mat4 uModelMatrix;
            uniform float uFogStart;
            uniform float uFogEnd;
            attribute vec3 aPosition;
            attribute vec3 aNormal;
            attribute vec3 aColor;
            varying mediump vec3 vNormal;
            varying mediump vec3 vColor;
            varying mediump float vFog;
            void main() {
                vNormal = (uModelMatrix * vec4(aNormal, 0.0)).xyz;
                vColor = aColor;
                vec4 clipPos = uMvpMatrix * vec4(aPosition, 1.0);
                vFog = clamp((clipPos.w - uFogStart) / max(uFogEnd - uFogStart, 0.001), 0.0, 1.0);
                gl_Position = clipPos;
            }
        """

        private const val SPLASH_WEAPON_FS: String = """
            precision mediump float;
            uniform vec3 uLightDir;
            uniform vec3 uAmbientColor;
            uniform vec3 uSunColor;
            uniform vec3 uTint;
            uniform vec3 uFogColor;
            varying mediump vec3 vNormal;
            varying mediump vec3 vColor;
            varying mediump float vFog;
            void main() {
                vec3 n = normalize(vNormal);
                float diffuse = max(dot(n, uLightDir), 0.0);
                vec3 lighting = uAmbientColor + uSunColor * diffuse;
                vec3 litColor = vColor * uTint * lighting;
                gl_FragColor = vec4(mix(litColor, uFogColor, vFog), 1.0);
            }
        """

        private const val SPLASH_FX_VS: String = """
            uniform mat4 uMvpMatrix;
            attribute vec3 aPosition;
            attribute vec4 aColor;
            varying mediump vec4 vColor;
            void main() {
                vColor = aColor;
                gl_Position = uMvpMatrix * vec4(aPosition, 1.0);
            }
        """

        private const val SPLASH_FX_FS: String = """
            precision mediump float;
            uniform vec4 uColorScale;
            varying mediump vec4 vColor;
            void main() {
                gl_FragColor = vColor * uColorScale;
            }
        """
    }
}
