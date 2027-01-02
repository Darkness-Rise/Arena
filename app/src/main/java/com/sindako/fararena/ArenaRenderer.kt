package com.sindako.fararena

import android.opengl.GLES20
import android.opengl.Matrix
import com.sindako.fararena.render.NexterraBasinMesh
import com.sindako.fararena.render.OpenFieldMesh
import com.sindako.fararena.render.SunArenaMesh
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * Renderizador estático VBO (`GL_STATIC_DRAW`) para los mapas de FAR: Arena FPS.
 *
 * - Preasigna los VBOs para `SUN_ARENA`, `OPEN_FIELD` y `NEXTERRA_BASIN` al inicializar.
 * - Cero asignaciones de memoria dentro de [draw] y [drawColoredMap] (`onDrawFrame`).
 */
class ArenaRenderer {

    private class MapGeometryBuffers(spec: ArenaMapData.MapSpec) {
        val floorBuffer: FloatBuffer
        val perimeterBuffer: FloatBuffer
        val wallsBuffer: FloatBuffer
        val coverBuffer: FloatBuffer
        val accentBuffer: FloatBuffer
        val alphaMarkerBuffer: FloatBuffer
        val bravoMarkerBuffer: FloatBuffer

        val floorVertexCount: Int
        val perimeterVertexCount: Int
        val wallsVertexCount: Int
        val coverVertexCount: Int
        val accentVertexCount: Int
        val alphaMarkerVertexCount: Int
        val bravoMarkerVertexCount: Int

        init {
            val floorVerts = createFloorVertices(spec.halfX, spec.halfZ)
            floorVertexCount = floorVerts.size / FLOATS_PER_VERTEX
            floorBuffer = toFloatBuffer(floorVerts)

            val perimVerts = createPerimeterWallVertices(
                spec.halfX,
                spec.halfZ,
                spec.perimeterHeight
            )
            perimeterVertexCount = perimVerts.size / FLOATS_PER_VERTEX
            perimeterBuffer = toFloatBuffer(perimVerts)

            val wallVerts = createObstaclesByStyle(spec, includeWalls = true, includeCover = false)
            wallsVertexCount = wallVerts.size / FLOATS_PER_VERTEX
            wallsBuffer = toFloatBuffer(wallVerts)

            val coverVerts = createObstaclesByStyle(spec, includeWalls = false, includeCover = true)
            coverVertexCount = coverVerts.size / FLOATS_PER_VERTEX
            coverBuffer = toFloatBuffer(coverVerts)

            val accentVerts = createBoxListVertices(spec.accentStrips)
            accentVertexCount = accentVerts.size / FLOATS_PER_VERTEX
            accentBuffer = toFloatBuffer(accentVerts)

            val alphaVerts = createBoxListVertices(spec.alphaMarkers)
            alphaMarkerVertexCount = alphaVerts.size / FLOATS_PER_VERTEX
            alphaMarkerBuffer = toFloatBuffer(alphaVerts)

            val bravoVerts = createBoxListVertices(spec.bravoMarkers)
            bravoMarkerVertexCount = bravoVerts.size / FLOATS_PER_VERTEX
            bravoMarkerBuffer = toFloatBuffer(bravoVerts)
        }
    }

    private val openFieldVboIds: IntArray = IntArray(VBO_COUNT)
    private val modelMatrix: FloatArray = FloatArray(16)
    private val mvpMatrix: FloatArray = FloatArray(16)

    // Geometría preasignada una sola vez para todos los mapas (cero allocs al cambiar o dibujar)
    private val openFieldBuffers: MapGeometryBuffers = MapGeometryBuffers(ArenaMapData.OPEN_SPEC)
    private val sunArenaMesh: SunArenaMesh = SunArenaMesh()
    private val openFieldMesh: OpenFieldMesh = OpenFieldMesh()
    private val nexterraBasinMesh: NexterraBasinMesh = NexterraBasinMesh()

    @Volatile
    var activeMapId: MapId = MapId.SUN_ARENA
        private set

    fun setMapId(mapId: MapId) {
        activeMapId = mapId
    }

    fun onSurfaceCreated() {
        GLES20.glGenBuffers(VBO_COUNT, openFieldVboIds, 0)
        uploadMapBuffers(openFieldVboIds, openFieldBuffers)

        sunArenaMesh.uploadToGpu()
        openFieldMesh.uploadToGpu()
        nexterraBasinMesh.uploadToGpu()
    }

