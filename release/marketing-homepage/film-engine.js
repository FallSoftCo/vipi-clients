/* 13-beat Powers-of-Ten scrollytelling engine (logarithmic zoom + damped lerp + Natural Earth globe) */
import { VipiGlobe } from './globe-renderer.js?v=becf0f1756cd';

const clamp01 = (v) => (v < 0 ? 0 : v > 1 ? 1 : v);
const seg = (p, a, b) => clamp01((p - a) / Math.max(0.0001, b - a));
const easeIO = (t) => (t < 0.5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2);
const lerp = (a, b, t) => a + (b - a) * t;
const logZoom = (s0, s1, t) => s0 * Math.pow(s1 / s0, clamp01(t));

const MSG_TEXT = 'Grabbing coffee and bread on my way.';
const CIPHER = '9f3a c10e 7b28 4d9c';
const HEX_POOL = '0123456789abcdef#%';

export const LANGS = {
  ja: { name: 'Japanese', dir: 'ltr', clip: 'ja-kohi', word: 'コーヒー', rt: 'kōhī', bread: 'パン', breadRt: 'pan', city: 'tokyo', destLon: 139.7, destLat: 35.7, speaker: 'Fukujinzuke', momLang: 'French', deep: 'コーヒーとパンを買って向かってるよ。' },
  es: { name: 'Spanish', dir: 'ltr', clip: 'es-cafe', word: 'café', rt: 'ca·fé', bread: 'pan', breadRt: 'pan', city: 'madrid', destLon: -3.7, destLat: 40.4, speaker: 'AdrianAbdulBaha', momLang: 'French', deep: 'Voy llevando café y pan de camino.' },
  fr: { name: 'French', dir: 'ltr', clip: 'fr-cafe', word: 'café', rt: 'ka·fe', bread: 'pain', breadRt: 'pɛ̃', city: 'paris', destLon: 2.35, destLat: 48.86, speaker: 'Benoît', momLang: 'Italian', deep: 'Je prends du café et du pain en chemin.' },
  ar: { name: 'Arabic', dir: 'rtl', clip: 'ar-qahwa', word: 'قهوة', rt: 'qahwa', bread: 'خبز', breadRt: 'khubz', city: 'cairo', destLon: 31.24, destLat: 30.04, speaker: 'Fenakhay', momLang: 'French', deep: 'سأحضر القهوة والخبز في طريقي.' },
};

const BEATS = [
  { id: 'title', start: 0.00, end: 0.06, label: 'Title' },
  { id: 'compose', start: 0.06, end: 0.16, label: 'Write' },
  { id: 'globe-langs', start: 0.16, end: 0.24, label: '55 Languages' },
  { id: 'flight', start: 0.24, end: 0.32, label: 'Encrypted' },
  { id: 'dive', start: 0.32, end: 0.44, label: 'Arrive' },
  { id: 'translate', start: 0.44, end: 0.52, label: 'Translate' },
  { id: 'voice-pip', start: 0.52, end: 0.60, label: 'Voice' },
  { id: 'brain', start: 0.60, end: 0.68, label: 'Acquire' },
  { id: 'group-switch', start: 0.68, end: 0.74, label: 'Group' },
  { id: 'group-compose', start: 0.74, end: 0.82, label: 'Voice & Photo' },
  { id: 'group-fanout', start: 0.82, end: 0.90, label: 'Fan-out' },
  { id: 'photo-immersion', start: 0.90, end: 0.95, label: 'Photo' },
  { id: 'finale', start: 0.95, end: 1.00, label: 'Together' },
];

const esc = (s) => String(s).replaceAll('&', '&amp;').replaceAll('<', '&lt;').replaceAll('>', '&gt;');

function scramble(from, to, t) {
  const k = clamp01(t);
  const n = Math.round(lerp(from.length, to.length, k));
  let out = '';
  for (let i = 0; i < n; i += 1) {
    const th = (i + 0.5) / Math.max(1, n);
    if (k >= th + 0.15) out += to[i] || '';
    else if (k <= th - 0.15) out += from[i] || '';
    else if ((to[i] || from[i]) === ' ') out += ' ';
    else out += HEX_POOL[(i * 7 + Math.floor(k * 23)) % HEX_POOL.length];
  }
  return out;
}

