package com.niqhter.aetherxr

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

private data class VoxelCandidate(val x: Int, val y: Int, val z: Int, val score: Float)

enum class SpatialScenario(val label: String) {
    URBAN_MICROCLIMATE("URBAN MICRO-CLIMATE"),
    CHEMICAL_PLUME("HAZMAT PLUME"),
    THERMAL_REACTOR("THERMAL CORE")
}

data class Vec3(val x: Float, val y: Float, val z: Float) {
    fun distanceTo(other: Vec3): Float {
        val dx = x - other.x
        val dy = y - other.y
        val dz = z - other.z
        return sqrt(dx * dx + dy * dy + dz * dz)
    }
}

data class ContainmentAnchor(
    val id: Int,
    val gridX: Int,
    val gridY: Int,
    val gridZ: Int,
    val strength: Float,
    val radius: Float
) {
    fun toNormalizedVec3(gridSize: Int): Vec3 {
        val half = (gridSize - 1) * 0.5f
        return Vec3(
            (gridX - half) / half,
            (gridY - half) / half,
            (gridZ - half) / half
        )
    }
}

data class AgentOrchestrationReport(
    val stepIndex: Int,
    val peakBefore: Float,
    val peakAfterEstimate: Float,
    val meanEnergy: Float,
    val hotspotCoord: Triple<Int, Int, Int>,
    val deployedAnchors: List<ContainmentAnchor>,
    val agentTrace: List<String>,
    val latencyMs: Double
)

/**
 * 3D Volumetric Advection-Diffusion-Reaction PDE Solver (16x16x16 = 4,096 spatial nodes)
 * with Multi-Scenario Presets, 3-Agent Spatial Workflow, Targeted Frontier Coordinate
 * Injection, and 6DoF XR Raycast Picking.
 */
class AgenticSpatialEngine(val gridSize: Int = 16) {

    private val totalNodes = gridSize * gridSize * gridSize
    private var field = FloatArray(totalNodes)
    private var scratch = FloatArray(totalNodes)
    private val anchors = mutableListOf<ContainmentAnchor>()

    var activeScenario: SpatialScenario = SpatialScenario.URBAN_MICROCLIMATE
        private set

    var lastRaycastWorldTarget: Vec3? = null
        private set

    var stepCount: Int = 0
        private set

    var diffusionRate: Float = 0.085f
    var naturalDecay: Float = 0.008f
    var windX: Float = 0.035f
    var windY: Float = 0.020f
    var windZ: Float = -0.015f

    init {
        resetDefaultScenario()
    }

    fun idx(x: Int, y: Int, z: Int): Int {
        val cx = x.coerceIn(0, gridSize - 1)
        val cy = y.coerceIn(0, gridSize - 1)
        val cz = z.coerceIn(0, gridSize - 1)
        return (cz * gridSize + cy) * gridSize + cx
    }

    fun gridToWorld(gx: Int, gy: Int, gz: Int): Vec3 {
        val half = (gridSize - 1) * 0.5f
        return Vec3((gx - half) / half, (gy - half) / half, (gz - half) / half)
    }

    @Synchronized
    fun resetDefaultScenario() {
        loadScenario(SpatialScenario.URBAN_MICROCLIMATE)
    }

    @Synchronized
    fun cycleScenario(): SpatialScenario {
        val vals = SpatialScenario.values()
        val next = vals[(activeScenario.ordinal + 1) % vals.size]
        loadScenario(next)
        return next
    }

