/* Pure 1:1 linear scroll-lock scaling seam math for opening half (Ch 0 -> Ch 6). */

const BLOCK_ORIGIN = '50% 47.56%';
const CITY_ORIGIN = '49.68% 34.76%';
const HOME_WIN_ORIGIN = '40.52% 49.07%';

const BLOCK_START_SCALE = 5.8;
const DESK_IN_BAY_SCALE = 0.21;
const BLOCK_NYC_SCALE = 0.06;

const CITY_SPAWN_SCALE = 0.08;
const CITY_PUSH_SCALE = 4.6;
const HOME_MATCH_SCALE = 0.22;

const HOME_WIN_PUSH_SCALE = 11.0;
const ROOM_ENTRY_SCALE = 0.42;
const ROOM_REST_SCALE = 1.04;

// Ch 0 -> Ch 1.12: Lift hero copy straight off the top while Maya's desk centers.
export function heroMatch(lyTitle, p, vh, { ch, seg, lerp, showEl, setClip }) {
  const t = seg(p, 0, ch(1.12));
  setClip(lyTitle, 'none');
  showEl(lyTitle, t < 0.99, 1 - seg(t, 0.55, 1.0), `translate3d(0, ${lerp(0, -vh * 0.72, t).toFixed(1)}px, 0)`);
  if (lyTitle) lyTitle.style.pointerEvents = 'none';
  const copy = lyTitle?.querySelector('.hero-copy');
  if (copy) copy.style.pointerEvents = t < 0.35 ? 'auto' : 'none';
}

