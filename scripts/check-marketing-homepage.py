#!/usr/bin/env python3
"""Anti-AI-slop static + Playwright gate for Vipi's editorial marketing homepage."""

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
DEMO_JS = SITE / "demo-conversation.js"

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
BANNED_DARK_HEX = re.compile(r"#(?:271928|1c131d|251926|17111a)\b", re.I)
BANNED_EXCHANGE_COPY = re.compile(
    r"\b(?:learn theirs|chat in your language\.\s*learn theirs|language exchange|language partner|pen pal|immersion off)\b",
    re.I,
)
BANNED_FAKE_MODE = re.compile(r"\bMedium\b")
ANTI_SLOGAN = re.compile(
    r"\b(?:not\s+(?:just|a|an|robotic|synthetic)|no\s+[^,.]{1,20},\s*no\s+[^,.]{1,20},\s*just)\b",
    re.I,
)
MAX_999_RADII = 4
MAX_BORDERED_CARDS = 2
MAX_DESKTOP_HEIGHT = 5400
MAX_MOBILE_HEIGHT = 8800
MAX_VISIBLE_BUTTONS = 20
MAX_VISIBLE_WORDS = 550


def parse_speakers_from_demo_js(text: str) -> dict[str, str]:
    speakers: dict[str, str] = {}
    m = re.search(r"export const studioVoiceData = (\{.*?\n\});", text, re.S)
    if not m:
        return speakers
    block = m.group(1)
    for cm in re.finditer(r"'([a-z]{2}-[a-z0-9-]+)': \{(.*?)\n    \},", block, re.S):
        cid, body = cm.group(1), cm.group(2)
        sm = re.search(r"speaker:\s*'([^']+)'", body)
        if sm:
            speakers[cid] = sm.group(1)
    return speakers


def static_checks() -> list[str]:
    errors: list[str] = []
    html = INDEX.read_text(encoding="utf-8")
    css = CSS.read_text(encoding="utf-8")
    js = JS.read_text(encoding="utf-8")
    demo_js = DEMO_JS.read_text(encoding="utf-8")

    html_no_comments = re.sub(r"<!--.*?-->", "", html, flags=re.S)
    html_visible = re.sub(r"<script.*?</script>|<style.*?</style>", "", html_no_comments, flags=re.S)

    for name, content in [("index.html", html_visible), ("home.css", css), ("home.js", js)]:
        jm = BANNED_JARGON.findall(content)
        if jm:
            errors.append(f"{name}: banned jargon found: {sorted(set(jm))}")
        em = BANNED_EMOJI.findall(content)
        if em:
            errors.append(f"{name}: banned UI emoji chrome found: {sorted(set(em))}")

    exm = BANNED_EXCHANGE_COPY.findall(html_no_comments)
    if exm:
        errors.append(f"index.html: banned language-exchange/fake-mode copy found: {sorted(set(exm))}")

    for name, content in [("index.html", html_visible), ("home.js", js)]:
        if BANNED_FAKE_MODE.search(content):
            errors.append(f"{name}: fake 'Medium' immersion mode found")

    if "gradient(" in css.lower():
        errors.append("home.css: CSS gradients are banned on the editorial homepage")

    for name, content in [("index.html", html_no_comments), ("home.css", css)]:
        dm = BANNED_DARK_HEX.findall(content)
        if dm:
            errors.append(f"{name}: banned dark SaaS gradient hex found: {sorted(set(dm))}")

    if ".vs-dot" in css or "vs-dot" in html:
        errors.append("Glowing status dot (.vs-dot) must not exist in homepage")

    if "<hr" in html_visible.lower():
        errors.append("index.html: horizontal <hr> dividers between bands are banned")

    html_no_dialog = re.sub(r"<dialog.*?</dialog>", "", html_visible, flags=re.S)
    for tag in re.findall(r"<(?:div|section|article)\b[^>]*\s+hidden(?:\s|=|>)[^>]*>", html_no_dialog):
        errors.append(f"index.html: hidden showcase container found: {tag[:80]}")

    for hm in re.finditer(r"<h[1-3]\b[^>]*>(.*?)</h[1-3]>", html_visible, re.S):
        heading = re.sub(r"<[^>]+>", "", hm.group(1)).strip()
        if ANTI_SLOGAN.search(heading):
            errors.append(f"index.html: banned 'X, not Y' heading pattern: {heading!r}")

    radii_count = css.count("border-radius: 999px")
    if radii_count > MAX_999_RADII:
        errors.append(f"home.css: border-radius: 999px count {radii_count} > {MAX_999_RADII}")

    js_lines = len(js.splitlines())
    if js_lines >= 500:
        errors.append(f"home.js: {js_lines} LOC >= 500 LOC limit")

    speakers = parse_speakers_from_demo_js(demo_js)
    row_blocks = re.findall(
        r'<div class="voice-row"[^>]*data-clip="([^"]+)"[^>]*>(.*?)</article>|<div class="voice-row"[^>]*data-clip="([^"]+)"[^>]*>(.*?)voice-credit"[^>]*>([^<]+)<',
        html_visible,
        re.S,
    )
    verified = 0
    for m in re.finditer(
        r'<div class="voice-row"[^>]*data-clip="([^"]+)"[^>]*>.*?class="voice-credit"[^>]*>([^<]+)<',
        html_visible,
        re.S,
    ):
        cid, shown = m.group(1), m.group(2).strip()
        expected = speakers.get(cid)
        verified += 1
        if not expected or expected not in shown:
            errors.append(f"Voice row {cid}: expected speaker {expected!r}, got {shown!r}")
    if verified < 3:
        errors.append(f"Expected >= 3 voice rows in #voices, found {verified}")

    return errors


