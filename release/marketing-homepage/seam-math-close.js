/* Closing-half 1:1 linear scroll-lock seam math — pure f(p) continuity, zero clip shapes. */

const PHONE_ZOOM = 7.6;
const BRAIN_ZOOM_DESKTOP = 2.05;
const BRAIN_ZOOM_MOBILE = 1.75;
const CARRIER_DIRS = [[0, -1], [1, 0], [0, 1], [-1, 0]];
const LOUPE_TARGETS = [
  { x: 208.0, y: 267.6, uStart: 0.26 },
  { x: 256.0, y: 426.0, uStart: 0.36 },
  { x: 403.2, y: 330.0, uStart: 0.46 },
  { x: 572.8, y: 450.0, uStart: 0.56 },
];

// Normalized foreground table crop inside cafe-finale-vector.webp (1344x756) & cafe-finale-vector-mobile.webp (864x1536 9:16)
const DESK_TABLE_CROP = { imgW: 1344, imgH: 756, cx: 684 / 1344, cy: 558 / 756, rw: 528 / 1344 };
const MOB_TABLE_CROP = { imgW: 864, imgH: 1536, cx: 0.50926, cy: 0.62728, rw: 0.39352 };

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

// Consolidated monotonic flow: Ch 4-5 (window) -> Ch 6 (decrypt) -> Ch 7 (Shallow+Audio) -> Ch 8 (Deep+Hold) -> Ch 9 (React+Group) -> Ch 10 (ONE continuous zoom-out: Brain glow -> Room -> Window) -> Ch 11 (Globe).
export function roomWithReaderToPhoneMatch(roomBackdrop, profileRig, phoneDeck, d, p, vw, vh, pipOpen, mobile, h, portal = null) {
  const { ch, chSeg, seg, lerp, logZoom, showEl, clamp01 } = h;
  const { handX, handY, brainX, brainY } = getRigMetrics(profileRig, vw, mobile);
  const brainZoom = mobile ? BRAIN_ZOOM_MOBILE : BRAIN_ZOOM_DESKTOP;

  let camZoom = 1.0;
  let focusX = handX;
  let focusY = handY;
  let centerStrength = 0;
  let portalTx = 0;
  let portalTy = 0;
  let portalRoomOp = 1;

  if (portal?.active && (p < ch(5.92) || p >= ch(10.68))) {
    // Exact mirror of Ch 2's pcMaya inside senderBlockRig: room stays bolted to townhouse window center (tx, ty) at exact lockstep scale!
    camZoom = portal.roomScale;
    focusX = 0;
    focusY = 0;
    centerStrength = 0;
    portalTx = portal.tx;
    portalTy = portal.ty;
    portalRoomOp = portal.roomOp;
  } else if (p < ch(10.00)) {
    // Unbroken dive straight from window clearance (5.92) into her palm (6.36), then stay solidly inside the phone through Ch 6 (decrypt), Ch 7 (Shallow+Audio), Ch 8 (Deep+Hold), and Ch 9 (React+Group)!
    const t = seg(p, ch(5.92), ch(6.36));
    camZoom = logZoom(1.0, PHONE_ZOOM, t);
    centerStrength = t;
  } else if (p < ch(10.52)) {
    // Consolidated final zoom-out Stage 1: pull smoothly off phone right to smiling friend + glowing brain (10.00..10.22), then hold through neural glow (10.22..10.52)!
    const t = chSeg(p, 10, 0.00, 0.22);
    camZoom = logZoom(PHONE_ZOOM, brainZoom, t);
    focusX = lerp(handX, brainX, t);
    focusY = lerp(handY, brainY, t);
    centerStrength = 1.0;
  } else {
    // Consolidated final zoom-out Stage 2: continue widening monotonically from brainZoom -> 1.0x room (10.52..10.68) right into townhouse window lockstep!
    const t = chSeg(p, 10, 0.52, 0.68);
    camZoom = logZoom(brainZoom, 1.0, t);
    focusX = brainX;
    focusY = brainY;
    centerStrength = 1 - t;
  }

  // Smoothly counter-rotate camera by -22deg as we dive into her palm so her tilted #smartphone levels upright to 0deg!
  const levelT = seg(camZoom, 1.7, 4.8);
  const camRot = -SMARTPHONE_TILT_DEG * levelT;
  const rad = camRot * DEG;
  const cosR = Math.cos(rad), sinR = Math.sin(rad);

  // Focal-locked transform: (focusX, focusY) stays anchored cleanly through zoom, rotation, AND portal globe translation.
  const anchorShiftX = focusX * (1 - centerStrength) + portalTx;
  const anchorShiftY = focusY * (1 - centerStrength) + portalTy;
  const camTf = `translate3d(calc(-50% + ${anchorShiftX.toFixed(1)}px), calc(-50% + ${anchorShiftY.toFixed(1)}px), 0) rotate(${camRot.toFixed(2)}deg) scale(${camZoom.toFixed(3)}) translate3d(${(-focusX).toFixed(1)}px, ${(-focusY).toFixed(1)}px, 0)`;

  // Optical rack-focus: smoothly clear the room canvas as we enter the phone screen (zero CSS scale/blur on 93KB room SVG!).
  const inPhoneFocus = seg(camZoom, 3.2, 5.4);
  const bgOp = (1 - inPhoneFocus) * portalRoomOp;
  const drewRoomCanvas = h.zoomCanvases?.drawRoom?.({
    vis: bgOp > 0.004, op: bgOp, vw, vh, mobile, anchorShiftX, anchorShiftY, camRot, camZoom, focusX, focusY,
  });
  if (drewRoomCanvas) {
    if (roomBackdrop) roomBackdrop.style.filter = 'none';
    showEl(roomBackdrop, false, 0, 'none');
  } else {
    const blurPx = inPhoneFocus > 0.01 && bgOp > 0.004 ? (inPhoneFocus * 10).toFixed(1) : '';
    const bgFilter = blurPx ? `blur(${blurPx}px)` : 'none';
    if (roomBackdrop) roomBackdrop.style.filter = bgFilter;
    showEl(roomBackdrop, bgOp > 0.004, bgOp, camTf);
  }
  if (profileRig) profileRig.style.filter = 'none';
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
  const baseY = mobile ? lerp(0, shortMob ? -96 : -152, pipOpen) : 0;
  const pipScale = mobile ? lerp(1.0, shortMob ? 0.74 : 0.78, pipOpen) : lerp(1.0, 0.92, pipOpen);
  const topDelta = (mobile ? -0.01 : -0.005) * vh;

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

  // Strictly sequential consolidated Ch 10 brain pullback: pull back to her head FIRST (10.00..10.22), THEN illuminate brain/rings (10.22..10.38), fire 5 synapses (10.25..10.46), and fade cleanly as room widens (10.50..10.62)!
  const ringT = chSeg(p, 10, 0.20, 0.36) * (1 - chSeg(p, 10, 0.50, 0.62));
  if (d?.xray1) { d.xray1.style.opacity = (ringT * 0.92).toFixed(3); d.xray1.style.transform = `scale(${lerp(0.84, 1.06, ringT).toFixed(3)})`; }
  if (d?.xray2) { d.xray2.style.opacity = (ringT * 0.68).toFixed(3); d.xray2.style.transform = `scale(${lerp(0.78, 1.04, ringT).toFixed(3)})`; }
  if (d?.brainRig) d.brainRig.style.opacity = ringT.toFixed(3);
  (d?.synapses || []).forEach((s, i) => {
    const st = chSeg(p, 10, 0.24 + i * 0.035, 0.31 + i * 0.035) * (1 - chSeg(p, 10, 0.50, 0.62));
    if (s.core) { s.core.style.strokeDashoffset = (100 * (1 - st)).toFixed(1); s.core.style.opacity = (Math.min(1, st * 4) * 0.98).toFixed(3); }
    if (s.aura) s.aura.style.opacity = lerp(0.12, 0.82, st).toFixed(3);
  });
  return [handX, handY];
}

