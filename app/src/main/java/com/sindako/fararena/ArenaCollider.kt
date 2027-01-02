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
    var activeMapId: MapId = MapId.SUN_ARENA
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
        var onRamp = false
        val rSq = radius * radius
        val aabbMinX = spec.aabbMinX
        val aabbMaxX = spec.aabbMaxX
        val aabbMinY = spec.aabbMinY
        val aabbMaxY = spec.aabbMaxY
        val aabbMinZ = spec.aabbMinZ
        val aabbMaxZ = spec.aabbMaxZ
        val count = spec.obstacleCount

        val rampCount = spec.rampCount
        val rMinX = spec.rampMinX
        val rMaxX = spec.rampMaxX
        val rMinZ = spec.rampMinZ
        val rMaxZ = spec.rampMaxZ
        val rYMin = spec.rampYAtMin
        val rYMax = spec.rampYAtMax
        val rAxis = spec.rampAxis

        // 1. Evaluar rampas precalculadas en arrays primitivos (permite subir/bajar sin atascos)
        for (ri in 0 until rampCount) {
            val minX = rMinX[ri]
            val maxX = rMaxX[ri]
            val minZ = rMinZ[ri]
            val maxZ = rMaxZ[ri]
            if (x + radius > minX && x - radius < maxX && z + radius > minZ && z - radius < maxZ) {
                val surfY = sampleRampHeight(
                    x = x,
                    z = z,
                    minX = minX,
                    maxX = maxX,
                    minZ = minZ,
                    maxZ = maxZ,
                    yAtMin = rYMin[ri],
                    yAtMax = rYMax[ri],
                    axis = rAxis[ri]
                )
                if (prevY >= surfY - 0.52f && y <= surfY + 0.35f) {
                    if (surfY > floorY) floorY = surfY
                    onRamp = true
                }
            }
        }
        val effectivePrevY = if (onRamp && floorY > prevY) floorY else prevY
        val topStepMargin = if (onRamp) 0.28f else 0.14f
        val topClearMargin = if (onRamp) 0.32f else 0.24f

        for (pass in 0 until 2) {
            for (i in 0 until count) {
                val bMinX = aabbMinX[i]
                val bMaxX = aabbMaxX[i]
                val bMinY = aabbMinY[i]
                val bMaxY = aabbMaxY[i]
                val bMinZ = aabbMinZ[i]
                val bMaxZ = aabbMaxZ[i]

                // Verificar si el jugador está por encima del bloque (aterrizaje o caminando encima)
                if (effectivePrevY >= bMaxY - topStepMargin && y >= bMaxY - topClearMargin) {
                    if (x + radius > bMinX && x - radius < bMaxX &&
                        z + radius > bMinZ && z - radius < bMaxZ
                    ) {
                        if (bMaxY > floorY) {
                            floorY = bMaxY
                        }
                    }
                    continue
                }

                // Ignorar colisión horizontal si está completamente arriba o debajo
                if (y >= bMaxY - 0.05f || y + playerHeight <= bMinY) {
                    continue
                }

                val closestX = clamp(x, bMinX, bMaxX)
                val closestZ = clamp(z, bMinZ, bMaxZ)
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
                        val dLeft = abs(x - bMinX)
                        val dRight = abs(bMaxX - x)
                        val dFront = abs(z - bMinZ)
                        val dBack = abs(bMaxZ - z)
                        var minD = dLeft
                        var axis = 0
                        if (dRight < minD) { minD = dRight; axis = 1 }
                        if (dFront < minD) { minD = dFront; axis = 2 }
                        if (dBack < minD) { axis = 3 }
                        when (axis) {
                            0 -> x = bMinX - radius
                            1 -> x = bMaxX + radius
                            2 -> z = bMinZ - radius
                            else -> z = bMaxZ + radius
                        }
                    }
                }
            }

            // Reevaluar rampa tras empuje lateral y bloquear entrada por los costados bajos si aplica
            for (ri in 0 until rampCount) {
                val minX = rMinX[ri]
                val maxX = rMaxX[ri]
                val minZ = rMinZ[ri]
                val maxZ = rMaxZ[ri]
                if (x + radius > minX && x - radius < maxX && z + radius > minZ && z - radius < maxZ) {
                    val surfY = sampleRampHeight(
                        x = x,
                        z = z,
                        minX = minX,
                        maxX = maxX,
                        minZ = minZ,
                        maxZ = maxZ,
                        yAtMin = rYMin[ri],
                        yAtMax = rYMax[ri],
                        axis = rAxis[ri]
                    )
                    if (effectivePrevY >= surfY - 0.52f) {
                        if (surfY > floorY) floorY = surfY
                    } else if (y < surfY - 0.35f) {
                        val closestX = clamp(x, minX, maxX)
                        val closestZ = clamp(z, minZ, maxZ)
                        val dx = x - closestX
                        val dz = z - closestZ
                        val distSq = dx * dx + dz * dz
                        if (distSq < rSq && distSq > 1.0e-6f) {
                            val dist = sqrt(distSq)
                            val push = radius - dist
                            x += (dx / dist) * push
                            z += (dz / dist) * push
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

    private fun sampleRampHeight(
        x: Float,
        z: Float,
        minX: Float,
        maxX: Float,
        minZ: Float,
        maxZ: Float,
        yAtMin: Float,
        yAtMax: Float,
        axis: Int
    ): Float {
        return if (axis == ArenaMapData.RAMP_AXIS_X) {
            val span = max(maxX - minX, EPSILON)
            val t = clamp((x - minX) / span, 0f, 1f)
            yAtMin + (yAtMax - yAtMin) * t
        } else {
            val span = max(maxZ - minZ, EPSILON)
            val t = clamp((z - minZ) / span, 0f, 1f)
            yAtMin + (yAtMax - yAtMin) * t
        }
    }

    /**
     * Devuelve la altura de soporte bajo `(x, y, z)` (suelo, cajas/vehículos o rampas) sin allocs.
     */
    fun sampleSurfaceFloorY(
        x: Float,
        y: Float,
        z: Float,
        mapId: MapId = activeMapId
    ): Float {
        val spec = ArenaMapData.specFor(mapId)
        var floorY = 0f

        val aabbMinX = spec.aabbMinX
        val aabbMaxX = spec.aabbMaxX
        val aabbMinY = spec.aabbMinY
        val aabbMaxY = spec.aabbMaxY
        val aabbMinZ = spec.aabbMinZ
        val aabbMaxZ = spec.aabbMaxZ
        val count = spec.obstacleCount
        for (i in 0 until count) {
            if (x >= aabbMinX[i] && x <= aabbMaxX[i] && z >= aabbMinZ[i] && z <= aabbMaxZ[i]) {
                val top = aabbMaxY[i]
                if (y >= top - 0.12f && top > floorY && aabbMinY[i] <= top) {
                    floorY = top
                }
            }
        }

        val rampCount = spec.rampCount
        val rMinX = spec.rampMinX
        val rMaxX = spec.rampMaxX
        val rMinZ = spec.rampMinZ
        val rMaxZ = spec.rampMaxZ
        val rYMin = spec.rampYAtMin
        val rYMax = spec.rampYAtMax
        val rAxis = spec.rampAxis
        for (ri in 0 until rampCount) {
            if (x >= rMinX[ri] && x <= rMaxX[ri] && z >= rMinZ[ri] && z <= rMaxZ[ri]) {
                val surf = sampleRampHeight(x, z, rMinX[ri], rMaxX[ri], rMinZ[ri], rMaxZ[ri], rYMin[ri], rYMax[ri], rAxis[ri])
                if (y >= surf - 0.12f && surf > floorY) {
                    floorY = surf
                }
            }
        }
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
        val gateOffset = when (mapId) {
            MapId.NEXTERRA_BASIN -> 46.0f
            MapId.OPEN_FIELD -> 37.5f
            else -> 14.2f
        }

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
     * Lanza un rayo contra el suelo, muros perimetrales, obstáculos AABB y rampas del mapa activo.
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

        // Obstáculos AABB (arrays primitivos + método de slabs sin asignaciones)
        val aabbMinX = spec.aabbMinX
        val aabbMaxX = spec.aabbMaxX
        val aabbMinY = spec.aabbMinY
        val aabbMaxY = spec.aabbMaxY
        val aabbMinZ = spec.aabbMinZ
        val aabbMaxZ = spec.aabbMaxZ
        val count = spec.obstacleCount
        for (i in 0 until count) {
            val tHit = rayIntersectsAabb(
                ox, oy, oz, dx, dy, dz,
                aabbMinX[i], aabbMaxX[i], aabbMinY[i], aabbMaxY[i], aabbMinZ[i], aabbMaxZ[i],
                bestT
            )
            if (tHit < bestT) {
                bestT = tHit
            }
        }

        // Rampas inclinadas (oclución de balas y cámara contra plano inclinado)
        val rampCount = spec.rampCount
        val rMinX = spec.rampMinX
        val rMaxX = spec.rampMaxX
        val rMinZ = spec.rampMinZ
        val rMaxZ = spec.rampMaxZ
        val rYMin = spec.rampYAtMin
        val rYMax = spec.rampYAtMax
        val rAxis = spec.rampAxis
        for (ri in 0 until rampCount) {
            val minX = rMinX[ri]
            val maxX = rMaxX[ri]
            val minZ = rMinZ[ri]
            val maxZ = rMaxZ[ri]
            val yMin = rYMin[ri]
            val yMax = rYMax[ri]
            val peakY = max(yMin, yMax)
            val boxT = rayIntersectsAabb(ox, oy, oz, dx, dy, dz, minX, maxX, 0f, peakY, minZ, maxZ, bestT)
            if (boxT < bestT) {
                val hx = ox + dx * boxT
                val hy = oy + dy * boxT
                val hz = oz + dz * boxT
                val surfAtBox = sampleRampHeight(hx, hz, minX, maxX, minZ, maxZ, yMin, yMax, rAxis[ri])
                if (hy <= surfAtBox + 0.02f) {
                    bestT = boxT
                } else {
                    val slopeT = rayIntersectsRampSlope(
                        ox, oy, oz, dx, dy, dz,
                        minX, maxX, minZ, maxZ, yMin, yMax, rAxis[ri],
                        bestT
                    )
                    if (slopeT < bestT) bestT = slopeT
                }
            }
        }

        return bestT
    }

    /**
     * Lanza un rayo contra suelo, muros, obstáculos AABB (incluidos vehículos) y rampas,
     * escribiendo la normal de colisión `[nx, ny, nz]` en [outNormal] sin asignaciones.
     */
    fun raycastWorldWithNormal(
        ox: Float,
        oy: Float,
        oz: Float,
        dx: Float,
        dy: Float,
        dz: Float,
        maxDist: Float,
        outNormal: FloatArray,
        mapId: MapId = activeMapId
    ): Float {
        val spec = ArenaMapData.specFor(mapId)
        var bestT = maxDist
        outNormal[0] = 0f
        outNormal[1] = 1f
        outNormal[2] = 0f

        // Suelo (y = 0)
        if (dy < -EPSILON && oy > 0f) {
            val tFloor = -oy / dy
            if (tFloor > 0f && tFloor < bestT) {
                bestT = tFloor
                outNormal[0] = 0f
                outNormal[1] = 1f
                outNormal[2] = 0f
            }
        }

        // Paredes perimetrales
        if (dx > EPSILON) {
            val t = (spec.halfX - ox) / dx
            if (t > 0f && t < bestT) {
                val hy = oy + dy * t
                if (hy >= 0f && hy <= spec.perimeterHeight) {
                    bestT = t
                    outNormal[0] = -1f; outNormal[1] = 0f; outNormal[2] = 0f
                }
            }
        } else if (dx < -EPSILON) {
            val t = (-spec.halfX - ox) / dx
            if (t > 0f && t < bestT) {
                val hy = oy + dy * t
                if (hy >= 0f && hy <= spec.perimeterHeight) {
                    bestT = t
                    outNormal[0] = 1f; outNormal[1] = 0f; outNormal[2] = 0f
                }
            }
        }

        if (dz > EPSILON) {
            val t = (spec.halfZ - oz) / dz
            if (t > 0f && t < bestT) {
                val hy = oy + dy * t
                if (hy >= 0f && hy <= spec.perimeterHeight) {
                    bestT = t
                    outNormal[0] = 0f; outNormal[1] = 0f; outNormal[2] = -1f
                }
            }
        } else if (dz < -EPSILON) {
            val t = (-spec.halfZ - oz) / dz
            if (t > 0f && t < bestT) {
                val hy = oy + dy * t
                if (hy >= 0f && hy <= spec.perimeterHeight) {
                    bestT = t
                    outNormal[0] = 0f; outNormal[1] = 0f; outNormal[2] = 1f
                }
            }
        }

        // Obstáculos AABB (cajas, contenedores, vehículos dañados)
        val aabbMinX = spec.aabbMinX
        val aabbMaxX = spec.aabbMaxX
        val aabbMinY = spec.aabbMinY
        val aabbMaxY = spec.aabbMaxY
        val aabbMinZ = spec.aabbMinZ
        val aabbMaxZ = spec.aabbMaxZ
        val count = spec.obstacleCount
        for (i in 0 until count) {
            val tHit = rayIntersectsAabbWithNormal(
                ox, oy, oz, dx, dy, dz,
                aabbMinX[i], aabbMaxX[i], aabbMinY[i], aabbMaxY[i], aabbMinZ[i], aabbMaxZ[i],
                bestT,
                outNormal
            )
            if (tHit < bestT) {
                bestT = tHit
            }
        }

        // Rampas inclinadas
        val rampCount = spec.rampCount
        val rMinX = spec.rampMinX
        val rMaxX = spec.rampMaxX
        val rMinZ = spec.rampMinZ
        val rMaxZ = spec.rampMaxZ
        val rYMin = spec.rampYAtMin
        val rYMax = spec.rampYAtMax
        val rAxis = spec.rampAxis
        for (ri in 0 until rampCount) {
            val minX = rMinX[ri]
            val maxX = rMaxX[ri]
            val minZ = rMinZ[ri]
            val maxZ = rMaxZ[ri]
            val yMin = rYMin[ri]
            val yMax = rYMax[ri]
            val peakY = max(yMin, yMax)
            val prevBest = bestT
            val boxT = rayIntersectsAabbWithNormal(
                ox, oy, oz, dx, dy, dz,
                minX, maxX, 0f, peakY, minZ, maxZ,
                bestT,
                outNormal
            )
            if (boxT < prevBest) {
                val hx = ox + dx * boxT
                val hy = oy + dy * boxT
                val hz = oz + dz * boxT
                val surfAtBox = sampleRampHeight(hx, hz, minX, maxX, minZ, maxZ, yMin, yMax, rAxis[ri])
                if (hy <= surfAtBox + 0.02f) {
                    bestT = boxT
                } else {
                    val slopeT = rayIntersectsRampSlope(
                        ox, oy, oz, dx, dy, dz,
                        minX, maxX, minZ, maxZ, yMin, yMax, rAxis[ri],
                        bestT
                    )
                    if (slopeT < bestT) {
                        bestT = slopeT
                        writeRampSlopeNormal(minX, maxX, minZ, maxZ, yMin, yMax, rAxis[ri], outNormal)
                    }
                }
            }
        }

        return bestT
    }

    private fun writeRampSlopeNormal(
        minX: Float, maxX: Float,
        minZ: Float, maxZ: Float,
        yAtMin: Float, yAtMax: Float,
        axis: Int,
        outNormal: FloatArray
    ) {
        if (axis == ArenaMapData.RAMP_AXIS_X) {
            val slope = (yAtMax - yAtMin) / max(maxX - minX, EPSILON)
            val invLen = 1f / sqrt(slope * slope + 1f)
            outNormal[0] = -slope * invLen
            outNormal[1] = invLen
            outNormal[2] = 0f
        } else {
            val slope = (yAtMax - yAtMin) / max(maxZ - minZ, EPSILON)
            val invLen = 1f / sqrt(slope * slope + 1f)
            outNormal[0] = 0f
            outNormal[1] = invLen
            outNormal[2] = -slope * invLen
        }
    }

    private fun rayIntersectsRampSlope(
        ox: Float, oy: Float, oz: Float,
        dx: Float, dy: Float, dz: Float,
        minX: Float, maxX: Float,
        minZ: Float, maxZ: Float,
        yAtMin: Float, yAtMax: Float,
        axis: Int,
        currentBest: Float
    ): Float {
        if (axis == ArenaMapData.RAMP_AXIS_X) {
            val span = max(maxX - minX, EPSILON)
            val slope = (yAtMax - yAtMin) / span
            val denom = dy - slope * dx
            if (abs(denom) < EPSILON) return currentBest
            val t = (yAtMin + slope * (ox - minX) - oy) / denom
            if (t <= 0f || t >= currentBest) return currentBest
            val hx = ox + dx * t
            val hz = oz + dz * t
            return if (hx in minX..maxX && hz in minZ..maxZ) t else currentBest
        } else {
            val span = max(maxZ - minZ, EPSILON)
            val slope = (yAtMax - yAtMin) / span
            val denom = dy - slope * dz
            if (abs(denom) < EPSILON) return currentBest
            val t = (yAtMin + slope * (oz - minZ) - oy) / denom
            if (t <= 0f || t >= currentBest) return currentBest
            val hx = ox + dx * t
            val hz = oz + dz * t
            return if (hx in minX..maxX && hz in minZ..maxZ) t else currentBest
        }
    }

    private fun rayIntersectsAabbWithNormal(
        ox: Float, oy: Float, oz: Float,
        dx: Float, dy: Float, dz: Float,
        minX: Float, maxX: Float,
        minY: Float, maxY: Float,
        minZ: Float, maxZ: Float,
        currentBest: Float,
        outNormal: FloatArray
    ): Float {
        var tMin = 0f
        var tMax = currentBest
        var hitAxis = -1
        var hitSign = 0f

        if (abs(dx) < EPSILON) {
            if (ox < minX || ox > maxX) return currentBest
        } else {
            val invD = 1f / dx
            var t1 = (minX - ox) * invD
            var t2 = (maxX - ox) * invD
            var s = -1f
            if (t1 > t2) {
                val tmp = t1; t1 = t2; t2 = tmp
                s = 1f
            }
            if (t1 > tMin) {
                tMin = t1
                hitAxis = 0
                hitSign = s
            }
            tMax = min(tMax, t2)
            if (tMin > tMax) return currentBest
        }

        if (abs(dy) < EPSILON) {
            if (oy < minY || oy > maxY) return currentBest
        } else {
            val invD = 1f / dy
            var t1 = (minY - oy) * invD
            var t2 = (maxY - oy) * invD
            var s = -1f
            if (t1 > t2) {
                val tmp = t1; t1 = t2; t2 = tmp
                s = 1f
            }
            if (t1 > tMin) {
                tMin = t1
                hitAxis = 1
                hitSign = s
            }
            tMax = min(tMax, t2)
            if (tMin > tMax) return currentBest
        }

        if (abs(dz) < EPSILON) {
            if (oz < minZ || oz > maxZ) return currentBest
        } else {
            val invD = 1f / dz
            var t1 = (minZ - oz) * invD
            var t2 = (maxZ - oz) * invD
            var s = -1f
            if (t1 > t2) {
                val tmp = t1; t1 = t2; t2 = tmp
                s = 1f
            }
            if (t1 > tMin) {
                tMin = t1
                hitAxis = 2
                hitSign = s
            }
            tMax = min(tMax, t2)
            if (tMin > tMax) return currentBest
        }

        if (tMin >= 0f && tMin < currentBest && hitAxis >= 0) {
            outNormal[0] = if (hitAxis == 0) hitSign else 0f
            outNormal[1] = if (hitAxis == 1) hitSign else 0f
            outNormal[2] = if (hitAxis == 2) hitSign else 0f
            return tMin
        }
        return currentBest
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
        var bestMinEnemySq = -1f
        var bestFallbackEnemySq = -1f
        var fallbackSpawn = pool[startIdx]
        val minAllySepSq = 2.35f * 2.35f

        for (offset in 0 until poolSize) {
            val idx = (startIdx + offset) % poolSize
            val candidate = pool[idx]
            var nearestEnemySq = Float.MAX_VALUE
            var hasEnemy = false
            var nearestAllySq = Float.MAX_VALUE

            for (i in 0 until players.size) {
                val p = players[i]
                if (!p.active || p.hp <= 0 || p.lifeState == PlayerLifeState.ELIMINATED.code || p.id == playerId) continue
                val dx = p.x - candidate.x
                val dz = p.z - candidate.z
                val dSq = dx * dx + dz * dz
                if (mode.allowsTeams && p.team == playerTeam) {
                    if (dSq < nearestAllySq) {
                        nearestAllySq = dSq
                    }
                    continue
                }

                hasEnemy = true
                if (dSq < nearestEnemySq) {
                    nearestEnemySq = dSq
                }
            }

            if (!hasEnemy) {
                if (nearestAllySq >= minAllySepSq) {
                    bestSpawn = candidate
                    bestMinEnemySq = 0f
                    break
                }
                if (nearestAllySq > bestFallbackEnemySq) {
                    bestFallbackEnemySq = nearestAllySq
                    fallbackSpawn = candidate
                }
                continue
            }

            if (nearestEnemySq > bestFallbackEnemySq) {
                bestFallbackEnemySq = nearestEnemySq
                fallbackSpawn = candidate
            }
            if (nearestAllySq >= minAllySepSq && nearestEnemySq > bestMinEnemySq) {
                bestMinEnemySq = nearestEnemySq
                bestSpawn = candidate
            }
        }

        if (bestMinEnemySq < 0f) {
            bestSpawn = fallbackSpawn
        }

        outSpawn[0] = bestSpawn.x
        outSpawn[1] = bestSpawn.z
        outSpawn[2] = bestSpawn.yaw
    }

    /**
     * Selecciona un punto de respawn para un bot de práctica evitando su última posición de muerte,
     * el índice de spawn anterior, al jugador local y a otros bots vivos (`0 allocs`).
     * Escribe `[x, z, yaw]` en `outSpawn` y devuelve el índice elegido dentro del pool.
     */
    fun selectSafeBotRespawn(
        mode: GameMode,
        botTeam: Int,
        hasLastDeath: Boolean,
        lastDeathX: Float,
        lastDeathZ: Float,
        lastSpawnIndex: Int,
        playerX: Float,
        playerZ: Float,
        bots: Array<PlayerState>,
        botCount: Int,
        selfIndex: Int,
        seedCounter: Int,
        outSpawn: FloatArray,
        mapId: MapId = activeMapId,
        playerTeam: Int = GameMode.TEAM_NONE
    ): Int {
        val spec = ArenaMapData.specFor(mapId)
        val pool = when {
            !mode.allowsTeams -> spec.ffaSpawns
            botTeam == GameMode.TEAM_BRAVO -> spec.bravoSpawns
            else -> spec.alphaSpawns
        }
        val poolSize = pool.size
        val startIdx = (seedCounter and 0x7FFFFFFF) % poolSize
        val safeBotCount = botCount.coerceIn(0, bots.size)

        val minDeathDist = (spec.halfX * 0.35f).coerceIn(5.5f, 12.0f)
        val minDeathDistSq = minDeathDist * minDeathDist
        val minEnemyDist = (spec.halfX * 0.32f).coerceIn(5.0f, 11.0f)
        val minEnemyDistSq = minEnemyDist * minEnemyDist
        val minBodySepDistSq = 2.35f * 2.35f
        val playerIsEnemy = !mode.allowsTeams ||
            botTeam == GameMode.TEAM_NONE ||
            playerTeam == GameMode.TEAM_NONE ||
            botTeam != playerTeam

        // Paso 1: estricto (ni último spawn, ni cerca de última muerte, sin solapar cuerpos ni cerca de enemigos vivos)
        var bestIdx = -1
        var bestScore = -1f
        for (offset in 0 until poolSize) {
            val idx = (startIdx + offset) % poolSize
            if (poolSize > 1 && idx == lastSpawnIndex) continue
            val candidate = pool[idx]

            var deathDistSq = Float.MAX_VALUE
            if (hasLastDeath) {
                val ddx = candidate.x - lastDeathX
                val ddz = candidate.z - lastDeathZ
                deathDistSq = ddx * ddx + ddz * ddz
                if (deathDistSq < minDeathDistSq) continue
            }

            val pdx = candidate.x - playerX
            val pdz = candidate.z - playerZ
            val playerDistSq = pdx * pdx + pdz * pdz
            if (playerDistSq < minBodySepDistSq) continue
            if (playerIsEnemy && playerDistSq < minEnemyDistSq) continue

            var nearestEnemySq = if (playerIsEnemy) playerDistSq else Float.MAX_VALUE
            var nearestBodySq = playerDistSq
            var tooClose = false
            for (i in 0 until safeBotCount) {
                if (i == selfIndex) continue
                val other = bots[i]
                if (!other.active || other.hp <= 0 || other.lifeState == PlayerLifeState.ELIMINATED.code) continue
                val bdx = candidate.x - other.x
                val bdz = candidate.z - other.z
                val bdSq = bdx * bdx + bdz * bdz
                if (bdSq < minBodySepDistSq) {
                    tooClose = true
                    break
                }
                if (bdSq < nearestBodySq) {
                    nearestBodySq = bdSq
                }
                val otherIsEnemy = !mode.allowsTeams ||
                    botTeam == GameMode.TEAM_NONE ||
                    other.team == GameMode.TEAM_NONE ||
                    other.team != botTeam
                if (otherIsEnemy) {
                    if (bdSq < minEnemyDistSq * 0.65f) {
                        tooClose = true
                        break
                    }
                    if (bdSq < nearestEnemySq) {
                        nearestEnemySq = bdSq
                    }
                }
            }
            if (tooClose) continue

            var score = if (nearestEnemySq < Float.MAX_VALUE) nearestEnemySq else nearestBodySq
            if (hasLastDeath && deathDistSq * 0.5f < score) {
                score = deathDistSq * 0.5f
            }
            score += nearestBodySq * 0.05f
            if (score > bestScore) {
                bestScore = score
                bestIdx = idx
            }
        }

        // Paso 2: si hay presión de spawns, relaja distancia a enemigos manteniendo separación física y última muerte
        if (bestIdx < 0) {
            for (offset in 0 until poolSize) {
                val idx = (startIdx + offset) % poolSize
                if (poolSize > 1 && idx == lastSpawnIndex) continue
                val candidate = pool[idx]

                if (hasLastDeath) {
                    val ddx = candidate.x - lastDeathX
                    val ddz = candidate.z - lastDeathZ
                    if (ddx * ddx + ddz * ddz < minDeathDistSq) continue
                }

                val pdx = candidate.x - playerX
                val pdz = candidate.z - playerZ
                val playerDistSq = pdx * pdx + pdz * pdz
                if (playerDistSq < minBodySepDistSq) continue
                var minThreatSq = if (playerIsEnemy) playerDistSq else Float.MAX_VALUE
                var minBodySq = playerDistSq
                var bodyOverlap = false
                for (i in 0 until safeBotCount) {
                    if (i == selfIndex) continue
                    val other = bots[i]
                    if (!other.active || other.hp <= 0 || other.lifeState == PlayerLifeState.ELIMINATED.code) continue
                    val bdx = candidate.x - other.x
                    val bdz = candidate.z - other.z
                    val bdSq = bdx * bdx + bdz * bdz
                    if (bdSq < minBodySepDistSq) {
                        bodyOverlap = true
                        break
                    }
                    if (bdSq < minBodySq) minBodySq = bdSq
                    val otherIsEnemy = !mode.allowsTeams ||
                        botTeam == GameMode.TEAM_NONE ||
                        other.team == GameMode.TEAM_NONE ||
                        other.team != botTeam
                    if (otherIsEnemy && bdSq < minThreatSq) {
                        minThreatSq = bdSq
                    }
                }
                if (bodyOverlap) continue
                val score = if (minThreatSq < Float.MAX_VALUE) minThreatSq else minBodySq
                if (score > bestScore) {
                    bestScore = score
                    bestIdx = idx
                }
            }
        }

        // Paso 3: respaldo final (el punto distinto de lastSpawnIndex más lejano a la última muerte o jugador)
        if (bestIdx < 0) {
            var farthestSq = -1f
            for (offset in 0 until poolSize) {
                val idx = (startIdx + offset) % poolSize
                if (poolSize > 1 && idx == lastSpawnIndex) continue
                val candidate = pool[idx]
                val refX = if (hasLastDeath) lastDeathX else playerX
                val refZ = if (hasLastDeath) lastDeathZ else playerZ
                val dx = candidate.x - refX
                val dz = candidate.z - refZ
                val dSq = dx * dx + dz * dz
                if (dSq > farthestSq) {
                    farthestSq = dSq
                    bestIdx = idx
                }
            }
        }

        if (bestIdx < 0) bestIdx = startIdx
        val chosen = pool[bestIdx]
        outSpawn[0] = chosen.x
        outSpawn[1] = chosen.z
        outSpawn[2] = chosen.yaw
        return bestIdx
    }

    private fun clamp(v: Float, minVal: Float, maxVal: Float): Float {
        return when {
            v < minVal -> minVal
            v > maxVal -> maxVal
            else -> v
        }
    }
}
