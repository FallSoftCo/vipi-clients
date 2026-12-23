/* Direct 1:1 linear weighted 15-chapter palindromic choreography — delegates seams to seam-math-open/close */
import { heroMatch, deskToBlockToNycMatch, cityToHomeMatch } from './seam-math-open.js?v=5f89c158a9b4';
import { roomWithReaderToPhoneMatch, groupCarriersMatch, flatlayToCafeMatch } from './seam-math-close.js?v=4ee617ff358c';

export const CH_WEIGHTS = [50, 240, 280, 200, 220, 210, 260, 340, 240, 240, 260, 260, 220, 300, 300];
export const N_CH = CH_WEIGHTS.length;
const CH_TOTAL = CH_WEIGHTS.reduce((a, b) => a + b, 0);
export const CH_STARTS = CH_WEIGHTS.reduce((acc, w) => { acc.push(acc[acc.length - 1] + w / CH_TOTAL); return acc; }, [0]);
CH_STARTS[N_CH] = 1;

export const clamp01 = (v) => (v < 0 ? 0 : v > 1 ? 1 : v);
export const lerp = (a, b, t) => a + (b - a) * t;
const DEG = Math.PI / 180;
export function slerpLonLat(lonA, latA, lonB, latB, t) {
  const k = clamp01(t);
  if (k <= 0) return [lonA, latA];
  if (k >= 1) return [lonB, latB];
  const p1 = latA * DEG, l1 = lonA * DEG, p2 = latB * DEG, l2 = lonB * DEG;
  const ax = Math.cos(p1) * Math.cos(l1), ay = Math.sin(p1), az = Math.cos(p1) * Math.sin(l1);
  const bx = Math.cos(p2) * Math.cos(l2), by = Math.sin(p2), bz = Math.cos(p2) * Math.sin(l2);
  const dot = Math.max(-1, Math.min(1, ax * bx + ay * by + az * bz));
  const th = Math.acos(dot);
  if (th < 1e-4) return [lonA, latA];
  const s = Math.sin(th);
  const w0 = Math.sin((1 - k) * th) / s, w1 = Math.sin(k * th) / s;
  const vx = w0 * ax + w1 * bx, vy = w0 * ay + w1 * by, vz = w0 * az + w1 * bz;
  return [Math.atan2(vz, vx) / DEG, Math.asin(Math.max(-1, Math.min(1, vy))) / DEG];
}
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

// Weighted 15-chapter cadence: dot jumps land squarely inside each resting plateau
export const BEATS = [0, ch(1.86), ch(2.86), ch(3.64), ch(4.80), ch(5.32), ch(6.82), ch(7.34), ch(8.72), ch(9.84), ch(10.64), ch(11.82), ch(12.60), ch(13.70), 0.995];

