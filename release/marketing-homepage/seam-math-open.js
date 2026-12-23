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

const BLOCK_START_SCALE = 6.2;
const DESK_IN_BAY_SCALE = 0.19;
const BLOCK_NYC_SCALE = 0.045;

const CITY_SPAWN_SCALE = 0.06;
const CITY_PUSH_SCALE = 4.6;
const HOME_MATCH_SCALE = 0.22;
const HOME_WIN_PUSH_SCALE = 26.0;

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

// Clip #ly-room strictly to the transformed SVG glass panes of #hero-win-clip via getScreenCTM().
export function applyExactWindowClip(el, homeSvg, vw, vh) {
  if (!el) return false;
  const ctm = homeSvg?.getScreenCTM?.();
  if (!ctm || !(vw > 0) || !(vh > 0) || !Number.isFinite(ctm.a) || !Number.isFinite(ctm.d) || (Math.abs(ctm.a) < 1e-6 && Math.abs(ctm.c) < 1e-6)) {
    el.style.clipPath = 'none';
    return false;
  }
  const quad = HOME_WIN_PTS.map(([x, y]) => [ctm.a * x + ctm.c * y + ctm.e, ctm.b * x + ctm.d * y + ctm.f]);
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

// Ch 0 -> Ch 3.00: Desk -> rigid lockstep brownstone bay pullback -> NYC globe anchor + unified carrier envelope.
export function deskToBlockToNycMatch(lyCompose, pcMaya, senderBlockRig, carrierEnv, d, p, vw, vh, mobile, nycAnchor, h) {
  const { ch, chSeg, seg, lerp, logZoom, showEl, setClip } = h;
  const centerT = seg(p, 0, ch(1.12));
  const pullA = chSeg(p, 2, 0.00, 0.36);
  const pullB = chSeg(p, 2, 0.36, 0.86);
  const endFade = 1 - chSeg(p, 2, 0.80, 0.90);
  const blockOp = p >= ch(1.98) ? endFade : 0;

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

  const active = p < ch(2.92);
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

  if (carrierEnv) {
    const envActive = p >= ch(1.52) && p < ch(3.00);
    if (!envActive) {
      showEl(carrierEnv, false, 0);
    } else {
      const glideT = chSeg(p, 1, 0.52, 1.00);
      const envOp = chSeg(p, 1, 0.52, 0.56);
      const gx = lerp(vw * 0.56, vw * 0.5, glideT);
      const gy = lerp(vh * 0.24, bayY - 12, glideT);
      const ex = nycAnchor ? lerp(gx, nycAnchor[0], pullB) : gx;
      const ey = nycAnchor ? lerp(gy, nycAnchor[1], pullB) : gy;
      const eRot = lerp(-8, 0, glideT);
      const eSc = lerp(0.72, 1.0, glideT) * lerp(1.0, 0.62, pullB);
      showEl(carrierEnv, envOp > 0.004, envOp, `translate3d(${ex.toFixed(1)}px, ${ey.toFixed(1)}px, 0) rotate(${eRot.toFixed(1)}deg) scale(${eSc.toFixed(3)})`);
    }
  }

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

// Forward Ch 4-5 (beacon -> city -> townhouse -> window push) & reverse palindrome Ch 10-11.
export function cityToHomeMatch(isoCityRig, homeRig, lyRoom, d, p, vw, vh, mobile, destAnchor, h) {
  const { ch, chSeg, seg, lerp, logZoom, showEl, setClip } = h;
  const lyPortal = d?.lyPortal || homeRig?.closest?.('#ly-portal') || isoCityRig?.closest?.('#ly-portal') || null;
  if (p <= ch(4.24) || (p >= ch(6.02) && p <= ch(10.40)) || p >= ch(11.60)) {
    setClip(lyPortal, 'none');
    setClip(homeRig, 'none');
    showEl(lyPortal, false, 0);
    showEl(isoCityRig, false, 0);
    showEl(homeRig, false, 0);
    return { roomClipped: false, homeScale: 1 };
  }

  const forward = p < ch(8.0);
  const enterT = forward ? chSeg(p, 4, 0.28, 0.62) : 1 - chSeg(p, 11, 0.28, 0.56);
  const pushT = forward ? chSeg(p, 5, 0.00, 0.44) : 1 - chSeg(p, 11, 0.00, 0.28);
  const hPush = forward ? chSeg(p, 5, 0.54, 1.00) : 1 - chSeg(p, 10, 0.44, 0.92);
  const curtT = forward ? chSeg(p, 5, 0.46, 0.72) : 1 - chSeg(p, 10, 0.66, 0.94);

  const cityOp = (enterT > 0.01 ? 1 : 0) * (forward ? 1 - chSeg(p, 5, 0.38, 0.46) : chSeg(p, 11, 0.00, 0.06));
  const homeOp = forward ? chSeg(p, 5, 0.34, 0.42) : 1 - chSeg(p, 11, 0.02, 0.08);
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
    if (d?.tram && cityOp > 0.004) {
      const tTram = forward ? chSeg(p, 4, 0.30, 0.96) : 1 - chSeg(p, 11, 0.00, 0.56);
      d.tram.style.transform = `translate3d(${lerp(-48.5, 64.1, tTram).toFixed(1)}px, ${lerp(28.0, -37.0, tTram).toFixed(1)}px, 0)`;
    }
  }

  const homeSvg = d?.homeSvg || homeRig?.querySelector?.('svg');
  const inWinPush = forward ? p >= ch(5.44) : p < ch(11.00);
  const homeScale = inWinPush ? logZoom(1.0, HOME_WIN_PUSH_SCALE, hPush) : logZoom(HOME_MATCH_SCALE, 1.0, pushT);
  showEl(homeRig, homeOp > 0.004, homeOp);
  if (homeSvg) {
    if (inWinPush) {
      homeSvg.style.transformOrigin = HOME_WIN_ORIGIN;
      homeSvg.style.transform = `translate3d(0, 0, 0) scale(${homeScale.toFixed(3)})`;
    } else {
      const homeCy = homeSvg.offsetHeight ? homeSvg.offsetTop + homeSvg.offsetHeight * 0.5 : vh * (mobile ? 0.43 : 0.445);
      const by = lerp(anchorY - homeCy, 0, pushT);
      homeSvg.style.transformOrigin = '50% 50%';
      homeSvg.style.transform = `translate3d(0, ${by.toFixed(1)}px, 0) scale(${homeScale.toFixed(3)})`;
    }
  }

  if (d?.curtainL) d.curtainL.style.transform = `translate3d(${lerp(0, -40, curtT).toFixed(1)}px, ${lerp(0, -18, curtT).toFixed(1)}px, 0)`;
  if (d?.curtainR) d.curtainR.style.transform = `translate3d(${lerp(0, 40, curtT).toFixed(1)}px, ${lerp(0, 18, curtT).toFixed(1)}px, 0)`;

  const shouldClip = Boolean(lyRoom && homeSvg && (forward ? p >= ch(5.54) : p < ch(11.08)));
  const roomClipped = shouldClip ? applyExactWindowClip(lyRoom, homeSvg, vw, vh) : false;
  return { roomClipped, homeScale };
}