    private fun uploadMapBuffers(vboIds: IntArray, buffers: MapGeometryBuffers) {
        uploadStaticVbo(vboIds[VBO_FLOOR], buffers.floorBuffer)
        uploadStaticVbo(vboIds[VBO_PERIMETER], buffers.perimeterBuffer)
        uploadStaticVbo(vboIds[VBO_WALLS], buffers.wallsBuffer)
        uploadStaticVbo(vboIds[VBO_COVER], buffers.coverBuffer)
        uploadStaticVbo(vboIds[VBO_ACCENT], buffers.accentBuffer)
        uploadStaticVbo(vboIds[VBO_ALPHA_MARK], buffers.alphaMarkerBuffer)
        uploadStaticVbo(vboIds[VBO_BRAVO_MARK], buffers.bravoMarkerBuffer)
    }

    fun drawColoredMap(
        vpMatrix: FloatArray,
        modelHandle: Int,
        mvpHandle: Int,
        tintHandle: Int,
        posHandle: Int,
        normalHandle: Int,
        colorHandle: Int,
        showTeamZoneAccents: Boolean
    ) {
        when (activeMapId) {
            MapId.OPEN_FIELD -> openFieldMesh.draw(
                vpMatrix = vpMatrix,
                modelHandle = modelHandle,
                mvpHandle = mvpHandle,
                tintHandle = tintHandle,
                posHandle = posHandle,
                normalHandle = normalHandle,
                colorHandle = colorHandle,
                showTeamZoneAccents = showTeamZoneAccents
            )
            MapId.NEXTERRA_BASIN -> nexterraBasinMesh.draw(
                vpMatrix = vpMatrix,
                modelHandle = modelHandle,
                mvpHandle = mvpHandle,
                tintHandle = tintHandle,
                posHandle = posHandle,
                normalHandle = normalHandle,
                colorHandle = colorHandle,
                showTeamZoneAccents = showTeamZoneAccents
            )
            else -> sunArenaMesh.draw(
                vpMatrix = vpMatrix,
                modelHandle = modelHandle,
                mvpHandle = mvpHandle,
                tintHandle = tintHandle,
                posHandle = posHandle,
                normalHandle = normalHandle,
                colorHandle = colorHandle,
                showTeamZoneAccents = showTeamZoneAccents
            )
        }
    }

    /**
     * Dibuja la geometría estática del mapa seleccionado usando `solidProgramHandle` ya activo.
     * Cero asignaciones por frame.
     */
    fun draw(
        vpMatrix: FloatArray,
        solidModelHandle: Int,
        solidMvpHandle: Int,
        solidColorHandle: Int,
        solidPosHandle: Int,
        solidNormalHandle: Int,
        showTeamZoneAccents: Boolean
    ) {
        val vboIds = openFieldVboIds
        val buffers = openFieldBuffers

        Matrix.setIdentityM(modelMatrix, 0)
        System.arraycopy(vpMatrix, 0, mvpMatrix, 0, 16)
        GLES20.glUniformMatrix4fv(solidModelHandle, 1, false, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(solidMvpHandle, 1, false, mvpMatrix, 0)

        // Llanura abierta de césped iluminado
        bindVbo(vboIds[VBO_FLOOR], solidPosHandle, solidNormalHandle)
        GLES20.glUniform3f(solidColorHandle, 0.31f, 0.54f, 0.24f)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, buffers.floorVertexCount)

        // Perímetro bajo de piedra / murete campestre
        bindVbo(vboIds[VBO_PERIMETER], solidPosHandle, solidNormalHandle)
        GLES20.glUniform3f(solidColorHandle, 0.62f, 0.57f, 0.48f)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, buffers.perimeterVertexCount)

