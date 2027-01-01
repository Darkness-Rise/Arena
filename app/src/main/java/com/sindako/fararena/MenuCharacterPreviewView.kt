package com.sindako.fararena

import android.content.Context
import android.graphics.PixelFormat
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.os.SystemClock
import android.util.AttributeSet
import android.view.MotionEvent
import com.sindako.fararena.render.MinecraftSkinMapper.ArmModel
import com.sindako.fararena.render.PlayerAnimator
import com.sindako.fararena.render.PlayerRig
import com.sindako.fararena.render.PlayerRigRenderer
import com.sindako.fararena.render.WeaponMeshBank
import com.sindako.fararena.render.WeaponVisualRegistry
import com.sindako.fararena.render.WeaponVisualSpec
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Visor 3D interactivo de lobby (OpenGL ES 2.0, API 19+).
 * Permite rotar al personaje arrastrando con el dedo, muestra el arma equipada con la
 * escala unificada `PlayerRigRenderer.THIRD_PERSON_WEAPON_SCALE` (1.50f) y mantiene
 * cero asignaciones por frame en `onDrawFrame`.
 */
class MenuCharacterPreviewView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : GLSurfaceView(context, attrs) {

    private val rendererImpl = MenuCharacterRenderer()

    private var lastTouchX: Float = 0f
    private var dragging: Boolean = false
    private var activePointerId: Int = MotionEvent.INVALID_POINTER_ID

    init {
        SkinRepository.ensureInitialized(context)
        setEGLContextClientVersion(2)
        setEGLConfigChooser(8, 8, 8, 8, 16, 0)
        holder.setFormat(PixelFormat.TRANSLUCENT)
        setZOrderOnTop(true)
        preserveEGLContextOnPause = true
        setRenderer(rendererImpl)
        renderMode = RENDERMODE_CONTINUOUSLY
        isFocusable = false
        isFocusableInTouchMode = false
    }

    fun updateConfig(
        customSkinPath: String,
        fallbackSkinId: Int,
        armModelCode: Int,
        overlayEnabled: Boolean,
        weaponId: String,
        useLinearFiltering: Boolean,
        showWeapon: Boolean = true
    ) {
        rendererImpl.updateConfig(
            customSkinPath = customSkinPath,
            fallbackSkinId = fallbackSkinId,
            armModelCode = armModelCode,
            overlayEnabled = overlayEnabled,
            weaponId = weaponId,
            useLinearFiltering = useLinearFiltering,
            showWeapon = showWeapon
        )
    }

