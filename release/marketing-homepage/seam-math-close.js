/* Closing-half 1:1 linear scroll-lock seam math — pure f(p) continuity, zero clip shapes. */

const BRAIN_ZOOM_DESKTOP = 2.05;
const BRAIN_ZOOM_MOBILE = 1.75;
const SVG_PHONE_CX = 418;
const SVG_PHONE_CY = 382;
const SVG_PHONE_W = 54;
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

// Exact, rotation-invariant resting offset & width of #smartphone (center (418, 382), w=54 in 900x720) inside profileRig.
function getRigMetrics(profileRig, vw, mobile) {
  const rigW = profileRig?.offsetWidth || (mobile ? Math.min(vw * 1.04, 430) : Math.min(610, vw * 0.88));
  const rigH = profileRig?.offsetHeight || rigW * 0.8;
  return {
    rigW,
    handX: (SVG_PHONE_CX / 900 - 0.5) * rigW,
    handY: (SVG_PHONE_CY / 720 - 0.5) * rigH,
    svgPhoneBaseW: (SVG_PHONE_W / 900) * rigW,
    brainX: -0.22 * rigW,
    brainY: -0.17 * rigH,
  };
}

// Consolidated monotonic flow: Ch 4-5 (window) -> Ch 6 (seamless 1:1 palm-to-phone dive + decrypt) -> Ch 7 (Shallow+Audio) -> Ch 8 (Deep+Hold) -> Ch 9 (React+Group) -> Ch 10 (ONE continuous zoom-out: Phone -> Brain glow -> Room -> Window) -> Ch 11 (Globe).
export function roomWithReaderToPhoneMatch(roomBackdrop, profileRig, phoneDeck, d, p, vw, vh, pipOpen, mobile, h, portal = null) {
  const { ch, chSeg, seg, lerp, logZoom, showEl, clamp01 } = h;
  const { handX, handY, svgPhoneBaseW, brainX, brainY } = getRigMetrics(profileRig, vw, mobile);
  const deckW = phoneDeck?.offsetWidth || (mobile ? Math.min(352, vw * 0.91) : Math.min(414, vw * 0.88));
  const phoneZoom = clamp(deckW / Math.max(1, svgPhoneBaseW), 6.5, 16.5);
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
    camZoom = logZoom(1.0, phoneZoom, t);
    centerStrength = t;
  } else if (p < ch(10.52)) {
    // Consolidated final zoom-out Stage 1: pull smoothly off phone right to smiling friend + glowing brain (10.00..10.22), then hold through neural glow (10.22..10.52)!
    const t = chSeg(p, 10, 0.00, 0.22);
    camZoom = logZoom(phoneZoom, brainZoom, t);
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

  // Normalized zoom progress (0 at full room -> 1 at 1:1 full #phone-deck) for seamless hand-to-phone mapping!
  const zNorm = clamp((camZoom - 1.0) / Math.max(0.1, phoneZoom - 1.0), 0, 1);

  // Smoothly counter-rotate camera by -22deg as we dive into her palm so her tilted #smartphone levels upright to 0deg!
  const levelT = seg(zNorm, 0.08, 0.68);
  const camRot = -SMARTPHONE_TILT_DEG * levelT;
  const rad = camRot * DEG;
  const cosR = Math.cos(rad), sinR = Math.sin(rad);

  // Focal-locked transform: (focusX, focusY) stays anchored cleanly through zoom, rotation, AND portal globe translation.
  const anchorShiftX = focusX * (1 - centerStrength) + portalTx;
  const anchorShiftY = focusY * (1 - centerStrength) + portalTy;
  const camTf = `translate3d(calc(-50% + ${anchorShiftX.toFixed(1)}px), calc(-50% + ${anchorShiftY.toFixed(1)}px), 0) rotate(${camRot.toFixed(2)}deg) scale(${camZoom.toFixed(3)}) translate3d(${(-focusX).toFixed(1)}px, ${(-focusY).toFixed(1)}px, 0)`;

  // Optical rack-focus: keep room & hand solid while #phone-deck locks 1:1 onto #smartphone, then smoothly clear the room!
  const inPhoneFocus = seg(zNorm, 0.42, 0.80);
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

  // Fade the SVG #smartphone bezel smoothly out once the pixel-matched #phone-deck seamlessly covers it.
  if (d?.readerPhone) {
    const svgPhoneOp = 1 - seg(zNorm, 0.34, 0.56);
    d.readerPhone.style.opacity = svgPhoneOp.toFixed(3);
  }

  const zoomFrac = zNorm;
  const { walls, win, props, rug } = d?.roomPlanes || {};
  if (win) win.style.transform = `translate3d(${(-8 * zoomFrac).toFixed(1)}px, 0, 0)`;
  if (walls) walls.style.transform = `translate3d(${(-14 * zoomFrac).toFixed(1)}px, 0, 0)`;
  if (props) props.style.transform = `translate3d(${(-22 * zoomFrac).toFixed(1)}px, 0, 0)`;
  if (rug) rug.style.transform = 'translate3d(0px, 0, 0)';

  // Desktop: slide portrait phone left proportionally to viewport so it never collides with bottom-left language picker on 1280px laptops.
  const deskShift = Math.min(220, vw * 0.155);
  const baseX = mobile ? 0 : lerp(0, -deskShift, pipOpen);
  const baseY = 0;
  const pipScale = mobile ? 1.0 : lerp(1.0, 0.96, pipOpen);
  const restOffsetY = mobile ? 0.022 * vh : Math.min(0.042 * vh, 30);

  // Sub-pixel exact screen position, size & angle of #smartphone in her palm through zoom + camera leveling!
  const relX = (handX - focusX) * camZoom;
  const relY = (handY - focusY) * camZoom;
  const phoneScreenX = anchorShiftX + (relX * cosR - relY * sinR);
  const phoneScreenY = anchorShiftY + (relX * sinR + relY * cosR);
  const settleT = seg(zNorm, 0.72, 1.0);
  const dX = phoneScreenX + baseX;
  const dY = phoneScreenY + restOffsetY * settleT + baseY;
  const dRot = SMARTPHONE_TILT_DEG + camRot; // Matches #smartphone's exact on-screen tilt (22 -> 0deg)!
  const phoneVis = zNorm >= 0.20;
  const phoneOp = phoneVis ? seg(zNorm, 0.20, 0.44) : 0;
  const phoneScale = clamp(camZoom / phoneZoom, 0.14, 1.0) * pipScale;
  showEl(phoneDeck, phoneVis && phoneOp > 0.004, phoneOp, `translate3d(calc(-50% + ${dX.toFixed(1)}px), calc(-50% + ${dY.toFixed(1)}px), 0) rotate(${dRot.toFixed(2)}deg) scale(${phoneScale.toFixed(4)})`);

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

// Seam Ch 12.84 (Madrid pinpoint) -> Ch 13 (flat-lay over map) -> Ch 14 (zero-bump, constant-velocity ZOOM OUT from vector table to sunlit Madrid café).
export function flatlayToCafeMatch(lyPhoto, photoWrap, lyFinale, cafeStage, slotCafe, finaleCta, d, p, vw, vh, mobile, landAnchor, h, inCafeLoop = false) {
  const { ch, chSeg, seg, lerp, logZoom, showEl, setClip } = h;
  const stageEl = cafeStage || slotCafe;

  const cropCfg = mobile ? MOB_TABLE_CROP : DESK_TABLE_CROP;
  const covScale = Math.max(vw / cropCfg.imgW, vh / cropCfg.imgH);
  const dispW = cropCfg.imgW * covScale;
  const dispH = cropCfg.imgH * covScale;
  const cropW = dispW * cropCfg.rw;
  const localCafeDx = (cropCfg.cx - 0.5) * dispW;
  const localCafeDy = (cropCfg.cy - 0.5) * dispH;
  const finalTableX = vw * 0.5 + localCafeDx;
  const finalTableY = vh * 0.5 + localCafeDy;

  const hasFrame = Boolean(d?.mainPhotoFrame && photoWrap && d.mainPhotoFrame.offsetParent === photoWrap);
  const wrapCx = photoWrap ? (photoWrap.offsetLeft + photoWrap.offsetWidth * 0.5) : vw * 0.5;
  const wrapCy = photoWrap ? (photoWrap.offsetTop + photoWrap.offsetHeight * 0.5) : vh * 0.5;
  const localFrameDx = hasFrame ? (d.mainPhotoFrame.offsetLeft + d.mainPhotoFrame.offsetWidth * 0.5 - photoWrap.offsetWidth * 0.5) : 0;
  const localFrameDy = hasFrame ? (d.mainPhotoFrame.offsetTop + d.mainPhotoFrame.offsetHeight * 0.5 - photoWrap.offsetHeight * 0.5) : 0;
  const startX = wrapCx + localFrameDx;
  const startY = wrapCy + localFrameDy;
  const mainInnerW = d?.mainPhotoFrame?.clientWidth || d?.mainPhotoFrame?.offsetWidth || (mobile ? vw * 0.91 : 640);

  const minEdgeScale = (tx, ty) => {
    const needTop = ty / Math.max(1, vh * 0.5 + localCafeDy);
    const needBot = (vh - ty) / Math.max(1, vh * 0.5 - localCafeDy);
    const needLeft = tx / Math.max(1, vw * 0.5 + localCafeDx);
    const needRight = (vw - tx) / Math.max(1, vw * 0.5 - localCafeDx);
    return Math.max(1.0, needTop, needBot, needLeft, needRight);
  };

  // Velocity-matched, strictly monotonic, C¹-continuous handoff & crane-soft landing into the sunlit Madrid café.
  const smooth = (t) => t * t * (3 - 2 * t);
  const softLand = (t) => (t <= 0.6 ? 1.25 * t : 1 - 1.5625 * (1 - t) * (1 - t));
  const handoffP = mobile ? 14.08 : 14.12;
  const zoomEndP = 14.78;
  const d1 = handoffP - 13.96;
  const d2 = zoomEndP - handoffP;
  const handoffFrac = mobile ? 0 : (d1 * 1.25) / (d1 * 1.25 + d2);
  const targetCenterX = lerp(startX, finalTableX, handoffFrac);
  const targetCenterY = lerp(startY, finalTableY, handoffFrac);
  const rawMatchScale = mainInnerW / Math.max(1, cropW);
  const startCafeScale = mobile
    ? clamp(Math.max(rawMatchScale, minEdgeScale(targetCenterX, targetCenterY) * 1.02), 1.0, 3.2)
    : clamp(Math.max(rawMatchScale, minEdgeScale(targetCenterX, targetCenterY) * 1.08), 1.05, 2.8);
  const targetPhotoW = cropW * startCafeScale;
  const expandScale = clamp(targetPhotoW / Math.max(1, mainInnerW), 1.0, 2.8);

  const expandT = seg(p, ch(13.96), ch(handoffP));
  const zoomOutT = softLand(seg(p, ch(handoffP), ch(zoomEndP)));
  const inZoomOut = p > ch(handoffP);
  const curTableX = inZoomOut ? lerp(targetCenterX, finalTableX, zoomOutT) : lerp(startX, targetCenterX, expandT);
  const curTableY = inZoomOut ? lerp(targetCenterY, finalTableY, zoomOutT) : lerp(startY, targetCenterY, expandT);
  const curCafeScale = inZoomOut ? logZoom(startCafeScale, 1.0, zoomOutT) : (mainInnerW * logZoom(1.0, expandScale, expandT)) / Math.max(1, cropW);
  const curPhotoScale = inZoomOut ? (cropW * curCafeScale) / Math.max(1, mainInnerW) : logZoom(1.0, expandScale, expandT);

  if (p <= ch(12.86) || p >= ch(handoffP + 0.32)) {
    setClip(lyPhoto, 'none');
    showEl(lyPhoto, false, 0);
    if (lyPhoto) lyPhoto.style.pointerEvents = 'none';
  } else {
    // Strictly sequential:
    // 1) Flat-lay arrives (12.88..13.24) -> 2) Scan + labels (13.26..13.62) ->
    // 3) Photo transitions 100% into vector INSIDE the frame BEFORE the frame disappears (13.72..13.94) ->
    // 4) Menu/frame dissolve smoothly (13.96..14.16) & silk-smooth 0.24-ch crossfade into continuous café pullback!
    const inT = seg(p, ch(12.88), ch(13.24));
    const vecInFrame = smooth(seg(p, ch(13.72), ch(13.94)));
    const handoffFade = 1 - smooth(seg(p, ch(handoffP + 0.14), ch(handoffP + 0.30)));
    const op = seg(inT, 0.0, 0.22) * handoffFade;
    setClip(lyPhoto, 'none');
    showEl(lyPhoto, op > 0.004, op);
    if (lyPhoto) lyPhoto.style.pointerEvents = op > 0.5 && p < ch(13.72) ? 'auto' : 'none';
    const ax = landAnchor ? landAnchor[0] - vw * 0.5 : 0;
    const ay = landAnchor ? landAnchor[1] - vh * (mobile ? 0.52 : 0.53) : 0;
    const sc = logZoom(0.06, 1.0, inT) * curPhotoScale;
    let pOffX = 0, pOffY = 0;
    if ((expandT > 0.001 || inZoomOut) && hasFrame) {
      pOffX = curTableX - wrapCx - localFrameDx * sc;
      pOffY = curTableY - wrapCy - localFrameDy * sc;
    }
    if (photoWrap) photoWrap.style.transform = `translate3d(${(lerp(ax, 0, inT) + pOffX).toFixed(1)}px, ${(lerp(ay, 0, inT) + pOffY).toFixed(1)}px, 0) scale(${sc.toFixed(3)})`;
    if (d?.mainPhotoVec) d.mainPhotoVec.style.opacity = vecInFrame.toFixed(3);
    const sideOp = 1 - smooth(seg(p, ch(13.96), ch(14.16)));
    const tagFade = 1 - smooth(seg(p, ch(13.72), ch(13.84)));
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
  if (p <= ch(handoffP)) {
    setClip(lyFinale, 'none');
    lyFinale?.classList.remove('is-active');
    slotCafe?.classList.remove('is-active');
    showEl(lyFinale, false, 0);
    showEl(stageEl, false, 0);
    return { cafeBaseReady: false };
  }
  const finOp = smooth(seg(p, ch(handoffP), ch(handoffP + 0.24)));
  setClip(lyFinale, 'none');
  showEl(lyFinale, finOp > 0.004, finOp);
  if (stageEl) {
    const sc = inCafeLoop || cafeBaseReady ? 1.0 : curCafeScale;
    const tx = inCafeLoop || cafeBaseReady ? 0 : (curTableX - vw * 0.5 - localCafeDx * sc);
    const ty = inCafeLoop || cafeBaseReady ? 0 : (curTableY - vh * 0.5 - localCafeDy * sc);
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
    const bt = smooth(chSeg(p, 14, 0.62 + i * 0.032, 0.74 + i * 0.032));
    bub.style.opacity = bt.toFixed(3);
    if (!inCafeLoop) bub.style.transform = `translate3d(0, ${lerp(12, 0, bt).toFixed(1)}px, 0) scale(${lerp(0.84, 1.0, bt).toFixed(3)})`;
  });
  if (finaleCta) {
    const ct = smooth(chSeg(p, 14, 0.56, 0.84));
    finaleCta.style.opacity = ct.toFixed(3);
    finaleCta.style.transform = `translate3d(0, ${lerp(18, 0, ct).toFixed(1)}px, 0)`;
  }
  return { cafeBaseReady };
}
