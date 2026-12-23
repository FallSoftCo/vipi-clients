/* Endless Café "Tag" Loop — rock-steady close-up table with big, animated bouncing speech bubbles across 55 languages */
import { CAFE_LANGUAGES } from './cafe-languages.js?v=190f55a2c15a';

const STEP_PX = 85;
const FIRST_TAG_PX = 16;
const BUB_ORDER = [1, 6, 2, 3, 4, 5];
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
  let lastPopStep = 0;
  let langIdx = 0;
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
        el, shadow, pill, text, cx: origX + origW / 2, appliedLang: -1,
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
    b.el.classList.remove('is-pop-a', 'is-pop-b');
    b.appliedLang = -1;
  }

  function paintBubble(b, langIndex) {
    const n = total();
    if (!n) return;
    const idx = ((langIndex % n) + n) % n;
    if (b.appliedLang === idx) return;
    const lang = CAFE_LANGUAGES[idx];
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
    const w = Math.max(88, Math.min(212, textW + 38));
    const x = b.cx - w / 2;
    b.pill.setAttribute('x', x.toFixed(1));
    b.pill.setAttribute('width', w.toFixed(1));
    b.shadow.setAttribute('x', (x + 2).toFixed(1));
    b.shadow.setAttribute('width', w.toFixed(1));
    b.text.setAttribute('x', b.cx.toFixed(1));
    b.appliedLang = idx;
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
      const stepChanged = activeStep !== lastPopStep;
      const popClass = activeStep % 2 === 1 ? 'is-pop-a' : 'is-pop-b';
      const oldClass = activeStep % 2 === 1 ? 'is-pop-b' : 'is-pop-a';
      bubbles.forEach((b, j) => {
        if (activeStep > 0) {
          paintBubble(b, activeStep * BUB_ORDER.length + j);
          if (stepChanged) {
            b.el.classList.remove(oldClass);
            b.el.classList.add(popClass);
          }
          // Let CSS @keyframes drive the bouncy pop cleanly from each bubble's tail without inline transform lock!
          b.el.style.transform = '';
        } else {
          if (b.appliedLang !== -1) restoreBubble(b);
          b.el.style.transform = '';
        }
      });
      lastPopStep = activeStep;
    }

    if (slotCafe && inLoop) {
      // Zero panning: keep the camera rock-steady on all 6 huddled friends while big speech bubbles pop joyfully!
      const isMob = window.innerWidth <= 768;
      const sc = isMob ? 1.48 : 1.36;
      const panY = isMob ? 12 : 16;
      slotCafe.style.transformOrigin = '50% 28%';
      slotCafe.style.transform = `translate3d(0px, ${panY}px, 0) scale(${sc})`;
    }
    updateHud();
  }

  const advance = (delta) => { loopOffset = Math.max(0, loopOffset + delta); apply(); };

  function reset() {
    loopOffset = 0;
    activeStep = 0;
    lastPopStep = 0;
    langIdx = 0;
    if (ensureBubbles()) {
      bubbles.forEach((b) => { restoreBubble(b); b.el.style.transform = ''; });
    }
    if (slotCafe && inLoop) apply();
    updateHud();
  }

  function onFilmProgress(p) {
    const nowInLoop = (Number(p) || 0) >= 0.992;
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
    stepTo(langIndex) { const n = Math.max(0, Number(langIndex) || 0); loopOffset = n > 0 ? FIRST_TAG_PX + (n - 1) * STEP_PX + 1 : 0; apply(); },
    getState,
    reset,
  };
  return { onFilmProgress, reset, getState };
}
