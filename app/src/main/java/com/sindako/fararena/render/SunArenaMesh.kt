package com.sindako.fararena.render

import android.opengl.GLES20
import android.opengl.Matrix
import com.sindako.fararena.ArenaMapData
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Geometría modular precalculada en VBO estático (`GL_STATIC_DRAW`) para **SUN_ARENA**:
 * - Césped vivo, senderos de tierra y pasarelas de tablones.
 * - Vehículos averiados (sedanes oxidados/calcinados sin ruedas/inclinados, capós entreabiertos,
 *   camionetas y furgones abollados) como cobertura alta y media.
 * - Contenedores de colores saturados (rojo, azul, amarillo, turquesa, naranja).
 * - Barreras de hormigón con franjas de precaución, neumáticos apilados, cajas de madera,
 *   vallas metálicas caídas, escombros bajos, torres/rampas de madera, árboles estilizados y cerca perimetral.
 * - Cero asignaciones de memoria dentro de [draw] (`onDrawFrame`).
 */
class SunArenaMesh {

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
        val b = VertexBuilder(65536)
        buildSunArenaGeometry(b)
        mainVertexCount = b.vertexCount()
        mainBuffer = b.toFloatBuffer()

        b.reset()
        buildMarkerList(b, ArenaMapData.SUN_SPEC.alphaMarkers, 0.22f, 0.56f, 0.98f)
        alphaVertexCount = b.vertexCount()
        alphaBuffer = b.toFloatBuffer()

        b.reset()
        buildMarkerList(b, ArenaMapData.SUN_SPEC.bravoMarkers, 0.92f, 0.28f, 0.30f)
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
     * Dibuja toda la arena colorida usando `weaponProgramHandle` (`pos + normal + color`, `0 allocs`).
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

    private fun buildSunArenaGeometry(b: VertexBuilder) {
        val hx = ArenaMapData.SUN_SPEC.halfX
        val hz = ArenaMapData.SUN_SPEC.halfZ
        val ph = ArenaMapData.SUN_SPEC.perimeterHeight

        // 1. SUELO: CÉSPED VIVO, SENDEROS DE TIERRA Y PASARELAS DE TABLONES
        buildGroundAndPaths(b, hx, hz)

        // 2. VEHÍCULOS AVERIADOS EN BLOQUES MODULARES (COBERTURA ALTA Y MEDIA)
        // V1: Sedán calcinado Centro-Sur (-2.65..-0.55, 4.2..8.2)
        addDamagedSedan(b, cx = -1.60f, cz = 6.20f, faceNorth = true, charred = true)
        // V2: Sedán oxidado Centro-Norte (0.55..2.65, -8.2..-4.2)
        addDamagedSedan(b, cx = 1.60f, cz = -6.20f, faceNorth = false, charred = false)
        // V3: Furgón / camión ligero abollado central (-2.70..2.65, -1.18..1.18)
        addDentedBoxTruck(b)
        // V4: Camioneta oxidada Oeste-Sur (-8.8..-6.8, 7.6..11.2)
        addDamagedPickup(b, cx = -7.8f, cabMinZ = 7.6f, cabMaxZ = 9.2f, bedMinZ = 9.2f, bedMaxZ = 11.2f, cabNorth = true, rusted = true)
        // V5: Camioneta calcinada Este-Norte (6.8..8.8, -11.2..-7.6)
        addDamagedPickup(b, cx = 7.8f, cabMinZ = -9.2f, cabMaxZ = -7.6f, bedMinZ = -11.2f, bedMaxZ = -9.2f, cabNorth = false, rusted = false)
        // V6 & V7: Furgonetas abolladas en salidas Alpha/Bravo
        addDentedUtilityVan(b, minX = 4.4f, maxX = 7.9f, minZ = 10.6f, maxZ = 12.6f, orangeBody = true)
        addDentedUtilityVan(b, minX = -7.9f, maxX = -4.4f, minZ = -12.6f, maxZ = -10.6f, orangeBody = false)

        // 3. CONTENEDORES DE COLORES SATURADOS
        // Rojo Oeste (-13.8..-11.2, -1.6..4.4)
        addContainer(b, -13.8f, -11.2f, 2.75f, -1.6f, 4.4f, 0.851f, 0.220f, 0.227f, 0.640f, 0.140f, 0.150f)
        // Azul Este (11.2..13.8, -4.4..1.6)
        addContainer(b, 11.2f, 13.8f, 2.75f, -4.4f, 1.6f, 0.180f, 0.459f, 0.847f, 0.120f, 0.310f, 0.620f)
        // Amarillo Suroeste (-13.6..-10.8, 8.6..13.4)
        addContainer(b, -13.6f, -10.8f, 2.65f, 8.6f, 13.4f, 0.949f, 0.718f, 0.020f, 0.740f, 0.530f, 0.015f)
        // Turquesa Noreste (10.8..13.6, -13.4..-8.6)
        addContainer(b, 10.8f, 13.6f, 2.65f, -13.4f, -8.6f, 0.094f, 0.663f, 0.600f, 0.060f, 0.470f, 0.430f)
        // Naranja Medio-Oeste (-8.4..-5.8, -4.2..-1.6)
        addContainer(b, -8.4f, -5.8f, 1.65f, -4.2f, -1.6f, 0.949f, 0.392f, 0.098f, 0.730f, 0.270f, 0.060f)
        // Ámbar-Naranja Medio-Este (5.8..8.4, 1.6..4.2)
        addContainer(b, 5.8f, 8.4f, 1.65f, 1.6f, 4.2f, 0.949f, 0.490f, 0.086f, 0.720f, 0.340f, 0.055f)

        // 4. TORRES DE MADERA Y RAMPAS ESCALABLES
        addWoodenTowerAndRamp(
            b,
            deckMinX = -14.0f, deckMaxX = -10.8f, deckMinZ = -10.6f, deckMaxZ = -7.0f,
            rampMinX = -13.4f, rampMaxX = -11.4f, rampStartZ = -3.0f, rampEndZ = -7.0f,
            towerH = 1.75f,
            parapetOnNegZ = true
        )
        addWoodenTowerAndRamp(
            b,
            deckMinX = 10.8f, deckMaxX = 14.0f, deckMinZ = 7.0f, deckMaxZ = 10.6f,
            rampMinX = 11.4f, rampMaxX = 13.4f, rampStartZ = 3.0f, rampEndZ = 7.0f,
            towerH = 1.75f,
            parapetOnNegZ = false
        )

        // 5. BARRERAS DE HORMIGÓN CON FRANJAS DE PRECAUCIÓN
        addCautionBarrier(b, -4.8f, -2.0f, 12.2f, 13.0f, longAlongX = true)
        addCautionBarrier(b, 2.0f, 4.8f, -13.0f, -12.2f, longAlongX = true)
        addCautionBarrier(b, 3.8f, 5.2f, -3.6f, -1.2f, longAlongX = false)
        addCautionBarrier(b, -5.2f, -3.8f, 1.2f, 3.6f, longAlongX = false)

        // 6. NEUMÁTICOS APILADOS Y CAJAS DE MADERA
        addTireStack(b, -4.8f, 6.2f, tall = true)
        addTireStack(b, 4.8f, -6.2f, tall = true)
        addTireStack(b, -9.25f, 3.25f, tall = false)
        addTireStack(b, 9.25f, -3.25f, tall = false)

        addWoodenCrate(b, -9.8f, -8.4f, 0.98f, 11.4f, 12.8f)
        addWoodenCrate(b, 8.4f, 9.8f, 0.98f, -12.8f, -11.4f)
        addWoodenCrate(b, -7.2f, -5.8f, 1.12f, 4.4f, 5.8f)
        addWoodenCrate(b, 5.8f, 7.2f, 1.12f, -5.8f, -4.4f)

        // 7. DETALLES DECORATIVOS BAJOS (VALLAS METÁLICAS CAÍDAS Y ESCOMBROS SIN COLISIÓN FINA)
        addFallenMetalFence(b, -10.3f, 5.6f, angledSide = true)
        addFallenMetalFence(b, 10.1f, -5.6f, angledSide = false)
        addFallenMetalFence(b, -3.5f, -9.2f, angledSide = false)
        addFallenMetalFence(b, 3.5f, 9.2f, angledSide = true)

        addLowRubbleCluster(b, -3.2f, 5.1f)
        addLowRubbleCluster(b, 3.2f, -5.1f)
        addLowRubbleCluster(b, -6.2f, 9.4f)
        addLowRubbleCluster(b, 6.2f, -9.4f)
        addLowRubbleCluster(b, 0.4f, 2.2f)
        addLowRubbleCluster(b, -0.4f, -2.2f)

        // 8. ÁRBOLES ESTILIZADOS Y MURO PERIMETRAL CON CERCA
        addStylizedTree(b, -15.0f, 17.7f, canopyHeight = 2.8f)
        addStylizedTree(b, 15.0f, 17.7f, canopyHeight = 2.8f)
        addStylizedTree(b, -15.0f, -17.7f, canopyHeight = 2.8f)
        addStylizedTree(b, 15.0f, -17.7f, canopyHeight = 2.8f)
        addStylizedTree(b, -15.1f, 0.0f, canopyHeight = 2.8f)
        addStylizedTree(b, 15.1f, 0.0f, canopyHeight = 2.8f)

        buildPerimeterWallAndFence(b, hx, hz, ph)
    }

