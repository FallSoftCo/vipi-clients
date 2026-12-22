/* Unified 3D Isometric Camera Engine — continuous one-take transitions, real bezels & shared tabletop */
import { VipiGlobe } from './globe-renderer.js?v=91d819d788e5';

const clamp01 = (v) => (v < 0 ? 0 : v > 1 ? 1 : v);
const seg = (p, a, b) => clamp01((p - a) / Math.max(0.0001, b - a));
const easeIO = (t) => (t < 0.5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2);
const lerp = (a, b, t) => a + (b - a) * t;
const logZoom = (s0, s1, t) => s0 * Math.pow(s1 / s0, clamp01(t));

const MSG_TEXT = 'Grabbing coffee and bread on my way.';
const CIPHER = '9f3a c10e 7b28 4d9c';
const HEX_POOL = '0123456789abcdef#%';

export const LANGS = {
  ja: { name: 'Japanese', dir: 'ltr', clip: 'ja-kohi', word: 'コーヒー', rt: 'kōhī', bread: 'パン', breadRt: 'pan', city: 'tokyo', destLon: 139.7, destLat: 35.7, speaker: 'Fukujinzuke', deep: 'コーヒーとパンを買って向かってるよ。' },
  es: { name: 'Spanish', dir: 'ltr', clip: 'es-cafe', word: 'café', rt: 'ca·fé', bread: 'pan', breadRt: 'pan', city: 'madrid', destLon: -3.7, destLat: 40.4, speaker: 'AdrianAbdulBaha', deep: 'Voy llevando café y pan de camino.' },
  fr: { name: 'French', dir: 'ltr', clip: 'fr-cafe', word: 'café', rt: 'ka·fe', bread: 'pain', breadRt: 'pɛ̃', city: 'paris', destLon: 2.35, destLat: 48.86, speaker: 'Benoît', deep: 'Je prends du café et du pain en chemin.' },
  ar: { name: 'Arabic', dir: 'rtl', clip: 'ar-qahwa', word: 'قهوة', rt: 'qahwa', bread: 'خبز', breadRt: 'khubz', city: 'cairo', destLon: 31.24, destLat: 30.04, speaker: 'Fenakhay', deep: 'سأحضر القهوة والخبز في طريقي.' },
};

const BEATS = [0.00, 0.10, 0.20, 0.28, 0.37, 0.47, 0.56, 0.65, 0.72, 0.78, 0.85, 0.91, 1.00];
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

function showEl(el, vis, op, tf) {
  if (!el) return;
  el.style.visibility = vis ? 'visible' : 'hidden';
  el.style.opacity = clamp01(op).toFixed(3);
  el.style.pointerEvents = vis && op > 0.5 ? 'auto' : 'none';
  if (tf !== undefined) el.style.transform = tf;
}

