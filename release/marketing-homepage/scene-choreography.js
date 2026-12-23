/* Direct 1:1 linear weighted 14-chapter choreography — starts on Hero+Desk with long resting plateaus */

export const CH_WEIGHTS = [50, 260, 190, 210, 230, 190, 250, 330, 190, 240, 220, 210, 260, 270];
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

const FLATLAY_PHOTO = { x: 80, y: 90, w: 640, h: 480 };
const LOUPE_TARGETS = [
  { key: 'plant', pctX: 0.27, pctY: 0.21, uStart: 0.42 },
  { key: 'coffee', pctX: 0.26, pctY: 0.60, uStart: 0.46 },
  { key: 'bread', pctX: 0.51, pctY: 0.48, uStart: 0.50 },
  { key: 'book', pctX: 0.72, pctY: 0.76, uStart: 0.54 },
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

const HOME_WIN_PTS = [[393.2, 350.0], [497.4, 410.1], [497.4, 477.8], [393.2, 417.6]];
const VIEW_CORNERS = [[0, 0], [100, 0], [100, 100], [0, 100]];
const clampPoly = (v) => Math.max(-20, Math.min(120, v));
function setIsoWindowPortal(el, svgEl, t, vw, vh) {
  if (!el) return;
  if (t >= 0.999) { el.style.clipPath = 'none'; return; }
  const ctm = svgEl?.getScreenCTM?.();
  if (!ctm || !vw || !vh) { setRectPortal(el, t, svgEl?.getBoundingClientRect?.(), vw, vh, 8); return; }
  const poly = HOME_WIN_PTS.map(([x, y], i) => {
    const sx = clampPoly((ctm.a * x + ctm.c * y + ctm.e) / vw * 100);
    const sy = clampPoly((ctm.b * x + ctm.d * y + ctm.f) / vh * 100);
    return `${lerp(sx, VIEW_CORNERS[i][0], t).toFixed(2)}% ${lerp(sy, VIEW_CORNERS[i][1], t).toFixed(2)}%`;
  }).join(', ');
  el.style.clipPath = `polygon(${poly})`;
}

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
  const p0 = path.getPointAtLength(Math.max(0, d - 2.5));
  const p1 = path.getPointAtLength(Math.min(len, d + 2.5));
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
      homeGlass: byId('portal-glass-glow'), homeSvg: document.querySelector('#portal-home-rig > svg'),
      readerPhone: byId('smartphone'), gmHub: document.querySelector('#group-iso-mobile .gm-hub'),
      mainPhotoFrame: byId('main-photo-frame'), flatlayMenu: document.querySelector('.flatlay-photo-menu'), flatlayNote: byId('photo-side'),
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

  // Ch 0 -> Ch 1 (type, press, lock) -> Ch 2 (zooms onto NYC pin)
  function desk(lyCompose, pcMaya, p, vw, vh, mobile = false, nycAnchor = null) {
    const centerT = seg(p, 0, ch(1.12));
    const pullT = chSeg(p, 2, 0.00, 0.42);
    const deskOp = pullT > 0.45 ? 1 - seg(pullT, 0.45, 0.96) : 1;
    const startX = mobile ? 0 : vw * 0.19;
    const startY = mobile ? vh * (vh < 700 ? 0.145 : 0.165) : -vh * 0.01;
    const startS = mobile ? (vh < 700 ? 0.72 : 0.80) : 0.88;
    const ax = nycAnchor ? nycAnchor[0] - vw * 0.5 : 0;
    const ay = nycAnchor ? nycAnchor[1] - vh * 0.46 : 0;
    const cx = lerp(lerp(startX, 0, centerT), ax, pullT);
    const cy = lerp(lerp(startY, 0, centerT), ay, pullT);
    const sc = lerp(startS, 1.0, centerT) * logZoom(1.0, 0.22, pullT);
    setClip(lyCompose, 'none');
    showEl(lyCompose, p < ch(2.44), deskOp, 'translate3d(0, 0px, 0)');
    if (pcMaya) pcMaya.style.transform = `translate3d(${cx.toFixed(1)}px, ${cy.toFixed(1)}px, 0) scale(${sc.toFixed(3)})`;

    const d = cache();
    if (d.msgLift) {
      const mT = chSeg(p, 1, 0.56, 1.02);
      const arcX = lerp(0, 146, mT), arcY = lerp(16, -138, mT) - Math.sin(mT * Math.PI) * 34;
      const op = mT <= 0.001 ? 0.18 : Math.min(1, 0.25 + mT * 1.4) * (1 - seg(mT, 0.82, 1) * 0.25);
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

  // Ch 4 (City after orbital dive) -> Ch 5 (Townhouse) -> Ch 6 (window cutaway)
  function portal(lyPortal, isoCityRig, homeRig, p, vw, vh, mobile = false, destAnchor = null) {
    const d = cache();
    if (p <= ch(4.24) || p >= ch(6.32)) {
      setClip(lyPortal, 'none'); setClip(homeRig, 'none');
      showEl(lyPortal, false, 0); showEl(isoCityRig, false, 0); showEl(homeRig, false, 0);
      return;
    }
    setClip(lyPortal, 'none'); setClip(homeRig, 'none');
    showEl(lyPortal, true, 1);

    if (p < ch(5.42)) {
      const enterT = chSeg(p, 4, 0.28, 0.54);
      const pushT = chSeg(p, 5, 0.00, 0.40);
      const cityScale = logZoom(0.28, 1.0, enterT) * logZoom(1.0, mobile ? 2.35 : 2.85, pushT);
      const ax = destAnchor ? destAnchor[0] - vw * 0.5 : 0;
      const ay = destAnchor ? destAnchor[1] - vh * (mobile ? 0.41 : 0.44) : 0;
      const cityOp = seg(enterT, 0.0, 0.48) * (p > ch(5.14) ? 1 - chSeg(p, 5, 0.14, 0.40) : 1);
      if (isoCityRig) isoCityRig.style.transformOrigin = '49.68% 34.76%';
      showEl(isoCityRig, enterT > 0.01, cityOp, `translate3d(calc(-50% + ${lerp(ax, 0, enterT).toFixed(1)}px), calc(-50% + ${lerp(ay, 0, enterT).toFixed(1)}px), 0) scale(${cityScale.toFixed(3)})`);
      if (d.tram) {
        const tTram = chSeg(p, 4, 0.30, 0.96);
        d.tram.style.transform = `translate3d(${lerp(-48.5, 64.1, tTram).toFixed(1)}px, ${lerp(28.0, -37.0, tTram).toFixed(1)}px, 0)`;
      }
    } else showEl(isoCityRig, false, 0);

    if (p > ch(4.98)) {
      const hIn = chSeg(p, 5, 0.00, 0.40);
      const hPush = chSeg(p, 6, 0.00, 0.30);
      const cr = hIn < 0.99 ? isoCityRig?.getBoundingClientRect?.() : null;
      const bx = cr && cr.width > 12 ? cr.left + cr.width * 0.4968 - vw * 0.5 : 0;
      const by = cr && cr.height > 12 ? cr.top + cr.height * 0.3476 - vh * 0.44 : 0;
      showEl(homeRig, true, seg(hIn, 0.0, 0.40));
      const homeSvg = d.homeSvg || homeRig?.querySelector('svg');
      if (homeSvg) {
        homeSvg.style.transformOrigin = '40.52% 49.07%';
        homeSvg.style.transform = `translate3d(${lerp(bx, 0, hIn).toFixed(1)}px, ${lerp(by, 0, hIn).toFixed(1)}px, 0) scale(${(logZoom(0.38, 1.0, hIn) * logZoom(1.0, 5.2, hPush)).toFixed(3)})`;
      }
      const curtT = chSeg(p, 5, 0.60, 0.96);
      if (d.curtainL) d.curtainL.style.transform = `translate3d(${lerp(0, -40, curtT).toFixed(1)}px, ${lerp(0, -18, curtT).toFixed(1)}px, 0)`;
      if (d.curtainR) d.curtainR.style.transform = `translate3d(${lerp(0, 40, curtT).toFixed(1)}px, ${lerp(0, 18, curtT).toFixed(1)}px, 0)`;
    } else showEl(homeRig, false, 0);
  }

  function roomWindowPortal(lyRoom, p, vw, vh) {
    setIsoWindowPortal(lyRoom, cache().homeSvg, chSeg(p, 6, 0.00, 0.30), vw, vh);
  }

  function roomFx(roomBackdrop, profileRig, p, vw, vh, pipOpen, dollyOut, mobile = false) {
    const d = cache();
    const panT = chSeg(p, 6, 0.00, 0.44);
    const roomX = (mobile ? lerp(vw * 0.04, -vw * 0.04, panT) : lerp(vw * 0.085, -vw * 0.045, panT)) * (1 - dollyOut * 0.8);
    showEl(roomBackdrop, true, 1, `translate3d(calc(-50% + ${roomX.toFixed(1)}px), -50%, 0) scale(${(lerp(1.12, 1.04, panT) * lerp(1.0, 0.92, dollyOut)).toFixed(3)})`);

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
    showEl(profileRig, dollyOut > 0.01, seg(dollyOut, 0.0, 0.45), `translate3d(-50%, -50%, 0) scale(${brainZoom.toFixed(3)})`);
    const ringT = chSeg(p, 8, 0.14, 0.42);
    if (d.xray1) { d.xray1.style.opacity = (ringT * 0.86).toFixed(3); d.xray1.style.transform = `scale(${lerp(0.84, 1.0, ringT).toFixed(3)})`; }
    if (d.xray2) { d.xray2.style.opacity = (ringT * 0.62).toFixed(3); d.xray2.style.transform = `scale(${lerp(0.78, 1.0, ringT).toFixed(3)})`; }
    if (d.brainRig) d.brainRig.style.opacity = lerp(0.68, 1.0, ringT).toFixed(3);
    d.synapses.forEach((s, i) => {
      const st = chSeg(p, 8, 0.14 + i * 0.04, 0.26 + i * 0.04);
      if (s.core) { s.core.style.strokeDashoffset = (100 * (1 - st)).toFixed(1); s.core.style.opacity = (st > 0.01 ? 0.98 : 0).toFixed(3); }
      if (s.aura) s.aura.style.opacity = lerp(0.08, 0.72, st).toFixed(3);
    });
    const sr = d.readerPhone?.getBoundingClientRect?.();
    if (sr && sr.width > 4) return [sr.left + sr.width * 0.5 - vw * 0.5, sr.top + sr.height * 0.5 - vh * 0.45];
    return [mobile ? 18 : 26, mobile ? 26 : 36];
  }

  // Ch 10 (4-Device Separate Locks): crane up in 0.44, calm stop 0.44..1.00
  function groupIso(lyGroupIso, groupIsoSlot, p, vw, vh, mobile = false, globeHubAnchor = null) {
    if (p <= ch(9.92) || p >= ch(11.46)) {
      showEl(lyGroupIso, false, 0, 'translate3d(0, 0px, 0) scale(1)'); showEl(groupIsoSlot, false, 0);
      return [0.5, mobile ? 0.28 : 0.49];
    }
    const craneIn = chSeg(p, 10, -0.04, 0.44);
    const pullOut = chSeg(p, 11, 0.00, 0.42);
    const baseY = lerp(-vh, 0, craneIn);
    const tx = globeHubAnchor ? lerp(0, globeHubAnchor[0] - vw * 0.5, pullOut) : 0;
    const ty = globeHubAnchor ? lerp(baseY, globeHubAnchor[1] - vh * 0.5, pullOut) : baseY;
    const op = seg(craneIn, 0.0, 0.20) * (pullOut > 0.44 ? 1 - seg(pullOut, 0.44, 0.94) : 1);
    showEl(lyGroupIso, true, op, `translate3d(${tx.toFixed(1)}px, ${ty.toFixed(1)}px, 0) scale(${logZoom(1.0, 0.24, pullOut).toFixed(3)})`);

    const settle = chSeg(p, 10, 0.00, 0.44);
    showEl(groupIsoSlot, true, 1, `translate3d(0, ${lerp(vh * 0.022, -vh * 0.012, settle).toFixed(1)}px, 0) scale(${lerp(0.95, 1.0, settle).toFixed(3)})`);

    const d = cache();
    const gmRoot = mobile ? byId('group-iso-mobile') : null;
    if (gmRoot) {
      [...gmRoot.querySelectorAll('.gm-card[data-gm-idx]')]
        .sort((a, b) => (Number(a.dataset.gmIdx) || 0) - (Number(b.dataset.gmIdx) || 0))
        .forEach((card, i) => {
          const kt = chSeg(p, 10, 0.12 + i * 0.04, 0.28 + i * 0.04);
          card.style.opacity = '1';
          card.style.transform = `translate3d(0, ${lerp(12, 0, kt).toFixed(1)}px, 0) scale(${lerp(0.94, 1.0, kt).toFixed(3)})`;
          card.classList.toggle('is-lit', kt > 0.85);
        });
    }
    for (let i = 0; i < 4; i += 1) {
      const envT = chSeg(p, 10, 0.16 + i * 0.04, 0.40 + i * 0.04);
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

  // Ch 12 (Photo Flat-Lay): lands & reveals all 4 tags by 0.60, loupe exits by 0.68
  function flatlay(lyPhoto, photoWrap, p, vw, vh, mobile, landAnchor = null) {
    if (p <= ch(11.96) || p >= ch(13.40)) { setClip(lyPhoto, 'none'); showEl(lyPhoto, false, 0); return; }
    const inT = chSeg(p, 12, 0.22, 0.42);
    const pushIntoCafe = chSeg(p, 13, 0.00, 0.36);
    setClip(lyPhoto, 'none');
    showEl(lyPhoto, true, seg(inT, 0.0, 0.42));
    if (lyPhoto && p >= ch(13.02)) lyPhoto.style.pointerEvents = 'none';

    const ax = landAnchor ? landAnchor[0] - vw * 0.5 : -vw * 0.04;
    const ay = landAnchor ? landAnchor[1] - vh * 0.46 : -vh * 0.04;
    const sc = logZoom(0.36, 1.0, inT) * logZoom(1.0, mobile ? 1.55 : 2.15, pushIntoCafe);
    const d = cache();
    let pOffX = 0, pOffY = 0;
    if (pushIntoCafe > 0.001 && d.mainPhotoFrame && photoWrap) {
      const fr = d.mainPhotoFrame.getBoundingClientRect(), wr = photoWrap.getBoundingClientRect();
      if (fr.width > 12 && wr.width > 12) {
        pOffX = -((fr.left + fr.width * 0.5 - (wr.left + wr.width * 0.5)) / Math.max(0.25, sc)) * pushIntoCafe * 0.72;
        pOffY = -((fr.top + fr.height * 0.5 - (wr.top + wr.height * 0.5)) / Math.max(0.25, sc)) * pushIntoCafe * 0.72;
      }
    }
    if (photoWrap) photoWrap.style.transform = `translate3d(${(lerp(ax, 0, inT) + pOffX).toFixed(1)}px, ${(lerp(ay, 0, inT) + pOffY).toFixed(1)}px, 0) rotate(${lerp(mobile ? -3 : -4, 0, inT).toFixed(2)}deg) scale(${sc.toFixed(3)})`;
    const sideOp = 1 - chSeg(p, 13, 0.00, 0.16);
    if (d.flatlayMenu) d.flatlayMenu.style.opacity = sideOp.toFixed(3);
    if (d.flatlayNote) d.flatlayNote.style.opacity = sideOp.toFixed(3);
    LOUPE_TARGETS.forEach((t, i) => {
      const lit = chSeg(p, 12, t.uStart, t.uStart + 0.06) * sideOp;
      if (d.objBoxes[i]) d.objBoxes[i].style.opacity = lit.toFixed(3);
      if (d.objTags[i]) d.objTags[i].style.opacity = lit.toFixed(3);
    });
    if (!mobile) {
      if (d.scanLine) {
        const scanT = chSeg(p, 12, 0.40, 0.62);
        d.scanLine.style.transform = `translate3d(0, ${lerp(-158, 294, scanT).toFixed(1)}px, 0)`;
        d.scanLine.style.opacity = (Math.sin(scanT * Math.PI) * 0.92).toFixed(3);
      }
      if (d.loupe) {
        const lt = chSeg(p, 12, 0.40, 0.60) * 3;
        const idx = Math.min(2, Math.floor(lt)), a = LOUPE_TARGETS[idx], b = LOUPE_TARGETS[idx + 1], frac = lt - idx;
        const loupeFade = chSeg(p, 12, 0.36, 0.42) * (1 - chSeg(p, 12, 0.60, 0.68));
        d.loupe.setAttribute('transform', `translate(${lerp(a.x, b.x, frac).toFixed(1)} ${lerp(a.y, b.y, frac).toFixed(1)})`);
        d.loupe.style.opacity = loupeFade.toFixed(3);
      }
    }
  }

  // Ch 13 (Shared Café Finale): opens cleanly by 0.38, calm resting finale 0.58..1.00
  function finale(lyFinale, slotCafe, finaleCta, p, vw, vh) {
    if (p <= ch(12.96)) {
      setClip(lyFinale, 'none'); lyFinale?.classList.remove('is-active'); slotCafe?.classList.remove('is-active');
      showEl(lyFinale, false, 0); showEl(slotCafe, false, 0);
      return;
    }
    const frameT = chSeg(p, 13, 0.00, 0.38);
    const finIn = chSeg(p, 13, 0.02, 0.44);
    setRectPortal(lyFinale, frameT, cache().mainPhotoFrame?.getBoundingClientRect?.(), vw, vh, 8);
    showEl(lyFinale, true, seg(frameT, 0.0, 0.12));
    showEl(slotCafe, true, 1, `scale(${lerp(1.18, 1.0, finIn).toFixed(3)})`);
    const finOn = frameT > 0.25;
    lyFinale?.classList.toggle('is-active', finOn);
    slotCafe?.classList.toggle('is-active', finOn);
    const d = cache();
    d.cafeBulbs.forEach((el) => setTranslate(el, 0, lerp(-24, 0, finIn)));
    d.cafeChars.forEach((el) => setTranslate(el, 0, lerp(10, 0, finIn)));
    setTranslate(d.cafeTable, 0, lerp(16, 0, finIn));
    d.cafeBubs.forEach((bub, i) => {
      if (!bub) return;
      const bt = chSeg(p, 13, 0.22 + i * 0.04, 0.36 + i * 0.04);
      bub.style.opacity = bt.toFixed(3);
      bub.style.transform = `translate3d(0, ${lerp(14, 0, bt).toFixed(1)}px, 0) scale(${lerp(0.84, 1.0, bt).toFixed(3)})`;
    });
    if (finaleCta) {
      const ct = chSeg(p, 13, 0.36, 0.58);
      finaleCta.style.opacity = ct.toFixed(3);
      finaleCta.style.transform = `translate3d(-50%, ${lerp(20, 0, ct).toFixed(1)}px, 0)`;
    }
  }

  return { resetCache, hero, desk, globeFx, portal, roomWindowPortal, roomFx, groupIso, flatlay, finale };
}
