/* Closing-half 1:1 linear scroll-lock seam math — pure f(p) continuity, zero clip shapes. */

const LOUPE_TARGETS = [
  { x: 252.8, y: 190.8, uStart: 0.20 },
  { x: 246.4, y: 378.0, uStart: 0.23 },
  { x: 406.4, y: 320.4, uStart: 0.26 },
  { x: 540.8, y: 454.8, uStart: 0.29 },
];

function getRestingHandOffset(profileRig, readerPhone, vh, mobile) {
  const rr = profileRig?.getBoundingClientRect?.(), sr = readerPhone?.getBoundingClientRect?.();
  if (rr && rr.width > 12 && rr.height > 12 && sr && sr.width > 4) {
    const nx = (sr.left + sr.width * 0.5 - rr.left) / rr.width, ny = (sr.top + sr.height * 0.5 - rr.top) / rr.height;
    return [(nx - 0.5) * (profileRig.offsetWidth || rr.width), (ny - 0.5) * (profileRig.offsetHeight || rr.height) - vh * 0.01];
  }
  return [mobile ? 18 : 26, mobile ? 26 : 36];
}

// Seam Ch 7 -> Ch 8 -> Ch 9: bidirectional camera pullback/zoom-in locked rigidly to #smartphone in the reader's hand.
export function phoneToBrainMatch(phoneDeck, roomBackdrop, profileRig, d, p, vw, vh, pipOpen, dollyOut, phoneIn, mobile, h) {
  const { chSeg, seg, lerp, logZoom, showEl, clamp01 } = h;
  const [handX, handY] = getRestingHandOffset(profileRig, d.readerPhone, vh, mobile);
  const panT = chSeg(p, 6, 0.06, 0.32), camZoom = logZoom(2.6, 1.0, dollyOut);
  const rigShiftX = handX * (1 - camZoom), rigShiftY = (handY + vh * 0.01) * (1 - camZoom);
  const roomX = (mobile ? lerp(vw * 0.04, -vw * 0.04, panT) : lerp(vw * 0.085, -vw * 0.045, panT)) * (1 - dollyOut * 0.8);
  const roomScale = logZoom(1.22, 1.04, panT) * camZoom;
  showEl(roomBackdrop, panT > 0.005, seg(panT, 0.0, 0.65), `translate3d(calc(-50% + ${(rigShiftX + roomX * camZoom).toFixed(1)}px), calc(-50% + ${rigShiftY.toFixed(1)}px), 0) scale(${roomScale.toFixed(3)})`);

  const pDelta = lerp(1, -1, panT), { walls, win, props, rug } = d.roomPlanes || {};
  if (win) win.style.transform = `translate3d(${(pDelta * 12).toFixed(1)}px, 0, 0)`;
  if (walls) walls.style.transform = `translate3d(${(pDelta * 22).toFixed(1)}px, 0, 0)`;
  if (props) props.style.transform = `translate3d(${(pDelta * 36).toFixed(1)}px, 0, 0)`;
  if (rug) rug.style.transform = `translate3d(${(pDelta * 46).toFixed(1)}px, 0, 0)`;

  const rigOp = seg(dollyOut, 0.02, 0.34);
  showEl(profileRig, dollyOut > 0.015 && rigOp > 0.004, rigOp, `translate3d(calc(-50% + ${rigShiftX.toFixed(1)}px), calc(-50% + ${rigShiftY.toFixed(1)}px), 0) scale(${camZoom.toFixed(3)})`);

  const shortMob = mobile && vh < 720;
  const baseX = mobile ? 0 : lerp(0, -184, pipOpen), baseY = mobile ? lerp(0, shortMob ? -112 : -154, pipOpen) : 0;
  const pipScale = mobile ? lerp(1.0, shortMob ? 0.74 : 0.78, pipOpen) : lerp(1.0, 0.88, pipOpen);
  const dX = lerp(baseX, handX, dollyOut), dY = lerp(baseY, handY, dollyOut) + lerp(28, 0, phoneIn);
  const dS = lerp(0.76, 1.0, phoneIn) * pipScale * logZoom(1.0, 0.145, dollyOut), deckOp = phoneIn * (1 - seg(dollyOut, 0.50, 0.72));
  showEl(phoneDeck, phoneIn > 0.02 && dollyOut < 0.74 && deckOp > 0.004, deckOp, `translate3d(calc(-50% + ${dX.toFixed(1)}px), calc(-50% + ${dY.toFixed(1)}px), 0) scale(${dS.toFixed(3)})`);

  if (d.voiceBridge) {
    d.voiceBridge.style.opacity = clamp01(pipOpen * 1.35).toFixed(3);
    d.bridgePaths.forEach((bp, i) => { bp.style.strokeDashoffset = (100 * (1 - seg(pipOpen, 0.08 + i * 0.08, 0.92))).toFixed(1); });
  }
  const ringT = chSeg(p, 8, 0.22, 0.50);
  if (d.xray1) { d.xray1.style.opacity = (ringT * 0.86).toFixed(3); d.xray1.style.transform = `scale(${lerp(0.84, 1.0, ringT).toFixed(3)})`; }
  if (d.xray2) { d.xray2.style.opacity = (ringT * 0.62).toFixed(3); d.xray2.style.transform = `scale(${lerp(0.78, 1.0, ringT).toFixed(3)})`; }
  if (d.brainRig) d.brainRig.style.opacity = lerp(0.68, 1.0, ringT).toFixed(3);
  d.synapses.forEach((s, i) => {
    const st = chSeg(p, 8, 0.22 + i * 0.04, 0.34 + i * 0.04);
    if (s.core) { s.core.style.strokeDashoffset = (100 * (1 - st)).toFixed(1); s.core.style.opacity = (st > 0.01 ? 0.98 : 0).toFixed(3); }
    if (s.aura) s.aura.style.opacity = lerp(0.08, 0.72, st).toFixed(3);
  });
  return [handX, handY];
}

