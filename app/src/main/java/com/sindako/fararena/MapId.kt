package com.sindako.fararena

/**
 * Mapas oficiales seleccionables en FAR: Arena FPS.
 *
 * - [SUN_ARENA]: Mapa heredado de cielo brillante (32 × 38 m) — FFA / TDM.
 * - [OPEN_FIELD]: Llanura táctica amplia (80 × 96 m) con búnker central, ruinas, vehículos y arboledas — FFA / TDM.
 * - [NEXTERRA_BASIN]: Cuenca futurista/natural exclusiva de Battle Royale (120 × 120 m) — BR.
 */
enum class MapId(
    val wireCode: Int,
    val id: String,
    val displayName: String,
    val shortLabel: String,
    val dimensionsLabel: String,
    val description: String,
    val supportedModes: List<GameMode>
) {
    SUN_ARENA(
        wireCode = 2,
        id = "sun_arena",
        displayName = "Sun Arena",
        shortLabel = "SUN_ARENA",
        dimensionsLabel = "32 × 38 m",
        description = "Cielo brillante · Vehículos averiados, contenedores y torres",
        supportedModes = listOf(GameMode.FFA, GameMode.TDM)
    ),
    OPEN_FIELD(
        wireCode = 3,
        id = "open_field",
        displayName = "Campo Abierto",
        shortLabel = "CAMPO",
        dimensionsLabel = "80 × 96 m",
        description = "Llanura táctica · Búnker central, muros en ruinas, vehículos y arboledas",
        supportedModes = listOf(GameMode.FFA, GameMode.TDM)
    ),
    NEXTERRA_BASIN(
        wireCode = 4,
        id = "nexterra_basin",
        displayName = "Nexterra Basin",
        shortLabel = "NEXTERRA",
        dimensionsLabel = "120 × 120 m",
        description = "Complejo futurista · Núcleo central, zona industrial, lomas y vegetación",
        supportedModes = listOf(GameMode.BR)
    );

    fun supportsMode(mode: GameMode): Boolean = supportedModes.contains(mode)

    fun stepped(delta: Int): MapId {
        val all = values()
        val nextIdx = ((ordinal + delta) % all.size + all.size) % all.size
        return all[nextIdx]
    }

    fun steppedForMode(mode: GameMode, delta: Int): MapId {
        val pool = forMode(mode)
        if (pool.isEmpty()) return SUN_ARENA
        if (pool.size == 1) return pool[0]
        var currentIdx = -1
        for (i in pool.indices) {
            if (pool[i] == this) {
                currentIdx = i
                break
            }
        }
        if (currentIdx < 0) return pool[0]
        val nextIdx = ((currentIdx + delta) % pool.size + pool.size) % pool.size
        return pool[nextIdx]
    }

    fun ensureSupportedForMode(mode: GameMode): MapId {
        return if (supportsMode(mode)) this else defaultForMode(mode)
    }

    companion object {
        private val MAPS_BY_MODE: Array<Array<MapId>> = Array(GameMode.values().size) { modeOrdinal ->
            val mode = GameMode.values()[modeOrdinal]
            values().filter { it.supportsMode(mode) }.toTypedArray()
        }

        /** Devuelve los mapas prefiltrados para [mode] (cero allocs en runtime). */
        fun forMode(mode: GameMode): Array<MapId> {
            return MAPS_BY_MODE[mode.ordinal]
        }

        fun defaultForMode(mode: GameMode): MapId {
            val pool = forMode(mode)
            return if (pool.isNotEmpty()) pool[0] else SUN_ARENA
        }

        fun fromCode(code: Int): MapId {
            val all = values()
            for (i in all.indices) {
                if (all[i].wireCode == code) return all[i]
            }
            return SUN_ARENA
        }

        fun fromWireName(name: String?): MapId {
            if (name.isNullOrEmpty()) return SUN_ARENA
            val clean = name.trim()
            val all = values()
            for (i in all.indices) {
                if (all[i].name.equals(clean, ignoreCase = true) ||
                    all[i].id.equals(clean, ignoreCase = true)
                ) {
                    return all[i]
                }
            }
            return SUN_ARENA
        }
    }
}
