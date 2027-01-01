package com.sindako.fararena.render

import android.opengl.GLES20
import android.opengl.Matrix
import com.sindako.fararena.ArenaMapData
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.sqrt

/**
 * Geometría modular precalculada en VBO estático (`GL_STATIC_DRAW`) para **OPEN_FIELD** (80 × 96 m):
 * - Pradera con parches cálidos y caminos cruzados de tierra/grava sin colisión.
 * - Búnker central en ruinas en cruz con 4 entradas amplias.
 * - Muros destruidos en forma de "L" y "U" con huecos deslizables y parapetos de spawn.
 * - 2 vehículos abandonados/quemados en los flancos (camión Oeste y jeep Este) + cajas y barricadas caídas.
 * - 4 arboledas diagonales (roca grande + 2–3 árboles voxel con copas altas sin colisión).
 * - Arbustos/hierba alta, pequeños cráteres y escombros bajos sin colisión.
 * - Perímetro suavizado con rocas, sacos de arena y vegetación pegada a los bordes.
 * - Cero asignaciones de memoria dentro de [draw] (`onDrawFrame`).
 */
class OpenFieldMesh {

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
        val b = VertexBuilder(98304)
        buildOpenFieldGeometry(b)
        mainVertexCount = b.vertexCount()
        mainBuffer = b.toFloatBuffer()

        b.reset()
        buildMarkerList(b, ArenaMapData.OPEN_SPEC.alphaMarkers, 0.22f, 0.56f, 0.98f)
        alphaVertexCount = b.vertexCount()
        alphaBuffer = b.toFloatBuffer()

        b.reset()
        buildMarkerList(b, ArenaMapData.OPEN_SPEC.bravoMarkers, 0.92f, 0.28f, 0.30f)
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
     * Dibuja el mapa Campo Abierto completo usando `weaponProgramHandle` (`pos + normal + color`, `0 allocs`).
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

    private fun buildOpenFieldGeometry(b: VertexBuilder) {
        val spec = ArenaMapData.OPEN_SPEC
        val hx = spec.halfX
        val hz = spec.halfZ
        val ph = spec.perimeterHeight

        // 1. SUELO: PRADERA VIVA Y CAMINOS CRUZADOS DE TIERRA/GRAVA (SIN COLISIÓN)
        buildGroundAndDirtRoads(b, hx, hz)

        // 2. BÚNKER CENTRAL EN RUINAS EN CRUZ (7 AABBs de ArenaMapData)
        buildCentralRuinedBunker(b)

        // 3. MUROS DESTRUIDOS EN "L" Y "U" + PARAPETOS DE SPAWN
        buildBrokenWallsAndParapets(b)

        // 4. DOS VEHÍCULOS QUEMADOS EN FLANCOS + CAJAS MILITARES + BARRICADAS CAÍDAS
        buildFlankVehiclesAndCrates(b)

        // 5. ARBOLEDAS DIAGONALES (ROCAS GRANDES + TRONCOS + COPAS SIN COLISIÓN)
        buildDiagonalGroves(b)

        // 6. ARBUSTOS / HIERBA ALTA, CRÁTERES Y ESCOMBROS BAJOS (SIN COLISIÓN)
        buildNonCollidingNatureAndDebris(b)

        // 7. PERÍMETRO SUAVIZADO CON ROCAS, SACOS DE ARENA Y VEGETACIÓN DE BORDE
        buildSoftenedPerimeter(b, hx, hz, ph)
    }

    private fun buildGroundAndDirtRoads(b: VertexBuilder, hx: Float, hz: Float) {
        // Césped campestre base (#4B8E38)
        b.addTopQuad(-hx, hx, 0f, -hz, hz, 0.294f, 0.557f, 0.220f)

        // Parches naturales soleados y sombreados para textura visual amplia
        b.addTopQuad(-36f, -10f, 0.002f, -40f, -12f, 0.337f, 0.616f, 0.251f)
        b.addTopQuad(10f, 36f, 0.002f, 12f, 40f, 0.337f, 0.616f, 0.251f)
        b.addTopQuad(-36f, -12f, 0.002f, 14f, 42f, 0.255f, 0.490f, 0.192f)
        b.addTopQuad(12f, 36f, 0.002f, -42f, -14f, 0.255f, 0.490f, 0.192f)

        // Sendero principal Norte-Sur (spawns <-> búnker central)
        val gravelR = 0.620f; val gravelG = 0.525f; val gravelB = 0.380f
        val dirtR = 0.522f; val dirtG = 0.412f; val dirtB = 0.278f
        // Orilla de tierra apisonada
        b.addTopQuad(-4.6f, 4.6f, 0.004f, -44.5f, 44.5f, dirtR, dirtG, dirtB)
        b.addTopQuad(-35.5f, 35.5f, 0.004f, -3.8f, 3.8f, dirtR, dirtG, dirtB)
        // Calzada central de grava compacta
        b.addTopQuad(-3.2f, 3.2f, 0.007f, -44.0f, 44.0f, gravelR, gravelG, gravelB)
        b.addTopQuad(-35.0f, 35.0f, 0.007f, -2.5f, 2.5f, gravelR, gravelG, gravelB)

        // Senderos de acceso desde los spawns laterales hacia las ruinas L/U y los vehículos
        b.addTopQuad(-29.5f, 29.5f, 0.005f, 34.5f, 37.2f, dirtR, dirtG, dirtB)
        b.addTopQuad(-29.5f, 29.5f, 0.005f, -37.2f, -34.5f, dirtR, dirtG, dirtB)
        // Ramales de tierra hacia las L/U y vehículos en los flancos
        b.addTopQuad(-29.5f, -24.0f, 0.005f, -35.0f, 35.0f, dirtR, dirtG, dirtB)
        b.addTopQuad(24.0f, 29.5f, 0.005f, -35.0f, 35.0f, dirtR, dirtG, dirtB)
        b.addTopQuad(-28.4f, -25.2f, 0.008f, -34.5f, 34.5f, gravelR, gravelG, gravelB)
        b.addTopQuad(25.2f, 28.4f, 0.008f, -34.5f, 34.5f, gravelR, gravelG, gravelB)

        // Explanada del búnker central
        b.addTopQuad(-7.8f, 7.8f, 0.011f, -6.8f, 6.8f, 0.525f, 0.502f, 0.455f)
    }

