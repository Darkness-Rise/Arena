package com.sindako.fararena

import android.opengl.GLES20
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * Renderizador estático VBO (`GL_STATIC_DRAW`) de la arena táctica de 3 carriles.
 *
 * - Paleta oscura `#0B0B0A` / grafito / acentos `#2D2B8C` de alto contraste.
 * - Cero asignaciones de memoria dentro de [draw] (`onDrawFrame`).
 */
class ArenaRenderer {

    private val vboIds: IntArray = IntArray(VBO_COUNT)
    private val modelMatrix: FloatArray = FloatArray(16)
    private val mvpMatrix: FloatArray = FloatArray(16)

    private val floorBuffer: FloatBuffer
    private val perimeterBuffer: FloatBuffer
    private val wallsBuffer: FloatBuffer
    private val coverBuffer: FloatBuffer
    private val accentBuffer: FloatBuffer
    private val alphaMarkerBuffer: FloatBuffer
    private val bravoMarkerBuffer: FloatBuffer

    private val floorVertexCount: Int
    private val perimeterVertexCount: Int
    private val wallsVertexCount: Int
    private val coverVertexCount: Int
    private val accentVertexCount: Int
    private val alphaMarkerVertexCount: Int
    private val bravoMarkerVertexCount: Int

    init {
        val floorVerts = createFloorVertices(ArenaMapData.ARENA_HALF_X, ArenaMapData.ARENA_HALF_Z)
        floorVertexCount = floorVerts.size / FLOATS_PER_VERTEX
        floorBuffer = toFloatBuffer(floorVerts)

        val perimVerts = createPerimeterWallVertices(
            ArenaMapData.ARENA_HALF_X,
            ArenaMapData.ARENA_HALF_Z,
            ArenaMapData.PERIMETER_WALL_HEIGHT
        )
        perimeterVertexCount = perimVerts.size / FLOATS_PER_VERTEX
        perimeterBuffer = toFloatBuffer(perimVerts)

        val wallVerts = createObstaclesByStyle(includeWalls = true, includeCover = false)
        wallsVertexCount = wallVerts.size / FLOATS_PER_VERTEX
        wallsBuffer = toFloatBuffer(wallVerts)

        val coverVerts = createObstaclesByStyle(includeWalls = false, includeCover = true)
        coverVertexCount = coverVerts.size / FLOATS_PER_VERTEX
        coverBuffer = toFloatBuffer(coverVerts)

        val accentVerts = createAccentStripVertices()
        accentVertexCount = accentVerts.size / FLOATS_PER_VERTEX
        accentBuffer = toFloatBuffer(accentVerts)

        val alphaVerts = createTeamFloorZones(isAlpha = true)
        alphaMarkerVertexCount = alphaVerts.size / FLOATS_PER_VERTEX
        alphaMarkerBuffer = toFloatBuffer(alphaVerts)

        val bravoVerts = createTeamFloorZones(isAlpha = false)
        bravoMarkerVertexCount = bravoVerts.size / FLOATS_PER_VERTEX
        bravoMarkerBuffer = toFloatBuffer(bravoVerts)
    }

    fun onSurfaceCreated() {
        GLES20.glGenBuffers(VBO_COUNT, vboIds, 0)
        uploadStaticVbo(vboIds[VBO_FLOOR], floorBuffer)
        uploadStaticVbo(vboIds[VBO_PERIMETER], perimeterBuffer)
        uploadStaticVbo(vboIds[VBO_WALLS], wallsBuffer)
        uploadStaticVbo(vboIds[VBO_COVER], coverBuffer)
        uploadStaticVbo(vboIds[VBO_ACCENT], accentBuffer)
        uploadStaticVbo(vboIds[VBO_ALPHA_MARK], alphaMarkerBuffer)
        uploadStaticVbo(vboIds[VBO_BRAVO_MARK], bravoMarkerBuffer)
    }

