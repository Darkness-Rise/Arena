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
    private val m1887Entry: MeshEntry
    private val benelliEntry: MeshEntry
    private val m16Entry: MeshEntry
    private val berettaEntry: MeshEntry
    private val defaultBoxEntry: MeshEntry
    private val muzzleFlashEntry: MeshEntry

    // Buffer de IDs preasignado para crear/liberar sin allocs repetidas
    private val vboIdsScratch: IntArray = IntArray(7)

    init {
        val builder = VertexBuilder(16384)

        buildMp5kGeometry(builder)
        mp5kEntry = builder.toMeshEntry(WeaponVisualRegistry.MESH_MP5K)

        builder.reset()
        buildM1887Geometry(builder)
        m1887Entry = builder.toMeshEntry(WeaponVisualRegistry.MESH_M1887)

        builder.reset()
        buildBenelliGeometry(builder)
        benelliEntry = builder.toMeshEntry(WeaponVisualRegistry.MESH_BENELLI)

        builder.reset()
        buildM16Geometry(builder)
        m16Entry = builder.toMeshEntry(WeaponVisualRegistry.MESH_M16)

        builder.reset()
        buildBerettaGeometry(builder)
        berettaEntry = builder.toMeshEntry(WeaponVisualRegistry.MESH_BERETTA)

        builder.reset()
        buildDefaultBoxGeometry(builder)
        defaultBoxEntry = builder.toMeshEntry(WeaponVisualRegistry.MESH_DEFAULT_BOX)

        builder.reset()
        buildMuzzleFlashGeometry(builder)
        muzzleFlashEntry = builder.toMeshEntry(MESH_MUZZLE_FLASH)
    }

    fun uploadToGpu() {
        release()
        GLES20.glGenBuffers(7, vboIdsScratch, 0)
        mp5kEntry.vboId = vboIdsScratch[0]
        m1887Entry.vboId = vboIdsScratch[1]
        benelliEntry.vboId = vboIdsScratch[2]
        m16Entry.vboId = vboIdsScratch[3]
        berettaEntry.vboId = vboIdsScratch[4]
        defaultBoxEntry.vboId = vboIdsScratch[5]
        muzzleFlashEntry.vboId = vboIdsScratch[6]

        uploadStaticVbo(mp5kEntry.vboId, mp5kEntry.buffer)
        uploadStaticVbo(m1887Entry.vboId, m1887Entry.buffer)
        uploadStaticVbo(benelliEntry.vboId, benelliEntry.buffer)
        uploadStaticVbo(m16Entry.vboId, m16Entry.buffer)
        uploadStaticVbo(berettaEntry.vboId, berettaEntry.buffer)
        uploadStaticVbo(defaultBoxEntry.vboId, defaultBoxEntry.buffer)
        uploadStaticVbo(muzzleFlashEntry.vboId, muzzleFlashEntry.buffer)
    }

    fun release() {
        if (mp5kEntry.vboId != 0 || m1887Entry.vboId != 0 || benelliEntry.vboId != 0 ||
            m16Entry.vboId != 0 || berettaEntry.vboId != 0 || defaultBoxEntry.vboId != 0 || muzzleFlashEntry.vboId != 0
        ) {
            vboIdsScratch[0] = mp5kEntry.vboId
            vboIdsScratch[1] = m1887Entry.vboId
            vboIdsScratch[2] = benelliEntry.vboId
            vboIdsScratch[3] = m16Entry.vboId
            vboIdsScratch[4] = berettaEntry.vboId
            vboIdsScratch[5] = defaultBoxEntry.vboId
            vboIdsScratch[6] = muzzleFlashEntry.vboId
            GLES20.glDeleteBuffers(7, vboIdsScratch, 0)
            mp5kEntry.vboId = 0
            m1887Entry.vboId = 0
            benelliEntry.vboId = 0
            m16Entry.vboId = 0
            berettaEntry.vboId = 0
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
            WeaponVisualRegistry.MESH_M1887 -> m1887Entry
            WeaponVisualRegistry.MESH_BENELLI -> benelliEntry
            WeaponVisualRegistry.MESH_M16 -> m16Entry
            WeaponVisualRegistry.MESH_BERETTA -> berettaEntry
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

    private fun buildM1887Geometry(b: VertexBuilder) {
        // Paleta exacta de referencia Escopeta M1887
        // #2E2B28 (receptor metálico pavonado oscuro)
        val recR = 0.180f
        val recG = 0.169f
        val recB = 0.157f
        // #3B3734 (desgaste metálico, biseles del cajón, cerrojo y palanca)
        val wornR = 0.231f
        val wornG = 0.216f
        val wornB = 0.204f
        // #5E5954 (tornillos, remaches y pasadores metálicos visibles)
        val rivetR = 0.369f
        val rivetG = 0.349f
        val rivetB = 0.329f
        // #1E1F22 (cañón calibre 12 y tubo cargador paralelo)
        val barrelR = 0.118f
        val barrelG = 0.122f
        val barrelB = 0.133f
        // #101113 (boca interna del cañón y hendiduras oscuras)
        val boreR = 0.063f
        val boreG = 0.067f
        val boreB = 0.075f
        // #8C6D4F (guardamanos de madera cálida)
        val foreR = 0.549f
        val foreG = 0.427f
        val foreB = 0.310f
        // #6E533B (bordes redondeados / vetas oscuras del guardamanos)
        val foreDarkR = 0.431f
        val foreDarkG = 0.325f
        val foreDarkB = 0.231f
        // #6B4E37 (culata recortada de madera oscura)
        val stockR = 0.420f
        val stockG = 0.306f
        val stockB = 0.216f
        // #4A3525 (cantos sombreados y remate de la culata recortada)
        val stockDarkR = 0.290f
        val stockDarkG = 0.208f
        val stockDarkB = 0.145f
        // #C8B692 (punto de mira frontal limpio sobre el cañón)
        val beadR = 0.784f
        val beadG = 0.714f
        val beadB = 0.573f

        // 1. RECEPTOR METÁLICO PLANO Y ANCHO (#2E2B28 / #3B3734)
        // Cajón de mecanismos ancho y plano
        b.addBox(-0.031f, 0.031f, 0.002f, 0.074f, -0.115f, 0.076f, recR, recG, recB)
        // Bisel superior del receptor con ligero desgaste metálico
        b.addBox(-0.025f, 0.025f, 0.074f, 0.083f, -0.112f, 0.072f, wornR, wornG, wornB)
        // Cerrojo superior abatible / bloque de cierre central
        b.addBox(-0.015f, 0.015f, 0.080f, 0.087f, -0.090f, 0.045f, rivetR, rivetG, rivetB)
        // Placa de refuerzo inferior y ranura de alimentación
        b.addBox(-0.024f, 0.024f, -0.005f, 0.004f, -0.106f, 0.068f, wornR, wornG, wornB)
        b.addBox(-0.014f, 0.014f, -0.007f, -0.002f, -0.078f, -0.018f, boreR, boreG, boreB)
        // Collar frontal de unión receptor -> cañón y tubo
        b.addBox(-0.027f, 0.027f, 0.006f, 0.076f, -0.124f, -0.112f, wornR, wornG, wornB)

        // Tornillos / remaches laterales visibles en ambos lados del receptor
        val rivetY1 = 0.056f
        val rivetY2 = 0.024f
        // Par delantero, medio y pivote de palanca en -X y +X
        b.addBox(-0.0332f, -0.0305f, rivetY1 - 0.005f, rivetY1 + 0.005f, -0.084f, -0.074f, rivetR, rivetG, rivetB)
        b.addBox(0.0305f, 0.0332f, rivetY1 - 0.005f, rivetY1 + 0.005f, -0.084f, -0.074f, rivetR, rivetG, rivetB)
        b.addBox(-0.0332f, -0.0305f, rivetY2 - 0.0055f, rivetY2 + 0.0055f, -0.042f, -0.031f, rivetR, rivetG, rivetB)
        b.addBox(0.0305f, 0.0332f, rivetY2 - 0.0055f, rivetY2 + 0.0055f, -0.042f, -0.031f, rivetR, rivetG, rivetB)
        b.addBox(-0.0335f, -0.0305f, 0.014f, 0.027f, 0.004f, 0.017f, rivetR, rivetG, rivetB)
        b.addBox(0.0305f, 0.0335f, 0.014f, 0.027f, 0.004f, 0.017f, rivetR, rivetG, rivetB)
        b.addBox(-0.0332f, -0.0305f, 0.046f, 0.056f, 0.036f, 0.046f, wornR, wornG, wornB)
        b.addBox(0.0305f, 0.0332f, 0.046f, 0.056f, 0.036f, 0.046f, wornR, wornG, wornB)

        // 2. CAÑÓN CALIBRE 12 Y TUBO CARGADOR PARALELO (#1E1F22)
        // Cañón largo y grueso calibre 12 (12 caras) con boca limpia sin bocacha compleja
        b.addCylinderZ(0f, 0.064f, 0.0168f, -0.566f, -0.114f, 12, barrelR, barrelG, barrelB)
        // Boca limpia (bisel sutil + ánima oscura en muzzleOffset = 0, 0.064, -0.568)
        b.addCylinderZ(0f, 0.064f, 0.0155f, -0.568f, -0.565f, 12, recR, recG, recB)
        b.addCylinderZ(0f, 0.064f, 0.0112f, -0.569f, -0.566f, 10, boreR, boreG, boreB)

        // Tubo cargador inferior paralelo (10 caras) + tapón delantero + abrazadera
        b.addCylinderZ(0f, 0.026f, 0.0135f, -0.514f, -0.114f, 10, barrelR, barrelG, barrelB)
        b.addCylinderZ(0f, 0.026f, 0.0148f, -0.524f, -0.512f, 10, recR, recG, recB)
        // Abrazadera metálica que une cañón y tubo cargador cerca de la punta
        b.addBox(-0.018f, 0.018f, 0.012f, 0.078f, -0.468f, -0.448f, recR, recG, recB)
        b.addBox(-0.020f, 0.020f, 0.038f, 0.046f, -0.465f, -0.451f, rivetR, rivetG, rivetB)

        // 3. GUARDAMANOS DE MADERA CÁLIDA (#8C6D4F / #6E533B) SOBRE EL TUBO INFERIOR
        // Bloque principal alargado de madera cálida (gripOffset = 0, -0.014, -0.240)
        b.addBox(-0.0225f, 0.0225f, -0.002f, 0.044f, -0.362f, -0.118f, foreR, foreG, foreB)
        // Bordes redondeados superior/inferior y laterales (#6E533B)
        b.addBox(-0.0165f, 0.0165f, -0.009f, -0.002f, -0.354f, -0.124f, foreDarkR, foreDarkG, foreDarkB)
        b.addBox(-0.0255f, 0.0255f, 0.006f, 0.036f, -0.352f, -0.126f, foreDarkR, foreDarkG, foreDarkB)
        b.addBox(-0.0185f, 0.0185f, 0.042f, 0.048f, -0.356f, -0.122f, foreDarkR, foreDarkG, foreDarkB)
        // Remate biselado frontal y trasero de madera
        b.addBox(-0.0195f, 0.0195f, 0.003f, 0.040f, -0.372f, -0.362f, foreDarkR, foreDarkG, foreDarkB)
        // Pequeño pasador / tornillo lateral visible en el guardamanos
        b.addBox(-0.0270f, -0.0245f, 0.017f, 0.025f, -0.268f, -0.260f, rivetR, rivetG, rivetB)
        b.addBox(0.0245f, 0.0270f, 0.017f, 0.025f, -0.268f, -0.260f, rivetR, rivetG, rivetB)

        // 4. PALANCA DE ACCIÓN (LEVER LOOP) AMPLIA Y DISPARADOR
        // Base de pivote bajo el cajón de mecanismos
        b.addBox(-0.010f, 0.010f, -0.034f, 0.004f, -0.002f, 0.022f, recR, recG, recB)
        // Gatillo dentro del aro
        b.addTiltedBlockZ(
            halfWidth = 0.0035f,
            yTop = 0.002f,
            yBot = -0.034f,
            zTopFront = 0.024f,
            zTopBack = 0.034f,
            zBotFront = 0.031f,
            zBotBack = 0.040f,
            r = barrelR, g = barrelG, b = barrelB
        )
        // Brazo frontal de la palanca descendiendo hacia el aro amplio
        b.addSlopedBeamZ(
            halfWidth = 0.0075f,
            zStart = 0.010f,
            yStartBot = -0.042f,
            yStartTop = -0.026f,
            zEnd = 0.068f,
            yEndBot = -0.104f,
            yEndTop = -0.089f,
            r = wornR, g = wornG, b = wornB
        )
        // Tramo inferior amplio del lever loop
        b.addSlopedBeamZ(
            halfWidth = 0.0075f,
            zStart = 0.068f,
            yStartBot = -0.104f,
            yStartTop = -0.089f,
            zEnd = 0.146f,
            yEndBot = -0.090f,
            yEndTop = -0.075f,
            r = recR, g = recG, b = recB
        )
        // Cierre trasero del aro subiendo hacia la garganta de la culata
        b.addSlopedBeamZ(
            halfWidth = 0.0075f,
            zStart = 0.130f,
            yStartBot = -0.014f,
            yStartTop = -0.002f,
            zEnd = 0.146f,
            yEndBot = -0.090f,
            yEndTop = -0.075f,
            r = wornR, g = wornG, b = wornB
        )
        // Espiga superior de cierre de la palanca bajo el cuello de la culata
        b.addBox(-0.0085f, 0.0085f, -0.016f, -0.001f, 0.064f, 0.138f, recR, recG, recB)

        // 5. CULATA RECORTADA DE MADERA OSCURA (#6B4E37 / #4A3525)
        // Espiga metálica superior del receptor sobre la garganta
        b.addBox(-0.013f, 0.013f, 0.048f, 0.066f, 0.074f, 0.118f, recR, recG, recB)
        // Garganta de transición alineada al eje del receptor
        b.addSlopedBeamZ(
            halfWidth = 0.022f,
            zStart = 0.074f,
            yStartBot = -0.002f,
            yStartTop = 0.066f,
            zEnd = 0.156f,
            yEndBot = -0.044f,
            yEndTop = 0.036f,
            r = stockR, g = stockG, b = stockB
        )
        // Cuerpo principal recortado de la culata (silueta corta Mare's Leg)
        b.addSlopedBeamZ(
            halfWidth = 0.0235f,
            zStart = 0.154f,
            yStartBot = -0.044f,
            yStartTop = 0.036f,
            zEnd = 0.256f,
            yEndBot = -0.084f,
            yEndTop = 0.018f,
            r = stockR, g = stockG, b = stockB
        )
        // Biseles superior e inferior de madera oscura (#4A3525)
        b.addSlopedBeamZ(
            halfWidth = 0.0175f,
            zStart = 0.082f,
            yStartBot = 0.056f,
            yStartTop = 0.069f,
            zEnd = 0.254f,
            yEndBot = 0.014f,
            yEndTop = 0.026f,
            r = stockDarkR, g = stockDarkG, b = stockDarkB
        )
        b.addSlopedBeamZ(
            halfWidth = 0.0175f,
            zStart = 0.082f,
            yStartBot = -0.008f,
            yStartTop = 0.002f,
            zEnd = 0.254f,
            yEndBot = -0.091f,
            yEndTop = -0.080f,
            r = stockDarkR, g = stockDarkG, b = stockDarkB
        )
        // Remate recortado oscuro en la cara posterior de la culata
        b.addSlopedBeamZ(
            halfWidth = 0.0215f,
            zStart = 0.254f,
            yStartBot = -0.088f,
            yStartTop = 0.022f,
            zEnd = 0.264f,
            yEndBot = -0.091f,
            yEndTop = 0.019f,
            r = stockDarkR, g = stockDarkG, b = stockDarkB
        )

        // 6. MIRAS COMPACTAS ALINEADAS SOBRE RECEPTOR Y CAÑÓN (SIGHT_Y = 0.090f)
        // Muesca trasera discreta sobre el lomo del receptor (z = 0.054)
        b.addBox(-0.014f, -0.0055f, 0.082f, 0.094f, 0.048f, 0.062f, recR, recG, recB)
        b.addBox(0.0055f, 0.014f, 0.082f, 0.094f, 0.048f, 0.062f, recR, recG, recB)
        // Punto de mira frontal limpio sobre la boca del cañón (z = -0.548)
        b.addBox(-0.004f, 0.004f, 0.079f, 0.087f, -0.556f, -0.540f, wornR, wornG, wornB)
        b.addBox(-0.0026f, 0.0026f, 0.087f, 0.092f, -0.552f, -0.544f, beadR, beadG, beadB)
    }

    private fun buildBenelliGeometry(b: VertexBuilder) {
        // Paleta exacta de referencia Escopeta Benelli táctica
        // #1A1B1E (receptor táctico largo negro mate)
        val recR = 0.102f
        val recG = 0.106f
        val recB = 0.118f
        // #25272C (riel Picatinny, abrazadera, biseles y detalles metálicos)
        val trimR = 0.145f
        val trimG = 0.153f
        val trimB = 0.173f
        // #2F3239 (dientes del riel Picatinny y gatillo)
        val railR = 0.184f
        val railG = 0.196f
        val railB = 0.224f
        // #6A7078 (ventana de expulsión metálica)
        val ejR = 0.416f
        val ejG = 0.439f
        val ejB = 0.471f
        // #141518 (cañón recto, tubo cargador, empuñadura de pistola negro mate)
        val matteR = 0.078f
        val matteG = 0.082f
        val matteB = 0.094f
        // #0C0D0F (ánima oscura del cañón y cantonera trasera)
        val darkR = 0.047f
        val darkG = 0.051f
        val darkB = 0.059f
        // #1B1D21 (guardamanos sintético acanalado negro grafito oscuro)
        val foreR = 0.106f
        val foreG = 0.114f
        val foreB = 0.129f
        // #17181B (culata telescópica y estructura trasera)
        val stockR = 0.090f
        val stockG = 0.094f
        val stockB = 0.106f
        // #1F2126 (carrillera elevada inclinada y anillos del tubo frontal)
        val cheekR = 0.122f
        val cheekG = 0.129f
        val cheekB = 0.149f
        // #D8E2F0 (punto luminoso de mira delantera para ADS)
        val sightDotR = 0.847f
        val sightDotG = 0.886f
        val sightDotB = 0.941f

        // 1. RECEPTOR TÁCTICO LARGO (#1A1B1E / #25272C) CON RIEL PICATINNY
        // Cajón de mecanismos largo en negro mate
        b.addBox(-0.028f, 0.028f, 0.002f, 0.076f, -0.155f, 0.092f, recR, recG, recB)
        // Lomo superior biselado del receptor
        b.addBox(-0.022f, 0.022f, 0.074f, 0.083f, -0.152f, 0.090f, trimR, trimG, trimB)
        // Placa inferior del cajón
        b.addBox(-0.022f, 0.022f, -0.005f, 0.004f, -0.142f, 0.084f, matteR, matteG, matteB)

        // Riel Picatinny segmentado en la parte superior
        b.addBox(-0.015f, 0.015f, 0.082f, 0.088f, -0.146f, 0.044f, trimR, trimG, trimB)
        var pz = -0.140f
        for (i in 0 until 7) {
            b.addBox(-0.0165f, 0.0165f, 0.088f, 0.093f, pz, pz + 0.014f, railR, railG, railB)
            pz += 0.026f
        }

        // Ventana de expulsión en lado derecho (+X) + maneta de carga lateral
        b.addBox(0.0265f, 0.0298f, 0.036f, 0.068f, -0.112f, -0.028f, trimR, trimG, trimB)
        b.addBox(0.0285f, 0.0315f, 0.040f, 0.064f, -0.106f, -0.034f, ejR, ejG, ejB)
        // Maneta de carga lateral derecha (+X)
        b.addBox(0.029f, 0.048f, 0.045f, 0.056f, -0.056f, -0.042f, trimR, trimG, trimB)
        b.addCylinderZ(0.047f, 0.0505f, 0.0075f, -0.059f, -0.039f, 8, matteR, matteG, matteB)
        // Pasadores de armado del receptor
        b.addBox(-0.030f, -0.027f, 0.018f, 0.026f, -0.020f, -0.012f, railR, railG, railB)
        b.addBox(0.027f, 0.030f, 0.018f, 0.026f, -0.020f, -0.012f, railR, railG, railB)
        b.addBox(-0.030f, -0.027f, 0.018f, 0.026f, 0.032f, 0.040f, railR, railG, railB)
        b.addBox(0.027f, 0.030f, 0.018f, 0.026f, 0.032f, 0.040f, railR, railG, railB)

        // 2. CAÑÓN LARGO CALIBRE 12 Y TUBO CARGADOR PARALELO (#141518)
        // Cañón superior largo y recto (12 caras)
        b.addCylinderZ(0f, 0.062f, 0.0155f, -0.594f, -0.152f, 12, matteR, matteG, matteB)
        // Boca limpia + ánima oscura en muzzleOffset = (0, 0.062, -0.596)
        b.addCylinderZ(0f, 0.062f, 0.0165f, -0.596f, -0.590f, 12, trimR, trimG, trimB)
        b.addCylinderZ(0f, 0.062f, 0.0108f, -0.597f, -0.594f, 10, darkR, darkG, darkB)

        // Tubo cargador inferior paralelo (#141518)
        b.addCylinderZ(0f, 0.024f, 0.0132f, -0.542f, -0.152f, 10, matteR, matteG, matteB)
        // Tapón delantero del tubo cargador
        b.addCylinderZ(0f, 0.024f, 0.0148f, -0.550f, -0.538f, 10, trimR, trimG, trimB)
        // Tramo frontal expuesto del tubo con anillos/ranuras de textura
        var tz = -0.530f
        for (i in 0 until 6) {
            b.addCylinderZ(0f, 0.024f, 0.0145f, tz, tz + 0.012f, 10, cheekR, cheekG, cheekB)
            tz += 0.024f
        }
        // Abrazadera delantera que sujeta cañón y tubo cargador
        b.addBox(-0.0185f, 0.0185f, 0.010f, 0.078f, -0.495f, -0.472f, trimR, trimG, trimB)
        b.addBox(-0.021f, 0.021f, 0.036f, 0.046f, -0.491f, -0.476f, railR, railG, railB)

        // 3. GUARDAMANOS SINTÉTICO ACANALADO EN NEGRO GRAFITO OSCURO
        // Bloque alargado que cubre la mitad trasera del tubo bajo el cañón (gripOffset = 0, -0.014, -0.260)
        b.addBox(-0.0235f, 0.0235f, -0.002f, 0.045f, -0.376f, -0.154f, foreR, foreG, foreB)
        b.addBox(-0.0185f, 0.0185f, -0.008f, -0.002f, -0.370f, -0.160f, matteR, matteG, matteB)
        b.addBox(-0.0205f, 0.0205f, 0.044f, 0.051f, -0.372f, -0.158f, trimR, trimG, trimB)
        // 6 acanaladuras / costillas antideslizantes a lo largo del guardamanos
        var fz = -0.358f
        for (i in 0 until 6) {
            b.addBox(-0.026f, 0.026f, 0.004f, 0.035f, fz, fz + 0.016f, cheekR, cheekG, cheekB)
            fz += 0.032f
        }

        // 4. EMPUÑADURA DE PISTOLA ESTRIADA Y GUARDAMONTE COMPACTO
        // Empuñadura inclinada hacia atrás en polímero negro mate
        b.addTiltedBlockZ(
            halfWidth = 0.018f,
            yTop = -0.004f,
            yBot = -0.124f,
            zTopFront = 0.022f,
            zTopBack = 0.072f,
            zBotFront = 0.064f,
            zBotBack = 0.112f,
            r = matteR, g = matteG, b = matteB
        )
        // Paneles laterales estriados + base de empuñadura
        b.addTiltedBlockZ(
            halfWidth = 0.0205f,
            yTop = -0.024f,
            yBot = -0.106f,
            zTopFront = 0.034f,
            zTopBack = 0.074f,
            zBotFront = 0.064f,
            zBotBack = 0.102f,
            r = foreR, g = foreG, b = foreB
        )
        b.addBox(-0.020f, 0.020f, -0.132f, -0.124f, 0.064f, 0.114f, stockR, stockG, stockB)

        // Guardamonte compacto + disparador
        b.addBox(-0.0085f, 0.0085f, -0.048f, -0.040f, -0.024f, 0.026f, recR, recG, recB)
        b.addBox(-0.0085f, 0.0085f, -0.046f, -0.004f, -0.026f, -0.016f, recR, recG, recB)
        b.addTiltedBlockZ(
            halfWidth = 0.0035f,
            yTop = -0.006f,
            yBot = -0.034f,
            zTopFront = -0.002f,
            zTopBack = 0.008f,
            zBotFront = 0.004f,
            zBotBack = 0.013f,
            r = railR, g = railG, b = railB
        )

        // 5. CULATA TELESCÓPICA (#17181B) CON CARRILLERA ELEVADA Y CANTONERA VERTICAL RECTA
        // Anillo adaptador trasero del receptor
        b.addBox(-0.023f, 0.023f, 0.008f, 0.068f, 0.090f, 0.116f, trimR, trimG, trimB)
        // Tubo trasero recto telescópico
        b.addCylinderZ(0f, 0.040f, 0.0155f, 0.108f, 0.365f, 10, stockR, stockG, stockB)
        // Carrillera elevada inclinada sobre el tubo trasero
        b.addSlopedBeamZ(
            halfWidth = 0.0185f,
            zStart = 0.150f,
            yStartBot = 0.042f,
            yStartTop = 0.068f,
            zEnd = 0.340f,
            yEndBot = 0.054f,
            yEndTop = 0.082f,
            r = cheekR, g = cheekG, b = cheekB
        )
        // Tirante inferior telescópico + pestillo de ajuste
        b.addSlopedBeamZ(
            halfWidth = 0.012f,
            zStart = 0.175f,
            yStartBot = 0.018f,
            yStartTop = 0.032f,
            zEnd = 0.365f,
            yEndBot = -0.048f,
            yEndTop = 0.028f,
            r = stockR, g = stockG, b = stockB
        )
        b.addBox(-0.015f, 0.015f, 0.002f, 0.024f, 0.210f, 0.258f, trimR, trimG, trimB)
        // Cuerpo trasero sólido antes de la cantonera
        b.addBox(-0.0155f, 0.0155f, -0.052f, 0.082f, 0.336f, 0.366f, stockR, stockG, stockB)
        // Cantonera vertical recta
        b.addBox(-0.0175f, 0.0175f, -0.056f, 0.084f, 0.366f, 0.388f, darkR, darkG, darkB)

        // 6. MIRAS GHOST RING TRASERA Y PUNTO DELANTERO PROTEGIDO (SIGHT_Y = 0.114f)
        // Alza trasera ghost ring justo detrás del riel superior (z = 0.052..0.080)
        b.addBox(-0.018f, 0.018f, 0.082f, 0.098f, 0.052f, 0.080f, trimR, trimG, trimB)
        // Orejetas protectoras laterales
        b.addBox(-0.019f, -0.012f, 0.098f, 0.128f, 0.055f, 0.077f, matteR, matteG, matteB)
        b.addBox(0.012f, 0.019f, 0.098f, 0.128f, 0.055f, 0.077f, matteR, matteG, matteB)
        // Aro ghost ring con ventana amplia abierta centrada en X=0, Y=0.114
        b.addBox(-0.012f, -0.0075f, 0.102f, 0.124f, 0.060f, 0.072f, railR, railG, railB)
        b.addBox(0.0075f, 0.012f, 0.102f, 0.124f, 0.060f, 0.072f, railR, railG, railB)
        b.addBox(-0.010f, 0.010f, 0.122f, 0.127f, 0.060f, 0.072f, railR, railG, railB)

        // Mira delantera protegida en la punta del cañón (z = -0.578..-0.556)
        b.addBox(-0.0105f, 0.0105f, 0.075f, 0.098f, -0.578f, -0.556f, trimR, trimG, trimB)
        // Alas protectoras laterales de la mira delantera
        b.addBox(-0.0135f, -0.008f, 0.098f, 0.125f, -0.575f, -0.559f, matteR, matteG, matteB)
        b.addBox(0.008f, 0.0135f, 0.098f, 0.125f, -0.575f, -0.559f, matteR, matteG, matteB)
        // Poste fino + punto luminoso limpio alineado a Y = 0.114
        b.addBox(-0.0022f, 0.0022f, 0.098f, 0.112f, -0.571f, -0.563f, matteR, matteG, matteB)
        b.addBox(-0.0025f, 0.0025f, 0.112f, 0.116f, -0.571f, -0.563f, sightDotR, sightDotG, sightDotB)
    }

    private fun buildM16Geometry(b: VertexBuilder) {
        // Paleta exacta de referencia Fusil M16
        // #3A3D42 (receptor metálico gris oscuro)
        val recR = 0.227f
        val recG = 0.239f
        val recB = 0.259f
        // #2C2F34 (biseles, anillos, asistencia de cerrojo y detalle del asa)
        val trimR = 0.173f
        val trimG = 0.184f
        val trimB = 0.204f
        // #565B63 (cargador recto corto 20 tiros en gris metálico y ventana de expulsión)
        val magR = 0.337f
        val magG = 0.357f
        val magB = 0.388f
        // #44484F (refuerzos del cargador y pestillos)
        val magRibR = 0.267f
        val magRibG = 0.282f
        val magRibB = 0.310f
        // #17181B (guardamanos triangular negro mate)
        val foreR = 0.090f
        val foreG = 0.094f
        val foreB = 0.106f
        // #23252A (cañón largo y poste delantero)
        val barrelR = 0.137f
        val barrelG = 0.145f
        val barrelB = 0.165f
        // #1A1B1E (culata fija triangular sólida y bocacha ranurada)
        val stockR = 0.102f
        val stockG = 0.106f
        val stockB = 0.118f
        // #141518 (empuñadura de pistola inclinada y cantonera)
        val matteR = 0.078f
        val matteG = 0.082f
        val matteB = 0.094f
        // #0C0D0F (ranuras, ánima y huecos profundos)
        val darkR = 0.047f
        val darkG = 0.051f
        val darkB = 0.059f
        // #D8E2F0 (punto luminoso de mira delantera para lectura ADS)
        val sightDotR = 0.847f
        val sightDotG = 0.886f
        val sightDotB = 0.941f

        // 1. RECEPTOR METÁLICO GRIS OSCURO (#3A3D42) CON ASA DE TRANSPORTE INTEGRADA
        // Cajón de mecanismos superior e inferior rectos
        b.addBox(-0.025f, 0.025f, 0.002f, 0.078f, -0.114f, 0.088f, recR, recG, recB)
        // Lomo superior cilíndrico del upper receiver
        b.addBox(-0.019f, 0.019f, 0.076f, 0.086f, -0.112f, 0.086f, trimR, trimG, trimB)
        // Pozo del cargador (magwell)
        b.addBox(-0.022f, 0.022f, -0.024f, 0.014f, -0.104f, -0.030f, recR, recG, recB)
        b.addBox(-0.024f, 0.024f, -0.026f, -0.018f, -0.106f, -0.028f, trimR, trimG, trimB)

        // Ventana de expulsión y guardapolvo en lado derecho (+X), deflector y botón de asistencia
        b.addBox(0.0235f, 0.0275f, 0.042f, 0.070f, -0.082f, -0.006f, trimR, trimG, trimB)
        b.addBox(0.0255f, 0.0288f, 0.046f, 0.066f, -0.078f, -0.010f, magR, magG, magB)
        b.addBox(0.025f, 0.034f, 0.044f, 0.072f, 0.002f, 0.016f, trimR, trimG, trimB)
        b.addCylinderZ(0.029f, 0.048f, 0.0075f, 0.022f, 0.062f, 8, trimR, trimG, trimB)
        // Maneta de carga en T trasera
        b.addBox(-0.018f, 0.018f, 0.076f, 0.086f, 0.084f, 0.104f, trimR, trimG, trimB)

        // Asa de transporte integrada en la parte superior del receptor (SIGHT_Y = 0.132f)
        // Pilar frontal inclinado del asa
        b.addTiltedBlockZ(
            halfWidth = 0.012f,
            yTop = 0.122f,
            yBot = 0.084f,
            zTopFront = -0.094f,
            zTopBack = -0.074f,
            zBotFront = -0.110f,
            zBotBack = -0.084f,
            r = recR, g = recG, b = recB
        )
        // Pilar trasero del asa + bloque del alza trasera
        b.addBox(-0.015f, 0.015f, 0.084f, 0.122f, 0.048f, 0.082f, recR, recG, recB)
        // Puente horizontal superior del asa de transporte
        b.addBox(-0.012f, 0.012f, 0.116f, 0.129f, -0.094f, 0.066f, recR, recG, recB)
        b.addBox(-0.0135f, 0.0135f, 0.126f, 0.131f, -0.090f, 0.056f, trimR, trimG, trimB)
        // Alza trasera integrada (orejetas protectoras laterales dejando ventana ADS abierta en Y=0.132)
        b.addBox(-0.0165f, -0.0085f, 0.122f, 0.146f, 0.052f, 0.078f, trimR, trimG, trimB)
        b.addBox(0.0085f, 0.0165f, 0.122f, 0.146f, 0.052f, 0.078f, trimR, trimG, trimB)
        b.addBox(0.016f, 0.021f, 0.110f, 0.126f, 0.056f, 0.074f, barrelR, barrelG, barrelB)

        // 2. GUARDAMANOS TRIANGULAR (#17181B) MÁS ANCHO ATRÁS QUE ADELANTE + RANURAS SUPERIORES
        // Anillo delta metálico de unión receptor -> guardamanos
        b.addCylinderZ(0f, 0.058f, 0.029f, -0.124f, -0.112f, 10, trimR, trimG, trimB)
        // Bloque cónico triangular negro mate (más ancho/alto atrás, más fino adelante)
        b.addTaperedBoxZ(
            zBack = -0.122f, backHalfWidth = 0.029f, backMinY = 0.018f, backMaxY = 0.082f,
            zFront = -0.346f, frontHalfWidth = 0.019f, frontMinY = 0.032f, frontMaxY = 0.078f,
            r = foreR, g = foreG, b = foreB
        )
        // Lomo inferior biselado del guardamanos triangular
        b.addTaperedBoxZ(
            zBack = -0.124f, backHalfWidth = 0.018f, backMinY = 0.011f, backMaxY = 0.020f,
            zFront = -0.344f, frontHalfWidth = 0.012f, frontMinY = 0.026f, frontMaxY = 0.034f,
            r = matteR, g = matteG, b = matteB
        )
        // Ranuras superiores de refrigeración a lo largo del guardamanos
        var vz = -0.330f
        for (i in 0 until 7) {
            b.addBox(-0.013f, -0.004f, 0.077f, 0.083f, vz, vz + 0.014f, darkR, darkG, darkB)
            b.addBox(0.004f, 0.013f, 0.077f, 0.083f, vz, vz + 0.014f, darkR, darkG, darkB)
            vz += 0.029f
        }
        // Tapa metálica delantera del guardamanos
        b.addBox(-0.021f, 0.021f, 0.030f, 0.080f, -0.354f, -0.346f, trimR, trimG, trimB)

        // 3. CAÑÓN LARGO FINO, MIRA DELANTERA TRIANGULAR (POSTE A) Y BOCACHA RANURADA
        // Cañón fino largo (10 caras)
        b.addCylinderZ(0f, 0.062f, 0.0115f, -0.578f, -0.346f, 10, barrelR, barrelG, barrelB)
        // Bocacha ranurada (birdcage flash hider) en la punta (muzzleOffset = 0, 0.062, -0.618)
        b.addCylinderZ(0f, 0.062f, 0.0142f, -0.616f, -0.578f, 10, stockR, stockG, stockB)
        b.addCylinderZ(0f, 0.062f, 0.0154f, -0.586f, -0.578f, 10, trimR, trimG, trimB)
        b.addCylinderZ(0f, 0.062f, 0.0154f, -0.618f, -0.610f, 10, trimR, trimG, trimB)
        // Ranuras oscuras de la bocacha
        b.addBox(-0.0155f, 0.0155f, 0.059f, 0.065f, -0.606f, -0.590f, darkR, darkG, darkB)
        b.addCylinderZ(0f, 0.062f, 0.0085f, -0.619f, -0.616f, 8, darkR, darkG, darkB)

        // Mira delantera triangular fija (poste A) sobre el cañón (z = -0.478..-0.422)
        b.addBox(-0.012f, 0.012f, 0.046f, 0.078f, -0.476f, -0.424f, barrelR, barrelG, barrelB)
        // Pata trasera y delantera del triángulo A
        b.addTiltedBlockZ(
            halfWidth = 0.007f,
            yTop = 0.118f,
            yBot = 0.076f,
            zTopFront = -0.452f,
            zTopBack = -0.436f,
            zBotFront = -0.440f,
            zBotBack = -0.424f,
            r = barrelR, g = barrelG, b = barrelB
        )
        b.addTiltedBlockZ(
            halfWidth = 0.007f,
            yTop = 0.118f,
            yBot = 0.076f,
            zTopFront = -0.468f,
            zTopBack = -0.452f,
            zBotFront = -0.476f,
            zBotBack = -0.460f,
            r = barrelR, g = barrelG, b = barrelB
        )
        // Base superior del poste A + orejetas protectoras + poste fino central a Y = 0.132
        b.addBox(-0.009f, 0.009f, 0.112f, 0.120f, -0.466f, -0.438f, trimR, trimG, trimB)
        b.addBox(-0.012f, -0.007f, 0.120f, 0.143f, -0.462f, -0.442f, stockR, stockG, stockB)
        b.addBox(0.007f, 0.012f, 0.120f, 0.143f, -0.462f, -0.442f, stockR, stockG, stockB)
        b.addBox(-0.0022f, 0.0022f, 0.120f, 0.130f, -0.456f, -0.448f, matteR, matteG, matteB)
        b.addBox(-0.0024f, 0.0024f, 0.130f, 0.134f, -0.456f, -0.448f, sightDotR, sightDotG, sightDotB)

        // 4. CARGADOR RECTO CORTO DE 20 TIROS (#565B63) Y EMPUÑADURA DE PISTOLA NEGRA INCLINADA
        // Cargador recto corto de 20 tiros en gris metálico
        b.addTiltedBlockZ(
            halfWidth = 0.0145f,
            yTop = -0.022f,
            yBot = -0.154f,
            zTopFront = -0.100f,
            zTopBack = -0.036f,
            zBotFront = -0.108f,
            zBotBack = -0.044f,
            r = magR, g = magG, b = magB
        )
        // Nervios laterales y placa base del cargador de 20 tiros
        b.addTiltedBlockZ(
            halfWidth = 0.016f,
            yTop = -0.036f,
            yBot = -0.142f,
            zTopFront = -0.072f,
            zTopBack = -0.046f,
            zBotFront = -0.080f,
            zBotBack = -0.054f,
            r = magRibR, g = magRibG, b = magRibB
        )
        b.addTiltedBlockZ(
            halfWidth = 0.0165f,
            yTop = -0.153f,
            yBot = -0.162f,
            zTopFront = -0.110f,
            zTopBack = -0.042f,
            zBotFront = -0.112f,
            zBotBack = -0.044f,
            r = trimR, g = trimG, b = trimB
        )

        // Empuñadura de pistola negra inclinada (#141518) + guardamonte y gatillo
        b.addTiltedBlockZ(
            halfWidth = 0.017f,
            yTop = 0.002f,
            yBot = -0.118f,
            zTopFront = 0.018f,
            zTopBack = 0.066f,
            zBotFront = 0.056f,
            zBotBack = 0.104f,
            r = matteR, g = matteG, b = matteB
        )
        b.addBox(-0.0185f, 0.0185f, -0.125f, -0.118f, 0.056f, 0.106f, foreR, foreG, foreB)
        // Guardamonte recto clásico + disparador
        b.addBox(-0.0075f, 0.0075f, -0.044f, -0.036f, -0.032f, 0.022f, recR, recG, recB)
        b.addBox(-0.0075f, 0.0075f, -0.042f, 0.002f, -0.032f, -0.023f, recR, recG, recB)
        b.addTiltedBlockZ(
            halfWidth = 0.003f,
            yTop = -0.002f,
            yBot = -0.030f,
            zTopFront = -0.006f,
            zTopBack = 0.003f,
            zBotFront = 0.000f,
            zBotBack = 0.008f,
            r = magR, g = magG, b = magB
        )

        // 5. CULATA FIJA TRIANGULAR SÓLIDA NEGRA MATE (#1A1B1E) ALINEADA AL RECEPTOR
        // Cuello de unión receptor-culata
        b.addBox(-0.018f, 0.018f, 0.014f, 0.072f, 0.086f, 0.104f, trimR, trimG, trimB)
        // Cuerpo triangular sólido alineado en el eje superior (y = 0.072)
        b.addTaperedBoxZ(
            zBack = 0.368f, backHalfWidth = 0.0175f, backMinY = -0.074f, backMaxY = 0.072f,
            zFront = 0.102f, frontHalfWidth = 0.0175f, frontMinY = 0.010f, frontMaxY = 0.072f,
            r = stockR, g = stockG, b = stockB
        )
        // Lomo superior suavizado de la culata fija
        b.addBox(-0.013f, 0.013f, 0.070f, 0.077f, 0.104f, 0.366f, foreR, foreG, foreB)
        // Cantonera plana negra mate con ligera textura
        b.addBox(-0.0185f, 0.0185f, -0.078f, 0.077f, 0.368f, 0.386f, matteR, matteG, matteB)
        b.addBox(-0.008f, 0.008f, -0.086f, -0.070f, 0.320f, 0.352f, trimR, trimG, trimB)
    }

    private fun buildBerettaGeometry(b: VertexBuilder) {
        // Paleta exacta de referencia Beretta M9
        // #1A1B1E (corredera negra metálica abierta)
        val slideR = 0.102f
        val slideG = 0.106f
        val slideB = 0.118f
        // #26282E (cañón expuesto, seguro, martillo, base del cargador y nervios)
        val steelR = 0.149f
        val steelG = 0.157f
        val steelB = 0.180f
        // #353942 (brillo de lomo del cañón, gatillo y controles)
        val barrelHiR = 0.208f
        val barrelHiG = 0.224f
        val barrelHiB = 0.259f
        // #151619 (armazón negro mate, cola de castor, riel táctico inferior y guardamonte)
        val frameR = 0.082f
        val frameG = 0.086f
        val frameB = 0.098f
        // #121316 (empuñadura y cachas negras)
        val gripR = 0.071f
        val gripG = 0.075f
        val gripB = 0.086f
        // #1C1E23 (panel cuadriculado texturizado de las cachas)
        val checkR = 0.110f
        val checkG = 0.118f
        val checkB = 0.137f
        // #6E747E (tornillos metálicos de las cachas)
        val screwR = 0.431f
        val screwG = 0.455f
        val screwB = 0.494f
        // #C82A32 (punto rojo sutil de seguro/desamartillado)
        val redDotR = 0.784f
        val redDotG = 0.165f
        val redDotB = 0.196f
        // #0B0C0E (ánima oscura en la punta del cañón)
        val boreR = 0.043f
        val boreG = 0.047f
        val boreB = 0.055f
        // #E4ECF8 (puntos de referencia limpios de miras delantera/trasera)
        val sightDotR = 0.894f
        val sightDotG = 0.925f
        val sightDotB = 0.973f

        // 1. ARMAZÓN INFERIOR (#151619), BEAVERTAIL Y RIEL TÁCTICO CORTO
        // Cuerpo principal del armazón bajo la corredera
        b.addBox(-0.0195f, 0.0195f, 0.004f, 0.036f, -0.158f, 0.088f, frameR, frameG, frameB)
        // Guardapolvo frontal y riel táctico corto bajo el cañón (3 muescas Picatinny)
        b.addBox(-0.0175f, 0.0175f, -0.004f, 0.005f, -0.156f, -0.082f, steelR, steelG, steelB)
        var rz = -0.150f
        for (i in 0 until 3) {
            b.addBox(-0.0185f, 0.0185f, -0.009f, -0.004f, rz, rz + 0.012f, frameR, frameG, frameB)
            rz += 0.023f
        }
        // Cola de castor (beavertail) discreta atrás sobre la empuñadura
        b.addSlopedBeamZ(
            halfWidth = 0.0155f,
            zStart = 0.078f,
            yStartBot = 0.010f,
            yStartTop = 0.034f,
            zEnd = 0.116f,
            yEndBot = 0.018f,
            yEndTop = 0.031f,
            r = frameR, g = frameG, b = frameB
        )
        // Palanca de desmontaje lateral derecha/izquierda
        b.addBox(-0.022f, -0.019f, 0.014f, 0.024f, -0.068f, -0.044f, steelR, steelG, steelB)
        b.addBox(0.019f, 0.022f, 0.014f, 0.024f, -0.068f, -0.044f, steelR, steelG, steelB)

        // Guardamonte redondeado (arco frontal, base y unión trasera) + disparador curvo
        b.addBox(-0.0075f, 0.0075f, -0.044f, -0.035f, -0.040f, 0.016f, frameR, frameG, frameB)
        b.addTiltedBlockZ(
            halfWidth = 0.0075f,
            yTop = 0.006f,
            yBot = -0.038f,
            zTopFront = -0.044f,
            zTopBack = -0.034f,
            zBotFront = -0.042f,
            zBotBack = -0.032f,
            r = frameR, g = frameG, b = frameB
        )
        b.addTiltedBlockZ(
            halfWidth = 0.003f,
            yTop = 0.004f,
            yBot = -0.029f,
            zTopFront = -0.014f,
            zTopBack = -0.005f,
            zBotFront = -0.007f,
            zBotBack = 0.002f,
            r = barrelHiR, g = barrelHiG, b = barrelHiB
        )

        // 2. EMPUÑADURA Y CACHAS (#121316) CON PANELES TEXTURIZADOS, TORNILLOS Y BASE DE CARGADOR
        b.addTiltedBlockZ(
            halfWidth = 0.0165f,
            yTop = 0.014f,
            yBot = -0.132f,
            zTopFront = 0.012f,
            zTopBack = 0.080f,
            zBotFront = 0.052f,
            zBotBack = 0.118f,
            r = gripR, g = gripG, b = gripB
        )
        // Paneles laterales texturizados / cuadriculados de las cachas (-X y +X)
        b.addTiltedBlockZ(
            halfWidth = 0.0195f,
            yTop = -0.006f,
            yBot = -0.118f,
            zTopFront = 0.022f,
            zTopBack = 0.076f,
            zBotFront = 0.056f,
            zBotBack = 0.108f,
            r = checkR, g = checkG, b = checkB
        )
        // Dos tornillos metálicos pequeños visibles en cada cacha lateral
        b.addBox(-0.0205f, -0.0185f, -0.028f, -0.019f, 0.046f, 0.055f, screwR, screwG, screwB)
        b.addBox(0.0185f, 0.0205f, -0.028f, -0.019f, 0.046f, 0.055f, screwR, screwG, screwB)
        b.addBox(-0.0205f, -0.0185f, -0.104f, -0.095f, 0.078f, 0.087f, screwR, screwG, screwB)
        b.addBox(0.0185f, 0.0205f, -0.104f, -0.095f, 0.078f, 0.087f, screwR, screwG, screwB)

        // Base del cargador asomando ligeramente abajo
        b.addTiltedBlockZ(
            halfWidth = 0.0175f,
            yTop = -0.131f,
            yBot = -0.144f,
            zTopFront = 0.051f,
            zTopBack = 0.119f,
            zBotFront = 0.055f,
            zBotBack = 0.123f,
            r = steelR, g = steelG, b = steelB
        )

        // 3. CORREDERA ABIERTA Y CAÑÓN EXPUESTO (#1A1B1E / #26282E)
        // Puente trasero de la corredera
        b.addBox(-0.0205f, 0.0205f, 0.036f, 0.076f, 0.026f, 0.090f, slideR, slideG, slideB)
        // Bisel superior del puente trasero
        b.addBox(-0.0155f, 0.0155f, 0.074f, 0.080f, 0.028f, 0.088f, steelR, steelG, steelB)
        // Ranuras de agarre traseras (serrations) en ambos lados
        var sz = 0.034f
        for (i in 0 until 5) {
            b.addBox(-0.0220f, -0.0195f, 0.042f, 0.071f, sz, sz + 0.0045f, steelR, steelG, steelB)
            b.addBox(0.0195f, 0.0220f, 0.042f, 0.071f, sz, sz + 0.0045f, steelR, steelG, steelB)
            sz += 0.0095f
        }

        // Laterales bajos de la corredera en el tramo del rebaje superior abierto (z = -0.130..0.026)
        b.addBox(-0.020f, -0.013f, 0.036f, 0.062f, -0.130f, 0.026f, slideR, slideG, slideB)
        b.addBox(0.013f, 0.020f, 0.036f, 0.062f, -0.130f, 0.026f, slideR, slideG, slideB)

        // Puente delantero cerrado de la corredera (z = -0.164..-0.130)
        b.addBox(-0.0195f, 0.0195f, 0.036f, 0.075f, -0.164f, -0.130f, slideR, slideG, slideB)
        b.addBox(-0.015f, 0.015f, 0.073f, 0.079f, -0.162f, -0.130f, steelR, steelG, steelB)

        // Cañón cilíndrico expuesto en el rebaje superior y sobresaliendo ligeramente al frente
        // (muzzleOffset = 0, 0.056, -0.196)
        b.addCylinderZ(0f, 0.056f, 0.0134f, -0.194f, 0.026f, 12, steelR, steelG, steelB)
        // Lomo superior ligeramente más claro para lectura visual de corredera abierta
        b.addBox(-0.007f, 0.007f, 0.065f, 0.071f, -0.128f, 0.022f, barrelHiR, barrelHiG, barrelHiB)
        // Corona de la boca del cañón sobresaliente + ánima oscura
        b.addCylinderZ(0f, 0.056f, 0.0124f, -0.196f, -0.193f, 12, barrelHiR, barrelHiG, barrelHiB)
        b.addCylinderZ(0f, 0.056f, 0.0082f, -0.197f, -0.194f, 10, boreR, boreG, boreB)
        // Varilla guía inferior bajo la punta de la corredera
        b.addCylinderZ(0f, 0.026f, 0.0068f, -0.168f, -0.132f, 8, steelR, steelG, steelB)

        // 4. MARTILLO EXTERNO PEQUEÑO Y PALANCA DE SEGURO/DESAMARTILLADO LATERAL
        // Martillo externo atrás detrás de la corredera
        b.addTiltedBlockZ(
            halfWidth = 0.0045f,
            yTop = 0.062f,
            yBot = 0.032f,
            zTopFront = 0.094f,
            zTopBack = 0.112f,
            zBotFront = 0.088f,
            zBotBack = 0.102f,
            r = steelR, g = steelG, b = steelB
        )
        // Palanca de seguro/desamartillado lateral cerca del alza trasera (-X y +X)
        b.addBox(-0.0245f, -0.0195f, 0.058f, 0.070f, 0.056f, 0.084f, steelR, steelG, steelB)
        b.addBox(0.0195f, 0.0245f, 0.058f, 0.070f, 0.056f, 0.084f, steelR, steelG, steelB)
        b.addBox(-0.0252f, -0.0235f, 0.061f, 0.067f, 0.058f, 0.065f, redDotR, redDotG, redDotB)
        b.addBox(0.0235f, 0.0252f, 0.061f, 0.067f, 0.058f, 0.065f, redDotR, redDotG, redDotB)

        // 5. MIRAS COMPACTAS ALINEADAS PARA LECTURA LIMPIA EN ADS (SIGHT_Y = 0.087f)
        // Alza trasera compacta con canal visual abierto en X=0
        b.addBox(-0.014f, -0.0055f, 0.078f, 0.093f, 0.058f, 0.074f, slideR, slideG, slideB)
        b.addBox(0.0055f, 0.014f, 0.078f, 0.093f, 0.058f, 0.074f, slideR, slideG, slideB)
        b.addBox(-0.011f, -0.007f, 0.085f, 0.089f, 0.073f, 0.076f, sightDotR, sightDotG, sightDotB)
        b.addBox(0.007f, 0.011f, 0.085f, 0.089f, 0.073f, 0.076f, sightDotR, sightDotG, sightDotB)
        // Punto delantero fijo en la punta de la corredera alineado a Y = 0.087f
        b.addBox(-0.0028f, 0.0028f, 0.077f, 0.086f, -0.158f, -0.142f, slideR, slideG, slideB)
        b.addBox(-0.0026f, 0.0026f, 0.086f, 0.090f, -0.152f, -0.141f, sightDotR, sightDotG, sightDotB)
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

        fun addTaperedBoxZ(
            zBack: Float, backHalfWidth: Float, backMinY: Float, backMaxY: Float,
            zFront: Float, frontHalfWidth: Float, frontMinY: Float, frontMaxY: Float,
            r: Float, g: Float, b: Float
        ) {
            // Front (-Z end)
            emitQuad(
                frontHalfWidth, frontMaxY, zFront,
                frontHalfWidth, frontMinY, zFront,
                -frontHalfWidth, frontMinY, zFront,
                -frontHalfWidth, frontMaxY, zFront,
                r, g, b
            )
            // Back (+Z end)
            emitQuad(
                -backHalfWidth, backMaxY, zBack,
                -backHalfWidth, backMinY, zBack,
                backHalfWidth, backMinY, zBack,
                backHalfWidth, backMaxY, zBack,
                r, g, b
            )
            // Right (+X tapered)
            emitQuad(
                backHalfWidth, backMaxY, zBack,
                backHalfWidth, backMinY, zBack,
                frontHalfWidth, frontMinY, zFront,
                frontHalfWidth, frontMaxY, zFront,
                r, g, b
            )
            // Left (-X tapered)
            emitQuad(
                -frontHalfWidth, frontMaxY, zFront,
                -frontHalfWidth, frontMinY, zFront,
                -backHalfWidth, backMinY, zBack,
                -backHalfWidth, backMaxY, zBack,
                r, g, b
            )
            // Top (+Y tapered)
            emitQuad(
                backHalfWidth, backMaxY, zBack,
                frontHalfWidth, frontMaxY, zFront,
                -frontHalfWidth, frontMaxY, zFront,
                -backHalfWidth, backMaxY, zBack,
                r, g, b
            )
            // Bottom (-Y tapered)
            emitQuad(
                frontHalfWidth, frontMinY, zFront,
                backHalfWidth, backMinY, zBack,
                -backHalfWidth, backMinY, zBack,
                -frontHalfWidth, frontMinY, zFront,
                r, g, b
            )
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
