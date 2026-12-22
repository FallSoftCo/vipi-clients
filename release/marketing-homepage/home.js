import { studioVoiceData } from './demo-conversation.js?v=7cb23c1c3fbf';
import { initScrollytelling, initDownloadFab } from './home-scrolly.js?v=edea749a59ac';

const clips = studioVoiceData?.clips || {};
const slowByRow = new WeakMap();
let activeAudio = null;
let activeRaf = 0;
let activeReset = null;

function stopPlayback() {
  if (activeRaf) { cancelAnimationFrame(activeRaf); activeRaf = 0; }
  if (activeAudio) {
    const audio = activeAudio;
    activeAudio = null;
    audio.onended = null;
    audio.onerror = null;
    try { audio.pause(); } catch { /* ignore */ }
  }
  if (activeReset) {
    const fn = activeReset;
    activeReset = null;
    fn();
  }
}

const preferOgg = (() => {
  if (typeof Audio !== 'function') return false;
  const probe = new Audio();
  return typeof probe.canPlayType === 'function' && probe.canPlayType('audio/ogg') !== '';
})();

function playClip(clipId, { rate = 1.0, onProgress, onStart, onDone } = {}) {
  const clip = clips[clipId];
  if (!clip) return;
  stopPlayback();
  const trySource = (useMp3) => {
    const src = !useMp3 && preferOgg && clip.ogg ? clip.ogg : clip.mp3 || clip.ogg;
    if (!src) { onDone?.(); return; }
    const audio = new Audio();
    audio.preload = 'none';
    audio.src = src;
    audio.playbackRate = rate;
    if ('preservesPitch' in audio) audio.preservesPitch = true;
    if ('webkitPreservesPitch' in audio) audio.webkitPreservesPitch = true;
    activeAudio = audio;
    activeReset = () => onDone?.();
    onStart?.();
    const finish = () => { if (activeAudio === audio) stopPlayback(); };
    const tick = () => {
      if (activeAudio !== audio) return;
      const dur = Number.isFinite(audio.duration) && audio.duration > 0 ? audio.duration : (clip.duration_ms || 900) / 1000;
      onProgress?.(Math.max(0, Math.min(1, audio.currentTime / dur)));
      activeRaf = requestAnimationFrame(tick);
    };
    audio.onended = finish;
    audio.onerror = () => { if (!useMp3 && clip.mp3 && src !== clip.mp3) trySource(true); else finish(); };
    const p = audio.play();
    activeRaf = requestAnimationFrame(tick);
    p?.catch?.((err) => {
      if (err?.name === 'AbortError' || activeAudio !== audio) return;
      if (!useMp3 && clip.mp3 && src !== clip.mp3) trySource(true); else finish();
    });
  };
  trySource(false);
}

function escapeHtml(text) {
  return String(text).replaceAll('&', '&amp;').replaceAll('<', '&lt;').replaceAll('>', '&gt;').replaceAll('"', '&quot;').replaceAll("'", '&#39;');
}

function initVoiceRows() {
  for (const row of document.querySelectorAll('.voice-row[data-clip]')) {
    const clipId = row.dataset.clip;
    const clip = clips[clipId];
    const playBtn = row.querySelector('.voice-play');
    const slowBtn = row.querySelector('.slow-toggle');
    const bars = [...row.querySelectorAll('.wf-bar')];
    const playhead = row.querySelector('.wf-head');
    const creditEl = row.querySelector('.voice-credit');
    if (clip && creditEl && clip.speaker) {
      creditEl.textContent = `${row.dataset.langLabel || clip.lang.toUpperCase()} \u00b7 ${clip.speaker}`;
    }
    const setProgress = (pct) => {
      const lit = Math.max(1, Math.round(pct * bars.length));
      bars.forEach((bar, i) => { bar.style.transform = ''; bar.classList.toggle('is-lit', i < lit); });
      if (playhead) {
        const x = (pct * 238 + 1).toFixed(1);
        playhead.setAttribute('x1', x);
        playhead.setAttribute('x2', x);
      }
    };
    const reset = () => {
      row.classList.remove('is-playing');
      playBtn?.setAttribute('aria-pressed', 'false');
      bars.forEach((b) => b.classList.remove('is-lit'));
      if (playhead?.dataset.restX) {
        playhead.setAttribute('x1', playhead.dataset.restX);
        playhead.setAttribute('x2', playhead.dataset.restX);
      }
    };
    slowBtn?.addEventListener('click', () => {
      const next = !slowByRow.get(row);
      slowByRow.set(row, next);
      slowBtn.setAttribute('aria-pressed', String(next));
    });
    playBtn?.addEventListener('click', () => {
      if (row.classList.contains('is-playing')) { stopPlayback(); return; }
      playClip(clipId, {
        rate: slowByRow.get(row) ? 0.7 : 1.0,
        onStart: () => { row.classList.add('is-playing'); playBtn.setAttribute('aria-pressed', 'true'); setProgress(0.04); },
        onProgress: setProgress,
        onDone: reset,
      });
    });
  }
}

