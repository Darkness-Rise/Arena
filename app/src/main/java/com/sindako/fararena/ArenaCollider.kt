package com.sindako.fararena

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Colisiones AABB/cápsula, oclusión de rayos contra cobertura y selección de respawn seguro.
 * Soporta selección dinámica de mapa mediante [activeMapId] sin asignaciones de memoria (`0 allocs`).
 */
object ArenaCollider {

    const val PLAYER_RADIUS: Float = 0.48f
    private const val CAMERA_WALL_MARGIN: Float = 0.35f
    private const val EPSILON: Float = 1.0e-5f

    @Volatile
    var activeMapId: MapId = MapId.ARENA_CORE
        private set

    fun setActiveMap(mapId: MapId) {
        activeMapId = mapId
    }

    /**
     * Resuelve el movimiento del jugador contra perímetro y obstáculos del mapa activo.
     * Escribe `(x, y, z)` corregidos en `inOutPos` y devuelve la altura de suelo/soporte bajo el jugador.
     */
    fun resolvePlayerMovement(
        inOutPos: FloatArray,
        radius: Float,
        playerHeight: Float,
        prevY: Float,
        mapId: MapId = activeMapId
    ): Float {
        val spec = ArenaMapData.specFor(mapId)
        var x = inOutPos[0]
        var y = inOutPos[1]
        var z = inOutPos[2]

        val maxBoundX = spec.halfX - radius
        val maxBoundZ = spec.halfZ - radius
        if (x > maxBoundX) x = maxBoundX
        if (x < -maxBoundX) x = -maxBoundX
        if (z > maxBoundZ) z = maxBoundZ
        if (z < -maxBoundZ) z = -maxBoundZ

        var floorY = 0f
        val rSq = radius * radius
        val obstacles = spec.obstacles
        val count = spec.obstacleCount

        for (pass in 0 until 2) {
            for (i in 0 until count) {
                val box = obstacles[i]
                // Verificar si el jugador está por encima del bloque (aterrizaje o caminando encima)
                if (prevY >= box.maxY - 0.14f && y >= box.maxY - 0.24f) {
                    if (x + radius > box.minX && x - radius < box.maxX &&
                        z + radius > box.minZ && z - radius < box.maxZ
                    ) {
                        if (box.maxY > floorY) {
                            floorY = box.maxY
                        }
                    }
                    continue
                }

                // Ignorar colisión horizontal si está completamente arriba o debajo
                if (y >= box.maxY - 0.05f || y + playerHeight <= box.minY) {
                    continue
                }

                val closestX = clamp(x, box.minX, box.maxX)
                val closestZ = clamp(z, box.minZ, box.maxZ)
                val dx = x - closestX
                val dz = z - closestZ
                val distSq = dx * dx + dz * dz

                if (distSq < rSq) {
                    if (distSq > 1.0e-6f) {
                        val dist = sqrt(distSq)
                        val push = radius - dist
                        x += (dx / dist) * push
                        z += (dz / dist) * push
                    } else {
                        val dLeft = abs(x - box.minX)
                        val dRight = abs(box.maxX - x)
                        val dFront = abs(z - box.minZ)
                        val dBack = abs(box.maxZ - z)
                        var minD = dLeft
                        var axis = 0
                        if (dRight < minD) { minD = dRight; axis = 1 }
                        if (dFront < minD) { minD = dFront; axis = 2 }
                        if (dBack < minD) { axis = 3 }
                        when (axis) {
                            0 -> x = box.minX - radius
                            1 -> x = box.maxX + radius
                            2 -> z = box.minZ - radius
                            else -> z = box.maxZ + radius
                        }
                    }
                }
            }
            if (x > maxBoundX) x = maxBoundX
            if (x < -maxBoundX) x = -maxBoundX
            if (z > maxBoundZ) z = maxBoundZ
            if (z < -maxBoundZ) z = -maxBoundZ
        }

        if (y < floorY) {
            y = floorY
        }
        inOutPos[0] = x
        inOutPos[1] = y
        inOutPos[2] = z
        return floorY
    }