function setLayer(el, op, scale = 1, tx = 0, ty = 0) {
  if (!el) return;
  const o = clamp01(op);
  el.style.opacity = o.toFixed(3);
  el.style.visibility = o > 0.01 ? 'visible' : 'hidden';
  el.style.pointerEvents = o > 0.45 ? 'auto' : 'none';
  el.style.transform = `translate3d(${tx.toFixed(1)}px, ${ty.toFixed(1)}px, 0) scale(${scale.toFixed(3)})`;
}

export function initFilm(clips = {}) {
  const runway = document.getElementById('film-runway');
  const stage = document.getElementById('film-stage');
  const captionTitle = document.getElementById('cap-title');
  const captionSub = document.getElementById('cap-sub');
  const captionBox = document.getElementById('film-caption');
  const railFill = document.getElementById('rail-fill');
  const dotBtns = [...document.querySelectorAll('[data-beat-jump]')];
  const langBtns = [...document.querySelectorAll('[data-film-lang]')];
  const scrollHint = document.getElementById('film-scroll-hint');

  // Layer elements
  const L = {
    title: document.getElementById('sc-title'),
    compose: document.getElementById('sc-compose'),
    globe: document.getElementById('sc-globe'),
    dive: document.getElementById('sc-dive'),
    receive: document.getElementById('sc-receive'),
    voice: document.getElementById('sc-voice'),
    brain: document.getElementById('sc-brain'),
    group: document.getElementById('sc-group'),
    photo: document.getElementById('sc-photo'),
    finale: document.getElementById('sc-finale'),
  };

  // Dynamic text nodes
  const momTyped = document.getElementById('f-mom-typed');
  const momCaret = document.getElementById('f-mom-caret');
  const momSend = document.getElementById('f-mom-send');
  const momState = document.getElementById('f-mom-state');
  const diveRings = [...document.querySelectorAll('.dive-ring')];
  const recBubble = document.getElementById('f-rec-bubble');
  const recMode = document.getElementById('f-rec-mode');
  const recState = document.getElementById('f-rec-state');
  const pipCard = document.getElementById('f-pip-card');
  const pipWord = document.getElementById('f-pip-word');
  const pipMeta = document.getElementById('f-pip-meta');
  const pipSpeaker = document.getElementById('f-pip-speaker');
  const pipBtn = document.getElementById('f-pip-play');
  const tapRing = document.getElementById('f-tap-ring');
  const brainGlow = document.getElementById('brain-solid-glow');
  const brainLines = [...document.querySelectorAll('.brain-sulcus')];
  const reactRow = document.getElementById('f-react-chip');
  const grpThread = document.getElementById('f-grp-thread');
  const grpVn = document.getElementById('f-grp-vn');
  const grpPhoto = document.getElementById('f-grp-photo');
  const grpSend = document.getElementById('f-grp-send');
  const grpVnBars = [...document.querySelectorAll('.f-vn-bar')];
  const photoBoxes = [...document.querySelectorAll('.f-obj-box, .f-obj-tag')];
  const fab = document.getElementById('download-fab');

  const globeCanvas = document.getElementById('film-globe-canvas');
  const globe = new VipiGlobe(globeCanvas);

  const params = new URLSearchParams(location.search);
  const qP = params.get('p');
  const snap = params.get('snap') === '1';
  const lockedP = qP !== null && !Number.isNaN(Number(qP)) ? clamp01(Number(qP)) : null;
  const reduced = window.matchMedia?.('(prefers-reduced-motion: reduce)').matches;

  let activeLang = 'ja';
  let targetP = lockedP !== null ? lockedP : (reduced ? 0 : 0);
  let smoothP = targetP;
  let lastBeatIdx = -1;
  let lastRecKey = '';

  const resizeGlobe = () => {
    const dim = Math.min(window.innerWidth * 0.86, window.innerHeight * 0.66, 560);
    globe.resize(dim);
  };
  resizeGlobe();
  const mqDark = window.matchMedia?.('(prefers-color-scheme: dark)');
  if (mqDark) {
    globe.setDark(mqDark.matches);
    mqDark.addEventListener?.('change', (e) => { globe.setDark(e.matches); render(smoothP); });
  }
  globe.load().then(() => render(smoothP));

  function updateLangUI() {
    const cfg = LANGS[activeLang] || LANGS.ja;
    langBtns.forEach((b) => {
      const on = b.dataset.filmLang === activeLang;
      b.classList.toggle('is-active', on);
      b.setAttribute('aria-pressed', String(on));
    });
    const realClip = clips[cfg.clip];
    if (pipWord) { pipWord.textContent = cfg.word; pipWord.setAttribute('lang', activeLang); pipWord.setAttribute('dir', cfg.dir); }
    if (pipMeta) pipMeta.textContent = `${cfg.rt} — coffee`;
    if (pipSpeaker) pipSpeaker.textContent = `${cfg.name} · ${realClip?.speaker || cfg.speaker}`;
    if (pipBtn) pipBtn.setAttribute('data-hear-clip', cfg.clip);
    lastRecKey = '';
    lastBeatIdx = -1;
    render(smoothP);
  }

  function renderCaption(beatIdx, cfg) {
    const copy = [
      ['', ''],
      ['Write in your own language.', 'Your friends never have to switch.'],
      ['One messenger. 55 languages.', 'Every highlighted country has speakers on Vipi.'],
      ['Locked before it leaves.', 'Servers only ever see scrambled ciphertext.'],
      ['Arrives privately.', 'Zooming straight into your friend’s home and phone.'],
      [`Translated into ${cfg.name}.`, 'Shallow swaps a few words. Deep translates the whole message.'],
      ['Learn from real native voices.', 'Tap any word to hear it at normal or 0.7× speed.'],
      ['Words stick in real context.', 'You acquire a language from chats you actually care about.'],
      ['React, reply, bring the group.', 'Everyone reads each message in the language they chose.'],
      ['Voice notes and photo immersion.', 'Record a clip or attach a photo to share with everyone.'],
      ['Encrypted separately for everyone.', 'Each friend gets their own locked copy across the world.'],
      ['Tap what you see.', 'Learn words directly from friends’ photos, menus, and links.'],
      ['', ''],
    ][beatIdx] || ['', ''];
    if (captionTitle) captionTitle.textContent = copy[0];
    if (captionSub) captionSub.textContent = copy[1];
    if (captionBox) captionBox.style.opacity = beatIdx === 0 || beatIdx === 12 ? '0' : '1';
  }

  function render(p) {
    if (reduced) return;
    const cfg = LANGS[activeLang] || LANGS.ja;
    const beatIdx = Math.max(0, BEATS.findIndex((b) => p < b.end || b === BEATS[BEATS.length - 1]));
    if (beatIdx !== lastBeatIdx) {
      lastBeatIdx = beatIdx;
      renderCaption(beatIdx, cfg);
      dotBtns.forEach((d, i) => d.classList.toggle('is-active', i === beatIdx));
    }
    if (railFill) railFill.style.transform = `scaleY(${p.toFixed(4)})`;
    if (scrollHint) scrollHint.style.opacity = String(clamp01(1 - p / 0.04));
    if (fab) fab.classList.toggle('is-shown', p > 0.055 && p < 0.925);

    // 0: Title zooms gently toward camera as Beat 1 emerges
    const tOut = easeIO(seg(p, 0.035, 0.085));
    setLayer(L.title, 1 - tOut, logZoom(1, 0.72, tOut));

    // 1: Zoom into Maya's phone chat bubble -> type -> send
    const cIn = easeIO(seg(p, 0.045, 0.085));
    const cOut = easeIO(seg(p, 0.15, 0.185));
    setLayer(L.compose, cIn * (1 - cOut), logZoom(1.45, 1.0, cIn) * logZoom(1.0, 0.25, cOut));
    const typedN = Math.round(seg(p, 0.075, 0.135) * MSG_TEXT.length);
    if (momTyped) momTyped.textContent = p >= 0.14 ? MSG_TEXT : MSG_TEXT.slice(0, typedN);
    if (momCaret) momCaret.style.opacity = p >= 0.07 && p < 0.14 ? '1' : '0';
    if (momSend) {
      const ready = p >= 0.132;
      momSend.classList.toggle('is-ready', ready);
      const press = p >= 0.138 && p <= 0.155 ? 0.85 : 1;
      momSend.style.transform = `scale(${press})`;
    }
    if (momState) momState.textContent = p < 0.138 ? 'Typing in English' : 'Sent · Locked on device';

    // 2 & 3 (Globe #1: 55-lang wave + single encrypted flight) AND 10 (Globe #2: group fan-out!)
    const g1In = easeIO(seg(p, 0.155, 0.19));
    const g1Out = easeIO(seg(p, 0.31, 0.34));
    const g2In = easeIO(seg(p, 0.805, 0.835));
    const g2Out = easeIO(seg(p, 0.885, 0.915));
    const showG1 = p < 0.55;
    const gOp = showG1 ? g1In * (1 - g1Out) : g2In * (1 - g2Out);
    const gScale = showG1 ? logZoom(2.1, 1.0, g1In) * logZoom(1.0, 2.4, g1Out) : logZoom(2.0, 1.0, g2In) * logZoom(1.0, 2.2, g2Out);
    setLayer(L.globe, gOp, gScale);
    if (gOp > 0.01) {
      if (showG1) {
        const hl = easeIO(seg(p, 0.17, 0.24));
        const arc = easeIO(seg(p, 0.235, 0.315));
        const lon = lerp(-55, cfg.destLon * 0.45, seg(p, 0.16, 0.33));
        const lat = lerp(24, Math.max(12, cfg.destLat * 0.55), seg(p, 0.16, 0.33));
        globe.draw({ lon, lat, highlightWave: hl, arcProgress: arc, targetCity: cfg.city, groupFanout: 0, extraLines: 0 });
      } else {
        const gf = easeIO(seg(p, 0.815, 0.89));
        const ex = easeIO(seg(p, 0.83, 0.895));
        const lon = lerp(-20, 22, seg(p, 0.81, 0.90));
        globe.draw({ lon, lat: 22, highlightWave: 1, arcProgress: 0, groupFanout: gf, extraLines: ex });
      }
    }

    // 4: Powers-of-Ten nested logarithmic dive (Region -> City -> Home -> Phone)
    const dOp = easeIO(seg(p, 0.315, 0.34)) * (1 - easeIO(seg(p, 0.425, 0.45)));
    setLayer(L.dive, dOp, 1);
    const dp = seg(p, 0.32, 0.44);
    diveRings.forEach((ring, i) => {
      const start = i * 0.24;
      const local = seg(dp, start, start + 0.44);
      const rScale = logZoom(0.28, 3.2, local);
      const rOp = Math.sin(local * Math.PI);
      ring.style.opacity = rOp.toFixed(3);
      ring.style.transform = `translate(-50%, -50%) scale(${rScale.toFixed(3)})`;
    });

    // 5: Recipient phone — unscramble -> Shallow translate -> Deep peek
    const rIn = easeIO(seg(p, 0.425, 0.455));
    const rOut = easeIO(seg(p, 0.515, 0.545));
    setLayer(L.receive, rIn * (1 - rOut), logZoom(0.55, 1.0, rIn) * logZoom(1.0, 0.86, rOut));
    if (recBubble) {
      if (p < 0.475) {
        lastRecKey = 'dec';
        recBubble.textContent = scramble(CIPHER, MSG_TEXT, seg(p, 0.435, 0.47));
        if (recMode) recMode.textContent = 'Decrypted on device';
        if (recState) recState.textContent = 'Unscrambling privately';
      } else if (p < 0.502) {
        const key = `sh-${activeLang}`;
        if (lastRecKey !== key) {
          lastRecKey = key;
          recBubble.innerHTML = `Grabbing <span class="f-ruby"><small>${esc(cfg.rt)}</small><mark lang="${activeLang}" dir="${cfg.dir}">${esc(cfg.word)}</mark></span> and <span class="f-ruby"><small>${esc(cfg.breadRt)}</small><mark lang="${activeLang}" dir="${cfg.dir}">${esc(cfg.bread)}</mark></span> on my way.`;
        }
        if (recMode) recMode.textContent = `${cfg.name} · Shallow`;
        if (recState) recState.textContent = 'Words swap inside your chat';
      } else {
        const key = `dp-${activeLang}`;
        if (lastRecKey !== key) {
          lastRecKey = key;
          recBubble.innerHTML = `<mark lang="${activeLang}" dir="${cfg.dir}">${esc(cfg.deep)}</mark>`;
        }
        if (recMode) recMode.textContent = `${cfg.name} · Deep`;
        if (recState) recState.textContent = 'Hold any message to read the original';
      }
    }

    // 6: Native voice PiP card (real audio play + 0.7x slow + studio speaker attribution)
    const vIn = easeIO(seg(p, 0.52, 0.55));
    const vOut = easeIO(seg(p, 0.59, 0.615));
    setLayer(L.voice, vIn * (1 - vOut), logZoom(1.2, 1.0, vIn) * logZoom(1.0, 0.85, vOut));
    if (tapRing) {
      const tp = seg(p, 0.53, 0.56);
      tapRing.style.opacity = String(Math.sin(tp * Math.PI) * 0.85);
      tapRing.style.transform = `scale(${lerp(0.6, 1.75, tp).toFixed(2)})`;
    }
    if (pipCard) {
      const pp = easeIO(seg(p, 0.54, 0.57));
      pipCard.style.transform = `translate3d(0, ${lerp(22, 0, pp).toFixed(1)}px, 0) scale(${lerp(0.88, 1, pp).toFixed(3)})`;
    }

    // 7: Delight + FULL brain glowing solid gold with glowing brain lines!
    const bIn = easeIO(seg(p, 0.595, 0.625));
    const bOut = easeIO(seg(p, 0.67, 0.695));
    setLayer(L.brain, bIn * (1 - bOut), logZoom(1.28, 1.0, bIn) * logZoom(1.0, 0.86, bOut));
    const gp = easeIO(seg(p, 0.605, 0.64));
    if (brainGlow) brainGlow.style.opacity = lerp(0.18, 1.0, gp).toFixed(3);
    brainLines.forEach((line, i) => {
      const lp = easeIO(seg(p, 0.608 + i * 0.005, 0.642));
      line.style.opacity = lerp(0.28, 1, lp).toFixed(3);
      line.style.strokeDasharray = '120';
      line.style.strokeDashoffset = (120 * (1 - lp)).toFixed(1);
    });

    // 8 & 9: React/reply -> Group chat -> Voice note + Photo message compose
    const grpIn = easeIO(seg(p, 0.68, 0.705));
    const grpOut = easeIO(seg(p, 0.80, 0.822));
    setLayer(L.group, grpIn * (1 - grpOut), logZoom(0.88, 1.0, grpIn) * logZoom(1.0, 0.4, grpOut));
    if (reactRow) {
      const rp = easeIO(seg(p, 0.69, 0.715));
      reactRow.style.opacity = rp.toFixed(3);
      reactRow.style.transform = `scale(${lerp(0.6, 1, rp).toFixed(2)})`;
    }
    const isCompose = p >= 0.735;
    if (grpThread) grpThread.style.opacity = isCompose ? '0.35' : '1';
    if (grpVn) {
      const vp = easeIO(seg(p, 0.738, 0.765));
      grpVn.style.opacity = vp.toFixed(3);
      grpVn.style.transform = `translate3d(0, ${lerp(18, 0, vp).toFixed(1)}px, 0)`;
      grpVnBars.forEach((bar, i) => {
        const s = 0.5 + 0.5 * Math.sin(p * 42 + i * 0.85);
        bar.style.transform = `scaleY(${(0.35 + s * 0.65).toFixed(2)})`;
      });
    }
    if (grpPhoto) {
      const ph = easeIO(seg(p, 0.765, 0.792));
      grpPhoto.style.opacity = ph.toFixed(3);
      grpPhoto.style.transform = `translate3d(0, ${lerp(22, 0, ph).toFixed(1)}px, 0) scale(${lerp(0.92, 1, ph).toFixed(3)})`;
    }
    if (grpSend) grpSend.classList.toggle('is-ready', p >= 0.785);

    // 11: Recipient opens photo -> immersion bounding boxes light up
    const phIn = easeIO(seg(p, 0.892, 0.912));
    const phOut = easeIO(seg(p, 0.942, 0.962));
    setLayer(L.photo, phIn * (1 - phOut), logZoom(0.65, 1.0, phIn) * logZoom(1.0, 0.9, phOut));
    photoBoxes.forEach((el, i) => {
      el.style.opacity = easeIO(seg(p, 0.896 + i * 0.003, 0.916 + i * 0.003)).toFixed(3);
    });

    // 12: Grand Finale — all 5 characters together, talking & bilingual + Download + SEO links
    const fIn = easeIO(seg(p, 0.948, 0.975));
    setLayer(L.finale, fIn, logZoom(0.92, 1.0, fIn));
  }

  function jumpToBeat(idx) {
    const b = BEATS[idx];
    if (!b || !runway || !stage) return;
    const mid = (b.start + b.end) * 0.5;
    const span = Math.max(1, runway.offsetHeight - stage.offsetHeight);
    const y = runway.getBoundingClientRect().top + window.scrollY + span * (idx === 0 ? 0 : idx === BEATS.length - 1 ? 1 : mid);
    window.scrollTo({ top: y, behavior: snap ? 'auto' : 'smooth' });
  }

  dotBtns.forEach((btn) => btn.addEventListener('click', () => jumpToBeat(Number(btn.dataset.beatJump))));
  langBtns.forEach((btn) => btn.addEventListener('click', () => { activeLang = btn.dataset.filmLang || 'ja'; updateLangUI(); }));

  updateLangUI();

  if (lockedP === null && !reduced && runway && stage) {
    let rafId = 0;
    const tick = () => {
      smoothP = snap ? targetP : lerp(smoothP, targetP, 0.14);
      if (Math.abs(targetP - smoothP) < 0.0005) smoothP = targetP;
      render(smoothP);
      if (Math.abs(targetP - smoothP) >= 0.0005) rafId = requestAnimationFrame(tick);
      else rafId = 0;
    };
    const onScroll = () => {
      const span = Math.max(1, runway.offsetHeight - stage.offsetHeight);
      const top = runway.getBoundingClientRect().top + window.scrollY;
      targetP = clamp01((window.scrollY - top) / span);
      if (!rafId) rafId = requestAnimationFrame(tick);
    };
    window.addEventListener('scroll', onScroll, { passive: true });
    window.addEventListener('resize', () => { resizeGlobe(); onScroll(); render(smoothP); }, { passive: true });
    onScroll();
  }
}