export const CAPTIONS = [
  ['', ''],
  ['Just text your friends.', 'Write in your own language and turn the chats you already love into daily fluency.'],
  ['Locked before it leaves your phone.', 'End-to-end encrypted on your device so your conversations stay completely private.'],
  ['55 languages, anywhere on Earth.', 'Text in your language and acquire any of 55 languages with friends anywhere in the world.'],
  ['Learn where you already talk.', 'New words arrive naturally inside the conversations that are already part of your day.'],
  ['Every person picks their own language.', 'You write in English. They choose Japanese, Spanish, French, Arabic, or 51 more.'],
  ['Translated privately on their device.', 'Your message unlocks right on their phone in the language they want to acquire.'],
  ['Learn from real native voices.', 'Start with a few words, then grow to full messages. Tap any word to hear it.'],
  ['Real conversations make words stick.', 'Words stay with you when they carry real plans, jokes, and memories with friends.'],
  ['Voice notes and photos teach you too.', 'Share a voice note or a photo from your day so everyday moments become live practice.'],
  ['One group chat. Different languages.', 'Everyone texts in their own language while each friend learns the one they picked.'],
  ['Private for every friend in the group.', 'One message fans out across the world and translates privately on every phone.'],
  ['Bring the real world into the chat.', 'Share photos from your kitchen, street, or trip so friends learn what is around them.'],
  ['Every photo becomes spoken vocabulary.', 'Tap objects or printed words in any photo to read them and hear a native voice.'],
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

// Compute globe camera state for Phase 1 (Ch 2–4 localized origin ascent + shortest-arc flight) & Phase 2 (Ch 11–12 pullback + worldwide fan-out + Madrid dive)
export function computeGlobeState(globe, p, vw, vh, maxPan, cfg, route = null) {
  const originId = route?.originId || 'nyc';
  const origLon = route?.origin?.lon ?? -74.01;
  const origLat = route?.origin?.lat ?? 40.71;
  const destId = route?.destId || cfg.city;
  const destLon = route?.dest?.lon ?? cfg.destLon;
  const destLat = route?.dest?.lat ?? cfg.destLat;
  const cafeId = route?.cafeId || 'madrid';
  const cafeLon = route?.cafe?.lon ?? -3.70;
  const cafeLat = route?.cafe?.lat ?? 40.42;

  const gPhase1 = p < 0.5;
  const out = {
    gPhase1, gLon: origLon, gLat: origLat, gRScale: 1, gHl: 0, gArc: 0, gEnvReveal: 0, gFan: 0, gEx: 0,
    gVis: false, gDive: 0, gAscent: 0, gSweep: 0, gDir: 1, gPanX: 0, gPanY: 0,
    gOp: 1, gFxFade: 1, originCity: originId, targetCity: destId, groupOrigin: destId, diveCity: destId,
    groupTargets: route?.groupTargets || null, extraArcPairs: route?.extraLines || null,
    nycAnchor: null, destAnchor: null, hubAnchor: null, landAnchor: null,
  };
  if (gPhase1 && p > ch(2.04) && p < ch(5.32)) {
    const pullback = chSeg(p, 2, 0.38, 0.86);
    const pan0 = chSeg(p, 2, 0.54, 0.90);
    const pan = chSeg(p, 3, 0.00, 0.62);
    const dive = chSeg(p, 4, 0.00, 0.94);
    out.gVis = true;
    out.gDive = dive;
    out.gAscent = 1 - chSeg(p, 2, 0.38, 0.82);
    out.gEnvReveal = chSeg(p, 2, 0.72, 0.94);
    out.gArc = chSeg(p, 3, 0.00, 0.62);
    const [preLon, preLat] = slerpLonLat(origLon, origLat, destLon, destLat, 0.08 * pan0);
    const [curLon, curLat] = slerpLonLat(preLon, preLat, destLon, destLat, pan);
    out.gLon = curLon;
    out.gLat = curLat;
    out.gRScale = logZoom(14.0, 1.0, pullback) * logZoom(1.0, 14.0, dive);
    const rawDest = globe.projectCity(destId, out.gLon, out.gLat, out.gRScale);
    const arcPt = globe.projectArcPoint?.(originId, destId, out.gArc, out.gLon, out.gLat, 1);
    const panXBase = Array.isArray(arcPt)
      ? Math.max(-maxPan, Math.min(maxPan, (arcPt[0] - vw * 0.5) * 0.16 * (1 - dive)))
      : Math.max(-maxPan, Math.min(maxPan, lerp(32, -34, pan) * (1 - dive)));
    out.gPanX = panXBase * pan0 * (1 - dive);
    out.gHl = chSeg(p, 2, 0.56, 0.88);
    out.gSweep = pan;
    out.gFxFade = chSeg(p, 2, 0.56, 0.86) * (1 - seg(dive, 0.04, 0.34));
    out.gOp = 1 - chSeg(p, 5, 0.16, 0.30);
    const origPt = globe.projectCity(originId, out.gLon, out.gLat, out.gRScale);
    out.nycAnchor = [origPt[0] + out.gPanX, origPt[1] + out.gPanY];
    out.destAnchor = [rawDest[0] + out.gPanX, rawDest[1] + out.gPanY];
    out.groupOrigin = originId;
  } else if (!gPhase1 && p > ch(10.72) && p < ch(13.32)) {
    // Strictly sequential Phase 2:
    // 1) Pull back off recipient city (10.96..11.52) -> 2) Fan out 5 global arcs + 14 world lines (11.52..11.92) ->
    // 3) Center Madrid FIRST (12.00..12.34) -> 4) Dive onto centered Madrid with pulsing rings locked on Madrid (12.32..12.92)!
    const pull = seg(p, ch(10.96), ch(11.52));
    const lonPan = chSeg(p, 11, 0.54, 0.92);
    const centerMadrid = chSeg(p, 12, 0.00, 0.34);
    const dive = chSeg(p, 12, 0.32, 0.92);
    out.gVis = true;
    out.gDive = dive;
    out.gAscent = 1 - seg(p, ch(10.96), ch(11.48));
    out.groupOrigin = destId;
    out.diveCity = cafeId;
    const [midLon, midLat] = slerpLonLat(destLon, destLat, cafeLon, cafeLat, 0.45 * lonPan);
    const [curLon, curLat] = slerpLonLat(midLon, midLat, cafeLon, cafeLat, centerMadrid);
    out.gLon = curLon;
    out.gLat = curLat;
    out.gRScale = logZoom(14.0, 0.94, pull) * logZoom(1.0, 11.2 / 0.94, dive);
    out.gHl = 1;
    out.gFan = chSeg(p, 11, 0.52, 0.90);
    out.gEx = chSeg(p, 11, 0.64, 0.96);
    out.gSweep = pull;
    out.gDir = -1;
    const rawCity = globe.projectCity(destId, out.gLon, out.gLat, out.gRScale);
    const rawLand = globe.projectCity(cafeId, out.gLon, out.gLat, out.gRScale);
    out.gPanX = Math.max(-maxPan, Math.min(maxPan, lerp(0, 16, lonPan))) * (1 - centerMadrid);
    out.gFxFade = chSeg(p, 11, 0.44, 0.62) * (1 - seg(dive, 0.04, 0.34));
    out.gOp = seg(p, ch(10.74), ch(10.94)) * (1 - chSeg(p, 13, 0.16, 0.30));
    out.destAnchor = [rawCity[0] + out.gPanX, rawCity[1] + out.gPanY];
    out.hubAnchor = out.destAnchor;
    out.landAnchor = [rawLand[0] + out.gPanX, rawLand[1] + out.gPanY];
  }
  return out;
}

export function createChoreographer() {
  let dom = null;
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
    dom = {
      lyPortal: byId('ly-portal'),
      msgLift: byId('anim-msg-lift'), lockPulse: byId('anim-lock-pulse'), senderHand: byId('anim-sender-hand'),
      orbit1: byId('anim-orbit-1'), orbit2: byId('anim-orbit-2'), pillL: byId('pill-cluster-l'), pillR: byId('pill-cluster-r'),
      pillsL: [1, 2, 3].map((n) => byId(`anim-pill-${n}`)).filter(Boolean),
      pillsR: [4, 5, 6].map((n) => byId(`anim-pill-${n}`)).filter(Boolean),
      tram: byId('anim-tram'), cityBeacon: byId('anim-city-beacon'), curtainL: byId('anim-curtain-l'), curtainR: byId('anim-curtain-r'),
      homeSvg: document.querySelector('#portal-home-rig > svg'),
      readerPhone: byId('smartphone'),
      mainPhotoFrame: byId('main-photo-frame'), flatlayMenu: document.querySelector('.flatlay-photo-menu'),
      flatlayNote: byId('photo-side'), flatlayFrame: byId('slot-flatlay'), livePill: document.querySelector('.live-compose-pill'),
      roomPlanes: { walls: byId('room-plane-walls'), win: byId('room-plane-window'), props: byId('room-plane-props'), rug: byId('room-plane-rug') },
      voiceBridge: byId('voice-bridge'), bridgePaths: qsa('#voice-bridge .bridge-wave'),
      xray1: byId('anim-xray-ring-1'), xray2: byId('anim-xray-ring-2'), brainRig: byId('anim-brain-rig'), synapses,
      loupe: byId('anim-loupe'), scanLine: byId('anim-scan-line'),
      objBoxes: LOUPE_KEYS.map((key) => document.querySelector(`.f-obj-box--${key}`)),
      objTags: LOUPE_KEYS.map((key) => document.querySelector(`.f-obj-tag--${key}`)),
      cafeBulbs: [1, 2, 3, 4, 5, 6].map((n) => byId(`anim-bulb-${n}`)).filter(Boolean),
      cafeChars: [1, 2, 3, 4, 5, 6].map((n) => byId(`anim-char-${n}`)).filter(Boolean),
      cafeTable: byId('cafe-table'), cafeBubs: [1, 2, 3, 4, 5, 6].map((n) => byId(`anim-bub-${n}`)),
      cafeVectorWrap: byId('cafe-vector-wrap'),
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

  function portal(lyPortal, isoCityRig, homeRig, lyRoom, p, vw, vh, mobile = false, destAnchor = null) {
    const d = cache();
    if (lyPortal) d.lyPortal = lyPortal;
    return cityToHomeMatch(isoCityRig, homeRig, lyRoom, d, p, vw, vh, mobile, destAnchor, HELPERS);
  }

  return {
    resetCache: () => { dom = null; },
    hero: (lyTitle, p, vh) => heroMatch(lyTitle, p, vh, HELPERS),
    desk: (lyCompose, pcMaya, senderBlockRig, carrierEnv, p, vw, vh, mobile = false, nycAnchor = null) => deskToBlockToNycMatch(lyCompose, pcMaya, senderBlockRig, carrierEnv, cache(), p, vw, vh, mobile, nycAnchor, HELPERS),
    globeFx,
    portal,
    roomFx: (roomBackdrop, profileRig, phoneDeck, p, vw, vh, pipOpen, mobile = false, portal = null) => roomWithReaderToPhoneMatch(roomBackdrop, profileRig, phoneDeck, cache(), p, vw, vh, pipOpen, mobile, HELPERS, portal),
    groupCarriers: (carrierEls, p, vw, vh, hubAnchor = null) => groupCarriersMatch(carrierEls, p, vw, vh, hubAnchor, HELPERS),
    flatlayToCafe: (lyPhoto, photoWrap, lyFinale, cafeStage, slotCafe, finaleCta, p, vw, vh, mobile, landAnchor = null, inCafeLoop = false) => flatlayToCafeMatch(lyPhoto, photoWrap, lyFinale, cafeStage, slotCafe, finaleCta, cache(), p, vw, vh, mobile, landAnchor, HELPERS, inCafeLoop),
  };
}
