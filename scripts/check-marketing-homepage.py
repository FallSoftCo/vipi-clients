#!/usr/bin/env python3
"""Anti-AI-slop + causal Playwright gate for Vipi's 15-beat palindromic inline-SVG scroll film."""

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
MODULAR_JS = [
    JS,
    ENGINE,
    GLOBE,
    SITE / "globe-descent.js",
    SITE / "globe-routes.js",
    SITE / "cafe-tag-loop.js",
    SITE / "cafe-languages.js",
    SITE / "seam-math-open.js",
    SITE / "seam-math-close.js",
    SITE / "scene-choreography.js",
    SITE / "caption-immersion.js",
    SITE / "zoom-canvas.js",
]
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
EXPECTED_SCENE_COUNT = 12
EXPECTED_HYDRATED_COUNT = 11  # includes sender-block-rig -> scene-01b-sender-block.svg


def static_checks() -> list[str]:
    errors: list[str] = []
    html = INDEX.read_text(encoding="utf-8")
    css = CSS.read_text(encoding="utf-8")
    anim_css = ANIM_CSS.read_text(encoding="utf-8")

    js_sources: list[tuple[str, str]] = []
    for p in MODULAR_JS:
        if not p.exists():
            errors.append(f"{p.name}: missing required modular JS file")
            continue
        src = p.read_text(encoding="utf-8")
        js_sources.append((p.name, src))
        lines = len(src.splitlines())
        if lines >= 650:
            errors.append(f"{p.name}: {lines} LOC >= 650 LOC limit")

    html_vis = re.sub(r"<!--.*?-->|<script.*?</script>|<style.*?</style>", "", html, flags=re.S)
    for name, txt in [
        ("index.html", html_vis),
        ("home.css", css),
        *js_sources,
    ]:
        if m := BANNED_JARGON.findall(txt):
            errors.append(f"{name}: banned jargon: {sorted(set(m))}")
        if m := BANNED_EMOJI.findall(txt):
            errors.append(f"{name}: banned emoji chrome: {sorted(set(m))}")
    if m := BANNED_EXCHANGE_COPY.findall(html_vis):
        errors.append(f"index.html: banned exchange/fake-mode copy: {sorted(set(m))}")
    engine_txt = dict(js_sources).get("film-engine.js", "")
    if BANNED_FAKE_MODE.search(html_vis) or BANNED_FAKE_MODE.search(engine_txt):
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
    hubs = SITE / "assets" / "world-hubs.json"
    if not hubs.exists():
        errors.append("assets/world-hubs.json missing")
    else:
        hdata = json.loads(hubs.read_text(encoding="utf-8"))
        hlist = hdata.get("hubs", [])
        n_cc = len({h.get("cc") for h in hlist if h.get("cc")})
        if len(hlist) < 175 or n_cc < 170:
            errors.append(f"world-hubs.json coverage too small: {len(hlist)} hubs / {n_cc} countries")
    return errors


def find_chrome() -> str | None:
    for path in CHROME_CANDIDATES:
        if Path(path).exists():
            return path
    return None


# Weighted 15-chapter geometry + 17-beat story cadence (exact sum = 6360)
CH_WEIGHTS = [55, 445, 420, 410, 410, 410, 450, 480, 500, 450, 480, 440, 400, 450, 560]
N_CH = len(CH_WEIGHTS)
EXPECTED_RAIL_DOTS = 17
CH_TOTAL = sum(CH_WEIGHTS)
CH_STARTS = [0.0]
for _w in CH_WEIGHTS:
    CH_STARTS.append(CH_STARTS[-1] + _w / CH_TOTAL)


def has_large_vertical_translate(tf: str, vh: float) -> bool:
    if not tf:
        return False
    for m in re.finditer(r"translate3d\(\s*[^,]+,\s*([+-]?\d*\.?\d+)(px|%)", tf):
        val = abs(float(m.group(1)))
        if (m.group(2) == "px" and val >= vh * 0.20) or (m.group(2) == "%" and val >= 20.0):
            return True
    for m in re.finditer(r"translateY\(\s*([+-]?\d*\.?\d+)(px|%)", tf):
        val = abs(float(m.group(1)))
        if (m.group(2) == "px" and val >= vh * 0.20) or (m.group(2) == "%" and val >= 20.0):
            return True
    return False


def has_asymmetric_inset(clip: str) -> bool:
    low = (clip or "").strip().lower()
    if not low or low == "none" or "inset(" not in low:
        return False
    m = re.search(r"inset\(([^)]+)\)", low)
    if not m:
        return True
    sides = m.group(1).split("round", 1)[0].strip().split()
    if len(sides) in (1, 2, 3):
        return False
    if len(sides) != 4:
        return True
    rm = re.fullmatch(r"([+-]?\d*\.?\d+)(px|%|vw|vh|em|rem)?", sides[1])
    lm = re.fullmatch(r"([+-]?\d*\.?\d+)(px|%|vw|vh|em|rem)?", sides[3])
    if not rm or not lm:
        return True
    r_val, r_unit = float(rm.group(1)), rm.group(2) or ""
    l_val, l_unit = float(lm.group(1)), lm.group(2) or ""
    if r_unit != l_unit:
        return abs(r_val) > 0.5 or abs(l_val) > 0.5
    return abs(r_val - l_val) > 0.5


