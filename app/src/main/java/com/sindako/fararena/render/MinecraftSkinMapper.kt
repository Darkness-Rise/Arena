package com.sindako.fararena.render

/**
 * Mapeador de coordenadas UV para skins estándar de Minecraft (64x64 y 128x128).
 *
 * Todas las cajas usan las dimensiones base 64x64 y se normalizan con el tamaño
 * real de la textura (`texWidth` / `texHeight`), aplicando un pequeño inset
 * cuando el filtrado es lineal para evitar sangrado entre caras contiguas.
 */
object MinecraftSkinMapper {

    const val BASE_SKIN_SIZE: Int = 64
    const val HD_SKIN_SIZE: Int = 128
    const val UHD_SKIN_SIZE: Int = 512

    enum class ArmModel(val code: Int, val widthPx: Float, val label: String) {
        CLASSIC(0, 4f, "Clásico (4px)"),
        SLIM(1, 3f, "Slim (3px)");

        companion object {
            fun fromCode(code: Int): ArmModel {
                return if (code == SLIM.code) SLIM else CLASSIC
            }
        }
    }

    enum class BodyPart {
        HEAD,
        TORSO,
        ARM_LEFT,
        ARM_RIGHT,
        LEG_LEFT,
        LEG_RIGHT
    }

    /**
     * Definición de una caja UV en espacio base 64x64.
     * `u, v`: esquina superior izquierda del bloque UV.
     * `w, h, d`: ancho (X), alto (Y), profundidad (Z) en píxeles de Minecraft.
     */
    class BoxUv(
        val u: Int,
        val v: Int,
        val w: Int,
        val h: Int,
        val d: Int
    )

    // --- Capa base (64x64 moderno, escalado automáticamente a 128x128) ---
    val HEAD_BASE: BoxUv = BoxUv(0, 0, 8, 8, 8)
    val TORSO_BASE: BoxUv = BoxUv(16, 16, 8, 12, 4)
    val LEG_RIGHT_BASE: BoxUv = BoxUv(0, 16, 4, 12, 4)
    val LEG_LEFT_BASE: BoxUv = BoxUv(16, 48, 4, 12, 4)
    val ARM_RIGHT_CLASSIC_BASE: BoxUv = BoxUv(40, 16, 4, 12, 4)
    val ARM_LEFT_CLASSIC_BASE: BoxUv = BoxUv(32, 48, 4, 12, 4)
    val ARM_RIGHT_SLIM_BASE: BoxUv = BoxUv(40, 16, 3, 12, 4)
    val ARM_LEFT_SLIM_BASE: BoxUv = BoxUv(32, 48, 3, 12, 4)

    // --- Capa exterior / overlay (hat, jacket, sleeves, pants) ---
    val HEAD_OVERLAY: BoxUv = BoxUv(32, 0, 8, 8, 8)
    val TORSO_OVERLAY: BoxUv = BoxUv(16, 32, 8, 12, 4)
    val LEG_RIGHT_OVERLAY: BoxUv = BoxUv(0, 32, 4, 12, 4)
    val LEG_LEFT_OVERLAY: BoxUv = BoxUv(0, 48, 4, 12, 4)
    val ARM_RIGHT_CLASSIC_OVERLAY: BoxUv = BoxUv(40, 32, 4, 12, 4)
    val ARM_LEFT_CLASSIC_OVERLAY: BoxUv = BoxUv(48, 48, 4, 12, 4)
    val ARM_RIGHT_SLIM_OVERLAY: BoxUv = BoxUv(40, 32, 3, 12, 4)
    val ARM_LEFT_SLIM_OVERLAY: BoxUv = BoxUv(48, 48, 3, 12, 4)

    fun isValidSkinSize(width: Int, height: Int): Boolean {
        return (width == BASE_SKIN_SIZE && height == BASE_SKIN_SIZE) ||
            (width == HD_SKIN_SIZE && height == HD_SKIN_SIZE) ||
            (width == UHD_SKIN_SIZE && height == UHD_SKIN_SIZE)
    }