    private fun buildCentralRuinedBunker(b: VertexBuilder) {
        val concR = 0.545f; val concG = 0.553f; val concB = 0.537f
        val darkConcR = 0.396f; val darkConcG = 0.404f; val darkConcB = 0.392f
        val trimR = 0.667f; val trimG = 0.659f; val trimB = 0.616f
        val sandR = 0.725f; val sandG = 0.635f; val sandB = 0.455f
        val rebarR = 0.412f; val rebarG = 0.251f; val rebarB = 0.176f

        // Losa base agrietada del búnker central (y = 0.016, sin colisión)
        b.addTopQuad(-6.6f, 6.6f, 0.016f, -5.8f, 5.8f, 0.467f, 0.471f, 0.459f)

        // 1) Espina central (-2.4..2.4, 0..1.85, -1.1..1.1) — bloquea visual directa de spawn a spawn
        b.addBox(-2.4f, 2.4f, 0f, 0.35f, -1.1f, 1.1f, darkConcR, darkConcG, darkConcB)
        b.addBox(-2.35f, 2.35f, 0.35f, 1.50f, -1.05f, 1.05f, concR, concG, concB)
        b.addBox(-2.4f, 2.4f, 1.50f, 1.72f, -1.1f, 1.1f, trimR, trimG, trimB)
        // Almenas rotas y sacos encima hasta 1.85m
        b.addBox(-2.15f, -0.55f, 1.72f, 1.85f, -0.95f, 0.85f, sandR, sandG, sandB)
        b.addBox(0.45f, 2.10f, 1.72f, 1.85f, -0.85f, 0.95f, concR, concG, concB)
        // Varillas oxidadas cortas en zona rota
        b.addBox(-0.18f, -0.10f, 1.72f, 1.98f, -0.25f, -0.17f, rebarR, rebarG, rebarB)
        b.addBox(0.12f, 0.20f, 1.72f, 1.94f, 0.20f, 0.28f, rebarR, rebarG, rebarB)

        // 2) Ala Noroeste (-7.2..-5.8, 0..1.55, -5.6..-1.8) + Labio Norte (-5.8..-2.5, 0..1.60, -6.4..-5.2)
        addRuinedConcreteSegment(b, -7.2f, -5.8f, 1.55f, -5.6f, -1.8f, concR, concG, concB, darkConcR, darkConcG, darkConcB, trimR, trimG, trimB)
        addRuinedConcreteSegment(b, -5.8f, -2.5f, 1.60f, -6.4f, -5.2f, concR, concG, concB, darkConcR, darkConcG, darkConcB, trimR, trimG, trimB)
        addSandbagRow(b, -7.1f, -5.9f, 1.32f, 1.55f, -3.5f, -1.9f, alongZ = true)

        // 3) Ala Suroeste (-7.2..-5.8, 0..1.45, 1.8..5.6)
        addRuinedConcreteSegment(b, -7.2f, -5.8f, 1.45f, 1.8f, 5.6f, concR, concG, concB, darkConcR, darkConcG, darkConcB, trimR, trimG, trimB)
        addSandbagRow(b, -7.1f, -5.9f, 1.22f, 1.45f, 2.0f, 3.8f, alongZ = true)

        // 4) Ala Noreste (5.8..7.2, 0..1.45, -5.6..-1.8)
        addRuinedConcreteSegment(b, 5.8f, 7.2f, 1.45f, -5.6f, -1.8f, concR, concG, concB, darkConcR, darkConcG, darkConcB, trimR, trimG, trimB)
        addSandbagRow(b, 5.9f, 7.1f, 1.22f, 1.45f, -3.8f, -2.0f, alongZ = true)

        // 5) Ala Sureste (5.8..7.2, 0..1.55, 1.8..5.6) + Labio Sur (2.5..5.8, 0..1.60, 5.2..6.4)
        addRuinedConcreteSegment(b, 5.8f, 7.2f, 1.55f, 1.8f, 5.6f, concR, concG, concB, darkConcR, darkConcG, darkConcB, trimR, trimG, trimB)
        addRuinedConcreteSegment(b, 2.5f, 5.8f, 1.60f, 5.2f, 6.4f, concR, concG, concB, darkConcR, darkConcG, darkConcB, trimR, trimG, trimB)
        addSandbagRow(b, 5.9f, 7.1f, 1.32f, 1.55f, 1.9f, 3.5f, alongZ = true)
    }

