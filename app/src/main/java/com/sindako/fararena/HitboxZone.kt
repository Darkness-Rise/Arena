package com.sindako.fararena

import com.sindako.fararena.render.PlayerRig

private const val ENUM_PRIORITY_LIMB: Int = 1
private const val ENUM_PRIORITY_TORSO: Int = 2
private const val ENUM_PRIORITY_HEAD: Int = 3

/**
 * Zonas anatómicas de impacto correspondientes 1:1 con las 10 sub-cajas del rig Minecraft.
 *
 * Incluye rango de prioridad de zona (`HEAD > TORSO > extremidades`) para evitar que los brazos
 * en pose de apuntado bloqueen impactos al pecho o la cabeza dentro de un mismo disparo.
 */
enum class HitboxZone(
    val code: Int,
    val partIndex: Int,
    val shortName: String,
    val priorityRank: Int
) {
    HEAD(0, PlayerRig.IDX_HEAD, "HEAD", ENUM_PRIORITY_HEAD),
    TORSO(1, PlayerRig.IDX_TORSO, "TORSO", ENUM_PRIORITY_TORSO),
    UPPER_ARM_L(2, PlayerRig.IDX_UPPER_ARM_LEFT, "U_ARM_L", ENUM_PRIORITY_LIMB),
    FOREARM_L(3, PlayerRig.IDX_FOREARM_LEFT, "F_ARM_L", ENUM_PRIORITY_LIMB),
    UPPER_ARM_R(4, PlayerRig.IDX_UPPER_ARM_RIGHT, "U_ARM_R", ENUM_PRIORITY_LIMB),
    FOREARM_R(5, PlayerRig.IDX_FOREARM_RIGHT, "F_ARM_R", ENUM_PRIORITY_LIMB),
    THIGH_L(6, PlayerRig.IDX_THIGH_LEFT, "THIGH_L", ENUM_PRIORITY_LIMB),
    SHIN_L(7, PlayerRig.IDX_SHIN_LEFT, "SHIN_L", ENUM_PRIORITY_LIMB),
    THIGH_R(8, PlayerRig.IDX_THIGH_RIGHT, "THIGH_R", ENUM_PRIORITY_LIMB),
    SHIN_R(9, PlayerRig.IDX_SHIN_RIGHT, "SHIN_R", ENUM_PRIORITY_LIMB),
    NONE(10, -1, "NONE", 0);

    val isHead: Boolean
        get() = this == HEAD

    val isValidHit: Boolean
        get() = this != NONE

    companion object {
        const val ZONE_COUNT: Int = 10

        const val PRIORITY_LIMB: Int = ENUM_PRIORITY_LIMB
        const val PRIORITY_TORSO: Int = ENUM_PRIORITY_TORSO
        const val PRIORITY_HEAD: Int = ENUM_PRIORITY_HEAD

        private val BY_CODE: Array<HitboxZone> = arrayOf(
            HEAD,
            TORSO,
            UPPER_ARM_L,
            FOREARM_L,
            UPPER_ARM_R,
            FOREARM_R,
            THIGH_L,
            SHIN_L,
            THIGH_R,
            SHIN_R,
            NONE
        )

        fun fromCode(code: Int): HitboxZone {
            return if (code in 0 until ZONE_COUNT) BY_CODE[code] else NONE
        }

        fun fromPartIndex(partIndex: Int): HitboxZone {
            return when (partIndex) {
                PlayerRig.IDX_HEAD -> HEAD
                PlayerRig.IDX_TORSO -> TORSO
                PlayerRig.IDX_ARM_LEFT, PlayerRig.IDX_UPPER_ARM_LEFT -> UPPER_ARM_L
                PlayerRig.IDX_FOREARM_LEFT -> FOREARM_L
                PlayerRig.IDX_ARM_RIGHT, PlayerRig.IDX_UPPER_ARM_RIGHT -> UPPER_ARM_R
                PlayerRig.IDX_FOREARM_RIGHT -> FOREARM_R
                PlayerRig.IDX_LEG_LEFT, PlayerRig.IDX_THIGH_LEFT -> THIGH_L
                PlayerRig.IDX_SHIN_LEFT -> SHIN_L
                PlayerRig.IDX_LEG_RIGHT, PlayerRig.IDX_THIGH_RIGHT -> THIGH_R
                PlayerRig.IDX_SHIN_RIGHT -> SHIN_R
                else -> NONE
            }
        }
    }
}
