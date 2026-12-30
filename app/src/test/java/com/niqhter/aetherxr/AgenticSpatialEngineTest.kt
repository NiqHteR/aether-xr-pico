package com.niqhter.aetherxr

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.util.Locale

class AgenticSpatialEngineTest {

    private fun withSingleShotHttpServer(
        statusCode: Int,
        statusText: String,
        responseBody: String,
        block: (Int) -> Unit
    ) {
        ServerSocket(0, 5, InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = 6000
            val port = server.localPort
            val worker = Thread {
                try {
                    server.accept().use { client ->
                        client.soTimeout = 6000
                        val input = client.getInputStream()
                        val headerBuf = StringBuilder()
                        var state = 0
                        while (state < 4 && headerBuf.length < 16384) {
                            val b = input.read()
                            if (b == -1) break
                            val ch = b.toChar()
                            headerBuf.append(ch)
                            state = when {
                                state == 0 && ch == '\r' -> 1
                                state == 1 && ch == '\n' -> 2
                                state == 2 && ch == '\r' -> 3
                                state == 3 && ch == '\n' -> 4
                                ch == '\r' -> 1
                                else -> 0
                            }
                        }
                        var contentLen = 0
                        for (h in headerBuf.toString().split("\r\n")) {
                            if (h.lowercase(Locale.US).startsWith("content-length:")) {
                                contentLen = h.substringAfter(":").trim().toIntOrNull() ?: 0
                            }
                        }
                        var remaining = contentLen
                        val skipBuf = ByteArray(1024)
                        while (remaining > 0) {
                            val n = input.read(skipBuf, 0, minOf(skipBuf.size, remaining))
                            if (n <= 0) break
                            remaining -= n
                        }
                        val bodyBytes = responseBody.toByteArray(Charsets.UTF_8)
                        val respHeader = listOf(
                            "HTTP/1.1 $statusCode $statusText",
                            "Content-Type: application/json; charset=utf-8",
                            "Content-Length: ${bodyBytes.size}",
                            "Connection: close",
                            "",
                            ""
                        ).joinToString("\r\n")
                        val out = client.getOutputStream()
                        out.write(respHeader.toByteArray(Charsets.UTF_8))
                        out.write(bodyBytes)
                        out.flush()
                    }
                } catch (_: Throwable) {
                }
            }
            worker.isDaemon = true
            worker.start()
            block(port)
            worker.join(4000)
        }
    }

    @Test
    fun volumetricLatticeInitializesAndConservesBounds() {
        val engine = AgenticSpatialEngine(gridSize = 16)
        val initialPeak = engine.currentPeak()
        assertTrue("Initial anomaly peak must exceed 0.5", initialPeak > 0.5f)
        engine.stepPhysics(iterations = 10)
        val postStepPeak = engine.currentPeak()
        assertTrue("Field remains bounded <= 1.5", postStepPeak in 0.05f..1.5f)
        assertEquals(10, engine.stepCount)
    }

    @Test
    fun threeAgentMitigationSignificantlyReducesAnomalyPeak() {
        val engine = AgenticSpatialEngine(gridSize = 16)
        engine.injectAnomaly(8, 8, 8, intensity = 1.2f, sigma = 2.2f)
        val before = engine.currentPeak()
        val report = engine.runThreeAgentMitigation(maxNewAnchors = 3)
        engine.stepPhysics(iterations = 14)
        val after = engine.currentPeak()
        assertTrue("Anchors must be deployed", report.deployedAnchors.isNotEmpty())
        assertTrue("Mitigated peak ($after) < 72% of ($before)", after < before * 0.72f)
    }

    @Test
    fun sixDofRaycastAccuratelyPicksTargetVoxel() {
        val engine = AgenticSpatialEngine(gridSize = 16)
        val targetWorld = engine.gridToWorld(8, 8, 15)
        val hit = engine.raycastPickNode(Vec3(targetWorld.x, targetWorld.y, 2.5f), Vec3(0f, 0f, -1f), 0.16f)
        assertNotNull(hit)
        assertEquals(Triple(8, 8, 15), hit)
    }

    @Test
    fun telemetryJsonAndOfflineFrontierSurrogateAreValid() {
        val engine = AgenticSpatialEngine(gridSize = 16)
        engine.runThreeAgentMitigation(maxNewAnchors = 2)
        val jsonStr = engine.exportTelemetryJson("PICO_OS6_NATIVE_SPATIAL")
        val parsed = JSONObject(jsonStr)
        assertEquals("AETHER-XR", parsed.getString("project"))
        assertEquals("1.1.0", parsed.getString("version"))

        val directive = FrontierModelClient.synthesizeDirective(apiKey = null, telemetryJson = jsonStr)
        assertTrue(directive.provider.contains("SURROGATE"))
        assertTrue(directive.explicitEmitters.isNotEmpty())
    }

