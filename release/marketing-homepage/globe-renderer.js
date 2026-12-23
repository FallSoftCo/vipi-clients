/* Real Natural Earth 110m orthographic spherical globe with zoom + 178-country localized city projection */
import { drawDescentLayers } from './globe-descent.js?v=88b0ebca6582';
import { FALLBACK_HUBS } from './globe-routes.js?v=99ae7c63bc28';

const DEG = Math.PI / 180;

function lonLatToVec(lon, lat) {
  const phi = lat * DEG;
  const lam = lon * DEG;
  const cp = Math.cos(phi);
  return [cp * Math.cos(lam), Math.sin(phi), cp * Math.sin(lam)];
}

function slerpVec(a, b, t) {
  let dot = a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
  dot = Math.max(-1, Math.min(1, dot));
  const theta = Math.acos(dot);
  if (theta < 1e-4) return [a[0], a[1], a[2]];
  const s = Math.sin(theta);
  const w0 = Math.sin((1 - t) * theta) / s;
  const w1 = Math.sin(t * theta) / s;
  return [w0 * a[0] + w1 * b[0], w0 * a[1] + w1 * b[1], w0 * a[2] + w1 * b[2]];
}

function projectPoint(lon, lat, cosLat0, sinLat0, lam0) {
  const phi = lat * DEG;
  const dLam = lon * DEG - lam0;
  const cosPhi = Math.cos(phi);
  const sinPhi = Math.sin(phi);
  const cosD = Math.cos(dLam);
  const sinD = Math.sin(dLam);
  return [cosPhi * sinD, -(cosLat0 * sinPhi - sinLat0 * cosPhi * cosD), sinLat0 * sinPhi + cosLat0 * cosPhi * cosD];
}

function projectVec(v, cosLat0, sinLat0, cosLam0, sinLam0, lift = 1) {
  const rx = v[0] * cosLam0 + v[2] * sinLam0;
  const rz = -v[0] * sinLam0 + v[2] * cosLam0;
  const ry = v[1];
  return [rz * lift, -(cosLat0 * ry - sinLat0 * rx) * lift, sinLat0 * ry + cosLat0 * rx];
}

function arcLift(t) { return 1 + Math.sin(t * Math.PI) * 0.062; }

function evalArcPoint(av, bv, t, cx, cy, R, cosLat0, sinLat0, cosLam0, sinLam0) {
  const tt = Math.max(0, Math.min(1, t));
  const [x, y, z] = projectVec(slerpVec(av, bv, tt), cosLat0, sinLat0, cosLam0, sinLam0, arcLift(tt));
  return [cx + x * R, cy + y * R, z];
}

function evalArcTangent(av, bv, t, cx, cy, R, cosLat0, sinLat0, cosLam0, sinLam0) {
  const eps = 0.008;
  const [x0, y0] = evalArcPoint(av, bv, t - eps, cx, cy, R, cosLat0, sinLat0, cosLam0, sinLam0);
  const [x1, y1] = evalArcPoint(av, bv, t + eps, cx, cy, R, cosLat0, sinLat0, cosLam0, sinLam0);
  return Math.hypot(x1 - x0, y1 - y0) < 1e-6 ? 0 : Math.atan2(y1 - y0, x1 - x0);
}

function roundRectPath(ctx, x, y, w, h, r) {
  ctx.beginPath();
  ctx.moveTo(x + r, y); ctx.lineTo(x + w - r, y); ctx.quadraticCurveTo(x + w, y, x + w, y + r);
  ctx.lineTo(x + w, y + h - r); ctx.quadraticCurveTo(x + w, y + h, x + w - r, y + h);
  ctx.lineTo(x + r, y + h); ctx.quadraticCurveTo(x, y + h, x, y + h - r);
  ctx.lineTo(x, y + r); ctx.quadraticCurveTo(x, y, x + r, y);
  ctx.closePath();
}

