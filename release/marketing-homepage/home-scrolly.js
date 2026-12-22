/* Whole-page scroll-scrubbed animation engine (lerp-damped rAF + cached SVG LUT) */

const clamp01 = (v) => (v < 0 ? 0 : v > 1 ? 1 : v);
const seg = (p, a, b) => clamp01((p - a) / Math.max(0.0001, b - a));
const easeIO = (t) => (t < 0.5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2);
const lerp = (a, b, t) => a + (b - a) * t;

const MSG_FULL = 'Grabbing coffee and bread on my way.';
const CIPHER_STR = '9f3a c10e 7b28 4d9c';
const SCRAMBLE = '0123456789abcdef#%';

export const JOURNEY_LANGS = {
  ja: { name: 'Japanese', dir: 'ltr', coffee: 'コーヒー', coffeeRt: 'kōhī', bread: 'パン', breadRt: 'pan', momLang: 'French' },
  es: { name: 'Spanish', dir: 'ltr', coffee: 'café', coffeeRt: 'ca·fé', bread: 'pan', breadRt: 'pan', momLang: 'French' },
  fr: { name: 'French', dir: 'ltr', coffee: 'café', coffeeRt: 'ka·fe', bread: 'pain', breadRt: 'pɛ̃', momLang: 'Italian' },
  ar: { name: 'Arabic', dir: 'rtl', coffee: 'قهوة', coffeeRt: 'qahwa', bread: 'خبز', breadRt: 'khubz', momLang: 'French' },
};

function escapeHtml(text) {
  return String(text).replaceAll('&', '&amp;').replaceAll('<', '&lt;').replaceAll('>', '&gt;').replaceAll('"', '&quot;').replaceAll("'", '&#39;');
}

function scrambleMix(fromText, toText, t) {
  const k = clamp01(t);
  const len = Math.round(lerp(fromText.length, toText.length, k));
  let out = '';
  for (let i = 0; i < len; i += 1) {
    const th = (i + 0.5) / Math.max(1, len);
    if (k >= th + 0.16) out += toText[i] || '';
    else if (k <= th - 0.18) out += fromText[i] || '';
    else if ((toText[i] || fromText[i]) === ' ') out += ' ';
    else out += SCRAMBLE[(i * 7 + Math.floor(k * 29)) % SCRAMBLE.length];
  }
  return out;
}

function wordSlotHtml(code, cfg, wordKey, rtKey, enWord, flipped) {
  const rt = flipped ? `<span class="j-rt" aria-hidden="true">${escapeHtml(cfg[rtKey])}</span>` : '';
  const body = flipped ? `<mark lang="${code}" dir="${cfg.dir}">${escapeHtml(cfg[wordKey])}</mark>` : escapeHtml(enWord);
  return `<span class="j-ruby-word" data-w="${wordKey}">${rt}${body}</span>`;
}

function buildPathLut(pathEl, samples = 80) {
  if (!pathEl || typeof pathEl.getTotalLength !== 'function') return null;
  const total = pathEl.getTotalLength();
  if (!total) return null;
  const pts = [];
  for (let i = 0; i <= samples; i += 1) {
    const pt = pathEl.getPointAtLength((total * i) / samples);
    pts.push([pt.x, pt.y]);
  }
  return { total, pts };
}

function sampleLut(lut, t) {
  if (!lut || !lut.pts.length) return { x: 0, y: 0, angle: 0 };
  const idx = clamp01(t) * (lut.pts.length - 1);
  const i0 = Math.floor(idx);
  const i1 = Math.min(lut.pts.length - 1, i0 + 1);
  const f = idx - i0;
  const x = lerp(lut.pts[i0][0], lut.pts[i1][0], f);
  const y = lerp(lut.pts[i0][1], lut.pts[i1][1], f);
  const prev = lut.pts[Math.max(0, i0 - 1)];
  const next = lut.pts[Math.min(lut.pts.length - 1, i1 + 1)];
  const angle = Math.atan2(next[1] - prev[1], next[0] - prev[0]) * (180 / Math.PI);
  return { x, y, angle };
}

