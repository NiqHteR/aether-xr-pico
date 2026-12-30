package com.niqhter.aetherxr

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.random.Random

class MainActivity : Activity() {

    private lateinit var glView: GLSurfaceView
    private lateinit var renderer: SpatialVolumetricRenderer
    private val engine = AgenticSpatialEngine(gridSize = 16)
    private val uiHandler = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()

    private lateinit var statusHeader: TextView
    private lateinit var agentLogView: TextView
    private lateinit var runtimeProfile: SpatialRuntimeProfile

    private var frontierApiKey: String? = null
    private var frontierModel: String = "gpt-4.1-mini"
    private var frontierEndpoint: String = "https://api.openai.com/v1/chat/completions"
    private var lastTouchX: Float = 0f
    private var lastTouchY: Float = 0f
    private var autoDemoActive: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runtimeProfile = PicoSpatialBridge.detect(this)
        parseIntentParameters(intent)

        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#060A17"))
        }

        glView = GLSurfaceView(this).apply {
            setEGLContextClientVersion(3)
                    setEGLConfigChooser(8, 8, 8, 8, 16, 0)
            renderer = SpatialVolumetricRenderer(engine) { fps, peak, mean, step ->
                uiHandler.post {
                    if (::statusHeader.isInitialized) {
                        statusHeader.text =
                            "AETHER-XR v1.1 | ${engine.activeScenario.label} | ${fps} FPS | " +
                            "Step #$step | Peak=${String.format(Locale.US, "%.3f", peak)} | " +
                            "Mean=${String.format(Locale.US, "%.3f", mean)} | Domes=${engine.activeAnchorsCopy().size}"
                    }
                }
            }
            setRenderer(renderer)
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
            setOnTouchListener { _, ev -> handleViewportTouch(ev) }
        }
        root.addView(
            glView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        statusHeader = TextView(this).apply {
            text = "AETHER-XR v1.1 | PICO OS 6 Volumetric Lattice & 3D Containment Domes..."
            setTextColor(Color.parseColor("#E2F3FF"))
            textSize = 13.0f
            typeface = Typeface.MONOSPACE
            setPadding(26, 14, 26, 14)
            background = glassPanelDrawable("#CC0B152B", "#3300E5FF")
        }
        root.addView(
            statusHeader,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP
            ).apply { setMargins(22, 18, 22, 0) }
        )

        agentLogView = TextView(this).apply {
            text = buildInitialBanner()
            setTextColor(Color.parseColor("#C7E0F4"))
            textSize = 11.2f
            typeface = Typeface.MONOSPACE
            setPadding(20, 16, 20, 16)
            background = glassPanelDrawable("#BF091224", "#447C4DFF")
        }
        root.addView(
            agentLogView,
            FrameLayout.LayoutParams(
                530,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.END or Gravity.CENTER_VERTICAL
            ).apply { setMargins(16, 84, 22, 92) }
        )

        val dock = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(16, 10, 16, 10)
            background = glassPanelDrawable("#CC0B152B", "#3300E5FF")
        }

        dock.addView(makeSpatialButton("INJECT PLUME", "#FF5252") {
            val gx = Random.nextInt(3, 13)
            val gy = Random.nextInt(3, 13)
            val gz = Random.nextInt(3, 13)
            engine.injectAnomaly(gx, gy, gz, intensity = 0.98f, sigma = 2.25f)
            appendTrace("6DoF Spatial Pinch -> Plume injected @ ($gx,$gy,$gz)")
        })

        dock.addView(makeSpatialButton("3-AGENT MITIGATE", "#00E676") {
            val rep = engine.runThreeAgentMitigation(maxNewAnchors = 2)
            appendTrace(rep.agentTrace.joinToString("\n"))
        })

        dock.addView(makeSpatialButton("FRONTIER AI PLAN", "#7C4DFF") {
            triggerFrontierReasoning()
        })

        dock.addView(makeSpatialButton("SCENARIO", "#29B6F6") {
            val sc = engine.cycleScenario()
            appendTrace("Switched Spatial Scenario -> ${sc.label}")
        })

        dock.addView(makeSpatialButton("AUTO-DEMO", "#00E5FF") {
            startAutoDemoChoreography()
        })

        dock.addView(makeSpatialButton("RESET", "#FFB300") {
            engine.resetDefaultScenario()
            appendTrace("Lattice reset to baseline.")
        })

        root.addView(
            dock,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            ).apply { setMargins(20, 0, 20, 20) }
        )

        setContentView(root)

        if (autoDemoActive) {
            startAutoDemoChoreography()
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        parseIntentParameters(intent)
        if (autoDemoActive) {
            startAutoDemoChoreography()
        }
    }

    private fun parseIntentParameters(src: Intent?) {
        if (src == null) return
        frontierApiKey = src.getStringExtra("frontier_api_key") ?: System.getenv("OPENAI_API_KEY")
        src.getStringExtra("frontier_model")?.let { frontierModel = it }
        src.getStringExtra("frontier_endpoint")?.let { frontierEndpoint = it }
        if (src.getBooleanExtra("auto_demo", false) ||
            src.data?.getQueryParameter("autodemo") == "1"
        ) {
            autoDemoActive = true
        }
    }

    private fun handleViewportTouch(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastTouchX = ev.x
                lastTouchY = ev.y
                renderer.autoRotate = false
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = ev.x - lastTouchX
                val dy = ev.y - lastTouchY
                renderer.yawDeg = (renderer.yawDeg + dx * 0.35f) % 360f
                renderer.pitchDeg = (renderer.pitchDeg + dy * 0.25f).coerceIn(-70f, 70f)
                lastTouchX = ev.x
                lastTouchY = ev.y
            }
            MotionEvent.ACTION_UP -> {
                renderer.autoRotate = true
            }
        }
        return true
    }

    private fun triggerFrontierReasoning() {
        appendTrace("Frontier AI Copilot -> Querying spatial PDE planner...")
        val snapJson = engine.exportTelemetryJson(runtimeProfile.runtimeMode)
        worker.execute {
            val directive = FrontierModelClient.synthesizeDirective(
                apiKey = frontierApiKey,
                modelName = frontierModel,
                endpointUrl = frontierEndpoint,
                telemetryJson = snapJson
            )
            engine.diffusionRate = directive.recommendedDiffusivity
            if (directive.explicitEmitters.isNotEmpty()) {
                engine.deployExplicitEmitters(directive.explicitEmitters)
            }
            val rep = engine.runThreeAgentMitigation(maxNewAnchors = directive.targetAnchorCount)
            uiHandler.post {
                appendTrace(
                    "[${directive.provider}] ${directive.summary}\n" +
                        rep.agentTrace.last()
                )
            }
        }
    }

    private fun startAutoDemoChoreography() {
    appendTrace("AUTO-DEMO (Zero-Slide 52s Live Spatial Sequence) -> ACTIVE")
    renderer.autoRotate = true
    val timeline = listOf<Pair<Long, () -> Unit>>(
        1500L to {
            engine.loadScenario(SpatialScenario.URBAN_MICROCLIMATE)
            engine.injectAnomaly(10, 8, 9, intensity = 1.08f, sigma = 2.35f)
            appendTrace("[00:02] Act 1: URBAN MICRO-CLIMATE | 6DoF Raycast plume @ (10,8,9)")
        },
        5200L to {
            renderer.pitchDeg = 24f
            val rep = engine.runThreeAgentMitigation(maxNewAnchors = 2)
            appendTrace("[00:05] " + rep.agentTrace.joinToString("\n"))
        },
        9500L to {
            renderer.zoomDist = 2.74f
            triggerFrontierReasoning()
        },
        15000L to {
            engine.loadScenario(SpatialScenario.CHEMICAL_PLUME)
            engine.injectAnomaly(5, 9, 10, intensity = 1.18f, sigma = 2.4f)
            renderer.pitchDeg = -14f
            appendTrace("[00:15] Act 2: HAZMAT PLUME | High-gradient anomaly @ (5,9,10)")
        },
        20000L to {
            renderer.zoomDist = 2.95f
            val rep = engine.runThreeAgentMitigation(maxNewAnchors = 3)
            appendTrace("[00:20] 3-Agent Triad Domes deployed -> Peak=${String.format(Locale.US, "%.3f", rep.peakAfterEstimate)}")
        },
        26000L to {
            renderer.pitchDeg = 28f
            triggerFrontierReasoning()
        },
        32000L to {
            engine.loadScenario(SpatialScenario.THERMAL_REACTOR)
            engine.injectAnomaly(8, 7, 8, intensity = 1.24f, sigma = 2.45f)
            renderer.zoomDist = 2.68f
            appendTrace("[00:32] Act 3: THERMAL CORE | Volumetric core surge @ (8,7,8)")
        },
        37500L to {
            val rep = engine.runThreeAgentMitigation(maxNewAnchors = 3)
            appendTrace("[00:38] " + rep.agentTrace.joinToString("\n"))
        },
        43500L to {
            renderer.pitchDeg = 16f
            renderer.zoomDist = 3.05f
            triggerFrontierReasoning()
        },
        49000L to {
            val rep = engine.runThreeAgentMitigation(maxNewAnchors = 3)
            appendTrace("[00:49] Spatial PDE Stabilized -> Peak=${String.format(Locale.US, "%.3f", rep.peakAfterEstimate)} (60 FPS)")
        }
    )
    for ((delayMs, action) in timeline) {
        uiHandler.postDelayed(action, delayMs)
    }
}

    private fun buildInitialBanner(): String {
        return listOf(
            "== AETHER-XR v1.1 SPATIAL AI CONSOLE ==",
            "Runtime  : ${runtimeProfile.runtimeMode}",
            "Device   : ${runtimeProfile.deviceDescriptor} (API ${runtimeProfile.apiLevel})",
            "Scenario : ${engine.activeScenario.label} (4,096 3D nodes)",
            "Agents   : VoxelSensor -> SpatialSolver -> ActuatorPlanner",
            "Bridge   : Frontier AI + MCP Spatial Protocol Ready"
        ).joinToString("\n")
    }

    private fun appendTrace(msg: String) {
        val existing = agentLogView.text.toString().lines().takeLast(9)
        agentLogView.text = (existing + msg.lines()).takeLast(12).joinToString("\n")
    }

    private fun makeSpatialButton(title: String, accentHex: String, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = title
            isAllCaps = false
            textSize = 11.0f
            setTextColor(Color.WHITE)
            setPadding(20, 9, 20, 9)
            background = glassPanelDrawable("#CC122240", accentHex)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(6, 0, 6, 0) }
            setOnClickListener { onClick() }
        }
    }

    private fun glassPanelDrawable(fillHex: String, strokeHex: String): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 18f
            setColor(Color.parseColor(fillHex))
            setStroke(2, Color.parseColor(strokeHex))
        }
    }

    override fun onResume() {
        super.onResume()
        glView.onResume()
    }

    override fun onPause() {
        glView.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        worker.shutdownNow()
        super.onDestroy()
    }
}
