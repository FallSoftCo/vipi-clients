#!/usr/bin/env python3
"""Drive the existing Google voice-download UI on a dedicated Android emulator."""

import argparse
import json
import os
from pathlib import Path
import re
import subprocess
import time
import xml.etree.ElementTree as ET

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("revision", nargs="?", default="001")
parser.add_argument("--adb", default=os.environ.get("VIPI_ADB", "adb"))
parser.add_argument(
    "--serial",
    default=os.environ.get("VIPI_ANDROID_SERIAL"),
    help="Dedicated Android emulator serial (or set VIPI_ANDROID_SERIAL)",
)
parser.add_argument("--output", type=Path, default=None)
args = parser.parse_args()
if not args.serial:
    raise SystemExit("Pass --serial <emulator-serial> or set VIPI_ANDROID_SERIAL.")
assert args.revision.isdigit() and len(args.revision) == 3
adb = [args.adb, "-s", args.serial]


def shell(*cmd):
    return subprocess.check_output(adb + ["shell", *cmd], text=True, timeout=45)


assert "sdk_gphone" in shell("getprop", "ro.product.model")


def nodes():
    shell("uiautomator", "dump", "/sdcard/vipi-voice-ui.xml")
    return list(ET.fromstring(shell("cat", "/sdcard/vipi-voice-ui.xml")).iter("node"))


def label(node):
    return node.get("text") or node.get("content-desc") or ""


def has_voices(page):
    return any(re.fullmatch(r"Voice [IVX]+", label(n)) for n in page)


def tap(node):
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds")))
    shell("input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2))


targets = [
    "Arabic",
    "Chinese (China)",
    "English (United States)",
    "French (France)",
    "German (Germany)",
    "Italian (Italy)",
    "Japanese (Japan)",
    "Korean (South Korea)",
    "Portuguese (Brazil)",
    "Spanish (Spain)",
]
receipt = []
root = Path(__file__).resolve().parents[1]
path = args.output or (
    root / "artifacts" / f"android-voice-downloads-{args.revision}.json"
)
path.parent.mkdir(parents=True, exist_ok=True)
# Caller has the voice language list open. If a single-language page is open,
# return one level, rather than launching another unrelated activity.
current = nodes()
if any(label(n) == "Delete voice pack" for n in current) or has_voices(current):
    shell("input", "keyevent", "4")
for _ in range(10):
    shell("input", "swipe", "540", "600", "540", "2200", "150")
for target in targets:
    found = None
    for _ in range(18):
        current = nodes()
        found = next((n for n in current if label(n) == target), None)
        if found is not None:
            break
        # A slow, overlapping scroll avoids flinging past a language row.
        shell("input", "swipe", "540", "2000", "540", "1100", "700")
    if found is None:
        receipt.append(
            {
                "language": target,
                "status": "not_found",
                "visible": [label(n) for n in current if label(n)],
            }
        )
        path.write_text(json.dumps(receipt, indent=2))
        print(json.dumps(receipt[-1]), flush=True)
        raise SystemExit(1)
    tap(found)
    page = nodes()
    download = next((n for n in page if label(n) == "Download voice pack"), None)
    if download is not None:
        tap(download)
    deadline = time.monotonic() + 90
    while time.monotonic() < deadline:
        page = nodes()
        if any(label(n) == "Delete voice pack" for n in page) or has_voices(page):
            break
        time.sleep(1)
    else:
        raise RuntimeError("Voice download did not complete: " + target)
    receipt.append(
        {
            "language": target,
            "status": "available_in_native_voice_ui",
            "download_requested": download is not None,
        }
    )
    path.write_text(json.dumps(receipt, indent=2))
    print(json.dumps(receipt[-1]), flush=True)
    shell("input", "keyevent", "4")
