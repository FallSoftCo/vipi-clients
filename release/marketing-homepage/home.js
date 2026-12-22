import { studioVoiceData } from './demo-conversation.js?v=7cb23c1c3fbf';

const clips = studioVoiceData?.clips || {};
const slowByCard = new WeakMap();

let activeAudio = null;
let activeRaf = 0;
let activeReset = null;

function stopPlayback() {
  if (activeRaf) {
    cancelAnimationFrame(activeRaf);
    activeRaf = 0;
  }
  if (activeAudio) {
    const audio = activeAudio;
    activeAudio = null;
    audio.onended = null;
    audio.onerror = null;
    try {
      audio.pause();
    } catch {
      // Ignore pause errors on detached audio
    }
  }
  if (activeReset) {
    const fn = activeReset;
    activeReset = null;
    fn();
  }
}

function canPlayOgg() {
  if (typeof Audio !== 'function') return false;
  const probe = new Audio();
  return typeof probe.canPlayType === 'function' && probe.canPlayType('audio/ogg') !== '';
}

const preferOgg = canPlayOgg();

function playClip(clipId, { rate = 1.0, onProgress, onStart, onDone } = {}) {
  const clip = clips[clipId];
  if (!clip) return;
  stopPlayback();

  const trySource = (useMp3) => {
    const src = !useMp3 && preferOgg && clip.ogg ? clip.ogg : clip.mp3 || clip.ogg;
    if (!src) {
      onDone?.();
      return;
    }
    const audio = new Audio();
    audio.preload = 'none';
    audio.src = src;
    audio.playbackRate = rate;
    if ('preservesPitch' in audio) audio.preservesPitch = true;
    if ('webkitPreservesPitch' in audio) audio.webkitPreservesPitch = true;
    activeAudio = audio;
    activeReset = () => onDone?.();
    onStart?.();

    const finish = () => {
      if (activeAudio !== audio) return;
      stopPlayback();
    };

    const tick = () => {
      if (activeAudio !== audio) return;
      const dur =
        Number.isFinite(audio.duration) && audio.duration > 0
          ? audio.duration
          : (clip.duration_ms || 900) / 1000;
      onProgress?.(Math.max(0, Math.min(1, audio.currentTime / dur)));
      activeRaf = requestAnimationFrame(tick);
    };

    audio.onended = finish;
    audio.onerror = () => {
      if (!useMp3 && clip.mp3 && src !== clip.mp3) {
        trySource(true);
        return;
      }
      finish();
    };

    const playPromise = audio.play();
    activeRaf = requestAnimationFrame(tick);
    if (playPromise && typeof playPromise.catch === 'function') {
      playPromise.catch((err) => {
        if (err?.name === 'AbortError' || activeAudio !== audio) return;
        if (!useMp3 && clip.mp3 && src !== clip.mp3) {
          trySource(true);
          return;
        }
        finish();
      });
    }
  };

  trySource(false);
}

function initVoiceCards() {
  const cards = [...document.querySelectorAll('.voice-card[data-clip]')];
  for (const card of cards) {
    const clipId = card.dataset.clip;
    const clip = clips[clipId];
    const playBtn = card.querySelector('.voice-play');
    const slowBtn = card.querySelector('.slow-toggle');
    const bars = [...card.querySelectorAll('.wf-bar')];
    const playhead = card.querySelector('.wf-head');
    const speedCells = [...card.querySelectorAll('.speed-cell')];
    const creditEl = card.querySelector('.voice-credit');

    if (clip && creditEl && clip.speaker) {
      const langLabel = card.dataset.langLabel || clip.lang.toUpperCase();
      creditEl.textContent = `${langLabel} \u00b7 ${clip.speaker}`;
    }

    const setSpeedUi = (isSlow) => {
      slowByCard.set(card, isSlow);
      if (slowBtn) slowBtn.setAttribute('aria-pressed', String(isSlow));
      for (const cell of speedCells) {
        cell.classList.toggle('is-selected', (cell.dataset.speed === 'slow') === isSlow);
      }
    };

    const setProgress = (pct) => {
      const litCount = Math.max(1, Math.round(pct * bars.length));
      bars.forEach((bar, idx) => {
        bar.classList.toggle('is-lit', idx < litCount);
      });
      if (playhead) {
        const x = (pct * 238 + 1).toFixed(1);
        playhead.setAttribute('x1', x);
        playhead.setAttribute('x2', x);
      }
    };

    const resetVisual = () => {
      card.classList.remove('is-playing');
      playBtn?.setAttribute('aria-pressed', 'false');
      for (const bar of bars) bar.classList.remove('is-lit');
      if (playhead && playhead.dataset.restX) {
        playhead.setAttribute('x1', playhead.dataset.restX);
        playhead.setAttribute('x2', playhead.dataset.restX);
      }
    };

    slowBtn?.addEventListener('click', () => {
      setSpeedUi(!slowByCard.get(card));
    });

    playBtn?.addEventListener('click', () => {
      if (card.classList.contains('is-playing')) {
        stopPlayback();
        return;
      }
      const rate = slowByCard.get(card) ? 0.7 : 1.0;
      playClip(clipId, {
        rate,
        onStart: () => {
          card.classList.add('is-playing');
          playBtn.setAttribute('aria-pressed', 'true');
          setProgress(0.04);
        },
        onProgress: setProgress,
        onDone: resetVisual,
      });
    });
  }
}