    fun getBoxUv(part: BodyPart, armModel: ArmModel, overlay: Boolean): BoxUv {
        return when (part) {
            BodyPart.HEAD -> if (overlay) HEAD_OVERLAY else HEAD_BASE
            BodyPart.TORSO -> if (overlay) TORSO_OVERLAY else TORSO_BASE
            BodyPart.LEG_RIGHT -> if (overlay) LEG_RIGHT_OVERLAY else LEG_RIGHT_BASE
            BodyPart.LEG_LEFT -> if (overlay) LEG_LEFT_OVERLAY else LEG_LEFT_BASE
            BodyPart.ARM_RIGHT -> if (armModel == ArmModel.SLIM) {
                if (overlay) ARM_RIGHT_SLIM_OVERLAY else ARM_RIGHT_SLIM_BASE
            } else {
                if (overlay) ARM_RIGHT_CLASSIC_OVERLAY else ARM_RIGHT_CLASSIC_BASE
            }
            BodyPart.ARM_LEFT -> if (armModel == ArmModel.SLIM) {
                if (overlay) ARM_LEFT_SLIM_OVERLAY else ARM_LEFT_SLIM_BASE
            } else {
                if (overlay) ARM_LEFT_CLASSIC_OVERLAY else ARM_LEFT_CLASSIC_BASE
            }
        }
    }

