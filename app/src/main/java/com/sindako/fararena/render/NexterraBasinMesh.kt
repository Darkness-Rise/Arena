package com.sindako.fararena.render

import android.opengl.GLES20
import android.opengl.Matrix
import com.sindako.fararena.ArenaMapData
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.sqrt

/**
 * Geometría modular precalculada en VBO estático (`GL_STATIC_DRAW`) para **NEXTERRA_BASIN** (120 × 120 m):
 * - Estética limpia futurista/industrial combinada con naturaleza viva (estilo Nexterra).
 * - Núcleo central elevado con cubierta tecnológica blanca/gris, acentos cian/naranja,
 *   monolito energético, 4 rampas amplias y 4 torres de observación con antenas.
 * - Plataformas de rotación Oeste/Este con rampas amplias para juego vertical BR.
 * - Zona industrial Norte/Sur con hangares abiertos, contenedores modulares, laboratorios y turbinas.
 * - Anillo natural con praderas en tonos verde claro/oscuro, franjas de tierra, colinas/rocas escalonadas,
 *   árboles low-poly (tronco colisionable, copa libre) y arbustos decorativos sin colisión.
 * - API 19 / OpenGL ES 2.0, reutiliza el skybox diurno existente y cero allocs en [draw].
 */
class NexterraBasinMesh {

    private val vboIds: IntArray = IntArray(VBO_COUNT)
    private val modelMatrix: FloatArray = FloatArray(16)
    private val mvpMatrix: FloatArray = FloatArray(16)

    private val mainBuffer: FloatBuffer
    private val alphaBuffer: FloatBuffer
    private val bravoBuffer: FloatBuffer

    private val mainVertexCount: Int
    private val alphaVertexCount: Int
    private val bravoVertexCount: Int

    init {
        val b = VertexBuilder(131072)
        buildNexterraGeometry(b)
        mainVertexCount = b.vertexCount()
        mainBuffer = b.toFloatBuffer()

        b.reset()
        buildMarkerList(b, ArenaMapData.NEXTERRA_SPEC.alphaMarkers, 0.14f, 0.72f, 0.96f)
        alphaVertexCount = b.vertexCount()
        alphaBuffer = b.toFloatBuffer()

        b.reset()
        buildMarkerList(b, ArenaMapData.NEXTERRA_SPEC.bravoMarkers, 0.95f, 0.42f, 0.18f)
        bravoVertexCount = b.vertexCount()
        bravoBuffer = b.toFloatBuffer()
    }

    fun uploadToGpu() {
        release()
        GLES20.glGenBuffers(VBO_COUNT, vboIds, 0)
        uploadStaticVbo(vboIds[VBO_MAIN], mainBuffer)
        uploadStaticVbo(vboIds[VBO_ALPHA], alphaBuffer)
        uploadStaticVbo(vboIds[VBO_BRAVO], bravoBuffer)
    }

    fun release() {
        if (vboIds[0] != 0 || vboIds[1] != 0 || vboIds[2] != 0) {
            GLES20.glDeleteBuffers(VBO_COUNT, vboIds, 0)
            vboIds[0] = 0
            vboIds[1] = 0
            vboIds[2] = 0
        }
    }

