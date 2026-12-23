/* Direct 1:1 linear weighted 16-chapter choreography — delegates seams to seam-math-open/close */
import { heroMatch, deskToBlockToNycMatch, cityToHomeMatch, homeToRoomMatch } from './seam-math-open.js?v=2fd3a47f0f6c';
import { phoneToBrainMatch, groupRadialMatch, flatlayToCafeMatch } from './seam-math-close.js?v=0e91bd6356a7';

export const CH_WEIGHTS = [50, 280, 320, 240, 280, 230, 280, 380, 280, 240, 260, 300, 300, 220, 320, 310];
export const N_CH = CH_WEIGHTS.length;
const CH_TOTAL = CH_WEIGHTS.reduce((a, b) => a + b, 0);
export const CH_STARTS = CH_WEIGHTS.reduce((acc, w) => { acc.push(acc[acc.length - 1] + w / CH_TOTAL); return acc; }, [0]);
CH_STARTS[N_CH] = 1;

export const clamp01 = (v) => (v < 0 ? 0 : v > 1 ? 1 : v);
export const lerp = (a, b, t) => a + (b - a) * t;
export const seg = (p, a, b) => clamp01((p - a) / Math.max(0.0001, b - a));
export const logZoom = (s0, s1, t) => s0 * Math.pow(s1 / s0, clamp01(t));

export function ch(i) {
  if (i <= 0) return 0;
  if (i >= N_CH) return 1;
  const idx = Math.floor(i);
  return clamp01(lerp(CH_STARTS[idx], CH_STARTS[idx + 1], i - idx));
}
export const chSeg = (p, i, a = 0, b = 1) => seg(p, ch(i + a), ch(i + b));
export function chOf(p) {
  const q = clamp01(p);
  let beat = 0;
  for (let i = 0; i < N_CH - 1; i += 1) {
    if (q >= CH_STARTS[i + 1]) beat = i + 1;
    else break;
  }
  const a = CH_STARTS[beat], b = CH_STARTS[beat + 1];
  return { beat, u: clamp01((q - a) / Math.max(0.0001, b - a)) };
}

// Weighted 16-chapter cadence: dot jumps land squarely inside each resting plateau
export const BEATS = [0, ch(1.88), ch(2.88), ch(3.74), ch(4.76), ch(5.74), ch(6.88), ch(7.34), ch(8.72), ch(9.90), ch(10.92), ch(11.74), ch(12.80), ch(13.52), ch(14.70), 0.995];

export const CAPTIONS = [
  ['', ''],
  ['Write in your own language.', 'Watch it lock before leaving your phone.'],
  ['Pull back from your world.', 'Pick any of 55 languages to acquire.'],
  ['Private across every border.', 'Vipi only relays a scrambled copy no one can read.'],
  ['Straight down to their city.', 'Still locked all the way from space to their street.'],
  ['Right to their living room.', 'No ads, no trackers, no reading your chats.'],
  ['Unlocked only on their phone.', 'Plain words return where only they can see them.'],
  ['Tap words to hear native voices.', 'Swap a few words (Shallow) or the whole chat (Deep).'],
  ['Real chats make words stick.', 'Acquire a language faster when you care who said it.'],
  ['Bring the whole group chat.', 'One thread where every friend picks their own language.'],
  ['Send voice notes and photos.', 'Everyone learns their own language pick.'],
  ['Each friend gets their own lock.', 'One message becomes separate private copies per phone.'],
  ['Sent straight to every device.', 'No shared readable log sitting on our servers.'],
  ['Straight to their café table.', 'Still private all the way down to the street.'],
  ['Learn from real photos and menus.', 'Tap anything in the picture to see and hear it.'],
  ['', ''],
];

const LOUPE_KEYS = ['plant', 'coffee', 'bread', 'book'];

export function showEl(el, vis, op, tf) {
  if (!el) return;
  const o = clamp01(op);
  el.style.visibility = vis ? 'visible' : 'hidden';
  el.style.opacity = o.toFixed(3);
  el.style.pointerEvents = vis && o > 0.5 ? 'auto' : 'none';
  el.classList.toggle('is-paused', !vis);
  if (tf !== undefined) el.style.transform = tf;
}

export const setClip = (el, val) => { if (el) el.style.clipPath = val; };
const setTranslate = (el, x, y) => { if (el) el.style.translate = `${x.toFixed(1)}px ${y.toFixed(1)}px`; };
const HELPERS = { ch, chSeg, seg, lerp, logZoom, showEl, setClip, clamp01, setTranslate };

