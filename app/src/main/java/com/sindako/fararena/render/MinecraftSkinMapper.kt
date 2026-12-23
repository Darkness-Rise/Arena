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
            (width == HD_SKIN_SIZE && height == HD_SKIN_SIZE)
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
        uvInsetTexels: Float = 0.08f
    ): Int {
        var idx = startIndex
        val invW = 1.0f / texWidth.toFloat()
        val invH = 1.0f / texHeight.toFloat()
        val scaleX = texWidth.toFloat() / BASE_SKIN_SIZE.toFloat()
        val scaleY = texHeight.toFloat() / BASE_SKIN_SIZE.toFloat()

        val u = box.u.toFloat()
        val v = box.v.toFloat()
        val w = box.w.toFloat()
        val h = box.h.toFloat()
        val d = box.d.toFloat()

        val epsU = uvInsetTexels * invW
        val epsV = uvInsetTexels * invH

        // Helper inline para escribir 1 vértice
        fun putV(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float, su: Float, sv: Float) {
            out[idx++] = x
            out[idx++] = y
            out[idx++] = z
            out[idx++] = nx
            out[idx++] = ny
            out[idx++] = nz
            out[idx++] = su
            out[idx++] = sv
        }

        fun uCoord(px: Float, isRightEdge: Boolean): Float {
            val base = (px * scaleX) * invW
            return if (isRightEdge) base - epsU else base + epsU
        }

        fun vCoord(py: Float, isBottomEdge: Boolean): Float {
            val base = (py * scaleY) * invH
            return if (isBottomEdge) base - epsV else base + epsV
        }

        // 1. Cara frontal (-Z, normal 0,0,-1) -> UV (u+d, v+d, w, h)
        run {
            val u0 = uCoord(u + d, false)
            val u1 = uCoord(u + d + w, true)
            val v0 = vCoord(v + d, false)
            val v1 = vCoord(v + d + h, true)
            // TL (+X, +Y, -Z), BL (+X, -Y, -Z), BR (-X, -Y, -Z), TR (-X, +Y, -Z)
            putV(maxX, maxY, minZ, 0f, 0f, -1f, u0, v0)
            putV(maxX, minY, minZ, 0f, 0f, -1f, u0, v1)
            putV(minX, minY, minZ, 0f, 0f, -1f, u1, v1)

            putV(maxX, maxY, minZ, 0f, 0f, -1f, u0, v0)
            putV(minX, minY, minZ, 0f, 0f, -1f, u1, v1)
            putV(minX, maxY, minZ, 0f, 0f, -1f, u1, v0)
        }

        // 2. Cara trasera (+Z, normal 0,0,+1) -> UV (u+2d+w, v+d, w, h)
        run {
            val u0 = uCoord(u + 2f * d + w, false)
            val u1 = uCoord(u + 2f * d + 2f * w, true)
            val v0 = vCoord(v + d, false)
            val v1 = vCoord(v + d + h, true)
            // TL (-X, +Y, +Z), BL (-X, -Y, +Z), BR (+X, -Y, +Z), TR (+X, +Y, +Z)
            putV(minX, maxY, maxZ, 0f, 0f, 1f, u0, v0)
            putV(minX, minY, maxZ, 0f, 0f, 1f, u0, v1)
            putV(maxX, minY, maxZ, 0f, 0f, 1f, u1, v1)

            putV(minX, maxY, maxZ, 0f, 0f, 1f, u0, v0)
            putV(maxX, minY, maxZ, 0f, 0f, 1f, u1, v1)
            putV(maxX, maxY, maxZ, 0f, 0f, 1f, u1, v0)
        }

        // 3. Lado derecho del personaje (+X, normal +1,0,0) -> UV (u, v+d, d, h)
        run {
            val u0 = uCoord(u, false)
            val u1 = uCoord(u + d, true)
            val v0 = vCoord(v + d, false)
            val v1 = vCoord(v + d + h, true)
            // TL (+X, +Y, +Z), BL (+X, -Y, +Z), BR (+X, -Y, -Z), TR (+X, +Y, -Z)
            putV(maxX, maxY, maxZ, 1f, 0f, 0f, u0, v0)
            putV(maxX, minY, maxZ, 1f, 0f, 0f, u0, v1)
            putV(maxX, minY, minZ, 1f, 0f, 0f, u1, v1)

            putV(maxX, maxY, maxZ, 1f, 0f, 0f, u0, v0)
            putV(maxX, minY, minZ, 1f, 0f, 0f, u1, v1)
            putV(maxX, maxY, minZ, 1f, 0f, 0f, u1, v0)
        }

        // 4. Lado izquierdo del personaje (-X, normal -1,0,0) -> UV (u+d+w, v+d, d, h)
        run {
            val u0 = uCoord(u + d + w, false)
            val u1 = uCoord(u + 2f * d + w, true)
            val v0 = vCoord(v + d, false)
            val v1 = vCoord(v + d + h, true)
            // TL (-X, +Y, -Z), BL (-X, -Y, -Z), BR (-X, -Y, +Z), TR (-X, +Y, +Z)
            putV(minX, maxY, minZ, -1f, 0f, 0f, u0, v0)
            putV(minX, minY, minZ, -1f, 0f, 0f, u0, v1)
            putV(minX, minY, maxZ, -1f, 0f, 0f, u1, v1)

            putV(minX, maxY, minZ, -1f, 0f, 0f, u0, v0)
            putV(minX, minY, maxZ, -1f, 0f, 0f, u1, v1)
            putV(minX, maxY, maxZ, -1f, 0f, 0f, u1, v0)
        }

        // 5. Cara superior (+Y, normal 0,+1,0) -> UV (u+d, v, w, d)
        run {
            val u0 = uCoord(u + d, false)
            val u1 = uCoord(u + d + w, true)
            val v0 = vCoord(v, false)
            val v1 = vCoord(v + d, true)
            // TL (+X, +Y, +Z), BL (+X, +Y, -Z), BR (-X, +Y, -Z), TR (-X, +Y, +Z)
            putV(maxX, maxY, maxZ, 0f, 1f, 0f, u0, v0)
            putV(maxX, maxY, minZ, 0f, 1f, 0f, u0, v1)
            putV(minX, maxY, minZ, 0f, 1f, 0f, u1, v1)

            putV(maxX, maxY, maxZ, 0f, 1f, 0f, u0, v0)
            putV(minX, maxY, minZ, 0f, 1f, 0f, u1, v1)
            putV(minX, maxY, maxZ, 0f, 1f, 0f, u1, v0)
        }

        // 6. Cara inferior (-Y, normal 0,-1,0) -> UV (u+d+w, v, w, d)
        run {
            val u0 = uCoord(u + d + w, false)
            val u1 = uCoord(u + d + 2f * w, true)
            val v0 = vCoord(v, false)
            val v1 = vCoord(v + d, true)
            // TL (+X, -Y, -Z), BL (+X, -Y, +Z), BR (-X, -Y, +Z), TR (-X, -Y, -Z)
            putV(maxX, minY, minZ, 0f, -1f, 0f, u0, v0)
            putV(maxX, minY, maxZ, 0f, -1f, 0f, u0, v1)
            putV(minX, minY, maxZ, 0f, -1f, 0f, u1, v1)

            putV(maxX, minY, minZ, 0f, -1f, 0f, u0, v0)
            putV(minX, minY, maxZ, 0f, -1f, 0f, u1, v1)
            putV(minX, minY, minZ, 0f, -1f, 0f, u1, v0)
        }

        return idx
    }
}