// Seam Ch 10 -> Ch 11 -> Ch 12: centered Dinner Crew pullback into golden lock hub, radial 4-device blossom, NYC globe anchor.
export function groupRadialMatch(lyRoom, lyGroupIso, groupIsoSlot, d, arcLens, getArcPoint, p, vw, vh, mobile, globeHubAnchor, h) {
  const { ch, chSeg, seg, lerp, logZoom, showEl, setClip } = h;
  const fallbackHub = [0.5, mobile ? 0.28 : 0.49], pullBack = chSeg(p, 11, 0.00, 0.36);
  const roomScale = logZoom(1.0, 0.24, pullBack), roomOp = p <= ch(10.96) ? 1 : 1 - seg(pullBack, 0.0, 0.72);
  if (p > ch(10.96) && p < ch(11.38)) { setClip(lyRoom, 'none'); showEl(lyRoom, roomOp > 0.004, roomOp, `translate3d(0, 0px, 0) scale(${roomScale.toFixed(3)})`); }
  else if (p >= ch(11.38)) { setClip(lyRoom, 'none'); showEl(lyRoom, false, 0, 'translate3d(0, 0px, 0) scale(1)'); }
  if (p <= ch(10.96) || p >= ch(12.44)) {
    showEl(lyGroupIso, false, 0, 'translate3d(0, 0px, 0) scale(1)'); showEl(groupIsoSlot, false, 0);
    return { roomOp, roomScale, hubAnchor: fallbackHub };
  }
  const radialIn = chSeg(p, 11, 0.00, 0.42), pullOut = chSeg(p, 12, 0.00, 0.40);
  const tx = globeHubAnchor ? lerp(0, globeHubAnchor[0] - vw * 0.5, pullOut) : 0;
  const ty = globeHubAnchor ? lerp(0, globeHubAnchor[1] - vh * 0.5, pullOut) : 0;
  const op = seg(radialIn, 0.0, 0.42) * (pullOut > 0.34 ? 1 - seg(pullOut, 0.34, 0.82) : 1);
  const sc = logZoom(0.22, 1.0, radialIn) * logZoom(1.0, 0.14, pullOut);
  showEl(lyGroupIso, op > 0.004, op, `translate3d(${tx.toFixed(1)}px, ${ty.toFixed(1)}px, 0) scale(${sc.toFixed(3)})`);
  showEl(groupIsoSlot, true, 1, 'translate3d(0, 0px, 0) scale(1)');

  const gmRoot = mobile ? document.getElementById('group-iso-mobile') : null;
  if (gmRoot) {
    [...gmRoot.querySelectorAll('.gm-card[data-gm-idx]')]
      .sort((a, b) => (Number(a.dataset.gmIdx) || 0) - (Number(b.dataset.gmIdx) || 0))
      .forEach((card, i) => {
        const kt = chSeg(p, 11, 0.16 + i * 0.04, 0.38 + i * 0.04);
        card.style.opacity = '1';
        card.style.transform = `translate3d(0, 0px, 0) scale(${lerp(0.55, 1.0, kt).toFixed(3)})`;
        card.classList.toggle('is-lit', kt > 0.85);
      });
  }
  for (let i = 0; i < 4; i += 1) {
    const envT = chSeg(p, 11, 0.18 + i * 0.05, 0.44 + i * 0.05);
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
  const hubAnchor = hr && hr.width > 10 ? [(hr.left + hr.width * 0.5) / vw, (hr.top + hr.height * 0.5) / vh] : fallbackHub;
  return { roomOp, roomScale, hubAnchor };
}

// Seam Ch 13 -> Ch 14 -> Ch 15: Madrid zoom-out into flat-lay, photo-through-portal match-cut into shared café finale.
export function flatlayToCafeMatch(lyPhoto, photoWrap, lyFinale, slotCafe, finaleCta, d, p, vw, vh, mobile, landAnchor, h) {
  const { ch, chSeg, seg, lerp, logZoom, showEl, setClip, setTranslate } = h;
  if (p <= ch(13.94) || p >= ch(15.44)) {
    setClip(lyPhoto, 'none'); showEl(lyPhoto, false, 0);
    if (lyPhoto) lyPhoto.style.pointerEvents = 'none';
  } else {
    const inT = chSeg(p, 14, 0.00, 0.22), pushIntoCafe = chSeg(p, 15, 0.00, 0.40);
    const op = seg(inT, 0.0, 0.25) * (1 - seg(chSeg(p, 15, 0.34, 0.42), 0, 1));
    setClip(lyPhoto, 'none'); showEl(lyPhoto, op > 0.004, op);
    if (lyPhoto) lyPhoto.style.pointerEvents = op > 0.5 && p < ch(15.02) ? 'auto' : 'none';
    const ax = landAnchor ? landAnchor[0] - vw * 0.5 : 0, ay = landAnchor ? landAnchor[1] - vh * 0.46 : 0;
    const sc = logZoom(0.10, 1.0, inT) * logZoom(1.0, mobile ? 1.85 : 2.65, pushIntoCafe);
    let pOffX = 0, pOffY = 0;
    if (pushIntoCafe > 0.001 && d.mainPhotoFrame && photoWrap && d.mainPhotoFrame.offsetParent === photoWrap) {
      const localDx = d.mainPhotoFrame.offsetLeft + d.mainPhotoFrame.offsetWidth * 0.5 - photoWrap.offsetWidth * 0.5;
      const localDy = d.mainPhotoFrame.offsetTop + d.mainPhotoFrame.offsetHeight * 0.5 - photoWrap.offsetHeight * 0.5;
      pOffX = (vw * 0.5 - (photoWrap.offsetLeft + photoWrap.offsetWidth * 0.5) - localDx * sc) * pushIntoCafe;
      pOffY = (vh * 0.5 - (photoWrap.offsetTop + photoWrap.offsetHeight * 0.5) - localDy * sc) * pushIntoCafe;
    }
    if (photoWrap) photoWrap.style.transform = `translate3d(${(lerp(ax, 0, inT) + pOffX).toFixed(1)}px, ${(lerp(ay, 0, inT) + pOffY).toFixed(1)}px, 0) rotate(0deg) scale(${sc.toFixed(3)})`;
    const sideOp = 1 - chSeg(p, 15, 0.00, 0.14);
    if (d.flatlayMenu) d.flatlayMenu.style.opacity = sideOp.toFixed(3);
    if (d.flatlayNote) d.flatlayNote.style.opacity = sideOp.toFixed(3);
    if (d.flatlayFrame) d.flatlayFrame.style.opacity = sideOp.toFixed(3);
    LOUPE_TARGETS.forEach((t, i) => {
      const lit = chSeg(p, 14, t.uStart, t.uStart + 0.05) * sideOp;
      if (d.objBoxes[i]) d.objBoxes[i].style.opacity = lit.toFixed(3);
      if (d.objTags[i]) d.objTags[i].style.opacity = lit.toFixed(3);
    });
    if (!mobile && d.scanLine) {
      const scanT = chSeg(p, 14, 0.18, 0.38);
      d.scanLine.style.transform = `translate3d(0, ${lerp(-158, 294, scanT).toFixed(1)}px, 0)`;
      d.scanLine.style.opacity = (Math.sin(scanT * Math.PI) * 0.92).toFixed(3);
    }
    if (!mobile && d.loupe) {
      const lt = chSeg(p, 14, 0.18, 0.36) * 3;
      const idx = Math.min(2, Math.floor(lt)), a = LOUPE_TARGETS[idx], b = LOUPE_TARGETS[idx + 1], frac = lt - idx;
      d.loupe.setAttribute('transform', `translate(${lerp(a.x, b.x, frac).toFixed(1)} ${lerp(a.y, b.y, frac).toFixed(1)})`);
      d.loupe.style.opacity = (chSeg(p, 14, 0.15, 0.20) * (1 - chSeg(p, 14, 0.36, 0.44))).toFixed(3);
    }
  }

  const cafeBaseReady = p >= ch(15.90);
  if (p <= ch(14.96)) {
    setClip(lyFinale, 'none'); lyFinale?.classList.remove('is-active'); slotCafe?.classList.remove('is-active');
    showEl(lyFinale, false, 0); showEl(slotCafe, false, 0);
    return { cafeBaseReady: false };
  }
  const finIn = chSeg(p, 15, 0.06, 0.44);
  const finOp = seg(chSeg(p, 15, 0.22, 0.40), 0, 1);
  setClip(lyFinale, 'none');
  showEl(lyFinale, finOp > 0.004, finOp);
  showEl(slotCafe, true, 1, cafeBaseReady ? undefined : `scale(${logZoom(0.82, 1.0, finIn).toFixed(3)})`);
  const finOn = finOp > 0.25;
  lyFinale?.classList.toggle('is-active', finOn); slotCafe?.classList.toggle('is-active', finOn);
  d.cafeBulbs.forEach((el) => setTranslate(el, 0, lerp(-24, 0, finIn)));
  d.cafeChars.forEach((el) => setTranslate(el, 0, lerp(10, 0, finIn)));
  setTranslate(d.cafeTable, 0, lerp(16, 0, finIn));
  d.cafeBubs.forEach((bub, i) => {
    if (!bub) return;
    const bt = chSeg(p, 15, 0.38 + i * 0.03, 0.49 + i * 0.03);
    bub.style.opacity = bt.toFixed(3);
    bub.style.transform = `translate3d(0, ${lerp(14, 0, bt).toFixed(1)}px, 0) scale(${lerp(0.84, 1.0, bt).toFixed(3)})`;
  });
  if (finaleCta) {
    const ct = chSeg(p, 15, 0.48, 0.68);
    finaleCta.style.opacity = ct.toFixed(3);
    finaleCta.style.transform = `translate3d(-50%, ${lerp(20, 0, ct).toFixed(1)}px, 0)`;
  }
  return { cafeBaseReady };
}
