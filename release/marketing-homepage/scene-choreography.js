/* Direct 1:1 linear weighted 16-chapter choreography — zero damping, pure f(p) continuity */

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

const FLATLAY_PHOTO = { x: 80, y: 90, w: 640, h: 480 };
const LOUPE_TARGETS = [
  { key: 'plant', pctX: 0.27, pctY: 0.21, uStart: 0.20 },
  { key: 'coffee', pctX: 0.26, pctY: 0.60, uStart: 0.23 },
  { key: 'bread', pctX: 0.51, pctY: 0.48, uStart: 0.26 },
  { key: 'book', pctX: 0.72, pctY: 0.76, uStart: 0.29 },
].map((t) => ({ ...t, x: FLATLAY_PHOTO.x + FLATLAY_PHOTO.w * t.pctX, y: FLATLAY_PHOTO.y + FLATLAY_PHOTO.h * t.pctY }));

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
  if (gPhase1 && p > ch(2.26) && p < ch(4.60)) {
    const pullback = chSeg(p, 2, 0.26, 0.78);
    const pan0 = chSeg(p, 2, 0.45, 0.85);
    const pan = chSeg(p, 3, 0.00, 0.52);
    const dive = chSeg(p, 4, 0.00, 0.54);
    out.gVis = true;
    out.gDive = dive;
    out.gAscent = 1 - chSeg(p, 2, 0.28, 0.72);
    out.gArc = chSeg(p, 3, 0.00, 0.52);
    out.gLon = lerp(lerp(-74.0, -70, pan0), cfg.destLon, pan);
    out.gLat = lerp(lerp(40.7, 36, pan0), cfg.destLat, pan);
    out.gRScale = logZoom(11.5, 1.0, pullback) * logZoom(1.0, 14.0, dive);
    const rawDest = globe.projectCity(cfg.city, out.gLon, out.gLat, out.gRScale);
    const arcPt = globe.projectArcPoint?.('nyc', cfg.city, out.gArc, out.gLon, out.gLat, 1);
    const panXBase = Array.isArray(arcPt)
      ? Math.max(-maxPan, Math.min(maxPan, (arcPt[0] - vw * 0.5) * 0.16 * (1 - dive)))
      : Math.max(-maxPan, Math.min(maxPan, lerp(32, -34, pan) * (1 - dive)));
    out.gPanX = panXBase * pan0 * (1 - dive);
    out.gHl = chSeg(p, 2, 0.56, 0.86);
    out.gSweep = pan;
    out.gFxFade = seg(chSeg(p, 2, 0.56, 0.82), 0, 1) * (1 - seg(dive, 0.06, 0.34));
    out.gOp = seg(chSeg(p, 2, 0.26, 0.46), 0, 1) * (dive > 0.68 ? 1 - seg(dive, 0.68, 0.98) : 1);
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
      mainPhotoFrame: byId('main-photo-frame'), flatlayMenu: document.querySelector('.flatlay-photo-menu'), flatlayNote: byId('photo-side'), flatlayFrame: byId('slot-flatlay'), livePill: document.querySelector('.live-compose-pill'),
      roomPlanes: { walls: byId('room-plane-walls'), win: byId('room-plane-window'), props: byId('room-plane-props'), rug: byId('room-plane-rug') },
      voiceBridge: byId('voice-bridge'), bridgePaths: qsa('#voice-bridge .bridge-wave'),
      xray1: byId('anim-xray-ring-1'), xray2: byId('anim-xray-ring-2'), brainRig: byId('anim-brain-rig'), synapses,
      arcs, envs: [1, 2, 3, 4].map((n) => byId(`anim-env-${n}`)), devs: [1, 2, 3, 4].map((n) => byId(`anim-dev-${n}`)), pings: [1, 2, 3, 4].map((n) => byId(`anim-ping-${n}`)),
      loupe: byId('anim-loupe'), scanLine: byId('anim-scan-line'),
      objBoxes: LOUPE_TARGETS.map((t) => document.querySelector(`.f-obj-box--${t.key}`)),
      objTags: LOUPE_TARGETS.map((t) => document.querySelector(`.f-obj-tag--${t.key}`)),
      cafeBulbs: [1, 2, 3, 4, 5, 6].map((n) => byId(`anim-bulb-${n}`)).filter(Boolean),
      cafeChars: [1, 2, 3, 4, 5, 6].map((n) => byId(`anim-char-${n}`)).filter(Boolean),
      cafeTable: byId('cafe-table'), cafeBubs: [1, 2, 3, 4, 5, 6].map((n) => byId(`anim-bub-${n}`)),
    };
    dom.bridgePaths.forEach((bp) => { bp.setAttribute('pathLength', '100'); bp.style.strokeDasharray = '100 100'; });
    return dom;
  }

  function resetCache() { dom = null; }

  // Ch 0 -> Ch 1 u=0.12: Hero copy glides straight UP while Maya's desk centers
  function hero(lyTitle, p, vh) {
    const t = seg(p, 0, ch(1.12));
    setClip(lyTitle, 'none');
    showEl(lyTitle, t < 0.99, 1 - seg(t, 0.55, 1.0), `translate3d(0, ${lerp(0, -vh * 0.72, t).toFixed(1)}px, 0)`);
    if (lyTitle) lyTitle.style.pointerEvents = 'none';
    const copy = lyTitle?.querySelector('.hero-copy');
    if (copy) copy.style.pointerEvents = t < 0.35 ? 'auto' : 'none';
  }

  // Ch 0 -> Ch 1 (type, press, lock) -> Ch 2 (desk shrinks into brownstone window -> block pulls up to NYC beacon)
  function desk(lyCompose, pcMaya, senderBlockRig, p, vw, vh, mobile = false, nycAnchor = null) {
    const centerT = seg(p, 0, ch(1.12));
    const blockIn = chSeg(p, 2, 0.00, 0.30);
    const blockReveal = chSeg(p, 2, 0.00, 0.28);
    const blockOut = chSeg(p, 2, 0.30, 0.58);
    const deskOp = 1 - chSeg(p, 2, 0.24, 0.44);
    const blockOp = chSeg(p, 2, 0.00, 0.16) * (1 - chSeg(p, 2, 0.36, 0.52));
    const startX = mobile ? 0 : vw * 0.19;
    const startY = mobile ? vh * (vh < 700 ? 0.145 : 0.165) : -vh * 0.01;
    const startS = mobile ? (vh < 700 ? 0.72 : 0.80) : 0.88;
    const ax = nycAnchor ? nycAnchor[0] - vw * 0.5 : 0;
    const ay = nycAnchor ? nycAnchor[1] - vh * (mobile ? 0.41 : 0.44) : 0;

    setClip(lyCompose, 'none');
    showEl(lyCompose, p < ch(2.64), p < ch(2.64) ? 1 : 0, 'translate3d(0, 0px, 0)');
    if (pcMaya) {
      const cx = lerp(lerp(startX, 0, centerT), ax, blockOut);
      const cy = lerp(lerp(startY, 0, centerT), ay, blockOut);
      const sc = lerp(startS, 1.0, centerT) * logZoom(1.0, 0.25, blockIn) * logZoom(1.0, 0.20, blockOut);
      showEl(pcMaya, p < ch(2.50) && deskOp > 0.004, deskOp, `translate3d(${cx.toFixed(1)}px, ${cy.toFixed(1)}px, 0) scale(${sc.toFixed(3)})`);
    }
    if (senderBlockRig) {
      const bVis = p >= ch(1.94) && p < ch(2.64) && blockOp > 0.002;
      const bSc = logZoom(1.95, 1.0, blockReveal) * logZoom(1.0, 0.20, blockOut);
      senderBlockRig.style.transformOrigin = '50% 47.56%';
      showEl(senderBlockRig, bVis, blockOp, `translate3d(calc(-50% + ${lerp(0, ax, blockOut).toFixed(1)}px), calc(-50% + ${lerp(0, ay, blockOut).toFixed(1)}px), 0) scale(${bSc.toFixed(3)})`);
    }

    const d = cache();
    if (d.livePill) {
      const pillOp = 1 - chSeg(p, 2, 0.00, 0.12);
      d.livePill.style.opacity = pillOp.toFixed(3);
      d.livePill.style.visibility = pillOp > 0.01 ? 'visible' : 'hidden';
    }
    if (d.msgLift) {
      const mT = seg(p, ch(1.56), ch(2.40));
      const arcX = lerp(0, 146, mT), arcY = lerp(16, -138, mT) - Math.sin(mT * Math.PI) * 34;
      const op = mT <= 0.001 ? 0.18 : Math.min(1, 0.25 + mT * 1.4) * (1 - seg(mT, 0.78, 1.0) * 0.45);
      d.msgLift.style.transform = `translate3d(${arcX.toFixed(1)}px, ${arcY.toFixed(1)}px, 0) rotate(${lerp(-6, 16, mT).toFixed(1)}deg) scale(${lerp(0.84, 1.08, Math.sin(mT * Math.PI) * 0.8 + mT * 0.2).toFixed(3)})`;
      d.msgLift.style.opacity = op.toFixed(3);
    }
    if (d.lockPulse) {
      const lT = chSeg(p, 1, 0.54, 0.80);
      d.lockPulse.style.transform = `scale(${(lT <= 0 ? 0.88 : 1 + Math.sin(lT * Math.PI) * 0.24).toFixed(3)})`;
      d.lockPulse.style.opacity = lerp(0.45, 1.0, lT).toFixed(3);
    }
    if (d.senderHand) {
      const hEnv = p >= ch(1.10) && p <= ch(1.44) ? Math.sin(chSeg(p, 1, 0.10, 0.44) * Math.PI) : 0;
      d.senderHand.style.transform = `rotate(${(Math.sin(p * 260) * hEnv * 2.2).toFixed(2)}deg)`;
    }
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

  // Ch 4 (City after orbital dive) -> Ch 5 (Scale-matched Townhouse) -> Ch 6 (clean glass window zoom)
  function portal(lyPortal, isoCityRig, homeRig, p, vw, vh, mobile = false, destAnchor = null) {
    const d = cache();
    if (p <= ch(4.24) || p >= ch(6.46)) {
      setClip(lyPortal, 'none'); setClip(homeRig, 'none');
      showEl(lyPortal, false, 0); showEl(isoCityRig, false, 0); showEl(homeRig, false, 0);
      return;
    }
    setClip(lyPortal, 'none'); setClip(homeRig, 'none');
    showEl(lyPortal, true, 1);

    if (p < ch(5.48)) {
      const enterT = chSeg(p, 4, 0.30, 0.56);
      const pushT = chSeg(p, 5, 0.00, 0.42);
      const cityScale = logZoom(0.42, 1.0, enterT) * logZoom(1.0, 3.2, pushT);
      const ax = destAnchor ? destAnchor[0] - vw * 0.5 : 0;
      const ay = destAnchor ? destAnchor[1] - vh * (mobile ? 0.41 : 0.44) : 0;
      const cityOp = seg(enterT, 0.0, 0.48) * (1 - chSeg(p, 5, 0.18, 0.46));
      if (isoCityRig) isoCityRig.style.transformOrigin = '49.68% 34.76%';
      showEl(isoCityRig, enterT > 0.01 && cityOp > 0.004, cityOp, `translate3d(calc(-50% + ${lerp(ax, 0, enterT).toFixed(1)}px), calc(-50% + ${lerp(ay, 0, enterT).toFixed(1)}px), 0) scale(${cityScale.toFixed(3)})`);
      if (d.tram) {
        const tTram = chSeg(p, 4, 0.32, 0.96);
        d.tram.style.transform = `translate3d(${lerp(-48.5, 64.1, tTram).toFixed(1)}px, ${lerp(28.0, -37.0, tTram).toFixed(1)}px, 0)`;
      }
    } else showEl(isoCityRig, false, 0);

    if (p > ch(4.98)) {
      const hIn = chSeg(p, 5, 0.00, 0.44);
      const hPush = chSeg(p, 6, 0.00, 0.32);
      const hOp = chSeg(p, 5, 0.10, 0.44) * (1 - chSeg(p, 6, 0.08, 0.28));
      const cr = hIn < 0.99 ? isoCityRig?.getBoundingClientRect?.() : null;
      const bx = cr && cr.width > 12 ? cr.left + cr.width * 0.4968 - vw * 0.5 : 0;
      const by = cr && cr.height > 12 ? cr.top + cr.height * 0.3476 - vh * 0.44 : 0;
      showEl(homeRig, hOp > 0.004, hOp);
      const homeSvg = d.homeSvg || homeRig?.querySelector('svg');
      if (homeSvg) {
        homeSvg.style.transformOrigin = '40.52% 49.07%';
        homeSvg.style.transform = `translate3d(${lerp(bx, 0, hIn).toFixed(1)}px, ${lerp(by, 0, hIn).toFixed(1)}px, 0) scale(${(logZoom(0.56, 1.0, hIn) * logZoom(1.0, 7.6, hPush)).toFixed(3)})`;
      }
      const curtT = chSeg(p, 5, 0.58, 0.94);
      if (d.curtainL) d.curtainL.style.transform = `translate3d(${lerp(0, -40, curtT).toFixed(1)}px, ${lerp(0, -18, curtT).toFixed(1)}px, 0)`;
      if (d.curtainR) d.curtainR.style.transform = `translate3d(${lerp(0, 40, curtT).toFixed(1)}px, ${lerp(0, 18, curtT).toFixed(1)}px, 0)`;
    } else showEl(homeRig, false, 0);
  }

  function roomFx(roomBackdrop, profileRig, p, vw, vh, pipOpen, dollyOut, mobile = false) {
    const d = cache();
    const panT = chSeg(p, 6, 0.06, 0.32);
    const roomX = (mobile ? lerp(vw * 0.04, -vw * 0.04, panT) : lerp(vw * 0.085, -vw * 0.045, panT)) * (1 - dollyOut * 0.8);
    showEl(roomBackdrop, panT > 0.005, seg(panT, 0.0, 0.65), `translate3d(calc(-50% + ${roomX.toFixed(1)}px), -50%, 0) scale(${(logZoom(1.22, 1.04, panT) * lerp(1.0, 0.92, dollyOut)).toFixed(3)})`);

    const pDelta = lerp(1, -1, panT);
    const { walls, win, props, rug } = d.roomPlanes;
    if (win) win.style.transform = `translate3d(${(pDelta * 12).toFixed(1)}px, 0, 0)`;
    if (walls) walls.style.transform = `translate3d(${(pDelta * 22).toFixed(1)}px, 0, 0)`;
    if (props) props.style.transform = `translate3d(${(pDelta * 36).toFixed(1)}px, 0, 0)`;
    if (rug) rug.style.transform = `translate3d(${(pDelta * 46).toFixed(1)}px, 0, 0)`;

    if (d.voiceBridge) {
      d.voiceBridge.style.opacity = clamp01(pipOpen * 1.35).toFixed(3);
      d.bridgePaths.forEach((bp, i) => { bp.style.strokeDashoffset = (100 * (1 - seg(pipOpen, 0.08 + i * 0.08, 0.92))).toFixed(1); });
    }

    const brainZoom = mobile ? logZoom(1.08, 1.0, dollyOut) : logZoom(1.12, 0.96, dollyOut);
    showEl(profileRig, dollyOut > 0.34, seg(dollyOut, 0.34, 0.72), `translate3d(-50%, -50%, 0) scale(${brainZoom.toFixed(3)})`);
    const ringT = chSeg(p, 8, 0.22, 0.50);
    if (d.xray1) { d.xray1.style.opacity = (ringT * 0.86).toFixed(3); d.xray1.style.transform = `scale(${lerp(0.84, 1.0, ringT).toFixed(3)})`; }
    if (d.xray2) { d.xray2.style.opacity = (ringT * 0.62).toFixed(3); d.xray2.style.transform = `scale(${lerp(0.78, 1.0, ringT).toFixed(3)})`; }
    if (d.brainRig) d.brainRig.style.opacity = lerp(0.68, 1.0, ringT).toFixed(3);
    d.synapses.forEach((s, i) => {
      const st = chSeg(p, 8, 0.22 + i * 0.04, 0.34 + i * 0.04);
      if (s.core) { s.core.style.strokeDashoffset = (100 * (1 - st)).toFixed(1); s.core.style.opacity = (st > 0.01 ? 0.98 : 0).toFixed(3); }
      if (s.aura) s.aura.style.opacity = lerp(0.08, 0.72, st).toFixed(3);
    });
    const sr = d.readerPhone?.getBoundingClientRect?.();
    if (sr && sr.width > 4) return [sr.left + sr.width * 0.5 - vw * 0.5, sr.top + sr.height * 0.5 - vh * 0.45];
    return [mobile ? 18 : 26, mobile ? 26 : 36];
  }

  // Ch 11 (4-Device Separate Locks): symmetric radial expansion from center lock -> Ch 12 shrinks to NYC hub
  function groupIso(lyGroupIso, groupIsoSlot, p, vw, vh, mobile = false, globeHubAnchor = null) {
    if (p <= ch(10.96) || p >= ch(12.44)) {
      showEl(lyGroupIso, false, 0, 'translate3d(0, 0px, 0) scale(1)'); showEl(groupIsoSlot, false, 0);
      return [0.5, mobile ? 0.28 : 0.49];
    }
    const radialIn = chSeg(p, 11, 0.00, 0.42);
    const pullOut = chSeg(p, 12, 0.00, 0.40);
    const tx = globeHubAnchor ? lerp(0, globeHubAnchor[0] - vw * 0.5, pullOut) : 0;
    const ty = globeHubAnchor ? lerp(0, globeHubAnchor[1] - vh * 0.5, pullOut) : 0;
    const op = seg(radialIn, 0.0, 0.45) * (pullOut > 0.34 ? 1 - seg(pullOut, 0.34, 0.82) : 1);
    const sc = logZoom(0.28, 1.0, radialIn) * logZoom(1.0, 0.16, pullOut);
    showEl(lyGroupIso, op > 0.004, op, `translate3d(${tx.toFixed(1)}px, ${ty.toFixed(1)}px, 0) scale(${sc.toFixed(3)})`);
    showEl(groupIsoSlot, true, 1, 'translate3d(0, 0px, 0) scale(1)');

    const d = cache();
    const gmRoot = mobile ? byId('group-iso-mobile') : null;
    if (gmRoot) {
      [...gmRoot.querySelectorAll('.gm-card[data-gm-idx]')]
        .sort((a, b) => (Number(a.dataset.gmIdx) || 0) - (Number(b.dataset.gmIdx) || 0))
        .forEach((card, i) => {
          const kt = chSeg(p, 11, 0.16 + i * 0.04, 0.38 + i * 0.04);
          card.style.opacity = '1';
          card.style.transform = `translate3d(0, ${lerp(12, 0, kt).toFixed(1)}px, 0) scale(${lerp(0.65, 1.0, kt).toFixed(3)})`;
          card.classList.toggle('is-lit', kt > 0.85);
        });
    }
    for (let i = 0; i < 4; i += 1) {
      const envT = chSeg(p, 11, 0.18 + i * 0.05, 0.44 + i * 0.05);
      const wake = seg(envT, 0.58, 1.0);
      if (d.arcs[i]) d.arcs[i].style.opacity = lerp(0.25, 0.95, envT).toFixed(3);
      if (d.envs[i] && d.arcs[i] && arcLens[i] > 0) {
        const pt = getArcPoint(d.arcs[i], arcLens[i], Math.min(0.86, envT * 0.86));
        if (pt) {
          d.envs[i].setAttribute('transform', `translate(${pt.x.toFixed(1)},${pt.y.toFixed(1)}) rotate(${pt.deg.toFixed(1)})`);
          d.envs[i].style.opacity = (Math.min(1, seg(envT, 0.0, 0.14) * 1.2) * (1 - seg(wake, 0.52, 0.92))).toFixed(3);
        }
      }
      if (d.devs[i]) { d.devs[i].style.opacity = lerp(0.76, 1.0, wake).toFixed(3); d.devs[i].style.transform = `scale(${(1 + Math.sin(wake * Math.PI) * 0.055).toFixed(3)})`; }
      if (d.pings[i]) { d.pings[i].style.opacity = (Math.sin(wake * Math.PI) * 0.95).toFixed(3); d.pings[i].style.transform = `scale(${lerp(0.75, 1.38, wake).toFixed(3)})`; }
    }
    const hr = mobile ? d.gmHub?.getBoundingClientRect?.() : null;
    if (hr && hr.width > 10) return [(hr.left + hr.width * 0.5) / vw, (hr.top + hr.height * 0.5) / vh];
    return [0.5, mobile ? 0.28 : 0.49];
  }

  // Ch 14 (Photo Flat-Lay): tilt-free arrival, tags by 0.34, loupe out by 0.44, calm hold 0.44..1.00
  function flatlay(lyPhoto, photoWrap, p, vw, vh, mobile, landAnchor = null) {
    if (p <= ch(13.94) || p >= ch(15.44)) { setClip(lyPhoto, 'none'); showEl(lyPhoto, false, 0); return; }
    const inT = chSeg(p, 14, 0.00, 0.22);
    const pushIntoCafe = chSeg(p, 15, 0.00, 0.42);
    const op = seg(inT, 0.0, 0.45) * (1 - seg(pushIntoCafe, 0.38, 0.88));
    setClip(lyPhoto, 'none');
    showEl(lyPhoto, op > 0.004, op);
    if (lyPhoto && p >= ch(15.02)) lyPhoto.style.pointerEvents = 'none';

    const ax = landAnchor ? landAnchor[0] - vw * 0.5 : -vw * 0.04;
    const ay = landAnchor ? landAnchor[1] - vh * 0.46 : -vh * 0.04;
    const sc = logZoom(0.52, 1.0, inT) * logZoom(1.0, mobile ? 1.75 : 2.35, pushIntoCafe);
    const d = cache();
    let pOffX = 0, pOffY = 0;
    if (pushIntoCafe > 0.001 && d.mainPhotoFrame && photoWrap && d.mainPhotoFrame.offsetParent === photoWrap) {
      const localDx = d.mainPhotoFrame.offsetLeft + d.mainPhotoFrame.offsetWidth * 0.5 - photoWrap.offsetWidth * 0.5;
      const localDy = d.mainPhotoFrame.offsetTop + d.mainPhotoFrame.offsetHeight * 0.5 - photoWrap.offsetHeight * 0.5;
      const wrapCx = photoWrap.offsetLeft + photoWrap.offsetWidth * 0.5;
      const wrapCy = photoWrap.offsetTop + photoWrap.offsetHeight * 0.5;
      pOffX = (vw * 0.5 - wrapCx - localDx * sc) * pushIntoCafe;
      pOffY = (vh * 0.5 - wrapCy - localDy * sc) * pushIntoCafe;
    }
    if (photoWrap) photoWrap.style.transform = `translate3d(${(lerp(ax, 0, inT) + pOffX).toFixed(1)}px, ${(lerp(ay, 0, inT) + pOffY).toFixed(1)}px, 0) scale(${sc.toFixed(3)})`;
    const sideOp = 1 - chSeg(p, 15, 0.00, 0.16);
    if (d.flatlayMenu) d.flatlayMenu.style.opacity = sideOp.toFixed(3);
    if (d.flatlayNote) d.flatlayNote.style.opacity = sideOp.toFixed(3);
    if (d.flatlayFrame) d.flatlayFrame.style.opacity = sideOp.toFixed(3);
    LOUPE_TARGETS.forEach((t, i) => {
      const lit = chSeg(p, 14, t.uStart, t.uStart + 0.05) * sideOp;
      if (d.objBoxes[i]) d.objBoxes[i].style.opacity = lit.toFixed(3);
      if (d.objTags[i]) d.objTags[i].style.opacity = lit.toFixed(3);
    });
    if (!mobile) {
      if (d.scanLine) {
        const scanT = chSeg(p, 14, 0.18, 0.38);
        d.scanLine.style.transform = `translate3d(0, ${lerp(-158, 294, scanT).toFixed(1)}px, 0)`;
        d.scanLine.style.opacity = (Math.sin(scanT * Math.PI) * 0.92).toFixed(3);
      }
      if (d.loupe) {
        const lt = chSeg(p, 14, 0.18, 0.36) * 3;
        const idx = Math.min(2, Math.floor(lt)), a = LOUPE_TARGETS[idx], b = LOUPE_TARGETS[idx + 1], frac = lt - idx;
        const loupeFade = chSeg(p, 14, 0.15, 0.20) * (1 - chSeg(p, 14, 0.36, 0.44));
        d.loupe.setAttribute('transform', `translate(${lerp(a.x, b.x, frac).toFixed(1)} ${lerp(a.y, b.y, frac).toFixed(1)})`);
        d.loupe.style.opacity = loupeFade.toFixed(3);
      }
    }
  }

  // Ch 15 (Shared Café Finale): centered full-bleed crossfade with zero asymmetric right-edge gap
  function finale(lyFinale, slotCafe, finaleCta, p) {
    if (p <= ch(14.96)) {
      setClip(lyFinale, 'none'); lyFinale?.classList.remove('is-active'); slotCafe?.classList.remove('is-active');
      showEl(lyFinale, false, 0); showEl(slotCafe, false, 0);
      return;
    }
    const finIn = chSeg(p, 15, 0.06, 0.48);
    const finOp = seg(chSeg(p, 15, 0.16, 0.48), 0, 1);
    setClip(lyFinale, 'none');
    showEl(lyFinale, finOp > 0.004, finOp);
    showEl(slotCafe, true, 1, `scale(${lerp(1.16, 1.0, finIn).toFixed(3)})`);
    const finOn = finOp > 0.25;
    lyFinale?.classList.toggle('is-active', finOn);
    slotCafe?.classList.toggle('is-active', finOn);
    const d = cache();
    d.cafeBulbs.forEach((el) => setTranslate(el, 0, lerp(-24, 0, finIn)));
    d.cafeChars.forEach((el) => setTranslate(el, 0, lerp(10, 0, finIn)));
    setTranslate(d.cafeTable, 0, lerp(16, 0, finIn));
    d.cafeBubs.forEach((bub, i) => {
      if (!bub) return;
      const bt = chSeg(p, 15, 0.38 + i * 0.03, 0.49 + i * 0.03);
      bub.style.opacity = bt.toFixed(3);
      bub.style.transform = `translate3d(0, ${lerp(14, 0, bt).toFixed(1)}px, 0) scale(${lerp(0.84, 1.0, bt).toFixed(3)})`;
    });
    if (finaleCta) {
      const ct = chSeg(p, 15, 0.48, 0.68);
      finaleCta.style.opacity = ct.toFixed(3);
      finaleCta.style.transform = `translate3d(-50%, ${lerp(20, 0, ct).toFixed(1)}px, 0)`;
    }
  }

  return { resetCache, hero, desk, globeFx, portal, roomFx, groupIso, flatlay, finale };
}
