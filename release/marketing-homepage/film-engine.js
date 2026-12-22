/* Master 13-Beat Scroll Film Engine — inline SVG scene loader + ambient animation gating + continuous camera motion */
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

const BEATS = [0.00, 0.10, 0.20, 0.28, 0.37, 0.47, 0.56, 0.65, 0.71, 0.77, 0.85, 0.91, 1.00];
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
  el.classList.toggle('is-paused', !vis);
  if (tf !== undefined) el.style.transform = tf;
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
      const svgText = await resp.text();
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
  const photoTags = [...document.querySelectorAll('.f-obj-box, .f-obj-tag')];
  const lyFinale = document.getElementById('ly-finale');
  const slotCafe = document.getElementById('slot-cafe');
  const finaleCta = document.getElementById('finale-cta');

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
      ['Write in your own language.', 'Your friends never have to switch.'],
      ['One messenger. 55 languages.', 'Every highlighted country has speakers on Vipi.'],
      ['Locked before it leaves.', 'Only scrambled ciphertext crosses our servers.'],
      ['Diving straight home.', 'From region to city, straight through your friend’s window.'],
      [`Translated into ${cfg.name}.`, 'Shallow swaps words. Deep translates the whole message.'],
      ['Hear real native voices.', 'Tap any word to hear it at normal or 0.7× speed.'],
      ['Words stick in context.', 'You acquire a language from chats you care about.'],
      ['React, reply, join the group.', 'Everyone reads each message in the language they chose.'],
      ['Encrypted separately for every friend.', 'Each phone decrypts the message in its own language.'],
      ['Across borders in parallel.', 'Pulsing copies travel separately around the world.'],
      ['Tap what you see.', 'Learn words straight from photos, menus, and signs.'],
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

    let beat = 0;
    for (let i = 0; i < BEATS.length; i += 1) { if (p >= BEATS[i] - 0.03) beat = i; }
    if (beat !== lastBeat) { lastBeat = beat; captionFor(beat, cfg); dotBtns.forEach((d, i) => d.classList.toggle('is-active', i === beat)); }
    if (capBox) {
      const capDim = (beat === 0 || beat === 12 || (p > 0.395 && p < 0.448)) ? 0 : 1;
      capBox.style.opacity = String(capDim);
    }
    if (railFill) railFill.style.transform = `scaleY(${p.toFixed(4)})`;
    if (scrollHint) scrollHint.style.opacity = String(clamp01(1 - p / 0.035));
    if (fab) fab.classList.toggle('is-shown', p > 0.05 && p < 0.935);

    // === 0: Hero morning frame ===
    const tFly = easeIO(seg(p, 0.018, 0.072));
    showEl(lyTitle, p < 0.082, 1 - seg(tFly, 0.25, 0.88), `translate3d(0, ${lerp(0, -vh * 0.14, tFly).toFixed(1)}px, 0) scale(${logZoom(1, 1.18, tFly).toFixed(3)})`);

    // === Globe state (Beats 2-3 & Beat 10) ===
    const gPhase1 = p < 0.5;
    let gLon = -55, gLat = 24, gRScale = 1, gHl = 0, gArc = 0, gFan = 0, gEx = 0, gVis = false, gOp = 0;
    if (gPhase1 && p > 0.145 && p < 0.352) {
      gVis = true;
      const enter = easeIO(seg(p, 0.145, 0.19));
      const dive = easeIO(seg(p, 0.295, 0.348));
      gLon = lerp(-55, cfg.destLon, easeIO(seg(p, 0.18, 0.335)));
      gLat = lerp(28, cfg.destLat, easeIO(seg(p, 0.18, 0.335)));
      gRScale = logZoom(0.65, 1.0, enter) * logZoom(1.0, 4.2, dive);
      gHl = easeIO(seg(p, 0.175, 0.235));
      gArc = easeIO(seg(p, 0.23, 0.295));
      gOp = enter * (1 - seg(dive, 0.65, 1));
    } else if (!gPhase1 && p > 0.805 && p < 0.905) {
      gVis = true;
      const enter = easeIO(seg(p, 0.805, 0.835));
      const dive = easeIO(seg(p, 0.868, 0.902));
      gLon = lerp(-35, -3.7, easeIO(seg(p, 0.812, 0.896)));
      gLat = lerp(26, 40.4, easeIO(seg(p, 0.812, 0.896)));
      gRScale = logZoom(0.65, 1.0, enter) * logZoom(1.0, 3.6, dive);
      gHl = 1;
      gFan = easeIO(seg(p, 0.822, 0.872));
      gEx = easeIO(seg(p, 0.832, 0.878));
      gOp = enter * (1 - seg(dive, 0.62, 1));
    }
    showEl(lyGlobe, gVis, gOp);
    if (gVis) {
      globe.draw({ lon: gLon, lat: gLat, radiusScale: gRScale, highlightWave: gHl, arcProgress: gArc, targetCity: cfg.city, groupFanout: gFan, extraLines: gEx });
      const fxScale = (globe.baseRadius() / 200) * Math.min(1.85, gRScale);
      const fxFade = gRScale > 1.35 ? 1 - seg(gRScale, 1.35, 2.6) : 1;
      showEl(globeFxSlot, gVis, fxFade, `scale(${fxScale.toFixed(3)})`);
    } else {
      showEl(globeFxSlot, false, 0);
    }

    // === 1: True 30° Isometric Morning Desk (scene-01) ===
    const cRise = easeIO(seg(p, 0.04, 0.088));
    const cShrink = easeIO(seg(p, 0.145, 0.19));
    let cX = 0, cY = lerp(vh * 0.2, 0, cRise), cS = logZoom(0.76, 1.0, cRise);
    if (cShrink > 0) {
      const [px, py] = globe.projectCity('nyc', gLon, gLat, gRScale);
      cX = lerp(0, px - vw * 0.5, cShrink);
      cY = lerp(0, py - vh * 0.5, cShrink);
      cS *= logZoom(1.0, 0.08, cShrink);
    }
    showEl(lyCompose, p > 0.036 && p < 0.195, cRise * (1 - seg(cShrink, 0.72, 1)));
    if (pcMaya) pcMaya.style.transform = `translate3d(${cX.toFixed(1)}px, ${cY.toFixed(1)}px, 0) scale(${cS.toFixed(3)})`;
    const typedN = Math.round(seg(p, 0.075, 0.132) * MSG_TEXT.length);
    if (momTyped) momTyped.textContent = p >= 0.135 ? MSG_TEXT : MSG_TEXT.slice(0, typedN);
    if (momCaret) momCaret.style.opacity = p >= 0.07 && p < 0.135 ? '1' : '0';
    if (momSend) { momSend.classList.toggle('is-ready', p >= 0.128); momSend.style.transform = `scale(${p >= 0.135 && p <= 0.148 ? 0.84 : 1})`; }
    if (momState) momState.textContent = p < 0.136 ? 'Typing in English' : 'Sent · Locked on device';

    // === 4a & 4b: True 30° Isometric City Island -> Townhouse Window Dive ===
    const portVis = p > 0.32 && p < 0.468;
    showEl(lyPortal, portVis, 1);
    if (portVis) {
      const cp = seg(p, 0.32, 0.405);
      showEl(isoCityRig, cp > 0 && cp < 1, Math.sin(cp * Math.PI), `translate(-50%, -50%) scale(${logZoom(0.55, 2.5, easeIO(cp)).toFixed(3)})`);
      const hp = seg(p, 0.376, 0.462);
      showEl(homeRig, hp > 0 && hp < 1, Math.min(1, hp * 3.5) * (1 - seg(hp, 0.72, 1)), `translate(-50%, -50%) scale(${logZoom(0.45, 3.1, easeIO(hp)).toFixed(3)})`);
    } else {
      showEl(isoCityRig, false, 0); showEl(homeRig, false, 0);
    }

    // === 5 -> 8: True 30° Isometric Room + Reader/Golden Brain + Phone + Voice Studio PiP ===
    const roomVis = p > 0.435 && p < 0.768;
    const roomIn = easeIO(seg(p, 0.435, 0.462));
    const roomOut = easeIO(seg(p, 0.735, 0.765));
    showEl(lyRoom, roomVis, roomIn * (1 - roomOut));
    if (roomVis) {
      const dollyOut = easeIO(seg(p, 0.59, 0.628)) * (1 - easeIO(seg(p, 0.675, 0.708)));
      const pipOpen = easeIO(seg(p, 0.515, 0.548)) * (1 - easeIO(seg(p, 0.585, 0.608)));
      const push = easeIO(seg(p, 0.695, 0.732));

      showEl(roomBackdrop, true, lerp(0.55, 1, dollyOut), `translate(-50%, -50%) scale(${lerp(1.06, 0.98, dollyOut).toFixed(3)})`);
      showEl(profileRig, dollyOut > 0.02, dollyOut, `translate(-50%, -50%) scale(${logZoom(1.12, 0.96, dollyOut).toFixed(3)})`);

      const dX = mobile ? 0 : lerp(0, -172, pipOpen);
      const dY = mobile ? lerp(0, -128, pipOpen) : 0;
      const dS = logZoom(1.0, 0.85, pipOpen) * logZoom(1.0, 0.35, dollyOut);
      showEl(phoneDeck, dollyOut < 0.95, 1 - seg(dollyOut, 0.2, 0.75), `translate3d(calc(-50% + ${dX.toFixed(1)}px), calc(-50% + ${dY.toFixed(1)}px), 0) scale(${dS.toFixed(3)})`);

      if (pcDm) { pcDm.style.transform = `translate3d(${(-push * 104).toFixed(1)}%, 0, 0)`; pcDm.style.opacity = (1 - push * 0.6).toFixed(3); }
      if (pcGroup) { pcGroup.style.transform = `translate3d(${((1 - push) * 104).toFixed(1)}%, 0, 0)`; pcGroup.style.opacity = Math.min(1, push * 1.4).toFixed(3); }

      const pipTf = mobile
        ? `translate3d(-50%, 0, 0) scale(${lerp(0.86, 1, pipOpen).toFixed(3)})`
        : `translate3d(0, -50%, 0) scale(${lerp(0.88, 1, pipOpen).toFixed(3)})`;
      showEl(pipCard, pipOpen > 0.02, Math.min(1, pipOpen * 1.4), pipTf);
      if (tapRing) { const tp = seg(p, 0.505, 0.535); tapRing.style.opacity = String(Math.sin(tp * Math.PI) * 0.85); tapRing.style.transform = `scale(${lerp(0.5, 1.85, tp).toFixed(2)})`; }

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
      if (grpVn) {
        const vp = easeIO(seg(p, 0.70, 0.728));
        grpVn.style.opacity = vp.toFixed(3); grpVn.style.transform = `translate3d(0, ${lerp(12, 0, vp).toFixed(1)}px, 0)`;
        grpVnBars.forEach((b, i) => { b.style.transform = `scaleY(${(0.3 + 0.7 * (0.5 + 0.5 * Math.sin(p * 44 + i * 0.9))).toFixed(2)})`; });
      }
      if (grpPhoto) { const ph = easeIO(seg(p, 0.715, 0.742)); grpPhoto.style.opacity = ph.toFixed(3); grpPhoto.style.transform = `translate3d(0, ${lerp(24, 0, ph).toFixed(1)}px, 0)`; }
      if (grpSend) grpSend.classList.toggle('is-ready', p >= 0.735);
    } else {
      showEl(roomBackdrop, false, 0); showEl(profileRig, false, 0); showEl(phoneDeck, false, 0); showEl(pipCard, false, 0);
    }

    // === 9: True 30° Isometric 4-Device Group Fan-Out (scene-08) ===
    const gIsoVis = p > 0.742 && p < 0.822;
    const gIsoOp = Math.min(1, seg(p, 0.742, 0.768) * 1.4) * (1 - seg(p, 0.798, 0.822));
    showEl(lyGroupIso, gIsoVis, gIsoOp);
    if (gIsoVis) showEl(groupIsoSlot, true, 1, `scale(${logZoom(0.84, 1.06, seg(p, 0.742, 0.82)).toFixed(3)})`);
    else showEl(groupIsoSlot, false, 0);

    // === 11: Tactile Flat-Lay Photo & Menu Immersion (scene-11 + real .webp photos) ===
    const phVis = p > 0.885 && p < 0.955;
    const phIn = easeIO(seg(p, 0.885, 0.912));
    const phOut = easeIO(seg(p, 0.938, 0.955));
    showEl(lyPhoto, phVis, phIn * (1 - phOut));
    if (phVis) {
      if (photoWrap) photoWrap.style.transform = `scale(${logZoom(0.82, 1.0, phIn).toFixed(3)})`;
      photoTags.forEach((el, i) => { el.style.opacity = easeIO(seg(p, 0.896 + (i % 4) * 0.003, 0.912 + (i % 4) * 0.003)).toFixed(3); });
    }

    // === 12: GRAND FINALE — Full Sunlit Shared Multicultural Café Room (scene-12) ===
    const finVis = p > 0.935;
    const finIn = easeIO(seg(p, 0.935, 0.972));
    showEl(lyFinale, finVis, finIn);
    if (finVis) {
      showEl(slotCafe, true, 1, `scale(${lerp(1.06, 1.0, finIn).toFixed(3)})`);
      if (finIn > 0.35) { lyFinale.classList.add('is-active'); slotCafe?.classList.add('is-active'); }
      if (finaleCta) { finaleCta.style.opacity = easeIO(seg(p, 0.955, 0.988)).toFixed(3); finaleCta.style.transform = `translate3d(-50%, ${lerp(20, 0, seg(p, 0.955, 0.988)).toFixed(1)}px, 0)`; }
    } else {
      lyFinale?.classList.remove('is-active'); slotCafe?.classList.remove('is-active');
      showEl(slotCafe, false, 0);
    }
  }

  dotBtns.forEach((btn) => btn.addEventListener('click', () => {
    const idx = Number(btn.dataset.beatJump);
    const span = Math.max(1, runway.offsetHeight - stage.offsetHeight);
    const pTarget = idx === 0 ? 0 : idx === BEATS.length - 1 ? 0.995 : BEATS[idx];
    window.scrollTo({ top: runway.getBoundingClientRect().top + window.scrollY + span * pTarget, behavior: snap ? 'auto' : 'smooth' });
  }));
  langBtns.forEach((b) => b.addEventListener('click', () => { activeLang = b.dataset.filmLang || 'ja'; updateLangUI(); }));

  Promise.all([globe.load(), hydrateSceneSvgs()]).then(() => { updateLangUI(); render(smoothP); });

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