function initTapToHear() {
  const buttons = [...document.querySelectorAll('[data-hear-clip]')];
  for (const btn of buttons) {
    btn.addEventListener('click', () => {
      const clipId = btn.dataset.hearClip;
      if (btn.classList.contains('is-playing')) {
        stopPlayback();
        return;
      }
      playClip(clipId, {
        rate: 1.0,
        onStart: () => {
          btn.classList.add('is-playing');
          btn.setAttribute('aria-pressed', 'true');
        },
        onDone: () => {
          btn.classList.remove('is-playing');
          btn.setAttribute('aria-pressed', 'false');
        },
      });
    });
  }
}

function escapeHtml(text) {
  return String(text)
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;')
    .replaceAll("'", '&#39;');
}

function initCreditsDialog() {
  const dialog = document.getElementById('voice-credits-dialog');
  if (!dialog) return;
  const openBtns = [...document.querySelectorAll('[data-open-credits]')];
  const closeBtn = dialog.querySelector('[data-credits-close]');
  const noticesEl = dialog.querySelector('[data-credits-notices]');
  const listEl = dialog.querySelector('[data-credits-list]');
  let populated = false;

  const populate = () => {
    if (populated) return;
    populated = true;
    const notices = studioVoiceData?.notices || {};
    if (noticesEl) {
      const parts = [notices.modification, notices.share_alike, notices.warranty].filter(Boolean);
      noticesEl.innerHTML = parts
        .map((line) => `<p class="credits-notice">${escapeHtml(line)}</p>`)
        .join('');
    }
    if (listEl) {
      const featured = ['es-cafe', 'ja-kohi', 'ar-qahwa', 'es-pan', 'es-parque', 'es-planta', 'es-libro'];
      const rows = featured
        .map((id) => clips[id])
        .filter(Boolean)
        .map((c) => {
          const lic = c.license_url
            ? `<a href="${escapeHtml(c.license_url)}" target="_blank" rel="noopener noreferrer">${escapeHtml(c.license || 'CC')}</a>`
            : escapeHtml(c.license || 'CC');
          const src = c.source_url
            ? `<a href="${escapeHtml(c.source_url)}" target="_blank" rel="noopener noreferrer">Source</a>`
            : '';
          return `<div class="credit-row"><span><strong>${escapeHtml(c.word)}</strong> (${escapeHtml(c.gloss)})</span><span>${escapeHtml(c.speaker)} — ${lic}${src ? ' / ' + src : ''}</span></div>`;
        });
      listEl.innerHTML = rows.join('');
    }
  };

  for (const btn of openBtns) {
    btn.addEventListener('click', () => {
      populate();
      if (typeof dialog.showModal === 'function') dialog.showModal();
    });
  }
  closeBtn?.addEventListener('click', () => dialog.close());
  dialog.addEventListener('click', (event) => {
    if (event.target === dialog) dialog.close();
  });
}

const HERO_STORAGE_KEY = 'vipi_hero_variant';
const HERO_VARIANTS = [
  {
    h1: () => 'Your friends are now bilingual.',
    sub: 'Free, encrypted messaging. Each person picks a language to acquire, and Vipi translates words inside your chats.',
  },
  {
    h1: (lang) => `Acquire ${lang} while you text friends.`,
    sub: 'Free, encrypted messaging. Each person picks a language to acquire, and Vipi translates words inside your chats.',
  },
  {
    h1: () => 'Acquire a language in your daily chats.',
    sub: 'Free, encrypted messaging for friends and family. Everyone types normally, and each phone translates into the language you pick.',
  },
  {
    h1: (lang) => `Text in English. Acquire ${lang} on your phone.`,
    sub: 'Vipi is a free, encrypted messenger. You and your friends each pick a language, and every message shows words from it.',
  },
];

