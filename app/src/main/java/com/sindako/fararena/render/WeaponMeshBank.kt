package com.sindako.fararena.render

import android.opengl.GLES20
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Banco estático de geometrías modulares de armas en VBOs OpenGL ES 2.0 (`GL_STATIC_DRAW`).
 *
 * Formato por vértice (`FLOATS_PER_VERTEX = 9`, `STRIDE_BYTES = 36`):
 * `[px, py, pz, nx, ny, nz, r, g, b]`
 *
 * - Todos los buffers se construyen una sola vez en inicialización y se suben en `onSurfaceCreated`.
 * - Cero asignaciones de `FloatArray`, `ByteBuffer` u objetos dentro de `onDrawFrame`.
 */
class WeaponMeshBank {

    private class MeshEntry(
        val id: String,
        val buffer: FloatBuffer,
        val vertexCount: Int
    ) {
        var vboId: Int = 0
    }

    private val mp5kEntry: MeshEntry
    private val defaultBoxEntry: MeshEntry
    private val muzzleFlashEntry: MeshEntry

    // Buffer de IDs preasignado para crear/liberar sin allocs repetidas
    private val vboIdsScratch: IntArray = IntArray(3)

    init {
        val builder = VertexBuilder(16384)

        buildMp5kGeometry(builder)
        mp5kEntry = builder.toMeshEntry(WeaponVisualRegistry.MESH_MP5K)

        builder.reset()
        buildDefaultBoxGeometry(builder)
        defaultBoxEntry = builder.toMeshEntry(WeaponVisualRegistry.MESH_DEFAULT_BOX)

        builder.reset()
        buildMuzzleFlashGeometry(builder)
        muzzleFlashEntry = builder.toMeshEntry(MESH_MUZZLE_FLASH)
    }

    fun uploadToGpu() {
        release()
        GLES20.glGenBuffers(3, vboIdsScratch, 0)
        mp5kEntry.vboId = vboIdsScratch[0]
        defaultBoxEntry.vboId = vboIdsScratch[1]
        muzzleFlashEntry.vboId = vboIdsScratch[2]

        uploadStaticVbo(mp5kEntry.vboId, mp5kEntry.buffer)
        uploadStaticVbo(defaultBoxEntry.vboId, defaultBoxEntry.buffer)
        uploadStaticVbo(muzzleFlashEntry.vboId, muzzleFlashEntry.buffer)
    }

    fun release() {
        if (mp5kEntry.vboId != 0 || defaultBoxEntry.vboId != 0 || muzzleFlashEntry.vboId != 0) {
            vboIdsScratch[0] = mp5kEntry.vboId
            vboIdsScratch[1] = defaultBoxEntry.vboId
            vboIdsScratch[2] = muzzleFlashEntry.vboId
            GLES20.glDeleteBuffers(3, vboIdsScratch, 0)
            mp5kEntry.vboId = 0
            defaultBoxEntry.vboId = 0
            muzzleFlashEntry.vboId = 0
        }
    }