    @Synchronized
    fun loadScenario(scenario: SpatialScenario) {
        activeScenario = scenario
        field.fill(0.02f)
        anchors.clear()
        stepCount = 0
        when (scenario) {
            SpatialScenario.URBAN_MICROCLIMATE -> {
                diffusionRate = 0.085f
                windX = 0.035f; windY = 0.020f; windZ = -0.015f
                injectAnomaly(5, 7, 8, intensity = 0.92f, sigma = 2.3f)
                injectAnomaly(11, 9, 6, intensity = 0.78f, sigma = 2.0f)
            }
            SpatialScenario.CHEMICAL_PLUME -> {
                diffusionRate = 0.072f
                windX = 0.055f; windY = 0.012f; windZ = 0.025f
                injectAnomaly(4, 6, 7, intensity = 1.18f, sigma = 2.4f)
                injectAnomaly(8, 10, 9, intensity = 0.88f, sigma = 1.9f)
            }
            SpatialScenario.THERMAL_REACTOR -> {
                diffusionRate = 0.095f
                windX = 0.010f; windY = 0.050f; windZ = 0.010f
                injectAnomaly(8, 5, 8, intensity = 1.25f, sigma = 2.5f)
                injectAnomaly(8, 11, 8, intensity = 0.84f, sigma = 2.0f)
            }
        }
    }

    @Synchronized
    fun injectAnomaly(cx: Int, cy: Int, cz: Int, intensity: Float = 0.95f, sigma: Float = 2.2f) {
        lastRaycastWorldTarget = gridToWorld(cx.coerceIn(0, gridSize - 1), cy.coerceIn(0, gridSize - 1), cz.coerceIn(0, gridSize - 1))
        val twoSigmaSq = 2.0f * sigma * sigma
        for (z in 0 until gridSize) {
            for (y in 0 until gridSize) {
                for (x in 0 until gridSize) {
                    val dx = (x - cx).toFloat()
                    val dy = (y - cy).toFloat()
                    val dz = (z - cz).toFloat()
                    val distSq = dx * dx + dy * dy + dz * dz
                    val delta = intensity * exp(-distSq / twoSigmaSq)
                    val i = idx(x, y, z)
                    field[i] = min(1.5f, field[i] + delta)
                }
            }
        }
    }

    @Synchronized
    fun deployExplicitEmitters(coords: List<Triple<Int, Int, Int>>, strength: Float = 0.25f): Int {
        var addedCount = 0
        for ((gx, gy, gz) in coords) {
            val cx = gx.coerceIn(1, gridSize - 2)
            val cy = gy.coerceIn(1, gridSize - 2)
            val cz = gz.coerceIn(1, gridSize - 2)
            val duplicate = anchors.any { it.gridX == cx && it.gridY == cy && it.gridZ == cz }
            if (!duplicate) {
                anchors.add(
                    ContainmentAnchor(
                        id = anchors.size + 1,
                        gridX = cx,
                        gridY = cy,
                        gridZ = cz,
                        strength = strength.coerceIn(0.10f, 0.40f),
                        radius = 2.65f
                    )
                )
                addedCount++
            }
        }
        while (anchors.size > 6) {
            anchors.removeAt(0)
        }
        if (addedCount > 0) {
            stepPhysics(iterations = 6)
        }
        return addedCount
    }

    @Synchronized
    fun stepPhysics(iterations: Int = 1) {
        repeat(iterations.coerceAtLeast(1)) {
            for (z in 0 until gridSize) {
                for (y in 0 until gridSize) {
                    for (x in 0 until gridSize) {
                        val c = field[idx(x, y, z)]
                        val xm = field[idx(x - 1, y, z)]
                        val xp = field[idx(x + 1, y, z)]
                        val ym = field[idx(x, y - 1, z)]
                        val yp = field[idx(x, y + 1, z)]
                        val zm = field[idx(x, y, z - 1)]
                        val zp = field[idx(x, y, z + 1)]

                        val laplacian = (xm + xp + ym + yp + zm + zp - 6.0f * c)
                        val advX = -windX * 0.5f * (xp - xm)
                        val advY = -windY * 0.5f * (yp - ym)
                        val advZ = -windZ * 0.5f * (zp - zm)

                        var sink = naturalDecay * c
                        for (anchor in anchors) {
                            val dx = (x - anchor.gridX).toFloat()
                            val dy = (y - anchor.gridY).toFloat()
                            val dz = (z - anchor.gridZ).toFloat()
                            val d2 = dx * dx + dy * dy + dz * dz
                            val r2 = anchor.radius * anchor.radius
                            if (d2 <= r2 * 2.2f) {
                                sink += anchor.strength * exp(-d2 / max(0.5f, r2)) * c
                            }
                        }

                        val nextVal = c + diffusionRate * laplacian + advX + advY + advZ - sink
                        scratch[idx(x, y, z)] = nextVal.coerceIn(0.0f, 1.5f)
                    }
                }
            }
            val tmp = field
            field = scratch
            scratch = tmp
            stepCount++
        }
    }

