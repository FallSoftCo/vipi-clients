/* Pure 1:1 linear scroll-lock scaling seam math for opening & window aperture (Ch 0-5 & reverse Ch 10-11). */

const BLOCK_ORIGIN = '50% 47.56%';
const CITY_ORIGIN = '49.68% 38.54%';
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

const CITY_SPAWN_SCALE = 0.06;
const CITY_PUSH_SCALE = 6.8;
const HOME_MATCH_START = 1.65;
const HOME_MATCH_MID = 2.25;
const HOME_WIN_PUSH_SCALE = 15.5;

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

// Clip #ly-room strictly to the transformed SVG glass panes of #hero-win-clip via getScreenCTM() (with smooth corner clear).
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

// Ch 0 -> Ch 3.00: Desk -> smooth off-screen brownstone bay pullback -> NYC globe pinpoint (envelope emerges natively on globe).
export function deskToBlockToNycMatch(lyCompose, pcMaya, senderBlockRig, carrierEnv, d, p, vw, vh, mobile, nycAnchor, h) {
  const { ch, chSeg, seg, lerp, logZoom, showEl, setClip } = h;
  const centerT = seg(p, 0, ch(1.12));
  const pullA = chSeg(p, 2, 0.00, 0.38);
  const pullB = chSeg(p, 2, 0.38, 0.86);
  const blockIn = chSeg(p, 2, 0.00, 0.06);
  const endFade = 1 - chSeg(p, 2, 0.74, 0.86);
  const blockOp = blockIn * endFade;

  const shortMob = mobile && vh < 700;
  const startX = mobile ? 0 : vw * 0.19;
  const startY = mobile ? vh * (shortMob ? 0.145 : 0.165) : -vh * 0.01;
  const startS = mobile ? (shortMob ? 0.72 : 0.80) : 0.88;

  const bayY = vh * (mobile ? 0.41 : 0.44);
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
    showEl(pcMaya, active && endFade > 0.004, endFade, `translate3d(${cx.toFixed(1)}px, ${cy.toFixed(1)}px, 0) scale(${sc.toFixed(3)})`);
  }

  if (senderBlockRig) {
    const bVis = p >= ch(1.98) && active && blockOp > 0.002;
    const bSc = logZoom(BLOCK_START_SCALE, 1.0, pullA) * globeShrink;
    senderBlockRig.style.transformOrigin = BLOCK_ORIGIN;
    showEl(senderBlockRig, bVis, blockOp, `translate3d(calc(-50% + ${tx.toFixed(1)}px), calc(-47.56% + ${ty.toFixed(1)}px), 0) scale(${bSc.toFixed(3)})`);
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

  // Never kludge a DOM envelope sticker over Maya's desk; globe-renderer draws the courier envelope natively at NYC.
  if (carrierEnv) showEl(carrierEnv, false, 0);

  if (d?.lockPulse) {
    const lT = chSeg(p, 1, 0.54, 0.80);
    d.lockPulse.style.transform = `scale(${(lT <= 0 ? 0.88 : 1 + Math.sin(lT * Math.PI) * 0.24).toFixed(3)})`;
    d.lockPulse.style.opacity = lerp(0.45, 1.0, lT).toFixed(3);
  }
  if (d?.senderHand) {
    const hEnv = p >= ch(1.10) && p <= ch(1.44) ? Math.sin(chSeg(p, 1, 0.10, 0.44) * Math.PI) : 0;
    d.senderHand.style.transform = `rotate(${(Math.sin(p * 260) * hEnv * 2.2).toFixed(2)}deg)`;
  }
}