    private fun buildBrokenWallsAndParapets(b: VertexBuilder) {
        val brickR = 0.569f; val brickG = 0.486f; val brickB = 0.408f
        val stoneR = 0.443f; val stoneG = 0.431f; val stoneB = 0.404f
        val capR = 0.659f; val capG = 0.620f; val capB = 0.549f

        // Muros rotos en "L" Suroeste + bloque de flanqueo
        addRuinedMasonryWall(b, -22.5f, -21.1f, 1.95f, 14.0f, 20.5f, brickR, brickG, brickB, stoneR, stoneG, stoneB, capR, capG, capB)
        addRuinedMasonryWall(b, -21.1f, -16.5f, 1.45f, 19.1f, 20.5f, brickR, brickG, brickB, stoneR, stoneG, stoneB, capR, capG, capB)
        addRuinedMasonryWall(b, -14.9f, -12.8f, 1.15f, 14.2f, 15.6f, stoneR, stoneG, stoneB, brickR, brickG, brickB, capR, capG, capB)

        // Muros rotos en "L" Noreste + bloque de flanqueo
        addRuinedMasonryWall(b, 21.1f, 22.5f, 1.95f, -20.5f, -14.0f, brickR, brickG, brickB, stoneR, stoneG, stoneB, capR, capG, capB)
        addRuinedMasonryWall(b, 16.5f, 21.1f, 1.45f, -20.5f, -19.1f, brickR, brickG, brickB, stoneR, stoneG, stoneB, capR, capG, capB)
        addRuinedMasonryWall(b, 12.8f, 14.9f, 1.15f, -15.6f, -14.2f, stoneR, stoneG, stoneB, brickR, brickG, brickB, capR, capG, capB)

        // Muros rotos en "U" Sureste (huecos de 1.6 m para flanquear o deslizarse)
        addRuinedMasonryWall(b, 13.5f, 19.5f, 1.75f, 27.1f, 28.5f, brickR, brickG, brickB, stoneR, stoneG, stoneB, capR, capG, capB)
        addRuinedMasonryWall(b, 12.5f, 13.9f, 1.45f, 22.2f, 25.5f, brickR, brickG, brickB, stoneR, stoneG, stoneB, capR, capG, capB)
        addRuinedMasonryWall(b, 19.1f, 20.5f, 1.45f, 22.2f, 25.5f, brickR, brickG, brickB, stoneR, stoneG, stoneB, capR, capG, capB)

        // Muros rotos en "U" Noroeste (huecos de 1.6 m para flanquear o deslizarse)
        addRuinedMasonryWall(b, -19.5f, -13.5f, 1.75f, -28.5f, -27.1f, brickR, brickG, brickB, stoneR, stoneG, stoneB, capR, capG, capB)
        addRuinedMasonryWall(b, -20.5f, -19.1f, 1.45f, -25.5f, -22.2f, brickR, brickG, brickB, stoneR, stoneG, stoneB, capR, capG, capB)
        addRuinedMasonryWall(b, -13.9f, -12.5f, 1.45f, -25.5f, -22.2f, brickR, brickG, brickB, stoneR, stoneG, stoneB, capR, capG, capB)

        // 4 Parapetos frente a zonas de spawn (hormigón + fila de sacos de arena)
        addParapetWithSandbags(b, -12.5f, -5.8f, 31.8f, 33.2f)
        addParapetWithSandbags(b, 5.8f, 12.5f, 31.8f, 33.2f)
        addParapetWithSandbags(b, -12.5f, -5.8f, -33.2f, -31.8f)
        addParapetWithSandbags(b, 5.8f, 12.5f, -33.2f, -31.8f)
    }

    private fun buildFlankVehiclesAndCrates(b: VertexBuilder) {
        // --- FLANCO OESTE: Camión militar quemado (-28.5..-26.1, -4.2..2.6) + caja (-26.1..-24.5, 0.8..2.4) ---
        addBurnedMilitaryTruckWest(b)
        addMilitaryCrateCluster(b, -26.1f, -24.5f, 1.05f, 0.8f, 2.4f)
        addFallenBarricade(b, cx = -24.6f, cz = -2.8f, alongZ = true)

        // --- FLANCO ESTE: Jeep militar abandonado/quemado (26.2..28.4, -2.6..2.2) + caja (24.6..26.2, -2.4..-0.8) ---
        addBurnedMilitaryJeepEast(b)
        addMilitaryCrateCluster(b, 24.6f, 26.2f, 1.05f, -2.4f, -0.8f)
        addFallenBarricade(b, cx = 24.8f, cz = 1.6f, alongZ = true)

        // Barricadas caídas decorativas junto a ruinas (fuera de pasillos abiertos)
        addFallenBarricade(b, cx = -17.2f, cz = 17.5f, alongZ = false)
        addFallenBarricade(b, cx = 17.2f, cz = -17.5f, alongZ = false)
        addFallenBarricade(b, cx = 16.5f, cz = 25.0f, alongZ = false)
        addFallenBarricade(b, cx = -16.5f, cz = -25.0f, alongZ = false)
    }

    private fun buildDiagonalGroves(b: VertexBuilder) {
        // Noroeste: 1 roca grande + 3 árboles (tronco con colisión, copa alta puramente visual)
        addBoulderCluster(b, -30.8f, -27.8f, 2.15f, -18.8f, -16.0f)
        addOpenFieldTree(b, -33.0f, -15.0f, trunkTopY = 2.95f, crownScale = 1.15f)
        addOpenFieldTree(b, -26.0f, -20.4f, trunkTopY = 2.95f, crownScale = 1.05f)
        addOpenFieldTree(b, -31.2f, -21.8f, trunkTopY = 2.95f, crownScale = 1.20f)

        // Sureste: 1 roca grande + 3 árboles
        addBoulderCluster(b, 27.8f, 30.8f, 2.15f, 16.0f, 18.8f)
        addOpenFieldTree(b, 33.0f, 15.0f, trunkTopY = 2.95f, crownScale = 1.15f)
        addOpenFieldTree(b, 26.0f, 20.4f, trunkTopY = 2.95f, crownScale = 1.05f)
        addOpenFieldTree(b, 31.2f, 21.8f, trunkTopY = 2.95f, crownScale = 1.20f)

        // Suroeste: 1 roca grande + 2 árboles
        addBoulderCluster(b, -31.2f, -28.4f, 2.05f, 22.2f, 24.8f)
        addOpenFieldTree(b, -33.0f, 19.0f, trunkTopY = 2.95f, crownScale = 1.15f)
        addOpenFieldTree(b, -27.0f, 27.0f, trunkTopY = 2.95f, crownScale = 1.10f)

        // Noreste: 1 roca grande + 2 árboles
        addBoulderCluster(b, 28.4f, 31.2f, 2.05f, -24.8f, -22.2f)
        addOpenFieldTree(b, 33.0f, -19.0f, trunkTopY = 2.95f, crownScale = 1.15f)
        addOpenFieldTree(b, 27.0f, -27.0f, trunkTopY = 2.95f, crownScale = 1.10f)
    }

