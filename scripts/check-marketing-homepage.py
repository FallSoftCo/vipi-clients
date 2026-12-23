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


# Weighted 14-chapter blueprint (sum = 3100vh on 3200vh runway)
CH_WEIGHTS = [50, 260, 190, 210, 230, 190, 250, 330, 190, 240, 220, 210, 260, 270]
CH_TOTAL = sum(CH_WEIGHTS)
CH_STARTS = [0.0]
for _w in CH_WEIGHTS:
    CH_STARTS.append(CH_STARTS[-1] + _w / CH_TOTAL)


def ch(i: float) -> float:
    if i <= 0:
        return 0.0
    if i >= len(CH_WEIGHTS):
        return 1.0
    idx = int(i)
    return CH_STARTS[idx] + (CH_STARTS[idx + 1] - CH_STARTS[idx]) * (i - idx)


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
            probes = [
                ("hero", 0.0),
                ("ch1_pre", ch(1.04)),
                ("ch1_type_a", ch(1.22)),
                ("ch1_type_b", ch(1.36)),
                ("ch1_ready", ch(1.46)),
                ("ch1_lock", ch(1.86)),
                ("ch2_globe", ch(2.68)),
                ("ch3_flight", ch(3.68)),
                ("ch4_city", ch(4.72)),
                ("ch5_home", ch(5.68)),
                ("ch6_dec", ch(6.58)),
                ("ch6_en", ch(6.86)),
                ("ch7_sh", ch(7.34)),
                ("ch7_deep", ch(7.78)),
                ("ch8_brain", ch(8.68)),
                ("ch9_grp", ch(9.72)),
                ("ch10_iso", ch(10.68)),
                ("ch11_fan", ch(11.72)),
                ("ch12_photo", ch(12.78)),
                ("ch13_fin", 0.995),
            ]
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
                if page.locator(".rail-dot").count() != 14:
                    errors.append(f"{label}: expected 14 rail dots")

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
                for key, frac in probes:
                    page.evaluate(f"window.scrollTo(0, {int(span * frac)})")
                    page.wait_for_timeout(900 if key == "ch13_fin" else 110)
                    states[key] = page.evaluate("""() => {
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
                      const loupe = document.getElementById('anim-loupe');
                      const photoLy = document.getElementById('ly-photo');
                      const pip = document.getElementById('f-pip-card');
                      const cpWrap = document.querySelector('.cp-text');
                      return {
                        circles,
                        capOp: parseFloat(getComputedStyle(document.getElementById('film-caption')).opacity),
                        typed: document.getElementById('f-mom-typed').textContent,
                        cpEmpty: cpWrap?.getAttribute('data-empty'),
                        pillGap: pill && cap ? cap.top - pill.bottom : -999,
                        composeTf: document.getElementById('pc-maya').style.transform,
                        cityVis: getComputedStyle(document.getElementById('iso-city-rig')).visibility,
                        homeVis: getComputedStyle(document.getElementById('portal-home-rig')).visibility,
                        beaconOp: beacon ? parseFloat(getComputedStyle(beacon).opacity) : -1,
                        pinOp: pin ? parseFloat(getComputedStyle(pin).opacity) : -1,
                        rec: document.getElementById('f-rec-bubble').textContent,
                        recState: document.getElementById('f-rec-state').textContent,
                        pipOp: pip ? parseFloat(getComputedStyle(pip).opacity) : -1,
                        profileOp: parseFloat(getComputedStyle(document.getElementById('profile-rig')).opacity),
                        brainOp: brain ? parseFloat(getComputedStyle(brain).opacity) : -1,
                        dmTf: dm ? dm.style.transform : '',
                        grpTf: grp ? grp.style.transform : '',
                        grpIsoOp: parseFloat(getComputedStyle(document.getElementById('ly-group-iso')).opacity),
                        photoPe: photoLy ? getComputedStyle(photoLy).pointerEvents : '',
                        loupeOp: loupe ? parseFloat(getComputedStyle(loupe).opacity) : -1,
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

                if states["hero"]["typed"] != "" or states["hero"]["cpEmpty"] != "1":
                    errors.append(f"{label}: Ch 0 must start with empty composer & placeholder (got {states['hero']['typed']!r})")
                if "Grabbing coffee…" in (states["hero"]["typed"], states["ch1_pre"]["typed"]):
                    errors.append(f"{label}: banned 'Grabbing coffee…' repeat placeholder found")
                if not (len(states["ch1_pre"]["typed"]) <= len(states["ch1_type_a"]["typed"]) < len(states["ch1_type_b"]["typed"]) <= len(states["ch1_ready"]["typed"])):
                    errors.append(f"{label}: momTyped not monotonic: {[states[k]['typed'] for k in ('ch1_pre','ch1_type_a','ch1_type_b','ch1_ready')]}")
                if not states["ch1_ready"]["typed"].endswith("."):
                    errors.append(f"{label}: momTyped missing period before send: {states['ch1_ready']['typed']!r}")
                if states["ch1_lock"]["typed"] != "9f3a c10e 7b28 4d9c":
                    errors.append(f"{label}: Ch 1 did not lock to CIPHER: {states['ch1_lock']['typed']!r}")
                min_gap = 6 if label == "mobile" else 12
                if states["ch1_lock"]["pillGap"] < min_gap:
                    errors.append(f"{label}: compose pill too close to caption (gap={states['ch1_lock']['pillGap']:.1f}px)")
                for ck in ("ch1_lock", "ch2_globe", "ch3_flight", "ch4_city", "ch5_home", "ch6_en", "ch7_sh", "ch7_deep", "ch8_brain", "ch9_grp", "ch10_iso", "ch11_fan", "ch12_photo"):
                    if states[ck]["capOp"] < 0.98:
                        errors.append(f"{label}: caption not settled at {ck} (capOp={states[ck]['capOp']})")
                if states["hero"]["capOp"] > 0.01 or states["ch13_fin"]["capOp"] > 0.01:
                    errors.append(f"{label}: caption leaked onto hero/finale")
                if states["ch4_city"]["cityVis"] != "visible":
                    errors.append(f"{label}: iso city not visible at ch4_city")
                if states["ch4_city"]["beaconOp"] < 0.95 or states["ch4_city"]["pinOp"] < 0.95:
                    errors.append(f"{label}: city beacon/pin not solid at ch4_city (beacon={states['ch4_city']['beaconOp']}, pin={states['ch4_city']['pinOp']})")
                if states["ch5_home"]["homeVis"] != "visible":
                    errors.append(f"{label}: iso townhouse not visible at ch5_home")
                for after in ("ch6_en", "ch8_brain", "ch12_photo", "ch13_fin"):
                    if states[after]["homeVis"] != "hidden" or states[after]["cityVis"] != "hidden":
                        errors.append(f"{label}: sticky portal ghost at {after} (home={states[after]['homeVis']}, city={states[after]['cityVis']})")
                if "100%" in states["ch6_dec"]["recState"]:
                    errors.append(f"{label}: recState showed 100% during scramble: {states['ch6_dec']['recState']!r}")
                if states["ch6_en"]["rec"] != "Grabbing coffee and bread on my way.":
                    errors.append(f"{label}: Ch 6 plain English hold wrong: {states['ch6_en']['rec']!r}")
                if "コーヒー" not in states["ch7_sh"]["rec"] or states["ch7_sh"]["pipOp"] < 0.95:
                    errors.append(f"{label}: Ch 7 Shallow/PiP missing: rec={states['ch7_sh']['rec']!r} pipOp={states['ch7_sh']['pipOp']}")
                if states["ch7_deep"]["pipOp"] > 0.05:
                    errors.append(f"{label}: Ch 7 Deep should tuck Shallow PiP (pipOp={states['ch7_deep']['pipOp']})")
                if states["ch8_brain"]["profileOp"] < 0.95 or states["ch8_brain"]["brainOp"] < 0.85:
                    errors.append(f"{label}: reader/brain visibility too low at ch8_brain (profile={states['ch8_brain']['profileOp']}, brain={states['ch8_brain']['brainOp']})")
                if states["ch9_grp"]["dmTf"] == states["ch9_grp"]["grpTf"] or "%" not in states["ch9_grp"]["dmTf"]:
                    errors.append(f"{label}: DM/Group push-nav did not displace horizontally at ch9_grp")
                if states["ch10_iso"]["grpIsoOp"] < 0.90 or states["ch8_brain"]["grpIsoOp"] > 0.01 or states["ch12_photo"]["grpIsoOp"] > 0.01:
                    errors.append(f"{label}: iso 4-device group layer visibility wrong")
                if states["ch3_flight"]["photoPe"] != "none" or states["ch11_fan"]["photoPe"] != "none":
                    errors.append(f"{label}: lyPhoto leaked pointer-events when hidden")
                if not states["ch3_flight"]["fab"] or states["ch13_fin"]["fab"] or states["ch1_type_a"]["fab"]:
                    errors.append(f"{label}: FAB visibility wrong (type={states['ch1_type_a']['fab']}, mid={states['ch3_flight']['fab']}, end={states['ch13_fin']['fab']})")
                if min(states["ch12_photo"]["tags"]) < 0.98 or len(states["ch12_photo"]["tags"]) != 4:
                    errors.append(f"{label}: photo tags incomplete/faded at ch12_photo: {states['ch12_photo']['tags']}")
                if label != "mobile" and states["ch12_photo"]["loupeOp"] > 0.05:
                    errors.append(f"{label}: loupe stayed visible over Libro at ch12_photo (op={states['ch12_photo']['loupeOp']})")
                want_par = "xMidYMid meet" if label == "mobile" else "xMidYMid slice"
                if states["ch13_fin"]["cafePar"] != want_par:
                    errors.append(f"{label}: cafe preserveAspectRatio={states['ch13_fin']['cafePar']!r}, expected {want_par!r}")
                if not states["ch13_fin"]["finaleActive"] or min(states["ch13_fin"]["bubs"]) < 0.98:
                    errors.append(f"{label}: finale bubbles missing/faded: active={states['ch13_fin']['finaleActive']} bubs={states['ch13_fin']['bubs']}")
                if not states["ch13_fin"]["ctaInView"]:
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
                    "pillGap": round(states["ch1_lock"]["pillGap"], 1),
                    "beaconPinOp": states["ch4_city"]["pinOp"],
                    "profileOp": states["ch8_brain"]["profileOp"],
                    "bubs": states["ch13_fin"]["bubs"],
                    "cafePar": states["ch13_fin"]["cafePar"],
                }
                ctx.close()

            # Reduced motion check (layout stack, static content, canvas, and #languages unoccluded)
            rctx = browser.new_context(viewport={"width": 1440, "height": 900}, reduced_motion="reduce")
            rp = rctx.new_page()
            rp.goto("http://127.0.0.1:18893/?hero=0&snap=1", wait_until="networkidle")
            rp.wait_for_function("() => document.body.dataset.scenesReady === '1'", timeout=15000)
            rp.wait_for_timeout(300)
            rm = rp.evaluate("""() => {
              const bubs = [...document.querySelectorAll('[id^="anim-bub-"]')];
              const langLink = document.querySelector('.language-grid a[href^="/learn/"]');
              langLink?.scrollIntoView({ block: 'center' });
              const lr = langLink?.getBoundingClientRect();
              const hit = lr ? document.elementFromPoint(lr.left + lr.width / 2, lr.top + lr.height / 2) : null;
              const fin = document.getElementById('ly-finale')?.getBoundingClientRect();
              const sec = document.getElementById('languages')?.getBoundingClientRect();
              const loupe = document.getElementById('anim-loupe');
              return {
                active: document.getElementById('ly-finale').classList.contains('is-active'),
                bubOps: bubs.map(el => parseFloat(getComputedStyle(el).opacity)),
                animName: getComputedStyle(document.getElementById('anim-bub-1')).animationName,
                typed: document.getElementById('f-mom-typed').textContent,
                rec: document.getElementById('f-rec-bubble').textContent,
                loupeDisp: loupe ? getComputedStyle(loupe).display : 'missing',
                langHitTag: hit ? hit.tagName : 'none',
                langUnburied: fin && sec ? fin.bottom <= sec.top + 2 : false,
              };
            }""")
            if (
                not rm["active"]
                or len(rm["bubOps"]) != 6
                or min(rm["bubOps"]) < 0.99
                or rm["animName"] != "none"
                or not rm["typed"]
                or rm["rec"] in ("", "Waiting…")
                or rm["loupeDisp"] != "none"
                or rm["langHitTag"] != "A"
                or not rm["langUnburied"]
            ):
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