export function initDownloadFab() {
  const fab = document.getElementById('download-fab');
  const dialog = document.getElementById('download-dialog');
  if (!fab) return;
  const ua = navigator.userAgent || '';
  const isIOS = /iPad|iPhone|iPod/i.test(ua) || (navigator.platform === 'MacIntel' && navigator.maxTouchPoints > 1);
  const isAndroid = /Android/i.test(ua);
  const label = fab.querySelector('[data-fab-label]');
  const useEl = fab.querySelector('use');
  if (isIOS) {
    fab.href = 'https://apps.apple.com/app/id6832624092'; fab.target = '_blank'; fab.rel = 'noopener noreferrer';
    if (label) label.textContent = 'App Store'; if (useEl) useEl.setAttribute('href', '#i-ios');
    fab.setAttribute('aria-label', 'Download Vipi on the App Store');
  } else if (isAndroid) {
    fab.href = 'https://play.google.com/store/apps/details?id=co.fallsoft.vipi'; fab.target = '_blank'; fab.rel = 'noopener noreferrer';
    if (label) label.textContent = 'Google Play'; if (useEl) useEl.setAttribute('href', '#i-android');
    fab.setAttribute('aria-label', 'Get Vipi on Google Play');
  } else {
    fab.addEventListener('click', (e) => { if (dialog?.showModal) { e.preventDefault(); dialog.showModal(); } });
  }
  dialog?.querySelector('[data-dl-close]')?.addEventListener('click', () => dialog.close());
  dialog?.addEventListener('click', (e) => { if (e.target === dialog) dialog.close(); });
}