function getArcPoint(path, len, t) {
  if (!path || !len) return null;
  const d = clamp01(t) * len;
  const pt = path.getPointAtLength(d);
  const p0 = path.getPointAtLength(Math.max(0, d - 2.5));
  const p1 = path.getPointAtLength(Math.min(len, d + 2.5));
  let deg = Math.atan2(p1.y - p0.y, p1.x - p0.x) * (180 / Math.PI);
  if (deg > 90) deg -= 180;
  else if (deg < -90) deg += 180;
  return { x: pt.x, y: pt.y, deg };
}

// Compute globe camera state for Phase 1 (Ch 2–4 NYC ascent + flight) & Phase 2 (Ch 12–13 fan-out + Madrid dive)
export function computeGlobeState(p, cfg, globe, vw, maxPan) {
  const gPhase1 = p < 0.5;
  const out = {
    gPhase1, gLon: -70, gLat: 36, gRScale: 1, gHl: 0, gArc: 0, gFan: 0, gEx: 0,
    gVis: false, gDive: 0, gAscent: 0, gSweep: 0, gDir: 1, gPanX: 0, gPanY: 0,
    gOp: 1, gFxFade: 1, nycAnchor: null, destAnchor: null, hubAnchor: null, landAnchor: null,
  };
  if (gPhase1 && p > ch(2.14) && p < ch(4.60)) {
    const pullback = chSeg(p, 2, 0.28, 0.80);
    const pan0 = chSeg(p, 2, 0.45, 0.85);
    const pan = chSeg(p, 3, 0.00, 0.52);
    const dive = chSeg(p, 4, 0.00, 0.54);
    out.gVis = true;
    out.gDive = dive;
    out.gAscent = 1 - chSeg(p, 2, 0.30, 0.76);
    out.gArc = chSeg(p, 3, 0.00, 0.52);
    out.gLon = lerp(lerp(-74.0, -70, pan0), cfg.destLon, pan);
    out.gLat = lerp(lerp(40.7, 36, pan0), cfg.destLat, pan);
    out.gRScale = logZoom(14.0, 1.0, pullback) * logZoom(1.0, 14.0, dive);
    const rawDest = globe.projectCity(cfg.city, out.gLon, out.gLat, out.gRScale);
    const arcPt = globe.projectArcPoint?.('nyc', cfg.city, out.gArc, out.gLon, out.gLat, 1);
    const panXBase = Array.isArray(arcPt)
      ? Math.max(-maxPan, Math.min(maxPan, (arcPt[0] - vw * 0.5) * 0.16 * (1 - dive)))
      : Math.max(-maxPan, Math.min(maxPan, lerp(32, -34, pan) * (1 - dive)));
    out.gPanX = panXBase * pan0 * (1 - dive);
    out.gHl = chSeg(p, 2, 0.56, 0.86);
    out.gSweep = pan;
    out.gFxFade = seg(chSeg(p, 2, 0.56, 0.82), 0, 1) * (1 - seg(dive, 0.06, 0.34));
    out.gOp = chSeg(p, 2, 0.14, 0.26) * (dive > 0.68 ? 1 - seg(dive, 0.68, 0.98) : 1);
    const nycPt = globe.projectCity('nyc', out.gLon, out.gLat, out.gRScale);
    out.nycAnchor = [nycPt[0] + out.gPanX, nycPt[1] + out.gPanY];
    out.destAnchor = [rawDest[0] + out.gPanX, rawDest[1] + out.gPanY];
  } else if (!gPhase1 && p > ch(11.94) && p < ch(14.06)) {
    const enter = chSeg(p, 12, 0.00, 0.40);
    const pull = chSeg(p, 12, 0.00, 0.48);
    const dive = chSeg(p, 13, 0.00, 0.85);
    out.gVis = true;
    out.gDive = dive;
    out.gLon = lerp(lerp(-34, -18, pull), -3.7, dive);
    out.gLat = lerp(lerp(34, 30, pull), 40.4, dive);
    out.gRScale = logZoom(1.84, 0.92, enter) * logZoom(1.0, 10.5, dive);
    out.gHl = 1;
    out.gFan = chSeg(p, 12, 0.18, 0.58);
    out.gEx = chSeg(p, 12, 0.28, 0.66);
    out.gSweep = pull;
    out.gDir = -1;
    const rawNyc = globe.projectCity('nyc', out.gLon, out.gLat, out.gRScale);
    const rawDest = globe.projectCity('madrid', out.gLon, out.gLat, out.gRScale);
    out.gPanX = Math.max(-maxPan, Math.min(maxPan, lerp(-24, 20, pull) * (1 - dive))) * (1 - dive);
    out.gFxFade = seg(enter, 0.25, 0.95) * (1 - seg(dive, 0.06, 0.34));
    out.gOp = seg(enter, 0.0, 0.22) * (1 - chSeg(p, 13, 0.72, 1.04));
    out.hubAnchor = [rawNyc[0] + out.gPanX, rawNyc[1] + out.gPanY];
    out.landAnchor = [rawDest[0] + out.gPanX, rawDest[1] + out.gPanY];
  }
  return out;
}

