package com.sindako.fararena

/**
 * Geometría estática y puntos de aparición de los mapas oficiales de FAR: Arena FPS.
 *
 * - [MapId.SUN_ARENA]: Mapa heredado de cielo brillante (32.0 m × 38.0 m).
 * - [MapId.OPEN_FIELD]: Llanura de campo abierto amplia (80.0 m × 96.0 m) con coberturas dispersas.
 *
 * Todas las colecciones están preasignadas estáticamente para garantizar cero asignaciones en `onDrawFrame`.
 */
object ArenaMapData {

    const val ARENA_HALF_X: Float = 16.0f
    const val ARENA_HALF_Z: Float = 19.0f
    const val PERIMETER_WALL_HEIGHT: Float = 4.5f
    const val DEFAULT_CAMERA_FAR_PLANE: Float = 110.0f

    const val STYLE_WALL: Int = 0
    const val STYLE_COVER: Int = 1
    const val STYLE_CENTER: Int = 2
    const val STYLE_VEHICLE: Int = 3
    const val STYLE_TOWER: Int = 4
    const val STYLE_TREE: Int = 5
    const val STYLE_TECH: Int = 6
    const val STYLE_MODULE: Int = 7
    const val STYLE_ROCK: Int = 8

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
        val ramps: Array<RampCollider> = emptyArray(),
        val farPlane: Float = DEFAULT_CAMERA_FAR_PLANE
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
    // MAPA 1: CAMPO ABIERTO (OPEN_FIELD) — 80m × 96m
    // Núcleos tácticos bien espaciados con corredores limpios de 8–12 m,
    // búnker central en ruinas en cruz, muros rotos en L/U con huecos para
    // flanquear, 2 vehículos en flancos, 4 arboledas diagonales y bordes suavizados.
    // =====================================================================
    private val OPEN_OBSTACLES: Array<BoxObstacle> = arrayOf(
        // 1. Búnker central en ruinas en forma de cruz (4 entradas amplias: 3.6 m E/O, 8.3 m N/S)
        BoxObstacle(-2.4f, 2.4f, 0f, 1.85f, -1.1f, 1.1f, STYLE_CENTER),         // Espina central (corta visual N-S x=0)
        BoxObstacle(-7.2f, -5.8f, 0f, 1.55f, -5.6f, -1.8f, STYLE_CENTER),       // Ala NO
        BoxObstacle(-7.2f, -5.8f, 0f, 1.45f, 1.8f, 5.6f, STYLE_CENTER),         // Ala SO
        BoxObstacle(5.8f, 7.2f, 0f, 1.45f, -5.6f, -1.8f, STYLE_CENTER),         // Ala NE
        BoxObstacle(5.8f, 7.2f, 0f, 1.55f, 1.8f, 5.6f, STYLE_CENTER),           // Ala SE
        BoxObstacle(-5.8f, -2.5f, 0f, 1.60f, -6.4f, -5.2f, STYLE_CENTER),       // Labio Norte
        BoxObstacle(2.5f, 5.8f, 0f, 1.60f, 5.2f, 6.4f, STYLE_CENTER),           // Labio Sur

        // 2. Muros rotos en forma de "L" con bloque de flanqueo (hueco deslizable de 1.6 m)
        BoxObstacle(-22.5f, -21.1f, 0f, 1.95f, 14.0f, 20.5f, STYLE_WALL),       // Muro L Suroeste (tramo Z)
        BoxObstacle(-21.1f, -16.5f, 0f, 1.45f, 19.1f, 20.5f, STYLE_WALL),       // Muro L Suroeste (tramo X)
        BoxObstacle(-14.9f, -12.8f, 0f, 1.15f, 14.2f, 15.6f, STYLE_COVER),      // Bloque roto SO
        BoxObstacle(21.1f, 22.5f, 0f, 1.95f, -20.5f, -14.0f, STYLE_WALL),       // Muro L Noreste (tramo Z)
        BoxObstacle(16.5f, 21.1f, 0f, 1.45f, -20.5f, -19.1f, STYLE_WALL),       // Muro L Noreste (tramo X)
        BoxObstacle(12.8f, 14.9f, 0f, 1.15f, -15.6f, -14.2f, STYLE_COVER),      // Bloque roto NE

        // 3. Muros rotos en forma de "U" con huecos de 1.6 m en esquinas para flanquear o deslizarse
        BoxObstacle(13.5f, 19.5f, 0f, 1.75f, 27.1f, 28.5f, STYLE_WALL),         // Muro U Sureste (espalda)
        BoxObstacle(12.5f, 13.9f, 0f, 1.45f, 22.2f, 25.5f, STYLE_WALL),         // Muro U Sureste (ala Oeste)
        BoxObstacle(19.1f, 20.5f, 0f, 1.45f, 22.2f, 25.5f, STYLE_WALL),         // Muro U Sureste (ala Este)
        BoxObstacle(-19.5f, -13.5f, 0f, 1.75f, -28.5f, -27.1f, STYLE_WALL),     // Muro U Noroeste (espalda)
        BoxObstacle(-20.5f, -19.1f, 0f, 1.45f, -25.5f, -22.2f, STYLE_WALL),     // Muro U Noroeste (ala Oeste)
        BoxObstacle(-13.9f, -12.5f, 0f, 1.45f, -25.5f, -22.2f, STYLE_WALL),     // Muro U Noroeste (ala Este)

        // 4. Parapetos en ruinas frente a zonas de spawn Alpha (+Z) y Bravo (-Z) (pasillo central 11.6 m)
        BoxObstacle(-12.5f, -5.8f, 0f, 1.35f, 31.8f, 33.2f, STYLE_COVER),
        BoxObstacle(5.8f, 12.5f, 0f, 1.35f, 31.8f, 33.2f, STYLE_COVER),
        BoxObstacle(-12.5f, -5.8f, 0f, 1.35f, -33.2f, -31.8f, STYLE_COVER),
        BoxObstacle(5.8f, 12.5f, 0f, 1.35f, -33.2f, -31.8f, STYLE_COVER),

        // 5. Dos vehículos quemados/abandonados en flancos Este y Oeste + cajas militares adosadas
        BoxObstacle(-28.4f, -26.2f, 0f, 1.85f, -4.2f, -2.0f, STYLE_VEHICLE),    // Camión quemado Oeste (cabina)
        BoxObstacle(-28.5f, -26.1f, 0f, 2.25f, -2.0f, 2.6f, STYLE_VEHICLE),     // Camión quemado Oeste (caja)
        BoxObstacle(-26.1f, -24.5f, 0f, 1.05f, 0.8f, 2.4f, STYLE_COVER),        // Cajas militares junto al camión
        BoxObstacle(26.2f, 28.4f, 0f, 1.55f, -2.6f, 2.2f, STYLE_VEHICLE),       // Jeep abandonado Este (chasis)
        BoxObstacle(24.6f, 26.2f, 0f, 1.05f, -2.4f, -0.8f, STYLE_COVER),        // Cajas militares junto al jeep

        // 6. Arboledas diagonales: 1 roca grande + 2–3 troncos por cuadrante (copas sin colisión)
        // Noroeste
        BoxObstacle(-30.8f, -27.8f, 0f, 2.15f, -18.8f, -16.0f, STYLE_COVER),
        BoxObstacle(-33.4f, -32.6f, 0f, 2.95f, -15.4f, -14.6f, STYLE_TREE),
        BoxObstacle(-26.4f, -25.6f, 0f, 2.95f, -20.8f, -20.0f, STYLE_TREE),
        BoxObstacle(-31.6f, -30.8f, 0f, 2.95f, -22.2f, -21.4f, STYLE_TREE),
        // Sureste
        BoxObstacle(27.8f, 30.8f, 0f, 2.15f, 16.0f, 18.8f, STYLE_COVER),
        BoxObstacle(32.6f, 33.4f, 0f, 2.95f, 14.6f, 15.4f, STYLE_TREE),
        BoxObstacle(25.6f, 26.4f, 0f, 2.95f, 20.0f, 20.8f, STYLE_TREE),
        BoxObstacle(30.8f, 31.6f, 0f, 2.95f, 21.4f, 22.2f, STYLE_TREE),
        // Suroeste
        BoxObstacle(-31.2f, -28.4f, 0f, 2.05f, 22.2f, 24.8f, STYLE_COVER),
        BoxObstacle(-33.4f, -32.6f, 0f, 2.95f, 18.6f, 19.4f, STYLE_TREE),
        BoxObstacle(-27.4f, -26.6f, 0f, 2.95f, 26.6f, 27.4f, STYLE_TREE),
        // Noreste
        BoxObstacle(28.4f, 31.2f, 0f, 2.05f, -24.8f, -22.2f, STYLE_COVER),
        BoxObstacle(32.6f, 33.4f, 0f, 2.95f, -19.4f, -18.6f, STYLE_TREE),
        BoxObstacle(26.6f, 27.4f, 0f, 2.95f, -27.4f, -26.6f, STYLE_TREE),

        // 7. Grupos de rocas y sacos de arena pegados al perímetro exterior (suavizan las esquinas y bordes)
        BoxObstacle(-40.0f, -37.8f, 0f, 1.55f, 45.6f, 48.0f, STYLE_COVER),
        BoxObstacle(37.8f, 40.0f, 0f, 1.55f, 45.6f, 48.0f, STYLE_COVER),
        BoxObstacle(-40.0f, -37.8f, 0f, 1.55f, -48.0f, -45.6f, STYLE_COVER),
        BoxObstacle(37.8f, 40.0f, 0f, 1.55f, -48.0f, -45.6f, STYLE_COVER),
        BoxObstacle(-40.0f, -38.5f, 0f, 1.15f, 8.5f, 12.5f, STYLE_COVER),
        BoxObstacle(-40.0f, -38.5f, 0f, 1.15f, -12.5f, -8.5f, STYLE_COVER),
        BoxObstacle(38.5f, 40.0f, 0f, 1.15f, 8.5f, 12.5f, STYLE_COVER),
        BoxObstacle(38.5f, 40.0f, 0f, 1.15f, -12.5f, -8.5f, STYLE_COVER)
    )

