package com.sindako.fararena

import android.content.Context
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.os.SystemClock
import android.util.AttributeSet
import android.view.MotionEvent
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
import kotlin.math.max
import kotlin.math.sin

/**
 * Escenario 3D interactivo de armería estilo Blood Strike (OpenGL ES 2.0, API 19+).
 *
 * - Dibuja el degradado táctico, cuadrícula en perspectiva y halo directamente en GLES20
 *   para que los paneles translúcidos de Android floten encima sin conflictos de Z-order.
 * - Reutiliza [WeaponMeshBank] y [WeaponVisualRegistry] incluyendo cargadores/correderas/cerrojos
 *   secundarios y respetando `PlayerRigRenderer.THIRD_PERSON_WEAPON_SCALE` (1.50f).
 * - Cero asignaciones por frame dentro de `onDrawFrame`.
 */
class WeaponShowcase3dView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : GLSurfaceView(context, attrs) {

    private val rendererImpl = WeaponShowcaseRenderer()

    private var lastTouchX: Float = 0f
    private var lastTouchY: Float = 0f
    private var dragging: Boolean = false
    private var activePointerId: Int = MotionEvent.INVALID_POINTER_ID

    init {
        setEGLContextClientVersion(2)
        setEGLConfigChooser(8, 8, 8, 8, 16, 0)
        setRenderer(rendererImpl)
        renderMode = RENDERMODE_CONTINUOUSLY
        isFocusable = false
        isFocusableInTouchMode = false
    }

    fun setWeapon(weaponId: String) {
        rendererImpl.setWeapon(weaponId)
    }

