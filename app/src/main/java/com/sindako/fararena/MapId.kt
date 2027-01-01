package com.sindako.fararena

/**
 * Mapas oficiales seleccionables en FAR: Arena FPS.
 *
 * - [SUN_ARENA]: Mapa heredado de cielo brillante (32 × 38 m).
 * - [OPEN_FIELD]: Llanura táctica amplia (80 × 96 m) con búnker central, ruinas, vehículos y arboledas.
 */
enum class MapId(
    val wireCode: Int,
    val displayName: String,
    val shortLabel: String,
    val dimensionsLabel: String,
    val description: String
) {
    SUN_ARENA(
        wireCode = 2,
        displayName = "Sun Arena",
        shortLabel = "SUN_ARENA",
        dimensionsLabel = "32 × 38 m",
        description = "Cielo brillante · Vehículos averiados, contenedores y torres"
    ),
    OPEN_FIELD(
        wireCode = 3,
        displayName = "Campo Abierto",
        shortLabel = "CAMPO",
        dimensionsLabel = "80 × 96 m",
        description = "Llanura táctica · Búnker central, muros en ruinas, vehículos y arboledas"
    );

    fun stepped(delta: Int): MapId {
        val all = values()
        val nextIdx = ((ordinal + delta) % all.size + all.size) % all.size
        return all[nextIdx]
    }

    companion object {
        fun fromCode(code: Int): MapId {
            val all = values()
            for (i in all.indices) {
                if (all[i].wireCode == code) return all[i]
            }
            return SUN_ARENA
        }

        fun fromWireName(name: String?): MapId {
            if (name.isNullOrEmpty()) return SUN_ARENA
            val all = values()
            for (i in all.indices) {
                if (all[i].name == name) return all[i]
            }
            return SUN_ARENA
        }
    }
}
