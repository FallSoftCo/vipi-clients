/* Pure 1:1 linear scroll-lock scaling seam math — identical rigid nested lockstep for Ch 2, Ch 4-5, and Ch 10-11. */

const BLOCK_ORIGIN = '50% 47.56%';
const HOME_WIN_ORIGIN = '40.52% 49.07%';
const HOME_WIN_PTS = [
  [393.2, 350.0],
  [497.4, 410.1],
  [497.4, 477.8],
  [393.2, 417.6],
];

const BLOCK_START_SCALE = 9.5;
const DESK_IN_BAY_SCALE = 0.19;
const BLOCK_NYC_SCALE = 0.04;

// Exact structural mirror of Ch 2 for the townhouse portal:
// Rendered onto fixed-viewport #portal-home-canvas (scale 1 always, zero CSS GPU tile scaling) so full 8.5x window clearance is rock-solid on every device.
const HOME_START_SCALE = 8.5;
const ROOM_IN_WIN_SCALE = 0.14;
const HOME_GLOBE_SCALE = 0.045;

const clampPct = (v) => v.toFixed(2);

function coversViewport(quad, vw, vh) {
  const corners = [[0, 0], [vw, 0], [vw, vh], [0, vh]];
  return corners.every(([px, py]) => {
    let pos = 0;
    let neg = 0;
    for (let i = 0; i < 4; i += 1) {
      const [ax, ay] = quad[i];
      const [bx, by] = quad[(i + 1) % 4];
      const cr = (bx - ax) * (py - ay) - (by - ay) * (px - ax);
      if (cr >= 0) pos += 1;
      if (cr <= 0) neg += 1;
    }
    return pos === 4 || neg === 4;
  });
}

// Analytic window clip directly from #portal-home-canvas draw rect (zero getScreenCTM() layout reflow!).
export function applyAnalyticWindowClip(el, rect, vw, vh, expand = 1) {
  if (!el || !rect || !(vw > 0) || !(vh > 0)) return false;
  const raw = HOME_WIN_PTS.map(([px, py]) => [rect.dx + (px / 1100) * rect.dw, rect.dy + (py / 840) * rect.dh]);
  const cx = (raw[0][0] + raw[2][0]) * 0.5;
  const cy = (raw[0][1] + raw[2][1]) * 0.5;
  const quad = expand > 1.001
    ? raw.map(([x, y]) => [cx + (x - cx) * expand, cy + (y - cy) * expand])
    : raw;
  if (coversViewport(quad, vw, vh)) {
    el.style.clipPath = 'none';
    return false;
  }
  const poly = quad.map(([x, y]) => `${clampPct((x / vw) * 100)}% ${clampPct((y / vh) * 100)}%`).join(', ');
  el.style.clipPath = `polygon(${poly})`;
  return true;
}

// Clip #ly-room strictly to the transformed SVG glass panes of #hero-win-clip via getScreenCTM() (fallback when canvas sprites unavailable).
export function applyExactWindowClip(el, homeSvg, vw, vh, expand = 1) {
  if (!el) return false;
  const ctm = homeSvg?.getScreenCTM?.();
  if (!ctm || !(vw > 0) || !(vh > 0) || !Number.isFinite(ctm.a) || !Number.isFinite(ctm.d) || (Math.abs(ctm.a) < 1e-6 && Math.abs(ctm.c) < 1e-6)) {
    el.style.clipPath = 'none';
    return false;
  }
  const raw = HOME_WIN_PTS.map(([x, y]) => [ctm.a * x + ctm.c * y + ctm.e, ctm.b * x + ctm.d * y + ctm.f]);
  const cx = (raw[0][0] + raw[2][0]) * 0.5;
  const cy = (raw[0][1] + raw[2][1]) * 0.5;
  const quad = expand > 1.001
    ? raw.map(([x, y]) => [cx + (x - cx) * expand, cy + (y - cy) * expand])
    : raw;
  if (coversViewport(quad, vw, vh)) {
    el.style.clipPath = 'none';
    return false;
  }
  const poly = quad.map(([x, y]) => `${clampPct((x / vw) * 100)}% ${clampPct((y / vh) * 100)}%`).join(', ');
  el.style.clipPath = `polygon(${poly})`;
  return true;
}

// Ch 0 -> Ch 1.12: Lift hero copy straight off the top while Maya's desk centers.
export function heroMatch(lyTitle, p, vh, { ch, seg, lerp, showEl, setClip }) {
  const t = seg(p, 0, ch(1.12));
  setClip(lyTitle, 'none');
  showEl(lyTitle, t < 0.99, 1 - seg(t, 0.55, 1.0), `translate3d(0, ${lerp(0, -vh * 0.72, t).toFixed(1)}px, 0)`);
  if (lyTitle) lyTitle.style.pointerEvents = 'none';
  const copy = lyTitle?.querySelector('.hero-copy');
  if (copy) copy.style.pointerEvents = t < 0.35 ? 'auto' : 'none';
}