    fun bindAndDraw(
        meshId: String,
        posHandle: Int,
        normalHandle: Int,
        colorHandle: Int
    ) {
        val entry = when (meshId) {
            WeaponVisualRegistry.MESH_MP5K -> mp5kEntry
            MESH_MUZZLE_FLASH -> muzzleFlashEntry
            else -> defaultBoxEntry
        }
        if (entry.vboId == 0 || entry.vertexCount <= 0) return

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, entry.vboId)
        GLES20.glVertexAttribPointer(posHandle, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, 0)
        GLES20.glVertexAttribPointer(normalHandle, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, NORMAL_OFFSET_BYTES)
        GLES20.glVertexAttribPointer(colorHandle, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, COLOR_OFFSET_BYTES)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, entry.vertexCount)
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

    private fun buildDefaultBoxGeometry(b: VertexBuilder) {
        // Color blanco (1, 1, 1) para multiplicarse por el uTint del arma equipada
        b.addBox(-0.045f, 0.045f, -0.03f, 0.075f, -0.46f, 0.14f, 1f, 1f, 1f)
        b.addBox(-0.032f, 0.032f, -0.17f, -0.02f, -0.18f, -0.04f, 0.90f, 0.90f, 0.92f)
    }

    private fun buildMuzzleFlashGeometry(b: VertexBuilder) {
        // Pequeño destello modular en estrella para la punta del supresor
        b.addBox(-0.020f, 0.020f, -0.008f, 0.008f, -0.040f, 0.0f, 1.0f, 0.84f, 0.42f)
        b.addBox(-0.008f, 0.008f, -0.020f, 0.020f, -0.040f, 0.0f, 1.0f, 0.84f, 0.42f)
    }

    private fun buildMp5kGeometry(b: VertexBuilder) {
        // Paleta exacta de referencia MP5K
        // #1A1B1E (receptor compacto)
        val recR = 0.102f
        val recG = 0.106f
        val recB = 0.118f
        // #26282E (riel superior, cuello, bisagra y refuerzos)
        val trimR = 0.149f
        val trimG = 0.157f
        val trimB = 0.180f
        // #2E3138 (crestas de riel Picatinny y nervios)
        val railR = 0.180f
        val railG = 0.192f
        val railB = 0.220f
        // #7A7F87 (ventana de expulsión plateada/gris metálico)
        val ejR = 0.478f
        val ejG = 0.498f
        val ejB = 0.529f
        // Marca roja sutil del selector de tiro
        val selRedR = 0.784f
        val selRedG = 0.165f
        val selRedB = 0.196f
        // #141518 (supresor cilíndrico y empuñadura de pistola negro mate)
        val matteR = 0.078f
        val matteG = 0.082f
        val matteB = 0.094f
        // #1F2126 (cargador curvo 9 mm negro grafito)
        val magR = 0.122f
        val magG = 0.129f
        val magB = 0.149f
        // #17181B (culata triangular y empuñadura frontal vertical)
        val stockR = 0.090f
        val stockG = 0.094f
        val stockB = 0.106f
        // #121316 (cantonera y boca interna oscura)
        val darkR = 0.071f
        val darkG = 0.075f
        val darkB = 0.086f
        // #D8E2F0 (punto de mira frontal limpio para ADS)
        val sightDotR = 0.847f
        val sightDotG = 0.886f
        val sightDotB = 0.941f

        // 1. RECEPTOR Y CUERPO COMPACTO (#1A1B1E / #26282E)
        // Cajón de mecanismos superior principal
        b.addBox(-0.030f, 0.030f, 0.018f, 0.088f, -0.215f, 0.095f, recR, recG, recB)
        // Lomo cilíndrico superior del receptor
        b.addBox(-0.023f, 0.023f, 0.084f, 0.094f, -0.212f, 0.092f, trimR, trimG, trimB)
        // Carcasa inferior del disparador
        b.addBox(-0.025f, 0.025f, -0.016f, 0.020f, -0.095f, 0.082f, recR, recG, recB)

        // Riel / nervio superior continuo + 6 dientes tácticos
        b.addBox(-0.017f, 0.017f, 0.093f, 0.101f, -0.196f, 0.044f, trimR, trimG, trimB)
        var rz = -0.186f
        for (i in 0 until 6) {
            b.addBox(-0.018f, 0.018f, 0.101f, 0.106f, rz, rz + 0.018f, railR, railG, railB)
            rz += 0.036f
        }

        // Ventana de expulsión plateada/gris metálico (#7A7F87) en lado derecho (+X)
        b.addBox(0.0285f, 0.0318f, 0.044f, 0.074f, -0.118f, -0.042f, trimR, trimG, trimB)
        b.addBox(0.0305f, 0.0338f, 0.048f, 0.070f, -0.112f, -0.048f, ejR, ejG, ejB)
        // Nervio superior de guía de cerrojo
        b.addBox(-0.032f, -0.029f, 0.056f, 0.068f, -0.195f, 0.020f, trimR, trimG, trimB)

        // Selector de tiro ambidiestro con marca roja sutil
        b.addBox(-0.0295f, -0.0245f, -0.002f, 0.015f, 0.016f, 0.040f, trimR, trimG, trimB)
        b.addBox(0.0245f, 0.0295f, -0.002f, 0.015f, 0.016f, 0.040f, trimR, trimG, trimB)
        b.addBox(-0.0315f, -0.0285f, 0.004f, 0.011f, 0.020f, 0.032f, selRedR, selRedG, selRedB)
        b.addBox(0.0285f, 0.0315f, 0.004f, 0.011f, 0.020f, 0.032f, selRedR, selRedG, selRedB)

        // Tubo de carga superior delantero (8 caras) + palanca de carga a la izquierda (-X)
        b.addCylinderZ(0f, 0.074f, 0.014f, -0.268f, -0.195f, 8, trimR, trimG, trimB)
        b.addBox(-0.046f, -0.012f, 0.069f, 0.080f, -0.244f, -0.228f, trimR, trimG, trimB)
        b.addBox(-0.054f, -0.043f, 0.067f, 0.083f, -0.248f, -0.224f, matteR, matteG, matteB)

        // 2. GUARDAMANOS COMPACTO, CAÑÓN Y SUPRESOR CILÍNDRICO (#141518)
        b.addBox(-0.027f, 0.027f, 0.002f, 0.062f, -0.278f, -0.212f, recR, recG, recB)
        // Bloque delantero del cañón
        b.addBox(-0.021f, 0.021f, 0.022f, 0.062f, -0.298f, -0.276f, trimR, trimG, trimB)
        // Anillo de sujeción del supresor (#26282E)
        b.addCylinderZ(0f, 0.044f, 0.026f, -0.322f, -0.296f, 12, trimR, trimG, trimB)
        b.addCylinderZ(0f, 0.044f, 0.029f, -0.314f, -0.304f, 12, railR, railG, railB)
        // Supresor cilíndrico negro mate (#141518) alineado al eje del cañón (12 caras)
        b.addCylinderZ(0f, 0.044f, 0.0245f, -0.515f, -0.322f, 12, matteR, matteG, matteB)
        // Tapa biselada frontal + boca interna del supresor (muzzleOffset = 0, 0.044, -0.522)
        b.addCylinderZ(0f, 0.044f, 0.021f, -0.522f, -0.515f, 12, stockR, stockG, stockB)
        b.addCylinderZ(0f, 0.044f, 0.011f, -0.523f, -0.520f, 10, darkR, darkG, darkB)

        // 3. EMPUÑADURA FRONTAL VERTICAL (anclaje mano izquierda en FPS: 0, -0.072, -0.246)
        b.addBox(-0.022f, 0.022f, -0.012f, 0.004f, -0.268f, -0.224f, trimR, trimG, trimB)
        // Cilindro estriado perpendicular
        b.addCylinderY(0f, -0.246f, 0.0185f, -0.118f, -0.010f, 8, stockR, stockG, stockB)
        // 4 anillos estriados antideslizantes
        var gy = -0.032f
        for (i in 0 until 4) {
            b.addCylinderY(0f, -0.246f, 0.0205f, gy - 0.007f, gy + 0.003f, 8, magR, magG, magB)
            gy -= 0.022f
        }
        // Tope inferior de la empuñadura frontal
        b.addCylinderY(0f, -0.246f, 0.022f, -0.127f, -0.117f, 8, matteR, matteG, matteB)

        // 4. EMPUÑADURA DE PISTOLA INCLINADA HACIA ATRÁS Y GUARDAMONTE
        // Empuñadura inclinada atrás (+Z) en negro mate (#141518)
        b.addTiltedBlockZ(
            halfWidth = 0.0185f,
            yTop = -0.014f,
            yBot = -0.132f,
            zTopFront = 0.018f,
            zTopBack = 0.068f,
            zBotFront = 0.056f,
            zBotBack = 0.106f,
            r = matteR, g = matteG, b = matteB
        )
        // Base de empuñadura de pistola
        b.addBox(-0.020f, 0.020f, -0.140f, -0.132f, 0.056f, 0.109f, stockR, stockG, stockB)

        // Guardamonte (arco de disparador) + gatillo
        b.addBox(-0.009f, 0.009f, -0.058f, -0.049f, -0.032f, 0.024f, recR, recG, recB)
        b.addBox(-0.009f, 0.009f, -0.054f, -0.016f, -0.034f, -0.024f, recR, recG, recB)
        b.addTiltedBlockZ(
            halfWidth = 0.0035f,
            yTop = -0.018f,
            yBot = -0.044f,
            zTopFront = -0.008f,
            zTopBack = 0.002f,
            zBotFront = -0.001f,
            zBotBack = 0.008f,
            r = railR, g = railG, b = railB
        )

        // 5. CARGADOR CURVO 9MM INCLINADO HACIA ADELANTE (#1F2126 negro grafito)
        // Pozo de cargador
        b.addBox(-0.019f, 0.019f, -0.032f, 0.004f, -0.090f, -0.042f, recR, recG, recB)
        // Segmento 1 (superior recto-inclinado)
        b.addTiltedBlockZ(
            halfWidth = 0.0135f,
            yTop = -0.028f,
            yBot = -0.090f,
            zTopFront = -0.084f,
            zTopBack = -0.048f,
            zBotFront = -0.096f,
            zBotBack = -0.060f,
            r = magR, g = magG, b = magB
        )
        // Segmento 2 (curvatura media)
        b.addTiltedBlockZ(
            halfWidth = 0.0135f,
            yTop = -0.089f,
            yBot = -0.154f,
            zTopFront = -0.096f,
            zTopBack = -0.060f,
            zBotFront = -0.118f,
            zBotBack = -0.082f,
            r = magR, g = magG, b = magB
        )
        // Segmento 3 (curvatura inferior)
        b.addTiltedBlockZ(
            halfWidth = 0.013f,
            yTop = -0.153f,
            yBot = -0.214f,
            zTopFront = -0.118f,
            zTopBack = -0.082f,
            zBotFront = -0.148f,
            zBotBack = -0.112f,
            r = magR, g = magG, b = magB
        )
        // Placa base del cargador
        b.addTiltedBlockZ(
            halfWidth = 0.015f,
            yTop = -0.213f,
            yBot = -0.223f,
            zTopFront = -0.150f,
            zTopBack = -0.110f,
            zBotFront = -0.154f,
            zBotBack = -0.114f,
            r = darkR, g = darkG, b = darkB
        )

        // 6. CULATA TRIANGULAR (#17181B) CON MARCO HUECO/BISELADO Y BISAGRA TRASERA
        // Tapa trasera del receptor + bisagra
        b.addBox(-0.028f, 0.028f, 0.018f, 0.086f, 0.095f, 0.124f, trimR, trimG, trimB)
        b.addBox(0.024f, 0.035f, 0.028f, 0.076f, 0.100f, 0.122f, matteR, matteG, matteB)
        // Brazo corto trasero unido a bisagra
        b.addBox(-0.016f, 0.016f, 0.042f, 0.074f, 0.122f, 0.154f, stockR, stockG, stockB)
        // Marco superior horizontal de la culata triangular
        b.addBox(-0.0125f, 0.0125f, 0.056f, 0.076f, 0.152f, 0.365f, stockR, stockG, stockB)
        // Brazo diagonal inferior que forma el triángulo hueco biselado
        b.addSlopedBeamZ(
            halfWidth = 0.012f,
            zStart = 0.150f,
            yStartBot = 0.034f,
            yStartTop = 0.054f,
            zEnd = 0.365f,
            yEndBot = -0.056f,
            yEndTop = -0.034f,
            r = stockR, g = stockG, b = stockB
        )
        // Refuerzo vertical trasero + cantonera de goma
        b.addBox(-0.014f, 0.014f, -0.058f, 0.078f, 0.354f, 0.376f, stockR, stockG, stockB)
        b.addBox(-0.017f, 0.017f, -0.064f, 0.082f, 0.376f, 0.394f, darkR, darkG, darkB)

        // 7. MIRAS COMPACTAS ALINEADAS PARA LECTURA LIMPIA EN ADS (SIGHT_Y = 0.124f)
        // Alza / tambor trasero compacto en z = 0.064
        b.addBox(-0.016f, 0.016f, 0.094f, 0.114f, 0.048f, 0.080f, trimR, trimG, trimB)
        // Orejetas laterales del alza trasera dejando canal visual abierto en X=0, Y=0.124
        b.addBox(-0.017f, -0.0065f, 0.114f, 0.134f, 0.051f, 0.077f, matteR, matteG, matteB)
        b.addBox(0.0065f, 0.017f, 0.114f, 0.134f, 0.051f, 0.077f, matteR, matteG, matteB)

        // Punto delantero compacto encapuchado en z = -0.252
        b.addBox(-0.011f, 0.011f, 0.086f, 0.112f, -0.264f, -0.240f, trimR, trimG, trimB)
        // Paredes laterales del anillo protector delantero
        b.addBox(-0.0145f, -0.0085f, 0.112f, 0.134f, -0.261f, -0.243f, matteR, matteG, matteB)
        b.addBox(0.0085f, 0.0145f, 0.112f, 0.134f, -0.261f, -0.243f, matteR, matteG, matteB)
        b.addBox(-0.013f, 0.013f, 0.132f, 0.137f, -0.261f, -0.243f, trimR, trimG, trimB)
        // Poste del punto delantero + punto luminoso limpio en Y = 0.124
        b.addBox(-0.0024f, 0.0024f, 0.112f, 0.122f, -0.256f, -0.248f, matteR, matteG, matteB)
        b.addBox(-0.0026f, 0.0026f, 0.122f, 0.126f, -0.256f, -0.248f, sightDotR, sightDotG, sightDotB)
    }

    private class VertexBuilder(initialCapacityFloats: Int) {
        private var data: FloatArray = FloatArray(initialCapacityFloats)
        private var size: Int = 0

        fun reset() {
            size = 0
        }

        fun toMeshEntry(id: String): MeshEntry {
            val bb = ByteBuffer.allocateDirect(size * BYTES_PER_FLOAT)
            bb.order(ByteOrder.nativeOrder())
            val fb = bb.asFloatBuffer()
            fb.put(data, 0, size)
            fb.position(0)
            return MeshEntry(id, fb, size / FLOATS_PER_VERTEX)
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

        private fun emitTriWithComputedNormal(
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

        private fun emitQuad(
            ax: Float, ay: Float, az: Float,
            bx: Float, by: Float, bz: Float,
            cx: Float, cy: Float, cz: Float,
            dx: Float, dy: Float, dz: Float,
            r: Float, g: Float, b: Float
        ) {
            emitTriWithComputedNormal(ax, ay, az, bx, by, bz, cx, cy, cz, r, g, b)
            emitTriWithComputedNormal(ax, ay, az, cx, cy, cz, dx, dy, dz, r, g, b)
        }

        fun addBox(
            minX: Float, maxX: Float,
            minY: Float, maxY: Float,
            minZ: Float, maxZ: Float,
            r: Float, g: Float, b: Float
        ) {
            // -Z front
            emitQuad(maxX, maxY, minZ, maxX, minY, minZ, minX, minY, minZ, minX, maxY, minZ, r, g, b)
            // +Z back
            emitQuad(minX, maxY, maxZ, minX, minY, maxZ, maxX, minY, maxZ, maxX, maxY, maxZ, r, g, b)
            // +X right
            emitQuad(maxX, maxY, maxZ, maxX, minY, maxZ, maxX, minY, minZ, maxX, maxY, minZ, r, g, b)
            // -X left
            emitQuad(minX, maxY, minZ, minX, minY, minZ, minX, minY, maxZ, minX, maxY, maxZ, r, g, b)
            // +Y top
            emitQuad(maxX, maxY, maxZ, maxX, maxY, minZ, minX, maxY, minZ, minX, maxY, maxZ, r, g, b)
            // -Y bottom
            emitQuad(maxX, minY, minZ, maxX, minY, maxZ, minX, minY, maxZ, minX, minY, minZ, r, g, b)
        }

        fun addTiltedBlockZ(
            halfWidth: Float,
            yTop: Float, yBot: Float,
            zTopFront: Float, zTopBack: Float,
            zBotFront: Float, zBotBack: Float,
            r: Float, g: Float, b: Float
        ) {
            val minX = -halfWidth
            val maxX = halfWidth
            // Front (-Z tilted)
            emitQuad(maxX, yTop, zTopFront, maxX, yBot, zBotFront, minX, yBot, zBotFront, minX, yTop, zTopFront, r, g, b)
            // Back (+Z tilted)
            emitQuad(minX, yTop, zTopBack, minX, yBot, zBotBack, maxX, yBot, zBotBack, maxX, yTop, zTopBack, r, g, b)
            // Right (+X)
            emitQuad(maxX, yTop, zTopBack, maxX, yBot, zBotBack, maxX, yBot, zBotFront, maxX, yTop, zTopFront, r, g, b)
            // Left (-X)
            emitQuad(minX, yTop, zTopFront, minX, yBot, zBotFront, minX, yBot, zBotBack, minX, yTop, zTopBack, r, g, b)
            // Top (+Y)
            emitQuad(maxX, yTop, zTopBack, maxX, yTop, zTopFront, minX, yTop, zTopFront, minX, yTop, zTopBack, r, g, b)
            // Bottom (-Y)
            emitQuad(maxX, yBot, zBotFront, maxX, yBot, zBotBack, minX, yBot, zBotBack, minX, yBot, zBotFront, r, g, b)
        }

        fun addSlopedBeamZ(
            halfWidth: Float,
            zStart: Float, yStartBot: Float, yStartTop: Float,
            zEnd: Float, yEndBot: Float, yEndTop: Float,
            r: Float, g: Float, b: Float
        ) {
            val minX = -halfWidth
            val maxX = halfWidth
            // Start (-Z end)
            emitQuad(maxX, yStartTop, zStart, maxX, yStartBot, zStart, minX, yStartBot, zStart, minX, yStartTop, zStart, r, g, b)
            // End (+Z end)
            emitQuad(minX, yEndTop, zEnd, minX, yEndBot, zEnd, maxX, yEndBot, zEnd, maxX, yEndTop, zEnd, r, g, b)
            // Right (+X)
            emitQuad(maxX, yEndTop, zEnd, maxX, yEndBot, zEnd, maxX, yStartBot, zStart, maxX, yStartTop, zStart, r, g, b)
            // Left (-X)
            emitQuad(minX, yStartTop, zStart, minX, yStartBot, zStart, minX, yEndBot, zEnd, minX, yEndTop, zEnd, r, g, b)
            // Top (+Y sloped)
            emitQuad(maxX, yEndTop, zEnd, maxX, yStartTop, zStart, minX, yStartTop, zStart, minX, yEndTop, zEnd, r, g, b)
            // Bottom (-Y sloped)
            emitQuad(maxX, yStartBot, zStart, maxX, yEndBot, zEnd, minX, yEndBot, zEnd, minX, yStartBot, zStart, r, g, b)
        }

        fun addCylinderZ(
            cx: Float, cy: Float, radius: Float,
            minZ: Float, maxZ: Float, segments: Int,
            r: Float, g: Float, b: Float
        ) {
            val twoPi = 6.28318530718
            for (s in 0 until segments) {
                val a0 = (s.toDouble() / segments.toDouble()) * twoPi
                val a1 = ((s + 1).toDouble() / segments.toDouble()) * twoPi
                val x0 = cx + cos(a0).toFloat() * radius
                val y0 = cy + sin(a0).toFloat() * radius
                val x1 = cx + cos(a1).toFloat() * radius
                val y1 = cy + sin(a1).toFloat() * radius
                // Side wall (CCW outward)
                emitQuad(x0, y0, maxZ, x0, y0, minZ, x1, y1, minZ, x1, y1, maxZ, r, g, b)
                // Front cap (-Z outward)
                emitTriWithComputedNormal(cx, cy, minZ, x1, y1, minZ, x0, y0, minZ, r, g, b)
                // Back cap (+Z outward)
                emitTriWithComputedNormal(cx, cy, maxZ, x0, y0, maxZ, x1, y1, maxZ, r, g, b)
            }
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
                // Side wall (CCW outward: from a0 to a1 in XZ plane goes clockwise around +Y, so swap for outward!)
                emitQuad(x1, maxY, z1, x1, minY, z1, x0, minY, z0, x0, maxY, z0, r, g, b)
                // Top cap (+Y outward)
                emitTriWithComputedNormal(cx, maxY, cz, x1, maxY, z1, x0, maxY, z0, r, g, b)
                // Bottom cap (-Y outward)
                emitTriWithComputedNormal(cx, minY, cz, x0, minY, z0, x1, minY, z1, r, g, b)
            }
        }
    }

    companion object {
        const val BYTES_PER_FLOAT: Int = 4
        const val FLOATS_PER_VERTEX: Int = 9
        const val STRIDE_BYTES: Int = FLOATS_PER_VERTEX * BYTES_PER_FLOAT
        const val NORMAL_OFFSET_BYTES: Int = 3 * BYTES_PER_FLOAT
        const val COLOR_OFFSET_BYTES: Int = 6 * BYTES_PER_FLOAT

        const val MESH_MUZZLE_FLASH: String = "muzzle_flash"
    }
}