    private val OPEN_ACCENTS: Array<BoxObstacle> = arrayOf(
        // Línea sutil de referencia en el hito central del búnker
        BoxObstacle(-2.45f, 2.45f, 1.78f, 1.88f, -1.15f, 1.15f, STYLE_CENTER)
    )

    private val OPEN_ALPHA_MARKERS: Array<BoxObstacle> = arrayOf(
        BoxObstacle(-30.0f, 30.0f, 0.004f, 0.016f, 37.4f, 37.7f, STYLE_COVER)
    )

    private val OPEN_BRAVO_MARKERS: Array<BoxObstacle> = arrayOf(
        BoxObstacle(-30.0f, 30.0f, 0.004f, 0.016f, -37.7f, -37.4f, STYLE_COVER)
    )

    private val OPEN_FFA_SPAWNS: Array<SpawnPoint> = arrayOf(
        SpawnPoint(0f, 41.5f, 0f),
        SpawnPoint(0f, -41.5f, 3.1415927f),
        SpawnPoint(-31.0f, 34.0f, 0.62f),
        SpawnPoint(31.0f, -34.0f, -2.52f),
        SpawnPoint(-31.0f, -34.0f, 2.52f),
        SpawnPoint(31.0f, 34.0f, -0.62f),
        SpawnPoint(-35.0f, 0f, 1.5707964f),
        SpawnPoint(35.0f, 0f, -1.5707964f),
        SpawnPoint(-18.0f, 10.0f, 0.7853982f),
        SpawnPoint(18.0f, -10.0f, -2.3561945f),
        SpawnPoint(-16.0f, -15.0f, 2.3561945f),
        SpawnPoint(16.0f, 15.0f, -0.7853982f),
        SpawnPoint(-22.5f, 4.5f, 1.5707964f),
        SpawnPoint(22.5f, -4.5f, -1.5707964f)
    )