// Ch 0 -> Ch 3.00: Desk -> rigid lockstep brownstone bay pullback -> NYC globe pinpoint.
export function deskToBlockToNycMatch(lyCompose, pcMaya, senderBlockRig, carrierEnv, d, p, vw, vh, mobile, nycAnchor, h) {
  const { ch, chSeg, seg, lerp, logZoom, showEl, setClip } = h;
  const centerT = seg(p, 0, ch(1.12));
  const pullA = chSeg(p, 2, 0.00, 0.38);
  const pullB = chSeg(p, 2, 0.38, 0.86);
  const blockIn = chSeg(p, 2, 0.00, 0.06);
  const endFade = 1 - chSeg(p, 2, 0.74, 0.86);
  const blockOp = blockIn * endFade;

  const shortMob = mobile && vh < 700;
  const startX = mobile ? 0 : vw * 0.165;
  const startY = mobile ? vh * (shortMob ? 0.045 : 0.035) : -vh * 0.04;
  const startS = mobile ? (shortMob ? 0.80 : 0.90) : 0.95;

  const bayY = vh * (mobile ? 0.52 : 0.53);
  const ax = nycAnchor ? nycAnchor[0] - vw * 0.5 : 0;
  const ay = nycAnchor ? nycAnchor[1] - bayY : 0;
  const tx = lerp(0, ax, pullB);
  const ty = lerp(0, ay, pullB);
  const globeShrink = logZoom(1.0, BLOCK_NYC_SCALE, pullB);

  const active = p < ch(2.88);
  setClip(lyCompose, 'none');
  showEl(lyCompose, active, active ? 1 : 0, 'translate3d(0, 0px, 0)');

  if (pcMaya) {
    const deskDy = pcMaya.offsetHeight ? bayY - (pcMaya.offsetTop + pcMaya.offsetHeight * 0.5) : 0;
    const cx = lerp(startX, 0, centerT) + tx;
    const cy = lerp(startY, 0, centerT) + lerp(0, deskDy, pullA) + ty;
    const sc = lerp(startS, 1.0, centerT) * logZoom(1.0, DESK_IN_BAY_SCALE, pullA) * globeShrink;
    pcMaya.classList.toggle('is-idle', p < ch(1.06));
    showEl(pcMaya, active && endFade > 0.004, endFade, `translate3d(${cx.toFixed(1)}px, ${cy.toFixed(1)}px, 0) scale(${sc.toFixed(3)})`);
  }

  const bVis = p >= ch(1.98) && active && blockOp > 0.002;
  const bSc = logZoom(BLOCK_START_SCALE, 1.0, pullA) * globeShrink;
  const drewCanvas = h.zoomCanvases?.drawBlock?.({ vis: bVis, op: blockOp, vw, vh, mobile, tx, ty, scale: bSc });
  if (senderBlockRig) {
    if (drewCanvas) {
      showEl(senderBlockRig, bVis, blockOp, 'none');
    } else {
      senderBlockRig.style.transformOrigin = BLOCK_ORIGIN;
      showEl(senderBlockRig, bVis, blockOp, `translate3d(calc(-50% + ${tx.toFixed(1)}px), calc(-47.56% + ${ty.toFixed(1)}px), 0) scale(${bSc.toFixed(3)})`);
    }
  }

  if (d?.livePill) {
    const pillOp = 1 - chSeg(p, 2, 0.00, 0.08);
    d.livePill.style.opacity = pillOp.toFixed(3);
    d.livePill.style.visibility = pillOp > 0.01 ? 'visible' : 'hidden';
  }
  if (d?.msgLift) {
    d.msgLift.style.opacity = '0';
    d.msgLift.style.visibility = 'hidden';
  }
  if (carrierEnv) showEl(carrierEnv, false, 0);

  if (d?.lockPulse) {
    const lT = chSeg(p, 1, 0.80, 0.96);
    d.lockPulse.style.transform = `scale(${(lT <= 0 ? 0.88 : 1 + Math.sin(lT * Math.PI) * 0.24).toFixed(3)})`;
    d.lockPulse.style.opacity = lerp(0.0, 1.0, lT).toFixed(3);
  }
  if (d?.senderHand) {
    if (p < ch(1.06)) {
      d.senderHand.style.transform = '';
    } else {
      const hEnv = p <= ch(1.34) ? Math.sin(chSeg(p, 1, 0.06, 0.34) * Math.PI) : 0;
      d.senderHand.style.transform = `rotate(${(Math.sin(p * 260) * hEnv * 2.2).toFixed(2)}deg)`;
    }
  }
}