    /**
     * Mantiene la posición dentro de la zona de spawn del equipo durante `ROUND_PREP` (cero allocs).
     */
    fun clampToSpawnZone(
        inOutPos: FloatArray,
        radius: Float,
        team: Int,
        mapId: MapId = activeMapId
    ) {
        if (team != GameMode.TEAM_ALPHA && team != GameMode.TEAM_BRAVO) return
        val spec = ArenaMapData.specFor(mapId)
        val maxBoundX = spec.halfX - radius
        val maxBoundZ = spec.halfZ - radius
        val gateOffset = if (mapId == MapId.CARGO_YARD) 13.4f else 12.5f

        inOutPos[0] = clamp(inOutPos[0], -maxBoundX, maxBoundX)
        if (team == GameMode.TEAM_ALPHA) {
            inOutPos[2] = clamp(inOutPos[2], gateOffset + radius, maxBoundZ)
        } else {
            inOutPos[2] = clamp(inOutPos[2], -maxBoundZ, -(gateOffset + radius))
        }
    }

    /**
     * Ajusta la cámara en tercera persona para no atravesar paredes ni obstáculos.
     */
    fun clampThirdPersonCamera(
        pivotX: Float,
        pivotY: Float,
        pivotZ: Float,
        desiredCamX: Float,
        desiredCamY: Float,
        desiredCamZ: Float,
        outCamPos: FloatArray,
        mapId: MapId = activeMapId
    ) {
        val spec = ArenaMapData.specFor(mapId)
        val dx = desiredCamX - pivotX
        val dy = desiredCamY - pivotY
        val dz = desiredCamZ - pivotZ
        val len = sqrt(dx * dx + dy * dy + dz * dz)
        if (len > 0.01f) {
            val invLen = 1f / len
            val hitDist = raycastWorld(
                pivotX, pivotY, pivotZ,
                dx * invLen, dy * invLen, dz * invLen,
                len,
                mapId
            )
            val safeDist = if (hitDist < len) max(0.25f, hitDist - 0.22f) else len
            outCamPos[0] = pivotX + dx * invLen * safeDist
            outCamPos[1] = pivotY + dy * invLen * safeDist
            outCamPos[2] = pivotZ + dz * invLen * safeDist
        } else {
            outCamPos[0] = desiredCamX
            outCamPos[1] = desiredCamY
            outCamPos[2] = desiredCamZ
        }

        val limX = spec.halfX - CAMERA_WALL_MARGIN
        val limZ = spec.halfZ - CAMERA_WALL_MARGIN
        outCamPos[0] = clamp(outCamPos[0], -limX, limX)
        outCamPos[2] = clamp(outCamPos[2], -limZ, limZ)
        if (outCamPos[1] < 0.25f) outCamPos[1] = 0.25f
    }

    /**
     * Lanza un rayo contra el suelo, muros perimetrales y obstáculos estáticos del mapa activo.
     * Devuelve la distancia más cercana de impacto (o [maxDist] si no choca con cobertura).
     */
    fun raycastWorld(
        ox: Float,
        oy: Float,
        oz: Float,
        dx: Float,
        dy: Float,
        dz: Float,
        maxDist: Float,
        mapId: MapId = activeMapId
    ): Float {
        val spec = ArenaMapData.specFor(mapId)
        var bestT = maxDist

        // Suelo (y = 0)
        if (dy < -EPSILON && oy > 0f) {
            val tFloor = -oy / dy
            if (tFloor > 0f && tFloor < bestT) {
                bestT = tFloor
            }
        }

        // Paredes perimetrales del mapa activo
        if (dx > EPSILON) {
            val t = (spec.halfX - ox) / dx
            if (t > 0f && t < bestT) {
                val hy = oy + dy * t
                if (hy >= 0f && hy <= spec.perimeterHeight) bestT = t
            }
        } else if (dx < -EPSILON) {
            val t = (-spec.halfX - ox) / dx
            if (t > 0f && t < bestT) {
                val hy = oy + dy * t
                if (hy >= 0f && hy <= spec.perimeterHeight) bestT = t
            }
        }

        if (dz > EPSILON) {
            val t = (spec.halfZ - oz) / dz
            if (t > 0f && t < bestT) {
                val hy = oy + dy * t
                if (hy >= 0f && hy <= spec.perimeterHeight) bestT = t
            }
        } else if (dz < -EPSILON) {
            val t = (-spec.halfZ - oz) / dz
            if (t > 0f && t < bestT) {
                val hy = oy + dy * t
                if (hy >= 0f && hy <= spec.perimeterHeight) bestT = t
            }
        }

        // Obstáculos AABB (método de slabs sin asignaciones)
        val obstacles = spec.obstacles
        val count = spec.obstacleCount
        for (i in 0 until count) {
            val b = obstacles[i]
            val tHit = rayIntersectsAabb(
                ox, oy, oz, dx, dy, dz,
                b.minX, b.maxX, b.minY, b.maxY, b.minZ, b.maxZ,
                bestT
            )
            if (tHit < bestT) {
                bestT = tHit
            }
        }

        return bestT
    }

