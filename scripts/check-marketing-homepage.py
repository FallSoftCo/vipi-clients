#!/usr/bin/env python3
"""Anti-AI-slop + causal Playwright gate for Vipi's 13-beat inline-SVG scroll film."""

from __future__ import annotations

import json
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SITE = ROOT / "release" / "marketing-homepage"
INDEX = SITE / "index.html"
CSS = SITE / "home.css"
ANIM_CSS = SITE / "scene-animations.css"
JS = SITE / "home.js"
ENGINE = SITE / "film-engine.js"
GLOBE = SITE / "globe-renderer.js"
SCENES = SITE / "assets" / "scenes"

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
EXPECTED_SCENE_COUNT = 11
EXPECTED_HYDRATED_COUNT = 10  # scene-00-hero.svg retired in favor of unified Hero+Desk opening


def static_checks() -> list[str]:
    errors: list[str] = []
    html = INDEX.read_text(encoding="utf-8")
    css = CSS.read_text(encoding="utf-8")
    anim_css = ANIM_CSS.read_text(encoding="utf-8")

    for p in (JS, ENGINE, GLOBE):
        lines = len(p.read_text(encoding="utf-8").splitlines())
        if lines >= 500:
            errors.append(f"{p.name}: {lines} LOC >= 500 LOC limit")

    html_vis = re.sub(r"<!--.*?-->|<script.*?</script>|<style.*?</style>", "", html, flags=re.S)
    for name, txt in [
        ("index.html", html_vis),
        ("home.css", css),
        ("home.js", JS.read_text(encoding="utf-8")),
        ("film-engine.js", ENGINE.read_text(encoding="utf-8")),
    ]:
        if m := BANNED_JARGON.findall(txt):
            errors.append(f"{name}: banned jargon: {sorted(set(m))}")
        if m := BANNED_EMOJI.findall(txt):
            errors.append(f"{name}: banned emoji chrome: {sorted(set(m))}")
    if m := BANNED_EXCHANGE_COPY.findall(html_vis):
        errors.append(f"index.html: banned exchange/fake-mode copy: {sorted(set(m))}")
    if BANNED_FAKE_MODE.search(html_vis) or BANNED_FAKE_MODE.search(ENGINE.read_text(encoding="utf-8")):
        errors.append("fake 'Medium' immersion mode found")

    if "gradient(" in css.lower():
        errors.append("home.css: CSS gradients are banned")
    if "gradient(" in anim_css.lower():
        errors.append("scene-animations.css: CSS gradients are banned")
    if "prefers-reduced-motion: reduce" not in anim_css or "animation: none" not in anim_css:
        errors.append("scene-animations.css: missing prefers-reduced-motion halt rule")

    svg_files = sorted(SCENES.glob("*.svg"))
    if len(svg_files) != EXPECTED_SCENE_COUNT:
        errors.append(f"assets/scenes: expected {EXPECTED_SCENE_COUNT} SVGs, found {len(svg_files)}")
    seen_ids: Counter[str] = Counter()
    for sf in svg_files:
        raw = sf.read_text(encoding="utf-8")
        if "gradient(" in raw.lower() or "<lineargradient" in raw.lower() or "<radialgradient" in raw.lower():
            errors.append(f"{sf.name}: gradients are banned")
        if ":root" in raw:
            errors.append(f"{sf.name}: unscoped :root rule found")
        try:
            root = ET.fromstring(raw)
        except ET.ParseError as exc:
            errors.append(f"{sf.name}: invalid XML: {exc}")
            continue
        for el in root.iter():
            eid = el.attrib.get("id")
            if eid:
                seen_ids[eid] += 1
    dups = {k: v for k, v in seen_ids.items() if v > 1}
    if dups:
        errors.append(f"assets/scenes: duplicate element IDs across SVGs: {dups}")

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
            for label, vw, vh, ua, scheme in [
                ("desktop", 1440, 900, None, "light"),
                ("desktop-dark", 1440, 900, None, "dark"),
                ("mobile", 390, 844, "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X)", "light"),
            ]:
                kw = {"viewport": {"width": vw, "height": vh}, "color_scheme": scheme}
                if ua:
                    kw["user_agent"] = ua
                ctx = browser.new_context(**kw)
                page = ctx.new_page()
                errs: list[str] = []
                page.on("console", lambda m: errs.append(m.text) if m.type == "error" else None)
                page.on("pageerror", lambda e: errs.append(str(e)))
                page.goto("http://127.0.0.1:18893/?hero=0&snap=1", wait_until="networkidle")
                page.wait_for_function("() => document.body.dataset.scenesReady === '1'", timeout=15000)
                page.wait_for_timeout(320)

                if page.locator("#headline").inner_text().strip() != "Fluency with friends.":
                    errors.append(f"{label}: H1 must be 'Fluency with friends.'")
                if page.locator('.language-grid a[href^="/learn/"]').count() != 55:
                    errors.append(f"{label}: expected 55 /learn/ links")

                hydration = page.evaluate("""() => {
                  const slots = [...document.querySelectorAll('[data-svg-src]')];
                  const missing = slots.filter(s => s.dataset.svgLoaded !== '1' || !s.querySelector('svg')).map(s => s.id);
                  const counts = {};
                  document.querySelectorAll('[id]').forEach(el => { counts[el.id] = (counts[el.id] || 0) + 1; });
                  const dups = Object.entries(counts).filter(([, c]) => c > 1);
                  return { total: slots.length, missing, dups };
                }""")
                if hydration["total"] != EXPECTED_HYDRATED_COUNT or hydration["missing"]:
                    errors.append(f"{label}: SVG hydration failed: {hydration}")
                if hydration["dups"]:
                    errors.append(f"{label}: duplicate live DOM IDs: {hydration['dups']}")

                span = page.evaluate(
                    "() => document.getElementById('film-runway').offsetHeight - document.getElementById('film-stage').offsetHeight"
                )
                states = {}
                # Uniform 1/13 chapter probe centers (u ≈ 0.64 inside every resting plateau)
                for frac in [0.000, 0.049, 0.126, 0.203, 0.280, 0.357, 0.434, 0.511, 0.588, 0.665, 0.742, 0.819, 0.896, 0.992]:
                    page.evaluate(f"window.scrollTo(0, {int(span * frac)})")
                    page.wait_for_timeout(900 if frac >= 0.95 else 140)
                    states[frac] = page.evaluate("""() => {
                      const pill = document.querySelector('.live-compose-pill')?.getBoundingClientRect();
                      const cap = document.getElementById('film-caption')?.getBoundingClientRect();
                      const beacon = document.getElementById('anim-city-beacon');
                      const pin = beacon?.querySelector('.beacon-pin');
                      const brain = document.getElementById('anim-brain-rig');
                      const dm = document.getElementById('pc-dm');
                      const grp = document.getElementById('pc-group');
                      const bubs = [];
                      for (let i = 1; i <= 6; i++) {
                        const el = document.getElementById('anim-bub-' + i);
                        bubs.push(el ? parseFloat(getComputedStyle(el).opacity) : -1);
                      }
                      const tags = [...document.querySelectorAll('.f-obj-tag')].map(el => parseFloat(getComputedStyle(el).opacity));
                      const ctaH2 = document.querySelector('#finale-cta h2')?.getBoundingClientRect();
                      const circles = ['ly-globe', 'ly-portal', 'portal-home-rig', 'ly-group-iso', 'ly-photo', 'ly-finale']
                        .filter(id => (document.getElementById(id)?.style.clipPath || '').includes('circle('));
                      return {
                        circles,
                        capOp: parseFloat(getComputedStyle(document.getElementById('film-caption')).opacity),
                        typed: document.getElementById('f-mom-typed').textContent,
                        pillGap: pill && cap ? cap.top - pill.bottom : -999,
                        composeTf: document.getElementById('pc-maya').style.transform,
                        cityVis: getComputedStyle(document.getElementById('iso-city-rig')).visibility,
                        homeVis: getComputedStyle(document.getElementById('portal-home-rig')).visibility,
                        beaconOp: beacon ? parseFloat(getComputedStyle(beacon).opacity) : -1,
                        pinOp: pin ? parseFloat(getComputedStyle(pin).opacity) : -1,
                        rec: document.getElementById('f-rec-bubble').textContent,
                        profileOp: parseFloat(getComputedStyle(document.getElementById('profile-rig')).opacity),
                        brainOp: brain ? parseFloat(getComputedStyle(brain).opacity) : -1,
                        dmTf: dm ? dm.style.transform : '',
                        grpTf: grp ? grp.style.transform : '',
                        grpIsoOp: parseFloat(getComputedStyle(document.getElementById('ly-group-iso')).opacity),
                        tags,
                        cafePar: document.querySelector('#slot-cafe > svg')?.getAttribute('preserveAspectRatio'),
                        finaleActive: document.getElementById('ly-finale').classList.contains('is-active'),
                        bubs,
                        ctaInView: ctaH2 ? (ctaH2.top >= 0 && ctaH2.bottom <= window.innerHeight) : false,
                        fab: document.getElementById('download-fab').classList.contains('is-shown'),
                        overflow: document.documentElement.scrollWidth > window.innerWidth,
                        broken: [...document.querySelectorAll('img')].filter(i => i.naturalWidth === 0 && i.getAttribute('loading') !== 'lazy').map(i => i.src),
                      };
                    }""")

                if not states[0.049]["typed"]:
                    errors.append(f"{label}: typing did not start by p=0.049")
                min_gap = 6 if label == "mobile" else 12
                if states[0.049]["pillGap"] < min_gap:
                    errors.append(f"{label}: compose pill too close to caption (gap={states[0.049]['pillGap']:.1f}px)")
                for cap_f in (0.049, 0.126, 0.203, 0.280, 0.357, 0.434, 0.511, 0.588, 0.665, 0.742, 0.819, 0.896):
                    if states[cap_f]["capOp"] < 0.98:
                        errors.append(f"{label}: caption not settled at p={cap_f} (capOp={states[cap_f]['capOp']})")
                if states[0.000]["capOp"] > 0.01 or states[0.992]["capOp"] > 0.01:
                    errors.append(f"{label}: caption leaked onto hero/finale")
                if states[0.280]["cityVis"] != "visible":
                    errors.append(f"{label}: iso city not visible at p=0.280")
                if states[0.280]["beaconOp"] < 0.95 or states[0.280]["pinOp"] < 0.95:
                    errors.append(f"{label}: city beacon/pin not solid at p=0.280 (beacon={states[0.280]['beaconOp']}, pin={states[0.280]['pinOp']})")
                if states[0.357]["homeVis"] != "visible":
                    errors.append(f"{label}: iso townhouse not visible at p=0.357")
                for after in (0.434, 0.588, 0.819, 0.992):
                    if states[after]["homeVis"] != "hidden" or states[after]["cityVis"] != "hidden":
                        errors.append(f"{label}: sticky portal ghost at p={after} (home={states[after]['homeVis']}, city={states[after]['cityVis']})")
                if states[0.434]["rec"] == "Grabbing coffee and bread on my way.":
                    errors.append(f"{label}: Ch 5 finished unscrambling too early at p=0.434: {states[0.434]['rec']!r}")
                if "コーヒー" not in states[0.511]["rec"]:
                    errors.append(f"{label}: translation did not show コーヒー at p=0.511: {states[0.511]['rec']!r}")
                if states[0.588]["profileOp"] < 0.95 or states[0.588]["brainOp"] < 0.85:
                    errors.append(f"{label}: reader/brain visibility too low at p=0.588 (profile={states[0.588]['profileOp']}, brain={states[0.588]['brainOp']})")
                if states[0.665]["dmTf"] == states[0.665]["grpTf"] or "%" not in states[0.665]["dmTf"]:
                    errors.append(f"{label}: DM/Group push-nav did not displace horizontally at p=0.665")
                if states[0.742]["grpIsoOp"] < 0.90 or states[0.588]["grpIsoOp"] > 0.01 or states[0.896]["grpIsoOp"] > 0.01:
                    errors.append(f"{label}: iso 4-device group layer visibility wrong")
                if not states[0.203]["fab"] or states[0.992]["fab"]:
                    errors.append(f"{label}: FAB visibility wrong (mid={states[0.203]['fab']}, end={states[0.992]['fab']})")
                if min(states[0.896]["tags"]) < 0.98 or len(states[0.896]["tags"]) != 4:
                    errors.append(f"{label}: photo tags incomplete/faded at p=0.896: {states[0.896]['tags']}")
                want_par = "xMidYMid meet" if label == "mobile" else "xMidYMid slice"
                if states[0.992]["cafePar"] != want_par:
                    errors.append(f"{label}: cafe preserveAspectRatio={states[0.992]['cafePar']!r}, expected {want_par!r}")
                if not states[0.992]["finaleActive"] or min(states[0.992]["bubs"]) < 0.98:
                    errors.append(f"{label}: finale bubbles missing/faded at p=0.992: active={states[0.992]['finaleActive']} bubs={states[0.992]['bubs']}")
                if not states[0.992]["ctaInView"]:
                    errors.append(f"{label}: finale CTA headline outside viewport")
                if any(s["circles"] for s in states.values()):
                    errors.append(f"{label}: circle() wipe detected: {[s['circles'] for s in states.values() if s['circles']]}")
                if any(s["overflow"] for s in states.values()):
                    errors.append(f"{label}: horizontal overflow detected")
                if any(s["broken"] for s in states.values()):
                    errors.append(f"{label}: broken eager images")
                if errs:
                    errors.append(f"{label}: console errors: {errs}")
                report[label] = {
                    "span": span,
                    "pillGap": round(states[0.049]["pillGap"], 1),
                    "beaconPinOp": states[0.280]["pinOp"],
                    "profileOp": states[0.588]["profileOp"],
                    "bubs": states[0.992]["bubs"],
                    "cafePar": states[0.992]["cafePar"],
                }
                ctx.close()

            # Reduced motion check
            rctx = browser.new_context(viewport={"width": 1440, "height": 900}, reduced_motion="reduce")
            rp = rctx.new_page()
            rp.goto("http://127.0.0.1:18893/?hero=0&snap=1", wait_until="networkidle")
            rp.wait_for_function("() => document.body.dataset.scenesReady === '1'", timeout=15000)
            rp.wait_for_timeout(200)
            rm = rp.evaluate("""() => {
              const bubs = [...document.querySelectorAll('[id^="anim-bub-"]')];
              return {
                active: document.getElementById('ly-finale').classList.contains('is-active'),
                bubOps: bubs.map(el => parseFloat(getComputedStyle(el).opacity)),
                animName: getComputedStyle(document.getElementById('anim-bub-1')).animationName,
              };
            }""")
            if not rm["active"] or len(rm["bubOps"]) != 6 or min(rm["bubOps"]) < 0.99 or rm["animName"] != "none":
                errors.append(f"reduced-motion check failed: {rm}")
            report["reduced_motion"] = rm
            rctx.close()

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
