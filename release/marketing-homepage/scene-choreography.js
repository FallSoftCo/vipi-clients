/* Bidirectional 13-beat camera choreography — connected physical transitions, zero circle wipes */

export const clamp01 = (v) => (v < 0 ? 0 : v > 1 ? 1 : v);
export const seg = (p, a, b) => clamp01((p - a) / Math.max(0.0001, b - a));
export const easeIO = (t) => (t < 0.5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2);
export const easeOut = (t) => 1 - Math.pow(1 - clamp01(t), 3);
export const lerp = (a, b, t) => a + (b - a) * t;
export const logZoom = (s0, s1, t) => s0 * Math.pow(s1 / s0, clamp01(t));

// Derived strictly from .flatlay-photo-main (80,90,640x480 inside 1160x660) & .f-obj-tag % centers
const FLATLAY_PHOTO = { x: 80, y: 90, w: 640, h: 480 };
const LOUPE_TARGETS = [
  { key: 'plant', pctX: 0.27, pctY: 0.21, start: 0.888 },
  { key: 'coffee', pctX: 0.26, pctY: 0.60, start: 0.895 },
  { key: 'bread', pctX: 0.51, pctY: 0.48, start: 0.901 },
  { key: 'book', pctX: 0.72, pctY: 0.76, start: 0.907 },
].map((t) => ({
  ...t,
  x: FLATLAY_PHOTO.x + FLATLAY_PHOTO.w * t.pctX,
  y: FLATLAY_PHOTO.y + FLATLAY_PHOTO.h * t.pctY,
}));

export function showEl(el, vis, op, tf) {
  if (!el) return;
  const o = clamp01(op);
  el.style.visibility = vis ? 'visible' : 'hidden';
  el.style.opacity = o.toFixed(3);
  el.style.pointerEvents = vis && o > 0.5 ? 'auto' : 'none';
  el.classList.toggle('is-paused', !vis);
  if (tf !== undefined) el.style.transform = tf;
}

export function setClip(el, val) {
  if (el) el.style.clipPath = val;
}

// Exact 30° isometric glass polygon inside scene-04b-iso-home.svg (#portal-glass-glow)
const HOME_WIN_PTS = [[393.2, 350.0], [497.4, 410.1], [497.4, 477.8], [393.2, 417.6]];
const VIEW_CORNERS = [[0, 0], [100, 0], [100, 100], [0, 100]];
function setIsoWindowPortal(el, svgEl, t, vw, vh) {
  if (!el) return;
  if (t >= 0.999) { el.style.clipPath = 'none'; return; }
  const ctm = svgEl?.getScreenCTM?.();
  if (!ctm || !vw || !vh) { setRectPortal(el, t, svgEl?.getBoundingClientRect?.(), vw, vh, 8); return; }
  const poly = HOME_WIN_PTS.map(([x, y], i) => {
    const sx = (ctm.a * x + ctm.c * y + ctm.e) / vw * 100;
    const sy = (ctm.b * x + ctm.d * y + ctm.f) / vh * 100;
    const tx = VIEW_CORNERS[i][0], ty = VIEW_CORNERS[i][1];
    return `${lerp(sx, tx, t).toFixed(2)}% ${lerp(sy, ty, t).toFixed(2)}%`;
  }).join(', ');
  el.style.clipPath = `polygon(${poly})`;
}

// Rectangular rounded glass/photo portal expanding strictly from a live DOM element rect
export function setRectPortal(el, t, rect, vw, vh, radiusStart = 12) {
  if (!el) return;
  if (t >= 0.999) { el.style.clipPath = 'none'; return; }
  const ok = rect && rect.width > 12 && rect.height > 12;
  const t0 = ok ? Math.max(0, Math.min(48, (rect.top / vh) * 100)) : 34;
  const r0 = ok ? Math.max(0, Math.min(54, ((vw - rect.right) / vw) * 100)) : 34;
  const b0 = ok ? Math.max(0, Math.min(48, ((vh - rect.bottom) / vh) * 100)) : 34;
  const l0 = ok ? Math.max(0, Math.min(48, (rect.left / vw) * 100)) : 34;
  el.style.clipPath = `inset(${lerp(t0, 0, t).toFixed(2)}% ${lerp(r0, 0, t).toFixed(2)}% ${lerp(b0, 0, t).toFixed(2)}% ${lerp(l0, 0, t).toFixed(2)}% round ${lerp(radiusStart, 0, t).toFixed(1)}px)`;
}

