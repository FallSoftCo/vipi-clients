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

function setTranslate(el, x, y) {
  if (el) el.style.translate = `${x.toFixed(1)}px ${y.toFixed(1)}px`;
}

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
      wipeL: byId('portal-curtain-l'),
      wipeR: byId('portal-curtain-r'),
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

  // Beat 0: Gentle pull-back & crane-down with multi-plane hero parallax split
  function hero(lyTitle, p, vh) {
    const t = easeIO(seg(p, 0.004, 0.068));
    const scale = lerp(1.0, 0.90, t);
    const y = lerp(0, vh * 0.085, t);
    showEl(lyTitle, p < 0.078, 1 - seg(t, 0.28, 0.92), `translate3d(0, ${y.toFixed(1)}px, 0) scale(${scale.toFixed(3)})`);
    const { sky, arc, left, right } = cache().heroPlanes;
    if (sky) sky.style.transform = `translate3d(0, ${lerp(0, 26, t).toFixed(1)}px, 0)`;
    if (arc) arc.style.transform = `translate3d(0, ${lerp(0, -24, t).toFixed(1)}px, 0)`;
    if (left) left.style.transform = `translate3d(${lerp(0, -96, t).toFixed(1)}px, ${lerp(0, 18, t).toFixed(1)}px, 0)`;
    if (right) right.style.transform = `translate3d(${lerp(0, 96, t).toFixed(1)}px, ${lerp(0, 18, t).toFixed(1)}px, 0)`;
  }

  // Beat 1: Lateral drift & crane-up desk entrance + scroll-scrubbed send arc, lock pop, typing hand
  function desk(lyCompose, pcMaya, p, vw, vh, globe, gLon, gLat, gRScale, mobile = false) {
    const cIn = easeIO(seg(p, 0.036, 0.084));
    const cShrink = easeIO(seg(p, 0.155, 0.212));
    let cX = lerp(-vw * (mobile ? 0.06 : 0.095), 0, cIn);
    let cY = lerp(vh * (mobile ? 0.10 : 0.16), 0, cIn);
    let cS = lerp(0.94, 1.0, cIn);
    if (cShrink > 0) {
      const [px, py] = globe.projectCity('nyc', gLon, gLat, gRScale);
      const originY = globe.isPortraitMobile?.() ? 0.43 : 0.5;
      cX = lerp(cX, px - vw * 0.5, cShrink);
      cY = lerp(cY, py - vh * originY, cShrink);
      cS *= logZoom(1.0, 0.08, cShrink);
    }
    showEl(lyCompose, p > 0.032 && p < 0.216, cIn * (1 - seg(cShrink, 0.72, 1)));
    if (pcMaya) pcMaya.style.transform = `translate3d(${cX.toFixed(1)}px, ${cY.toFixed(1)}px, 0) scale(${cS.toFixed(3)})`;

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
  function globeFx(globeFxSlot, gVis, gRScale, baseScale, p, sweep, dirSign = 1, mobile = false, vh = 0, portrait = mobile) {
    const d = cache();
    const fade = gVis ? (gRScale > 1.35 ? 1 - seg(gRScale, 1.35, 2.45) : 1) : 0;
    const fxAmp = mobile ? 10 : 24;
    const fxX = lerp(-fxAmp * dirSign, fxAmp * dirSign, sweep);
    const fxY = portrait ? -vh * 0.05 : 0;
    if (globeFxSlot) {
      showEl(globeFxSlot, gVis, fade, `translate3d(${fxX.toFixed(1)}px, ${fxY.toFixed(1)}px, 0) scale(${(baseScale * Math.min(1.85, gRScale)).toFixed(3)})`);
    }
    const deg1 = (p - 0.16) * 265 * dirSign;
    const deg2 = -(p - 0.16) * 195 * dirSign;
    if (d.orbit1) d.orbit1.setAttribute('transform', `rotate(${deg1.toFixed(1)} 600 365)`);
    if (d.orbit2) d.orbit2.setAttribute('transform', `rotate(${deg2.toFixed(1)} 600 365)`);

    const pxL = lerp(-42 * dirSign, 26 * dirSign, sweep);
    const pyL = lerp(14, -10, sweep);
    const pxR = lerp(46 * dirSign, -28 * dirSign, sweep);
    const pyR = lerp(-12, 14, sweep);
    if (d.pillL) d.pillL.style.transform = `translate3d(${pxL.toFixed(1)}px, ${pyL.toFixed(1)}px, 0)`;
    else d.pillsL.forEach((el, i) => setTranslate(el, pxL * (0.7 + i * 0.18), pyL));
    if (d.pillR) d.pillR.style.transform = `translate3d(${pxR.toFixed(1)}px, ${pyR.toFixed(1)}px, 0)`;
    else d.pillsR.forEach((el, i) => setTranslate(el, pxR * (0.7 + i * 0.18), pyR));
  }

  // Beats 4a & 4b: Isometric canal dolly pan (scrubbed tram) -> window portal dive (parting curtains + edge wipe)
  function portal(lyPortal, isoCityRig, homeRig, p, vw, vh, mobile = false) {
    const portVis = p > 0.32 && p < 0.468;
    const d = cache();
    showEl(lyPortal, portVis, 1);
    if (portVis) {
      const cp = seg(p, 0.322, 0.405);
      const ce = easeIO(cp);
      const panEase = Math.sin(cp * Math.PI);
      const cityX = (mobile ? lerp(-vw * 0.035, vw * 0.035, ce) : lerp(-vw * 0.07, vw * 0.03, ce)) * panEase;
      const cityY = (mobile ? lerp(vw * 0.035, -vw * 0.035, ce) : lerp(vh * 0.035, -vh * 0.055, ce)) * panEase;
      const cityScale = logZoom(0.76, mobile ? 1.72 : 2.15, ce);
      if (isoCityRig) isoCityRig.style.transformOrigin = '49.68% 34.76%';
      showEl(
        isoCityRig,
        cp > 0 && cp < 1,
        Math.min(1, cp * 3.8) * (1 - seg(cp, 0.72, 1)),
        `translate3d(calc(-50% + ${cityX.toFixed(1)}px), calc(-50% + ${cityY.toFixed(1)}px), 0) scale(${cityScale.toFixed(3)})`,
      );
      if (d.tram) {
        const tTram = easeIO(seg(p, 0.325, 0.405));
        d.tram.style.transform = `translate3d(${lerp(-48.5, 64.1, tTram).toFixed(1)}px, ${lerp(28.0, -37.0, tTram).toFixed(1)}px, 0)`;
      }

      const hp = seg(p, 0.382, 0.458);
      const he = easeIO(hp);
      if (homeRig) homeRig.style.transformOrigin = '40.52% 49.07%';
      showEl(
        homeRig,
        hp > 0 && hp < 1,
        Math.min(1, hp * 4.2) * (1 - seg(hp, 0.76, 1)),
        `translate3d(-50%, -50%, 0) scale(${logZoom(0.56, 3.35, he).toFixed(3)})`,
      );
      const curtT = easeIO(seg(p, 0.398, 0.452));
      if (d.curtainL) d.curtainL.style.transform = `translate3d(${lerp(0, -38, curtT).toFixed(1)}px, ${lerp(0, -18, curtT).toFixed(1)}px, 0)`;
      if (d.curtainR) d.curtainR.style.transform = `translate3d(${lerp(0, 38, curtT).toFixed(1)}px, ${lerp(0, 18, curtT).toFixed(1)}px, 0)`;
    } else {
      showEl(isoCityRig, false, 0);
      showEl(homeRig, false, 0);
    }

    // Subtle flat-matte architectural curtain edge wipes sweeping outward at p=0.435..0.462
    const wVis = p > 0.434 && p < 0.463;
    const wT = easeIO(seg(p, 0.435, 0.462));
    const wOp = Math.sin(wT * Math.PI) * 0.92;
    const slide = lerp(0, 108, wT);
    showEl(d.wipeL, wVis, wOp, `translate3d(${(-slide).toFixed(1)}%, 0, 0)`);
    showEl(d.wipeR, wVis, wOp, `translate3d(${slide.toFixed(1)}%, 0, 0)`);
  }

  // Beats 5-7: Room horizontal pan + parallax, sound-wave bridge draw, zoom-out X-ray brain synapses
  function roomFx(roomBackdrop, profileRig, p, vw, pipOpen, dollyOut, mobile = false) {
    const d = cache();
    const panT = easeIO(seg(p, 0.440, 0.520));
    const roomX = (mobile ? lerp(vw * 0.04, -vw * 0.04, panT) : lerp(vw * 0.085, -vw * 0.045, panT)) * (1 - dollyOut * 0.8);
    const roomScale = lerp(1.12, 1.04, panT) * lerp(1.0, 0.92, dollyOut);
    const roomOp = lerp(0.72, 1.0, dollyOut);
    showEl(roomBackdrop, true, roomOp, `translate3d(calc(-50% + ${roomX.toFixed(1)}px), -50%, 0) scale(${roomScale.toFixed(3)})`);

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
    const brainZoom = mobile ? logZoom(1.12, 1.0, dollyOut) : logZoom(1.22, 0.96, dollyOut);
    showEl(profileRig, dollyOut > 0.02, dollyOut, `translate3d(-50%, -50%, 0) scale(${brainZoom.toFixed(3)})`);
    const ringT = easeOut(seg(p, 0.600, 0.642));
    if (d.xray1) {
      d.xray1.style.opacity = (ringT * 0.86).toFixed(3);
      d.xray1.style.transform = `scale(${lerp(0.84, 1.0, ringT).toFixed(3)})`;
    }
    if (d.xray2) {
      d.xray2.style.opacity = (ringT * 0.62).toFixed(3);
      d.xray2.style.transform = `scale(${lerp(0.78, 1.0, ringT).toFixed(3)})`;
    }
    if (d.brainRig) {
      d.brainRig.style.opacity = lerp(0.62, 1.0, easeOut(seg(p, 0.600, 0.635))).toFixed(3);
    }
    d.synapses.forEach((s, i) => {
      const st = easeOut(seg(p, 0.606 + i * 0.004, 0.630 + i * 0.0045));
      if (s.core) {
        s.core.style.strokeDashoffset = (100 * (1 - st)).toFixed(1);
        s.core.style.opacity = (st > 0.01 ? 0.98 : 0).toFixed(3);
      }
      if (s.aura) s.aura.style.opacity = lerp(0.08, 0.72, st).toFixed(3);
    });
  }

  // Beat 9: Vertical crane-up + envelopes flying strictly along SVGPathElement arcs + phones waking
  function groupIso(lyGroupIso, groupIsoSlot, p, vh, mobile = false) {
    const gIsoVis = p > 0.742 && p < 0.828;
    const gIsoOp = Math.min(1, seg(p, 0.742, 0.766) * 1.45) * (1 - seg(p, 0.802, 0.828));
    showEl(lyGroupIso, gIsoVis, gIsoOp);
    if (!gIsoVis) {
      showEl(groupIsoSlot, false, 0);
      return;
    }
    const ct = easeIO(seg(p, 0.742, 0.822));
    const craneY = lerp(vh * 0.26, -vh * 0.04, ct);
    showEl(groupIsoSlot, true, 1, `translate3d(0, ${craneY.toFixed(1)}px, 0) scale(${lerp(0.95, 1.02, ct).toFixed(3)})`);

    const gmRoot = mobile ? byId('group-iso-mobile') : null;
    if (gmRoot) {
      const cards = [...gmRoot.querySelectorAll('.gm-card[data-gm-idx]')]
        .sort((a, b) => (Number(a.dataset.gmIdx) || 0) - (Number(b.dataset.gmIdx) || 0));
      cards.forEach((card, i) => {
        const kt = easeOut(seg(p, 0.745 + i * 0.005, 0.761 + i * 0.005));
        card.style.opacity = kt.toFixed(3);
        card.style.transform = `translate3d(0, ${lerp(18, 0, kt).toFixed(1)}px, 0) scale(${lerp(0.88, 1.0, kt).toFixed(3)})`;
        card.classList.toggle('is-lit', kt > 0.85);
      });
    }

    const d = cache();
    for (let i = 0; i < 4; i += 1) {
      const envT = easeIO(seg(p, 0.748 + i * 0.006, 0.788 + i * 0.006));
      const arc = d.arcs[i];
      const env = d.envs[i];
      const dev = d.devs[i];
      const ping = d.pings[i];
      if (arc) arc.style.opacity = lerp(0.25, 0.95, envT).toFixed(3);
      if (env && arc && arcLens[i] > 0) {
        const pt = getArcPoint(arc, arcLens[i], envT);
        if (pt) {
          env.setAttribute('transform', `translate(${pt.x.toFixed(1)},${pt.y.toFixed(1)}) rotate(${pt.deg.toFixed(1)})`);
          const eOp = Math.min(1, seg(envT, 0.0, 0.14) * 1.2) * (1 - seg(envT, 0.90, 1.0) * 0.35);
          env.style.opacity = eOp.toFixed(3);
        }
      }
      const wake = easeOut(seg(envT, 0.58, 1.0));
      if (dev) {
        dev.style.opacity = lerp(0.76, 1.0, wake).toFixed(3);
        dev.style.transform = `scale(${(1 + Math.sin(wake * Math.PI) * 0.055).toFixed(3)})`;
      }
      if (ping) {
        ping.style.opacity = (Math.sin(wake * Math.PI) * 0.95).toFixed(3);
        ping.style.transform = `scale(${lerp(0.75, 1.38, wake).toFixed(3)})`;
      }
    }
  }

  // Beat 11: Diagonal tilt-down + brass loupe steering over Planta -> Cafe -> Pan -> Libro + vertical scan line
  function flatlay(lyPhoto, photoWrap, p, vw, vh, mobile) {
    const phVis = p > 0.885 && p < 0.968;
    const inT = easeIO(seg(p, 0.885, 0.910));
    const mcT = easeIO(seg(p, 0.940, 0.966));
    const outOp = 1 - seg(p, 0.954, 0.968);
    showEl(lyPhoto, phVis, inT * outOp);
    if (lyPhoto) lyPhoto.style.pointerEvents = phVis && p < 0.942 ? 'auto' : 'none';
    if (!phVis) return;

    const dx = lerp(-vw * (mobile ? 0.035 : 0.045), 0, inT);
    const dyIn = lerp(-vh * (mobile ? 0.09 : 0.14), 0, inT);
    const targetDy = (mobile ? -vh * 0.01 : vh * 0.10) + 6;
    const dy = dyIn + lerp(0, targetDy, mcT);
    const sc = lerp(1.10, 1.0, inT) * lerp(1.0, mobile ? 0.34 : 0.24, mcT);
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
        const lx = lerp(a.x, b.x, frac);
        const ly = lerp(a.y, b.y, frac);
        d.loupe.setAttribute('transform', `translate(${lx.toFixed(1)} ${ly.toFixed(1)})`);
      }
    }
    LOUPE_TARGETS.forEach((t, i) => {
      const lit = easeOut(seg(p, t.start - 0.004, t.start + 0.008));
      if (d.objBoxes[i]) d.objBoxes[i].style.opacity = lit.toFixed(3);
      if (d.objTags[i]) d.objTags[i].style.opacity = lit.toFixed(3);
    });
  }

  // Beat 12: Cafe room opens wide around match-cut table with vertical parallax + sequential speech bubbles
  function finale(lyFinale, slotCafe, finaleCta, p, mobile = false) {
    const finVis = p > 0.938;
    const finIn = easeIO(seg(p, 0.940, 0.976));
    showEl(lyFinale, finVis, finIn);
    if (!finVis) {
      lyFinale?.classList.remove('is-active');
      slotCafe?.classList.remove('is-active');
      showEl(slotCafe, false, 0);
      return;
    }
    showEl(slotCafe, true, 1, `scale(${lerp(1.28, 1.0, finIn).toFixed(3)})`);
    if (finIn > 0.35) {
      lyFinale?.classList.add('is-active');
      slotCafe?.classList.add('is-active');
    }
    const d = cache();
    const bulbShift = lerp(-28, 0, finIn);
    const charShift = lerp(12, 0, finIn);
    d.cafeBulbs.forEach((el) => setTranslate(el, 0, bulbShift));
    d.cafeChars.forEach((el) => setTranslate(el, 0, charShift));
    setTranslate(d.cafeTable, 0, lerp(20, 0, finIn));

    d.cafeBubs.forEach((bub, i) => {
      if (!bub) return;
      const bt = easeOut(seg(p, 0.948 + i * 0.005, 0.962 + i * 0.005));
      bub.style.opacity = bt.toFixed(3);
      bub.style.transform = `translate3d(0, ${lerp(14, 0, bt).toFixed(1)}px, 0) scale(${lerp(0.84, 1.0, bt).toFixed(3)})`;
    });

    if (finaleCta) {
      const ct = easeIO(seg(p, 0.955, 0.988));
      finaleCta.style.opacity = ct.toFixed(3);
      finaleCta.style.transform = `translate3d(-50%, ${lerp(20, 0, ct).toFixed(1)}px, 0)`;
    }
  }

  return { resetCache, hero, desk, globeFx, portal, roomFx, groupIso, flatlay, finale };
}