def ch(i: float) -> float:
    if i <= 0:
        return 0.0
    if i >= len(CH_WEIGHTS):
        return 1.0
    idx = int(i)
    return CH_STARTS[idx] + (CH_STARTS[idx + 1] - CH_STARTS[idx]) * (i - idx)


def el_vis_above(state: dict, threshold: float, *, inclusive: bool = False) -> bool:
    if state.get("vis") != "visible":
        return False
    op = state.get("op", -1.0)
    return op >= threshold if inclusive else op > threshold


def el_handed_off(state: dict, threshold: float = 0.05) -> bool:
    vis = state.get("vis", "missing")
    if vis == "missing":
        return False
    op = state.get("op", -1.0)
    return vis == "hidden" or (0.0 <= op < threshold)


def check_languages_dialog(page, label: str, errors: list[str]) -> dict:
    info = page.evaluate("""() => {
      const dlg = document.getElementById('languages-dialog');
      const openBtn = document.querySelector('[data-open-languages]');
      const closeBtn = dlg?.querySelector('[data-langs-close]');
      return {
        exists: !!dlg,
        openBtnExists: !!openBtn,
        closeBtnExists: !!closeBtn,
        initiallyClosed: dlg ? !dlg.open : false,
        linkCount: dlg ? dlg.querySelectorAll('.language-grid a[href^="/learn/"]').length : 0,
      };
    }""")
    opened = False
    closed = False
    visible_links = 0
    if not info["exists"]:
        errors.append(f"{label}: #languages-dialog missing")
    if info["linkCount"] != 55:
        errors.append(f"{label}: expected 55 /learn/ links inside #languages-dialog (got {info['linkCount']})")
    if info["exists"] and not info["initiallyClosed"]:
        errors.append(f"{label}: #languages-dialog must be initially closed")
    if not info["openBtnExists"]:
        errors.append(f"{label}: [data-open-languages] trigger missing")
    if info["exists"] and not info["closeBtnExists"]:
        errors.append(f"{label}: [data-langs-close] button missing inside #languages-dialog")
    if info["exists"] and info["openBtnExists"] and info["closeBtnExists"]:
        page.locator("[data-open-languages]").first.click()
        page.wait_for_timeout(80)
        open_st = page.evaluate("""() => {
          const dlg = document.getElementById('languages-dialog');
          const links = dlg ? [...dlg.querySelectorAll('.language-grid a[href^="/learn/"]')] : [];
          const first = links[0]?.getBoundingClientRect();
          return {
            open: !!dlg?.open,
            firstVisible: !!(first && first.width > 0 && first.height > 0),
            linkCount: links.length,
          };
        }""")
        opened = open_st["open"]
        visible_links = open_st["linkCount"] if open_st["firstVisible"] else 0
        if not opened or visible_links != 55:
            errors.append(f"{label}: #languages-dialog failed to open with 55 /learn/ links: {open_st}")
        page.locator("#languages-dialog [data-langs-close]").first.click()
        page.wait_for_timeout(80)
        closed = page.evaluate("() => !document.getElementById('languages-dialog')?.open")
        if not closed:
            errors.append(f"{label}: #languages-dialog failed to close on clicking [data-langs-close]")
    return {**info, "opened": opened, "visibleLinks": visible_links, "closed": closed}


