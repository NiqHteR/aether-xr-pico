package com.niqhter.aetherxr

import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * OpenGL ES 3.0 Volumetric Spatial Lattice, 3D Wireframe Containment Domes,
 * Wind Vector Field & 6DoF Raycast Beam Renderer (v1.1.0).
 */
class SpatialVolumetricRenderer(
    private val engine: AgenticSpatialEngine,
    private val onTelemetryTick: (fps: Int, peak: Float, mean: Float, step: Int) -> Unit
) : GLSurfaceView.Renderer {

    @Volatile var yawDeg: Float = 28.0f
    @Volatile var pitchDeg: Float = 18.0f
    @Volatile var zoomDist: Float = 3.10f
    @Volatile var autoRotate: Boolean = true

    private var programId: Int = 0
    private var uMvpLoc: Int = -1
    private var uPointScaleLoc: Int = -1

    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)

    private val maxVertices = 7000
    private val vertexStrideBytes = 7 * 4
    private val vertexData = FloatArray(maxVertices * 7)
    private val vertexBuffer: FloatBuffer = ByteBuffer
        .allocateDirect(vertexData.size * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()

    private val dynamicLineData = FloatArray(2400 * 7)
    private val dynamicLineBuffer: FloatBuffer = ByteBuffer
        .allocateDirect(dynamicLineData.size * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()

    private val boxLineBuffer: FloatBuffer
    private val boxVertexCount: Int

    private var frameCounter = 0
    private var lastFpsTimestamp = System.nanoTime()
    private var currentFps = 60

    init {
        val lines = buildBoundingCubeLines()
        boxVertexCount = lines.size / 7
        boxLineBuffer = ByteBuffer
            .allocateDirect(lines.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply {
                put(lines)
                position(0)
            }
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glClearColor(0.024f, 0.038f, 0.088f, 1.0f)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)

        programId = compileProgram(VERTEX_SHADER_300_ES, FRAGMENT_SHADER_300_ES)
        uMvpLoc = GLES30.glGetUniformLocation(programId, "uMVP")
        uPointScaleLoc = GLES30.glGetUniformLocation(programId, "uPointScale")
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES30.glViewport(0, 0, width.coerceAtLeast(1), height.coerceAtLeast(1))
        val aspect = width.toFloat() / height.coerceAtLeast(1).toFloat()
        Matrix.perspectiveM(projMatrix, 0, 48.0f, aspect, 0.1f, 25.0f)
    }

    override fun onDrawFrame(gl: GL10?) {
        engine.stepPhysics(iterations = 1)
        if (autoRotate) {
            yawDeg = (yawDeg + 0.36f) % 360.0f
        }

        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)
        GLES30.glUseProgram(programId)

        val yawRad = Math.toRadians(yawDeg.toDouble())
        val pitchRad = Math.toRadians(pitchDeg.coerceIn(-75f, 75f).toDouble())
        val eyeX = (zoomDist * cos(pitchRad) * sin(yawRad)).toFloat()
        val eyeY = (zoomDist * sin(pitchRad)).toFloat()
        val eyeZ = (zoomDist * cos(pitchRad) * cos(yawRad)).toFloat()

        Matrix.setLookAtM(viewMatrix, 0, eyeX, eyeY, eyeZ, 0f, 0f, 0f, 0f, 1f, 0f)
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)

        GLES30.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
        GLES30.glUniform1f(uPointScaleLoc, 1.0f)

        // 1. Spatial lattice bounding cube + floor grid
        drawBuffer(boxLineBuffer, boxVertexCount, GLES30.GL_LINES)

        // 2. Dynamic 3D containment wireframe domes + 6DoF raycast laser + wind vector
        val anchors = engine.activeAnchorsCopy()
        val g = engine.gridSize
        val dynCount = packDynamicSpatialLines(anchors, g)
        if (dynCount > 0) {
            dynamicLineBuffer.position(0)
            dynamicLineBuffer.put(dynamicLineData, 0, dynCount * 7)
            dynamicLineBuffer.position(0)
            drawBuffer(dynamicLineBuffer, dynCount, GLES30.GL_LINES)
        }

        // 3. Volumetric PDE voxel cloud + emitter cores
        val snap = engine.snapshotFieldCopy()
        val half = (g - 1) * 0.5f
        var vCount = 0

        for (z in 0 until g) {
            for (y in 0 until g) {
                for (x in 0 until g) {
                    val intensity = snap[(z * g + y) * g + x]
                    if (intensity < 0.055f && (x + y + z) % 4 != 0) continue
                    if (vCount >= maxVertices - 64) break

                    val wx = (x - half) / half
                    val wy = (y - half) / half
                    val wz = (z - half) / half

                    val norm = intensity.coerceIn(0f, 1.2f) / 1.2f
                    val r = (0.10f + 1.15f * norm).coerceIn(0f, 1f)
                    val gr = (0.45f + 0.55f * (1f - abs(norm - 0.45f) * 1.8f)).coerceIn(0.1f, 1f)
                    val b = (1.0f - 0.78f * norm).coerceIn(0.15f, 1f)
                    val ptSize = 4.5f + 15.5f * norm

                    val base = vCount * 7
                    vertexData[base] = wx
                    vertexData[base + 1] = wy
                    vertexData[base + 2] = wz
                    vertexData[base + 3] = r
                    vertexData[base + 4] = gr
                    vertexData[base + 5] = b
                    vertexData[base + 6] = ptSize
                    vCount++
                }
            }
        }

        for (anchor in anchors) {
            if (vCount >= maxVertices - 1) break
            val pos = anchor.toNormalizedVec3(g)
            val base = vCount * 7
            vertexData[base] = pos.x
            vertexData[base + 1] = pos.y
            vertexData[base + 2] = pos.z
            vertexData[base + 3] = 0.0f
            vertexData[base + 4] = 1.0f
            vertexData[base + 5] = 0.58f
            vertexData[base + 6] = 24.0f
            vCount++
        }

        vertexBuffer.position(0)
        vertexBuffer.put(vertexData, 0, vCount * 7)
        vertexBuffer.position(0)
        drawBuffer(vertexBuffer, vCount, GLES30.GL_POINTS)

        frameCounter++
        val now = System.nanoTime()
        if (now - lastFpsTimestamp >= 500_000_000L) {
            currentFps = ((frameCounter * 1_000_000_000L) / (now - lastFpsTimestamp)).toInt().coerceAtLeast(1)
            frameCounter = 0
            lastFpsTimestamp = now
            onTelemetryTick(currentFps, engine.currentPeak(), engine.currentMean(), engine.stepCount)
        }
    }

    private fun packDynamicSpatialLines(anchors: List<ContainmentAnchor>, gridSize: Int): Int {
        var vIdx = 0
        val maxLineVerts = dynamicLineData.size / 7
        val segs = 16
        val domeRadius = 0.28f

        fun pushVertex(x: Float, y: Float, z: Float, r: Float, g: Float, b: Float) {
            if (vIdx >= maxLineVerts) return
            val base = vIdx * 7
            dynamicLineData[base] = x
            dynamicLineData[base + 1] = y
            dynamicLineData[base + 2] = z
            dynamicLineData[base + 3] = r
            dynamicLineData[base + 4] = g
            dynamicLineData[base + 5] = b
            dynamicLineData[base + 6] = 2.0f
            vIdx++
        }

        // 3-orthogonal-ring 3D containment dome around each active emitter
        for (anchor in anchors) {
            val c = anchor.toNormalizedVec3(gridSize)
            for (s in 0 until segs) {
                val a0 = (2.0 * Math.PI * s) / segs
                val a1 = (2.0 * Math.PI * (s + 1)) / segs
                val c0 = (cos(a0) * domeRadius).toFloat()
                val s0 = (sin(a0) * domeRadius).toFloat()
                val c1 = (cos(a1) * domeRadius).toFloat()
                val s1 = (sin(a1) * domeRadius).toFloat()

                // XY ring
                pushVertex(c.x + c0, c.y + s0, c.z, 0.0f, 0.95f, 0.58f)
                pushVertex(c.x + c1, c.y + s1, c.z, 0.0f, 0.95f, 0.58f)
                // XZ ring
                pushVertex(c.x + c0, c.y, c.z + s0, 0.0f, 0.85f, 0.75f)
                pushVertex(c.x + c1, c.y, c.z + s1, 0.0f, 0.85f, 0.75f)
            }
        }

        // 6DoF XR Raycast Beam from lower-right controller origin to active target voxel
        engine.lastRaycastWorldTarget?.let { tgt ->
            pushVertex(1.15f, -0.85f, 1.35f, 0.48f, 0.30f, 1.0f)
            pushVertex(tgt.x, tgt.y, tgt.z, 0.0f, 0.92f, 1.0f)
        }

        // Wind advection vector indicator at top plane of lattice
        val wx = engine.windX * 9.0f
        val wy = engine.windY * 9.0f
        val wz = engine.windZ * 9.0f
        pushVertex(-0.85f, 0.92f, -0.85f, 1.0f, 0.75f, 0.15f)
        pushVertex(-0.85f + wx, 0.92f + wy, -0.85f + wz, 1.0f, 0.35f, 0.25f)

        return vIdx
    }

    private fun drawBuffer(buf: FloatBuffer, count: Int, mode: Int) {
        if (count <= 0) return
        buf.position(0)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, vertexStrideBytes, buf)

        buf.position(3)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, vertexStrideBytes, buf)

        buf.position(6)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 1, GLES30.GL_FLOAT, false, vertexStrideBytes, buf)

        GLES30.glDrawArrays(mode, 0, count)

        GLES30.glDisableVertexAttribArray(0)
        GLES30.glDisableVertexAttribArray(1)
        GLES30.glDisableVertexAttribArray(2)
    }

    private fun buildBoundingCubeLines(): FloatArray {
        val c = arrayOf(
            floatArrayOf(-1f, -1f, -1f), floatArrayOf(1f, -1f, -1f),
            floatArrayOf(1f, 1f, -1f), floatArrayOf(-1f, 1f, -1f),
            floatArrayOf(-1f, -1f, 1f), floatArrayOf(1f, -1f, 1f),
            floatArrayOf(1f, 1f, 1f), floatArrayOf(-1f, 1f, 1f)
        )
        val edges = arrayOf(
            0 to 1, 1 to 2, 2 to 3, 3 to 0,
            4 to 5, 5 to 6, 6 to 7, 7 to 4,
            0 to 4, 1 to 5, 2 to 6, 3 to 7
        )
        val gridLines = 5
        val totalSegments = edges.size + (gridLines * 2)
        val out = FloatArray(totalSegments * 2 * 7)
        var idx = 0

        fun emit(x: Float, y: Float, z: Float, r: Float, g: Float, b: Float) {
            out[idx++] = x; out[idx++] = y; out[idx++] = z
            out[idx++] = r; out[idx++] = g; out[idx++] = b; out[idx++] = 2.0f
        }

        for ((a, b) in edges) {
            emit(c[a][0], c[a][1], c[a][2], 0.22f, 0.65f, 0.96f)
            emit(c[b][0], c[b][1], c[b][2], 0.22f, 0.65f, 0.96f)
        }
        for (i in 0 until gridLines) {
            val t = -0.66f + i * 0.33f
            emit(t, -1f, -1f, 0.10f, 0.26f, 0.48f)
            emit(t, -1f, 1f, 0.10f, 0.26f, 0.48f)
            emit(-1f, -1f, t, 0.10f, 0.26f, 0.48f)
            emit(1f, -1f, t, 0.10f, 0.26f, 0.48f)
        }
        return out
    }

    private fun compileProgram(vsSrc: String, fsSrc: String): Int {
        val vs = compileShader(GLES30.GL_VERTEX_SHADER, vsSrc)
        val fs = compileShader(GLES30.GL_FRAGMENT_SHADER, fsSrc)
        val prog = GLES30.glCreateProgram()
        GLES30.glAttachShader(prog, vs)
        GLES30.glAttachShader(prog, fs)
        GLES30.glLinkProgram(prog)
        return prog
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, src)
        GLES30.glCompileShader(shader)
        return shader
    }

    companion object {
        val VERTEX_SHADER_300_ES = listOf(
            "#version 300 es",
            "layout(location = 0) in vec3 aPosition;",
            "layout(location = 1) in vec3 aColor;",
            "layout(location = 2) in float aPointSize;",
            "uniform mat4 uMVP;",
            "uniform float uPointScale;",
            "out vec3 vColor;",
            "void main() {",
            "    gl_Position = uMVP * vec4(aPosition, 1.0);",
            "    gl_PointSize = aPointSize * uPointScale;",
            "    vColor = aColor;",
            "}"
        ).joinToString("\n")

        val FRAGMENT_SHADER_300_ES = listOf(
            "#version 300 es",
            "precision mediump float;",
            "in vec3 vColor;",
            "out vec4 fragColor;",
            "void main() {",
            "    fragColor = vec4(vColor, 0.90);",
            "}"
        ).joinToString("\n")
    }
}
