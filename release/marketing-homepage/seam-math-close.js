/* Closing-half 1:1 linear scroll-lock seam math — pure f(p) continuity, zero clip shapes. */

const PHONE_ZOOM = 7.6;
const BRAIN_ZOOM = 1.25;
const CARRIER_DIRS = [[0, -1], [1, 0], [0, 1], [-1, 0]];
const LOUPE_TARGETS = [
  { x: 252.8, y: 190.8, uStart: 0.20 },
  { x: 246.4, y: 378.0, uStart: 0.23 },
  { x: 406.4, y: 320.4, uStart: 0.26 },
  { x: 540.8, y: 454.8, uStart: 0.29 },
];

const clamp = (v, lo, hi) => (v < lo ? lo : v > hi ? hi : v);

// Scale-invariant resting offset of #smartphone (translate(416, 378) rotate(22) in 900x720) inside profileRig.
function getRestingHandOffset(profileRig, readerPhone, vw, vh) {
  const rr = profileRig?.getBoundingClientRect?.(), sr = readerPhone?.getBoundingClientRect?.();
  if (rr && rr.width > 12 && rr.height > 12 && sr && sr.width > 4) {
    const nx = (sr.left + sr.width * 0.5 - rr.left) / rr.width;
    const ny = (sr.top + sr.height * 0.5 - rr.top) / rr.height;
    return [(nx - 0.5) * (profileRig.offsetWidth || rr.width), (ny - 0.5) * (profileRig.offsetHeight || rr.height)];
  }
  return [-vw * 0.025, vh * 0.015];
}

