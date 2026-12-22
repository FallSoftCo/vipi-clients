import {
  buildPairConversation,
  langBySlug,
  studioVoiceData,
} from './demo-conversation.js?v=7cb23c1c3fbf';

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

    // Verify per-word speaker attribution matches canonical clip metadata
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

function renderHeroTurn(pair, idx, mode) {
  const turn = pair.thread[idx];
  if (!turn) return '';
  if (mode === 'deep') {
    const dir = pair.rtl ? 'rtl' : 'ltr';
    return `<span lang="${escapeHtml(pair.code)}" dir="${dir}">${escapeHtml(turn.deep)}</span>`;
  }
  const [pre, word, post] = turn.shallow || ['', '', ''];
  if (!word) return escapeHtml(turn.original || pre);
  const dir = pair.rtl ? 'rtl' : 'ltr';
  return `${escapeHtml(pre)}<mark lang="${escapeHtml(pair.code)}" dir="${dir}">${escapeHtml(word)}</mark>${escapeHtml(post)}`;
}

function initHeroChat() {
  const history = document.getElementById('hero-chat-history');
  const modeTag = document.getElementById('hero-mode-tag');
  const fromSel = document.getElementById('source-language-select');
  const toSel = document.getElementById('header-language-select');
  if (!history || !modeTag) return;

  let fromCode = 'en';
  let toCode = 'es';
  let mode = 'shallow';
  const indices = [0, 1, 2];

  const render = () => {
    const pair = buildPairConversation(fromCode, toCode);
    modeTag.textContent = mode === 'deep' ? 'Deep' : 'Shallow';
    const bubbles = [...history.querySelectorAll('.message-text')];
    bubbles.forEach((el, i) => {
      el.innerHTML = renderHeroTurn(pair, indices[i], mode);
    });
  };

  const syncFromSelects = () => {
    const fromMeta = langBySlug(fromSel?.value || 'english');
    const toMeta = langBySlug(toSel?.value || 'spanish');
    fromCode = fromMeta?.c || 'en';
    toCode = toMeta?.c || 'es';
    if (fromCode === toCode) {
      fromCode = toCode === 'es' ? 'en' : 'es';
    }
    render();
  };

  fromSel?.addEventListener('change', syncFromSelects);
  toSel?.addEventListener('change', syncFromSelects);

  const reduced = window.matchMedia?.('(prefers-reduced-motion: reduce)').matches;
  if (!reduced) {
    setInterval(() => {
      mode = mode === 'shallow' ? 'deep' : 'shallow';
      render();
    }, 5200);
  }
}

initVoiceCards();
initTapToHear();
initCreditsDialog();
initHeroChat();