// Keep the Ch 10-11 group zoom-out clean and uncluttered (just like Ch 2's pullback): no floating DOM chips;
// native globe courier envelopes bloom and fan straight out of the reader's city on the globe at ch(11.50).
export function groupCarriersMatch(carrierEls) {
  if (!carrierEls || !carrierEls.length) return;
  carrierEls.forEach((el) => {
    if (!el) return;
    el.style.visibility = 'hidden';
    el.style.opacity = '0';
    el.style.pointerEvents = 'none';
  });
}

// Seam Ch 12.84 (Madrid pinpoint) -> Ch 13 (flat-lay over map) -> Ch 14 (pixel-exact ZOOM OUT from table photo to sunlit Madrid café).
export function flatlayToCafeMatch(lyPhoto, photoWrap, lyFinale, cafeStage, slotCafe, finaleCta, d, p, vw, vh, mobile, landAnchor, h, inCafeLoop = false) {
  const { ch, chSeg, seg, lerp, logZoom, showEl, setClip } = h;
  const stageEl = cafeStage || slotCafe;

  // Compute exact pixel-lock zoom-out parameters so cafeStage starts aligned 1:1 with the Ch 13 foreground table photo!
  let startCafeScale = 2.25;
  let startCafeTx = 0;
  let startCafeTy = 0;
  let targetPhotoW = mobile ? vw * 0.96 : Math.min(vw * 0.96, vh * 0.94 * (4 / 3));
  let targetCenterX = vw * 0.5;
  let targetCenterY = vh * 0.5;

  if (mobile) {
    const covScale = Math.max(vw / MOB_TABLE_CROP.imgW, vh / MOB_TABLE_CROP.imgH);
    const dispW = MOB_TABLE_CROP.imgW * covScale;
    const dispH = MOB_TABLE_CROP.imgH * covScale;
    const cropW = dispW * MOB_TABLE_CROP.rw;
    targetPhotoW = vw * 0.98;
    startCafeScale = clamp(targetPhotoW / Math.max(1, cropW), 1.6, 3.2);
    const localDx = (MOB_TABLE_CROP.cx - 0.5) * dispW;
    const localDy = (MOB_TABLE_CROP.cy - 0.5) * dispH;
    startCafeTx = -localDx * startCafeScale;
    startCafeTy = targetCenterY - vh * 0.5 - localDy * startCafeScale;
  } else {
    const covScale = Math.max(vw / DESK_TABLE_CROP.imgW, vh / DESK_TABLE_CROP.imgH);
    const dispW = DESK_TABLE_CROP.imgW * covScale;
    const dispH = DESK_TABLE_CROP.imgH * covScale;
    const cropW = dispW * DESK_TABLE_CROP.rw;
    // Expand table photo full-bleed across the viewport before zooming out into the full sunlit café!
    targetPhotoW = Math.max(vw, vh * (4 / 3));
    startCafeScale = clamp(targetPhotoW / Math.max(1, cropW), 1.6, 3.0);
    const localDx = (DESK_TABLE_CROP.cx - 0.5) * dispW;
    const localDy = (DESK_TABLE_CROP.cy - 0.5) * dispH;
    startCafeTx = -localDx * startCafeScale;
    startCafeTy = -localDy * startCafeScale;
  }

  if (p <= ch(12.86) || p >= ch(14.24)) {
    setClip(lyPhoto, 'none');
    showEl(lyPhoto, false, 0);
    if (lyPhoto) lyPhoto.style.pointerEvents = 'none';
  } else {
    // Strictly sequential:
    // 1) Flat-lay arrives (12.88..13.24) -> 2) Scan + labels (13.26..13.62) ->
    // 3) Photo transitions 100% into vector INSIDE the frame BEFORE the frame disappears (13.76..13.94) ->
    // 4) Frame/menu fade away & vector table expands full-bleed (13.96..14.14)!
    const inT = seg(p, ch(12.88), ch(13.24));
    const vecInFrame = seg(p, ch(13.76), ch(13.94));
    const expandT = seg(p, ch(13.96), ch(14.14));
    const handoffFade = 1 - seg(p, ch(14.14), ch(14.20));
    const op = seg(inT, 0.0, 0.22) * handoffFade;
    setClip(lyPhoto, 'none');
    showEl(lyPhoto, op > 0.004, op);
    if (lyPhoto) lyPhoto.style.pointerEvents = op > 0.5 && p < ch(13.76) ? 'auto' : 'none';
    const ax = landAnchor ? landAnchor[0] - vw * 0.5 : 0;
    const ay = landAnchor ? landAnchor[1] - vh * (mobile ? 0.52 : 0.53) : 0;
    const mainW = d?.mainPhotoFrame?.offsetWidth || (mobile ? vw * 0.93 : 640);
    const expandScale = clamp(targetPhotoW / Math.max(1, mainW), 1.0, 2.8);
    const sc = logZoom(0.06, 1.0, inT) * logZoom(1.0, expandScale, expandT);
    let pOffX = 0, pOffY = 0;
    if (expandT > 0.001 && d?.mainPhotoFrame && photoWrap && d.mainPhotoFrame.offsetParent === photoWrap) {
      const localDx = d.mainPhotoFrame.offsetLeft + d.mainPhotoFrame.offsetWidth * 0.5 - photoWrap.offsetWidth * 0.5;
      const localDy = d.mainPhotoFrame.offsetTop + d.mainPhotoFrame.offsetHeight * 0.5 - photoWrap.offsetHeight * 0.5;
      const wrapCx = photoWrap.offsetLeft + photoWrap.offsetWidth * 0.5;
      const wrapCy = photoWrap.offsetTop + photoWrap.offsetHeight * 0.5;
      pOffX = (targetCenterX - wrapCx - localDx * sc) * expandT;
      pOffY = (targetCenterY - wrapCy - localDy * sc) * expandT;
    }
    if (photoWrap) photoWrap.style.transform = `translate3d(${(lerp(ax, 0, inT) + pOffX).toFixed(1)}px, ${(lerp(ay, 0, inT) + pOffY).toFixed(1)}px, 0) scale(${sc.toFixed(3)})`;
    if (d?.mainPhotoVec) d.mainPhotoVec.style.opacity = vecInFrame.toFixed(3);
    const sideOp = 1 - seg(p, ch(13.96), ch(14.10));
    const tagFade = 1 - seg(p, ch(13.74), ch(13.84));
    if (d?.flatlayMenu) d.flatlayMenu.style.opacity = sideOp.toFixed(3);
    if (d?.flatlayNote) d.flatlayNote.style.opacity = sideOp.toFixed(3);
    if (d?.flatlayFrame) d.flatlayFrame.style.opacity = sideOp.toFixed(3);
    LOUPE_TARGETS.forEach((t, i) => {
      const lit = chSeg(p, 13, t.uStart, t.uStart + 0.06) * tagFade;
      if (d?.objBoxes?.[i]) d.objBoxes[i].style.opacity = lit.toFixed(3);
      if (d?.objTags?.[i]) {
        d.objTags[i].style.opacity = lit.toFixed(3);
        d.objTags[i].style.transform = `translate(-50%, -50%) scale(${lerp(0.88, 1.0, lit).toFixed(3)})`;
      }
    });
    if (!mobile && d?.scanLine) {
      const scanT = chSeg(p, 13, 0.25, 0.58);
      d.scanLine.style.transform = `translate3d(0, ${lerp(-158, 294, scanT).toFixed(1)}px, 0)`;
      d.scanLine.style.opacity = (Math.sin(scanT * Math.PI) * 0.92).toFixed(3);
    }
    if (!mobile && d?.loupe) {
      const lt = chSeg(p, 13, 0.26, 0.56) * 3;
      const idx = Math.min(2, Math.floor(lt)), a = LOUPE_TARGETS[idx], b = LOUPE_TARGETS[idx + 1], frac = lt - idx;
      d.loupe.setAttribute('transform', `translate(${lerp(a.x, b.x, frac).toFixed(1)} ${lerp(a.y, b.y, frac).toFixed(1)})`);
      d.loupe.style.opacity = (chSeg(p, 13, 0.24, 0.28) * (1 - chSeg(p, 13, 0.58, 0.65))).toFixed(3);
    }
  }

  const cafeBaseReady = p >= 0.992;
  if (p <= ch(14.12)) {
    setClip(lyFinale, 'none');
    lyFinale?.classList.remove('is-active');
    slotCafe?.classList.remove('is-active');
    showEl(lyFinale, false, 0);
    showEl(stageEl, false, 0);
    return { cafeBaseReady: false };
  }
  const finOp = chSeg(p, 14, 0.12, 0.17);
  // Table is ALREADY 100% vector before frame disappears; now zoom smoothly out to the full-bleed vector café!
  const zoomOutT = chSeg(p, 14, 0.18, 0.52);
  setClip(lyFinale, 'none');
  showEl(lyFinale, finOp > 0.004, finOp);
  if (stageEl) {
    const sc = inCafeLoop || cafeBaseReady ? 1.0 : logZoom(startCafeScale, 1.0, zoomOutT);
    const tx = inCafeLoop || cafeBaseReady ? 0 : lerp(startCafeTx, 0, zoomOutT);
    const ty = inCafeLoop || cafeBaseReady ? 0 : lerp(startCafeTy, 0, zoomOutT);
    stageEl.style.transformOrigin = '50% 50%';
    const tf = `translate3d(${tx.toFixed(1)}px, ${ty.toFixed(1)}px, 0) scale(${sc.toFixed(4)})`;
    showEl(stageEl, true, 1, tf);
  }
  if (slotCafe && stageEl !== slotCafe) {
    showEl(slotCafe, true, 1, 'none');
  }
  // Vector transition already completed inside the Ch 13 frame, so keep cafeVectorWrap solid at 1.0 throughout zoom-out!
  if (d?.cafeVectorWrap) {
    d.cafeVectorWrap.style.opacity = '1';
  }
  const finOn = finOp > 0.25;
  lyFinale?.classList.toggle('is-active', finOn);
  slotCafe?.classList.toggle('is-active', finOn);
  (d?.cafeBubs || []).forEach((bub, i) => {
    if (!bub) return;
    const bt = chSeg(p, 14, 0.48 + i * 0.02, 0.57 + i * 0.02);
    bub.style.opacity = bt.toFixed(3);
    if (!inCafeLoop) bub.style.transform = `translate3d(0, ${lerp(12, 0, bt).toFixed(1)}px, 0) scale(${lerp(0.84, 1.0, bt).toFixed(3)})`;
  });
  if (finaleCta) {
    const ct = chSeg(p, 14, 0.44, 0.60);
    finaleCta.style.opacity = ct.toFixed(3);
    finaleCta.style.transform = `translate3d(0, ${lerp(18, 0, ct).toFixed(1)}px, 0)`;
  }
  return { cafeBaseReady };
}