// Palindromic Ch 5 -> Ch 6 (phone) -> Ch 7 (voice) -> Ch 8 (brain) -> Ch 9 (group) -> Ch 10 (room pullback).
export function roomWithReaderToPhoneMatch(roomBackdrop, profileRig, phoneDeck, d, p, vw, vh, pipOpen, mobile, h) {
  const { ch, chSeg, seg, lerp, logZoom, showEl, clamp01 } = h;
  const [handX, handY] = getRestingHandOffset(profileRig, d?.readerPhone, vw, vh);

  let camZoom = 1.0;
  if (p < ch(6.00)) camZoom = 1.0;
  else if (p < ch(8.00)) camZoom = logZoom(1.0, PHONE_ZOOM, chSeg(p, 6, 0.00, 0.34));
  else if (p < ch(9.00)) camZoom = logZoom(PHONE_ZOOM, BRAIN_ZOOM, chSeg(p, 8, 0.00, 0.34));
  else if (p < ch(10.00)) camZoom = logZoom(BRAIN_ZOOM, PHONE_ZOOM, chSeg(p, 9, 0.00, 0.24));
  else camZoom = logZoom(PHONE_ZOOM, 1.0, chSeg(p, 10, 0.14, 0.46));

  // Rigidly locks #smartphone from resting hand offset at 1.0x into exact viewport center at 7.6x.
  const zoomFrac = clamp((camZoom - 1.0) / (PHONE_ZOOM - 1.0), 0, 1);
  const rigShiftX = handX * (1 - camZoom - zoomFrac), rigShiftY = handY * (1 - camZoom - zoomFrac);
  const camTf = `translate3d(calc(-50% + ${rigShiftX.toFixed(1)}px), calc(-50% + ${rigShiftY.toFixed(1)}px), 0) scale(${camZoom.toFixed(3)})`;

  // Reader stays visible (opacity: 1) sitting on the rug inside the room across Ch 5–10.
  showEl(roomBackdrop, true, 1, camTf);
  showEl(profileRig, true, 1, camTf);

  const { walls, win, props, rug } = d?.roomPlanes || {};
  if (win) win.style.transform = `translate3d(${(-8 * zoomFrac).toFixed(1)}px, 0, 0)`;
  if (walls) walls.style.transform = `translate3d(${(-14 * zoomFrac).toFixed(1)}px, 0, 0)`;
  if (props) props.style.transform = `translate3d(${(-22 * zoomFrac).toFixed(1)}px, 0, 0)`;
  if (rug) rug.style.transform = 'translate3d(0px, 0, 0)';

  const shortMob = mobile && vh < 720;
  const baseX = mobile ? 0 : lerp(0, -184, pipOpen);
  const baseY = mobile ? lerp(0, shortMob ? -112 : -154, pipOpen) : 0;
  const pipScale = mobile ? lerp(1.0, shortMob ? 0.74 : 0.78, pipOpen) : lerp(1.0, 0.88, pipOpen);
  const topDelta = (mobile ? -0.03 : -0.01) * vh;
  const dX = handX * (1 - zoomFrac) + baseX, dY = (handY + topDelta) * (1 - zoomFrac) + baseY;
  const phoneVis = camZoom >= 2.2, phoneOp = phoneVis ? seg(camZoom, 2.2, 3.8) : 0;
  const phoneScale = clamp(camZoom / PHONE_ZOOM, 0.16, 1.0) * pipScale;
  showEl(phoneDeck, phoneVis && phoneOp > 0.004, phoneOp, `translate3d(calc(-50% + ${dX.toFixed(1)}px), calc(-50% + ${dY.toFixed(1)}px), 0) scale(${phoneScale.toFixed(3)})`);

  if (d?.voiceBridge) {
    d.voiceBridge.style.opacity = clamp01(pipOpen * 1.35).toFixed(3);
    (d.bridgePaths || []).forEach((bp, i) => {
      bp.style.strokeDashoffset = (100 * (1 - seg(pipOpen, 0.08 + i * 0.08, 0.92))).toFixed(1);
    });
  }

  const ringT = chSeg(p, 8, 0.22, 0.52) * (1 - chSeg(p, 9, 0.00, 0.20));
  if (d?.xray1) { d.xray1.style.opacity = (ringT * 0.86).toFixed(3); d.xray1.style.transform = `scale(${lerp(0.84, 1.0, ringT).toFixed(3)})`; }
  if (d?.xray2) { d.xray2.style.opacity = (ringT * 0.62).toFixed(3); d.xray2.style.transform = `scale(${lerp(0.78, 1.0, ringT).toFixed(3)})`; }
  if (d?.brainRig) d.brainRig.style.opacity = ringT.toFixed(3);
  (d?.synapses || []).forEach((s, i) => {
    const st = chSeg(p, 8, 0.22 + i * 0.04, 0.36 + i * 0.04);
    if (s.core) { s.core.style.strokeDashoffset = (100 * (1 - st)).toFixed(1); s.core.style.opacity = (st > 0.01 ? 0.98 : 0).toFixed(3); }
    if (s.aura) s.aura.style.opacity = lerp(0.08, 0.72, st).toFixed(3);
  });
  return [handX, handY];
}

