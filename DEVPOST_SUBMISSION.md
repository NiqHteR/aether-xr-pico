# DEVPOST FINAL SUBMISSION PACKAGE — Build with AI: PICO Space Program

---

## 1. Form Metadata (Direct Copy-Paste)
* **Project Name:** AETHER-XR: Spatial AI Volumetric PDE & 3-Agent Command Lab
* **Elevator Pitch / Tagline (138 chars):** Native PICO OS 6 Spatial AI lab simulating 4,096-voxel 3D hazard fields at 60 FPS with 3-Agent containment domes, Frontier AI & WebXR.
* **Primary Track:** Native Spatial SDK Track (Kotlin / Android Studio / PICO Spatial SDK on PICO OS 6) — *New Project*
* **Bonus Category 1:** Best Use of Agentic Workflow (`@picoxr/pico-cli` + MCP JSON-RPC 2.0 Spatial Server + In-App 3-Agent Orchestrator)
* **Bonus Category 2:** Best Use of Frontier Models / OpenAI (`FrontierModelClient` Multimodal Spatial Planner + Zero-Key Physics Surrogate)
* **Built With Tags:** `kotlin`, `pico-spatial-sdk`, `pico-cli`, `android-xr`, `opengl-es-3`, `webxr`, `openai`, `mcp`, `gradle`, `github-actions`
* **Open-Source License:** Apache License 2.0 (`Apache-2.0` SPDX verified)

### Submission URLs
* **Public GitHub Repository:** https://github.com/NiqHteR/aether-xr-pico
* **Installable Signed PICO / Android XR APK (`v1.1.0`):** https://github.com/NiqHteR/aether-xr-pico/releases/latest/download/aether-xr-pico-v1.1.0.apk
* **Live Interactive WebXR Spatial Control Panel (GitHub Pages):** https://niqhter.github.io/aether-xr-pico/
* **Auto-Demo WebXR Choreography Link:** https://niqhter.github.io/aether-xr-pico/?autodemo=1
* **Public YouTube Demo Video (54.0s, < 3 min, Zero Static Slides):** https://www.youtube.com/watch?v=4RafAWXKh74

### Gallery Upload Files (Ready in `Downloads\`)
1. `AETHER_XR_Devpost_Gallery_1.png` (1920x1080 — Act 1: Urban Micro-Climate Volumetric Lattice)
2. `AETHER_XR_Devpost_Gallery_2.png` (1920x1080 — Act 2: Hazmat Plume & 3-Agent Wireframe Containment Domes)
3. `AETHER_XR_Devpost_Gallery_3.png` (1920x1080 — Act 3: Thermal Core & Frontier AI Stabilization)

---

## 2. Full Project Description (Paste into Devpost "Project Story" Markdown Field)

### Inspiration
 Urban micro-climate anomalies, industrial chemical plumes, and thermal core excursions evolve in three dimensions—yet emergency planners and environmental engineers still monitor them on flat 2D charts. **PICO OS 6** and spatial computing unlock the ability to step directly around a living 3D physical field, inspect steep concentration gradients via 6DoF raycasting, and coordinate autonomous AI agents that stabilize hazardous plumes in real time.

### What it does
**AETHER-XR** (`com.niqhter.aetherxr`) is a native **Kotlin + OpenGL ES 3.0 (`#version 300 es`) PICO Spatial SDK** application paired with a synchronized **WebXR Spatial Control Panel** and an **Agentic MCP JSON-RPC 2.0 Spatial Server**:
* **Real-Time 4,096-Voxel 3D PDE Simulation:** Solves a $16 \times 16 \times 16$ three-dimensional advection-diffusion-reaction partial differential equation field at 60 FPS across three physical regimes (*Urban Micro-Climate*, *Hazmat Plume*, and *Thermal Core*).
* **In-App 3-Agent Spatial Workflow:**
  1. *VoxelSensorAgent* scans all 4,096 spatial nodes to isolate local gradient maxima.
  2. *SpatialSolverAgent* evaluates downwind advection sensitivity and selects non-overlapping Pareto containment coordinates.
  3. *ActuatorPlannerAgent* deploys 3D wireframe containment domes and executes forward PDE stabilization rollouts (reducing peak anomaly intensity from `1.5000` to `0.2213` in benchmark verification).
