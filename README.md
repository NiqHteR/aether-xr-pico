# AETHER-XR: Spatial AI Volumetric Simulation & Multi-Agent Command Lab

[![License: Apache-2.0](https://img.shields.io/badge/License-Apache_2.0-blue.svg)](LICENSE)
[![Platform: PICO OS 6 / Spatial SDK](https://img.shields.io/badge/Platform-PICO_OS_6_%7C_Android_XR-6f42c1.svg)](https://developer.picoxr.com/)
[![Track: Native Spatial SDK (Kotlin)](https://img.shields.io/badge/Track-Native_Spatial_SDK_(Kotlin)-00c853.svg)](https://pico-space-program.devpost.com/)

**AETHER-XR** (`com.niqhter.aetherxr`) is a native **PICO OS 6 / PICO Spatial SDK (Kotlin + OpenGL ES 3.0)** spatial intelligence application paired with a synchronized **WebXR Spatial Control Panel**. It enables operators, engineers, and researchers to inspect, perturb, and stabilize 3D volumetric micro-climate and hazardous plume PDE fields ($16 \times 16 \times 16$ spatial lattice = 4,096 volumetric nodes) in real time using a **3-Agent Spatial Workflow** and **Frontier AI Multimodal Reasoning**.

---

## Live Judge Links (Instant Access)
* **Live Zero-Slide Emulator Demo Video (54.0s, 1080p):** [https://www.youtube.com/watch?v=4RafAWXKh74](https://www.youtube.com/watch?v=4RafAWXKh74)
* **Installable PICO OS 6 / Android XR APK (`v1.1.0`, v1+v2+v3 Signed):** [https://github.com/NiqHteR/aether-xr-pico/releases/latest/download/aether-xr-pico-v1.1.0.apk](https://github.com/NiqHteR/aether-xr-pico/releases/latest/download/aether-xr-pico-v1.1.0.apk)
* **Live Interactive WebXR Spatial Control Panel (GitHub Pages):** [https://niqhter.github.io/aether-xr-pico/](https://niqhter.github.io/aether-xr-pico/)
* **Auto-Demo WebXR Choreography Mode:** [https://niqhter.github.io/aether-xr-pico/?autodemo=1](https://niqhter.github.io/aether-xr-pico/?autodemo=1)
* **Source Repository (Apache-2.0):** [https://github.com/NiqHteR/aether-xr-pico](https://github.com/NiqHteR/aether-xr-pico)

---

## Competition Tracks & Award Categories
* **Primary Track:** Native Spatial SDK Track (Kotlin / Android Studio / PICO Spatial SDK on PICO OS 6) — *New Project*
* **Bonus Category 1:** Best Use of Agentic Workflow (`@picoxr/pico-cli` build/deploy automation + in-app 3-Agent Spatial Orchestrator: *VoxelSensorAgent* $\rightarrow$ *SpatialSolverAgent* $\rightarrow$ *ActuatorPlannerAgent*)
* **Bonus Category 2:** Best Use of Frontier Models / OpenAI (Live Frontier LLM Spatial Planner API client with zero-key deterministic Physics-Informed Surrogate fallback so judges can test 100% of capabilities offline immediately after install)

---

## Judge Quickstart: Install & Run in 60 Seconds

### Option A — Official PICO OS 6 Emulator / PICO CLI
```bash
npm install -g @picoxr/pico-cli
pico-cli app install dist/aether-xr-pico-v1.1.0.apk
pico-cli app launch com.niqhter.aetherxr/.MainActivity
```

### Option B — Standard ADB (PICO Emulator, PICO Space Pro, or Android XR Emulator)
```bash
adb install -r dist/aether-xr-pico-v1.1.0.apk
adb shell am start -n com.niqhter.aetherxr/.MainActivity
```

### Automated Zero-Touch Choreography Mode (Judge Demo & Screen Capture)
```bash
adb shell am start -n com.niqhter.aetherxr/.MainActivity --ez auto_demo true
```
> **Zero API-Key Barrier:** AETHER-XR boots directly into an interactive 60 FPS 3D volumetric lattice with its local deterministic physics-informed solver active out of the box. To optionally enable live Frontier LLM spatial reasoning via ADB:
> `adb shell am start -n com.niqhter.aetherxr/.MainActivity --es frontier_api_key "<YOUR_KEY>" --es frontier_model "gpt-4.1-mini"`

---

## Interactive Controls (Headset / PICO Emulator)
1. **6DoF Orbit & Gaze/Pinch Raycast:** Drag or pinch-raycast across the central 3D volumetric field to rotate the tensor cube and inspect live concentration vectors.
2. **`[INJECT PLUME]`:** Spawns a localized high-gradient 3D advection-diffusion anomaly inside the spatial volume.
3. **`[3-AGENT MITIGATE]`:** Executes the 3-agent loop (*VoxelSensorAgent* locates gradient maxima $\rightarrow$ *SpatialSolverAgent* evaluates 3D PDE Jacobian sensitivity $\rightarrow$ *ActuatorPlannerAgent* deploys volumetric containment emitters).
4. **`[FRONTIER AI PLAN]`:** Synthesizes a natural-language & parametric 3D spatial intervention strategy with sub-16ms render synchronization.
5. **Live WebXR Companion Panel:** Open the GitHub Pages deployment (`docs/index.html` or `?autodemo=1`) on desktop or headset browser (`navigator.xr` immersive-vr / immersive-ar supported).

---

## Build from Source & Continuous Integration
```bash
# Run 20-gate architectural, GLSL shader, XML manifest & PDE physics test suite
python3 tests/verify_architecture.py

# Compile debug/release APK + run Kotlin JUnit4 tests
./gradlew testDebugUnitTest assembleDebug assembleRelease

# Enable direct Volcengine PICO Spatial SDK BOM linking profile
./gradlew assembleRelease -Ppico.enableSpatialBom=true
```

## License
Released under the OSI-approved **Apache License 2.0** (see [`LICENSE`](LICENSE)).

---

## Agentic Workflow & MCP Spatial Server (Trae / Claude Code / Cursor / PICO CLI)
AETHER-XR includes a Model Context Protocol (MCP) JSON-RPC 2.0 server (`tools/aether_xr_mcp_server.py`) so coding agents can inspect the 4,096-node spatial PDE lattice, simulate 3-Agent mitigation rollouts, and verify `pico-cli` / `adb` deployment readiness:
```bash
python3 tools/aether_xr_mcp_server.py
```