// Persistent 4 packet pills (#carrier-g1..4: a4d2, 7e91, c30b, f856) traveling Send -> diamond -> NYC hubAnchor.
export function groupCarriersMatch(carrierEls, p, vw, vh, hubAnchor, h) {
  if (!carrierEls || !carrierEls.length) return;
  const { ch, chSeg, lerp, logZoom } = h;
  if (p < ch(10.02) || p > ch(11.60)) {
    carrierEls.forEach((el) => {
      if (!el) return;
      el.style.visibility = 'hidden';
      el.style.opacity = '0';
      el.style.pointerEvents = 'none';
    });
    return;
  }

  const startX = Math.min(vw * 0.34, 152), startY = -vh * 0.05 + Math.min(vh * 0.14, 82);
  const endX = Array.isArray(hubAnchor) ? hubAnchor[0] - vw * 0.5 : 0;
  const endY = Array.isArray(hubAnchor) ? hubAnchor[1] - vh * 0.5 : -vh * 0.04;
  const rx = Math.min(vw * 0.16, 132), ry = Math.min(vh * 0.13, 86);
  const op = chSeg(p, 10, 0.02, 0.06) * (1 - chSeg(p, 11, 0.52, 0.60));

  carrierEls.forEach((el, i) => {
    if (!el) return;
    const [dx, dy] = CARRIER_DIRS[i % CARRIER_DIRS.length];
    const burstT = chSeg(p, 10, 0.04 + i * 0.02, 0.24 + i * 0.02);
    const convergeT = chSeg(p, 11, 0.14 + i * 0.02, 0.50 + i * 0.02);
    const spread = burstT * (1 - convergeT);
    const px = lerp(lerp(startX, 0, burstT), endX, convergeT) + dx * rx * spread;
    const py = lerp(lerp(startY, 0, burstT), endY, convergeT) + dy * ry * spread;
    const sc = logZoom(0.55, 1.0, burstT) * logZoom(1.0, 0.42, convergeT);
    el.style.visibility = op > 0.004 ? 'visible' : 'hidden';
    el.style.opacity = op.toFixed(3);
    el.style.pointerEvents = 'none';
    el.style.transform = `translate3d(calc(-50% + ${px.toFixed(1)}px), calc(-50% + ${py.toFixed(1)}px), 0) scale(${sc.toFixed(3)})`;
  });
}

