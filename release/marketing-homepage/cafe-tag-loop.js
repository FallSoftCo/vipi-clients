/* Endless Café "Tag" Loop — cycles all 55 languages across the 6 café table bubbles forever */
import { CAFE_LANGUAGES } from './cafe-languages.js?v=190f55a2c15a';

const STEP_PX = 240;
const FIRST_TAG_PX = 60;
const BUB_ORDER = [1, 6, 2, 3, 4, 5];
const clamp01 = (v) => (v < 0 ? 0 : v > 1 ? 1 : v);
const hasOpenDialog = () => Boolean(document.querySelector('dialog[open]'));
const stepForOffset = (off) => (off < FIRST_TAG_PX ? 0 : Math.floor((off - FIRST_TAG_PX) / STEP_PX) + 1);
const setOptAttr = (el, k, v) => (v == null || v === '' ? el.removeAttribute(k) : el.setAttribute(k, v));

function wireLanguagesDialog() {
  const dialog = document.getElementById('languages-dialog');
  if (!dialog) return;
  document.querySelectorAll('[data-open-languages]').forEach((btn) => {
    btn.addEventListener('click', () => { if (!dialog.open) dialog.showModal?.(); });
  });
  dialog.querySelectorAll('[data-langs-close]').forEach((btn) => {
    btn.addEventListener('click', () => dialog.close?.());
  });
  dialog.addEventListener('click', (e) => { if (e.target === dialog) dialog.close?.(); });
  if (location.hash === '#languages' && !dialog.open) dialog.showModal?.();
}

