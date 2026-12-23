/* Closing-half 1:1 linear scroll-lock seam math — pure f(p) continuity, zero clip shapes. */

const PHONE_ZOOM = 7.6;
const BRAIN_ZOOM_DESKTOP = 2.05;
const BRAIN_ZOOM_MOBILE = 1.75;
const CARRIER_DIRS = [[0, -1], [1, 0], [0, 1], [-1, 0]];
const LOUPE_TARGETS = [
  { x: 252.8, y: 190.8, uStart: 0.20 },
  { x: 246.4, y: 378.0, uStart: 0.23 },
  { x: 406.4, y: 320.4, uStart: 0.26 },
  { x: 540.8, y: 454.8, uStart: 0.29 },
];

const clamp = (v, lo, hi) => (v < lo ? lo : v > hi ? hi : v);

const DEG = Math.PI / 180;
const SMARTPHONE_TILT_DEG = 22;

// Exact, rotation-invariant resting offset of #smartphone (center (417, 379) in 900x720) inside profileRig.
function getRigMetrics(profileRig, vw, mobile) {
  const rigW = profileRig?.offsetWidth || (mobile ? Math.min(vw * 0.98, 410) : Math.min(560, vw * 0.84));
  const rigH = profileRig?.offsetHeight || rigW * 0.8;
  return {
    handX: (417 / 900 - 0.5) * rigW,
    handY: (379 / 720 - 0.5) * rigH,
    brainX: -0.22 * rigW,
    brainY: -0.17 * rigH,
  };
}