        // Contenedores / muros altos alejados
        if (buffers.wallsVertexCount > 0) {
            bindVbo(vboIds[VBO_WALLS], solidPosHandle, solidNormalHandle)
            GLES20.glUniform3f(solidColorHandle, 0.46f, 0.49f, 0.45f)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, buffers.wallsVertexCount)
        }

        // Coberturas tácticas dispersas (hormigón / sacos arena)
        if (buffers.coverVertexCount > 0) {
            bindVbo(vboIds[VBO_COVER], solidPosHandle, solidNormalHandle)
            GLES20.glUniform3f(solidColorHandle, 0.68f, 0.62f, 0.52f)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, buffers.coverVertexCount)
        }

        // Líneas de referencia / hito central
        if (buffers.accentVertexCount > 0) {
            bindVbo(vboIds[VBO_ACCENT], solidPosHandle, solidNormalHandle)
            GLES20.glUniform3f(solidColorHandle, 0.78f, 0.72f, 0.50f)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, buffers.accentVertexCount)
        }

        // Marcadores sutiles de base Alpha/Bravo en modo Duelo por Equipos
        if (showTeamZoneAccents) {
            if (buffers.alphaMarkerVertexCount > 0) {
                bindVbo(vboIds[VBO_ALPHA_MARK], solidPosHandle, solidNormalHandle)
                GLES20.glUniform3f(solidColorHandle, 0.22f, 0.50f, 0.90f)
                GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, buffers.alphaMarkerVertexCount)
            }
            if (buffers.bravoMarkerVertexCount > 0) {
                bindVbo(vboIds[VBO_BRAVO_MARK], solidPosHandle, solidNormalHandle)
                GLES20.glUniform3f(solidColorHandle, 0.86f, 0.26f, 0.28f)
                GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, buffers.bravoMarkerVertexCount)
            }
        }
    }

    private fun bindVbo(vboId: Int, posHandle: Int, normalHandle: Int) {
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)
        GLES20.glVertexAttribPointer(posHandle, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, 0)
        GLES20.glVertexAttribPointer(normalHandle, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, NORMAL_OFFSET_BYTES)
    }

    private fun uploadStaticVbo(vboId: Int, data: FloatBuffer) {
        data.position(0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, data.capacity() * BYTES_PER_FLOAT, data, GLES20.GL_STATIC_DRAW)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
    }

    private companion object {
        const val BYTES_PER_FLOAT: Int = 4
        const val FLOATS_PER_VERTEX: Int = 6
        const val STRIDE_BYTES: Int = FLOATS_PER_VERTEX * BYTES_PER_FLOAT
        const val NORMAL_OFFSET_BYTES: Int = 3 * BYTES_PER_FLOAT
        const val VERTICES_PER_BOX: Int = 36

        const val VBO_FLOOR: Int = 0
        const val VBO_PERIMETER: Int = 1
        const val VBO_WALLS: Int = 2
        const val VBO_COVER: Int = 3
        const val VBO_ACCENT: Int = 4
        const val VBO_ALPHA_MARK: Int = 5
        const val VBO_BRAVO_MARK: Int = 6
        const val VBO_COUNT: Int = 7

        private fun toFloatBuffer(vertices: FloatArray): FloatBuffer {
            val bb = ByteBuffer.allocateDirect(vertices.size * BYTES_PER_FLOAT)
            bb.order(ByteOrder.nativeOrder())
            val fb = bb.asFloatBuffer()
            fb.put(vertices)
            fb.position(0)
            return fb
        }

        private fun createFloorVertices(hx: Float, hz: Float): FloatArray = floatArrayOf(
            -hx, 0f, -hz, 0f, 1f, 0f,
            -hx, 0f, hz, 0f, 1f, 0f,
            hx, 0f, hz, 0f, 1f, 0f,
            -hx, 0f, -hz, 0f, 1f, 0f,
            hx, 0f, hz, 0f, 1f, 0f,
            hx, 0f, -hz, 0f, 1f, 0f
        )

        private fun createPerimeterWallVertices(hx: Float, hz: Float, h: Float): FloatArray = floatArrayOf(
            // Norte (-Z) mirando hacia +Z
            -hx, 0f, -hz, 0f, 0f, 1f, hx, 0f, -hz, 0f, 0f, 1f, hx, h, -hz, 0f, 0f, 1f,
            -hx, 0f, -hz, 0f, 0f, 1f, hx, h, -hz, 0f, 0f, 1f, -hx, h, -hz, 0f, 0f, 1f,
            // Sur (+Z) mirando hacia -Z
            hx, 0f, hz, 0f, 0f, -1f, -hx, 0f, hz, 0f, 0f, -1f, -hx, h, hz, 0f, 0f, -1f,
            hx, 0f, hz, 0f, 0f, -1f, -hx, h, hz, 0f, 0f, -1f, hx, h, hz, 0f, 0f, -1f,
            // Oeste (-X) mirando hacia +X
            -hx, 0f, hz, 1f, 0f, 0f, -hx, 0f, -hz, 1f, 0f, 0f, -hx, h, -hz, 1f, 0f, 0f,
            -hx, 0f, hz, 1f, 0f, 0f, -hx, h, -hz, 1f, 0f, 0f, -hx, h, hz, 1f, 0f, 0f,
            // Este (+X) mirando hacia -X
            hx, 0f, -hz, -1f, 0f, 0f, hx, 0f, hz, -1f, 0f, 0f, hx, h, hz, -1f, 0f, 0f,
            hx, 0f, -hz, -1f, 0f, 0f, hx, h, hz, -1f, 0f, 0f, hx, h, -hz, -1f, 0f, 0f
        )

        private fun createObstaclesByStyle(
            spec: ArenaMapData.MapSpec,
            includeWalls: Boolean,
            includeCover: Boolean
        ): FloatArray {
            var boxCount = 0
            for (i in 0 until spec.obstacleCount) {
                val isWall = spec.obstacles[i].style == ArenaMapData.STYLE_WALL
                if ((isWall && includeWalls) || (!isWall && includeCover)) {
                    boxCount++
                }
            }
            val out = FloatArray(boxCount * VERTICES_PER_BOX * FLOATS_PER_VERTEX)
            var cursor = 0
            for (i in 0 until spec.obstacleCount) {
                val box = spec.obstacles[i]
                val isWall = box.style == ArenaMapData.STYLE_WALL
                if ((isWall && includeWalls) || (!isWall && includeCover)) {
                    cursor = appendSolidBox(
                        out, cursor,
                        box.minX, box.maxX, box.minY, box.maxY, box.minZ, box.maxZ
                    )
                }
            }
            return out
        }

        private fun createBoxListVertices(boxes: Array<ArenaMapData.BoxObstacle>): FloatArray {
            val out = FloatArray(boxes.size * VERTICES_PER_BOX * FLOATS_PER_VERTEX)
            var cursor = 0
            for (i in boxes.indices) {
                val b = boxes[i]
                cursor = appendSolidBox(out, cursor, b.minX, b.maxX, b.minY, b.maxY, b.minZ, b.maxZ)
            }
            return out
        }

        private fun appendSolidBox(
            out: FloatArray, start: Int,
            minX: Float, maxX: Float, minY: Float, maxY: Float, minZ: Float, maxZ: Float
        ): Int {
            var i = start
            fun v(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float) {
                out[i++] = x; out[i++] = y; out[i++] = z
                out[i++] = nx; out[i++] = ny; out[i++] = nz
            }
            // -Z
            v(maxX, maxY, minZ, 0f, 0f, -1f); v(maxX, minY, minZ, 0f, 0f, -1f); v(minX, minY, minZ, 0f, 0f, -1f)
            v(maxX, maxY, minZ, 0f, 0f, -1f); v(minX, minY, minZ, 0f, 0f, -1f); v(minX, maxY, minZ, 0f, 0f, -1f)
            // +Z
            v(minX, maxY, maxZ, 0f, 0f, 1f); v(minX, minY, maxZ, 0f, 0f, 1f); v(maxX, minY, maxZ, 0f, 0f, 1f)
            v(minX, maxY, maxZ, 0f, 0f, 1f); v(maxX, minY, maxZ, 0f, 0f, 1f); v(maxX, maxY, maxZ, 0f, 0f, 1f)
            // +X
            v(maxX, maxY, maxZ, 1f, 0f, 0f); v(maxX, minY, maxZ, 1f, 0f, 0f); v(maxX, minY, minZ, 1f, 0f, 0f)
            v(maxX, maxY, maxZ, 1f, 0f, 0f); v(maxX, minY, minZ, 1f, 0f, 0f); v(maxX, maxY, minZ, 1f, 0f, 0f)
            // -X
            v(minX, maxY, minZ, -1f, 0f, 0f); v(minX, minY, minZ, -1f, 0f, 0f); v(minX, minY, maxZ, -1f, 0f, 0f)
            v(minX, maxY, minZ, -1f, 0f, 0f); v(minX, minY, maxZ, -1f, 0f, 0f); v(minX, maxY, maxZ, -1f, 0f, 0f)
            // +Y
            v(maxX, maxY, maxZ, 0f, 1f, 0f); v(maxX, maxY, minZ, 0f, 1f, 0f); v(minX, maxY, minZ, 0f, 1f, 0f)
            v(maxX, maxY, maxZ, 0f, 1f, 0f); v(minX, maxY, minZ, 0f, 1f, 0f); v(minX, maxY, maxZ, 0f, 1f, 0f)
            // -Y
            v(maxX, minY, minZ, 0f, -1f, 0f); v(maxX, minY, maxZ, 0f, -1f, 0f); v(minX, minY, maxZ, 0f, -1f, 0f)
            v(maxX, minY, minZ, 0f, -1f, 0f); v(minX, minY, maxZ, 0f, -1f, 0f); v(minX, minY, minZ, 0f, -1f, 0f)
            return i
        }
    }
}
