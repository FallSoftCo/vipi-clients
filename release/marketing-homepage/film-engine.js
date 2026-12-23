/* Master 15-Chapter Palindromic Scroll Film Engine — inline SVG loader + pure 1:1 scroll choreography */
import { VipiGlobe } from './globe-renderer.js?v=b3712fa8ed3d';
import { createRoutePlanner } from './globe-routes.js?v=99ae7c63bc28';
import { initCafeTagLoop } from './cafe-tag-loop.js?v=a595a868b65b';
import { createZoomCanvases } from './zoom-canvas.js?v=a100076837f6';
import { createChoreographer, computeGlobeState, BEATS, CAPTIONS, CAPTION_SPANS, captionBeatOf, ch, chSeg, clamp01, seg, lerp, showEl, setClip } from './scene-choreography.js?v=33f83d37bb15';

const MSG_TEXT = 'See you in Madrid! Save me coffee and bread.';
const CIPHER = '9f3a c10e 7b28 4d9c';
const HEX_POOL = '0123456789abcdef#%';

export const LANGS = {
  ja: { name: 'Japanese', dir: 'ltr', clip: 'ja-kohi', word: 'コーヒー', rt: 'kōhī', bread: 'パン', breadRt: 'pan', city: 'tokyo', destLon: 139.7, destLat: 35.7, speaker: 'Fukujinzuke', deep: 'マドリードで会おうね！コーヒーとパンを取っておいて。' },
  es: { name: 'Spanish', dir: 'ltr', clip: 'es-cafe', word: 'café', rt: 'ca·fé', bread: 'pan', breadRt: 'pan', city: 'madrid', destLon: -3.7, destLat: 40.4, speaker: 'AdrianAbdulBaha', deep: '¡Nos vemos en Madrid! Guárdame café y pan.' },
  fr: { name: 'French', dir: 'ltr', clip: 'fr-cafe', word: 'café', rt: 'ka·fe', bread: 'pain', breadRt: 'pɛ̃', city: 'paris', destLon: 2.35, destLat: 48.86, speaker: 'Benoît', deep: 'À bientôt à Madrid ! Garde-moi du café et du pain.' },
  ar: { name: 'Arabic', dir: 'rtl', clip: 'ar-qahwa', word: 'قهوة', rt: 'qahwa', bread: 'خبز', breadRt: 'khubz', city: 'cairo', destLon: 31.24, destLat: 30.04, speaker: 'Fenakhay', deep: 'أراك في مدريد! احجز لي القهوة والخبز.' },
};

const esc = (s) => String(s).replaceAll('&', '&amp;').replaceAll('<', '&lt;').replaceAll('>', '&gt;');

function scramble(from, to, t) {
  const k = clamp01(t);
  if (k <= 0.001) return from;
  if (k >= 0.999) return to;
  const halfBand = 0.15 * Math.sin(k * Math.PI);
  const n = Math.round(lerp(from.length, to.length, k));
  let out = '';
  for (let i = 0; i < n; i += 1) {
    const th = (i + 0.5) / Math.max(1, n);
    if (k >= th + halfBand) out += to[i] || '';
    else if (k <= th - halfBand) out += from[i] || '';
    else if ((to[i] || from[i]) === ' ') out += ' ';
    else out += HEX_POOL[(i * 7 + Math.floor(k * 23)) % HEX_POOL.length];
  }
  return out;
}

