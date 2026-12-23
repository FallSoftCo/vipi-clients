/* Master 13-Beat Scroll Film Engine — inline SVG scene loader + bidirectional camera choreography */
import { VipiGlobe } from './globe-renderer.js?v=aee803ea3095';
import { createChoreographer, clamp01, seg, easeIO, lerp, showEl, setClip } from './scene-choreography.js?v=82313f12ad06';

const MSG_TEXT = 'Grabbing coffee and bread on my way.';
const CIPHER = '9f3a c10e 7b28 4d9c';
const HEX_POOL = '0123456789abcdef#%';

export const LANGS = {
  ja: { name: 'Japanese', dir: 'ltr', clip: 'ja-kohi', word: 'コーヒー', rt: 'kōhī', bread: 'パン', breadRt: 'pan', city: 'tokyo', destLon: 139.7, destLat: 35.7, speaker: 'Fukujinzuke', deep: 'コーヒーとパンを買って向かってるよ。' },
  es: { name: 'Spanish', dir: 'ltr', clip: 'es-cafe', word: 'café', rt: 'ca·fé', bread: 'pan', breadRt: 'pan', city: 'madrid', destLon: -3.7, destLat: 40.4, speaker: 'AdrianAbdulBaha', deep: 'Voy llevando café y pan de camino.' },
  fr: { name: 'French', dir: 'ltr', clip: 'fr-cafe', word: 'café', rt: 'ka·fe', bread: 'pain', breadRt: 'pɛ̃', city: 'paris', destLon: 2.35, destLat: 48.86, speaker: 'Benoît', deep: 'Je prends du café et du pain en chemin.' },
  ar: { name: 'Arabic', dir: 'rtl', clip: 'ar-qahwa', word: 'قهوة', rt: 'qahwa', bread: 'خبز', breadRt: 'khubz', city: 'cairo', destLon: 31.24, destLat: 30.04, speaker: 'Fenakhay', deep: 'سأحضر القهوة والخبز في طريقي.' },
};

const BEATS = [0.00, 0.096, 0.200, 0.268, 0.352, 0.525, 0.580, 0.645, 0.704, 0.782, 0.850, 0.916, 1.00];
const esc = (s) => String(s).replaceAll('&', '&amp;').replaceAll('<', '&lt;').replaceAll('>', '&gt;');