// Ch 0 -> Ch 2.68: Desk centers -> rigid lockstep pullback inside (640,390) bay -> shrinks onto NYC anchor.
export function deskToBlockToNycMatch(lyCompose, pcMaya, senderBlockRig, d, p, vw, vh, mobile, nycAnchor, h) {
  const { ch, chSeg, seg, lerp, logZoom, showEl, setClip } = h;
  const centerT = seg(p, 0, ch(1.12));
  const pullA = chSeg(p, 2, 0.00, 0.34);
  const pullB = chSeg(p, 2, 0.34, 0.68);
  const endFade = 1 - chSeg(p, 2, 0.56, 0.68);
  const blockOp = chSeg(p, 2, 0.00, 0.06) * endFade;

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

  const active = p < ch(2.70);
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
    const bVis = p > ch(1.99) && active && blockOp > 0.002;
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
    const mT = seg(p, ch(1.56), ch(2.44));
    const arcX = lerp(0, 146, mT);
    const arcY = lerp(16, -138, mT) - Math.sin(mT * Math.PI) * 34;
    const op = mT <= 0.001 ? 0.18 : Math.min(1, 0.25 + mT * 1.4) * (1 - seg(mT, 0.78, 1.0) * 0.45);
    d.msgLift.style.transform = `translate3d(${arcX.toFixed(1)}px, ${arcY.toFixed(1)}px, 0) rotate(${lerp(-6, 16, mT).toFixed(1)}deg) scale(${lerp(0.84, 1.08, Math.sin(mT * Math.PI) * 0.8 + mT * 0.2).toFixed(3)})`;
    d.msgLift.style.opacity = op.toFixed(3);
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

// Ch 4.26 -> Ch 6.00: City erupts out of sage beacon ring -> matched 4.6x / 0.22x swap onto townhouse.
export function cityToHomeMatch(isoCityRig, homeRig, d, p, vw, vh, mobile, destAnchor, h) {
  const { ch, chSeg, seg, lerp, logZoom, showEl, setClip } = h;
  if (p <= ch(4.24)) {
    showEl(isoCityRig, false, 0);
    showEl(homeRig, false, 0);
    return;
  }

  const enterT = chSeg(p, 4, 0.26, 0.54);
  const pushT = chSeg(p, 5, 0.00, 0.44);
  const anchorY = vh * (mobile ? 0.41 : 0.44);
  const cityOffX = (isoCityRig?.offsetWidth || 0) * 0.0032;
  const cityOffY = (isoCityRig?.offsetHeight || 0) * 0.1524;

  if (p < ch(5.48)) {
    const citySc = logZoom(CITY_SPAWN_SCALE, 1.0, enterT) * logZoom(1.0, CITY_PUSH_SCALE, pushT);
    const cityOp = seg(enterT, 0.0, 0.20) * (1 - chSeg(p, 5, 0.30, 0.44));
    const ax = destAnchor ? destAnchor[0] - vw * 0.5 : 0;
    const ay = destAnchor ? destAnchor[1] - anchorY : 0;
    const cx = lerp(ax + cityOffX, 0, enterT) + lerp(0, cityOffX, pushT);
    const cy = lerp(ay + cityOffY, 0, enterT) + lerp(0, cityOffY, pushT);
    if (isoCityRig) isoCityRig.style.transformOrigin = CITY_ORIGIN;
    showEl(isoCityRig, enterT > 0.005 && cityOp > 0.004, cityOp, `translate3d(calc(-50% + ${cx.toFixed(1)}px), calc(-50% + ${cy.toFixed(1)}px), 0) scale(${citySc.toFixed(3)})`);
    if (d?.tram) {
      const tTram = chSeg(p, 4, 0.30, 0.96);
      d.tram.style.transform = `translate3d(${lerp(-48.5, 64.1, tTram).toFixed(1)}px, ${lerp(28.0, -37.0, tTram).toFixed(1)}px, 0)`;
    }
  } else {
    showEl(isoCityRig, false, 0);
  }

  const homeSvg = d?.homeSvg || homeRig?.querySelector?.('svg');
  if (p < ch(6.00)) {
    const homeOp = chSeg(p, 5, 0.24, 0.38);
    setClip(homeRig, 'none');
    showEl(homeRig, homeOp > 0.004, homeOp);
    if (homeSvg) {
      const homeCy = homeSvg.offsetHeight ? homeSvg.offsetTop + homeSvg.offsetHeight * 0.5 : vh * (mobile ? 0.43 : 0.445);
      const bx = -(1 - pushT) * cityOffX;
      const by = lerp(anchorY - homeCy, 0, pushT) - (1 - pushT) * cityOffY;
      homeSvg.style.transformOrigin = pushT < 1 ? '50% 50%' : HOME_WIN_ORIGIN;
      homeSvg.style.transform = `translate3d(${bx.toFixed(1)}px, ${by.toFixed(1)}px, 0) scale(${logZoom(HOME_MATCH_SCALE, 1.0, pushT).toFixed(3)})`;
    }
  }

  if (p > ch(4.98)) {
    const curtT = chSeg(p, 5, 0.58, 0.94);
    if (d?.curtainL) d.curtainL.style.transform = `translate3d(${lerp(0, -40, curtT).toFixed(1)}px, ${lerp(0, -18, curtT).toFixed(1)}px, 0)`;
    if (d?.curtainR) d.curtainR.style.transform = `translate3d(${lerp(0, 40, curtT).toFixed(1)}px, ${lerp(0, 18, curtT).toFixed(1)}px, 0)`;
  }
}

// Ch 6.00 -> Ch 6.34: Optical push squarely through window glass -> room dollies straight out of it.
export function homeToRoomMatch(homeRig, roomBackdrop, roomBgWash, d, p, vw, vh, mobile, h) {
  const { ch, chSeg, seg, logZoom, showEl, setClip } = h;
  const hPush = chSeg(p, 6, 0.00, 0.34);
  const roomIn = chSeg(p, 6, 0.08, 0.34);

  if (p >= ch(6.00)) {
    const homeOp = 1 - chSeg(p, 6, 0.16, 0.30);
    setClip(homeRig, 'none');
    showEl(homeRig, homeOp > 0.004, homeOp);
    const homeSvg = d?.homeSvg || homeRig?.querySelector?.('svg');
    if (homeSvg && homeOp > 0.004) {
      homeSvg.style.transformOrigin = HOME_WIN_ORIGIN;
      homeSvg.style.transform = `translate3d(0, 0, 0) scale(${logZoom(1.0, HOME_WIN_PUSH_SCALE, hPush).toFixed(3)})`;
    }
  }

  if (roomBgWash) roomBgWash.style.opacity = chSeg(p, 6, 0.08, 0.24).toFixed(3);
  const roomOp = seg(roomIn, 0.0, 0.25);
  showEl(roomBackdrop, roomIn > 0.005, roomOp, `translate3d(-50%, -50%, 0) scale(${logZoom(ROOM_ENTRY_SCALE, ROOM_REST_SCALE, roomIn).toFixed(3)})`);
  return roomIn;
}