function syncFullBleedSvgFraming() {
  const isMob = window.innerWidth <= 768;
  const svg = document.querySelector('#slot-cafe > svg');
  if (svg) {
    svg.setAttribute('viewBox', isMob ? '0 0 864 1536' : '0 0 1440 810');
    svg.setAttribute('preserveAspectRatio', isMob ? 'xMidYMid meet' : 'xMidYMid slice');
  }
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

export function initFilm(clips = {}, stopPlayback = null) {
  const byId = (id) => document.getElementById(id);
  const runway = byId('film-runway'), stage = byId('film-stage');
  const capBox = byId('film-caption'), capTitle = byId('cap-title'), capSub = byId('cap-sub');
  const rail = document.querySelector('.film-rail'), railFill = byId('rail-fill');
  const dotBtns = [...document.querySelectorAll('[data-beat-jump]')];
  const langBtns = [...document.querySelectorAll('[data-film-lang]')];
  const langSwitch = byId('film-lang-switch');
  const scrollHint = byId('film-scroll-hint'), fab = byId('download-fab');

  const lyTitle = byId('ly-title'), lyCompose = byId('ly-compose'), pcMaya = byId('pc-maya');
  const senderBlockRig = byId('sender-block-rig');
  const carrierEnv = byId('carrier-env');
  const carrierEls = [1, 2, 3, 4].map((n) => byId(`carrier-g${n}`));
  const lyGlobe = byId('ly-globe'), globeFxSlot = byId('slot-globe-fx');
  const lyPortal = byId('ly-portal'), isoCityRig = byId('iso-city-rig'), homeRig = byId('portal-home-rig');

  const lyRoom = byId('ly-room'), roomBgWash = byId('room-bg-wash');
  const roomBackdrop = byId('room-backdrop'), profileRig = byId('profile-rig');
  const phoneDeck = byId('phone-deck'), pcDm = byId('pc-dm'), pcGroup = byId('pc-group');
  const pipCard = byId('f-pip-card'), pipWord = byId('f-pip-word'), pipMeta = byId('f-pip-meta');
  const pipSpeaker = byId('f-pip-speaker'), pipBtn = byId('f-pip-play'), tapRing = byId('f-tap-ring');

  const momTyped = byId('f-mom-typed'), momCaret = byId('f-mom-caret'), momSend = byId('f-mom-send'), momState = byId('f-mom-state');
  const recBubble = byId('f-rec-bubble'), recMode = byId('f-rec-mode'), recState = byId('f-rec-state'), reactChip = byId('f-react-chip');
  const modePills = byId('f-mode-pills'), holdBadge = byId('f-hold-badge');
  const modePillBtns = [...document.querySelectorAll('[data-imm-mode]')];
  const grpVn = byId('f-grp-vn'), grpPhoto = byId('f-grp-photo'), grpSend = byId('f-grp-send');
  const grpVnBars = [...document.querySelectorAll('.f-vn-bar')];

  const lyGroupIso = byId('ly-group-iso');
  const lyPhoto = byId('ly-photo'), photoWrap = byId('photo-imm-wrap');
  const lyFinale = byId('ly-finale'), cafeStage = byId('cafe-finale-stage'), slotCafe = byId('slot-cafe'), finaleCta = byId('finale-cta');

  const reduced = window.matchMedia?.('(prefers-reduced-motion: reduce)').matches;
  const zoomCanvases = createZoomCanvases({
    blockCanvas: byId('sender-block-canvas'),
    homeCanvas: byId('portal-home-canvas'),
    roomCanvas: byId('room-bg-canvas'),
    reduced,
  });
  const choreo = createChoreographer(zoomCanvases);
  const globeCanvas = byId('film-globe-canvas');
  const globe = new VipiGlobe(globeCanvas);
  const params = new URLSearchParams(location.search);
  const snap = params.get('snap') === '1';
  const lockedP = params.get('p') !== null ? clamp01(Number(params.get('p'))) : null;
  const cafeLoop = initCafeTagLoop({ cafeStage, slotCafe, reduced });

  let activeLang = 'ja';
  let routePlanner = createRoutePlanner();
  let activeRoute = routePlanner.buildRoute(activeLang);
  let targetP = lockedP !== null ? lockedP : 0;
  let smoothP = targetP;
  let lastBeat = -1;
  let lastMomKey = '';
  let lastRecKey = '';
  let lastScrollPhase = '';
  let manualMode = null;
  let manualHold = false;
  let globeLoaded = false;

  const syncRoute = () => {
    activeRoute = routePlanner.buildRoute(activeLang);
    window.__vipiGlobeRoute = activeRoute;
  };
  syncRoute();

  const shallowHtml = (cfg) => `See you in Madrid! Save me <span class="f-ruby"><small>${esc(cfg.rt)}</small><mark lang="${activeLang}" dir="${cfg.dir}">${esc(cfg.word)}</mark></span> and <span class="f-ruby"><small>${esc(cfg.breadRt)}</small><mark lang="${activeLang}" dir="${cfg.dir}">${esc(cfg.bread)}</mark></span>.`;

  const resize = () => {
    const gh = reduced ? (lyGlobe?.clientHeight || (window.innerWidth <= 768 ? 340 : 500)) : window.innerHeight;
    globe.resize(window.innerWidth, gh);
    syncFullBleedSvgFraming();
    cafeLoop.syncLayout?.();
  };
  resize();
  const mqDark = window.matchMedia?.('(prefers-color-scheme: dark)');
  if (mqDark) {
    globe.setDark(mqDark.matches);
    mqDark.addEventListener?.('change', (e) => {
      globe.setDark(e.matches);
      zoomCanvases.setDark(e.matches).then(() => render(smoothP));
      render(smoothP);
    });
  }

  function updateLangUI() {
    const cfg = LANGS[activeLang] || LANGS.ja;
    syncRoute();
    langBtns.forEach((b) => { const on = b.dataset.filmLang === activeLang; b.classList.toggle('is-active', on); b.setAttribute('aria-pressed', String(on)); });
    const rc = clips[cfg.clip];
    if (pipWord) { pipWord.textContent = cfg.word; pipWord.setAttribute('lang', activeLang); pipWord.setAttribute('dir', cfg.dir); }
    if (pipMeta) pipMeta.textContent = `${cfg.rt} — coffee`;
    if (pipSpeaker) pipSpeaker.textContent = `${cfg.name} · ${rc?.speaker || cfg.speaker}`;
    if (pipBtn) pipBtn.setAttribute('data-hear-clip', cfg.clip);
    lastMomKey = ''; lastRecKey = ''; lastBeat = -1; render(smoothP);
  }

  function captionFor(i) {
    const cfg = LANGS[activeLang] || LANGS.ja;
    const row = CAPTIONS[i] || ['', ''];
    if (capTitle) capTitle.textContent = row[0].replaceAll('{lang}', cfg.name);
    if (capSub) capSub.textContent = row[1].replaceAll('{lang}', cfg.name);
  }

  function render(p) {
    const cfg = LANGS[activeLang] || LANGS.ja;
    cafeLoop.onFilmProgress(p);
    if (reduced) {
      if (momTyped) { momTyped.textContent = MSG_TEXT; momTyped.parentElement?.removeAttribute('data-empty'); }
      if (momState) momState.textContent = 'Encrypted';
      if (recBubble) {
        const k = `sh-${activeLang}`;
        recBubble.classList.remove('is-cipher', 'is-unlocking', 'is-holding');
        recBubble.setAttribute('dir', 'ltr'); recBubble.style.textAlign = 'left';
        if (lastRecKey !== k) { lastRecKey = k; recBubble.innerHTML = shallowHtml(cfg); }
      }
      if (modePills) modePills.classList.add('is-shown');
      modePillBtns.forEach((b) => { const on = b.dataset.immMode === 'shallow'; b.classList.toggle('is-active', on); b.setAttribute('aria-pressed', String(on)); });
      if (holdBadge) holdBadge.classList.remove('is-visible');
      if (recMode) recMode.textContent = cfg.name;
      if (recState) recState.textContent = 'Decrypted only on this phone';
      lyFinale?.classList.add('is-active'); slotCafe?.classList.add('is-active');
      if (globeLoaded) {
        const rs = window.innerWidth <= 768 ? 1.95 : 1.55;
        globe.draw({
          lon: activeRoute.origin.lon, lat: activeRoute.origin.lat, radiusScale: rs, highlightWave: 1, arcProgress: 1,
          originCity: activeRoute.originId, targetCity: activeRoute.destId, groupOrigin: activeRoute.destId,
          groupTargets: activeRoute.groupTargets, extraArcPairs: activeRoute.extraLines,
          groupFanout: 0, extraLines: 0, diveT: 0, ascentT: 0,
        });
      }
      return;
    }
    const mobile = window.innerWidth <= 768;
    const vw = window.innerWidth || 1280;
    const vh = window.innerHeight || 720;
    const portrait = globe.isPortraitMobile();
    const maxPan = mobile ? 10 : 42;

    const { beat, u } = captionBeatOf(p);
    if (beat !== lastBeat) { lastBeat = beat; captionFor(beat); dotBtns.forEach((d, i) => d.classList.toggle('is-active', i === beat)); }
    if (capBox) {
      const capOp = beat === 0
        ? 0
        : beat === CAPTION_SPANS.length - 1
          ? chSeg(p, 14, 0.44, 0.60)
          : seg(u, 0.04, 0.14) * (1 - seg(u, 0.90, 0.99));
      capBox.style.opacity = capOp.toFixed(3);
      capBox.classList.toggle('is-finale', beat === CAPTION_SPANS.length - 1);
    }
    if (rail) {
      const railOp = seg(p, 0.008, 0.03) * (1 - chSeg(p, 14, 0.00, 0.14));
      rail.style.opacity = railOp.toFixed(3);
      rail.style.pointerEvents = railOp > 0.2 ? 'auto' : 'none';
    }
    if (railFill) railFill.style.transform = `scaleY(${p.toFixed(4)})`;
    if (scrollHint) scrollHint.style.opacity = String(clamp01(1 - p / ch(0.75)));
    const fabShown = p > ch(1.12) && p < ch(14.42);
    if (fab) fab.classList.toggle('is-shown', fabShown);
    if (langSwitch) {
      langSwitch.classList.toggle('has-fab', fabShown);
      langSwitch.classList.toggle('is-hidden-finale', p >= ch(14.38));
    }

    // === Globe state first (Phase 1: Ch 2–4 localized origin ascent + flight, Phase 2: Ch 11–12 pullback + worldwide fan-out + Madrid dive) ===
    const gs = computeGlobeState(globe, p, vw, vh, maxPan, cfg, activeRoute);
    const globeShown = gs.gVis && gs.gOp > 0.002;
    if (lyGlobe) lyGlobe.style.zIndex = '8';
    setClip(lyGlobe, 'none');
    showEl(lyGlobe, globeShown, globeShown ? gs.gOp : 0);
    if (globeShown) {
      if (globeCanvas) globeCanvas.style.transform = `translate3d(${gs.gPanX.toFixed(1)}px, ${gs.gPanY.toFixed(1)}px, 0)`;
      globe.draw({
        lon: gs.gLon, lat: gs.gLat, radiusScale: gs.gRScale, highlightWave: gs.gHl,
        arcProgress: gs.gArc, envReveal: gs.gEnvReveal, originCity: gs.originCity, targetCity: gs.targetCity,
        groupOrigin: gs.groupOrigin, groupTargets: gs.groupTargets, extraArcPairs: gs.extraArcPairs,
        diveCity: gs.diveCity, groupFanout: gs.gFan, extraLines: gs.gEx,
        diveT: gs.gDive, ascentT: gs.gAscent,
      });
    }
    choreo.globeFx(globeFxSlot, globeShown, gs.gRScale, globe.baseRadius() / 200, p, gs.gSweep, gs.gDir, gs.gFxFade, vh, portrait, gs.gPanX, gs.gPanY);

    // === Ch 0–2: Hero + Desk -> Brownstone Block Pullback + #carrier-env ===
    choreo.hero(lyTitle, p, vh);
    choreo.desk(lyCompose, pcMaya, senderBlockRig, carrierEnv, p, vw, vh, mobile, gs.nycAnchor);
    if (momTyped) {
      const momTextWrap = momTyped.parentElement;
      if (p < ch(1.06)) {
        lastMomKey = '';
        momTyped.textContent = '';
        momTextWrap?.setAttribute('data-empty', '1');
        momTextWrap?.classList.remove('is-immersion', 'is-locking', 'is-cipher');
      } else if (p < ch(1.38)) {
        lastMomKey = '';
        momTextWrap?.removeAttribute('data-empty');
        const typedN = Math.round(chSeg(p, 1, 0.06, 0.34) * MSG_TEXT.length);
        momTyped.textContent = p >= ch(1.34) ? MSG_TEXT : MSG_TEXT.slice(0, typedN);
        momTextWrap?.classList.remove('is-immersion', 'is-locking', 'is-cipher');
      } else if (p < ch(1.80)) {
        // Show live Shallow immersion preview right inside the composer BEFORE sending & encrypting!
        const mk = `mom-sh-${activeLang}`;
        momTextWrap?.removeAttribute('data-empty');
        if (lastMomKey !== mk) { lastMomKey = mk; momTyped.innerHTML = shallowHtml(cfg); }
        momTextWrap?.classList.add('is-immersion');
        momTextWrap?.classList.remove('is-locking', 'is-cipher');
      } else {
        lastMomKey = '';
        momTextWrap?.removeAttribute('data-empty');
        const encT = chSeg(p, 1, 0.80, 0.94);
        momTyped.textContent = scramble(MSG_TEXT, CIPHER, encT);
        momTextWrap?.classList.remove('is-immersion');
        momTextWrap?.classList.toggle('is-locking', encT > 0.02 && encT < 0.99);
        momTextWrap?.classList.toggle('is-cipher', encT >= 0.99);
      }
    }
    if (momCaret) momCaret.style.opacity = p < ch(1.34) ? '1' : '0';
    if (momSend) {
      const sendPress = chSeg(p, 1, 0.74, 0.82);
      momSend.classList.toggle('is-ready', p >= ch(1.34));
      momSend.style.transform = `scale(${(1 - 0.16 * Math.sin(sendPress * Math.PI)).toFixed(3)})`;
    }
    if (momState) momState.textContent = p < ch(1.34) ? 'Typing…' : p < ch(1.38) ? 'Ready to send' : p < ch(1.74) ? `${cfg.name} · Shallow immersion` : p < ch(1.80) ? 'Sending…' : p < ch(1.94) ? 'Encrypting…' : 'Encrypted';

    // === Ch 4–5 (Globe -> Townhouse -> Window) & reverse Ch 10–11 (Window -> Townhouse -> Globe) ===
    const portalRes = choreo.portal(lyPortal, isoCityRig, homeRig, lyRoom, p, vw, vh, mobile, gs.destAnchor);

    // === Ch 4.20–11.50: Room (bolted inside townhouse window during Ch 4-5 & Ch 10-11, exact mirror of Ch 2) ===
    const roomVis = p > ch(4.20) && p < ch(11.50);
    if (roomVis) {
      const roomShown = portalRes.active ? portalRes.roomOp > 0.004 : true;
      if (p >= ch(5.96) && p <= ch(10.66)) setClip(lyRoom, 'none');
      showEl(lyRoom, roomShown, roomShown ? 1 : 0, 'translate3d(0, 0px, 0) scale(1)');
      if (roomBgWash) {
        const washOp = portalRes.roomClipped ? 0 : seg(p, ch(5.90), ch(5.98)) * (1 - seg(p, ch(10.66), ch(10.74)));
        roomBgWash.style.opacity = washOp.toFixed(3);
      }
      const pipOpen = chSeg(p, 7, 0.14, 0.28) * (1 - chSeg(p, 7, 0.80, 0.94));
      const push = chSeg(p, 9, 0.26, 0.46);
      choreo.roomFx(roomBackdrop, profileRig, phoneDeck, p, vw, vh, pipOpen, mobile, portalRes);

      if (pcDm) { pcDm.style.transform = `translate3d(${(-push * 100).toFixed(1)}%, 0, 0)`; pcDm.style.opacity = '1'; }
      if (pcGroup) { pcGroup.style.transform = `translate3d(${((1 - push) * 100).toFixed(1)}%, 0, 0)`; pcGroup.style.opacity = '1'; }

      const pipSlide = mobile ? `translate3d(-50%, ${lerp(96, 0, pipOpen).toFixed(1)}px, 0)` : `translate3d(${lerp(132, 0, pipOpen).toFixed(1)}px, -50%, 0)`;
      showEl(pipCard, pipOpen > 0.02, Math.min(1, pipOpen * 1.5), pipSlide);
      if (tapRing) {
        const tp1 = chSeg(p, 7, 0.04, 0.16), tp2 = chSeg(p, 8, 0.00, 0.12);
        const sin1 = Math.sin(tp1 * Math.PI), sin2 = Math.sin(tp2 * Math.PI);
        tapRing.style.opacity = (Math.max(sin1, sin2) * 0.85).toFixed(3);
        tapRing.style.transform = `scale(${lerp(0.5, 1.85, sin2 >= sin1 ? tp2 : tp1).toFixed(2)})`;
      }

      if (recBubble) {
        const scrollPhase = p < ch(6.48) ? 'cipher' : p < ch(6.78) ? 'dec' : p < ch(7.06) ? 'en' : p < ch(8.08) ? 'sh' : p < ch(8.46) ? 'dp1' : p < ch(8.80) ? 'hold' : 'dp2';
        if (scrollPhase !== lastScrollPhase) { lastScrollPhase = scrollPhase; manualMode = null; }
        const inImm = p >= ch(7.06);
        if (modePills) modePills.classList.toggle('is-shown', inImm);
        if (!inImm) {
          if (holdBadge) holdBadge.classList.remove('is-visible');
          recBubble.classList.remove('is-holding');
          if (scrollPhase === 'cipher') {
            lastRecKey = 'cipher'; recBubble.textContent = CIPHER;
            recBubble.setAttribute('dir', 'ltr'); recBubble.style.textAlign = 'left';
            recBubble.classList.add('is-cipher'); recBubble.classList.remove('is-unlocking');
            if (recMode) recMode.textContent = 'Encrypted';
            if (recState) recState.textContent = 'Decrypted only on this phone';
          } else if (scrollPhase === 'dec') {
            const decT = chSeg(p, 6, 0.48, 0.78);
            lastRecKey = 'dec'; recBubble.textContent = scramble(CIPHER, MSG_TEXT, decT);
            recBubble.setAttribute('dir', 'ltr'); recBubble.style.textAlign = 'left';
            recBubble.classList.toggle('is-cipher', decT < 0.02);
            recBubble.classList.toggle('is-unlocking', decT >= 0.02 && decT < 0.99);
            if (recMode) recMode.textContent = 'Decrypting…';
            if (recState) recState.textContent = 'Decrypting on this phone…';
          } else {
            lastRecKey = 'en'; recBubble.textContent = MSG_TEXT;
            recBubble.setAttribute('dir', 'ltr'); recBubble.style.textAlign = 'left';
            recBubble.classList.remove('is-cipher', 'is-unlocking');
            if (recMode) recMode.textContent = 'Decrypted';
            if (recState) recState.textContent = 'Decrypted only on this phone';
          }
        } else {
          const autoDeep = p >= ch(8.08);
          const isDeep = manualMode ? manualMode === 'deep' : autoDeep;
          const isHolding = manualHold || (!manualMode && scrollPhase === 'hold');
          modePillBtns.forEach((b) => { const on = b.dataset.immMode === (isDeep ? 'deep' : 'shallow'); b.classList.toggle('is-active', on); b.setAttribute('aria-pressed', String(on)); });
          if (recMode) recMode.textContent = cfg.name;
          if (holdBadge) holdBadge.classList.toggle('is-visible', isHolding);
          recBubble.classList.remove('is-cipher', 'is-unlocking');
          recBubble.classList.toggle('is-holding', isHolding);
          if (isHolding) {
            const k = 'hold-en';
            recBubble.setAttribute('dir', 'ltr'); recBubble.style.textAlign = 'left';
            if (lastRecKey !== k) { lastRecKey = k; recBubble.textContent = MSG_TEXT; }
            if (recState) recState.textContent = 'Holding · Showing original message';
          } else if (!isDeep) {
            const k = `sh-${activeLang}`;
            recBubble.setAttribute('dir', 'ltr'); recBubble.style.textAlign = 'left';
            if (lastRecKey !== k) { lastRecKey = k; recBubble.innerHTML = shallowHtml(cfg); }
            if (recState) recState.textContent = 'Tap any highlighted word to hear it';
          } else {
            const k = `dp-${activeLang}`;
            recBubble.setAttribute('dir', cfg.dir); recBubble.style.textAlign = cfg.dir === 'rtl' ? 'right' : 'left';
            if (lastRecKey !== k) { lastRecKey = k; recBubble.innerHTML = `<mark lang="${activeLang}" dir="${cfg.dir}">${esc(cfg.deep)}</mark>`; }
            if (recState) recState.textContent = 'Press and hold message to see the original';
          }
        }
      }
      if (reactChip) reactChip.style.opacity = chSeg(p, 9, 0.06, 0.22).toFixed(3);
      if (grpVn) {
        const vp = chSeg(p, 9, 0.46, 0.60);
        grpVn.style.opacity = vp.toFixed(3); grpVn.style.transform = `translate3d(0, ${lerp(12, 0, vp).toFixed(1)}px, 0)`;
        grpVnBars.forEach((b, i) => { b.style.transform = `scaleY(${(0.3 + 0.7 * (0.5 + 0.5 * Math.sin(p * 44 + i * 0.9))).toFixed(2)})`; });
      }
      if (grpPhoto) { const ph = chSeg(p, 9, 0.60, 0.74); grpPhoto.style.opacity = ph.toFixed(3); grpPhoto.style.transform = `translate3d(0, ${lerp(24, 0, ph).toFixed(1)}px, 0)`; }
      if (grpSend) {
        const sPress = chSeg(p, 9, 0.80, 0.94);
        grpSend.classList.toggle('is-ready', p >= ch(9.78));
        grpSend.style.transform = `scale(${(1 - 0.14 * Math.sin(sPress * Math.PI)).toFixed(3)})`;
      }
    } else {
      setClip(lyRoom, 'none');
      showEl(lyRoom, false, 0, 'translate3d(0, 0px, 0) scale(1)');
      if (roomBgWash) roomBgWash.style.opacity = '0';
      showEl(roomBackdrop, false, 0); showEl(profileRig, false, 0); showEl(phoneDeck, false, 0); showEl(pipCard, false, 0);
      zoomCanvases.drawRoom({ vis: false, op: 0, vw, vh, mobile, anchorShiftX: 0, anchorShiftY: 0, camRot: 0, camZoom: 1, focusX: 0, focusY: 0 });
    }

    // === Ch 10–11 (4 persistent carriers -> NYC hub) -> Ch 13 (Photo) -> Ch 14 (Café Finale) ===
    choreo.groupCarriers(carrierEls, p, vw, vh, gs.hubAnchor);
    setClip(lyGroupIso, 'none');
    showEl(lyGroupIso, false, 0);
    const inCafeLoop = cafeLoop.getState().loopOffset > 0;
    choreo.flatlayToCafe(lyPhoto, photoWrap, lyFinale, cafeStage, slotCafe, finaleCta, p, vw, vh, mobile, gs.landAnchor, inCafeLoop);
  }

  dotBtns.forEach((btn) => btn.addEventListener('click', () => {
    const idx = Number(btn.dataset.beatJump);
    const span = Math.max(1, runway.offsetHeight - stage.offsetHeight);
    const pTarget = idx === 0 ? 0 : idx === BEATS.length - 1 ? 0.995 : BEATS[idx];
    window.scrollTo({ top: runway.getBoundingClientRect().top + window.scrollY + span * pTarget, behavior: snap ? 'auto' : 'smooth' });
  }));
  langBtns.forEach((b) => b.addEventListener('click', () => { stopPlayback?.(); activeLang = b.dataset.filmLang || 'ja'; updateLangUI(); }));
  modePillBtns.forEach((b) => b.addEventListener('click', () => { manualMode = b.dataset.immMode || null; lastRecKey = ''; render(smoothP); }));
  if (recBubble) {
    const startHold = () => { if (smoothP >= ch(7.06)) { manualHold = true; render(smoothP); } };
    const endHold = () => { if (manualHold) { manualHold = false; render(smoothP); } };
    recBubble.addEventListener('pointerdown', startHold);
    window.addEventListener('pointerup', endHold);
    window.addEventListener('pointercancel', endHold);
  }

  Promise.all([globe.load().then(() => { globeLoaded = true; routePlanner = createRoutePlanner(globe.hubs); }), zoomCanvases.load(), hydrateSceneSvgs()]).then(() => { choreo.resetCache(); cafeLoop.syncLayout?.(true); updateLangUI(); render(smoothP); });

  if (lockedP === null && !reduced && runway && stage) {
    let rafId = 0;
    const tick = () => {
      rafId = 0;
      smoothP = targetP;
      render(smoothP);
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
  const iosBtn = fab.querySelector('[data-fab-platform="ios"]');
  const androidBtn = fab.querySelector('[data-fab-platform="android"]');
  const qrBtn = fab.querySelector('[data-open-download]');
  if (isAndroid && iosBtn && androidBtn) {
    fab.insertBefore(androidBtn, iosBtn);
    androidBtn.classList.replace('fab-btn--secondary', 'fab-btn--primary');
    iosBtn.classList.replace('fab-btn--primary', 'fab-btn--secondary');
  }
  if ((isIOS || isAndroid) && qrBtn) {
    qrBtn.hidden = true;
  } else if (qrBtn) {
    qrBtn.addEventListener('click', () => { dialog?.showModal?.(); });
  }
  dialog?.querySelector('[data-dl-close]')?.addEventListener('click', () => dialog.close());
  dialog?.addEventListener('click', (e) => { if (e.target === dialog) dialog.close(); });
}