    private fun buildGroundAndPaths(b: VertexBuilder, hx: Float, hz: Float) {
        // Césped base vivo (#52B442)
        b.addTopQuad(-hx, hx, 0f, -hz, hz, 0.322f, 0.706f, 0.259f)

        // Parches de césped cálido soleado para romper monotonía (#5EC24B / #4AA13A)
        b.addTopQuad(-15.2f, -4.4f, 0.002f, -17.8f, -4.2f, 0.369f, 0.761f, 0.294f)
        b.addTopQuad(4.4f, 15.2f, 0.002f, 4.2f, 17.8f, 0.369f, 0.761f, 0.294f)
        b.addTopQuad(-15.2f, -5.0f, 0.002f, 4.4f, 17.8f, 0.290f, 0.631f, 0.227f)
        b.addTopQuad(5.0f, 15.2f, 0.002f, -17.8f, -4.4f, 0.290f, 0.631f, 0.227f)

        // Sendero principal de tierra compactada Norte-Sur y cruce central (#C2955E)
        val dirtR = 0.761f; val dirtG = 0.584f; val dirtB = 0.369f
        val edgeR = 0.620f; val edgeG = 0.447f; val edgeB = 0.255f
        b.addTopQuad(-3.9f, 3.9f, 0.005f, -18.4f, 18.4f, dirtR, dirtG, dirtB)
        b.addTopQuad(-15.0f, 15.0f, 0.005f, -3.1f, 3.1f, dirtR, dirtG, dirtB)
        // Senderos laterales hacia las rampas y contenedores
        b.addTopQuad(-14.2f, -10.4f, 0.005f, -14.8f, 14.8f, 0.698f, 0.514f, 0.302f)
        b.addTopQuad(10.4f, 14.2f, 0.005f, -14.8f, 14.8f, 0.698f, 0.514f, 0.302f)

        // Bordes de grava/tierra oscura en el camino central
        b.addTopQuad(-4.2f, -3.9f, 0.004f, -18.2f, 18.2f, edgeR, edgeG, edgeB)
        b.addTopQuad(3.9f, 4.2f, 0.004f, -18.2f, 18.2f, edgeR, edgeG, edgeB)

        // Pasarelas de tablones de madera (#9E6C3E / #82552E)
        addPlankWalkwayZ(b, cx = -8.9f, minZ = -2.2f, maxZ = 3.2f)
        addPlankWalkwayZ(b, cx = 8.9f, minZ = -3.2f, maxZ = 2.2f)
        addPlankWalkwayX(b, cz = 13.8f, minX = -3.6f, maxX = 3.6f)
        addPlankWalkwayX(b, cz = -13.8f, minX = -3.6f, maxX = 3.6f)
    }

    private fun addPlankWalkwayZ(b: VertexBuilder, cx: Float, minZ: Float, maxZ: Float) {
        val w = 0.72f
        b.addBox(cx - w, cx + w, 0.006f, 0.022f, minZ, maxZ, 0.498f, 0.322f, 0.169f)
        var z = minZ + 0.08f
        var toggle = 0
        while (z + 0.36f <= maxZ) {
            val shade = if ((toggle and 1) == 0) 0.620f else 0.545f
            b.addBox(cx - w + 0.04f, cx + w - 0.04f, 0.022f, 0.036f, z, z + 0.32f, shade, shade * 0.69f, shade * 0.40f)
            z += 0.40f
            toggle++
        }
    }

    private fun addPlankWalkwayX(b: VertexBuilder, cz: Float, minX: Float, maxX: Float) {
        val w = 0.65f
        b.addBox(minX, maxX, 0.006f, 0.022f, cz - w, cz + w, 0.498f, 0.322f, 0.169f)
        var x = minX + 0.08f
        var toggle = 0
        while (x + 0.36f <= maxX) {
            val shade = if ((toggle and 1) == 0) 0.620f else 0.545f
            b.addBox(x, x + 0.32f, 0.022f, 0.036f, cz - w + 0.04f, cz + w - 0.04f, shade, shade * 0.69f, shade * 0.40f)
            x += 0.40f
            toggle++
        }
    }