// Palindromic Ch 5 (parallax window entry) -> Ch 6 (leveled palm-to-phone) -> Ch 7 (voice) -> Ch 8 (brain) -> Ch 9 (group) -> Ch 10 (window pullback).
export function roomWithReaderToPhoneMatch(roomBackdrop, profileRig, phoneDeck, d, p, vw, vh, pipOpen, mobile, h) {
  const { ch, chSeg, seg, lerp, logZoom, showEl, clamp01 } = h;
  const { handX, handY, brainX, brainY } = getRigMetrics(profileRig, vw, mobile);
  const brainZoom = mobile ? BRAIN_ZOOM_MOBILE : BRAIN_ZOOM_DESKTOP;

  let camZoom = 1.0;
  let focusX = handX;
  let focusY = handY;
  let centerStrength = 0;

  if (p < ch(5.90)) {
    // True 3D depth through the open townhouse window: room & reader gently move closer (0.76x -> 1.12x) as window rushes past!
    const winEnter = chSeg(p, 5, 0.44, 0.90);
    camZoom = logZoom(0.76, 1.12, winEnter);
    centerStrength = winEnter * 0.14;
  } else if (p < ch(8.00)) {
    // Unbroken continuous dive straight from the window clearance (5.90) right into her palm (6.36) — zero pause!
    const t = seg(p, ch(5.90), ch(6.36));
    camZoom = logZoom(1.12, PHONE_ZOOM, t);
    centerStrength = lerp(0.14, 1.0, t);
  } else if (p < ch(9.00)) {
    const t = chSeg(p, 8, 0.00, 0.36);
    camZoom = logZoom(PHONE_ZOOM, brainZoom, t);
    focusX = lerp(handX, brainX, t);
    focusY = lerp(handY, brainY, t);
    centerStrength = 1.0;
  } else if (p < ch(10.00)) {
    const t = chSeg(p, 9, 0.00, 0.24);
    camZoom = logZoom(brainZoom, PHONE_ZOOM, t);
    focusX = lerp(brainX, handX, t);
    focusY = lerp(brainY, handY, t);
    centerStrength = 1.0;
  } else if (p < ch(10.42)) {
    // Immediate unbroken pullback right off Send (10.00 -> 10.42) — zero dead pause!
    const t = chSeg(p, 10, 0.00, 0.42);
    camZoom = logZoom(PHONE_ZOOM, 1.12, t);
    centerStrength = lerp(1.0, 0.14, t);
  } else {
    // Mirror parallax depth as we pull back out through her open window into the townhouse!
    const winExit = chSeg(p, 10, 0.42, 0.88);
    camZoom = logZoom(1.12, 0.76, winExit);
    centerStrength = lerp(0.14, 0.0, winExit);
  }

  // Smoothly counter-rotate camera by -22deg as we dive into her palm so her tilted #smartphone levels upright to 0deg!
  const levelT = seg(camZoom, 1.7, 4.8);
  const camRot = -SMARTPHONE_TILT_DEG * levelT;
  const rad = camRot * DEG;
  const cosR = Math.cos(rad), sinR = Math.sin(rad);

  // Focal-locked transform: (focusX, focusY) stays anchored cleanly through zoom AND rotation.
  const anchorShiftX = focusX * (1 - centerStrength);
  const anchorShiftY = focusY * (1 - centerStrength);
  const camTf = `translate3d(calc(-50% + ${anchorShiftX.toFixed(1)}px), calc(-50% + ${anchorShiftY.toFixed(1)}px), 0) rotate(${camRot.toFixed(2)}deg) scale(${camZoom.toFixed(3)}) translate3d(${(-focusX).toFixed(1)}px, ${(-focusY).toFixed(1)}px, 0)`;

  // Optical rack-focus: smoothly defocus & clear the room to a pure studio canvas (opacity 0) once inside the phone screen,
  // then rack crisply back into focus on Ch 8 (brain) and Ch 10 (window pullback) so interfaces have zero background clutter.
  const inPhoneFocus = seg(camZoom, 3.2, 5.4);
  const bgOp = 1 - inPhoneFocus;
  const blurPx = inPhoneFocus > 0.01 && bgOp > 0.004 ? (inPhoneFocus * 10).toFixed(1) : '';
  const bgFilter = blurPx ? `blur(${blurPx}px)` : 'none';
  if (roomBackdrop) roomBackdrop.style.filter = bgFilter;
  if (profileRig) profileRig.style.filter = bgFilter;
  showEl(roomBackdrop, bgOp > 0.004, bgOp, camTf);
  showEl(profileRig, bgOp > 0.004, bgOp, camTf);

  // Fade the SVG #smartphone bezel smoothly out once the leveled #phone-deck seamlessly covers it.
  if (d?.readerPhone) {
    const svgPhoneOp = 1 - seg(camZoom, 2.8, 4.2);
    d.readerPhone.style.opacity = svgPhoneOp.toFixed(3);
  }

  const zoomFrac = clamp((camZoom - 1.0) / (PHONE_ZOOM - 1.0), 0, 1);
  const { walls, win, props, rug } = d?.roomPlanes || {};
  if (win) win.style.transform = `translate3d(${(-8 * zoomFrac).toFixed(1)}px, 0, 0)`;
  if (walls) walls.style.transform = `translate3d(${(-14 * zoomFrac).toFixed(1)}px, 0, 0)`;
  if (props) props.style.transform = `translate3d(${(-22 * zoomFrac).toFixed(1)}px, 0, 0)`;
  if (rug) rug.style.transform = 'translate3d(0px, 0, 0)';

  const shortMob = mobile && vh < 720;
  const baseX = mobile ? 0 : lerp(0, -206, pipOpen);
  const baseY = mobile ? lerp(0, shortMob ? -112 : -154, pipOpen) : 0;
  const pipScale = mobile ? lerp(1.0, shortMob ? 0.76 : 0.80, pipOpen) : lerp(1.0, 0.92, pipOpen);
  const topDelta = (mobile ? -0.02 : -0.005) * vh;

  // Sub-pixel exact screen position & angle of #smartphone in her palm through zoom + camera leveling!
  const relX = (handX - focusX) * camZoom;
  const relY = (handY - focusY) * camZoom;
  const phoneScreenX = anchorShiftX + (relX * cosR - relY * sinR);
  const phoneScreenY = anchorShiftY + (relX * sinR + relY * cosR);
  const deckReady = seg(camZoom, 2.4, PHONE_ZOOM);
  const dX = phoneScreenX + baseX;
  const dY = phoneScreenY + topDelta * (1 - deckReady) + baseY;
  const dRot = SMARTPHONE_TILT_DEG + camRot; // Matches #smartphone's exact on-screen tilt (22 -> 0deg)!
  const phoneVis = camZoom >= 2.35;
  const phoneOp = phoneVis ? seg(camZoom, 2.35, 3.85) : 0;
  const phoneScale = clamp(camZoom / PHONE_ZOOM, 0.24, 1.0) * pipScale;
  showEl(phoneDeck, phoneVis && phoneOp > 0.004, phoneOp, `translate3d(calc(-50% + ${dX.toFixed(1)}px), calc(-50% + ${dY.toFixed(1)}px), 0) rotate(${dRot.toFixed(2)}deg) scale(${phoneScale.toFixed(3)})`);

  if (d?.voiceBridge) {
    d.voiceBridge.style.opacity = clamp01(pipOpen * 1.35).toFixed(3);
    (d.bridgePaths || []).forEach((bp, i) => {
      bp.style.strokeDashoffset = (100 * (1 - seg(pipOpen, 0.08 + i * 0.08, 0.92))).toFixed(1);
    });
  }

  const ringT = chSeg(p, 8, 0.18, 0.46) * (1 - chSeg(p, 9, 0.00, 0.18));
  if (d?.xray1) { d.xray1.style.opacity = (ringT * 0.92).toFixed(3); d.xray1.style.transform = `scale(${lerp(0.84, 1.06, ringT).toFixed(3)})`; }
  if (d?.xray2) { d.xray2.style.opacity = (ringT * 0.68).toFixed(3); d.xray2.style.transform = `scale(${lerp(0.78, 1.04, ringT).toFixed(3)})`; }
  if (d?.brainRig) d.brainRig.style.opacity = ringT.toFixed(3);
  (d?.synapses || []).forEach((s, i) => {
    const st = chSeg(p, 8, 0.18 + i * 0.04, 0.34 + i * 0.04);
    if (s.core) { s.core.style.strokeDashoffset = (100 * (1 - st)).toFixed(1); s.core.style.opacity = (st > 0.01 ? 0.98 : 0).toFixed(3); }
    if (s.aura) s.aura.style.opacity = lerp(0.12, 0.82, st).toFixed(3);
  });
  return [handX, handY];
}