    private fun rayIntersectsAabb(
        ox: Float, oy: Float, oz: Float,
        dx: Float, dy: Float, dz: Float,
        minX: Float, maxX: Float,
        minY: Float, maxY: Float,
        minZ: Float, maxZ: Float,
        currentBest: Float
    ): Float {
        var tMin = 0f
        var tMax = currentBest

        // Eje X
        if (abs(dx) < EPSILON) {
            if (ox < minX || ox > maxX) return currentBest
        } else {
            val invD = 1f / dx
            var t1 = (minX - ox) * invD
            var t2 = (maxX - ox) * invD
            if (t1 > t2) { val tmp = t1; t1 = t2; t2 = tmp }
            tMin = max(tMin, t1)
            tMax = min(tMax, t2)
            if (tMin > tMax) return currentBest
        }

        // Eje Y
        if (abs(dy) < EPSILON) {
            if (oy < minY || oy > maxY) return currentBest
        } else {
            val invD = 1f / dy
            var t1 = (minY - oy) * invD
            var t2 = (maxY - oy) * invD
            if (t1 > t2) { val tmp = t1; t1 = t2; t2 = tmp }
            tMin = max(tMin, t1)
            tMax = min(tMax, t2)
            if (tMin > tMax) return currentBest
        }

        // Eje Z
        if (abs(dz) < EPSILON) {
            if (oz < minZ || oz > maxZ) return currentBest
        } else {
            val invD = 1f / dz
            var t1 = (minZ - oz) * invD
            var t2 = (maxZ - oz) * invD
            if (t1 > t2) { val tmp = t1; t1 = t2; t2 = tmp }
            tMin = max(tMin, t1)
            tMax = min(tMax, t2)
            if (tMin > tMax) return currentBest
        }

        return if (tMin >= 0f && tMin < currentBest) tMin else currentBest
    }

    /**
     * Selecciona el punto de respawn más seguro (máxima distancia mínima cuadrática a rivales vivos).
     * Escribe `[x, z, yaw]` en `outSpawn` sin asignaciones.
     */
    fun selectSafestSpawn(
        playerId: Int,
        mode: GameMode,
        playerTeam: Int,
        players: Array<PlayerState>,
        seedCounter: Int,
        outSpawn: FloatArray,
        mapId: MapId = activeMapId
    ) {
        val spec = ArenaMapData.specFor(mapId)
        val pool = when {
            !mode.allowsTeams -> spec.ffaSpawns
            playerTeam == GameMode.TEAM_BRAVO -> spec.bravoSpawns
            else -> spec.alphaSpawns
        }
        val poolSize = pool.size
        val startIdx = ((playerId + seedCounter) and 0x7FFFFFFF) % poolSize

        var bestSpawn = pool[startIdx]
        var bestMinDistSq = -1f

        for (offset in 0 until poolSize) {
            val idx = (startIdx + offset) % poolSize
            val candidate = pool[idx]
            var nearestEnemySq = Float.MAX_VALUE
            var hasEnemy = false

            for (i in 0 until players.size) {
                val p = players[i]
                if (!p.active || p.hp <= 0 || p.id == playerId) continue
                if (mode.allowsTeams && p.team == playerTeam) continue

                hasEnemy = true
                val dx = p.x - candidate.x
                val dz = p.z - candidate.z
                val dSq = dx * dx + dz * dz
                if (dSq < nearestEnemySq) {
                    nearestEnemySq = dSq
                }
            }

            if (!hasEnemy) {
                bestSpawn = candidate
                break
            }

            if (nearestEnemySq > bestMinDistSq) {
                bestMinDistSq = nearestEnemySq
                bestSpawn = candidate
            }
        }

        outSpawn[0] = bestSpawn.x
        outSpawn[1] = bestSpawn.z
        outSpawn[2] = bestSpawn.yaw
    }

    private fun clamp(v: Float, minVal: Float, maxVal: Float): Float {
        return when {
            v < minVal -> minVal
            v > maxVal -> maxVal
            else -> v
        }
    }
}