    private fun buildNonCollidingNatureAndDebris(b: VertexBuilder) {
        // Arbustos y matas de hierba alta SIN colisión (cobertura visual blanda)
        addBushPatch(b, -31.8f, -17.2f, scale = 1.2f)
        addBushPatch(b, -28.2f, -20.0f, scale = 1.0f)
        addBushPatch(b, 31.8f, 17.2f, scale = 1.2f)
        addBushPatch(b, 28.2f, 20.0f, scale = 1.0f)
        addBushPatch(b, -31.8f, 21.2f, scale = 1.15f)
        addBushPatch(b, -28.8f, 25.8f, scale = 1.0f)
        addBushPatch(b, 31.8f, -21.2f, scale = 1.15f)
        addBushPatch(b, 28.8f, -25.8f, scale = 1.0f)

        // Matas junto a ruinas y parapetos
        addBushPatch(b, -20.2f, 15.8f, scale = 0.95f)
        addBushPatch(b, 20.2f, -15.8f, scale = 0.95f)
        addBushPatch(b, 15.0f, 26.0f, scale = 0.90f)
        addBushPatch(b, -15.0f, -26.0f, scale = 0.90f)
        addBushPatch(b, -13.6f, 32.5f, scale = 0.90f)
        addBushPatch(b, 13.6f, 32.5f, scale = 0.90f)
        addBushPatch(b, -13.6f, -32.5f, scale = 0.90f)
        addBushPatch(b, 13.6f, -32.5f, scale = 0.90f)
        addBushPatch(b, -29.2f, 2.2f, scale = 0.95f)
        addBushPatch(b, 29.2f, -2.2f, scale = 0.95f)
        addBushPatch(b, -8.2f, -4.2f, scale = 0.85f)
        addBushPatch(b, 8.2f, 4.2f, scale = 0.85f)

        // Pequeños cráteres y escombros bajos SIN colisión alrededor de ruinas y vehículos
        addCraterAndRubble(b, -24.2f, -3.5f)
        addCraterAndRubble(b, 24.4f, 2.8f)
        addCraterAndRubble(b, -3.8f, 3.2f)
        addCraterAndRubble(b, 3.8f, -3.2f)
        addCraterAndRubble(b, -18.5f, 17.2f)
        addCraterAndRubble(b, 18.5f, -17.2f)
        addCraterAndRubble(b, 16.5f, 24.2f)
        addCraterAndRubble(b, -16.5f, -24.2f)
    }

