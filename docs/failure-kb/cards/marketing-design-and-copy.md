# Marketing Homepage Design & Copy (Anti-AI-Slop Mandate)

**Applies to:** `release/marketing-homepage/**`, `scripts/homepage_*.py`, `scripts/check-marketing-homepage.py`
**Incident:** `v1.1.1` homepage (`8e7b03a8` / `93ea99a6` / `ab39d346`) regressed from `1,429` lines (`59e4403c`) to `7,954px` desktop / `13,418px` mobile, `79` visible buttons, `6` hidden tabbed showcase panes, deleted all `7` editorial assets in `#features`, and injected a dark purple AI-SaaS slab with `Broadcast DSP v3 · −16 LUFS`, `19` pills, glowing status dot, `✨ Live reply preview`, `38` middle-dots `·`, and wrong speaker credit for `es-cafe`.

## Core Product Truth
- **Vipi is NOT a language-exchange app.** Never imply your friends speak the language you are learning (banned: *"Chat in your language. Learn theirs."*, *"language partner"*, *"pen pal"*, *"exchange"*). You and your existing friends text normally in your own language; Vipi privately swaps target words into **your** screen (Shallow → Medium → Deep) on-device.
- Most visitors arrive in short-lived sessions and either **scroll and close** or **scroll and download**. Every value proposition must be unmistakable while scrolling fast **without clicking a single tab or control**.

## Hard Rules
1. **Scroll-first, zero hidden showcase panes:**
   - Never hide primary features (Shallow vs. Deep, OCR, Immersion Browser, Voice Notes, Encrypted Calls, Shared Plans, Privacy hops) behind tabs, accordions, or multi-step carousels. Show them side-by-side or as glanceable visual strips.
   - Keep interactive chrome minimal (`≤ 20` visible `<button>`s total): optional tap-to-hear audio play buttons, slow toggle, QR/credits dialog, and store links.
2. **Visual-first, tight copy:**
   - Desktop full-page height **`≤ 5,200px`**, mobile (`390×844`) **`≤ 8,500px`**.
   - Max `~550` visible prose words (excluding the compact SEO language directory).
   - No walls of text or beige prose cards-inside-cards. Max 1 short caption sentence (`≤ 12` words) per showcase card.
   - Prefer **real product visuals, crisp editorial photography, inline SVG diagrams, real waveform `peaks`, and restored brand SVGs** (`mackerel.svg`, `new-chat.svg`, `new-group.svg`, `friend-streak-wave.svg`, `photo-for-maya.webp`, `photo-vision-demo.webp`, `photo-ocr-menu.webp`) over fake CSS phone chrome packed with text.
3. **Human Pronunciation (`#voices`) must be visual & truthful:**
   - Warm cream/paper editorial surface — **never** a dark purple gradient SaaS box or glowing green status dot.
   - Pre-lit real `peaks`-derived waveforms visible at rest (never flat gray before clicking), syllable stress / reading guide, side-by-side `1.0×` vs `0.7×` visual speed comparison, and **exact per-word speaker attribution** from clip metadata. Never stitch isolated word clips and subtitle them as a natural sentence.
4. **Banned AI-isms & consumer-hostile jargon:**
   - **Copy:** no redundant eyebrow kicker pills above `<h1>`, no dot-chains (`>1` `·` in one line), no `"X, not Y"` or `"No X, no Y, just Z"` slogan formulas, no gratuitous emoji chrome (`✨`, `🔒`, `🎙`, `🔊`, `🛡`, `⚓`), no `100% offline / 100% free / Zero cloud` spam.
   - **Jargon:** never surface `LUFS`, `DSP`, `.vpack`, `Bergamot`, `ML Kit`, `DTLS-SRTP`, `X3DH`, `Double Ratchet`, or `Opus` in consumer showcase copy (link to the privacy notice and GitHub for technical detail).
   - **Visual:** stay strictly in Vipi's warm cream/plum/terracotta/gold editorial palette. No dark SaaS gradients (`linear-gradient`/`radial-gradient` dark slabs), no glowing live dots (`.vs-dot`), no pill badge soup (`border-radius: 999px` bloat).
5. **Mandatory verification before deploy:**
   - Run `python3 scripts/check-marketing-homepage.py`.
   - Capture desktop (`1440×900`) and mobile (`390×844`) Playwright screenshots of **every band**, inspect them visually via `read_file`, and verify zero clipping, wrapping bugs, broken contrast, or wrong attribution.
   - Never touch `privacy.html` / `terms.html` disclosures without matching backend facts.
