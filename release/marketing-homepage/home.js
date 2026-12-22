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

/* Language-agnostic hero variants (never lock the title to a single language) */
const HERO_STORAGE_KEY = 'vipi_hero_variant';
const HERO_VARIANTS = [
  { explainer: 'Your friends are now bilingual.', sub: 'Free, encrypted messaging. Each person picks a language to acquire, and Vipi translates words inside your chats.' },
  { explainer: 'Acquire a new language while you text friends.', sub: 'Free, encrypted messaging. Each person picks a language to acquire, and Vipi translates words inside your chats.' },
  { explainer: 'Acquire a language in your daily chats.', sub: 'Free, encrypted messaging for friends and family. Everyone types normally, and each phone translates into the language you pick.' },
  { explainer: 'Text normally. Acquire any of 55 languages.', sub: 'Vipi is a free, encrypted messenger. You and your friends each pick a language, and every message shows words from it.' },
];

const MSG_FULL = 'Grabbing coffee and bread on my way.';
const CIPHER_STR = '9f3a c10e 7b28 4d9c';
const SCRAMBLE_ALPHABET = '0123456789abcdef#%';

const JOURNEY_LANGS = {
  ja: { name: 'Japanese', dir: 'ltr', coffee: 'コーヒー', coffeeRt: 'kōhī', bread: 'パン', breadRt: 'pan', momLang: 'French' },
  es: { name: 'Spanish', dir: 'ltr', coffee: 'café', coffeeRt: 'ca·fé', bread: 'pan', breadRt: 'pan', momLang: 'French' },
  fr: { name: 'French', dir: 'ltr', coffee: 'café', coffeeRt: 'ka·fe', bread: 'pain', breadRt: 'pɛ̃', momLang: 'Italian' },
  ar: { name: 'Arabic', dir: 'rtl', coffee: 'قهوة', coffeeRt: 'qahwa', bread: 'خبز', breadRt: 'khubz', momLang: 'French' },
};

const clamp01 = (v) => (v < 0 ? 0 : v > 1 ? 1 : v);
const seg = (p, a, b) => clamp01((p - a) / Math.max(0.0001, b - a));
const easeIO = (t) => (t < 0.5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2);
const lerp = (a, b, t) => a + (b - a) * t;

