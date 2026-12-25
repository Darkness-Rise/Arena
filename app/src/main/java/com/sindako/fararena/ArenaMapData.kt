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
    const val STYLE_VEHICLE: Int = 3
    const val STYLE_TOWER: Int = 4
    const val STYLE_TREE: Int = 5

    const val RAMP_AXIS_X: Int = 0
    const val RAMP_AXIS_Z: Int = 1

    class BoxObstacle(
        val minX: Float,
        val maxX: Float,
        val minY: Float,
        val maxY: Float,
        val minZ: Float,
        val maxZ: Float,
        val style: Int
    )

    class RampCollider(
        val minX: Float,
        val maxX: Float,
        val minZ: Float,
        val maxZ: Float,
        val yAtMin: Float,
        val yAtMax: Float,
        val axis: Int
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
        val bravoSpawns: Array<SpawnPoint>,
        val ramps: Array<RampCollider> = emptyArray()
    ) {
        val obstacleCount: Int = obstacles.size
        val rampCount: Int = ramps.size

        // Colisiones AABB y rampas precalculadas en arrays primitivos (cero allocs en runtime)
        val aabbMinX: FloatArray = FloatArray(obstacles.size) { obstacles[it].minX }
        val aabbMaxX: FloatArray = FloatArray(obstacles.size) { obstacles[it].maxX }
        val aabbMinY: FloatArray = FloatArray(obstacles.size) { obstacles[it].minY }
        val aabbMaxY: FloatArray = FloatArray(obstacles.size) { obstacles[it].maxY }
        val aabbMinZ: FloatArray = FloatArray(obstacles.size) { obstacles[it].minZ }
        val aabbMaxZ: FloatArray = FloatArray(obstacles.size) { obstacles[it].maxZ }

        val rampMinX: FloatArray = FloatArray(ramps.size) { ramps[it].minX }
        val rampMaxX: FloatArray = FloatArray(ramps.size) { ramps[it].maxX }
        val rampMinZ: FloatArray = FloatArray(ramps.size) { ramps[it].minZ }
        val rampMaxZ: FloatArray = FloatArray(ramps.size) { ramps[it].maxZ }
        val rampYAtMin: FloatArray = FloatArray(ramps.size) { ramps[it].yAtMin }
        val rampYAtMax: FloatArray = FloatArray(ramps.size) { ramps[it].yAtMax }
        val rampAxis: IntArray = IntArray(ramps.size) { ramps[it].axis }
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

    // =====================================================================
    // MAPA 3: SUN ARENA (SUN_ARENA) — 32m × 38m
    // Colisiones limpias en chasis de vehículos, contenedores, torres,
    // barreras, neumáticos, cajas y troncos (sin detalles/ruedas/escombros finos).
    // =====================================================================
    private val SUN_OBSTACLES: Array<BoxObstacle> = arrayOf(
        // Vehículos averiados (chasis AABB limpio como cobertura alta y media)
        BoxObstacle(-2.65f, -0.55f, 0f, 1.32f, 4.2f, 8.2f, STYLE_VEHICLE),       // Sedán calcinado Centro-Sur
        BoxObstacle(0.55f, 2.65f, 0f, 1.32f, -8.2f, -4.2f, STYLE_VEHICLE),      // Sedán oxidado Centro-Norte
        BoxObstacle(-2.70f, -1.15f, 0f, 1.85f, -1.10f, 1.10f, STYLE_VEHICLE),   // Furgón central (cabina)
        BoxObstacle(-1.15f, 2.65f, 0f, 2.38f, -1.18f, 1.18f, STYLE_VEHICLE),    // Furgón central (caja abollada)
        BoxObstacle(-8.8f, -6.8f, 0f, 1.55f, 7.6f, 9.2f, STYLE_VEHICLE),        // Camioneta Oeste-Sur (cabina)
        BoxObstacle(-8.8f, -6.8f, 0f, 1.02f, 9.2f, 11.2f, STYLE_VEHICLE),       // Camioneta Oeste-Sur (platón)
        BoxObstacle(6.8f, 8.8f, 0f, 1.55f, -9.2f, -7.6f, STYLE_VEHICLE),        // Camioneta Este-Norte (cabina)
        BoxObstacle(6.8f, 8.8f, 0f, 1.02f, -11.2f, -9.2f, STYLE_VEHICLE),       // Camioneta Este-Norte (platón)
        BoxObstacle(4.4f, 7.9f, 0f, 1.75f, 10.6f, 12.6f, STYLE_VEHICLE),        // Furgoneta Sur-Este
        BoxObstacle(-7.9f, -4.4f, 0f, 1.75f, -12.6f, -10.6f, STYLE_VEHICLE),    // Furgoneta Norte-Oeste

        // Contenedores saturados (rojo, azul, amarillo, turquesa, naranja)
        BoxObstacle(-13.8f, -11.2f, 0f, 2.75f, -1.6f, 4.4f, STYLE_WALL),        // Contenedor Rojo Oeste
        BoxObstacle(11.2f, 13.8f, 0f, 2.75f, -4.4f, 1.6f, STYLE_WALL),          // Contenedor Azul Este
        BoxObstacle(-13.6f, -10.8f, 0f, 2.65f, 8.6f, 13.4f, STYLE_WALL),        // Contenedor Amarillo Suroeste
        BoxObstacle(10.8f, 13.6f, 0f, 2.65f, -13.4f, -8.6f, STYLE_WALL),        // Contenedor Turquesa Noreste
        BoxObstacle(-8.4f, -5.8f, 0f, 1.65f, -4.2f, -1.6f, STYLE_COVER),        // Contenedor Naranja Medio-Oeste
        BoxObstacle(5.8f, 8.4f, 0f, 1.65f, 1.6f, 4.2f, STYLE_COVER),            // Contenedor Ámbar Medio-Este

        // Torres de madera escalables mediante rampas
        BoxObstacle(-14.0f, -10.8f, 0f, 1.75f, -10.6f, -7.0f, STYLE_TOWER),     // Torre Madera Oeste
        BoxObstacle(10.8f, 14.0f, 0f, 1.75f, 7.0f, 10.6f, STYLE_TOWER),         // Torre Madera Este

        // Barreras de hormigón con franjas de precaución
        BoxObstacle(-4.8f, -2.0f, 0f, 1.05f, 12.2f, 13.0f, STYLE_COVER),
        BoxObstacle(2.0f, 4.8f, 0f, 1.05f, -13.0f, -12.2f, STYLE_COVER),
        BoxObstacle(3.8f, 5.2f, 0f, 1.05f, -3.6f, -1.2f, STYLE_COVER),
        BoxObstacle(-5.2f, -3.8f, 0f, 1.05f, 1.2f, 3.6f, STYLE_COVER),

        // Neumáticos apilados y cajas de madera
        BoxObstacle(-5.4f, -4.2f, 0f, 1.05f, 5.6f, 6.8f, STYLE_COVER),
        BoxObstacle(4.2f, 5.4f, 0f, 1.05f, -6.8f, -5.6f, STYLE_COVER),
        BoxObstacle(-9.8f, -8.7f, 0f, 0.96f, 2.7f, 3.8f, STYLE_COVER),
        BoxObstacle(8.7f, 9.8f, 0f, 0.96f, -3.8f, -2.7f, STYLE_COVER),
        BoxObstacle(-9.8f, -8.4f, 0f, 0.98f, 11.4f, 12.8f, STYLE_COVER),
        BoxObstacle(8.4f, 9.8f, 0f, 0.98f, -12.8f, -11.4f, STYLE_COVER),
        BoxObstacle(-7.2f, -5.8f, 0f, 1.12f, 4.4f, 5.8f, STYLE_COVER),
        BoxObstacle(5.8f, 7.2f, 0f, 1.12f, -5.8f, -4.4f, STYLE_COVER),

        // Troncos de árboles estilizados (solo tronco, sin colisión en copa/hojas)
        BoxObstacle(-15.35f, -14.65f, 0f, 2.8f, 17.35f, 18.05f, STYLE_TREE),
        BoxObstacle(14.65f, 15.35f, 0f, 2.8f, 17.35f, 18.05f, STYLE_TREE),
        BoxObstacle(-15.35f, -14.65f, 0f, 2.8f, -18.05f, -17.35f, STYLE_TREE),
        BoxObstacle(14.65f, 15.35f, 0f, 2.8f, -18.05f, -17.35f, STYLE_TREE),
        BoxObstacle(-15.45f, -14.75f, 0f, 2.8f, -0.35f, 0.35f, STYLE_TREE),
        BoxObstacle(14.75f, 15.45f, 0f, 2.8f, -0.35f, 0.35f, STYLE_TREE)
    )

    private val SUN_RAMPS: Array<RampCollider> = arrayOf(
        // Rampa Oeste: sube desde z = -3.0 (y = 0) hasta z = -7.0 (y = 1.75) hacia la Torre Oeste
        RampCollider(
            minX = -13.4f, maxX = -11.4f,
            minZ = -7.0f, maxZ = -3.0f,
            yAtMin = 1.75f, yAtMax = 0f,
            axis = RAMP_AXIS_Z
        ),
        // Rampa Este: sube desde z = +3.0 (y = 0) hasta z = +7.0 (y = 1.75) hacia la Torre Este
        RampCollider(
            minX = 11.4f, maxX = 13.4f,
            minZ = 3.0f, maxZ = 7.0f,
            yAtMin = 0f, yAtMax = 1.75f,
            axis = RAMP_AXIS_Z
        )
    )

    private val SUN_ALPHA_MARKERS: Array<BoxObstacle> = arrayOf(
        BoxObstacle(-14.0f, 14.0f, 0.004f, 0.016f, 14.3f, 14.5f, STYLE_COVER),
        BoxObstacle(4.4f, 7.9f, 1.76f, 1.82f, 10.6f, 12.6f, STYLE_COVER)
    )

    private val SUN_BRAVO_MARKERS: Array<BoxObstacle> = arrayOf(
        BoxObstacle(-14.0f, 14.0f, 0.004f, 0.016f, -14.5f, -14.3f, STYLE_COVER),
        BoxObstacle(-7.9f, -4.4f, 1.76f, 1.82f, -12.6f, -10.6f, STYLE_COVER)
    )

    private val SUN_FFA_SPAWNS: Array<SpawnPoint> = arrayOf(
        SpawnPoint(0f, 16.6f, 0f),
        SpawnPoint(0f, -16.6f, 3.1415927f),
        SpawnPoint(-12.6f, 16.2f, 0.52f),
        SpawnPoint(12.6f, -16.2f, -2.62f),
        SpawnPoint(-12.6f, -16.2f, 2.62f),
        SpawnPoint(12.6f, 16.2f, -0.52f),
        SpawnPoint(-14.8f, 6.2f, 1.5707964f),
        SpawnPoint(14.8f, -6.2f, -1.5707964f)
    )

    private val SUN_ALPHA_SPAWNS: Array<SpawnPoint> = arrayOf(
        SpawnPoint(0f, 16.8f, 0f),
        SpawnPoint(-5.2f, 16.6f, 0f),
        SpawnPoint(5.2f, 16.6f, 0f),
        SpawnPoint(-10.4f, 16.2f, 0.22f),
        SpawnPoint(10.4f, 16.2f, -0.22f),
        SpawnPoint(2.2f, 15.6f, 0f)
    )

    private val SUN_BRAVO_SPAWNS: Array<SpawnPoint> = arrayOf(
        SpawnPoint(0f, -16.8f, 3.1415927f),
        SpawnPoint(-5.2f, -16.6f, 3.1415927f),
        SpawnPoint(5.2f, -16.6f, 3.1415927f),
        SpawnPoint(-10.4f, -16.2f, 2.92f),
        SpawnPoint(10.4f, -16.2f, -2.92f),
        SpawnPoint(-2.2f, -15.6f, 3.1415927f)
    )

    val SUN_SPEC: MapSpec = MapSpec(
        mapId = MapId.SUN_ARENA,
        halfX = 16.0f,
        halfZ = 19.0f,
        perimeterHeight = 4.5f,
        obstacles = SUN_OBSTACLES,
        accentStrips = emptyArray(),
        alphaMarkers = SUN_ALPHA_MARKERS,
        bravoMarkers = SUN_BRAVO_MARKERS,
        ffaSpawns = SUN_FFA_SPAWNS,
        alphaSpawns = SUN_ALPHA_SPAWNS,
        bravoSpawns = SUN_BRAVO_SPAWNS,
        ramps = SUN_RAMPS
    )

    fun specFor(mapId: MapId): MapSpec {
        return when (mapId) {
            MapId.CARGO_YARD -> CARGO_SPEC
            MapId.SUN_ARENA -> SUN_SPEC
            else -> CORE_SPEC
        }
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