    @Synchronized
    fun runThreeAgentMitigation(maxNewAnchors: Int = 2): AgentOrchestrationReport {
        val t0 = System.nanoTime()
        val candidates = ArrayList<VoxelCandidate>(totalNodes)
        var peak = 0.0f
        var sum = 0.0f
        var bestCoord = Triple(gridSize / 2, gridSize / 2, gridSize / 2)

        for (z in 1 until gridSize - 1) {
            for (y in 1 until gridSize - 1) {
                for (x in 1 until gridSize - 1) {
                    val v = field[idx(x, y, z)]
                    sum += v
                    if (v > peak) {
                        peak = v
                        bestCoord = Triple(x, y, z)
                    }
                    if (v > 0.18f) {
                        val grad = abs(field[idx(x + 1, y, z)] - field[idx(x - 1, y, z)]) +
                            abs(field[idx(x, y + 1, z)] - field[idx(x, y - 1, z)]) +
                            abs(field[idx(x, y, z + 1)] - field[idx(x, y, z - 1)])
                        candidates.add(VoxelCandidate(x, y, z, v + 0.25f * grad))
                    }
                }
            }
        }
        candidates.sortByDescending { it.score }

        val added = mutableListOf<ContainmentAnchor>()
        for (cand in candidates) {
            if (added.size >= maxNewAnchors) break
            val tooClose = anchors.any {
                val dx = it.gridX - cand.x
                val dy = it.gridY - cand.y
                val dz = it.gridZ - cand.z
                (dx * dx + dy * dy + dz * dz) < 9
            } || added.any {
                val dx = it.gridX - cand.x
                val dy = it.gridY - cand.y
                val dz = it.gridZ - cand.z
                (dx * dx + dy * dy + dz * dz) < 9
            }

            if (!tooClose) {
                val downwindX = (cand.x + if (windX >= 0f) 1 else -1).coerceIn(1, gridSize - 2)
                added.add(
                    ContainmentAnchor(
                        id = anchors.size + added.size + 1,
                        gridX = downwindX,
                        gridY = cand.y,
                        gridZ = cand.z,
                        strength = 0.24f,
                        radius = 2.6f
                    )
                )
            }
        }

        anchors.addAll(added)
        while (anchors.size > 6) {
            anchors.removeAt(0)
        }
        lastRaycastWorldTarget = gridToWorld(bestCoord.first, bestCoord.second, bestCoord.third)
        stepPhysics(iterations = 6)

        val postPeak = currentPeak()
        val meanVal = sum / totalNodes.toFloat()
        val elapsedMs = (System.nanoTime() - t0) / 1_000_000.0

        val trace = listOf(
            "VoxelSensorAgent: scanned $totalNodes voxels | peak=${String.format(Locale.US, "%.3f", peak)} @ ${bestCoord.first},${bestCoord.second},${bestCoord.third}",
            "SpatialSolverAgent: solved PDE sensitivity | placed ${added.size} downwind containment domes",
            "ActuatorPlannerAgent: 6-step stabilization rollout -> peak=${String.format(Locale.US, "%.3f", postPeak)} (${String.format(Locale.US, "%.2f", elapsedMs)} ms)"
        )

        return AgentOrchestrationReport(
            stepIndex = stepCount,
            peakBefore = peak,
            peakAfterEstimate = postPeak,
            meanEnergy = meanVal,
            hotspotCoord = bestCoord,
            deployedAnchors = anchors.toList(),
            agentTrace = trace,
            latencyMs = elapsedMs
        )
    }