    private fun addDamagedSedan(
        b: VertexBuilder,
        cx: Float,
        cz: Float,
        faceNorth: Boolean,
        charred: Boolean
    ) {
        // Colores #4A3F3B (oxidado) o #35383E (calcinado)
        val bodyR = if (charred) 0.208f else 0.290f
        val bodyG = if (charred) 0.220f else 0.247f
        val bodyB = if (charred) 0.243f else 0.231f
        val rustR = 0.427f; val rustG = 0.263f; val rustB = 0.196f
        val glassR = 0.118f; val glassG = 0.137f; val glassB = 0.165f
        val darkR = 0.105f; val darkG = 0.114f; val darkB = 0.129f
        val chromeR = 0.480f; val chromeG = 0.500f; val chromeB = 0.530f

        val dir = if (faceNorth) -1f else 1f
        val zFront = cz + dir * 1.88f
        val zBack = cz - dir * 1.88f
        val minZ = kotlin.math.min(zFront, zBack)
        val maxZ = kotlin.math.max(zFront, zBack)

        // Chasis inclinado por falta de rueda delantera (eje delantero caído y trasero apoyado)
        val yLowFront = if (faceNorth) 0.10f else 0.22f
        val yLowBack = if (faceNorth) 0.22f else 0.10f
        b.addSlopedBeamXHalf(
            cx = cx,
            halfWidth = 0.94f,
            zStart = minZ, yStartBot = yLowFront, yStartTop = yLowFront + 0.54f,
            zEnd = maxZ, yEndBot = yLowBack, yEndTop = yLowBack + 0.54f,
            r = bodyR, g = bodyG, b = bodyB
        )

        // Paragolpes delantero y trasero + banda de óxido lateral
        b.addBox(cx - 0.96f, cx + 0.96f, 0.08f, 0.26f, minZ - 0.05f, minZ + 0.10f, chromeR, chromeG, chromeB)
        b.addBox(cx - 0.96f, cx + 0.96f, 0.12f, 0.28f, maxZ - 0.10f, maxZ + 0.05f, darkR, darkG, darkB)
        b.addBox(cx - 0.97f, cx - 0.92f, 0.28f, 0.52f, cz - 1.2f, cz + 1.2f, rustR, rustG, rustB)
        b.addBox(cx + 0.92f, cx + 0.97f, 0.28f, 0.52f, cz - 1.0f, cz + 1.1f, rustR, rustG, rustB)

        // Cabina con techo hundido y cristales oscuros rotos
        val cabMinZ = cz - 0.92f
        val cabMaxZ = cz + 0.88f
        b.addBox(cx - 0.82f, cx + 0.82f, 0.72f, 1.24f, cabMinZ, cabMaxZ, bodyR, bodyG, bodyB)
        b.addBox(cx - 0.84f, cx + 0.84f, 0.78f, 1.14f, cabMinZ + 0.08f, cabMaxZ - 0.08f, glassR, glassG, glassB)
        b.addBox(cx - 0.76f, cx + 0.76f, 1.22f, 1.30f, cabMinZ + 0.16f, cabMaxZ - 0.16f, rustR, rustG, rustB)

        // Capó entreabierto en el frente exponiendo el vano motor calcinado
        val hoodMinZ = if (faceNorth) minZ + 0.06f else cabMaxZ + 0.02f
        val hoodMaxZ = if (faceNorth) cabMinZ - 0.02f else maxZ - 0.06f
        b.addBox(cx - 0.65f, cx + 0.65f, 0.62f, 0.80f, hoodMinZ + 0.12f, hoodMaxZ - 0.12f, darkR, darkG, darkB)
        if (faceNorth) {
            b.addSlopedBeamXHalf(cx, 0.86f, hoodMinZ, 0.92f, 0.98f, hoodMaxZ, 0.72f, 0.78f, rustR, rustG, rustB)
        } else {
            b.addSlopedBeamXHalf(cx, 0.86f, hoodMinZ, 0.72f, 0.78f, hoodMaxZ, 0.92f, 0.98f, rustR, rustG, rustB)
        }

        // Ejes expuestos sin rueda delante y dos ruedas traseras (una normal, otra caída plana)
        b.addBox(cx - 0.92f, cx + 0.92f, 0.06f, 0.16f, minZ + 0.45f, minZ + 0.60f, darkR, darkG, darkB)
        addWheelX(b, cx - 0.90f, 0.28f, maxZ - 0.56f, 0.26f)
        addWheelX(b, cx + 0.90f, 0.28f, maxZ - 0.56f, 0.26f)
        // Rueda suelta tirada al costado como detalle sin colisión
        b.addCylinderY(cx - 1.02f, cz + dir * 1.4f, 0.24f, 0.0f, 0.18f, 8, darkR, darkG, darkB)
    }

    private fun addDentedBoxTruck(b: VertexBuilder) {
        // Furgón central transversal: cabina en -X (-2.70..-1.15), caja abollada en +X (-1.15..2.65)
        val cabR = 0.208f; val cabG = 0.220f; val cabB = 0.243f // #35383E
        val rustR = 0.290f; val rustG = 0.247f; val rustB = 0.231f // #4A3F3B
        val boxR = 0.173f; val boxG = 0.541f; val boxB = 0.506f // #2A8A81 turquesa desgastado
        val dentR = 0.135f; val dentG = 0.410f; val dentB = 0.388f
        val glassR = 0.118f; val glassG = 0.137f; val glassB = 0.165f
        val darkR = 0.105f; val darkG = 0.114f; val darkB = 0.129f

        // Chasis inferior
        b.addBox(-2.66f, 2.60f, 0.18f, 0.46f, -1.02f, 1.02f, darkR, darkG, darkB)
        // Cabina calcinada + parabrisas + capó entreabierto hacia -X
        b.addBox(-2.62f, -1.20f, 0.46f, 1.18f, -1.02f, 1.02f, cabR, cabG, cabB)
        b.addBox(-2.22f, -1.18f, 1.16f, 1.82f, -0.98f, 0.98f, cabR, cabG, cabB)
        b.addBox(-2.26f, -1.22f, 1.24f, 1.66f, -0.92f, 0.92f, glassR, glassG, glassB)
        b.addBox(-2.68f, -2.56f, 0.20f, 0.42f, -1.06f, 1.06f, 0.52f, 0.54f, 0.56f)
        // Capó entreabierto mostrando motor
        b.addBox(-2.54f, -2.18f, 1.10f, 1.24f, -0.75f, 0.75f, darkR, darkG, darkB)
        b.addSlopedBeamZHalf(
            cz = 0f, halfDepth = 0.92f,
            xStart = -2.62f, yStartBot = 1.22f, yStartTop = 1.30f,
            xEnd = -2.16f, yEndBot = 1.15f, yEndTop = 1.23f,
            r = rustR, g = rustG, b = rustB
        )

        // Caja de carga abollada (con franjas de corrosión y techo hundido en la esquina trasera)
        b.addBox(-1.14f, 2.62f, 0.48f, 2.34f, -1.14f, 1.14f, boxR, boxG, boxB)
        b.addBox(-1.16f, 2.64f, 1.32f, 1.48f, -1.16f, 1.16f, rustR, rustG, rustB)
        // Costillas verticales y parches abollados en la caja
        var rx = -0.80f
        for (i in 0 until 5) {
            b.addBox(rx, rx + 0.12f, 0.54f, 2.28f, -1.17f, 1.17f, dentR, dentG, dentB)
            rx += 0.74f
        }
        // Techo con zona ligeramente hundida hacia el fondo (+X)
        b.addBox(-1.12f, 1.50f, 2.32f, 2.38f, -1.12f, 1.12f, 0.78f, 0.79f, 0.76f)
        b.addBox(1.50f, 2.60f, 2.24f, 2.32f, -1.08f, 1.08f, rustR, rustG, rustB)
        // Puerta trasera entreabierta en +X
        b.addBox(2.58f, 2.66f, 0.52f, 2.24f, -1.06f, -0.05f, darkR, darkG, darkB)
        b.addBox(2.56f, 2.66f, 0.52f, 2.24f, 0.12f, 1.10f, dentR, dentG, dentB)

        // 3 ruedas puestas + 1 eje delantero sin rueda
        addWheelZ(b, -1.90f, 0.30f, 1.04f, 0.28f)
        addWheelZ(b, 1.55f, 0.32f, -1.10f, 0.30f)
        addWheelZ(b, 1.55f, 0.32f, 1.10f, 0.30f)
        b.addBox(-1.98f, -1.82f, 0.16f, 0.26f, -1.08f, -0.78f, darkR, darkG, darkB)
    }

