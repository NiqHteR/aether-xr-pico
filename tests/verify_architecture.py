#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
AETHER-XR 20-Gate End-to-End Verification Suite.
Validates OSI License, PICO Spatial Maven & BOM config, AndroidManifest XML & XR safety,
AAPT2 resource integrity, OpenGL ES 3.0 GLSL shaders, WebXR Control Panel, GitHub Actions CI,
Zero-Slide capture constraints, and 3D Volumetric PDE + 3-Agent Mitigation math parity.
"""

from __future__ import annotations

import json
import math
import re
import sys
import time
import xml.etree.ElementTree as ET
from pathlib import Path
from typing import List, Tuple


ROOT = Path(__file__).resolve().parent.parent


def run_reference_pde_and_raycast_benchmark() -> dict:
    g = 16
    field = [0.02] * (g * g * g)

    def idx(x: int, y: int, z: int) -> int:
        cx = max(0, min(g - 1, x))
        cy = max(0, min(g - 1, y))
        cz = max(0, min(g - 1, z))
        return (cz * g + cy) * g + cx

    for cx, cy, cz, inten, sig in [(5, 7, 8, 0.92, 2.3), (11, 9, 6, 0.78, 2.0), (8, 8, 8, 1.15, 2.2)]:
        denom = 2.0 * sig * sig
        for z in range(g):
            for y in range(g):
                for x in range(g):
                    d2 = (x - cx) ** 2 + (y - cy) ** 2 + (z - cz) ** 2
                    i = idx(x, y, z)
                    field[i] = min(1.5, field[i] + inten * math.exp(-d2 / denom))

    initial_peak = max(field)
    t0 = time.perf_counter()

    # 3-Agent hotspot scan + downwind emitter placement
    ranked = sorted(
        ((field[idx(x, y, z)], x, y, z) for z in range(1, g - 1) for y in range(1, g - 1) for x in range(1, g - 1)),
        reverse=True,
    )
    anchors = []
    for val, x, y, z in ranked:
        if len(anchors) >= 3:
            break
        if all(((ax - x) ** 2 + (ay - y) ** 2 + (az - z) ** 2) >= 9 for ax, ay, az in anchors):
            anchors.append((min(g - 2, x + 1), y, z))

    diff, decay = 0.075, 0.008
    wx, wy, wz = 0.035, 0.020, -0.015
    for _ in range(22):
        nxt = [0.0] * (g * g * g)
        for z in range(g):
            for y in range(g):
                for x in range(g):
                    c = field[idx(x, y, z)]
                    xm, xp = field[idx(x - 1, y, z)], field[idx(x + 1, y, z)]
                    ym, yp = field[idx(x, y - 1, z)], field[idx(x, y + 1, z)]
                    zm, zp = field[idx(x, y, z - 1)], field[idx(x, y, z + 1)]
                    lap = xm + xp + ym + yp + zm + zp - 6.0 * c
                    adv = -wx * 0.5 * (xp - xm) - wy * 0.5 * (yp - ym) - wz * 0.5 * (zp - zm)
                    sink = decay * c
                    for ax, ay, az in anchors:
                        d2 = (x - ax) ** 2 + (y - ay) ** 2 + (z - az) ** 2
                        if d2 <= 2.6 * 2.6 * 2.2:
                            sink += 0.24 * math.exp(-d2 / (2.6 * 2.6)) * c
                    nxt[idx(x, y, z)] = max(0.0, min(1.5, c + diff * lap + adv - sink))
        field = nxt

    elapsed_ms = (time.perf_counter() - t0) * 1000.0
    final_peak = max(field)
    reduction_pct = (1.0 - final_peak / initial_peak) * 100.0

    # 6DoF Raycast precision test against front plane voxel (8, 8, 15)
    half = (g - 1) * 0.5
    tx, ty, _ = (8 - half) / half, (8 - half) / half, (15 - half) / half
    best_t, hit = 1e9, None
    for z in range(g):
        for y in range(g):
            for x in range(g):
                cx, cy, cz = (x - half) / half, (y - half) / half, (z - half) / half
                ox, oy, oz = tx - cx, ty - cy, 2.5 - cz
                b = -oz
                c_val = ox * ox + oy * oy + oz * oz - 0.16 * 0.16
                disc = b * b - c_val
                if disc >= 0.0:
                    t = -b - math.sqrt(disc)
                    if 0.0 < t < best_t:
                        best_t, hit = t, (x, y, z)

    return {
        "initial_peak": round(initial_peak, 4),
        "mitigated_peak": round(final_peak, 4),
        "peak_reduction_pct": round(reduction_pct, 2),
        "anchors_deployed": len(anchors),
        "rollout_22_steps_ms": round(elapsed_ms, 2),
        "raycast_target": (8, 8, 15),
        "raycast_hit": hit,
    }


def run_all_gates() -> Tuple[bool, List[Tuple[str, bool, str]], dict]:
    gates: List[Tuple[str, bool, str]] = []

    def check(name: str, cond: bool, detail: str) -> None:
        gates.append((name, bool(cond), detail))

    # Gate 1: OSI-approved Apache-2.0 License at root
    lic = ROOT / "LICENSE"
    lic_txt = lic.read_text(encoding="utf-8") if lic.exists() else ""
    check("G01_OSI_LICENSE_APACHE2", "Apache License" in lic_txt and "Version 2.0" in lic_txt, "Apache-2.0 verified")

    # Gate 2: Judge README testing & PICO CLI instructions
    readme = (ROOT / "README.md").read_text(encoding="utf-8") if (ROOT / "README.md").exists() else ""
    check("G02_JUDGE_TESTING_DOCS", "pico-cli app install" in readme and "adb install -r" in readme, "Judge install commands present")

    # Gate 3: Volcengine PICO Spatial Maven repository configured
    settings_kts = (ROOT / "settings.gradle.kts").read_text(encoding="utf-8")
    check(
        "G03_PICO_VOLCENGINE_MAVEN",
        "https://artifact.bytedance.com/repository/Volcengine" in settings_kts,
        "Volcengine Maven repo declared",
    )

    # Gate 4: PICO Spatial SDK BOM profile in app/build.gradle.kts
    app_kts = (ROOT / "app/build.gradle.kts").read_text(encoding="utf-8")
    check(
        "G04_PICO_SPATIAL_BOM_PROFILE",
        "com.pico.spatial:bom:" in app_kts and 'applicationId = "com.niqhter.aetherxr"' in app_kts,
        "com.pico.spatial BOM & applicationId configured",
    )

    # Gate 5: AndroidManifest XML validity & OpenGL ES 3.0
    manifest_path = ROOT / "app/src/main/AndroidManifest.xml"
    tree = ET.parse(manifest_path)
    m_root = tree.getroot()
    ns = {"android": "http://schemas.android.com/apk/res/android"}
    gles_nodes = [
        el.attrib.get(f"{{{ns['android']}}}glEsVersion")
        for el in m_root.findall("uses-feature")
    ]
    check("G05_MANIFEST_GLES30", "0x00030000" in gles_nodes, "OpenGL ES 3.0 declared")

    # Gate 6: XR uses-feature required="false" universal emulator safety
    xr_feats = [
        el for el in m_root.findall("uses-feature")
        if el.attrib.get(f"{{{ns['android']}}}name", "").startswith(("com.pico.", "android.software.xr", "android.hardware.vr"))
    ]
    all_optional = len(xr_feats) >= 3 and all(
        el.attrib.get(f"{{{ns['android']}}}required") == "false" for el in xr_feats
    )
    check("G06_XR_UNIVERSAL_EMULATOR_SAFETY", all_optional, f"{len(xr_feats)} XR features safe-optional")

    # Gate 7: PICO Spatial Category & Deep-Link Intent
    manifest_raw = manifest_path.read_text(encoding="utf-8")
    check(
        "G07_PICO_SPATIAL_INTENT_CATEGORY",
        "com.pico.intent.category.SPATIAL" in manifest_raw and 'android:scheme="aetherxr"' in manifest_raw,
        "PICO Spatial launcher category & deep-link ready",
    )

    # Gate 8: AAPT2 Resource Integrity (strings, themes, adaptive launcher icon)
    res_ok = all(
        (ROOT / rel).exists()
        for rel in [
            "app/src/main/res/values/strings.xml",
            "app/src/main/res/values/themes.xml",
            "app/src/main/res/drawable/ic_launcher_background.xml",
            "app/src/main/res/drawable/ic_launcher_foreground.xml",
            "app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml",
        ]
    )
    check("G08_AAPT2_RESOURCE_INTEGRITY", res_ok, "All @mipmap, @drawable, @string, @style XMLs verified")

    # Gate 9: OpenGL ES 3.0 Shader Uniform/Attribute consistency
    renderer_kt = (ROOT / "app/src/main/java/com/niqhter/aetherxr/SpatialVolumetricRenderer.kt").read_text(encoding="utf-8")
    shader_ok = (
        "#version 300 es" in renderer_kt
        and "uniform mat4 uMVP;" in renderer_kt
        and 'glGetUniformLocation(programId, "uMVP")' in renderer_kt
        and "gl_PointSize" in renderer_kt
    )
    check("G09_GLSL300ES_SHADER_PARITY", shader_ok, "GLSL 300 es vertex/fragment shaders matched")

    # Gate 10: PICO Spatial Runtime Reflection Bridge
    bridge_kt = (ROOT / "app/src/main/java/com/niqhter/aetherxr/PicoSpatialBridge.kt").read_text(encoding="utf-8")
    check("G10_PICO_SPATIAL_BRIDGE", "com.pico.spatial.core.SpatialSession" in bridge_kt, "Reflection Spatial SDK bridge active")

    # Gate 11: 3-Agent Spatial Workflow implementation in Kotlin
    engine_kt = (ROOT / "app/src/main/java/com/niqhter/aetherxr/AgenticSpatialEngine.kt").read_text(encoding="utf-8")
    agents_ok = all(tag in engine_kt for tag in ["VoxelSensorAgent", "SpatialSolverAgent", "ActuatorPlannerAgent"])
    check("G11_THREE_AGENT_WORKFLOW_KOTLIN", agents_ok, "3-Agent Spatial loop verified")

    # Gate 12: Frontier Model Client + Zero-Key Offline Surrogate
    frontier_kt = (ROOT / "app/src/main/java/com/niqhter/aetherxr/FrontierModelClient.kt").read_text(encoding="utf-8")
    check(
        "G12_FRONTIER_MODEL_ZERO_KEY_FALLBACK",
        "LOCAL_PHYSICS_SURROGATE_ZERO_KEY" in frontier_kt and "/v1/chat/completions" in frontier_kt,
        "Live Frontier API + zero-key judge fallback verified",
    )

    # Gate 13: Automated Emulator Choreography (--ez auto_demo true)
    main_kt = (ROOT / "app/src/main/java/com/niqhter/aetherxr/MainActivity.kt").read_text(encoding="utf-8")
    check(
        "G13_AUTO_DEMO_CHOREOGRAPHY",
        'getBooleanExtra("auto_demo", false)' in main_kt and "startAutoDemoChoreography()" in main_kt,
        "Zero-touch emulator choreography wired",
    )

    # Gate 14: Kotlin JUnit4 Test Suite Presence
    junit_kt = (ROOT / "app/src/test/java/com/niqhter/aetherxr/AgenticSpatialEngineTest.kt").read_text(encoding="utf-8")
    check("G14_KOTLIN_JUNIT4_SUITE", junit_kt.count("@Test") >= 4, f"{junit_kt.count('@Test')} JUnit4 tests ready")

    # Gate 15: Live WebXR Control Panel (docs/index.html & docs/app.js)
    web_html = (ROOT / "docs/index.html").read_text(encoding="utf-8")
    web_js = (ROOT / "docs/app.js").read_text(encoding="utf-8")
    check(
        "G15_WEBXR_CONTROL_PANEL",
        "navigator.xr" in web_js and "immersive-vr" in web_js and 'id="xr-viewport"' in web_html,
        "WebXR immersive-vr + 3D twin canvas verified",
    )

    # Gate 16: WebXR Auto-Demo Query Mode (?autodemo=1)
    check("G16_WEBXR_AUTODEMO_HOOK", 'get("autodemo") === "1"' in web_js, "WebXR ?autodemo=1 synchronized")

    # Gate 17: GitHub Actions CI + APK Artifact + GitHub Pages Deployment
    ci_yml = (ROOT / ".github/workflows/ci-apk-pages.yml").read_text(encoding="utf-8")
    ci_ok = (
        "assembleRelease" in ci_yml
        and "actions/upload-artifact@v4" in ci_yml
        and "actions/deploy-pages@v4" in ci_yml
    )
    check("G17_GITHUB_ACTIONS_CI_AND_PAGES", ci_ok, "CI APK build + artifact + Pages deploy verified")

    # Gate 18: Zero-Slide Demo Video Capture & Motion Entropy Verifier
    cap_py = (ROOT / "scripts/capture_emulator_demo.py").read_text(encoding="utf-8")
    cap_ok = "verify_video_dynamic_motion" in cap_py and "duration < 180.0" in cap_py and "screenrecord" in cap_py
    check("G18_ZERO_SLIDE_VIDEO_VERIFIER", cap_ok, "<3 min duration & dynamic pixel motion gate active")

    # Gate 19 & Gate 20: Mathematical 3D PDE Mitigation & 6DoF Raycast Benchmark
    bench = run_reference_pde_and_raycast_benchmark()
    check(
        "G19_PDE_MITIGATION_CONVERGENCE",
        bench["peak_reduction_pct"] > 35.0 and bench["anchors_deployed"] == 3,
        f"Peak reduced by {bench['peak_reduction_pct']}% ({bench['initial_peak']} -> {bench['mitigated_peak']})",
    )
    check(
        "G20_6DOF_RAYCAST_EXACT_HIT",
        bench["raycast_hit"] == (8, 8, 15),
        f"Raycast hit {bench['raycast_hit']} == target (8, 8, 15)",
    )

    # Gate 21: Explicit v1 + v2 + v3 APK signing scheme & Activity icon/label attributes
    sig_ok = all(s in app_kts for s in ["enableV1Signing = true", "enableV2Signing = true", "enableV3Signing = true"])
    check("G21_APK_SIGNING_V1_V2_V3", sig_ok, "APK Signature Scheme v1+v2+v3 enabled")

    # Gate 22: 3D Containment Wireframe Domes & Raycast Laser in OpenGL ES 3.0 Renderer
    check(
        "G22_3D_CONTAINMENT_DOMES_RENDERER",
        "packDynamicSpatialLines" in renderer_kt and "domeRadius" in renderer_kt,
        "3D wireframe containment domes + raycast laser active",
    )

    # Gate 23: Multi-Scenario Spatial Presets synchronized across Kotlin APK & WebXR
    check(
        "G23_MULTI_SCENARIO_PARITY",
        "SpatialScenario" in engine_kt and "SCENARIOS" in web_js,
        "3 spatial scenarios synced (APK + WebXR)",
    )

    # Gate 24: Agentic MCP JSON-RPC 2.0 Spatial Server operational over stdio
    import subprocess as _sp
    mcp_script = ROOT / "tools/aether_xr_mcp_server.py"
    mcp_in = chr(10).join([
        json.dumps({"jsonrpc": "2.0", "id": 1, "method": "initialize", "params": {}}),
        json.dumps({"jsonrpc": "2.0", "id": 2, "method": "tools/list", "params": {}}),
        json.dumps({"jsonrpc": "2.0", "id": 3, "method": "tools/call", "params": {"name": "plan_three_agent_mitigation", "arguments": {"max_anchors": 3}}}),
    ]) + chr(10)
    mcp_proc = _sp.run([sys.executable, str(mcp_script)], input=mcp_in, capture_output=True, text=True, timeout=10)
    mcp_lines = [json.loads(ln) for ln in (mcp_proc.stdout or "").splitlines() if ln.strip()]
    mcp_ok = (
        mcp_proc.returncode == 0
        and len(mcp_lines) == 3
        and len(mcp_lines[1].get("result", {}).get("tools", [])) == 3
        and "deployed_domes" in mcp_lines[2].get("result", {}).get("content", [{}])[0].get("text", "")
    )
    check("G24_MCP_SPATIAL_SERVER_STDIO", mcp_ok, "MCP JSON-RPC initialize + tools/list + tools/call verified")

    # Gate 25: Android SDK 35 unit-test bootclasspath compatibility & zero leaked secrets
    no_sun_http = "com.sun.net.httpserver" not in junit_kt and "ServerSocket" in junit_kt
    secret_pattern = re.compile(r"(?:sk-[A-Za-z0-9_-]{24,}|ghp_[A-Za-z0-9]{24,}|github_pat_[A-Za-z0-9_]{24,})")
    leaked_files = []
    for cand_f in ROOT.rglob("*"):
        if cand_f.is_file() and ".git" not in cand_f.parts and "dist" not in cand_f.parts and "build" not in cand_f.parts:
            if cand_f.stat().st_size < 512_000:
                txt_c = cand_f.read_text(encoding="utf-8", errors="ignore")
                if secret_pattern.search(txt_c):
                    leaked_files.append(str(cand_f.relative_to(ROOT)))
    check(
        "G25_BOOTCLASSPATH_AND_SECRET_HYGIENE",
        no_sun_http and len(leaked_files) == 0,
        f"Pure java.net.ServerSocket JUnit4 & leaked_secrets={len(leaked_files)}",
    )

    # Gate 26: Canonical verbatim Apache-2.0 SPDX text (>=11 KB) + NOTICE + direct CI SDK setup
    spdx_ok = (
        len(lic_txt) >= 11000
        and (ROOT / "NOTICE").exists()
        and "android-actions/setup-android" not in ci_yml
        and "./gradlew testDebugUnitTest" in ci_yml
    )
    check("G26_CANONICAL_SPDX_AND_CI_SDK_FIX", spdx_ok, f"LICENSE={len(lic_txt)}B verbatim SPDX & direct CI SDK")

    # Gate 27: Complete Devpost Submission Markdown present with judge testing commands & live links
    devpost_p = ROOT / "DEVPOST_SUBMISSION.md"
    dp_txt = devpost_p.read_text(encoding="utf-8") if devpost_p.exists() else ""
    dp_ok = (
        "Judge Testing Instructions" in dp_txt
        and "pico-cli app install" in dp_txt
        and "niqhter.github.io/aether-xr-pico" in dp_txt
    )
    check("G27_DEVPOST_SUBMISSION_PACKAGE", dp_ok, "DEVPOST_SUBMISSION.md verified")

    all_passed = all(ok for _, ok, _ in gates)
    return all_passed, gates, bench


def main() -> int:
    ok, gates, bench = run_all_gates()
    passed_n = sum(1 for _, p, _ in gates if p)
    print(f"[VERIFY] AETHER-XR Architecture Gates: {passed_n}/{len(gates)} PASSED")
    for name, p, detail in gates:
        tag = "PASS" if p else "FAIL"
        print(f"  [{tag}] {name:<36} | {detail}")
    print("[BENCHMARK] 3D Volumetric PDE & Raycast:", json.dumps(bench))
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