const PHONE_LANGS = {
  es: {
    name: 'Spanish',
    dir: 'ltr',
    r1: ['Grabbing ', 'café', ' and ', 'pan', '.'],
    r2: ['See you at ', 'casa', '.'],
  },
  ja: {
    name: 'Japanese',
    dir: 'ltr',
    r1: ['Grabbing ', 'コーヒー', ' and ', 'パン', '.'],
    r2: ['See you at ', '家', '.'],
  },
  fr: {
    name: 'French',
    dir: 'ltr',
    r1: ['Grabbing ', 'café', ' and ', 'pain', '.'],
    r2: ['See you at ', 'maison', '.'],
  },
  ar: {
    name: 'Arabic',
    dir: 'rtl',
    r1: ['Grabbing ', 'قهوة', ' and ', 'خبز', '.'],
    r2: ['See you at ', 'البيت', '.'],
  },
  it: {
    name: 'Italian',
    dir: 'ltr',
    r1: ['Grabbing ', 'caffè', ' and ', 'pane', '.'],
    r2: ['See you at ', 'casa', '.'],
  },
};

function renderTwinBubble(code, cfg, parts) {
  const mk = (word) =>
    `<mark lang="${escapeHtml(code)}" dir="${cfg.dir}">${escapeHtml(word)}</mark>`;
  if (parts.length === 5) {
    return `${escapeHtml(parts[0])}${mk(parts[1])}${escapeHtml(parts[2])}${mk(parts[3])}${escapeHtml(parts[4])}`;
  }
  return `${escapeHtml(parts[0])}${mk(parts[1])}${escapeHtml(parts[2])}`;
}

function resolveHeroVariant() {
  const params = new URLSearchParams(location.search);
  const override = params.get('hero');
  if (override !== null && /^[0-3]$/.test(override)) {
    return Number(override);
  }
  try {
    const raw = localStorage.getItem(HERO_STORAGE_KEY);
    if (raw === null) {
      localStorage.setItem(HERO_STORAGE_KEY, '0');
      return 0;
    }
    const next = ((parseInt(raw, 10) || 0) + 1) % HERO_VARIANTS.length;
    localStorage.setItem(HERO_STORAGE_KEY, String(next));
    return next;
  } catch {
    return 0;
  }
}

function initHeroTwinPhones() {
  const h1El = document.getElementById('headline');
  const leadEl = document.getElementById('hero-lead');
  const momSub = document.getElementById('mom-learning');
  const momR1 = document.getElementById('mom-r1');
  const momR2 = document.getElementById('mom-r2');
  const youSub = document.getElementById('you-learning');
  const youR1 = document.getElementById('you-r1');
  const youR2 = document.getElementById('you-r2');
  const pills = [...document.querySelectorAll('.hero-lang-pill[data-hero-lang]')];
  if (!h1El || !leadEl || !youR1 || !youR2) return;

  const variantIdx = resolveHeroVariant();
  let activeLang = 'es';

  const apply = () => {
    const youCfg = PHONE_LANGS[activeLang] || PHONE_LANGS.es;
    // Flip Mom to Italian when user picks French so both phones visibly differ
    const momCode = activeLang === 'fr' ? 'it' : 'fr';
    const momCfg = PHONE_LANGS[momCode];

    const v = HERO_VARIANTS[variantIdx];
    h1El.textContent = v.h1(youCfg.name);
    leadEl.textContent = v.sub;

    if (momSub) momSub.textContent = `Learning ${momCfg.name}`;
    if (momR1) momR1.innerHTML = renderTwinBubble(momCode, momCfg, momCfg.r1);
    if (momR2) momR2.innerHTML = renderTwinBubble(momCode, momCfg, momCfg.r2);

    if (youSub) youSub.textContent = `Learning ${youCfg.name}`;
    youR1.innerHTML = renderTwinBubble(activeLang, youCfg, youCfg.r1);
    youR2.innerHTML = renderTwinBubble(activeLang, youCfg, youCfg.r2);

    for (const pill of pills) {
      const on = pill.dataset.heroLang === activeLang;
      pill.classList.toggle('is-active', on);
      pill.setAttribute('aria-pressed', String(on));
    }
  };

  for (const pill of pills) {
    pill.addEventListener('click', () => {
      activeLang = pill.dataset.heroLang || 'es';
      apply();
    });
  }

  apply();
}

initVoiceCards();
initTapToHear();
initCreditsDialog();
initHeroTwinPhones();
