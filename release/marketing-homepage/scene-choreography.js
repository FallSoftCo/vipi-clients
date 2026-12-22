/* Bidirectional 13-beat camera choreography & scroll-scrubbed SVG motion helpers */

export const clamp01 = (v) => (v < 0 ? 0 : v > 1 ? 1 : v);
export const seg = (p, a, b) => clamp01((p - a) / Math.max(0.0001, b - a));
export const easeIO = (t) => (t < 0.5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2);
export const easeOut = (t) => 1 - Math.pow(1 - clamp01(t), 3);
export const lerp = (a, b, t) => a + (b - a) * t;
export const logZoom = (s0, s1, t) => s0 * Math.pow(s1 / s0, clamp01(t));

// Derived strictly from .flatlay-photo-main (80,90,640x480 inside 1160x660) & .f-obj-tag % centers
const FLATLAY_PHOTO = { x: 80, y: 90, w: 640, h: 480 };
const LOUPE_TARGETS = [
  { key: 'plant', pctX: 0.27, pctY: 0.21, start: 0.892 },
  { key: 'coffee', pctX: 0.26, pctY: 0.60, start: 0.900 },
  { key: 'bread', pctX: 0.51, pctY: 0.48, start: 0.907 },
  { key: 'book', pctX: 0.72, pctY: 0.76, start: 0.914 },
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

export function setIris(el, t, ax, ay, vw, vh) {
  if (!el) return;
  if (t >= 0.999) { el.style.clipPath = 'none'; return; }
  const maxR = Math.hypot(Math.max(ax, vw - ax), Math.max(ay, vh - ay)) + 8;
  el.style.clipPath = `circle(${lerp(0, maxR, t).toFixed(1)}px at ${ax.toFixed(1)}px ${ay.toFixed(1)}px)`;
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
      readerPhone: byId('smartphone'),
      gmHub: document.querySelector('#group-iso-mobile .gm-hub'),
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

  // Beat 0 -> Beat 1: Continuous vertical diorama poster push (zero fade to cream!)
  function hero(lyTitle, p, vh) {
    const t = easeIO(seg(p, 0.025, 0.095));
    const y = lerp(0, -vh, t);
    setClip(lyTitle, 'none');
    showEl(lyTitle, p < 0.097, 1, `translate3d(0, ${y.toFixed(1)}px, 0)`);
    const { sky, arc, left, right } = cache().heroPlanes;
    if (sky) sky.style.transform = `translate3d(0, ${lerp(0, 28, t).toFixed(1)}px, 0)`;
    if (arc) arc.style.transform = `translate3d(0, ${lerp(0, -24, t).toFixed(1)}px, 0)`;
    if (left) left.style.transform = `translate3d(${lerp(0, -72, t).toFixed(1)}px, ${lerp(0, 14, t).toFixed(1)}px, 0)`;
    if (right) right.style.transform = `translate3d(${lerp(0, 72, t).toFixed(1)}px, ${lerp(0, 14, t).toFixed(1)}px, 0)`;
  }

  // Beat 1: Rides directly underneath Hero (+100vh -> 0) and stays 100% solid beneath NYC iris
  function desk(lyCompose, pcMaya, p, vh) {
    const cIn = easeIO(seg(p, 0.025, 0.095));
    const cPull = easeIO(seg(p, 0.146, 0.215));
    const lyY = lerp(vh, 0, cIn);
    const cY = lerp(0, -10, cPull);
    const cS = lerp(1.0, 0.92, cPull);
    setClip(lyCompose, 'none');
    showEl(lyCompose, p > 0.020 && p < 0.218, 1, `translate3d(0, ${lyY.toFixed(1)}px, 0)`);
    if (pcMaya) pcMaya.style.transform = `translate3d(0px, ${cY.toFixed(1)}px, 0) scale(${cS.toFixed(3)})`;

    const d = cache();
    if (d.msgLift) {
      const mT = easeIO(seg(p, 0.125, 0.165));
      const arcX = lerp(0, 146, mT);
      const arcY = lerp(16, -138, mT) - Math.sin(mT * Math.PI) * 34;
      const rot = lerp(-6, 16, mT);
      const sc = lerp(0.84, 1.08, Math.sin(mT * Math.PI) * 0.8 + mT * 0.2);
      const op = mT <= 0.001 ? 0.18 : Math.min(1, 0.25 + mT * 1.4) * (1 - seg(mT, 0.82, 1) * 0.22);
      d.msgLift.style.transform = `translate3d(${arcX.toFixed(1)}px, ${arcY.toFixed(1)}px, 0) rotate(${rot.toFixed(1)}deg) scale(${sc.toFixed(3)})`;
      d.msgLift.style.opacity = op.toFixed(3);
    }
    if (d.lockPulse) {
      const lT = seg(p, 0.124, 0.152);
      const pop = lT <= 0 ? 0.88 : 1 + Math.sin(lT * Math.PI) * 0.24;
      d.lockPulse.style.transform = `scale(${pop.toFixed(3)})`;
      d.lockPulse.style.opacity = lerp(0.45, 1.0, easeOut(lT)).toFixed(3);
    }
    if (d.senderHand) {
      const hActive = p >= 0.072 && p <= 0.132 ? 1 : 0;
      const hTap = Math.sin(p * 185) * hActive;
      const hDrift = Math.cos(p * 95) * hActive;
      d.senderHand.style.transform = `translate3d(${(hDrift * 5).toFixed(1)}px, ${(hTap * 4.5).toFixed(1)}px, 0) rotate(${(hTap * 2.5).toFixed(1)}deg)`;
    }
  }

  // Beats 2-3 & 10: Counter-rotating armillary brass rings + lateral pill parallax
  function globeFx(globeFxSlot, gVis, gRScale, baseScale, p, sweep, dirSign = 1, mobile = false, vh = 0, portrait = mobile, gPanX = 0) {
    const d = cache();
    const fade = gVis ? (gRScale > 1.35 ? 1 - seg(gRScale, 1.35, 2.45) : 1) : 0;
    const fxX = gPanX;
    const fxY = portrait ? -vh * 0.05 : 0;
    if (globeFxSlot) {
      showEl(globeFxSlot, gVis, fade, `translate3d(${fxX.toFixed(1)}px, ${fxY.toFixed(1)}px, 0) scale(${(baseScale * Math.min(1.85, gRScale)).toFixed(3)})`);
    }
    const deg1 = (p - 0.16) * 265 * dirSign;
    const deg2 = -(p - 0.16) * 195 * dirSign;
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

  // Beats 4a & 4b: Destination Pin Iris -> City (solid) -> Beacon Lens Portal -> Townhouse -> Window Glass Inset
  function portal(lyPortal, isoCityRig, homeRig, p, vw, vh, mobile = false, destAnchor = null) {
    const d = cache();
    if (p <= 0.318 || p >= 0.470) {
      setClip(lyPortal, 'none');
      setClip(homeRig, 'none');
      showEl(lyPortal, false, 0);
      showEl(isoCityRig, false, 0);
      showEl(homeRig, false, 0);
      return;
    }
    const cityIris = easeIO(seg(p, 0.320, 0.365));
    const ax = destAnchor ? destAnchor[0] : vw * 0.5;
    const ay = destAnchor ? destAnchor[1] : vh * (mobile ? 0.43 : 0.48);
    setIris(lyPortal, cityIris, ax, ay, vw, vh);
    showEl(lyPortal, true, 1);

    // Beat 4a: Solid City Island framed cleanly above caption at 0.362..0.365, pushing in toward beacon for 4b
    if (p < 0.425) {
      const preT = easeIO(seg(p, 0.320, 0.365));
      const pushT = easeIO(seg(p, 0.365, 0.422));
      const cityScale = lerp(0.84, 1.0, preT) * logZoom(1.0, mobile ? 1.56 : 1.92, pushT);
      const panEase = Math.sin(seg(p, 0.320, 0.415) * Math.PI);
      const cityX = (mobile ? lerp(-vw * 0.02, vw * 0.02, preT) : lerp(-vw * 0.035, vw * 0.02, preT)) * panEase;
      const cityY = lerp(mobile ? vw * 0.01 : vh * 0.01, -vh * 0.015, preT) * panEase;
      if (isoCityRig) isoCityRig.style.transformOrigin = '49.68% 34.76%';
      showEl(isoCityRig, true, 1, `translate3d(calc(-50% + ${cityX.toFixed(1)}px), calc(-50% + ${cityY.toFixed(1)}px), 0) scale(${cityScale.toFixed(3)})`);
      if (d.tram) {
        const tTram = easeIO(seg(p, 0.322, 0.418));
        d.tram.style.transform = `translate3d(${lerp(-48.5, 64.1, tTram).toFixed(1)}px, ${lerp(28.0, -37.0, tTram).toFixed(1)}px, 0)`;
      }
    } else showEl(isoCityRig, false, 0);

    // Beat 4b: Hero Home Magnifying-Lens Portal expanding straight out of rooftop beacon (0.382 -> 0.422)
    if (p > 0.380) {
      const hIris = easeIO(seg(p, 0.382, 0.422));
      const cr = hIris >= 0.999 ? null : isoCityRig?.getBoundingClientRect?.();
      const bx = cr && cr.width > 0 ? cr.left + cr.width * 0.4968 : vw * 0.5;
      const by = cr && cr.height > 0 ? cr.top + cr.height * 0.3476 : vh * (mobile ? 0.43 : 0.44);
      setIris(homeRig, hIris, bx, by, vw, vh);
      showEl(homeRig, true, 1);
      const homeSvg = homeRig?.querySelector('svg');
      const hScale = lerp(0.68, 1.0, hIris) * logZoom(1.0, 3.25, easeIO(seg(p, 0.422, 0.468)));
      if (homeSvg) { homeSvg.style.transformOrigin = '40.52% 49.07%'; homeSvg.style.transform = `scale(${hScale.toFixed(3)})`; }
      const curtT = easeIO(seg(p, 0.402, 0.452));
      if (d.curtainL) d.curtainL.style.transform = `translate3d(${lerp(0, -38, curtT).toFixed(1)}px, ${lerp(0, -18, curtT).toFixed(1)}px, 0)`;
      if (d.curtainR) d.curtainR.style.transform = `translate3d(${lerp(0, 38, curtT).toFixed(1)}px, ${lerp(0, 18, curtT).toFixed(1)}px, 0)`;
    } else {
      setClip(homeRig, 'none');
      showEl(homeRig, false, 0);
    }
  }

  // Beat 4b -> Beat 5: True glass window clip-path: inset(...) opening straight from #hero-window-portal
  function roomWindowPortal(lyRoom, p, vw, vh) {
    const wt = easeIO(seg(p, 0.435, 0.468));
    if (wt >= 0.999) { setClip(lyRoom, 'none'); return; }
    const gr = cache().homeGlass?.getBoundingClientRect?.();
    const ok = gr && gr.width > 12 && gr.height > 12;
    const t0 = ok ? Math.max(0, Math.min(46, (gr.top / vh) * 100)) : 38;
    const r0 = ok ? Math.max(0, Math.min(54, ((vw - gr.right) / vw) * 100)) : 50;
    const b0 = ok ? Math.max(0, Math.min(46, ((vh - gr.bottom) / vh) * 100)) : 38;
    const l0 = ok ? Math.max(0, Math.min(46, (gr.left / vw) * 100)) : 32;
    setClip(lyRoom, `inset(${lerp(t0, 0, wt).toFixed(2)}% ${lerp(r0, 0, wt).toFixed(2)}% ${lerp(b0, 0, wt).toFixed(2)}% ${lerp(l0, 0, wt).toFixed(2)}% round ${lerp(12, 0, wt).toFixed(1)}px)`);
  }

  // Beats 5-7: Persistent solid room backdrop + parallax, voice bridge, X-ray brain synapses
  function roomFx(roomBackdrop, profileRig, p, vw, vh, pipOpen, dollyOut, mobile = false) {
    const d = cache();
    const panT = easeIO(seg(p, 0.440, 0.520));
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

    // Zoom-out X-ray brain reveal (ALL 5 synapses 100% lit by p=0.648!)
    const brainZoom = mobile ? logZoom(1.08, 1.0, dollyOut) : logZoom(1.12, 0.96, dollyOut);
    const profOp = easeOut(seg(dollyOut, 0.0, 0.42));
    showEl(profileRig, dollyOut > 0.01, profOp, `translate3d(-50%, -50%, 0) scale(${brainZoom.toFixed(3)})`);
    const ringT = easeOut(seg(p, 0.600, 0.642));
    if (d.xray1) { d.xray1.style.opacity = (ringT * 0.86).toFixed(3); d.xray1.style.transform = `scale(${lerp(0.84, 1.0, ringT).toFixed(3)})`; }
    if (d.xray2) { d.xray2.style.opacity = (ringT * 0.62).toFixed(3); d.xray2.style.transform = `scale(${lerp(0.78, 1.0, ringT).toFixed(3)})`; }
    if (d.brainRig) d.brainRig.style.opacity = lerp(0.68, 1.0, easeOut(seg(p, 0.600, 0.635))).toFixed(3);
    d.synapses.forEach((s, i) => {
      const st = easeOut(seg(p, 0.606 + i * 0.004, 0.630 + i * 0.0045));
      if (s.core) { s.core.style.strokeDashoffset = (100 * (1 - st)).toFixed(1); s.core.style.opacity = (st > 0.01 ? 0.98 : 0).toFixed(3); }
      if (s.aura) s.aura.style.opacity = lerp(0.08, 0.72, st).toFixed(3);
    });
    // Target offset for phone-deck to morph smoothly down-right into the phone in scene-07's hand
    const sr = d.readerPhone?.getBoundingClientRect?.();
    if (sr && sr.width > 4) return [sr.left + sr.width * 0.5 - vw * 0.5, sr.top + sr.height * 0.5 - vh * 0.48];
    return [mobile ? 18 : 26, mobile ? 26 : 36];
  }

  // Beat 8 -> Beat 9: Solid vertical crane-up seam (-100vh -> 0) + path-driven packets + waking phones
  function groupIso(lyGroupIso, groupIsoSlot, p, vh, mobile = false) {
    const gIsoVis = p > 0.739 && p < 0.844;
    if (!gIsoVis) {
      showEl(lyGroupIso, false, 0, 'translate3d(0, 0px, 0)');
      showEl(groupIsoSlot, false, 0);
      return [0.5, mobile ? 0.28 : 0.49];
    }
    const craneIn = easeIO(seg(p, 0.740, 0.770));
    const lyY = lerp(-vh, 0, craneIn);
    showEl(lyGroupIso, true, 1, `translate3d(0, ${lyY.toFixed(1)}px, 0)`);

    const settle = easeIO(seg(p, 0.760, 0.818));
    const slotY = lerp(vh * 0.022, -vh * 0.018, settle);
    showEl(groupIsoSlot, true, 1, `translate3d(0, ${slotY.toFixed(1)}px, 0) scale(${lerp(0.95, 1.0, settle).toFixed(3)})`);

    const d = cache();
    const gmRoot = mobile ? byId('group-iso-mobile') : null;
    if (gmRoot) {
      const cards = [...gmRoot.querySelectorAll('.gm-card[data-gm-idx]')]
        .sort((a, b) => (Number(a.dataset.gmIdx) || 0) - (Number(b.dataset.gmIdx) || 0));
      cards.forEach((card, i) => {
        const kt = easeOut(seg(p, 0.736 + i * 0.003, 0.750 + i * 0.003));
        card.style.opacity = '1';
        card.style.transform = `translate3d(0, ${lerp(12, 0, kt).toFixed(1)}px, 0) scale(${lerp(0.94, 1.0, kt).toFixed(3)})`;
        card.classList.toggle('is-lit', kt > 0.85);
      });
    }

    for (let i = 0; i < 4; i += 1) {
      const envT = easeIO(seg(p, 0.750 + i * 0.006, 0.790 + i * 0.006));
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
    if (hr && hr.width > 10) return [((hr.left + hr.width * 0.5) / window.innerWidth), ((hr.top + hr.height * 0.5) / vh)];
    return [0.5, mobile ? 0.28 : 0.49];
  }

  // Beat 10 -> Beat 11: Destination Shutter Iris (solid beneath Beat 12 — zero ghost over faces!)
  function flatlay(lyPhoto, photoWrap, p, vw, vh, mobile) {
    const phVis = p > 0.881 && p < 0.970;
    if (!phVis) {
      setClip(lyPhoto, 'none');
      showEl(lyPhoto, false, 0);
      return;
    }
    const inT = easeIO(seg(p, 0.882, 0.910));
    const settleOut = easeIO(seg(p, 0.942, 0.968));
    setIris(lyPhoto, inT, vw * 0.5, vh * 0.46, vw, vh);
    showEl(lyPhoto, true, 1);
    if (lyPhoto) lyPhoto.style.pointerEvents = p < 0.942 ? 'auto' : 'none';

    const dx = lerp(-vw * (mobile ? 0.025 : 0.03), 0, inT);
    const dy = lerp(-vh * (mobile ? 0.04 : 0.055), 0, inT);
    const sc = lerp(1.06, 1.0, inT) * lerp(1.0, 0.95, settleOut);
    if (photoWrap) photoWrap.style.transform = `translate3d(${dx.toFixed(1)}px, ${dy.toFixed(1)}px, 0) scale(${sc.toFixed(3)})`;

    const d = cache();
    if (!mobile) {
      if (d.scanLine) {
        const scanT = easeIO(seg(p, 0.890, 0.922));
        d.scanLine.style.transform = `translate3d(0, ${lerp(-158, 294, scanT).toFixed(1)}px, 0)`;
        d.scanLine.style.opacity = (Math.sin(scanT * Math.PI) * 0.92 + (scanT >= 0.99 ? 0 : 0.08)).toFixed(3);
      }
      if (d.loupe) {
        const lt = seg(p, 0.890, 0.922) * 3;
        const idx = Math.min(2, Math.floor(lt));
        const frac = easeIO(lt - idx);
        const a = LOUPE_TARGETS[idx];
        const b = LOUPE_TARGETS[idx + 1];
        d.loupe.setAttribute('transform', `translate(${lerp(a.x, b.x, frac).toFixed(1)} ${lerp(a.y, b.y, frac).toFixed(1)})`);
      }
    }
    LOUPE_TARGETS.forEach((t, i) => {
      const lit = easeOut(seg(p, t.start - 0.004, t.start + 0.008));
      if (d.objBoxes[i]) d.objBoxes[i].style.opacity = lit.toFixed(3);
      if (d.objTags[i]) d.objTags[i].style.opacity = lit.toFixed(3);
    });
  }

  // Beat 11 -> Beat 12: Crisp circular table-center iris (ZERO double-exposure ghosting over faces!)
  function finale(lyFinale, slotCafe, finaleCta, p, vw, vh, mobile = false) {
    const finVis = p > 0.941;
    if (!finVis) {
      setClip(lyFinale, 'none');
      lyFinale?.classList.remove('is-active');
      slotCafe?.classList.remove('is-active');
      showEl(lyFinale, false, 0);
      showEl(slotCafe, false, 0);
      return;
    }
    const irisT = easeIO(seg(p, 0.942, 0.968));
    const finIn = easeIO(seg(p, 0.942, 0.978));
    setIris(lyFinale, irisT, vw * 0.5, vh * (mobile ? 0.42 : 0.62), vw, vh);
    showEl(lyFinale, true, 1);
    showEl(slotCafe, true, 1, `scale(${lerp(1.18, 1.0, finIn).toFixed(3)})`);
    if (irisT > 0.25) {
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
      const bt = easeOut(seg(p, 0.948 + i * 0.005, 0.962 + i * 0.005));
      bub.style.opacity = bt.toFixed(3);
      bub.style.transform = `translate3d(0, ${lerp(14, 0, bt).toFixed(1)}px, 0) scale(${lerp(0.84, 1.0, bt).toFixed(3)})`;
    });

    if (finaleCta) {
      const ct = easeIO(seg(p, 0.955, 0.986));
      finaleCta.style.opacity = ct.toFixed(3);
      finaleCta.style.transform = `translate3d(-50%, ${lerp(20, 0, ct).toFixed(1)}px, 0)`;
    }
  }

  return { resetCache, hero, desk, globeFx, portal, roomWindowPortal, roomFx, groupIso, flatlay, finale };
}