    private val OPEN_ALPHA_SPAWNS: Array<SpawnPoint> = arrayOf(
        SpawnPoint(0f, 43.0f, 0f),
        SpawnPoint(-10.0f, 42.5f, 0f),
        SpawnPoint(10.0f, 42.5f, 0f),
        SpawnPoint(-22.0f, 41.5f, 0.22f),
        SpawnPoint(22.0f, 41.5f, -0.22f),
        SpawnPoint(4.5f, 40.5f, 0f)
    )

    private val OPEN_BRAVO_SPAWNS: Array<SpawnPoint> = arrayOf(
        SpawnPoint(0f, -43.0f, 3.1415927f),
        SpawnPoint(-10.0f, -42.5f, 3.1415927f),
        SpawnPoint(10.0f, -42.5f, 3.1415927f),
        SpawnPoint(-22.0f, -41.5f, 2.92f),
        SpawnPoint(22.0f, -41.5f, -2.92f),
        SpawnPoint(-4.5f, -40.5f, 3.1415927f)
    )

    val OPEN_SPEC: MapSpec = MapSpec(
        mapId = MapId.OPEN_FIELD,
        halfX = 40.0f,
        halfZ = 48.0f,
        perimeterHeight = 3.2f,
        obstacles = OPEN_OBSTACLES,
        accentStrips = OPEN_ACCENTS,
        alphaMarkers = OPEN_ALPHA_MARKERS,
        bravoMarkers = OPEN_BRAVO_MARKERS,
        ffaSpawns = OPEN_FFA_SPAWNS,
        alphaSpawns = OPEN_ALPHA_SPAWNS,
        bravoSpawns = OPEN_BRAVO_SPAWNS,
        farPlane = 180.0f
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
        SpawnPoint(14.8f, -6.2f, -1.5707964f),
        SpawnPoint(-14.8f, -6.2f, 1.5707964f),
        SpawnPoint(14.8f, 6.2f, -1.5707964f),
        SpawnPoint(-6.0f, 0f, 0.7853982f),
        SpawnPoint(6.0f, 0f, -2.3561945f),
        SpawnPoint(0f, 10.0f, 0f),
        SpawnPoint(0f, -10.0f, 3.1415927f)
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

    // =====================================================================
    // MAPA 4: NEXTERRA BASIN (NEXTERRA_BASIN) — 120m × 120m (Exclusivo BR)
    // Estética futurista/industrial limpia integrada con naturaleza:
    // - Núcleo Central: complejo tecnológico elevado (-11..11, y=1.8m) con 4 rampas amplias,
    //   núcleo de energía central, coberturas bajas y torres de observación/antenas.
    // - Zona Industrial / Maquinaria: hangares abiertos (pilares + techo alto), contenedores
    //   modulares, módulos de laboratorio, turbinas de energía y plataformas de rotación.
    // - Anillo Natural / Perímetro: colinas bajas escalonadas, afloramientos rocosos,
    //   arboledas low-poly (troncos colisionables, copas altas libres) y 20 spawns BR.
    // =====================================================================
    private val NEXTERRA_OBSTACLES: Array<BoxObstacle> = arrayOf(
        // --- 1. NÚCLEO CENTRAL ELEVADO (y = 0..1.80 m) ---
        BoxObstacle(-11.0f, 11.0f, 0f, 1.80f, -11.0f, 11.0f, STYLE_TECH),
        // Monolito / núcleo energético central (rompe líneas de tiro directas sobre la cubierta)
        BoxObstacle(-2.6f, 2.6f, 1.80f, 6.40f, -2.6f, 2.6f, STYLE_MODULE),
        // Coberturas tácticas bajas sobre la cubierta central (cuatro cuadrantes, accesos limpios)
        BoxObstacle(-8.4f, -4.6f, 1.80f, 3.05f, -8.2f, -7.2f, STYLE_TECH),
        BoxObstacle(-8.4f, -7.4f, 1.80f, 3.05f, -7.2f, -4.4f, STYLE_TECH),
        BoxObstacle(4.6f, 8.4f, 1.80f, 3.05f, -8.2f, -7.2f, STYLE_TECH),
        BoxObstacle(7.4f, 8.4f, 1.80f, 3.05f, -7.2f, -4.4f, STYLE_TECH),
        BoxObstacle(-8.4f, -4.6f, 1.80f, 3.05f, 7.2f, 8.2f, STYLE_TECH),
        BoxObstacle(-8.4f, -7.4f, 1.80f, 3.05f, 4.4f, 7.2f, STYLE_TECH),
        BoxObstacle(4.6f, 8.4f, 1.80f, 3.05f, 7.2f, 8.2f, STYLE_TECH),
        BoxObstacle(7.4f, 8.4f, 1.80f, 3.05f, 4.4f, 7.2f, STYLE_TECH),
        // 4 torres de observación / antenas en esquinas exteriores del complejo central
        BoxObstacle(-12.2f, -10.8f, 0f, 8.20f, -12.2f, -10.8f, STYLE_TOWER),
        BoxObstacle(10.8f, 12.2f, 0f, 8.20f, -12.2f, -10.8f, STYLE_TOWER),
        BoxObstacle(-12.2f, -10.8f, 0f, 8.20f, 10.8f, 12.2f, STYLE_TOWER),
        BoxObstacle(10.8f, 12.2f, 0f, 8.20f, 10.8f, 12.2f, STYLE_TOWER),
        // Parapetos de aproximación en base de los accesos cardinales (flanqueo)
        BoxObstacle(-10.8f, -5.2f, 0f, 1.25f, -16.8f, -15.6f, STYLE_COVER),
        BoxObstacle(5.2f, 10.8f, 0f, 1.25f, -16.8f, -15.6f, STYLE_COVER),
        BoxObstacle(-10.8f, -5.2f, 0f, 1.25f, 15.6f, 16.8f, STYLE_COVER),
        BoxObstacle(5.2f, 10.8f, 0f, 1.25f, 15.6f, 16.8f, STYLE_COVER),
        BoxObstacle(-16.8f, -15.6f, 0f, 1.25f, -10.8f, -5.2f, STYLE_COVER),
        BoxObstacle(-16.8f, -15.6f, 0f, 1.25f, 5.2f, 10.8f, STYLE_COVER),
        BoxObstacle(15.6f, 16.8f, 0f, 1.25f, -10.8f, -5.2f, STYLE_COVER),
        BoxObstacle(15.6f, 16.8f, 0f, 1.25f, 5.2f, 10.8f, STYLE_COVER),

        // --- 2. PLATAFORMAS DE ROTACIÓN OESTE / ESTE (y = 1.60 m con rampas amplias) ---
        BoxObstacle(-39.0f, -31.0f, 0f, 1.60f, -5.5f, 5.5f, STYLE_TECH),
        BoxObstacle(-38.6f, -37.6f, 1.60f, 2.75f, -4.8f, -1.8f, STYLE_COVER),
        BoxObstacle(-38.6f, -37.6f, 1.60f, 2.75f, 1.8f, 4.8f, STYLE_COVER),
        BoxObstacle(31.0f, 39.0f, 0f, 1.60f, -5.5f, 5.5f, STYLE_TECH),
        BoxObstacle(37.6f, 38.6f, 1.60f, 2.75f, -4.8f, -1.8f, STYLE_COVER),
        BoxObstacle(37.6f, 38.6f, 1.60f, 2.75f, 1.8f, 4.8f, STYLE_COVER),

        // --- 3. ZONA INDUSTRIAL NORTE: HANGAR ABIERTO + LABORATORIO + CONTENEDORES ---
        // Hangar abierto Norte (-14..14, -44..-31): 6 pilares laterales (paso libre interior y techo alto en mesh)
        BoxObstacle(-13.8f, -12.6f, 0f, 4.6f, -43.8f, -42.6f, STYLE_TECH),
        BoxObstacle(-13.8f, -12.6f, 0f, 4.6f, -38.1f, -36.9f, STYLE_TECH),
        BoxObstacle(-13.8f, -12.6f, 0f, 4.6f, -32.4f, -31.2f, STYLE_TECH),
        BoxObstacle(12.6f, 13.8f, 0f, 4.6f, -43.8f, -42.6f, STYLE_TECH),
        BoxObstacle(12.6f, 13.8f, 0f, 4.6f, -38.1f, -36.9f, STYLE_TECH),
        BoxObstacle(12.6f, 13.8f, 0f, 4.6f, -32.4f, -31.2f, STYLE_TECH),
        // Contenedores y cobertura media dentro/junto al hangar Norte
        BoxObstacle(-6.8f, -3.8f, 0f, 2.5f, -40.5f, -34.5f, STYLE_WALL),
        BoxObstacle(3.8f, 6.8f, 0f, 2.5f, -40.5f, -34.5f, STYLE_WALL),
        BoxObstacle(-1.8f, 1.8f, 0f, 1.25f, -35.8f, -34.4f, STYLE_COVER),
        // Bloque de laboratorio Noroeste
        BoxObstacle(-34.0f, -24.0f, 0f, 4.0f, -36.0f, -28.0f, STYLE_TECH),
        BoxObstacle(-24.0f, -18.8f, 0f, 2.4f, -30.5f, -27.5f, STYLE_WALL),
        // Módulos de energía / turbinas Noreste
        BoxObstacle(24.0f, 28.5f, 0f, 3.6f, -35.0f, -30.5f, STYLE_MODULE),
        BoxObstacle(31.5f, 36.0f, 0f, 3.6f, -35.0f, -30.5f, STYLE_MODULE),
        BoxObstacle(25.5f, 34.5f, 0f, 1.25f, -26.4f, -25.2f, STYLE_COVER),

        // --- 4. ZONA INDUSTRIAL SUR: HANGAR ABIERTO + LABORATORIO + TURBINAS ---
        // Hangar abierto Sur (-14..14, 31..44)
        BoxObstacle(-13.8f, -12.6f, 0f, 4.6f, 31.2f, 32.4f, STYLE_TECH),
        BoxObstacle(-13.8f, -12.6f, 0f, 4.6f, 36.9f, 38.1f, STYLE_TECH),
        BoxObstacle(-13.8f, -12.6f, 0f, 4.6f, 42.6f, 43.8f, STYLE_TECH),
        BoxObstacle(12.6f, 13.8f, 0f, 4.6f, 31.2f, 32.4f, STYLE_TECH),
        BoxObstacle(12.6f, 13.8f, 0f, 4.6f, 36.9f, 38.1f, STYLE_TECH),
        BoxObstacle(12.6f, 13.8f, 0f, 4.6f, 42.6f, 43.8f, STYLE_TECH),
        // Contenedores dentro del hangar Sur
        BoxObstacle(-6.8f, -3.8f, 0f, 2.5f, 34.5f, 40.5f, STYLE_WALL),
        BoxObstacle(3.8f, 6.8f, 0f, 2.5f, 34.5f, 40.5f, STYLE_WALL),
        BoxObstacle(-1.8f, 1.8f, 0f, 1.25f, 34.4f, 35.8f, STYLE_COVER),
        // Bloque de laboratorio Sureste
        BoxObstacle(24.0f, 34.0f, 0f, 4.0f, 28.0f, 36.0f, STYLE_TECH),
        BoxObstacle(18.8f, 24.0f, 0f, 2.4f, 27.5f, 30.5f, STYLE_WALL),
        // Módulos de energía / turbinas Suroeste
        BoxObstacle(-28.5f, -24.0f, 0f, 3.6f, 30.5f, 35.0f, STYLE_MODULE),
        BoxObstacle(-36.0f, -31.5f, 0f, 3.6f, 30.5f, 35.0f, STYLE_MODULE),
        BoxObstacle(-34.5f, -25.5f, 0f, 1.25f, 25.2f, 26.4f, STYLE_COVER),

        // --- 5. COBERTURA MEDIA EN CORREDORES DIAGONALES (combate medio) ---
        BoxObstacle(-25.5f, -20.5f, 0f, 2.4f, -15.5f, -12.7f, STYLE_WALL),
        BoxObstacle(20.5f, 25.5f, 0f, 2.4f, 12.7f, 15.5f, STYLE_WALL),
        BoxObstacle(12.7f, 15.5f, 0f, 2.4f, -25.5f, -20.5f, STYLE_WALL),
        BoxObstacle(-15.5f, -12.7f, 0f, 2.4f, 20.5f, 25.5f, STYLE_WALL),
        BoxObstacle(-28.2f, -24.8f, 0f, 1.30f, 13.8f, 15.2f, STYLE_COVER),
        BoxObstacle(24.8f, 28.2f, 0f, 1.30f, -15.2f, -13.8f, STYLE_COVER),

        // --- 6. ANILLO NATURAL: LOMAS BAJAS ESCALONADAS, ROCAS Y ÁRBOLES LOW-POLY ---
        // Lomas/afloramientos de cobertura natural en cuadrantes exteriores
        BoxObstacle(-49.0f, -43.5f, 0f, 2.3f, -22.0f, -16.5f, STYLE_ROCK),
        BoxObstacle(43.5f, 49.0f, 0f, 2.3f, -22.0f, -16.5f, STYLE_ROCK),
        BoxObstacle(-49.0f, -43.5f, 0f, 2.3f, 16.5f, 22.0f, STYLE_ROCK),
        BoxObstacle(43.5f, 49.0f, 0f, 2.3f, 16.5f, 22.0f, STYLE_ROCK),
        BoxObstacle(-22.0f, -16.5f, 0f, 2.2f, -51.5f, -46.5f, STYLE_ROCK),
        BoxObstacle(16.5f, 22.0f, 0f, 2.2f, -51.5f, -46.5f, STYLE_ROCK),
        BoxObstacle(-22.0f, -16.5f, 0f, 2.2f, 46.5f, 51.5f, STYLE_ROCK),
        BoxObstacle(16.5f, 22.0f, 0f, 2.2f, 46.5f, 51.5f, STYLE_ROCK),
        // Rocas de esquina amplias (transición natural con perímetro)
        BoxObstacle(-59.5f, -50.5f, 0f, 3.8f, -59.5f, -50.5f, STYLE_ROCK),
        BoxObstacle(50.5f, 59.5f, 0f, 3.8f, -59.5f, -50.5f, STYLE_ROCK),
        BoxObstacle(-59.5f, -50.5f, 0f, 3.8f, 50.5f, 59.5f, STYLE_ROCK),
        BoxObstacle(50.5f, 59.5f, 0f, 3.8f, 50.5f, 59.5f, STYLE_ROCK),

        // Troncos de árboles low-poly (copas altas sin colisión en NexterraBasinMesh)
        BoxObstacle(-44.4f, -43.6f, 0f, 3.0f, -42.4f, -41.6f, STYLE_TREE),
        BoxObstacle(-38.4f, -37.6f, 0f, 3.0f, -46.4f, -45.6f, STYLE_TREE),
        BoxObstacle(43.6f, 44.4f, 0f, 3.0f, -42.4f, -41.6f, STYLE_TREE),
        BoxObstacle(37.6f, 38.4f, 0f, 3.0f, -46.4f, -45.6f, STYLE_TREE),
        BoxObstacle(-44.4f, -43.6f, 0f, 3.0f, 41.6f, 42.4f, STYLE_TREE),
        BoxObstacle(-38.4f, -37.6f, 0f, 3.0f, 45.6f, 46.4f, STYLE_TREE),
        BoxObstacle(43.6f, 44.4f, 0f, 3.0f, 41.6f, 42.4f, STYLE_TREE),
        BoxObstacle(37.6f, 38.4f, 0f, 3.0f, 45.6f, 46.4f, STYLE_TREE),
        BoxObstacle(-46.4f, -45.6f, 0f, 3.0f, -8.4f, -7.6f, STYLE_TREE),
        BoxObstacle(-46.4f, -45.6f, 0f, 3.0f, 7.6f, 8.4f, STYLE_TREE),
        BoxObstacle(45.6f, 46.4f, 0f, 3.0f, -8.4f, -7.6f, STYLE_TREE),
        BoxObstacle(45.6f, 46.4f, 0f, 3.0f, 7.6f, 8.4f, STYLE_TREE),
        BoxObstacle(-22.4f, -21.6f, 0f, 3.0f, -22.4f, -21.6f, STYLE_TREE),
        BoxObstacle(21.6f, 22.4f, 0f, 3.0f, -22.4f, -21.6f, STYLE_TREE),
        BoxObstacle(-22.4f, -21.6f, 0f, 3.0f, 21.6f, 22.4f, STYLE_TREE),
        BoxObstacle(21.6f, 22.4f, 0f, 3.0f, 21.6f, 22.4f, STYLE_TREE)
    )

    private val NEXTERRA_RAMPS: Array<RampCollider> = arrayOf(
        // 4 rampas amplias (4.8 m de ancho) hacia el complejo central elevado (y = 1.80 m)
        RampCollider(
            minX = -2.4f, maxX = 2.4f,
            minZ = -17.0f, maxZ = -11.0f,
            yAtMin = 0f, yAtMax = 1.80f,
            axis = RAMP_AXIS_Z
        ),
        RampCollider(
            minX = -2.4f, maxX = 2.4f,
            minZ = 11.0f, maxZ = 17.0f,
            yAtMin = 1.80f, yAtMax = 0f,
            axis = RAMP_AXIS_Z
        ),
        RampCollider(
            minX = -17.0f, maxX = -11.0f,
            minZ = -2.4f, maxZ = 2.4f,
            yAtMin = 0f, yAtMax = 1.80f,
            axis = RAMP_AXIS_X
        ),
        RampCollider(
            minX = 11.0f, maxX = 17.0f,
            minZ = -2.4f, maxZ = 2.4f,
            yAtMin = 1.80f, yAtMax = 0f,
            axis = RAMP_AXIS_X
        ),
        // 2 rampas amplias hacia la plataforma de rotación Oeste (y = 1.60 m)
        RampCollider(
            minX = -37.2f, maxX = -32.8f,
            minZ = -10.8f, maxZ = -5.5f,
            yAtMin = 0f, yAtMax = 1.60f,
            axis = RAMP_AXIS_Z
        ),
        RampCollider(
            minX = -37.2f, maxX = -32.8f,
            minZ = 5.5f, maxZ = 10.8f,
            yAtMin = 1.60f, yAtMax = 0f,
            axis = RAMP_AXIS_Z
        ),
        // 2 rampas amplias hacia la plataforma de rotación Este (y = 1.60 m)
        RampCollider(
            minX = 32.8f, maxX = 37.2f,
            minZ = -10.8f, maxZ = -5.5f,
            yAtMin = 0f, yAtMax = 1.60f,
            axis = RAMP_AXIS_Z
        ),
        RampCollider(
            minX = 32.8f, maxX = 37.2f,
            minZ = 5.5f, maxZ = 10.8f,
            yAtMin = 1.60f, yAtMax = 0f,
            axis = RAMP_AXIS_Z
        )
    )

    private val NEXTERRA_ACCENTS: Array<BoxObstacle> = arrayOf(
        BoxObstacle(-2.8f, 2.8f, 6.20f, 6.45f, -2.8f, 2.8f, STYLE_MODULE)
    )

    private val NEXTERRA_ALPHA_MARKERS: Array<BoxObstacle> = arrayOf(
        BoxObstacle(-26.0f, 26.0f, 0.006f, 0.020f, 45.8f, 46.2f, STYLE_TECH)
    )

    private val NEXTERRA_BRAVO_MARKERS: Array<BoxObstacle> = arrayOf(
        BoxObstacle(-26.0f, 26.0f, 0.006f, 0.020f, -46.2f, -45.8f, STYLE_TECH)
    )

    // 20 puntos de aparición distribuidos en anillo exterior/medio (cupo BR = 20)
    private val NEXTERRA_FFA_SPAWNS: Array<SpawnPoint> = arrayOf(
        SpawnPoint(0f, 52.0f, 0f),
        SpawnPoint(0f, -52.0f, 3.1415927f),
        SpawnPoint(-52.0f, 0f, 1.5707964f),
        SpawnPoint(52.0f, 0f, -1.5707964f),
        SpawnPoint(-28.0f, 49.0f, 0.45f),
        SpawnPoint(28.0f, -49.0f, -2.69f),
        SpawnPoint(-28.0f, -49.0f, 2.69f),
        SpawnPoint(28.0f, 49.0f, -0.45f),
        SpawnPoint(-49.0f, 28.0f, 1.12f),
        SpawnPoint(49.0f, -28.0f, -2.02f),
        SpawnPoint(-49.0f, -28.0f, 2.02f),
        SpawnPoint(49.0f, 28.0f, -1.12f),
        SpawnPoint(-42.0f, -18.0f, 1.95f),
        SpawnPoint(42.0f, 18.0f, -1.18f),
        SpawnPoint(-42.0f, 18.0f, 1.18f),
        SpawnPoint(42.0f, -18.0f, -1.95f),
        SpawnPoint(-18.0f, -42.0f, 2.75f),
        SpawnPoint(18.0f, 42.0f, -0.39f),
        SpawnPoint(18.0f, -42.0f, -2.75f),
        SpawnPoint(-18.0f, 42.0f, 0.39f)
    )

    private val NEXTERRA_ALPHA_SPAWNS: Array<SpawnPoint> = arrayOf(
        SpawnPoint(0f, 52.0f, 0f),
        SpawnPoint(-12.0f, 51.0f, 0.12f),
        SpawnPoint(12.0f, 51.0f, -0.12f),
        SpawnPoint(-28.0f, 49.0f, 0.35f),
        SpawnPoint(28.0f, 49.0f, -0.35f),
        SpawnPoint(6.0f, 49.5f, 0f)
    )

    private val NEXTERRA_BRAVO_SPAWNS: Array<SpawnPoint> = arrayOf(
        SpawnPoint(0f, -52.0f, 3.1415927f),
        SpawnPoint(-12.0f, -51.0f, 3.02f),
        SpawnPoint(12.0f, -51.0f, -3.02f),
        SpawnPoint(-28.0f, -49.0f, 2.79f),
        SpawnPoint(28.0f, -49.0f, -2.79f),
        SpawnPoint(-6.0f, -49.5f, 3.1415927f)
    )

    val NEXTERRA_SPEC: MapSpec = MapSpec(
        mapId = MapId.NEXTERRA_BASIN,
        halfX = 60.0f,
        halfZ = 60.0f,
        perimeterHeight = 5.0f,
        obstacles = NEXTERRA_OBSTACLES,
        accentStrips = NEXTERRA_ACCENTS,
        alphaMarkers = NEXTERRA_ALPHA_MARKERS,
        bravoMarkers = NEXTERRA_BRAVO_MARKERS,
        ffaSpawns = NEXTERRA_FFA_SPAWNS,
        alphaSpawns = NEXTERRA_ALPHA_SPAWNS,
        bravoSpawns = NEXTERRA_BRAVO_SPAWNS,
        ramps = NEXTERRA_RAMPS,
        farPlane = 240.0f
    )

    fun specFor(mapId: MapId): MapSpec {
        return when (mapId) {
            MapId.OPEN_FIELD -> OPEN_SPEC
            MapId.NEXTERRA_BASIN -> NEXTERRA_SPEC
            else -> SUN_SPEC
        }
    }

    fun initialSpawnFor(
        playerId: Int,
        mode: GameMode,
        team: Int,
        mapId: MapId = MapId.SUN_ARENA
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