function drawCourierEnvelope(ctx, px, py, z, angleRad, scale, pulsePhase, pal, arcColor, sealColor) {
  const pulse = 1 + 0.065 * Math.sin(pulsePhase * Math.PI * 2);
  const haloPulse = 1 + 0.24 * Math.sin(pulsePhase * Math.PI * 2);
  let drawAngle = angleRad;
  if (drawAngle > Math.PI * 0.5) drawAngle -= Math.PI;
  else if (drawAngle < -Math.PI * 0.5) drawAngle += Math.PI;

  ctx.save();
  ctx.translate(px, py);
  // Soft flat-matte pulse halo & fine dashed echo ring
  ctx.beginPath(); ctx.arc(0, 0, 17.5 * scale * haloPulse, 0, Math.PI * 2);
  ctx.fillStyle = arcColor; ctx.globalAlpha = 0.16; ctx.fill();
  ctx.globalAlpha = 0.44; ctx.setLineDash([2.5, 3.2]);
  ctx.strokeStyle = arcColor; ctx.lineWidth = 1.0;
  ctx.beginPath(); ctx.arc(0, 0, 15.8 * scale * (0.96 + 0.06 * pulse), 0, Math.PI * 2); ctx.stroke();
  ctx.setLineDash([]); ctx.globalAlpha = 1;

  ctx.rotate(drawAngle);
  const depthScale = 0.88 + 0.16 * Math.max(0, Math.min(1, z));
  ctx.scale(scale * depthScale * pulse, scale * depthScale * pulse);

  const hw = 12, hh = 8;
  // Flat-matte offset shadow & rounded paper body
  roundRectPath(ctx, -hw + 1.5, -hh + 1.9, hw * 2, hh * 2, 2.5);
  ctx.fillStyle = pal.envShadow; ctx.fill();
  roundRectPath(ctx, -hw, -hh, hw * 2, hh * 2, 2.5);
  ctx.fillStyle = pal.envPaper; ctx.fill();

  // Warm bottom inner fold facet & crease hairlines
  ctx.beginPath(); ctx.moveTo(-hw + 1, hh - 0.8); ctx.lineTo(0, -0.5); ctx.lineTo(hw - 1, hh - 0.8); ctx.closePath();
  ctx.fillStyle = pal.envFold; ctx.fill();
  ctx.beginPath(); ctx.moveTo(-hw + 1.2, hh - 1.1); ctx.lineTo(-2.6, 0.2); ctx.moveTo(hw - 1.2, hh - 1.1); ctx.lineTo(2.6, 0.2);
  ctx.strokeStyle = pal.envCrease; ctx.lineWidth = 0.85; ctx.lineCap = 'round'; ctx.stroke();
  roundRectPath(ctx, -hw, -hh, hw * 2, hh * 2, 2.5);
  ctx.strokeStyle = pal.envInk; ctx.lineWidth = 1.35; ctx.stroke();

  // Upper folded gold flap + flat lit top highlight
  ctx.beginPath(); ctx.moveTo(-hw + 0.9, -hh + 0.9); ctx.lineTo(hw - 0.9, -hh + 0.9); ctx.lineTo(0, 2.0); ctx.closePath();
  ctx.fillStyle = pal.envFlap; ctx.fill();
  ctx.beginPath(); ctx.moveTo(-hw + 2.4, -hh + 1.45); ctx.lineTo(hw - 2.4, -hh + 1.45);
  ctx.lineTo(hw - 4.4, -hh + 3.2); ctx.lineTo(-hw + 4.4, -hh + 3.2); ctx.closePath();
  ctx.fillStyle = pal.envFlapLit; ctx.fill();
  ctx.beginPath(); ctx.moveTo(-hw + 0.8, -hh + 1.0); ctx.lineTo(0, 2.1); ctx.lineTo(hw - 0.8, -hh + 1.0);
  ctx.strokeStyle = pal.envInk; ctx.lineWidth = 1.15; ctx.lineJoin = 'round'; ctx.stroke();

  // Circular plum/sage wax seal perched at flap apex
  const sy = 1.3;
  ctx.beginPath(); ctx.arc(0.5, sy + 0.8, 4.7, 0, Math.PI * 2); ctx.fillStyle = pal.envShadow; ctx.fill();
  ctx.beginPath(); ctx.arc(0, sy, 4.7, 0, Math.PI * 2);
  ctx.fillStyle = sealColor; ctx.fill(); ctx.strokeStyle = pal.envInk; ctx.lineWidth = 1.0; ctx.stroke();

  // Miniature padlock shackle, brass body, keyhole & crisp glint
  ctx.beginPath(); ctx.arc(0, sy - 0.5, 1.55, Math.PI, 0, false);
  ctx.strokeStyle = pal.envPaper; ctx.lineWidth = 1.1; ctx.lineCap = 'round'; ctx.stroke();
  roundRectPath(ctx, -2.3, sy - 0.5, 4.6, 3.6, 0.8);
  ctx.fillStyle = pal.lockBody; ctx.fill(); ctx.strokeStyle = pal.envInk; ctx.lineWidth = 0.72; ctx.stroke();
  ctx.beginPath(); ctx.arc(0, sy + 1.05, 0.65, 0, Math.PI * 2); ctx.fillStyle = pal.envInk; ctx.fill();
  ctx.beginPath(); ctx.arc(-2.5, sy - 2.3, 0.68, 0, Math.PI * 2);
  ctx.fillStyle = pal.lockGlint; ctx.globalAlpha = 0.9; ctx.fill();
  ctx.restore();
}

