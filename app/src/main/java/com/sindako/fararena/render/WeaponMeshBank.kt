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
        val vertexCount: Int,
        val minX: Float = -0.1f,
        val maxX: Float = 0.1f,
        val minY: Float = -0.1f,
        val maxY: Float = 0.1f,
        val minZ: Float = -0.2f,
        val maxZ: Float = 0.2f
    ) {
        var vboId: Int = 0
    }

    private val mp5kEntry: MeshEntry
    private val m1887Entry: MeshEntry
    private val benelliEntry: MeshEntry
    private val m16Entry: MeshEntry
    private val berettaEntry: MeshEntry
    private val ak47Entry: MeshEntry
    private val karambitEntry: MeshEntry
    private val m24Entry: MeshEntry
    private val awpEntry: MeshEntry
    private val militaryKnifeEntry: MeshEntry
    private val uziEntry: MeshEntry
    private val crossbowEntry: MeshEntry
    private val arrowBoltEntry: MeshEntry
    private val aa12Entry: MeshEntry
    private val aa12DrumEntry: MeshEntry
    private val scorpionEvo3Entry: MeshEntry
    private val scorpionEvo3MagEntry: MeshEntry
    private val kar98kEntry: MeshEntry
    private val kar98kBoltEntry: MeshEntry
    private val cetmeAmeliEntry: MeshEntry
    private val cetmeAmeliBoxEntry: MeshEntry
    private val glock19Entry: MeshEntry
    private val glock19SlideEntry: MeshEntry
    private val glock19MagEntry: MeshEntry
    private val defaultBoxEntry: MeshEntry
    private val muzzleFlashEntry: MeshEntry
    private val armorPlateEntry: MeshEntry

    // Buffer de IDs preasignado para crear/liberar sin allocs repetidas
    private val vboIdsScratch: IntArray = IntArray(27)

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
        buildAk47Geometry(builder)
        ak47Entry = builder.toMeshEntry(WeaponVisualRegistry.MESH_AK47)

        builder.reset()
        buildKarambitGeometry(builder)
        karambitEntry = builder.toMeshEntry(WeaponVisualRegistry.MESH_KARAMBIT)

        builder.reset()
        buildM24Geometry(builder)
        m24Entry = builder.toMeshEntry(WeaponVisualRegistry.MESH_M24)

        builder.reset()
        buildAwpGeometry(builder)
        awpEntry = builder.toMeshEntry(WeaponVisualRegistry.MESH_AWP)

        builder.reset()
        buildMilitaryKnifeGeometry(builder)
        militaryKnifeEntry = builder.toMeshEntry(WeaponVisualRegistry.MESH_MILITARY_KNIFE)

        builder.reset()
        buildUziGeometry(builder)
        uziEntry = builder.toMeshEntry(WeaponVisualRegistry.MESH_UZI)

        builder.reset()
        buildCrossbowGeometry(builder)
        crossbowEntry = builder.toMeshEntry(WeaponVisualRegistry.MESH_CROSSBOW)

        builder.reset()
        buildArrowBoltGeometry(builder)
        arrowBoltEntry = builder.toMeshEntry(WeaponVisualRegistry.MESH_ARROW_BOLT)

        builder.reset()
        buildAa12Geometry(builder)
        aa12Entry = builder.toMeshEntry(WeaponVisualRegistry.MESH_AA12)

        builder.reset()
        buildAa12DrumGeometry(builder)
        aa12DrumEntry = builder.toMeshEntry(WeaponVisualRegistry.MESH_AA12_DRUM)

        builder.reset()
        buildScorpionEvo3Geometry(builder)
        scorpionEvo3Entry = builder.toMeshEntry(WeaponVisualRegistry.MESH_SCORPION_EVO3)

        builder.reset()
        buildScorpionEvo3MagGeometry(builder)
        scorpionEvo3MagEntry = builder.toMeshEntry(WeaponVisualRegistry.MESH_SCORPION_EVO3_MAG)

        builder.reset()
        buildKar98kGeometry(builder)
        kar98kEntry = builder.toMeshEntry(WeaponVisualRegistry.MESH_KAR98K)

        builder.reset()
        buildKar98kBoltGeometry(builder)
        kar98kBoltEntry = builder.toMeshEntry(WeaponVisualRegistry.MESH_KAR98K_BOLT)

        builder.reset()
        buildCetmeAmeliGeometry(builder)
        cetmeAmeliEntry = builder.toMeshEntry(WeaponVisualRegistry.MESH_CETME_AMELI)

        builder.reset()
        buildCetmeAmeliBoxGeometry(builder)
        cetmeAmeliBoxEntry = builder.toMeshEntry(WeaponVisualRegistry.MESH_CETME_AMELI_BOX)

        builder.reset()
        buildGlock19Geometry(builder)
        glock19Entry = builder.toMeshEntry(WeaponVisualRegistry.MESH_GLOCK19)

        builder.reset()
        buildGlock19SlideGeometry(builder)
        glock19SlideEntry = builder.toMeshEntry(WeaponVisualRegistry.MESH_GLOCK19_SLIDE)

        builder.reset()
        buildGlock19MagGeometry(builder)
        glock19MagEntry = builder.toMeshEntry(WeaponVisualRegistry.MESH_GLOCK19_MAG)

        builder.reset()
        buildDefaultBoxGeometry(builder)
        defaultBoxEntry = builder.toMeshEntry(WeaponVisualRegistry.MESH_DEFAULT_BOX)

        builder.reset()
        buildMuzzleFlashGeometry(builder)
        muzzleFlashEntry = builder.toMeshEntry(MESH_MUZZLE_FLASH)

        builder.reset()
        buildArmorPlateGeometry(builder)
        armorPlateEntry = builder.toMeshEntry(MESH_ARMOR_PLATE)
    }

    fun uploadToGpu() {
        release()
        GLES20.glGenBuffers(27, vboIdsScratch, 0)
        mp5kEntry.vboId = vboIdsScratch[0]
        m1887Entry.vboId = vboIdsScratch[1]
        benelliEntry.vboId = vboIdsScratch[2]
        m16Entry.vboId = vboIdsScratch[3]
        berettaEntry.vboId = vboIdsScratch[4]
        ak47Entry.vboId = vboIdsScratch[5]
        karambitEntry.vboId = vboIdsScratch[6]
        m24Entry.vboId = vboIdsScratch[7]
        awpEntry.vboId = vboIdsScratch[8]
        militaryKnifeEntry.vboId = vboIdsScratch[9]
        uziEntry.vboId = vboIdsScratch[10]
        crossbowEntry.vboId = vboIdsScratch[11]
        arrowBoltEntry.vboId = vboIdsScratch[12]
        aa12Entry.vboId = vboIdsScratch[13]
        aa12DrumEntry.vboId = vboIdsScratch[14]
        scorpionEvo3Entry.vboId = vboIdsScratch[15]
        scorpionEvo3MagEntry.vboId = vboIdsScratch[16]
        kar98kEntry.vboId = vboIdsScratch[17]
        kar98kBoltEntry.vboId = vboIdsScratch[18]
        cetmeAmeliEntry.vboId = vboIdsScratch[19]
        cetmeAmeliBoxEntry.vboId = vboIdsScratch[20]
        glock19Entry.vboId = vboIdsScratch[21]
        glock19SlideEntry.vboId = vboIdsScratch[22]
        glock19MagEntry.vboId = vboIdsScratch[23]
        defaultBoxEntry.vboId = vboIdsScratch[24]
        muzzleFlashEntry.vboId = vboIdsScratch[25]
        armorPlateEntry.vboId = vboIdsScratch[26]

        uploadStaticVbo(mp5kEntry.vboId, mp5kEntry.buffer)
        uploadStaticVbo(m1887Entry.vboId, m1887Entry.buffer)
        uploadStaticVbo(benelliEntry.vboId, benelliEntry.buffer)
        uploadStaticVbo(m16Entry.vboId, m16Entry.buffer)
        uploadStaticVbo(berettaEntry.vboId, berettaEntry.buffer)
        uploadStaticVbo(ak47Entry.vboId, ak47Entry.buffer)
        uploadStaticVbo(karambitEntry.vboId, karambitEntry.buffer)
        uploadStaticVbo(m24Entry.vboId, m24Entry.buffer)
        uploadStaticVbo(awpEntry.vboId, awpEntry.buffer)
        uploadStaticVbo(militaryKnifeEntry.vboId, militaryKnifeEntry.buffer)
        uploadStaticVbo(uziEntry.vboId, uziEntry.buffer)
        uploadStaticVbo(crossbowEntry.vboId, crossbowEntry.buffer)
        uploadStaticVbo(arrowBoltEntry.vboId, arrowBoltEntry.buffer)
        uploadStaticVbo(aa12Entry.vboId, aa12Entry.buffer)
        uploadStaticVbo(aa12DrumEntry.vboId, aa12DrumEntry.buffer)
        uploadStaticVbo(scorpionEvo3Entry.vboId, scorpionEvo3Entry.buffer)
        uploadStaticVbo(scorpionEvo3MagEntry.vboId, scorpionEvo3MagEntry.buffer)
        uploadStaticVbo(kar98kEntry.vboId, kar98kEntry.buffer)
        uploadStaticVbo(kar98kBoltEntry.vboId, kar98kBoltEntry.buffer)
        uploadStaticVbo(cetmeAmeliEntry.vboId, cetmeAmeliEntry.buffer)
        uploadStaticVbo(cetmeAmeliBoxEntry.vboId, cetmeAmeliBoxEntry.buffer)
        uploadStaticVbo(glock19Entry.vboId, glock19Entry.buffer)
        uploadStaticVbo(glock19SlideEntry.vboId, glock19SlideEntry.buffer)
        uploadStaticVbo(glock19MagEntry.vboId, glock19MagEntry.buffer)
        uploadStaticVbo(defaultBoxEntry.vboId, defaultBoxEntry.buffer)
        uploadStaticVbo(muzzleFlashEntry.vboId, muzzleFlashEntry.buffer)
        uploadStaticVbo(armorPlateEntry.vboId, armorPlateEntry.buffer)
    }

    fun release() {
        if (mp5kEntry.vboId != 0 || m1887Entry.vboId != 0 || benelliEntry.vboId != 0 ||
            m16Entry.vboId != 0 || berettaEntry.vboId != 0 || ak47Entry.vboId != 0 ||
            karambitEntry.vboId != 0 || m24Entry.vboId != 0 || awpEntry.vboId != 0 ||
            militaryKnifeEntry.vboId != 0 || uziEntry.vboId != 0 ||
            crossbowEntry.vboId != 0 || arrowBoltEntry.vboId != 0 ||
            aa12Entry.vboId != 0 || aa12DrumEntry.vboId != 0 ||
            scorpionEvo3Entry.vboId != 0 || scorpionEvo3MagEntry.vboId != 0 ||
            kar98kEntry.vboId != 0 || kar98kBoltEntry.vboId != 0 ||
            cetmeAmeliEntry.vboId != 0 || cetmeAmeliBoxEntry.vboId != 0 ||
            glock19Entry.vboId != 0 || glock19SlideEntry.vboId != 0 || glock19MagEntry.vboId != 0 ||
            defaultBoxEntry.vboId != 0 || muzzleFlashEntry.vboId != 0 ||
            armorPlateEntry.vboId != 0
        ) {
            vboIdsScratch[0] = mp5kEntry.vboId
            vboIdsScratch[1] = m1887Entry.vboId
            vboIdsScratch[2] = benelliEntry.vboId
            vboIdsScratch[3] = m16Entry.vboId
            vboIdsScratch[4] = berettaEntry.vboId
            vboIdsScratch[5] = ak47Entry.vboId
            vboIdsScratch[6] = karambitEntry.vboId
            vboIdsScratch[7] = m24Entry.vboId
            vboIdsScratch[8] = awpEntry.vboId
            vboIdsScratch[9] = militaryKnifeEntry.vboId
            vboIdsScratch[10] = uziEntry.vboId
            vboIdsScratch[11] = crossbowEntry.vboId
            vboIdsScratch[12] = arrowBoltEntry.vboId
            vboIdsScratch[13] = aa12Entry.vboId
            vboIdsScratch[14] = aa12DrumEntry.vboId
            vboIdsScratch[15] = scorpionEvo3Entry.vboId
            vboIdsScratch[16] = scorpionEvo3MagEntry.vboId
            vboIdsScratch[17] = kar98kEntry.vboId
            vboIdsScratch[18] = kar98kBoltEntry.vboId
            vboIdsScratch[19] = cetmeAmeliEntry.vboId
            vboIdsScratch[20] = cetmeAmeliBoxEntry.vboId
            vboIdsScratch[21] = glock19Entry.vboId
            vboIdsScratch[22] = glock19SlideEntry.vboId
            vboIdsScratch[23] = glock19MagEntry.vboId
            vboIdsScratch[24] = defaultBoxEntry.vboId
            vboIdsScratch[25] = muzzleFlashEntry.vboId
            vboIdsScratch[26] = armorPlateEntry.vboId
            GLES20.glDeleteBuffers(27, vboIdsScratch, 0)
            mp5kEntry.vboId = 0
            m1887Entry.vboId = 0
            benelliEntry.vboId = 0
            m16Entry.vboId = 0
            berettaEntry.vboId = 0
            ak47Entry.vboId = 0
            karambitEntry.vboId = 0
            m24Entry.vboId = 0
            awpEntry.vboId = 0
            militaryKnifeEntry.vboId = 0
            uziEntry.vboId = 0
            crossbowEntry.vboId = 0
            arrowBoltEntry.vboId = 0
            aa12Entry.vboId = 0
            aa12DrumEntry.vboId = 0
            scorpionEvo3Entry.vboId = 0
            scorpionEvo3MagEntry.vboId = 0
            kar98kEntry.vboId = 0
            kar98kBoltEntry.vboId = 0
            cetmeAmeliEntry.vboId = 0
            cetmeAmeliBoxEntry.vboId = 0
            glock19Entry.vboId = 0
            glock19SlideEntry.vboId = 0
            glock19MagEntry.vboId = 0
            defaultBoxEntry.vboId = 0
            muzzleFlashEntry.vboId = 0
            armorPlateEntry.vboId = 0
        }
    }

    private fun resolveEntry(meshId: String): MeshEntry {
        return when (meshId) {
            WeaponVisualRegistry.MESH_MP5K -> mp5kEntry
            WeaponVisualRegistry.MESH_M1887 -> m1887Entry
            WeaponVisualRegistry.MESH_BENELLI -> benelliEntry
            WeaponVisualRegistry.MESH_M16 -> m16Entry
            WeaponVisualRegistry.MESH_BERETTA -> berettaEntry
            WeaponVisualRegistry.MESH_AK47 -> ak47Entry
            WeaponVisualRegistry.MESH_KARAMBIT -> karambitEntry
            WeaponVisualRegistry.MESH_M24 -> m24Entry
            WeaponVisualRegistry.MESH_AWP -> awpEntry
            WeaponVisualRegistry.MESH_MILITARY_KNIFE -> militaryKnifeEntry
            WeaponVisualRegistry.MESH_UZI -> uziEntry
            WeaponVisualRegistry.MESH_CROSSBOW -> crossbowEntry
            WeaponVisualRegistry.MESH_ARROW_BOLT -> arrowBoltEntry
            WeaponVisualRegistry.MESH_AA12 -> aa12Entry
            WeaponVisualRegistry.MESH_AA12_DRUM -> aa12DrumEntry
            WeaponVisualRegistry.MESH_SCORPION_EVO3 -> scorpionEvo3Entry
            WeaponVisualRegistry.MESH_SCORPION_EVO3_MAG -> scorpionEvo3MagEntry
            WeaponVisualRegistry.MESH_KAR98K -> kar98kEntry
            WeaponVisualRegistry.MESH_KAR98K_BOLT -> kar98kBoltEntry
            WeaponVisualRegistry.MESH_CETME_AMELI -> cetmeAmeliEntry
            WeaponVisualRegistry.MESH_CETME_AMELI_BOX -> cetmeAmeliBoxEntry
            WeaponVisualRegistry.MESH_GLOCK19 -> glock19Entry
            WeaponVisualRegistry.MESH_GLOCK19_SLIDE -> glock19SlideEntry
            WeaponVisualRegistry.MESH_GLOCK19_MAG -> glock19MagEntry
            MESH_MUZZLE_FLASH -> muzzleFlashEntry
            MESH_ARMOR_PLATE -> armorPlateEntry
            else -> defaultBoxEntry
        }
    }

    /**
     * Escribe los límites locales precalculados `[minX, maxX, minY, maxY, minZ, maxZ]`
     * en `outBounds` sin asignaciones por frame.
     */
    fun writeBounds(meshId: String, outBounds: FloatArray): Boolean {
        if (outBounds.size < 6 || meshId == WeaponVisualRegistry.MESH_FISTS) return false
        val entry = resolveEntry(meshId)
        outBounds[0] = entry.minX
        outBounds[1] = entry.maxX
        outBounds[2] = entry.minY
        outBounds[3] = entry.maxY
        outBounds[4] = entry.minZ
        outBounds[5] = entry.maxZ
        return true
    }

    fun bindAndDraw(
        meshId: String,
        posHandle: Int,
        normalHandle: Int,
        colorHandle: Int
    ) {
        if (meshId == WeaponVisualRegistry.MESH_FISTS) return
        val entry = resolveEntry(meshId)
        if (entry.vboId == 0 || entry.vertexCount <= 0) return

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, entry.vboId)
        GLES20.glVertexAttribPointer(posHandle, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, 0)
        GLES20.glVertexAttribPointer(normalHandle, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, NORMAL_OFFSET_BYTES)
        GLES20.glVertexAttribPointer(colorHandle, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, COLOR_OFFSET_BYTES)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, entry.vertexCount)
    }

    fun bindAndDrawPositionColor(
        meshId: String,
        posHandle: Int,
        colorHandle: Int
    ) {
        if (meshId == WeaponVisualRegistry.MESH_FISTS) return
        val entry = resolveEntry(meshId)
        if (entry.vboId == 0 || entry.vertexCount <= 0) return

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, entry.vboId)
        GLES20.glVertexAttribPointer(posHandle, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, 0)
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

    /**
     * Placa balística táctica SAPI para la animación de plaqueo 1P (cero allocs en `onDrawFrame`).
     * Centrada en el origen; cara frontal hacia -Z / cámara ligeramente girada.
     */
    private fun buildArmorPlateGeometry(b: VertexBuilder) {
        // Núcleo cerámico oscuro
        b.addBox(-0.078f, 0.078f, -0.095f, 0.068f, -0.011f, 0.011f, 0.18f, 0.21f, 0.26f)
        // Hombros superiores recortados (silueta balística SAPI)
        b.addBox(-0.056f, 0.056f, 0.068f, 0.098f, -0.010f, 0.010f, 0.20f, 0.23f, 0.28f)
        // Marco perimetral ligeramente más claro en ambos lados
        b.addBox(-0.082f, 0.082f, -0.098f, -0.080f, -0.0125f, 0.0125f, 0.26f, 0.30f, 0.36f)
        b.addBox(-0.082f, -0.068f, -0.080f, 0.066f, -0.0125f, 0.0125f, 0.24f, 0.28f, 0.34f)
        b.addBox(0.068f, 0.082f, -0.080f, 0.066f, -0.0125f, 0.0125f, 0.24f, 0.28f, 0.34f)
        // Franja táctica azul de blindaje (legible al instante en 1P)
        b.addBox(-0.066f, 0.066f, 0.014f, 0.038f, -0.0135f, 0.0135f, 0.22f, 0.62f, 0.88f)
        // Relieve central y rebordes de agarre
        b.addBox(-0.062f, 0.062f, -0.056f, -0.022f, -0.013f, 0.013f, 0.14f, 0.16f, 0.20f)
        b.addBox(-0.030f, 0.030f, 0.082f, 0.104f, -0.008f, 0.008f, 0.30f, 0.72f, 0.96f)
    }

    private fun buildMuzzleFlashGeometry(b: VertexBuilder) {
        // Quad pequeño en estrella/cruz anclado en (0, 0, 0) para mezcla aditiva GL_ONE
        val coreR = 1.00f
        val coreG = 0.95f
        val coreB = 0.78f
        val tipR = 1.00f
        val tipG = 0.56f
        val tipB = 0.14f

        val armW = 0.048f
        val fwdLen = -0.086f
        val backZ = 0.006f
        val midZ = -0.022f

        // Estrella frontal (plano XY en Z = -0.006): 4 puntas finas
        emitFlashStarArm(b, 0f, 0f, -0.006f, armW, 0f, 0f, 0.014f, coreR, coreG, coreB, tipR, tipG, tipB)
        emitFlashStarArm(b, 0f, 0f, -0.006f, -armW, 0f, 0f, 0.014f, coreR, coreG, coreB, tipR, tipG, tipB)
        emitFlashStarArm(b, 0f, 0f, -0.006f, 0f, armW, 0.014f, 0f, coreR, coreG, coreB, tipR, tipG, tipB)
        emitFlashStarArm(b, 0f, 0f, -0.006f, 0f, -armW, 0.014f, 0f, coreR, coreG, coreB, tipR, tipG, tipB)

        // Alas diagonales a 45 grados (estrella de 8 puntas compacta)
        val diag = 0.032f
        val dOff = 0.008f
        emitFlashStarArm(b, 0f, 0f, -0.008f, diag, diag, -dOff, dOff, coreR, coreG, coreB, tipR, tipG, tipB)
        emitFlashStarArm(b, 0f, 0f, -0.008f, -diag, -diag, -dOff, dOff, coreR, coreG, coreB, tipR, tipG, tipB)
        emitFlashStarArm(b, 0f, 0f, -0.008f, -diag, diag, dOff, dOff, coreR, coreG, coreB, tipR, tipG, tipB)
        emitFlashStarArm(b, 0f, 0f, -0.008f, diag, -diag, dOff, dOff, coreR, coreG, coreB, tipR, tipG, tipB)

        // Cruz longitudinal a lo largo del eje del cañón (-Z) para visibilidad en perfil 3P / cadera
        b.addRawTri(
            0f, 0f, backZ, 0f, 1f, 0f, coreR, coreG, coreB,
            -0.022f, 0f, midZ, 0f, 1f, 0f, tipR, tipG, tipB,
            0f, 0f, fwdLen, 0f, 1f, 0f, tipR, tipG, tipB
        )
        b.addRawTri(
            0f, 0f, backZ, 0f, 1f, 0f, coreR, coreG, coreB,
            0f, 0f, fwdLen, 0f, 1f, 0f, tipR, tipG, tipB,
            0.022f, 0f, midZ, 0f, 1f, 0f, tipR, tipG, tipB
        )
        b.addRawTri(
            0f, 0f, backZ, 1f, 0f, 0f, coreR, coreG, coreB,
            0f, -0.022f, midZ, 1f, 0f, 0f, tipR, tipG, tipB,
            0f, 0f, fwdLen, 1f, 0f, 0f, tipR, tipG, tipB
        )
        b.addRawTri(
            0f, 0f, backZ, 1f, 0f, 0f, coreR, coreG, coreB,
            0f, 0f, fwdLen, 1f, 0f, 0f, tipR, tipG, tipB,
            0f, 0.022f, midZ, 1f, 0f, 0f, tipR, tipG, tipB
        )
    }

    private fun emitFlashStarArm(
        b: VertexBuilder,
        cx: Float, cy: Float, cz: Float,
        dx: Float, dy: Float,
        px: Float, py: Float,
        cr: Float, cg: Float, cb: Float,
        tr: Float, tg: Float, tb: Float
    ) {
        val midX = cx + dx * 0.35f
        val midY = cy + dy * 0.35f
        val tipX = cx + dx
        val tipY = cy + dy
        b.addRawTri(
            cx, cy, cz, 0f, 0f, 1f, cr, cg, cb,
            midX + px, midY + py, cz, 0f, 0f, 1f, cr, cg, cb,
            tipX, tipY, cz - 0.006f, 0f, 0f, 1f, tr, tg, tb
        )
        b.addRawTri(
            cx, cy, cz, 0f, 0f, 1f, cr, cg, cb,
            tipX, tipY, cz - 0.006f, 0f, 0f, 1f, tr, tg, tb,
            midX - px, midY - py, cz, 0f, 0f, 1f, cr, cg, cb
        )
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

    private fun buildAk47Geometry(b: VertexBuilder) {
        // Paleta exacta de referencia AK-47
        // #1A1B1E (receptor metálico negro mate y tapa superior)
        val recR = 0.102f
        val recG = 0.106f
        val recB = 0.118f
        // #23252A (cañón largo, tubo de gases, bloque de mira y baqueta)
        val barrelR = 0.137f
        val barrelG = 0.145f
        val barrelB = 0.165f
        // #26282E (cargador curvo banana acanalado gris metálico oscuro)
        val magR = 0.149f
        val magG = 0.157f
        val magB = 0.180f
        // #2F3239 (palanca selectora, maneta de carga, nervios y remaches)
        val metalHiR = 0.184f
        val metalHiG = 0.196f
        val metalHiB = 0.224f
        // #6E3522 (guardamanos y culata de madera rojiza)
        val woodR = 0.431f
        val woodG = 0.208f
        val woodB = 0.133f
        // #4A2215 (sombra de madera, ranura lateral, empuñadura y vetas oscuras)
        val woodDarkR = 0.290f
        val woodDarkG = 0.133f
        val woodDarkB = 0.082f
        // #121316 (cantonera de acero, retenes y huecos oscuros)
        val darkR = 0.071f
        val darkG = 0.075f
        val darkB = 0.086f
        // #E0E8F4 (punto de mira delantero limpio para ADS)
        val sightDotR = 0.878f
        val sightDotG = 0.910f
        val sightDotB = 0.957f

        // 1. RECEPTOR METÁLICO (#1A1B1E) CON TAPA SUPERIOR ACANALADA Y PALANCA SELECTORA
        // Cajón de mecanismos recto negro mate
        b.addBox(-0.024f, 0.024f, 0.004f, 0.068f, -0.112f, 0.090f, recR, recG, recB)
        // Tapa superior estampada con perfil abovedado + 5 nervios acanalados transversales
        b.addBox(-0.021f, 0.021f, 0.068f, 0.084f, -0.106f, 0.088f, barrelR, barrelG, barrelB)
        b.addBox(-0.015f, 0.015f, 0.083f, 0.088f, -0.102f, 0.082f, recR, recG, recB)
        var dz = -0.084f
        for (i in 0 until 5) {
            b.addBox(-0.019f, 0.019f, 0.084f, 0.090f, dz, dz + 0.010f, metalHiR, metalHiG, metalHiB)
            dz += 0.032f
        }
        // Remaches laterales y botón trasero de liberación de tapa
        b.addBox(-0.0255f, -0.0235f, 0.020f, 0.028f, -0.088f, -0.078f, metalHiR, metalHiG, metalHiB)
        b.addBox(0.0235f, 0.0255f, 0.020f, 0.028f, -0.088f, -0.078f, metalHiR, metalHiG, metalHiB)
        b.addBox(-0.008f, 0.008f, 0.062f, 0.074f, 0.088f, 0.098f, metalHiR, metalHiG, metalHiB)

        // Portacerrojo visible + palanca de carga a la derecha (+X) + palanca selectora lateral (+X)
        b.addBox(0.0225f, 0.0265f, 0.056f, 0.074f, -0.086f, -0.012f, metalHiR, metalHiG, metalHiB)
        b.addBox(0.025f, 0.044f, 0.058f, 0.068f, -0.056f, -0.042f, barrelR, barrelG, barrelB)
        b.addBox(0.039f, 0.048f, 0.057f, 0.069f, -0.059f, -0.039f, metalHiR, metalHiG, metalHiB)
        // Palanca selectora lateral (+X) característica de AK-47
        b.addTiltedBlockZ(
            halfWidth = 0.0025f,
            yTop = 0.060f,
            yBot = 0.042f,
            zTopFront = -0.028f,
            zTopBack = 0.052f,
            zBotFront = -0.032f,
            zBotBack = 0.048f,
            r = metalHiR, g = metalHiG, b = metalHiB
        )
        // Desplazar ligeramente la barra selectora en +X con un brazo ancho en lado derecho
        b.addBox(0.0235f, 0.0285f, 0.038f, 0.056f, -0.026f, 0.056f, metalHiR, metalHiG, metalHiB)
        b.addBox(0.024f, 0.032f, 0.036f, 0.048f, -0.036f, -0.020f, barrelR, barrelG, barrelB)

        // 2. GUARDAMANOS DELANTERO DE MADERA ROJIZA (#6E3522 / #4A2215) CON RANURA LATERAL
        // Trunnion metálico delantero + soporte de mira trasera tangente
        b.addBox(-0.023f, 0.023f, 0.014f, 0.088f, -0.132f, -0.108f, recR, recG, recB)
        // Guardamanos inferior de madera rojiza (gripOffset = 0, 0.008, -0.210)
        b.addBox(-0.0225f, 0.0225f, 0.014f, 0.056f, -0.284f, -0.128f, woodR, woodG, woodB)
        b.addBox(-0.0175f, 0.0175f, 0.008f, 0.015f, -0.278f, -0.134f, woodDarkR, woodDarkG, woodDarkB)
        // Ranura lateral profunda característica en ambos lados del guardamanos
        b.addBox(-0.0240f, -0.0205f, 0.028f, 0.039f, -0.264f, -0.148f, woodDarkR, woodDarkG, woodDarkB)
        b.addBox(0.0205f, 0.0240f, 0.028f, 0.039f, -0.264f, -0.148f, woodDarkR, woodDarkG, woodDarkB)
        // Guardamanos superior de madera sobre el tubo de gases
        b.addBox(-0.0165f, 0.0165f, 0.064f, 0.090f, -0.276f, -0.134f, woodR, woodG, woodB)
        b.addBox(-0.012f, 0.012f, 0.088f, 0.093f, -0.272f, -0.138f, woodDarkR, woodDarkG, woodDarkB)
        // Abrazadera metálica delantera del guardamanos
        b.addBox(-0.023f, 0.023f, 0.014f, 0.084f, -0.294f, -0.282f, recR, recG, recB)

        // 3. CAÑÓN LARGO, BAQUETA INFERIOR PARALELA, TUBO DE GASES Y MIRA DELANTERA TRIANGULAR
        // Cañón metálico largo (10 caras)
        b.addCylinderZ(0f, 0.050f, 0.0122f, -0.576f, -0.284f, 10, barrelR, barrelG, barrelB)
        // Freno de boca inclinado clásico AKM/AK-47 (muzzleOffset = 0, 0.050, -0.608)
        b.addCylinderZ(0f, 0.050f, 0.0138f, -0.606f, -0.576f, 10, recR, recG, recB)
        b.addCylinderZ(0f, 0.050f, 0.0085f, -0.609f, -0.605f, 8, darkR, darkG, darkB)

        // Baqueta inferior paralela (cleaning rod) bajo el cañón
        b.addCylinderZ(0f, 0.025f, 0.0046f, -0.532f, -0.286f, 8, metalHiR, metalHiG, metalHiB)

        // Tubo de gases superior paralelo + bloque inclinado a 45°
        b.addCylinderZ(0f, 0.078f, 0.0102f, -0.402f, -0.282f, 8, recR, recG, recB)
        b.addTiltedBlockZ(
            halfWidth = 0.0115f,
            yTop = 0.088f,
            yBot = 0.036f,
            zTopFront = -0.408f,
            zTopBack = -0.386f,
            zBotFront = -0.432f,
            zBotBack = -0.404f,
            r = recR, g = recG, b = recB
        )

        // Mira delantera triangular en la punta del cañón (z = -0.562..-0.526, SIGHT_Y = 0.114f)
        b.addBox(-0.011f, 0.011f, 0.024f, 0.064f, -0.560f, -0.528f, recR, recG, recB)
        // Triángulo A del bloque delantero
        b.addTiltedBlockZ(
            halfWidth = 0.0075f,
            yTop = 0.098f,
            yBot = 0.062f,
            zTopFront = -0.552f,
            zTopBack = -0.538f,
            zBotFront = -0.558f,
            zBotBack = -0.532f,
            r = barrelR, g = barrelG, b = barrelB
        )
        // Orejetas protectoras laterales + poste fino central a Y = 0.114f
        b.addBox(-0.0115f, -0.0068f, 0.098f, 0.123f, -0.554f, -0.536f, recR, recG, recB)
        b.addBox(0.0068f, 0.0115f, 0.098f, 0.123f, -0.554f, -0.536f, recR, recG, recB)
        b.addBox(-0.0022f, 0.0022f, 0.098f, 0.112f, -0.549f, -0.541f, darkR, darkG, darkB)
        b.addBox(-0.0024f, 0.0024f, 0.112f, 0.116f, -0.549f, -0.541f, sightDotR, sightDotG, sightDotB)

        // 4. CARGADOR CURVO TIPO BANANA ACANALADO (#26282E) INCLINADO HACIA ADELANTE
        // Pozo de enganche del cargador
        b.addBox(-0.0185f, 0.0185f, -0.012f, 0.012f, -0.104f, -0.044f, recR, recG, recB)
        // Segmento 1 (superior recto)
        b.addTiltedBlockZ(
            halfWidth = 0.0145f,
            yTop = -0.008f,
            yBot = -0.072f,
            zTopFront = -0.104f,
            zTopBack = -0.046f,
            zBotFront = -0.118f,
            zBotBack = -0.060f,
            r = magR, g = magG, b = magB
        )
        // Segmento 2 (curva superior)
        b.addTiltedBlockZ(
            halfWidth = 0.0145f,
            yTop = -0.071f,
            yBot = -0.136f,
            zTopFront = -0.118f,
            zTopBack = -0.060f,
            zBotFront = -0.144f,
            zBotBack = -0.086f,
            r = magR, g = magG, b = magB
        )
        // Segmento 3 (curva media con nervios laterales acanalados)
        b.addTiltedBlockZ(
            halfWidth = 0.0145f,
            yTop = -0.135f,
            yBot = -0.194f,
            zTopFront = -0.144f,
            zTopBack = -0.086f,
            zBotFront = -0.180f,
            zBotBack = -0.122f,
            r = magR, g = magG, b = magB
        )
        b.addTiltedBlockZ(
            halfWidth = 0.0160f,
            yTop = -0.074f,
            yBot = -0.188f,
            zTopFront = -0.094f,
            zTopBack = -0.076f,
            zBotFront = -0.156f,
            zBotBack = -0.138f,
            r = metalHiR, g = metalHiG, b = metalHiB
        )
        // Segmento 4 (punta inferior curva) + placa base
        b.addTiltedBlockZ(
            halfWidth = 0.0140f,
            yTop = -0.193f,
            yBot = -0.238f,
            zTopFront = -0.180f,
            zTopBack = -0.122f,
            zBotFront = -0.214f,
            zBotBack = -0.156f,
            r = magR, g = magG, b = magB
        )
        b.addTiltedBlockZ(
            halfWidth = 0.0160f,
            yTop = -0.237f,
            yBot = -0.247f,
            zTopFront = -0.216f,
            zTopBack = -0.154f,
            zBotFront = -0.220f,
            zBotBack = -0.158f,
            r = darkR, g = darkG, b = darkB
        )

        // 5. EMPUÑADURA DE PISTOLA DE MADERA A JUEGO (#6E3522 / #4A2215) Y GUARDAMONTE
        b.addTiltedBlockZ(
            halfWidth = 0.0165f,
            yTop = 0.004f,
            yBot = -0.120f,
            zTopFront = 0.016f,
            zTopBack = 0.062f,
            zBotFront = 0.054f,
            zBotBack = 0.100f,
            r = woodR, g = woodG, b = woodB
        )
        // Paneles laterales oscuros y collarín metálico superior
        b.addTiltedBlockZ(
            halfWidth = 0.0185f,
            yTop = -0.018f,
            yBot = -0.104f,
            zTopFront = 0.026f,
            zTopBack = 0.061f,
            zBotFront = 0.053f,
            zBotBack = 0.088f,
            r = woodDarkR, g = woodDarkG, b = woodDarkB
        )
        b.addBox(-0.018f, 0.018f, -0.002f, 0.008f, 0.016f, 0.064f, recR, recG, recB)
        b.addBox(-0.0185f, 0.0185f, -0.128f, -0.120f, 0.054f, 0.102f, darkR, darkG, darkB)

        // Guardamonte compacto + disparador curvo
        b.addBox(-0.0075f, 0.0075f, -0.044f, -0.036f, -0.034f, 0.020f, recR, recG, recB)
        b.addBox(-0.0075f, 0.0075f, -0.042f, 0.004f, -0.036f, -0.026f, recR, recG, recB)
        b.addTiltedBlockZ(
            halfWidth = 0.003f,
            yTop = 0.002f,
            yBot = -0.028f,
            zTopFront = -0.010f,
            zTopBack = -0.001f,
            zBotFront = -0.003f,
            zBotBack = 0.005f,
            r = metalHiR, g = metalHiG, b = metalHiB
        )

        // 6. CULATA FIJA DE MADERA ROJIZA INCLINADA HACIA ABAJO (#6E3522 / #4A2215)
        // Collarín metálico trasero del receptor
        b.addBox(-0.020f, 0.020f, 0.010f, 0.068f, 0.086f, 0.104f, recR, recG, recB)
        // Cuerpo principal inclinado hacia abajo
        b.addTaperedBoxZ(
            zBack = 0.360f, backHalfWidth = 0.0175f, backMinY = -0.098f, backMaxY = 0.018f,
            zFront = 0.102f, frontHalfWidth = 0.0175f, frontMinY = 0.006f, frontMaxY = 0.066f,
            r = woodR, g = woodG, b = woodB
        )
        // Vetas oscuras / cantos inferior y superior de la culata (#4A2215)
        b.addSlopedBeamZ(
            halfWidth = 0.0145f,
            zStart = 0.104f,
            yStartBot = 0.058f,
            yStartTop = 0.068f,
            zEnd = 0.358f,
            yEndBot = 0.010f,
            yEndTop = 0.020f,
            r = woodDarkR, g = woodDarkG, b = woodDarkB
        )
        b.addSlopedBeamZ(
            halfWidth = 0.0145f,
            zStart = 0.104f,
            yStartBot = -0.001f,
            yStartTop = 0.009f,
            zEnd = 0.358f,
            yEndBot = -0.104f,
            yEndTop = -0.094f,
            r = woodDarkR, g = woodDarkG, b = woodDarkB
        )
        // Cantonera de acero trasera + anilla porta-correa
        b.addSlopedBeamZ(
            halfWidth = 0.0185f,
            zStart = 0.360f,
            yStartBot = -0.104f,
            yStartTop = 0.020f,
            zEnd = 0.376f,
            yEndBot = -0.108f,
            yEndTop = 0.017f,
            r = darkR, g = darkG, b = darkB
        )
        b.addBox(-0.007f, 0.007f, -0.106f, -0.092f, 0.312f, 0.340f, metalHiR, metalHiG, metalHiB)

        // 7. ALZA TRASERA TANGENTE SOBRE EL INICIO DEL GUARDAMANOS (SIGHT_Y = 0.114f)
        b.addBox(-0.0145f, 0.0145f, 0.088f, 0.102f, -0.146f, -0.104f, barrelR, barrelG, barrelB)
        // Orejetas de muesca abierta en X=0, Y=0.114f para lectura limpia en ADS
        b.addBox(-0.0155f, -0.0055f, 0.102f, 0.118f, -0.142f, -0.106f, metalHiR, metalHiG, metalHiB)
        b.addBox(0.0055f, 0.0155f, 0.102f, 0.118f, -0.142f, -0.106f, metalHiR, metalHiG, metalHiB)
    }

    private fun buildKarambitGeometry(b: VertexBuilder) {
        // Paleta exacta de referencia Karambit táctico
        // #C8CDD4 (bisel afilado gris claro en el filo interior de la hoja garra)
        val bevelR = 0.784f
        val bevelG = 0.804f
        val bevelB = 0.831f
        // #9BA2AC (lomo satinado y cuerpo principal de la hoja curva)
        val bladeR = 0.608f
        val bladeG = 0.635f
        val bladeB = 0.675f
        // #787F89 (acanaladura sutil y sombra del lomo)
        val bladeDarkR = 0.471f
        val bladeDarkG = 0.498f
        val bladeDarkB = 0.537f
        // #141518 (empuñadura ergonómica negra mate y ranuras para los dedos)
        val gripR = 0.078f
        val gripG = 0.082f
        val gripB = 0.094f
        // #26282E (paneles laterales texturizados, guarda delantera y biseles del mango)
        val scaleR = 0.149f
        val scaleG = 0.157f
        val scaleB = 0.180f
        // #333740 (estriado superior/inferior cerca de la guarda y costillas de textura)
        val jimpR = 0.200f
        val jimpG = 0.216f
        val jimpB = 0.251f
        // #B8BEC7 (anillo trasero metálico plateado y espolón exterior)
        val ringR = 0.722f
        val ringG = 0.745f
        val ringB = 0.780f
        // #8F96A1 (chaflán interno del anillo metálico y pasadores del mango)
        val ringInnerR = 0.561f
        val ringInnerG = 0.588f
        val ringInnerB = 0.631f

        // 1. ANILLO TRASERO METÁLICO (#B8BEC7) CON ORIFICIO CIRCULAR REAL Y ESPOLÓN EXTERIOR
        val ringCenterY = 0.014f
        val ringCenterZ = 0.114f
        b.addHollowRingYZ(
            cy = ringCenterY,
            cz = ringCenterZ,
            innerRadius = 0.0140f,
            outerRadius = 0.0255f,
            halfWidth = 0.0082f,
            segments = 14,
            r = ringR, g = ringG, b = ringB
        )
        // Chaflán interno metálico ligeramente más oscuro para lectura clara del hueco del dedo
        b.addHollowRingYZ(
            cy = ringCenterY,
            cz = ringCenterZ,
            innerRadius = 0.0135f,
            outerRadius = 0.0168f,
            halfWidth = 0.0090f,
            segments = 14,
            r = ringInnerR, g = ringInnerG, b = ringInnerB
        )
        // Pequeña saliente / espolón exterior en el extremo trasero-inferior del anillo
        b.addProfilePrismX(
            halfWidth = 0.0065f,
            yTop0 = 0.020f, zTop0 = 0.136f,
            yBot0 = -0.002f, zBot0 = 0.132f,
            yTop1 = 0.008f, zTop1 = 0.153f,
            yBot1 = -0.005f, zBot1 = 0.145f,
            r = ringR, g = ringG, b = ringB
        )
        // Cuello metálico de unión entre el anillo y el mango ergonómico
        b.addProfilePrismX(
            halfWidth = 0.0080f,
            yTop0 = 0.032f, zTop0 = 0.098f,
            yBot0 = 0.004f, zBot0 = 0.094f,
            yTop1 = 0.038f, zTop1 = 0.078f,
            yBot1 = 0.008f, zBot1 = 0.076f,
            r = ringR, g = ringG, b = ringB
        )

        // 2. MANGO ERGONÓMICO (#141518 / #26282E) CON RANURAS PARA DEDOS, PANELES Y ESTRIADO
        // Núcleo curvo del mango (4 segmentos contorneados siguiendo el arco hacia la guarda)
        b.addProfilePrismX(
            halfWidth = 0.0102f,
            yTop0 = 0.042f, zTop0 = 0.084f,
            yBot0 = 0.006f, zBot0 = 0.082f,
            yTop1 = 0.050f, zTop1 = 0.044f,
            yBot1 = 0.010f, zBot1 = 0.044f,
            r = gripR, g = gripG, b = gripB
        )
        b.addProfilePrismX(
            halfWidth = 0.0108f,
            yTop0 = 0.050f, zTop0 = 0.044f,
            yBot0 = 0.010f, zBot0 = 0.044f,
            yTop1 = 0.055f, zTop1 = 0.006f,
            yBot1 = 0.016f, zBot1 = 0.006f,
            r = gripR, g = gripG, b = gripB
        )
        b.addProfilePrismX(
            halfWidth = 0.0108f,
            yTop0 = 0.055f, zTop0 = 0.006f,
            yBot0 = 0.016f, zBot0 = 0.006f,
            yTop1 = 0.056f, zTop1 = -0.028f,
            yBot1 = 0.018f, zBot1 = -0.028f,
            r = gripR, g = gripG, b = gripB
        )
        b.addProfilePrismX(
            halfWidth = 0.0102f,
            yTop0 = 0.056f, zTop0 = -0.028f,
            yBot0 = 0.018f, zBot0 = -0.028f,
            yTop1 = 0.056f, zTop1 = -0.054f,
            yBot1 = 0.014f, zBot1 = -0.052f,
            r = gripR, g = gripG, b = gripB
        )

        // Crestas / contornos ergonómicos inferiores que separan las 3 ranuras para los dedos
        b.addBox(-0.0095f, 0.0095f, -0.001f, 0.011f, 0.054f, 0.068f, gripR, gripG, gripB)
        b.addBox(-0.0098f, 0.0098f, 0.003f, 0.016f, 0.014f, 0.028f, gripR, gripG, gripB)
        b.addBox(-0.0098f, 0.0098f, 0.007f, 0.020f, -0.024f, -0.010f, gripR, gripG, gripB)
        // Guarda delantera prominente para el índice (#26282E)
        b.addProfilePrismX(
            halfWidth = 0.0105f,
            yTop0 = 0.036f, zTop0 = -0.042f,
            yBot0 = 0.000f, zBot0 = -0.044f,
            yTop1 = 0.056f, zTop1 = -0.058f,
            yBot1 = 0.004f, zBot1 = -0.056f,
            r = scaleR, g = scaleG, b = scaleB
        )

        // Paneles laterales texturizados (#26282E) en ambos lados del mango + pasadores
        b.addProfilePrismX(
            halfWidth = 0.0124f,
            yTop0 = 0.041f, zTop0 = 0.068f,
            yBot0 = 0.014f, zBot0 = 0.068f,
            yTop1 = 0.049f, zTop1 = 0.012f,
            yBot1 = 0.021f, zBot1 = 0.012f,
            r = scaleR, g = scaleG, b = scaleB
        )
        b.addProfilePrismX(
            halfWidth = 0.0124f,
            yTop0 = 0.049f, zTop0 = 0.012f,
            yBot0 = 0.021f, zBot0 = 0.012f,
            yTop1 = 0.051f, zTop1 = -0.042f,
            yBot1 = 0.023f, zBot1 = -0.042f,
            r = scaleR, g = scaleG, b = scaleB
        )
        // Costillas de agarre texturizadas en los paneles laterales
        var kRibZ = -0.032f
        for (i in 0 until 5) {
            b.addBox(-0.0134f, 0.0134f, 0.024f, 0.042f, kRibZ, kRibZ + 0.007f, jimpR, jimpG, jimpB)
            kRibZ += 0.019f
        }
        // Pasadores metálicos laterales
        b.addBox(-0.0138f, 0.0138f, 0.031f, 0.038f, 0.054f, 0.061f, ringInnerR, ringInnerG, ringInnerB)
        b.addBox(-0.0138f, 0.0138f, 0.034f, 0.041f, -0.024f, -0.017f, ringInnerR, ringInnerG, ringInnerB)

        // Estriado superior e inferior (jimping) cerca de la guarda delantera
        var jz = -0.052f
        for (i in 0 until 4) {
            b.addBox(-0.0085f, 0.0085f, 0.055f, 0.060f, jz, jz + 0.0048f, jimpR, jimpG, jimpB)
            b.addBox(-0.0075f, 0.0075f, 0.010f, 0.016f, jz, jz + 0.0048f, jimpR, jimpG, jimpB)
            jz += 0.0085f
        }

        // 3. HOJA CURVA TIPO GARRA (#9BA2AC LOMO SATINADO / #C8CDD4 BISEL AFILADO)
        // Base / ricasso de unión con la guarda
        b.addProfilePrismX(
            halfWidth = 0.0040f,
            yTop0 = 0.058f, zTop0 = -0.050f,
            yBot0 = 0.026f, zBot0 = -0.052f,
            yTop1 = 0.064f, zTop1 = -0.084f,
            yBot1 = 0.032f, zBot1 = -0.084f,
            r = bladeR, g = bladeG, b = bladeB
        )
        // Tramo 2: lomo satinado arqueándose sobre el filo
        b.addProfilePrismX(
            halfWidth = 0.0036f,
            yTop0 = 0.064f, zTop0 = -0.084f,
            yBot0 = 0.038f, zBot0 = -0.084f,
            yTop1 = 0.060f, zTop1 = -0.122f,
            yBot1 = 0.034f, zBot1 = -0.118f,
            r = bladeR, g = bladeG, b = bladeB
        )
        // Tramo 3: curvatura media descendiendo hacia adelante
        b.addProfilePrismX(
            halfWidth = 0.0032f,
            yTop0 = 0.060f, zTop0 = -0.122f,
            yBot0 = 0.034f, zBot0 = -0.118f,
            yTop1 = 0.042f, zTop1 = -0.160f,
            yBot1 = 0.018f, zBot1 = -0.150f,
            r = bladeR, g = bladeG, b = bladeB
        )
        // Tramo 4: curvatura delantera hacia la punta
        b.addProfilePrismX(
            halfWidth = 0.0026f,
            yTop0 = 0.042f, zTop0 = -0.160f,
            yBot0 = 0.018f, zBot0 = -0.150f,
            yTop1 = 0.012f, zTop1 = -0.194f,
            yBot1 = -0.006f, zBot1 = -0.180f,
            r = bladeR, g = bladeG, b = bladeB
        )
        // Tramo 5: punta pronunciada tipo garra convergente (muzzleOffset = 0, -0.024, -0.224)
        b.addProfilePrismX(
            halfWidth = 0.0017f,
            yTop0 = 0.012f, zTop0 = -0.194f,
            yBot0 = -0.006f, zBot0 = -0.180f,
            yTop1 = -0.024f, zTop1 = -0.224f,
            yBot1 = -0.026f, zBot1 = -0.221f,
            r = bevelR, g = bevelG, b = bevelB
        )

        // Bisel afilado interior gris claro (#C8CDD4) más fino que recorre el filo cóncavo
        b.addProfilePrismX(
            halfWidth = 0.0018f,
            yTop0 = 0.038f, zTop0 = -0.084f,
            yBot0 = 0.024f, zBot0 = -0.080f,
            yTop1 = 0.034f, zTop1 = -0.118f,
            yBot1 = 0.020f, zBot1 = -0.110f,
            r = bevelR, g = bevelG, b = bevelB
        )
        b.addProfilePrismX(
            halfWidth = 0.0016f,
            yTop0 = 0.034f, zTop0 = -0.118f,
            yBot0 = 0.020f, zBot0 = -0.110f,
            yTop1 = 0.018f, zTop1 = -0.150f,
            yBot1 = 0.004f, zBot1 = -0.140f,
            r = bevelR, g = bevelG, b = bevelB
        )
        b.addProfilePrismX(
            halfWidth = 0.0014f,
            yTop0 = 0.018f, zTop0 = -0.150f,
            yBot0 = 0.004f, zBot0 = -0.140f,
            yTop1 = -0.006f, zTop1 = -0.180f,
            yBot1 = -0.015f, zBot1 = -0.172f,
            r = bevelR, g = bevelG, b = bevelB
        )
        b.addProfilePrismX(
            halfWidth = 0.0010f,
            yTop0 = -0.006f, zTop0 = -0.180f,
            yBot0 = -0.015f, zBot0 = -0.172f,
            yTop1 = -0.024f, zTop1 = -0.224f,
            yBot1 = -0.027f, zBot1 = -0.220f,
            r = bevelR, g = bevelG, b = bevelB
        )

        // Nervio / acanaladura sutil a lo largo del lomo superior
        b.addProfilePrismX(
            halfWidth = 0.0041f,
            yTop0 = 0.056f, zTop0 = -0.064f,
            yBot0 = 0.048f, zBot0 = -0.064f,
            yTop1 = 0.053f, zTop1 = -0.124f,
            yBot1 = 0.046f, zBot1 = -0.122f,
            r = bladeDarkR, g = bladeDarkG, b = bladeDarkB
        )
        b.addProfilePrismX(
            halfWidth = 0.0036f,
            yTop0 = 0.053f, zTop0 = -0.124f,
            yBot0 = 0.046f, zBot0 = -0.122f,
            yTop1 = 0.028f, zTop1 = -0.172f,
            yBot1 = 0.022f, zBot1 = -0.168f,
            r = bladeDarkR, g = bladeDarkG, b = bladeDarkB
        )
    }

    private fun buildM24Geometry(b: VertexBuilder) {
        // Paleta exacta de referencia Rifle M24 táctico
        // #1C1E21 (cuerpo y chasis táctico negro mate)
        val chassisR = 0.110f
        val chassisG = 0.118f
        val chassisB = 0.129f
        // #2A2D32 (carrillera, biseles, anillas, riel, freno de boca y bípode)
        val trimR = 0.165f
        val trimG = 0.176f
        val trimB = 0.196f
        // #141518 (mira telescópica negro mate profunda)
        val scopeR = 0.078f
        val scopeG = 0.082f
        val scopeB = 0.094f
        // #22252A (cañón largo flotante y cargador metálico)
        val barrelR = 0.133f
        val barrelG = 0.145f
        val barrelB = 0.165f
        // #383D45 (cerrojo, perillas de ajuste, refuerzos metálicos)
        val boltR = 0.220f
        val boltG = 0.239f
        val boltB = 0.271f
        // #101114 (cantonera gruesa de goma, perforaciones del freno de boca y patas del bípode)
        val darkR = 0.063f
        val darkG = 0.067f
        val darkB = 0.078f
        // #5D6470 (pasadores, marcas de torretas y maneta de cerrojo pulida)
        val steelR = 0.365f
        val steelG = 0.392f
        val steelB = 0.439f

        // 1. CUERPO Y CHASIS TÁCTICO (#1C1E21 / #2A2D32)
        // Cajón de mecanismos superior (acción de cerrojo cilíndrica)
        b.addCylinderZ(0f, 0.058f, 0.022f, -0.118f, 0.076f, 10, trimR, trimG, trimB)
        // Ventana de expulsión y cerrojo en lado derecho (+X)
        b.addBox(0.018f, 0.024f, 0.046f, 0.070f, -0.082f, -0.014f, boltR, boltG, boltB)
        b.addCylinderZ(0f, 0.058f, 0.013f, 0.058f, 0.088f, 8, steelR, steelG, steelB)
        // Maneta de cerrojo inclinada hacia abajo a la derecha (+X) con bola táctica
        b.addBox(0.020f, 0.044f, 0.044f, 0.054f, 0.036f, 0.048f, steelR, steelG, steelB)
        b.addBox(0.038f, 0.048f, 0.020f, 0.048f, 0.040f, 0.052f, trimR, trimG, trimB)
        b.addCylinderZ(0.044f, 0.016f, 0.0095f, 0.040f, 0.056f, 8, darkR, darkG, darkB)

        // Bloque principal del chasis bajo el cajón de mecanismos
        b.addBox(-0.024f, 0.024f, 0.002f, 0.054f, -0.124f, 0.086f, chassisR, chassisG, chassisB)
        // Guardamanos táctico delantero alargado (#1C1E21) con canal flotante para el cañón
        b.addBox(-0.022f, 0.022f, 0.012f, 0.048f, -0.342f, -0.122f, chassisR, chassisG, chassisB)
        b.addBox(-0.016f, 0.016f, 0.004f, 0.014f, -0.334f, -0.126f, trimR, trimG, trimB)
        b.addTaperedBoxZ(
            zBack = -0.334f, backHalfWidth = 0.020f, backMinY = 0.012f, backMaxY = 0.046f,
            zFront = -0.354f, frontHalfWidth = 0.016f, frontMinY = 0.020f, frontMaxY = 0.044f,
            r = trimR, g = trimG, b = trimB
        )

        // Empuñadura semi-vertical táctica de francotirador (#1C1E21) + guardamonte y gatillo
        b.addTiltedBlockZ(
            halfWidth = 0.0165f,
            yTop = 0.006f,
            yBot = -0.114f,
            zTopFront = 0.024f,
            zTopBack = 0.078f,
            zBotFront = 0.052f,
            zBotBack = 0.104f,
            r = chassisR, g = chassisG, b = chassisB
        )
        b.addBox(-0.018f, 0.018f, -0.122f, -0.114f, 0.052f, 0.106f, trimR, trimG, trimB)
        // Guardamonte y disparador match
        b.addBox(-0.0085f, 0.0085f, -0.040f, -0.032f, -0.022f, 0.028f, trimR, trimG, trimB)
        b.addBox(-0.0085f, 0.0085f, -0.038f, 0.004f, -0.024f, -0.014f, trimR, trimG, trimB)
        b.addTiltedBlockZ(
            halfWidth = 0.003f,
            yTop = 0.002f,
            yBot = -0.028f,
            zTopFront = -0.004f,
            zTopBack = 0.004f,
            zBotFront = 0.002f,
            zBotBack = 0.009f,
            r = steelR, g = steelG, b = steelB
        )

        // 2. CULATA RECTA, CARRILLERA ELEVADA AJUSTABLE LATERAL Y CANTONERA GRUESA
        // Cuello de unión y cuerpo recto de la culata (#1C1E21 / #2A2D32)
        b.addBox(-0.020f, 0.020f, 0.004f, 0.056f, 0.084f, 0.165f, chassisR, chassisG, chassisB)
        b.addBox(-0.0185f, 0.0185f, -0.054f, 0.058f, 0.164f, 0.376f, chassisR, chassisG, chassisB)
        // Recorte inferior clásico de culata táctica (hook / monopod rest)
        b.addBox(-0.015f, 0.015f, -0.072f, -0.052f, 0.256f, 0.376f, trimR, trimG, trimB)
        // Carrillera elevada ajustable (#2A2D32) con postes y perillas de ajuste lateral (-X / +X)
        b.addBox(-0.018f, 0.018f, 0.062f, 0.084f, 0.178f, 0.338f, trimR, trimG, trimB)
        b.addBox(-0.013f, 0.013f, 0.082f, 0.088f, 0.184f, 0.332f, chassisR, chassisG, chassisB)
        // Postes verticales de la carrillera
        b.addBox(-0.010f, 0.010f, 0.054f, 0.064f, 0.205f, 0.220f, steelR, steelG, steelB)
        b.addBox(-0.010f, 0.010f, 0.054f, 0.064f, 0.296f, 0.311f, steelR, steelG, steelB)
        // Ruedas/perillas laterales de ajuste de la carrillera (+X y -X)
        b.addBox(0.0185f, 0.0255f, 0.030f, 0.048f, 0.226f, 0.244f, boltR, boltG, boltB)
        b.addBox(-0.0255f, -0.0185f, 0.030f, 0.048f, 0.226f, 0.244f, boltR, boltG, boltB)
        b.addBox(0.0185f, 0.0245f, 0.032f, 0.046f, 0.282f, 0.298f, steelR, steelG, steelB)
        // Cantonera gruesa de goma antideslizante (#101114) con placa espaciadora (#2A2D32)
        b.addBox(-0.0195f, 0.0195f, -0.078f, 0.066f, 0.376f, 0.386f, trimR, trimG, trimB)
        b.addBox(-0.0210f, 0.0210f, -0.082f, 0.068f, 0.386f, 0.408f, darkR, darkG, darkB)

        // 3. CAÑÓN LARGO Y RECTO + FRENO DE BOCA CILÍNDRICO PERFORADO
        // Cañón largo flotante pesado (12 caras)
        b.addCylinderZ(0f, 0.058f, 0.0138f, -0.620f, -0.114f, 12, barrelR, barrelG, barrelB)
        // Anillo collarín antes del freno de boca
        b.addCylinderZ(0f, 0.058f, 0.0162f, -0.622f, -0.610f, 12, trimR, trimG, trimB)
        // Freno de boca cilíndrico perforado (muzzleOffset = 0, 0.058, -0.666)
        b.addCylinderZ(0f, 0.058f, 0.0186f, -0.664f, -0.622f, 12, trimR, trimG, trimB)
        // 3 cámaras/perforaciones oscuras en el freno de boca
        var mz = -0.658f
        for (i in 0 until 3) {
            b.addBox(-0.0192f, 0.0192f, 0.049f, 0.067f, mz, mz + 0.007f, darkR, darkG, darkB)
            mz += 0.012f
        }
        // Boca frontal limpia del freno de boca
        b.addCylinderZ(0f, 0.058f, 0.0095f, -0.666f, -0.663f, 10, darkR, darkG, darkB)

        // 4. MIRA TELESCÓPICA LARGA (#141518) SOBRE RIEL SUPERIOR CON TORRETAS Y CAMPANA ANCHA
        // Riel Picatinny superior sobre el cajón
        b.addBox(-0.014f, 0.014f, 0.076f, 0.085f, -0.110f, 0.064f, trimR, trimG, trimB)
        // Dos anillas de montaje tácticas
        b.addBox(-0.018f, 0.018f, 0.084f, 0.124f, -0.086f, -0.062f, trimR, trimG, trimB)
        b.addBox(-0.018f, 0.018f, 0.084f, 0.124f, 0.018f, 0.042f, trimR, trimG, trimB)

        // Cuerpo tubular hueco de la mira telescópica (SIGHT_Y = 0.114f) para lectura limpia en ADS
        val sightY = 0.114f
        // Campana ocular trasera
        b.addHollowTubeZ(0f, sightY, 0.0165f, 0.0218f, 0.048f, 0.116f, 12, scopeR, scopeG, scopeB)
        b.addHollowTubeZ(0f, sightY, 0.0165f, 0.0230f, 0.106f, 0.118f, 12, trimR, trimG, trimB)
        // Tubo central de la mira
        b.addHollowTubeZ(0f, sightY, 0.0120f, 0.0165f, -0.146f, 0.050f, 12, scopeR, scopeG, scopeB)
        // Bloque central de torretas
        b.addBox(-0.018f, 0.018f, 0.096f, 0.132f, -0.042f, -0.008f, scopeR, scopeG, scopeB)
        // Campana frontal ancha (objetivo)
        b.addHollowTubeZ(0f, sightY, 0.0165f, 0.0235f, -0.168f, -0.144f, 12, scopeR, scopeG, scopeB)
        b.addHollowTubeZ(0f, sightY, 0.0205f, 0.0265f, -0.254f, -0.168f, 12, scopeR, scopeG, scopeB)
        b.addHollowTubeZ(0f, sightY, 0.0210f, 0.0276f, -0.258f, -0.244f, 12, trimR, trimG, trimB)

        // Torretas de ajuste centrales (elevación arriba, deriva a la derecha, paralaje a la izquierda)
        b.addCylinderY(0f, -0.025f, 0.0115f, 0.130f, 0.151f, 10, scopeR, scopeG, scopeB)
        b.addCylinderY(0f, -0.025f, 0.0124f, 0.142f, 0.149f, 10, boltR, boltG, boltB)
        b.addBox(0.016f, 0.036f, 0.104f, 0.124f, -0.035f, -0.015f, scopeR, scopeG, scopeB)
        b.addBox(0.031f, 0.038f, 0.106f, 0.122f, -0.033f, -0.017f, steelR, steelG, steelB)
        b.addBox(-0.035f, -0.016f, 0.104f, 0.124f, -0.035f, -0.015f, scopeR, scopeG, scopeB)
        b.addBox(-0.037f, -0.030f, 0.106f, 0.122f, -0.033f, -0.017f, steelR, steelG, steelB)

        // Retícula fina de referencia en el plano interno para ADS (no tapa el centro)
        b.addBox(-0.011f, -0.003f, sightY - 0.0008f, sightY + 0.0008f, -0.030f, -0.026f, darkR, darkG, darkB)
        b.addBox(0.003f, 0.011f, sightY - 0.0008f, sightY + 0.0008f, -0.030f, -0.026f, darkR, darkG, darkB)
        b.addBox(-0.0008f, 0.0008f, sightY - 0.011f, sightY - 0.003f, -0.030f, -0.026f, darkR, darkG, darkB)
        b.addBox(-0.0008f, 0.0008f, sightY + 0.003f, sightY + 0.011f, -0.030f, -0.026f, darkR, darkG, darkB)

        // 5. CARGADOR RECTO VERTICAL METÁLICO (#22252A / #383D45)
        b.addBox(-0.018f, 0.018f, -0.014f, 0.008f, -0.094f, -0.030f, trimR, trimG, trimB)
        b.addBox(-0.0145f, 0.0145f, -0.068f, -0.010f, -0.090f, -0.034f, barrelR, barrelG, barrelB)
        b.addBox(-0.0160f, 0.0160f, -0.060f, -0.022f, -0.072f, -0.052f, boltR, boltG, boltB)
        b.addBox(-0.0165f, 0.0165f, -0.075f, -0.068f, -0.092f, -0.032f, darkR, darkG, darkB)

        // 6. BÍPODE PLEGADO HACIA ADELANTE BAJO EL GUARDAMANOS
        // Base articulada del bípode bajo la punta del guardamanos
        b.addBox(-0.016f, 0.016f, -0.004f, 0.014f, -0.328f, -0.292f, trimR, trimG, trimB)
        b.addBox(-0.025f, 0.025f, -0.002f, 0.010f, -0.322f, -0.304f, boltR, boltG, boltB)
        // Dos patas telescópicas plegadas hacia adelante (-Z) a los lados (-X y +X)
        b.addCylinderZ(-0.023f, 0.004f, 0.0068f, -0.454f, -0.312f, 8, boltR, boltG, boltB)
        b.addCylinderZ(0.023f, 0.004f, 0.0068f, -0.454f, -0.312f, 8, boltR, boltG, boltB)
        // Collarines de extensión y tacos de goma delanteros del bípode
        b.addCylinderZ(-0.023f, 0.004f, 0.0085f, -0.398f, -0.382f, 8, trimR, trimG, trimB)
        b.addCylinderZ(0.023f, 0.004f, 0.0085f, -0.398f, -0.382f, 8, trimR, trimG, trimB)
        b.addCylinderZ(-0.023f, 0.004f, 0.0102f, -0.472f, -0.452f, 8, darkR, darkG, darkB)
        b.addCylinderZ(0.023f, 0.004f, 0.0102f, -0.472f, -0.452f, 8, darkR, darkG, darkB)
    }

    private fun buildAwpGeometry(b: VertexBuilder) {
        // Paleta exacta de referencia Rifle AWP
        // #4A534B (chasis y culata thumbhole verde oliva oscuro/grisáceo)
        val oliveR = 0.290f
        val oliveG = 0.325f
        val oliveB = 0.294f
        // #3B423C (biseles, carrillera y sombreado del chasis verde oliva)
        val oliveDarkR = 0.231f
        val oliveDarkG = 0.259f
        val oliveDarkB = 0.235f
        // #1C1E21 (cantonera gruesa negra y paneles de agarre)
        val rubberR = 0.110f
        val rubberG = 0.118f
        val rubberB = 0.129f
        // #26282E (cañón largo flotante y receptor metálico gris oscuro)
        val barrelR = 0.149f
        val barrelG = 0.157f
        val barrelB = 0.180f
        // #1A1B1E (mira telescópica larga en negro mate)
        val scopeR = 0.102f
        val scopeG = 0.106f
        val scopeB = 0.118f
        // #2A2D32 (anillas dobles, riel superior, torretas, freno de boca y cargador)
        val trimR = 0.165f
        val trimG = 0.176f
        val trimB = 0.196f
        // #4B525C (cerrojo lateral, bola redonda de maneta, postes y marcas de torretas)
        val steelR = 0.294f
        val steelG = 0.322f
        val steelB = 0.361f
        // #0E0F12 (ánima, ranuras de freno de boca y retícula fina)
        val darkR = 0.055f
        val darkG = 0.059f
        val darkB = 0.071f

        // 1. CHASIS Y GUARDAMANOS RECTO VERDE OLIVA (#4A534B / #3B423C)
        // Cuerpo lateral del chasis bajo el cajón de mecanismos
        b.addBox(-0.023f, 0.023f, 0.002f, 0.048f, -0.132f, 0.068f, oliveR, oliveG, oliveB)
        b.addBox(-0.025f, 0.025f, 0.016f, 0.038f, -0.128f, 0.062f, oliveDarkR, oliveDarkG, oliveDarkB)
        // Guardamanos recto delantero con anclaje inferior delantero
        b.addBox(-0.021f, 0.021f, 0.010f, 0.046f, -0.354f, -0.130f, oliveR, oliveG, oliveB)
        b.addBox(-0.017f, 0.017f, 0.004f, 0.012f, -0.348f, -0.132f, oliveDarkR, oliveDarkG, oliveDarkB)
        // Tapa frontal biselada del guardamanos
        b.addBox(-0.019f, 0.019f, 0.014f, 0.044f, -0.362f, -0.352f, trimR, trimG, trimB)
        // Anclaje inferior delantero (bloque de espiga / porta-bípode y anilla bajo el guardamanos)
        b.addBox(-0.013f, 0.013f, -0.004f, 0.014f, -0.344f, -0.314f, trimR, trimG, trimB)
        b.addCylinderZ(0f, 0.002f, 0.0075f, -0.362f, -0.340f, 8, steelR, steelG, steelB)

        // 2. CULATA THUMBHOLE CON AGUJERO CIRCULAR PARA PULGAR, CARRILLERA Y CANTONERA NEGRA
        // Empuñadura semi-vertical delantera del thumbhole (#4A534B + paneles #1C1E21)
        b.addTiltedBlockZ(
            halfWidth = 0.0165f,
            yTop = 0.010f,
            yBot = -0.056f,
            zTopFront = 0.036f,
            zTopBack = 0.088f,
            zBotFront = 0.052f,
            zBotBack = 0.100f,
            r = oliveR, g = oliveG, b = oliveB
        )
        b.addTiltedBlockZ(
            halfWidth = 0.0185f,
            yTop = -0.002f,
            yBot = -0.046f,
            zTopFront = 0.046f,
            zTopBack = 0.084f,
            zBotFront = 0.058f,
            zBotBack = 0.094f,
            r = rubberR, g = rubberG, b = rubberB
        )
        // Agujero circular para el pulgar (thumbhole ring centrado en y=0.016, z=0.118)
        b.addHollowRingYZ(
            cy = 0.016f,
            cz = 0.118f,
            innerRadius = 0.0225f,
            outerRadius = 0.0445f,
            halfWidth = 0.0160f,
            segments = 14,
            r = oliveR, g = oliveG, b = oliveB
        )
        // Chaflán interno del agujero thumbhole para contraste nítido
        b.addHollowRingYZ(
            cy = 0.016f,
            cz = 0.118f,
            innerRadius = 0.0220f,
            outerRadius = 0.0265f,
            halfWidth = 0.0170f,
            segments = 14,
            r = oliveDarkR, g = oliveDarkG, b = oliveDarkB
        )
        // Puentes superior e inferior que unen el thumbhole al cuerpo trasero de la culata
        b.addBox(-0.016f, 0.016f, 0.042f, 0.060f, 0.066f, 0.172f, oliveR, oliveG, oliveB)
        b.addBox(-0.0155f, 0.0155f, -0.054f, -0.024f, 0.054f, 0.174f, oliveR, oliveG, oliveB)
        // Cuerpo principal trasero de la culata con recorte inferior característico de AWP
        b.addBox(-0.0175f, 0.0175f, -0.042f, 0.060f, 0.160f, 0.382f, oliveR, oliveG, oliveB)
        b.addBox(-0.0155f, 0.0155f, -0.072f, -0.040f, 0.258f, 0.382f, oliveDarkR, oliveDarkG, oliveDarkB)
        b.addBox(-0.013f, 0.013f, -0.076f, -0.066f, 0.268f, 0.376f, trimR, trimG, trimB)

        // Carrillera elevada ajustable sobre la culata (#3B423C / #1C1E21)
        b.addBox(-0.018f, 0.018f, 0.064f, 0.084f, 0.184f, 0.342f, oliveDarkR, oliveDarkG, oliveDarkB)
        b.addBox(-0.015f, 0.015f, 0.082f, 0.090f, 0.190f, 0.336f, rubberR, rubberG, rubberB)
        // Postes verticales y tornillo lateral de ajuste de carrillera
        b.addBox(-0.010f, 0.010f, 0.056f, 0.066f, 0.208f, 0.222f, steelR, steelG, steelB)
        b.addBox(-0.010f, 0.010f, 0.056f, 0.066f, 0.298f, 0.312f, steelR, steelG, steelB)
        b.addBox(0.0175f, 0.0235f, 0.032f, 0.048f, 0.236f, 0.252f, steelR, steelG, steelB)
        b.addBox(-0.0235f, -0.0175f, 0.032f, 0.048f, 0.236f, 0.252f, steelR, steelG, steelB)

        // Cantonera gruesa negra (#1C1E21) con espaciadores
        b.addBox(-0.0185f, 0.0185f, -0.078f, 0.064f, 0.382f, 0.392f, trimR, trimG, trimB)
        b.addBox(-0.0205f, 0.0205f, -0.084f, 0.066f, 0.392f, 0.416f, rubberR, rubberG, rubberB)

        // Guardamonte rectangular amplio + gatillo match
        b.addBox(-0.0085f, 0.0085f, -0.040f, -0.032f, -0.026f, 0.038f, trimR, trimG, trimB)
        b.addBox(-0.0085f, 0.0085f, -0.038f, 0.004f, -0.028f, -0.018f, trimR, trimG, trimB)
        b.addTiltedBlockZ(
            halfWidth = 0.003f,
            yTop = 0.002f,
            yBot = -0.028f,
            zTopFront = 0.000f,
            zTopBack = 0.008f,
            zBotFront = 0.006f,
            zBotBack = 0.013f,
            r = steelR, g = steelG, b = steelB
        )

        // 3. CERROJO METÁLICO CON MANETA LATERAL DE BOLA REDONDA Y CARGADOR CORTO
        // Cajón de mecanismos metálico plano superior (#26282E)
        b.addBox(-0.021f, 0.021f, 0.038f, 0.082f, -0.128f, 0.074f, barrelR, barrelG, barrelB)
        // Ventana de expulsión y cuerpo de cerrojo en +X
        b.addBox(0.0185f, 0.0235f, 0.048f, 0.074f, -0.088f, -0.012f, steelR, steelG, steelB)
        b.addCylinderZ(0f, 0.060f, 0.014f, 0.060f, 0.092f, 8, trimR, trimG, trimB)
        // Maneta de cerrojo lateral (+X) con bola redonda táctica característica de AWP
        b.addBox(0.020f, 0.042f, 0.048f, 0.058f, 0.032f, 0.044f, steelR, steelG, steelB)
        b.addBox(0.037f, 0.047f, 0.024f, 0.052f, 0.036f, 0.048f, steelR, steelG, steelB)
        // Bola redonda en el extremo de la maneta del cerrojo (construida con anillos escalonados)
        b.addCylinderZ(0.046f, 0.017f, 0.0115f, 0.036f, 0.054f, 10, rubberR, rubberG, rubberB)
        b.addCylinderZ(0.046f, 0.017f, 0.0085f, 0.032f, 0.058f, 10, trimR, trimG, trimB)

        // Cargador recto vertical corto que asoma bajo el receptor
        b.addBox(-0.018f, 0.018f, -0.010f, 0.006f, -0.096f, -0.028f, trimR, trimG, trimB)
        b.addBox(-0.0145f, 0.0145f, -0.044f, -0.008f, -0.092f, -0.032f, barrelR, barrelG, barrelB)
        b.addBox(-0.0165f, 0.0165f, -0.050f, -0.043f, -0.094f, -0.030f, rubberR, rubberG, rubberB)

        // 4. CAÑÓN MUY LARGO FLOTANTE (#26282E) Y FRENO DE BOCA CILÍNDRICO COMPACTO
        // Cañón largo recto de francotirador pesado (12 caras)
        b.addCylinderZ(0f, 0.060f, 0.0134f, -0.686f, -0.124f, 12, barrelR, barrelG, barrelB)
        // Collarín y bocacha / freno de boca cilíndrico compacto (muzzleOffset = 0, 0.060, -0.724)
        b.addCylinderZ(0f, 0.060f, 0.0160f, -0.690f, -0.680f, 12, trimR, trimG, trimB)
        b.addCylinderZ(0f, 0.060f, 0.0176f, -0.722f, -0.688f, 12, trimR, trimG, trimB)
        // Ranuras laterales del freno de boca cilíndrico + ánima frontal oscura
        b.addBox(-0.0184f, 0.0184f, 0.051f, 0.069f, -0.715f, -0.706f, darkR, darkG, darkB)
        b.addBox(-0.0184f, 0.0184f, 0.051f, 0.069f, -0.701f, -0.693f, darkR, darkG, darkB)
        b.addCylinderZ(0f, 0.060f, 0.0092f, -0.724f, -0.721f, 10, darkR, darkG, darkB)

        // 5. MIRA TELESCÓPICA (#1A1B1E / #2A2D32) MONTADA EN ALTO CON ANILLAS DOBLES, TORRETAS GRANDES Y CAMPANA CÓNICA
        // Riel superior elevado y anillas dobles robustas
        b.addBox(-0.014f, 0.014f, 0.082f, 0.094f, -0.120f, 0.064f, trimR, trimG, trimB)
        b.addBox(-0.0185f, 0.0185f, 0.092f, 0.132f, -0.092f, -0.064f, trimR, trimG, trimB)
        b.addBox(-0.0185f, 0.0185f, 0.092f, 0.132f, 0.018f, 0.046f, trimR, trimG, trimB)

        // Eje óptico elevado en Y = 0.122f con tubo hueco para lectura limpia en ADS
        val sightY = 0.122f
        // Campana ocular trasera
        b.addHollowTubeZ(0f, sightY, 0.0170f, 0.0225f, 0.052f, 0.122f, 12, scopeR, scopeG, scopeB)
        b.addHollowTubeZ(0f, sightY, 0.0170f, 0.0238f, 0.112f, 0.125f, 12, trimR, trimG, trimB)
        // Tubo principal largo
        b.addHollowTubeZ(0f, sightY, 0.0124f, 0.0172f, -0.150f, 0.054f, 12, scopeR, scopeG, scopeB)
        // Bloque central reforzado de torretas
        b.addBox(-0.0195f, 0.0195f, 0.103f, 0.141f, -0.046f, -0.008f, scopeR, scopeG, scopeB)

        // Campana frontal cónica escalonada hacia el objetivo delantero
        b.addHollowTubeZ(0f, sightY, 0.0155f, 0.0205f, -0.178f, -0.150f, 12, scopeR, scopeG, scopeB)
        b.addHollowTubeZ(0f, sightY, 0.0190f, 0.0248f, -0.214f, -0.178f, 12, scopeR, scopeG, scopeB)
        b.addHollowTubeZ(0f, sightY, 0.0225f, 0.0286f, -0.270f, -0.214f, 12, scopeR, scopeG, scopeB)
        b.addHollowTubeZ(0f, sightY, 0.0230f, 0.0296f, -0.274f, -0.260f, 12, trimR, trimG, trimB)

        // Torretas de ajuste centrales grandes (elevación superior, deriva derecha, paralaje izquierda)
        b.addCylinderY(0f, -0.027f, 0.0145f, 0.140f, 0.166f, 10, scopeR, scopeG, scopeB)
        b.addCylinderY(0f, -0.027f, 0.0154f, 0.154f, 0.163f, 10, trimR, trimG, trimB)
        b.addCylinderY(0f, -0.027f, 0.0125f, 0.165f, 0.169f, 10, steelR, steelG, steelB)
        b.addBox(0.018f, 0.042f, 0.110f, 0.134f, -0.039f, -0.015f, scopeR, scopeG, scopeB)
        b.addBox(0.035f, 0.044f, 0.112f, 0.132f, -0.037f, -0.017f, steelR, steelG, steelB)
        b.addBox(-0.041f, -0.018f, 0.110f, 0.134f, -0.039f, -0.015f, scopeR, scopeG, scopeB)
        b.addBox(-0.043f, -0.034f, 0.112f, 0.132f, -0.037f, -0.017f, steelR, steelG, steelB)

        // Retícula fina mil-dot para ADS limpio
        b.addBox(-0.0115f, -0.003f, sightY - 0.0008f, sightY + 0.0008f, -0.030f, -0.026f, darkR, darkG, darkB)
        b.addBox(0.003f, 0.0115f, sightY - 0.0008f, sightY + 0.0008f, -0.030f, -0.026f, darkR, darkG, darkB)
        b.addBox(-0.0008f, 0.0008f, sightY - 0.0115f, sightY - 0.003f, -0.030f, -0.026f, darkR, darkG, darkB)
        b.addBox(-0.0008f, 0.0008f, sightY + 0.003f, sightY + 0.0115f, -0.030f, -0.026f, darkR, darkG, darkB)
    }

    private fun buildMilitaryKnifeGeometry(b: VertexBuilder) {
        // Paleta exacta de referencia Cuchillo militar táctico
        // #1A1B1E (hoja táctica recta negra mate y lomo dentado)
        val bladeR = 0.102f
        val bladeG = 0.106f
        val bladeB = 0.118f
        // #C8CDD4 (filo plateado afilado y bisel de punta)
        val edgeR = 0.784f
        val edgeG = 0.804f
        val edgeB = 0.831f
        // #2C2F36 (bisel de acanaladura lateral fuller y rebordes metálicos)
        val fullerR = 0.173f
        val fullerG = 0.184f
        val fullerB = 0.212f
        // #121316 (guarda doble compacta, empuñadura cilíndrica y pomo ganchudo)
        val gripR = 0.071f
        val gripG = 0.075f
        val gripB = 0.086f
        // #22252A (anillos acanalados del mango y pasadores de pomo)
        val ribR = 0.133f
        val ribG = 0.145f
        val ribB = 0.165f
        // #0A0B0D (fondo oscuro de acanaladura fuller)
        val deepR = 0.039f
        val deepG = 0.043f
        val deepB = 0.051f

        // 1. POMO GANCHUDO CON ORIFICIO PARA CORDÓN (#121316)
        val handleCenterY = 0.022f
        // Collarín trasero del mango
        b.addCylinderZ(0f, handleCenterY, 0.0155f, 0.102f, 0.118f, 10, ribR, ribG, ribB)
        // Cuerpo del pomo ganchudo con orificio real para cordón (lanyard hole)
        b.addHollowRingYZ(
            cy = 0.012f,
            cz = 0.136f,
            innerRadius = 0.0068f,
            outerRadius = 0.0160f,
            halfWidth = 0.0085f,
            segments = 10,
            r = gripR, g = gripG, b = gripB
        )
        // Unión superior del pomo al mango
        b.addBox(-0.0095f, 0.0095f, 0.014f, 0.036f, 0.114f, 0.142f, gripR, gripG, gripB)
        // Pico ganchudo inferior-trasero del pomo
        b.addProfilePrismX(
            halfWidth = 0.0082f,
            yTop0 = 0.012f, zTop0 = 0.144f,
            yBot0 = -0.006f, zBot0 = 0.136f,
            yTop1 = -0.010f, zTop1 = 0.158f,
            yBot1 = -0.022f, zBot1 = 0.146f,
            r = gripR, g = gripG, b = gripB
        )

        // 2. EMPUÑADURA CILÍNDRICA ACANALADA EN NEGRO MATE (#121316)
        b.addCylinderZ(0f, handleCenterY, 0.0140f, -0.018f, 0.106f, 10, gripR, gripG, gripB)
        // 6 anillos acanalados antideslizantes a lo largo del mango
        var hz = -0.008f
        for (i in 0 until 6) {
            b.addCylinderZ(0f, handleCenterY, 0.0168f, hz, hz + 0.009f, 10, ribR, ribG, ribB)
            hz += 0.019f
        }

        // 3. GUARDA DOBLE COMPACTA (#121316)
        // Bloque central de guarda
        b.addBox(-0.012f, 0.012f, -0.004f, 0.048f, -0.032f, -0.016f, gripR, gripG, gripB)
        // Ala superior compacta inclinada ligeramente hacia adelante
        b.addTiltedBlockZ(
            halfWidth = 0.0095f,
            yTop = 0.059f,
            yBot = 0.044f,
            zTopFront = -0.036f,
            zTopBack = -0.021f,
            zBotFront = -0.032f,
            zBotBack = -0.017f,
            r = ribR, g = ribG, b = ribB
        )
        // Ala inferior compacta protectora de dedos
        b.addTiltedBlockZ(
            halfWidth = 0.0095f,
            yTop = 0.000f,
            yBot = -0.016f,
            zTopFront = -0.032f,
            zTopBack = -0.017f,
            zBotFront = -0.036f,
            zBotBack = -0.021f,
            r = ribR, g = ribG, b = ribB
        )

        // 4. HOJA TÁCTICA RECTA (#1A1B1E) CON FILO PLATEADO (#C8CDD4), FULLER, SIERRA Y MUESCA/GANCHO
        // Ricasso recto frente a la guarda
        b.addBox(-0.0042f, 0.0042f, 0.012f, 0.045f, -0.050f, -0.030f, bladeR, bladeG, bladeB)
        // Cuerpo principal recto de la hoja (#1A1B1E) hasta el inicio de la muesca/punta
        b.addBox(-0.0038f, 0.0038f, 0.012f, 0.045f, -0.186f, -0.048f, bladeR, bladeG, bladeB)

        // Acanaladura lateral (fuller) en ambos planos (-X y +X)
        b.addBox(-0.0046f, -0.0034f, 0.024f, 0.032f, -0.182f, -0.052f, fullerR, fullerG, fullerB)
        b.addBox(0.0034f, 0.0046f, 0.024f, 0.032f, -0.182f, -0.052f, fullerR, fullerG, fullerB)
        b.addBox(-0.0048f, -0.0039f, 0.0255f, 0.0305f, -0.178f, -0.056f, deepR, deepG, deepB)
        b.addBox(0.0039f, 0.0048f, 0.0255f, 0.0305f, -0.178f, -0.056f, deepR, deepG, deepB)

        // Lomo dentado tipo sierra a lo largo de la zona trasera-media del lomo superior
        var sz = -0.146f
        for (i in 0 until 6) {
            b.addProfilePrismX(
                halfWidth = 0.0028f,
                yTop0 = 0.051f, zTop0 = sz + 0.006f,
                yBot0 = 0.044f, zBot0 = sz + 0.010f,
                yTop1 = 0.051f, zTop1 = sz + 0.003f,
                yBot1 = 0.044f, zBot1 = sz,
                r = bladeR, g = bladeG, b = bladeB
            )
            sz += 0.016f
        }

        // Muesca / gancho cerca de la punta (diente gancho + rebaje en el lomo delantero)
        b.addProfilePrismX(
            halfWidth = 0.0032f,
            yTop0 = 0.049f, zTop0 = -0.186f,
            yBot0 = 0.034f, zBot0 = -0.186f,
            yTop1 = 0.048f, zTop1 = -0.198f,
            yBot1 = 0.033f, zBot1 = -0.193f,
            r = bladeR, g = bladeG, b = bladeB
        )
        // Tramo rebajado tras el gancho hacia el clip de la punta
        b.addProfilePrismX(
            halfWidth = 0.0030f,
            yTop0 = 0.035f, zTop0 = -0.193f,
            yBot0 = 0.012f, zBot0 = -0.186f,
            yTop1 = 0.036f, zTop1 = -0.224f,
            yBot1 = 0.013f, zBot1 = -0.224f,
            r = bladeR, g = bladeG, b = bladeB
        )
        // Punta bowie / spear afilada convergente (muzzleOffset = 0, 0.026, -0.272)
        b.addProfilePrismX(
            halfWidth = 0.0020f,
            yTop0 = 0.036f, zTop0 = -0.224f,
            yBot0 = 0.013f, zBot0 = -0.224f,
            yTop1 = 0.028f, zTop1 = -0.272f,
            yBot1 = 0.024f, zBot1 = -0.270f,
            r = bladeR, g = bladeG, b = bladeB
        )

        // Filo plateado afilado (#C8CDD4) continuo desde el frente de la guarda hasta la punta
        b.addBox(-0.0018f, 0.0018f, 0.006f, 0.013f, -0.224f, -0.048f, edgeR, edgeG, edgeB)
        b.addProfilePrismX(
            halfWidth = 0.0013f,
            yTop0 = 0.014f, zTop0 = -0.224f,
            yBot0 = 0.006f, zBot0 = -0.222f,
            yTop1 = 0.027f, zTop1 = -0.272f,
            yBot1 = 0.023f, zBot1 = -0.272f,
            r = edgeR, g = edgeG, b = edgeB
        )
        // Contraste plateado fino en el bisel superior de la punta y muesca
        b.addProfilePrismX(
            halfWidth = 0.0012f,
            yTop0 = 0.038f, zTop0 = -0.224f,
            yBot0 = 0.034f, zBot0 = -0.224f,
            yTop1 = 0.028f, zTop1 = -0.272f,
            yBot1 = 0.026f, zBot1 = -0.272f,
            r = edgeR, g = edgeG, b = edgeB
        )
    }

    private fun buildUziGeometry(b: VertexBuilder) {
        // Paleta exacta de referencia Subfusil Uzi
        // #1E2024 (receptor rectangular compacto metálico)
        val recR = 0.118f
        val recG = 0.125f
        val recB = 0.141f
        // #2A2D33 (nervaduras horizontales laterales, palanca de carga, orejas protectoras y tuerca)
        val trimR = 0.165f
        val trimG = 0.176f
        val trimB = 0.200f
        // #141518 (guardamanos delantero redondeado/ovalado y cachas estriadas negras)
        val matteR = 0.078f
        val matteG = 0.082f
        val matteB = 0.094f
        // #26282E (cañón expuesto corto y base de cargador)
        val barrelR = 0.149f
        val barrelG = 0.157f
        val barrelB = 0.180f
        // #5C626B (cargador metálico recto y ventana de expulsión)
        val magR = 0.361f
        val magG = 0.384f
        val magB = 0.420f
        // #1A1B1E (culata metálica plegable trasera con cantonera en L)
        val stockR = 0.102f
        val stockG = 0.106f
        val stockB = 0.118f
        // #0C0D0F (ánima, estriado profundo y ranuras)
        val darkR = 0.047f
        val darkG = 0.051f
        val darkB = 0.059f
        // #DCE4F0 (punto luminoso limpio del poste delantero para ADS)
        val sightDotR = 0.863f
        val sightDotG = 0.894f
        val sightDotB = 0.941f

        // 1. RECEPTOR RECTANGULAR COMPACTO (#1E2024 / #2A2D33)
        // Cajón metálico recto principal
        b.addBox(-0.024f, 0.024f, 0.020f, 0.080f, -0.174f, 0.096f, recR, recG, recB)
        // Tapa superior estampada del receptor
        b.addBox(-0.020f, 0.020f, 0.078f, 0.086f, -0.170f, 0.092f, trimR, trimG, trimB)
        // Carcasa inferior de disparador (entre la empuñadura central y el guardamanos)
        b.addBox(-0.020f, 0.020f, 0.010f, 0.022f, -0.098f, 0.068f, recR, recG, recB)

        // Nervaduras horizontales laterales en ambos lados (-X y +X)
        b.addBox(-0.0265f, -0.0235f, 0.054f, 0.062f, -0.158f, 0.082f, trimR, trimG, trimB)
        b.addBox(0.0235f, 0.0265f, 0.054f, 0.062f, -0.158f, 0.082f, trimR, trimG, trimB)
        b.addBox(-0.0265f, -0.0235f, 0.034f, 0.042f, -0.158f, 0.082f, trimR, trimG, trimB)
        b.addBox(0.0235f, 0.0265f, 0.034f, 0.042f, -0.158f, 0.082f, trimR, trimG, trimB)

        // Ventana de expulsión en lado derecho (+X) + selector izquierdo (-X)
        b.addBox(0.023f, 0.027f, 0.048f, 0.072f, -0.082f, -0.016f, magR, magG, magB)
        b.addBox(-0.027f, -0.023f, 0.024f, 0.032f, 0.012f, 0.032f, trimR, trimG, trimB)

        // Palanca de carga superior compacta (canal central despejado para lectura limpia en ADS)
        b.addBox(-0.014f, 0.014f, 0.086f, 0.094f, -0.048f, -0.014f, trimR, trimG, trimB)
        b.addBox(-0.016f, -0.006f, 0.093f, 0.100f, -0.044f, -0.018f, matteR, matteG, matteB)
        b.addBox(0.006f, 0.016f, 0.093f, 0.100f, -0.044f, -0.018f, matteR, matteG, matteB)

        // 2. GUARDAMANOS DELANTERO REDONDEADO/OVALADO NEGRO MATE (#141518) CON ESTRIADO FINO HORIZONTAL
        b.addBox(-0.0255f, 0.0255f, -0.002f, 0.022f, -0.172f, -0.068f, matteR, matteG, matteB)
        b.addBox(-0.0215f, 0.0215f, -0.010f, 0.000f, -0.168f, -0.072f, matteR, matteG, matteB)
        b.addBox(-0.0275f, 0.0275f, 0.004f, 0.018f, -0.164f, -0.076f, matteR, matteG, matteB)
        // Estriado fino horizontal en ambos costados del guardamanos
        b.addBox(-0.0285f, -0.0265f, 0.012f, 0.016f, -0.158f, -0.082f, trimR, trimG, trimB)
        b.addBox(0.0265f, 0.0285f, 0.012f, 0.016f, -0.158f, -0.082f, trimR, trimG, trimB)
        b.addBox(-0.0285f, -0.0265f, 0.004f, 0.008f, -0.158f, -0.082f, trimR, trimG, trimB)
        b.addBox(0.0265f, 0.0285f, 0.004f, 0.008f, -0.158f, -0.082f, trimR, trimG, trimB)

        // 3. CAÑÓN EXPUESTO CORTO (#26282E) Y TUERCA ESTRIADA COMPACTA
        // Tuerca estriada de sujeción del cañón al frente del receptor
        b.addCylinderZ(0f, 0.052f, 0.0205f, -0.204f, -0.174f, 10, trimR, trimG, trimB)
        b.addCylinderZ(0f, 0.052f, 0.0220f, -0.198f, -0.190f, 10, matteR, matteG, matteB)
        b.addCylinderZ(0f, 0.052f, 0.0220f, -0.184f, -0.177f, 10, matteR, matteG, matteB)
        // Cañón cilíndrico metálico corto expuesto (muzzleOffset = 0, 0.052, -0.294)
        b.addCylinderZ(0f, 0.052f, 0.0115f, -0.292f, -0.202f, 10, barrelR, barrelG, barrelB)
        b.addCylinderZ(0f, 0.052f, 0.0124f, -0.294f, -0.289f, 10, trimR, trimG, trimB)
        b.addCylinderZ(0f, 0.052f, 0.0078f, -0.295f, -0.292f, 8, darkR, darkG, darkB)

        // 4. EMPUÑADURA CENTRAL VERTICAL Y CARGADOR METÁLICO RECTO (#5C626B)
        // Empuñadura de pistola central (gripOffset = 0, -0.068, -0.026)
        b.addTiltedBlockZ(
            halfWidth = 0.017f,
            yTop = 0.016f,
            yBot = -0.108f,
            zTopFront = -0.054f,
            zTopBack = -0.002f,
            zBotFront = -0.046f,
            zBotBack = 0.004f,
            r = recR, g = recG, b = recB
        )
        // Cachas estriadas negras (#141518) sobre la empuñadura central + seguro de empuñadura trasero
        b.addTiltedBlockZ(
            halfWidth = 0.0195f,
            yTop = 0.004f,
            yBot = -0.098f,
            zTopFront = -0.048f,
            zTopBack = -0.007f,
            zBotFront = -0.041f,
            zBotBack = -0.002f,
            r = matteR, g = matteG, b = matteB
        )
        var ugY = -0.084f
        for (i in 0 until 4) {
            b.addBox(-0.0205f, 0.0205f, ugY, ugY + 0.006f, -0.045f, -0.004f, darkR, darkG, darkB)
            ugY += 0.022f
        }
        b.addBox(-0.009f, 0.009f, -0.042f, 0.006f, -0.005f, 0.007f, trimR, trimG, trimB)

        // Guardamonte compacto frente a la empuñadura central + gatillo
        b.addBox(-0.008f, 0.008f, -0.038f, -0.030f, -0.090f, -0.044f, recR, recG, recB)
        b.addBox(-0.008f, 0.008f, -0.036f, 0.014f, -0.092f, -0.082f, recR, recG, recB)
        b.addTiltedBlockZ(
            halfWidth = 0.0032f,
            yTop = 0.012f,
            yBot = -0.022f,
            zTopFront = -0.070f,
            zTopBack = -0.061f,
            zBotFront = -0.065f,
            zBotBack = -0.056f,
            r = trimR, g = trimG, b = trimB
        )

        // Cargador metálico recto (#5C626B) que asoma por debajo de la empuñadura central
        b.addTiltedBlockZ(
            halfWidth = 0.0125f,
            yTop = -0.106f,
            yBot = -0.232f,
            zTopFront = -0.045f,
            zTopBack = -0.008f,
            zBotFront = -0.035f,
            zBotBack = 0.002f,
            r = magR, g = magG, b = magB
        )
        // Base metálica oscura y refuerzo del cargador recto
        b.addTiltedBlockZ(
            halfWidth = 0.0145f,
            yTop = -0.231f,
            yBot = -0.240f,
            zTopFront = -0.037f,
            zTopBack = 0.004f,
            zBotFront = -0.036f,
            zBotBack = 0.005f,
            r = barrelR, g = barrelG, b = barrelB
        )

        // 5. CULATA METÁLICA PLEGABLE (#1A1B1E) CON VARILLAS ARTICULADAS Y CANTONERA EN "L"
        // Bisagra trasera del receptor
        b.addBox(-0.020f, 0.020f, 0.026f, 0.076f, 0.094f, 0.114f, trimR, trimG, trimB)
        // Primer tramo articulado superior
        b.addBox(-0.014f, 0.014f, 0.044f, 0.066f, 0.112f, 0.214f, stockR, stockG, stockB)
        // Articulación central de plegado
        b.addCylinderZ(0f, 0.052f, 0.016f, 0.204f, 0.224f, 8, trimR, trimG, trimB)
        // Varillas metálicas traseras descendentes hacia la cantonera en L
        b.addSlopedBeamZ(
            halfWidth = 0.013f,
            zStart = 0.216f,
            yStartBot = 0.040f,
            yStartTop = 0.062f,
            zEnd = 0.308f,
            yEndBot = 0.022f,
            yEndTop = 0.046f,
            r = stockR, g = stockG, b = stockB
        )
        // Tirante inferior de varilla articulada
        b.addSlopedBeamZ(
            halfWidth = 0.010f,
            zStart = 0.112f,
            yStartBot = 0.028f,
            yStartTop = 0.040f,
            zEnd = 0.308f,
            yEndBot = -0.036f,
            yEndTop = -0.022f,
            r = stockR, g = stockG, b = stockB
        )
        // Cantonera estrecha en forma de "L"
        b.addBox(-0.0155f, 0.0155f, -0.044f, 0.048f, 0.304f, 0.320f, stockR, stockG, stockB)
        b.addBox(-0.0155f, 0.0155f, 0.038f, 0.050f, 0.282f, 0.320f, trimR, trimG, trimB)

        // 6. MIRAS CON OREJAS PROTECTORAS TRASERA Y DELANTERA ALINEADAS EN ADS (SIGHT_Y = 0.108f)
        // Alza trasera con orejas protectoras laterales (z = 0.054..0.082)
        b.addBox(-0.016f, 0.016f, 0.084f, 0.096f, 0.054f, 0.082f, trimR, trimG, trimB)
        b.addBox(-0.017f, -0.0085f, 0.096f, 0.120f, 0.057f, 0.079f, recR, recG, recB)
        b.addBox(0.0085f, 0.017f, 0.096f, 0.120f, 0.057f, 0.079f, recR, recG, recB)

        // Mira delantera con orejas protectoras y poste limpio en Y = 0.108f (z = -0.168..-0.144)
        b.addBox(-0.013f, 0.013f, 0.084f, 0.095f, -0.168f, -0.144f, trimR, trimG, trimB)
        b.addBox(-0.0145f, -0.0075f, 0.095f, 0.119f, -0.165f, -0.147f, recR, recG, recB)
        b.addBox(0.0075f, 0.0145f, 0.095f, 0.119f, -0.165f, -0.147f, recR, recG, recB)
        b.addBox(-0.0020f, 0.0020f, 0.095f, 0.106f, -0.160f, -0.152f, matteR, matteG, matteB)
        b.addBox(-0.0022f, 0.0022f, 0.106f, 0.110f, -0.160f, -0.152f, sightDotR, sightDotG, sightDotB)
    }

    private fun buildCrossbowGeometry(b: VertexBuilder) {
        // Paleta compuesta negra con acento táctico amarillo en el canal
        val bodyR = 0.094f; val bodyG = 0.098f; val bodyB = 0.110f       // #18191C negro chasis
        val polyR = 0.133f; val polyG = 0.141f; val polyB = 0.157f       // #222428 polímero oscuro
        val limbR = 0.071f; val limbG = 0.075f; val limbB = 0.086f       // #121316 carbono negro palas
        val metalR = 0.196f; val metalG = 0.212f; val metalB = 0.239f    // #32363D aluminio anodizado
        val steelR = 0.451f; val steelG = 0.486f; val steelB = 0.541f    // #737C8A acero ejes y punta
        val stringR = 0.745f; val stringG = 0.773f; val stringB = 0.812f // #BEC5CF cuerda tensa
        val rubberR = 0.055f; val rubberG = 0.059f; val rubberB = 0.067f // #0E0F11 goma negra
        val yellowR = 0.949f; val yellowG = 0.776f; val yellowB = 0.118f // #F2C61E acento amarillo canal
        val fletchR = 0.922f; val fletchG = 0.690f; val fletchB = 0.102f // #EBB01A aletas flecha

        // 1. RECEPTOR, EMPUÑADURA Y CULATA HUECA (SKELETON HOLLOW STOCK)
        b.addBox(-0.020f, 0.020f, 0.012f, 0.052f, -0.145f, 0.092f, bodyR, bodyG, bodyB)
        b.addBox(-0.015f, 0.015f, 0.052f, 0.060f, -0.092f, 0.048f, metalR, metalG, metalB)
        // Empuñadura ergonómica negra y guardamonte
        b.addTiltedBlockZ(
            halfWidth = 0.0165f,
            yTop = 0.012f,
            yBot = -0.114f,
            zTopFront = 0.024f,
            zTopBack = 0.078f,
            zBotFront = 0.050f,
            zBotBack = 0.098f,
            r = polyR, g = polyG, b = polyB
        )
        b.addBox(-0.018f, 0.018f, -0.122f, -0.114f, 0.050f, 0.100f, rubberR, rubberG, rubberB)
        b.addBox(-0.008f, 0.008f, -0.040f, -0.032f, -0.020f, 0.026f, metalR, metalG, metalB)
        b.addBox(-0.008f, 0.008f, -0.038f, 0.012f, -0.022f, -0.013f, metalR, metalG, metalB)
        b.addTiltedBlockZ(
            halfWidth = 0.003f,
            yTop = 0.010f,
            yBot = -0.024f,
            zTopFront = -0.003f,
            zTopBack = 0.004f,
            zBotFront = 0.003f,
            zBotBack = 0.009f,
            r = steelR, g = steelG, b = steelB
        )

        // Culata hueca marcada (cuello superior, tirante inferior abierto y puntal medio diagonal)
        b.addBox(-0.015f, 0.015f, 0.026f, 0.050f, 0.092f, 0.340f, bodyR, bodyG, bodyB)
        // Carrillera negra sutil sobre tubo superior de culata hueca
        b.addBox(-0.017f, 0.017f, 0.048f, 0.056f, 0.180f, 0.312f, polyR, polyG, polyB)
        // Tirante inferior dejando amplio hueco interior (Y = -0.048..0.026 abierto entre z=0.11..0.32)
        b.addBox(-0.012f, 0.012f, -0.056f, -0.034f, 0.106f, 0.340f, polyR, polyG, polyB)
        // Puntal diagonal interior y refuerzo delantero de la culata hueca
        b.addBox(-0.014f, 0.014f, -0.044f, 0.032f, 0.092f, 0.112f, bodyR, bodyG, bodyB)
        b.addTiltedBlockZ(
            halfWidth = 0.010f,
            yTop = 0.030f,
            yBot = -0.044f,
            zTopFront = 0.244f,
            zTopBack = 0.264f,
            zBotFront = 0.278f,
            zBotBack = 0.298f,
            r = metalR, g = metalG, b = metalB
        )
        // Cantonera trasera acolchada negra
        b.addBox(-0.018f, 0.018f, -0.062f, 0.056f, 0.338f, 0.360f, rubberR, rubberG, rubberB)

        // 2. RIEL GUÍA CON ACENTO AMARILLO EN EL CANAL, GUARDAMANOS VENTILADO Y ESTRIBO FRONTAL
        // Cuerpo superior del riel guía (-Z hasta el puente)
        b.addBox(-0.018f, 0.018f, 0.022f, 0.048f, -0.456f, -0.145f, bodyR, bodyG, bodyB)
        // Acento amarillo vivo recorriendo ambos bordes del canal de la flecha
        b.addBox(-0.0185f, -0.0085f, 0.048f, 0.057f, -0.452f, -0.095f, yellowR, yellowG, yellowB)
        b.addBox(0.0085f, 0.0185f, 0.048f, 0.057f, -0.452f, -0.095f, yellowR, yellowG, yellowB)
        // Fondo interno del canal para contraste con la flecha
        b.addBox(-0.0085f, 0.0085f, 0.046f, 0.051f, -0.452f, -0.095f, rubberR, rubberG, rubberB)

        // Guardamanos ventilado delantero (ranuras laterales abiertas entre pilares)
        // Barra inferior del guardamanos y tope de mano
        b.addBox(-0.016f, 0.016f, -0.026f, -0.012f, -0.326f, -0.148f, polyR, polyG, polyB)
        b.addBox(-0.017f, 0.017f, -0.036f, -0.024f, -0.324f, -0.304f, rubberR, rubberG, rubberB)
        // Costillas verticales ventiladas (dejan ventanas de ventilación reales en +/-X)
        b.addBox(-0.0185f, 0.0185f, -0.014f, 0.024f, -0.324f, -0.302f, metalR, metalG, metalB)
        b.addBox(-0.0185f, 0.0185f, -0.014f, 0.024f, -0.278f, -0.260f, polyR, polyG, polyB)
        b.addBox(-0.0185f, 0.0185f, -0.014f, 0.024f, -0.234f, -0.216f, polyR, polyG, polyB)
        b.addBox(-0.0185f, 0.0185f, -0.014f, 0.024f, -0.190f, -0.168f, metalR, metalG, metalB)
        // Nervio central interno fino tras las ranuras de ventilación
        b.addBox(-0.008f, 0.008f, -0.012f, 0.022f, -0.318f, -0.156f, rubberR, rubberG, rubberB)

        // Puente frontal (riser) negro para palas y estribo frontal prominente
        b.addBox(-0.056f, 0.056f, 0.016f, 0.056f, -0.456f, -0.408f, metalR, metalG, metalB)
        // Estribo frontal inclinado hacia adelante (debajo del canal de la flecha)
        b.addBeamSegment(-0.032f, 0.022f, -0.452f, -0.042f, -0.024f, -0.520f, 0.0052f, 0.0052f, polyR, polyG, polyB)
        b.addBeamSegment(0.032f, 0.022f, -0.452f, 0.042f, -0.024f, -0.520f, 0.0052f, 0.0052f, polyR, polyG, polyB)
        b.addBeamSegment(-0.042f, -0.024f, -0.520f, 0.042f, -0.024f, -0.520f, 0.0055f, 0.0055f, rubberR, rubberG, rubberB)

        // 3. PALAS COMPUESTAS DOBLES, POLEAS Y CUERDA TENSA
        b.addBeamSegment(-0.050f, 0.050f, -0.428f, -0.158f, 0.050f, -0.390f, 0.0095f, 0.0055f, limbR, limbG, limbB)
        b.addBeamSegment(-0.158f, 0.050f, -0.390f, -0.244f, 0.050f, -0.292f, 0.0085f, 0.0050f, limbR, limbG, limbB)
        b.addBeamSegment(-0.050f, 0.024f, -0.428f, -0.158f, 0.024f, -0.390f, 0.0095f, 0.0055f, limbR, limbG, limbB)
        b.addBeamSegment(-0.158f, 0.024f, -0.390f, -0.244f, 0.024f, -0.292f, 0.0085f, 0.0050f, limbR, limbG, limbB)

        b.addBeamSegment(0.050f, 0.050f, -0.428f, 0.158f, 0.050f, -0.390f, 0.0095f, 0.0055f, limbR, limbG, limbB)
        b.addBeamSegment(0.158f, 0.050f, -0.390f, 0.244f, 0.050f, -0.292f, 0.0085f, 0.0050f, limbR, limbG, limbB)
        b.addBeamSegment(0.050f, 0.024f, -0.428f, 0.158f, 0.024f, -0.390f, 0.0095f, 0.0055f, limbR, limbG, limbB)
        b.addBeamSegment(0.158f, 0.024f, -0.390f, 0.244f, 0.024f, -0.292f, 0.0085f, 0.0050f, limbR, limbG, limbB)

        // Poleas compuestas negras con eje metálico visible
        b.addCylinderY(-0.244f, -0.292f, 0.027f, 0.018f, 0.056f, 10, metalR, metalG, metalB)
        b.addCylinderY(-0.244f, -0.292f, 0.011f, 0.015f, 0.059f, 8, steelR, steelG, steelB)
        b.addCylinderY(0.244f, -0.292f, 0.027f, 0.018f, 0.056f, 10, metalR, metalG, metalB)
        b.addCylinderY(0.244f, -0.292f, 0.011f, 0.015f, 0.059f, 8, steelR, steelG, steelB)

        // Cuerda tensa en V enganchada al fiador trasero (y = 0.054f) y cables secundarios
        b.addBeamSegment(-0.244f, 0.054f, -0.292f, 0f, 0.054f, -0.092f, 0.0022f, 0.0022f, stringR, stringG, stringB)
        b.addBeamSegment(0.244f, 0.054f, -0.292f, 0f, 0.054f, -0.092f, 0.0022f, 0.0022f, stringR, stringG, stringB)
        b.addBeamSegment(-0.244f, 0.028f, -0.292f, 0f, 0.028f, -0.340f, 0.0018f, 0.0018f, polyR, polyG, polyB)
        b.addBeamSegment(0.244f, 0.028f, -0.292f, 0f, 0.028f, -0.340f, 0.0018f, 0.0018f, polyR, polyG, polyB)

        // 4. FLECHA / VIROTE CARGADO SOBRE EL CANAL AMARILLO (punta muzzleOffset = 0, 0.056, -0.490)
        b.addCylinderZ(0f, 0.056f, 0.0046f, -0.456f, -0.092f, 8, limbR, limbG, limbB)
        b.addBox(-0.0012f, 0.0012f, 0.056f, 0.068f, -0.148f, -0.098f, fletchR, fletchG, fletchB)
        b.addBox(-0.011f, -0.002f, 0.051f, 0.055f, -0.148f, -0.098f, fletchR, fletchG, fletchB)
        b.addBox(0.002f, 0.011f, 0.051f, 0.055f, -0.148f, -0.098f, fletchR, fletchG, fletchB)
        b.addTaperedBoxZ(
            zBack = -0.454f, backHalfWidth = 0.0075f, backMinY = 0.049f, backMaxY = 0.063f,
            zFront = -0.490f, frontHalfWidth = 0.0012f, frontMinY = 0.055f, frontMaxY = 0.057f,
            r = steelR, g = steelG, b = steelB
        )

        // 5. MIRA TELESCÓPICA x2 COMPACTA EN NEGRO MATE (CROSSBOW_SIGHT_Y = 0.112f)
        val sightY = 0.112f
        // Puente Picatinny elevado y pedestales inferiores bajo el tubo (no obstruyen el eje óptico)
        b.addBox(-0.013f, 0.013f, 0.060f, 0.084f, -0.074f, 0.036f, metalR, metalG, metalB)
        b.addBox(-0.012f, 0.012f, 0.082f, 0.097f, -0.056f, -0.036f, polyR, polyG, polyB)
        b.addBox(-0.012f, 0.012f, 0.082f, 0.097f, 0.004f, 0.024f, polyR, polyG, polyB)
        b.addHollowTubeZ(0f, sightY, 0.0162f, 0.0198f, -0.056f, -0.036f, 12, polyR, polyG, polyB)
        b.addHollowTubeZ(0f, sightY, 0.0162f, 0.0198f, 0.004f, 0.024f, 12, polyR, polyG, polyB)

        // Campana ocular trasera hueca con anillo amarillo de ajuste x2
        b.addHollowTubeZ(0f, sightY, 0.0155f, 0.0205f, 0.032f, 0.088f, 12, bodyR, bodyG, bodyB)
        b.addHollowTubeZ(0f, sightY, 0.0155f, 0.0218f, 0.078f, 0.090f, 12, metalR, metalG, metalB)
        b.addHollowTubeZ(0f, sightY, 0.0156f, 0.0214f, 0.034f, 0.042f, 12, yellowR, yellowG, yellowB)
        // Tubo principal hueco
        b.addHollowTubeZ(0f, sightY, 0.0124f, 0.0164f, -0.074f, 0.034f, 12, bodyR, bodyG, bodyB)
        // Campana frontal cónica escalonada del objetivo x2
        b.addHollowTubeZ(0f, sightY, 0.0160f, 0.0205f, -0.096f, -0.072f, 12, bodyR, bodyG, bodyB)
        b.addHollowTubeZ(0f, sightY, 0.0185f, 0.0238f, -0.128f, -0.096f, 12, bodyR, bodyG, bodyB)
        b.addHollowTubeZ(0f, sightY, 0.0188f, 0.0248f, -0.132f, -0.122f, 12, metalR, metalG, metalB)

        // Collar hueco y torretas tácticas de la mira x2 (elevación superior y deriva derecha)
        b.addHollowTubeZ(0f, sightY, 0.0124f, 0.0186f, -0.026f, -0.002f, 12, bodyR, bodyG, bodyB)
        b.addCylinderY(0f, -0.014f, 0.0105f, 0.128f, 0.146f, 10, polyR, polyG, polyB)
        b.addCylinderY(0f, -0.014f, 0.0112f, 0.139f, 0.144f, 10, steelR, steelG, steelB)
        b.addBox(0.016f, 0.033f, 0.104f, 0.120f, -0.022f, -0.006f, polyR, polyG, polyB)
        b.addBox(0.028f, 0.035f, 0.106f, 0.118f, -0.020f, -0.008f, steelR, steelG, steelB)

        // Retícula fina abierta dentro del tubo para lectura limpia en ADS x2
        b.addBox(-0.0105f, -0.0030f, sightY - 0.0007f, sightY + 0.0007f, -0.018f, -0.014f, rubberR, rubberG, rubberB)
        b.addBox(0.0030f, 0.0105f, sightY - 0.0007f, sightY + 0.0007f, -0.018f, -0.014f, rubberR, rubberG, rubberB)
        b.addBox(-0.0007f, 0.0007f, sightY - 0.0105f, sightY - 0.0030f, -0.018f, -0.014f, rubberR, rubberG, rubberB)
        b.addBox(-0.0007f, 0.0007f, sightY + 0.0030f, sightY + 0.0105f, -0.018f, -0.014f, rubberR, rubberG, rubberB)
        b.addBox(-0.0010f, 0.0010f, sightY - 0.0010f, sightY + 0.0010f, -0.018f, -0.014f, yellowR, yellowG, yellowB)
    }

    private fun buildArrowBoltGeometry(b: VertexBuilder) {
        // Virote/flecha en vuelo alineado a -Z (punta en -0.24, cola en +0.24)
        val shaftR = 0.110f; val shaftG = 0.122f; val shaftB = 0.138f
        val steelR = 0.784f; val steelG = 0.824f; val steelB = 0.878f
        val fletchR = 0.941f; val fletchG = 0.306f; val fletchB = 0.180f

        b.addCylinderZ(0f, 0f, 0.0075f, -0.18f, 0.24f, 8, shaftR, shaftG, shaftB)
        // Punta metálica visible
        b.addTaperedBoxZ(
            zBack = -0.175f, backHalfWidth = 0.016f, backMinY = -0.012f, backMaxY = 0.012f,
            zFront = -0.265f, frontHalfWidth = 0.0015f, frontMinY = -0.0015f, frontMaxY = 0.0015f,
            r = steelR, g = steelG, b = steelB
        )
        // Aletas estabilizadoras luminosas
        b.addBox(-0.002f, 0.002f, 0.005f, 0.024f, 0.14f, 0.23f, fletchR, fletchG, fletchB)
        b.addBox(-0.022f, -0.004f, -0.006f, 0.002f, 0.14f, 0.23f, fletchR, fletchG, fletchB)
        b.addBox(0.004f, 0.022f, -0.006f, 0.002f, 0.14f, 0.23f, fletchR, fletchG, fletchB)
    }

    private fun buildAa12Geometry(b: VertexBuilder) {
        // AA-12 Incendiaria (cuerpo/rig principal, estilo bloque/voxel limpio)
        // Paleta negro mate monobloque, cantonera clara texturizada, cañón/cerrojo plateados y miras metálicas
        val matteR = 0.082f; val matteG = 0.085f; val matteB = 0.094f
        val bodyTrimR = 0.118f; val bodyTrimG = 0.123f; val bodyTrimB = 0.136f
        val deepR = 0.044f; val deepG = 0.047f; val deepB = 0.054f
        val padLightR = 0.565f; val padLightG = 0.584f; val padLightB = 0.616f
        val padRibR = 0.420f; val padRibG = 0.438f; val padRibB = 0.468f
        val markR = 0.475f; val markG = 0.500f; val markB = 0.540f
        val gripRoughR = 0.138f; val gripRoughG = 0.144f; val gripRoughB = 0.158f
        val silverR = 0.745f; val silverG = 0.772f; val silverB = 0.812f
        val silverShadeR = 0.560f; val silverShadeG = 0.588f; val silverShadeB = 0.630f
        val sightMetalR = 0.295f; val sightMetalG = 0.312f; val sightMetalB = 0.340f
        val sightPostR = 0.865f; val sightPostG = 0.892f; val sightPostB = 0.935f

        // 1. CUERPO Y CULATA MONOBLOQUE NEGRO MATE CONTINUO
        // Cajón monolítico continuo desde el receptor delantero hasta la transición a culata
        b.addBox(-0.024f, 0.024f, 0.006f, 0.086f, -0.142f, 0.148f, matteR, matteG, matteB)
        b.addBox(-0.0252f, 0.0252f, 0.014f, 0.044f, -0.140f, 0.144f, bodyTrimR, bodyTrimG, bodyTrimB)
        // Lomo superior continuo del monobloque
        b.addBox(-0.020f, 0.020f, 0.084f, 0.092f, -0.360f, 0.354f, matteR, matteG, matteB)
        // Culata monobloque continua en perfil negro mate con inclinación trasera recta
        b.addTaperedBoxZ(
            zBack = 0.354f, backHalfWidth = 0.0225f, backMinY = -0.064f, backMaxY = 0.085f,
            zFront = 0.144f, frontHalfWidth = 0.024f, frontMinY = 0.006f, frontMaxY = 0.086f,
            r = matteR, g = matteG, b = matteB
        )
        // Nervio inferior continuo de la culata hacia la empuñadura
        b.addSlopedBeamZ(
            halfWidth = 0.0185f,
            zStart = 0.082f, yStartBot = -0.014f, yStartTop = 0.010f,
            zEnd = 0.352f, yEndBot = -0.064f, yEndTop = -0.036f,
            r = bodyTrimR, g = bodyTrimG, b = bodyTrimB
        )

        // Cantonera trasera clara y texturizada (estrías horizontales + borde biselado)
        b.addBox(-0.0235f, 0.0235f, -0.067f, 0.086f, 0.354f, 0.372f, padLightR, padLightG, padLightB)
        b.addBox(-0.0225f, 0.0225f, -0.066f, 0.085f, 0.372f, 0.380f, padRibR, padRibG, padRibB)
        var py = -0.056f
        for (i in 0 until 7) {
            b.addBox(-0.0242f, 0.0242f, py, py + 0.008f, 0.368f, 0.381f, padLightR, padLightG, padLightB)
            py += 0.020f
        }

        // Detalle lateral discreto "AA 12" en relieve voxel sobre ambos lados (-X y +X)
        addAa12LateralEmblem(b, xFace = -0.0244f, signX = -1f, yBase = 0.030f, zCenter = 0.072f, r = markR, g = markG, bCol = markB)
        addAa12LateralEmblem(b, xFace = 0.0244f, signX = 1f, yBase = 0.030f, zCenter = 0.072f, r = markR, g = markG, bCol = markB)

        // Pozo del cargador (anchor de recarga reloadPivot = 0, -0.008, -0.086)
        b.addBox(-0.020f, 0.020f, -0.012f, 0.010f, -0.114f, -0.058f, bodyTrimR, bodyTrimG, bodyTrimB)
        b.addBox(-0.017f, 0.017f, -0.014f, -0.004f, -0.109f, -0.063f, deepR, deepG, deepB)

        // 2. VENTANA DE EXPULSIÓN Y CERROJO PLATEADO EN EL RECEPTOR (+X prominente y ranura lateral -X)
        // Marco de ventana + fondo oscuro + cerrojo metálico plateado + maneta de carga
        b.addBox(0.0225f, 0.0258f, 0.044f, 0.076f, -0.082f, 0.006f, deepR, deepG, deepB)
        b.addBox(0.0235f, 0.0272f, 0.048f, 0.071f, -0.074f, -0.006f, silverR, silverG, silverB)
        b.addBox(0.0255f, 0.0285f, 0.055f, 0.065f, -0.062f, -0.024f, silverShadeR, silverShadeG, silverShadeB)
        // Maneta lateral plateada del cerrojo (+X y guía en -X visible en 1P)
        b.addBox(0.026f, 0.039f, 0.052f, 0.062f, -0.024f, -0.010f, silverR, silverG, silverB)
        b.addBox(-0.0275f, -0.0235f, 0.054f, 0.068f, -0.058f, 0.002f, deepR, deepG, deepB)
        b.addBox(-0.0285f, -0.0245f, 0.056f, 0.066f, -0.052f, -0.018f, silverR, silverG, silverB)
        b.addBox(-0.036f, -0.026f, 0.054f, 0.064f, -0.024f, -0.011f, silverR, silverG, silverB)

        // 3. EMPUÑADURA Y GUARDAMONTE METÁLICO ENVOLVENTE CONECTADO A LA EMPUÑADURA
        b.addTiltedBlockZ(
            halfWidth = 0.0175f,
            yTop = 0.010f,
            yBot = -0.116f,
            zTopFront = 0.022f,
            zTopBack = 0.072f,
            zBotFront = 0.056f,
            zBotBack = 0.106f,
            r = matteR, g = matteG, b = matteB
        )
        // Panel rugoso de agarre en la empuñadura
        b.addTiltedBlockZ(
            halfWidth = 0.0192f,
            yTop = -0.018f,
            yBot = -0.104f,
            zTopFront = 0.034f,
            zTopBack = 0.070f,
            zBotFront = 0.059f,
            zBotBack = 0.098f,
            r = gripRoughR, g = gripRoughG, b = gripRoughB
        )
        // Guardamonte metálico envolvente conectado desde el receptor hasta la empuñadura
        b.addBox(-0.0105f, 0.0105f, -0.044f, 0.008f, -0.034f, -0.023f, silverShadeR, silverShadeG, silverShadeB)
        b.addBox(-0.0105f, 0.0105f, -0.046f, -0.035f, -0.034f, 0.034f, silverShadeR, silverShadeG, silverShadeB)
        b.addSlopedBeamZ(
            halfWidth = 0.0105f,
            zStart = 0.028f, yStartBot = -0.046f, yStartTop = -0.035f,
            zEnd = 0.054f, yEndBot = -0.068f, yEndTop = -0.052f,
            r = silverShadeR, g = silverShadeG, b = silverShadeB
        )
        b.addBox(-0.0115f, 0.0115f, -0.074f, -0.048f, 0.040f, 0.058f, bodyTrimR, bodyTrimG, bodyTrimB)
        // Disparador metálico curvo dentro del guardamonte
        b.addTiltedBlockZ(
            halfWidth = 0.0032f,
            yTop = 0.006f,
            yBot = -0.026f,
            zTopFront = -0.006f,
            zTopBack = 0.004f,
            zBotFront = 0.000f,
            zBotBack = 0.010f,
            r = silverR, g = silverG, b = silverB
        )

        // 4. GUARDAMANOS CON TEXTURA RUGOSA LATERAL Y CAÑÓN CILÍNDRICO METÁLICO PLATEADO SOBRESALIENTE
        b.addBox(-0.023f, 0.023f, 0.008f, 0.084f, -0.366f, -0.142f, matteR, matteG, matteB)
        b.addBox(-0.0195f, 0.0195f, -0.002f, 0.010f, -0.356f, -0.146f, bodyTrimR, bodyTrimG, bodyTrimB)
        // Textura rugosa lateral (relieves y canales antideslizantes en -X y +X)
        var hz = -0.348f
        for (i in 0 until 8) {
            b.addBox(-0.0258f, -0.0225f, 0.016f, 0.074f, hz, hz + 0.013f, gripRoughR, gripRoughG, gripRoughB)
            b.addBox(0.0225f, 0.0258f, 0.016f, 0.074f, hz, hz + 0.013f, gripRoughR, gripRoughG, gripRoughB)
            b.addBox(-0.0246f, -0.0225f, 0.024f, 0.066f, hz + 0.013f, hz + 0.024f, deepR, deepG, deepB)
            b.addBox(0.0225f, 0.0246f, 0.024f, 0.066f, hz + 0.013f, hz + 0.024f, deepR, deepG, deepB)
            hz += 0.025f
        }
        // Tope de agarre inferior bajo el guardamanos (centrado en gripOffsetZ = -0.228f)
        b.addBox(-0.014f, 0.014f, -0.014f, 0.000f, -0.256f, -0.200f, deepR, deepG, deepB)
        // Tapa frontal y collarín metálico donde emerge el cañón plateado
        b.addBox(-0.0245f, 0.0245f, 0.008f, 0.085f, -0.374f, -0.365f, bodyTrimR, bodyTrimG, bodyTrimB)
        b.addCylinderZ(0f, 0.058f, 0.0205f, -0.392f, -0.372f, 12, sightMetalR, sightMetalG, sightMetalB)

        // Cañón cilíndrico metálico plateado sobresaliendo claramente (muzzleOffset = 0, 0.058, -0.585)
        b.addCylinderZ(0f, 0.058f, 0.0162f, -0.582f, -0.372f, 14, silverR, silverG, silverB)
        b.addCylinderZ(0f, 0.058f, 0.0176f, -0.585f, -0.570f, 14, silverShadeR, silverShadeG, silverShadeB)
        b.addCylinderZ(0f, 0.058f, 0.0112f, -0.5865f, -0.581f, 12, deepR, deepG, deepB)

        // 5. MIRAS METÁLICAS: ALZA TRASERA ALTA CALADA Y GUION DELANTERO (SIN MIRA TELESCÓPICA, AA12_SIGHT_Y = 0.122f)
        val sightY = 0.122f
        // Alza trasera alta calada en metal gris acero (z = 0.052..0.086)
        b.addBox(-0.0185f, 0.0185f, 0.090f, 0.104f, 0.052f, 0.086f, sightMetalR, sightMetalG, sightMetalB)
        // Alas protectoras laterales altas + arco calado dejando ventana central limpia a Y = 0.122f
        b.addBox(-0.0195f, -0.0105f, 0.104f, 0.140f, 0.055f, 0.083f, sightMetalR, sightMetalG, sightMetalB)
        b.addBox(0.0105f, 0.0195f, 0.104f, 0.140f, 0.055f, 0.083f, sightMetalR, sightMetalG, sightMetalB)
        // Aro interior diopter/calado
        b.addBox(-0.0105f, -0.0068f, 0.106f, 0.135f, 0.060f, 0.078f, silverShadeR, silverShadeG, silverShadeB)
        b.addBox(0.0068f, 0.0105f, 0.106f, 0.135f, 0.060f, 0.078f, silverShadeR, silverShadeG, silverShadeB)
        b.addBox(-0.012f, 0.012f, 0.132f, 0.138f, 0.060f, 0.078f, silverShadeR, silverShadeG, silverShadeB)
        b.addBox(-0.012f, 0.012f, 0.104f, 0.110f, 0.060f, 0.078f, silverShadeR, silverShadeG, silverShadeB)

        // Guion delantero metálico alto con orejetas protectoras (z = -0.354..-0.330, Y = 0.122f)
        b.addBox(-0.0145f, 0.0145f, 0.090f, 0.105f, -0.354f, -0.330f, sightMetalR, sightMetalG, sightMetalB)
        b.addBox(-0.015f, -0.0085f, 0.105f, 0.136f, -0.351f, -0.333f, sightMetalR, sightMetalG, sightMetalB)
        b.addBox(0.0085f, 0.015f, 0.105f, 0.136f, -0.351f, -0.333f, sightMetalR, sightMetalG, sightMetalB)
        b.addBox(-0.0022f, 0.0022f, 0.105f, sightY - 0.003f, -0.346f, -0.338f, silverShadeR, silverShadeG, silverShadeB)
        b.addBox(-0.0024f, 0.0024f, sightY - 0.003f, sightY + 0.002f, -0.346f, -0.338f, sightPostR, sightPostG, sightPostB)
    }

    private fun buildAa12DrumGeometry(b: VertexBuilder) {
        // Tambor incendiario separado (origen local en reloadPivotOffset = (0, -0.008, -0.086))
        // Centro del tambor en y = -0.048f para ser completamente legible en 1P y 3P
        val drumBlackR = 0.088f; val drumBlackG = 0.092f; val drumBlackB = 0.102f
        val drumRimR = 0.142f; val drumRimG = 0.148f; val drumRimB = 0.162f
        val copperR = 0.805f; val copperG = 0.490f; val copperB = 0.195f
        val orangeR = 0.955f; val orangeG = 0.375f; val orangeB = 0.085f
        val silverR = 0.680f; val silverG = 0.708f; val silverB = 0.748f

        val cy = -0.048f
        // Cuello de inserción al pozo del receptor
        b.addBox(-0.016f, 0.016f, -0.012f, 0.020f, -0.020f, 0.020f, drumRimR, drumRimG, drumRimB)
        // Cuerpo cilíndrico negro mate del tambor + tapas delantera y trasera biseladas
        b.addCylinderZ(0f, cy, 0.046f, -0.030f, 0.030f, 16, drumBlackR, drumBlackG, drumBlackB)
        b.addCylinderZ(0f, cy, 0.0535f, -0.034f, -0.022f, 16, drumRimR, drumRimG, drumRimB)
        b.addCylinderZ(0f, cy, 0.0535f, 0.022f, 0.034f, 16, drumRimR, drumRimG, drumRimB)
        // Cubo central metálico y eje delantero/trasero
        b.addCylinderZ(0f, cy, 0.018f, -0.038f, 0.038f, 12, silverR, silverG, silverB)
        b.addCylinderZ(0f, cy, 0.011f, -0.041f, 0.041f, 10, drumBlackR, drumBlackG, drumBlackB)

        // Anillo perimetral de 12 cartuchos incendiarios cobrizos/anaranjados visibles en 1P y 3P
        val shellRingRadius = 0.0415f
        val twoPi = 6.28318530718
        for (i in 0 until 12) {
            val ang = (i.toDouble() / 12.0) * twoPi
            val sx = cos(ang).toFloat() * shellRingRadius
            val sy = cy + sin(ang).toFloat() * shellRingRadius
            // Base cobriza hacia atrás (+Z) y vaina naranja incendiaria visible en el perímetro exterior
            b.addCylinderZ(sx, sy, 0.0088f, 0.004f, 0.0365f, 8, copperR, copperG, copperB)
            b.addCylinderZ(sx, sy, 0.0088f, -0.0365f, 0.004f, 8, orangeR, orangeG, orangeB)
            // Resalte radial exterior en el borde del tambor para lectura nítida en silueta lateral 1P/3P
            val rx = cos(ang).toFloat() * 0.051f
            val ry = cy + sin(ang).toFloat() * 0.051f
            b.addBox(rx - 0.0045f, rx + 0.0045f, ry - 0.0045f, ry + 0.0045f, -0.020f, 0.010f, orangeR, orangeG, orangeB)
            b.addBox(rx - 0.0045f, rx + 0.0045f, ry - 0.0045f, ry + 0.0045f, 0.010f, 0.022f, copperR, copperG, copperB)
        }
    }

    private fun addAa12LateralEmblem(
        b: VertexBuilder,
        xFace: Float,
        signX: Float,
        yBase: Float,
        zCenter: Float,
        r: Float,
        g: Float,
        bCol: Float
    ) {
        // Matriz 3x5 discreta "AA 12" orientada izquierda-a-derecha según el lateral (+/-X)
        val pxW = 0.0024f
        val pxH = 0.0026f
        val minX = if (signX < 0f) xFace - 0.0012f else xFace
        val maxX = if (signX < 0f) xFace else xFace + 0.0012f
        // En +X, izquierda->derecha avanza hacia +Z; en -X, avanza hacia -Z
        val dirZ = if (signX > 0f) 1f else -1f
        val totalCols = 17
        val startZ = zCenter - dirZ * (totalCols * pxW * 0.5f)

        // Patrones de 5 filas (fila 0 = arriba, fila 4 = abajo) x 3 columnas por glifo
        // 'A'=0, ' '=1, '1'=2, '2'=3
        val glyphOrder = intArrayOf(0, 0, 1, 2, 3)
        var cursorCol = 0
        for (gIdx in 0 until glyphOrder.size) {
            val glyph = glyphOrder[gIdx]
            if (glyph == 1) {
                cursorCol += 2
                continue
            }
            for (row in 0 until 5) {
                for (col in 0 until 3) {
                    val lit = when (glyph) {
                        0 -> (row == 0 && col == 1) || (row == 2) || (row > 0 && (col == 0 || col == 2))
                        2 -> (col == 1) || (row == 0 && col == 0) || (row == 4)
                        else -> (row == 0) || (row == 2) || (row == 4) || (row == 1 && col == 2) || (row == 3 && col == 0)
                    }
                    if (lit) {
                        val c = cursorCol + col
                        val z0 = startZ + dirZ * (c * pxW)
                        val z1 = startZ + dirZ * ((c + 1) * pxW)
                        val zMin = if (z0 < z1) z0 else z1
                        val zMax = if (z0 < z1) z1 else z0
                        val yTop = yBase + (5 - row) * pxH
                        val yBot = yBase + (4 - row) * pxH
                        b.addBox(minX, maxX, yBot, yTop, zMin, zMax, r, g, bCol)
                    }
                }
            }
            cursorCol += 4
        }
    }

    private fun buildScorpionEvo3Geometry(b: VertexBuilder) {
        // Paleta CZ Scorpion EVO 3 (negro mate compacto + rieles grafito + acero metálico + acento rojo selector)
        val polyR = 0.100f; val polyG = 0.104f; val polyB = 0.116f
        val trimR = 0.155f; val trimG = 0.162f; val trimB = 0.178f
        val railR = 0.205f; val railG = 0.214f; val railB = 0.236f
        val matteR = 0.072f; val matteG = 0.076f; val matteB = 0.086f
        val deepR = 0.044f; val deepG = 0.046f; val deepB = 0.052f
        val steelR = 0.560f; val steelG = 0.585f; val steelB = 0.620f
        val muzzleMetalR = 0.310f; val muzzleMetalG = 0.326f; val muzzleMetalB = 0.352f
        val barrelR = 0.150f; val barrelG = 0.158f; val barrelB = 0.174f
        val selRedR = 0.800f; val selRedG = 0.175f; val selRedB = 0.195f
        val sightMetalR = 0.240f; val sightMetalG = 0.252f; val sightMetalB = 0.276f
        val sightDotR = 0.880f; val sightDotG = 0.920f; val sightDotB = 0.980f

        // 1. RECEPTOR NEGRO MATE COMPACTO Y RIEL PICATINNY CORRIDO SUPERIOR
        b.addBox(-0.029f, 0.029f, 0.020f, 0.086f, -0.220f, 0.098f, polyR, polyG, polyB)
        b.addBox(-0.024f, 0.024f, 0.082f, 0.093f, -0.218f, 0.096f, trimR, trimG, trimB)
        // Lower compacto + pozo de cargador (el cargador curvo se dibuja en scorpionEvo3MagEntry)
        b.addBox(-0.024f, 0.024f, -0.016f, 0.022f, -0.104f, 0.084f, matteR, matteG, matteB)
        b.addBox(-0.0195f, 0.0195f, -0.032f, 0.004f, -0.096f, -0.040f, polyR, polyG, polyB)
        // Pestillo retén de cargador ambidiestro en la base del pozo
        b.addBox(-0.008f, 0.008f, -0.042f, -0.026f, -0.044f, -0.030f, railR, railG, railB)

        // Riel Picatinny corrido superior (receptor + guardamanos, 10 dientes)
        b.addBox(-0.0165f, 0.0165f, 0.092f, 0.100f, -0.356f, 0.088f, trimR, trimG, trimB)
        var rz = -0.348f
        for (i in 0 until 10) {
            b.addBox(-0.0178f, 0.0178f, 0.100f, 0.1055f, rz, rz + 0.018f, railR, railG, railB)
            rz += 0.042f
        }

        // Ventana de expulsión marcada en lado derecho (+X) con cerrojo plateado contrastado
        b.addBox(0.0272f, 0.0315f, 0.040f, 0.074f, -0.102f, -0.010f, deepR, deepG, deepB)
        b.addBox(0.0298f, 0.0336f, 0.045f, 0.069f, -0.094f, -0.018f, steelR, steelG, steelB)
        // Nervios laterales del receptor + palanca de carga en lado izquierdo (-X)
        b.addBox(-0.0318f, -0.0285f, 0.052f, 0.068f, -0.212f, 0.080f, trimR, trimG, trimB)
        b.addBox(0.0285f, 0.0318f, 0.052f, 0.068f, -0.212f, -0.106f, trimR, trimG, trimB)
        b.addBox(-0.036f, -0.028f, 0.062f, 0.076f, -0.268f, -0.236f, trimR, trimG, trimB)
        b.addBox(-0.055f, -0.034f, 0.063f, 0.075f, -0.262f, -0.244f, steelR, steelG, steelB)

        // Selector de tiro ambidiestro con marca roja táctica
        b.addBox(-0.0285f, -0.0235f, -0.002f, 0.014f, 0.018f, 0.042f, trimR, trimG, trimB)
        b.addBox(0.0235f, 0.0285f, -0.002f, 0.014f, 0.018f, 0.042f, trimR, trimG, trimB)
        b.addBox(-0.0308f, -0.0275f, 0.003f, 0.010f, 0.023f, 0.036f, selRedR, selRedG, selRedB)
        b.addBox(0.0275f, 0.0308f, 0.003f, 0.010f, 0.023f, 0.036f, selRedR, selRedG, selRedB)

        // 2. GUARDAMANOS VENTILADO CON RIELES LATERALES/INFERIORES Y BOCACHA CORTA METÁLICA
        b.addBox(-0.0265f, 0.0265f, 0.010f, 0.084f, -0.362f, -0.218f, polyR, polyG, polyB)
        // 3 ventanas de ventilación laterales en cada flanco
        var vz = -0.344f
        for (i in 0 until 3) {
            b.addBox(-0.0282f, -0.0252f, 0.050f, 0.072f, vz, vz + 0.026f, deepR, deepG, deepB)
            b.addBox(0.0252f, 0.0282f, 0.050f, 0.072f, vz, vz + 0.026f, deepR, deepG, deepB)
            vz += 0.042f
        }
        // Rieles Picatinny laterales cortos (-X y +X) bajo las ventanas de ventilación
        b.addBox(-0.0325f, -0.0260f, 0.028f, 0.044f, -0.346f, -0.232f, trimR, trimG, trimB)
        b.addBox(0.0260f, 0.0325f, 0.028f, 0.044f, -0.346f, -0.232f, trimR, trimG, trimB)
        var srz = -0.338f
        for (i in 0 until 4) {
            b.addBox(-0.0355f, -0.0315f, 0.029f, 0.043f, srz, srz + 0.015f, railR, railG, railB)
            b.addBox(0.0315f, 0.0355f, 0.029f, 0.043f, srz, srz + 0.015f, railR, railG, railB)
            srz += 0.028f
        }
        // Riel inferior corrido con dientes
        b.addBox(-0.018f, 0.018f, 0.002f, 0.011f, -0.352f, -0.200f, trimR, trimG, trimB)
        var brz = -0.344f
        for (i in 0 until 5) {
            b.addBox(-0.019f, 0.019f, -0.002f, 0.004f, brz, brz + 0.015f, railR, railG, railB)
            brz += 0.029f
        }

        // Collarín frontal + cañón corto + bocacha corta metálica ranurada (muzzleOffset = 0, 0.052, -0.506)
        b.addBox(-0.024f, 0.024f, 0.014f, 0.080f, -0.372f, -0.360f, trimR, trimG, trimB)
        b.addCylinderZ(0f, 0.052f, 0.0148f, -0.456f, -0.362f, 12, barrelR, barrelG, barrelB)
        // Bocacha metálica corta con ranuras y corona frontal
        b.addCylinderZ(0f, 0.052f, 0.0192f, -0.468f, -0.452f, 12, steelR, steelG, steelB)
        b.addCylinderZ(0f, 0.052f, 0.0204f, -0.498f, -0.466f, 12, muzzleMetalR, muzzleMetalG, muzzleMetalB)
        b.addCylinderZ(0f, 0.052f, 0.0182f, -0.506f, -0.496f, 12, steelR, steelG, steelB)
        // Ranuras laterales oscuras de compensación en la bocacha
        b.addBox(-0.0218f, -0.0180f, 0.047f, 0.057f, -0.492f, -0.474f, deepR, deepG, deepB)
        b.addBox(0.0180f, 0.0218f, 0.047f, 0.057f, -0.492f, -0.474f, deepR, deepG, deepB)
        b.addCylinderZ(0f, 0.052f, 0.0112f, -0.5075f, -0.502f, 10, deepR, deepG, deepB)

        // 3. EMPUÑADURA FRONTAL VERTICAL COMPACTA (anclaje mano izquierda FPS: 0, -0.022, -0.244)
        b.addBox(-0.020f, 0.020f, -0.010f, 0.004f, -0.268f, -0.220f, trimR, trimG, trimB)
        b.addCylinderY(0f, -0.244f, 0.0165f, -0.090f, -0.008f, 8, matteR, matteG, matteB)
        b.addCylinderY(0f, -0.244f, 0.0185f, -0.056f, -0.044f, 8, trimR, trimG, trimB)
        b.addCylinderY(0f, -0.244f, 0.0192f, -0.098f, -0.089f, 8, deepR, deepG, deepB)

        // 4. EMPUÑADURA INCLINADA CON BASE ACAMPANADA, GUARDAMONTE Y GATILLO
        b.addTiltedBlockZ(
            halfWidth = 0.018f,
            yTop = -0.014f,
            yBot = -0.124f,
            zTopFront = 0.022f,
            zTopBack = 0.072f,
            zBotFront = 0.058f,
            zBotBack = 0.106f,
            r = matteR, g = matteG, b = matteB
        )
        // Base acampanada escalonada de la empuñadura (más ancha y proyectada al frente/atrás)
        b.addTiltedBlockZ(
            halfWidth = 0.0215f,
            yTop = -0.122f,
            yBot = -0.134f,
            zTopFront = 0.054f,
            zTopBack = 0.108f,
            zBotFront = 0.048f,
            zBotBack = 0.114f,
            r = trimR, g = trimG, b = trimB
        )
        b.addBox(-0.0235f, 0.0235f, -0.142f, -0.134f, 0.046f, 0.116f, polyR, polyG, polyB)

        // Guardamonte amplio polimérico + gatillo metálico
        b.addBox(-0.0085f, 0.0085f, -0.058f, -0.049f, -0.036f, 0.026f, polyR, polyG, polyB)
        b.addBox(-0.0085f, 0.0085f, -0.054f, -0.016f, -0.038f, -0.028f, polyR, polyG, polyB)
        b.addTiltedBlockZ(
            halfWidth = 0.0035f,
            yTop = -0.018f,
            yBot = -0.044f,
            zTopFront = -0.008f,
            zTopBack = 0.002f,
            zBotFront = -0.001f,
            zBotBack = 0.008f,
            r = steelR, g = steelG, b = steelB
        )

        // 5. CULATA PLEGABLE NEGRA CON BISAGRA LATERAL Y CANTONERA ANGULAR TEXTURIZADA
        b.addBox(-0.027f, 0.027f, 0.016f, 0.084f, 0.098f, 0.128f, trimR, trimG, trimB)
        // Bisagra lateral cilíndrica prominente en lado derecho (+X) con pasador metálico
        b.addCylinderY(0.031f, 0.114f, 0.011f, 0.022f, 0.080f, 10, matteR, matteG, matteB)
        b.addCylinderY(0.031f, 0.114f, 0.006f, 0.018f, 0.084f, 8, steelR, steelG, steelB)
        // Cuerpo superior recto + puntal diagonal formando marco calado
        b.addBox(-0.0145f, 0.0145f, 0.048f, 0.078f, 0.126f, 0.352f, polyR, polyG, polyB)
        b.addSlopedBeamZ(
            halfWidth = 0.0125f,
            zStart = 0.126f,
            yStartBot = 0.018f,
            yStartTop = 0.036f,
            zEnd = 0.344f,
            yEndBot = -0.056f,
            yEndTop = -0.034f,
            r = polyR, g = polyG, b = polyB
        )
        // Cantonera angular inclinada con costillas texturizadas antideslizantes
        b.addTiltedBlockZ(
            halfWidth = 0.0165f,
            yTop = 0.082f,
            yBot = -0.064f,
            zTopFront = 0.348f,
            zTopBack = 0.372f,
            zBotFront = 0.332f,
            zBotBack = 0.356f,
            r = trimR, g = trimG, b = trimB
        )
        b.addTiltedBlockZ(
            halfWidth = 0.0185f,
            yTop = 0.082f,
            yBot = -0.064f,
            zTopFront = 0.370f,
            zTopBack = 0.388f,
            zBotFront = 0.354f,
            zBotBack = 0.372f,
            r = deepR, g = deepG, b = deepB
        )
        // Costillas horizontales de textura en la cantonera angular
        for (ri in 0 until 6) {
            val t = (ri.toFloat() + 0.5f) / 6.0f
            val ry = 0.076f - t * 0.132f
            val rzBack = 0.388f - t * 0.016f
            b.addBox(-0.0195f, 0.0195f, ry - 0.005f, ry + 0.005f, rzBack - 0.004f, rzBack + 0.004f, matteR, matteG, matteB)
        }

        // 6. MIRAS METÁLICAS ALTAS Y DESPEJADAS PARA ADS (54°, SCORPION_EVO3_SIGHT_Y = 0.132f)
        val sightY = 0.132f
        // Alza trasera alta con orejetas amplias y canal abierto centrado en Y = 0.132f
        b.addBox(-0.0175f, 0.0175f, 0.098f, 0.114f, 0.044f, 0.080f, sightMetalR, sightMetalG, sightMetalB)
        b.addBox(-0.0185f, -0.0095f, 0.114f, 0.146f, 0.048f, 0.076f, sightMetalR, sightMetalG, sightMetalB)
        b.addBox(0.0095f, 0.0185f, 0.114f, 0.146f, 0.048f, 0.076f, sightMetalR, sightMetalG, sightMetalB)
        b.addBox(-0.010f, 0.010f, 0.112f, 0.117f, 0.052f, 0.072f, deepR, deepG, deepB)

        // Guion delantero alto con aro abierto despejado y punta luminosa en Y = 0.132f
        b.addBox(-0.0135f, 0.0135f, 0.098f, 0.114f, -0.348f, -0.322f, sightMetalR, sightMetalG, sightMetalB)
        b.addBox(-0.0165f, -0.0102f, 0.114f, 0.148f, -0.344f, -0.326f, sightMetalR, sightMetalG, sightMetalB)
        b.addBox(0.0102f, 0.0165f, 0.114f, 0.148f, -0.344f, -0.326f, sightMetalR, sightMetalG, sightMetalB)
        b.addBox(-0.0145f, 0.0145f, 0.145f, 0.150f, -0.344f, -0.326f, steelR, steelG, steelB)
        b.addBox(-0.0022f, 0.0022f, 0.114f, sightY - 0.003f, -0.339f, -0.331f, matteR, matteG, matteB)
        b.addBox(-0.0026f, 0.0026f, sightY - 0.003f, sightY + 0.002f, -0.339f, -0.331f, sightDotR, sightDotG, sightDotB)
    }

    private fun buildScorpionEvo3MagGeometry(b: VertexBuilder) {
        // Cargador curvo translúcido separado (origen local en reloadPivot = (0f, -0.016f, -0.068f))
        // Marco en polímero ahumado oscuro + ventana central ámbar/translúcida + cartuchos dorados/ámbar visibles
        val frameR = 0.125f; val frameG = 0.122f; val frameB = 0.128f
        val smokeR = 0.245f; val smokeG = 0.188f; val smokeB = 0.120f
        val baseR = 0.088f; val baseG = 0.092f; val baseB = 0.104f
        val brassR = 0.870f; val brassG = 0.670f; val brassB = 0.210f
        val amberR = 0.940f; val amberG = 0.560f; val amberB = 0.135f

        // Segmento 1 (superior, dentro del pozo y salida)
        b.addTiltedBlockZ(
            halfWidth = 0.0142f,
            yTop = 0.006f,
            yBot = -0.072f,
            zTopFront = -0.020f,
            zTopBack = 0.020f,
            zBotFront = -0.036f,
            zBotBack = 0.004f,
            r = frameR, g = frameG, b = frameB
        )
        // Segmento 2 (curvatura media con núcleo translúcido ahumado)
        b.addTiltedBlockZ(
            halfWidth = 0.0142f,
            yTop = -0.071f,
            yBot = -0.144f,
            zTopFront = -0.036f,
            zTopBack = 0.004f,
            zBotFront = -0.062f,
            zBotBack = -0.022f,
            r = frameR, g = frameG, b = frameB
        )
        // Segmento 3 (curvatura inferior)
        b.addTiltedBlockZ(
            halfWidth = 0.0138f,
            yTop = -0.143f,
            yBot = -0.200f,
            zTopFront = -0.062f,
            zTopBack = -0.022f,
            zBotFront = -0.090f,
            zBotBack = -0.050f,
            r = frameR, g = frameG, b = frameB
        )

        // Paneles laterales translúcidos ámbar/ahumado (efecto ventana central en ambos lados -X y +X)
        b.addTiltedBlockZ(
            halfWidth = 0.0148f,
            yTop = -0.030f,
            yBot = -0.106f,
            zTopFront = -0.019f,
            zTopBack = 0.002f,
            zBotFront = -0.044f,
            zBotBack = -0.023f,
            r = smokeR, g = smokeG, b = smokeB
        )
        b.addTiltedBlockZ(
            halfWidth = 0.0148f,
            yTop = -0.105f,
            yBot = -0.172f,
            zTopFront = -0.044f,
            zTopBack = -0.023f,
            zBotFront = -0.071f,
            zBotBack = -0.050f,
            r = smokeR, g = smokeG, b = smokeB
        )

        // Pila de 7 cartuchos dorados/ámbar visibles en el centro de ambos laterales del cargador
        for (i in 0 until 7) {
            val t = i.toFloat() / 6.0f
            val yTop = -0.038f - t * 0.118f
            val yBot = yTop - 0.011f
            val zCenter = -0.011f - t * 0.048f
            val isAmber = (i and 1) == 1
            val cr = if (isAmber) amberR else brassR
            val cg = if (isAmber) amberG else brassG
            val cb = if (isAmber) amberB else brassB
            b.addBox(-0.0158f, 0.0158f, yBot, yTop, zCenter - 0.010f, zCenter + 0.010f, cr, cg, cb)
        }

        // Placa base reforzada del cargador curvo
        b.addTiltedBlockZ(
            halfWidth = 0.0160f,
            yTop = -0.199f,
            yBot = -0.212f,
            zTopFront = -0.092f,
            zTopBack = -0.048f,
            zBotFront = -0.096f,
            zBotBack = -0.052f,
            r = baseR, g = baseG, b = baseB
        )
    }

    private fun buildKar98kGeometry(b: VertexBuilder) {
        // Paleta clásica Mauser Kar98k (nogal laminado + acero pavonado oscuro + anillas/cantonera + ventana expulsión)
        val woodR = 0.415f; val woodG = 0.242f; val woodB = 0.128f
        val woodDarkR = 0.300f; val woodDarkG = 0.168f; val woodDarkB = 0.084f
        val woodLightR = 0.505f; val woodLightG = 0.314f; val woodLightB = 0.172f
        val steelDarkR = 0.148f; val steelDarkG = 0.158f; val steelDarkB = 0.174f
        val steelMidR = 0.245f; val steelMidG = 0.258f; val steelMidB = 0.278f
        val steelBrightR = 0.625f; val steelBrightG = 0.648f; val steelBrightB = 0.680f
        val brassR = 0.805f; val brassG = 0.630f; val brassB = 0.240f
        val deepR = 0.048f; val deepG = 0.050f; val deepB = 0.056f
        val sightTipR = 0.880f; val sightTipG = 0.900f; val sightTipB = 0.860f

        // 1. CULATA DE NOGAL/LAMINADA CONTINUA, DISCO DE DESMONTAJE, ANILLA TRASERA Y CANTONERA METÁLICA
        b.addSlopedBeamZ(
            halfWidth = 0.020f,
            zStart = 0.092f,
            yStartBot = -0.020f,
            yStartTop = 0.028f,
            zEnd = 0.398f,
            yEndBot = -0.106f,
            yEndTop = 0.008f,
            r = woodR, g = woodG, b = woodB
        )
        // Veta laminada oscura continua a lo largo de culata y guardamanos
        b.addSlopedBeamZ(
            halfWidth = 0.0206f,
            zStart = 0.092f,
            yStartBot = -0.004f,
            yStartTop = 0.006f,
            zEnd = 0.392f,
            yEndBot = -0.052f,
            yEndTop = -0.040f,
            r = woodDarkR, g = woodDarkG, b = woodDarkB
        )
        // Lomo superior suave (comb)
        b.addSlopedBeamZ(
            halfWidth = 0.0155f,
            zStart = 0.148f,
            yStartBot = 0.016f,
            yStartTop = 0.036f,
            zEnd = 0.398f,
            yEndBot = -0.006f,
            yEndTop = 0.016f,
            r = woodLightR, g = woodLightG, b = woodLightB
        )
        // Disco metálico de desmontaje de aguja percutora en ambos lados de la culata
        b.addBox(-0.0218f, -0.0195f, -0.047f, -0.025f, 0.265f, 0.287f, steelMidR, steelMidG, steelMidB)
        b.addBox(-0.0226f, -0.0205f, -0.042f, -0.030f, 0.270f, 0.282f, steelDarkR, steelDarkG, steelDarkB)
        b.addBox(0.0195f, 0.0218f, -0.047f, -0.025f, 0.265f, 0.287f, steelMidR, steelMidG, steelMidB)
        b.addBox(0.0205f, 0.0226f, -0.042f, -0.030f, 0.270f, 0.282f, steelDarkR, steelDarkG, steelDarkB)
        // Ranura pasante y anilla metálica trasera de correa
        b.addBox(-0.0215f, 0.0215f, -0.056f, -0.024f, 0.312f, 0.342f, deepR, deepG, deepB)
        b.addBox(-0.0235f, -0.0205f, -0.054f, -0.026f, 0.324f, 0.330f, steelMidR, steelMidG, steelMidB)
        b.addBox(0.0205f, 0.0235f, -0.054f, -0.026f, 0.324f, 0.330f, steelMidR, steelMidG, steelMidB)
        // Cantonera trasera metálica curva
        b.addTiltedBlockZ(
            halfWidth = 0.0215f,
            yTop = 0.014f,
            yBot = -0.108f,
            zTopFront = 0.396f,
            zTopBack = 0.412f,
            zBotFront = 0.388f,
            zBotBack = 0.404f,
            r = steelDarkR, g = steelDarkG, b = steelDarkB
        )

        // Garganta / muñeca de madera inclinada (agarre mano derecha)
        b.addTiltedBlockZ(
            halfWidth = 0.0175f,
            yTop = 0.022f,
            yBot = -0.068f,
            zTopFront = 0.028f,
            zTopBack = 0.112f,
            zBotFront = 0.054f,
            zBotBack = 0.128f,
            r = woodDarkR, g = woodDarkG, b = woodDarkB
        )

        // 2. GUARDAMANOS CONTINUO DE NOGAL/LAMINADO, ABRAZADERAS Y ANILLA METÁLICA FRONTAL
        b.addBox(-0.0205f, 0.0205f, -0.012f, 0.044f, -0.456f, 0.044f, woodR, woodG, woodB)
        b.addBox(-0.0210f, 0.0210f, 0.010f, 0.019f, -0.454f, 0.042f, woodDarkR, woodDarkG, woodDarkB)
        // Guardamanos superior laminado sobre la recámara y cañón trasero
        b.addBox(-0.0175f, 0.0175f, 0.044f, 0.072f, -0.440f, -0.132f, woodLightR, woodLightG, woodLightB)
        // Punta delantera escalonada del fuste de madera
        b.addBox(-0.0175f, 0.0175f, 0.000f, 0.048f, -0.512f, -0.454f, woodDarkR, woodDarkG, woodDarkB)
        // Abrazadera trasera (H-band) con anilla lateral de correa (-X) y abrazadera frontal metálica
        b.addBox(-0.0225f, 0.0225f, -0.015f, 0.075f, -0.326f, -0.304f, steelDarkR, steelDarkG, steelDarkB)
        b.addBox(-0.0270f, -0.0220f, 0.004f, 0.024f, -0.320f, -0.308f, steelMidR, steelMidG, steelMidB)
        b.addBox(-0.0295f, -0.0255f, 0.008f, 0.020f, -0.326f, -0.302f, steelBrightR, steelBrightG, steelBrightB)
        b.addBox(-0.0215f, 0.0215f, -0.014f, 0.073f, -0.454f, -0.422f, steelMidR, steelMidG, steelMidB)
        // Tope de bayoneta frontal + baqueta metálica de limpieza bajo el cañón
        b.addBox(-0.010f, 0.010f, 0.010f, 0.032f, -0.542f, -0.506f, steelDarkR, steelDarkG, steelDarkB)
        b.addCylinderZ(0f, 0.022f, 0.0046f, -0.606f, -0.454f, 8, steelBrightR, steelBrightG, steelBrightB)

        // 3. PLACA INFERIOR DEL CARGADOR INTERNO (5 CARTUCHOS), GUARDAMONTE Y GATILLO
        b.addBox(-0.0155f, 0.0155f, -0.022f, -0.010f, -0.128f, -0.010f, steelDarkR, steelDarkG, steelDarkB)
        b.addBox(-0.0115f, 0.0115f, -0.028f, -0.021f, -0.120f, -0.024f, steelMidR, steelMidG, steelMidB)
        b.addBox(-0.0068f, 0.0068f, -0.056f, -0.048f, -0.016f, 0.046f, steelDarkR, steelDarkG, steelDarkB)
        b.addBox(-0.0068f, 0.0068f, -0.050f, -0.012f, -0.018f, -0.010f, steelDarkR, steelDarkG, steelDarkB)
        b.addTiltedBlockZ(
            halfWidth = 0.0028f,
            yTop = -0.014f,
            yBot = -0.044f,
            zTopFront = 0.008f,
            zTopBack = 0.016f,
            zBotFront = 0.015f,
            zBotBack = 0.022f,
            r = steelBrightR, g = steelBrightG, b = steelBrightB
        )

        // 4. RECEPTOR OSCURO Y VENTANA DE EXPULSIÓN MARCADA (el cerrojo animado vive en kar98kBoltEntry)
        b.addBox(-0.021f, 0.021f, 0.026f, 0.046f, -0.136f, 0.036f, steelDarkR, steelDarkG, steelDarkB)
        b.addBox(-0.021f, -0.011f, 0.046f, 0.072f, -0.136f, 0.036f, steelDarkR, steelDarkG, steelDarkB)
        b.addBox(0.011f, 0.021f, 0.046f, 0.072f, -0.136f, -0.098f, steelDarkR, steelDarkG, steelDarkB)
        b.addBox(0.011f, 0.021f, 0.046f, 0.072f, -0.008f, 0.036f, steelDarkR, steelDarkG, steelDarkB)
        // Puentes delantero y trasero con muesca para peine de 5 cartuchos
        b.addCylinderZ(0f, 0.056f, 0.019f, -0.138f, -0.098f, 10, steelMidR, steelMidG, steelMidB)
        b.addCylinderZ(0f, 0.056f, 0.0185f, -0.008f, 0.034f, 10, steelMidR, steelMidG, steelMidB)
        // Ventana de expulsión profunda marcada en lado derecho (+X) + casquillo/munición 7.92mm visible al abrir cerrojo
        b.addBox(-0.0115f, 0.0180f, 0.043f, 0.050f, -0.098f, -0.008f, deepR, deepG, deepB)
        b.addBox(-0.007f, 0.007f, 0.045f, 0.051f, -0.090f, -0.018f, brassR, brassG, brassB)
        b.addBox(0.0195f, 0.0222f, 0.044f, 0.070f, -0.098f, -0.008f, deepR, deepG, deepB)

        // 5. CAÑÓN LARGO METÁLICO ESCALONADO (muzzleOffset = 0, 0.056, -0.682)
        b.addCylinderZ(0f, 0.056f, 0.0132f, -0.520f, -0.136f, 12, steelDarkR, steelDarkG, steelDarkB)
        b.addCylinderZ(0f, 0.056f, 0.0112f, -0.682f, -0.518f, 12, steelDarkR, steelDarkG, steelDarkB)
        b.addCylinderZ(0f, 0.056f, 0.0124f, -0.682f, -0.670f, 12, steelMidR, steelMidG, steelMidB)
        b.addCylinderZ(0f, 0.056f, 0.0070f, -0.6835f, -0.678f, 10, deepR, deepG, deepB)

        // 6. MIRAS ABIERTAS CLÁSICAS (alza trasera abierta y punto delantero con cubiertas laterales, sin visor)
        val sightY = 0.106f
        b.addBox(-0.0135f, 0.0135f, 0.070f, 0.088f, -0.228f, -0.146f, steelDarkR, steelDarkG, steelDarkB)
        b.addBox(-0.0145f, -0.0052f, 0.086f, 0.108f, -0.184f, -0.156f, steelMidR, steelMidG, steelMidB)
        b.addBox(0.0052f, 0.0145f, 0.086f, 0.108f, -0.184f, -0.156f, steelMidR, steelMidG, steelMidB)
        b.addBox(-0.0055f, 0.0055f, 0.086f, 0.094f, -0.182f, -0.158f, deepR, deepG, deepB)
        b.addBox(-0.0095f, 0.0095f, 0.066f, 0.086f, -0.656f, -0.618f, steelDarkR, steelDarkG, steelDarkB)
        // Cubiertas laterales protectoras del punto delantero (abiertas por arriba para ADS 32° despejado)
        b.addBox(-0.0128f, -0.0085f, 0.086f, 0.120f, -0.650f, -0.624f, steelMidR, steelMidG, steelMidB)
        b.addBox(0.0085f, 0.0128f, 0.086f, 0.120f, -0.650f, -0.624f, steelMidR, steelMidG, steelMidB)
        b.addBox(-0.0110f, 0.0110f, 0.118f, 0.122f, -0.648f, -0.626f, steelMidR, steelMidG, steelMidB)
        b.addBox(-0.0020f, 0.0020f, 0.086f, sightY - 0.002f, -0.641f, -0.633f, steelDarkR, steelDarkG, steelDarkB)
        b.addBox(-0.0024f, 0.0024f, sightY - 0.002f, sightY + 0.003f, -0.641f, -0.633f, sightTipR, sightTipG, sightTipB)
    }

    private fun buildKar98kBoltGeometry(b: VertexBuilder) {
        // Cerrojo animado separado (origen local en reloadPivot = (0f, 0.056f, 0.016f))
        val steelBrightR = 0.655f; val steelBrightG = 0.678f; val steelBrightB = 0.712f
        val steelMidR = 0.285f; val steelMidG = 0.300f; val steelMidB = 0.324f
        val steelDarkR = 0.155f; val steelDarkG = 0.165f; val steelDarkB = 0.180f

        // Cuerpo cilíndrico del cerrojo (a lo largo de Z, centrado en eje 0,0)
        b.addCylinderZ(0f, 0f, 0.0126f, -0.116f, 0.042f, 10, steelBrightR, steelBrightG, steelBrightB)
        // Guía/extractor superior derecho
        b.addBox(0.008f, 0.015f, -0.005f, 0.006f, -0.106f, 0.022f, steelMidR, steelMidG, steelMidB)
        // Collarín trasero del percutor + aleta de seguro clásica Mauser
        b.addBox(-0.0145f, 0.0145f, -0.012f, 0.012f, 0.032f, 0.052f, steelMidR, steelMidG, steelMidB)
        b.addBox(-0.0040f, 0.0040f, 0.008f, 0.024f, 0.032f, 0.048f, steelDarkR, steelDarkG, steelDarkB)
        // Maneta de cerrojo curvada hacia abajo (+X) con bola metálica
        b.addBox(0.011f, 0.036f, -0.006f, 0.005f, -0.006f, 0.008f, steelBrightR, steelBrightG, steelBrightB)
        b.addBox(0.031f, 0.042f, -0.034f, 0.001f, -0.005f, 0.007f, steelBrightR, steelBrightG, steelBrightB)
        b.addBox(0.027f, 0.046f, -0.048f, -0.031f, -0.008f, 0.010f, steelBrightR, steelBrightG, steelBrightB)
    }

    private fun buildCetmeAmeliGeometry(b: VertexBuilder) {
        // Paleta CETME Ameli (verde oliva oscuro/metálico + piezas negras mate + cartuchos dorados)
        val oliveR = 0.245f; val oliveG = 0.295f; val oliveB = 0.205f
        val oliveDarkR = 0.175f; val oliveDarkG = 0.212f; val oliveDarkB = 0.145f
        val oliveLightR = 0.315f; val oliveLightG = 0.370f; val oliveLightB = 0.262f
        val matteBlackR = 0.072f; val matteBlackG = 0.076f; val matteBlackB = 0.084f
        val deepR = 0.040f; val deepG = 0.042f; val deepB = 0.048f
        val steelR = 0.310f; val steelG = 0.326f; val steelB = 0.348f
        val brassR = 0.895f; val brassG = 0.695f; val brassB = 0.210f
        val copperR = 0.785f; val copperG = 0.440f; val copperB = 0.170f
        val sightTipR = 0.880f; val sightTipG = 0.920f; val sightTipB = 0.940f

        // 1. RECEPTOR VERDE OLIVA OSCURO/METÁLICO Y TAPA DE ALIMENTACIÓN SUPERIOR
        b.addBox(-0.032f, 0.032f, 0.016f, 0.088f, -0.180f, 0.088f, oliveR, oliveG, oliveB)
        b.addBox(-0.028f, 0.028f, 0.086f, 0.098f, -0.168f, 0.076f, oliveDarkR, oliveDarkG, oliveDarkB)
        // Nervios laterales reforzados del receptor + ventana de expulsión marcada en lado derecho (+X)
        b.addBox(0.0305f, 0.0340f, 0.032f, 0.070f, -0.106f, -0.024f, deepR, deepG, deepB)
        b.addBox(0.0325f, 0.0352f, 0.038f, 0.064f, -0.098f, -0.032f, steelR, steelG, steelB)
        // Palanca de montar derecha (+X)
        b.addBox(0.031f, 0.042f, 0.056f, 0.070f, -0.168f, -0.144f, oliveDarkR, oliveDarkG, oliveDarkB)
        b.addBox(0.040f, 0.056f, 0.052f, 0.074f, -0.162f, -0.148f, matteBlackR, matteBlackG, matteBlackB)
        // Soporte lateral izquierdo (-X) para caja de munición (la caja vive en cetmeAmeliBoxEntry)
        b.addBox(-0.038f, -0.028f, 0.004f, 0.048f, -0.116f, -0.028f, oliveDarkR, oliveDarkG, oliveDarkB)

        // 2. TRAMO VISIBLE DE CINTA CON ESLABONES NEGROS MATE Y CARTUCHOS DORADOS (-X hacia receptor)
        for (i in 0 until 4) {
            val t = i.toFloat()
            val cx = -0.034f - t * 0.0075f
            val cy = 0.058f - t * 0.0145f
            // Eslabón metálico negro mate
            b.addBox(cx - 0.0065f, cx + 0.0065f, cy - 0.0065f, cy + 0.0065f, -0.096f, -0.050f, matteBlackR, matteBlackG, matteBlackB)
            // Vaina dorada + punta cobriza 5.56mm visible dentro del eslabón
            b.addCylinderZ(cx, cy, 0.0044f, -0.088f, -0.052f, 8, brassR, brassG, brassB)
            b.addCylinderZ(cx, cy, 0.0036f, -0.104f, -0.087f, 8, copperR, copperG, copperB)
        }

        // 3. CAMISA DE CAÑÓN LARGA VENTILADA (PERFORACIONES LATERALES), BÍPODE PLEGADO Y BOCACHA CORTA
        b.addBox(-0.025f, 0.025f, 0.026f, 0.084f, -0.556f, -0.180f, oliveR, oliveG, oliveB)
        b.addBox(-0.0265f, 0.0265f, 0.072f, 0.086f, -0.548f, -0.188f, oliveLightR, oliveLightG, oliveLightB)
        b.addBox(-0.0265f, 0.0265f, 0.024f, 0.038f, -0.548f, -0.188f, oliveDarkR, oliveDarkG, oliveDarkB)
        // 5 perforaciones de ventilación laterales por flanco (-X y +X)
        var vz = -0.514f
        for (i in 0 until 5) {
            b.addBox(-0.0272f, -0.0235f, 0.044f, 0.068f, vz, vz + 0.034f, deepR, deepG, deepB)
            b.addBox(0.0235f, 0.0272f, 0.044f, 0.068f, vz, vz + 0.034f, deepR, deepG, deepB)
            vz += 0.066f
        }
        // Bípode plegado negro mate bajo la camisa ventilada
        b.addBox(-0.024f, -0.014f, 0.010f, 0.026f, -0.538f, -0.326f, matteBlackR, matteBlackG, matteBlackB)
        b.addBox(0.014f, 0.024f, 0.010f, 0.026f, -0.538f, -0.326f, matteBlackR, matteBlackG, matteBlackB)
        b.addBox(-0.022f, 0.022f, 0.014f, 0.028f, -0.544f, -0.520f, matteBlackR, matteBlackG, matteBlackB)

        // Cañón metálico + bocacha corta negra mate (muzzleOffset = 0, 0.056, -0.628)
        b.addCylinderZ(0f, 0.056f, 0.0142f, -0.590f, -0.552f, 12, steelR, steelG, steelB)
        b.addCylinderZ(0f, 0.056f, 0.0176f, -0.628f, -0.586f, 12, matteBlackR, matteBlackG, matteBlackB)
        b.addBox(-0.0192f, -0.0145f, 0.050f, 0.062f, -0.618f, -0.598f, deepR, deepG, deepB)
        b.addBox(0.0145f, 0.0192f, 0.050f, 0.062f, -0.618f, -0.598f, deepR, deepG, deepB)
        b.addCylinderZ(0f, 0.056f, 0.0096f, -0.6295f, -0.624f, 10, deepR, deepG, deepB)

        // 4. ASA DE TRANSPORTE SUPERIOR INTEGRADA CON ALZA TRASERA DESPEJADA PARA ADS (52°, SIGHT_Y = 0.132f)
        val sightY = 0.132f
        b.addBox(-0.0135f, 0.0135f, 0.086f, 0.128f, -0.278f, -0.244f, oliveDarkR, oliveDarkG, oliveDarkB)
        b.addBox(-0.0135f, 0.0135f, 0.096f, 0.128f, 0.004f, 0.040f, oliveDarkR, oliveDarkG, oliveDarkB)
        // Puente hueco superior del asa desplazado lateralmente/calado para no bloquear la línea de mira
        b.addBox(-0.0155f, -0.0075f, 0.118f, 0.134f, -0.268f, 0.030f, oliveR, oliveG, oliveB)
        b.addBox(0.0075f, 0.0155f, 0.118f, 0.134f, -0.268f, 0.030f, oliveR, oliveG, oliveB)
        // Alza trasera abierta integrada en la parte posterior del asa (centrada en Y = 0.132f)
        b.addBox(-0.0165f, 0.0165f, 0.098f, 0.114f, 0.040f, 0.072f, matteBlackR, matteBlackG, matteBlackB)
        b.addBox(-0.0175f, -0.0085f, 0.114f, 0.146f, 0.044f, 0.068f, matteBlackR, matteBlackG, matteBlackB)
        b.addBox(0.0085f, 0.0175f, 0.114f, 0.146f, 0.044f, 0.068f, matteBlackR, matteBlackG, matteBlackB)
        b.addBox(-0.0088f, 0.0088f, 0.112f, 0.117f, 0.046f, 0.066f, deepR, deepG, deepB)

        // Guion delantero alto negro mate con orejetas abiertas (centrado en Y = 0.132f)
        b.addBox(-0.0145f, 0.0145f, 0.082f, 0.112f, -0.578f, -0.546f, matteBlackR, matteBlackG, matteBlackB)
        b.addBox(-0.0165f, -0.0102f, 0.112f, 0.148f, -0.574f, -0.550f, matteBlackR, matteBlackG, matteBlackB)
        b.addBox(0.0102f, 0.0165f, 0.112f, 0.148f, -0.574f, -0.550f, matteBlackR, matteBlackG, matteBlackB)
        b.addBox(-0.0140f, 0.0140f, 0.146f, 0.151f, -0.574f, -0.550f, matteBlackR, matteBlackG, matteBlackB)
        b.addBox(-0.0024f, 0.0024f, 0.112f, sightY - 0.003f, -0.566f, -0.558f, matteBlackR, matteBlackG, matteBlackB)
        b.addBox(-0.0028f, 0.0028f, sightY - 0.003f, sightY + 0.002f, -0.566f, -0.558f, sightTipR, sightTipG, sightTipB)

        // 5. CULATA TRAPEZOIDAL CON CANTONERA NEGRA MATE
        b.addBox(-0.026f, 0.026f, 0.018f, 0.084f, 0.086f, 0.112f, oliveDarkR, oliveDarkG, oliveDarkB)
        b.addSlopedBeamZ(
            halfWidth = 0.022f,
            zStart = 0.108f,
            yStartBot = 0.016f,
            yStartTop = 0.080f,
            zEnd = 0.376f,
            yEndBot = -0.056f,
            yEndTop = 0.072f,
            r = oliveR, g = oliveG, b = oliveB
        )
        // Lomo ligeramente resaltado en verde oliva claro
        b.addSlopedBeamZ(
            halfWidth = 0.016f,
            zStart = 0.118f,
            yStartBot = 0.074f,
            yStartTop = 0.086f,
            zEnd = 0.374f,
            yEndBot = 0.066f,
            yEndTop = 0.078f,
            r = oliveLightR, g = oliveLightG, b = oliveLightB
        )
        // Cantonera trasera negra mate
        b.addTiltedBlockZ(
            halfWidth = 0.0245f,
            yTop = 0.078f,
            yBot = -0.060f,
            zTopFront = 0.374f,
            zTopBack = 0.396f,
            zBotFront = 0.370f,
            zBotBack = 0.392f,
            r = matteBlackR, g = matteBlackG, b = matteBlackB
        )

        // 6. EMPUÑADURA INCLINADA, GUARDAMONTE Y GATILLO
        b.addBox(-0.022f, 0.022f, -0.010f, 0.018f, -0.030f, 0.078f, oliveDarkR, oliveDarkG, oliveDarkB)
        b.addTiltedBlockZ(
            halfWidth = 0.0185f,
            yTop = -0.008f,
            yBot = -0.124f,
            zTopFront = 0.024f,
            zTopBack = 0.072f,
            zBotFront = 0.056f,
            zBotBack = 0.104f,
            r = oliveDarkR, g = oliveDarkG, b = oliveDarkB
        )
        b.addBox(-0.0205f, 0.0205f, -0.132f, -0.122f, 0.054f, 0.108f, matteBlackR, matteBlackG, matteBlackB)
        b.addBox(-0.0085f, 0.0085f, -0.052f, -0.044f, -0.030f, 0.028f, matteBlackR, matteBlackG, matteBlackB)
        b.addBox(-0.0085f, 0.0085f, -0.048f, -0.010f, -0.032f, -0.024f, matteBlackR, matteBlackG, matteBlackB)
        b.addTiltedBlockZ(
            halfWidth = 0.0032f,
            yTop = -0.012f,
            yBot = -0.040f,
            zTopFront = -0.004f,
            zTopBack = 0.004f,
            zBotFront = 0.002f,
            zBotBack = 0.010f,
            r = steelR, g = steelG, b = steelB
        )
    }

    private fun buildCetmeAmeliBoxGeometry(b: VertexBuilder) {
        // Caja vertical rectangular de munición (origen local en reloadPivot = (-0.034f, -0.024f, -0.072f))
        val oliveR = 0.235f; val oliveG = 0.285f; val oliveB = 0.195f
        val oliveDarkR = 0.165f; val oliveDarkG = 0.202f; val oliveDarkB = 0.138f
        val matteBlackR = 0.072f; val matteBlackG = 0.076f; val matteBlackB = 0.084f
        val brassR = 0.895f; val brassG = 0.695f; val brassB = 0.210f

        // Cuerpo rectangular principal de la caja de 100 cartuchos
        b.addBox(-0.030f, 0.030f, -0.128f, 0.034f, -0.048f, 0.048f, oliveR, oliveG, oliveB)
        // Nervaduras verticales de refuerzo laterales
        b.addBox(-0.033f, -0.029f, -0.118f, 0.022f, -0.034f, -0.020f, oliveDarkR, oliveDarkG, oliveDarkB)
        b.addBox(-0.033f, -0.029f, -0.118f, 0.022f, 0.020f, 0.034f, oliveDarkR, oliveDarkG, oliveDarkB)
        b.addBox(0.029f, 0.033f, -0.118f, 0.022f, -0.034f, -0.020f, oliveDarkR, oliveDarkG, oliveDarkB)
        b.addBox(0.029f, 0.033f, -0.118f, 0.022f, 0.020f, 0.034f, oliveDarkR, oliveDarkG, oliveDarkB)
        // Tapa superior negra mate + boquilla de salida de la cinta + cartucho dorado visible
        b.addBox(-0.032f, 0.032f, 0.030f, 0.046f, -0.050f, 0.050f, matteBlackR, matteBlackG, matteBlackB)
        b.addBox(-0.018f, 0.018f, 0.044f, 0.054f, -0.032f, 0.032f, brassR, brassG, brassB)
        // Placa base reforzada negra mate
        b.addBox(-0.032f, 0.032f, -0.136f, -0.126f, -0.050f, 0.050f, matteBlackR, matteBlackG, matteBlackB)
    }

    private fun buildGlock19Geometry(b: VertexBuilder) {
        // Armazón de polímero negro mate Gen 5 + cañón interno + controles metálicos laterales
        val frameR = 0.072f; val frameG = 0.076f; val frameB = 0.084f
        val gripTexR = 0.106f; val gripTexG = 0.112f; val gripTexB = 0.124f
        val metalR = 0.305f; val metalG = 0.322f; val metalB = 0.352f
        val steelDarkR = 0.165f; val steelDarkG = 0.175f; val steelDarkB = 0.195f
        val boreR = 0.036f; val boreG = 0.038f; val boreB = 0.044f

        // 1. ARMAZÓN DE POLÍMERO NEGRO MATE Y RIEL DELANTERO CORTO
        b.addBox(-0.0175f, 0.0175f, 0.008f, 0.036f, -0.156f, 0.088f, frameR, frameG, frameB)
        // Riel delantero corto bajo el cañón (2 muescas limpias)
        b.addBox(-0.0160f, 0.0160f, -0.001f, 0.008f, -0.154f, -0.086f, steelDarkR, steelDarkG, steelDarkB)
        b.addBox(-0.0168f, 0.0168f, -0.006f, -0.001f, -0.148f, -0.132f, frameR, frameG, frameB)
        b.addBox(-0.0168f, 0.0168f, -0.006f, -0.001f, -0.120f, -0.104f, frameR, frameG, frameB)
        // Beavertail corto característico de Gen 5
        b.addSlopedBeamZ(
            halfWidth = 0.0145f,
            zStart = 0.078f,
            yStartBot = 0.012f,
            yStartTop = 0.034f,
            zEnd = 0.108f,
            yEndBot = 0.018f,
            yEndTop = 0.031f,
            r = frameR, g = frameG, b = frameB
        )

        // 2. GUARDAMONTE CUADRADO (SILUETA GLOCK) Y GATILLO CON SEGURO CENTRAL
        b.addBox(-0.0078f, 0.0078f, -0.042f, -0.033f, -0.050f, 0.016f, frameR, frameG, frameB)
        b.addBox(-0.0078f, 0.0078f, -0.036f, 0.009f, -0.050f, -0.041f, frameR, frameG, frameB)
        b.addTiltedBlockZ(
            halfWidth = 0.0034f,
            yTop = 0.006f,
            yBot = -0.028f,
            zTopFront = -0.016f,
            zTopBack = -0.007f,
            zBotFront = -0.008f,
            zBotBack = 0.001f,
            r = steelDarkR, g = steelDarkG, b = steelDarkB
        )
        b.addTiltedBlockZ(
            halfWidth = 0.0016f,
            yTop = -0.002f,
            yBot = -0.026f,
            zTopFront = -0.018f,
            zTopBack = -0.014f,
            zBotFront = -0.010f,
            zBotBack = -0.006f,
            r = metalR, g = metalG, b = metalB
        )

        // 3. RETENIDA METÁLICA LATERAL, DESMONTAJE Y BOTÓN DE CARGADOR (AMBIDIESTRO GEN 5)
        b.addBox(-0.0205f, -0.0172f, 0.024f, 0.034f, -0.010f, 0.022f, metalR, metalG, metalB)
        b.addBox(0.0172f, 0.0205f, 0.024f, 0.034f, -0.010f, 0.022f, metalR, metalG, metalB)
        b.addBox(-0.0198f, -0.0172f, 0.016f, 0.024f, -0.068f, -0.056f, metalR, metalG, metalB)
        b.addBox(0.0172f, 0.0198f, 0.016f, 0.024f, -0.068f, -0.056f, metalR, metalG, metalB)
        b.addBox(-0.0194f, -0.0160f, -0.022f, -0.008f, 0.018f, 0.032f, metalR, metalG, metalB)

        // 4. EMPUÑADURA RECTA TEXTURIZADA GEN 5 (SIN SURCOS DE DEDOS)
        b.addTiltedBlockZ(
            halfWidth = 0.0160f,
            yTop = 0.014f,
            yBot = -0.126f,
            zTopFront = 0.010f,
            zTopBack = 0.078f,
            zBotFront = 0.044f,
            zBotBack = 0.112f,
            r = frameR, g = frameG, b = frameB
        )
        // Paneles laterales texturizados Gen 5 (-X y +X)
        b.addTiltedBlockZ(
            halfWidth = 0.0178f,
            yTop = -0.006f,
            yBot = -0.114f,
            zTopFront = 0.020f,
            zTopBack = 0.072f,
            zBotFront = 0.048f,
            zBotBack = 0.100f,
            r = gripTexR, g = gripTexG, b = gripTexB
        )
        // Franjas discretas de agarre frontal/trasero
        b.addTiltedBlockZ(
            halfWidth = 0.0110f,
            yTop = -0.018f,
            yBot = -0.108f,
            zTopFront = 0.012f,
            zTopBack = 0.022f,
            zBotFront = 0.039f,
            zBotBack = 0.049f,
            r = gripTexR, g = gripTexG, b = gripTexB
        )
        // Pequeño brocal inferior (magwell flare sutil Gen 5)
        b.addTiltedBlockZ(
            halfWidth = 0.0172f,
            yTop = -0.118f,
            yBot = -0.128f,
            zTopFront = 0.042f,
            zTopBack = 0.114f,
            zBotFront = 0.045f,
            zBotBack = 0.117f,
            r = steelDarkR, g = steelDarkG, b = steelDarkB
        )

        // 5. CAÑÓN INTERNO, RECÁMARA Y VARILLA GUÍA (muzzleOffset = 0, 0.056, -0.172)
        b.addCylinderZ(0f, 0.056f, 0.0118f, -0.170f, 0.020f, 12, steelDarkR, steelDarkG, steelDarkB)
        b.addCylinderZ(0f, 0.056f, 0.0114f, -0.172f, -0.168f, 12, metalR, metalG, metalB)
        b.addCylinderZ(0f, 0.056f, 0.0076f, -0.173f, -0.169f, 10, boreR, boreG, boreB)
        b.addCylinderZ(0f, 0.028f, 0.0058f, -0.158f, -0.120f, 8, metalR, metalG, metalB)
    }

    private fun buildGlock19SlideGeometry(b: VertexBuilder) {
        // Corredera superior recta en gris metálico mate (origen local en slidePivot = (0f, 0.056f, -0.028f))
        val slideR = 0.235f; val slideG = 0.248f; val slideB = 0.268f
        val slideTopR = 0.275f; val slideTopG = 0.290f; val slideTopB = 0.312f
        val serrationR = 0.115f; val serrationG = 0.122f; val serrationB = 0.135f
        val portDarkR = 0.048f; val portDarkG = 0.052f; val portDarkB = 0.060f
        val switchR = 0.165f; val switchG = 0.175f; val switchB = 0.195f
        val sightR = 0.075f; val sightG = 0.080f; val sightB = 0.088f
        val dotR = 0.920f; val dotG = 0.945f; val dotB = 0.980f

        // Bloque principal recto de la corredera (Z_world = -0.160..0.092 -> Z_local = -0.132..0.120)
        b.addBox(-0.0185f, 0.0185f, -0.020f, 0.019f, -0.132f, 0.120f, slideR, slideG, slideB)
        // Chaflán superior limpio estilo Gen 5
        b.addBox(-0.0155f, 0.0155f, 0.018f, 0.0225f, -0.130f, 0.118f, slideTopR, slideTopG, slideTopB)

        // Estrías delanteras marcadas (-X y +X)
        var fz = -0.114f
        for (i in 0 until 4) {
            b.addBox(-0.0196f, -0.0176f, -0.015f, 0.015f, fz, fz + 0.0046f, serrationR, serrationG, serrationB)
            b.addBox(0.0176f, 0.0196f, -0.015f, 0.015f, fz, fz + 0.0046f, serrationR, serrationG, serrationB)
            fz += 0.0096f
        }

        // Estrías traseras marcadas (-X y +X)
        var rz = 0.056f
        for (i in 0 until 6) {
            b.addBox(-0.0196f, -0.0176f, -0.015f, 0.015f, rz, rz + 0.0046f, serrationR, serrationG, serrationB)
            b.addBox(0.0176f, 0.0196f, -0.015f, 0.015f, rz, rz + 0.0046f, serrationR, serrationG, serrationB)
            rz += 0.0096f
        }

        // Ventana de expulsión marcada en lateral derecho (+X) y rebaje superior
        b.addBox(0.0168f, 0.0196f, -0.004f, 0.019f, -0.016f, 0.042f, portDarkR, portDarkG, portDarkB)
        b.addBox(0.002f, 0.0175f, 0.0185f, 0.0232f, -0.014f, 0.040f, portDarkR, portDarkG, portDarkB)

        // Placa trasera tipo selector automático ("switch") discreto en la cola de la corredera
        b.addBox(-0.0145f, 0.0145f, -0.014f, 0.015f, 0.119f, 0.129f, switchR, switchG, switchB)
        b.addBox(-0.0095f, 0.0095f, -0.006f, 0.006f, 0.127f, 0.135f, serrationR, serrationG, serrationB)

        // Miras de hierro bajas y limpias para ADS 56° (Y_world = 0.086f -> Y_local = 0.030f)
        b.addBox(-0.0125f, -0.0046f, 0.022f, 0.035f, 0.094f, 0.110f, sightR, sightG, sightB)
        b.addBox(0.0046f, 0.0125f, 0.022f, 0.035f, 0.094f, 0.110f, sightR, sightG, sightB)
        b.addBox(-0.0105f, -0.0058f, 0.026f, 0.031f, 0.109f, 0.112f, dotR, dotG, dotB)
        b.addBox(0.0058f, 0.0105f, 0.026f, 0.031f, 0.109f, 0.112f, dotR, dotG, dotB)
        b.addBox(-0.0026f, 0.0026f, 0.022f, 0.032f, -0.124f, -0.110f, sightR, sightG, sightB)
        b.addBox(-0.0022f, 0.0022f, 0.027f, 0.032f, -0.118f, -0.109f, dotR, dotG, dotB)
    }

    private fun buildGlock19MagGeometry(b: VertexBuilder) {
        // Cargador extendido de 33 balas negro mate (origen local en reloadPivot = (0f, -0.105f, 0.073f))
        val magR = 0.068f; val magG = 0.072f; val magB = 0.080f
        val magRibR = 0.112f; val magRibG = 0.118f; val magRibB = 0.132f
        val baseR = 0.056f; val baseG = 0.060f; val baseB = 0.068f

        // Cuerpo largo del cargador extendido sobresaliendo claramente bajo la empuñadura
        b.addTiltedBlockZ(
            halfWidth = 0.0138f,
            yTop = 0.105f,
            yBot = -0.145f,
            zTopFront = -0.0475f,
            zTopBack = -0.0035f,
            zBotFront = 0.0132f,
            zBotBack = 0.0572f,
            r = magR, g = magG, b = magB
        )
        // Nervios/marcas laterales sutiles de capacidad extendida (-X y +X)
        b.addTiltedBlockZ(
            halfWidth = 0.0148f,
            yTop = -0.036f,
            yBot = -0.044f,
            zTopFront = -0.0142f,
            zTopBack = 0.0318f,
            zBotFront = -0.0122f,
            zBotBack = 0.0338f,
            r = magRibR, g = magRibG, b = magRibB
        )
        b.addTiltedBlockZ(
            halfWidth = 0.0148f,
            yTop = -0.086f,
            yBot = -0.094f,
            zTopFront = -0.0020f,
            zTopBack = 0.0440f,
            zBotFront = 0.0000f,
            zBotBack = 0.0460f,
            r = magRibR, g = magRibG, b = magRibB
        )
        // Base inferior más ancha característica del cargador extendido
        b.addTiltedBlockZ(
            halfWidth = 0.0185f,
            yTop = -0.142f,
            yBot = -0.166f,
            zTopFront = 0.009f,
            zTopBack = 0.064f,
            zBotFront = 0.013f,
            zBotBack = 0.068f,
            r = baseR, g = baseG, b = baseB
        )
        b.addTiltedBlockZ(
            halfWidth = 0.0195f,
            yTop = -0.158f,
            yBot = -0.167f,
            zTopFront = 0.012f,
            zTopBack = 0.067f,
            zBotFront = 0.014f,
            zBotBack = 0.069f,
            r = magRibR, g = magRibG, b = magRibB
        )
    }

    private class VertexBuilder(initialCapacityFloats: Int) {
        private var data: FloatArray = FloatArray(initialCapacityFloats)
        private var size: Int = 0

        fun reset() {
            size = 0
        }

        fun toMeshEntry(id: String): MeshEntry {
            var minX = Float.POSITIVE_INFINITY
            var maxX = Float.NEGATIVE_INFINITY
            var minY = Float.POSITIVE_INFINITY
            var maxY = Float.NEGATIVE_INFINITY
            var minZ = Float.POSITIVE_INFINITY
            var maxZ = Float.NEGATIVE_INFINITY
            var i = 0
            while (i + 2 < size) {
                val vx = data[i]
                val vy = data[i + 1]
                val vz = data[i + 2]
                if (vx < minX) minX = vx
                if (vx > maxX) maxX = vx
                if (vy < minY) minY = vy
                if (vy > maxY) maxY = vy
                if (vz < minZ) minZ = vz
                if (vz > maxZ) maxZ = vz
                i += FLOATS_PER_VERTEX
            }
            if (size == 0) {
                minX = -0.1f; maxX = 0.1f
                minY = -0.1f; maxY = 0.1f
                minZ = -0.2f; maxZ = 0.2f
            }
            val bb = ByteBuffer.allocateDirect(size * BYTES_PER_FLOAT)
            bb.order(ByteOrder.nativeOrder())
            val fb = bb.asFloatBuffer()
            fb.put(data, 0, size)
            fb.position(0)
            return MeshEntry(id, fb, size / FLOATS_PER_VERTEX, minX, maxX, minY, maxY, minZ, maxZ)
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

        fun addRawTri(
            ax: Float, ay: Float, az: Float, nax: Float, nay: Float, naz: Float, ar: Float, ag: Float, ab: Float,
            bx: Float, by: Float, bz: Float, nbx: Float, nby: Float, nbz: Float, br: Float, bg: Float, bb: Float,
            cx: Float, cy: Float, cz: Float, ncx: Float, ncy: Float, ncz: Float, cr: Float, cg: Float, cb: Float
        ) {
            emitVertex(ax, ay, az, nax, nay, naz, ar, ag, ab)
            emitVertex(bx, by, bz, nbx, nby, nbz, br, bg, bb)
            emitVertex(cx, cy, cz, ncx, ncy, ncz, cr, cg, cb)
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

        fun addBeamSegment(
            x0: Float, y0: Float, z0: Float,
            x1: Float, y1: Float, z1: Float,
            halfW: Float, halfH: Float,
            r: Float, g: Float, b: Float
        ) {
            var dx = x1 - x0
            var dy = y1 - y0
            var dz = z1 - z0
            val len = sqrt(dx * dx + dy * dy + dz * dz)
            if (len < 1e-5f) return
            val inv = 1f / len
            dx *= inv; dy *= inv; dz *= inv

            var refX = 0f; var refY = 1f; var refZ = 0f
            if (kotlin.math.abs(dy) > 0.92f) {
                refX = 1f; refY = 0f; refZ = 0f
            }
            var sx = dy * refZ - dz * refY
            var sy = dz * refX - dx * refZ
            var sz = dx * refY - dy * refX
            val sLen = sqrt(sx * sx + sy * sy + sz * sz)
            if (sLen < 1e-5f) return
            val invS = 1f / sLen
            sx *= invS; sy *= invS; sz *= invS

            val ux = sy * dz - sz * dy
            val uy = sz * dx - sx * dz
            val uz = sx * dy - sy * dx

            val rx = sx * halfW; val ry = sy * halfW; val rz = sz * halfW
            val hx = ux * halfH; val hy = uy * halfH; val hz = uz * halfH

            val tr0x = x0 + rx + hx; val tr0y = y0 + ry + hy; val tr0z = z0 + rz + hz
            val br0x = x0 + rx - hx; val br0y = y0 + ry - hy; val br0z = z0 + rz - hz
            val bl0x = x0 - rx - hx; val bl0y = y0 - ry - hy; val bl0z = z0 - rz - hz
            val tl0x = x0 - rx + hx; val tl0y = y0 - ry + hy; val tl0z = z0 - rz + hz

            val tr1x = x1 + rx + hx; val tr1y = y1 + ry + hy; val tr1z = z1 + rz + hz
            val br1x = x1 + rx - hx; val br1y = y1 + ry - hy; val br1z = z1 + rz - hz
            val bl1x = x1 - rx - hx; val bl1y = y1 - ry - hy; val bl1z = z1 - rz - hz
            val tl1x = x1 - rx + hx; val tl1y = y1 - ry + hy; val tl1z = z1 - rz + hz

            // Front (+d)
            emitQuad(tr1x, tr1y, tr1z, br1x, br1y, br1z, bl1x, bl1y, bl1z, tl1x, tl1y, tl1z, r, g, b)
            // Back (-d)
            emitQuad(tl0x, tl0y, tl0z, bl0x, bl0y, bl0z, br0x, br0y, br0z, tr0x, tr0y, tr0z, r, g, b)
            // Right (+side)
            emitQuad(tr0x, tr0y, tr0z, br0x, br0y, br0z, br1x, br1y, br1z, tr1x, tr1y, tr1z, r, g, b)
            // Left (-side)
            emitQuad(tl1x, tl1y, tl1z, bl1x, bl1y, bl1z, bl0x, bl0y, bl0z, tl0x, tl0y, tl0z, r, g, b)
            // Top (+up)
            emitQuad(tr0x, tr0y, tr0z, tr1x, tr1y, tr1z, tl1x, tl1y, tl1z, tl0x, tl0y, tl0z, r, g, b)
            // Bottom (-up)
            emitQuad(br1x, br1y, br1z, br0x, br0y, br0z, bl0x, bl0y, bl0z, bl1x, bl1y, bl1z, r, g, b)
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

        fun addProfilePrismX(
            halfWidth: Float,
            yTop0: Float, zTop0: Float,
            yBot0: Float, zBot0: Float,
            yTop1: Float, zTop1: Float,
            yBot1: Float, zBot1: Float,
            r: Float, g: Float, b: Float
        ) {
            val minX = -halfWidth
            val maxX = halfWidth
            // Right (+X)
            emitQuad(
                maxX, yTop0, zTop0,
                maxX, yBot0, zBot0,
                maxX, yBot1, zBot1,
                maxX, yTop1, zTop1,
                r, g, b
            )
            // Left (-X)
            emitQuad(
                minX, yTop1, zTop1,
                minX, yBot1, zBot1,
                minX, yBot0, zBot0,
                minX, yTop0, zTop0,
                r, g, b
            )
            // Back (+Z / start edge)
            emitQuad(
                minX, yTop0, zTop0,
                minX, yBot0, zBot0,
                maxX, yBot0, zBot0,
                maxX, yTop0, zTop0,
                r, g, b
            )
            // Front (-Z / end edge)
            emitQuad(
                maxX, yTop1, zTop1,
                maxX, yBot1, zBot1,
                minX, yBot1, zBot1,
                minX, yTop1, zTop1,
                r, g, b
            )
            // Top / outer spine
            emitQuad(
                maxX, yTop0, zTop0,
                maxX, yTop1, zTop1,
                minX, yTop1, zTop1,
                minX, yTop0, zTop0,
                r, g, b
            )
            // Bottom / inner edge
            emitQuad(
                maxX, yBot1, zBot1,
                maxX, yBot0, zBot0,
                minX, yBot0, zBot0,
                minX, yBot1, zBot1,
                r, g, b
            )
        }

        fun addHollowRingYZ(
            cy: Float, cz: Float,
            innerRadius: Float, outerRadius: Float,
            halfWidth: Float, segments: Int,
            r: Float, g: Float, b: Float
        ) {
            val minX = -halfWidth
            val maxX = halfWidth
            val twoPi = 6.28318530718
            for (s in 0 until segments) {
                val a0 = (s.toDouble() / segments.toDouble()) * twoPi
                val a1 = ((s + 1).toDouble() / segments.toDouble()) * twoPi
                val cos0 = cos(a0).toFloat()
                val sin0 = sin(a0).toFloat()
                val cos1 = cos(a1).toFloat()
                val sin1 = sin(a1).toFloat()

                val yOut0 = cy + sin0 * outerRadius
                val zOut0 = cz + cos0 * outerRadius
                val yOut1 = cy + sin1 * outerRadius
                val zOut1 = cz + cos1 * outerRadius

                val yIn0 = cy + sin0 * innerRadius
                val zIn0 = cz + cos0 * innerRadius
                val yIn1 = cy + sin1 * innerRadius
                val zIn1 = cz + cos1 * innerRadius

                // Right face (+X)
                emitQuad(
                    maxX, yOut0, zOut0,
                    maxX, yIn0, zIn0,
                    maxX, yIn1, zIn1,
                    maxX, yOut1, zOut1,
                    r, g, b
                )
                // Left face (-X)
                emitQuad(
                    minX, yOut1, zOut1,
                    minX, yIn1, zIn1,
                    minX, yIn0, zIn0,
                    minX, yOut0, zOut0,
                    r, g, b
                )
                // Outer rim
                emitQuad(
                    maxX, yOut0, zOut0,
                    maxX, yOut1, zOut1,
                    minX, yOut1, zOut1,
                    minX, yOut0, zOut0,
                    r, g, b
                )
                // Inner hole rim
                emitQuad(
                    maxX, yIn1, zIn1,
                    maxX, yIn0, zIn0,
                    minX, yIn0, zIn0,
                    minX, yIn1, zIn1,
                    r, g, b
                )
            }
        }

        fun addHollowTubeZ(
            cx: Float, cy: Float,
            innerRadius: Float, outerRadius: Float,
            minZ: Float, maxZ: Float,
            segments: Int,
            r: Float, g: Float, b: Float
        ) {
            val twoPi = 6.28318530718
            for (s in 0 until segments) {
                val a0 = (s.toDouble() / segments.toDouble()) * twoPi
                val a1 = ((s + 1).toDouble() / segments.toDouble()) * twoPi
                val cos0 = cos(a0).toFloat()
                val sin0 = sin(a0).toFloat()
                val cos1 = cos(a1).toFloat()
                val sin1 = sin(a1).toFloat()

                val ox0 = cx + cos0 * outerRadius
                val oy0 = cy + sin0 * outerRadius
                val ox1 = cx + cos1 * outerRadius
                val oy1 = cy + sin1 * outerRadius

                val ix0 = cx + cos0 * innerRadius
                val iy0 = cy + sin0 * innerRadius
                val ix1 = cx + cos1 * innerRadius
                val iy1 = cy + sin1 * innerRadius

                // Outer wall
                emitQuad(ox0, oy0, maxZ, ox0, oy0, minZ, ox1, oy1, minZ, ox1, oy1, maxZ, r, g, b)
                // Inner wall (facing inward)
                emitQuad(ix1, iy1, maxZ, ix1, iy1, minZ, ix0, iy0, minZ, ix0, iy0, maxZ, r, g, b)
                // Front cap (-Z outward, CCW)
                emitQuad(ox0, oy0, minZ, ix0, iy0, minZ, ix1, iy1, minZ, ox1, oy1, minZ, r, g, b)
                // Back cap (+Z outward, CCW)
                emitQuad(ox1, oy1, maxZ, ix1, iy1, maxZ, ix0, iy0, maxZ, ox0, oy0, maxZ, r, g, b)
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
        const val MESH_ARMOR_PLATE: String = "armor_plate"
    }
}