// Seam Ch 13 (flat-lay) -> Ch 14 (edge-to-edge photo zoom into shared 1440x820 café finale).
export function flatlayToCafeMatch(lyPhoto, photoWrap, lyFinale, slotCafe, finaleCta, d, p, vw, vh, mobile, landAnchor, h, inCafeLoop = false) {
  const { ch, chSeg, seg, lerp, logZoom, showEl, setClip, setTranslate } = h;
  if (p <= ch(12.94) || p >= ch(14.44)) {
    setClip(lyPhoto, 'none');
    showEl(lyPhoto, false, 0);
    if (lyPhoto) lyPhoto.style.pointerEvents = 'none';
  } else {
    const inT = chSeg(p, 13, 0.00, 0.24), pushIntoCafe = chSeg(p, 14, 0.00, 0.38);
    const op = seg(inT, 0.0, 0.20) * (1 - seg(chSeg(p, 14, 0.32, 0.40), 0, 1));
    setClip(lyPhoto, 'none');
    showEl(lyPhoto, op > 0.004, op);
    if (lyPhoto) lyPhoto.style.pointerEvents = op > 0.5 && p < ch(14.02) ? 'auto' : 'none';
    const ax = landAnchor ? landAnchor[0] - vw * 0.5 : 0, ay = landAnchor ? landAnchor[1] - vh * 0.46 : 0;
    const sc = logZoom(0.08, 1.0, inT) * logZoom(1.0, mobile ? 2.1 : 3.15, pushIntoCafe);
    let pOffX = 0, pOffY = 0;
    if (pushIntoCafe > 0.001 && d?.mainPhotoFrame && photoWrap && d.mainPhotoFrame.offsetParent === photoWrap) {
      const localDx = d.mainPhotoFrame.offsetLeft + d.mainPhotoFrame.offsetWidth * 0.5 - photoWrap.offsetWidth * 0.5;
      const localDy = d.mainPhotoFrame.offsetTop + d.mainPhotoFrame.offsetHeight * 0.5 - photoWrap.offsetHeight * 0.5;
      pOffX = (vw * 0.5 - (photoWrap.offsetLeft + photoWrap.offsetWidth * 0.5) - localDx * sc) * pushIntoCafe;
      pOffY = (vh * 0.5 - (photoWrap.offsetTop + photoWrap.offsetHeight * 0.5) - localDy * sc) * pushIntoCafe;
    }
    if (photoWrap) photoWrap.style.transform = `translate3d(${(lerp(ax, 0, inT) + pOffX).toFixed(1)}px, ${(lerp(ay, 0, inT) + pOffY).toFixed(1)}px, 0) rotate(0deg) scale(${sc.toFixed(3)})`;
    const sideOp = 1 - chSeg(p, 14, 0.00, 0.12);
    if (d?.flatlayMenu) d.flatlayMenu.style.opacity = sideOp.toFixed(3);
    if (d?.flatlayNote) d.flatlayNote.style.opacity = sideOp.toFixed(3);
    if (d?.flatlayFrame) d.flatlayFrame.style.opacity = sideOp.toFixed(3);
    LOUPE_TARGETS.forEach((t, i) => {
      const lit = chSeg(p, 13, t.uStart, t.uStart + 0.05) * sideOp;
      if (d?.objBoxes?.[i]) d.objBoxes[i].style.opacity = lit.toFixed(3);
      if (d?.objTags?.[i]) d.objTags[i].style.opacity = lit.toFixed(3);
    });
    if (!mobile && d?.scanLine) {
      const scanT = chSeg(p, 13, 0.18, 0.38);
      d.scanLine.style.transform = `translate3d(0, ${lerp(-158, 294, scanT).toFixed(1)}px, 0)`;
      d.scanLine.style.opacity = (Math.sin(scanT * Math.PI) * 0.92).toFixed(3);
    }
    if (!mobile && d?.loupe) {
      const lt = chSeg(p, 13, 0.18, 0.36) * 3;
      const idx = Math.min(2, Math.floor(lt)), a = LOUPE_TARGETS[idx], b = LOUPE_TARGETS[idx + 1], frac = lt - idx;
      d.loupe.setAttribute('transform', `translate(${lerp(a.x, b.x, frac).toFixed(1)} ${lerp(a.y, b.y, frac).toFixed(1)})`);
      d.loupe.style.opacity = (chSeg(p, 13, 0.15, 0.20) * (1 - chSeg(p, 13, 0.36, 0.44))).toFixed(3);
    }
  }

  const cafeBaseReady = p >= ch(14.90);
  if (p <= ch(13.96)) {
    setClip(lyFinale, 'none');
    lyFinale?.classList.remove('is-active');
    slotCafe?.classList.remove('is-active');
    showEl(lyFinale, false, 0);
    showEl(slotCafe, false, 0);
    return { cafeBaseReady: false };
  }
  const finIn = chSeg(p, 14, 0.10, 0.48), finOp = seg(chSeg(p, 14, 0.24, 0.40), 0, 1);
  setClip(lyFinale, 'none');
  showEl(lyFinale, finOp > 0.004, finOp);
  showEl(slotCafe, true, 1, inCafeLoop || cafeBaseReady ? undefined : `scale(${logZoom(0.84, 1.0, finIn).toFixed(3)})`);
  const finOn = finOp > 0.25;
  lyFinale?.classList.toggle('is-active', finOn);
  slotCafe?.classList.toggle('is-active', finOn);
  (d?.cafeBulbs || []).forEach((el) => setTranslate(el, 0, lerp(-24, 0, finIn)));
  (d?.cafeChars || []).forEach((el) => setTranslate(el, 0, lerp(10, 0, finIn)));
  setTranslate(d?.cafeTable, 0, lerp(16, 0, finIn));
  (d?.cafeBubs || []).forEach((bub, i) => {
    if (!bub) return;
    const bt = chSeg(p, 14, 0.38 + i * 0.03, 0.49 + i * 0.03);
    bub.style.opacity = bt.toFixed(3);
    if (!inCafeLoop) bub.style.transform = `translate3d(0, ${lerp(14, 0, bt).toFixed(1)}px, 0) scale(${lerp(0.84, 1.0, bt).toFixed(3)})`;
  });
  if (finaleCta) {
    const ct = chSeg(p, 14, 0.48, 0.68);
    finaleCta.style.opacity = ct.toFixed(3);
    finaleCta.style.transform = `translate3d(-50%, ${lerp(20, 0, ct).toFixed(1)}px, 0)`;
  }
  return { cafeBaseReady };
}