    fun releaseResources() {
        queueEvent {
            rendererImpl.releaseGlResources()
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                activePointerId = event.getPointerId(0)
                lastTouchX = event.x
                dragging = true
                parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging) return true
                val idx = event.findPointerIndex(activePointerId)
                if (idx >= 0) {
                    val x = event.getX(idx)
                    val dx = x - lastTouchX
                    lastTouchX = x
                    rendererImpl.addDragDeltaPx(dx)
                }
                return true
            }
            MotionEvent.ACTION_POINTER_UP -> {
                val upIndex = event.actionIndex
                if (event.getPointerId(upIndex) == activePointerId) {
                    val newIndex = if (upIndex == 0) 1 else 0
                    if (newIndex < event.pointerCount) {
                        activePointerId = event.getPointerId(newIndex)
                        lastTouchX = event.getX(newIndex)
                    } else {
                        dragging = false
                        activePointerId = MotionEvent.INVALID_POINTER_ID
                    }
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragging = false
                activePointerId = MotionEvent.INVALID_POINTER_ID
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private class MenuCharacterRenderer : Renderer {

        private val playerRig = PlayerRig()
        private val weaponMeshBank = WeaponMeshBank()
        private val playerRigRenderer = PlayerRigRenderer(playerRig, weaponMeshBank)
        private val animator = PlayerAnimator()

        // Matrices y buffers preasignados (cero allocs en onDrawFrame)
        private val viewMatrix = FloatArray(16)
        private val projMatrix = FloatArray(16)
        private val vpMatrix = FloatArray(16)
        private val texIdScratch = IntArray(1)
        private val vboIdScratch = IntArray(1)
        private val statusScratch = IntArray(1)

        private val pedestalBuffer: FloatBuffer = buildPedestalBuffer()
        private var pedestalVboId: Int = 0
        private var pedestalVertexCount: Int = 0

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
        private var rigRimColorHandle: Int = -1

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

        private var pedestalProgram: Int = 0
        private var pedestalMvpHandle: Int = -1
        private var pedestalPosHandle: Int = -1
        private var pedestalColorHandle: Int = -1

        private var skinTexId: Int = 0

        // Estado de configuración sincronizado sin asignaciones por frame
        @Volatile
        private var cfgCustomSkinPath: String = ""
        @Volatile
        private var cfgFallbackSkinId: Int = 0
        @Volatile
        private var cfgArmModelCode: Int = GamePrefs.ARM_CLASSIC
        @Volatile
        private var cfgOverlayEnabled: Boolean = true
        @Volatile
        private var cfgWeaponId: String = WeaponCatalog.DEFAULT_PRIMARY_ID
        @Volatile
        private var cfgLinearFilter: Boolean = false
        @Volatile
        private var cfgShowWeapon: Boolean = true
        @Volatile
        private var pendingConfigReload: Boolean = true

        // Copias activas solo del hilo GL
        private var activeArmModel: ArmModel = ArmModel.CLASSIC
        private var activeOverlay: Boolean = true
        private var activeWeaponSpec: WeaponVisualSpec = WeaponVisualRegistry.resolveForId(WeaponCatalog.DEFAULT_PRIMARY_ID)
        private var activeStanceClass: Int = PlayerAnimator.resolveThirdPersonStance(activeWeaponSpec.meshId)
        private var activeFists: Boolean = false
        private var activeShowWeapon: Boolean = true
        private var activeCustomSkinPath: String = ""
        private var activeFallbackSkinId: Int = -1
        private var activeLinearFilter: Boolean = false

        // Control de rotación táctil (hilo UI escribe targetYawDeg, hilo GL suaviza)
        @Volatile
        private var targetYawDeg: Float = INITIAL_YAW_DEG
        private var currentYawDeg: Float = INITIAL_YAW_DEG
        private var lastFrameMs: Long = 0L

        // Vectores de cámara y luz constantes
        private val camX: Float = 0f
        private val camY: Float = 1.04f
        private val camZ: Float = -3.65f
        private val lightDirX: Float = 0.42f
        private val lightDirY: Float = 0.68f
        private val lightDirZ: Float = -0.60f

        init {
            pedestalVertexCount = pedestalBuffer.capacity() / PEDESTAL_FLOATS_PER_VERTEX
        }

        fun updateConfig(
            customSkinPath: String,
            fallbackSkinId: Int,
            armModelCode: Int,
            overlayEnabled: Boolean,
            weaponId: String,
            useLinearFiltering: Boolean,
            showWeapon: Boolean = true
        ) {
            val changed = cfgCustomSkinPath != customSkinPath ||
                cfgFallbackSkinId != fallbackSkinId ||
                cfgArmModelCode != armModelCode ||
                cfgOverlayEnabled != overlayEnabled ||
                cfgWeaponId != weaponId ||
                cfgLinearFilter != useLinearFiltering ||
                cfgShowWeapon != showWeapon
            cfgCustomSkinPath = customSkinPath
            cfgFallbackSkinId = fallbackSkinId
            cfgArmModelCode = armModelCode
            cfgOverlayEnabled = overlayEnabled
            cfgWeaponId = weaponId
            cfgLinearFilter = useLinearFiltering
            cfgShowWeapon = showWeapon
            if (changed) {
                pendingConfigReload = true
            }
        }

        fun addDragDeltaPx(dx: Float) {
            if (dx.isNaN() || dx.isInfinite()) return
            var next = targetYawDeg - dx * DRAG_SENSITIVITY_DEG_PER_PX
            if (next > 360f) next -= 360f
            if (next < -360f) next += 360f
            targetYawDeg = next
        }

        override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
            GLES20.glClearColor(0f, 0f, 0f, 0f)
            GLES20.glEnable(GLES20.GL_DEPTH_TEST)
            GLES20.glDepthFunc(GLES20.GL_LEQUAL)
            GLES20.glDisable(GLES20.GL_CULL_FACE)

            releaseGlResources()
            animator.reset()
            lastFrameMs = 0L

            buildShaders()
            playerRig.uploadToGpu()
            weaponMeshBank.uploadToGpu()
            playerRigRenderer.uploadToGpu()
            playerRigRenderer.resetTextureCache()
            uploadPedestalVbo()

            Matrix.setLookAtM(viewMatrix, 0, camX, camY, camZ, 0f, 0.90f, 0f, 0f, 1f, 0f)
            pendingConfigReload = true
        }

        override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
            val safeW = if (width <= 0) 1 else width
            val safeH = if (height <= 0) 1 else height
            GLES20.glViewport(0, 0, safeW, safeH)
            val aspect = safeW.toFloat() / safeH.toFloat()
            Matrix.perspectiveM(projMatrix, 0, 38f, aspect, 0.25f, 18f)
            Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)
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

            if (pendingConfigReload) {
                reloadActiveConfigOnGlThread()
            }

            // Suavizado exponencial de rotación sin allocs
            val diff = targetYawDeg - currentYawDeg
            val alpha = if (dt * 11f > 1f) 1f else dt * 11f
            currentYawDeg += diff * alpha

            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

            // 1. Pedestal / cuadrícula sutil del lobby
            drawPedestal()

            // 2. Animación idle relajada sin arma (SkinActivity) o con arma equipada (MenuActivity)
            val yawRad = currentYawDeg * DEG_TO_RAD
            val spec = activeWeaponSpec
            if (activeShowWeapon) {
                animator.update(
                    horizontalSpeed = 0f,
                    verticalVelocity = 0f,
                    grounded = true,
                    crouching = false,
                    firing = false,
                    dt = dt,
                    posture = PlayerState.POSTURE_STAND,
                    fistsActive = activeFists,
                    thirdPersonGrip = spec.thirdPersonGrip,
                    plating = false,
                    aiming = false,
                    adsBlendInput = 0f,
                    stanceClass = activeStanceClass
                )
            } else {
                animator.updateShowcaseIdle(dt)
            }
            animator.computeMatrices(
                x = 0f,
                y = 0f,
                z = 0f,
                yawRad = yawRad,
                pitchRad = 0f,
                armModel = activeArmModel,
                foregripOffsetY = spec.thirdPersonForegripY,
                foregripOffsetZ = spec.thirdPersonForegripZ
            )

            // 3. Personaje 3D
            if (rigProgram != 0 && skinTexId > 0) {
                GLES20.glUseProgram(rigProgram)
                GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
                GLES20.glUniform1i(rigTextureHandle, 0)
                GLES20.glUniform3f(rigLightDirHandle, lightDirX, lightDirY, lightDirZ)
                GLES20.glUniform3f(rigAmbientHandle, 0.56f, 0.58f, 0.66f)
                GLES20.glUniform3f(rigSunColorHandle, 0.62f, 0.62f, 0.68f)
                GLES20.glUniform3f(rigCameraPosHandle, camX, camY, camZ)
                GLES20.glUniform3f(rigRimColorHandle, 0.36f, 0.38f, 0.92f)
                GLES20.glEnableVertexAttribArray(rigPosHandle)
                GLES20.glEnableVertexAttribArray(rigNormalHandle)
                GLES20.glEnableVertexAttribArray(rigTexCoordHandle)

                playerRigRenderer.resetTextureCache()
                playerRigRenderer.drawCharacter(
                    animator = animator,
                    armModel = activeArmModel,
                    textureId = skinTexId,
                    drawOverlay = activeOverlay,
                    tintR = 1.0f,
                    tintG = 1.0f,
                    tintB = 1.0f,
                    vpMatrix = vpMatrix,
                    rigModelHandle = rigModelHandle,
                    rigMvpHandle = rigMvpHandle,
                    rigTintHandle = rigTintHandle,
                    rigPosHandle = rigPosHandle,
                    rigNormalHandle = rigNormalHandle,
                    rigTexCoordHandle = rigTexCoordHandle
                )

                GLES20.glDisableVertexAttribArray(rigPosHandle)
                GLES20.glDisableVertexAttribArray(rigNormalHandle)
                GLES20.glDisableVertexAttribArray(rigTexCoordHandle)
            }

            // 4. Arma equipada en mano usando THIRD_PERSON_WEAPON_SCALE = 1.50f (oculta en SkinActivity)
            if (weaponProgram != 0 && activeShowWeapon && !activeFists) {
                GLES20.glUseProgram(weaponProgram)
                GLES20.glUniform3f(weaponLightDirHandle, lightDirX, lightDirY, lightDirZ)
                GLES20.glUniform3f(weaponAmbientHandle, 0.58f, 0.60f, 0.68f)
                GLES20.glUniform3f(weaponSunColorHandle, 0.68f, 0.68f, 0.72f)
                GLES20.glEnableVertexAttribArray(weaponPosHandle)
                GLES20.glEnableVertexAttribArray(weaponNormalHandle)
                GLES20.glEnableVertexAttribArray(weaponColorHandle)

                playerRigRenderer.drawThirdPersonWeapon(
                    handWeaponMatrix = animator.weaponMatrix,
                    spec = spec,
                    muzzleFlash = false,
                    vpMatrix = vpMatrix,
                    weaponModelHandle = weaponModelHandle,
                    weaponMvpHandle = weaponMvpHandle,
                    weaponTintHandle = weaponTintHandle,
                    weaponPosHandle = weaponPosHandle,
                    weaponNormalHandle = weaponNormalHandle,
                    weaponColorHandle = weaponColorHandle
                )

                GLES20.glDisableVertexAttribArray(weaponPosHandle)
                GLES20.glDisableVertexAttribArray(weaponNormalHandle)
                GLES20.glDisableVertexAttribArray(weaponColorHandle)
            }

            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        }

