/* Real Natural Earth 110m orthographic spherical globe — precomputed 3D Float32Array rings, culling & batched strokes for 60fps on low-spec hardware */
import { drawDescentLayers } from './globe-descent.js?v=88b0ebca6582';
import { FALLBACK_HUBS } from './globe-routes.js?v=99ae7c63bc28';

const DEG = Math.PI / 180;
const LOW_SPEC = typeof navigator !== 'undefined' && (navigator.hardwareConcurrency || 4) <= 4;

function lonLatToVec(lon, lat) {
  const phi = lat * DEG, lam = lon * DEG, cp = Math.cos(phi);
  return [cp * Math.cos(lam), Math.sin(phi), cp * Math.sin(lam)];
}
function projectPoint(lon, lat, cosLat0, sinLat0, lam0) {
  const phi = lat * DEG, dLam = lon * DEG - lam0, cosPhi = Math.cos(phi), sinPhi = Math.sin(phi);
  return [cosPhi * Math.sin(dLam), -(cosLat0 * sinPhi - sinLat0 * cosPhi * Math.cos(dLam)), sinLat0 * sinPhi + cosLat0 * cosPhi * Math.cos(dLam)];
}
function projectVec(v, cosLat0, sinLat0, cosLam0, sinLam0, lift = 1) {
  const rx = v[0] * cosLam0 + v[2] * sinLam0, rz = -v[0] * sinLam0 + v[2] * cosLam0, ry = v[1];
  return [rz * lift, -(cosLat0 * ry - sinLat0 * rx) * lift, sinLat0 * ry + cosLat0 * rx];
}
function evalArcFast(av, bv, theta, invSin, t, cx, cy, R, cosLat0, sinLat0, cosLam0, sinLam0) {
  const tt = t < 0 ? 0 : t > 1 ? 1 : t;
  let vx = av[0], vy = av[1], vz = av[2];
  if (theta >= 1e-4) {
    const w0 = Math.sin((1 - tt) * theta) * invSin, w1 = Math.sin(tt * theta) * invSin;
    vx = w0 * av[0] + w1 * bv[0]; vy = w0 * av[1] + w1 * bv[1]; vz = w0 * av[2] + w1 * bv[2];
  }
  const lift = 1 + Math.sin(tt * Math.PI) * 0.062, rx = vx * cosLam0 + vz * sinLam0, rz = -vx * sinLam0 + vz * cosLam0;
  return [cx + rz * lift * R, cy - (cosLat0 * vy - sinLat0 * rx) * lift * R, sinLat0 * vy + cosLat0 * rx];
}
function arcParams(av, bv) {
  const theta = Math.acos(Math.max(-1, Math.min(1, av[0] * bv[0] + av[1] * bv[1] + av[2] * bv[2])));
  return [theta, theta < 1e-4 ? 0 : 1 / Math.sin(theta)];
}
function evalArcTangentFast(av, bv, theta, invSin, t, cx, cy, R, cosLat0, sinLat0, cosLam0, sinLam0) {
  const [x0, y0] = evalArcFast(av, bv, theta, invSin, t - 0.008, cx, cy, R, cosLat0, sinLat0, cosLam0, sinLam0);
  const [x1, y1] = evalArcFast(av, bv, theta, invSin, t + 0.008, cx, cy, R, cosLat0, sinLat0, cosLam0, sinLam0);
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

function drawCourierEnvelope(ctx, px, py, z, angleRad, scale, pulsePhase, pal, arcColor, sealColor, alpha = 1) {
  if (alpha <= 0.01) return;
  const pulse = 1 + 0.065 * Math.sin(pulsePhase * Math.PI * 2);
  const haloPulse = 1 + 0.24 * Math.sin(pulsePhase * Math.PI * 2);
  let drawAngle = angleRad;
  if (drawAngle > Math.PI * 0.5) drawAngle -= Math.PI;
  else if (drawAngle < -Math.PI * 0.5) drawAngle += Math.PI;

  ctx.save();
  ctx.translate(px, py);
  ctx.beginPath(); ctx.arc(0, 0, 17.5 * scale * haloPulse, 0, Math.PI * 2);
  ctx.fillStyle = arcColor; ctx.globalAlpha = 0.16 * alpha; ctx.fill();
  ctx.globalAlpha = 0.44 * alpha; ctx.setLineDash([2.5, 3.2]);
  ctx.strokeStyle = arcColor; ctx.lineWidth = 1.0;
  ctx.beginPath(); ctx.arc(0, 0, 15.8 * scale * (0.96 + 0.06 * pulse), 0, Math.PI * 2); ctx.stroke();
  ctx.setLineDash([]); ctx.globalAlpha = alpha;

  ctx.rotate(drawAngle);
  const depthScale = 0.88 + 0.16 * Math.max(0, Math.min(1, z));
  ctx.scale(scale * depthScale * pulse, scale * depthScale * pulse);

  const hw = 12, hh = 8;
  roundRectPath(ctx, -hw + 1.5, -hh + 1.9, hw * 2, hh * 2, 2.5);
  ctx.fillStyle = pal.envShadow; ctx.fill();
  roundRectPath(ctx, -hw, -hh, hw * 2, hh * 2, 2.5);
  ctx.fillStyle = pal.envPaper; ctx.fill();

  ctx.beginPath(); ctx.moveTo(-hw + 1, hh - 0.8); ctx.lineTo(0, -0.5); ctx.lineTo(hw - 1, hh - 0.8); ctx.closePath();
  ctx.fillStyle = pal.envFold; ctx.fill();
  ctx.beginPath(); ctx.moveTo(-hw + 1.2, hh - 1.1); ctx.lineTo(-2.6, 0.2); ctx.moveTo(hw - 1.2, hh - 1.1); ctx.lineTo(2.6, 0.2);
  ctx.strokeStyle = pal.envCrease; ctx.lineWidth = 0.85; ctx.lineCap = 'round'; ctx.stroke();
  roundRectPath(ctx, -hw, -hh, hw * 2, hh * 2, 2.5);
  ctx.strokeStyle = pal.envInk; ctx.lineWidth = 1.35; ctx.stroke();

  ctx.beginPath(); ctx.moveTo(-hw + 0.9, -hh + 0.9); ctx.lineTo(hw - 0.9, -hh + 0.9); ctx.lineTo(0, 2.0); ctx.closePath();
  ctx.fillStyle = pal.envFlap; ctx.fill();
  ctx.beginPath(); ctx.moveTo(-hw + 2.4, -hh + 1.45); ctx.lineTo(hw - 2.4, -hh + 1.45);
  ctx.lineTo(hw - 4.4, -hh + 3.2); ctx.lineTo(-hw + 4.4, -hh + 3.2); ctx.closePath();
  ctx.fillStyle = pal.envFlapLit; ctx.fill();
  ctx.beginPath(); ctx.moveTo(-hw + 0.8, -hh + 1.0); ctx.lineTo(0, 2.1); ctx.lineTo(hw - 0.8, -hh + 1.0);
  ctx.strokeStyle = pal.envInk; ctx.lineWidth = 1.15; ctx.lineJoin = 'round'; ctx.stroke();

  const sy = 1.3;
  ctx.beginPath(); ctx.arc(0.5, sy + 0.8, 4.7, 0, Math.PI * 2); ctx.fillStyle = pal.envShadow; ctx.fill();
  ctx.beginPath(); ctx.arc(0, sy, 4.7, 0, Math.PI * 2);
  ctx.fillStyle = sealColor; ctx.fill(); ctx.strokeStyle = pal.envInk; ctx.lineWidth = 1.0; ctx.stroke();

  ctx.beginPath(); ctx.arc(0, sy - 0.5, 1.55, Math.PI, 0, false);
  ctx.strokeStyle = pal.envPaper; ctx.lineWidth = 1.1; ctx.lineCap = 'round'; ctx.stroke();
  roundRectPath(ctx, -2.3, sy - 0.5, 4.6, 3.6, 0.8);
  ctx.fillStyle = pal.lockBody; ctx.fill(); ctx.strokeStyle = pal.envInk; ctx.lineWidth = 0.72; ctx.stroke();
  ctx.beginPath(); ctx.arc(0, sy + 1.05, 0.65, 0, Math.PI * 2); ctx.fillStyle = pal.envInk; ctx.fill();
  ctx.beginPath(); ctx.arc(-2.5, sy - 2.3, 0.68, 0, Math.PI * 2);
  ctx.fillStyle = pal.lockGlint; ctx.globalAlpha = 0.9 * alpha; ctx.fill();
  ctx.restore();
}

function buildGraticule() {
  const lines = [];
  for (let lon = -150; lon <= 180; lon += 30) {
    const pts = [];
    for (let lat = -84; lat <= 84; lat += 12) {
      const v = lonLatToVec(lon, lat);
      pts.push(v[0], v[1], v[2]);
    }
    lines.push(new Float32Array(pts));
  }
  for (let lat = -60; lat <= 60; lat += 30) {
    const pts = [];
    for (let lon = -180; lon <= 180; lon += 10) {
      const v = lonLatToVec(lon, lat);
      pts.push(v[0], v[1], v[2]);
    }
    lines.push(new Float32Array(pts));
  }
  return lines;
}

const GRATICULE_LINES = buildGraticule();

function bakeCountries(rawCountries) {
  return rawCountries.map((c, ci) => {
    const rings = [];
    let sx = 0, sy = 0, sz = 0, count = 0;
    for (let pi = 0; pi < c.p.length; pi += 1) {
      const poly = c.p[pi];
      for (let ri = 0; ri < poly.length; ri += 1) {
        const ring = poly[ri];
        const n = ring.length >> 1;
        const arr = new Float32Array(n * 3);
        for (let k = 0, j = 0; k < ring.length; k += 2, j += 3) {
          const phi = ring[k + 1] * DEG;
          const lam = ring[k] * DEG;
          const cp = Math.cos(phi);
          const vx = cp * Math.cos(lam);
          const vy = Math.sin(phi);
          const vz = cp * Math.sin(lam);
          arr[j] = vx; arr[j + 1] = vy; arr[j + 2] = vz;
          sx += vx; sy += vy; sz += vz; count += 1;
        }
        rings.push(arr);
      }
    }
    const len = Math.hypot(sx, sy, sz) || 1;
    const bx = sx / len, by = sy / len, bz = sz / len;
    let minDot = 1;
    for (let r = 0; r < rings.length; r += 1) {
      const a = rings[r];
      for (let j = 0; j < a.length; j += 3) {
        const d = a[j] * bx + a[j + 1] * by + a[j + 2] * bz;
        if (d < minDot) minDot = d;
      }
    }
    const boundAng = Math.acos(Math.max(-1, Math.min(1, minDot)));
    const sinBound = Math.min(1, Math.sin(Math.min(Math.PI * 0.5, boundAng + 0.08)));
    return {
      h: c.h || 0,
      stagger: (((ci * 17) % 100) / 100) * 0.65,
      rings,
      bx, by, bz,
      sinBound,
      fullSphere: boundAng > 1.2,
    };
  });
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
    this.cityVecs = Object.fromEntries(Object.entries(GLOBE_CITIES).map(([k, ll]) => [k, lonLatToVec(ll[0], ll[1])]));
    this.cityMeta = new Map(FALLBACK_HUBS.map((h) => [h.id, h]));
    this.ready = false;
    this.dpr = Math.min(LOW_SPEC ? 1.0 : 1.5, window.devicePixelRatio || 1);
    this._maxDpr = LOW_SPEC ? 1.0 : 1.5;
    this._slowFrames = 0;
    this.vw = 1280;
    this.vh = 720;
    this.dark = window.matchMedia?.('(prefers-color-scheme: dark)').matches || false;
    this.dataUrl = dataUrl;
    this.hubsUrl = hubsUrl;
    this._lastSig = '';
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
        this.countries = bakeCountries(json.c || []);
        this.ready = true;
        this._lastSig = '';
      }
      if (hResp?.ok) {
        const hJson = await hResp.json();
        if (Array.isArray(hJson?.hubs) && hJson.hubs.length) {
          this.hubs = hJson.hubs;
          this.cities = {};
          this.cityVecs = {};
          this.cityMeta = new Map();
          hJson.hubs.forEach((h) => {
            this.cities[h.id] = [h.lon, h.lat];
            this.cityVecs[h.id] = lonLatToVec(h.lon, h.lat);
            this.cityMeta.set(h.id, h);
          });
        }
      }
    } catch { this.ready = false; }
  }

  resize(w, h) {
    if (!this.canvas || !this.ctx) return;
    const dpr = Math.min(this._maxDpr || 1.5, window.devicePixelRatio || 1);
    this.dpr = dpr;
    this.vw = Math.max(300, Math.round(w));
    this.vh = Math.max(300, Math.round(h));
    this.canvas.width = Math.round(this.vw * dpr);
    this.canvas.height = Math.round(this.vh * dpr);
    this.canvas.style.width = `${this.vw}px`;
    this.canvas.style.height = `${this.vh}px`;
    this.ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    this._lastSig = '';
  }

  setDark(isDark) { this.dark = Boolean(isDark); this._lastSig = ''; }

  isPortraitMobile() {
    return this.vw <= 768 && this.vh > this.vw;
  }

  centerY() {
    if (this.isPortraitMobile()) return this.vh * 0.545;
    return this.vh * (this.vh <= 780 ? 0.56 : 0.585);
  }

  baseRadius() {
    if (this.isPortraitMobile()) return Math.min(this.vw * 0.435, this.vh * 0.285);
    const pad = this.vh <= 780 ? 190 : 210;
    return Math.min(this.vw * 0.275, Math.max(110, this.vh - pad) * 0.375);
  }

  cityVec(name) {
    if (this.cityVecs[name]) return this.cityVecs[name];
    const ll = this.cities[name] || GLOBE_CITIES[name];
    if (!ll) return null;
    const v = lonLatToVec(ll[0], ll[1]);
    this.cityVecs[name] = v;
    return v;
  }

  projectCity(cityName, lon, lat, radiusScale = 1) {
    const ll = this.cities[cityName] || GLOBE_CITIES[cityName];
    if (!ll) return [this.vw * 0.5, this.centerY(), 1];
    const R = this.baseRadius() * radiusScale;
    const lam0 = lon * DEG;
    const phi0 = lat * DEG;
    const [x, y, z] = projectPoint(ll[0], ll[1], Math.cos(phi0), Math.sin(phi0), lam0);
    return [this.vw * 0.5 + x * R, this.centerY() + y * R, z];
  }

  projectArcPoint(fromName, toName, t, lon, lat, radiusScale = 1) {
    const cx = this.vw * 0.5, cy = this.centerY();
    const av = this.cityVec(fromName), bv = this.cityVec(toName);
    if (!av || !bv) return [cx, cy, 1, 0];
    const tt = Math.max(0, Math.min(1, t));
    const R = this.baseRadius() * radiusScale;
    const lam0 = lon * DEG, phi0 = lat * DEG;
    const cosLat0 = Math.cos(phi0), sinLat0 = Math.sin(phi0);
    const cosLam0 = Math.cos(lam0), sinLam0 = Math.sin(lam0);
    const [theta, invSin] = arcParams(av, bv);
    const [px, py, z] = evalArcFast(av, bv, theta, invSin, tt, cx, cy, R, cosLat0, sinLat0, cosLam0, sinLam0);
    const angleRad = evalArcTangentFast(av, bv, theta, invSin, tt, cx, cy, R, cosLat0, sinLat0, cosLam0, sinLam0);
    return [px, py, z, angleRad];
  }

  draw(state) {
    const ctx = this.ctx;
    if (!ctx) return;
    const sig = `${this.dark ? 1 : 0}|${state.lon.toFixed(3)}|${state.lat.toFixed(3)}|${(state.radiusScale || 1).toFixed(3)}|${(state.highlightWave || 0).toFixed(3)}|${(state.arcProgress || 0).toFixed(3)}|${(state.envReveal || 0).toFixed(3)}|${(state.groupFanout || 0).toFixed(3)}|${(state.extraLines || 0).toFixed(3)}|${(state.diveT || 0).toFixed(3)}|${(state.ascentT || 0).toFixed(3)}|${state.originCity}|${state.targetCity}`;
    if (sig === this._lastSig) return;
    this._lastSig = sig;
    const tDraw0 = performance.now();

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

    const diag = Math.hypot(w, h);
    const fullBleed = R > diag * 1.15;
    if (!fullBleed) ctx.clearRect(0, 0, w, h);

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

    // Single batched graticule stroke using precomputed 3D vectors
    const gAlpha = Math.max(0, Math.min(1, 1 - (R - diag * 0.72) / (diag * 0.88)));
    if (gAlpha > 0.02) {
      ctx.save();
      ctx.globalAlpha = gAlpha;
      ctx.strokeStyle = pal.graticule;
      ctx.lineWidth = 1;
      ctx.beginPath();
      for (let li = 0; li < GRATICULE_LINES.length; li += 1) {
        const pts = GRATICULE_LINES[li];
        let pen = false;
        for (let j = 0; j < pts.length; j += 3) {
          const vx = pts[j], vy = pts[j + 1], vz = pts[j + 2];
          const rx = vx * cosLam0 + vz * sinLam0;
          const z = sinLat0 * vy + cosLat0 * rx;
          if (z > 0) {
            const px = cx + (-vx * sinLam0 + vz * cosLam0) * R;
            const py = cy - (cosLat0 * vy - sinLat0 * rx) * R;
            if (!pen) { ctx.moveTo(px, py); pen = true; } else ctx.lineTo(px, py);
          } else pen = false;
        }
      }
      ctx.stroke();
      ctx.restore();
    }

    // Batched & culled Natural Earth 110m countries (4 fill buckets + 1 combined stroke instead of 354 flushes)
    const buckets = [new Path2D(), new Path2D(), new Path2D(), new Path2D()];
    const strokePath = new Path2D();
    const bucketHas = [false, false, false, false];
    const padX = w * 0.5 + 32;
    const padY = h * 0.5 + 32;
    for (let ci = 0; ci < this.countries.length; ci += 1) {
      const c = this.countries[ci];
      if (!c.fullSphere) {
        const brx = c.bx * cosLam0 + c.bz * sinLam0;
        const bz = sinLat0 * c.by + cosLat0 * brx;
        if (bz < -c.sinBound - 0.12) continue;
        if (R > diag * 0.7) {
          const bpx = (-c.bx * sinLam0 + c.bz * cosLam0) * R;
          const bpy = -(cosLat0 * c.by - sinLat0 * brx) * R;
          const bRad = c.sinBound * R + 48;
          if (Math.abs(bpx) - bRad > padX || Math.abs(bpy) - bRad > padY) continue;
        }
      }
      const bIdx = (c.h > 0 && glowAmt > c.stagger) ? c.h : 0;
      const bp = buckets[bIdx];
      let vis = false;
      const rings = c.rings;
      for (let ri = 0; ri < rings.length; ri += 1) {
        const a = rings[ri];
        let started = false;
        for (let j = 0; j < a.length; j += 3) {
          const vx = a[j], vy = a[j + 1], vz = a[j + 2];
          const rx = vx * cosLam0 + vz * sinLam0;
          const z = sinLat0 * vy + cosLat0 * rx;
          if (z < -0.1) { started = false; continue; }
          vis = true;
          const px = cx + (-vx * sinLam0 + vz * cosLam0) * R;
          const py = cy - (cosLat0 * vy - sinLat0 * rx) * R;
          if (!started) { bp.moveTo(px, py); strokePath.moveTo(px, py); started = true; }
          else { bp.lineTo(px, py); strokePath.lineTo(px, py); }
        }
        if (started) { bp.closePath(); strokePath.closePath(); }
      }
      if (vis) bucketHas[bIdx] = true;
    }
    const bucketColors = [pal.land, pal.hl[1], pal.hl[2], pal.hl[3]];
    for (let bi = 0; bi < 4; bi += 1) {
      if (bucketHas[bi]) { ctx.fillStyle = bucketColors[bi]; ctx.fill(buckets[bi]); }
    }
    if (bucketHas[0] || bucketHas[1] || bucketHas[2] || bucketHas[3]) {
      ctx.lineWidth = 0.85;
      ctx.strokeStyle = pal.landStroke;
      ctx.stroke(strokePath);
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

    const buildArcPath = (av, bv, theta, invSin, tStart, tEnd, steps) => {
      const path = new Path2D();
      let pen = false;
      for (let i = 0; i <= steps; i += 1) {
        const t = tStart + (tEnd - tStart) * (i / steps);
        const [px, py, z] = evalArcFast(av, bv, theta, invSin, t, cx, cy, R, cosLat0, sinLat0, cosLam0, sinLam0);
        if (z > -0.15) {
          if (!pen) { path.moveTo(px, py); pen = true; }
          else path.lineTo(px, py);
        } else pen = false;
      }
      return path;
    };

    const originCity = state.originCity || 'nyc';
    const targetCity = state.targetCity || 'tokyo';

    const drawArc = (fromName, toName, prog, color, wAdj = 0, showEnv = true, phase = 0, sealColor = pal.sealSingle, sizeMult = 1) => {
      if (prog <= 0.005) return;
      const av = this.cityVec(fromName), bv = this.cityVec(toName);
      if (!av || !bv) return;
      const [theta, invSin] = arcParams(av, bv);
      const progC = Math.min(1, prog);
      const dashOff = dashBase !== null ? dashBase : phase * 26;
      const lw = Math.max(1.2, 2.5 + wAdj);
      const arcPath = buildArcPath(av, bv, theta, invSin, 0, progC, showEnv ? 32 : 20);

      ctx.save();
      ctx.lineCap = 'round';
      ctx.strokeStyle = color;
      ctx.setLineDash([]);
      ctx.lineWidth = lw;
      ctx.globalAlpha = showEnv ? 0.28 : 0.22;
      ctx.stroke(arcPath);

      ctx.setLineDash(showEnv ? [7.5, 6.5] : [4.5, 6]);
      ctx.lineDashOffset = -dashOff;
      ctx.lineWidth = showEnv ? Math.max(1.4, lw - 0.1) : Math.max(1.0, 1.5 + wAdj);
      ctx.globalAlpha = showEnv ? 0.9 : 0.54;
      ctx.stroke(arcPath);

      ctx.setLineDash([]);
      if (showEnv && progC > 0.06) {
        const wakeStart = Math.max(0, progC - 0.15);
        ctx.lineWidth = lw + 0.3;
        ctx.globalAlpha = 0.85;
        ctx.stroke(buildArcPath(av, bv, theta, invSin, wakeStart, progC, 10));
        [0.08, 0.135, 0.19].forEach((lag, idx) => {
          const dt = progC - lag;
          if (dt <= 0.02) return;
          const [dx, dy, dz] = evalArcFast(av, bv, theta, invSin, dt, cx, cy, R, cosLat0, sinLat0, cosLam0, sinLam0);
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
        const [hx, hy, hz] = evalArcFast(av, bv, theta, invSin, progC, cx, cy, R, cosLat0, sinLat0, cosLam0, sinLam0);
        if (hz > -0.12) {
          const ang = evalArcTangentFast(av, bv, theta, invSin, progC, cx, cy, R, cosLat0, sinLat0, cosLam0, sinLam0);
          const envIn = sizeMult < 1 ? Math.min(1, progC / 0.14) : 1;
          envelopes.push([hx, hy, hz, ang, zoomEnv * sizeMult * (0.28 + 0.72 * envIn), phase, color, sealColor, envIn]);
        }
      }
    };

    if (state.arcProgress > 0.01) {
      drawArc(originCity, targetCity, state.arcProgress, pal.arcSingle, 0.5, true, state.arcProgress * 3, pal.sealSingle, 1.16);
    } else if ((state.envReveal || 0) > 0.01) {
      const er = Math.max(0, Math.min(1, state.envReveal));
      const av = this.cityVec(originCity) || this.cityVec('nyc');
      const bv = this.cityVec(targetCity) || this.cityVec('tokyo');
      if (av && bv) {
        const [theta, invSin] = arcParams(av, bv);
        const [hx, hy, hz] = evalArcFast(av, bv, theta, invSin, 0, cx, cy, R, cosLat0, sinLat0, cosLam0, sinLam0);
        if (hz > -0.12) {
          const ang = evalArcTangentFast(av, bv, theta, invSin, 0, cx, cy, R, cosLat0, sinLat0, cosLam0, sinLam0);
          envelopes.push([hx, hy, hz, ang, zoomEnv * (0.28 + 0.88 * er), er * 0.5, pal.arcSingle, pal.sealSingle, Math.min(1, er * 2.2)]);
        }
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
      const origin = (state.groupOrigin && this.cityVec(state.groupOrigin)) ? state.groupOrigin : originCity;
      const baseTargets = Array.isArray(state.groupTargets) && state.groupTargets.length
        ? state.groupTargets
        : (origin === 'nyc' ? GROUP_TARGETS : ['madrid', originCity, 'cairo', 'nairobi', 'rio']);
      const fanTargets = baseTargets.filter((c) => c !== origin && this.cityVec(c));
      fanTargets.forEach((city, i) => {
        const isEven = i % 2 === 0;
        drawArc(
          origin, city, Math.max(0, Math.min(1, (gf - i * 0.06) / 0.62)),
          isEven ? pal.arcSingle : pal.arcGroup, 0.6, true, gf * 4 + i * 0.22,
          isEven ? pal.sealSingle : pal.sealGroup, 0.9,
        );
      });
    }
    envelopes.forEach(([px, py, z, ang, sc, ph, arcCol, sealCol, al]) => {
      drawCourierEnvelope(ctx, px, py, z, ang, sc, ph, pal, arcCol, sealCol, al);
    });
    const ascentT = state.ascentT || 0;
    const diveT = state.diveT || 0;
    const atmT = Math.max(diveT, ascentT);
    const isAsc = ascentT > diveT;
    if (atmT > 0.04) {
      const focusCity = isAsc
        ? ((state.groupOrigin && this.cityVec(state.groupOrigin)) ? state.groupOrigin : originCity)
        : (state.diveCity || targetCity);
      const [fx, fy, fz] = this.projectCity(focusCity, state.lon, state.lat, state.radiusScale || 1);
      const rx = fz > 0 ? fx : cx;
      const ry = fz > 0 ? fy : cy;
      drawDescentLayers(ctx, w, h, rx, ry, atmT, pal, isAsc);
    }
    if ((ascentT > 0.04 || (state.envReveal || 0) > 0.01) && !(state.arcProgress > 0.01) && gf <= 0.01) {
      const pinCity = (state.groupOrigin && this.cityVec(state.groupOrigin)) ? state.groupOrigin : originCity;
      const pv = this.cityVec(pinCity) || this.cityVec('nyc');
      if (pv) {
        const [ax, ay, az] = projectVec(pv, cosLat0, sinLat0, cosLam0, sinLam0, 1);
        if (az > 0) {
          const pinAlpha = Math.min(1, Math.max(ascentT / 0.14, (state.envReveal || 0) * 2.5));
          ctx.save();
          ctx.globalAlpha = pinAlpha;
          ctx.beginPath(); ctx.arc(cx + ax * R, cy + ay * R, 4.5 + Math.min(1, ascentT) * 1.5, 0, Math.PI * 2);
          ctx.fillStyle = pal.pinA; ctx.fill(); ctx.strokeStyle = pal.envPaper; ctx.lineWidth = 1.2; ctx.stroke();
          ctx.restore();
        }
      }
    }
    if (this._maxDpr > 1.0) {
      if (performance.now() - tDraw0 > 12) {
        this._slowFrames += 1;
        if (this._slowFrames >= 4) { this._maxDpr = 1.0; this.resize(this.vw, this.vh); }
      } else if (this._slowFrames > 0) {
        this._slowFrames -= 1;
      }
    }
  }
}