const PALETTES = {
  light: {
    ocean: '#EFE4CC', oceanRim: '#2E1D2C', graticule: 'rgba(46, 29, 44, 0.10)',
    land: '#E1D3B9', landStroke: 'rgba(46, 29, 44, 0.34)', hl: ['', '#F5CC6B', '#C9DEC0', '#EEAE9B'],
    arcSingle: '#8D3652', arcGroup: '#2E6F53', pulseBg: '#2E6F53', pulseFg: '#FFF8ED',
    pinA: '#8D3652', pinB: '#2E6F53', glow: 'rgba(245, 204, 107, 0.30)',
    envPaper: '#FFFDF8', envInk: '#2E1D2C', envFlap: '#F5CC6B', envFlapLit: '#FFE588',
    envFold: 'rgba(245, 204, 107, 0.24)', envCrease: 'rgba(46, 29, 44, 0.34)', envShadow: 'rgba(46, 29, 44, 0.18)',
    sealSingle: '#8D3652', sealGroup: '#2E6F53', lockBody: '#F5CC6B', lockGlint: '#FFFDF8',
  },
  dark: {
    ocean: '#281F29', oceanRim: '#F5CC6B', graticule: 'rgba(247, 236, 224, 0.09)',
    land: '#3A2E3C', landStroke: 'rgba(247, 236, 224, 0.25)', hl: ['', '#E6BC5A', '#4D8067', '#CF8C78'],
    arcSingle: '#F49AAE', arcGroup: '#73C59E', pulseBg: '#73C59E', pulseFg: '#1B141C',
    pinA: '#F49AAE', pinB: '#73C59E', glow: 'rgba(245, 204, 107, 0.24)',
    envPaper: '#F7ECE0', envInk: '#221723', envFlap: '#F5CC6B', envFlapLit: '#FFF0AA',
    envFold: 'rgba(230, 188, 90, 0.28)', envCrease: 'rgba(34, 23, 35, 0.38)', envShadow: 'rgba(12, 8, 13, 0.34)',
    sealSingle: '#A63A5D', sealGroup: '#2E6F53', lockBody: '#FFE588', lockGlint: '#FFF8ED',
  },
};

function drawCityLabel(ctx, px, py, text, pal, alpha, isDest = false) {
  if (!text || alpha <= 0.04) return;
  ctx.save();
  ctx.globalAlpha = alpha;
  ctx.font = '600 11.5px -apple-system, BlinkMacSystemFont, "Segoe UI", Arial, sans-serif';
  const tw = ctx.measureText(text).width;
  const pw = tw + 14;
  const ph = 20;
  const lx = px - pw * 0.5;
  const ly = py - ph - 10;
  roundRectPath(ctx, lx, ly, pw, ph, 10);
  ctx.fillStyle = pal.envPaper;
  ctx.fill();
  ctx.strokeStyle = isDest ? pal.pinB : pal.pinA;
  ctx.lineWidth = 1.3;
  ctx.stroke();
  ctx.fillStyle = pal.envInk;
  ctx.textAlign = 'center';
  ctx.textBaseline = 'middle';
  ctx.fillText(text, px, ly + ph * 0.5 + 0.5);
  ctx.restore();
}

export const GLOBE_CITIES = Object.fromEntries(FALLBACK_HUBS.map((h) => [h.id, [h.lon, h.lat]]));

const GROUP_TARGETS = ['madrid', 'cairo', 'nairobi', 'rio', 'london'];
const EXTRA_LINES = [
  ['paris', 'tokyo'], ['nyc', 'mexico'], ['madrid', 'rio'], ['cairo', 'mumbai'],
  ['berlin', 'nairobi'], ['tokyo', 'sydney'], ['seoul', 'london'], ['mexico', 'paris'],
];

