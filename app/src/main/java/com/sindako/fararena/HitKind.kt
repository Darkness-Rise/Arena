package com.sindako.fararena

/**
 * Tipos de impacto unificados para el hitmarker del HUD (cero asignaciones).
 */
enum class HitKind(val code: Int) {
    NONE(0),
    BODY(1),
    HEAD(2),
    SHIELD(3);

    companion object {
        fun fromCode(code: Int): HitKind = when (code) {
            1 -> BODY
            2 -> HEAD
            3 -> SHIELD
            else -> NONE
        }
    }
}