    private fun buildSoftenedPerimeter(b: VertexBuilder, hx: Float, hz: Float, ph: Float) {
        val wallR = 0.486f; val wallG = 0.502f; val wallB = 0.514f
        val capR = 0.580f; val capG = 0.592f; val capB = 0.596f
        val postR = 0.255f; val postG = 0.278f; val postB = 0.306f
        val railR = 0.341f; val railG = 0.369f; val railB = 0.400f
        val thick = 0.26f

        // Muro perimetral bajo de hormigón + barandilla superior (altura total 3.2 m)
        b.addBox(-hx, hx, 0f, 1.55f, -hz, -hz + thick, wallR, wallG, wallB)
        b.addBox(-hx, hx, 1.55f, 1.70f, -hz, -hz + thick + 0.05f, capR, capG, capB)
        b.addBox(-hx, hx, 0f, 1.55f, hz - thick, hz, wallR, wallG, wallB)
        b.addBox(-hx, hx, 1.55f, 1.70f, hz - thick - 0.05f, hz, capR, capG, capB)
        b.addBox(-hx, -hx + thick, 0f, 1.55f, -hz, hz, wallR, wallG, wallB)
        b.addBox(-hx, -hx + thick + 0.05f, 1.55f, 1.70f, -hz, hz, capR, capG, capB)
        b.addBox(hx - thick, hx, 0f, 1.55f, -hz, hz, wallR, wallG, wallB)
        b.addBox(hx - thick - 0.05f, hx, 1.55f, 1.70f, -hz, hz, capR, capG, capB)

        // Rieles superiores y postes perimetrales
        b.addBox(-hx, hx, ph - 0.16f, ph, -hz + 0.05f, -hz + 0.18f, railR, railG, railB)
        b.addBox(-hx, hx, ph - 0.16f, ph, hz - 0.18f, hz - 0.05f, railR, railG, railB)
        b.addBox(-hx + 0.05f, -hx + 0.18f, ph - 0.16f, ph, -hz, hz, railR, railG, railB)
        b.addBox(hx - 0.18f, hx - 0.05f, ph - 0.16f, ph, -hz, hz, railR, railG, railB)

        var x = -hx + 4.0f
        while (x <= hx - 3.5f) {
            b.addBox(x - 0.08f, x + 0.08f, 1.70f, ph, -hz + 0.05f, -hz + 0.19f, postR, postG, postB)
            b.addBox(x - 0.08f, x + 0.08f, 1.70f, ph, hz - 0.19f, hz - 0.05f, postR, postG, postB)
            x += 8.0f
        }
        var z = -hz + 4.0f
        while (z <= hz - 3.5f) {
            b.addBox(-hx + 0.05f, -hx + 0.19f, 1.70f, ph, z - 0.08f, z + 0.08f, postR, postG, postB)
            b.addBox(hx - 0.19f, hx - 0.05f, 1.70f, ph, z - 0.08f, z + 0.08f, postR, postG, postB)
            z += 8.0f
        }

        // 4 esquinas con rocas grandes (coinciden con los 4 AABBs de esquina en OPEN_OBSTACLES)
        addBoulderCluster(b, -40.0f, -37.8f, 1.55f, 45.6f, 48.0f)
        addBoulderCluster(b, 37.8f, 40.0f, 1.55f, 45.6f, 48.0f)
        addBoulderCluster(b, -40.0f, -37.8f, 1.55f, -48.0f, -45.6f)
        addBoulderCluster(b, 37.8f, 40.0f, 1.55f, -48.0f, -45.6f)

        // 4 grupos de sacos de arena + rocas en bordes laterales medios (coinciden con AABBs)
        addPerimeterSandbagBank(b, -40.0f, -38.5f, 1.15f, 8.5f, 12.5f)
        addPerimeterSandbagBank(b, -40.0f, -38.5f, 1.15f, -12.5f, -8.5f)
        addPerimeterSandbagBank(b, 38.5f, 40.0f, 1.15f, 8.5f, 12.5f)
        addPerimeterSandbagBank(b, 38.5f, 40.0f, 1.15f, -12.5f, -8.5f)

        // Árboles y arbustos pegados al muro exterior (sin quitar espacio jugable)
        addOpenFieldTree(b, -39.4f, 31.0f, trunkTopY = 3.1f, crownScale = 1.1f)
        addOpenFieldTree(b, -39.4f, -31.0f, trunkTopY = 3.1f, crownScale = 1.1f)
        addOpenFieldTree(b, 39.4f, 31.0f, trunkTopY = 3.1f, crownScale = 1.1f)
        addOpenFieldTree(b, 39.4f, -31.0f, trunkTopY = 3.1f, crownScale = 1.1f)
        addOpenFieldTree(b, -26.0f, 47.4f, trunkTopY = 3.1f, crownScale = 1.05f)
        addOpenFieldTree(b, 26.0f, 47.4f, trunkTopY = 3.1f, crownScale = 1.05f)
        addOpenFieldTree(b, -26.0f, -47.4f, trunkTopY = 3.1f, crownScale = 1.05f)
        addOpenFieldTree(b, 26.0f, -47.4f, trunkTopY = 3.1f, crownScale = 1.05f)

        addBushPatch(b, -38.9f, 43.8f, scale = 1.1f)
        addBushPatch(b, 38.9f, 43.8f, scale = 1.1f)
        addBushPatch(b, -38.9f, -43.8f, scale = 1.1f)
        addBushPatch(b, 38.9f, -43.8f, scale = 1.1f)
        addBushPatch(b, -39.1f, 0.0f, scale = 1.1f)
        addBushPatch(b, 39.1f, 0.0f, scale = 1.1f)
        addBushPatch(b, -17.5f, 47.2f, scale = 1.0f)
        addBushPatch(b, 17.5f, 47.2f, scale = 1.0f)
        addBushPatch(b, -17.5f, -47.2f, scale = 1.0f)
        addBushPatch(b, 17.5f, -47.2f, scale = 1.0f)
    }

    // -------------------------------------------------------------------------
    // Constructores de módulos voxel detallados
    // -------------------------------------------------------------------------

    private fun addRuinedConcreteSegment(
        b: VertexBuilder,
        minX: Float, maxX: Float, height: Float,
        minZ: Float, maxZ: Float,
        r: Float, g: Float, bl: Float,
        dr: Float, dg: Float, dbl: Float,
        tr: Float, tg: Float, tbl: Float
    ) {
        val midY = height * 0.78f
        b.addBox(minX, maxX, 0f, 0.28f, minZ, maxZ, dr, dg, dbl)
        b.addBox(minX + 0.03f, maxX - 0.03f, 0.28f, midY, minZ + 0.03f, maxZ - 0.03f, r, g, bl)
        val cx = (minX + maxX) * 0.5f
        val cz = (minZ + maxZ) * 0.5f
        if (maxX - minX >= maxZ - minZ) {
            b.addBox(minX + 0.05f, cx - 0.15f, midY, height, minZ + 0.05f, maxZ - 0.05f, tr, tg, tbl)
            b.addBox(cx + 0.25f, maxX - 0.08f, midY, height - 0.06f, minZ + 0.08f, maxZ - 0.08f, r, g, bl)
        } else {
            b.addBox(minX + 0.05f, maxX - 0.05f, midY, height, minZ + 0.05f, cz - 0.15f, tr, tg, tbl)
            b.addBox(minX + 0.08f, maxX - 0.08f, midY, height - 0.06f, cz + 0.25f, maxZ - 0.08f, r, g, bl)
        }
    }

    private fun addRuinedMasonryWall(
        b: VertexBuilder,
        minX: Float, maxX: Float, height: Float,
        minZ: Float, maxZ: Float,
        r: Float, g: Float, bl: Float,
        dr: Float, dg: Float, dbl: Float,
        cr: Float, cg: Float, cbl: Float
    ) {
        val baseH = height * 0.24f
        val bodyH = height * 0.80f
        b.addBox(minX, maxX, 0f, baseH, minZ, maxZ, dr, dg, dbl)
        b.addBox(minX + 0.03f, maxX - 0.03f, baseH, bodyH, minZ + 0.03f, maxZ - 0.03f, r, g, bl)
        // Borde superior roto escalonado
        val alongX = (maxX - minX) >= (maxZ - minZ)
        if (alongX) {
            val len = maxX - minX
            b.addBox(minX + 0.04f, minX + len * 0.42f, bodyH, height, minZ + 0.04f, maxZ - 0.04f, cr, cg, cbl)
            b.addBox(minX + len * 0.56f, maxX - 0.06f, bodyH, bodyH + (height - bodyH) * 0.65f, minZ + 0.06f, maxZ - 0.06f, r, g, bl)
        } else {
            val len = maxZ - minZ
            b.addBox(minX + 0.04f, maxX - 0.04f, bodyH, height, minZ + 0.04f, minZ + len * 0.44f, cr, cg, cbl)
            b.addBox(minX + 0.06f, maxX - 0.06f, bodyH, bodyH + (height - bodyH) * 0.65f, minZ + len * 0.58f, maxZ - 0.06f, r, g, bl)
        }
    }