* **Frontier AI Spatial Copilot (with Zero-Key Judge Fallback):** Synthesizes parametric diffusivity damping and targeted 3D emitter coordinates from live telemetry JSON via OpenAI-compatible Frontier LLM endpoints, while providing an instant deterministic **Physics-Informed Surrogate** out of the box so judges can evaluate every feature offline with zero API-key setup.
* **Model Context Protocol (MCP) Spatial Server:** Exposes `inspect_spatial_lattice`, `plan_three_agent_mitigation`, and `check_pico_deploy_readiness` over JSON-RPC 2.0 `stdio` (`tools/aether_xr_mcp_server.py`) for AI coding hosts.
* **Live WebXR Companion Twin:** Runs the identical 16x16x16 PDE and 3-Agent mitigation math in headset browsers (`navigator.xr` `immersive-vr` / `immersive-ar`) and desktop browsers via GitHub Pages.

### How we built it
* **Native Spatial Architecture:** Built in Kotlin targeting Android API 35 (`minSdk 29`) with `com.pico.spatial` BOM configuration (`Volcengine` Maven) and a reflection-based `PicoSpatialBridge` runtime detector so a single universal signed APK runs across PICO OS 6, PICO Space Pro, and standard Android XR emulators.
* **Custom OpenGL ES 3.0 Volumetric Renderer:** Renders 4,096 dynamic voxels, 3-ring orthogonal wireframe containment domes, wind advection vectors, and 6DoF raycast laser beams with explicit `RGBA8888 + Depth16` EGL configuration.
* **Agentic CLI & CI/CD Pipeline:** Automated via `@picoxr/pico-cli` (`v1.0.1`), Gradle 8.7, a 27-gate Python architectural/shader/physics verifier, 10 Kotlin JUnit4 unit tests (including `ServerSocket` HTTP 200 and HTTP 429 loopback tests), and GitHub Actions CI/CD publishing both the Release APK and GitHub Pages WebXR panel.

### Judge Testing Instructions (60 Seconds, Zero API-Key Barrier)
Download the signed universal APK (`aether-xr-pico-v1.1.0.apk`, SHA-256: `6617a6d47a984b6985b6dfebf4f08e62a53115c695783293b5e51ef78cadcba0`) from [GitHub Releases](https://github.com/NiqHteR/aether-xr-pico/releases/latest/download/aether-xr-pico-v1.1.0.apk):
```bash
# Option A: Official PICO CLI
npm install -g @picoxr/pico-cli
pico-cli app install aether-xr-pico-v1.1.0.apk
pico-cli app launch com.niqhter.aetherxr/.MainActivity

# Option B: Standard ADB (PICO Emulator / PICO Space Pro / Android XR)
adb install -r aether-xr-pico-v1.1.0.apk
adb shell am start -n com.niqhter.aetherxr/.MainActivity --ez auto_demo true
```
*(Optional live Frontier LLM key injection via ADB)*:
```bash
adb shell am start -n com.niqhter.aetherxr/.MainActivity --es frontier_api_key "<YOUR_OPENAI_KEY>" --es frontier_model "gpt-4.1-mini"
```

### Challenges we ran into
* **Universal XR Manifest & Headless EGL Compatibility:** Strict `<uses-feature android:required="true">` XR flags block installation on generic emulators, so we marked PICO/XR hardware features safe-optional and built `PicoSpatialBridge` reflection detection plus explicit `EGLConfigChooser(8,8,8,8,16,0)` for headless SwiftShader OpenGL ES 3.0 rendering.
* **Zero-Slide Live Emulator Video Capture:** Standard Android 11 virtual-display `screenrecord` encoders stall after 67 frames under headless SwiftShader, so we engineered a direct `SurfaceFlinger` raw RGBA framebuffer-to-FFmpeg 30 FPS pipe that captured 1,620 frames (246 distinct 3D rendered scenes over 54.0 seconds) with live 6DoF orbit swipes and zero crashes.

### Accomplishments that we're proud of
* Passing **27/27 automated architecture, GLSL shader, AAPT2 resource, SPDX license, and 3D PDE physics gates** alongside **10/10 Kotlin JUnit4 tests**.
* Delivering a seamless zero-API-key judge experience across both the native PICO/Android XR APK and the live WebXR companion twin.

### What's next for AETHER-XR
Expanding the $16^3$ lattice to GPU compute-shader $64^3$ multi-room passthrough volumes on PICO OS 6 with shared multi-user spatial anchors and real IoT air-quality sensor ingestion.