// Exact mirror of deskToBlockToNycMatch for BOTH Forward Ch 4-5 (Globe -> Townhouse -> Room) & Reverse Ch 10-11 (Room -> Townhouse -> Globe).
// Zero incompatible city-to-house crossfade: Room scales in rigid lockstep inside the townhouse window, and townhouse scales directly onto the live solid globe!
export function cityToHomeMatch(isoCityRig, homeRig, lyRoom, d, p, vw, vh, mobile, destAnchor, h) {
  const { ch, chSeg, seg, lerp, logZoom, showEl, setClip } = h;
  const lyPortal = d?.lyPortal || homeRig?.closest?.('#ly-portal') || null;
  if (isoCityRig) showEl(isoCityRig, false, 0);

  if (p <= ch(4.14) || (p >= ch(5.96) && p <= ch(10.66)) || p >= ch(11.58)) {
    setClip(lyPortal, 'none');
    setClip(homeRig, 'none');
    showEl(lyPortal, false, 0);
    h.zoomCanvases?.drawHome?.({ vis: false, op: 0, vw, vh, mobile, tx: 0, ty: 0, scale: 1 });
    showEl(homeRig, false, 0, 'none');
    return { active: false, roomClipped: false, roomScale: 1, tx: 0, ty: 0, roomOp: 1 };
  }

  const forward = p < ch(8.0);
  // pullA = 0 at full room (8.5x townhouse), pullA = 1 at full townhouse (1.0x)
  // pullB = 0 at full townhouse (1.0x), pullB = 1 at tiny globe speck (0.045x on destAnchor)
  const pullB = forward ? 1 - chSeg(p, 4, 0.16, 0.96) : seg(p, ch(10.98), ch(11.54));
  const pullA = forward ? 1 - chSeg(p, 5, 0.00, 0.92) : chSeg(p, 10, 0.68, 0.98);
  const curtT = forward ? seg(p, ch(4.78), ch(5.32)) : 1 - seg(p, ch(10.80), ch(11.16));

  // Reveal townhouse cleanly once walls enter viewport and fade only at final tiny globe speck.
  const frameIn = seg(pullA, 0.04, 0.16);
  const speckFade = 1 - seg(pullB, 0.78, 0.94);
  const homeOp = frameIn * speckFade;

  const bayY = vh * (mobile ? 0.52 : 0.53);
  const ax = destAnchor ? destAnchor[0] - vw * 0.5 : 0;
  const ay = destAnchor ? destAnchor[1] - bayY : 0;
  const tx = lerp(0, ax, pullB);
  const ty = lerp(0, ay, pullB);
  const globeShrink = logZoom(1.0, HOME_GLOBE_SCALE, pullB);
  const homeScale = logZoom(HOME_START_SCALE, 1.0, pullA) * globeShrink;
  const roomScale = logZoom(1.0, ROOM_IN_WIN_SCALE, pullA) * globeShrink;

  setClip(lyPortal, 'none');
  setClip(homeRig, 'none');
  showEl(lyPortal, true, 1);

  const hVis = homeOp > 0.002;
  const canvasRect = h.zoomCanvases?.drawHome?.({ vis: hVis, op: homeOp, vw, vh, mobile, tx, ty, scale: homeScale });
  if (homeRig) {
    if (canvasRect) {
      showEl(homeRig, hVis, homeOp, 'none');
    } else {
      homeRig.style.transformOrigin = HOME_WIN_ORIGIN;
      showEl(
        homeRig,
        hVis,
        homeOp,
        hVis
          ? `translate3d(calc(-40.52% + ${tx.toFixed(1)}px), calc(-49.07% + ${ty.toFixed(1)}px), 0) scale(${homeScale.toFixed(3)})`
          : 'translate3d(-40.52%, -49.07%, 0) scale(1)',
      );
    }
  }
  const homeSvg = d?.homeSvg || homeRig?.querySelector?.('svg');
  if (homeSvg && !canvasRect) {
    homeSvg.style.transform = '';
    homeSvg.style.transformOrigin = '';
  }

  if (!canvasRect && d?.curtainL) d.curtainL.style.transform = `translate3d(${lerp(0, -40, curtT).toFixed(1)}px, ${lerp(0, -18, curtT).toFixed(1)}px, 0)`;
  if (!canvasRect && d?.curtainR) d.curtainR.style.transform = `translate3d(${lerp(0, 40, curtT).toFixed(1)}px, ${lerp(0, 18, curtT).toFixed(1)}px, 0)`;

  // Clip #ly-room strictly to the exact window glass quad (analytic from canvas rect = zero layout reflow!).
  const clipExpand = lerp(2.8, 1.0, seg(pullA, 0.04, 0.18));
  const roomClipped = Boolean(lyRoom && pullA > 0.04)
    ? (canvasRect ? applyAnalyticWindowClip(lyRoom, canvasRect, vw, vh, clipExpand) : (homeSvg ? applyExactWindowClip(lyRoom, homeSvg, vw, vh, clipExpand) : false))
    : false;
  if (!roomClipped && lyRoom) lyRoom.style.clipPath = 'none';

  return { active: true, roomClipped, roomScale, tx, ty, roomOp: speckFade };
}