function sectionProgress(el) {
  if (!el) return 0;
  const r = el.getBoundingClientRect();
  const vh = window.innerHeight || 800;
  return clamp01((vh * 0.92 - r.top) / Math.max(1, r.height * 0.65 + vh * 0.45));
}

export function initScrollytelling() {
  const band = document.getElementById('journey');
  const sticky = band?.querySelector('.journey-sticky');
  const stage = document.getElementById('journey-stage');
  const camera = document.getElementById('stage-camera');
  const sky = document.getElementById('sky-layer');
  const cloudsFar = document.getElementById('clouds-far');
  const cloudsNear = document.getElementById('clouds-near');
  const globe = document.getElementById('svg-globe');
  const momWrap = document.getElementById('actor-mom');
  const youWrap = document.getElementById('actor-you');
  const momLang = document.getElementById('j-mom-lang');
  const momTyped = document.getElementById('j-mom-typed');
  const caret = document.getElementById('j-caret');
  const sendBtn = document.getElementById('j-send-btn');
  const momStatus = document.getElementById('j-mom-status');
  const youLang = document.getElementById('j-you-lang');
  const youBubble = document.getElementById('j-you-bubble');
  const youStatus = document.getElementById('j-you-status');
  const flyer = document.getElementById('j-flyer');
  const flyerText = document.getElementById('j-flyer-text');
  const shackle = document.getElementById('j-lock-shackle');
  const plane = document.getElementById('j-plane');
  const transitLabel = document.getElementById('j-transit-label');
  const arcSvg = document.getElementById('journey-arc-svg');
  const arcGuide = document.getElementById('j-arc-guide');
  const arcPath = document.getElementById('j-arc-path');
  const stepLabel = document.getElementById('journey-step-label');
  const stepSub = document.getElementById('journey-step-sub');
  const progressFill = document.getElementById('j-progress-fill');
  const scrollCue = document.getElementById('scroll-cue');
  const beatEls = [...document.querySelectorAll('.journey-beats span')];
  const tabs = [...document.querySelectorAll('.hero-lang-tab[data-hero-lang]')];

  // Lower-page scrollytelling targets
  const immSec = document.getElementById('immersion');
  const immShallow = immSec?.querySelector('.imm-row--shallow');
  const immDeep = immSec?.querySelector('.imm-row--deep');
  const voicesSec = document.getElementById('voices');
  const voiceRows = [...document.querySelectorAll('.voice-row[data-clip]')];
  const readingsSec = document.getElementById('readings');
  const scriptRows = [...document.querySelectorAll('.script-row')];
  const visionSec = document.getElementById('photo-vision');
  const objBoxes = [...document.querySelectorAll('.obj-box, .obj-tag')];
  const ocrLines = [...document.querySelectorAll('.ocr-lines line')];
  const ocrItems = [...document.querySelectorAll('.ocr-box, .ocr-gloss')];
  const featuresSec = document.getElementById('features');
  const fish = document.querySelector('.feat-mackerel');
  const privacySec = document.getElementById('privacy');
  const zuckerStamp = document.querySelector('.zucker-mat');

  const params = new URLSearchParams(location.search);
  const qJourney = params.get('journey');
  const snapMode = params.get('snap') === '1';
  const lockedP = qJourney !== null && !Number.isNaN(Number(qJourney)) ? clamp01(Number(qJourney)) : null;
  const reduced = window.matchMedia?.('(prefers-reduced-motion: reduce)').matches;
  const isMobile = () => window.innerWidth <= 768;

  let activeLang = 'ja';
  let targetP = lockedP !== null ? lockedP : (reduced ? 1 : 0);
  let smoothP = targetP;
  let lastBeat = -1;
  let lastYouMode = '';
  let cached = { span: 1, top: 0, lut: null, mobile: isMobile() };

  function measure() {
    cached.mobile = isMobile();
    if (band && sticky) {
      cached.top = band.getBoundingClientRect().top + window.scrollY;
      cached.span = Math.max(1, band.offsetHeight - sticky.offsetHeight);
    }
    if (!arcSvg || !arcGuide || !arcPath || !stage) return;
    const cw = stage.clientWidth || 1000;
    const ch = stage.clientHeight || 540;
    arcSvg.setAttribute('viewBox', `0 0 ${cw} ${ch}`);
    const momP = document.getElementById('j-mom-phone');
    const youP = document.getElementById('j-you-phone');
    let x0 = cached.mobile ? cw * 0.56 : cw * 0.25;
    let y0 = cached.mobile ? ch * 0.22 : ch * 0.52;
    let x1 = cached.mobile ? cw * 0.44 : cw * 0.75;
    let y1 = cached.mobile ? ch * 0.77 : ch * 0.52;
    if (!cached.mobile && momWrap && momP && youWrap && youP) {
      x0 = momWrap.offsetLeft + momP.offsetLeft + momP.offsetWidth * 0.5;
      y0 = momWrap.offsetTop + momP.offsetTop + 6;
      x1 = youWrap.offsetLeft + youP.offsetLeft + youP.offsetWidth * 0.5;
      y1 = youWrap.offsetTop + youP.offsetTop + 6;
    }
    const cx = cached.mobile ? cw * 0.88 : (x0 + x1) * 0.5;
    const cy = cached.mobile ? ch * 0.49 : Math.max(20, Math.min(y0, y1) - ch * 0.42);
    const d = `M ${x0.toFixed(1)} ${y0.toFixed(1)} Q ${cx.toFixed(1)} ${cy.toFixed(1)} ${x1.toFixed(1)} ${y1.toFixed(1)}`;
    arcGuide.setAttribute('d', d);
    arcPath.setAttribute('d', d);
    cached.lut = buildPathLut(arcPath, 96);
    if (cached.lut) arcPath.style.strokeDasharray = `${Math.round(cached.lut.total)}`;
  }

  function renderJourney(p) {
    const cfg = JOURNEY_LANGS[activeLang] || JOURNEY_LANGS.ja;
    const mobile = cached.mobile;
    const beat = p < 0.22 ? 0 : p < 0.38 ? 1 : p < 0.66 ? 2 : p < 0.82 ? 3 : 4;

    if (beat !== lastBeat) {
      lastBeat = beat;
      beatEls.forEach((el, i) => el.classList.toggle('is-on', i === beat));
      const copy = p < 0.025 && !reduced
        ? ['Scroll to play.', 'One message locks, travels, and translates on your phone.']
        : [
            ['1. Written in her language', `Maya picks ${cfg.momLang} on her phone.`],
            ['2. Locked before leaving', 'Sealed end-to-end on her device.'],
            ['3. Unreadable across the world', 'Servers only see scrambled ciphertext.'],
            ['4. Unlocked on your phone', 'Decrypted privately on your device.'],
            [`5. Translated into ${cfg.name}`, 'Key words swap right inside your chat.'],
          ][beat];
      if (stepLabel) stepLabel.textContent = copy[0];
      if (stepSub) stepSub.textContent = copy[1];
    }

    if (progressFill) progressFill.style.transform = `scaleX(${p.toFixed(4)})`;
    if (scrollCue) scrollCue.style.opacity = String(clamp01(1 - p / 0.045));

    if (reduced) {
      if (momTyped) momTyped.textContent = MSG_FULL;
      if (momStatus) momStatus.textContent = 'Sent · Encrypted';
      if (youBubble) youBubble.innerHTML = `Grabbing ${wordSlotHtml(activeLang, cfg, 'coffee', 'coffeeRt', 'coffee', true)} and ${wordSlotHtml(activeLang, cfg, 'bread', 'breadRt', 'bread', true)} on my way.`;
      if (youStatus) youStatus.textContent = `Translated into ${cfg.name}`;
      return;
    }

    const charCount = Math.round(seg(p, 0.02, 0.19) * MSG_FULL.length);
    if (momTyped) momTyped.textContent = p >= 0.22 ? MSG_FULL : MSG_FULL.slice(0, charCount);
    if (caret) caret.style.opacity = p > 0.005 && p < 0.21 ? '1' : '0';
    if (sendBtn) {
      sendBtn.classList.toggle('is-ready', p >= 0.18);
      const press = p >= 0.19 && p <= 0.235 ? 1 - 0.18 * Math.sin(seg(p, 0.19, 0.235) * Math.PI) : 1;
      sendBtn.style.transform = `scale(${press.toFixed(3)})`;
    }
    if (momStatus) momStatus.textContent = p < 0.19 ? 'Typing in English' : p < 0.66 ? 'Sent · Encrypted' : 'Sent';

    // Multi-layer SVG parallax (globe spins, clouds glide at 3 distinct speeds)
    const gRot = lerp(mobile ? 10 : 9, mobile ? -10 : -9, p);
    const gScale = 1.04 + Math.sin(p * Math.PI) * 0.1;
    if (globe) globe.style.transform = `translate3d(-50%, ${(Math.sin(p * Math.PI) * -18).toFixed(1)}px, 0) rotate(${gRot.toFixed(2)}deg) scale(${gScale.toFixed(3)})`;
    if (sky) sky.style.transform = `translate3d(${lerp(28, -28, p).toFixed(1)}px, ${lerp(0, -16, p).toFixed(1)}px, 0)`;
    if (cloudsFar) cloudsFar.style.transform = `translate3d(${lerp(42, mobile ? -70 : -130, p).toFixed(1)}px, 0, 0)`;
    if (cloudsNear) cloudsNear.style.transform = `translate3d(${lerp(80, mobile ? -160 : -290, p).toFixed(1)}px, 0, 0)`;

    if (camera) {
      if (mobile) {
        camera.style.transform = 'translate3d(0,0,0) scale(1)';
        if (momWrap) { momWrap.style.transform = `translate3d(-50%, ${lerp(12, -10, seg(p, 0, 0.35)).toFixed(1)}px, 0)`; momWrap.style.opacity = (1 - seg(p, 0.36, 0.62) * 0.38).toFixed(3); }
        if (youWrap) { youWrap.style.transform = `translate3d(-50%, ${lerp(22, -8, seg(p, 0.58, 0.92)).toFixed(1)}px, 0)`; youWrap.style.opacity = (0.52 + seg(p, 0.56, 0.74) * 0.48).toFixed(3); }
      } else {
        const zIn = easeIO(seg(p, 0.03, 0.16)), zOut = easeIO(seg(p, 0.22, 0.36));
        const zYou = easeIO(seg(p, 0.60, 0.76)), zHold = easeIO(seg(p, 0.86, 1.0));
        const sc = 1 + 0.08 * zIn - 0.11 * zOut + 0.1 * zYou - 0.05 * zHold;
        const tx = lerp(0, 4.0, zIn) + lerp(0, -4.0, zOut) + lerp(0, -3.6, zYou) + lerp(0, 1.0, zHold);
        const ty = lerp(0, 1.1, zIn) - lerp(0, 1.1, zOut) + lerp(0, 0.9, zYou);
        camera.style.transform = `translate3d(${tx.toFixed(2)}%, ${ty.toFixed(2)}%, 0) scale(${sc.toFixed(3)})`;
        if (momWrap) { momWrap.style.transform = `translate3d(0, ${(p * -12).toFixed(1)}px, 0)`; momWrap.style.opacity = clamp01(1 - seg(p, 0.30, 0.52) * 0.36 + seg(p, 0.90, 1.0) * 0.28).toFixed(3); }
        if (youWrap) { youWrap.style.transform = `translate3d(0, ${((1 - p) * 14).toFixed(1)}px, 0)`; youWrap.style.opacity = clamp01(0.76 + seg(p, 0.56, 0.72) * 0.24 - zIn * (1 - zOut) * 0.25).toFixed(3); }
      }
    }

    const flyP = seg(p, 0.22, 0.68);
    const tArc = easeIO(flyP);
    if (arcPath && cached.lut) arcPath.style.strokeDashoffset = `${Math.round(cached.lut.total * (1 - tArc))}`;
    if (cached.lut && plane) {
      const pp = sampleLut(cached.lut, Math.min(1, tArc + 0.09));
      const pOp = Math.min(seg(p, 0.21, 0.25), 1 - seg(p, 0.65, 0.69));
      plane.style.opacity = pOp.toFixed(3);
      plane.style.transform = `translate3d(${pp.x.toFixed(1)}px, ${pp.y.toFixed(1)}px, 0) translate(-50%, -50%) rotate(${pp.angle.toFixed(1)}deg)`;
    }
    if (cached.lut && flyer && flyerText) {
      if (p >= 0.21 && p <= 0.71) {
        const pt = sampleLut(cached.lut, tArc);
        const encP = seg(p, 0.23, 0.36), decP = seg(p, 0.60, 0.69);
        const isCipher = p >= 0.27 && p <= 0.66;
        const txt = p < 0.38 ? scrambleMix('Grabbing coffee…', CIPHER_STR, encP) : p < 0.60 ? CIPHER_STR : scrambleMix(CIPHER_STR, 'Grabbing coffee…', decP);
        const lockedAmt = p < 0.36 ? encP : p < 0.60 ? 1 : 1 - decP;
        const op = Math.min(seg(p, 0.21, 0.24), 1 - seg(p, 0.68, 0.71));
        const tilt = mobile ? 0 : Math.cos(tArc * Math.PI) * -7;
        flyer.classList.toggle('is-cipher', isCipher);
        flyerText.textContent = txt;
        flyer.style.opacity = op.toFixed(3);
        flyer.style.transform = `translate3d(${pt.x.toFixed(1)}px, ${(pt.y - (mobile ? 0 : 28)).toFixed(1)}px, 0) translate(-50%, -50%) rotate(${tilt.toFixed(1)}deg)`;
        if (shackle) shackle.style.transform = `translateY(${lerp(-3.2, 0, lockedAmt).toFixed(2)}px) rotate(${lerp(-22, 0, lockedAmt).toFixed(1)}deg)`;
      } else {
        flyer.style.opacity = '0';
      }
    }
    if (transitLabel) {
      const top = Math.min(seg(p, 0.38, 0.44), 1 - seg(p, 0.59, 0.66));
      transitLabel.style.opacity = top.toFixed(3);
      transitLabel.style.transform = `translate3d(-50%, ${lerp(12, 0, top).toFixed(1)}px, 0)`;
    }

    if (youBubble) {
      if (p < 0.67) {
        if (lastYouMode !== 'wait') { lastYouMode = 'wait'; youBubble.style.opacity = '0.45'; youBubble.textContent = 'Waiting for message'; }
      } else if (p < 0.80) {
        lastYouMode = 'dec';
        youBubble.style.opacity = '1';
        youBubble.textContent = scrambleMix(CIPHER_STR, MSG_FULL, seg(p, 0.67, 0.78));
      } else {
        const flip1 = p >= 0.84, flip2 = p >= 0.90;
        const mode = `tr-${activeLang}-${flip1 ? 1 : 0}-${flip2 ? 1 : 0}`;
        youBubble.style.opacity = '1';
        if (lastYouMode !== mode) {
          lastYouMode = mode;
          youBubble.innerHTML = `Grabbing ${wordSlotHtml(activeLang, cfg, 'coffee', 'coffeeRt', 'coffee', flip1)} and ${wordSlotHtml(activeLang, cfg, 'bread', 'breadRt', 'bread', flip2)} on my way.`;
        }
        const w1 = youBubble.querySelector('[data-w="coffee"]'), w2 = youBubble.querySelector('[data-w="bread"]');
        if (w1) w1.style.transform = `scaleY(${Math.abs(Math.cos(seg(p, 0.81, 0.87) * Math.PI)).toFixed(3)})`;
        if (w2) w2.style.transform = `scaleY(${Math.abs(Math.cos(seg(p, 0.87, 0.93) * Math.PI)).toFixed(3)})`;
      }
    }
    if (youStatus) youStatus.textContent = p < 0.67 ? '' : p < 0.81 ? 'Decrypted on your device' : `Translated into ${cfg.name} · Shallow`;
  }

  function renderWholePageActs() {
    if (reduced) return;
    // Act 2: Shallow & Deep bubbles slide in opposing directions
    const ip = easeIO(sectionProgress(immSec));
    if (immShallow) { immShallow.style.opacity = lerp(0.3, 1, ip).toFixed(3); immShallow.style.transform = `translate3d(${lerp(-28, 0, ip).toFixed(1)}px, 0, 0)`; }
    if (immDeep) { const dp = easeIO(seg(ip, 0.25, 1)); immDeep.style.opacity = lerp(0.2, 1, dp).toFixed(3); immDeep.style.transform = `translate3d(${lerp(32, 0, dp).toFixed(1)}px, 0, 0)`; }

    // Act 3: Native voice waveform bars ripple alive on scroll (unless actively playing)
    const vp = sectionProgress(voicesSec);
    voiceRows.forEach((row, ri) => {
      if (row.classList.contains('is-playing')) return;
      row.querySelectorAll('.wf-bar').forEach((bar, bi) => {
        const wave = 0.6 + 0.4 * Math.sin(vp * Math.PI * 2 + bi * 0.45 + ri * 1.1);
        bar.style.transform = `scaleY(${lerp(0.55, 1.05, Math.min(1, vp * 1.2) * wave + (1 - Math.min(1, vp * 1.2)) * 0.8).toFixed(2)})`;
      });
    });

    // Act 4: Reading scripts cascade gently up
    const rp = sectionProgress(readingsSec);
    scriptRows.forEach((row, i) => {
      const sp = easeIO(seg(rp, i * 0.14, 0.46 + i * 0.14));
      row.style.opacity = lerp(0.25, 1, sp).toFixed(3);
      row.style.transform = `translate3d(0, ${lerp(18, 0, sp).toFixed(1)}px, 0)`;
    });

    // Act 5: Photo bounding boxes pop & OCR leader lines draw with scroll
    const php = sectionProgress(visionSec);
    objBoxes.forEach((el, i) => {
      const bp = easeIO(seg(php, 0.08 + i * 0.04, 0.36 + i * 0.04));
      el.style.opacity = bp.toFixed(3);
    });
    ocrLines.forEach((line, i) => {
      const lp = easeIO(seg(php, 0.36 + i * 0.06, 0.62 + i * 0.06));
      line.style.strokeDasharray = '28';
      line.style.strokeDashoffset = (28 * (1 - lp)).toFixed(1);
    });
    ocrItems.forEach((el, i) => {
      const op = easeIO(seg(php, 0.38 + i * 0.04, 0.68 + i * 0.04));
      el.style.opacity = op.toFixed(3);
    });

    // Act 6: Mackerel swims horizontally & Zucker-Free stamp presses gently
    if (fish) {
      const fp = sectionProgress(featuresSec);
      fish.style.transform = `translate3d(${lerp(-22, 34, fp).toFixed(1)}px, ${(Math.sin(fp * Math.PI * 2) * 5).toFixed(1)}px, 0) rotate(${(Math.cos(fp * Math.PI * 2) * 2.5).toFixed(1)}deg)`;
    }
    if (zuckerStamp) {
      const zp = easeIO(sectionProgress(privacySec));
      zuckerStamp.style.transform = `rotate(${lerp(-14, -4, zp).toFixed(1)}deg) scale(${lerp(1.12, 1.0, zp).toFixed(3)})`;
    }
  }

  function applyLang() {
    const cfg = JOURNEY_LANGS[activeLang] || JOURNEY_LANGS.ja;
    if (momLang) momLang.textContent = cfg.momLang;
    if (youLang) youLang.textContent = `${cfg.name} · Shallow`;
    tabs.forEach((tab) => {
      const on = tab.dataset.heroLang === activeLang;
      tab.classList.toggle('is-active', on);
      tab.setAttribute('aria-pressed', String(on));
    });
    lastBeat = -1;
    lastYouMode = '';
    renderJourney(smoothP);
  }

  tabs.forEach((tab) => tab.addEventListener('click', () => { activeLang = tab.dataset.heroLang || 'ja'; applyLang(); }));

  measure();
  applyLang();
  renderWholePageActs();

  if (lockedP === null && !reduced) {
    let rafId = 0;
    const tick = () => {
      smoothP = snapMode ? targetP : lerp(smoothP, targetP, 0.14);
      if (Math.abs(targetP - smoothP) < 0.0006) smoothP = targetP;
      renderJourney(smoothP);
      renderWholePageActs();
      if (Math.abs(targetP - smoothP) >= 0.0006) rafId = requestAnimationFrame(tick);
      else rafId = 0;
    };
    const syncScroll = () => {
      targetP = clamp01((window.scrollY - cached.top) / cached.span);
      if (!rafId) rafId = requestAnimationFrame(tick);
    };
    window.addEventListener('scroll', syncScroll, { passive: true });
    window.addEventListener('resize', () => { measure(); syncScroll(); renderWholePageActs(); }, { passive: true });
    syncScroll();
  }
}