function scramble(from, to, t) {
  const k = clamp01(t), n = Math.round(lerp(from.length, to.length, k));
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

function syncFullBleedSvgFraming() {
  const mode = window.innerWidth <= 768 ? 'xMidYMid meet' : 'xMidYMid slice';
  ['slot-hero', 'slot-cafe'].forEach((id) => {
    const svg = document.querySelector(`#${id} > svg`);
    if (svg) svg.setAttribute('preserveAspectRatio', mode);
  });
}

async function hydrateSceneSvgs() {
  const slots = [...document.querySelectorAll('[data-svg-src]')];
  await Promise.all(slots.map(async (slot) => {
    const url = slot.dataset.svgSrc;
    if (!url || slot.dataset.svgLoaded === '1') return;
    try {
      const resp = await fetch(url);
      if (!resp.ok) return;
      const svgText = (await resp.text())
        .replace(/<style\b[^>]*>[\s\S]*?<\/style>/gi, '')
        .replace(/\sstyle=(?:"[^"]*"|'[^']*')/gi, '');
      const doc = new DOMParser().parseFromString(svgText, 'image/svg+xml');
      const svg = doc.documentElement;
      if (svg && svg.nodeName.toLowerCase() === 'svg') {
        slot.replaceChildren(document.importNode(svg, true));
        slot.dataset.svgLoaded = '1';
      }
    } catch { /* keep graceful empty slot if offline */ }
  }));
  syncFullBleedSvgFraming();
  document.body.dataset.scenesReady = '1';
}

export function initFilm(clips = {}) {
  const runway = document.getElementById('film-runway');
  const stage = document.getElementById('film-stage');
  const capBox = document.getElementById('film-caption');
  const capTitle = document.getElementById('cap-title');
  const capSub = document.getElementById('cap-sub');
  const rail = document.querySelector('.film-rail');
  const railFill = document.getElementById('rail-fill');
  const dotBtns = [...document.querySelectorAll('[data-beat-jump]')];
  const langBtns = [...document.querySelectorAll('[data-film-lang]')];
  const scrollHint = document.getElementById('film-scroll-hint');
  const fab = document.getElementById('download-fab');

  const lyTitle = document.getElementById('ly-title');
  const lyCompose = document.getElementById('ly-compose');
  const pcMaya = document.getElementById('pc-maya');
  const lyGlobe = document.getElementById('ly-globe');
  const globeFxSlot = document.getElementById('slot-globe-fx');
  const lyPortal = document.getElementById('ly-portal');
  const isoCityRig = document.getElementById('iso-city-rig');
  const homeRig = document.getElementById('portal-home-rig');

  const lyRoom = document.getElementById('ly-room');
  const roomBackdrop = document.getElementById('room-backdrop');
  const profileRig = document.getElementById('profile-rig');
  const phoneDeck = document.getElementById('phone-deck');
  const pcDm = document.getElementById('pc-dm');
  const pcGroup = document.getElementById('pc-group');
  const pipCard = document.getElementById('f-pip-card');
  const pipWord = document.getElementById('f-pip-word');
  const pipMeta = document.getElementById('f-pip-meta');
  const pipSpeaker = document.getElementById('f-pip-speaker');
  const pipBtn = document.getElementById('f-pip-play');
  const tapRing = document.getElementById('f-tap-ring');

  const momTyped = document.getElementById('f-mom-typed');
  const momCaret = document.getElementById('f-mom-caret');
  const momSend = document.getElementById('f-mom-send');
  const momState = document.getElementById('f-mom-state');
  const recBubble = document.getElementById('f-rec-bubble');
  const recMode = document.getElementById('f-rec-mode');
  const recState = document.getElementById('f-rec-state');
  const reactChip = document.getElementById('f-react-chip');
  const grpVn = document.getElementById('f-grp-vn');
  const grpPhoto = document.getElementById('f-grp-photo');
  const grpSend = document.getElementById('f-grp-send');
  const grpVnBars = [...document.querySelectorAll('.f-vn-bar')];

  const lyGroupIso = document.getElementById('ly-group-iso');
  const groupIsoSlot = document.getElementById('slot-group-iso');
  const lyPhoto = document.getElementById('ly-photo');
  const photoWrap = document.getElementById('photo-imm-wrap');
  const lyFinale = document.getElementById('ly-finale');
  const slotCafe = document.getElementById('slot-cafe');
  const finaleCta = document.getElementById('finale-cta');

  const choreo = createChoreographer();
  const globeCanvas = document.getElementById('film-globe-canvas');
  const globe = new VipiGlobe(globeCanvas);
  const params = new URLSearchParams(location.search);
  const snap = params.get('snap') === '1';
  const lockedP = params.get('p') !== null ? clamp01(Number(params.get('p'))) : null;
  const reduced = window.matchMedia?.('(prefers-reduced-motion: reduce)').matches;

  let activeLang = 'ja';
  let targetP = lockedP !== null ? lockedP : 0;
  let smoothP = targetP;
  let lastBeat = -1;
  let lastRecKey = '';

  const resize = () => { globe.resize(window.innerWidth, window.innerHeight); syncFullBleedSvgFraming(); };
  resize();
  const mqDark = window.matchMedia?.('(prefers-color-scheme: dark)');
  if (mqDark) { globe.setDark(mqDark.matches); mqDark.addEventListener?.('change', (e) => { globe.setDark(e.matches); render(smoothP); }); }

  function updateLangUI() {
    const cfg = LANGS[activeLang] || LANGS.ja;
    langBtns.forEach((b) => { const on = b.dataset.filmLang === activeLang; b.classList.toggle('is-active', on); b.setAttribute('aria-pressed', String(on)); });
    const rc = clips[cfg.clip];
    if (pipWord) { pipWord.textContent = cfg.word; pipWord.setAttribute('lang', activeLang); pipWord.setAttribute('dir', cfg.dir); }
    if (pipMeta) pipMeta.textContent = `${cfg.rt} — coffee`;
    if (pipSpeaker) pipSpeaker.textContent = `${cfg.name} · ${rc?.speaker || cfg.speaker}`;
    if (pipBtn) pipBtn.setAttribute('data-hear-clip', cfg.clip);
    lastRecKey = ''; lastBeat = -1; render(smoothP);
  }

  function captionFor(i, cfg) {
    const rows = [
      ['', ''],
      ['Type in your language.', 'Your friends stay in theirs.'],
      ['55 languages in one app.', 'Every highlighted country speaks a language you can learn here.'],
      ['Private before it leaves your phone.', 'Our servers only carry a scrambled copy they can’t read.'],
      ['Delivered straight to their phone.', 'Private all the way from your screen to theirs.'],
      [`Translated into ${cfg.name}.`, 'Shallow swaps a few words. Deep translates the whole message.'],
      ['Learn from real native voices.', 'Tap any word to hear a real speaker, or slow it down to 0.7×.'],
      ['You learn faster when it matters.', 'Acquire new words naturally from friends you actually talk to.'],
      ['Works in group chats too.', 'React, send voice notes, or share photos. Everyone learns in their own language.'],
      ['One group chat. Separate locks.', 'Each friend’s phone unlocks and translates the message for them alone.'],
      ['Every friend gets their own copy.', 'No central readable log — messages go straight to each person in the group.'],
      ['Learn from photos you share.', 'Tap objects, menus, and signs to hear what they’re called.'],
      ['', ''],
    ];
    if (capTitle) capTitle.textContent = rows[i][0];
    if (capSub) capSub.textContent = rows[i][1];
  }

  function render(p) {
    if (reduced) { lyFinale?.classList.add('is-active'); slotCafe?.classList.add('is-active'); return; }
    const cfg = LANGS[activeLang] || LANGS.ja;
    const mobile = window.innerWidth <= 768;
    const vw = window.innerWidth || 1280;
    const vh = window.innerHeight || 720;
    const portrait = globe.isPortraitMobile();
    const maxPan = mobile ? 10 : 42;

    let beat = 0;
    for (let i = 0; i < BEATS.length; i += 1) { if (p >= BEATS[i] - 0.03) beat = i; }
    if (beat !== lastBeat) { lastBeat = beat; captionFor(beat, cfg); dotBtns.forEach((d, i) => d.classList.toggle('is-active', i === beat)); }
    if (capBox) {
      const inSeam = (p > 0.295 && p < 0.332) || (p > 0.442 && p < 0.500) || (p > 0.720 && p < 0.764) || p >= 0.946;
      const capDim = (beat === 0 || beat === 12 || inSeam) ? 0 : 1;
      capBox.style.opacity = String(capDim);
    }
    if (rail) {
      const hideRail = beat === 0 || beat === 12;
      rail.style.opacity = hideRail ? '0' : '1';
      rail.style.pointerEvents = hideRail ? 'none' : 'auto';
    }
    if (railFill) railFill.style.transform = `scaleY(${p.toFixed(4)})`;
    if (scrollHint) scrollHint.style.opacity = String(clamp01(1 - p / 0.030));
    if (fab) fab.classList.toggle('is-shown', p > 0.05 && p < 0.948);

    // === Globe state first so desk / city / group hub / photo print lock onto live city coords ===
    const gPhase1 = p < 0.5;
    let gLon = -70, gLat = 36, gRScale = 1, gHl = 0, gArc = 0, gFan = 0, gEx = 0, gVis = false;
    let gSweep = 0, gDir = 1, gPanX = 0, gPanY = 0, gOp = 1, gFxFade = 1;
    let nycAnchor = null, destAnchor = null, hubAnchor = null, landAnchor = null;

    if (gPhase1 && p > 0.124 && p < 0.346) {
      gVis = true;
      const enter = easeIO(seg(p, 0.126, 0.194));
      const pan = easeIO(seg(p, 0.190, 0.280));
      const dive = easeIO(seg(p, 0.272, 0.342));
      gArc = easeIO(seg(p, 0.190, 0.272));
      gLon = lerp(-70, cfg.destLon, pan);
      gLat = lerp(36, cfg.destLat, pan);
      gRScale = lerp(1.88, 1.0, enter) * lerp(1.0, 3.25, dive);
      const rawDest = globe.projectCity(cfg.city, gLon, gLat, gRScale);
      const arcPt = globe.projectArcPoint?.('nyc', cfg.city, gArc, gLon, gLat, 1);
      const panXBase = Array.isArray(arcPt)
        ? Math.max(-maxPan, Math.min(maxPan, (arcPt[0] - vw * 0.5) * 0.16 * (1 - dive)))
        : Math.max(-maxPan, Math.min(maxPan, lerp(32, -34, pan) * (1 - dive)));
      gPanX = lerp(panXBase, vw * 0.5 - rawDest[0], dive * 0.85);
      gPanY = lerp(0, vh * (mobile ? 0.42 : 0.46) - rawDest[1], dive * 0.85);
      gHl = easeIO(seg(p, 0.155, 0.215));
      gSweep = pan;
      gDir = 1;
      gFxFade = easeIO(seg(enter, 0.38, 1.0));
      gOp = dive > 0.60 ? 1 - easeIO(seg(dive, 0.60, 0.96)) : 1;
      const nycPt = globe.projectCity('nyc', gLon, gLat, gRScale);
      nycAnchor = [nycPt[0] + gPanX, nycPt[1] + gPanY];
      destAnchor = [rawDest[0] + gPanX, rawDest[1] + gPanY];
    } else if (!gPhase1 && p > 0.790 && p < 0.912) {
      gVis = true;
      const enter = easeIO(seg(p, 0.792, 0.844));
      const pull = easeIO(seg(p, 0.796, 0.862));
      const dive = easeIO(seg(p, 0.858, 0.908));
      gLon = lerp(-34, -18, pull);
      gLat = lerp(34, 30, pull);
      gLon = lerp(gLon, -3.7, dive);
      gLat = lerp(gLat, 40.4, dive);
      gRScale = lerp(1.84, 0.92, enter) * lerp(1.0, 2.75, dive);
      gHl = 1;
      gFan = easeIO(seg(p, 0.812, 0.870));
      gEx = easeIO(seg(p, 0.822, 0.878));
      gSweep = pull;
      gDir = -1;
      const rawNyc = globe.projectCity('nyc', gLon, gLat, gRScale);
      const rawDest = globe.projectCity('madrid', gLon, gLat, gRScale);
      const panBase = Math.max(-maxPan, Math.min(maxPan, lerp(-24, 20, pull) * (1 - dive)));
      gPanX = lerp(panBase, vw * 0.5 - rawDest[0], dive * 0.72);
      gPanY = lerp(0, vh * 0.46 - rawDest[1], dive * 0.72);
      gFxFade = easeIO(seg(enter, 0.35, 1.0));
      gOp = dive > 0.55 ? 1 - easeIO(seg(dive, 0.55, 0.96)) : 1;
      hubAnchor = [rawNyc[0] + gPanX, rawNyc[1] + gPanY];
      landAnchor = [rawDest[0] + gPanX, rawDest[1] + gPanY];
    }
    if (lyGlobe) lyGlobe.style.zIndex = gPhase1 ? '8' : '10';
    setClip(lyGlobe, 'none');
    showEl(lyGlobe, gVis, gVis ? gOp : 0);
    if (gVis) {
      if (globeCanvas) globeCanvas.style.transform = `translate3d(${gPanX.toFixed(1)}px, ${gPanY.toFixed(1)}px, 0)`;
      globe.draw({ lon: gLon, lat: gLat, radiusScale: gRScale, highlightWave: gHl, arcProgress: gArc, targetCity: cfg.city, groupFanout: gFan, extraLines: gEx });
    }
    choreo.globeFx(globeFxSlot, gVis, gRScale, globe.baseRadius() / 200, p, gSweep, gDir, gFxFade, vh, portrait, gPanX, gPanY);

    // === 0 -> 1 -> 2: Vertical Diorama Push -> Desk shrinks straight onto NYC pin ===
    choreo.hero(lyTitle, p, vh);
    choreo.desk(lyCompose, pcMaya, p, vw, vh, nycAnchor);
    const typedN = Math.round(seg(p, 0.064, 0.112) * MSG_TEXT.length);
    if (momTyped) momTyped.textContent = p >= 0.114 ? MSG_TEXT : MSG_TEXT.slice(0, typedN);
    if (momCaret) momCaret.style.opacity = p >= 0.062 && p < 0.114 ? '1' : '0';
    if (momSend) { momSend.classList.toggle('is-ready', p >= 0.110); momSend.style.transform = `scale(${p >= 0.110 && p <= 0.128 ? 0.84 : 1})`; }
    if (momState) momState.textContent = p < 0.114 ? 'Typing in English' : 'Sent · Locked on device';

    // === 4a & 4b: Floating City emerges from destination pin -> Townhouse emerges from rooftop beacon ===
    choreo.portal(lyPortal, isoCityRig, homeRig, p, vw, vh, mobile, destAnchor);

    // === 5 -> 8: Rectangular Glass Window Portal -> Persistent Room -> Reader/Brain -> Push-Nav -> Crane Up ===
    const roomVis = p > 0.440 && p < 0.776;
    if (roomVis) {
      const craneOut = easeIO(seg(p, 0.722, 0.774));
      choreo.roomWindowPortal(lyRoom, p, vw, vh);
      showEl(lyRoom, true, 1, `translate3d(0, ${lerp(0, vh, craneOut).toFixed(1)}px, 0)`);
      const phoneIn = easeIO(seg(p, 0.474, 0.504));
      const dollyOut = easeIO(seg(p, 0.606, 0.634)) * (1 - easeIO(seg(p, 0.660, 0.686)));
      const pipOpen = easeIO(seg(p, 0.554, 0.576)) * (1 - easeIO(seg(p, 0.598, 0.618)));
      const push = easeIO(seg(p, 0.680, 0.706));
      const [handX, handY] = choreo.roomFx(roomBackdrop, profileRig, p, vw, vh, pipOpen, dollyOut, mobile);

      const baseX = mobile ? 0 : lerp(0, -184, pipOpen);
      const baseY = mobile ? lerp(0, -162, pipOpen) : 0;
      const dX = lerp(baseX, handX, dollyOut);
      const dY = lerp(baseY, handY, dollyOut) + lerp(28, 0, phoneIn);
      const dS = lerp(0.76, 1.0, phoneIn) * (mobile ? lerp(1.0, 0.80, pipOpen) : lerp(1.0, 0.88, pipOpen)) * lerp(1.0, 0.12, Math.pow(dollyOut, 0.55));
      showEl(phoneDeck, phoneIn > 0.02 && dollyOut < 0.65, phoneIn * (1 - seg(dollyOut, 0.25, 0.62)), `translate3d(calc(-50% + ${dX.toFixed(1)}px), calc(-50% + ${dY.toFixed(1)}px), 0) scale(${dS.toFixed(3)})`);

      if (pcDm) { pcDm.style.transform = `translate3d(${(-push * 100).toFixed(1)}%, 0, 0)`; pcDm.style.opacity = '1'; }
      if (pcGroup) { pcGroup.style.transform = `translate3d(${((1 - push) * 100).toFixed(1)}%, 0, 0)`; pcGroup.style.opacity = '1'; }

      const pipSlide = mobile
        ? `translate3d(-50%, ${lerp(96, 0, pipOpen).toFixed(1)}px, 0)`
        : `translate3d(${lerp(132, 0, pipOpen).toFixed(1)}px, -50%, 0)`;
      showEl(pipCard, pipOpen > 0.02, Math.min(1, pipOpen * 1.5), pipSlide);
      if (tapRing) { const tp = seg(p, 0.546, 0.568); tapRing.style.opacity = String(Math.sin(tp * Math.PI) * 0.85); tapRing.style.transform = `scale(${lerp(0.5, 1.85, tp).toFixed(2)})`; }

      if (recBubble) {
        if (p < 0.512) {
          lastRecKey = 'dec';
          recBubble.textContent = scramble(CIPHER, MSG_TEXT, seg(p, 0.468, 0.510));
          if (recMode) recMode.textContent = 'Unlocked on phone';
          if (recState) recState.textContent = 'Unscrambling privately';
        } else if (p < 0.534) {
          const k = `sh-${activeLang}`;
          if (lastRecKey !== k) { lastRecKey = k; recBubble.innerHTML = `Grabbing <span class="f-ruby"><small>${esc(cfg.rt)}</small><mark lang="${activeLang}" dir="${cfg.dir}">${esc(cfg.word)}</mark></span> and <span class="f-ruby"><small>${esc(cfg.breadRt)}</small><mark lang="${activeLang}" dir="${cfg.dir}">${esc(cfg.bread)}</mark></span> on my way.`; }
          if (recMode) recMode.textContent = `${cfg.name} · Shallow`;
          if (recState) recState.textContent = 'Words swap inside your chat';
        } else {
          const k = `dp-${activeLang}`;
          if (lastRecKey !== k) { lastRecKey = k; recBubble.innerHTML = `<mark lang="${activeLang}" dir="${cfg.dir}">${esc(cfg.deep)}</mark>`; }
          if (recMode) recMode.textContent = `${cfg.name} · Deep`;
          if (recState) recState.textContent = 'Hold any message to read the original';
        }
      }
      if (reactChip) reactChip.style.opacity = easeIO(seg(p, 0.674, 0.692)).toFixed(3);
      if (grpVn) {
        const vp = easeIO(seg(p, 0.688, 0.708));
        grpVn.style.opacity = vp.toFixed(3); grpVn.style.transform = `translate3d(0, ${lerp(12, 0, vp).toFixed(1)}px, 0)`;
        grpVnBars.forEach((b, i) => { b.style.transform = `scaleY(${(0.3 + 0.7 * (0.5 + 0.5 * Math.sin(p * 44 + i * 0.9))).toFixed(2)})`; });
      }
      if (grpPhoto) { const ph = easeIO(seg(p, 0.696, 0.716)); grpPhoto.style.opacity = ph.toFixed(3); grpPhoto.style.transform = `translate3d(0, ${lerp(24, 0, ph).toFixed(1)}px, 0)`; }
      if (grpSend) {
        const sPop = easeIO(seg(p, 0.712, 0.728));
        grpSend.classList.toggle('is-ready', p >= 0.710);
        grpSend.style.transform = `translate3d(0, ${lerp(0, -18, sPop).toFixed(1)}px, 0) scale(${lerp(1, 0.92, sPop).toFixed(3)})`;
      }
    } else {
      setClip(lyRoom, 'none');
      showEl(lyRoom, false, 0, 'translate3d(0, 0px, 0)');
      showEl(roomBackdrop, false, 0); showEl(profileRig, false, 0); showEl(phoneDeck, false, 0); showEl(pipCard, false, 0);
    }

    // === 9 -> 10: Vertical crane-up seam -> 4-device hub shrinks onto globe origin ===
    choreo.groupIso(lyGroupIso, groupIsoSlot, p, vw, vh, mobile, hubAnchor);

    // === 10 -> 11: Attached café photo print lands from destination pin onto flat-lay desk ===
    choreo.flatlay(lyPhoto, photoWrap, p, vw, vh, mobile, landAnchor);

    // === 11 -> 12: Step straight inside #main-photo-frame into Shared Café Room ===
    choreo.finale(lyFinale, slotCafe, finaleCta, p, vw, vh);
  }

  dotBtns.forEach((btn) => btn.addEventListener('click', () => {
    const idx = Number(btn.dataset.beatJump);
    const span = Math.max(1, runway.offsetHeight - stage.offsetHeight);
    const pTarget = idx === 0 ? 0 : idx === BEATS.length - 1 ? 0.995 : BEATS[idx];
    window.scrollTo({ top: runway.getBoundingClientRect().top + window.scrollY + span * pTarget, behavior: snap ? 'auto' : 'smooth' });
  }));
  langBtns.forEach((b) => b.addEventListener('click', () => { activeLang = b.dataset.filmLang || 'ja'; updateLangUI(); }));

  Promise.all([globe.load(), hydrateSceneSvgs()]).then(() => { choreo.resetCache(); updateLangUI(); render(smoothP); });

  if (lockedP === null && !reduced && runway && stage) {
    let rafId = 0;
    const tick = () => {
      smoothP = snap ? targetP : lerp(smoothP, targetP, 0.20);
      if (Math.abs(targetP - smoothP) < 0.0005) smoothP = targetP;
      render(smoothP);
      if (Math.abs(targetP - smoothP) >= 0.0005) rafId = requestAnimationFrame(tick);
      else rafId = 0;
    };
    const onScroll = () => {
      const span = Math.max(1, runway.offsetHeight - stage.offsetHeight);
      targetP = clamp01((window.scrollY - (runway.getBoundingClientRect().top + window.scrollY)) / span);
      if (!rafId) rafId = requestAnimationFrame(tick);
    };
    window.addEventListener('scroll', onScroll, { passive: true });
    window.addEventListener('resize', () => { resize(); onScroll(); render(smoothP); }, { passive: true });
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