    private fun addDamagedPickup(
        b: VertexBuilder,
        cx: Float,
        cabMinZ: Float,
        cabMaxZ: Float,
        bedMinZ: Float,
        bedMaxZ: Float,
        cabNorth: Boolean,
        rusted: Boolean
    ) {
        val bodyR = if (rusted) 0.290f else 0.208f
        val bodyG = if (rusted) 0.247f else 0.220f
        val bodyB = if (rusted) 0.231f else 0.243f
        val rustR = 0.455f; val rustG = 0.275f; val rustB = 0.192f
        val darkR = 0.105f; val darkG = 0.114f; val darkB = 0.129f
        val glassR = 0.118f; val glassG = 0.137f; val glassB = 0.165f

        val fullMinZ = kotlin.math.min(cabMinZ, bedMinZ)
        val fullMaxZ = kotlin.math.max(cabMaxZ, bedMaxZ)

        // Chasis + cabina
        b.addBox(cx - 0.94f, cx + 0.94f, 0.18f, 0.42f, fullMinZ + 0.06f, fullMaxZ - 0.06f, darkR, darkG, darkB)
        b.addBox(cx - 0.96f, cx + 0.96f, 0.38f, 0.96f, cabMinZ, cabMaxZ, bodyR, bodyG, bodyB)
        b.addBox(cx - 0.84f, cx + 0.84f, 0.96f, 1.52f, cabMinZ + 0.16f, cabMaxZ - 0.16f, bodyR, bodyG, bodyB)
        b.addBox(cx - 0.86f, cx + 0.86f, 1.02f, 1.42f, cabMinZ + 0.24f, cabMaxZ - 0.24f, glassR, glassG, glassB)

        // Capó ligeramente entreabierto hacia el frente
        val hoodZ0 = if (cabNorth) cabMinZ + 0.04f else cabMaxZ - 0.48f
        val hoodZ1 = if (cabNorth) cabMinZ + 0.48f else cabMaxZ - 0.04f
        b.addBox(cx - 0.88f, cx + 0.88f, 0.94f, 1.04f, hoodZ0, hoodZ1, rustR, rustG, rustB)

        // Platón / caja trasera abierta con barandales y portón caído
        b.addBox(cx - 0.96f, cx + 0.96f, 0.38f, 0.56f, bedMinZ, bedMaxZ, bodyR, bodyG, bodyB)
        b.addBox(cx - 0.96f, cx - 0.78f, 0.56f, 1.00f, bedMinZ, bedMaxZ, rustR, rustG, rustB)
        b.addBox(cx + 0.78f, cx + 0.96f, 0.56f, 1.00f, bedMinZ, bedMaxZ, bodyR, bodyG, bodyB)
        val tailZ0 = if (cabNorth) bedMaxZ - 0.16f else bedMinZ
        val tailZ1 = if (cabNorth) bedMaxZ else bedMinZ + 0.16f
        b.addBox(cx - 0.82f, cx + 0.82f, 0.56f, 0.92f, tailZ0, tailZ1, rustR, rustG, rustB)

        // Ruedas en 3 esquinas
        addWheelX(b, cx - 0.92f, 0.28f, cabMinZ + 0.45f, 0.26f)
        addWheelX(b, cx + 0.92f, 0.28f, bedMaxZ - 0.50f, 0.26f)
        addWheelX(b, cx - 0.92f, 0.28f, bedMaxZ - 0.50f, 0.26f)
    }

    private fun addDentedUtilityVan(
        b: VertexBuilder,
        minX: Float,
        maxX: Float,
        minZ: Float,
        maxZ: Float,
        orangeBody: Boolean
    ) {
        val bodyR = if (orangeBody) 0.816f else 0.745f
        val bodyG = if (orangeBody) 0.420f else 0.765f
        val bodyB = if (orangeBody) 0.180f else 0.788f
        val scorchR = 0.208f; val scorchG = 0.220f; val scorchB = 0.243f
        val rustR = 0.290f; val rustG = 0.247f; val rustB = 0.231f
        val glassR = 0.118f; val glassG = 0.137f; val glassB = 0.165f
        val darkR = 0.105f; val darkG = 0.114f; val darkB = 0.129f

        b.addBox(minX + 0.08f, maxX - 0.08f, 0.16f, 0.36f, minZ + 0.08f, maxZ - 0.08f, darkR, darkG, darkB)
        b.addBox(minX + 0.04f, maxX - 0.04f, 0.34f, 1.05f, minZ + 0.04f, maxZ - 0.04f, bodyR, bodyG, bodyB)
        b.addBox(minX + 0.20f, maxX - 0.20f, 1.05f, 1.72f, minZ + 0.08f, maxZ - 0.08f, bodyR, bodyG, bodyB)
        // Ventanas oscuras y franja oxidada lateral
        b.addBox(minX + 0.18f, maxX - 0.18f, 1.12f, 1.54f, minZ + 0.22f, maxZ - 0.22f, glassR, glassG, glassB)
        b.addBox(minX + 0.02f, maxX - 0.02f, 0.68f, 0.86f, minZ + 0.02f, maxZ - 0.02f, rustR, rustG, rustB)
        // Techo ligeramente abollado
        b.addBox(minX + 0.28f, maxX - 0.28f, 1.70f, 1.75f, minZ + 0.14f, maxZ - 0.14f, scorchR, scorchG, scorchB)

        // Ruedas a lo largo de X
        addWheelZ(b, minX + 0.65f, 0.26f, minZ + 0.04f, 0.25f)
        addWheelZ(b, maxX - 0.65f, 0.26f, minZ + 0.04f, 0.25f)
        addWheelZ(b, minX + 0.65f, 0.26f, maxZ - 0.04f, 0.25f)
    }