    @Synchronized
    fun raycastPickNode(rayOrigin: Vec3, rayDir: Vec3, hitRadius: Float = 0.14f): Triple<Int, Int, Int>? {
        val len = sqrt(rayDir.x * rayDir.x + rayDir.y * rayDir.y + rayDir.z * rayDir.z)
        if (len < 1e-6f) return null
        val dx = rayDir.x / len
        val dy = rayDir.y / len
        val dz = rayDir.z / len

        var closestT = Float.MAX_VALUE
        var bestHit: Triple<Int, Int, Int>? = null

        for (z in 0 until gridSize) {
            for (y in 0 until gridSize) {
                for (x in 0 until gridSize) {
                    val center = gridToWorld(x, y, z)
                    val ox = rayOrigin.x - center.x
                    val oy = rayOrigin.y - center.y
                    val oz = rayOrigin.z - center.z
                    val b = ox * dx + oy * dy + oz * dz
                    val c = ox * ox + oy * oy + oz * oz - hitRadius * hitRadius
                    val disc = b * b - c
                    if (disc >= 0.0f) {
                        val t = -b - sqrt(disc)
                        if (t > 0.0f && t < closestT) {
                            closestT = t
                            bestHit = Triple(x, y, z)
                        }
                    }
                }
            }
        }
        if (bestHit != null) {
            lastRaycastWorldTarget = gridToWorld(bestHit.first, bestHit.second, bestHit.third)
        }
        return bestHit
    }

    @Synchronized
    fun currentPeak(): Float {
        var m = 0.0f
        for (v in field) {
            if (v > m) m = v
        }
        return m
    }

    @Synchronized
    fun currentMean(): Float {
        var s = 0.0f
        for (v in field) s += v
        return s / totalNodes.toFloat()
    }

    @Synchronized
    fun topHotspot(): Triple<Int, Int, Int> {
        var best = Triple(gridSize / 2, gridSize / 2, gridSize / 2)
        var m = -1f
        for (z in 0 until gridSize) {
            for (y in 0 until gridSize) {
                for (x in 0 until gridSize) {
                    val v = field[idx(x, y, z)]
                    if (v > m) {
                        m = v
                        best = Triple(x, y, z)
                    }
                }
            }
        }
        return best
    }

    @Synchronized
    fun snapshotFieldCopy(): FloatArray = field.copyOf()

    @Synchronized
    fun activeAnchorsCopy(): List<ContainmentAnchor> = anchors.toList()

    @Synchronized
    fun exportTelemetryJson(runtimeMode: String): String {
        val hs = topHotspot()
        val root = JSONObject()
        root.put("project", "AETHER-XR")
        root.put("package", "com.niqhter.aetherxr")
        root.put("version", "1.1.0")
        root.put("runtime_mode", runtimeMode)
        root.put("scenario", activeScenario.name)
        root.put("grid_size", gridSize)
        root.put("step", stepCount)
        root.put("peak_intensity", currentPeak().toDouble())
        root.put("mean_energy", currentMean().toDouble())
        root.put("hotspot", JSONObject().put("x", hs.first).put("y", hs.second).put("z", hs.third))
        root.put("wind_vector", JSONObject().put("vx", windX.toDouble()).put("vy", windY.toDouble()).put("vz", windZ.toDouble()))
        val arr = JSONArray()
        for (a in anchors) {
            val obj = JSONObject()
            obj.put("id", a.id)
            obj.put("x", a.gridX)
            obj.put("y", a.gridY)
            obj.put("z", a.gridZ)
            obj.put("strength", a.strength.toDouble())
            arr.put(obj)
        }
        root.put("active_anchors", arr)
        return root.toString()
    }
}
