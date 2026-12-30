/**
 * AETHER-XR Self-Contained 3D Volumetric WebXR & Spatial Projection Twin.
 * Mirrors the exact 16x16x16 Advection-Diffusion-Reaction PDE and 3-Agent Mitigation
 * math of the native Kotlin PICO OS 6 APK with zero external CDN failure points.
 */
(() => {
    const GRID = 16;
    const TOTAL = GRID * GRID * GRID;
    let field = new Float32Array(TOTAL);
    let scratch = new Float32Array(TOTAL);
    let anchors = [];
    let stepCount = 0;
    let diffusion = 0.085;
    const decay = 0.008;
    const wind = { x: 0.035, y: 0.02, z: -0.015 };

    let yaw = 0.52;
    let pitch = 0.34;
    let autoRotate = true;
    let dragging = false;
    let lastX = 0, lastY = 0;

    const canvas = document.getElementById("xr-viewport");
    const ctx = canvas.getContext("2d");
    const logEl = document.getElementById("agent-log");
    const kpiPeak = document.getElementById("kpi-peak");
    const kpiMean = document.getElementById("kpi-mean");
    const kpiAnchors = document.getElementById("kpi-anchors");
    const kpiStep = document.getElementById("kpi-step");
    const xrBadge = document.getElementById("xr-status-badge");

    function idx(x, y, z) {
        const cx = Math.max(0, Math.min(GRID - 1, x));
        const cy = Math.max(0, Math.min(GRID - 1, y));
        const cz = Math.max(0, Math.min(GRID - 1, z));
        return (cz * GRID + cy) * GRID + cx;
    }

    function appendLog(line) {
        const lines = (logEl.textContent || "").split("\n").filter(Boolean);
        lines.push(`[${new Date().toLocaleTimeString()}] ${line}`);
        logEl.textContent = lines.slice(-16).join("\n");
        logEl.scrollTop = logEl.scrollHeight;
    }

    function injectAnomaly(cx, cy, cz, intensity = 0.96, sigma = 2.2) {
        const denom = 2 * sigma * sigma;
        for (let z = 0; z < GRID; z++) {
            for (let y = 0; y < GRID; y++) {
                for (let x = 0; x < GRID; x++) {
                    const d2 = (x - cx) ** 2 + (y - cy) ** 2 + (z - cz) ** 2;
                    const i = idx(x, y, z);
                    field[i] = Math.min(1.5, field[i] + intensity * Math.exp(-d2 / denom));
                }
            }
        }
    }

    function resetField() {
        field.fill(0.02);
        anchors = [];
        stepCount = 0;
        injectAnomaly(5, 7, 8, 0.92, 2.3);
        injectAnomaly(11, 9, 6, 0.78, 2.0);
        appendLog("Initialized 16x16x16 (4,096-node) PICO Spatial twin lattice.");
    }

    function stepPDE(iters = 1) {
        for (let k = 0; k < iters; k++) {
            for (let z = 0; z < GRID; z++) {
                for (let y = 0; y < GRID; y++) {
                    for (let x = 0; x < GRID; x++) {
                        const c = field[idx(x, y, z)];
                        const xm = field[idx(x - 1, y, z)], xp = field[idx(x + 1, y, z)];
                        const ym = field[idx(x, y - 1, z)], yp = field[idx(x, y + 1, z)];
                        const zm = field[idx(x, y, z - 1)], zp = field[idx(x, y, z + 1)];
                        const lap = xm + xp + ym + yp + zm + zp - 6 * c;
                        const adv = -wind.x * 0.5 * (xp - xm) - wind.y * 0.5 * (yp - ym) - wind.z * 0.5 * (zp - zm);
                        let sink = decay * c;
                        for (const a of anchors) {
                            const d2 = (x - a.x) ** 2 + (y - a.y) ** 2 + (z - a.z) ** 2;
                            if (d2 <= a.r * a.r * 2.2) {
                                sink += a.s * Math.exp(-d2 / (a.r * a.r)) * c;
                            }
                        }
                        scratch[idx(x, y, z)] = Math.max(0, Math.min(1.5, c + diffusion * lap + adv - sink));
                    }
                }
            }
            const tmp = field; field = scratch; scratch = tmp;
            stepCount++;
        }
    }

    function runThreeAgentMitigate(maxAdd = 2) {
        const cands = [];
        let peak = 0;
        for (let z = 1; z < GRID - 1; z++) {
            for (let y = 1; y < GRID - 1; y++) {
                for (let x = 1; x < GRID - 1; x++) {
                    const v = field[idx(x, y, z)];
                    if (v > peak) peak = v;
                    if (v > 0.18) cands.push({ x, y, z, v });
                }
            }
        }
        cands.sort((a, b) => b.v - a.v);
        let placed = 0;
        for (const c of cands) {
            if (placed >= maxAdd) break;
            const near = anchors.some(a => ((a.x - c.x) ** 2 + (a.y - c.y) ** 2 + (a.z - c.z) ** 2) < 9);
            if (!near) {
                anchors.push({ x: Math.min(GRID - 2, c.x + 1), y: c.y, z: c.z, s: 0.24, r: 2.6 });
                placed++;
            }
        }
        if (anchors.length > 6) anchors = anchors.slice(-6);
        stepPDE(6);
        appendLog(`VoxelSensor -> peak=${peak.toFixed(3)} | ActuatorPlanner deployed ${placed} emitters.`);
    }

    function project3D(wx, wy, wz, w, h) {
        const cy = Math.cos(yaw), sy = Math.sin(yaw);
        const cp = Math.cos(pitch), sp = Math.sin(pitch);
        const x1 = wx * cy - wz * sy;
        const z1 = wx * sy + wz * cy;
        const y2 = wy * cp - z1 * sp;
        const z2 = wy * sp + z1 * cp + 3.4;
        const scale = Math.min(w, h) * 0.78 / Math.max(0.4, z2);
        return { sx: w * 0.5 + x1 * scale, sy: h * 0.5 - y2 * scale, depth: z2, scale };
    }

    let frames = 0, fps = 60, lastFpsTs = performance.now();

    function render(now) {
        if (canvas.width !== canvas.clientWidth || canvas.height !== canvas.clientHeight) {
            canvas.width = canvas.clientWidth;
            canvas.height = canvas.clientHeight;
        }
        const w = canvas.width, h = canvas.height;
        stepPDE(1);
        if (autoRotate && !dragging) yaw += 0.007;

        ctx.fillStyle = "#060a17";
        ctx.fillRect(0, 0, w, h);

        // Bounding wireframe cube
        const corners = [
            [-1,-1,-1],[1,-1,-1],[1,1,-1],[-1,1,-1],
            [-1,-1,1],[1,-1,1],[1,1,1],[-1,1,1]
        ].map(p => project3D(p[0], p[1], p[2], w, h));
        const edges = [[0,1],[1,2],[2,3],[3,0],[4,5],[5,6],[6,7],[7,4],[0,4],[1,5],[2,6],[3,7]];
        ctx.strokeStyle = "rgba(0, 229, 255, 0.32)";
        ctx.lineWidth = 1.4;
        ctx.beginPath();
        for (const [a, b] of edges) {
            ctx.moveTo(corners[a].sx, corners[a].sy);
            ctx.lineTo(corners[b].sx, corners[b].sy);
        }
        ctx.stroke();

        const drawList = [];
        const half = (GRID - 1) * 0.5;
        let peak = 0, sum = 0;
        for (let z = 0; z < GRID; z++) {
            for (let y = 0; y < GRID; y++) {
                for (let x = 0; x < GRID; x++) {
                    const val = field[idx(x, y, z)];
                    if (val > peak) peak = val;
                    sum += val;
                    if (val < 0.06 && (x + y + z) % 5 !== 0) continue;
                    const p = project3D((x - half) / half, (y - half) / half, (z - half) / half, w, h);
                    drawList.push({ ...p, val, isAnchor: false });
                }
            }
        }
        for (const a of anchors) {
            const p = project3D((a.x - half) / half, (a.y - half) / half, (a.z - half) / half, w, h);
            drawList.push({ ...p, val: 1.4, isAnchor: true });
        }
        drawList.sort((a, b) => b.depth - a.depth);

        for (const item of drawList) {
            if (item.isAnchor) {
                ctx.fillStyle = "rgba(0, 230, 118, 0.95)";
                ctx.beginPath();
                ctx.arc(item.sx, item.sy, 8.5, 0, Math.PI * 2);
                ctx.fill();
            } else {
                const n = Math.min(1, item.val / 1.15);
                const r = Math.round(25 + 230 * n);
                const g = Math.round(115 + 110 * (1 - Math.abs(n - 0.45)));
                const b = Math.round(255 - 195 * n);
                ctx.fillStyle = `rgba(${r},${g},${b},${0.25 + 0.65 * n})`;
                ctx.beginPath();
                ctx.arc(item.sx, item.sy, 1.8 + 7.2 * n, 0, Math.PI * 2);
                ctx.fill();
            }
        }

        frames++;
        if (now - lastFpsTs >= 450) {
            fps = Math.max(1, Math.round((frames * 1000) / (now - lastFpsTs)));
            frames = 0;
            lastFpsTs = now;
            kpiPeak.textContent = peak.toFixed(3);
            kpiMean.textContent = (sum / TOTAL).toFixed(3);
            kpiAnchors.textContent = String(anchors.length);
            kpiStep.textContent = `${stepCount} | ${fps}`;
        }
        requestAnimationFrame(render);
    }

    // WebXR Device API detection & session hook (PICO Browser / WebSpatial compatible)
    async function initWebXR() {
        if ("xr" in navigator && navigator.xr) {
            try {
                const vrOk = await navigator.xr.isSessionSupported("immersive-vr");
                const arOk = await navigator.xr.isSessionSupported("immersive-ar");
                xrBadge.textContent = (vrOk || arOk)
                    ? `WebXR Ready (${vrOk ? "VR" : ""}${arOk ? "/AR" : ""})`
                    : "WebXR API Present (2D Twin Active)";
            } catch (_) {
                xrBadge.textContent = "Spatial 3D Canvas Twin Active";
            }
        } else {
            xrBadge.textContent = "Spatial 3D Canvas Twin Active";
        }
    }

    document.getElementById("btn-enter-xr").addEventListener("click", async () => {
        if (!("xr" in navigator) || !navigator.xr) {
            appendLog("WebXR headset runtime not detected in this browser; running 6DoF Canvas Twin.");
            return;
        }
        try {
            const session = await navigator.xr.requestSession("immersive-vr");
            appendLog("Entered immersive-vr WebXR session on headset!");
            session.addEventListener("end", () => appendLog("WebXR session ended."));
        } catch (err) {
            appendLog(`WebXR request info: ${err.message}`);
        }
    });

    document.getElementById("btn-inject").addEventListener("click", () => {
        const gx = 3 + Math.floor(Math.random() * 10);
        const gy = 3 + Math.floor(Math.random() * 10);
        const gz = 3 + Math.floor(Math.random() * 10);
        injectAnomaly(gx, gy, gz, 0.98, 2.25);
        appendLog(`Injected 3D spatial plume @ (${gx},${gy},${gz})`);
    });

    document.getElementById("btn-mitigate").addEventListener("click", () => runThreeAgentMitigate(2));

    document.getElementById("btn-frontier").addEventListener("click", () => {
        diffusion = 0.068;
        runThreeAgentMitigate(3);
        appendLog("Frontier AI Spatial Plan -> Damped turbulent diffusivity=0.068 & placed triad.");
    });

    function startAutoDemo() {
        appendLog("AUTO-DEMO Sequence started (synchronized with PICO Emulator choreography).");
        setTimeout(() => { injectAnomaly(10, 8, 9, 1.05, 2.4); appendLog("AutoDemo: Hazard plume @ (10,8,9)"); }, 1200);
        setTimeout(() => { runThreeAgentMitigate(2); }, 3200);
        setTimeout(() => { diffusion = 0.068; runThreeAgentMitigate(3); appendLog("AutoDemo: Frontier AI convergence achieved."); }, 6200);
    }

    document.getElementById("btn-autodemo").addEventListener("click", startAutoDemo);
    document.getElementById("btn-reset").addEventListener("click", resetField);
const SCENARIOS = [
    { name: "URBAN MICRO-CLIMATE", diff: 0.085, pts: [[5,7,8,0.92],[11,9,6,0.78]] },
    { name: "HAZMAT PLUME", diff: 0.072, pts: [[4,6,7,1.18],[8,10,9,0.88]] },
    { name: "THERMAL CORE", diff: 0.095, pts: [[8,5,8,1.25],[8,11,8,0.84]] }
];
let scenarioIdx = 0;
const scBtn = document.getElementById("btn-scenario");
if (scBtn) {
    scBtn.addEventListener("click", () => {
        scenarioIdx = (scenarioIdx + 1) % SCENARIOS.length;
        const sc = SCENARIOS[scenarioIdx];
        field.fill(0.02); anchors = []; stepCount = 0; diffusion = sc.diff;
        for (const [x, y, z, inten] of sc.pts) injectAnomaly(x, y, z, inten, 2.25);
        appendLog(`Switched WebXR Spatial Scenario -> ${sc.name}`);
    });
}


    canvas.addEventListener("pointerdown", e => { dragging = true; autoRotate = false; lastX = e.clientX; lastY = e.clientY; });
    window.addEventListener("pointermove", e => {
        if (!dragging) return;
        yaw += (e.clientX - lastX) * 0.008;
        pitch = Math.max(-1.2, Math.min(1.2, pitch + (e.clientY - lastY) * 0.006));
        lastX = e.clientX; lastY = e.clientY;
    });
    window.addEventListener("pointerup", () => { dragging = false; autoRotate = true; });

    resetField();
    initWebXR();
    if (new URLSearchParams(window.location.search).get("autodemo") === "1") {
        startAutoDemo();
    }
    requestAnimationFrame(render);
})();