// Forward Ch 4-5 (globe -> street grid -> city -> edge-to-edge townhouse -> window -> moving room) & reverse Ch 10-11.
export function cityToHomeMatch(isoCityRig, homeRig, lyRoom, d, p, vw, vh, mobile, destAnchor, h) {
  const { ch, chSeg, seg, lerp, logZoom, showEl, setClip } = h;
  const lyPortal = d?.lyPortal || homeRig?.closest?.('#ly-portal') || isoCityRig?.closest?.('#ly-portal') || null;
  if (p <= ch(4.16) || (p >= ch(6.02) && p <= ch(10.36)) || p >= ch(11.60)) {
    setClip(lyPortal, 'none');
    setClip(homeRig, 'none');
    showEl(lyPortal, false, 0);
    showEl(isoCityRig, false, 0);
    showEl(homeRig, false, 0);
    return { roomClipped: false, homeScale: 1 };
  }

  const forward = p < ch(8.0);
  // Continuous unbroken forward motion: globe dive -> city growth (4.18..4.86) -> house push (4.84..5.42) -> window push (5.42..5.96).
  const enterT = forward ? chSeg(p, 4, 0.18, 0.86) : 1 - chSeg(p, 11, 0.28, 0.56);
  const pushT = forward ? seg(p, ch(4.84), ch(5.42)) : 1 - seg(p, ch(10.88), ch(11.28));
  const hPush = forward ? chSeg(p, 5, 0.42, 0.96) : 1 - chSeg(p, 10, 0.40, 0.92);
  const curtT = forward ? chSeg(p, 5, 0.36, 0.66) : 1 - chSeg(p, 10, 0.62, 0.90);

  // Lockstep edge-to-edge handoff: city pushes past neighboring blocks (4.2x -> 6.8x) directly into full-bleed townhouse (1.65x -> 2.25x).
  const swapT = seg(pushT, 0.66, 1.00);
  const cityOp = (enterT > 0.01 ? 1 : 0) * (1 - seg(pushT, 0.78, 1.00));
  const homeFrameOut = 1 - seg(hPush, 0.84, 0.98);
  const homeOp = seg(pushT, 0.66, 0.88) * homeFrameOut;
  const anchorY = vh * (mobile ? 0.41 : 0.44);

  setClip(lyPortal, 'none');
  setClip(homeRig, 'none');
  showEl(lyPortal, true, 1);

  if (isoCityRig) {
    const citySc = logZoom(CITY_SPAWN_SCALE, 1.0, enterT) * logZoom(1.0, CITY_PUSH_SCALE, pushT);
    const ax = destAnchor ? destAnchor[0] - vw * 0.5 : 0;
    const ay = destAnchor ? destAnchor[1] - anchorY : 0;
    const cx = lerp(ax, 0, enterT);
    const cy = lerp(ay, 0, enterT);
    isoCityRig.style.transformOrigin = CITY_ORIGIN;
    showEl(isoCityRig, enterT > 0.01 && cityOp > 0.004, cityOp, `translate3d(calc(-49.68% + ${cx.toFixed(1)}px), calc(-38.54% + ${cy.toFixed(1)}px), 0) scale(${citySc.toFixed(3)})`);
    if (d?.cityBeacon) {
      const bOp = 1 - seg(pushT, 0.20, 0.56);
      d.cityBeacon.style.opacity = bOp.toFixed(3);
    }
    if (d?.tram && cityOp > 0.004) {
      const tTram = forward ? chSeg(p, 4, 0.30, 0.96) : 1 - chSeg(p, 11, 0.00, 0.56);
      d.tram.style.transform = `translate3d(${lerp(-48.5, 64.1, tTram).toFixed(1)}px, ${lerp(28.0, -37.0, tTram).toFixed(1)}px, 0)`;
    }
  }

  const homeSvg = d?.homeSvg || homeRig?.querySelector?.('svg');
  // Single consistent transformOrigin (HOME_WIN_ORIGIN) across the entire townhouse & window push — zero origin snap!
  const homeScale = hPush > 0.001
    ? logZoom(HOME_MATCH_MID, HOME_WIN_PUSH_SCALE, hPush)
    : logZoom(HOME_MATCH_START, HOME_MATCH_MID, swapT);
  showEl(homeRig, homeOp > 0.004, homeOp);
  if (homeSvg) {
    homeSvg.style.transformOrigin = HOME_WIN_ORIGIN;
    homeSvg.style.transform = `translate3d(0, 0, 0) scale(${homeScale.toFixed(3)})`;
  }

  if (d?.curtainL) d.curtainL.style.transform = `translate3d(${lerp(0, -40, curtT).toFixed(1)}px, ${lerp(0, -18, curtT).toFixed(1)}px, 0)`;
  if (d?.curtainR) d.curtainR.style.transform = `translate3d(${lerp(0, 40, curtT).toFixed(1)}px, ${lerp(0, 18, curtT).toFixed(1)}px, 0)`;

  const shouldClip = Boolean(lyRoom && homeSvg && (forward ? p >= ch(5.42) : p < ch(11.02)));
  const clipExpand = lerp(1.0, 2.2, seg(hPush, 0.82, 0.96));
  const roomClipped = shouldClip ? applyExactWindowClip(lyRoom, homeSvg, vw, vh, clipExpand) : false;
  return { roomClipped, homeScale };
}