export function initFilm(clips = {}) {
  const runway = document.getElementById('film-runway');
  const stage = document.getElementById('film-stage');
  const capBox = document.getElementById('film-caption');
  const capTitle = document.getElementById('cap-title');
  const capSub = document.getElementById('cap-sub');
  const railFill = document.getElementById('rail-fill');
  const dotBtns = [...document.querySelectorAll('[data-beat-jump]')];
  const langBtns = [...document.querySelectorAll('[data-film-lang]')];
  const scrollHint = document.getElementById('film-scroll-hint');
  const fab = document.getElementById('download-fab');

  const lyTitle = document.getElementById('ly-title');
  const lyCompose = document.getElementById('ly-compose');
  const pcMaya = document.getElementById('pc-maya');
  const flyCipher = document.getElementById('flying-cipher');
  const lyGlobe = document.getElementById('ly-globe');
  const lyPortal = document.getElementById('ly-portal');
  const isoCityRig = document.getElementById('iso-city-rig');
  const pCity = document.getElementById('p-city');
  const homeRig = document.getElementById('portal-home-rig');
  const pHome = document.getElementById('p-home');
  const winL = document.getElementById('win-wing-l');
  const winR = document.getElementById('win-wing-r');

  const lyRoom = document.getElementById('ly-room');
  const roomWall = document.getElementById('room-wall');
  const roomFloor = document.getElementById('room-floor');
  const profileRig = document.getElementById('profile-rig');
  const brainHalo = document.getElementById('brain-halo-grp');
  const brainSolid = document.getElementById('brain-profile-solid');
  const brainSparks = document.getElementById('brain-sparks');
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

  const lyPF = document.getElementById('ly-photo-finale');
  const photoWrap = document.getElementById('photo-imm-wrap');
  const photoFrame = document.getElementById('main-photo-frame');
  const photoLabels = document.getElementById('photo-labels-3d');
  const photoSide = document.getElementById('photo-side');
  const photoTags = [...document.querySelectorAll('.f-obj-box, .f-obj-tag')];
  const finaleGather = document.getElementById('finale-gather');
  const tableShadow = document.getElementById('table-shadow');
  const finaleCta = document.getElementById('finale-cta');
  const friends = [...document.querySelectorAll('.g-friend')];

  const globe = new VipiGlobe(document.getElementById('film-globe-canvas'));
  const params = new URLSearchParams(location.search);
  const snap = params.get('snap') === '1';
  const lockedP = params.get('p') !== null ? clamp01(Number(params.get('p'))) : null;
  const reduced = window.matchMedia?.('(prefers-reduced-motion: reduce)').matches;

  let activeLang = 'ja';
  let targetP = lockedP !== null ? lockedP : 0;
  let smoothP = targetP;
  let lastBeat = -1;
  let lastRecKey = '';

  const resize = () => globe.resize(window.innerWidth, window.innerHeight);
  resize();
  const mqDark = window.matchMedia?.('(prefers-color-scheme: dark)');
  if (mqDark) { globe.setDark(mqDark.matches); mqDark.addEventListener?.('change', (e) => { globe.setDark(e.matches); render(smoothP); }); }
  globe.load().then(() => render(smoothP));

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
      ['Write in your own language.', 'Your friends never have to switch.'],
      ['One messenger. 55 languages.', 'Every highlighted country has speakers on Vipi.'],
      ['Locked before it leaves.', 'Only scrambled ciphertext crosses our servers.'],
      ['Diving straight home.', 'From region to city, straight through your friend’s window.'],
      [`Translated into ${cfg.name}.`, 'Shallow swaps words. Deep translates the whole message.'],
      ['Hear real native voices.', 'Tap any word to hear it at normal or 0.7× speed.'],
      ['Words stick in context.', 'You acquire a language from chats you care about.'],
      ['React, reply, join the group.', 'Everyone reads each message in the language they chose.'],
      ['Voice notes and photos.', 'Record a clip or attach a photo to share with the group.'],
      ['Encrypted separately for everyone.', 'Pulsing copies travel to each friend across the world.'],
      ['Tap what you see.', 'Learn words straight from photos, menus, and signs.'],
      ['', ''],
    ];
    if (capTitle) capTitle.textContent = rows[i][0];
    if (capSub) capSub.textContent = rows[i][1];
  }

  function render(p) {
    if (reduced) return;
    const cfg = LANGS[activeLang] || LANGS.ja;
    const mobile = window.innerWidth <= 768;
    const vw = window.innerWidth || 1280;
    const vh = window.innerHeight || 720;

    let beat = 0;
    for (let i = 0; i < BEATS.length; i += 1) { if (p >= BEATS[i] - 0.03) beat = i; }
    if (beat !== lastBeat) { lastBeat = beat; captionFor(beat, cfg); dotBtns.forEach((d, i) => d.classList.toggle('is-active', i === beat)); }
    if (capBox) {
      const capDim = (beat === 0 || beat === 12) ? 0 : (1 - seg(p, 0.388, 0.402) * (1 - seg(p, 0.435, 0.452)));
      capBox.style.opacity = capDim.toFixed(3);
    }
    if (railFill) railFill.style.transform = `scaleY(${p.toFixed(4)})`;
    if (scrollHint) scrollHint.style.opacity = String(clamp01(1 - p / 0.035));
    if (fab) fab.classList.toggle('is-shown', p > 0.05 && p < 0.925);

    // === 0 -> 1: Title pitches overhead into Maya's isometric phone chassis ===
    const tFly = easeIO(seg(p, 0.018, 0.075));
    showEl(lyTitle, p < 0.085, 1 - seg(tFly, 0.25, 0.85), `translate3d(0, ${lerp(0, -vh * 0.22, tFly).toFixed(1)}px, ${(tFly * 240).toFixed(1)}px) rotateX(${lerp(0, 32, tFly).toFixed(1)}deg)`);

    // === Globe state (Beat 1->4 AND Beat 9->11 match-cuts) ===
    const gPhase1 = p < 0.5;
    let gLon = -55, gLat = 24, gRScale = 1, gHl = 0, gArc = 0, gFan = 0, gEx = 0, gVis = false, gOp = 0;
    if (gPhase1 && p > 0.135 && p < 0.375) {
      gVis = true;
      const enter = easeIO(seg(p, 0.14, 0.185));
      const dive = easeIO(seg(p, 0.305, 0.365));
      gLon = lerp(-55, cfg.destLon, easeIO(seg(p, 0.18, 0.345)));
      gLat = lerp(28, cfg.destLat, easeIO(seg(p, 0.18, 0.345)));
      gRScale = logZoom(0.62, 1.0, enter) * logZoom(1.0, 4.5, dive);
      gHl = easeIO(seg(p, 0.17, 0.235));
      gArc = easeIO(seg(p, 0.23, 0.305));
      gOp = enter * (1 - seg(dive, 0.72, 1));
    } else if (!gPhase1 && p > 0.795 && p < 0.922) {
      gVis = true;
      const enter = easeIO(seg(p, 0.795, 0.832));
      const dive = easeIO(seg(p, 0.882, 0.918));
      gLon = lerp(-35, -3.7, easeIO(seg(p, 0.805, 0.91)));
      gLat = lerp(26, 40.4, easeIO(seg(p, 0.805, 0.91)));
      gRScale = logZoom(0.65, 1.0, enter) * logZoom(1.0, 3.9, dive);
      gHl = 1;
      gFan = easeIO(seg(p, 0.822, 0.882));
      gEx = easeIO(seg(p, 0.832, 0.888));
      gOp = enter * (1 - seg(dive, 0.7, 1));
    }
    showEl(lyGlobe, gVis, gOp);
    if (gVis) globe.draw({ lon: gLon, lat: gLat, radiusScale: gRScale, highlightWave: gHl, arcProgress: gArc, targetCity: cfg.city, groupFanout: gFan, extraLines: gEx });

    // === 1: Maya's 3D phone chassis rotates from isometric desk -> flat typing -> shrinks onto NYC + capsule launch ===
    const cRise = easeIO(seg(p, 0.036, 0.088));
    const cShrink = easeIO(seg(p, 0.145, 0.19));
    let cX = 0, cY = lerp(vh * 0.34, 0, cRise), cS = logZoom(0.55, 1.0, cRise);
    let cRx = lerp(mobile ? 28 : 42, 0, cRise), cRz = lerp(mobile ? -12 : -20, 0, cRise), cRy = lerp(12, 0, cRise);
    if (cShrink > 0) {
      const [px, py] = globe.projectCity('nyc', gLon, gLat, gRScale);
      cX = lerp(0, px - vw * 0.5, cShrink);
      cY = lerp(0, py - vh * 0.5, cShrink);
      cS *= logZoom(1.0, 0.04, cShrink);
      cRx = lerp(0, 52, cShrink);
      cRz = lerp(0, -18, cShrink);
    }
    showEl(lyCompose, p > 0.034 && p < 0.196, cRise * (1 - seg(cShrink, 0.78, 1)));
    if (pcMaya) pcMaya.style.transform = `translate3d(${cX.toFixed(1)}px, ${cY.toFixed(1)}px, 0) rotateX(${cRx.toFixed(1)}deg) rotateY(${cRy.toFixed(1)}deg) rotateZ(${cRz.toFixed(1)}deg) scale(${cS.toFixed(3)})`;
    const typedN = Math.round(seg(p, 0.075, 0.132) * MSG_TEXT.length);
    if (momTyped) momTyped.textContent = p >= 0.135 ? MSG_TEXT : MSG_TEXT.slice(0, typedN);
    if (momCaret) momCaret.style.opacity = p >= 0.07 && p < 0.135 ? '1' : '0';
    if (momSend) { momSend.classList.toggle('is-ready', p >= 0.128); momSend.style.transform = `scale(${p >= 0.135 && p <= 0.148 ? 0.84 : 1})`; }
    if (momState) momState.textContent = p < 0.136 ? 'Typing in English' : 'Sent · Locked on device';
    if (flyCipher) {
      const lp = seg(p, 0.136, 0.18);
      flyCipher.style.opacity = lp > 0.01 && lp < 0.99 ? Math.sin(lp * Math.PI).toFixed(3) : '0';
      flyCipher.style.transform = `translate3d(${lerp(0, -24, lp).toFixed(1)}px, ${lerp(0, -135, lp).toFixed(1)}px, ${lerp(12, 110, lp).toFixed(1)}px) scale(${lerp(0.7, 1.35, lp).toFixed(2)})`;
    }

    // === 4: TRUE ISOMETRIC neighborhood strata -> swoops to eye-level house -> parts window frame into room! ===
    const portVis = p > 0.325 && p < 0.455;
    showEl(lyPortal, portVis, 1);
    if (portVis) {
      const cp = seg(p, 0.325, 0.408);
      const cityRx = lerp(60, 44, easeIO(cp));
      const cityRz = lerp(-32, -16, easeIO(cp));
      const cityTf = `translate(-50%, -50%) perspective(1100px) rotateX(${cityRx.toFixed(1)}deg) rotateZ(${cityRz.toFixed(1)}deg) scale(${logZoom(0.32, 2.35, easeIO(cp)).toFixed(3)})`;
      showEl(isoCityRig, cp > 0 && cp < 1, Math.sin(cp * Math.PI), cityTf);
      showEl(pCity, cp > 0 && cp < 1, 1);

      const hp = seg(p, 0.372, 0.452);
      const hEase = easeIO(hp);
      const hRx = lerp(34, 0, seg(hp, 0, 0.48));
      const hTf = `translate(-50%, -50%) rotateX(${hRx.toFixed(1)}deg) scale(${logZoom(0.28, 3.6, hEase).toFixed(3)})`;
      showEl(homeRig, hp > 0 && hp < 1, Math.min(1, hp * 4) * (1 - seg(hp, 0.72, 1)), hTf);
      showEl(pHome, hp > 0 && hp < 1, 1);

      // Parting 3D window wings rush noticeably past viewport edges as we fly inside the room!
      const wp = seg(p, 0.415, 0.452);
      if (winL) { winL.style.opacity = (Math.sin(wp * Math.PI) * 0.95).toFixed(3); winL.style.transform = `translate3d(${lerp(18, -26, wp).toFixed(1)}vw, 0, 0)`; }
      if (winR) { winR.style.opacity = (Math.sin(wp * Math.PI) * 0.95).toFixed(3); winR.style.transform = `translate3d(${lerp(-18, 26, wp).toFixed(1)}vw, 0, 0)`; }
    } else {
      showEl(isoCityRig, false, 0); showEl(pCity, false, 0);
      showEl(homeRig, false, 0); showEl(pHome, false, 0);
      if (winL) winL.style.opacity = '0'; if (winR) winR.style.opacity = '0';
    }

    // === 5 -> 9: ONE UNIFIED 3D CONNECTED ROOM (Reader stays grounded; Phone docks on her hand; Hinged 3D PiP; Real bezel push-nav!) ===
    const roomVis = p > 0.43 && p < 0.836;
    const roomIn = easeIO(seg(p, 0.43, 0.456));
    const roomToGlobe = easeIO(seg(p, 0.798, 0.834));
    showEl(lyRoom, roomVis, roomIn * (1 - seg(roomToGlobe, 0.72, 1)));
    if (roomVis) {
      const dollyOut = easeIO(seg(p, 0.59, 0.632)) * (1 - easeIO(seg(p, 0.675, 0.712)));
      const pipOpen = easeIO(seg(p, 0.515, 0.548)) * (1 - easeIO(seg(p, 0.585, 0.608)));
      const push = easeIO(seg(p, 0.706, 0.742));

      // Subtle continuous camera parallax panning across room wall (Z=-180) & floor!
      const camPanX = lerp(0, mobile ? 0 : -26, pipOpen) + lerp(0, 18, push);
      if (roomWall) { roomWall.style.transform = `translate3d(${(camPanX * 0.45).toFixed(1)}px, 0, -180px) scale(${lerp(1.18, 1.13, dollyOut).toFixed(3)})`; roomWall.style.opacity = lerp(0.75, 1, dollyOut).toFixed(3); }
      if (roomFloor) roomFloor.style.opacity = lerp(0.72, 1, dollyOut).toFixed(3);

      // Continuous whole-person reader stays safely at Z=-80px behind floating phone bezel (zero Z-clipping!)
      showEl(profileRig, true, lerp(0.18, 1, dollyOut), `translate3d(calc(-50% + ${(camPanX * 0.8).toFixed(1)}px), 0, -80px) scale(${lerp(1.16, 1.06, dollyOut).toFixed(3)})`);

      // Glowing golden side-profile brain illuminates her cranium on dolly-out
      const gp = easeIO(seg(p, 0.612, 0.652));
      if (brainHalo) brainHalo.style.opacity = (dollyOut * lerp(0.12, 1, gp)).toFixed(3);
      if (brainSolid) brainSolid.style.opacity = lerp(0.35, 1, gp).toFixed(3);
      if (brainSparks) { brainSparks.style.opacity = gp.toFixed(3); brainSparks.style.transform = `translateY(${lerp(8, -6, gp).toFixed(1)}px)`; }

      // Real phone bezel floats strictly in front at Z=+120px (zero Z-intersection with reader at ANY tilt angle!)
      let dX = mobile ? 0 : lerp(0, -162, pipOpen);
      let dY = mobile ? lerp(0, -118, pipOpen) : 0;
      let dS = logZoom(0.92, 0.78, pipOpen) * logZoom(1.0, 0.14, dollyOut);
      let dRy = lerp(lerp(-7, 6, pipOpen), 0, dollyOut);
      let dRx = lerp(4, 0, dollyOut);
      if (push > 0.02 && dollyOut < 0.1) { dRy = lerp(0, mobile ? 4 : -10, Math.sin(push * Math.PI)); dRx = lerp(0, 6, Math.sin(push * Math.PI)); }
      if (roomToGlobe > 0) {
        const [px, py] = globe.projectCity('nyc', gLon, gLat, gRScale);
        dX = lerp(dX, px - vw * 0.5, roomToGlobe);
        dY = lerp(dY, py - vh * 0.5, roomToGlobe);
        dS *= logZoom(1.0, 0.04, roomToGlobe);
        dRx = lerp(0, 48, roomToGlobe);
      }
      showEl(phoneDeck, dollyOut < 0.94, 1 - seg(dollyOut, 0.25, 0.85), `translate3d(calc(-50% + ${dX.toFixed(1)}px), calc(-50% + ${dY.toFixed(1)}px), 120px) rotateX(${dRx.toFixed(1)}deg) rotateY(${dRy.toFixed(1)}deg) scale(${dS.toFixed(3)})`);

      // Physical push-navigation CLIPPED cleanly inside the real smartphone bezel!
      if (pcDm) { pcDm.style.transform = `translate3d(${(-push * 104).toFixed(1)}%, 0, 0)`; pcDm.style.opacity = (1 - push * 0.65).toFixed(3); }
      if (pcGroup) { pcGroup.style.transform = `translate3d(${((1 - push) * 104).toFixed(1)}%, 0, 0)`; pcGroup.style.opacity = Math.min(1, push * 1.4).toFixed(3); }

      // Studio Voice PiP physically HINGES OPEN off the edge of the phone in 3D!
      const pipTf = mobile
        ? `translate3d(-50%, 0, 0) rotateX(${lerp(-78, 0, pipOpen).toFixed(1)}deg) scale(${lerp(0.88, 1, pipOpen).toFixed(3)})`
        : `translate3d(0, -50%, 0) rotateY(${lerp(-82, 0, pipOpen).toFixed(1)}deg) scale(${lerp(0.9, 1, pipOpen).toFixed(3)})`;
      showEl(pipCard, pipOpen > 0.02, Math.min(1, pipOpen * 1.4), pipTf);
      if (tapRing) { const tp = seg(p, 0.505, 0.535); tapRing.style.opacity = String(Math.sin(tp * Math.PI) * 0.85); tapRing.style.transform = `scale(${lerp(0.5, 1.85, tp).toFixed(2)})`; }

      // DM text unscramble -> Shallow -> Deep + reaction heart
      if (recBubble) {
        if (p < 0.468) {
          lastRecKey = 'dec';
          recBubble.textContent = scramble(CIPHER, MSG_TEXT, seg(p, 0.435, 0.466));
          if (recMode) recMode.textContent = 'Decrypted on device';
          if (recState) recState.textContent = 'Unscrambling privately';
        } else if (p < 0.495) {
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
      if (reactChip) reactChip.style.opacity = easeIO(seg(p, 0.685, 0.708)).toFixed(3);

      // Group compose waveform & café photo preview
      if (grpVn) {
        const vp = easeIO(seg(p, 0.712, 0.742));
        grpVn.style.opacity = vp.toFixed(3); grpVn.style.transform = `translate3d(0, ${lerp(14, 0, vp).toFixed(1)}px, 0)`;
        grpVnBars.forEach((b, i) => { b.style.transform = `scaleY(${(0.3 + 0.7 * (0.5 + 0.5 * Math.sin(p * 44 + i * 0.9))).toFixed(2)})`; });
      }
      if (grpPhoto) {
        const ph = easeIO(seg(p, 0.742, 0.778));
        grpPhoto.style.opacity = ph.toFixed(3); grpPhoto.style.transform = `translate3d(0, ${lerp(30, 0, ph).toFixed(1)}px, 0)`;
      }
      if (grpSend) grpSend.classList.toggle('is-ready', p >= 0.778);
    } else {
      showEl(profileRig, false, 0); showEl(phoneDeck, false, 0); showEl(pipCard, false, 0);
    }

    // === 11 -> 12: Isometric photo immersion -> Lays flat as SHARED WOODEN CAFE TABLETOP with 5 seated friends! ===
    const pfVis = p > 0.892;
    showEl(lyPF, pfVis, 1);
    if (pfVis) {
      const phIn = easeIO(seg(p, 0.892, 0.916));
      const pull = easeIO(seg(p, 0.935, 0.978));
      const [mx, my] = globe.projectCity('madrid', gLon, gLat, gRScale);
      const sc = logZoom(0.1, 1.0, phIn) * logZoom(1.0, mobile ? 0.64 : 0.56, pull);
      const sideW = photoSide ? photoSide.offsetWidth : 0;
      const sideH = photoSide ? photoSide.offsetHeight : 0;
      const centerShiftX = mobile ? 0 : (sideW + 22) * 0.5 * sc * pull;
      const centerShiftY = mobile ? (sideH + 11) * 0.5 * sc * pull : 0;
      const tx = lerp(mx - vw * 0.5, 0, phIn) + centerShiftX;
      const ty = lerp(my - vh * 0.5, 0, phIn) + lerp(0, mobile ? -vh * 0.18 : vh * 0.042, pull) + centerShiftY;
      if (photoWrap) { photoWrap.style.opacity = Math.min(1, phIn * 2).toFixed(3); photoWrap.style.transform = `translate3d(${tx.toFixed(1)}px, ${ty.toFixed(1)}px, 0) scale(${sc.toFixed(3)})`; }

      // Photo starts subtly tilted in 3D during Beat 11 -> lays flat into an isometric wooden café TABLETOP on Beat 12!
      const pRx = lerp(lerp(14, 0, phIn), mobile ? 44 : 52, pull);
      const pRy = lerp(lerp(-8, 0, phIn), 0, pull);
      if (photoFrame) photoFrame.style.transform = `perspective(900px) rotateX(${pRx.toFixed(1)}deg) rotateY(${pRy.toFixed(1)}deg)`;
      if (photoLabels) photoLabels.style.transform = `translateZ(${lerp(28, 6, pull).toFixed(1)}px)`;
      if (photoSide) {
        photoSide.style.opacity = (phIn * (1 - seg(pull, 0, 0.5))).toFixed(3);
        photoSide.style.transform = `translate3d(${lerp(80, 0, phIn).toFixed(1)}px, 0, 14px) rotateY(${lerp(-24, -12, phIn).toFixed(1)}deg)`;
      }
      photoTags.forEach((el, i) => { el.style.opacity = (easeIO(seg(p, 0.900 + (i % 4) * 0.003, 0.913 + (i % 4) * 0.003)) * (1 - seg(pull, 0, 0.35))).toFixed(3); });

      // 5 smiling Open Peeps step in along a curved depth arc behind the shared tabletop!
      const gEnter = easeIO(seg(p, 0.938, 0.982));
      showEl(finaleGather, gEnter > 0.01, gEnter);
      if (tableShadow) tableShadow.style.opacity = pull.toFixed(3);
      const xStart = [-260, -140, 0, 140, 260];
      const yArc = [22, 8, -4, 8, 22];
      const scArc = [0.88, 0.95, 1.04, 0.95, 0.88];
      friends.forEach((f, i) => {
        const dx = lerp(xStart[i], 0, gEnter);
        const dy = lerp(yArc[i] + 56, yArc[i], gEnter);
        f.style.transform = `translate3d(${dx.toFixed(1)}px, ${dy.toFixed(1)}px, 0) scale(${scArc[i]})`;
        f.style.opacity = gEnter.toFixed(3);
      });
      if (finaleCta) { finaleCta.style.opacity = easeIO(seg(p, 0.956, 0.99)).toFixed(3); finaleCta.style.transform = `translate3d(0, ${lerp(24, 0, seg(p, 0.956, 0.99)).toFixed(1)}px, 0)`; }
    } else {
      showEl(finaleGather, false, 0);
    }
  }

  dotBtns.forEach((btn) => btn.addEventListener('click', () => {
    const idx = Number(btn.dataset.beatJump);
    const span = Math.max(1, runway.offsetHeight - stage.offsetHeight);
    const pTarget = idx === 0 ? 0 : idx === BEATS.length - 1 ? 0.995 : BEATS[idx];
    window.scrollTo({ top: runway.getBoundingClientRect().top + window.scrollY + span * pTarget, behavior: snap ? 'auto' : 'smooth' });
  }));
  langBtns.forEach((b) => b.addEventListener('click', () => { activeLang = b.dataset.filmLang || 'ja'; updateLangUI(); }));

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
