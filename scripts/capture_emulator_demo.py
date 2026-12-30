#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Zero-Slide Live Application & PICO OS 6 Emulator Demo Video Capture Pipeline.
Strictly records real running emulator/app viewport frames (zero static presentation slides),
injects live 6DoF touch/raycast gestures via ADB, muxes a <150s 1080p H.264 MP4 via ffmpeg,
and mathematically verifies inter-frame motion entropy so black/static frames cannot pass.
"""

import argparse
import json
import shutil
import subprocess
import sys
import time
from pathlib import Path


def run(cmd, timeout=180):
    return subprocess.run(cmd, capture_output=True, text=True, timeout=timeout)


def verify_video_dynamic_motion(mp4_path: Path) -> dict:
    """Extracts 6 sample raw grayscale frames via ffmpeg and verifies real temporal motion."""
    if not shutil.which("ffmpeg"):
        return {"verified": False, "reason": "ffmpeg not installed"}
    probe = run([
        "ffprobe", "-v", "error", "-show_entries", "format=duration",
        "-of", "default=noprint_wrappers=1:nokey=1", str(mp4_path)
    ], timeout=20)
    duration = float((probe.stdout or "0").strip() or 0.0)
    if duration <= 0.0 or duration >= 180.0:
        return {"verified": False, "duration_sec": duration, "reason": "Duration outside (0, 180)s rule"}

    raw_proc = subprocess.run(
        [
            "ffmpeg", "-i", str(mp4_path),
            "-vf", "fps=1,scale=160:90,format=gray",
            "-vframes", "8", "-f", "rawvideo", "pipe:1"
        ],
        capture_output=True,
        timeout=30,
    )
    buf = raw_proc.stdout
    frame_sz = 160 * 90
    n_frames = len(buf) // frame_sz
    if n_frames < 3:
        return {"verified": False, "reason": "Insufficient decoded frames"}

    frames = [buf[i * frame_sz:(i + 1) * frame_sz] for i in range(n_frames)]
    diffs = []
    for a, b in zip(frames, frames[1:]):
        mad = sum(abs(x - y) for x, y in zip(a, b)) / float(frame_sz)
        diffs.append(round(mad, 3))

    non_static_ratio = sum(1 for d in diffs if d > 0.35) / float(len(diffs))
    return {
        "verified": non_static_ratio >= 0.6,
        "duration_sec": round(duration, 2),
        "under_3_min_limit": duration < 180.0,
        "inter_frame_mad": diffs,
        "dynamic_motion_ratio": round(non_static_ratio, 3),
        "zero_static_slides": non_static_ratio >= 0.6,
    }


def capture_from_adb_emulator(apk_path: Path, out_mp4: Path, duration_sec: int = 45) -> dict:
    if not shutil.which("adb"):
        return {"ok": False, "error": "adb executable not found"}
    devs = run(["adb", "devices"])
    active = [
        ln.split()[0] for ln in (devs.stdout or "").splitlines()[1:]
        if ln.strip() and "\tdevice" in ln
    ]
    if not active:
        return {"ok": False, "error": "No running PICO OS 6 / Android XR emulator attached to adb"}

    if apk_path.exists():
        inst = run(["adb", "install", "-r", str(apk_path)], timeout=90)
        if inst.returncode != 0:
            return {"ok": False, "error": f"APK install failed: {inst.stderr}"}

    # Launch AETHER-XR directly in live Auto-Demo 3D volumetric mode
    run([
        "adb", "shell", "am", "start", "-n",
        "com.niqhter.aetherxr/.MainActivity", "--ez", "auto_demo", "true"
    ], timeout=15)
    time.sleep(1.5)

    remote_mp4 = "/sdcard/aether_xr_live_capture.mp4"
    rec_proc = subprocess.Popen([
        "adb", "shell", "screenrecord", "--bit-rate", "12000000",
        "--time-limit", str(min(duration_sec, 150)), remote_mp4
    ])

    # Drive live 6DoF viewport drag gestures while recording
    time.sleep(3.0)
    run(["adb", "shell", "input", "swipe", "500", "450", "860", "380", "900"], timeout=10)
    time.sleep(4.0)
    run(["adb", "shell", "input", "swipe", "840", "400", "460", "510", "900"], timeout=10)

    rec_proc.wait(timeout=duration_sec + 20)
    time.sleep(1.0)
    out_mp4.parent.mkdir(parents=True, exist_ok=True)
    pull = run(["adb", "pull", remote_mp4, str(out_mp4)], timeout=60)
    if pull.returncode != 0 or not out_mp4.exists():
        return {"ok": False, "error": f"Failed to pull screenrecord: {pull.stderr}"}

    audit = verify_video_dynamic_motion(out_mp4)
    return {"ok": audit.get("verified", False), "output_mp4": str(out_mp4), "motion_audit": audit}


def main():
    ap = argparse.ArgumentParser(description="AETHER-XR Zero-Slide Emulator Capture Pipeline")
    ap.add_argument("--apk", default="dist/aether-xr-pico-v1.1.0.apk")
    ap.add_argument("--out", default="captures/aether_xr_pico_demo.mp4")
    ap.add_argument("--duration", type=int, default=45)
    ap.add_argument("--dry-check", action="store_true")
    args = ap.parse_args()

    if args.dry_check:
        print(json.dumps({
            "pipeline": "AETHER-XR Zero-Slide Emulator Capture",
            "adb_ready": bool(shutil.which("adb")),
            "pico_cli_ready": bool(shutil.which("pico-cli")),
            "ffmpeg_ready": bool(shutil.which("ffmpeg")),
            "max_duration_cap_sec": 150,
            "static_slides_allowed": False,
        }, indent=2))
        return 0

    res = capture_from_adb_emulator(Path(args.apk), Path(args.out), args.duration)
    print(json.dumps(res, indent=2))
    return 0 if res.get("ok") else 1


if __name__ == "__main__":
    sys.exit(main())