    private fun addWheelX(b: VertexBuilder, x: Float, cy: Float, cz: Float, radius: Float) {
        val minX = x - 0.11f
        val maxX = x + 0.11f
        val twoPi = 6.28318530718
        val segs = 8
        for (s in 0 until segs) {
            val a0 = (s.toDouble() / segs) * twoPi
            val a1 = ((s + 1).toDouble() / segs) * twoPi
            val y0 = cy + sin(a0).toFloat() * radius
            val z0 = cz + cos(a0).toFloat() * radius
            val y1 = cy + sin(a1).toFloat() * radius
            val z1 = cz + cos(a1).toFloat() * radius
            b.emitQuadWithComputedNormal(maxX, y0, z0, maxX, y1, z1, minX, y1, z1, minX, y0, z0, 0.11f, 0.12f, 0.135f)
            b.emitTriWithComputedNormal(maxX, cy, cz, maxX, y1, z1, maxX, y0, z0, 0.24f, 0.26f, 0.29f)
            b.emitTriWithComputedNormal(minX, cy, cz, minX, y0, z0, minX, y1, z1, 0.24f, 0.26f, 0.29f)
        }
    }

    private fun addWheelZ(b: VertexBuilder, cx: Float, cy: Float, z: Float, radius: Float) {
        val minZ = z - 0.11f
        val maxZ = z + 0.11f
        val twoPi = 6.28318530718
        val segs = 8
        for (s in 0 until segs) {
            val a0 = (s.toDouble() / segs) * twoPi
            val a1 = ((s + 1).toDouble() / segs) * twoPi
            val x0 = cx + cos(a0).toFloat() * radius
            val y0 = cy + sin(a0).toFloat() * radius
            val x1 = cx + cos(a1).toFloat() * radius
            val y1 = cy + sin(a1).toFloat() * radius
            b.emitQuadWithComputedNormal(x0, y0, maxZ, x0, y0, minZ, x1, y1, minZ, x1, y1, maxZ, 0.11f, 0.12f, 0.135f)
            b.emitTriWithComputedNormal(cx, cy, minZ, x1, y1, minZ, x0, y0, minZ, 0.24f, 0.26f, 0.29f)
            b.emitTriWithComputedNormal(cx, cy, maxZ, x0, y0, maxZ, x1, y1, maxZ, 0.24f, 0.26f, 0.29f)
        }
    }

    private fun addContainer(
        b: VertexBuilder,
        minX: Float, maxX: Float,
        height: Float,
        minZ: Float, maxZ: Float,
        r: Float, g: Float, bl: Float,
        ribR: Float, ribG: Float, ribB: Float
    ) {
        // Cuerpo principal del contenedor saturado
        b.addBox(minX + 0.04f, maxX - 0.04f, 0.04f, height - 0.04f, minZ + 0.04f, maxZ - 0.04f, r, g, bl)
        // Marcos de acero superior e inferior y esquineros
        b.addBox(minX, maxX, 0f, 0.10f, minZ, maxZ, ribR, ribG, ribB)
        b.addBox(minX, maxX, height - 0.10f, height, minZ, maxZ, ribR, ribG, ribB)
        b.addBox(minX, minX + 0.14f, 0.10f, height - 0.10f, minZ, minZ + 0.14f, ribR, ribG, ribB)
        b.addBox(maxX - 0.14f, maxX, 0.10f, height - 0.10f, minZ, minZ + 0.14f, ribR, ribG, ribB)
        b.addBox(minX, minX + 0.14f, 0.10f, height - 0.10f, maxZ - 0.14f, maxZ, ribR, ribG, ribB)
        b.addBox(maxX - 0.14f, maxX, 0.10f, height - 0.10f, maxZ - 0.14f, maxZ, ribR, ribG, ribB)

        // Costillas verticales corrugadas a lo largo del eje más largo
        val spanZ = maxZ - minZ
        val spanX = maxX - minX
        if (spanZ >= spanX) {
            var z = minZ + 0.36f
            while (z + 0.24f < maxZ) {
                b.addBox(minX, maxX, 0.12f, height - 0.12f, z, z + 0.18f, ribR, ribG, ribB)
                z += 0.50f
            }
        } else {
            var x = minX + 0.36f
            while (x + 0.24f < maxX) {
                b.addBox(x, x + 0.18f, 0.12f, height - 0.12f, minZ, maxZ, ribR, ribG, ribB)
                x += 0.50f
            }
        }
    }