export function initDownloadFab() {
  const fab = document.getElementById('download-fab');
  const dialog = document.getElementById('download-dialog');
  if (!fab) return;
  const ua = navigator.userAgent || '';
  const isIOS = /iPad|iPhone|iPod/i.test(ua) || (navigator.platform === 'MacIntel' && navigator.maxTouchPoints > 1);
  const isAndroid = /Android/i.test(ua);
  const label = fab.querySelector('[data-fab-label]');
  const iconUse = fab.querySelector('use');

  if (isIOS) {
    fab.setAttribute('href', 'https://apps.apple.com/app/id6832624092');
    fab.setAttribute('target', '_blank');
    fab.setAttribute('rel', 'noopener noreferrer');
    fab.dataset.platform = 'ios';
    if (label) label.textContent = 'App Store';
    if (iconUse) iconUse.setAttribute('href', '#i-ios');
    fab.setAttribute('aria-label', 'Download Vipi on the App Store');
  } else if (isAndroid) {
    fab.setAttribute('href', 'https://play.google.com/store/apps/details?id=co.fallsoft.vipi');
    fab.setAttribute('target', '_blank');
    fab.setAttribute('rel', 'noopener noreferrer');
    fab.dataset.platform = 'android';
    if (label) label.textContent = 'Google Play';
    if (iconUse) iconUse.setAttribute('href', '#i-android');
    fab.setAttribute('aria-label', 'Get Vipi on Google Play');
  } else {
    fab.dataset.platform = 'desktop';
    fab.addEventListener('click', (e) => {
      if (dialog?.showModal) { e.preventDefault(); dialog.showModal(); }
    });
  }
  dialog?.querySelector('[data-dl-close]')?.addEventListener('click', () => dialog.close());
  dialog?.addEventListener('click', (e) => { if (e.target === dialog) dialog.close(); });

  // Hide FAB while top Hero CTAs or bottom Download footer are visible
  const seen = new Set();
  const update = () => fab.classList.toggle('is-shown', seen.size === 0);
  const io = typeof IntersectionObserver === 'function'
    ? new IntersectionObserver((entries) => {
        entries.forEach((en) => { if (en.isIntersecting) seen.add(en.target); else seen.delete(en.target); });
        update();
      }, { threshold: 0.15 })
    : null;
  document.querySelectorAll('.hero-actions, #download').forEach((el) => io?.observe(el));
  if (!io) fab.classList.add('is-shown');
}
