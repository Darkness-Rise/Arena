package com.sindako.fararena

import com.sindako.fararena.render.PlayerRig

/**
 * Zonas anatómicas de impacto correspondientes 1:1 con las 6 partes del rig Minecraft.
 */
enum class HitboxZone(
    val code: Int,
    val partIndex: Int,
    val shortName: String
) {
    HEAD(0, PlayerRig.IDX_HEAD, "HEAD"),
    TORSO(1, PlayerRig.IDX_TORSO, "TORSO"),
    ARM_L(2, PlayerRig.IDX_ARM_LEFT, "ARM_L"),
    ARM_R(3, PlayerRig.IDX_ARM_RIGHT, "ARM_R"),
    LEG_L(4, PlayerRig.IDX_LEG_LEFT, "LEG_L"),
    LEG_R(5, PlayerRig.IDX_LEG_RIGHT, "LEG_R"),
    NONE(6, -1, "NONE");

    val isHead: Boolean
        get() = this == HEAD

    val isValidHit: Boolean
        get() = this != NONE

    companion object {
        const val ZONE_COUNT: Int = 6

        private val BY_CODE: Array<HitboxZone> = arrayOf(
            HEAD, TORSO, ARM_L, ARM_R, LEG_L, LEG_R, NONE
        )

        fun fromCode(code: Int): HitboxZone {
            return if (code in 0..5) BY_CODE[code] else NONE
        }

        fun fromPartIndex(partIndex: Int): HitboxZone {
            return if (partIndex in 0..5) BY_CODE[partIndex] else NONE
        }
    }
}