    private fun addParapetWithSandbags(
        b: VertexBuilder,
        minX: Float, maxX: Float,
        minZ: Float, maxZ: Float
    ) {
        b.addBox(minX, maxX, 0f, 0.92f, minZ, maxZ, 0.478f, 0.486f, 0.475f)
        b.addBox(minX + 0.04f, maxX - 0.04f, 0.92f, 1.02f, minZ + 0.04f, maxZ - 0.04f, 0.592f, 0.588f, 0.553f)
        addSandbagRow(b, minX + 0.10f, maxX - 0.10f, 1.02f, 1.35f, minZ + 0.12f, maxZ - 0.12f, alongZ = false)
    }

    private fun addSandbagRow(
        b: VertexBuilder,
        minX: Float, maxX: Float,
        minY: Float, maxY: Float,
        minZ: Float, maxZ: Float,
        alongZ: Boolean
    ) {
        val sand1R = 0.725f; val sand1G = 0.635f; val sand1B = 0.451f
        val sand2R = 0.620f; val sand2G = 0.533f; val sand2B = 0.369f
        val midY = (minY + maxY) * 0.5f
        if (alongZ) {
            var z = minZ
            var flip = 0
            while (z + 0.55f <= maxZ) {
                val r = if ((flip and 1) == 0) sand1R else sand2R
                val g = if ((flip and 1) == 0) sand1G else sand2G
                val bl = if ((flip and 1) == 0) sand1B else sand2B
                b.addBox(minX, maxX, minY, midY, z + 0.02f, z + 0.52f, r, g, bl)
                b.addBox(minX + 0.06f, maxX - 0.06f, midY, maxY, z + 0.08f, z + 0.46f, sand2R, sand2G, sand2B)
                z += 0.55f
                flip++
            }
        } else {
            var x = minX
            var flip = 0
            while (x + 0.65f <= maxX) {
                val r = if ((flip and 1) == 0) sand1R else sand2R
                val g = if ((flip and 1) == 0) sand1G else sand2G
                val bl = if ((flip and 1) == 0) sand1B else sand2B
                b.addBox(x + 0.02f, x + 0.62f, minY, midY, minZ, maxZ, r, g, bl)
                b.addBox(x + 0.08f, x + 0.56f, midY, maxY, minZ + 0.06f, maxZ - 0.06f, sand2R, sand2G, sand2B)
                x += 0.65f
                flip++
            }
        }
    }

    private fun addBurnedMilitaryTruckWest(b: VertexBuilder) {
        // Cabina (-28.4..-26.2, 0..1.85, -4.2..-2.0) y caja (-28.5..-26.1, 0..2.25, -2.0..2.6)
        val charR = 0.196f; val charG = 0.188f; val charB = 0.184f
        val rustR = 0.443f; val rustG = 0.255f; val rustB = 0.157f
        val oliveBurnR = 0.278f; val oliveBurnG = 0.306f; val oliveBurnB = 0.220f
        val tireR = 0.125f; val tireG = 0.129f; val tireB = 0.137f
        val glassR = 0.278f; val glassG = 0.333f; val glassB = 0.376f

        // Ruedas pinchadas
        b.addBox(-28.40f, -28.05f, 0f, 0.56f, -3.55f, -2.75f, tireR, tireG, tireB)
        b.addBox(-26.55f, -26.20f, 0f, 0.56f, -3.55f, -2.75f, tireR, tireG, tireB)
        b.addBox(-28.45f, -28.05f, 0f, 0.62f, 0.95f, 1.95f, tireR, tireG, tireB)
        b.addBox(-26.55f, -26.15f, 0f, 0.62f, 0.95f, 1.95f, tireR, tireG, tireB)

        // Chasis inferior
        b.addBox(-28.25f, -26.35f, 0.32f, 0.66f, -4.15f, 2.52f, charR, charG, charB)
        // Parachoques y capó quemado al Norte (-Z)
        b.addBox(-28.38f, -26.22f, 0.38f, 0.60f, -4.20f, -3.98f, rustR, rustG, rustB)
        b.addBox(-28.32f, -26.28f, 0.66f, 1.24f, -4.12f, -3.18f, rustR, rustG, rustB)
        // Cabina con parabrisas y techo
        b.addBox(-28.35f, -26.25f, 0.66f, 1.85f, -3.18f, -2.02f, charR, charG, charB)
        b.addBox(-28.20f, -26.40f, 1.28f, 1.66f, -3.22f, -3.15f, glassR, glassG, glassB)
        b.addBox(-28.38f, -26.22f, 1.74f, 1.85f, -3.20f, -2.00f, oliveBurnR, oliveBurnG, oliveBurnB)

        // Caja de carga militar abollada y acanalada (-28.5..-26.1, -2.0..2.6)
        b.addBox(-28.48f, -26.12f, 0.66f, 2.18f, -2.00f, 2.58f, oliveBurnR, oliveBurnG, oliveBurnB)
        b.addBox(-28.42f, -26.18f, 2.18f, 2.25f, -1.90f, 2.50f, rustR, rustG, rustB)
        // Costillas laterales de refuerzo
        var zRib = -1.65f
        while (zRib <= 2.25f) {
            b.addBox(-28.50f, -28.42f, 0.72f, 2.15f, zRib, zRib + 0.14f, charR, charG, charB)
            b.addBox(-26.18f, -26.10f, 0.72f, 2.15f, zRib, zRib + 0.14f, charR, charG, charB)
            zRib += 0.85f
        }
    }