def find_chrome() -> str | None:
    for path in CHROME_CANDIDATES:
        if Path(path).exists():
            return path
    return None


def runtime_checks() -> tuple[list[str], dict]:
    errors: list[str] = []
    report: dict = {}
    chrome = find_chrome()
    try:
        from playwright.sync_api import sync_playwright
    except ImportError as exc:
        return [f"Playwright unavailable: {exc}"], report

    srv = subprocess.Popen(
        [sys.executable, "-m", "http.server", "18893", "--bind", "127.0.0.1"],
        cwd=SITE,
        stdout=subprocess.DEVNULL,
        stderr=subprocess.DEVNULL,
    )
    time.sleep(0.45)
    try:
        with sync_playwright() as p:
            launch_kwargs = {"executable_path": chrome} if chrome else {}
            browser = p.chromium.launch(**launch_kwargs)
            for name, vw, vh, max_h in [
                ("desktop", 1440, 900, MAX_DESKTOP_HEIGHT),
                ("mobile", 390, 844, MAX_MOBILE_HEIGHT),
            ]:
                page = browser.new_page(viewport={"width": vw, "height": vh})
                console_errors: list[str] = []
                page.on("console", lambda m: console_errors.append(m.text) if m.type == "error" else None)
                page.on("pageerror", lambda e: console_errors.append(str(e)))
                page.goto("http://127.0.0.1:18893/?hero=0&journey=1.0", wait_until="networkidle")
                page.wait_for_timeout(250)
                page.evaluate("window.scrollTo(0, document.documentElement.scrollHeight)")
                page.wait_for_timeout(250)
                page.evaluate("window.scrollTo(0, 0)")
                page.wait_for_timeout(120)

                data = page.evaluate(
                    """() => {
                      const btns = [...document.querySelectorAll('button')].filter(el => el.offsetParent !== null);
                      const brokenImgs = [...document.querySelectorAll('img')]
                        .filter(img => {
                          const style = window.getComputedStyle(img);
                          const hiddenAncestor = img.closest('[hidden], dialog:not([open])');
                          if (hiddenAncestor || style.display === 'none' || img.offsetParent === null) return false;
                          return img.naturalWidth === 0;
                        })
                        .map(img => img.getAttribute('src'));
                      const borderedCards = [...document.querySelectorAll('article, .j-phone, .voice-row, .script-row, .feat-moment, .web-excerpt, .security-open, .zucker-open, .imm-float, .qr-card')]
                        .filter(el => {
                          const cs = window.getComputedStyle(el);
                          return [cs.borderTopWidth, cs.borderRightWidth, cs.borderBottomWidth, cs.borderLeftWidth]
                            .every(w => parseFloat(w) >= 1) && cs.borderTopStyle !== 'none';
                        }).length;
                      const dotViolations = [];
                      for (const el of document.querySelectorAll('p, span, strong, h1, h2, h3, h4, li, button, a, figcaption')) {
                        if (el.closest('dialog, script, style, #languages')) continue;
                        if (el.offsetParent === null) continue;
                        const direct = [...el.childNodes]
                          .filter(n => n.nodeType === Node.TEXT_NODE)
                          .map(n => n.nodeValue || '')
                          .join(' ');
                        const dots = (direct.match(/·/g) || []).length;
                        if (dots > 1) dotViolations.push({ tag: el.tagName, text: direct.trim().slice(0, 80), dots });
                      }
                      const clone = document.body.cloneNode(true);
                      clone.querySelectorAll('#languages, script, style, svg, dialog, option, [hidden]').forEach(n => n.remove());
                      const words = (clone.textContent || '').trim().split(/\\s+/).filter(Boolean).length;
                      const h1 = document.getElementById('headline')?.textContent?.trim() || '';
                      const explainer = document.getElementById('hero-explainer')?.textContent?.trim() || '';
                      const jb = document.getElementById('journey');
                      const js = jb?.querySelector('.journey-sticky');
                      const stickyRunway = jb && js && window.getComputedStyle(js).position === 'sticky'
                        ? Math.max(0, jb.getBoundingClientRect().height - js.getBoundingClientRect().height)
                        : 0;
                      const contentHeight = Math.round(document.documentElement.scrollHeight - stickyRunway);
                      return {
                        h1,
                        explainer,
                        borderedCards,
                        scrollHeight: document.documentElement.scrollHeight,
                        contentHeight,
                        stickyRunway: Math.round(stickyRunway),
                        scrollWidth: document.documentElement.scrollWidth,
                        innerWidth: window.innerWidth,
                        visibleButtons: btns.length,
                        brokenImgs,
                        dotViolations,
                        visibleWordsExclLangs: words,
                      };
                    }"""
                )
                data["consoleErrors"] = console_errors
                report[name] = data

                if data["h1"] != "Fluency with friends.":
                    errors.append(f"{name}: H1 must be 'Fluency with friends.', got {data['h1']!r}")
                if not data["explainer"]:
                    errors.append(f"{name}: #hero-explainer is empty")
                if data["borderedCards"] > MAX_BORDERED_CARDS:
                    errors.append(f"{name}: 4-sided bordered content cards {data['borderedCards']} > {MAX_BORDERED_CARDS}")
                if data["contentHeight"] > max_h:
                    errors.append(f"{name}: non-sticky contentHeight {data['contentHeight']}px > {max_h}px")
                if data["scrollWidth"] > data["innerWidth"]:
                    errors.append(f"{name}: horizontal overflow {data['scrollWidth']} > {data['innerWidth']}")
                if data["visibleButtons"] > MAX_VISIBLE_BUTTONS:
                    errors.append(f"{name}: visible buttons {data['visibleButtons']} > {MAX_VISIBLE_BUTTONS}")
                if data["visibleWordsExclLangs"] > MAX_VISIBLE_WORDS:
                    errors.append(f"{name}: visible words {data['visibleWordsExclLangs']} > {MAX_VISIBLE_WORDS}")
                if data["brokenImgs"]:
                    errors.append(f"{name}: broken images: {data['brokenImgs']}")
                if data["dotViolations"]:
                    errors.append(f"{name}: >1 middle-dot in element: {data['dotViolations'][:3]}")
                if console_errors:
                    errors.append(f"{name}: console errors: {console_errors}")
                page.close()

            expected_exp = {
                0: "Your friends are now bilingual.",
                1: "Acquire a new language while you text friends.",
                2: "Acquire a language in your daily chats.",
                3: "Text normally. Acquire any of 55 languages.",
            }
            for v_idx, want in expected_exp.items():
                vp = browser.new_page(viewport={"width": 1440, "height": 900})
                vp.goto(f"http://127.0.0.1:18893/?hero={v_idx}&journey=1.0", wait_until="networkidle")
                h1 = vp.locator("#headline").inner_text().strip()
                got = vp.locator("#hero-explainer").inner_text().strip()
                if h1 != "Fluency with friends.":
                    errors.append(f"hero={v_idx}: H1 drifted to {h1!r}")
                if got != want:
                    errors.append(f"hero={v_idx}: expected explainer {want!r}, got {got!r}")
                if "spanish" in got.lower():
                    errors.append(f"hero={v_idx}: hero explainer must not lock onto Spanish: {got!r}")
                if vp.evaluate("document.documentElement.scrollWidth > window.innerWidth"):
                    errors.append(f"hero={v_idx}: horizontal overflow on desktop")
                tops = vp.evaluate("[...document.querySelectorAll('.journey-lang-tabs .hero-lang-tab')].map(el => el.getBoundingClientRect().top)")
                if len(tops) != 5 or (max(tops) - min(tops)) > 2:
                    errors.append(f"hero={v_idx}: language tabs wrapped onto multiple lines: {tops}")
                if v_idx == 1:
                    if "コーヒー" not in vp.locator("#j-you-bubble").inner_text():
                        errors.append("default journey You bubble must showcase non-Spanish script (コーヒー)")
                    vp.locator('.hero-lang-tab[data-hero-lang="es"]').click()
                    if "café" not in vp.locator("#j-you-bubble").inner_text():
                        errors.append("es click did not update journey You bubble to café")
                    if "spanish" in vp.locator("#hero-explainer").inner_text().lower():
                        errors.append("clicking Spanish must not rewrite universal hero explainer")
                    vp.locator('.hero-lang-tab[data-hero-lang="fr"]').click()
                    if "Italian" not in vp.locator("#j-mom-lang").inner_text():
                        errors.append("fr click did not flip Maya to Italian")
                vp.close()

            # Causal scroll-scrubbing check (real scrolling drives typing, SVG globe rotation, ciphertext, translation)
            for label, vw, vh, min_runway in [("desktop", 1440, 900, 2200), ("mobile", 390, 844, 1600)]:
                sp = browser.new_page(viewport={"width": vw, "height": vh})
                sp.goto("http://127.0.0.1:18893/?hero=0&snap=1", wait_until="networkidle")
                sp.wait_for_timeout(150)
                metrics = sp.evaluate("""() => {
                  const b = document.getElementById('journey');
                  const s = b.querySelector('.journey-sticky');
                  return { top: b.getBoundingClientRect().top + window.scrollY, span: b.offsetHeight - s.offsetHeight };
                }""")
                if metrics["span"] < min_runway:
                    errors.append(f"{label}: scroll runway {metrics['span']}px < {min_runway}px")
                snaps = {}
                for frac in [0.06, 0.16, 0.48, 0.72, 0.96]:
                    y = int(metrics["top"] + metrics["span"] * frac)
                    sp.evaluate(f"window.scrollTo(0, {y})")
                    sp.wait_for_timeout(80)
                    snaps[frac] = sp.evaluate("""() => ({
                      typed: document.getElementById('j-mom-typed').textContent,
                      globeT: document.getElementById('svg-globe').style.transform,
                      flyerOp: parseFloat(document.getElementById('j-flyer').style.opacity || '0'),
                      flyerTxt: document.getElementById('j-flyer-text').textContent,
                      youTxt: document.getElementById('j-you-bubble').textContent,
                      fabShown: document.getElementById('download-fab').classList.contains('is-shown'),
                    })""")
                if len(snaps[0.16]["typed"]) <= len(snaps[0.06]["typed"]):
                    errors.append(f"{label}: typing did not advance with scroll: {snaps[0.06]['typed']!r} -> {snaps[0.16]['typed']!r}")
                if snaps[0.06]["globeT"] == snaps[0.96]["globeT"]:
                    errors.append(f"{label}: SVG globe did not rotate/move across scroll")
                if snaps[0.48]["flyerOp"] < 0.7 or "9f3a" not in snaps[0.48]["flyerTxt"]:
                    errors.append(f"{label}: encrypted packet missing at mid-flight: {snaps[0.48]}")
                if "コーヒー" not in snaps[0.96]["youTxt"]:
                    errors.append(f"{label}: final scroll beat did not translate to コーヒー: {snaps[0.96]['youTxt']!r}")
                if not snaps[0.48]["fabShown"]:
                    errors.append(f"{label}: platform-aware Download FAB did not appear mid-scroll")
                sp.close()

            # Platform-aware Download FAB routing check
            for plat, ua, want_href, want_label in [
                ("ios", "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X)", "apps.apple.com", "App Store"),
                ("android", "Mozilla/5.0 (Linux; Android 15; Pixel 8)", "play.google.com", "Google Play"),
            ]:
                fp = browser.new_page(viewport={"width": 390, "height": 844}, user_agent=ua)
                fp.goto("http://127.0.0.1:18893/?hero=0", wait_until="networkidle")
                href = fp.locator("#download-fab").get_attribute("href") or ""
                lbl = fp.locator("#download-fab [data-fab-label]").inner_text().strip()
                if want_href not in href or lbl != want_label:
                    errors.append(f"FAB {plat}: expected {want_href}/{want_label}, got {href}/{lbl}")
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
    print(f"home.css border-radius:999px={CSS.read_text().count('border-radius: 999px')} home.js LOC={len(JS.read_text().splitlines())}")
    if errors:
        print("\nFAILED:")
        for e in errors:
            print(f"  - {e}")
        return 1
    print("\nPASS: check-marketing-homepage.py")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
