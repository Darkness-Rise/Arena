package com.sindako.fararena

/**
 * Geometría y puntos de aparición de la arena táctica principal de 3 carriles.
 *
 * Dimensiones: 27.0 m (X en [-13.5, +13.5]) x 33.0 m (Z en [-16.5, +16.5]).
 * - Carril central con monolito/cobertura central y pasillos de flanqueo Oeste/Este.
 * - Zonas Alpha (+Z) y Bravo (-Z) simétricas para TDM + 8 spawns distribuidos para FFA.
 */
object ArenaMapData {

    const val ARENA_HALF_X: Float = 13.5f
    const val ARENA_HALF_Z: Float = 16.5f
    const val PERIMETER_WALL_HEIGHT: Float = 4.0f

    const val STYLE_WALL: Int = 0
    const val STYLE_COVER: Int = 1
    const val STYLE_CENTER: Int = 2

    class BoxObstacle(
        val minX: Float,
        val maxX: Float,
        val minY: Float,
        val maxY: Float,
        val minZ: Float,
        val maxZ: Float,
        val style: Int
    )

    class SpawnPoint(
        val x: Float,
        val z: Float,
        val yaw: Float
    )

    /**
     * Obstáculos estáticos de la arena de 3 carriles (preasignados una sola vez).
     */
    val OBSTACLES: Array<BoxObstacle> = arrayOf(
        // --- Muros divisores del carril central (separan Mid de carriles laterales con conectores) ---
        BoxObstacle(-5.05f, -4.15f, 0f, 2.8f, 3.2f, 8.5f, STYLE_WALL),
        BoxObstacle(-5.05f, -4.15f, 0f, 2.8f, -8.5f, -3.2f, STYLE_WALL),
        BoxObstacle(4.15f, 5.05f, 0f, 2.8f, 3.2f, 8.5f, STYLE_WALL),
        BoxObstacle(4.15f, 5.05f, 0f, 2.8f, -8.5f, -3.2f, STYLE_WALL),

        // --- Cobertura central (bloquea línea directa spawn-a-spawn y crea punto focal en Mid) ---
        BoxObstacle(-1.35f, 1.35f, 0f, 1.65f, -1.35f, 1.35f, STYLE_CENTER),
        // Escalonados en carril central (cobertura media agachada ~1.25 m)
        BoxObstacle(-3.2f, -1.5f, 0f, 1.25f, 4.5f, 5.4f, STYLE_COVER),
        BoxObstacle(1.5f, 3.2f, 0f, 1.25f, -5.4f, -4.5f, STYLE_COVER),
        // Cajas bajas saltables (~0.95 m) en diagonal opuesta de Mid
        BoxObstacle(1.6f, 3.1f, 0f, 0.95f, 4.5f, 5.4f, STYLE_COVER),
        BoxObstacle(-3.1f, -1.6f, 0f, 0.95f, -5.4f, -4.5f, STYLE_COVER),

        // --- Carril izquierdo (Oeste): pilar central y coberturas de flanqueo ---
        BoxObstacle(-10.2f, -8.4f, 0f, 2.65f, -0.95f, 0.95f, STYLE_WALL),
        BoxObstacle(-11.5f, -9.2f, 0f, 1.22f, 5.6f, 7.2f, STYLE_COVER),
        BoxObstacle(-11.5f, -9.2f, 0f, 1.22f, -7.2f, -5.6f, STYLE_COVER),
        BoxObstacle(-7.6f, -5.9f, 0f, 0.98f, 2.6f, 4.0f, STYLE_COVER),
        BoxObstacle(-7.6f, -5.9f, 0f, 0.98f, -4.0f, -2.6f, STYLE_COVER),

        // --- Carril derecho (Este): simétrico al carril izquierdo ---
        BoxObstacle(8.4f, 10.2f, 0f, 2.65f, -0.95f, 0.95f, STYLE_WALL),
        BoxObstacle(9.2f, 11.5f, 0f, 1.22f, 5.6f, 7.2f, STYLE_COVER),
        BoxObstacle(9.2f, 11.5f, 0f, 1.22f, -7.2f, -5.6f, STYLE_COVER),
        BoxObstacle(5.9f, 7.6f, 0f, 0.98f, 2.6f, 4.0f, STYLE_COVER),
        BoxObstacle(5.9f, 7.6f, 0f, 0.98f, -4.0f, -2.6f, STYLE_COVER),

        // --- Escudos tácticos de base Alpha (+Z) y Bravo (-Z) ---
        BoxObstacle(-3.4f, -1.2f, 0f, 1.45f, 10.8f, 11.7f, STYLE_COVER),
        BoxObstacle(1.2f, 3.4f, 0f, 1.45f, 10.8f, 11.7f, STYLE_COVER),
        BoxObstacle(-3.4f, -1.2f, 0f, 1.45f, -11.7f, -10.8f, STYLE_COVER),
        BoxObstacle(1.2f, 3.4f, 0f, 1.45f, -11.7f, -10.8f, STYLE_COVER)
    )

    val OBSTACLE_COUNT: Int = OBSTACLES.size

    /**
     * 8 puntos de aparición distribuidos por los 3 carriles y esquinas para FFA_SKIRMISH.
     */
    val FFA_SPAWNS: Array<SpawnPoint> = arrayOf(
        SpawnPoint(0f, 14.2f, 0f),
        SpawnPoint(0f, -14.2f, 3.1415927f),
        SpawnPoint(-11.2f, 10.6f, 0.65f),
        SpawnPoint(11.2f, -10.6f, -2.49f),
        SpawnPoint(-11.2f, -10.6f, 2.49f),
        SpawnPoint(11.2f, 10.6f, -0.65f),
        SpawnPoint(-11.9f, 0f, 1.5707964f),
        SpawnPoint(11.9f, 0f, -1.5707964f)
    )

    /**
     * Puntos de aparición del equipo ALPHA (zona Sur +Z, mirando hacia -Z).
     */
    val ALPHA_SPAWNS: Array<SpawnPoint> = arrayOf(
        SpawnPoint(0f, 14.3f, 0f),
        SpawnPoint(-5.4f, 14.2f, 0f),
        SpawnPoint(5.4f, 14.2f, 0f),
        SpawnPoint(-10.5f, 13.8f, 0.25f),
        SpawnPoint(10.5f, 13.8f, -0.25f),
        SpawnPoint(-2.3f, 13.5f, 0f)
    )

    /**
     * Puntos de aparición del equipo BRAVO (zona Norte -Z, mirando hacia +Z).
     */
    val BRAVO_SPAWNS: Array<SpawnPoint> = arrayOf(
        SpawnPoint(0f, -14.3f, 3.1415927f),
        SpawnPoint(-5.4f, -14.2f, 3.1415927f),
        SpawnPoint(5.4f, -14.2f, 3.1415927f),
        SpawnPoint(-10.5f, -13.8f, 2.89f),
        SpawnPoint(10.5f, -13.8f, -2.89f),
        SpawnPoint(2.3f, -13.5f, 3.1415927f)
    )

    fun initialSpawnFor(playerId: Int, mode: GameMode, team: Int): SpawnPoint {
        val pool = when {
            !mode.allowsTeams -> FFA_SPAWNS
            team == GameMode.TEAM_BRAVO -> BRAVO_SPAWNS
            else -> ALPHA_SPAWNS
        }
        val idx = (playerId and 0x7FFFFFFF) % pool.size
        return pool[idx]
    }
}
