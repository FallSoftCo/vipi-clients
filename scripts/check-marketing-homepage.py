#!/usr/bin/env python3
"""Anti-AI-slop + causal Playwright gate for Vipi's 13-beat Powers-of-Ten scroll film."""

from __future__ import annotations

import json
import re
import subprocess
import sys
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SITE = ROOT / "release" / "marketing-homepage"
INDEX = SITE / "index.html"
CSS = SITE / "home.css"
JS = SITE / "home.js"
ENGINE = SITE / "film-engine.js"
GLOBE = SITE / "globe-renderer.js"

CHROME_CANDIDATES = [
    "/usr/bin/google-chrome",
    "/home/ai/.cache/ms-playwright/chromium-1255/chrome-linux64/chrome",
    "/home/ai/.cache/ms-playwright/chromium-1217/chrome-linux64/chrome",
]

BANNED_JARGON = re.compile(
    r"\b(?:LUFS|DSP|DTLS-SRTP|X3DH|Double Ratchet|Bergamot|ML Kit|Opus)\b|\.vpack\b",
    re.I,
)
BANNED_EMOJI = re.compile(r"[✨🔒🎙🔊🛡⚓]")
BANNED_EXCHANGE_COPY = re.compile(
    r"\b(?:learn theirs|chat in your language\.\s*learn theirs|language exchange|language partner|pen pal|immersion off)\b",
    re.I,
)
BANNED_FAKE_MODE = re.compile(r"\bMedium\b")


def static_checks() -> list[str]:
    errors: list[str] = []
    html = INDEX.read_text(encoding="utf-8")
    css = CSS.read_text(encoding="utf-8")
    for p in (JS, ENGINE, GLOBE):
        lines = len(p.read_text(encoding="utf-8").splitlines())
        if lines >= 500:
            errors.append(f"{p.name}: {lines} LOC >= 500 LOC limit")
    html_vis = re.sub(r"<!--.*?-->|<script.*?</script>|<style.*?</style>", "", html, flags=re.S)
    for name, txt in [("index.html", html_vis), ("home.css", css), ("home.js", JS.read_text()), ("film-engine.js", ENGINE.read_text())]:
        if m := BANNED_JARGON.findall(txt):
            errors.append(f"{name}: banned jargon: {sorted(set(m))}")
        if m := BANNED_EMOJI.findall(txt):
            errors.append(f"{name}: banned emoji chrome: {sorted(set(m))}")
    if m := BANNED_EXCHANGE_COPY.findall(html_vis):
        errors.append(f"index.html: banned exchange/fake-mode copy: {sorted(set(m))}")
    if BANNED_FAKE_MODE.search(html_vis) or BANNED_FAKE_MODE.search(ENGINE.read_text()):
        errors.append("fake 'Medium' immersion mode found")
    if "gradient(" in css.lower():
        errors.append("home.css: CSS gradients are banned")
    world = SITE / "assets" / "world-countries.json"
    if not world.exists():
        errors.append("assets/world-countries.json missing")
    else:
        data = json.loads(world.read_text(encoding="utf-8"))
        if len(data.get("c", [])) < 150:
            errors.append(f"world-countries.json too small: {len(data.get('c', []))} countries")
    return errors


def find_chrome() -> str | None:
    for path in CHROME_CANDIDATES:
        if Path(path).exists():
            return path
    return None