    private fun addBurnedMilitaryJeepEast(b: VertexBuilder) {
        // Jeep militar Este (26.2..28.4, 0..1.55, -2.6..2.2)
        val oliveR = 0.314f; val oliveG = 0.357f; val oliveB = 0.239f
        val charR = 0.204f; val charG = 0.196f; val charB = 0.192f
        val rustR = 0.467f; val rustG = 0.278f; val rustB = 0.169f
        val tireR = 0.129f; val tireG = 0.133f; val tireB = 0.141f
        val glassR = 0.310f; val glassG = 0.369f; val glassB = 0.412f

        // Neumáticos
        b.addBox(26.20f, 26.52f, 0f, 0.56f, -2.05f, -1.25f, tireR, tireG, tireB)
        b.addBox(28.08f, 28.40f, 0f, 0.56f, -2.05f, -1.25f, tireR, tireG, tireB)
        b.addBox(26.20f, 26.52f, 0f, 0.56f, 0.95f, 1.75f, tireR, tireG, tireB)
        b.addBox(28.08f, 28.40f, 0f, 0.56f, 0.95f, 1.75f, tireR, tireG, tireB)
        // Rueda de repuesto trasera (+Z)
        b.addBox(26.90f, 27.70f, 0.55f, 1.22f, 1.98f, 2.20f, tireR, tireG, tireB)

        // Chasis y carrocería baja
        b.addBox(26.26f, 28.34f, 0.32f, 0.96f, -2.55f, 2.02f, oliveR, oliveG, oliveB)
        // Capó chamuscado delantero (-Z)
        b.addBox(26.32f, 28.28f, 0.96f, 1.14f, -2.52f, -1.05f, rustR, rustG, rustB)
        // Marco de parabrisas y jaula antivuelco hasta 1.55 m
        b.addBox(26.34f, 28.26f, 0.96f, 1.52f, -1.05f, -0.88f, charR, charG, charB)
        b.addBox(26.48f, 28.12f, 1.12f, 1.44f, -1.08f, -1.03f, glassR, glassG, glassB)
        // Jaula superior trasera
        b.addBox(26.32f, 26.46f, 0.96f, 1.55f, 0.65f, 0.80f, charR, charG, charB)
        b.addBox(28.14f, 28.28f, 0.96f, 1.55f, 0.65f, 0.80f, charR, charG, charB)
        b.addBox(26.32f, 28.28f, 1.42f, 1.55f, 0.65f, 0.80f, charR, charG, charB)
        b.addBox(26.32f, 26.46f, 1.42f, 1.53f, -0.95f, 0.65f, charR, charG, charB)
        b.addBox(28.14f, 28.28f, 1.42f, 1.53f, -0.95f, 0.65f, charR, charG, charB)
    }

    private fun addMilitaryCrateCluster(
        b: VertexBuilder,
        minX: Float, maxX: Float, height: Float,
        minZ: Float, maxZ: Float
    ) {
        val crateR = 0.341f; val crateG = 0.400f; val crateB = 0.251f
        val trimR = 0.243f; val trimG = 0.282f; val trimB = 0.176f
        val strapR = 0.569f; val strapG = 0.490f; val strapB = 0.278f
        b.addBox(minX + 0.04f, maxX - 0.04f, 0.04f, height - 0.04f, minZ + 0.04f, maxZ - 0.04f, crateR, crateG, crateB)
        b.addBox(minX, maxX, 0f, 0.12f, minZ, maxZ, trimR, trimG, trimB)
        b.addBox(minX, maxX, height - 0.12f, height, minZ, maxZ, trimR, trimG, trimB)
        b.addBox(minX + 0.14f, maxX - 0.14f, height * 0.46f, height * 0.56f, minZ, maxZ, strapR, strapG, strapB)
    }

    private fun addBoulderCluster(
        b: VertexBuilder,
        minX: Float, maxX: Float, height: Float,
        minZ: Float, maxZ: Float
    ) {
        val rock1R = 0.459f; val rock1G = 0.451f; val rock1B = 0.427f
        val rock2R = 0.553f; val rock2G = 0.537f; val rock2B = 0.506f
        val rock3R = 0.369f; val rock3G = 0.361f; val rock3B = 0.345f
        val dx = maxX - minX
        val dz = maxZ - minZ
        b.addBox(minX, maxX, 0f, height * 0.48f, minZ, maxZ, rock3R, rock3G, rock3B)
        b.addBox(minX + dx * 0.10f, maxX - dx * 0.12f, height * 0.45f, height * 0.82f, minZ + dz * 0.10f, maxZ - dz * 0.12f, rock1R, rock1G, rock1B)
        b.addBox(minX + dx * 0.24f, maxX - dx * 0.22f, height * 0.78f, height, minZ + dz * 0.22f, maxZ - dz * 0.26f, rock2R, rock2G, rock2B)
    }

    private fun addPerimeterSandbagBank(
        b: VertexBuilder,
        minX: Float, maxX: Float, height: Float,
        minZ: Float, maxZ: Float
    ) {
        addSandbagRow(b, minX + 0.05f, maxX - 0.05f, 0f, height * 0.58f, minZ, maxZ, alongZ = true)
        addSandbagRow(b, minX + 0.12f, maxX - 0.12f, height * 0.58f, height, minZ + 0.4f, maxZ - 0.4f, alongZ = true)
    }