    /**
     * Dibuja el mapa Nexterra Basin completo usando `weaponProgramHandle` (`pos + normal + color`, `0 allocs`).
     */
    fun draw(
        vpMatrix: FloatArray,
        modelHandle: Int,
        mvpHandle: Int,
        tintHandle: Int,
        posHandle: Int,
        normalHandle: Int,
        colorHandle: Int,
        showTeamZoneAccents: Boolean
    ) {
        if (vboIds[VBO_MAIN] == 0 || mainVertexCount <= 0) return

        Matrix.setIdentityM(modelMatrix, 0)
        System.arraycopy(vpMatrix, 0, mvpMatrix, 0, 16)
        GLES20.glUniformMatrix4fv(modelHandle, 1, false, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(mvpHandle, 1, false, mvpMatrix, 0)
        GLES20.glUniform3f(tintHandle, 1.0f, 1.0f, 1.0f)

        bindVbo(vboIds[VBO_MAIN], posHandle, normalHandle, colorHandle)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, mainVertexCount)

        if (showTeamZoneAccents) {
            if (vboIds[VBO_ALPHA] != 0 && alphaVertexCount > 0) {
                bindVbo(vboIds[VBO_ALPHA], posHandle, normalHandle, colorHandle)
                GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, alphaVertexCount)
            }
            if (vboIds[VBO_BRAVO] != 0 && bravoVertexCount > 0) {
                bindVbo(vboIds[VBO_BRAVO], posHandle, normalHandle, colorHandle)
                GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, bravoVertexCount)
            }
        }
    }

    private fun bindVbo(vboId: Int, posHandle: Int, normalHandle: Int, colorHandle: Int) {
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)
        GLES20.glVertexAttribPointer(posHandle, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, 0)
        GLES20.glVertexAttribPointer(normalHandle, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, NORMAL_OFFSET_BYTES)
        GLES20.glVertexAttribPointer(colorHandle, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, COLOR_OFFSET_BYTES)
    }

    private fun uploadStaticVbo(vboId: Int, data: FloatBuffer) {
        data.position(0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)
        GLES20.glBufferData(
            GLES20.GL_ARRAY_BUFFER,
            data.capacity() * BYTES_PER_FLOAT,
            data,
            GLES20.GL_STATIC_DRAW
        )
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
    }

    private fun buildMarkerList(
        b: VertexBuilder,
        boxes: Array<ArenaMapData.BoxObstacle>,
        r: Float,
        g: Float,
        bl: Float
    ) {
        for (i in boxes.indices) {
            val box = boxes[i]
            b.addBox(box.minX, box.maxX, box.minY, box.maxY, box.minZ, box.maxZ, r, g, bl)
        }
    }

    private fun buildNexterraGeometry(b: VertexBuilder) {
        val spec = ArenaMapData.NEXTERRA_SPEC
        val hx = spec.halfX
        val hz = spec.halfZ
        val ph = spec.perimeterHeight

        // 1. Terreno natural (verde claro/oscuro), caminos de tierra y plataformas base
        buildTerrainAndRoads(b, hx, hz)

        // 2. Núcleo central elevado + rampas amplias + torres de observación/antenas
        buildCentralTechComplex(b)

        // 3. Plataformas de rotación Oeste / Este con rampas amplias
        buildRotationPlatforms(b)

        // 4. Zona industrial Norte y Sur (hangares abiertos, contenedores, laboratorios, turbinas)
        buildIndustrialZones(b)

        // 5. Coberturas medias de corredores diagonales
        buildDiagonalMidCover(b)

        // 6. Anillo natural: lomas/afloramientos rocosos, rocas de esquina, árboles y arbustos
        buildNaturalRing(b, hx, hz, ph)
    }

    private fun buildTerrainAndRoads(b: VertexBuilder, hx: Float, hz: Float) {
        // Césped base verde limpio (#499944)
        b.addTopQuad(-hx, hx, 0f, -hz, hz, 0.286f, 0.600f, 0.267f)

        // Franjas de vegetación verde clara y oscura para romper la monotonía visual
        b.addTopQuad(-56f, -18f, 0.002f, -56f, -18f, 0.353f, 0.678f, 0.302f)
        b.addTopQuad(18f, 56f, 0.002f, 18f, 56f, 0.353f, 0.678f, 0.302f)
        b.addTopQuad(-56f, -18f, 0.002f, 18f, 56f, 0.227f, 0.506f, 0.224f)
        b.addTopQuad(18f, 56f, 0.002f, -56f, -18f, 0.227f, 0.506f, 0.224f)
        // Bandas claras cerca del horizonte para sensación de cuenca amplia
        b.addTopQuad(-46f, 46f, 0.003f, -20f, 20f, 0.325f, 0.635f, 0.286f)

        // Franjas de tierra / grava cálida (ejes de rotación y anillo perimetral)
        val dirtR = 0.631f; val dirtG = 0.545f; val dirtB = 0.408f
        val pathR = 0.722f; val pathG = 0.651f; val pathB = 0.514f
        // Ejes cardinales hacia el complejo central
        b.addTopQuad(-4.6f, 4.6f, 0.005f, -55f, 55f, dirtR, dirtG, dirtB)
        b.addTopQuad(-55f, 55f, 0.005f, -4.6f, 4.6f, dirtR, dirtG, dirtB)
        b.addTopQuad(-3.1f, 3.1f, 0.008f, -54f, 54f, pathR, pathG, pathB)
        b.addTopQuad(-54f, 54f, 0.008f, -3.1f, 3.1f, pathR, pathG, pathB)

        // Anillo de rotación de tierra alrededor del mapa (radio ~47 m)
        b.addTopQuad(-49f, 49f, 0.004f, -49f, -44f, dirtR, dirtG, dirtB)
        b.addTopQuad(-49f, 49f, 0.004f, 44f, 49f, dirtR, dirtG, dirtB)
        b.addTopQuad(-49f, -44f, 0.004f, -44f, 44f, dirtR, dirtG, dirtB)
        b.addTopQuad(44f, 49f, 0.004f, -44f, 44f, dirtR, dirtG, dirtB)

        // Losas técnicas gris claro / asfalto bajo complejo central y zonas industriales
        val padDarkR = 0.365f; val padDarkG = 0.404f; val padDarkB = 0.451f
        val padLightR = 0.580f; val padLightG = 0.620f; val padLightB = 0.671f
        b.addTopQuad(-19.0f, 19.0f, 0.011f, -19.0f, 19.0f, padDarkR, padDarkG, padDarkB)
        b.addTopQuad(-17.8f, 17.8f, 0.014f, -17.8f, 17.8f, padLightR, padLightG, padLightB)
        // Zonas industriales Norte y Sur
        b.addTopQuad(-38.0f, 38.0f, 0.010f, -45.5f, -25.0f, padDarkR, padDarkG, padDarkB)
        b.addTopQuad(-38.0f, 38.0f, 0.010f, 25.0f, 45.5f, padDarkR, padDarkG, padDarkB)
        // Franjas de señalización cian/naranja en el borde de la plaza central (sin colisión)
        b.addTopQuad(-18.2f, 18.2f, 0.017f, -18.2f, -17.6f, CYAN_R, CYAN_G, CYAN_B)
        b.addTopQuad(-18.2f, 18.2f, 0.017f, 17.6f, 18.2f, CYAN_R, CYAN_G, CYAN_B)
        b.addTopQuad(-18.2f, -17.6f, 0.017f, -17.6f, 17.6f, ORANGE_R, ORANGE_G, ORANGE_B)
        b.addTopQuad(17.6f, 18.2f, 0.017f, -17.6f, 17.6f, ORANGE_R, ORANGE_G, ORANGE_B)
    }

    private fun buildCentralTechComplex(b: VertexBuilder) {
        // Plataforma principal elevada (-11..11, 0..1.80, -11..11)
        b.addBox(-11.0f, 11.0f, 0f, 0.42f, -11.0f, 11.0f, DARK_R, DARK_G, DARK_B)
        b.addBox(-11.0f, 11.0f, 0.42f, 1.56f, -11.0f, 11.0f, METAL_R, METAL_G, METAL_B)
        b.addBox(-11.0f, 11.0f, 1.56f, 1.80f, -11.0f, 11.0f, WHITE_R, WHITE_G, WHITE_B)

        // Molduras cian/naranja visibles en el perímetro de la plataforma
        b.addBox(-11.08f, 11.08f, 1.24f, 1.44f, -11.08f, -10.95f, CYAN_R, CYAN_G, CYAN_B)
        b.addBox(-11.08f, 11.08f, 1.24f, 1.44f, 10.95f, 11.08f, CYAN_R, CYAN_G, CYAN_B)
        b.addBox(-11.08f, -10.95f, 1.24f, 1.44f, -11.08f, 11.08f, ORANGE_R, ORANGE_G, ORANGE_B)
        b.addBox(10.95f, 11.08f, 1.24f, 1.44f, -11.08f, 11.08f, ORANGE_R, ORANGE_G, ORANGE_B)

        // Pasarelas rectas sobre la cubierta hacia el núcleo central
        b.addTopQuad(-2.3f, 2.3f, 1.815f, -10.9f, 10.9f, DARK_R, DARK_G, DARK_B)
        b.addTopQuad(-10.9f, 10.9f, 1.815f, -2.3f, 2.3f, DARK_R, DARK_G, DARK_B)

        // 4 rampas amplias exactas a NEXTERRA_RAMPS
        addTechRampZ(b, -2.4f, 2.4f, -17.0f, -11.0f, 0f, 1.80f, CYAN_R, CYAN_G, CYAN_B)
        addTechRampZ(b, -2.4f, 2.4f, 11.0f, 17.0f, 1.80f, 0f, CYAN_R, CYAN_G, CYAN_B)
        addTechRampX(b, -17.0f, -11.0f, -2.4f, 2.4f, 0f, 1.80f, ORANGE_R, ORANGE_G, ORANGE_B)
        addTechRampX(b, 11.0f, 17.0f, -2.4f, 2.4f, 1.80f, 0f, ORANGE_R, ORANGE_G, ORANGE_B)

        // Núcleo energético central (-2.6..2.6, 1.80..6.40, -2.6..2.6)
        b.addBox(-2.6f, 2.6f, 1.80f, 2.65f, -2.6f, 2.6f, DARK_R, DARK_G, DARK_B)
        b.addBox(-2.3f, 2.3f, 2.65f, 5.20f, -2.3f, 2.3f, WHITE_R, WHITE_G, WHITE_B)
        b.addBox(-2.45f, 2.45f, 3.65f, 4.15f, -2.45f, 2.45f, CYAN_R, CYAN_G, CYAN_B)
        b.addBox(-2.6f, 2.6f, 5.20f, 6.10f, -2.6f, 2.6f, METAL_R, METAL_G, METAL_B)
        b.addBox(-2.8f, 2.8f, 6.10f, 6.45f, -2.8f, 2.8f, ORANGE_R, ORANGE_G, ORANGE_B)
        // Aguja energética / antena superior decorativa (sin colisión necesaria)
        b.addBox(-0.45f, 0.45f, 6.45f, 10.6f, -0.45f, 0.45f, WHITE_R, WHITE_G, WHITE_B)
        b.addBox(-0.72f, 0.72f, 9.0f, 9.45f, -0.72f, 0.72f, CYAN_R, CYAN_G, CYAN_B)

        // Coberturas tácticas bajas sobre la cubierta central
        addTechBarrierL(b, -8.4f, -4.6f, -8.2f, -7.2f, -8.4f, -7.4f, -7.2f, -4.4f, CYAN_R, CYAN_G, CYAN_B)
        addTechBarrierL(b, 4.6f, 8.4f, -8.2f, -7.2f, 7.4f, 8.4f, -7.2f, -4.4f, ORANGE_R, ORANGE_G, ORANGE_B)
        addTechBarrierL(b, -8.4f, -4.6f, 7.2f, 8.2f, -8.4f, -7.4f, 4.4f, 7.2f, ORANGE_R, ORANGE_G, ORANGE_B)
        addTechBarrierL(b, 4.6f, 8.4f, 7.2f, 8.2f, 7.4f, 8.4f, 4.4f, 7.2f, CYAN_R, CYAN_G, CYAN_B)

        // 4 torres de observación / antenas en esquinas del complejo central
        addObservationTower(b, -12.2f, -10.8f, -12.2f, -10.8f, 8.2f, CYAN_R, CYAN_G, CYAN_B)
        addObservationTower(b, 10.8f, 12.2f, -12.2f, -10.8f, 8.2f, ORANGE_R, ORANGE_G, ORANGE_B)
        addObservationTower(b, -12.2f, -10.8f, 10.8f, 12.2f, 8.2f, ORANGE_R, ORANGE_G, ORANGE_B)
        addObservationTower(b, 10.8f, 12.2f, 10.8f, 12.2f, 8.2f, CYAN_R, CYAN_G, CYAN_B)

        // Parapetos de aproximación en los accesos cardinales
        addLowSciFiBarrier(b, -10.8f, -5.2f, -16.8f, -15.6f, 1.25f, CYAN_R, CYAN_G, CYAN_B)
        addLowSciFiBarrier(b, 5.2f, 10.8f, -16.8f, -15.6f, 1.25f, CYAN_R, CYAN_G, CYAN_B)
        addLowSciFiBarrier(b, -10.8f, -5.2f, 15.6f, 16.8f, 1.25f, CYAN_R, CYAN_G, CYAN_B)
        addLowSciFiBarrier(b, 5.2f, 10.8f, 15.6f, 16.8f, 1.25f, CYAN_R, CYAN_G, CYAN_B)
        addLowSciFiBarrier(b, -16.8f, -15.6f, -10.8f, -5.2f, 1.25f, ORANGE_R, ORANGE_G, ORANGE_B)
        addLowSciFiBarrier(b, -16.8f, -15.6f, 5.2f, 10.8f, 1.25f, ORANGE_R, ORANGE_G, ORANGE_B)
        addLowSciFiBarrier(b, 15.6f, 16.8f, -10.8f, -5.2f, 1.25f, ORANGE_R, ORANGE_G, ORANGE_B)
        addLowSciFiBarrier(b, 15.6f, 16.8f, 5.2f, 10.8f, 1.25f, ORANGE_R, ORANGE_G, ORANGE_B)
    }

    private fun buildRotationPlatforms(b: VertexBuilder) {
        // Plataforma de rotación Oeste (-39..-31, 0..1.60, -5.5..5.5)
        addRotationPlatform(b, -39.0f, -31.0f, -5.5f, 5.5f, 1.60f, isWest = true)
        addTechRampZ(b, -37.2f, -32.8f, -10.8f, -5.5f, 0f, 1.60f, ORANGE_R, ORANGE_G, ORANGE_B)
        addTechRampZ(b, -37.2f, -32.8f, 5.5f, 10.8f, 1.60f, 0f, ORANGE_R, ORANGE_G, ORANGE_B)

        // Plataforma de rotación Este (31..39, 0..1.60, -5.5..5.5)
        addRotationPlatform(b, 31.0f, 39.0f, -5.5f, 5.5f, 1.60f, isWest = false)
        addTechRampZ(b, 32.8f, 37.2f, -10.8f, -5.5f, 0f, 1.60f, CYAN_R, CYAN_G, CYAN_B)
        addTechRampZ(b, 32.8f, 37.2f, 5.5f, 10.8f, 1.60f, 0f, CYAN_R, CYAN_G, CYAN_B)
    }

    private fun buildIndustrialZones(b: VertexBuilder) {
        // Hangar abierto Norte (-14..14, -44..-31): 6 pilares + techo alto elevado (paso libre total)
        addOpenHangar(b, northSide = true)
        addModularContainer(b, -6.8f, -3.8f, 2.5f, -40.5f, -34.5f, ORANGE_R, ORANGE_G, ORANGE_B)
        addModularContainer(b, 3.8f, 6.8f, 2.5f, -40.5f, -34.5f, CYAN_R, CYAN_G, CYAN_B)
        addLowSciFiBarrier(b, -1.8f, 1.8f, -35.8f, -34.4f, 1.25f, WHITE_R, WHITE_G, WHITE_B)

        // Bloque de laboratorio Noroeste
        addLabModule(b, -34.0f, -24.0f, 4.0f, -36.0f, -28.0f)
        addModularContainer(b, -24.0f, -18.8f, 2.4f, -30.5f, -27.5f, METAL_R, METAL_G, METAL_B)

        // Módulos de energía / turbinas Noreste
        addEnergyTurbine(b, 24.0f, 28.5f, 3.6f, -35.0f, -30.5f, CYAN_R, CYAN_G, CYAN_B)
        addEnergyTurbine(b, 31.5f, 36.0f, 3.6f, -35.0f, -30.5f, ORANGE_R, ORANGE_G, ORANGE_B)
        addLowSciFiBarrier(b, 25.5f, 34.5f, -26.4f, -25.2f, 1.25f, CYAN_R, CYAN_G, CYAN_B)

        // Hangar abierto Sur (-14..14, 31..44)
        addOpenHangar(b, northSide = false)
        addModularContainer(b, -6.8f, -3.8f, 2.5f, 34.5f, 40.5f, CYAN_R, CYAN_G, CYAN_B)
        addModularContainer(b, 3.8f, 6.8f, 2.5f, 34.5f, 40.5f, ORANGE_R, ORANGE_G, ORANGE_B)
        addLowSciFiBarrier(b, -1.8f, 1.8f, 34.4f, 35.8f, 1.25f, WHITE_R, WHITE_G, WHITE_B)

        // Bloque de laboratorio Sureste
        addLabModule(b, 24.0f, 34.0f, 4.0f, 28.0f, 36.0f)
        addModularContainer(b, 18.8f, 24.0f, 2.4f, 27.5f, 30.5f, METAL_R, METAL_G, METAL_B)

        // Módulos de energía / turbinas Suroeste
        addEnergyTurbine(b, -28.5f, -24.0f, 3.6f, 30.5f, 35.0f, ORANGE_R, ORANGE_G, ORANGE_B)
        addEnergyTurbine(b, -36.0f, -31.5f, 3.6f, 30.5f, 35.0f, CYAN_R, CYAN_G, CYAN_B)
        addLowSciFiBarrier(b, -34.5f, -25.5f, 25.2f, 26.4f, 1.25f, ORANGE_R, ORANGE_G, ORANGE_B)
    }

    private fun buildDiagonalMidCover(b: VertexBuilder) {
        addModularContainer(b, -25.5f, -20.5f, 2.4f, -15.5f, -12.7f, ORANGE_R, ORANGE_G, ORANGE_B)
        addModularContainer(b, 20.5f, 25.5f, 2.4f, 12.7f, 15.5f, ORANGE_R, ORANGE_G, ORANGE_B)
        addModularContainer(b, 12.7f, 15.5f, 2.4f, -25.5f, -20.5f, CYAN_R, CYAN_G, CYAN_B)
        addModularContainer(b, -15.5f, -12.7f, 2.4f, 20.5f, 25.5f, CYAN_R, CYAN_G, CYAN_B)
        addLowSciFiBarrier(b, -28.2f, -24.8f, 13.8f, 15.2f, 1.30f, CYAN_R, CYAN_G, CYAN_B)
        addLowSciFiBarrier(b, 24.8f, 28.2f, -15.2f, -13.8f, 1.30f, ORANGE_R, ORANGE_G, ORANGE_B)
    }

    private fun buildNaturalRing(b: VertexBuilder, hx: Float, hz: Float, ph: Float) {
        // Muro perimetral de roca escalonada + ribete metálico superior sutil
        val rockDarkR = 0.345f; val rockDarkG = 0.337f; val rockDarkB = 0.314f
        val rockMidR = 0.459f; val rockMidG = 0.443f; val rockMidB = 0.408f
        val mossR = 0.278f; val mossG = 0.569f; val mossB = 0.247f
        val thick = 0.9f

        b.addBox(-hx, hx, 0f, ph * 0.65f, -hz, -hz + thick, rockDarkR, rockDarkG, rockDarkB)
        b.addBox(-hx, hx, ph * 0.65f, ph, -hz, -hz + thick * 0.72f, rockMidR, rockMidG, rockMidB)
        b.addBox(-hx, hx, ph, ph + 0.35f, -hz, -hz + thick * 0.75f, mossR, mossG, mossB)

        b.addBox(-hx, hx, 0f, ph * 0.65f, hz - thick, hz, rockDarkR, rockDarkG, rockDarkB)
        b.addBox(-hx, hx, ph * 0.65f, ph, hz - thick * 0.72f, hz, rockMidR, rockMidG, rockMidB)
        b.addBox(-hx, hx, ph, ph + 0.35f, hz - thick * 0.75f, hz, mossR, mossG, mossB)

        b.addBox(-hx, -hx + thick, 0f, ph * 0.65f, -hz, hz, rockDarkR, rockDarkG, rockDarkB)
        b.addBox(-hx, -hx + thick * 0.72f, ph * 0.65f, ph, -hz, hz, rockMidR, rockMidG, rockMidB)
        b.addBox(-hx, -hx + thick * 0.75f, ph, ph + 0.35f, -hz, hz, mossR, mossG, mossB)

        b.addBox(hx - thick, hx, 0f, ph * 0.65f, -hz, hz, rockDarkR, rockDarkG, rockDarkB)
        b.addBox(hx - thick * 0.72f, hx, ph * 0.65f, ph, -hz, hz, rockMidR, rockMidG, rockMidB)
        b.addBox(hx - thick * 0.75f, hx, ph, ph + 0.35f, -hz, hz, mossR, mossG, mossB)

        // Lomas/afloramientos de cobertura natural (coinciden con NEXTERRA_OBSTACLES)
        addSteppedHillRock(b, -49.0f, -43.5f, 2.3f, -22.0f, -16.5f)
        addSteppedHillRock(b, 43.5f, 49.0f, 2.3f, -22.0f, -16.5f)
        addSteppedHillRock(b, -49.0f, -43.5f, 2.3f, 16.5f, 22.0f)
        addSteppedHillRock(b, 43.5f, 49.0f, 2.3f, 16.5f, 22.0f)
        addSteppedHillRock(b, -22.0f, -16.5f, 2.2f, -51.5f, -46.5f)
        addSteppedHillRock(b, 16.5f, 22.0f, 2.2f, -51.5f, -46.5f)
        addSteppedHillRock(b, -22.0f, -16.5f, 2.2f, 46.5f, 51.5f)
        addSteppedHillRock(b, 16.5f, 22.0f, 2.2f, 46.5f, 51.5f)

        // Rocas escalonadas de esquina
        addSteppedHillRock(b, -59.5f, -50.5f, 3.8f, -59.5f, -50.5f)
        addSteppedHillRock(b, 50.5f, 59.5f, 3.8f, -59.5f, -50.5f)
        addSteppedHillRock(b, -59.5f, -50.5f, 3.8f, 50.5f, 59.5f)
        addSteppedHillRock(b, 50.5f, 59.5f, 3.8f, 50.5f, 59.5f)

        // Árboles low-poly (troncos coinciden con AABBs 0.8x0.8; copas >= 3.0 m libres)
        addLowPolyTree(b, -44.0f, -42.0f, 3.0f, 1.35f)
        addLowPolyTree(b, -38.0f, -46.0f, 3.0f, 1.15f)
        addLowPolyTree(b, 44.0f, -42.0f, 3.0f, 1.35f)
        addLowPolyTree(b, 38.0f, -46.0f, 3.0f, 1.15f)
        addLowPolyTree(b, -44.0f, 42.0f, 3.0f, 1.35f)
        addLowPolyTree(b, -38.0f, 46.0f, 3.0f, 1.15f)
        addLowPolyTree(b, 44.0f, 42.0f, 3.0f, 1.35f)
        addLowPolyTree(b, 38.0f, 46.0f, 3.0f, 1.15f)
        addLowPolyTree(b, -46.0f, -8.0f, 3.0f, 1.25f)
        addLowPolyTree(b, -46.0f, 8.0f, 3.0f, 1.25f)
        addLowPolyTree(b, 46.0f, -8.0f, 3.0f, 1.25f)
        addLowPolyTree(b, 46.0f, 8.0f, 3.0f, 1.25f)
        addLowPolyTree(b, -22.0f, -22.0f, 3.0f, 1.15f)
        addLowPolyTree(b, 22.0f, -22.0f, 3.0f, 1.15f)
        addLowPolyTree(b, -22.0f, 22.0f, 3.0f, 1.15f)
        addLowPolyTree(b, 22.0f, 22.0f, 3.0f, 1.15f)

        // Arbustos bajos y vegetación blanda SIN colisión en corredores naturales
        addBushCluster(b, -41.5f, -38.5f, 1.3f)
        addBushCluster(b, 41.5f, -38.5f, 1.3f)
        addBushCluster(b, -41.5f, 38.5f, 1.3f)
        addBushCluster(b, 41.5f, 38.5f, 1.3f)
        addBushCluster(b, -52.5f, -15.0f, 1.4f)
        addBushCluster(b, 52.5f, -15.0f, 1.4f)
        addBushCluster(b, -52.5f, 15.0f, 1.4f)
        addBushCluster(b, 52.5f, 15.0f, 1.4f)
        addBushCluster(b, -15.5f, -52.5f, 1.25f)
        addBushCluster(b, 15.5f, -52.5f, 1.25f)
        addBushCluster(b, -15.5f, 52.5f, 1.25f)
        addBushCluster(b, 15.5f, 52.5f, 1.25f)
        addBushCluster(b, -20.0f, -19.0f, 1.0f)
        addBushCluster(b, 20.0f, -19.0f, 1.0f)
        addBushCluster(b, -20.0f, 19.0f, 1.0f)
        addBushCluster(b, 20.0f, 19.0f, 1.0f)
        addBushCluster(b, -36.5f, -15.5f, 1.1f)
        addBushCluster(b, 36.5f, 15.5f, 1.1f)
        addBushCluster(b, -36.5f, 15.5f, 1.1f)
        addBushCluster(b, 36.5f, -15.5f, 1.1f)
    }

    // -------------------------------------------------------------------------
    // Constructores modulares sci-fi & naturaleza (low-poly limpio)
    // -------------------------------------------------------------------------

    private fun addTechBarrierL(
        b: VertexBuilder,
        ax0: Float, ax1: Float, az0: Float, az1: Float,
        bx0: Float, bx1: Float, bz0: Float, bz1: Float,
        ar: Float, ag: Float, ab: Float
    ) {
        addLowSciFiBarrier(b, ax0, ax1, az0, az1, 1.25f, ar, ag, ab)
        addLowSciFiBarrier(b, bx0, bx1, bz0, bz1, 1.25f, ar, ag, ab)
    }

    private fun addLowSciFiBarrier(
        b: VertexBuilder,
        minX: Float, maxX: Float, minZ: Float, maxZ: Float,
        height: Float,
        ar: Float, ag: Float, ab: Float,
        baseY: Float = 0f
    ) {
        val y0 = baseY
        val yTop = baseY + height
        val yTrim = baseY + height * 0.72f
        b.addBox(minX, maxX, y0, y0 + 0.25f, minZ, maxZ, DARK_R, DARK_G, DARK_B)
        b.addBox(minX + 0.02f, maxX - 0.02f, y0 + 0.25f, yTrim, minZ + 0.02f, maxZ - 0.02f, WHITE_R, WHITE_G, WHITE_B)
        b.addBox(minX + 0.01f, maxX - 0.01f, yTrim, yTrim + 0.14f, minZ + 0.01f, maxZ - 0.01f, ar, ag, ab)
        b.addBox(minX, maxX, yTrim + 0.14f, yTop, minZ, maxZ, METAL_R, METAL_G, METAL_B)
    }

    private fun addObservationTower(
        b: VertexBuilder,
        minX: Float, maxX: Float, minZ: Float, maxZ: Float,
        height: Float,
        ar: Float, ag: Float, ab: Float
    ) {
        val cx = (minX + maxX) * 0.5f
        val cz = (minZ + maxZ) * 0.5f
        b.addBox(minX, maxX, 0f, 1.9f, minZ, maxZ, DARK_R, DARK_G, DARK_B)
        b.addBox(minX + 0.08f, maxX - 0.08f, 1.9f, height - 1.1f, minZ + 0.08f, maxZ - 0.08f, METAL_R, METAL_G, METAL_B)
        b.addBox(minX - 0.16f, maxX + 0.16f, height - 1.1f, height - 0.35f, minZ - 0.16f, maxZ + 0.16f, WHITE_R, WHITE_G, WHITE_B)
        b.addBox(minX - 0.22f, maxX + 0.22f, height - 0.35f, height, minZ - 0.22f, maxZ + 0.22f, ar, ag, ab)
        // Mástil de antena superior decorativo
        b.addBox(cx - 0.10f, cx + 0.10f, height, height + 3.4f, cz - 0.10f, cz + 0.10f, DARK_R, DARK_G, DARK_B)
        b.addBox(cx - 0.28f, cx + 0.28f, height + 2.8f, height + 3.15f, cz - 0.28f, cz + 0.28f, ar, ag, ab)
    }

    private fun addRotationPlatform(
        b: VertexBuilder,
        minX: Float, maxX: Float, minZ: Float, maxZ: Float,
        height: Float,
        isWest: Boolean
    ) {
        val ar = if (isWest) ORANGE_R else CYAN_R
        val ag = if (isWest) ORANGE_G else CYAN_G
        val ab = if (isWest) ORANGE_B else CYAN_B
        b.addBox(minX, maxX, 0f, 0.35f, minZ, maxZ, DARK_R, DARK_G, DARK_B)
        b.addBox(minX, maxX, 0.35f, height - 0.22f, minZ, maxZ, METAL_R, METAL_G, METAL_B)
        b.addBox(minX, maxX, height - 0.22f, height, minZ, maxZ, WHITE_R, WHITE_G, WHITE_B)
        b.addBox(minX - 0.08f, maxX + 0.08f, height - 0.42f, height - 0.22f, minZ - 0.08f, maxZ + 0.08f, ar, ag, ab)
        // Dos coberturas bajas sobre la plataforma (coinciden con NEXTERRA_OBSTACLES)
        if (isWest) {
            addLowSciFiBarrier(b, -38.6f, -37.6f, -4.8f, -1.8f, 1.15f, ar, ag, ab, baseY = height)
            addLowSciFiBarrier(b, -38.6f, -37.6f, 1.8f, 4.8f, 1.15f, ar, ag, ab, baseY = height)
        } else {
            addLowSciFiBarrier(b, 37.6f, 38.6f, -4.8f, -1.8f, 1.15f, ar, ag, ab, baseY = height)
            addLowSciFiBarrier(b, 37.6f, 38.6f, 1.8f, 4.8f, 1.15f, ar, ag, ab, baseY = height)
        }
    }

    private fun addOpenHangar(b: VertexBuilder, northSide: Boolean) {
        val z0 = if (northSide) -43.8f else 31.2f
        val z1 = if (northSide) -42.6f else 32.4f
        val z2 = if (northSide) -38.1f else 36.9f
        val z3 = if (northSide) -36.9f else 38.1f
        val z4 = if (northSide) -32.4f else 42.6f
        val z5 = if (northSide) -31.2f else 43.8f
        val minZRoof = if (northSide) -44.2f else 30.8f
        val maxZRoof = if (northSide) -30.8f else 44.2f
        val ar = if (northSide) CYAN_R else ORANGE_R
        val ag = if (northSide) CYAN_G else ORANGE_G
        val ab = if (northSide) CYAN_B else ORANGE_B

        // 6 pilares metálicos (coinciden con AABBs)
        addHangarPillar(b, -13.8f, -12.6f, z0, z1, ar, ag, ab)
        addHangarPillar(b, -13.8f, -12.6f, z2, z3, ar, ag, ab)
        addHangarPillar(b, -13.8f, -12.6f, z4, z5, ar, ag, ab)
        addHangarPillar(b, 12.6f, 13.8f, z0, z1, ar, ag, ab)
        addHangarPillar(b, 12.6f, 13.8f, z2, z3, ar, ag, ab)
        addHangarPillar(b, 12.6f, 13.8f, z4, z5, ar, ag, ab)

        // Techumbre alta abierta (y = 4.6..5.45 m — despejada para combate inferior)
        b.addBox(-14.6f, 14.6f, 4.6f, 5.25f, minZRoof, maxZRoof, WHITE_R, WHITE_G, WHITE_B)
        b.addBox(-14.8f, 14.8f, 4.55f, 4.78f, minZRoof - 0.1f, minZRoof + 0.55f, ar, ag, ab)
        b.addBox(-14.8f, 14.8f, 4.55f, 4.78f, maxZRoof - 0.55f, maxZRoof + 0.1f, ar, ag, ab)
        // Paneles de techo industriales (visual)
        b.addBox(-11.0f, -4.0f, 5.25f, 5.60f, minZRoof + 1.5f, maxZRoof - 1.5f, METAL_R, METAL_G, METAL_B)
        b.addBox(4.0f, 11.0f, 5.25f, 5.60f, minZRoof + 1.5f, maxZRoof - 1.5f, METAL_R, METAL_G, METAL_B)
    }

    private fun addHangarPillar(
        b: VertexBuilder,
        minX: Float, maxX: Float, minZ: Float, maxZ: Float,
        ar: Float, ag: Float, ab: Float
    ) {
        b.addBox(minX, maxX, 0f, 0.9f, minZ, maxZ, DARK_R, DARK_G, DARK_B)
        b.addBox(minX + 0.05f, maxX - 0.05f, 0.9f, 3.8f, minZ + 0.05f, maxZ - 0.05f, METAL_R, METAL_G, METAL_B)
        b.addBox(minX, maxX, 3.8f, 4.6f, minZ, maxZ, ar, ag, ab)
    }

    private fun addModularContainer(
        b: VertexBuilder,
        minX: Float, maxX: Float, height: Float,
        minZ: Float, maxZ: Float,
        ar: Float, ag: Float, ab: Float
    ) {
        b.addBox(minX, maxX, 0f, 0.22f, minZ, maxZ, DARK_R, DARK_G, DARK_B)
        b.addBox(minX + 0.04f, maxX - 0.04f, 0.22f, height - 0.22f, minZ + 0.04f, maxZ - 0.04f, ar, ag, ab)
        b.addBox(minX, maxX, height - 0.22f, height, minZ, maxZ, WHITE_R, WHITE_G, WHITE_B)
        // Banda lateral limpia de laboratorio/transporte
        b.addBox(minX + 0.02f, maxX - 0.02f, height * 0.45f, height * 0.56f, minZ + 0.02f, maxZ - 0.02f, DARK_R, DARK_G, DARK_B)
    }

    private fun addLabModule(
        b: VertexBuilder,
        minX: Float, maxX: Float, height: Float,
        minZ: Float, maxZ: Float
    ) {
        b.addBox(minX, maxX, 0f, 0.55f, minZ, maxZ, DARK_R, DARK_G, DARK_B)
        b.addBox(minX + 0.06f, maxX - 0.06f, 0.55f, height - 0.55f, minZ + 0.06f, maxZ - 0.06f, WHITE_R, WHITE_G, WHITE_B)
        // Banda de ventanas cian estilizadas
        b.addBox(minX + 0.02f, maxX - 0.02f, 2.0f, 2.75f, minZ + 0.02f, maxZ - 0.02f, CYAN_R, CYAN_G, CYAN_B)
        b.addBox(minX - 0.14f, maxX + 0.14f, height - 0.55f, height, minZ - 0.14f, maxZ + 0.14f, METAL_R, METAL_G, METAL_B)
        // Unidad HVAC superior
        val cx = (minX + maxX) * 0.5f
        val cz = (minZ + maxZ) * 0.5f
        b.addBox(cx - 2.1f, cx + 2.1f, height, height + 0.72f, cz - 1.4f, cz + 1.4f, ORANGE_R, ORANGE_G, ORANGE_B)
    }

    private fun addEnergyTurbine(
        b: VertexBuilder,
        minX: Float, maxX: Float, height: Float,
        minZ: Float, maxZ: Float,
        ar: Float, ag: Float, ab: Float
    ) {
        val dx = (maxX - minX) * 0.14f
        val dz = (maxZ - minZ) * 0.14f
        b.addBox(minX, maxX, 0f, 0.85f, minZ, maxZ, DARK_R, DARK_G, DARK_B)
        b.addBox(minX + dx, maxX - dx, 0.85f, height - 0.65f, minZ + dz, maxZ - dz, METAL_R, METAL_G, METAL_B)
        b.addBox(minX + dx * 0.5f, maxX - dx * 0.5f, 1.55f, 2.15f, minZ + dz * 0.5f, maxZ - dz * 0.5f, ar, ag, ab)
        b.addBox(minX, maxX, height - 0.65f, height, minZ, maxZ, WHITE_R, WHITE_G, WHITE_B)
    }

    private fun addSteppedHillRock(
        b: VertexBuilder,
        minX: Float, maxX: Float, height: Float,
        minZ: Float, maxZ: Float
    ) {
        val rockDarkR = 0.365f; val rockDarkG = 0.357f; val rockDarkB = 0.333f
        val rockLightR = 0.510f; val rockLightG = 0.494f; val rockLightB = 0.451f
        val grassCapR = 0.314f; val grassCapG = 0.620f; val grassCapB = 0.278f
        val dx = maxX - minX
        val dz = maxZ - minZ
        b.addBox(minX, maxX, 0f, height * 0.46f, minZ, maxZ, rockDarkR, rockDarkG, rockDarkB)
        b.addBox(minX + dx * 0.12f, maxX - dx * 0.12f, height * 0.44f, height * 0.82f, minZ + dz * 0.12f, maxZ - dz * 0.12f, rockLightR, rockLightG, rockLightB)
        b.addBox(minX + dx * 0.22f, maxX - dx * 0.22f, height * 0.80f, height, minZ + dz * 0.22f, maxZ - dz * 0.22f, grassCapR, grassCapG, grassCapB)
    }

    private fun addLowPolyTree(
        b: VertexBuilder,
        cx: Float, cz: Float, trunkTopY: Float, crownScale: Float
    ) {
        val trunkR = 0.412f; val trunkG = 0.278f; val trunkB = 0.173f
        val darkLeafR = 0.196f; val darkLeafG = 0.522f; val darkLeafB = 0.204f
        val midLeafR = 0.286f; val midLeafG = 0.651f; val midLeafB = 0.263f
        val topLeafR = 0.380f; val topLeafG = 0.741f; val topLeafB = 0.322f

        b.addBox(cx - 0.36f, cx + 0.36f, 0f, trunkTopY + 0.5f, cz - 0.36f, cz + 0.36f, trunkR, trunkG, trunkB)
        val r1 = 1.75f * crownScale
        val r2 = 1.28f * crownScale
        val r3 = 0.78f * crownScale
        b.addBox(cx - r1, cx + r1, trunkTopY, trunkTopY + 1.3f, cz - r1, cz + r1, darkLeafR, darkLeafG, darkLeafB)
        b.addBox(cx - r2, cx + r2, trunkTopY + 1.15f, trunkTopY + 2.35f, cz - r2, cz + r2, midLeafR, midLeafG, midLeafB)
        b.addBox(cx - r3, cx + r3, trunkTopY + 2.20f, trunkTopY + 3.15f, cz - r3, cz + r3, topLeafR, topLeafG, topLeafB)
    }

    private fun addBushCluster(b: VertexBuilder, cx: Float, cz: Float, scale: Float) {
        val bushDarkR = 0.204f; val bushDarkG = 0.467f; val bushDarkB = 0.184f
        val bushLightR = 0.337f; val bushLightG = 0.635f; val bushLightB = 0.251f
        val w = 0.85f * scale
        val h = 0.92f * scale
        b.addBox(cx - w, cx + w, 0f, h * 0.58f, cz - w * 0.88f, cz + w * 0.88f, bushDarkR, bushDarkG, bushDarkB)
        b.addBox(cx - w * 0.62f, cx + w * 0.62f, h * 0.42f, h, cz - w * 0.58f, cz + w * 0.58f, bushLightR, bushLightG, bushLightB)
    }

    private fun addTechRampZ(
        b: VertexBuilder,
        minX: Float, maxX: Float,
        minZ: Float, maxZ: Float,
        yAtMin: Float, yAtMax: Float,
        ar: Float, ag: Float, ab: Float
    ) {
        // Superficie inclinada (normal hacia +Y)
        b.emitQuadWithComputedNormal(
            maxX, yAtMax, maxZ,
            maxX, yAtMin, minZ,
            minX, yAtMin, minZ,
            minX, yAtMax, maxZ,
            WHITE_R, WHITE_G, WHITE_B
        )
        // Guías laterales de color acento (visuales, alineadas con borde de rampa)
        b.emitQuadWithComputedNormal(
            maxX, yAtMax + 0.08f, maxZ,
            maxX, yAtMin + 0.08f, minZ,
            maxX, yAtMin, minZ,
            maxX, yAtMax, maxZ,
            ar, ag, ab
        )
        b.emitQuadWithComputedNormal(
            minX, yAtMin + 0.08f, minZ,
            minX, yAtMax + 0.08f, maxZ,
            minX, yAtMax, maxZ,
            minX, yAtMin, minZ,
            ar, ag, ab
        )
        // Caras inferiores / laterales para solidez visual
        b.emitTriWithComputedNormal(maxX, 0f, minZ, maxX, 0f, maxZ, maxX, yAtMax, maxZ, METAL_R, METAL_G, METAL_B)
        b.emitTriWithComputedNormal(maxX, 0f, minZ, maxX, yAtMax, maxZ, maxX, yAtMin, minZ, METAL_R, METAL_G, METAL_B)
        b.emitTriWithComputedNormal(minX, 0f, maxZ, minX, 0f, minZ, minX, yAtMin, minZ, METAL_R, METAL_G, METAL_B)
        b.emitTriWithComputedNormal(minX, 0f, maxZ, minX, yAtMin, minZ, minX, yAtMax, maxZ, METAL_R, METAL_G, METAL_B)
    }

    private fun addTechRampX(
        b: VertexBuilder,
        minX: Float, maxX: Float,
        minZ: Float, maxZ: Float,
        yAtMin: Float, yAtMax: Float,
        ar: Float, ag: Float, ab: Float
    ) {
        // Superficie inclinada (normal hacia +Y)
        b.emitQuadWithComputedNormal(
            maxX, yAtMax, maxZ,
            maxX, yAtMax, minZ,
            minX, yAtMin, minZ,
            minX, yAtMin, maxZ,
            WHITE_R, WHITE_G, WHITE_B
        )
        // Guías laterales de color acento
        b.emitQuadWithComputedNormal(
            minX, yAtMin + 0.08f, maxZ,
            maxX, yAtMax + 0.08f, maxZ,
            maxX, yAtMax, maxZ,
            minX, yAtMin, maxZ,
            ar, ag, ab
        )
        b.emitQuadWithComputedNormal(
            maxX, yAtMax + 0.08f, minZ,
            minX, yAtMin + 0.08f, minZ,
            minX, yAtMin, minZ,
            maxX, yAtMax, minZ,
            ar, ag, ab
        )
        // Faldones laterales
        b.emitTriWithComputedNormal(minX, 0f, maxZ, maxX, 0f, maxZ, maxX, yAtMax, maxZ, METAL_R, METAL_G, METAL_B)
        b.emitTriWithComputedNormal(minX, 0f, maxZ, maxX, yAtMax, maxZ, minX, yAtMin, maxZ, METAL_R, METAL_G, METAL_B)
        b.emitTriWithComputedNormal(maxX, 0f, minZ, minX, 0f, minZ, minX, yAtMin, minZ, METAL_R, METAL_G, METAL_B)
        b.emitTriWithComputedNormal(maxX, 0f, minZ, minX, yAtMin, minZ, maxX, yAtMax, minZ, METAL_R, METAL_G, METAL_B)
    }

    private class VertexBuilder(initialCapacityFloats: Int) {
        private var data: FloatArray = FloatArray(initialCapacityFloats)
        private var size: Int = 0

        fun reset() {
            size = 0
        }

        fun vertexCount(): Int = size / FLOATS_PER_VERTEX

        fun toFloatBuffer(): FloatBuffer {
            val bb = ByteBuffer.allocateDirect(size * BYTES_PER_FLOAT)
            bb.order(ByteOrder.nativeOrder())
            val fb = bb.asFloatBuffer()
            fb.put(data, 0, size)
            fb.position(0)
            return fb
        }

        private fun ensureCapacity(extraFloats: Int) {
            val needed = size + extraFloats
            if (needed <= data.size) return
            var nextCap = data.size * 2
            while (nextCap < needed) nextCap *= 2
            val copy = FloatArray(nextCap)
            System.arraycopy(data, 0, copy, 0, size)
            data = copy
        }

        private fun emitVertex(
            px: Float, py: Float, pz: Float,
            nx: Float, ny: Float, nz: Float,
            r: Float, g: Float, b: Float
        ) {
            ensureCapacity(FLOATS_PER_VERTEX)
            data[size++] = px
            data[size++] = py
            data[size++] = pz
            data[size++] = nx
            data[size++] = ny
            data[size++] = nz
            data[size++] = r
            data[size++] = g
            data[size++] = b
        }

        fun emitTriWithComputedNormal(
            ax: Float, ay: Float, az: Float,
            bx: Float, by: Float, bz: Float,
            cx: Float, cy: Float, cz: Float,
            r: Float, g: Float, b: Float
        ) {
            val ux = bx - ax
            val uy = by - ay
            val uz = bz - az
            val vx = cx - ax
            val vy = cy - ay
            val vz = cz - az
            var nx = uy * vz - uz * vy
            var ny = uz * vx - ux * vz
            var nz = ux * vy - uy * vx
            val len = sqrt(nx * nx + ny * ny + nz * nz)
            if (len > 1e-6f) {
                val inv = 1f / len
                nx *= inv
                ny *= inv
                nz *= inv
            } else {
                nx = 0f; ny = 1f; nz = 0f
            }
            emitVertex(ax, ay, az, nx, ny, nz, r, g, b)
            emitVertex(bx, by, bz, nx, ny, nz, r, g, b)
            emitVertex(cx, cy, cz, nx, ny, nz, r, g, b)
        }

        fun emitQuadWithComputedNormal(
            ax: Float, ay: Float, az: Float,
            bx: Float, by: Float, bz: Float,
            cx: Float, cy: Float, cz: Float,
            dx: Float, dy: Float, dz: Float,
            r: Float, g: Float, b: Float
        ) {
            emitTriWithComputedNormal(ax, ay, az, bx, by, bz, cx, cy, cz, r, g, b)
            emitTriWithComputedNormal(ax, ay, az, cx, cy, cz, dx, dy, dz, r, g, b)
        }

        fun addTopQuad(
            minX: Float, maxX: Float, y: Float,
            minZ: Float, maxZ: Float,
            r: Float, g: Float, b: Float
        ) {
            emitTriWithComputedNormal(maxX, y, maxZ, maxX, y, minZ, minX, y, minZ, r, g, b)
            emitTriWithComputedNormal(maxX, y, maxZ, minX, y, minZ, minX, y, maxZ, r, g, b)
        }

        fun addBox(
            minX: Float, maxX: Float,
            minY: Float, maxY: Float,
            minZ: Float, maxZ: Float,
            r: Float, g: Float, b: Float
        ) {
            emitQuadWithComputedNormal(maxX, maxY, minZ, maxX, minY, minZ, minX, minY, minZ, minX, maxY, minZ, r, g, b)
            emitQuadWithComputedNormal(minX, maxY, maxZ, minX, minY, maxZ, maxX, minY, maxZ, maxX, maxY, maxZ, r, g, b)
            emitQuadWithComputedNormal(maxX, maxY, maxZ, maxX, minY, maxZ, maxX, minY, minZ, maxX, maxY, minZ, r, g, b)
            emitQuadWithComputedNormal(minX, maxY, minZ, minX, minY, minZ, minX, minY, maxZ, minX, maxY, maxZ, r, g, b)
            emitQuadWithComputedNormal(maxX, maxY, maxZ, maxX, maxY, minZ, minX, maxY, minZ, minX, maxY, maxZ, r, g, b)
            emitQuadWithComputedNormal(maxX, minY, minZ, maxX, minY, maxZ, minX, minY, maxZ, minX, minY, minZ, r, g, b)
        }
    }

    private companion object {
        const val BYTES_PER_FLOAT: Int = 4
        const val FLOATS_PER_VERTEX: Int = 9
        const val STRIDE_BYTES: Int = FLOATS_PER_VERTEX * BYTES_PER_FLOAT
        const val NORMAL_OFFSET_BYTES: Int = 3 * BYTES_PER_FLOAT
        const val COLOR_OFFSET_BYTES: Int = 6 * BYTES_PER_FLOAT

        const val VBO_MAIN: Int = 0
        const val VBO_ALPHA: Int = 1
        const val VBO_BRAVO: Int = 2
        const val VBO_COUNT: Int = 3

        // Paleta sci-fi limpia estilo Nexterra
        const val WHITE_R: Float = 0.894f
        const val WHITE_G: Float = 0.914f
        const val WHITE_B: Float = 0.941f

        const val METAL_R: Float = 0.682f
        const val METAL_G: Float = 0.722f
        const val METAL_B: Float = 0.776f

        const val DARK_R: Float = 0.306f
        const val DARK_G: Float = 0.353f
        const val DARK_B: Float = 0.424f

        const val CYAN_R: Float = 0.094f
        const val CYAN_G: Float = 0.769f
        const val CYAN_B: Float = 0.878f

        const val ORANGE_R: Float = 0.949f
        const val ORANGE_G: Float = 0.490f
        const val ORANGE_B: Float = 0.141f
    }
}
