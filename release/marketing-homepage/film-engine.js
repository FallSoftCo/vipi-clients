/* Master 15-Chapter Palindromic Scroll Film Engine — inline SVG loader + pure 1:1 scroll choreography */
import { VipiGlobe } from './globe-renderer.js?v=0f82ee176de9';
import { createRoutePlanner } from './globe-routes.js?v=99ae7c63bc28';
import { initCafeTagLoop } from './cafe-tag-loop.js?v=ec171931d106';
import { createZoomCanvases } from './zoom-canvas.js?v=f7d4cd862e9d';
import { createChoreographer, computeGlobeState, bindStoryTaps, BEATS, CAPTION_SPANS, captionBeatOf, ch, chSeg, clamp01, seg, lerp, showEl, setClip } from './scene-choreography.js?v=974e86cfe900';
import { IMM_CAPTIONS, HERO_SUB_TEMPLATE, buildImmHtml, applyImmStage, useNativeForBeat } from './caption-immersion.js?v=b4da2aca331d';

const MSG_TEXT = 'See you in Madrid! Save me coffee and bread.';
const CIPHER = '9f3a c10e 7b28 4d9c';
const HEX_POOL = '0123456789abcdef#%';

export const LANGS = {
  ja: { name: 'Japanese', dir: 'ltr', clip: 'ja-kohi', word: 'コーヒー', rt: 'kōhī', bread: 'パン', breadRt: 'pan', hasAltScript: true, city: 'tokyo', destLon: 139.7, destLat: 35.7, speaker: 'Fukujinzuke', deep: 'マドリードで会おうね！コーヒーとパンを取っておいて。', deepRt: 'Madorīdo de aou ne! Kōhī to pan o totte oite.' },
  es: { name: 'Spanish', dir: 'ltr', clip: 'es-cafe', word: 'café', rt: 'ca·fé', bread: 'pan', breadRt: 'pan', hasAltScript: false, city: 'madrid', destLon: -3.7, destLat: 40.4, speaker: 'AdrianAbdulBaha', deep: '¡Nos vemos en Madrid! Guárdame café y pan.', deepRt: '' },
  fr: { name: 'French', dir: 'ltr', clip: 'fr-cafe', word: 'café', rt: 'ka·fe', bread: 'pain', breadRt: 'pɛ̃', hasAltScript: false, city: 'paris', destLon: 2.35, destLat: 48.86, speaker: 'Benoît', deep: 'À bientôt à Madrid ! Garde-moi du café et du pain.', deepRt: '' },
  ar: { name: 'Arabic', dir: 'rtl', clip: 'ar-qahwa', word: 'قهوة', rt: 'qahwa', bread: 'خبز', breadRt: 'khubz', hasAltScript: true, city: 'cairo', destLon: 31.24, destLat: 30.04, speaker: 'Fenakhay', deep: 'أراك في مدريد! احجز لي القهوة والخبز.', deepRt: 'Arāka fī Madrīd! Iḥjiz lī al-qahwa wal-khubz.' },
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
  const runway = byId('film-runway'), stage = byId('film-stage'), heroSub = document.querySelector('.hero-sub');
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

  const momTyped = byId('f-mom-typed'), momMint = byId('f-mom-mint'), momCaret = byId('f-mom-caret'), momSend = byId('f-mom-send'), momState = byId('f-mom-state');
  const recBubble = byId('f-rec-bubble'), recInner = byId('f-rec-inner') || recBubble, recMint = byId('f-rec-mint');
  const dmThread = pcDm?.querySelector('.dm-thread'), dmCtxEls = pcDm ? [...pcDm.querySelectorAll('.chat-day-pill, .bubble-out-ctx')] : [];
  const recMode = byId('f-rec-mode'), recState = byId('f-rec-state'), reactChip = byId('f-react-chip');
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
  let lastBeat = -1, lastCapKey = '', forceImmAtP = -1;
  let lastMomKey = '';
  let lastRecKey = '';
  let lastScrollPhase = '';
  let manualMode = null;
  let manualScript = null;
  let manualHold = false;
  let globeLoaded = false;

  const syncRoute = () => {
    activeRoute = routePlanner.buildRoute(activeLang);
    window.__vipiGlobeRoute = activeRoute;
  };
  syncRoute();

  // Real Vipi immersion renders inline highlighted words (never stacked ruby above native script) and switches inline between transliteration & native script on double-tap.
  const shallowHtml = (cfg, native = true) => {
    const useNative = native || !cfg.hasAltScript;
    const w1 = useNative ? cfg.word : cfg.rt;
    const w2 = useNative ? cfg.bread : cfg.breadRt;
    const dir = useNative ? cfg.dir : 'ltr';
    return `See you in Madrid! Save me <mark class="imm-word" lang="${activeLang}" dir="${dir}">${esc(w1)}</mark> and <mark class="imm-word" lang="${activeLang}" dir="${dir}">${esc(w2)}</mark>.`;
  };
  const immPlain = (cfg, native = false) => {
    const useNative = native || !cfg.hasAltScript;
    return `See you in Madrid! Save me ${useNative ? cfg.word : cfg.rt} and ${useNative ? cfg.bread : cfg.breadRt}.`;
  };
  const wordMorphHtml = (orig, target, dir, idx) => `<span class="f-morph" data-ms="${idx}"><span class="f-morph-hl" aria-hidden="true"></span><span class="f-morph-orig">${esc(orig)}</span><span class="f-morph-new"><mark class="f-morph-mark imm-word" lang="${activeLang}" dir="${dir}">${esc(target)}</mark></span></span>`;
  const shallowMorphHtml = (cfg, fromTranslit = false, toNative = true) => {
    const dir = (toNative || !cfg.hasAltScript) ? cfg.dir : 'ltr';
    const o1 = fromTranslit && cfg.hasAltScript ? cfg.rt : 'coffee';
    const o2 = fromTranslit && cfg.hasAltScript ? cfg.breadRt : 'bread';
    const t1 = (toNative || !cfg.hasAltScript) ? cfg.word : cfg.rt;
    const t2 = (toNative || !cfg.hasAltScript) ? cfg.bread : cfg.breadRt;
    return `See you in Madrid! Save me ${wordMorphHtml(o1, t1, dir, 0)} and ${wordMorphHtml(o2, t2, dir, 1)}.`;
  };

  function applyShallowMorph(el, t, alreadyLit = false) {
    if (!el) return;
    const slots = el.querySelectorAll('[data-ms]');
    slots.forEach((slot, i) => {
      const w = i === 0 ? seg(t, 0.00, 0.62) : seg(t, 0.36, 0.98);
      const hlIn = alreadyLit ? 1 : seg(w, 0.00, 0.30);
      const hlOut = 1 - seg(w, 0.68, 0.88);
      const origOut = seg(w, 0.28, 0.50);
      const newIn = seg(w, 0.50, 0.84);
      const hl = slot.querySelector('.f-morph-hl');
      const orig = slot.querySelector('.f-morph-orig');
      const nw = slot.querySelector('.f-morph-new');
      if (hl) {
        hl.style.opacity = (hlIn * hlOut).toFixed(3);
        hl.style.transform = `scaleX(${lerp(0.06, 1.0, hlIn).toFixed(3)})`;
      }
      if (orig) {
        orig.classList.toggle('is-lit', hlIn > 0.35);
        orig.style.opacity = (1 - origOut).toFixed(3);
        orig.style.transform = `translate3d(0, ${lerp(0, -5, origOut).toFixed(1)}px, 0)`;
      }
      if (nw) {
        nw.style.opacity = newIn.toFixed(3);
        nw.style.transform = `translate3d(0, ${lerp(5, 0, newIn).toFixed(1)}px, 0) scale(${lerp(0.93, 1.0, newIn).toFixed(3)})`;
      }
    });
  }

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
    if (heroSub) heroSub.innerHTML = buildImmHtml(HERO_SUB_TEMPLATE, activeLang, cfg.name, false, cfg.dir);
    lastMomKey = ''; lastRecKey = ''; lastBeat = -1; lastCapKey = ''; render(smoothP);
  }
  function paintCaption(i) {
    const cfg = LANGS[activeLang] || LANGS.ja, key = `${i}-${activeLang}`;
    if (lastCapKey === key) return;
    lastCapKey = key;
    const row = IMM_CAPTIONS[i] || ['', ''], nat = useNativeForBeat(i, cfg.hasAltScript);
    if (capTitle) capTitle.innerHTML = buildImmHtml(row[0], activeLang, cfg.name, nat, cfg.dir);
    if (capSub) capSub.innerHTML = buildImmHtml(row[1], activeLang, cfg.name, nat, cfg.dir);
  }

  function render(p) {
    const cfg = LANGS[activeLang] || LANGS.ja;
    cafeLoop.onFilmProgress(p);
    if (reduced) {
      if (momTyped) { momTyped.textContent = MSG_TEXT; momTyped.parentElement?.removeAttribute('data-empty'); }
      if (momMint) momMint.style.opacity = '0';
      if (momState) momState.textContent = 'Encrypted';
      if (recBubble && recInner) {
        const k = `sh-${activeLang}`;
        recBubble.classList.remove('is-cipher', 'is-unlocking', 'is-holding');
        recBubble.style.transform = 'none';
        recBubble.setAttribute('dir', 'ltr'); recBubble.style.textAlign = 'left';
        recInner.style.opacity = '1'; recInner.style.transform = 'none';
        if (recMint) recMint.style.opacity = '1';
        if (lastRecKey !== k) { lastRecKey = k; recInner.innerHTML = shallowHtml(cfg); }
      }
      if (modePills) { modePills.classList.add('is-shown'); modePills.style.opacity = '1'; modePills.style.transform = 'none'; modePills.style.pointerEvents = 'auto'; }
      modePillBtns.forEach((b) => { const on = b.dataset.immMode === 'shallow'; b.classList.toggle('is-active', on); b.setAttribute('aria-pressed', String(on)); });
      if (holdBadge) { holdBadge.classList.remove('is-visible'); holdBadge.style.opacity = '0'; }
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
    if (forceImmAtP >= 0 && Math.abs(p - forceImmAtP) > 0.003) forceImmAtP = -1;
    const forceCap = forceImmAtP >= 0;
    if (beat !== lastBeat) { lastBeat = beat; dotBtns.forEach((d, i) => d.classList.toggle('is-active', i === beat)); }
    paintCaption(beat);
    if (heroSub) applyImmStage(heroSub, chSeg(p, 0, 0.06, 0.72), forceCap);
    if (capBox) {
      const isFinaleCap = beat === CAPTION_SPANS.length - 1;
      const capIn = isFinaleCap ? chSeg(p, 14, 0.50, 0.72) : seg(u, 0.00, 0.055);
      const capOut = isFinaleCap ? 0 : seg(u, 0.945, 1.00);
      const capOp = beat === 0 ? 0 : capIn * (1 - capOut);
      const capDy = beat === 0 ? 0 : lerp(5, 0, capIn) + lerp(0, -4, capOut);
      capBox.style.opacity = capOp.toFixed(3);
      capBox.style.transform = `translate3d(-50%, ${capDy.toFixed(1)}px, 0)`;
      capBox.classList.toggle('is-finale', isFinaleCap);
      if (beat > 0 && !isFinaleCap) applyImmStage(capBox, u, forceCap);
    }
    if (rail) {
      const railOp = seg(p, 0.008, 0.03) * (1 - chSeg(p, 14, 0.00, 0.14));
      rail.style.opacity = railOp.toFixed(3);
      rail.style.pointerEvents = railOp > 0.2 ? 'auto' : 'none';
    }
    if (railFill) railFill.style.transform = `scaleY(${p.toFixed(4)})`;
    if (scrollHint) { const op = clamp01(1 - p / ch(0.75)); scrollHint.style.opacity = String(op); scrollHint.style.pointerEvents = op > 0.2 ? 'auto' : 'none'; }
    const fabShown = p > ch(1.12) && p < ch(14.54);
    if (fab) fab.classList.toggle('is-shown', fabShown);
    if (langSwitch) {
      langSwitch.classList.toggle('has-fab', fabShown);
      langSwitch.classList.toggle('is-hidden-finale', p >= ch(14.50));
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
      const immMintOp = chSeg(p, 1, 0.37, 0.48) * (1 - chSeg(p, 1, 0.74, 0.82));
      if (momMint) momMint.style.opacity = immMintOp.toFixed(3);
      if (p < ch(1.06)) {
        lastMomKey = '';
        momTyped.textContent = '';
        momTextWrap?.setAttribute('data-empty', '1');
        momTextWrap?.classList.remove('is-immersion', 'is-locking', 'is-cipher');
      } else if (p < ch(1.37)) {
        lastMomKey = '';
        momTextWrap?.removeAttribute('data-empty');
        const typedN = Math.round(chSeg(p, 1, 0.06, 0.34) * MSG_TEXT.length);
        momTyped.textContent = p >= ch(1.34) ? MSG_TEXT : MSG_TEXT.slice(0, typedN);
        momTextWrap?.classList.remove('is-immersion', 'is-locking', 'is-cipher');
      } else if (p < ch(1.54)) {
        // Scroll-scrubbed word-by-word Shallow immersion morph into Vipi's real default (transliteration for non-Latin scripts)
        const mk = `mom-morph-${activeLang}`;
        momTextWrap?.removeAttribute('data-empty');
        if (lastMomKey !== mk) { lastMomKey = mk; momTyped.innerHTML = shallowMorphHtml(cfg, false, !cfg.hasAltScript); }
        applyShallowMorph(momTyped, chSeg(p, 1, 0.37, 0.54));
        momTextWrap?.classList.add('is-immersion');
        momTextWrap?.classList.remove('is-locking', 'is-cipher');
      } else if (p < ch(1.80)) {
        // Clean settled inline Shallow immersion hold (transliteration default for non-Latin scripts, matching real Vipi)
        const mk = `mom-sh-${activeLang}`;
        momTextWrap?.removeAttribute('data-empty');
        if (lastMomKey !== mk) { lastMomKey = mk; momTyped.innerHTML = shallowHtml(cfg, !cfg.hasAltScript); }
        momTextWrap?.classList.add('is-immersion');
        momTextWrap?.classList.remove('is-locking', 'is-cipher');
      } else {
        // Scramble directly from the visible immersed message -> CIPHER (zero snap-back to English!)
        lastMomKey = '';
        momTextWrap?.removeAttribute('data-empty');
        const encT = chSeg(p, 1, 0.80, 0.94);
        momTyped.textContent = scramble(immPlain(cfg, !cfg.hasAltScript), CIPHER, encT);
        momTextWrap?.classList.remove('is-immersion');
        momTextWrap?.classList.toggle('is-locking', encT > 0.02 && encT < 0.99);
        momTextWrap?.classList.toggle('is-cipher', encT >= 0.99);
      }
    }
    if (momCaret) { const bl = p < ch(1.32); momCaret.classList.toggle('is-blinking', bl); momCaret.style.opacity = bl ? '' : (1 - chSeg(p, 1, 0.32, 0.36)).toFixed(3); }
    if (momSend) {
      const sendPress = chSeg(p, 1, 0.74, 0.82);
      momSend.classList.toggle('is-ready', p >= ch(1.34));
      momSend.style.transform = `scale(${(1 - 0.16 * Math.sin(sendPress * Math.PI)).toFixed(3)})`;
    }
    if (momState) momState.textContent = p < ch(1.34) ? 'Typing…' : p < ch(1.37) ? 'Ready to send' : p < ch(1.53) ? `Translating to ${cfg.name}…` : p < ch(1.74) ? (cfg.hasAltScript ? `${cfg.name} · Shallow transliteration` : `${cfg.name} · Shallow immersion`) : p < ch(1.80) ? 'Sending…' : p < ch(1.94) ? 'Encrypting…' : 'Encrypted';

    // === Ch 4–5 (Globe -> Townhouse -> Window) & reverse Ch 10–11 (Window -> Townhouse -> Globe) ===
    const portalRes = choreo.portal(lyPortal, isoCityRig, homeRig, lyRoom, p, vw, vh, mobile, gs.destAnchor);

    // === Ch 4.20–11.50: Room (bolted inside townhouse window during Ch 4-5 & Ch 10-11, exact mirror of Ch 2) ===
    const roomVis = p > ch(4.20) && p < ch(11.50);
    if (roomVis) {
      const roomShown = portalRes.active ? portalRes.roomOp > 0.004 : true;
      if (p >= ch(5.96) && p <= ch(10.66)) setClip(lyRoom, 'none');
      showEl(lyRoom, roomShown, roomShown ? 1 : 0, 'translate3d(0, 0px, 0) scale(1)');
      if (roomBgWash) {
        const washOp = portalRes.roomClipped ? 0 : seg(p, ch(5.90), ch(5.98)) * (1 - seg(p, ch(10.62), ch(10.68)));
        roomBgWash.style.opacity = washOp.toFixed(3);
      }
      const pipOpen = chSeg(p, 7, 0.50, 0.60) * (1 - chSeg(p, 7, 0.88, 0.98));
      const push = chSeg(p, 9, 0.26, 0.46);
      choreo.roomFx(roomBackdrop, profileRig, phoneDeck, p, vw, vh, pipOpen, mobile, portalRes);

      if (pcDm) { pcDm.style.transform = `translate3d(${(-push * 100).toFixed(1)}%, 0, 0)`; pcDm.style.opacity = '1'; }
      if (pcGroup) { pcGroup.style.transform = `translate3d(${((1 - push) * 100).toFixed(1)}%, 0, 0)`; pcGroup.style.opacity = '1'; }
      if (dmThread) {
        const liftPx = mobile ? (vh < 700 ? -62 : -106) * pipOpen : 0;
        dmThread.style.transform = liftPx ? `translate3d(0, ${liftPx.toFixed(1)}px, 0)` : 'none';
      }
      dmCtxEls.forEach((el) => { el.style.opacity = mobile ? (1 - pipOpen).toFixed(3) : '1'; });

      const pipSlide = mobile ? `translate3d(-50%, ${lerp(64, 0, pipOpen).toFixed(1)}px, 0)` : `translate3d(${lerp(132, 0, pipOpen).toFixed(1)}px, -50%, 0)`;
      showEl(pipCard, pipOpen > 0.02, Math.min(1, pipOpen * 1.5), pipSlide);
      if (tapRing) {
        const tp1 = chSeg(p, 7, 0.04, 0.16), tp2 = chSeg(p, 8, 0.00, 0.12);
        const sin1 = Math.sin(tp1 * Math.PI), sin2 = Math.sin(tp2 * Math.PI);
        tapRing.style.opacity = (Math.max(sin1, sin2) * 0.85).toFixed(3);
        tapRing.style.transform = `scale(${lerp(0.5, 1.85, sin2 >= sin1 ? tp2 : tp1).toFixed(2)})`;
      }

      if (recBubble && recInner) {
        const scrollPhase = p < ch(6.48) ? 'cipher' : p < ch(6.78) ? 'dec' : p < ch(7.00) ? 'en' : p < ch(8.02) ? 'sh' : p < ch(8.56) ? 'dp1' : p < ch(8.92) ? 'hold' : 'dp2';
        if (scrollPhase !== lastScrollPhase) { lastScrollPhase = scrollPhase; manualMode = null; manualScript = null; }
        const pillsT = seg(p, ch(6.98), ch(7.12));
        if (modePills) {
          modePills.style.opacity = pillsT.toFixed(3);
          modePills.style.transform = `translate3d(${lerp(10, 0, pillsT).toFixed(1)}px, 0, 0)`;
          modePills.style.pointerEvents = pillsT > 0.5 ? 'auto' : 'none';
          modePills.classList.toggle('is-shown', pillsT > 0.5);
        }
        const inImm = p >= ch(7.00);
        if (!inImm) {
          if (holdBadge) { holdBadge.classList.remove('is-visible'); holdBadge.style.opacity = '0'; holdBadge.style.transform = 'translate3d(0, 6px, 0)'; }
          if (recMint) recMint.style.opacity = '0';
          recBubble.style.transform = 'none';
          recBubble.classList.remove('is-holding');
          recInner.style.opacity = '1';
          recInner.style.transform = 'none';
          if (scrollPhase === 'cipher') {
            lastRecKey = 'cipher'; recInner.textContent = CIPHER;
            recBubble.setAttribute('dir', 'ltr'); recBubble.style.textAlign = 'left';
            recBubble.classList.add('is-cipher'); recBubble.classList.remove('is-unlocking');
            if (recMode) recMode.textContent = 'Encrypted';
            if (recState) recState.textContent = 'Decrypted only on this phone';
          } else if (scrollPhase === 'dec') {
            const decT = chSeg(p, 6, 0.48, 0.78);
            lastRecKey = 'dec'; recInner.textContent = scramble(CIPHER, MSG_TEXT, decT);
            recBubble.setAttribute('dir', 'ltr'); recBubble.style.textAlign = 'left';
            recBubble.classList.toggle('is-cipher', decT < 0.02);
            recBubble.classList.toggle('is-unlocking', decT >= 0.02 && decT < 0.99);
            if (recMode) recMode.textContent = 'Decrypting…';
            if (recState) recState.textContent = 'Decrypting on this phone…';
          } else {
            lastRecKey = 'en'; recInner.textContent = MSG_TEXT;
            recBubble.setAttribute('dir', 'ltr'); recBubble.style.textAlign = 'left';
            recBubble.classList.remove('is-cipher', 'is-unlocking');
            if (recMode) recMode.textContent = 'Decrypted';
            if (recState) recState.textContent = 'Decrypted only on this phone';
          }
        } else {
          const shMorphT = chSeg(p, 7, 0.02, 0.18);
          const shScriptFlipT = cfg.hasAltScript ? chSeg(p, 7, 0.38, 0.50) : 1;
          const deepT = chSeg(p, 8, 0.02, 0.16);
          const dpScriptFlipT = cfg.hasAltScript ? chSeg(p, 8, 0.32, 0.44) : 1;
          const autoHoldT = chSeg(p, 8, 0.56, 0.64) * (1 - chSeg(p, 8, 0.82, 0.92));
          const holdT = manualHold ? 1 : (manualMode ? 0 : autoHoldT);
          const isDeep = manualMode ? manualMode === 'deep' : deepT >= 0.45;
          const autoNative = isDeep ? (dpScriptFlipT >= 0.45) : (shScriptFlipT >= 0.996);
          const useNative = manualScript !== null ? manualScript : autoNative;
          const isHolding = holdT > 0.5;
          const mintOp = chSeg(p, 7, 0.00, 0.16) * (1 - holdT);
          if (recMint) recMint.style.opacity = mintOp.toFixed(3);
          modePillBtns.forEach((b) => { const on = b.dataset.immMode === (isDeep ? 'deep' : 'shallow'); b.classList.toggle('is-active', on); b.setAttribute('aria-pressed', String(on)); });
          if (recMode) recMode.textContent = cfg.name;
          const showShFlip = !manualMode && manualScript === null && !isDeep && cfg.hasAltScript && shScriptFlipT > 0.04 && shScriptFlipT < 0.96;
          const showDpFlip = !manualMode && manualScript === null && isDeep && cfg.hasAltScript && dpScriptFlipT > 0.04 && dpScriptFlipT < 0.96 && holdT <= 0.004;
          const flipProgress = showDpFlip ? dpScriptFlipT : shScriptFlipT;
          const badgeOp = isHolding || holdT > 0.004 ? holdT : ((showShFlip || showDpFlip) ? Math.sin(flipProgress * Math.PI) : 0);
          if (holdBadge) {
            holdBadge.textContent = (showShFlip || showDpFlip) ? 'Double-tap · Native script' : 'Holding · Original';
            holdBadge.classList.toggle('is-visible', isHolding);
            holdBadge.style.opacity = badgeOp.toFixed(3);
            holdBadge.style.transform = `translate3d(0, ${lerp(6, 0, badgeOp).toFixed(1)}px, 0)`;
          }
          recBubble.classList.remove('is-cipher', 'is-unlocking');
          recBubble.classList.toggle('is-holding', isHolding);
          recBubble.style.transform = holdT > 0.004 ? `scale(${lerp(1, 0.982, holdT).toFixed(4)})` : 'none';

          const deepText = (!useNative && cfg.hasAltScript && cfg.deepRt) ? cfg.deepRt : cfg.deep;
          const deepDir = (!useNative && cfg.hasAltScript && cfg.deepRt) ? 'ltr' : cfg.dir;
          const markDeep = (txt, dir) => `<mark lang="${activeLang}" dir="${dir}">${esc(txt)}</mark>`;
          const paintRec = (k, content, plain, dir, op, dy, stText) => {
            recBubble.setAttribute('dir', dir);
            recBubble.style.textAlign = dir === 'rtl' ? 'right' : 'left';
            if (lastRecKey !== k) {
              lastRecKey = k;
              if (plain) recInner.textContent = content; else recInner.innerHTML = content;
            }
            recInner.style.opacity = op.toFixed(3);
            recInner.style.transform = Math.abs(dy) > 0.05 ? `translate3d(0, ${dy.toFixed(1)}px, 0)` : 'none';
            if (recState && stText !== undefined) recState.textContent = stText;
          };

          if (!manualMode && !manualHold && holdT > 0.004 && holdT < 0.996) {
            if (holdT < 0.45) {
              const uOut = seg(holdT, 0, 0.45);
              paintRec(`dp-${activeLang}-n`, markDeep(cfg.deep, cfg.dir), false, cfg.dir, 1 - uOut, lerp(0, 4, uOut), 'Press and hold message to see the original');
            } else {
              const uIn = seg(holdT, 0.45, 1);
              paintRec('hold-en', MSG_TEXT, true, 'ltr', uIn, lerp(-4, 0, uIn), 'Holding · Showing original message');
            }
          } else if (isHolding) {
            paintRec('hold-en', MSG_TEXT, true, 'ltr', 1, 0, 'Holding · Showing original message');
          } else if (!manualMode && deepT > 0.004 && deepT < 0.996) {
            if (deepT < 0.45) {
              const uOut = seg(deepT, 0, 0.45);
              paintRec(`sh-${activeLang}-n`, shallowHtml(cfg, true), false, 'ltr', 1 - uOut, lerp(0, -7, uOut), 'Switching to Deep immersion…');
            } else {
              const uIn = seg(deepT, 0.45, 1);
              const sTxt = cfg.hasAltScript && cfg.deepRt ? cfg.deepRt : cfg.deep;
              const sDir = cfg.hasAltScript && cfg.deepRt ? 'ltr' : cfg.dir;
              paintRec(`dp-${activeLang}-${cfg.hasAltScript ? 'r' : 'n'}`, markDeep(sTxt, sDir), false, sDir, uIn, lerp(7, 0, uIn), cfg.hasAltScript ? 'Deep transliteration · Double-tap for native script' : 'Press and hold message to see the original');
            }
          } else if (!manualMode && manualScript === null && isDeep && cfg.hasAltScript && dpScriptFlipT > 0.004 && dpScriptFlipT < 0.996) {
            if (dpScriptFlipT < 0.45) {
              const uOut = seg(dpScriptFlipT, 0, 0.45);
              paintRec(`dp-${activeLang}-r`, markDeep(cfg.deepRt, 'ltr'), false, 'ltr', 1 - uOut, lerp(0, -5, uOut), 'Switching to native script…');
            } else {
              const uIn = seg(dpScriptFlipT, 0.45, 1);
              paintRec(`dp-${activeLang}-n`, markDeep(cfg.deep, cfg.dir), false, cfg.dir, uIn, lerp(5, 0, uIn), 'Press and hold message to see the original');
            }
          } else if (!isDeep) {
            recBubble.setAttribute('dir', 'ltr'); recBubble.style.textAlign = 'left';
            recInner.style.opacity = '1'; recInner.style.transform = 'none';
            if (!manualMode && manualScript === null && shMorphT < 0.996) {
              const k = `rec-morph-tr-${activeLang}`;
              if (lastRecKey !== k) { lastRecKey = k; recInner.innerHTML = shallowMorphHtml(cfg, false, !cfg.hasAltScript); }
              applyShallowMorph(recInner, shMorphT, false);
              if (recState) recState.textContent = `Translating to ${cfg.name}…`;
            } else if (!manualMode && manualScript === null && cfg.hasAltScript && shScriptFlipT < 0.996) {
              if (shScriptFlipT <= 0.004) {
                paintRec(`sh-${activeLang}-r`, shallowHtml(cfg, false), false, 'ltr', 1, 0, 'Transliteration · Double-tap for native script');
              } else {
                const k = `rec-morph-nat-${activeLang}`;
                if (lastRecKey !== k) { lastRecKey = k; recInner.innerHTML = shallowMorphHtml(cfg, true, true); }
                applyShallowMorph(recInner, shScriptFlipT, true);
                if (recState) recState.textContent = 'Switching to native script…';
              }
            } else {
              paintRec(`sh-${activeLang}-${useNative ? 'n' : 'r'}`, shallowHtml(cfg, useNative), false, 'ltr', 1, 0, cfg.hasAltScript ? 'Tap to hear · Double-tap to switch script' : 'Tap any highlighted word to hear it');
            }
          } else {
            paintRec(`dp-${activeLang}-${useNative ? 'n' : 'r'}`, markDeep(deepText, deepDir), false, deepDir, 1, 0, (!useNative && cfg.hasAltScript) ? 'Deep transliteration · Double-tap for native script' : 'Press and hold message to see the original');
          }
        }
      }
      if (reactChip) {
        const rt = chSeg(p, 9, 0.06, 0.22);
        reactChip.style.opacity = rt.toFixed(3);
        reactChip.style.transform = `translate3d(0, ${lerp(7, 0, rt).toFixed(1)}px, 0) scale(${lerp(0.68, 1.0, rt).toFixed(3)})`;
      }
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

  let bypassCap = false;
  const jumpToP = (pTarget, immediate = false) => {
    if (!runway || !stage || reduced) return;
    bypassCap = immediate;
    window.scrollTo({ top: runway.getBoundingClientRect().top + window.scrollY + Math.max(1, runway.offsetHeight - stage.offsetHeight) * clamp01(pTarget), behavior: snap ? 'auto' : 'smooth' });
  };
  dotBtns.forEach((btn) => btn.addEventListener('click', () => {
    const idx = Number(btn.dataset.beatJump);
    jumpToP(idx === 0 ? 0 : idx === BEATS.length - 1 ? 0.995 : BEATS[idx], true);
  }));
  bindStoryTaps({ stage, scrollHint, composePill: byId('live-compose-pill'), dmComposer: byId('dm-composer-bar'), grpComposer: byId('grp-composer-bar'), recBubble, getP: () => Math.max(smoothP, targetP), jumpToP, onFinaleTap: () => cafeLoop.stepNext?.() });
  langBtns.forEach((b) => b.addEventListener('click', () => { stopPlayback?.(); activeLang = b.dataset.filmLang || 'ja'; forceImmAtP = smoothP; updateLangUI(); }));
  modePillBtns.forEach((b) => b.addEventListener('click', () => { manualMode = b.dataset.immMode || null; lastRecKey = ''; render(smoothP); }));
  if (recBubble) {
    const startHold = () => { if (smoothP >= ch(7.06)) { manualHold = true; render(smoothP); } };
    const endHold = () => { if (manualHold) { manualHold = false; render(smoothP); } };
    recBubble.addEventListener('pointerdown', startHold);
    recBubble.addEventListener('dblclick', () => { if (smoothP >= ch(7.00) && LANGS[activeLang]?.hasAltScript) { manualScript = manualScript === null ? false : !manualScript; lastRecKey = ''; render(smoothP); } });
    window.addEventListener('pointerup', endHold);
    window.addEventListener('pointercancel', endHold);
  }

  Promise.all([globe.load().then(() => { globeLoaded = true; routePlanner = createRoutePlanner(globe.hubs); }), zoomCanvases.load(), hydrateSceneSvgs()]).then(() => { choreo.resetCache(); cafeLoop.syncLayout?.(true); updateLangUI(); render(smoothP); });

  if (lockedP === null && !reduced && runway && stage) {
    // 1:1 direct control at normal speeds; linear velocity cap downward (0.062/s) and brisker upward catch-up (0.16/s).
    const MAX_DOWN_PER_SEC = 0.062, MAX_UP_PER_SEC = 0.16, rootEl = document.documentElement;
    let rafId = 0, lastNow = 0, topSettledAt = performance.now() - 800, ptrY = null, ptrTimer = 0;
    const syncPtr = (now) => {
      if (smoothP > 0.002) { topSettledAt = 0; clearTimeout(ptrTimer); ptrTimer = 0; rootEl.classList.add('no-ptr'); }
      else if (!topSettledAt) { topSettledAt = now; ptrTimer = setTimeout(() => { if (smoothP <= 0.002) rootEl.classList.remove('no-ptr'); }, 700); }
    };
    const tick = (now) => {
      rafId = 0;
      const dt = lastNow ? Math.min(0.05, Math.max(0.004, (now - lastNow) / 1000)) : 1 / 60;
      lastNow = now;
      const diff = targetP - smoothP, maxStep = (diff < 0 ? MAX_UP_PER_SEC : MAX_DOWN_PER_SEC) * dt;
      if (snap || bypassCap || Math.abs(diff) <= maxStep) { smoothP = targetP; bypassCap = false; } else smoothP += Math.sign(diff) * maxStep;
      syncPtr(now); render(smoothP);
      if (Math.abs(targetP - smoothP) > 1e-5) rafId = requestAnimationFrame(tick); else lastNow = 0;
    };
    const onScroll = () => {
      const span = Math.max(1, runway.offsetHeight - stage.offsetHeight);
      targetP = clamp01((window.scrollY - (runway.getBoundingClientRect().top + window.scrollY)) / span);
      if (!rafId) rafId = requestAnimationFrame(tick);
    };
    const clearPtr = () => { ptrY = null; };
    window.addEventListener('touchstart', (e) => { ptrY = e.touches.length === 1 ? e.touches[0].clientY : null; }, { passive: true });
    window.addEventListener('touchmove', (e) => {
      if (ptrY === null || e.touches.length !== 1) return;
      const y = e.touches[0].clientY, dy = y - ptrY; ptrY = y;
      if (dy > 0 && window.scrollY <= 2 && (smoothP > 0.002 || (topSettledAt && performance.now() - topSettledAt < 700)) && !document.querySelector('dialog[open]')) {
        e.preventDefault();
        if (smoothP > 0.002) { smoothP = Math.max(0, smoothP - dy / Math.max(1, stage.offsetHeight * 4)); syncPtr(performance.now()); render(smoothP); }
      }
    }, { passive: false });
    window.addEventListener('touchend', clearPtr, { passive: true });
    window.addEventListener('touchcancel', clearPtr, { passive: true });
    window.addEventListener('scroll', onScroll, { passive: true });
    window.addEventListener('resize', () => { resize(); bypassCap = true; onScroll(); }, { passive: true });
    bypassCap = true; onScroll();
  }
}

export function initDownloadFab() {
  const fab = document.getElementById('download-fab'), dialog = document.getElementById('download-dialog');
  if (!fab) return;
  const ua = navigator.userAgent || '', isIOS = /iPad|iPhone|iPod/i.test(ua) || (navigator.platform === 'MacIntel' && navigator.maxTouchPoints > 1), isAndroid = /Android/i.test(ua);
  const iosBtn = fab.querySelector('[data-fab-platform="ios"]'), androidBtn = fab.querySelector('[data-fab-platform="android"]'), qrBtn = fab.querySelector('[data-open-download]');
  if (isAndroid && iosBtn && androidBtn) { fab.insertBefore(androidBtn, iosBtn); androidBtn.classList.replace('fab-btn--secondary', 'fab-btn--primary'); iosBtn.classList.replace('fab-btn--primary', 'fab-btn--secondary'); }
  if ((isIOS || isAndroid) && qrBtn) qrBtn.hidden = true; else qrBtn?.addEventListener('click', () => dialog?.showModal?.());
  dialog?.querySelector('[data-dl-close]')?.addEventListener('click', () => dialog.close());
  dialog?.addEventListener('click', (e) => { if (e.target === dialog) dialog.close(); });
}
