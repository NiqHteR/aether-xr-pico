package com.niqhter.aetherxr

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

data class FrontierSpatialDirective(
    val provider: String,
    val summary: String,
    val recommendedDiffusivity: Float,
    val targetAnchorCount: Int,
    val riskLevel: String = "MODERATE",
    val explicitEmitters: List<Triple<Int, Int, Int>> = emptyList()
)

/**
 * Frontier Model Spatial Reasoning Client (OpenAI / PICO Credits Gateway / OpenRouter)
 * with target-aware 3D emitter coordinate extraction and instant Zero-Key Physics Surrogate.
 */
object FrontierModelClient {

    fun synthesizeDirective(
        apiKey: String?,
        modelName: String = "gpt-4.1-mini",
        endpointUrl: String = "https://api.openai.com/v1/chat/completions",
        telemetryJson: String
    ): FrontierSpatialDirective {
        if (apiKey.isNullOrBlank()) {
            return localPhysicsSurrogate(telemetryJson, "LOCAL_PHYSICS_SURROGATE_ZERO_KEY")
        }

        return try {
            val url = URL(endpointUrl)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 6000
                readTimeout = 9000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Authorization", "Bearer $apiKey")
            }

            val sysPrompt = "You are AETHER-XR Spatial AI Copilot on PICO OS 6. " +
                "Return strict JSON with keys: summary (max 140 chars), diffusivity (0.04..0.12), " +
                "anchors (1..3), risk_level (LOW|MODERATE|HIGH), recommended_emitters (array of {x,y,z})."

            val messages = JSONArray()
                .put(JSONObject().put("role", "system").put("content", sysPrompt))
                .put(JSONObject().put("role", "user").put("content", telemetryJson))

            val payload = JSONObject()
                .put("model", modelName)
                .put("temperature", 0.2)
                .put("messages", messages)

            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(payload.toString())
            }

            val code = conn.responseCode
            if (code !in 200..299) {
                return localPhysicsSurrogate(telemetryJson, "SURROGATE_FALLBACK_HTTP_$code")
            }

            val body = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use {
                it.readText()
            }
            val content = JSONObject(body)
                .getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .getString("content")
                .trim()

            val cleaned = content
                .removePrefix("```json")
                .removePrefix("```JSON")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
            val parsed = JSONObject(cleaned)

            val emitters = mutableListOf<Triple<Int, Int, Int>>()
            val emArr = parsed.optJSONArray("recommended_emitters")
            if (emArr != null) {
                for (i in 0 until minOf(3, emArr.length())) {
                    val item = emArr.optJSONObject(i) ?: continue
                    if (item.has("x") && item.has("y") && item.has("z")) {
                        emitters.add(
                            Triple(
                                item.optInt("x", 8).coerceIn(1, 14),
                                item.optInt("y", 8).coerceIn(1, 14),
                                item.optInt("z", 8).coerceIn(1, 14)
                            )
                        )
                    }
                }
            }

            FrontierSpatialDirective(
                provider = "FRONTIER_LIVE:$modelName",
                summary = parsed.optString("summary", "Deploy downwind spatial containment domes."),
                recommendedDiffusivity = parsed.optDouble("diffusivity", 0.072).toFloat().coerceIn(0.04f, 0.12f),
                targetAnchorCount = parsed.optInt("anchors", maxOf(1, emitters.size)).coerceIn(1, 3),
                riskLevel = parsed.optString("risk_level", "HIGH"),
                explicitEmitters = emitters
            )
        } catch (_: Throwable) {
            localPhysicsSurrogate(telemetryJson, "SURROGATE_OFFLINE_SAFE")
        }
    }

    private fun localPhysicsSurrogate(telemetryJson: String, tag: String): FrontierSpatialDirective {
        val obj = try {
            JSONObject(telemetryJson)
        } catch (_: Throwable) {
            JSONObject()
        }
        val peak = obj.optDouble("peak_intensity", 0.65).toFloat()
        val hs = obj.optJSONObject("hotspot")
        val hx = (hs?.optInt("x", 8) ?: 8).coerceIn(1, 13)
        val hy = (hs?.optInt("y", 8) ?: 8).coerceIn(1, 14)
        val hz = (hs?.optInt("z", 8) ?: 8).coerceIn(1, 14)

        val anchorsNeeded = when {
            peak > 0.85f -> 3
            peak > 0.45f -> 2
            else -> 1
        }
        val tunedDiff = if (peak > 0.75f) 0.068f else 0.082f
        val risk = when {
            peak > 0.85f -> "HIGH"
            peak > 0.45f -> "MODERATE"
            else -> "LOW"
        }
        val coords = listOf(Triple((hx + 1).coerceIn(1, 14), hy, hz))
        return FrontierSpatialDirective(
            provider = tag,
            summary = "Pareto PDE [$risk]: deploy $anchorsNeeded downwind domes @ (${hx + 1},$hy,$hz) & diff=${String.format(Locale.US, "%.3f", tunedDiff)}.",
            recommendedDiffusivity = tunedDiff,
            targetAnchorCount = anchorsNeeded,
            riskLevel = risk,
            explicitEmitters = coords
        )
    }
}