function initTapToHear() {
  for (const btn of document.querySelectorAll('[data-hear-clip]')) {
    btn.addEventListener('click', () => {
      if (btn.classList.contains('is-playing')) { stopPlayback(); return; }
      playClip(btn.dataset.hearClip, {
        rate: 1.0,
        onStart: () => { btn.classList.add('is-playing'); btn.setAttribute('aria-pressed', 'true'); },
        onDone: () => { btn.classList.remove('is-playing'); btn.setAttribute('aria-pressed', 'false'); },
      });
    });
  }
}

function initCreditsDialog() {
  const dialog = document.getElementById('voice-credits-dialog');
  if (!dialog) return;
  const noticesEl = dialog.querySelector('[data-credits-notices]');
  const listEl = dialog.querySelector('[data-credits-list]');
  let populated = false;
  const populate = () => {
    if (populated) return;
    populated = true;
    const notices = studioVoiceData?.notices || {};
    if (noticesEl) {
      noticesEl.innerHTML = [notices.modification, notices.share_alike, notices.warranty]
        .filter(Boolean).map((l) => `<p class="credits-notice">${escapeHtml(l)}</p>`).join('');
    }
    if (listEl) {
      const ids = ['es-cafe', 'ja-kohi', 'ar-qahwa', 'es-pan', 'es-parque', 'es-planta', 'es-libro'];
      listEl.innerHTML = ids.map((id) => clips[id]).filter(Boolean).map((c) => {
        const lic = c.license_url
          ? `<a href="${escapeHtml(c.license_url)}" target="_blank" rel="noopener noreferrer">${escapeHtml(c.license || 'CC')}</a>`
          : escapeHtml(c.license || 'CC');
        const src = c.source_url ? ` / <a href="${escapeHtml(c.source_url)}" target="_blank" rel="noopener noreferrer">Source</a>` : '';
        return `<div class="credit-row"><span><strong>${escapeHtml(c.word)}</strong> (${escapeHtml(c.gloss)})</span><span>${escapeHtml(c.speaker)} — ${lic}${src}</span></div>`;
      }).join('');
    }
  };
  for (const btn of document.querySelectorAll('[data-open-credits]')) {
    btn.addEventListener('click', () => { populate(); dialog.showModal?.(); });
  }
  dialog.querySelector('[data-credits-close]')?.addEventListener('click', () => dialog.close());
  dialog.addEventListener('click', (e) => { if (e.target === dialog) dialog.close(); });
}

/* Language-agnostic rotating hero explainers (never locked to a single language) */
const HERO_STORAGE_KEY = 'vipi_hero_variant';
const HERO_VARIANTS = [
  { explainer: 'Your friends are now bilingual.', sub: 'Free, encrypted messaging. Each person picks a language to acquire, and Vipi translates words inside your chats.' },
  { explainer: 'Acquire a new language while you text friends.', sub: 'Free, encrypted messaging. Each person picks a language to acquire, and Vipi translates words inside your chats.' },
  { explainer: 'Acquire a language in your daily chats.', sub: 'Free, encrypted messaging for friends and family. Everyone types normally, and each phone translates into the language you pick.' },
  { explainer: 'Text normally. Acquire any of 55 languages.', sub: 'Vipi is a free, encrypted messenger. You and your friends each pick a language, and every message shows words from it.' },
];

function initHeroVariant() {
  const explainerEl = document.getElementById('hero-explainer');
  const subEl = document.getElementById('hero-sub');
  const override = new URLSearchParams(location.search).get('hero');
  let idx = 0;
  if (override !== null && /^[0-3]$/.test(override)) {
    idx = Number(override);
  } else {
    try {
      const raw = localStorage.getItem(HERO_STORAGE_KEY);
      if (raw === null) { localStorage.setItem(HERO_STORAGE_KEY, '0'); idx = 0; }
      else { idx = ((parseInt(raw, 10) || 0) + 1) % HERO_VARIANTS.length; localStorage.setItem(HERO_STORAGE_KEY, String(idx)); }
    } catch { idx = 0; }
  }
  const v = HERO_VARIANTS[idx];
  if (explainerEl) explainerEl.textContent = v.explainer;
  if (subEl) subEl.textContent = v.sub;
}

initHeroVariant();
initVoiceRows();
initTapToHear();
initCreditsDialog();
initScrollytelling();
initDownloadFab();