    private fun addWoodenTowerAndRamp(
        b: VertexBuilder,
        deckMinX: Float, deckMaxX: Float,
        deckMinZ: Float, deckMaxZ: Float,
        rampMinX: Float, rampMaxX: Float,
        rampStartZ: Float, rampEndZ: Float,
        towerH: Float,
        parapetOnNegZ: Boolean
    ) {
        val woodLightR = 0.659f; val woodLightG = 0.455f; val woodLightB = 0.267f
        val woodMidR = 0.549f; val woodMidG = 0.365f; val woodMidB = 0.204f
        val woodDarkR = 0.420f; val woodDarkG = 0.267f; val woodDarkB = 0.137f

        // 4 postes robustos de esquina y vigas de soporte
        val p = 0.22f
        b.addBox(deckMinX, deckMinX + p, 0f, towerH - 0.10f, deckMinZ, deckMinZ + p, woodDarkR, woodDarkG, woodDarkB)
        b.addBox(deckMaxX - p, deckMaxX, 0f, towerH - 0.10f, deckMinZ, deckMinZ + p, woodDarkR, woodDarkG, woodDarkB)
        b.addBox(deckMinX, deckMinX + p, 0f, towerH - 0.10f, deckMaxZ - p, deckMaxZ, woodDarkR, woodDarkG, woodDarkB)
        b.addBox(deckMaxX - p, deckMaxX, 0f, towerH - 0.10f, deckMaxZ - p, deckMaxZ, woodDarkR, woodDarkG, woodDarkB)
        // Traviesas bajo la plataforma
        b.addBox(deckMinX + 0.05f, deckMaxX - 0.05f, 0.72f, 0.90f, deckMinZ + 0.08f, deckMinZ + 0.20f, woodMidR, woodMidG, woodMidB)
        b.addBox(deckMinX + 0.05f, deckMaxX - 0.05f, 0.72f, 0.90f, deckMaxZ - 0.20f, deckMaxZ - 0.08f, woodMidR, woodMidG, woodMidB)

        // Plataforma / tarima superior en tablones (#A87444)
        b.addBox(deckMinX, deckMaxX, towerH - 0.16f, towerH, deckMinZ, deckMaxZ, woodLightR, woodLightG, woodLightB)
        b.addBox(deckMinX - 0.03f, deckMaxX + 0.03f, towerH - 0.20f, towerH - 0.12f, deckMinZ - 0.03f, deckMaxZ + 0.03f, woodDarkR, woodDarkG, woodDarkB)

        // Barandal decorativo bajo en el lado opuesto a la rampa (visual, sin bloquear vista)
        val railZ0 = if (parapetOnNegZ) deckMinZ else deckMaxZ - 0.14f
        val railZ1 = if (parapetOnNegZ) deckMinZ + 0.14f else deckMaxZ
        b.addBox(deckMinX, deckMinX + 0.16f, towerH, towerH + 0.68f, railZ0, railZ1, woodDarkR, woodDarkG, woodDarkB)
        b.addBox(deckMaxX - 0.16f, deckMaxX, towerH, towerH + 0.68f, railZ0, railZ1, woodDarkR, woodDarkG, woodDarkB)
        b.addBox(deckMinX, deckMaxX, towerH + 0.54f, towerH + 0.68f, railZ0, railZ1, woodMidR, woodMidG, woodMidB)

        // Rampa inclinada de madera (desde rampStartZ y=0 hasta rampEndZ y=towerH)
        val rMinZ = kotlin.math.min(rampStartZ, rampEndZ)
        val rMaxZ = kotlin.math.max(rampStartZ, rampEndZ)
        val yAtMinZ = if (rampStartZ < rampEndZ) 0f else towerH
        val yAtMaxZ = if (rampStartZ < rampEndZ) towerH else 0f
        val rcx = (rampMinX + rampMaxX) * 0.5f
        val rHalfW = (rampMaxX - rampMinX) * 0.5f

        b.addSlopedBeamXHalf(
            cx = rcx,
            halfWidth = rHalfW,
            zStart = rMinZ, yStartBot = kotlin.math.max(0f, yAtMinZ - 0.18f), yStartTop = yAtMinZ,
            zEnd = rMaxZ, yEndBot = kotlin.math.max(0f, yAtMaxZ - 0.18f), yEndTop = yAtMaxZ,
            r = woodLightR, g = woodLightG, b = woodLightB
        )
        // Vigas laterales de la rampa y listones antideslizantes
        b.addSlopedBeamXHalf(
            cx = rampMinX + 0.08f, halfWidth = 0.08f,
            zStart = rMinZ, yStartBot = kotlin.math.max(0f, yAtMinZ - 0.22f), yStartTop = yAtMinZ + 0.04f,
            zEnd = rMaxZ, yEndBot = kotlin.math.max(0f, yAtMaxZ - 0.22f), yEndTop = yAtMaxZ + 0.04f,
            r = woodDarkR, g = woodDarkG, b = woodDarkB
        )
        b.addSlopedBeamXHalf(
            cx = rampMaxX - 0.08f, halfWidth = 0.08f,
            zStart = rMinZ, yStartBot = kotlin.math.max(0f, yAtMinZ - 0.22f), yStartTop = yAtMinZ + 0.04f,
            zEnd = rMaxZ, yEndBot = kotlin.math.max(0f, yAtMaxZ - 0.22f), yEndTop = yAtMaxZ + 0.04f,
            r = woodDarkR, g = woodDarkG, b = woodDarkB
        )
        val steps = 8
        for (i in 1 until steps) {
            val t = i.toFloat() / steps.toFloat()
            val sz = rMinZ + (rMaxZ - rMinZ) * t
            val sy = yAtMinZ + (yAtMaxZ - yAtMinZ) * t
            b.addBox(rampMinX + 0.12f, rampMaxX - 0.12f, sy - 0.02f, sy + 0.03f, sz - 0.05f, sz + 0.05f, woodMidR, woodMidG, woodMidB)
        }
    }

    private fun addCautionBarrier(
        b: VertexBuilder,
        minX: Float, maxX: Float,
        minZ: Float, maxZ: Float,
        longAlongX: Boolean
    ) {
        val concLightR = 0.635f; val concLightG = 0.659f; val concLightB = 0.686f
        val concDarkR = 0.502f; val concDarkG = 0.525f; val concDarkB = 0.557f
        val yelR = 0.941f; val yelG = 0.722f; val yelB = 0.114f
        val blkR = 0.133f; val blkG = 0.141f; val blkB = 0.157f

        // Base ancha + muro superior biselado tipo Jersey
        b.addBox(minX, maxX, 0f, 0.34f, minZ, maxZ, concDarkR, concDarkG, concDarkB)
        b.addBox(minX + 0.08f, maxX - 0.08f, 0.34f, 1.05f, minZ + 0.08f, maxZ - 0.08f, concLightR, concLightG, concLightB)

        // Franjas de precaución amarillo/negro en la banda superior
        if (longAlongX) {
            var x = minX + 0.10f
            var toggle = 0
            while (x + 0.24f <= maxX - 0.08f) {
                val r = if ((toggle and 1) == 0) yelR else blkR
                val g = if ((toggle and 1) == 0) yelG else blkG
                val bl = if ((toggle and 1) == 0) yelB else blkB
                b.addBox(x, x + 0.28f, 0.80f, 0.96f, minZ + 0.06f, maxZ - 0.06f, r, g, bl)
                x += 0.32f
                toggle++
            }
        } else {
            var z = minZ + 0.10f
            var toggle = 0
            while (z + 0.24f <= maxZ - 0.08f) {
                val r = if ((toggle and 1) == 0) yelR else blkR
                val g = if ((toggle and 1) == 0) yelG else blkG
                val bl = if ((toggle and 1) == 0) yelB else blkB
                b.addBox(minX + 0.06f, maxX - 0.06f, 0.80f, 0.96f, z, z + 0.28f, r, g, bl)
                z += 0.32f
                toggle++
            }
        }
    }