def check_cafe_loop(page, label: str, vw: int, vh: int, span: int, errors: list[str]) -> dict:
    page.evaluate(f"window.scrollTo(0, {int(span)})")
    page.wait_for_timeout(300)
    init = page.evaluate("""() => {
      const readBubs = () => {
        const out = [];
        for (let i = 1; i <= 6; i++) {
          const t = document.getElementById('anim-bub-' + i)?.querySelector('text');
          out.push(t ? (t.textContent || '').trim() : '');
        }
        return out;
      };
      const api = window.__vipiCafeLoop;
      const st = api && typeof api.getState === 'function' ? api.getState() : null;
      if (!st) return { exists: false, bubTexts: readBubs() };
      return {
        exists: true,
        total: st.total,
        inLoop: st.inLoop,
        loopOffset: st.loopOffset,
        step: st.step,
        langIdx: st.langIdx,
        hasStepTo: typeof api.stepTo === 'function',
        bubTexts: readBubs(),
      };
    }""")
    if not init["exists"]:
        errors.append(f"{label}: window.__vipiCafeLoop missing at ch14_fin/1.0")
        return {"init": init}
    if init["total"] != 55:
        errors.append(f"{label}: __vipiCafeLoop.total={init['total']!r}, expected 55")
    if init["inLoop"] is not True:
        errors.append(f"{label}: __vipiCafeLoop.inLoop must be true at 1.0 (got {init['inLoop']!r})")
    if not init["hasStepTo"]:
        errors.append(f"{label}: window.__vipiCafeLoop.stepTo missing")

    page.mouse.move(vw / 2, vh / 2)
    for _ in range(3):
        page.mouse.wheel(0, 260)
        page.wait_for_timeout(120)
    page.wait_for_timeout(200)
    down = page.evaluate("""() => {
      const st = window.__vipiCafeLoop.getState();
      const bubTexts = [];
      for (let i = 1; i <= 6; i++) {
        const t = document.getElementById('anim-bub-' + i)?.querySelector('text');
        bubTexts.push(t ? (t.textContent || '').trim() : '');
      }
      const stageEl = document.getElementById('cafe-finale-stage');
      const slotTf = stageEl?.style.transform || '';
      const stageRect = stageEl?.getBoundingClientRect();
      return {
        inLoop: st.inLoop,
        loopOffset: st.loopOffset,
        step: st.step,
        langIdx: st.langIdx,
        bubTexts,
        slotTf,
        stageLeft: stageRect ? Math.round(stageRect.left) : -999,
      };
    }""")
    if down["loopOffset"] <= 0 or down["step"] < 1 or down["langIdx"] == init["langIdx"]:
        errors.append(f"{label}: downward wheel did not advance café loop state: {down}")
    if down["bubTexts"] == init["bubTexts"]:
        errors.append(f"{label}: SVG #anim-bub-1..6 <text> contents did not change after downward wheel: {down['bubTexts']}")
    distinct_bubs = sorted({t for t in down["bubTexts"] if t})
    if len(distinct_bubs) != 6:
        errors.append(f"{label}: café loop bubbles must show 6 distinct languages simultaneously (got {len(distinct_bubs)}): {down['bubTexts']}")
    changed_count = sum(1 for a, b in zip(init["bubTexts"], down["bubTexts"]) if a != b)
    if changed_count < 6:
        errors.append(f"{label}: café loop must update all 6 speech bubbles simultaneously (only {changed_count}/6 changed): init={init['bubTexts']} down={down['bubTexts']}")
    m_sc = re.search(r"scale\(([\d.]+)\)", down.get("slotTf", ""))
    if not m_sc or float(m_sc.group(1)) < 0.99:
        errors.append(f"{label}: café loop stage must stay cleanly settled at scale >= 0.99 (got {down.get('slotTf')!r})")
    if abs(down.get("stageLeft", 999)) > 2:
        errors.append(f"{label}: café loop horizontally shifted image off-center (stageLeft={down.get('stageLeft')}, tf={down.get('slotTf')!r})")

    up = None
    for _ in range(12):
        page.mouse.wheel(0, -260)
        page.wait_for_timeout(110)
        up = page.evaluate("""() => {
          const st = window.__vipiCafeLoop.getState();
          return {
            inLoop: st.inLoop,
            loopOffset: st.loopOffset,
            step: st.step,
            langIdx: st.langIdx,
          };
        }""")
        if up["loopOffset"] <= 0:
            break
    if not up or up["loopOffset"] != 0:
        errors.append(f"{label}: upward wheel did not return café loopOffset to 0 cleanly: {up}")

    wrap = {}
    audit = {}
    if init["hasStepTo"]:
        wrap = page.evaluate("""async () => {
          const api = window.__vipiCafeLoop;
          const raf = () => new Promise(r => requestAnimationFrame(r));
          api.stepTo(54);
          await raf();
          const s54 = { ...api.getState() };
          api.stepTo(55);
          await raf();
          const s55 = { ...api.getState() };
          return { s54, s55 };
        }""")
        if wrap["s54"]["langIdx"] != 54:
            errors.append(f"{label}: stepTo(54) wrong langIdx: {wrap['s54']}")
        if wrap["s55"]["langIdx"] != 0:
            errors.append(f"{label}: stepTo(55) did not wrap langIdx 54 -> 0: {wrap['s55']}")

        audit = page.evaluate("""async () => {
          const api = window.__vipiCafeLoop;
          const raf = () => new Promise(r => requestAnimationFrame(r));
          const clipped = [];
          let checked = 0;
          for (let s = 0; s < 55; s++) {
            api.stepTo(s);
            await raf();
            for (let i = 1; i <= 6; i++) {
              const g = document.getElementById('anim-bub-' + i);
              if (!g) continue;
              const textEl = g.querySelector('text');
              const txt = textEl ? (textEl.textContent || '').trim() : '';
              if (!txt) continue;
              const rects = [...g.querySelectorAll('rect')];
              const pillRect = rects.find(r => {
                const stroke = r.getAttribute('stroke');
                return stroke && stroke !== 'none';
              }) || rects[rects.length - 1];
              if (!pillRect) continue;
              const rectW = pillRect.width?.baseVal?.value ?? parseFloat(pillRect.getAttribute('width') || '0');
              const textLen = textEl.getComputedTextLength();
              checked += 1;
              if (!Number.isFinite(rectW) || !Number.isFinite(textLen) || textLen > rectW - 8) {
                clipped.push({
                  step: s,
                  bub: 'anim-bub-' + i,
                  text: txt,
                  textLen: Math.round(textLen * 10) / 10,
                  rectW: Math.round(rectW * 10) / 10,
                });
              }
            }
          }
          api.stepTo(0);
          await raf();
          return { checked, clippedCount: clipped.length, clipped: clipped.slice(0, 12) };
        }""")
        if audit["checked"] != 330 or audit["clippedCount"] > 0:
            errors.append(f"{label}: café bubble pill clipping or incomplete 330/330 audit across 55 languages: {audit}")

    return {"init": init, "down": down, "up": up, "wrap": wrap, "bubbleAudit": audit}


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
                ("ch1_pre", ch(1.03)),
                ("ch1_type_a", ch(1.14)),
                ("ch1_type_b", ch(1.24)),
                ("ch1_ready", ch(1.36)),
                ("ch1_imm", ch(1.56)),
                ("ch1_lock", ch(1.96)),
                ("ch2_block", ch(2.24)),
                ("ch3_flight", ch(3.64)),
                ("ch4_city", ch(4.80)),
                ("ch5_home", ch(5.48)),
                ("ch5_win", ch(5.78)),
                ("ch6_dec", ch(6.62)),
                ("ch6_en", ch(6.82)),
                ("ch7_tr", ch(7.28)),
                ("ch7_sh", ch(7.68)),
                ("ch8_deep_tr", ch(8.24)),
                ("ch8_deep", ch(8.48)),
                ("ch8_hold", ch(8.72)),
                ("ch9_grp", ch(9.84)),
                ("ch10_brain", ch(10.36)),
                ("ch10_out", ch(10.82)),
                ("ch11_city_out", ch(11.24)),
                ("ch11_fan", ch(11.82)),
                ("ch12_dive", ch(12.60)),
                ("ch13_photo", ch(13.68)),
                ("ch13_vec", ch(13.95)),
                ("ch14_mid", ch(14.32)),
                ("ch14_fin", 0.995),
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
                if page.locator(".rail-dot").count() != EXPECTED_RAIL_DOTS:
                    errors.append(f"{label}: expected {EXPECTED_RAIL_DOTS} rail dots")
                scroll_overflow_y = page.evaluate("""() => {
                  const r = document.getElementById('film-runway');
                  if (!r) return 99999;
                  return document.documentElement.scrollHeight - r.offsetHeight;
                }""")
                if scroll_overflow_y > 4:
                    errors.append(
                        f"{label}: visual scroll overflow past #film-runway: {scroll_overflow_y}px (must be <= 4px)"
                    )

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
                    page.wait_for_timeout(900 if key == "ch14_fin" else 110)
                    states[key] = page.evaluate("""() => {
                      const visState = (id) => {
                        const el = document.getElementById(id);
                        if (!el) return { id, vis: 'missing', op: -1 };
                        let op = 1;
                        let hidden = false;
                        for (let cur = el; cur && cur.nodeType === 1; cur = cur.parentElement) {
                          const cs = getComputedStyle(cur);
                          if (cs.display === 'none') { op = 0; hidden = true; break; }
                          if (cs.visibility === 'hidden') hidden = true;
                          op *= parseFloat(cs.opacity);
                        }
                        return { id, vis: hidden ? 'hidden' : 'visible', op: Math.round(op * 10000) / 10000 };
                      };
                      const pill = document.querySelector('.live-compose-pill')?.getBoundingClientRect();
                      const cap = document.getElementById('film-caption')?.getBoundingClientRect();
                      const langSw = document.getElementById('film-lang-switch')?.getBoundingClientRect();
                      const fabRect = document.getElementById('download-fab')?.getBoundingClientRect();
                      const blockRig = document.getElementById('sender-block-rig');
                      const roomLy = document.getElementById('ly-room');
                      const beacon = document.getElementById('anim-city-beacon');
                      const pin = beacon?.querySelector('.beacon-pin');
                      const brain = document.getElementById('anim-brain-rig');
                      const dm = document.getElementById('pc-dm');
                      const grp = document.getElementById('pc-group');
                      const grpVnEl = document.getElementById('f-grp-vn');
                      const grpPhotoEl = document.getElementById('f-grp-photo');
                      const finLy = document.getElementById('ly-finale');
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
                      const blockState = visState('sender-block-rig');
                      const envState = visState('carrier-env');
                      const carrierG = [1, 2, 3, 4].map(i => visState('carrier-g' + i));
                      const globeState = visState('ly-globe');
                      const roomState = visState('ly-room');
                      const profileState = visState('profile-rig');
                      return {
                        circles,
                        capOp: parseFloat(getComputedStyle(document.getElementById('film-caption')).opacity),
                        capTitle: (document.getElementById('cap-title')?.textContent || '').trim(),
                        capTop: cap ? Math.round(cap.top) : -1,
                        langTop: langSw ? Math.round(langSw.top) : -1,
                        langFabGap: langSw && fabRect ? Math.round(Math.max(fabRect.top - langSw.bottom, langSw.top - fabRect.bottom, fabRect.left - langSw.right, langSw.left - fabRect.right)) : -999,
                        typed: document.getElementById('f-mom-typed').textContent,
                        cpEmpty: cpWrap?.getAttribute('data-empty'),
                        pillGap: pill && cap ? Math.max(cap.top - pill.bottom, pill.top - cap.bottom) : -999,
                        composeTf: document.getElementById('pc-maya').style.transform,
                        blockVis: blockRig ? getComputedStyle(blockRig).visibility : 'missing',
                        blockOp: blockRig ? parseFloat(getComputedStyle(blockRig).opacity) : -1,
                        blockState,
                        envState,
                        carrierG,
                        globeState,
                        roomState,
                        profileState,
                        cityVis: getComputedStyle(document.getElementById('iso-city-rig')).visibility,
                        homeVis: getComputedStyle(document.getElementById('portal-home-rig')).visibility,
                        zoomCanvasOn: document.body.dataset.zoomCanvas === '1',
                        homeCanvasVis: getComputedStyle(document.getElementById('portal-home-canvas')).visibility,
                        homeCanvasTf: getComputedStyle(document.getElementById('portal-home-canvas')).transform,
                        blockCanvasTf: getComputedStyle(document.getElementById('sender-block-canvas')).transform,
                        roomCanvasTf: getComputedStyle(document.getElementById('room-bg-canvas')).transform,
                        roomClip: roomLy ? (roomLy.style.clipPath || getComputedStyle(roomLy).clipPath || '') : 'missing',
                        beaconOp: beacon ? parseFloat(getComputedStyle(beacon).opacity) : -1,
                        pinOp: pin ? parseFloat(getComputedStyle(pin).opacity) : -1,
                        rec: document.getElementById('f-rec-bubble').textContent,
                        recState: document.getElementById('f-rec-state').textContent,
                        recHolding: document.getElementById('f-rec-bubble').classList.contains('is-holding'),
                        holdBadgeVis: document.getElementById('f-hold-badge')?.classList.contains('is-visible') || false,
                        deepPillOn: document.querySelector('[data-imm-mode="deep"]')?.classList.contains('is-active') || false,
                        pipOp: pip ? parseFloat(getComputedStyle(pip).opacity) : -1,
                        profileOp: parseFloat(getComputedStyle(document.getElementById('profile-rig')).opacity),
                        brainOp: brain ? parseFloat(getComputedStyle(brain).opacity) : -1,
                        dmTf: dm ? dm.style.transform : '',
                        grpTf: grp ? grp.style.transform : '',
                        grpVnOp: grpVnEl ? parseFloat(getComputedStyle(grpVnEl).opacity) : -1,
                        grpPhotoOp: grpPhotoEl ? parseFloat(getComputedStyle(grpPhotoEl).opacity) : -1,
                        photoPe: photoLy ? getComputedStyle(photoLy).pointerEvents : '',
                        loupeOp: loupe ? parseFloat(getComputedStyle(loupe).opacity) : -1,
                        photoVecOp: document.getElementById('main-photo-vec') ? parseFloat(getComputedStyle(document.getElementById('main-photo-vec')).opacity) : -1,
                        flatlayFrameOp: document.getElementById('slot-flatlay') ? parseFloat(getComputedStyle(document.getElementById('slot-flatlay')).opacity) : -1,
                        flatlayMenuOp: document.querySelector('.flatlay-photo-menu') ? parseFloat(getComputedStyle(document.querySelector('.flatlay-photo-menu')).opacity) : -1,
                        tags,
                        cafePar: document.querySelector('#slot-cafe > svg')?.getAttribute('preserveAspectRatio'),
                        finClip: finLy ? (finLy.style.clipPath || getComputedStyle(finLy).clipPath || '') : 'missing',
                        finaleActive: finLy ? finLy.classList.contains('is-active') : false,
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
                if "kōhī" not in states["ch1_imm"]["typed"] or "translates words" not in states["ch1_imm"]["capTitle"]:
                    errors.append(f"{label}: Ch 1 immersion-before-encryption transliteration preview missing (typed={states['ch1_imm']['typed']!r}, cap={states['ch1_imm']['capTitle']!r})")
                if states["ch1_lock"]["typed"] != "9f3a c10e 7b28 4d9c":
                    errors.append(f"{label}: Ch 1 did not lock to CIPHER: {states['ch1_lock']['typed']!r}")
                if not el_handed_off(states["ch1_lock"]["envState"], 0.05):
                    errors.append(f"{label}: #carrier-env must not kludge over Maya's desk at ch1_lock: {states['ch1_lock']['envState']}")
                min_gap = 6 if label == "mobile" else 12
                if states["ch1_lock"]["pillGap"] < min_gap:
                    errors.append(f"{label}: compose pill too close to caption (gap={states['ch1_lock']['pillGap']:.1f}px)")
                if not el_vis_above(states["ch2_block"]["blockState"], 0.9):
                    errors.append(f"{label}: #sender-block-rig not visible (op > 0.9) at ch2_block: {states['ch2_block']['blockState']}")
                if not el_handed_off(states["ch2_block"]["envState"], 0.05):
                    errors.append(f"{label}: #carrier-env must stay hidden while globe draws native courier envelope at ch2_block: {states['ch2_block']['envState']}")
                if not el_vis_above(states["ch2_block"]["globeState"], 0.95):
                    errors.append(f"{label}: #ly-globe not solid (op > 0.95) at ch2_block: {states['ch2_block']['globeState']}")
                if not el_handed_off(states["ch3_flight"]["envState"], 0.05):
                    errors.append(f"{label}: #carrier-env not hidden at ch3_flight: {states['ch3_flight']['envState']}")
                for ck in (
                    "ch1_imm",
                    "ch1_lock",
                    "ch2_block",
                    "ch3_flight",
                    "ch4_city",
                    "ch5_home",
                    "ch5_win",
                    "ch6_en",
                    "ch7_sh",
                    "ch8_deep",
                    "ch8_hold",
                    "ch9_grp",
                    "ch10_brain",
                    "ch10_out",
                    "ch11_city_out",
                    "ch11_fan",
                    "ch12_dive",
                    "ch13_photo",
                ):
                    if states[ck]["capOp"] < 0.98:
                        errors.append(f"{label}: caption not settled at {ck} (capOp={states[ck]['capOp']})")
                if states["hero"]["capOp"] > 0.01:
                    errors.append(f"{label}: caption leaked onto hero")
                if states["ch14_fin"]["capOp"] < 0.98 or states["ch14_fin"]["capTitle"] != "Use it in the real world.":
                    errors.append(f"{label}: top finale headline missing at ch14_fin (op={states['ch14_fin']['capOp']}, title={states['ch14_fin']['capTitle']!r})")
                if states["ch14_fin"]["capTop"] > vh * 0.22:
                    errors.append(f"{label}: 'Use it in the real world.' must sit at top (capTop={states['ch14_fin']['capTop']}, vh={vh})")
                if states["ch4_city"]["homeVis"] != "visible" or not el_vis_above(states["ch4_city"]["globeState"], 0.95):
                    errors.append(f"{label}: townhouse/globe lockstep missing at ch4_city (home={states['ch4_city']['homeVis']}, globe={states['ch4_city']['globeState']})")
                if states["ch5_home"]["homeVis"] != "visible":
                    errors.append(f"{label}: iso townhouse not visible at ch5_home")
                if not el_vis_above(states["ch5_win"]["roomState"], 0.5) or not el_vis_above(states["ch5_win"]["profileState"], 0.95, inclusive=True):
                    errors.append(
                        f"{label}: #ly-room/#profile-rig not visible through window at ch5_win "
                        f"(room={states['ch5_win']['roomState']}, profile={states['ch5_win']['profileState']})"
                    )
                if "polygon(" not in states["ch5_win"]["roomClip"].lower():
                    errors.append(f"{label}: ly-room expected exact HOME_WIN_PTS polygon() clip at ch5_win: {states['ch5_win']['roomClip']!r}")
                if states["ch6_en"]["roomClip"] != "none":
                    errors.append(f"{label}: ly-room clip did not clear to 'none' at ch6_en: {states['ch6_en']['roomClip']!r}")
                for after in ("ch6_en", "ch8_deep", "ch9_grp", "ch10_brain", "ch13_photo", "ch14_fin"):
                    if states[after]["homeVis"] != "hidden" or states[after]["cityVis"] != "hidden":
                        errors.append(f"{label}: sticky portal ghost at {after} (home={states[after]['homeVis']}, city={states[after]['cityVis']})")
                if "100%" in states["ch6_dec"]["recState"]:
                    errors.append(f"{label}: recState showed 100% during scramble: {states['ch6_dec']['recState']!r}")
                if states["ch6_en"]["rec"] != "See you in Madrid! Save me coffee and bread.":
                    errors.append(f"{label}: Ch 6 plain English hold wrong: {states['ch6_en']['rec']!r}")
                if "kōhī" not in states["ch7_tr"]["rec"]:
                    errors.append(f"{label}: Ch 7 Shallow transliteration hold missing: rec={states['ch7_tr']['rec']!r}")
                if "コーヒー" not in states["ch7_sh"]["rec"] or states["ch7_sh"]["pipOp"] < 0.95:
                    errors.append(f"{label}: Ch 7 Shallow native/PiP missing: rec={states['ch7_sh']['rec']!r} pipOp={states['ch7_sh']['pipOp']}")
                if states["ch7_sh"]["capTitle"] == states["ch8_deep"]["capTitle"] or "Shallow or Deep" not in states["ch8_deep"]["capTitle"]:
                    errors.append(f"{label}: Ch 8 Shallow/Deep immersion chapter caption missing (sh={states['ch7_sh']['capTitle']!r}, deep={states['ch8_deep']['capTitle']!r})")
                if not states["ch8_deep_tr"]["deepPillOn"] or "Madorīdo" not in states["ch8_deep_tr"]["rec"]:
                    errors.append(f"{label}: Ch 8 Deep transliteration hold missing (pill={states['ch8_deep_tr']['deepPillOn']}, rec={states['ch8_deep_tr']['rec']!r})")
                if not states["ch8_deep"]["deepPillOn"] or "マドリード" not in states["ch8_deep"]["rec"]:
                    errors.append(f"{label}: Ch 8 Deep native mode missing (pill={states['ch8_deep']['deepPillOn']}, rec={states['ch8_deep']['rec']!r})")
                if not states["ch8_hold"]["recHolding"] or not states["ch8_hold"]["holdBadgeVis"] or states["ch8_hold"]["rec"] != "See you in Madrid! Save me coffee and bread.":
                    errors.append(f"{label}: Ch 8 press-and-hold reveal missing (holding={states['ch8_hold']['recHolding']}, badge={states['ch8_hold']['holdBadgeVis']}, rec={states['ch8_hold']['rec']!r})")
                if states["ch3_flight"]["langTop"] < vh * 0.5:
                    errors.append(f"{label}: #film-lang-switch must sit in bottom half (langTop={states['ch3_flight']['langTop']}, vh={vh})")
                if states["ch3_flight"]["langFabGap"] < 4:
                    errors.append(f"{label}: #film-lang-switch collides with #download-fab (gap={states['ch3_flight']['langFabGap']}px)")
                if states["ch8_deep"]["pipOp"] > 0.05:
                    errors.append(f"{label}: Ch 8 Deep should tuck Shallow PiP (pipOp={states['ch8_deep']['pipOp']})")
                if states["ch8_deep"]["profileOp"] > 0.05 or states["ch9_grp"]["profileOp"] > 0.05:
                    errors.append(f"{label}: camera bounced out of phone between Ch 7 and Ch 9 (ch8={states['ch8_deep']['profileOp']}, ch9={states['ch9_grp']['profileOp']})")
                if states["ch10_brain"]["profileOp"] < 0.95 or states["ch10_brain"]["brainOp"] < 0.85:
                    errors.append(f"{label}: consolidated Ch 10 reader/brain visibility too low (profile={states['ch10_brain']['profileOp']}, brain={states['ch10_brain']['brainOp']})")
                if states["ch9_grp"]["dmTf"] == states["ch9_grp"]["grpTf"] or "%" not in states["ch9_grp"]["dmTf"]:
                    errors.append(f"{label}: DM/Group push-nav did not displace horizontally at ch9_grp")
                if states["ch9_grp"]["grpVnOp"] < 0.95 or states["ch9_grp"]["grpPhotoOp"] < 0.95:
                    errors.append(
                        f"{label}: group compose elements not settled at ch9_grp "
                        f"(grpVn={states['ch9_grp']['grpVnOp']}, grpPhoto={states['ch9_grp']['grpPhotoOp']})"
                    )
                if not states["ch10_out"]["zoomCanvasOn"] or states["ch10_out"]["homeCanvasVis"] != "visible":
                    errors.append(f"{label}: zero-scale #portal-home-canvas not active at ch10_out: {states['ch10_out']}")
                if any(states["ch10_out"][k] != "none" for k in ("homeCanvasTf", "blockCanvasTf", "roomCanvasTf")):
                    errors.append(f"{label}: zoom canvases must never CSS-scale (transform must stay 'none'): {states['ch10_out']}")
                if not el_vis_above(states["ch10_out"]["roomState"], 0.5) or not all(el_handed_off(c, 0.05) for c in states["ch10_out"]["carrierG"]):
                    errors.append(
                        f"{label}: #ly-room not visible or kludged #carrier-g1..4 visible at ch10_out "
                        f"(room={states['ch10_out']['roomState']}, carriers={states['ch10_out']['carrierG']})"
                    )
                if states["ch11_city_out"]["homeVis"] != "visible" or not el_vis_above(states["ch11_city_out"]["globeState"], 0.95) or not all(el_handed_off(c, 0.05) for c in states["ch11_city_out"]["carrierG"]):
                    errors.append(
                        f"{label}: townhouse-on-globe lockstep missing or #carrier-g1..4 visible at ch11_city_out "
                        f"(homeVis={states['ch11_city_out']['homeVis']}, globe={states['ch11_city_out']['globeState']}, carriers={states['ch11_city_out']['carrierG']})"
                    )
                if not el_vis_above(states["ch11_fan"]["globeState"], 0.95) or not all(el_handed_off(c, 0.05) for c in states["ch11_fan"]["carrierG"]):
                    errors.append(
                        f"{label}: #ly-globe not solid or #carrier-g1..4 not handed off at ch11_fan "
                        f"(globe={states['ch11_fan']['globeState']}, carriers={states['ch11_fan']['carrierG']})"
                    )
                if states["ch3_flight"]["photoPe"] != "none" or states["ch11_fan"]["photoPe"] != "none":
                    errors.append(f"{label}: lyPhoto leaked pointer-events when hidden")
                if states["hero"]["fab"] or not states["ch3_flight"]["fab"] or states["ch14_fin"]["fab"]:
                    errors.append(f"{label}: FAB visibility wrong (hero={states['hero']['fab']}, mid={states['ch3_flight']['fab']}, end={states['ch14_fin']['fab']})")
                if min(states["ch13_photo"]["tags"]) < 0.98 or len(states["ch13_photo"]["tags"]) != 4:
                    errors.append(f"{label}: photo tags incomplete/faded at ch13_photo: {states['ch13_photo']['tags']}")
                if states["ch13_vec"]["photoVecOp"] < 0.98 or states["ch13_vec"]["flatlayMenuOp"] < 0.98:
                    errors.append(f"{label}: vector transition must complete BEFORE frame/menu disappears (vec={states['ch13_vec']['photoVecOp']}, menu={states['ch13_vec']['flatlayMenuOp']})")
                if label != "mobile" and states["ch13_photo"]["loupeOp"] > 0.05:
                    errors.append(f"{label}: loupe stayed visible over Libro at ch13_photo (op={states['ch13_photo']['loupeOp']})")
                want_par = "xMidYMid meet" if label == "mobile" else "xMidYMid slice"
                if states["ch14_mid"]["finClip"].strip().lower() != "none":
                    errors.append(
                        f"{label}: ly-finale clip-path must be 'none' at ch14_mid "
                        f"(got {states['ch14_mid']['finClip']!r})"
                    )
                if states["ch14_fin"]["cafePar"] != want_par:
                    errors.append(f"{label}: cafe preserveAspectRatio={states['ch14_fin']['cafePar']!r}, expected {want_par!r}")
                if not states["ch14_fin"]["finaleActive"] or len(states["ch14_fin"]["bubs"]) != 6 or min(states["ch14_fin"]["bubs"]) < 0.98:
                    errors.append(f"{label}: finale bubbles missing/faded: active={states['ch14_fin']['finaleActive']} bubs={states['ch14_fin']['bubs']}")
                if not states["ch14_fin"]["ctaInView"]:
                    errors.append(f"{label}: finale CTA headline outside viewport")
                if any(s["circles"] for s in states.values()):
                    errors.append(f"{label}: circle() wipe detected: {[s['circles'] for s in states.values() if s['circles']]}")
                if any(s["overflow"] for s in states.values()):
                    errors.append(f"{label}: horizontal overflow detected")
                if any(s["broken"] for s in states.values()):
                    errors.append(f"{label}: broken eager images")
                cafe_loop = check_cafe_loop(page, label, vw, vh, span, errors)
                lang_dialog = check_languages_dialog(page, label, errors)
                if errs:
                    errors.append(f"{label}: console errors: {errs}")
                report[label] = {
                    "span": span,
                    "scrollOverflowY": scroll_overflow_y,
                    "pillGap": round(states["ch1_lock"]["pillGap"], 1),
                    "ch1LockEnv": states["ch1_lock"]["envState"],
                    "ch2Block": states["ch2_block"]["blockState"],
                    "ch2Env": states["ch2_block"]["envState"],
                    "ch2Globe": states["ch2_block"]["globeState"],
                    "ch3FlightEnv": states["ch3_flight"]["envState"],
                    "beaconPinOp": states["ch4_city"]["pinOp"],
                    "ch5WinRoom": states["ch5_win"]["roomState"],
                    "ch5WinProfile": states["ch5_win"]["profileState"],
                    "roomClip": states["ch5_win"]["roomClip"],
                    "profileOp": states["ch10_brain"]["profileOp"],
                    "brainOp": states["ch10_brain"]["brainOp"],
                    "ch8HoldReveal": states["ch8_hold"]["recHolding"] and states["ch8_hold"]["holdBadgeVis"],
                    "grpVnOp": states["ch9_grp"]["grpVnOp"],
                    "grpPhotoOp": states["ch9_grp"]["grpPhotoOp"],
                    "ch10OutRoom": states["ch10_out"]["roomState"],
                    "ch10OutCarrierG": states["ch10_out"]["carrierG"],
                    "ch11CityOutVis": states["ch11_city_out"]["cityVis"],
                    "ch11CityOutCarrierG": states["ch11_city_out"]["carrierG"],
                    "ch11FanGlobe": states["ch11_fan"]["globeState"],
                    "ch11FanCarrierG": states["ch11_fan"]["carrierG"],
                    "finMidClip": states["ch14_mid"]["finClip"],
                    "bubs": states["ch14_fin"]["bubs"],
                    "cafePar": states["ch14_fin"]["cafePar"],
                    "cafeLoop": cafe_loop,
                    "langDialog": lang_dialog,
                }
                ctx.close()

            # Reduced motion check (layout stack, static content, canvas, and [data-open-languages] -> #languages-dialog)
            rctx = browser.new_context(viewport={"width": 1440, "height": 900}, reduced_motion="reduce")
            rp = rctx.new_page()
            rp.goto("http://127.0.0.1:18893/?hero=0&snap=1", wait_until="networkidle")
            rp.wait_for_function("() => document.body.dataset.scenesReady === '1'", timeout=15000)
            rp.wait_for_timeout(300)
            rm = rp.evaluate("""() => {
              const bubs = [...document.querySelectorAll('[id^="anim-bub-"]')];
              const langBtn = document.querySelector('[data-open-languages]');
              langBtn?.scrollIntoView({ block: 'center' });
              const br = langBtn?.getBoundingClientRect();
              const hit = br ? document.elementFromPoint(br.left + br.width / 2, br.top + br.height / 2) : null;
              const loupe = document.getElementById('anim-loupe');
              const dlg = document.getElementById('languages-dialog');
              return {
                active: document.getElementById('ly-finale').classList.contains('is-active'),
                bubOps: bubs.map(el => parseFloat(getComputedStyle(el).opacity)),
                animName: getComputedStyle(document.getElementById('anim-bub-1')).animationName,
                typed: document.getElementById('f-mom-typed').textContent,
                rec: document.getElementById('f-rec-bubble').textContent,
                loupeDisp: loupe ? getComputedStyle(loupe).display : 'missing',
                langBtnTag: hit ? hit.tagName : 'none',
                langBtnUnburied: !!(langBtn && hit && hit.tagName === 'BUTTON' && langBtn.contains(hit)),
                langDialogInitiallyClosed: dlg ? !dlg.open : false,
              };
            }""")
            rm_dialog = check_languages_dialog(rp, "reduced-motion", errors)
            rm["langDialog"] = rm_dialog
            if (
                not rm["active"]
                or len(rm["bubOps"]) != 6
                or min(rm["bubOps"]) < 0.99
                or rm["animName"] != "none"
                or not rm["typed"]
                or rm["rec"] in ("", "Waiting…")
                or rm["loupeDisp"] != "none"
                or rm["langBtnTag"] != "BUTTON"
                or not rm["langBtnUnburied"]
                or not rm["langDialogInitiallyClosed"]
                or not rm_dialog["opened"]
                or rm_dialog["visibleLinks"] != 55
                or not rm_dialog["closed"]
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
            for plat, ua, want_primary in [
                ("ios", "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X)", "apps.apple.com"),
                ("android", "Mozilla/5.0 (Linux; Android 15; Pixel 8)", "play.google.com"),
            ]:
                fp = browser.new_page(viewport={"width": 390, "height": 844}, user_agent=ua)
                fp.goto("http://127.0.0.1:18893/?hero=0&snap=1", wait_until="networkidle")
                hrefs = fp.evaluate("() => [...document.querySelectorAll('#download-fab a[href]')].map(a => a.getAttribute('href') || '')")
                if not any("apps.apple.com" in h for h in hrefs) or not any("play.google.com" in h for h in hrefs):
                    errors.append(f"FAB {plat} missing both iOS and Android links: {hrefs}")
                elif want_primary not in (hrefs[0] if hrefs else ""):
                    errors.append(f"FAB {plat} did not prioritize {want_primary} first: {hrefs}")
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