        private fun reloadActiveConfigOnGlThread() {
            pendingConfigReload = false
            val path = cfgCustomSkinPath
            val fallbackId = cfgFallbackSkinId
            val linear = cfgLinearFilter
            val weaponSpec = WeaponVisualRegistry.resolveForId(cfgWeaponId)

            activeArmModel = ArmModel.fromCode(cfgArmModelCode)
            activeOverlay = cfgOverlayEnabled
            activeShowWeapon = cfgShowWeapon
            activeWeaponSpec = weaponSpec
            activeStanceClass = PlayerAnimator.resolveThirdPersonStance(weaponSpec.meshId)
            activeFists = weaponSpec.meshId == WeaponVisualRegistry.MESH_FISTS

            val needTextureReload = skinTexId == 0 ||
                activeCustomSkinPath != path ||
                activeFallbackSkinId != fallbackId ||
                activeLinearFilter != linear
            if (needTextureReload) {
                if (skinTexId != 0) {
                    texIdScratch[0] = skinTexId
                    GLES20.glDeleteTextures(1, texIdScratch, 0)
                    skinTexId = 0
                }
                playerRigRenderer.resetTextureCache()
                skinTexId = SkinRepository.loadSkinTexture(path, fallbackId, linear)
                activeCustomSkinPath = path
                activeFallbackSkinId = fallbackId
                activeLinearFilter = linear
            }
        }