    private fun addTireStack(b: VertexBuilder, cx: Float, cz: Float, tall: Boolean) {
        val rubberR = 0.125f; val rubberG = 0.133f; val rubberB = 0.149f
        val treadR = 0.184f; val treadG = 0.196f; val treadB = 0.220f
        val count = if (tall) 4 else 3
        val hStep = if (tall) 0.26f else 0.30f
        for (i in 0 until count) {
            val ox = if ((i and 1) == 0) -0.04f else 0.05f
            val oz = if (i == 1) 0.04f else -0.03f
            val r = if ((i and 1) == 0) rubberR else treadR
            val g = if ((i and 1) == 0) rubberG else treadG
            val bl = if ((i and 1) == 0) rubberB else treadB
            b.addCylinderY(cx + ox, cz + oz, 0.46f, i * hStep, (i + 1) * hStep - 0.01f, 10, r, g, bl)
        }
    }

    private fun addWoodenCrate(
        b: VertexBuilder,
        minX: Float, maxX: Float,
        height: Float,
        minZ: Float, maxZ: Float
    ) {
        val crateR = 0.722f; val crateG = 0.502f; val crateB = 0.282f
        val frameR = 0.522f; val frameG = 0.337f; val frameB = 0.157f
        b.addBox(minX + 0.04f, maxX - 0.04f, 0.04f, height - 0.04f, minZ + 0.04f, maxZ - 0.04f, crateR, crateG, crateB)
        b.addBox(minX, maxX, 0f, 0.10f, minZ, maxZ, frameR, frameG, frameB)
        b.addBox(minX, maxX, height - 0.10f, height, minZ, maxZ, frameR, frameG, frameB)
        b.addBox(minX, minX + 0.12f, 0f, height, minZ, minZ + 0.12f, frameR, frameG, frameB)
        b.addBox(maxX - 0.12f, maxX, 0f, height, minZ, minZ + 0.12f, frameR, frameG, frameB)
        b.addBox(minX, minX + 0.12f, 0f, height, maxZ - 0.12f, maxZ, frameR, frameG, frameB)
        b.addBox(maxX - 0.12f, maxX, 0f, height, maxZ - 0.12f, maxZ, frameR, frameG, frameB)
    }

    private fun addFallenMetalFence(b: VertexBuilder, cx: Float, cz: Float, angledSide: Boolean) {
        // Valla metálica caída en el suelo (sin colisión molesta)
        val metalR = 0.435f; val metalG = 0.467f; val metalB = 0.510f
        val darkR = 0.290f; val darkG = 0.314f; val darkB = 0.349f
        val yLow = 0.04f
        val yHigh = 0.14f
        if (angledSide) {
            b.addBox(cx - 0.90f, cx + 0.90f, yLow, yLow + 0.05f, cz - 0.42f, cz - 0.34f, metalR, metalG, metalB)
            b.addBox(cx - 0.90f, cx + 0.90f, yHigh - 0.05f, yHigh, cz + 0.34f, cz + 0.42f, metalR, metalG, metalB)
            var px = cx - 0.75f
            for (i in 0 until 5) {
                b.addBox(px, px + 0.06f, yLow, yHigh - 0.02f, cz - 0.38f, cz + 0.38f, darkR, darkG, darkB)
                px += 0.36f
            }
        } else {
            b.addBox(cx - 0.42f, cx - 0.34f, yLow, yLow + 0.05f, cz - 0.90f, cz + 0.90f, metalR, metalG, metalB)
            b.addBox(cx + 0.34f, cx + 0.42f, yHigh - 0.05f, yHigh, cz - 0.90f, cz + 0.90f, metalR, metalG, metalB)
            var pz = cz - 0.75f
            for (i in 0 until 5) {
                b.addBox(cx - 0.38f, cx + 0.38f, yLow, yHigh - 0.02f, pz, pz + 0.06f, darkR, darkG, darkB)
                pz += 0.36f
            }
        }
    }

    private fun addLowRubbleCluster(b: VertexBuilder, cx: Float, cz: Float) {
        // Escombros bajos decorativos (<= 0.15 m de alto)
        b.addBox(cx - 0.42f, cx - 0.06f, 0f, 0.14f, cz - 0.28f, cz + 0.08f, 0.502f, 0.518f, 0.541f)
        b.addBox(cx + 0.05f, cx + 0.38f, 0f, 0.10f, cz - 0.12f, cz + 0.26f, 0.396f, 0.408f, 0.427f)
        b.addBox(cx - 0.18f, cx + 0.16f, 0f, 0.08f, cz + 0.18f, cz + 0.44f, 0.620f, 0.455f, 0.278f)
    }

    private fun addStylizedTree(b: VertexBuilder, cx: Float, cz: Float, canopyHeight: Float) {
        val trunkR = 0.431f; val trunkG = 0.278f; val trunkB = 0.169f
        val leafDarkR = 0.220f; val leafDarkG = 0.620f; val leafDarkB = 0.196f
        val leafMidR = 0.310f; val leafMidG = 0.745f; val leafMidB = 0.247f
        val leafTopR = 0.424f; val leafTopG = 0.851f; val leafTopB = 0.333f

        // Tronco dentro de AABB (0.70 x 0.70)
        b.addBox(cx - 0.30f, cx + 0.30f, 0f, canopyHeight + 0.4f, cz - 0.30f, cz + 0.30f, trunkR, trunkG, trunkB)
        // Copa estilizada multicapa elevada sobre la altura de disparo
        b.addBox(cx - 1.45f, cx + 1.45f, canopyHeight - 0.15f, canopyHeight + 1.15f, cz - 1.45f, cz + 1.45f, leafDarkR, leafDarkG, leafDarkB)
        b.addBox(cx - 1.15f, cx + 1.15f, canopyHeight + 0.95f, canopyHeight + 2.05f, cz - 1.15f, cz + 1.15f, leafMidR, leafMidG, leafMidB)
        b.addBox(cx - 0.68f, cx + 0.68f, canopyHeight + 1.90f, canopyHeight + 2.65f, cz - 0.68f, cz + 0.68f, leafTopR, leafTopG, leafTopB)
    }

