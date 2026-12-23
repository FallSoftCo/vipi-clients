import { studioVoiceData } from './demo-conversation.js?v=7cb23c1c3fbf';
import { initFilm, initDownloadFab } from './film-engine.js?v=5eb3328c21bd';

const clips = studioVoiceData?.clips || {};
let activeAudio = null;
let activeRaf = 0;
let activeReset = null;

function stopPlayback() {
  if (activeRaf) { cancelAnimationFrame(activeRaf); activeRaf = 0; }
  if (activeAudio) {
    const a = activeAudio; activeAudio = null;
    a.onended = null; a.onerror = null;
    try { a.pause(); } catch { /* ignore */ }
  }
  if (activeReset) { const fn = activeReset; activeReset = null; fn(); }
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
    audio.preload = 'none'; audio.src = src; audio.playbackRate = rate;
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

const esc = (s) => String(s).replaceAll('&', '&amp;').replaceAll('<', '&lt;').replaceAll('>', '&gt;').replaceAll('"', '&quot;');

function initAudioControls() {
  let slowMode = false;
  const slowBtn = document.getElementById('f-pip-slow');
  slowBtn?.addEventListener('click', () => {
    slowMode = !slowMode;
    slowBtn.setAttribute('aria-pressed', String(slowMode));
  });
  document.addEventListener('click', (e) => {
    const btn = e.target.closest?.('[data-hear-clip]');
    if (!btn) return;
    if (btn.classList.contains('is-playing')) { stopPlayback(); return; }
    const bars = btn.id === 'f-pip-play' ? [...document.querySelectorAll('#f-pip-wf rect')] : [];
    playClip(btn.dataset.hearClip, {
      rate: btn.id === 'f-pip-play' && slowMode ? 0.7 : 1.0,
      onStart: () => { btn.classList.add('is-playing'); btn.setAttribute('aria-pressed', 'true'); },
      onProgress: (pct) => {
        const lit = Math.max(1, Math.round(pct * bars.length));
        bars.forEach((b, i) => b.classList.toggle('is-lit', i < lit));
      },
      onDone: () => {
        btn.classList.remove('is-playing'); btn.setAttribute('aria-pressed', 'false');
        bars.forEach((b) => b.classList.remove('is-lit'));
      },
    });
  });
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
    if (noticesEl) noticesEl.innerHTML = [notices.modification, notices.share_alike, notices.warranty].filter(Boolean).map((l) => `<p class="credits-notice">${esc(l)}</p>`).join('');
    if (listEl) {
      const ids = ['ja-kohi', 'es-cafe', 'fr-cafe', 'ar-qahwa', 'es-pan', 'es-planta', 'es-libro'];
      listEl.innerHTML = ids.map((id) => clips[id]).filter(Boolean).map((c) => {
        const lic = c.license_url ? `<a href="${esc(c.license_url)}" target="_blank" rel="noopener noreferrer">${esc(c.license || 'CC')}</a>` : esc(c.license || 'CC');
        const src = c.source_url ? ` / <a href="${esc(c.source_url)}" target="_blank" rel="noopener noreferrer">Source</a>` : '';
        return `<div class="credit-row"><span><strong>${esc(c.word)}</strong> (${esc(c.gloss)})</span><span>${esc(c.speaker)} — ${lic}${src}</span></div>`;
      }).join('');
    }
  };
  document.querySelectorAll('[data-open-credits]').forEach((b) => b.addEventListener('click', () => { populate(); dialog.showModal?.(); }));
  dialog.querySelector('[data-credits-close]')?.addEventListener('click', () => dialog.close());
  dialog.addEventListener('click', (e) => { if (e.target === dialog) dialog.close(); });
}

const HERO_VARIANTS = [
  'Your friends are now bilingual.',
  'A messaging app that helps you acquire a language.',
  'Message your friends. Acquire any of 55 learnable languages.',
  'Learn a language by messaging your friends.',
];
function initHeroVariant() {
  const el = document.getElementById('hero-explainer');
  if (!el) return;
  const ov = new URLSearchParams(location.search).get('hero');
  let idx = 0;
  if (ov !== null && /^[0-3]$/.test(ov)) idx = Number(ov);
  else {
    try {
      const raw = localStorage.getItem('vipi_hero_variant');
      idx = raw === null ? 0 : ((parseInt(raw, 10) || 0) + 1) % HERO_VARIANTS.length;
      localStorage.setItem('vipi_hero_variant', String(idx));
    } catch { idx = 0; }
  }
  el.textContent = HERO_VARIANTS[idx];
}

initHeroVariant();
initAudioControls();
initCreditsDialog();
initFilm(clips, stopPlayback);
initDownloadFab();