        private fun drawPedestal() {
            if (pedestalProgram == 0 || pedestalVboId == 0 || pedestalVertexCount <= 0) return
            GLES20.glUseProgram(pedestalProgram)
            GLES20.glUniformMatrix4fv(pedestalMvpHandle, 1, false, vpMatrix, 0)

            GLES20.glEnable(GLES20.GL_BLEND)
            GLES20.glBlendFuncSeparate(
                GLES20.GL_SRC_ALPHA,
                GLES20.GL_ONE_MINUS_SRC_ALPHA,
                GLES20.GL_ONE,
                GLES20.GL_ONE_MINUS_SRC_ALPHA
            )
            GLES20.glDepthMask(false)

            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, pedestalVboId)
            GLES20.glEnableVertexAttribArray(pedestalPosHandle)
            GLES20.glEnableVertexAttribArray(pedestalColorHandle)
            GLES20.glVertexAttribPointer(
                pedestalPosHandle, 3, GLES20.GL_FLOAT, false, PEDESTAL_STRIDE_BYTES, 0
            )
            GLES20.glVertexAttribPointer(
                pedestalColorHandle, 4, GLES20.GL_FLOAT, false, PEDESTAL_STRIDE_BYTES, 3 * 4
            )
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, pedestalVertexCount)
            GLES20.glDisableVertexAttribArray(pedestalPosHandle)
            GLES20.glDisableVertexAttribArray(pedestalColorHandle)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)

            GLES20.glDepthMask(true)
            GLES20.glDisable(GLES20.GL_BLEND)
        }

        private fun buildShaders() {
            rigProgram = compileAndLink(LOBBY_RIG_VS, LOBBY_RIG_FS)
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
                rigRimColorHandle = GLES20.glGetUniformLocation(rigProgram, "uRimColor")
            }

            weaponProgram = compileAndLink(LOBBY_WEAPON_VS, LOBBY_WEAPON_FS)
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
            }

            pedestalProgram = compileAndLink(LOBBY_PEDESTAL_VS, LOBBY_PEDESTAL_FS)
            if (pedestalProgram != 0) {
                pedestalMvpHandle = GLES20.glGetUniformLocation(pedestalProgram, "uMvpMatrix")
                pedestalPosHandle = GLES20.glGetAttribLocation(pedestalProgram, "aPosition")
                pedestalColorHandle = GLES20.glGetAttribLocation(pedestalProgram, "aColor")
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
            val program = GLES20.glCreateProgram()
            if (program == 0) {
                GLES20.glDeleteShader(vs)
                GLES20.glDeleteShader(fs)
                return 0
            }
            GLES20.glAttachShader(program, vs)
            GLES20.glAttachShader(program, fs)
            GLES20.glLinkProgram(program)
            GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, statusScratch, 0)
            GLES20.glDeleteShader(vs)
            GLES20.glDeleteShader(fs)
            if (statusScratch[0] == 0) {
                GLES20.glDeleteProgram(program)
                return 0
            }
            return program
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

        private fun uploadPedestalVbo() {
            if (pedestalVboId != 0) {
                vboIdScratch[0] = pedestalVboId
                GLES20.glDeleteBuffers(1, vboIdScratch, 0)
                pedestalVboId = 0
            }
            GLES20.glGenBuffers(1, vboIdScratch, 0)
            pedestalVboId = vboIdScratch[0]
            if (pedestalVboId == 0) return
            pedestalBuffer.position(0)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, pedestalVboId)
            GLES20.glBufferData(
                GLES20.GL_ARRAY_BUFFER,
                pedestalBuffer.capacity() * 4,
                pedestalBuffer,
                GLES20.GL_STATIC_DRAW
            )
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        }

        fun releaseGlResources() {
            if (skinTexId != 0) {
                texIdScratch[0] = skinTexId
                GLES20.glDeleteTextures(1, texIdScratch, 0)
                skinTexId = 0
            }
            if (pedestalVboId != 0) {
                vboIdScratch[0] = pedestalVboId
                GLES20.glDeleteBuffers(1, vboIdScratch, 0)
                pedestalVboId = 0
            }
            if (rigProgram != 0) {
                GLES20.glDeleteProgram(rigProgram)
                rigProgram = 0
            }
            if (weaponProgram != 0) {
                GLES20.glDeleteProgram(weaponProgram)
                weaponProgram = 0
            }
            if (pedestalProgram != 0) {
                GLES20.glDeleteProgram(pedestalProgram)
                pedestalProgram = 0
            }
            playerRigRenderer.resetTextureCache()
            playerRigRenderer.release()
            weaponMeshBank.release()
            playerRig.release()
            activeFallbackSkinId = -1
            pendingConfigReload = true
        }

        private fun buildPedestalBuffer(): FloatBuffer {
            val segments = 32
            // 1 disco central (segments triángulos) + 2 anillos (segments*2 triángulos cada uno)
            val totalTris = segments + segments * 2 + segments * 2
            val floats = FloatArray(totalTris * 3 * PEDESTAL_FLOATS_PER_VERTEX)
            var idx = 0

            // Sombra/base suave bajo los pies (alpha limpio sobre el fondo con cuadrícula)
            idx = appendDisc(floats, idx, segments, 0.002f, 0.60f, 0.08f, 0.10f, 0.18f, 0.46f, 0.0f)
            // Anillo exterior índigo
            idx = appendRing(floats, idx, segments, 0.004f, 0.64f, 0.68f, 0.34f, 0.33f, 0.90f, 0.72f)
            // Anillo interior tenue
            idx = appendRing(floats, idx, segments, 0.005f, 0.46f, 0.485f, 0.48f, 0.52f, 0.94f, 0.38f)

            val buf = ByteBuffer.allocateDirect(idx * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
            buf.put(floats, 0, idx)
            buf.position(0)
            return buf
        }

        private fun appendDisc(
            out: FloatArray,
            start: Int,
            segments: Int,
            y: Float,
            radius: Float,
            r: Float,
            g: Float,
            b: Float,
            centerAlpha: Float,
            edgeAlpha: Float
        ): Int {
            var idx = start
            val step = (2.0 * PI) / segments
            for (i in 0 until segments) {
                val a0 = i * step
                val a1 = (i + 1) * step
                val x0 = (cos(a0) * radius).toFloat()
                val z0 = (sin(a0) * radius).toFloat()
                val x1 = (cos(a1) * radius).toFloat()
                val z1 = (sin(a1) * radius).toFloat()
                idx = putPedestalVert(out, idx, 0f, y, 0f, r, g, b, centerAlpha)
                idx = putPedestalVert(out, idx, x0, y, z0, r, g, b, edgeAlpha)
                idx = putPedestalVert(out, idx, x1, y, z1, r, g, b, edgeAlpha)
            }
            return idx
        }

        private fun appendRing(
            out: FloatArray,
            start: Int,
            segments: Int,
            y: Float,
            innerR: Float,
            outerR: Float,
            r: Float,
            g: Float,
            b: Float,
            alpha: Float
        ): Int {
            var idx = start
            val step = (2.0 * PI) / segments
            for (i in 0 until segments) {
                val a0 = i * step
                val a1 = (i + 1) * step
                val c0 = cos(a0).toFloat()
                val s0 = sin(a0).toFloat()
                val c1 = cos(a1).toFloat()
                val s1 = sin(a1).toFloat()
                val ix0 = c0 * innerR
                val iz0 = s0 * innerR
                val ox0 = c0 * outerR
                val oz0 = s0 * outerR
                val ix1 = c1 * innerR
                val iz1 = s1 * innerR
                val ox1 = c1 * outerR
                val oz1 = s1 * outerR

                idx = putPedestalVert(out, idx, ix0, y, iz0, r, g, b, alpha)
                idx = putPedestalVert(out, idx, ox0, y, oz0, r, g, b, alpha)
                idx = putPedestalVert(out, idx, ox1, y, oz1, r, g, b, alpha)

                idx = putPedestalVert(out, idx, ix0, y, iz0, r, g, b, alpha)
                idx = putPedestalVert(out, idx, ox1, y, oz1, r, g, b, alpha)
                idx = putPedestalVert(out, idx, ix1, y, iz1, r, g, b, alpha)
            }
            return idx
        }

        private fun putPedestalVert(
            out: FloatArray,
            offset: Int,
            x: Float,
            y: Float,
            z: Float,
            r: Float,
            g: Float,
            b: Float,
            a: Float
        ): Int {
            out[offset] = x
            out[offset + 1] = y
            out[offset + 2] = z
            out[offset + 3] = r
            out[offset + 4] = g
            out[offset + 5] = b
            out[offset + 6] = a
            return offset + PEDESTAL_FLOATS_PER_VERTEX
        }
    }

    companion object {
        private const val INITIAL_YAW_DEG: Float = 22f
        private const val DRAG_SENSITIVITY_DEG_PER_PX: Float = 0.55f
        private const val DEG_TO_RAD: Float = (PI / 180.0).toFloat()
        private const val PEDESTAL_FLOATS_PER_VERTEX: Int = 7
        private const val PEDESTAL_STRIDE_BYTES: Int = PEDESTAL_FLOATS_PER_VERTEX * 4

        private const val LOBBY_RIG_VS: String = """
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

        private const val LOBBY_RIG_FS: String = """
            precision mediump float;
            uniform sampler2D uTexture;
            uniform vec3 uLightDir;
            uniform vec3 uAmbientColor;
            uniform vec3 uSunColor;
            uniform vec3 uTint;
            uniform vec3 uCameraPos;
            uniform vec3 uRimColor;
            varying mediump vec3 vNormal;
            varying mediump vec2 vTexCoord;
            varying mediump vec3 vWorldPos;
            void main() {
                vec4 texel = texture2D(uTexture, vTexCoord);
                if (texel.a < 0.1) discard;
                vec3 baseRgb = texel.rgb / max(texel.a, 0.1);
                vec3 n = normalize(vNormal);
                float diffuse = max(dot(n, uLightDir), 0.0);
                vec3 lighting = uAmbientColor + uSunColor * diffuse;
                vec3 toCam = uCameraPos - vWorldPos;
                float camDist = sqrt(max(dot(toCam, toCam), 0.0001));
                vec3 viewDir = toCam / camDist;
                float ndv = clamp(abs(dot(n, viewDir)), 0.0, 1.0);
                float rim = (1.0 - ndv) * (1.0 - ndv) * 0.34;
                vec3 litColor = baseRgb * uTint * lighting + uRimColor * rim;
                gl_FragColor = vec4(litColor, 1.0);
            }
        """

        private const val LOBBY_WEAPON_VS: String = """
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

        private const val LOBBY_WEAPON_FS: String = """
            precision mediump float;
            uniform vec3 uLightDir;
            uniform vec3 uAmbientColor;
            uniform vec3 uSunColor;
            uniform vec3 uTint;
            varying mediump vec3 vNormal;
            varying mediump vec3 vColor;
            void main() {
                vec3 n = normalize(vNormal);
                float diffuse = max(dot(n, uLightDir), 0.0);
                vec3 lighting = uAmbientColor + uSunColor * diffuse;
                gl_FragColor = vec4(vColor * uTint * lighting, 1.0);
            }
        """

        private const val LOBBY_PEDESTAL_VS: String = """
            uniform mat4 uMvpMatrix;
            attribute vec3 aPosition;
            attribute vec4 aColor;
            varying mediump vec4 vColor;
            void main() {
                vColor = aColor;
                gl_Position = uMvpMatrix * vec4(aPosition, 1.0);
            }
        """

        private const val LOBBY_PEDESTAL_FS: String = """
            precision mediump float;
            varying mediump vec4 vColor;
            void main() {
                gl_FragColor = vColor;
            }
        """
    }
}
