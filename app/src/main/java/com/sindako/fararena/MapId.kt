package com.sindako.fararena

/**
 * Mapas oficiales seleccionables en FAR: Arena FPS.
 *
 * - [ARENA_CORE]: Arena Central de 3 carriles con monolito central.
 * - [CARGO_YARD]: Patio de Contenedores industrial con rutas escalonadas y coberturas altas.
 */
enum class MapId(
    val wireCode: Int,
    val displayName: String,
    val shortLabel: String,
    val dimensionsLabel: String,
    val description: String
) {
    ARENA_CORE(
        wireCode = 0,
        displayName = "Arena Central",
        shortLabel = "CENTRAL",
        dimensionsLabel = "27 × 33 m",
        description = "3 carriles simétricos · Monolito central y flanqueo lateral"
    ),
    CARGO_YARD(
        wireCode = 1,
        displayName = "Patio de Contenedores",
        shortLabel = "CONTENEDORES",
        dimensionsLabel = "30 × 36 m",
        description = "Contenedores industriales · Pasillos cruzados y plataformas"
    ),
    SUN_ARENA(
        wireCode = 2,
        displayName = "Sun Arena",
        shortLabel = "SUN_ARENA",
        dimensionsLabel = "32 × 38 m",
        description = "Cielo brillante · Vehículos averiados, contenedores y torres"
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
            return ARENA_CORE
        }

        fun fromWireName(name: String?): MapId {
            if (name.isNullOrEmpty()) return ARENA_CORE
            val all = values()
            for (i in all.indices) {
                if (all[i].name == name) return all[i]
            }
            return ARENA_CORE
        }
    }
}