    /**
     * Desplaza el encuadre del escenario 3D en espacio normalizado de cámara para dejar
     * respiración bajo columnas laterales flotantes (`+0.12` = más a la derecha, `0.0` = centro).
     */
    fun setStageFraming(offsetX: Float, offsetY: Float, distanceMult: Float) {
        rendererImpl.setStageFraming(offsetX, offsetY, distanceMult)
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
                lastTouchY = event.y
                dragging = true
                parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging) return true
                val idx = event.findPointerIndex(activePointerId)
                if (idx >= 0) {
                    val x = event.getX(idx)
                    val y = event.getY(idx)
                    val dx = x - lastTouchX
                    val dy = y - lastTouchY
                    lastTouchX = x
                    lastTouchY = y
                    rendererImpl.addDragDelta(dx, dy)
                }
                return true
            }
            MotionEvent.ACTION_POINTER_UP -> {
                val upIndex = event.actionIndex
                if (event.getPointerId(upIndex) == activePointerId) {
                    val nextIndex = if (upIndex == 0) 1 else 0
                    if (nextIndex < event.pointerCount) {
                        activePointerId = event.getPointerId(nextIndex)
                        lastTouchX = event.getX(nextIndex)
                        lastTouchY = event.getY(nextIndex)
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

    private class WeaponShowcaseRenderer : Renderer {

        private val weaponMeshBank = WeaponMeshBank()

        // Matrices y buffers preasignados (cero allocs en onDrawFrame)
        private val viewMatrix = FloatArray(16)
        private val projMatrix = FloatArray(16)
        private val vpMatrix = FloatArray(16)
        private val modelMatrix = FloatArray(16)
        private val partMatrix = FloatArray(16)
        private val worldMatrix = FloatArray(16)
        private val mvpMatrix = FloatArray(16)
        private val stageMatrix = FloatArray(16)
        private val boundsScratch = FloatArray(6)
        private val subBoundsScratch = FloatArray(6)
        private val vboScratch = IntArray(3)
        private val statusScratch = IntArray(1)

        // Geometrías estáticas del fondo y plataforma táctica
        private val bgBuffer: FloatBuffer = buildBackgroundQuadBuffer()
        private val floorBuffer: FloatBuffer = buildTacticalFloorBuffer()
        private val fistsEmblemBuffer: FloatBuffer = buildFistsEmblemBuffer()
        private var bgVboId: Int = 0
        private var floorVboId: Int = 0
        private var fistsVboId: Int = 0
        private var floorVertexCount: Int = 0
        private var fistsVertexCount: Int = 0

        // Shaders y handles
        private var bgProgram: Int = 0
        private var bgPosHandle: Int = -1
        private var bgColorHandle: Int = -1

        private var floorProgram: Int = 0
        private var floorMvpHandle: Int = -1
        private var floorPosHandle: Int = -1
        private var floorColorHandle: Int = -1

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
        private var weaponCameraPosHandle: Int = -1
        private var weaponRimColorHandle: Int = -1

        // Estado de configuración (hilo UI -> hilo GL)
        @Volatile
        private var cfgWeaponId: String = WeaponCatalog.DEFAULT_PRIMARY_ID
        @Volatile
        private var pendingWeaponReload: Boolean = true
        @Volatile
        private var stageOffsetX: Float = 0f
        @Volatile
        private var stageOffsetY: Float = -0.02f
        @Volatile
        private var stageDistanceMult: Float = 1.0f

        // Estado activo (solo hilo GL)
        private var activeSpec: WeaponVisualSpec = WeaponVisualRegistry.resolveForId(WeaponCatalog.DEFAULT_PRIMARY_ID)
        private var isFistsActive: Boolean = false
        private var centerOffsetX: Float = 0f
        private var centerOffsetY: Float = 0f
        private var centerOffsetZ: Float = 0f
        private var fitScale: Float = 1.0f

        // Rotación interactiva con deriva suave en reposo
        @Volatile
        private var targetYawDeg: Float = DEFAULT_YAW_DEG
        @Volatile
        private var targetPitchDeg: Float = DEFAULT_PITCH_DEG
        @Volatile
        private var lastDragMs: Long = 0L
        private var currentYawDeg: Float = DEFAULT_YAW_DEG
        private var currentPitchDeg: Float = DEFAULT_PITCH_DEG
        private var idleTimeSec: Float = 0f
        private var lastFrameMs: Long = 0L

        private var viewAspect: Float = 16f / 9f
        private val camPosX: Float = 0f
        private val camPosY: Float = 0.24f
        private val camPosZ: Float = 1.65f

        init {
            floorVertexCount = floorBuffer.capacity() / STAGE_FLOATS_PER_VERTEX
            fistsVertexCount = fistsEmblemBuffer.capacity() / WEAPON_FLOATS_PER_VERTEX
        }

        fun setWeapon(weaponId: String) {
            if (cfgWeaponId != weaponId) {
                cfgWeaponId = weaponId
                pendingWeaponReload = true
            }
        }

        fun setStageFraming(offsetX: Float, offsetY: Float, distanceMult: Float) {
            stageOffsetX = offsetX.coerceIn(-0.45f, 0.45f)
            stageOffsetY = offsetY.coerceIn(-0.25f, 0.25f)
            stageDistanceMult = distanceMult.coerceIn(0.65f, 1.8f)
        }

        fun addDragDelta(dx: Float, dy: Float) {
            if (dx.isNaN() || dx.isInfinite() || dy.isNaN() || dy.isInfinite()) return
            var nextYaw = targetYawDeg + dx * DRAG_YAW_DEG_PER_PX
            if (nextYaw > 360f) nextYaw -= 360f
            if (nextYaw < -360f) nextYaw += 360f
            targetYawDeg = nextYaw

            val nextPitch = (targetPitchDeg + dy * DRAG_PITCH_DEG_PER_PX).coerceIn(-18f, 22f)
            targetPitchDeg = nextPitch
            lastDragMs = SystemClock.uptimeMillis()
        }

        override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
            GLES20.glClearColor(0.039f, 0.043f, 0.071f, 1.0f)
            GLES20.glEnable(GLES20.GL_DEPTH_TEST)
            GLES20.glDepthFunc(GLES20.GL_LEQUAL)
            GLES20.glDisable(GLES20.GL_CULL_FACE)

            releaseGlResources()
            lastFrameMs = 0L

            buildShaders()
            weaponMeshBank.uploadToGpu()
            uploadStaticStageVbos()
            pendingWeaponReload = true
        }

        override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
            val safeW = if (width <= 0) 1 else width
            val safeH = if (height <= 0) 1 else height
            GLES20.glViewport(0, 0, safeW, safeH)
            viewAspect = safeW.toFloat() / safeH.toFloat()
            updateCameraMatrices()
        }

        private fun updateCameraMatrices() {
            Matrix.perspectiveM(projMatrix, 0, 36f, viewAspect, 0.1f, 20f)
            val dist = camPosZ * stageDistanceMult
            Matrix.setLookAtM(viewMatrix, 0, camPosX, camPosY, dist, 0f, -0.02f, 0f, 0f, 1f, 0f)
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
            idleTimeSec += dt

            if (pendingWeaponReload) {
                reloadActiveWeapon()
            }

            // Deriva suave cuando el usuario no arrastra
            if (nowMs - lastDragMs > IDLE_DRIFT_DELAY_MS) {
                var nextYaw = targetYawDeg + IDLE_DRIFT_DEG_PER_SEC * dt
                if (nextYaw > 360f) nextYaw -= 360f
                targetYawDeg = nextYaw
            }

            val smoothAlpha = if (dt * 10f > 1f) 1f else dt * 10f
            currentYawDeg += (targetYawDeg - currentYawDeg) * smoothAlpha
            currentPitchDeg += (targetPitchDeg - currentPitchDeg) * smoothAlpha

            updateCameraMatrices()
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

            // 1. Fondo degradado táctico Blood Strike
            drawBackground()

            // 2. Superficie táctica / halo bajo el arma
            val sx = stageOffsetX
            val sy = stageOffsetY
            drawTacticalFloor(sx, sy - 0.34f)

            // 3. Modelo 3D del arma enfocada (con flotación sutil y rotación táctil)
            val bobY = sin((idleTimeSec * 1.45f).toDouble()).toFloat() * 0.016f
            drawShowcaseWeapon(sx, sy + bobY)

            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        }

        private fun reloadActiveWeapon() {
            pendingWeaponReload = false
            val spec = WeaponVisualRegistry.resolveForId(cfgWeaponId)
            activeSpec = spec
            isFistsActive = spec.meshId == WeaponVisualRegistry.MESH_FISTS

            if (isFistsActive) {
                centerOffsetX = 0f
                centerOffsetY = 0f
                centerOffsetZ = 0f
                fitScale = 1.0f
                return
            }

            val hasMain = weaponMeshBank.writeBounds(spec.meshId, boundsScratch)
            if (!hasMain) {
                centerOffsetX = 0f
                centerOffsetY = 0f
                centerOffsetZ = 0f
                fitScale = 1.0f
                return
            }

            var minX = boundsScratch[0]
            var maxX = boundsScratch[1]
            var minY = boundsScratch[2]
            var maxY = boundsScratch[3]
            var minZ = boundsScratch[4]
            var maxZ = boundsScratch[5]

            // Expandir bounds con cargador/tambor/caja secundaria si aplica
            val reloadMesh = spec.reloadMeshId
            if (reloadMesh != null && weaponMeshBank.writeBounds(reloadMesh, subBoundsScratch)) {
                minX = minOf(minX, subBoundsScratch[0] + spec.reloadPivotX)
                maxX = maxOf(maxX, subBoundsScratch[1] + spec.reloadPivotX)
                minY = minOf(minY, subBoundsScratch[2] + spec.reloadPivotY)
                maxY = maxOf(maxY, subBoundsScratch[3] + spec.reloadPivotY)
                minZ = minOf(minZ, subBoundsScratch[4] + spec.reloadPivotZ)
                maxZ = maxOf(maxZ, subBoundsScratch[5] + spec.reloadPivotZ)
            }

            // Expandir bounds con corredera/cerrojo secundario si aplica
            val slideMesh = spec.slideMeshId
            if (slideMesh != null && weaponMeshBank.writeBounds(slideMesh, subBoundsScratch)) {
                minX = minOf(minX, subBoundsScratch[0] + spec.slidePivotX)
                maxX = maxOf(maxX, subBoundsScratch[1] + spec.slidePivotX)
                minY = minOf(minY, subBoundsScratch[2] + spec.slidePivotY)
                maxY = maxOf(maxY, subBoundsScratch[3] + spec.slidePivotY)
                minZ = minOf(minZ, subBoundsScratch[4] + spec.slidePivotZ)
                maxZ = maxOf(maxZ, subBoundsScratch[5] + spec.slidePivotZ)
            }

            centerOffsetX = (minX + maxX) * 0.5f
            centerOffsetY = (minY + maxY) * 0.5f
            centerOffsetZ = (minZ + maxZ) * 0.5f

            val spanX = maxX - minX
            val spanY = maxY - minY
            val spanZ = maxZ - minZ
            val dominantSpan = max(max(spanX, spanY), spanZ).coerceAtLeast(0.16f)

            // Escala unificada considerando la referencia THIRD_PERSON_WEAPON_SCALE (1.50f)
            val baseTpRef = spec.thirdPersonScale * PlayerRigRenderer.THIRD_PERSON_WEAPON_SCALE
            val targetExtent = 1.06f
            val normalized = (targetExtent / dominantSpan) * (0.94f + 0.06f * (baseTpRef / 1.3f).coerceIn(0.6f, 1.4f))
            fitScale = normalized.coerceIn(0.75f, 3.6f)
        }

        private fun drawBackground() {
            if (bgProgram == 0 || bgVboId == 0) return
            GLES20.glDisable(GLES20.GL_DEPTH_TEST)
            GLES20.glDepthMask(false)
            GLES20.glUseProgram(bgProgram)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, bgVboId)
            GLES20.glEnableVertexAttribArray(bgPosHandle)
            GLES20.glEnableVertexAttribArray(bgColorHandle)
            GLES20.glVertexAttribPointer(bgPosHandle, 3, GLES20.GL_FLOAT, false, STAGE_STRIDE_BYTES, 0)
            GLES20.glVertexAttribPointer(bgColorHandle, 4, GLES20.GL_FLOAT, false, STAGE_STRIDE_BYTES, 3 * 4)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 6)
            GLES20.glDisableVertexAttribArray(bgPosHandle)
            GLES20.glDisableVertexAttribArray(bgColorHandle)
            GLES20.glDepthMask(true)
            GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        }

        private fun drawTacticalFloor(x: Float, y: Float) {
            if (floorProgram == 0 || floorVboId == 0 || floorVertexCount <= 0) return
            Matrix.setIdentityM(stageMatrix, 0)
            Matrix.translateM(stageMatrix, 0, x, y, 0f)
            Matrix.rotateM(stageMatrix, 0, currentYawDeg * 0.25f, 0f, 1f, 0f)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, stageMatrix, 0)

            GLES20.glUseProgram(floorProgram)
            GLES20.glUniformMatrix4fv(floorMvpHandle, 1, false, mvpMatrix, 0)

            GLES20.glEnable(GLES20.GL_BLEND)
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            GLES20.glDepthMask(false)

            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, floorVboId)
            GLES20.glEnableVertexAttribArray(floorPosHandle)
            GLES20.glEnableVertexAttribArray(floorColorHandle)
            GLES20.glVertexAttribPointer(floorPosHandle, 3, GLES20.GL_FLOAT, false, STAGE_STRIDE_BYTES, 0)
            GLES20.glVertexAttribPointer(floorColorHandle, 4, GLES20.GL_FLOAT, false, STAGE_STRIDE_BYTES, 3 * 4)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, floorVertexCount)
            GLES20.glDisableVertexAttribArray(floorPosHandle)
            GLES20.glDisableVertexAttribArray(floorColorHandle)

            GLES20.glDepthMask(true)
            GLES20.glDisable(GLES20.GL_BLEND)
        }

        private fun drawShowcaseWeapon(offsetX: Float, offsetY: Float) {
            if (weaponProgram == 0) return
            GLES20.glUseProgram(weaponProgram)
            GLES20.glUniform3f(weaponLightDirHandle, 0.45f, 0.65f, 0.61f)
            GLES20.glUniform3f(weaponAmbientHandle, 0.44f, 0.48f, 0.62f)
            GLES20.glUniform3f(weaponSunColorHandle, 0.86f, 0.88f, 0.96f)
            GLES20.glUniform3f(weaponCameraPosHandle, camPosX, camPosY, camPosZ * stageDistanceMult)
            GLES20.glUniform3f(weaponRimColorHandle, 0.42f, 0.44f, 0.96f)

            GLES20.glEnableVertexAttribArray(weaponPosHandle)
            GLES20.glEnableVertexAttribArray(weaponNormalHandle)
            GLES20.glEnableVertexAttribArray(weaponColorHandle)

            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, offsetX, offsetY, 0f)
            Matrix.rotateM(modelMatrix, 0, currentPitchDeg, 1f, 0f, 0f)
            Matrix.rotateM(modelMatrix, 0, currentYawDeg, 0f, 1f, 0f)

            if (isFistsActive) {
                drawFistsEmblem()
            } else {
                val spec = activeSpec
                // Orientar el eje -Z (cañón) de perfil diagonal hacia el visor estilo armería
                Matrix.rotateM(modelMatrix, 0, 90f, 0f, 1f, 0f)
                Matrix.scaleM(modelMatrix, 0, fitScale, fitScale, fitScale)
                Matrix.translateM(modelMatrix, 0, -centerOffsetX, -centerOffsetY, -centerOffsetZ)
                Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)

                if (spec.useVertexColors) {
                    GLES20.glUniform3f(weaponTintHandle, 1.0f, 1.0f, 1.0f)
                } else {
                    GLES20.glUniform3f(weaponTintHandle, spec.fallbackColorR, spec.fallbackColorG, spec.fallbackColorB)
                }
                GLES20.glUniformMatrix4fv(weaponModelHandle, 1, false, modelMatrix, 0)
                GLES20.glUniformMatrix4fv(weaponMvpHandle, 1, false, mvpMatrix, 0)
                weaponMeshBank.bindAndDraw(spec.meshId, weaponPosHandle, weaponNormalHandle, weaponColorHandle)

                val reloadMeshId = spec.reloadMeshId
                if (reloadMeshId != null) {
                    Matrix.setIdentityM(partMatrix, 0)
                    Matrix.translateM(partMatrix, 0, spec.reloadPivotX, spec.reloadPivotY, spec.reloadPivotZ)
                    Matrix.multiplyMM(worldMatrix, 0, modelMatrix, 0, partMatrix, 0)
                    Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, worldMatrix, 0)
                    GLES20.glUniformMatrix4fv(weaponModelHandle, 1, false, worldMatrix, 0)
                    GLES20.glUniformMatrix4fv(weaponMvpHandle, 1, false, mvpMatrix, 0)
                    weaponMeshBank.bindAndDraw(reloadMeshId, weaponPosHandle, weaponNormalHandle, weaponColorHandle)
                }

                val slideMeshId = spec.slideMeshId
                if (slideMeshId != null) {
                    Matrix.setIdentityM(partMatrix, 0)
                    Matrix.translateM(partMatrix, 0, spec.slidePivotX, spec.slidePivotY, spec.slidePivotZ)
                    Matrix.multiplyMM(worldMatrix, 0, modelMatrix, 0, partMatrix, 0)
                    Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, worldMatrix, 0)
                    GLES20.glUniformMatrix4fv(weaponModelHandle, 1, false, worldMatrix, 0)
                    GLES20.glUniformMatrix4fv(weaponMvpHandle, 1, false, mvpMatrix, 0)
                    weaponMeshBank.bindAndDraw(slideMeshId, weaponPosHandle, weaponNormalHandle, weaponColorHandle)
                }
            }

            GLES20.glDisableVertexAttribArray(weaponPosHandle)
            GLES20.glDisableVertexAttribArray(weaponNormalHandle)
            GLES20.glDisableVertexAttribArray(weaponColorHandle)
        }

        private fun drawFistsEmblem() {
            if (fistsVboId == 0 || fistsVertexCount <= 0) return
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            GLES20.glUniform3f(weaponTintHandle, 1.0f, 1.0f, 1.0f)
            GLES20.glUniformMatrix4fv(weaponModelHandle, 1, false, modelMatrix, 0)
            GLES20.glUniformMatrix4fv(weaponMvpHandle, 1, false, mvpMatrix, 0)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, fistsVboId)
            GLES20.glVertexAttribPointer(weaponPosHandle, 3, GLES20.GL_FLOAT, false, WEAPON_STRIDE_BYTES, 0)
            GLES20.glVertexAttribPointer(weaponNormalHandle, 3, GLES20.GL_FLOAT, false, WEAPON_STRIDE_BYTES, 3 * 4)
            GLES20.glVertexAttribPointer(weaponColorHandle, 3, GLES20.GL_FLOAT, false, WEAPON_STRIDE_BYTES, 6 * 4)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, fistsVertexCount)
        }

        private fun buildShaders() {
            bgProgram = compileAndLink(BG_VS, BG_FS)
            if (bgProgram != 0) {
                bgPosHandle = GLES20.glGetAttribLocation(bgProgram, "aPosition")
                bgColorHandle = GLES20.glGetAttribLocation(bgProgram, "aColor")
            }

            floorProgram = compileAndLink(FLOOR_VS, FLOOR_FS)
            if (floorProgram != 0) {
                floorMvpHandle = GLES20.glGetUniformLocation(floorProgram, "uMvpMatrix")
                floorPosHandle = GLES20.glGetAttribLocation(floorProgram, "aPosition")
                floorColorHandle = GLES20.glGetAttribLocation(floorProgram, "aColor")
            }

            weaponProgram = compileAndLink(SHOWCASE_WEAPON_VS, SHOWCASE_WEAPON_FS)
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
                weaponCameraPosHandle = GLES20.glGetUniformLocation(weaponProgram, "uCameraPos")
                weaponRimColorHandle = GLES20.glGetUniformLocation(weaponProgram, "uRimColor")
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

        private fun uploadStaticStageVbos() {
            GLES20.glGenBuffers(3, vboScratch, 0)
            bgVboId = vboScratch[0]
            floorVboId = vboScratch[1]
            fistsVboId = vboScratch[2]

            uploadStaticVbo(bgVboId, bgBuffer)
            uploadStaticVbo(floorVboId, floorBuffer)
            uploadStaticVbo(fistsVboId, fistsEmblemBuffer)
        }

        private fun uploadStaticVbo(vboId: Int, data: FloatBuffer) {
            if (vboId == 0) return
            data.position(0)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)
            GLES20.glBufferData(
                GLES20.GL_ARRAY_BUFFER,
                data.capacity() * 4,
                data,
                GLES20.GL_STATIC_DRAW
            )
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        }

        fun releaseGlResources() {
            if (bgVboId != 0 || floorVboId != 0 || fistsVboId != 0) {
                vboScratch[0] = bgVboId
                vboScratch[1] = floorVboId
                vboScratch[2] = fistsVboId
                GLES20.glDeleteBuffers(3, vboScratch, 0)
                bgVboId = 0
                floorVboId = 0
                fistsVboId = 0
            }
            if (bgProgram != 0) {
                GLES20.glDeleteProgram(bgProgram)
                bgProgram = 0
            }
            if (floorProgram != 0) {
                GLES20.glDeleteProgram(floorProgram)
                floorProgram = 0
            }
            if (weaponProgram != 0) {
                GLES20.glDeleteProgram(weaponProgram)
                weaponProgram = 0
            }
            weaponMeshBank.release()
            pendingWeaponReload = true
        }

        private fun buildBackgroundQuadBuffer(): FloatBuffer {
            // Degradado atmosférico azul-pizarra oscuro / índigo táctico
            val arr = floatArrayOf(
                -1f, -1f, 0f, 0.032f, 0.036f, 0.058f, 1f,
                 1f, -1f, 0f, 0.042f, 0.048f, 0.088f, 1f,
                 1f,  1f, 0f, 0.070f, 0.078f, 0.148f, 1f,

                -1f, -1f, 0f, 0.032f, 0.036f, 0.058f, 1f,
                 1f,  1f, 0f, 0.070f, 0.078f, 0.148f, 1f,
                -1f,  1f, 0f, 0.048f, 0.054f, 0.098f, 1f
            )
            return ByteBuffer.allocateDirect(arr.size * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
                .apply {
                    put(arr)
                    position(0)
                }
        }

        private fun buildTacticalFloorBuffer(): FloatBuffer {
            val segments = 40
            val gridLines = 9 // 9 líneas X + 9 líneas Z como finos quads
            val tris = segments + segments * 2 * 2 + gridLines * 2 * 2
            val arr = FloatArray(tris * 3 * STAGE_FLOATS_PER_VERTEX)
            var idx = 0

            // Disco de sombra suave
            idx = appendDisc(arr, idx, segments, 0f, 0.72f, 0.06f, 0.08f, 0.18f, 0.50f, 0.0f)
            // Anillo táctico exterior
            idx = appendRing(arr, idx, segments, 0.002f, 0.62f, 0.648f, 0.42f, 0.42f, 0.96f, 0.65f)
            // Anillo interior fino
            idx = appendRing(arr, idx, segments, 0.003f, 0.40f, 0.416f, 0.34f, 0.74f, 0.96f, 0.38f)

            // Retícula táctica sutil en suelo
            val halfSpan = 0.88f
            val step = (halfSpan * 2f) / (gridLines - 1)
            val lineHalfW = 0.004f
            for (i in 0 until gridLines) {
                val p = -halfSpan + i * step
                val alpha = if (i == gridLines / 2) 0.24f else 0.11f
                // Línea paralela a Z
                idx = appendQuadXZ(arr, idx, p - lineHalfW, p + lineHalfW, -halfSpan, halfSpan, 0.001f, 0.55f, 0.60f, 0.94f, alpha)
                // Línea paralela a X
                idx = appendQuadXZ(arr, idx, -halfSpan, halfSpan, p - lineHalfW, p + lineHalfW, 0.001f, 0.55f, 0.60f, 0.94f, alpha)
            }

            return ByteBuffer.allocateDirect(idx * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
                .apply {
                    put(arr, 0, idx)
                    position(0)
                }
        }

        private fun buildFistsEmblemBuffer(): FloatBuffer {
            // Dos bloques estilizados tipo guantelete táctico flotante para "Puño limpio"
            val floats = ArrayList<Float>(36 * 6 * WEAPON_FLOATS_PER_VERTEX)
            addLitBox(floats, -0.26f, -0.05f, -0.10f, 0.10f, -0.09f, 0.09f, 0.72f, 0.58f, 0.46f)
            addLitBox(floats, -0.28f, -0.03f, -0.13f, -0.03f, -0.11f, 0.11f, 0.22f, 0.24f, 0.34f)
            addLitBox(floats, 0.05f, 0.26f, -0.10f, 0.10f, -0.09f, 0.09f, 0.72f, 0.58f, 0.46f)
            addLitBox(floats, 0.03f, 0.28f, -0.13f, -0.03f, -0.11f, 0.11f, 0.22f, 0.24f, 0.34f)
            // Guardas metálicas en nudillos
            addLitBox(floats, -0.25f, -0.06f, 0.06f, 0.11f, 0.08f, 0.115f, 0.44f, 0.46f, 0.92f)
            addLitBox(floats, 0.06f, 0.25f, 0.06f, 0.11f, 0.08f, 0.115f, 0.44f, 0.46f, 0.92f)

            val buf = ByteBuffer.allocateDirect(floats.size * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
            for (i in floats.indices) buf.put(floats[i])
            buf.position(0)
            return buf
        }

        private fun addLitBox(
            out: ArrayList<Float>,
            x0: Float, x1: Float,
            y0: Float, y1: Float,
            z0: Float, z1: Float,
            r: Float, g: Float, b: Float
        ) {
            fun v(px: Float, py: Float, pz: Float, nx: Float, ny: Float, nz: Float) {
                out.add(px); out.add(py); out.add(pz)
                out.add(nx); out.add(ny); out.add(nz)
                out.add(r); out.add(g); out.add(b)
            }
            // Front (+Z)
            v(x0, y0, z1, 0f, 0f, 1f); v(x1, y0, z1, 0f, 0f, 1f); v(x1, y1, z1, 0f, 0f, 1f)
            v(x0, y0, z1, 0f, 0f, 1f); v(x1, y1, z1, 0f, 0f, 1f); v(x0, y1, z1, 0f, 0f, 1f)
            // Back (-Z)
            v(x1, y0, z0, 0f, 0f, -1f); v(x0, y0, z0, 0f, 0f, -1f); v(x0, y1, z0, 0f, 0f, -1f)
            v(x1, y0, z0, 0f, 0f, -1f); v(x0, y1, z0, 0f, 0f, -1f); v(x1, y1, z0, 0f, 0f, -1f)
            // Top (+Y)
            v(x0, y1, z1, 0f, 1f, 0f); v(x1, y1, z1, 0f, 1f, 0f); v(x1, y1, z0, 0f, 1f, 0f)
            v(x0, y1, z1, 0f, 1f, 0f); v(x1, y1, z0, 0f, 1f, 0f); v(x0, y1, z0, 0f, 1f, 0f)
            // Bottom (-Y)
            v(x0, y0, z0, 0f, -1f, 0f); v(x1, y0, z0, 0f, -1f, 0f); v(x1, y0, z1, 0f, -1f, 0f)
            v(x0, y0, z0, 0f, -1f, 0f); v(x1, y0, z1, 0f, -1f, 0f); v(x0, y0, z1, 0f, -1f, 0f)
            // Right (+X)
            v(x1, y0, z1, 1f, 0f, 0f); v(x1, y0, z0, 1f, 0f, 0f); v(x1, y1, z0, 1f, 0f, 0f)
            v(x1, y0, z1, 1f, 0f, 0f); v(x1, y1, z0, 1f, 0f, 0f); v(x1, y1, z1, 1f, 0f, 0f)
            // Left (-X)
            v(x0, y0, z0, -1f, 0f, 0f); v(x0, y0, z1, -1f, 0f, 0f); v(x0, y1, z1, -1f, 0f, 0f)
            v(x0, y0, z0, -1f, 0f, 0f); v(x0, y1, z1, -1f, 0f, 0f); v(x0, y1, z0, -1f, 0f, 0f)
        }

        private fun appendDisc(
            out: FloatArray, start: Int, segments: Int, y: Float, radius: Float,
            r: Float, g: Float, b: Float, centerAlpha: Float, edgeAlpha: Float
        ): Int {
            var idx = start
            val step = (2.0 * PI) / segments
            for (i in 0 until segments) {
                val a0 = i * step
                val a1 = (i + 1) * step
                idx = putStageVert(out, idx, 0f, y, 0f, r, g, b, centerAlpha)
                idx = putStageVert(out, idx, (cos(a0) * radius).toFloat(), y, (sin(a0) * radius).toFloat(), r, g, b, edgeAlpha)
                idx = putStageVert(out, idx, (cos(a1) * radius).toFloat(), y, (sin(a1) * radius).toFloat(), r, g, b, edgeAlpha)
            }
            return idx
        }

        private fun appendRing(
            out: FloatArray, start: Int, segments: Int, y: Float,
            innerR: Float, outerR: Float, r: Float, g: Float, b: Float, alpha: Float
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
                idx = putStageVert(out, idx, c0 * innerR, y, s0 * innerR, r, g, b, alpha)
                idx = putStageVert(out, idx, c0 * outerR, y, s0 * outerR, r, g, b, alpha)
                idx = putStageVert(out, idx, c1 * outerR, y, s1 * outerR, r, g, b, alpha)
                idx = putStageVert(out, idx, c0 * innerR, y, s0 * innerR, r, g, b, alpha)
                idx = putStageVert(out, idx, c1 * outerR, y, s1 * outerR, r, g, b, alpha)
                idx = putStageVert(out, idx, c1 * innerR, y, s1 * innerR, r, g, b, alpha)
            }
            return idx
        }

        private fun appendQuadXZ(
            out: FloatArray, start: Int, x0: Float, x1: Float, z0: Float, z1: Float,
            y: Float, r: Float, g: Float, b: Float, a: Float
        ): Int {
            var idx = start
            idx = putStageVert(out, idx, x0, y, z0, r, g, b, a)
            idx = putStageVert(out, idx, x1, y, z0, r, g, b, a)
            idx = putStageVert(out, idx, x1, y, z1, r, g, b, a)
            idx = putStageVert(out, idx, x0, y, z0, r, g, b, a)
            idx = putStageVert(out, idx, x1, y, z1, r, g, b, a)
            idx = putStageVert(out, idx, x0, y, z1, r, g, b, a)
            return idx
        }

        private fun putStageVert(
            out: FloatArray, offset: Int,
            x: Float, y: Float, z: Float,
            r: Float, g: Float, b: Float, a: Float
        ): Int {
            out[offset] = x
            out[offset + 1] = y
            out[offset + 2] = z
            out[offset + 3] = r
            out[offset + 4] = g
            out[offset + 5] = b
            out[offset + 6] = a
            return offset + STAGE_FLOATS_PER_VERTEX
        }
    }

    companion object {
        private const val DEFAULT_YAW_DEG: Float = -24f
        private const val DEFAULT_PITCH_DEG: Float = 8f
        private const val DRAG_YAW_DEG_PER_PX: Float = 0.52f
        private const val DRAG_PITCH_DEG_PER_PX: Float = 0.25f
        private const val IDLE_DRIFT_DELAY_MS: Long = 2200L
        private const val IDLE_DRIFT_DEG_PER_SEC: Float = 12f
        private const val STAGE_FLOATS_PER_VERTEX: Int = 7
        private const val STAGE_STRIDE_BYTES: Int = STAGE_FLOATS_PER_VERTEX * 4
        private const val WEAPON_FLOATS_PER_VERTEX: Int = WeaponMeshBank.FLOATS_PER_VERTEX
        private const val WEAPON_STRIDE_BYTES: Int = WeaponMeshBank.STRIDE_BYTES

        private const val BG_VS: String = """
            attribute vec3 aPosition;
            attribute vec4 aColor;
            varying mediump vec4 vColor;
            void main() {
                vColor = aColor;
                gl_Position = vec4(aPosition.xy, 0.999, 1.0);
            }
        """

        private const val BG_FS: String = """
            precision mediump float;
            varying mediump vec4 vColor;
            void main() {
                gl_FragColor = vColor;
            }
        """

        private const val FLOOR_VS: String = """
            uniform mat4 uMvpMatrix;
            attribute vec3 aPosition;
            attribute vec4 aColor;
            varying mediump vec4 vColor;
            void main() {
                vColor = aColor;
                gl_Position = uMvpMatrix * vec4(aPosition, 1.0);
            }
        """

        private const val FLOOR_FS: String = """
            precision mediump float;
            varying mediump vec4 vColor;
            void main() {
                gl_FragColor = vColor;
            }
        """

        private const val SHOWCASE_WEAPON_VS: String = """
            uniform mat4 uMvpMatrix;
            uniform mat4 uModelMatrix;
            attribute vec3 aPosition;
            attribute vec3 aNormal;
            attribute vec3 aColor;
            varying mediump vec3 vNormal;
            varying mediump vec3 vColor;
            varying mediump vec3 vWorldPos;
            void main() {
                vec4 worldPos = uModelMatrix * vec4(aPosition, 1.0);
                vWorldPos = worldPos.xyz;
                vNormal = (uModelMatrix * vec4(aNormal, 0.0)).xyz;
                vColor = aColor;
                gl_Position = uMvpMatrix * vec4(aPosition, 1.0);
            }
        """

        private const val SHOWCASE_WEAPON_FS: String = """
            precision mediump float;
            uniform vec3 uLightDir;
            uniform vec3 uAmbientColor;
            uniform vec3 uSunColor;
            uniform vec3 uTint;
            uniform vec3 uCameraPos;
            uniform vec3 uRimColor;
            varying mediump vec3 vNormal;
            varying mediump vec3 vColor;
            varying mediump vec3 vWorldPos;
            void main() {
                vec3 n = normalize(vNormal);
                float diff = max(dot(n, uLightDir), 0.0);
                float fill = max(dot(n, vec3(-0.7, 0.25, 0.5)), 0.0) * 0.28;
                vec3 toCam = uCameraPos - vWorldPos;
                float dist = sqrt(max(dot(toCam, toCam), 0.0001));
                vec3 viewDir = toCam / dist;
                vec3 halfVec = normalize(uLightDir + viewDir);
                float spec = pow(max(dot(n, halfVec), 0.0), 22.0) * 0.26;
                float ndv = clamp(abs(dot(n, viewDir)), 0.0, 1.0);
                float rim = (1.0 - ndv) * (1.0 - ndv) * 0.42;
                vec3 lit = vColor * uTint * (uAmbientColor + uSunColor * (diff + fill))
                    + vec3(spec)
                    + uRimColor * rim;
                gl_FragColor = vec4(lit, 1.0);
            }
        """
    }
}