const setTranslate = (el, x, y) => { if (el) el.style.translate = `${x.toFixed(1)}px ${y.toFixed(1)}px`; };

function getArcPoint(path, len, t) {
  if (!path || !len) return null;
  const d = clamp01(t) * len;
  const pt = path.getPointAtLength(d);
  const delta = 2.5;
  const p0 = path.getPointAtLength(Math.max(0, d - delta));
  const p1 = path.getPointAtLength(Math.min(len, d + delta));
  let deg = Math.atan2(p1.y - p0.y, p1.x - p0.x) * (180 / Math.PI);
  if (deg > 90) deg -= 180;
  else if (deg < -90) deg += 180;
  return { x: pt.x, y: pt.y, deg };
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
      if (core) {
        core.setAttribute('pathLength', '100');
        core.style.strokeDasharray = '100 100';
      }
      return { g, core, aura };
    });
    const arcs = [1, 2, 3, 4].map((n) => byId(`anim-arc-${n}`));
    arcLens = arcs.map((a) => {
      try { return a?.getTotalLength?.() || 0; } catch { return 0; }
    });
    dom = {
      heroPlanes: {
        sky: byId('hero-plane-sky'),
        arc: byId('hero-plane-arc'),
        left: byId('hero-plane-left'),
        right: byId('hero-plane-right'),
      },
      msgLift: byId('anim-msg-lift'),
      lockPulse: byId('anim-lock-pulse'),
      senderHand: byId('anim-sender-hand'),
      orbit1: byId('anim-orbit-1'),
      orbit2: byId('anim-orbit-2'),
      pillL: byId('pill-cluster-l'),
      pillR: byId('pill-cluster-r'),
      pillsL: [1, 2, 3].map((n) => byId(`anim-pill-${n}`)).filter(Boolean),
      pillsR: [4, 5, 6].map((n) => byId(`anim-pill-${n}`)).filter(Boolean),
      tram: byId('anim-tram'),
      curtainL: byId('anim-curtain-l'),
      curtainR: byId('anim-curtain-r'),
      homeGlass: byId('portal-glass-glow'),
      homeSvg: document.querySelector('#portal-home-rig > svg'),
      readerPhone: byId('smartphone'),
      gmHub: document.querySelector('#group-iso-mobile .gm-hub'),
      mainPhotoFrame: byId('main-photo-frame'),
      flatlayMenu: document.querySelector('.flatlay-photo-menu'),
      flatlayNote: byId('photo-side'),
      roomPlanes: {
        walls: byId('room-plane-walls'),
        win: byId('room-plane-window'),
        props: byId('room-plane-props'),
        rug: byId('room-plane-rug'),
      },
      voiceBridge: byId('voice-bridge'),
      bridgePaths: qsa('#voice-bridge .bridge-wave'),
      xray1: byId('anim-xray-ring-1'),
      xray2: byId('anim-xray-ring-2'),
      brainRig: byId('anim-brain-rig'),
      synapses,
      arcs,
      envs: [1, 2, 3, 4].map((n) => byId(`anim-env-${n}`)),
      devs: [1, 2, 3, 4].map((n) => byId(`anim-dev-${n}`)),
      pings: [1, 2, 3, 4].map((n) => byId(`anim-ping-${n}`)),
      loupe: byId('anim-loupe'),
      scanLine: byId('anim-scan-line'),
      objBoxes: LOUPE_TARGETS.map((t) => document.querySelector(`.f-obj-box--${t.key}`)),
      objTags: LOUPE_TARGETS.map((t) => document.querySelector(`.f-obj-tag--${t.key}`)),
      cafeBulbs: [1, 2, 3, 4, 5, 6].map((n) => byId(`anim-bulb-${n}`)).filter(Boolean),
      cafeChars: [1, 2, 3, 4, 5, 6].map((n) => byId(`anim-char-${n}`)).filter(Boolean),
      cafeTable: byId('cafe-table'),
      cafeBubs: [1, 2, 3, 4, 5, 6].map((n) => byId(`anim-bub-${n}`)),
    };
    dom.bridgePaths.forEach((bp) => {
      bp.setAttribute('pathLength', '100');
      bp.style.strokeDasharray = '100 100';
    });
    return dom;
  }

  function resetCache() {
    dom = null;
  }

  // Beat 0 -> Beat 1: Continuous vertical diorama poster push (0.020..0.080)
  function hero(lyTitle, p, vh) {
    const t = easeIO(seg(p, 0.020, 0.080));
    const y = lerp(0, -vh, t);
    setClip(lyTitle, 'none');
    showEl(lyTitle, p < 0.083, 1, `translate3d(0, ${y.toFixed(1)}px, 0)`);
    const { sky, arc, left, right } = cache().heroPlanes;
    if (sky) sky.style.transform = `translate3d(0, ${lerp(0, 28, t).toFixed(1)}px, 0)`;
    if (arc) arc.style.transform = `translate3d(0, ${lerp(0, -24, t).toFixed(1)}px, 0)`;
    if (left) left.style.transform = `translate3d(${lerp(0, -72, t).toFixed(1)}px, ${lerp(0, 14, t).toFixed(1)}px, 0)`;
    if (right) right.style.transform = `translate3d(${lerp(0, 72, t).toFixed(1)}px, ${lerp(0, 14, t).toFixed(1)}px, 0)`;
  }

  // Beat 1 -> Beat 2: Rides up beneath Hero, then zooms smoothly straight down onto NYC pin on the globe
  function desk(lyCompose, pcMaya, p, vw, vh, nycAnchor = null) {
    const cIn = easeIO(seg(p, 0.020, 0.080));
    const cPull = easeIO(seg(p, 0.126, 0.194));
    const lyY = lerp(vh, 0, cIn);
    const deskOp = cPull > 0.50 ? 1 - easeIO(seg(cPull, 0.50, 0.88)) : 1;
    const ax = nycAnchor ? nycAnchor[0] - vw * 0.5 : 0;
    const ay = nycAnchor ? nycAnchor[1] - vh * 0.46 : 0;
    const cX = lerp(0, ax, cPull);
    const cY = lerp(0, ay, cPull);
    const cS = logZoom(1.0, 0.22, cPull);
    setClip(lyCompose, 'none');
    showEl(lyCompose, p > 0.016 && p < 0.196, deskOp, `translate3d(0, ${lyY.toFixed(1)}px, 0)`);
    if (pcMaya) pcMaya.style.transform = `translate3d(${cX.toFixed(1)}px, ${cY.toFixed(1)}px, 0) scale(${cS.toFixed(3)})`;

    const d = cache();
    if (d.msgLift) {
      const mT = easeIO(seg(p, 0.108, 0.162));
      const arcX = lerp(0, 146, mT);
      const arcY = lerp(16, -138, mT) - Math.sin(mT * Math.PI) * 34;
      const rot = lerp(-6, 16, mT);
      const sc = lerp(0.84, 1.08, Math.sin(mT * Math.PI) * 0.8 + mT * 0.2);
      const op = mT <= 0.001 ? 0.18 : Math.min(1, 0.25 + mT * 1.4) * (1 - seg(mT, 0.80, 1) * 0.25);
      d.msgLift.style.transform = `translate3d(${arcX.toFixed(1)}px, ${arcY.toFixed(1)}px, 0) rotate(${rot.toFixed(1)}deg) scale(${sc.toFixed(3)})`;
      d.msgLift.style.opacity = op.toFixed(3);
    }
    if (d.lockPulse) {
      const lT = seg(p, 0.108, 0.136);
      const pop = lT <= 0 ? 0.88 : 1 + Math.sin(lT * Math.PI) * 0.24;
      d.lockPulse.style.transform = `scale(${pop.toFixed(3)})`;
      d.lockPulse.style.opacity = lerp(0.45, 1.0, easeOut(lT)).toFixed(3);
    }
    if (d.senderHand) {
      const hActive = p >= 0.064 && p <= 0.118 ? 1 : 0;
      const hTap = Math.sin(p * 210) * hActive;
      d.senderHand.style.transform = `rotate(${(hTap * 2.2).toFixed(2)}deg)`;
    }
  }

  // Beats 2-3 & 10: Counter-rotating armillary brass rings + lateral pill parallax (fades during close zoom)
  function globeFx(globeFxSlot, gVis, gRScale, baseScale, p, sweep, dirSign = 1, gFxFade = 1, vh = 0, portrait = false, gPanX = 0, gPanY = 0) {
    const d = cache();
    const zoomFade = gRScale > 1.28 ? 1 - seg(gRScale, 1.28, 1.95) : 1;
    const fade = gVis ? zoomFade * clamp01(gFxFade) : 0;
    const fxY = gPanY + (portrait ? -vh * 0.04 : 0);
    if (globeFxSlot) {
      showEl(globeFxSlot, gVis && fade > 0.01, fade, `translate3d(${gPanX.toFixed(1)}px, ${fxY.toFixed(1)}px, 0) scale(${(baseScale * Math.min(1.65, gRScale)).toFixed(3)})`);
    }
    const deg1 = (p - 0.16) * 245 * dirSign;
    const deg2 = -(p - 0.16) * 180 * dirSign;
    if (d.orbit1) d.orbit1.setAttribute('transform', `rotate(${deg1.toFixed(1)} 600 365)`);
    if (d.orbit2) d.orbit2.setAttribute('transform', `rotate(${deg2.toFixed(1)} 600 365)`);

    const pxL = lerp(-18 * dirSign, 16 * dirSign, sweep);
    const pyL = lerp(14, -10, sweep);
    const pxR = lerp(20 * dirSign, -16 * dirSign, sweep);
    const pyR = lerp(-12, 14, sweep);
    if (d.pillL) d.pillL.style.transform = `translate3d(${pxL.toFixed(1)}px, ${pyL.toFixed(1)}px, 0)`;
    else d.pillsL.forEach((el, i) => setTranslate(el, pxL * (0.7 + i * 0.18), pyL));
    if (d.pillR) d.pillR.style.transform = `translate3d(${pxR.toFixed(1)}px, ${pyR.toFixed(1)}px, 0)`;
    else d.pillsR.forEach((el, i) => setTranslate(el, pxR * (0.7 + i * 0.18), pyR));
  }

  // Beats 3->4a->4b: Zoom-in city emergence from destination pin -> Townhouse emergence from rooftop beacon
  function portal(lyPortal, isoCityRig, homeRig, p, vw, vh, mobile = false, destAnchor = null) {
    const d = cache();
    if (p <= 0.270 || p >= 0.506) {
      setClip(lyPortal, 'none');
      setClip(homeRig, 'none');
      showEl(lyPortal, false, 0);
      showEl(isoCityRig, false, 0);
      showEl(homeRig, false, 0);
      return;
    }
    setClip(lyPortal, 'none');
    setClip(homeRig, 'none');
    showEl(lyPortal, true, 1);

    // Beat 4a: Floating isometric city rises cleanly from destination pin
    if (p < 0.418) {
      const enterT = easeIO(seg(p, 0.276, 0.342));
      const pushT = easeIO(seg(p, 0.358, 0.418));
      const cityScale = logZoom(0.32, 1.0, enterT) * logZoom(1.0, mobile ? 2.35 : 2.85, pushT);
      const ax = destAnchor ? destAnchor[0] - vw * 0.5 : 0;
      const ay = destAnchor ? destAnchor[1] - vh * (mobile ? 0.41 : 0.44) : 0;
      const cityX = lerp(ax, 0, enterT);
      const cityY = lerp(ay, 0, enterT);
      const cityInOp = easeOut(seg(enterT, 0.0, 0.38));
      const cityOutOp = p > 0.386 ? 1 - easeIO(seg(p, 0.386, 0.418)) : 1;
      if (isoCityRig) isoCityRig.style.transformOrigin = '49.68% 34.76%';
      showEl(isoCityRig, true, cityInOp * cityOutOp, `translate3d(calc(-50% + ${cityX.toFixed(1)}px), calc(-50% + ${cityY.toFixed(1)}px), 0) scale(${cityScale.toFixed(3)})`);
      if (d.tram) {
        const tTram = easeIO(seg(p, 0.290, 0.410));
        d.tram.style.transform = `translate3d(${lerp(-48.5, 64.1, tTram).toFixed(1)}px, ${lerp(28.0, -37.0, tTram).toFixed(1)}px, 0)`;
      }
    } else showEl(isoCityRig, false, 0);

    // Beat 4b: Floating isometric townhouse zooms straight out of rooftop beacon
    if (p > 0.360) {
      const hIn = easeIO(seg(p, 0.362, 0.426));
      const hPush = easeIO(seg(p, 0.438, 0.502));
      const cr = hIn < 0.99 ? isoCityRig?.getBoundingClientRect?.() : null;
      const bx = cr && cr.width > 12 ? cr.left + cr.width * 0.4968 - vw * 0.5 : 0;
      const by = cr && cr.height > 12 ? cr.top + cr.height * 0.3476 - vh * 0.44 : 0;
      const homeOp = easeOut(seg(hIn, 0.0, 0.36));
      const tx = lerp(bx, 0, hIn);
      const ty = lerp(by, 0, hIn);
      showEl(homeRig, true, homeOp);
      const homeSvg = d.homeSvg || homeRig?.querySelector('svg');
      const hScale = logZoom(0.38, 1.0, hIn) * logZoom(1.0, 5.2, easeOut(hPush));
      if (homeSvg) {
        homeSvg.style.transformOrigin = '40.52% 49.07%';
        homeSvg.style.transform = `translate3d(${tx.toFixed(1)}px, ${ty.toFixed(1)}px, 0) scale(${hScale.toFixed(3)})`;
      }
      const curtT = easeIO(seg(p, 0.418, 0.486));
      if (d.curtainL) d.curtainL.style.transform = `translate3d(${lerp(0, -40, curtT).toFixed(1)}px, ${lerp(0, -18, curtT).toFixed(1)}px, 0)`;
      if (d.curtainR) d.curtainR.style.transform = `translate3d(${lerp(0, 40, curtT).toFixed(1)}px, ${lerp(0, 18, curtT).toFixed(1)}px, 0)`;
    } else showEl(homeRig, false, 0);
  }

  // Beat 4b -> Beat 5: True 4-vertex isometric glass window polygon expanding straight into room
  function roomWindowPortal(lyRoom, p, vw, vh) {
    const wt = easeIO(seg(p, 0.442, 0.488));
    setIsoWindowPortal(lyRoom, cache().homeSvg, wt, vw, vh);
  }

  // Beats 5-8: Persistent solid room backdrop + parallax, voice bridge, X-ray brain synapses
  function roomFx(roomBackdrop, profileRig, p, vw, vh, pipOpen, dollyOut, mobile = false) {
    const d = cache();
    const panT = easeIO(seg(p, 0.456, 0.548));
    const roomX = (mobile ? lerp(vw * 0.04, -vw * 0.04, panT) : lerp(vw * 0.085, -vw * 0.045, panT)) * (1 - dollyOut * 0.8);
    const roomScale = lerp(1.12, 1.04, panT) * lerp(1.0, 0.92, dollyOut);
    showEl(roomBackdrop, true, 1, `translate3d(calc(-50% + ${roomX.toFixed(1)}px), -50%, 0) scale(${roomScale.toFixed(3)})`);

    const pDelta = lerp(1, -1, panT);
    const { walls, win, props, rug } = d.roomPlanes;
    if (win) win.style.transform = `translate3d(${(pDelta * 12).toFixed(1)}px, 0, 0)`;
    if (walls) walls.style.transform = `translate3d(${(pDelta * 22).toFixed(1)}px, 0, 0)`;
    if (props) props.style.transform = `translate3d(${(pDelta * 36).toFixed(1)}px, 0, 0)`;
    if (rug) rug.style.transform = `translate3d(${(pDelta * 46).toFixed(1)}px, 0, 0)`;

    if (d.voiceBridge) {
      d.voiceBridge.style.opacity = clamp01(pipOpen * 1.35).toFixed(3);
      d.bridgePaths.forEach((bp, i) => {
        const bt = easeOut(seg(pipOpen, 0.08 + i * 0.08, 0.92));
        bp.style.strokeDashoffset = (100 * (1 - bt)).toFixed(1);
      });
    }

    // Zoom-out X-ray brain reveal (ALL 5 synapses 100% lit by p=0.654!)
    const brainZoom = mobile ? logZoom(1.08, 1.0, dollyOut) : logZoom(1.12, 0.96, dollyOut);
    const profOp = easeOut(seg(dollyOut, 0.0, 0.42));
    showEl(profileRig, dollyOut > 0.01, profOp, `translate3d(-50%, -50%, 0) scale(${brainZoom.toFixed(3)})`);
    const ringT = easeOut(seg(p, 0.614, 0.652));
    if (d.xray1) { d.xray1.style.opacity = (ringT * 0.86).toFixed(3); d.xray1.style.transform = `scale(${lerp(0.84, 1.0, ringT).toFixed(3)})`; }
    if (d.xray2) { d.xray2.style.opacity = (ringT * 0.62).toFixed(3); d.xray2.style.transform = `scale(${lerp(0.78, 1.0, ringT).toFixed(3)})`; }
    if (d.brainRig) d.brainRig.style.opacity = lerp(0.68, 1.0, easeOut(seg(p, 0.614, 0.646))).toFixed(3);
    d.synapses.forEach((s, i) => {
      const st = easeOut(seg(p, 0.618 + i * 0.004, 0.640 + i * 0.004));
      if (s.core) { s.core.style.strokeDashoffset = (100 * (1 - st)).toFixed(1); s.core.style.opacity = (st > 0.01 ? 0.98 : 0).toFixed(3); }
      if (s.aura) s.aura.style.opacity = lerp(0.08, 0.72, st).toFixed(3);
    });
    const sr = d.readerPhone?.getBoundingClientRect?.();
    if (sr && sr.width > 4) return [sr.left + sr.width * 0.5 - vw * 0.5, sr.top + sr.height * 0.5 - vh * 0.48];
    return [mobile ? 18 : 26, mobile ? 26 : 36];
  }

  // Beat 8 -> 9 crane up (-100vh -> 0), then Beat 9 -> 10 zooms straight into globe origin pin (zero circle wipe)
  function groupIso(lyGroupIso, groupIsoSlot, p, vw, vh, mobile = false, globeHubAnchor = null) {
    const gIsoVis = p > 0.715 && p < 0.848;
    if (!gIsoVis) {
      showEl(lyGroupIso, false, 0, 'translate3d(0, 0px, 0) scale(1)');
      showEl(groupIsoSlot, false, 0);
      return [0.5, mobile ? 0.28 : 0.49];
    }
    const craneIn = easeIO(seg(p, 0.710, 0.762));
    const pullOut = easeIO(seg(p, 0.792, 0.846));
    const baseY = lerp(-vh, 0, craneIn);
    const tx = globeHubAnchor ? lerp(0, globeHubAnchor[0] - vw * 0.5, pullOut) : 0;
    const ty = globeHubAnchor ? lerp(baseY, globeHubAnchor[1] - vh * 0.5, pullOut) : baseY;
    const sc = logZoom(1.0, 0.24, pullOut);
    const op = pullOut > 0.48 ? 1 - easeIO(seg(pullOut, 0.48, 0.88)) : 1;
    showEl(lyGroupIso, true, op, `translate3d(${tx.toFixed(1)}px, ${ty.toFixed(1)}px, 0) scale(${sc.toFixed(3)})`);

    const settle = easeIO(seg(p, 0.742, 0.794));
    const slotY = lerp(vh * 0.022, -vh * 0.012, settle);
    showEl(groupIsoSlot, true, 1, `translate3d(0, ${slotY.toFixed(1)}px, 0) scale(${lerp(0.95, 1.0, settle).toFixed(3)})`);

    const d = cache();
    const gmRoot = mobile ? byId('group-iso-mobile') : null;
    if (gmRoot) {
      const cards = [...gmRoot.querySelectorAll('.gm-card[data-gm-idx]')]
        .sort((a, b) => (Number(a.dataset.gmIdx) || 0) - (Number(b.dataset.gmIdx) || 0));
      cards.forEach((card, i) => {
        const kt = easeOut(seg(p, 0.732 + i * 0.004, 0.752 + i * 0.004));
        card.style.opacity = '1';
        card.style.transform = `translate3d(0, ${lerp(12, 0, kt).toFixed(1)}px, 0) scale(${lerp(0.94, 1.0, kt).toFixed(3)})`;
        card.classList.toggle('is-lit', kt > 0.85);
      });
    }

    for (let i = 0; i < 4; i += 1) {
      const envT = easeIO(seg(p, 0.746 + i * 0.006, 0.788 + i * 0.006));
      const arc = d.arcs[i];
      const env = d.envs[i];
      const dev = d.devs[i];
      const ping = d.pings[i];
      const wake = easeOut(seg(envT, 0.58, 1.0));
      if (arc) arc.style.opacity = lerp(0.25, 0.95, envT).toFixed(3);
      if (env && arc && arcLens[i] > 0) {
        const pt = getArcPoint(arc, arcLens[i], Math.min(0.86, envT * 0.86));
        if (pt) {
          env.setAttribute('transform', `translate(${pt.x.toFixed(1)},${pt.y.toFixed(1)}) rotate(${pt.deg.toFixed(1)})`);
          const eOp = Math.min(1, seg(envT, 0.0, 0.14) * 1.2) * (1 - seg(wake, 0.52, 0.92));
          env.style.opacity = eOp.toFixed(3);
        }
      }
      if (dev) {
        dev.style.opacity = lerp(0.76, 1.0, wake).toFixed(3);
        dev.style.transform = `scale(${(1 + Math.sin(wake * Math.PI) * 0.055).toFixed(3)})`;
      }
      if (ping) {
        ping.style.opacity = (Math.sin(wake * Math.PI) * 0.95).toFixed(3);
        ping.style.transform = `scale(${lerp(0.75, 1.38, wake).toFixed(3)})`;
      }
    }
    const hr = mobile ? d.gmHub?.getBoundingClientRect?.() : null;
    if (hr && hr.width > 10) return [((hr.left + hr.width * 0.5) / vw), ((hr.top + hr.height * 0.5) / vh)];
    return [0.5, mobile ? 0.28 : 0.49];
  }

  // Beat 10 -> Beat 11: Attached café photo print emerges from globe pin & lands on flat-lay desk (zero circle wipe)
  function flatlay(lyPhoto, photoWrap, p, vw, vh, mobile, landAnchor = null) {
    const phVis = p > 0.858 && p < 0.978;
    if (!phVis) {
      setClip(lyPhoto, 'none');
      showEl(lyPhoto, false, 0);
      return;
    }
    const inT = easeIO(seg(p, 0.858, 0.908));
    const pushIntoCafe = easeIO(seg(p, 0.924, 0.974));
    const inOp = easeOut(seg(inT, 0.0, 0.42));
    setClip(lyPhoto, 'none');
    showEl(lyPhoto, true, inOp);
    if (lyPhoto) lyPhoto.style.pointerEvents = p < 0.930 ? 'auto' : 'none';

    const ax = landAnchor ? landAnchor[0] - vw * 0.5 : -vw * 0.04;
    const ay = landAnchor ? landAnchor[1] - vh * 0.46 : -vh * 0.04;
    const dx = lerp(ax, 0, inT);
    const dy = lerp(ay, 0, inT);
    const rot = lerp(mobile ? -3 : -4, 0, inT);
    const sc = logZoom(0.36, 1.0, inT) * logZoom(1.0, mobile ? 1.55 : 2.15, pushIntoCafe);

    const d = cache();
    let pOffX = 0, pOffY = 0;
    if (pushIntoCafe > 0.001 && d.mainPhotoFrame && photoWrap) {
      const fr = d.mainPhotoFrame.getBoundingClientRect();
      const wr = photoWrap.getBoundingClientRect();
      if (fr.width > 12 && wr.width > 12) {
        const fx = (fr.left + fr.width * 0.5 - (wr.left + wr.width * 0.5)) / Math.max(0.25, sc);
        const fy = (fr.top + fr.height * 0.5 - (wr.top + wr.height * 0.5)) / Math.max(0.25, sc);
        pOffX = -fx * pushIntoCafe * 0.72;
        pOffY = -fy * pushIntoCafe * 0.72;
      }
    }
    if (photoWrap) {
      photoWrap.style.transform = `translate3d(${(dx + pOffX).toFixed(1)}px, ${(dy + pOffY).toFixed(1)}px, 0) rotate(${rot.toFixed(2)}deg) scale(${sc.toFixed(3)})`;
    }
    const sideOp = 1 - easeIO(seg(p, 0.920, 0.934));
    if (d.flatlayMenu) d.flatlayMenu.style.opacity = sideOp.toFixed(3);
    if (d.flatlayNote) d.flatlayNote.style.opacity = sideOp.toFixed(3);
    LOUPE_TARGETS.forEach((t, i) => {
      const lit = easeOut(seg(p, t.start - 0.004, t.start + 0.008)) * sideOp;
      if (d.objBoxes[i]) d.objBoxes[i].style.opacity = lit.toFixed(3);
      if (d.objTags[i]) d.objTags[i].style.opacity = lit.toFixed(3);
    });

    if (!mobile) {
      if (d.scanLine) {
        const scanT = easeIO(seg(p, 0.888, 0.922));
        d.scanLine.style.transform = `translate3d(0, ${lerp(-158, 294, scanT).toFixed(1)}px, 0)`;
        d.scanLine.style.opacity = (Math.sin(scanT * Math.PI) * 0.92 + (scanT >= 0.99 ? 0 : 0.08)).toFixed(3);
      }
      if (d.loupe) {
        const lt = seg(p, 0.888, 0.922) * 3;
        const idx = Math.min(2, Math.floor(lt));
        const frac = easeIO(lt - idx);
        const a = LOUPE_TARGETS[idx];
        const b = LOUPE_TARGETS[idx + 1];
        d.loupe.setAttribute('transform', `translate(${lerp(a.x, b.x, frac).toFixed(1)} ${lerp(a.y, b.y, frac).toFixed(1)})`);
      }
    }
  }

  // Beat 11 -> Beat 12: Step straight inside #main-photo-frame via rectangular inset portal (zero circle wipe)
  function finale(lyFinale, slotCafe, finaleCta, p, vw, vh) {
    const finVis = p > 0.924;
    if (!finVis) {
      setClip(lyFinale, 'none');
      lyFinale?.classList.remove('is-active');
      slotCafe?.classList.remove('is-active');
      showEl(lyFinale, false, 0);
      showEl(slotCafe, false, 0);
      return;
    }
    const frameT = easeIO(seg(p, 0.924, 0.974));
    const finIn = easeIO(seg(p, 0.926, 0.980));
    setRectPortal(lyFinale, frameT, cache().mainPhotoFrame?.getBoundingClientRect?.(), vw, vh, 8);
    showEl(lyFinale, true, 1);
    showEl(slotCafe, true, 1, `scale(${lerp(1.18, 1.0, finIn).toFixed(3)})`);
    if (frameT > 0.25) {
      lyFinale?.classList.add('is-active');
      slotCafe?.classList.add('is-active');
    }
    const d = cache();
    const bulbShift = lerp(-24, 0, finIn);
    const charShift = lerp(10, 0, finIn);
    d.cafeBulbs.forEach((el) => setTranslate(el, 0, bulbShift));
    d.cafeChars.forEach((el) => setTranslate(el, 0, charShift));
    setTranslate(d.cafeTable, 0, lerp(16, 0, finIn));

    d.cafeBubs.forEach((bub, i) => {
      if (!bub) return;
      const bt = easeOut(seg(p, 0.952 + i * 0.0045, 0.968 + i * 0.0045));
      bub.style.opacity = bt.toFixed(3);
      bub.style.transform = `translate3d(0, ${lerp(14, 0, bt).toFixed(1)}px, 0) scale(${lerp(0.84, 1.0, bt).toFixed(3)})`;
    });

    if (finaleCta) {
      const ct = easeIO(seg(p, 0.962, 0.990));
      finaleCta.style.opacity = ct.toFixed(3);
      finaleCta.style.transform = `translate3d(-50%, ${lerp(20, 0, ct).toFixed(1)}px, 0)`;
    }
  }

  return { resetCache, hero, desk, globeFx, portal, roomWindowPortal, roomFx, groupIso, flatlay, finale };
}