    /**
     * Dibuja toda la geometría estática de la arena usando `solidProgramHandle` ya activo.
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
        Matrix.setIdentityM(modelMatrix, 0)
        System.arraycopy(vpMatrix, 0, mvpMatrix, 0, 16)
        GLES20.glUniformMatrix4fv(solidModelHandle, 1, false, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(solidMvpHandle, 1, false, mvpMatrix, 0)

        // Suelo principal oscuro (#0B0B0A / pizarra táctica muy oscura)
        bindVbo(vboIds[VBO_FLOOR], solidPosHandle, solidNormalHandle)
        GLES20.glUniform3f(solidColorHandle, 0.095f, 0.098f, 0.115f)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, floorVertexCount)

        // Perímetro de arena
        bindVbo(vboIds[VBO_PERIMETER], solidPosHandle, solidNormalHandle)
        GLES20.glUniform3f(solidColorHandle, 0.145f, 0.155f, 0.195f)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, perimeterVertexCount)

        // Muros divisores de carriles y pilares de flanqueo
        if (wallsVertexCount > 0) {
            bindVbo(vboIds[VBO_WALLS], solidPosHandle, solidNormalHandle)
            GLES20.glUniform3f(solidColorHandle, 0.21f, 0.23f, 0.30f)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, wallsVertexCount)
        }

        // Coberturas tácticas y cajas de los 3 carriles
        if (coverVertexCount > 0) {
            bindVbo(vboIds[VBO_COVER], solidPosHandle, solidNormalHandle)
            GLES20.glUniform3f(solidColorHandle, 0.27f, 0.29f, 0.36f)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, coverVertexCount)
        }

        // Acentos morado-azul neón #2D2B8C en el centro y carriles
        if (accentVertexCount > 0) {
            bindVbo(vboIds[VBO_ACCENT], solidPosHandle, solidNormalHandle)
            GLES20.glUniform3f(solidColorHandle, 0.176f, 0.169f, 0.549f)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, accentVertexCount)
        }

        // Marcadores sutiles de base Alpha/Bravo en modo Duelo por Equipos
        if (showTeamZoneAccents) {
            if (alphaMarkerVertexCount > 0) {
                bindVbo(vboIds[VBO_ALPHA_MARK], solidPosHandle, solidNormalHandle)
                GLES20.glUniform3f(solidColorHandle, 0.18f, 0.32f, 0.72f)
                GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, alphaMarkerVertexCount)
            }
            if (bravoMarkerVertexCount > 0) {
                bindVbo(vboIds[VBO_BRAVO_MARK], solidPosHandle, solidNormalHandle)
                GLES20.glUniform3f(solidColorHandle, 0.62f, 0.19f, 0.24f)
                GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, bravoMarkerVertexCount)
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

    private fun createObstaclesByStyle(includeWalls: Boolean, includeCover: Boolean): FloatArray {
        var boxCount = 0
        for (i in 0 until ArenaMapData.OBSTACLE_COUNT) {
            val isWall = ArenaMapData.OBSTACLES[i].style == ArenaMapData.STYLE_WALL
            if ((isWall && includeWalls) || (!isWall && includeCover)) {
                boxCount++
            }
        }
        val out = FloatArray(boxCount * VERTICES_PER_BOX * FLOATS_PER_VERTEX)
        var cursor = 0
        for (i in 0 until ArenaMapData.OBSTACLE_COUNT) {
            val box = ArenaMapData.OBSTACLES[i]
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

    private fun createAccentStripVertices(): FloatArray {
        // 7 franjas tácticas #2D2B8C: ribete superior del monolito central + líneas guía de los 3 carriles
        val out = FloatArray(7 * VERTICES_PER_BOX * FLOATS_PER_VERTEX)
        var cursor = 0
        // Ribete neón del monolito central
        cursor = appendSolidBox(out, cursor, -1.39f, 1.39f, 1.54f, 1.66f, -1.39f, 1.39f)
        // Bandas tácticas en el suelo demarcando los 3 carriles
        cursor = appendSolidBox(out, cursor, -4.65f, -4.55f, 0.002f, 0.012f, -13.0f, 13.0f)
        cursor = appendSolidBox(out, cursor, 4.55f, 4.65f, 0.002f, 0.012f, -13.0f, 13.0f)
        // Líneas transversales del sector central (Mid)
        cursor = appendSolidBox(out, cursor, -4.1f, 4.1f, 0.002f, 0.012f, -3.25f, -3.15f)
        cursor = appendSolidBox(out, cursor, -4.1f, 4.1f, 0.002f, 0.012f, 3.15f, 3.25f)
        // Bandas superiores de los pilares laterales
        cursor = appendSolidBox(out, cursor, -10.23f, -8.37f, 2.52f, 2.66f, -0.98f, 0.98f)
        appendSolidBox(out, cursor, 8.37f, 10.23f, 2.52f, 2.66f, -0.98f, 0.98f)
        return out
    }

    private fun createTeamFloorZones(isAlpha: Boolean): FloatArray {
        val out = FloatArray(2 * VERTICES_PER_BOX * FLOATS_PER_VERTEX)
        var cursor = 0
        if (isAlpha) {
            cursor = appendSolidBox(out, cursor, -12.0f, 12.0f, 0.003f, 0.014f, 12.4f, 12.58f)
            appendSolidBox(out, cursor, -3.43f, -1.17f, 1.34f, 1.46f, 10.77f, 11.73f)
        } else {
            cursor = appendSolidBox(out, cursor, -12.0f, 12.0f, 0.003f, 0.014f, -12.58f, -12.4f)
            appendSolidBox(out, cursor, 1.17f, 3.43f, 1.34f, 1.46f, -11.73f, -10.77f)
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
    }
}
