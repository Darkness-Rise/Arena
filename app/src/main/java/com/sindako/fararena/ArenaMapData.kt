package com.sindako.fararena

/**
 * Geometría estática y puntos de aparición de los mapas oficiales de FAR: Arena FPS.
 *
 * - [MapId.ARENA_CORE]: Arena Central de 3 carriles (27.0 m × 33.0 m).
 * - [MapId.CARGO_YARD]: Patio de Contenedores industrial (30.0 m × 36.0 m).
 *
 * Todas las colecciones están preasignadas estáticamente para garantizar cero asignaciones en `onDrawFrame`.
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

    class MapSpec(
        val mapId: MapId,
        val halfX: Float,
        val halfZ: Float,
        val perimeterHeight: Float,
        val obstacles: Array<BoxObstacle>,
        val accentStrips: Array<BoxObstacle>,
        val alphaMarkers: Array<BoxObstacle>,
        val bravoMarkers: Array<BoxObstacle>,
        val ffaSpawns: Array<SpawnPoint>,
        val alphaSpawns: Array<SpawnPoint>,
        val bravoSpawns: Array<SpawnPoint>
    ) {
        val obstacleCount: Int = obstacles.size
    }

    // =====================================================================
    // MAPA 1: ARENA CENTRAL (ARENA_CORE) — 27m × 33m
    // =====================================================================
    val OBSTACLES: Array<BoxObstacle> = arrayOf(
        // Muros divisores del carril central
        BoxObstacle(-5.05f, -4.15f, 0f, 2.8f, 3.2f, 8.5f, STYLE_WALL),
        BoxObstacle(-5.05f, -4.15f, 0f, 2.8f, -8.5f, -3.2f, STYLE_WALL),
        BoxObstacle(4.15f, 5.05f, 0f, 2.8f, 3.2f, 8.5f, STYLE_WALL),
        BoxObstacle(4.15f, 5.05f, 0f, 2.8f, -8.5f, -3.2f, STYLE_WALL),

        // Cobertura central y cajas de Mid
        BoxObstacle(-1.35f, 1.35f, 0f, 1.65f, -1.35f, 1.35f, STYLE_CENTER),
        BoxObstacle(-3.2f, -1.5f, 0f, 1.25f, 4.5f, 5.4f, STYLE_COVER),
        BoxObstacle(1.5f, 3.2f, 0f, 1.25f, -5.4f, -4.5f, STYLE_COVER),
        BoxObstacle(1.6f, 3.1f, 0f, 0.95f, 4.5f, 5.4f, STYLE_COVER),
        BoxObstacle(-3.1f, -1.6f, 0f, 0.95f, -5.4f, -4.5f, STYLE_COVER),

        // Carril izquierdo (Oeste)
        BoxObstacle(-10.2f, -8.4f, 0f, 2.65f, -0.95f, 0.95f, STYLE_WALL),
        BoxObstacle(-11.5f, -9.2f, 0f, 1.22f, 5.6f, 7.2f, STYLE_COVER),
        BoxObstacle(-11.5f, -9.2f, 0f, 1.22f, -7.2f, -5.6f, STYLE_COVER),
        BoxObstacle(-7.6f, -5.9f, 0f, 0.98f, 2.6f, 4.0f, STYLE_COVER),
        BoxObstacle(-7.6f, -5.9f, 0f, 0.98f, -4.0f, -2.6f, STYLE_COVER),

        // Carril derecho (Este)
        BoxObstacle(8.4f, 10.2f, 0f, 2.65f, -0.95f, 0.95f, STYLE_WALL),
        BoxObstacle(9.2f, 11.5f, 0f, 1.22f, 5.6f, 7.2f, STYLE_COVER),
        BoxObstacle(9.2f, 11.5f, 0f, 1.22f, -7.2f, -5.6f, STYLE_COVER),
        BoxObstacle(5.9f, 7.6f, 0f, 0.98f, 2.6f, 4.0f, STYLE_COVER),
        BoxObstacle(5.9f, 7.6f, 0f, 0.98f, -4.0f, -2.6f, STYLE_COVER),

        // Escudos tácticos de base Alpha (+Z) y Bravo (-Z)
        BoxObstacle(-3.4f, -1.2f, 0f, 1.45f, 10.8f, 11.7f, STYLE_COVER),
        BoxObstacle(1.2f, 3.4f, 0f, 1.45f, 10.8f, 11.7f, STYLE_COVER),
        BoxObstacle(-3.4f, -1.2f, 0f, 1.45f, -11.7f, -10.8f, STYLE_COVER),
        BoxObstacle(1.2f, 3.4f, 0f, 1.45f, -11.7f, -10.8f, STYLE_COVER)
    )

    val OBSTACLE_COUNT: Int = OBSTACLES.size

    private val CORE_ACCENTS: Array<BoxObstacle> = arrayOf(
        BoxObstacle(-1.39f, 1.39f, 1.54f, 1.66f, -1.39f, 1.39f, STYLE_CENTER),
        BoxObstacle(-4.65f, -4.55f, 0.002f, 0.012f, -13.0f, 13.0f, STYLE_CENTER),
        BoxObstacle(4.55f, 4.65f, 0.002f, 0.012f, -13.0f, 13.0f, STYLE_CENTER),
        BoxObstacle(-4.1f, 4.1f, 0.002f, 0.012f, -3.25f, -3.15f, STYLE_CENTER),
        BoxObstacle(-4.1f, 4.1f, 0.002f, 0.012f, 3.15f, 3.25f, STYLE_CENTER),
        BoxObstacle(-10.23f, -8.37f, 2.52f, 2.66f, -0.98f, 0.98f, STYLE_CENTER),
        BoxObstacle(8.37f, 10.23f, 2.52f, 2.66f, -0.98f, 0.98f, STYLE_CENTER)
    )

    private val CORE_ALPHA_MARKERS: Array<BoxObstacle> = arrayOf(
        BoxObstacle(-12.0f, 12.0f, 0.003f, 0.014f, 12.4f, 12.58f, STYLE_COVER),
        BoxObstacle(-3.43f, -1.17f, 1.34f, 1.46f, 10.77f, 11.73f, STYLE_COVER)
    )

    private val CORE_BRAVO_MARKERS: Array<BoxObstacle> = arrayOf(
        BoxObstacle(-12.0f, 12.0f, 0.003f, 0.014f, -12.58f, -12.4f, STYLE_COVER),
        BoxObstacle(1.17f, 3.43f, 1.34f, 1.46f, -11.73f, -10.77f, STYLE_COVER)
    )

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

    val ALPHA_SPAWNS: Array<SpawnPoint> = arrayOf(
        SpawnPoint(0f, 14.3f, 0f),
        SpawnPoint(-5.4f, 14.2f, 0f),
        SpawnPoint(5.4f, 14.2f, 0f),
        SpawnPoint(-10.5f, 13.8f, 0.25f),
        SpawnPoint(10.5f, 13.8f, -0.25f),
        SpawnPoint(-2.3f, 13.5f, 0f)
    )

    val BRAVO_SPAWNS: Array<SpawnPoint> = arrayOf(
        SpawnPoint(0f, -14.3f, 3.1415927f),
        SpawnPoint(-5.4f, -14.2f, 3.1415927f),
        SpawnPoint(5.4f, -14.2f, 3.1415927f),
        SpawnPoint(-10.5f, -13.8f, 2.89f),
        SpawnPoint(10.5f, -13.8f, -2.89f),
        SpawnPoint(2.3f, -13.5f, 3.1415927f)
    )

    val CORE_SPEC: MapSpec = MapSpec(
        mapId = MapId.ARENA_CORE,
        halfX = ARENA_HALF_X,
        halfZ = ARENA_HALF_Z,
        perimeterHeight = PERIMETER_WALL_HEIGHT,
        obstacles = OBSTACLES,
        accentStrips = CORE_ACCENTS,
        alphaMarkers = CORE_ALPHA_MARKERS,
        bravoMarkers = CORE_BRAVO_MARKERS,
        ffaSpawns = FFA_SPAWNS,
        alphaSpawns = ALPHA_SPAWNS,
        bravoSpawns = BRAVO_SPAWNS
    )

    // =====================================================================
    // MAPA 2: PATIO DE CONTENEDORES (CARGO_YARD) — 30m × 36m
    // =====================================================================
    private val CARGO_OBSTACLES: Array<BoxObstacle> = arrayOf(
        // Contenedores altos longitudinales (bloquean tiro largo directo y forman corredores)
        BoxObstacle(-11.8f, -9.2f, 0f, 2.95f, -9.8f, -3.2f, STYLE_WALL),
        BoxObstacle(-11.8f, -9.2f, 0f, 2.95f, 3.2f, 9.8f, STYLE_WALL),
        BoxObstacle(9.2f, 11.8f, 0f, 2.95f, -9.8f, -3.2f, STYLE_WALL),
        BoxObstacle(9.2f, 11.8f, 0f, 2.95f, 3.2f, 9.8f, STYLE_WALL),

        // Contenedores transversales en diagonal escalonada (cobertura media-alta)
        BoxObstacle(-6.8f, -1.8f, 0f, 2.75f, 5.2f, 7.6f, STYLE_WALL),
        BoxObstacle(1.8f, 6.8f, 0f, 2.75f, -7.6f, -5.2f, STYLE_WALL),

        // Plataforma / contenedor central escalable (centro táctico + cajas de acceso)
        BoxObstacle(-2.4f, 2.4f, 0f, 1.45f, -1.5f, 1.5f, STYLE_CENTER),
        BoxObstacle(-3.9f, -2.4f, 0f, 0.78f, -1.1f, 1.1f, STYLE_COVER),
        BoxObstacle(2.4f, 3.9f, 0f, 0.78f, -1.1f, 1.1f, STYLE_COVER),

        // Cajas de carga en los corredores laterales y cruces centrales
        BoxObstacle(-6.5f, -4.4f, 0f, 1.18f, -3.8f, -1.9f, STYLE_COVER),
        BoxObstacle(4.4f, 6.5f, 0f, 1.18f, 1.9f, 3.8f, STYLE_COVER),
        BoxObstacle(-13.6f, -12.1f, 0f, 1.10f, -1.2f, 1.2f, STYLE_COVER),
        BoxObstacle(12.1f, 13.6f, 0f, 1.10f, -1.2f, 1.2f, STYLE_COVER),

        // Contenedores bajos y palés defensivos en muelles Norte (-Z) y Sur (+Z)
        BoxObstacle(2.5f, 6.4f, 0f, 1.35f, 10.6f, 12.2f, STYLE_COVER),
        BoxObstacle(-6.4f, -2.5f, 0f, 1.35f, -12.2f, -10.6f, STYLE_COVER),
        BoxObstacle(-4.8f, -2.2f, 0f, 1.12f, 11.4f, 12.7f, STYLE_COVER),
        BoxObstacle(2.2f, 4.8f, 0f, 1.12f, -12.7f, -11.4f, STYLE_COVER),

        // Cajas saltables de cobertura en esquinas exteriores
        BoxObstacle(-13.2f, -11.0f, 0f, 0.92f, 11.5f, 13.2f, STYLE_COVER),
        BoxObstacle(11.0f, 13.2f, 0f, 0.92f, -13.2f, -11.5f, STYLE_COVER)
    )

    private val CARGO_ACCENTS: Array<BoxObstacle> = arrayOf(
        // Ribete superior de la plataforma central y guía de pasillos de carga
        BoxObstacle(-2.44f, 2.44f, 1.35f, 1.47f, -1.54f, 1.54f, STYLE_CENTER),
        BoxObstacle(-7.75f, -7.62f, 0.002f, 0.012f, -14.2f, 14.2f, STYLE_CENTER),
        BoxObstacle(7.62f, 7.75f, 0.002f, 0.012f, -14.2f, 14.2f, STYLE_CENTER),
        BoxObstacle(-11.84f, -9.16f, 2.82f, 2.97f, 3.16f, 9.84f, STYLE_CENTER),
        BoxObstacle(9.16f, 11.84f, 2.82f, 2.97f, -9.84f, -3.16f, STYLE_CENTER),
        BoxObstacle(-6.84f, -1.76f, 2.62f, 2.77f, 5.16f, 7.64f, STYLE_CENTER),
        BoxObstacle(1.76f, 6.84f, 2.62f, 2.77f, -7.64f, -5.16f, STYLE_CENTER)
    )

    private val CARGO_ALPHA_MARKERS: Array<BoxObstacle> = arrayOf(
        BoxObstacle(-13.2f, 13.2f, 0.003f, 0.014f, 13.6f, 13.8f, STYLE_COVER),
        BoxObstacle(2.46f, 6.44f, 1.24f, 1.37f, 10.56f, 12.24f, STYLE_COVER)
    )

    private val CARGO_BRAVO_MARKERS: Array<BoxObstacle> = arrayOf(
        BoxObstacle(-13.2f, 13.2f, 0.003f, 0.014f, -13.8f, -13.6f, STYLE_COVER),
        BoxObstacle(-6.44f, -2.46f, 1.24f, 1.37f, -12.24f, -10.56f, STYLE_COVER)
    )

    private val CARGO_FFA_SPAWNS: Array<SpawnPoint> = arrayOf(
        SpawnPoint(0f, 15.6f, 0f),
        SpawnPoint(0f, -15.6f, 3.1415927f),
        SpawnPoint(-13.2f, 15.0f, 0.45f),
        SpawnPoint(13.2f, -15.0f, -2.69f),
        SpawnPoint(-13.2f, -14.2f, 2.55f),
        SpawnPoint(13.2f, 14.2f, -0.59f),
        SpawnPoint(-10.5f, 0f, 1.5707964f),
        SpawnPoint(10.5f, 0f, -1.5707964f)
    )

    private val CARGO_ALPHA_SPAWNS: Array<SpawnPoint> = arrayOf(
        SpawnPoint(0f, 15.8f, 0f),
        SpawnPoint(-6.0f, 15.6f, 0f),
        SpawnPoint(6.0f, 15.6f, 0f),
        SpawnPoint(-12.2f, 15.0f, 0.28f),
        SpawnPoint(12.2f, 15.0f, -0.28f),
        SpawnPoint(0.2f, 14.0f, 0f)
    )

    private val CARGO_BRAVO_SPAWNS: Array<SpawnPoint> = arrayOf(
        SpawnPoint(0f, -15.8f, 3.1415927f),
        SpawnPoint(-6.0f, -15.6f, 3.1415927f),
        SpawnPoint(6.0f, -15.6f, 3.1415927f),
        SpawnPoint(-12.2f, -15.0f, 2.86f),
        SpawnPoint(12.2f, -15.0f, -2.86f),
        SpawnPoint(-0.2f, -14.0f, 3.1415927f)
    )

    val CARGO_SPEC: MapSpec = MapSpec(
        mapId = MapId.CARGO_YARD,
        halfX = 15.0f,
        halfZ = 18.0f,
        perimeterHeight = 4.3f,
        obstacles = CARGO_OBSTACLES,
        accentStrips = CARGO_ACCENTS,
        alphaMarkers = CARGO_ALPHA_MARKERS,
        bravoMarkers = CARGO_BRAVO_MARKERS,
        ffaSpawns = CARGO_FFA_SPAWNS,
        alphaSpawns = CARGO_ALPHA_SPAWNS,
        bravoSpawns = CARGO_BRAVO_SPAWNS
    )

    fun specFor(mapId: MapId): MapSpec {
        return if (mapId == MapId.CARGO_YARD) CARGO_SPEC else CORE_SPEC
    }

    fun initialSpawnFor(
        playerId: Int,
        mode: GameMode,
        team: Int,
        mapId: MapId = MapId.ARENA_CORE
    ): SpawnPoint {
        val spec = specFor(mapId)
        val pool = when {
            !mode.allowsTeams -> spec.ffaSpawns
            team == GameMode.TEAM_BRAVO -> spec.bravoSpawns
            else -> spec.alphaSpawns
        }
        val idx = (playerId and 0x7FFFFFFF) % pool.size
        return pool[idx]
    }
}