    /**
     * Escribe los 36 vértices (8 floats: x,y,z,nx,ny,nz,u,v) de una caja orientada
     * en la convención local de FAR: Arena FPS:
     *   Frente = -Z, Atrás = +Z, Derecha del personaje = +X, Izquierda = -X, Arriba = +Y.
     *
     * `texWidth` y `texHeight` permiten escalar correctamente entre 64x64 y 128x128.
     */
    fun appendBoxVertices(
        out: FloatArray,
        startIndex: Int,
        minX: Float, maxX: Float,
        minY: Float, maxY: Float,
        minZ: Float, maxZ: Float,
        box: BoxUv,
        texWidth: Int = BASE_SKIN_SIZE,
        texHeight: Int = BASE_SKIN_SIZE,
        uvInsetTexels: Float = 0.08f,
        sideVOffset: Int = 0,
        capBottomVOverride: Int = -1,
        capTopUOverride: Int = -1,
        capTopVOverride: Int = -1,
        capTopWOverride: Int = -1,
        capTopDOverride: Int = -1,
        capBottomUOverride: Int = -1,
        capBottomWOverride: Int = -1,
        capBottomDOverride: Int = -1
    ): Int {
        var idx = startIndex
        val safeTexW = if (texWidth > 0) texWidth else BASE_SKIN_SIZE
        val safeTexH = if (texHeight > 0) texHeight else BASE_SKIN_SIZE
        val invW = 1.0f / safeTexW.toFloat()
        val invH = 1.0f / safeTexH.toFloat()
        val scaleX = safeTexW.toFloat() / BASE_SKIN_SIZE.toFloat()
        val scaleY = safeTexH.toFloat() / BASE_SKIN_SIZE.toFloat()

        val rawMinX = if (minX.isNaN() || minX.isInfinite()) 0f else minX
        val rawMaxX = if (maxX.isNaN() || maxX.isInfinite()) 0f else maxX
        val rawMinY = if (minY.isNaN() || minY.isInfinite()) 0f else minY
        val rawMaxY = if (maxY.isNaN() || maxY.isInfinite()) 0f else maxY
        val rawMinZ = if (minZ.isNaN() || minZ.isInfinite()) 0f else minZ
        val rawMaxZ = if (maxZ.isNaN() || maxZ.isInfinite()) 0f else maxZ

        val x0 = if (rawMinX <= rawMaxX) rawMinX else rawMaxX
        val x1 = if (rawMinX <= rawMaxX) rawMaxX else rawMinX
        val y0 = if (rawMinY <= rawMaxY) rawMinY else rawMaxY
        val y1 = if (rawMinY <= rawMaxY) rawMaxY else rawMinY
        val z0 = if (rawMinZ <= rawMaxZ) rawMinZ else rawMaxZ
        val z1 = if (rawMinZ <= rawMaxZ) rawMaxZ else rawMinZ

        val u = box.u.toFloat()
        val v = box.v.toFloat()
        val vSide = v + sideVOffset.toFloat()
        val w = box.w.toFloat()
        val h = box.h.toFloat()
        val d = box.d.toFloat()

        val safeInset = if (uvInsetTexels.isNaN() || uvInsetTexels.isInfinite() || uvInsetTexels < 0f) 0f else uvInsetTexels
        val epsU = safeInset * invW
        val epsV = safeInset * invH

        // Helper inline para escribir 1 vértice validado sin NaN
        fun putV(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float, su: Float, sv: Float) {
            out[idx++] = x
            out[idx++] = y
            out[idx++] = z
            out[idx++] = nx
            out[idx++] = ny
            out[idx++] = nz
            out[idx++] = su.coerceIn(0f, 1f)
            out[idx++] = sv.coerceIn(0f, 1f)
        }

        fun uCoord(px: Float, isRightEdge: Boolean): Float {
            val base = (px * scaleX) * invW
            return (if (isRightEdge) base - epsU else base + epsU).coerceIn(0f, 1f)
        }

        fun vCoord(py: Float, isBottomEdge: Boolean): Float {
            val base = (py * scaleY) * invH
            return (if (isBottomEdge) base - epsV else base + epsV).coerceIn(0f, 1f)
        }

        // 1. Cara frontal (-Z, normal 0,0,-1) -> UV (u+d, vSide+d, w, h)
        run {
            val u0 = uCoord(u + d, false)
            val u1 = uCoord(u + d + w, true).coerceAtLeast(u0)
            val v0 = vCoord(vSide + d, false)
            val v1 = vCoord(vSide + d + h, true).coerceAtLeast(v0)
            // TL (+X, +Y, -Z), BL (+X, -Y, -Z), BR (-X, -Y, -Z), TR (-X, +Y, -Z)
            putV(x1, y1, z0, 0f, 0f, -1f, u0, v0)
            putV(x1, y0, z0, 0f, 0f, -1f, u0, v1)
            putV(x0, y0, z0, 0f, 0f, -1f, u1, v1)

            putV(x1, y1, z0, 0f, 0f, -1f, u0, v0)
            putV(x0, y0, z0, 0f, 0f, -1f, u1, v1)
            putV(x0, y1, z0, 0f, 0f, -1f, u1, v0)
        }

        // 2. Cara trasera (+Z, normal 0,0,+1) -> UV (u+2d+w, vSide+d, w, h)
        run {
            val u0 = uCoord(u + 2f * d + w, false)
            val u1 = uCoord(u + 2f * d + 2f * w, true).coerceAtLeast(u0)
            val v0 = vCoord(vSide + d, false)
            val v1 = vCoord(vSide + d + h, true).coerceAtLeast(v0)
            // TL (-X, +Y, +Z), BL (-X, -Y, +Z), BR (+X, -Y, +Z), TR (+X, +Y, +Z)
            putV(x0, y1, z1, 0f, 0f, 1f, u0, v0)
            putV(x0, y0, z1, 0f, 0f, 1f, u0, v1)
            putV(x1, y0, z1, 0f, 0f, 1f, u1, v1)

            putV(x0, y1, z1, 0f, 0f, 1f, u0, v0)
            putV(x1, y0, z1, 0f, 0f, 1f, u1, v1)
            putV(x1, y1, z1, 0f, 0f, 1f, u1, v0)
        }

        // 3. Lado derecho del personaje (+X, normal +1,0,0) -> UV (u, vSide+d, d, h)
        run {
            val u0 = uCoord(u, false)
            val u1 = uCoord(u + d, true).coerceAtLeast(u0)
            val v0 = vCoord(vSide + d, false)
            val v1 = vCoord(vSide + d + h, true).coerceAtLeast(v0)
            // TL (+X, +Y, +Z), BL (+X, -Y, +Z), BR (+X, -Y, -Z), TR (+X, +Y, -Z)
            putV(x1, y1, z1, 1f, 0f, 0f, u0, v0)
            putV(x1, y0, z1, 1f, 0f, 0f, u0, v1)
            putV(x1, y0, z0, 1f, 0f, 0f, u1, v1)

            putV(x1, y1, z1, 1f, 0f, 0f, u0, v0)
            putV(x1, y0, z0, 1f, 0f, 0f, u1, v1)
            putV(x1, y1, z0, 1f, 0f, 0f, u1, v0)
        }

        // 4. Lado izquierdo del personaje (-X, normal -1,0,0) -> UV (u+d+w, vSide+d, d, h)
        run {
            val u0 = uCoord(u + d + w, false)
            val u1 = uCoord(u + 2f * d + w, true).coerceAtLeast(u0)
            val v0 = vCoord(vSide + d, false)
            val v1 = vCoord(vSide + d + h, true).coerceAtLeast(v0)
            // TL (-X, +Y, -Z), BL (-X, -Y, -Z), BR (-X, -Y, +Z), TR (-X, +Y, +Z)
            putV(x0, y1, z0, -1f, 0f, 0f, u0, v0)
            putV(x0, y0, z0, -1f, 0f, 0f, u0, v1)
            putV(x0, y0, z1, -1f, 0f, 0f, u1, v1)

            putV(x0, y1, z0, -1f, 0f, 0f, u0, v0)
            putV(x0, y0, z1, -1f, 0f, 0f, u1, v1)
            putV(x0, y1, z1, -1f, 0f, 0f, u1, v0)
        }

        // 5. Cara superior (+Y, normal 0,+1,0) -> UV (u+d, v, w, d) o recorte de articulación
        run {
            val topU = if (capTopUOverride >= 0) capTopUOverride.toFloat() else (u + d)
            val topV = if (capTopVOverride >= 0) capTopVOverride.toFloat() else v
            val topW = if (capTopWOverride > 0) capTopWOverride.toFloat() else w
            val topD = if (capTopDOverride > 0) capTopDOverride.toFloat() else d
            val u0 = uCoord(topU, false)
            val u1 = uCoord(topU + topW, true).coerceAtLeast(u0)
            val v0 = vCoord(topV, false)
            val v1 = vCoord(topV + topD, true).coerceAtLeast(v0)
            // TL (+X, +Y, +Z), BL (+X, +Y, -Z), BR (-X, +Y, -Z), TR (-X, +Y, +Z)
            putV(x1, y1, z1, 0f, 1f, 0f, u0, v0)
            putV(x1, y1, z0, 0f, 1f, 0f, u0, v1)
            putV(x0, y1, z0, 0f, 1f, 0f, u1, v1)

            putV(x1, y1, z1, 0f, 1f, 0f, u0, v0)
            putV(x0, y1, z0, 0f, 1f, 0f, u1, v1)
            putV(x0, y1, z1, 0f, 1f, 0f, u1, v0)
        }

        // 6. Cara inferior (-Y, normal 0,-1,0) -> UV (u+d+w, v, w, d) o recorte de articulación
        run {
            val botU = if (capBottomUOverride >= 0) capBottomUOverride.toFloat() else (u + d + w)
            val botV = if (capBottomVOverride >= 0) capBottomVOverride.toFloat() else v
            val botW = if (capBottomWOverride > 0) capBottomWOverride.toFloat() else w
            val botD = if (capBottomDOverride > 0) capBottomDOverride.toFloat() else d
            val u0 = uCoord(botU, false)
            val u1 = uCoord(botU + botW, true).coerceAtLeast(u0)
            val v0 = vCoord(botV, false)
            val v1 = vCoord(botV + botD, true).coerceAtLeast(v0)
            // TL (+X, -Y, -Z), BL (+X, -Y, +Z), BR (-X, -Y, +Z), TR (-X, -Y, -Z)
            putV(x1, y0, z0, 0f, -1f, 0f, u0, v0)
            putV(x1, y0, z1, 0f, -1f, 0f, u0, v1)
            putV(x0, y0, z1, 0f, -1f, 0f, u1, v1)

            putV(x1, y0, z0, 0f, -1f, 0f, u0, v0)
            putV(x0, y0, z1, 0f, -1f, 0f, u1, v1)
            putV(x0, y0, z0, 0f, -1f, 0f, u1, v0)
        }

        return idx
    }
}