export class VipiGlobe {
  constructor(canvas, dataUrl = '/assets/world-countries.json', hubsUrl = '/assets/world-hubs.json') {
    this.canvas = canvas;
    this.ctx = canvas?.getContext('2d') || null;
    this.countries = [];
    this.hubs = FALLBACK_HUBS.slice();
    this.cities = { ...GLOBE_CITIES };
    this.cityMeta = new Map(FALLBACK_HUBS.map((h) => [h.id, h]));
    this.ready = false;
    this.dpr = Math.min(2, window.devicePixelRatio || 1);
    this.vw = 1280;
    this.vh = 720;
    this.dark = window.matchMedia?.('(prefers-color-scheme: dark)').matches || false;
    this.dataUrl = dataUrl;
    this.hubsUrl = hubsUrl;
  }

  async load() {
    if (!this.canvas || !this.ctx) return;
    try {
      const [cResp, hResp] = await Promise.all([
        fetch(this.dataUrl),
        fetch(this.hubsUrl).catch(() => null),
      ]);
      if (cResp?.ok) {
        const json = await cResp.json();
        this.countries = json.c || [];
        this.ready = true;
      }
      if (hResp?.ok) {
        const hJson = await hResp.json();
        if (Array.isArray(hJson?.hubs) && hJson.hubs.length) {
          this.hubs = hJson.hubs;
          this.cities = {};
          this.cityMeta = new Map();
          hJson.hubs.forEach((h) => {
            this.cities[h.id] = [h.lon, h.lat];
            this.cityMeta.set(h.id, h);
          });
        }
      }
    } catch { this.ready = false; }
  }

  // Full-viewport canvas so zooming globe fills past screen edges with zero clipping
  resize(w, h) {
    if (!this.canvas || !this.ctx) return;
    const dpr = Math.min(2, window.devicePixelRatio || 1);
    this.dpr = dpr;
    this.vw = Math.max(300, Math.round(w));
    this.vh = Math.max(300, Math.round(h));
    this.canvas.width = Math.round(this.vw * dpr);
    this.canvas.height = Math.round(this.vh * dpr);
    this.canvas.style.width = `${this.vw}px`;
    this.canvas.style.height = `${this.vh}px`;
    this.ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
  }

  setDark(isDark) { this.dark = Boolean(isDark); }

  isPortraitMobile() {
    return this.vw <= 768 && this.vh > this.vw;
  }

  centerY() {
    return this.vh * (this.isPortraitMobile() ? 0.42 : 0.46);
  }

  baseRadius() {
    return this.isPortraitMobile()
      ? Math.min(this.vw * 0.405, this.vh * 0.275)
      : Math.min(this.vw * 0.265, (this.vh - 180) * 0.365);
  }

  // Returns viewport-space [x, y, z] for exact match-cut portal anchoring
  projectCity(cityName, lon, lat, radiusScale = 1) {
    const ll = this.cities[cityName] || GLOBE_CITIES[cityName];
    if (!ll) return [this.vw * 0.5, this.centerY(), 1];
    const R = this.baseRadius() * radiusScale;
    const lam0 = lon * DEG;
    const phi0 = lat * DEG;
    const [x, y, z] = projectPoint(ll[0], ll[1], Math.cos(phi0), Math.sin(phi0), lam0);
    return [this.vw * 0.5 + x * R, this.centerY() + y * R, z];
  }

  // Returns viewport-space [px, py, z, angleRad] along the elevated great-circle arc
  projectArcPoint(fromName, toName, t, lon, lat, radiusScale = 1) {
    const cx = this.vw * 0.5, cy = this.centerY();
    const aLL = this.cities[fromName] || GLOBE_CITIES[fromName];
    const bLL = this.cities[toName] || GLOBE_CITIES[toName];
    if (!aLL || !bLL) return [cx, cy, 1, 0];
    const tt = Math.max(0, Math.min(1, t));
    const R = this.baseRadius() * radiusScale;
    const lam0 = lon * DEG, phi0 = lat * DEG;
    const cosLat0 = Math.cos(phi0), sinLat0 = Math.sin(phi0);
    const cosLam0 = Math.cos(lam0), sinLam0 = Math.sin(lam0);
    const av = lonLatToVec(aLL[0], aLL[1]), bv = lonLatToVec(bLL[0], bLL[1]);
    const [px, py, z] = evalArcPoint(av, bv, tt, cx, cy, R, cosLat0, sinLat0, cosLam0, sinLam0);
    const angleRad = evalArcTangent(av, bv, tt, cx, cy, R, cosLat0, sinLat0, cosLam0, sinLam0);
    return [px, py, z, angleRad];
  }