    @Test
    fun turkishLocaleDoesNotCorruptTelemetryJsonOrFormatting() {
        val prev = Locale.getDefault()
        try {
            Locale.setDefault(Locale("tr", "TR"))
            val engine = AgenticSpatialEngine(gridSize = 16)
            val rep = engine.runThreeAgentMitigation(maxNewAnchors = 2)
            assertTrue(rep.agentTrace.first().contains("."))
            val parsed = JSONObject(engine.exportTelemetryJson("PICO_OS6_NATIVE_SPATIAL"))
            assertTrue(parsed.getDouble("peak_intensity") > 0.0)
        } finally {
            Locale.setDefault(prev)
        }
    }

    @Test
    fun multiWavePerturbationRemainsNumericallyStable() {
        val engine = AgenticSpatialEngine(gridSize = 16)
        repeat(4) { wave ->
            engine.injectAnomaly(3 + wave * 3, 4 + wave * 2, 5 + wave * 2, intensity = 1.1f, sigma = 2.0f)
            engine.runThreeAgentMitigation(maxNewAnchors = 2)
        }
        val snap = engine.snapshotFieldCopy()
        assertTrue(snap.all { it.isFinite() && it in 0.0f..1.5f })
        assertTrue(engine.activeAnchorsCopy().size <= 6)
    }

    @Test
    fun scenarioCyclingUpdatesPhysicsRegimeAndResetsLattice() {
        val engine = AgenticSpatialEngine(gridSize = 16)
        assertEquals(SpatialScenario.URBAN_MICROCLIMATE, engine.activeScenario)
        val s2 = engine.cycleScenario()
        assertEquals(SpatialScenario.CHEMICAL_PLUME, s2)
        val s3 = engine.cycleScenario()
        assertEquals(SpatialScenario.THERMAL_REACTOR, s3)
        assertTrue(engine.currentPeak() > 0.75f)
    }

    @Test
    fun explicitFrontierEmitterDeploymentPlacesDeduplicatedDomes() {
        val engine = AgenticSpatialEngine(gridSize = 16)
        val placed = engine.deployExplicitEmitters(
            listOf(Triple(6, 7, 8), Triple(6, 7, 8), Triple(10, 9, 7))
        )
        assertEquals(2, placed)
        assertEquals(2, engine.activeAnchorsCopy().size)
    }

    @Test
    fun frontierClientParsesLiveHttpLoopbackMarkdownJsonAndCoordinates() {
        val emittersArr = JSONArray()
            .put(JSONObject().put("x", 9).put("y", 8).put("z", 9))
            .put(JSONObject().put("x", 5).put("y", 7).put("z", 8))
        val directiveJson = JSONObject()
            .put("summary", "Triad containment domes locked onto plume core.")
            .put("diffusivity", 0.064)
            .put("anchors", 3)
            .put("risk_level", "HIGH")
            .put("recommended_emitters", emittersArr)
        val inner = listOf("```json", directiveJson.toString(), "```").joinToString("\n")
        val payloadStr = JSONObject()
            .put("choices", JSONArray().put(
                JSONObject().put("message", JSONObject().put("content", inner))
            )).toString()

        withSingleShotHttpServer(200, "OK", payloadStr) { port ->
            val engine = AgenticSpatialEngine(gridSize = 16)
            val dir = FrontierModelClient.synthesizeDirective(
                apiKey = "sk-junit-loopback-key",
                modelName = "gpt-4.1-mini",
                endpointUrl = "http://127.0.0.1:$port/v1/chat/completions",
                telemetryJson = engine.exportTelemetryJson("PICO_OS6_NATIVE_SPATIAL")
            )
            assertEquals("FRONTIER_LIVE:gpt-4.1-mini", dir.provider)
            assertEquals(3, dir.targetAnchorCount)
            assertEquals("HIGH", dir.riskLevel)
            assertEquals(2, dir.explicitEmitters.size)
            assertEquals(0.064f, dir.recommendedDiffusivity, 1e-4f)
        }
    }

    @Test
    fun frontierClientGracefullyFallsBackOnHttp429RateLimit() {
        val errBody = JSONObject().put("error", "rate_limit_exceeded").toString()
        withSingleShotHttpServer(429, "Too Many Requests", errBody) { port ->
            val engine = AgenticSpatialEngine(gridSize = 16)
            val dir = FrontierModelClient.synthesizeDirective(
                apiKey = "sk-junit-ratelimit",
                endpointUrl = "http://127.0.0.1:$port/v1/chat/completions",
                telemetryJson = engine.exportTelemetryJson("PICO_OS6_NATIVE_SPATIAL")
            )
            assertEquals("SURROGATE_FALLBACK_HTTP_429", dir.provider)
            assertTrue(dir.targetAnchorCount in 1..3)
        }
    }
}
