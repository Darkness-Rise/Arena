package com.sindako.fararena

/**
 * Estados de supervivencia de un jugador dentro de una ronda táctica 4v4 sin respawn.
 */
enum class PlayerLifeState(val code: Int) {
    ALIVE(0),
    KNOCKED(1),
    ELIMINATED(2);

    companion object {
        const val BLEED_DURATION_MS: Long = 160_000L
        const val KNOCKED_MAX_HP: Int = 200
        const val DOWNED_MAX_HP: Float = 200f
        const val DOWNED_FAST_DRAIN_THRESHOLD: Float = 60f
        const val DOWNED_SLOW_DRAIN_PER_SEC: Float = 1f
        const val DOWNED_FAST_DRAIN_PER_SEC: Float = 3f
        const val REVIVE_DURATION_MS: Long = 2_500L
        const val REVIVE_RADIUS: Float = 2.6f
        const val REVIVE_RADIUS_SQ: Float = REVIVE_RADIUS * REVIVE_RADIUS
        const val REVIVE_RETURN_HP: Int = 90
        const val INTERMISSION_MS: Long = 3_500L
        const val PREP_DURATION_MS: Long = 6_000L

        fun fromCode(code: Int): PlayerLifeState {
            return when (code) {
                KNOCKED.code -> KNOCKED
                ELIMINATED.code -> ELIMINATED
                else -> ALIVE
            }
        }
    }
}