  draw(state) {
    const ctx = this.ctx;
    if (!ctx) return;
    const pal = this.dark ? PALETTES.dark : PALETTES.light;
    const w = this.vw;
    const h = this.vh;
    const cx = w * 0.5;
    const cy = this.centerY();
    const R = this.baseRadius() * (state.radiusScale || 1);
    const lam0 = state.lon * DEG;
    const phi0 = state.lat * DEG;
    const cosLat0 = Math.cos(phi0);
    const sinLat0 = Math.sin(phi0);
    const cosLam0 = Math.cos(lam0);
    const sinLam0 = Math.sin(lam0);

    ctx.clearRect(0, 0, w, h);

    const diag = Math.hypot(w, h);
    const fullBleed = R > diag * 1.15;
    const glowAmt = Math.max(0, Math.min(1, state.highlightWave || 0));
    const glowFade = Math.max(0, Math.min(1, (2.25 - (state.radiusScale || 1)) / 0.55));
    if (glowFade > 0.01 && !fullBleed && glowAmt > 0.02) {
      ctx.save();
      ctx.globalAlpha = glowFade;
      ctx.beginPath();
      ctx.arc(cx, cy, R * (1.03 + 0.02 * glowAmt), 0, Math.PI * 2);
      ctx.strokeStyle = pal.glow;
      ctx.lineWidth = Math.max(8, R * 0.068);
      ctx.stroke();
      ctx.restore();
    }
    ctx.save();
    if (fullBleed) {
      ctx.fillStyle = pal.ocean;
      ctx.fillRect(0, 0, w, h);
    } else {
      ctx.beginPath();
      ctx.arc(cx, cy, R, 0, Math.PI * 2);
      ctx.fillStyle = pal.ocean;
      ctx.fill();
      ctx.clip();
    }

    const gAlpha = Math.max(0, Math.min(1, 1 - (R - diag * 0.72) / (diag * 0.88)));
    if (gAlpha > 0.02) {
      ctx.save();
      ctx.globalAlpha = gAlpha;
      ctx.strokeStyle = pal.graticule;
      ctx.lineWidth = 1;
      for (let lon = -150; lon <= 180; lon += 30) {
        ctx.beginPath();
        let pen = false;
        for (let lat = -84; lat <= 84; lat += 6) {
          const [x, y, z] = projectPoint(lon, lat, cosLat0, sinLat0, lam0);
          if (z > 0) { if (!pen) { ctx.moveTo(cx + x * R, cy + y * R); pen = true; } else ctx.lineTo(cx + x * R, cy + y * R); } else pen = false;
        }
        ctx.stroke();
      }
      for (let lat = -60; lat <= 60; lat += 30) {
        ctx.beginPath();
        let pen = false;
        for (let lon = -180; lon <= 180; lon += 6) {
          const [x, y, z] = projectPoint(lon, lat, cosLat0, sinLat0, lam0);
          if (z > 0) { if (!pen) { ctx.moveTo(cx + x * R, cy + y * R); pen = true; } else ctx.lineTo(cx + x * R, cy + y * R); } else pen = false;
        }
        ctx.stroke();
      }
      ctx.restore();
    }

    // Real Natural Earth 110m countries
    ctx.lineWidth = 0.85;
    ctx.strokeStyle = pal.landStroke;
    for (let ci = 0; ci < this.countries.length; ci += 1) {
      const c = this.countries[ci];
      const stagger = ((ci * 17) % 100) / 100;
      const lit = c.h > 0 && glowAmt > stagger * 0.65;
      ctx.fillStyle = lit ? pal.hl[c.h] : pal.land;
      ctx.beginPath();
      let vis = false;
      for (let pi = 0; pi < c.p.length; pi += 1) {
        const poly = c.p[pi];
        for (let ri = 0; ri < poly.length; ri += 1) {
          const ring = poly[ri];
          let started = false;
          for (let k = 0; k < ring.length; k += 2) {
            const [x, y, z] = projectPoint(ring[k], ring[k + 1], cosLat0, sinLat0, lam0);
            if (z < -0.1) { started = false; continue; }
            vis = true;
            if (!started) { ctx.moveTo(cx + x * R, cy + y * R); started = true; }
            else ctx.lineTo(cx + x * R, cy + y * R);
          }
          if (started) ctx.closePath();
        }
      }
      if (vis) { ctx.fill(); ctx.stroke(); }
    }
    ctx.restore();

    if (R < Math.max(w, h) * 1.1) {
      ctx.beginPath();
      ctx.arc(cx, cy, R, 0, Math.PI * 2);
      ctx.strokeStyle = pal.oceanRim;
      ctx.lineWidth = 2;
      ctx.stroke();
    }

    const zoomEnv = Math.max(0.8, Math.min(1.42, Math.pow(state.radiusScale || 1, 0.35)));
    const dashBase = state.arcDashOffset !== undefined ? state.arcDashOffset : null;
    const envelopes = [];

    const traceArc = (av, bv, tStart, tEnd, steps) => {
      ctx.beginPath();
      let pen = false;
      for (let i = 0; i <= steps; i += 1) {
        const t = tStart + (tEnd - tStart) * (i / steps);
        const [px, py, z] = evalArcPoint(av, bv, t, cx, cy, R, cosLat0, sinLat0, cosLam0, sinLam0);
        if (z > -0.15) {
          if (!pen) { ctx.moveTo(px, py); pen = true; }
          else ctx.lineTo(px, py);
        } else pen = false;
      }
      ctx.stroke();
    };

    const cityLL = (name) => this.cities[name] || GLOBE_CITIES[name];
    const originCity = state.originCity || 'nyc';
    const targetCity = state.targetCity || 'tokyo';
    const labelFade = Math.max(0, Math.min(1, (2.15 - (state.radiusScale || 1)) / 0.65));
    const labels = [];

    const drawArc = (fromName, toName, prog, color, wAdj = 0, showEnv = true, phase = 0, sealColor = pal.sealSingle, sizeMult = 1) => {
      if (prog <= 0.005) return;
      const aLL = cityLL(fromName), bLL = cityLL(toName);
      if (!aLL || !bLL) return;
      const av = lonLatToVec(aLL[0], aLL[1]), bv = lonLatToVec(bLL[0], bLL[1]);
      const progC = Math.min(1, prog);
      const dashOff = dashBase !== null ? dashBase : phase * 26;
      const lw = Math.max(1.2, 2.5 + wAdj);

      ctx.save();
      ctx.lineCap = 'round';
      ctx.strokeStyle = color;
      // Subtle solid under-track so path stays legible across continents
      ctx.setLineDash([]);
      ctx.lineWidth = lw;
      ctx.globalAlpha = showEnv ? 0.28 : 0.22;
      traceArc(av, bv, 0, progC, 48);

      // Animated growing dashed trail behind the flying envelope
      ctx.setLineDash(showEnv ? [7.5, 6.5] : [4.5, 6]);
      ctx.lineDashOffset = -dashOff;
      ctx.lineWidth = showEnv ? Math.max(1.4, lw - 0.1) : Math.max(1.0, 1.5 + wAdj);
      ctx.globalAlpha = showEnv ? 0.9 : 0.54;
      traceArc(av, bv, 0, progC, 48);

      // Solid wake + graduated motion dots directly behind each courier envelope
      ctx.setLineDash([]);
      if (showEnv && progC > 0.06) {
        const wakeStart = Math.max(0, progC - 0.15);
        ctx.lineWidth = lw + 0.3;
        ctx.globalAlpha = 0.85;
        traceArc(av, bv, wakeStart, progC, 12);
        [0.08, 0.135, 0.19].forEach((lag, idx) => {
          const dt = progC - lag;
          if (dt <= 0.02) return;
          const [dx, dy, dz] = evalArcPoint(av, bv, dt, cx, cy, R, cosLat0, sinLat0, cosLam0, sinLam0);
          if (dz > -0.12) {
            ctx.beginPath(); ctx.arc(dx, dy, 2.9 - idx * 0.55, 0, Math.PI * 2);
            ctx.fillStyle = idx === 0 ? pal.envFlap : color;
            ctx.globalAlpha = 0.82 - idx * 0.18; ctx.fill();
          }
        });
      }
      ctx.globalAlpha = 1;

      const [ax, ay, az] = projectVec(av, cosLat0, sinLat0, cosLam0, sinLam0, 1);
      if (az > 0) {
        ctx.beginPath(); ctx.arc(cx + ax * R, cy + ay * R, 4.5, 0, Math.PI * 2);
        ctx.fillStyle = pal.pinA; ctx.fill();
        ctx.strokeStyle = pal.envPaper; ctx.lineWidth = 1.0; ctx.stroke();
      }
      const [bx, by, bz] = projectVec(bv, cosLat0, sinLat0, cosLam0, sinLam0, 1);
      const ringIn = Math.max(0, Math.min(1, (progC - 0.35) / 0.20));
      if (showEnv && bz > 0 && ringIn > 0.01) {
        ctx.beginPath(); ctx.arc(cx + bx * R, cy + by * R, 7.8 + 1.6 * Math.sin(phase * Math.PI * 2), 0, Math.PI * 2);
        ctx.strokeStyle = pal.pinB; ctx.globalAlpha = 0.38 * ringIn; ctx.lineWidth = 1.25; ctx.stroke();
        ctx.globalAlpha = 1;
      }
      const dotIn = Math.max(0, Math.min(1, (progC - 0.80) / 0.16));
      if (dotIn > 0.01 && bz > 0) {
        ctx.globalAlpha = dotIn;
        ctx.beginPath(); ctx.arc(cx + bx * R, cy + by * R, 5.5 * (0.4 + 0.6 * dotIn), 0, Math.PI * 2);
        ctx.fillStyle = pal.pinB; ctx.fill();
        ctx.strokeStyle = pal.envPaper; ctx.lineWidth = 1.1; ctx.stroke();
        ctx.globalAlpha = 1;
      }
      ctx.restore();

      if (showEnv) {
        const [hx, hy, hz] = evalArcPoint(av, bv, progC, cx, cy, R, cosLat0, sinLat0, cosLam0, sinLam0);
        if (hz > -0.12) {
          const ang = evalArcTangent(av, bv, progC, cx, cy, R, cosLat0, sinLat0, cosLam0, sinLam0);
          envelopes.push([hx, hy, hz, ang, zoomEnv * sizeMult, phase, color, sealColor]);
        }
      }
    };

    if (state.arcProgress > 0.01) {
      drawArc(originCity, targetCity, state.arcProgress, pal.arcSingle, 0.5, true, state.arcProgress * 3, pal.sealSingle, 1.16);
      const aMeta = this.cityMeta.get(originCity);
      const bMeta = this.cityMeta.get(targetCity);
      if (aMeta && labelFade > 0.04) {
        const [ax, ay, az] = this.projectCity(originCity, state.lon, state.lat, state.radiusScale || 1);
        if (az > 0.08) labels.push([ax, ay, aMeta.city, labelFade * Math.min(1, az * 3), false]);
      }
      if (bMeta && labelFade > 0.04 && state.arcProgress > 0.25) {
        const [bx, by, bz] = this.projectCity(targetCity, state.lon, state.lat, state.radiusScale || 1);
        if (bz > 0.08) labels.push([bx, by, bMeta.city, labelFade * Math.min(1, (state.arcProgress - 0.25) * 2.5) * Math.min(1, bz * 3), true]);
      }
    } else if ((state.envReveal || 0) > 0.01) {
      const er = Math.max(0, Math.min(1, state.envReveal));
      const aLL = cityLL(originCity) || GLOBE_CITIES.nyc;
      const bLL = cityLL(targetCity) || GLOBE_CITIES.tokyo;
      const av = lonLatToVec(aLL[0], aLL[1]), bv = lonLatToVec(bLL[0], bLL[1]);
      const [hx, hy, hz] = evalArcPoint(av, bv, 0, cx, cy, R, cosLat0, sinLat0, cosLam0, sinLam0);
      if (hz > -0.12) {
        const ang = evalArcTangent(av, bv, 0, cx, cy, R, cosLat0, sinLat0, cosLam0, sinLam0);
        envelopes.push([hx, hy, hz, ang, zoomEnv * (0.28 + 0.88 * er), er * 0.5, pal.arcSingle, pal.sealSingle]);
      }
      const aMeta = this.cityMeta.get(originCity);
      if (aMeta && labelFade > 0.04) {
        const [ax, ay, az] = this.projectCity(originCity, state.lon, state.lat, state.radiusScale || 1);
        if (az > 0.08) labels.push([ax, ay, aMeta.city, labelFade * er, false]);
      }
    }
    const gf = state.groupFanout || 0;
    if (gf > 0.01) {
      const ex = state.extraLines || 0;
      const extraList = Array.isArray(state.extraArcPairs) && state.extraArcPairs.length ? state.extraArcPairs : EXTRA_LINES;
      if (ex > 0.01) {
        extraList.forEach(([a, b], i) => {
          drawArc(a, b, Math.max(0, Math.min(1, (ex - i * 0.045) / 0.42)), pal.arcGroup, -0.9, false, ex * 2 + i * 0.3);
        });
      }
      const origin = (state.groupOrigin && cityLL(state.groupOrigin)) ? state.groupOrigin : originCity;
      const baseTargets = Array.isArray(state.groupTargets) && state.groupTargets.length
        ? state.groupTargets
        : (origin === 'nyc' ? GROUP_TARGETS : ['madrid', originCity, 'cairo', 'nairobi', 'rio']);
      const fanTargets = baseTargets.filter((c) => c !== origin && cityLL(c));
      fanTargets.forEach((city, i) => {
        const isEven = i % 2 === 0;
        drawArc(
          origin, city, Math.max(0, Math.min(1, (gf - i * 0.06) / 0.62)),
          isEven ? pal.arcSingle : pal.arcGroup, 0.6, true, gf * 4 + i * 0.22,
          isEven ? pal.sealSingle : pal.sealGroup, 0.9,
        );
      });
      if (labelFade > 0.04) {
        const showIds = [origin, state.diveCity || 'madrid', originCity];
        const seenLbl = new Set();
        showIds.forEach((cid, idx) => {
          if (!cid || seenLbl.has(cid)) return;
          seenLbl.add(cid);
          const meta = this.cityMeta.get(cid);
          if (!meta) return;
          const [lx, ly, lz] = this.projectCity(cid, state.lon, state.lat, state.radiusScale || 1);
          if (lz > 0.1) labels.push([lx, ly, meta.city, labelFade * Math.min(1, gf * 2) * Math.min(1, lz * 3), idx > 0]);
        });
      }
    }
    // Render courier envelopes, city labels, clouds & 30° iso city-grid layers, then keep origin pin sharp on top
    envelopes.forEach(([px, py, z, ang, sc, ph, arcCol, sealCol]) => {
      drawCourierEnvelope(ctx, px, py, z, ang, sc, ph, pal, arcCol, sealCol);
    });
    labels.forEach(([lx, ly, txt, al, isDest]) => drawCityLabel(ctx, lx, ly, txt, pal, al, isDest));
    const ascentT = state.ascentT || 0;
    const diveT = state.diveT || 0;
    const atmT = Math.max(diveT, ascentT);
    const isAsc = ascentT > diveT;
    if (atmT > 0.04) {
      // Lock pulsing target rings & 30° street grid to the actual projected city coordinates (never drifting into empty ocean!).
      const focusCity = isAsc
        ? ((state.groupOrigin && cityLL(state.groupOrigin)) ? state.groupOrigin : originCity)
        : (state.diveCity || targetCity);
      const [fx, fy, fz] = this.projectCity(focusCity, state.lon, state.lat, state.radiusScale || 1);
      const rx = fz > 0 ? fx : cx;
      const ry = fz > 0 ? fy : cy;
      drawDescentLayers(ctx, w, h, rx, ry, atmT, pal, isAsc);
    }
    if (ascentT > 0.04 && !(state.arcProgress > 0.01) && !(state.envReveal > 0.01) && gf <= 0.01) {
      const pinCity = (state.groupOrigin && cityLL(state.groupOrigin)) ? state.groupOrigin : originCity;
      const pLL = cityLL(pinCity) || GLOBE_CITIES.nyc;
      const [ax, ay, az] = projectVec(lonLatToVec(pLL[0], pLL[1]), cosLat0, sinLat0, cosLam0, sinLam0, 1);
      if (az > 0) {
        ctx.beginPath(); ctx.arc(cx + ax * R, cy + ay * R, 4.5 + Math.min(1, ascentT) * 1.5, 0, Math.PI * 2);
        ctx.fillStyle = pal.pinA; ctx.fill(); ctx.strokeStyle = pal.envPaper; ctx.lineWidth = 1.2; ctx.stroke();
      }
    }
  }
}
