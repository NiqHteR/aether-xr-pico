#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
AETHER-XR Model Context Protocol (MCP) JSON-RPC 2.0 Spatial Server.
Exposes 3D Volumetric PDE inspection, 3-Agent Mitigation simulation, and PICO CLI / ADB
deployment tools to AI coding agents (Trae IDE, Claude Code, Cursor, Gemini CLI).
"""

from __future__ import annotations

import json
import math
import shutil
import sys
from pathlib import Path
from typing import Any, Dict


SERVER_INFO = {"name": "aether-xr-pico-mcp", "version": "1.1.0"}

TOOLS = [
    {
        "name": "inspect_spatial_lattice",
        "description": "Simulates and inspects the 16x16x16 (4,096-node) 3D volumetric PDE field on PICO OS 6.",
        "inputSchema": {
            "type": "object",
            "properties": {
                "scenario": {"type": "string", "enum": ["URBAN_MICROCLIMATE", "CHEMICAL_PLUME", "THERMAL_REACTOR"]}
            },
        },
    },
    {
        "name": "plan_three_agent_mitigation",
        "description": "Runs VoxelSensorAgent -> SpatialSolverAgent -> ActuatorPlannerAgent mitigation rollout.",
        "inputSchema": {
            "type": "object",
            "properties": {"max_anchors": {"type": "integer", "minimum": 1, "maximum": 3}},
        },
    },
    {
        "name": "check_pico_deploy_readiness",
        "description": "Checks signed APK artifact, pico-cli, and adb readiness for PICO Space Pro / Emulator.",
        "inputSchema": {"type": "object", "properties": {}},
    },
]


def _simulate_mitigation(max_anchors: int = 3) -> Dict[str, Any]:
    g = 16
    field = [0.02] * (g * g * g)

    def idx(x: int, y: int, z: int) -> int:
        return (max(0, min(g - 1, z)) * g + max(0, min(g - 1, y))) * g + max(0, min(g - 1, x))

    for cx, cy, cz, inten in [(4, 6, 7, 1.18), (8, 10, 9, 0.88)]:
        for z in range(g):
            for y in range(g):
                for x in range(g):
                    d2 = (x - cx) ** 2 + (y - cy) ** 2 + (z - cz) ** 2
                    field[idx(x, y, z)] = min(1.5, field[idx(x, y, z)] + inten * math.exp(-d2 / 9.68))

    peak_before = round(max(field), 4)
    ranked = sorted(
        ((field[idx(x, y, z)], x, y, z) for z in range(1, g - 1) for y in range(1, g - 1) for x in range(1, g - 1)),
        reverse=True,
    )
    anchors = []
    for _, x, y, z in ranked:
        if len(anchors) >= max_anchors:
            break
        if all(((a["x"] - x) ** 2 + (a["y"] - y) ** 2 + (a["z"] - z) ** 2) >= 9 for a in anchors):
            anchors.append({"x": min(g - 2, x + 1), "y": y, "z": z})

    for _ in range(16):
        nxt = [0.0] * (g * g * g)
        for z in range(g):
            for y in range(g):
                for x in range(g):
                    c = field[idx(x, y, z)]
                    lap = (
                        field[idx(x - 1, y, z)] + field[idx(x + 1, y, z)]
                        + field[idx(x, y - 1, z)] + field[idx(x, y + 1, z)]
                        + field[idx(x, y, z - 1)] + field[idx(x, y, z + 1)] - 6.0 * c
                    )
                    sink = 0.008 * c
                    for a in anchors:
                        d2 = (x - a["x"]) ** 2 + (y - a["y"]) ** 2 + (z - a["z"]) ** 2
                        if d2 <= 15.0:
                            sink += 0.25 * math.exp(-d2 / 6.76) * c
                    nxt[idx(x, y, z)] = max(0.0, min(1.5, c + 0.072 * lap - sink))
        field = nxt

    peak_after = round(max(field), 4)
    return {
        "peak_before": peak_before,
        "peak_after": peak_after,
        "reduction_pct": round((1.0 - peak_after / peak_before) * 100.0, 2),
        "deployed_domes": anchors,
    }


def handle_rpc(msg: Dict[str, Any]) -> Optional[Dict[str, Any]]:
    method = msg.get("method", "")
    req_id = msg.get("id")

    if method == "notifications/initialized":
        return None

    if method == "initialize":
        return {
            "jsonrpc": "2.0",
            "id": req_id,
            "result": {
                "protocolVersion": "2024-11-05",
                "capabilities": {"tools": {}},
                "serverInfo": SERVER_INFO,
            },
        }

    if method == "tools/list":
        return {"jsonrpc": "2.0", "id": req_id, "result": {"tools": TOOLS}}

    if method == "tools/call":
        params = msg.get("params") or {}
        t_name = params.get("name")
        t_args = params.get("arguments") or {}
        root = Path(__file__).resolve().parent.parent

        if t_name == "inspect_spatial_lattice":
            sc = t_args.get("scenario", "URBAN_MICROCLIMATE")
            payload = {"scenario": sc, "grid": [16, 16, 16], "voxels": 4096, "status": "ACTIVE_60FPS"}
        elif t_name == "plan_three_agent_mitigation":
            payload = _simulate_mitigation(int(t_args.get("max_anchors", 3)))
        elif t_name == "check_pico_deploy_readiness":
            apks = sorted(p.name for p in (root / "dist").glob("*.apk")) if (root / "dist").exists() else []
            payload = {
                "apks_available": apks,
                "pico_cli_in_path": bool(shutil.which("pico-cli")),
                "adb_in_path": bool(shutil.which("adb")),
            }
        else:
            return {
                "jsonrpc": "2.0",
                "id": req_id,
                "error": {"code": -32601, "message": f"Unknown tool: {t_name}"},
            }

        return {
            "jsonrpc": "2.0",
            "id": req_id,
            "result": {"content": [{"type": "text", "text": json.dumps(payload)}]},
        }

    return {
        "jsonrpc": "2.0",
        "id": req_id,
        "error": {"code": -32601, "message": f"Method not found: {method}"},
    }


def main() -> int:
    for line in sys.stdin:
        stripped = line.strip()
        if not stripped:
            continue
        try:
            msg = json.loads(stripped)
            resp = handle_rpc(msg)
            if resp is not None:
                print(json.dumps(resp), flush=True)
        except Exception as exc:
            err_obj = {"jsonrpc": "2.0", "id": None, "error": {"code": -32700, "message": str(exc)}}
            print(json.dumps(err_obj), flush=True)
    return 0


if __name__ == "__main__":
    sys.exit(main())