export function createChoreographer() {
  let dom = null;
  let arcLens = [0, 0, 0, 0];
  const byId = (id) => document.getElementById(id);
  const qsa = (sel) => [...document.querySelectorAll(sel)];

  function cache() {
    if (dom) return dom;
    const synapses = [1, 2, 3, 4, 5].map((n) => {
      const g = byId(`anim-synapse-${n}`);
      const core = g?.querySelector('.synapse-core') || null;
      const aura = g?.querySelector('.synapse-aura') || null;
      if (core) { core.setAttribute('pathLength', '100'); core.style.strokeDasharray = '100 100'; }
      return { g, core, aura };
    });
    const arcs = [1, 2, 3, 4].map((n) => byId(`anim-arc-${n}`));
    arcLens = arcs.map((a) => { try { return a?.getTotalLength?.() || 0; } catch { return 0; } });
    dom = {
      msgLift: byId('anim-msg-lift'), lockPulse: byId('anim-lock-pulse'), senderHand: byId('anim-sender-hand'),
      orbit1: byId('anim-orbit-1'), orbit2: byId('anim-orbit-2'), pillL: byId('pill-cluster-l'), pillR: byId('pill-cluster-r'),
      pillsL: [1, 2, 3].map((n) => byId(`anim-pill-${n}`)).filter(Boolean),
      pillsR: [4, 5, 6].map((n) => byId(`anim-pill-${n}`)).filter(Boolean),
      tram: byId('anim-tram'), curtainL: byId('anim-curtain-l'), curtainR: byId('anim-curtain-r'),
      homeSvg: document.querySelector('#portal-home-rig > svg'),
      readerPhone: byId('smartphone'), gmHub: document.querySelector('#group-iso-mobile .gm-hub'),
      mainPhotoFrame: byId('main-photo-frame'), flatlayMenu: document.querySelector('.flatlay-photo-menu'),
      flatlayNote: byId('photo-side'), flatlayFrame: byId('slot-flatlay'), livePill: document.querySelector('.live-compose-pill'),
      roomPlanes: { walls: byId('room-plane-walls'), win: byId('room-plane-window'), props: byId('room-plane-props'), rug: byId('room-plane-rug') },
      voiceBridge: byId('voice-bridge'), bridgePaths: qsa('#voice-bridge .bridge-wave'),
      xray1: byId('anim-xray-ring-1'), xray2: byId('anim-xray-ring-2'), brainRig: byId('anim-brain-rig'), synapses,
      arcs, envs: [1, 2, 3, 4].map((n) => byId(`anim-env-${n}`)), devs: [1, 2, 3, 4].map((n) => byId(`anim-dev-${n}`)), pings: [1, 2, 3, 4].map((n) => byId(`anim-ping-${n}`)),
      loupe: byId('anim-loupe'), scanLine: byId('anim-scan-line'),
      objBoxes: LOUPE_KEYS.map((key) => document.querySelector(`.f-obj-box--${key}`)),
      objTags: LOUPE_KEYS.map((key) => document.querySelector(`.f-obj-tag--${key}`)),
      cafeBulbs: [1, 2, 3, 4, 5, 6].map((n) => byId(`anim-bulb-${n}`)).filter(Boolean),
      cafeChars: [1, 2, 3, 4, 5, 6].map((n) => byId(`anim-char-${n}`)).filter(Boolean),
      cafeTable: byId('cafe-table'), cafeBubs: [1, 2, 3, 4, 5, 6].map((n) => byId(`anim-bub-${n}`)),
    };
    dom.bridgePaths.forEach((bp) => { bp.setAttribute('pathLength', '100'); bp.style.strokeDasharray = '100 100'; });
    return dom;
  }

  function globeFx(globeFxSlot, gVis, gRScale, baseScale, p, sweep, dirSign = 1, gFxFade = 1, vh = 0, portrait = false, gPanX = 0, gPanY = 0) {
    const d = cache();
    const fade = gVis ? (gRScale > 1.28 ? 1 - seg(gRScale, 1.28, 1.95) : 1) * clamp01(gFxFade) : 0;
    const fxY = gPanY + (portrait ? -vh * 0.04 : 0);
    if (globeFxSlot) showEl(globeFxSlot, gVis && fade > 0.01, fade, `translate3d(${gPanX.toFixed(1)}px, ${fxY.toFixed(1)}px, 0) scale(${(baseScale * Math.min(1.65, gRScale)).toFixed(3)})`);
    if (d.orbit1) d.orbit1.setAttribute('transform', `rotate(${((p - 0.08) * 245 * dirSign).toFixed(1)} 600 365)`);
    if (d.orbit2) d.orbit2.setAttribute('transform', `rotate(${(-(p - 0.08) * 180 * dirSign).toFixed(1)} 600 365)`);
    const pxL = lerp(-18 * dirSign, 16 * dirSign, sweep), pyL = lerp(14, -10, sweep);
    const pxR = lerp(20 * dirSign, -16 * dirSign, sweep), pyR = lerp(-12, 14, sweep);
    if (d.pillL) d.pillL.style.transform = `translate3d(${pxL.toFixed(1)}px, ${pyL.toFixed(1)}px, 0)`;
    else d.pillsL.forEach((el, i) => setTranslate(el, pxL * (0.7 + i * 0.18), pyL));
    if (d.pillR) d.pillR.style.transform = `translate3d(${pxR.toFixed(1)}px, ${pyR.toFixed(1)}px, 0)`;
    else d.pillsR.forEach((el, i) => setTranslate(el, pxR * (0.7 + i * 0.18), pyR));
  }

  // Ch 4–5 city->home seam + Ch 6 home window push (null roomBackdrop prevents double-write with phoneToBrainMatch)
  function portal(lyPortal, isoCityRig, homeRig, roomBgWash, p, vw, vh, mobile = false, destAnchor = null) {
    if (p <= ch(4.24) || p >= ch(6.46)) {
      setClip(lyPortal, 'none'); setClip(homeRig, 'none');
      showEl(lyPortal, false, 0); showEl(isoCityRig, false, 0); showEl(homeRig, false, 0);
      return 0;
    }
    const d = cache();
    setClip(lyPortal, 'none'); setClip(homeRig, 'none');
    showEl(lyPortal, true, 1);
    if (p < ch(6.00)) {
      cityToHomeMatch(isoCityRig, homeRig, d, p, vw, vh, mobile, destAnchor, HELPERS);
      return 0;
    }
    showEl(isoCityRig, false, 0);
    return homeToRoomMatch(homeRig, null, roomBgWash, d, p, vw, vh, mobile, HELPERS);
  }

  function flatlayToCafe(lyPhoto, photoWrap, lyFinale, slotCafe, finaleCta, p, vw, vh, mobile, landAnchor = null, inCafeLoop = false) {
    const d = cache();
    const prevCafeTf = inCafeLoop && slotCafe ? slotCafe.style.transform : null;
    const prevBubTfs = inCafeLoop ? d.cafeBubs.map((b) => b?.style.transform ?? null) : null;
    const res = flatlayToCafeMatch(lyPhoto, photoWrap, lyFinale, slotCafe, finaleCta, d, p, vw, vh, mobile, landAnchor, HELPERS);
    if (prevCafeTf !== null && slotCafe.style.transform !== prevCafeTf) slotCafe.style.transform = prevCafeTf;
    if (prevBubTfs) d.cafeBubs.forEach((b, i) => { if (b && prevBubTfs[i] !== null && b.style.transform !== prevBubTfs[i]) b.style.transform = prevBubTfs[i]; });
    return res;
  }

  return {
    resetCache: () => { dom = null; },
    hero: (lyTitle, p, vh) => heroMatch(lyTitle, p, vh, HELPERS),
    desk: (lyCompose, pcMaya, senderBlockRig, p, vw, vh, mobile = false, nycAnchor = null) => deskToBlockToNycMatch(lyCompose, pcMaya, senderBlockRig, cache(), p, vw, vh, mobile, nycAnchor, HELPERS),
    globeFx,
    portal,
    roomFx: (phoneDeck, roomBackdrop, profileRig, p, vw, vh, pipOpen, dollyOut, phoneIn, mobile = false) => phoneToBrainMatch(phoneDeck, roomBackdrop, profileRig, cache(), p, vw, vh, pipOpen, dollyOut, phoneIn, mobile, HELPERS),
    groupIso: (lyRoom, lyGroupIso, groupIsoSlot, p, vw, vh, mobile = false, globeHubAnchor = null) => groupRadialMatch(lyRoom, lyGroupIso, groupIsoSlot, cache(), arcLens, getArcPoint, p, vw, vh, mobile, globeHubAnchor, HELPERS),
    flatlayToCafe,
  };
}