// Sleek, physically-scaled rising packet chips (#carrier-g1..4) launching off Send -> rising above roof/beacon -> Tokyo pinpoint.
export function groupCarriersMatch(carrierEls, p, vw, vh, hubAnchor, h) {
  if (!carrierEls || !carrierEls.length) return;
  const { ch, chSeg, lerp, logZoom } = h;
  if (p < ch(10.02) || p > ch(11.54)) {
    carrierEls.forEach((el) => {
      if (!el) return;
      el.style.visibility = 'hidden';
      el.style.opacity = '0';
      el.style.pointerEvents = 'none';
    });
    return;
  }

  const startX = Math.min(vw * 0.14, 92), startY = Math.min(vh * 0.07, 46);
  const endX = Array.isArray(hubAnchor) ? hubAnchor[0] - vw * 0.5 : 0;
  const endY = Array.isArray(hubAnchor) ? hubAnchor[1] - vh * 0.5 : -vh * 0.05;
  // Compact rising fan above the phone/roof/beacon (never hovering over her face!) that shrinks cleanly with camera pullback.
  const rx = Math.min(vw * 0.052, 46), ry = Math.min(vh * 0.036, 26);
  const op = chSeg(p, 10, 0.02, 0.08) * (1 - chSeg(p, 11, 0.46, 0.54));

  carrierEls.forEach((el, i) => {
    if (!el) return;
    const [dx, dy] = CARRIER_DIRS[i % CARRIER_DIRS.length];
    const liftT = chSeg(p, 10, 0.02 + i * 0.015, 0.34 + i * 0.015);
    const shrinkT = chSeg(p, 10, 0.34, 0.96);
    const convergeT = chSeg(p, 11, 0.16 + i * 0.015, 0.50 + i * 0.015);
    const spread = liftT * lerp(1.0, 0.42, shrinkT) * (1 - convergeT);
    const baseLiftY = lerp(startY, -vh * 0.08, liftT);
    const px = lerp(lerp(startX, 0, liftT), endX, convergeT) + dx * rx * spread;
    const py = lerp(baseLiftY, endY, convergeT) + dy * ry * spread;
    const sc = logZoom(0.45, 0.82, liftT) * logZoom(1.0, 0.54, shrinkT) * logZoom(1.0, 0.32, convergeT);
    el.style.visibility = op > 0.004 ? 'visible' : 'hidden';
    el.style.opacity = op.toFixed(3);
    el.style.pointerEvents = 'none';
    el.style.transform = `translate3d(calc(-50% + ${px.toFixed(1)}px), calc(-50% + ${py.toFixed(1)}px), 0) scale(${sc.toFixed(3)})`;
  });
}