    private fun addOpenFieldTree(
        b: VertexBuilder,
        cx: Float,
        cz: Float,
        trunkTopY: Float,
        crownScale: Float
    ) {
        val trunkR = 0.392f; val trunkG = 0.247f; val trunkB = 0.149f
        val darkLeafR = 0.184f; val darkLeafG = 0.494f; val darkLeafB = 0.173f
        val midLeafR = 0.267f; val midLeafG = 0.620f; val midLeafB = 0.224f
        val topLeafR = 0.369f; val topLeafG = 0.737f; val topLeafB = 0.298f

        // Tronco dentro de AABB (0.80 x 0.80)
        b.addBox(cx - 0.34f, cx + 0.34f, 0f, trunkTopY + 0.5f, cz - 0.34f, cz + 0.34f, trunkR, trunkG, trunkB)
        // Copa multicapa elevada (y >= 2.95 m -> sin colisión con jugador o balas bajas)
        val r1 = 1.65f * crownScale
        val r2 = 1.25f * crownScale
        val r3 = 0.75f * crownScale
        b.addBox(cx - r1, cx + r1, trunkTopY, trunkTopY + 1.35f, cz - r1, cz + r1, darkLeafR, darkLeafG, darkLeafB)
        b.addBox(cx - r2, cx + r2, trunkTopY + 1.15f, trunkTopY + 2.35f, cz - r2, cz + r2, midLeafR, midLeafG, midLeafB)
        b.addBox(cx - r3, cx + r3, trunkTopY + 2.20f, trunkTopY + 3.05f, cz - r3, cz + r3, topLeafR, topLeafG, topLeafB)
    }

    private fun addBushPatch(b: VertexBuilder, cx: Float, cz: Float, scale: Float) {
        // Arbusto / hierba alta SIN colisión (cobertura visual blanda)
        val bushDarkR = 0.192f; val bushDarkG = 0.435f; val bushDarkB = 0.165f
        val bushMidR = 0.278f; val bushMidG = 0.561f; val bushMidB = 0.212f
        val bushTipR = 0.376f; val bushTipG = 0.651f; val bushTipB = 0.243f
        val w = 0.78f * scale
        val h = 0.88f * scale
        b.addBox(cx - w, cx + w, 0f, h * 0.55f, cz - w * 0.85f, cz + w * 0.85f, bushDarkR, bushDarkG, bushDarkB)
        b.addBox(cx - w * 0.72f, cx + w * 0.72f, h * 0.38f, h * 0.85f, cz - w * 0.68f, cz + w * 0.68f, bushMidR, bushMidG, bushMidB)
        b.addBox(cx - w * 0.42f, cx + w * 0.42f, h * 0.72f, h, cz - w * 0.38f, cz + w * 0.38f, bushTipR, bushTipG, bushTipB)
    }

    private fun addFallenBarricade(b: VertexBuilder, cx: Float, cz: Float, alongZ: Boolean) {
        // Barricada caída decorativa (<= 0.16 m de altura, sin colisión)
        val woodR = 0.490f; val woodG = 0.341f; val woodB = 0.200f
        val steelR = 0.325f; val steelG = 0.349f; val steelB = 0.376f
        if (alongZ) {
            b.addBox(cx - 0.38f, cx - 0.26f, 0.02f, 0.09f, cz - 1.05f, cz + 1.05f, steelR, steelG, steelB)
            b.addBox(cx + 0.26f, cx + 0.38f, 0.08f, 0.15f, cz - 1.05f, cz + 1.05f, steelR, steelG, steelB)
            b.addBox(cx - 0.32f, cx + 0.32f, 0.03f, 0.12f, cz - 0.82f, cz - 0.56f, woodR, woodG, woodB)
            b.addBox(cx - 0.32f, cx + 0.32f, 0.03f, 0.12f, cz - 0.14f, cz + 0.14f, woodR, woodG, woodB)
            b.addBox(cx - 0.32f, cx + 0.32f, 0.03f, 0.12f, cz + 0.56f, cz + 0.82f, woodR, woodG, woodB)
        } else {
            b.addBox(cx - 1.05f, cx + 1.05f, 0.02f, 0.09f, cz - 0.38f, cz - 0.26f, steelR, steelG, steelB)
            b.addBox(cx - 1.05f, cx + 1.05f, 0.08f, 0.15f, cz + 0.26f, cz + 0.38f, steelR, steelG, steelB)
            b.addBox(cx - 0.82f, cx - 0.56f, 0.03f, 0.12f, cz - 0.32f, cz + 0.32f, woodR, woodG, woodB)
            b.addBox(cx - 0.14f, cx + 0.14f, 0.03f, 0.12f, cz - 0.32f, cz + 0.32f, woodR, woodG, woodB)
            b.addBox(cx + 0.56f, cx + 0.82f, 0.03f, 0.12f, cz - 0.32f, cz + 0.32f, woodR, woodG, woodB)
        }
    }

    private fun addCraterAndRubble(b: VertexBuilder, cx: Float, cz: Float) {
        // Cráter chamuscado plano y fragmentos de hormigón/escombro (<= 0.14 m, sin colisión)
        b.addTopQuad(cx - 1.35f, cx + 1.35f, 0.012f, cz - 1.35f, cz + 1.35f, 0.243f, 0.220f, 0.196f)
        b.addTopQuad(cx - 0.80f, cx + 0.80f, 0.015f, cz - 0.80f, cz + 0.80f, 0.145f, 0.137f, 0.129f)
        b.addBox(cx - 1.15f, cx - 0.72f, 0f, 0.12f, cz - 0.45f, cz - 0.05f, 0.467f, 0.459f, 0.443f)
        b.addBox(cx + 0.68f, cx + 1.10f, 0f, 0.10f, cz + 0.22f, cz + 0.64f, 0.396f, 0.388f, 0.376f)
        b.addBox(cx - 0.25f, cx + 0.22f, 0f, 0.08f, cz + 0.86f, cz + 1.18f, 0.506f, 0.388f, 0.278f)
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
    }
}
