#!/usr/bin/env python3
"""Bake @2x transparent light/dark WebP sprites for zoomed isometric SVG scenes.

Eliminates CSS transform:scale() GPU tile eviction on complex inline SVGs while
preserving exact scenes.css light/dark tokens and 100% CSP img-src 'self' safety.
"""

from __future__ import annotations

import subprocess
import sys
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SITE = ROOT / "release" / "marketing-homepage"
OUT = SITE / "assets" / "baked"
CHROME = "/usr/bin/google-chrome"

SPECS = [
    ("sender-block", "assets/scenes/scene-01b-sender-block.svg", 1280, 820, 2),
    ("iso-home", "assets/scenes/scene-04b-iso-home.svg", 1100, 840, 2),
    ("iso-room", "assets/scenes/scene-05-iso-room.svg", 1400, 840, 2),
]


def capture_pngs() -> None:
    from playwright.sync_api import sync_playwright

    OUT.mkdir(parents=True, exist_ok=True)
    srv = subprocess.Popen(
        [sys.executable, "-m", "http.server", "18911", "--bind", "127.0.0.1"],
        cwd=SITE,
        stdout=subprocess.DEVNULL,
        stderr=subprocess.DEVNULL,
    )
    time.sleep(0.4)
    try:
        with sync_playwright() as p:
            browser = p.chromium.launch(executable_path=CHROME)
            for scheme in ("light", "dark"):
                for name, rel_svg, w, h, dpr in SPECS:
                    ctx = browser.new_context(
                        viewport={"width": w, "height": h},
                        device_scale_factor=dpr,
                        color_scheme=scheme,
                    )
                    page = ctx.new_page()
                    page.goto("http://127.0.0.1:18911/", wait_until="domcontentloaded")
                    page.evaluate(
                        """async ({ relSvg, w, h }) => {
                          const resp = await fetch('/' + relSvg);
                          const txt = (await resp.text())
                            .replace(/<style\\b[^>]*>[\\s\\S]*?<\\/style>/gi, '')
                            .replace(/\\sstyle=(?:"[^"]*"|'[^']*')/gi, '');
                          const doc = new DOMParser().parseFromString(txt, 'image/svg+xml');
                          const svg = doc.documentElement;
                          svg.setAttribute('width', String(w));
                          svg.setAttribute('height', String(h));
                          svg.style.width = w + 'px';
                          svg.style.height = h + 'px';
                          svg.style.display = 'block';
                          document.documentElement.style.background = 'transparent';
                          document.body.style.background = 'transparent';
                          document.body.style.margin = '0';
                          document.body.style.overflow = 'hidden';
                          document.body.replaceChildren(document.importNode(svg, true));
                        }""",
                        {"relSvg": rel_svg, "w": w, "h": h},
                    )
                    page.wait_for_timeout(120)
                    page.screenshot(path=str(OUT / f"{name}-{scheme}.png"), omit_background=True)
                    ctx.close()
                    print(f"CAPTURED {name}-{scheme}.png")
            browser.close()
    finally:
        srv.terminate()
        srv.wait(timeout=5)


def encode_webps() -> None:
    from PIL import Image

    for png in sorted(OUT.glob("*.png")):
        im = Image.open(png).convert("RGBA")
        out_path = png.with_suffix(".webp")
        im.save(out_path, "WEBP", quality=90, method=6)
        png.unlink()
        print(f"BAKED {out_path.name}: {im.size} ({out_path.stat().st_size:,} bytes)")


def main() -> int:
    mode = sys.argv[1] if len(sys.argv) > 1 else "--all"
    if mode in ("--capture", "--all"):
        capture_pngs()
    if mode in ("--encode", "--all"):
        encode_webps()
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