function scrambleMix(fromText, toText, t) {
  const k = clamp01(t);
  const len = Math.round(lerp(fromText.length, toText.length, k));
  let out = '';
  for (let i = 0; i < len; i += 1) {
    const threshold = (i + 0.5) / Math.max(1, len);
    if (k >= threshold + 0.16) out += toText[i] || '';
    else if (k <= threshold - 0.18) out += fromText[i] || '';
    else if ((toText[i] || fromText[i]) === ' ') out += ' ';
    else out += SCRAMBLE_ALPHABET[(i * 7 + Math.floor(k * 29)) % SCRAMBLE_ALPHABET.length];
  }
  return out;
}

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
  const sticky = band?.querySelector('.journey-sticky');
  const stage = document.getElementById('journey-stage');
  const camera = document.getElementById('stage-camera');
  const sky = document.getElementById('sky-layer');
  const cloudsFar = document.getElementById('clouds-far');
  const cloudsNear = document.getElementById('clouds-near');
  const world = document.getElementById('world-turntable');
  const actorMom = document.getElementById('actor-mom');
  const actorYou = document.getElementById('actor-you');
  const momLang = document.getElementById('j-mom-lang');
  const momTyped = document.getElementById('j-mom-typed');
  const caret = document.getElementById('j-caret');
  const sendBtn = document.getElementById('j-send-btn');
  const momStatus = document.getElementById('j-mom-status');
  const youLang = document.getElementById('j-you-lang');
  const youBubble = document.getElementById('j-you-bubble');
  const youStatus = document.getElementById('j-you-status');
  const flyer = document.getElementById('j-flyer');
  const flyerText = document.getElementById('j-flyer-text');
  const shackle = document.getElementById('j-lock-shackle');
  const transitLabel = document.getElementById('j-transit-label');
  const arcSvg = document.getElementById('journey-arc-svg');
  const arcGuide = document.getElementById('j-arc-guide');
  const arcPath = document.getElementById('j-arc-path');
  const stepLabel = document.getElementById('journey-step-label');
  const stepSub = document.getElementById('journey-step-sub');
  const progressFill = document.getElementById('j-progress-fill');
  const scrollCue = document.getElementById('scroll-cue');
  const beatEls = [...document.querySelectorAll('.journey-beats span')];
  const tabs = [...document.querySelectorAll('.hero-lang-tab[data-hero-lang]')];

  const variantIdx = resolveHeroVariant();
  const qJourney = new URLSearchParams(location.search).get('journey');
  const lockedP = qJourney !== null && !Number.isNaN(Number(qJourney)) ? clamp01(Number(qJourney)) : null;
  const reduced = window.matchMedia?.('(prefers-reduced-motion: reduce)').matches;
  const isMobile = () => window.innerWidth <= 768;

  let activeLang = 'ja';
  let progress = lockedP !== null ? lockedP : (reduced ? 1 : 0);
  let lastBeat = -1;
  let lastYouMode = '';

  const wordSlotHtml = (code, cfg, wordKey, rtKey, enWord, flipped) => {
    const rt = flipped ? `<span class="j-rt" aria-hidden="true">${escapeHtml(cfg[rtKey])}</span>` : '';
    const body = flipped ? `<mark lang="${code}" dir="${cfg.dir}">${escapeHtml(cfg[wordKey])}</mark>` : escapeHtml(enWord);
    return `<span class="j-ruby-word" data-w="${wordKey}">${rt}${body}</span>`;
  };

  const applyCopy = () => {
    const cfg = JOURNEY_LANGS[activeLang] || JOURNEY_LANGS.ja;
    const v = HERO_VARIANTS[variantIdx];
    if (explainerEl) explainerEl.textContent = v.explainer;
    if (subEl) subEl.textContent = v.sub;
    if (momLang) momLang.textContent = cfg.momLang;
    if (youLang) youLang.textContent = `${cfg.name} · Shallow`;
    for (const tab of tabs) {
      const on = tab.dataset.heroLang === activeLang;
      tab.classList.toggle('is-active', on);
      tab.setAttribute('aria-pressed', String(on));
    }
    lastBeat = -1;
    lastYouMode = '';
    renderFrame(progress);
  };

  const setArcEndpoints = () => {
    const cw = stage?.clientWidth || 1000, ch = stage?.clientHeight || 560, mobile = isMobile();
    if (!arcSvg || !arcGuide || !arcPath || !stage) return { x0: 280, y0: 280, cx: 500, cy: 60, x1: 720, y1: 280, cw, ch };
    arcSvg.setAttribute('viewBox', `0 0 ${cw} ${ch}`);
    const momP = document.getElementById('j-mom-phone'), youP = document.getElementById('j-you-phone');
    let x0 = mobile ? cw * 0.56 : cw * 0.30, y0 = mobile ? ch * 0.22 : ch * 0.60;
    let x1 = mobile ? cw * 0.44 : cw * 0.70, y1 = mobile ? ch * 0.77 : ch * 0.60;
    if (!mobile && actorMom && momP && actorYou && youP) {
      x0 = actorMom.offsetLeft + momP.offsetLeft + momP.offsetWidth * 0.52; y0 = actorMom.offsetTop + momP.offsetTop + 6;
      x1 = actorYou.offsetLeft + youP.offsetLeft + youP.offsetWidth * 0.48; y1 = actorYou.offsetTop + youP.offsetTop + 6;
    }
    const cx = mobile ? cw * 0.88 : (x0 + x1) * 0.5, cy = mobile ? ch * 0.49 : Math.max(24, Math.min(y0, y1) - ch * 0.44);
    const d = `M ${x0.toFixed(1)} ${y0.toFixed(1)} Q ${cx.toFixed(1)} ${cy.toFixed(1)} ${x1.toFixed(1)} ${y1.toFixed(1)}`;
    arcGuide.setAttribute('d', d); arcPath.setAttribute('d', d);
    return { x0, y0, cx, cy, x1, y1, cw, ch };
  };

  function renderFrame(p) {
    const cfg = JOURNEY_LANGS[activeLang] || JOURNEY_LANGS.ja;
    const mobile = isMobile();
    const beat = p < 0.22 ? 0 : p < 0.38 ? 1 : p < 0.66 ? 2 : p < 0.82 ? 3 : 4;

    if (beat !== lastBeat) {
      lastBeat = beat;
      beatEls.forEach((el, i) => el.classList.toggle('is-on', i === beat));
      const copy = p < 0.025 && !reduced
        ? ['Scroll to follow a message.', 'One message, from Maya’s phone across the world to yours.']
        : [
            ['1. Written in her language', `Maya picks ${cfg.momLang} on her phone.`],
            ['2. Locked before leaving', 'Sealed end-to-end on her device.'],
            ['3. Unreadable across the world', 'Servers only see scrambled ciphertext.'],
            ['4. Unlocked on your phone', 'Decrypted privately on your device.'],
            [`5. Translated into ${cfg.name}`, 'Key words swap right inside your chat.'],
          ][beat];
      if (stepLabel) stepLabel.textContent = copy[0];
      if (stepSub) stepSub.textContent = copy[1];
    }

    if (progressFill) progressFill.style.transform = `scaleX(${p.toFixed(3)})`;
    if (scrollCue) scrollCue.style.opacity = String(clamp01(1 - p / 0.05));

    // Reduced-motion static finished frame
    if (reduced) {
      if (momTyped) momTyped.textContent = MSG_FULL;
      if (momStatus) momStatus.textContent = 'Sent · Encrypted';
      if (youBubble) youBubble.innerHTML = `Grabbing ${wordSlotHtml(activeLang, cfg, 'coffee', 'coffeeRt', 'coffee', true)} and ${wordSlotHtml(activeLang, cfg, 'bread', 'breadRt', 'bread', true)} on my way.`;
      if (youStatus) youStatus.textContent = `Translated into ${cfg.name}`;
      return;
    }

    // 1. Typing & Send button press (0.00 -> 0.22)
    const typeP = seg(p, 0.02, 0.19);
    const charCount = Math.round(typeP * MSG_FULL.length);
    if (momTyped) momTyped.textContent = p >= 0.22 ? MSG_FULL : MSG_FULL.slice(0, charCount);
    if (caret) caret.style.opacity = p > 0.005 && p < 0.21 ? '1' : '0';
    if (sendBtn) {
      const ready = p >= 0.18;
      sendBtn.classList.toggle('is-ready', ready);
      const press = p >= 0.19 && p <= 0.235 ? 1 - 0.18 * Math.sin(seg(p, 0.19, 0.235) * Math.PI) : 1;
      sendBtn.style.transform = `scale(${press.toFixed(3)})`;
    }
    if (momStatus) momStatus.textContent = p < 0.19 ? 'Typing in English' : p < 0.66 ? 'Sent · Encrypted' : 'Sent';

    // 2. Parallax depth layers (world turntable, far sky, slow clouds, fast foreground clouds)
    const worldRot = lerp(mobile ? 8 : 7.5, mobile ? -8 : -7.5, p);
    const worldScale = 1.06 + Math.sin(p * Math.PI) * 0.12;
    if (world) {
      const wy = Math.sin(p * Math.PI) * (mobile ? -18 : -22);
      world.style.transform = `translate3d(-50%, ${wy.toFixed(1)}px, 0) rotate(${worldRot.toFixed(2)}deg) scale(${worldScale.toFixed(3)})`;
    }
    if (sky) sky.style.transform = `translate3d(${lerp(24, -24, p).toFixed(1)}px, ${lerp(0, -14, p).toFixed(1)}px, 0)`;
    if (cloudsFar) cloudsFar.style.transform = `translate3d(${lerp(36, mobile ? -68 : -118, p).toFixed(1)}px, 0, 0)`;
    if (cloudsNear) cloudsNear.style.transform = `translate3d(${lerp(75, mobile ? -160 : -285, p).toFixed(1)}px, 0, 0)`;

    // 3. Camera rig pan & zoom across actors
    if (camera) {
      if (mobile) {
        const momFade = 1 - seg(p, 0.34, 0.62) * 0.42;
        const youFade = 0.48 + seg(p, 0.56, 0.74) * 0.52;
        const momShift = lerp(18, -14, seg(p, 0, 0.35));
        const youShift = lerp(26, -10, seg(p, 0.58, 0.92));
        camera.style.transform = 'translate3d(0, 0, 0) scale(1)';
        if (actorMom) { actorMom.style.transform = `translate3d(-50%, ${momShift.toFixed(1)}px, 0)`; actorMom.style.opacity = momFade.toFixed(3); }
        if (actorYou) { actorYou.style.transform = `translate3d(-50%, ${youShift.toFixed(1)}px, 0)`; actorYou.style.opacity = youFade.toFixed(3); }
      } else {
        const zIn = easeIO(seg(p, 0.03, 0.16));
        const zOut = easeIO(seg(p, 0.22, 0.36));
        const zYou = easeIO(seg(p, 0.60, 0.76));
        const zHold = easeIO(seg(p, 0.86, 1.0));
        const camScale = 1 + 0.08 * zIn - 0.11 * zOut + 0.10 * zYou - 0.05 * zHold;
        const camX = lerp(0, 4.2, zIn) + lerp(0, -4.2, zOut) + lerp(0, -3.8, zYou) + lerp(0, 1.2, zHold);
        const camY = lerp(0, 1.2, zIn) - lerp(0, 1.2, zOut) + lerp(0, 1.0, zYou);
        camera.style.transform = `translate3d(${camX.toFixed(2)}%, ${camY.toFixed(2)}%, 0) scale(${camScale.toFixed(3)})`;
        const momOp = 1 - seg(p, 0.30, 0.52) * 0.40 + seg(p, 0.90, 1.0) * 0.32;
        const youOp = 0.78 + seg(p, 0.56, 0.72) * 0.22 - (zIn * (1 - zOut)) * 0.28;
        if (actorMom) { actorMom.style.transform = `translate3d(0, ${(p * -10).toFixed(1)}px, 0)`; actorMom.style.opacity = clamp01(momOp).toFixed(3); }
        if (actorYou) { actorYou.style.transform = `translate3d(0, ${((1 - p) * 14).toFixed(1)}px, 0)`; actorYou.style.opacity = clamp01(youOp).toFixed(3); }
      }
    }

    // 4. Route line draw + flying packet (0.22 -> 0.68)
    const { x0, y0, cx, cy, x1, y1 } = setArcEndpoints();
    const flyP = seg(p, 0.22, 0.68);
    if (arcPath) {
      const len = arcPath.getTotalLength?.() || 600;
      arcPath.style.strokeDasharray = `${Math.round(len)}`;
      arcPath.style.strokeDashoffset = `${Math.round(len * (1 - flyP))}`;
    }

    if (flyer && flyerText) {
      if (p >= 0.21 && p <= 0.71) {
        const t = easeIO(flyP);
        const x = (1 - t) * (1 - t) * x0 + 2 * (1 - t) * t * cx + t * t * x1;
        const y = (1 - t) * (1 - t) * y0 + 2 * (1 - t) * t * cy + t * t * y1;
        const encP = seg(p, 0.23, 0.36);
        const decP = seg(p, 0.60, 0.69);
        const isCipher = p >= 0.27 && p <= 0.66;
        const txt = p < 0.38
          ? scrambleMix('Grabbing coffee…', CIPHER_STR, encP)
          : p < 0.60
            ? CIPHER_STR
            : scrambleMix(CIPHER_STR, 'Grabbing coffee…', decP);
        const lockedAmt = p < 0.36 ? encP : p < 0.60 ? 1 : 1 - decP;
        const op = Math.min(seg(p, 0.21, 0.24), 1 - seg(p, 0.68, 0.71));
        const sc = 0.9 + Math.sin(t * Math.PI) * 0.14;
        const tilt = mobile ? 0 : Math.cos(t * Math.PI) * -9;
        flyer.classList.toggle('is-cipher', isCipher);
        flyerText.textContent = txt;
        flyer.style.opacity = op.toFixed(3);
        flyer.style.transform = `translate3d(${x.toFixed(1)}px, ${y.toFixed(1)}px, 0) translate(-50%, -50%) scale(${sc.toFixed(3)}) rotate(${tilt.toFixed(1)}deg)`;
        if (shackle) shackle.style.transform = `translateY(${lerp(-3.2, 0, lockedAmt).toFixed(2)}px) rotate(${lerp(-22, 0, lockedAmt).toFixed(1)}deg)`;
      } else {
        flyer.style.opacity = '0';
      }
    }

    if (transitLabel) {
      const top = Math.min(seg(p, 0.38, 0.44), 1 - seg(p, 0.59, 0.66));
      transitLabel.style.opacity = top.toFixed(3);
      transitLabel.style.transform = `translate3d(-50%, ${lerp(12, 0, top).toFixed(1)}px, 0)`;
    }

    // 5. Receiver phone decrypt & word-flip translation (0.68 -> 1.00)
    if (youBubble) {
      if (p < 0.67) {
        if (lastYouMode !== 'wait') {
          lastYouMode = 'wait';
          youBubble.style.opacity = '0.42';
          youBubble.textContent = 'Waiting for message';
        }
      } else if (p < 0.80) {
        lastYouMode = 'dec';
        youBubble.style.opacity = '1';
        youBubble.textContent = scrambleMix(CIPHER_STR, MSG_FULL, seg(p, 0.67, 0.78));
      } else {
        const flip1 = p >= 0.84;
        const flip2 = p >= 0.90;
        const mode = `tr-${activeLang}-${flip1 ? 1 : 0}-${flip2 ? 1 : 0}`;
        youBubble.style.opacity = '1';
        if (lastYouMode !== mode) {
          lastYouMode = mode;
          youBubble.innerHTML = `Grabbing ${wordSlotHtml(activeLang, cfg, 'coffee', 'coffeeRt', 'coffee', flip1)} and ${wordSlotHtml(activeLang, cfg, 'bread', 'breadRt', 'bread', flip2)} on my way.`;
        }
        const w1 = youBubble.querySelector('[data-w="coffee"]');
        const w2 = youBubble.querySelector('[data-w="bread"]');
        if (w1) {
          const s1 = seg(p, 0.81, 0.87);
          w1.style.transform = `scaleY(${Math.abs(Math.cos(s1 * Math.PI)).toFixed(3)})`;
        }
        if (w2) {
          const s2 = seg(p, 0.87, 0.93);
          w2.style.transform = `scaleY(${Math.abs(Math.cos(s2 * Math.PI)).toFixed(3)})`;
        }
      }
    }
    if (youStatus) {
      youStatus.textContent = p < 0.67 ? '' : p < 0.81 ? 'Decrypted on your device' : `Translated into ${cfg.name} · Shallow`;
    }
  }

  for (const tab of tabs) {
    tab.addEventListener('click', () => {
      activeLang = tab.dataset.heroLang || 'ja';
      applyCopy();
    });
  }

  applyCopy();

  if (lockedP === null && !reduced && band && sticky) {
    let raf = 0;
    const updateScroll = () => {
      raf = 0;
      const rect = band.getBoundingClientRect();
      const span = Math.max(1, band.offsetHeight - sticky.offsetHeight);
      progress = clamp01(-rect.top / span);
      renderFrame(progress);
    };
    const onScroll = () => { if (!raf) raf = requestAnimationFrame(updateScroll); };
    window.addEventListener('scroll', onScroll, { passive: true });
    window.addEventListener('resize', () => renderFrame(progress), { passive: true });
    updateScroll();
  }
}

initVoiceRows();
initTapToHear();
initCreditsDialog();
initHeroAndJourney();
