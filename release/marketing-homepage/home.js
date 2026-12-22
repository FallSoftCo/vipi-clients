import { studioVoiceData } from './demo-conversation.js?v=7cb23c1c3fbf';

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
    audio.onerror = () => {
      if (!useMp3 && clip.mp3 && src !== clip.mp3) trySource(true);
      else finish();
    };
    const p = audio.play();
    activeRaf = requestAnimationFrame(tick);
    p?.catch?.((err) => {
      if (err?.name === 'AbortError' || activeAudio !== audio) return;
      if (!useMp3 && clip.mp3 && src !== clip.mp3) trySource(true);
      else finish();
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
      bars.forEach((bar, i) => bar.classList.toggle('is-lit', i < lit));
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

const HERO_STORAGE_KEY = 'vipi_hero_variant';
const HERO_VARIANTS = [
  { explainer: () => 'Your friends are now bilingual.', sub: 'Free, encrypted messaging. Each person picks a language to acquire, and Vipi translates words inside your chats.' },
  { explainer: (l) => `Acquire ${l} while you text friends.`, sub: 'Free, encrypted messaging. Each person picks a language to acquire, and Vipi translates words inside your chats.' },
  { explainer: () => 'Acquire a language in your daily chats.', sub: 'Free, encrypted messaging for friends and family. Everyone types normally, and each phone translates into the language you pick.' },
  { explainer: (l) => `Text in English. Acquire ${l} on your phone.`, sub: 'Vipi is a free, encrypted messenger. You and your friends each pick a language, and every message shows words from it.' },
];

const JOURNEY_LANGS = {
  es: { name: 'Spanish', dir: 'ltr', coffee: 'café', bread: 'pan', momLang: 'French' },
  ja: { name: 'Japanese', dir: 'ltr', coffee: 'コーヒー', bread: 'パン', momLang: 'French' },
  fr: { name: 'French', dir: 'ltr', coffee: 'café', bread: 'pain', momLang: 'Italian' },
  ar: { name: 'Arabic', dir: 'rtl', coffee: 'قهوة', bread: 'خبز', momLang: 'French' },
};

function resolveHeroVariant() {
  const override = new URLSearchParams(location.search).get('hero');
  if (override !== null && /^[0-3]$/.test(override)) return Number(override);
  try {
    const raw = localStorage.getItem(HERO_STORAGE_KEY);
    if (raw === null) { localStorage.setItem(HERO_STORAGE_KEY, '0'); return 0; }
    const next = ((parseInt(raw, 10) || 0) + 1) % HERO_VARIANTS.length;
    localStorage.setItem(HERO_STORAGE_KEY, String(next));
    return next;
  } catch { return 0; }
}

function initHeroAndJourney() {
  const explainerEl = document.getElementById('hero-explainer');
  const subEl = document.getElementById('hero-sub');
  const band = document.getElementById('journey');
  const stepLabel = document.getElementById('journey-step-label');
  const stepSub = document.getElementById('journey-step-sub');
  const momLang = document.getElementById('j-mom-lang');
  const momStatus = document.getElementById('j-mom-status');
  const youLang = document.getElementById('j-you-lang');
  const youBubble = document.getElementById('j-you-bubble');
  const youStatus = document.getElementById('j-you-status');
  const flyer = document.getElementById('j-flyer');
  const world = document.getElementById('j-world');
  const momPhone = document.getElementById('j-mom-phone');
  const youPhone = document.getElementById('j-you-phone');
  const arcPath = document.getElementById('j-arc-path');
  const beatEls = [...document.querySelectorAll('.journey-beats span')];
  const tabs = [...document.querySelectorAll('.hero-lang-tab[data-hero-lang]')];

  const variantIdx = resolveHeroVariant();
  const qJourney = new URLSearchParams(location.search).get('journey');
  const lockedP = qJourney !== null && !Number.isNaN(Number(qJourney)) ? Math.max(0, Math.min(1, Number(qJourney))) : null;
  const reduced = window.matchMedia?.('(prefers-reduced-motion: reduce)').matches;
  const isMobile = () => window.innerWidth <= 720;

  let activeLang = 'es';
  let progress = lockedP !== null ? lockedP : (reduced ? 1 : 0.08);
  let lastBeat = -1;

  const translatedHtml = (code, cfg) =>
    `Grabbing <mark lang="${code}" dir="${cfg.dir}">${escapeHtml(cfg.coffee)}</mark> and <mark lang="${code}" dir="${cfg.dir}">${escapeHtml(cfg.bread)}</mark> on my way.`;

  const applyCopy = () => {
    const cfg = JOURNEY_LANGS[activeLang] || JOURNEY_LANGS.es;
    const v = HERO_VARIANTS[variantIdx];
    if (explainerEl) explainerEl.textContent = v.explainer(cfg.name);
    if (subEl) subEl.textContent = v.sub;
    if (momLang) momLang.textContent = cfg.momLang;
    if (youLang) youLang.textContent = `${cfg.name} · Shallow`;
    for (const tab of tabs) {
      const on = tab.dataset.heroLang === activeLang;
      tab.classList.toggle('is-active', on);
      tab.setAttribute('aria-pressed', String(on));
    }
    lastBeat = -1;
    renderFrame(progress);
  };

  function renderFrame(p) {
    const cfg = JOURNEY_LANGS[activeLang] || JOURNEY_LANGS.es;
    const mobile = isMobile();
    const beat = p < 0.25 ? 0 : p < 0.56 ? 1 : p < 0.78 ? 2 : 3;

    if (beat !== lastBeat) {
      lastBeat = beat;
      beatEls.forEach((el, i) => el.classList.toggle('is-on', i === beat));
      const copy = [
        ['1. Typed normally', `Mom picks ${cfg.momLang} on her phone.`],
        ['2. Encrypted in transit', 'Unreadable on every server.'],
        ['3. Arrives on your phone', 'Decrypted locally.'],
        [`4. Translated into ${cfg.name}`, 'Words swap right on your screen.'],
      ][beat];
      if (stepLabel) stepLabel.textContent = copy[0];
      if (stepSub) stepSub.textContent = copy[1];
    }

    if (mobile || reduced) {
      if (stepLabel) stepLabel.textContent = 'How a message travels.';
      if (stepSub) stepSub.textContent = `Typed in English. Encrypted in transit. Translated into ${cfg.name}.`;
      if (momStatus) momStatus.textContent = 'Sent in English';
      if (youBubble) youBubble.innerHTML = translatedHtml(activeLang, cfg);
      if (youStatus) youStatus.textContent = `Translated into ${cfg.name}`;
      return;
    }

    if (momStatus) momStatus.textContent = p < 0.16 ? 'Composing...' : p < 0.56 ? 'Sent · Encrypted' : 'Sent';
    if (youBubble) {
      if (p < 0.56) {
        youBubble.style.opacity = '0.35';
        youBubble.textContent = 'Waiting for message...';
      } else if (p < 0.78) {
        youBubble.style.opacity = '1';
        youBubble.textContent = 'Grabbing coffee and bread on my way.';
      } else {
        youBubble.style.opacity = '1';
        youBubble.innerHTML = translatedHtml(activeLang, cfg);
      }
    }
    if (youStatus) {
      youStatus.textContent = p < 0.56 ? '' : p < 0.78 ? 'Decrypted on device' : `${cfg.name} · Shallow`;
    }

    // Parallax transforms (translate3d only, zero layout thrash)
    if (world) {
      const wy = (p - 0.5) * -18;
      const ws = 1 + p * 0.04;
      world.style.transform = `translate3d(-50%, ${wy.toFixed(1)}px, 0) scale(${ws.toFixed(3)})`;
    }
    if (momPhone) momPhone.style.transform = `translate3d(0, ${(p * -14).toFixed(1)}px, 0)`;
    if (youPhone) youPhone.style.transform = `translate3d(0, ${((1 - p) * 14).toFixed(1)}px, 0)`;

    // Flying bubble along parabolic arc from North America (Mom) to Europe (You)
    if (flyer && band) {
      if (p >= 0.18 && p <= 0.62) {
        const t = (p - 0.18) / 0.44;
        const canvas = flyer.parentElement;
        const cw = canvas?.clientWidth || 1000;
        const ch = canvas?.clientHeight || 460;
        const x0 = cw * 0.21;
        const x1 = cw * 0.79;
        const y0 = ch * 0.47;
        const cx = cw * 0.5;
        const cy = ch * 0.04;
        const x = (1 - t) * (1 - t) * x0 + 2 * (1 - t) * t * cx + t * t * x1;
        const y = (1 - t) * (1 - t) * y0 + 2 * (1 - t) * t * cy + t * t * y0;
        const isCipher = t > 0.2 && t < 0.85;
        flyer.classList.toggle('is-cipher', isCipher);
        flyer.textContent = isCipher ? '9f3a c10e 7b28' : '“Grabbing coffee…”';
        flyer.style.opacity = String(Math.min(1, t * 5, (1 - t) * 5));
        flyer.style.transform = `translate3d(${x.toFixed(1)}px, ${y.toFixed(1)}px, 0) translate(-50%, -50%)`;
        if (arcPath) arcPath.style.strokeDashoffset = String(Math.round((1 - t) * 280));
      } else {
        flyer.style.opacity = '0';
        if (arcPath) arcPath.style.strokeDashoffset = p > 0.62 ? '0' : '280';
      }
    }
  }

  for (const tab of tabs) {
    tab.addEventListener('click', () => {
      activeLang = tab.dataset.heroLang || 'es';
      applyCopy();
    });
  }

  applyCopy();

  if (lockedP === null && !reduced && band) {
    let raf = 0;
    const onScroll = () => {
      if (raf) return;
      raf = requestAnimationFrame(() => {
        raf = 0;
        const rect = band.getBoundingClientRect();
        const span = Math.max(1, band.offsetHeight - Math.min(window.innerHeight * 0.86, 600));
        progress = Math.max(0, Math.min(1, -rect.top / span));
        renderFrame(progress);
      });
    };
    window.addEventListener('scroll', onScroll, { passive: true });
    window.addEventListener('resize', () => renderFrame(progress), { passive: true });
    onScroll();
  }
}

initVoiceRows();
initTapToHear();
initCreditsDialog();
initHeroAndJourney();