    private fun buildPerimeterWallAndFence(b: VertexBuilder, hx: Float, hz: Float, ph: Float) {
        val wallR = 0.565f; val wallG = 0.592f; val wallB = 0.624f
        val capR = 0.667f; val capG = 0.694f; val capB = 0.725f
        val postR = 0.282f; val postG = 0.314f; val postB = 0.353f
        val railR = 0.365f; val railG = 0.400f; val railB = 0.443f

        val baseH = 1.32f
        val capH = 1.44f
        val thick = 0.24f

        // Murete bajo perimetral de hormigón
        b.addBox(-hx, hx, 0f, baseH, -hz, -hz + thick, wallR, wallG, wallB)
        b.addBox(-hx, hx, baseH, capH, -hz, -hz + thick + 0.04f, capR, capG, capB)
        b.addBox(-hx, hx, 0f, baseH, hz - thick, hz, wallR, wallG, wallB)
        b.addBox(-hx, hx, baseH, capH, hz - thick - 0.04f, hz, capR, capG, capB)
        b.addBox(-hx, -hx + thick, 0f, baseH, -hz, hz, wallR, wallG, wallB)
        b.addBox(-hx, -hx + thick + 0.04f, baseH, capH, -hz, hz, capR, capG, capB)
        b.addBox(hx - thick, hx, 0f, baseH, -hz, hz, wallR, wallG, wallB)
        b.addBox(hx - thick - 0.04f, hx, baseH, capH, -hz, hz, capR, capG, capB)

        // Postes y barrotes horizontales de la cerca perimetral (dejan ver el cielo brillante)
        b.addBox(-hx, hx, 2.55f, 2.68f, -hz + 0.06f, -hz + 0.16f, railR, railG, railB)
        b.addBox(-hx, hx, ph - 0.16f, ph, -hz + 0.05f, -hz + 0.18f, railR, railG, railB)
        b.addBox(-hx, hx, 2.55f, 2.68f, hz - 0.16f, hz - 0.06f, railR, railG, railB)
        b.addBox(-hx, hx, ph - 0.16f, ph, hz - 0.18f, hz - 0.05f, railR, railG, railB)

        b.addBox(-hx + 0.06f, -hx + 0.16f, 2.55f, 2.68f, -hz, hz, railR, railG, railB)
        b.addBox(-hx + 0.05f, -hx + 0.18f, ph - 0.16f, ph, -hz, hz, railR, railG, railB)
        b.addBox(hx - 0.16f, hx - 0.06f, 2.55f, 2.68f, -hz, hz, railR, railG, railB)
        b.addBox(hx - 0.18f, hx - 0.05f, ph - 0.16f, ph, -hz, hz, railR, railG, railB)

        var x = -hx + 2.0f
        while (x <= hx - 1.5f) {
            b.addBox(x - 0.07f, x + 0.07f, capH, ph, -hz + 0.04f, -hz + 0.18f, postR, postG, postB)
            b.addBox(x - 0.07f, x + 0.07f, capH, ph, hz - 0.18f, hz - 0.04f, postR, postG, postB)
            x += 4.0f
        }
        var z = -hz + 2.0f
        while (z <= hz - 1.5f) {
            b.addBox(-hx + 0.04f, -hx + 0.18f, capH, ph, z - 0.07f, z + 0.07f, postR, postG, postB)
            b.addBox(hx - 0.18f, hx - 0.04f, capH, ph, z - 0.07f, z + 0.07f, postR, postG, postB)
            z += 4.0f
        }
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

        fun addSlopedBeamXHalf(
            cx: Float,
            halfWidth: Float,
            zStart: Float, yStartBot: Float, yStartTop: Float,
            zEnd: Float, yEndBot: Float, yEndTop: Float,
            r: Float, g: Float, b: Float
        ) {
            val minX = cx - halfWidth
            val maxX = cx + halfWidth
            emitQuadWithComputedNormal(maxX, yStartTop, zStart, maxX, yStartBot, zStart, minX, yStartBot, zStart, minX, yStartTop, zStart, r, g, b)
            emitQuadWithComputedNormal(minX, yEndTop, zEnd, minX, yEndBot, zEnd, maxX, yEndBot, zEnd, maxX, yEndTop, zEnd, r, g, b)
            emitQuadWithComputedNormal(maxX, yEndTop, zEnd, maxX, yEndBot, zEnd, maxX, yStartBot, zStart, maxX, yStartTop, zStart, r, g, b)
            emitQuadWithComputedNormal(minX, yStartTop, zStart, minX, yStartBot, zStart, minX, yEndBot, zEnd, minX, yEndTop, zEnd, r, g, b)
            emitQuadWithComputedNormal(maxX, yEndTop, zEnd, maxX, yStartTop, zStart, minX, yStartTop, zStart, minX, yEndTop, zEnd, r, g, b)
            emitQuadWithComputedNormal(maxX, yStartBot, zStart, maxX, yEndBot, zEnd, minX, yEndBot, zEnd, minX, yStartBot, zStart, r, g, b)
        }

        fun addSlopedBeamZHalf(
            cz: Float,
            halfDepth: Float,
            xStart: Float, yStartBot: Float, yStartTop: Float,
            xEnd: Float, yEndBot: Float, yEndTop: Float,
            r: Float, g: Float, b: Float
        ) {
            val minZ = cz - halfDepth
            val maxZ = cz + halfDepth
            // -X
            emitQuadWithComputedNormal(xStart, yStartTop, minZ, xStart, yStartBot, minZ, xStart, yStartBot, maxZ, xStart, yStartTop, maxZ, r, g, b)
            // +X
            emitQuadWithComputedNormal(xEnd, yEndTop, maxZ, xEnd, yEndBot, maxZ, xEnd, yEndBot, minZ, xEnd, yEndTop, minZ, r, g, b)
            // +Z
            emitQuadWithComputedNormal(xStart, yStartTop, maxZ, xStart, yStartBot, maxZ, xEnd, yEndBot, maxZ, xEnd, yEndTop, maxZ, r, g, b)
            // -Z
            emitQuadWithComputedNormal(xEnd, yEndTop, minZ, xEnd, yEndBot, minZ, xStart, yStartBot, minZ, xStart, yStartTop, minZ, r, g, b)
            // +Y
            emitQuadWithComputedNormal(xEnd, yEndTop, maxZ, xEnd, yEndTop, minZ, xStart, yStartTop, minZ, xStart, yStartTop, maxZ, r, g, b)
            // -Y
            emitQuadWithComputedNormal(xEnd, yEndBot, minZ, xEnd, yEndBot, maxZ, xStart, yStartBot, maxZ, xStart, yStartBot, minZ, r, g, b)
        }

        fun addCylinderY(
            cx: Float, cz: Float, radius: Float,
            minY: Float, maxY: Float, segments: Int,
            r: Float, g: Float, b: Float
        ) {
            val twoPi = 6.28318530718
            for (s in 0 until segments) {
                val a0 = (s.toDouble() / segments.toDouble()) * twoPi
                val a1 = ((s + 1).toDouble() / segments.toDouble()) * twoPi
                val x0 = cx + cos(a0).toFloat() * radius
                val z0 = cz + sin(a0).toFloat() * radius
                val x1 = cx + cos(a1).toFloat() * radius
                val z1 = cz + sin(a1).toFloat() * radius
                emitQuadWithComputedNormal(x1, maxY, z1, x1, minY, z1, x0, minY, z0, x0, maxY, z0, r, g, b)
                emitTriWithComputedNormal(cx, maxY, cz, x1, maxY, z1, x0, maxY, z0, r, g, b)
                emitTriWithComputedNormal(cx, minY, cz, x0, minY, z0, x1, minY, z1, r, g, b)
            }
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