def runtime_checks() -> tuple[list[str], dict]:
    errors: list[str] = []
    report: dict = {}
    try:
        from playwright.sync_api import sync_playwright
    except ImportError as exc:
        return [f"Playwright unavailable: {exc}"], report
    chrome = find_chrome()
    srv = subprocess.Popen(
        [sys.executable, "-m", "http.server", "18893", "--bind", "127.0.0.1"],
        cwd=SITE,
        stdout=subprocess.DEVNULL,
        stderr=subprocess.DEVNULL,
    )
    time.sleep(0.4)
    try:
        with sync_playwright() as p:
            browser = p.chromium.launch(**({"executable_path": chrome} if chrome else {}))
            for label, vw, vh, ua in [
                ("desktop", 1440, 900, None),
                ("mobile", 390, 844, "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X)"),
            ]:
                kw = {"viewport": {"width": vw, "height": vh}}
                if ua:
                    kw["user_agent"] = ua
                page = browser.new_page(**kw)
                errs: list[str] = []
                page.on("console", lambda m: errs.append(m.text) if m.type == "error" else None)
                page.on("pageerror", lambda e: errs.append(str(e)))
                page.goto("http://127.0.0.1:18893/?hero=0&snap=1", wait_until="networkidle")
                page.wait_for_timeout(350)
                if page.locator("#headline").inner_text().strip() != "Fluency with friends.":
                    errors.append(f"{label}: H1 must be 'Fluency with friends.'")
                if page.locator('.language-grid a[href^="/learn/"]').count() != 55:
                    errors.append(f"{label}: expected 55 /learn/ links")
                span = page.evaluate("() => document.getElementById('film-runway').offsetHeight - document.getElementById('film-stage').offsetHeight")
                states = {}
                for frac in [0.00, 0.055, 0.12, 0.165, 0.285, 0.358, 0.415, 0.488, 0.648, 0.725, 0.865, 0.925, 0.99]:
                    page.evaluate(f"window.scrollTo(0, {int(span * frac)})")
                    page.wait_for_timeout(180 if frac >= 0.95 else 110)
                    states[frac] = page.evaluate("""() => {
                      const pf = document.querySelector('#main-photo-frame')?.getBoundingClientRect();
                      const dm = document.getElementById('pc-dm');
                      const grp = document.getElementById('pc-group');
                      return {
                        typed: document.getElementById('f-mom-typed').textContent,
                        rec: document.getElementById('f-rec-bubble').textContent,
                        brain: parseFloat(getComputedStyle(document.getElementById('brain-profile-solid')).opacity),
                        halo: parseFloat(getComputedStyle(document.getElementById('brain-halo-grp')).opacity),
                        pHomeVis: getComputedStyle(document.getElementById('p-home')).visibility,
                        pCityVis: getComputedStyle(document.getElementById('p-city')).visibility,
                        isoCityTf: document.getElementById('iso-city-rig').style.transform,
                        dmTf: dm ? dm.style.transform : '',
                        grpTf: grp ? grp.style.transform : '',
                        composeTf: document.getElementById('pc-maya').style.transform,
                        tableTf: document.getElementById('main-photo-frame').style.transform,
                        libroOp: parseFloat(getComputedStyle(document.querySelector('.f-obj-tag--book')).opacity),
                        tag: parseFloat(getComputedStyle(document.querySelector('.f-obj-tag--coffee')).opacity),
                        pfCenterDelta: pf ? Math.abs((pf.left + pf.width / 2) - window.innerWidth / 2) : 999,
                        pfBottom: pf ? pf.bottom : 0,
                        ctaTop: document.querySelector('#finale-cta h2')?.getBoundingClientRect().top ?? 9999,
                        gatherBottom: document.querySelector('.gather-row')?.getBoundingClientRect().bottom ?? 0,
                        fab: document.getElementById('download-fab').classList.contains('is-shown'),
                        overflow: document.documentElement.scrollWidth > window.innerWidth,
                        broken: [...document.querySelectorAll('img')].filter(i => i.naturalWidth === 0 && i.getAttribute('loading') !== 'lazy').map(i => i.src),
                      };
                    }""")
                if "rotateX(" not in states[0.055]["composeTf"]:
                    errors.append(f"{label}: compose phone did not tilt isometrically at p=0.055: {states[0.055]['composeTf']}")
                if not states[0.12]["typed"]:
                    errors.append(f"{label}: typing did not start by p=0.12")
                if "scale(1)" in states[0.165]["composeTf"] or "translate3d" not in states[0.165]["composeTf"]:
                    errors.append(f"{label}: compose phone did not shrink/move to NYC pin at p=0.165: {states[0.165]['composeTf']}")
                if "rotateX(" not in states[0.358]["isoCityTf"] or "rotateZ(" not in states[0.358]["isoCityTf"]:
                    errors.append(f"{label}: city map did not tilt isometrically at p=0.358: {states[0.358]['isoCityTf']}")
                if states[0.415]["pHomeVis"] != "visible":
                    errors.append(f"{label}: portal home window not visible at p=0.415")
                for after in (0.488, 0.648, 0.865, 0.99):
                    if states[after]["pHomeVis"] != "hidden" or states[after]["pCityVis"] != "hidden":
                        errors.append(f"{label}: sticky portal ghost at p={after} (home={states[after]['pHomeVis']}, city={states[after]['pCityVis']})")
                if "コーヒー" not in states[0.488]["rec"]:
                    errors.append(f"{label}: translation did not show コーヒー at p=0.488")
                if states[0.648]["brain"] < 0.95 or states[0.648]["halo"] < 0.90:
                    errors.append(f"{label}: brain glow too low at p=0.648: solid={states[0.648]['brain']}, halo={states[0.648]['halo']}")
                if states[0.725]["dmTf"] == states[0.725]["grpTf"] or "%" not in states[0.725]["dmTf"]:
                    errors.append(f"{label}: DM/Group push-nav did not displace horizontally at p=0.725")
                if not states[0.285]["fab"] or states[0.99]["fab"]:
                    errors.append(f"{label}: FAB visibility wrong (mid={states[0.285]['fab']}, end={states[0.99]['fab']})")
                if states[0.925]["tag"] < 0.98 or states[0.925]["libroOp"] < 0.98:
                    errors.append(f"{label}: photo tag opacity < 0.98 at p=0.925 (coffee={states[0.925]['tag']}, book={states[0.925]['libroOp']})")
                if "rotateX(" not in states[0.99]["tableTf"]:
                    errors.append(f"{label}: finale photo did not tilt into tabletop at p=0.99: {states[0.99]['tableTf']}")
                if states[0.99]["pfCenterDelta"] > 6:
                    errors.append(f"{label}: finale photo off-center by {states[0.99]['pfCenterDelta']:.1f}px")
                if label == "desktop" and states[0.99]["pfBottom"] >= states[0.99]["ctaTop"] - 4:
                    errors.append(f"{label}: finale tabletop overlaps headline (tableBottom={states[0.99]['pfBottom']:.1f}, ctaTop={states[0.99]['ctaTop']:.1f})")
                if any(s["overflow"] for s in states.values()):
                    errors.append(f"{label}: horizontal overflow detected")
                if any(s["broken"] for s in states.values()):
                    errors.append(f"{label}: broken eager images")
                if errs:
                    errors.append(f"{label}: console errors: {errs}")
                report[label] = {
                    "span": span,
                    "brain": states[0.648]["brain"],
                    "libro": states[0.925]["libroOp"],
                    "pfCenterDelta": round(states[0.99]["pfCenterDelta"], 2),
                }
                page.close()

            for hv in range(4):
                hp = browser.new_page(viewport={"width": 1440, "height": 900})
                hp.goto(f"http://127.0.0.1:18893/?hero={hv}&snap=1", wait_until="networkidle")
                exp = hp.locator("#hero-explainer").inner_text().strip()
                if "spanish" in exp.lower():
                    errors.append(f"hero={hv}: Spanish lock found: {exp!r}")
                hp.close()
            for plat, ua, want in [
                ("ios", "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X)", "apps.apple.com"),
                ("android", "Mozilla/5.0 (Linux; Android 15; Pixel 8)", "play.google.com"),
            ]:
                fp = browser.new_page(viewport={"width": 390, "height": 844}, user_agent=ua)
                fp.goto("http://127.0.0.1:18893/?hero=0&snap=1", wait_until="networkidle")
                if want not in (fp.locator("#download-fab").get_attribute("href") or ""):
                    errors.append(f"FAB {plat} did not point to {want}")
                fp.close()
            browser.close()
    finally:
        srv.terminate()
        srv.wait()
    return errors, report


def main() -> int:
    errors = static_checks()
    rt_errors, report = runtime_checks()
    errors.extend(rt_errors)
    print(json.dumps(report, indent=2))
    if errors:
        print("\nFAILED:")
        for e in errors:
            print(f"  - {e}")
        return 1
    print("\nPASS: check-marketing-homepage.py")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