// Seam Ch 12.84 (Madrid pinpoint) -> Ch 13 (flat-lay over map) -> Ch 14 (seamless close-up café table handoff).
export function flatlayToCafeMatch(lyPhoto, photoWrap, lyFinale, slotCafe, finaleCta, d, p, vw, vh, mobile, landAnchor, h, inCafeLoop = false) {
  const { ch, chSeg, seg, lerp, logZoom, showEl, setClip, setTranslate } = h;
  if (p <= ch(12.82) || p >= ch(14.34)) {
    setClip(lyPhoto, 'none');
    showEl(lyPhoto, false, 0);
    if (lyPhoto) lyPhoto.style.pointerEvents = 'none';
  } else {
    const inT = seg(p, ch(12.84), ch(13.22));
    const pushIntoCafe = chSeg(p, 14, 0.00, 0.32);
    const op = seg(inT, 0.0, 0.22) * (1 - chSeg(p, 14, 0.24, 0.32));
    setClip(lyPhoto, 'none');
    showEl(lyPhoto, op > 0.004, op);
    if (lyPhoto) lyPhoto.style.pointerEvents = op > 0.5 && p < ch(14.02) ? 'auto' : 'none';
    const ax = landAnchor ? landAnchor[0] - vw * 0.5 : 0;
    const ay = landAnchor ? landAnchor[1] - vh * 0.46 : 0;
    const sc = logZoom(0.06, 1.0, inT) * logZoom(1.0, mobile ? 2.15 : 2.85, pushIntoCafe);
    let pOffX = 0, pOffY = 0;
    if (pushIntoCafe > 0.001 && d?.mainPhotoFrame && photoWrap && d.mainPhotoFrame.offsetParent === photoWrap) {
      const centerFrac = seg(pushIntoCafe, 0.0, 0.52);
      const localDx = d.mainPhotoFrame.offsetLeft + d.mainPhotoFrame.offsetWidth * 0.5 - photoWrap.offsetWidth * 0.5;
      const localDy = d.mainPhotoFrame.offsetTop + d.mainPhotoFrame.offsetHeight * 0.5 - photoWrap.offsetHeight * 0.5;
      pOffX = (vw * 0.5 - (photoWrap.offsetLeft + photoWrap.offsetWidth * 0.5) - localDx * sc) * centerFrac;
      pOffY = (vh * 0.5 - (photoWrap.offsetTop + photoWrap.offsetHeight * 0.5) - localDy * sc) * centerFrac;
    }
    if (photoWrap) photoWrap.style.transform = `translate3d(${(lerp(ax, 0, inT) + pOffX).toFixed(1)}px, ${(lerp(ay, 0, inT) + pOffY).toFixed(1)}px, 0) rotate(0deg) scale(${sc.toFixed(3)})`;
    const sideOp = 1 - chSeg(p, 14, 0.00, 0.24);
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

  const cafeBaseReady = p >= 0.992;
  if (p <= ch(14.16)) {
    setClip(lyFinale, 'none');
    lyFinale?.classList.remove('is-active');
    slotCafe?.classList.remove('is-active');
    showEl(lyFinale, false, 0);
    showEl(slotCafe, false, 0);
    return { cafeBaseReady: false };
  }
  const finIn = chSeg(p, 14, 0.20, 0.48);
  const finOp = chSeg(p, 14, 0.24, 0.32);
  setClip(lyFinale, 'none');
  showEl(lyFinale, finOp > 0.004, finOp);
  if (!inCafeLoop && !cafeBaseReady && slotCafe) {
    // Enter closely into the café table and settle directly into tight close-up of ALL 6 huddled friends!
    const startSc = mobile ? 1.84 : 1.76;
    const baseSc = mobile ? 1.48 : 1.36;
    const sc = logZoom(startSc, baseSc, finIn);
    const panY = mobile ? lerp(18, 12, finIn) : lerp(22, 16, finIn);
    slotCafe.style.transformOrigin = '50% 28%';
    showEl(slotCafe, true, 1, `translate3d(0px, ${panY.toFixed(1)}px, 0) scale(${sc.toFixed(4)})`);
  } else {
    showEl(slotCafe, true, 1);
  }
  const finOn = finOp > 0.25;
  lyFinale?.classList.toggle('is-active', finOn);
  slotCafe?.classList.toggle('is-active', finOn);
  (d?.cafeBulbs || []).forEach((el) => setTranslate(el, 0, lerp(-14, 0, finIn)));
  (d?.cafeChars || []).forEach((el) => setTranslate(el, 0, lerp(6, 0, finIn)));
  setTranslate(d?.cafeTable, 0, lerp(10, 0, finIn));
  (d?.cafeBubs || []).forEach((bub, i) => {
    if (!bub) return;
    const bt = chSeg(p, 14, 0.32 + i * 0.02, 0.42 + i * 0.02);
    bub.style.opacity = bt.toFixed(3);
    if (!inCafeLoop) bub.style.transform = `translate3d(0, ${lerp(10, 0, bt).toFixed(1)}px, 0) scale(${lerp(0.88, 1.0, bt).toFixed(3)})`;
  });
  if (finaleCta) {
    const ct = chSeg(p, 14, 0.40, 0.56);
    finaleCta.style.opacity = ct.toFixed(3);
    finaleCta.style.transform = `translate3d(-50%, ${lerp(16, 0, ct).toFixed(1)}px, 0)`;
  }
  return { cafeBaseReady };
}
