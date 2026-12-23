/* Master 16-Chapter Scroll Film Engine — inline SVG scene loader + pure 1:1 scroll choreography */
import { VipiGlobe } from './globe-renderer.js?v=c968144ba5f6';
import { createChoreographer, computeGlobeState, BEATS, CAPTIONS, N_CH, ch, chOf, chSeg, clamp01, seg, lerp, logZoom, showEl, setClip } from './scene-choreography.js?v=a88a1dc53134';

const MSG_TEXT = 'Grabbing coffee and bread on my way.';
const CIPHER = '9f3a c10e 7b28 4d9c';
const HEX_POOL = '0123456789abcdef#%';

export const LANGS = {
  ja: { name: 'Japanese', dir: 'ltr', clip: 'ja-kohi', word: 'コーヒー', rt: 'kōhī', bread: 'パン', breadRt: 'pan', city: 'tokyo', destLon: 139.7, destLat: 35.7, speaker: 'Fukujinzuke', deep: 'コーヒーとパンを買って向かってるよ。' },
  es: { name: 'Spanish', dir: 'ltr', clip: 'es-cafe', word: 'café', rt: 'ca·fé', bread: 'pan', breadRt: 'pan', city: 'madrid', destLon: -3.7, destLat: 40.4, speaker: 'AdrianAbdulBaha', deep: 'Voy llevando café y pan de camino.' },
  fr: { name: 'French', dir: 'ltr', clip: 'fr-cafe', word: 'café', rt: 'ka·fe', bread: 'pain', breadRt: 'pɛ̃', city: 'paris', destLon: 2.35, destLat: 48.86, speaker: 'Benoît', deep: 'Je prends du café et du pain en chemin.' },
  ar: { name: 'Arabic', dir: 'rtl', clip: 'ar-qahwa', word: 'قهوة', rt: 'qahwa', bread: 'خبز', breadRt: 'khubz', city: 'cairo', destLon: 31.24, destLat: 30.04, speaker: 'Fenakhay', deep: 'سأحضر القهوة والخبز في طريقي.' },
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
  const mode = window.innerWidth <= 768 ? 'xMidYMid meet' : 'xMidYMid slice';
  const svg = document.querySelector('#slot-cafe > svg');
  if (svg) svg.setAttribute('preserveAspectRatio', mode);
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
  const scrollHint = byId('film-scroll-hint'), fab = byId('download-fab');

  const lyTitle = byId('ly-title'), lyCompose = byId('ly-compose'), pcMaya = byId('pc-maya');
  const senderBlockRig = byId('sender-block-rig');
  const lyGlobe = byId('ly-globe'), globeFxSlot = byId('slot-globe-fx');
  const lyPortal = byId('ly-portal'), isoCityRig = byId('iso-city-rig'), homeRig = byId('portal-home-rig');

  const lyRoom = byId('ly-room'), roomBgWash = byId('room-bg-wash');
  const roomBackdrop = byId('room-backdrop'), profileRig = byId('profile-rig');
  const phoneDeck = byId('phone-deck'), pcDm = byId('pc-dm'), pcGroup = byId('pc-group');
  const pipCard = byId('f-pip-card'), pipWord = byId('f-pip-word'), pipMeta = byId('f-pip-meta');
  const pipSpeaker = byId('f-pip-speaker'), pipBtn = byId('f-pip-play'), tapRing = byId('f-tap-ring');

  const momTyped = byId('f-mom-typed'), momCaret = byId('f-mom-caret'), momSend = byId('f-mom-send'), momState = byId('f-mom-state');
  const recBubble = byId('f-rec-bubble'), recMode = byId('f-rec-mode'), recState = byId('f-rec-state'), reactChip = byId('f-react-chip');
  const grpVn = byId('f-grp-vn'), grpPhoto = byId('f-grp-photo'), grpSend = byId('f-grp-send');
  const grpVnBars = [...document.querySelectorAll('.f-vn-bar')];

  const lyGroupIso = byId('ly-group-iso'), groupIsoSlot = byId('slot-group-iso');
  const lyPhoto = byId('ly-photo'), photoWrap = byId('photo-imm-wrap');
  const lyFinale = byId('ly-finale'), slotCafe = byId('slot-cafe'), finaleCta = byId('finale-cta');

  const choreo = createChoreographer();
  const globeCanvas = byId('film-globe-canvas');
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
  let globeLoaded = false;

  const shallowHtml = (cfg) => `Grabbing <span class="f-ruby"><small>${esc(cfg.rt)}</small><mark lang="${activeLang}" dir="${cfg.dir}">${esc(cfg.word)}</mark></span> and <span class="f-ruby"><small>${esc(cfg.breadRt)}</small><mark lang="${activeLang}" dir="${cfg.dir}">${esc(cfg.bread)}</mark></span> on my way.`;

  const resize = () => {
    const gh = reduced ? (lyGlobe?.clientHeight || (window.innerWidth <= 768 ? 340 : 500)) : window.innerHeight;
    globe.resize(window.innerWidth, gh);
    syncFullBleedSvgFraming();
  };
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

  function captionFor(i) {
    const row = CAPTIONS[i] || ['', ''];
    if (capTitle) capTitle.textContent = row[0];
    if (capSub) capSub.textContent = row[1];
  }

  function render(p) {
    const cfg = LANGS[activeLang] || LANGS.ja;
    if (reduced) {
      if (momTyped) { momTyped.textContent = MSG_TEXT; momTyped.parentElement?.removeAttribute('data-empty'); }
      if (momState) momState.textContent = 'Locked before leaving phone';
      if (recBubble) {
        const k = `sh-${activeLang}`;
        recBubble.classList.remove('is-cipher', 'is-unlocking');
        recBubble.setAttribute('dir', 'ltr'); recBubble.style.textAlign = 'left';
        if (lastRecKey !== k) { lastRecKey = k; recBubble.innerHTML = shallowHtml(cfg); }
      }
      if (recMode) recMode.textContent = `${cfg.name} · Shallow`;
      if (recState) recState.textContent = 'Unlocked on this phone';
      lyFinale?.classList.add('is-active'); slotCafe?.classList.add('is-active');
      if (globeLoaded) {
        const rs = window.innerWidth <= 768 ? 1.95 : 1.55;
        globe.draw({ lon: -15, lat: 28, radiusScale: rs, highlightWave: 1, arcProgress: 1, targetCity: cfg.city, groupFanout: 0, extraLines: 0, diveT: 0, ascentT: 0 });
      }
      return;
    }
    const mobile = window.innerWidth <= 768;
    const vw = window.innerWidth || 1280;
    const vh = window.innerHeight || 720;
    const portrait = globe.isPortraitMobile();
    const maxPan = mobile ? 10 : 42;

    const { beat, u } = chOf(p);
    if (beat !== lastBeat) { lastBeat = beat; captionFor(beat); dotBtns.forEach((d, i) => d.classList.toggle('is-active', i === beat)); }
    if (capBox) {
      const capOp = beat === 0 || beat === N_CH - 1 ? 0 : seg(u, 0.05, 0.14) * (1 - seg(u, 0.91, 0.99));
      capBox.style.opacity = capOp.toFixed(3);
    }
    if (rail) {
      const railOp = seg(p, 0.008, 0.03) * (1 - chSeg(p, 15, 0.00, 0.14));
      rail.style.opacity = railOp.toFixed(3);
      rail.style.pointerEvents = railOp > 0.2 ? 'auto' : 'none';
    }
    if (railFill) railFill.style.transform = `scaleY(${p.toFixed(4)})`;
    if (scrollHint) scrollHint.style.opacity = String(clamp01(1 - p / ch(0.75)));
    if (fab) fab.classList.toggle('is-shown', p > ch(1.50) && p < ch(14.92));

    // === Globe state first (Ch 2–4 NYC ascent + flight, Ch 12–13 fan-out + Madrid dive) ===
    const gs = computeGlobeState(p, cfg, globe, vw, maxPan);
    if (lyGlobe) lyGlobe.style.zIndex = gs.gPhase1 ? '8' : '10';
    setClip(lyGlobe, 'none');
    showEl(lyGlobe, gs.gVis, gs.gVis ? gs.gOp : 0);
    if (gs.gVis) {
      if (globeCanvas) globeCanvas.style.transform = `translate3d(${gs.gPanX.toFixed(1)}px, ${gs.gPanY.toFixed(1)}px, 0)`;
      globe.draw({
        lon: gs.gLon, lat: gs.gLat, radiusScale: gs.gRScale, highlightWave: gs.gHl,
        arcProgress: gs.gArc, targetCity: cfg.city, groupFanout: gs.gFan, extraLines: gs.gEx,
        diveT: gs.gDive, ascentT: gs.gAscent,
      });
    }
    choreo.globeFx(globeFxSlot, gs.gVis, gs.gRScale, globe.baseRadius() / 200, p, gs.gSweep, gs.gDir, gs.gFxFade, vh, portrait, gs.gPanX, gs.gPanY);

    // === Ch 0–2: Hero + Desk -> Brownstone Block Pullback ===
    choreo.hero(lyTitle, p, vh);
    choreo.desk(lyCompose, pcMaya, senderBlockRig, p, vw, vh, mobile, gs.nycAnchor);
    if (momTyped) {
      const momTextWrap = momTyped.parentElement;
      if (p < ch(1.10)) {
        momTyped.textContent = '';
        momTextWrap?.setAttribute('data-empty', '1');
        momTextWrap?.classList.remove('is-locking', 'is-cipher');
      } else if (p < ch(1.52)) {
        momTextWrap?.removeAttribute('data-empty');
        const typedN = Math.round(chSeg(p, 1, 0.10, 0.44) * MSG_TEXT.length);
        momTyped.textContent = p >= ch(1.44) ? MSG_TEXT : MSG_TEXT.slice(0, typedN);
        momTextWrap?.classList.remove('is-locking', 'is-cipher');
      } else {
        momTextWrap?.removeAttribute('data-empty');
        const encT = chSeg(p, 1, 0.52, 0.78);
        momTyped.textContent = scramble(MSG_TEXT, CIPHER, encT);
        momTextWrap?.classList.toggle('is-locking', encT > 0.02 && encT < 0.99);
        momTextWrap?.classList.toggle('is-cipher', encT >= 0.99);
      }
    }
    if (momCaret) momCaret.style.opacity = p < ch(1.44) ? '1' : '0';
    if (momSend) {
      const sendPress = chSeg(p, 1, 0.44, 0.54);
      momSend.classList.toggle('is-ready', p >= ch(1.44));
      momSend.style.transform = `scale(${(1 - 0.16 * Math.sin(sendPress * Math.PI)).toFixed(3)})`;
    }
    if (momState) momState.textContent = p < ch(1.44) ? 'Typing in English' : p < ch(1.52) ? 'Sending…' : p < ch(1.78) ? 'Scrambling on your phone…' : 'Locked before leaving phone';

    // === Ch 4 (City) -> Ch 5 (Scale-matched Townhouse) -> Ch 6 (Window zoom) ===
    choreo.portal(lyPortal, isoCityRig, homeRig, p, vw, vh, mobile, gs.destAnchor);

    // === Ch 6 (Decrypt) -> Ch 7 (Shallow/Deep + Voice) -> Ch 8 (Brain) -> Ch 9–10 (Group Chat) -> Ch 11 (Centered pullback) ===
    const roomVis = p > ch(6.04) && p < ch(11.38);
    if (roomVis) {
      const pullBack = chSeg(p, 11, 0.00, 0.36);
      setClip(lyRoom, 'none');
      showEl(lyRoom, true, 1 - seg(pullBack, 0.0, 0.72), `translate3d(0, 0px, 0) scale(${logZoom(1.0, 0.68, pullBack).toFixed(3)})`);
      if (roomBgWash) roomBgWash.style.opacity = chSeg(p, 6, 0.06, 0.30).toFixed(3);
      const phoneIn = chSeg(p, 6, 0.24, 0.40);
      const dollyOut = chSeg(p, 8, 0.00, 0.38) * (1 - chSeg(p, 9, 0.00, 0.28));
      const pipOpen = chSeg(p, 7, 0.08, 0.24) * (1 - chSeg(p, 7, 0.46, 0.58));
      const push = chSeg(p, 9, 0.54, 0.84);
      const [handX, handY] = choreo.roomFx(roomBackdrop, profileRig, p, vw, vh, pipOpen, dollyOut, mobile);

      const shortMob = mobile && vh < 720;
      const baseX = mobile ? 0 : lerp(0, -184, pipOpen);
      const baseY = mobile ? lerp(0, shortMob ? -112 : -154, pipOpen) : 0;
      const pipScale = mobile ? lerp(1.0, shortMob ? 0.74 : 0.78, pipOpen) : lerp(1.0, 0.88, pipOpen);
      const dX = lerp(baseX, handX, dollyOut);
      const dY = lerp(baseY, handY, dollyOut) + lerp(28, 0, phoneIn);
      const dS = lerp(0.76, 1.0, phoneIn) * pipScale * logZoom(1.0, 0.14, dollyOut);
      showEl(phoneDeck, phoneIn > 0.02 && dollyOut < 0.35, phoneIn * (1 - seg(dollyOut, 0.06, 0.34)), `translate3d(calc(-50% + ${dX.toFixed(1)}px), calc(-50% + ${dY.toFixed(1)}px), 0) scale(${dS.toFixed(3)})`);

      if (pcDm) { pcDm.style.transform = `translate3d(${(-push * 100).toFixed(1)}%, 0, 0)`; pcDm.style.opacity = '1'; }
      if (pcGroup) { pcGroup.style.transform = `translate3d(${((1 - push) * 100).toFixed(1)}%, 0, 0)`; pcGroup.style.opacity = '1'; }

      const pipSlide = mobile ? `translate3d(-50%, ${lerp(96, 0, pipOpen).toFixed(1)}px, 0)` : `translate3d(${lerp(132, 0, pipOpen).toFixed(1)}px, -50%, 0)`;
      showEl(pipCard, pipOpen > 0.02, Math.min(1, pipOpen * 1.5), pipSlide);
      if (tapRing) {
        const tp1 = chSeg(p, 7, 0.00, 0.10), tp2 = chSeg(p, 7, 0.46, 0.58);
        const sin1 = Math.sin(tp1 * Math.PI), sin2 = Math.sin(tp2 * Math.PI);
        tapRing.style.opacity = (Math.max(sin1, sin2) * 0.85).toFixed(3);
        tapRing.style.transform = `scale(${lerp(0.5, 1.85, sin2 >= sin1 ? tp2 : tp1).toFixed(2)})`;
      }

      if (recBubble) {
        if (p < ch(6.48)) {
          lastRecKey = 'cipher'; recBubble.textContent = CIPHER;
          recBubble.setAttribute('dir', 'ltr'); recBubble.style.textAlign = 'left';
          recBubble.classList.add('is-cipher'); recBubble.classList.remove('is-unlocking');
          if (recMode) recMode.textContent = 'Locked copy arrived';
          if (recState) recState.textContent = 'Unreadable until unlocked';
        } else if (p < ch(6.78)) {
          const decT = chSeg(p, 6, 0.48, 0.78);
          lastRecKey = 'dec'; recBubble.textContent = scramble(CIPHER, MSG_TEXT, decT);
          recBubble.setAttribute('dir', 'ltr'); recBubble.style.textAlign = 'left';
          recBubble.classList.toggle('is-cipher', decT < 0.02);
          recBubble.classList.toggle('is-unlocking', decT >= 0.02 && decT < 0.99);
          if (recMode) recMode.textContent = 'Unlocking on phone…';
          if (recState) recState.textContent = `Turning back into plain words (${Math.min(99, Math.round(decT * 100))}%)`;
        } else if (p < ch(7.08)) {
          lastRecKey = 'en'; recBubble.textContent = MSG_TEXT;
          recBubble.setAttribute('dir', 'ltr'); recBubble.style.textAlign = 'left';
          recBubble.classList.remove('is-cipher', 'is-unlocking');
          if (recMode) recMode.textContent = 'Unlocked privately';
          if (recState) recState.textContent = 'Only visible on this phone';
        } else if (p < ch(7.54)) {
          const k = `sh-${activeLang}`; recBubble.classList.remove('is-cipher', 'is-unlocking');
          recBubble.setAttribute('dir', 'ltr'); recBubble.style.textAlign = 'left';
          if (lastRecKey !== k) { lastRecKey = k; recBubble.innerHTML = shallowHtml(cfg); }
          if (recMode) recMode.textContent = `${cfg.name} · Shallow`;
          if (recState) recState.textContent = 'Key words swap inside your chat';
        } else {
          const k = `dp-${activeLang}`; recBubble.classList.remove('is-cipher', 'is-unlocking');
          recBubble.setAttribute('dir', cfg.dir); recBubble.style.textAlign = cfg.dir === 'rtl' ? 'right' : 'left';
          if (lastRecKey !== k) { lastRecKey = k; recBubble.innerHTML = `<mark lang="${activeLang}" dir="${cfg.dir}">${esc(cfg.deep)}</mark>`; }
          if (recMode) recMode.textContent = `${cfg.name} · Deep`;
          if (recState) recState.textContent = 'Hold any message to read the original';
        }
      }
      if (reactChip) reactChip.style.opacity = chSeg(p, 9, 0.26, 0.42).toFixed(3);
      if (grpVn) {
        const vp = chSeg(p, 10, 0.08, 0.26);
        grpVn.style.opacity = vp.toFixed(3); grpVn.style.transform = `translate3d(0, ${lerp(12, 0, vp).toFixed(1)}px, 0)`;
        grpVnBars.forEach((b, i) => { b.style.transform = `scaleY(${(0.3 + 0.7 * (0.5 + 0.5 * Math.sin(p * 44 + i * 0.9))).toFixed(2)})`; });
      }
      if (grpPhoto) { const ph = chSeg(p, 10, 0.30, 0.48); grpPhoto.style.opacity = ph.toFixed(3); grpPhoto.style.transform = `translate3d(0, ${lerp(24, 0, ph).toFixed(1)}px, 0)`; }
      if (grpSend) {
        const sPress = chSeg(p, 10, 0.72, 0.88);
        grpSend.classList.toggle('is-ready', p >= ch(10.68));
        grpSend.style.transform = `scale(${(1 - 0.14 * Math.sin(sPress * Math.PI)).toFixed(3)})`;
      }
    } else {
      setClip(lyRoom, 'none'); showEl(lyRoom, false, 0, 'translate3d(0, 0px, 0) scale(1)');
      if (roomBgWash) roomBgWash.style.opacity = '0';
      showEl(roomBackdrop, false, 0); showEl(profileRig, false, 0); showEl(phoneDeck, false, 0); showEl(pipCard, false, 0);
    }

    // === Ch 11 (Radial Hub) -> Ch 12–13 (Globe Fan-Out + Madrid Dive) -> Ch 14 (Photo) -> Ch 15 (Café Finale) ===
    choreo.groupIso(lyGroupIso, groupIsoSlot, p, vw, vh, mobile, gs.hubAnchor);
    choreo.flatlay(lyPhoto, photoWrap, p, vw, vh, mobile, gs.landAnchor);
    choreo.finale(lyFinale, slotCafe, finaleCta, p);
  }

  dotBtns.forEach((btn) => btn.addEventListener('click', () => {
    const idx = Number(btn.dataset.beatJump);
    const span = Math.max(1, runway.offsetHeight - stage.offsetHeight);
    const pTarget = idx === 0 ? 0 : idx === BEATS.length - 1 ? 0.995 : BEATS[idx];
    window.scrollTo({ top: runway.getBoundingClientRect().top + window.scrollY + span * pTarget, behavior: snap ? 'auto' : 'smooth' });
  }));
  langBtns.forEach((b) => b.addEventListener('click', () => { stopPlayback?.(); activeLang = b.dataset.filmLang || 'ja'; updateLangUI(); }));

  Promise.all([globe.load().then(() => { globeLoaded = true; }), hydrateSceneSvgs()]).then(() => { choreo.resetCache(); updateLangUI(); render(smoothP); });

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