export function initCafeTagLoop({ slotCafe, hudCount, hudName, hudWord, hudGloss, reduced = false } = {}) {
  wireLanguagesDialog();

  let inLoop = false;
  let loopOffset = 0;
  let activeStep = 0;
  let langIdx = 0;
  let hadSway = false;
  let cachedSvg = null;
  let bubbles = [];

  const total = () => CAFE_LANGUAGES.length;

  function ensureBubbles() {
    const svg = slotCafe?.querySelector?.('svg') || null;
    if (!svg) return false;
    if (svg === cachedSvg && bubbles.length === BUB_ORDER.length) return true;
    const next = BUB_ORDER.map((id) => {
      const el = svg.querySelector(`#anim-bub-${id}`);
      const rects = el?.querySelectorAll('rect') || [];
      const text = el?.querySelector('text');
      const [shadow, pill] = rects;
      if (!el || !shadow || !pill || !text) return null;
      const origX = Number(pill.getAttribute('x')) || 0;
      const origW = Number(pill.getAttribute('width')) || 0;
      return {
        el, shadow, pill, text, cx: origX + origW / 2, appliedStep: 0,
        origShadowX: shadow.getAttribute('x'), origX: pill.getAttribute('x'), origW: pill.getAttribute('width'),
        origWord: text.textContent, origTextX: text.getAttribute('x'), origLang: text.getAttribute('lang'),
        origDir: text.getAttribute('dir'), origDirection: text.getAttribute('direction'), origBidi: text.getAttribute('unicode-bidi'),
      };
    });
    if (next.some((b) => !b)) return false;
    cachedSvg = svg;
    bubbles = next;
    return true;
  }

  function restoreBubble(b) {
    b.text.textContent = b.origWord;
    setOptAttr(b.text, 'x', b.origTextX);
    setOptAttr(b.text, 'lang', b.origLang);
    setOptAttr(b.text, 'dir', b.origDir);
    setOptAttr(b.text, 'direction', b.origDirection);
    setOptAttr(b.text, 'unicode-bidi', b.origBidi);
    setOptAttr(b.pill, 'x', b.origX);
    setOptAttr(b.pill, 'width', b.origW);
    setOptAttr(b.shadow, 'x', b.origShadowX);
    setOptAttr(b.shadow, 'width', b.origW);
    b.appliedStep = 0;
  }

  function paintBubble(b, step) {
    const n = total();
    if (!n) return;
    if (step <= 0) { if (b.appliedStep !== 0) restoreBubble(b); return; }
    if (b.appliedStep === step) return;
    const lang = CAFE_LANGUAGES[step % n];
    if (!lang) return;
    b.text.textContent = lang.word;
    b.text.setAttribute('lang', lang.code);
    b.text.setAttribute('dir', lang.dir);
    b.text.setAttribute('direction', lang.dir);
    setOptAttr(b.text, 'unicode-bidi', lang.dir === 'rtl' ? 'isolate' : null);
    let textW = 0;
    try { if (typeof b.text.getComputedTextLength === 'function') textW = b.text.getComputedTextLength(); }
    catch { textW = 0; }
    if (!(textW > 0)) textW = lang.word.length * 10 + 12;
    const w = Math.max(82, Math.min(204, textW + 34));
    const x = b.cx - w / 2;
    b.pill.setAttribute('x', x.toFixed(1));
    b.pill.setAttribute('width', w.toFixed(1));
    b.shadow.setAttribute('x', (x + 2).toFixed(1));
    b.shadow.setAttribute('width', w.toFixed(1));
    b.text.setAttribute('x', b.cx.toFixed(1));
    b.appliedStep = step;
  }

  function updateHud() {
    const n = total();
    const lang = n ? CAFE_LANGUAGES[langIdx] : null;
    if (!lang) return;
    if (hudCount) hudCount.textContent = `${String(langIdx + 1).padStart(2, '0')} / ${n}`;
    if (hudName) hudName.textContent = lang.name;
    if (hudWord) {
      hudWord.textContent = lang.word;
      hudWord.setAttribute('lang', lang.code);
      hudWord.setAttribute('dir', lang.dir);
    }
    if (hudGloss) hudGloss.textContent = lang.roman ? `${lang.roman} — ${lang.gloss}` : lang.gloss;
  }

  function apply() {
    const n = total();
    if (!n) return;
    loopOffset = Math.max(0, loopOffset);
    activeStep = stepForOffset(loopOffset);
    langIdx = activeStep % n;

    if (ensureBubbles()) {
      const localU = activeStep > 0 ? ((loopOffset - FIRST_TAG_PX) % STEP_PX) / STEP_PX : 0;
      const pop = activeStep > 0 ? 1 + 0.14 * Math.sin(clamp01(localU / 0.25) * Math.PI) : 1;
      const activeSlot = activeStep % BUB_ORDER.length;
      bubbles.forEach((b, j) => {
        const slotStep = activeStep > 0 ? activeStep - ((activeStep - j + BUB_ORDER.length) % BUB_ORDER.length) : 0;
        paintBubble(b, slotStep);
        if (loopOffset > 0 || b.appliedStep !== 0 || hadSway) {
          const sc = activeStep > 0 && j === activeSlot ? pop : 1;
          b.el.style.transform = `translate3d(0, 0px, 0) scale(${sc.toFixed(3)})`;
        }
      });
    }

    if (slotCafe) {
      if (loopOffset > 0) {
        const isMob = window.innerWidth <= 768;
        const vw = window.innerWidth || 1280;
        const zoomIn = clamp01(loopOffset / 260);
        const targetSc = isMob ? 1.36 : 1.32;
        const sc = 1 + (targetSc - 1) * zoomIn;
        const maxPan = Math.max(0, ((sc - 1) * vw) * 0.42);
        const panX = Math.sin(loopOffset / (isMob ? 420 : 520)) * maxPan;
        const panY = (isMob ? Math.sin(loopOffset / 680) * 4 : -18 + Math.cos(loopOffset / 760) * 6) * zoomIn;
        slotCafe.style.transformOrigin = '50% 42%';
        slotCafe.style.transform = `translate3d(${panX.toFixed(2)}px, ${panY.toFixed(2)}px, 0) scale(${sc.toFixed(4)})`;
        hadSway = true;
      } else if (hadSway) {
        slotCafe.style.transform = 'scale(1)';
        hadSway = false;
      }
    }
    updateHud();
  }

  const advance = (delta) => { loopOffset = Math.max(0, loopOffset + delta); apply(); };

  function reset() {
    loopOffset = 0;
    activeStep = 0;
    langIdx = 0;
    if (ensureBubbles()) {
      bubbles.forEach((b) => { restoreBubble(b); b.el.style.transform = 'translate3d(0, 0px, 0) scale(1)'; });
    }
    if (slotCafe && hadSway) slotCafe.style.transform = 'scale(1)';
    hadSway = false;
    updateHud();
  }

  function onFilmProgress(p) {
    const nowInLoop = (Number(p) || 0) >= 0.994;
    if (nowInLoop && !inLoop) { inLoop = true; apply(); }
    else if (!nowInLoop && inLoop) { inLoop = false; if (loopOffset > 0) { loopOffset = 0; apply(); } }
  }

  const getState = () => ({ inLoop, loopOffset, step: activeStep, langIdx, total: total(), current: CAFE_LANGUAGES[langIdx] });

  if (!reduced) {
    window.addEventListener('wheel', (e) => {
      if (!inLoop || hasOpenDialog() || !e.deltaY) return;
      const dy = e.deltaMode === 1 ? e.deltaY * 16 : e.deltaMode === 2 ? e.deltaY * window.innerHeight : e.deltaY;
      if (dy > 0) { e.preventDefault(); advance(dy); }
      else if (loopOffset > 0) { loopOffset = 0; apply(); }
    }, { passive: false });

    let lastTouchY = null;
    const clearTouch = () => { lastTouchY = null; };
    window.addEventListener('touchstart', (e) => { lastTouchY = e.touches.length === 1 ? e.touches[0].clientY : null; }, { passive: true });
    window.addEventListener('touchmove', (e) => {
      if (lastTouchY === null || e.touches.length !== 1) return;
      const dy = lastTouchY - e.touches[0].clientY;
      lastTouchY = e.touches[0].clientY;
      if (inLoop && !hasOpenDialog() && dy) {
        if (dy > 0) { e.preventDefault(); advance(dy); }
        else if (loopOffset > 0) { loopOffset = 0; apply(); }
      }
    }, { passive: false });
    window.addEventListener('touchend', clearTouch, { passive: true });
    window.addEventListener('touchcancel', clearTouch, { passive: true });

    window.addEventListener('keydown', (e) => {
      if (!inLoop || hasOpenDialog() || e.metaKey || e.ctrlKey || e.altKey) return;
      if (e.target?.closest?.('dialog, input, textarea, select, button, a, [contenteditable="true"]')) return;
      if (e.key === 'ArrowDown' || e.key === 'PageDown' || (e.key === ' ' && !e.shiftKey)) {
        e.preventDefault();
        advance(STEP_PX);
      } else if ((e.key === 'ArrowUp' || e.key === 'PageUp') && loopOffset > 0) {
        loopOffset = 0; apply();
      }
    });
  }

  updateHud();
  window.__vipiCafeLoop = {
    stepTo(langIndex) { const n = Math.max(0, Number(langIndex) || 0); loopOffset = n * STEP_PX + (n > 0 ? 1 : 0); apply(); },
    getState,
    reset,
  };
  return { onFilmProgress, reset, getState };
}
