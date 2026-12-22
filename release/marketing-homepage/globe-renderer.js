/* Real Natural Earth 110m orthographic spherical globe with zoom + exact city projection */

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

const PALETTES = {
  light: {
    ocean: '#EFE4CC',
    oceanRim: '#2E1D2C',
    graticule: 'rgba(46, 29, 44, 0.10)',
    land: '#E1D3B9',
    landStroke: 'rgba(46, 29, 44, 0.34)',
    hl: ['', '#F5CC6B', '#C9DEC0', '#EEAE9B'],
    arcSingle: '#8D3652',
    arcGroup: '#2E6F53',
    pulseBg: '#2E6F53',
    pulseFg: '#FFF8ED',
    pinA: '#8D3652',
    pinB: '#2E6F53',
    glow: 'rgba(245, 204, 107, 0.30)',
  },
  dark: {
    ocean: '#281F29',
    oceanRim: '#F5CC6B',
    graticule: 'rgba(247, 236, 224, 0.09)',
    land: '#3A2E3C',
    landStroke: 'rgba(247, 236, 224, 0.25)',
    hl: ['', '#E6BC5A', '#4D8067', '#CF8C78'],
    arcSingle: '#F49AAE',
    arcGroup: '#73C59E',
    pulseBg: '#73C59E',
    pulseFg: '#1B141C',
    pinA: '#F49AAE',
    pinB: '#73C59E',
    glow: 'rgba(245, 204, 107, 0.24)',
  },
};

export const GLOBE_CITIES = {
  nyc: [-74.0, 40.7],
  tokyo: [139.7, 35.7],
  madrid: [-3.7, 40.4],
  paris: [2.35, 48.86],
  cairo: [31.24, 30.04],
  nairobi: [36.82, -1.29],
  rio: [-43.17, -22.9],
  london: [-0.12, 51.5],
  berlin: [13.4, 52.52],
  mexico: [-99.13, 19.43],
  mumbai: [72.88, 19.08],
  sydney: [151.2, -33.87],
  seoul: [127.0, 37.56],
};

const GROUP_TARGETS = ['madrid', 'cairo', 'nairobi', 'rio', 'london'];
const EXTRA_LINES = [
  ['paris', 'tokyo'], ['nyc', 'mexico'], ['madrid', 'rio'], ['cairo', 'mumbai'],
  ['berlin', 'nairobi'], ['tokyo', 'sydney'], ['seoul', 'london'], ['mexico', 'paris'],
];

export class VipiGlobe {
  constructor(canvas, dataUrl = '/assets/world-countries.json') {
    this.canvas = canvas;
    this.ctx = canvas?.getContext('2d') || null;
    this.countries = [];
    this.ready = false;
    this.dpr = Math.min(2, window.devicePixelRatio || 1);
    this.vw = 1280;
    this.vh = 720;
    this.dark = window.matchMedia?.('(prefers-color-scheme: dark)').matches || false;
    this.dataUrl = dataUrl;
  }

  async load() {
    if (!this.canvas || !this.ctx) return;
    try {
      const resp = await fetch(this.dataUrl);
      if (!resp.ok) return;
      const json = await resp.json();
      this.countries = json.c || [];
      this.ready = true;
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

  baseRadius() {
    return Math.min(this.vw, this.vh) * 0.275;
  }

  // Returns viewport-space [x, y, z] for exact match-cut portal anchoring
  projectCity(cityName, lon, lat, radiusScale = 1) {
    const ll = GLOBE_CITIES[cityName];
    if (!ll) return [this.vw * 0.5, this.vh * 0.5, 1];
    const R = this.baseRadius() * radiusScale;
    const lam0 = lon * DEG;
    const phi0 = lat * DEG;
    const [x, y, z] = projectPoint(ll[0], ll[1], Math.cos(phi0), Math.sin(phi0), lam0);
    return [this.vw * 0.5 + x * R, this.vh * 0.48 + y * R, z];
  }

  draw(state) {
    const ctx = this.ctx;
    if (!ctx) return;
    const pal = this.dark ? PALETTES.dark : PALETTES.light;
    const w = this.vw;
    const h = this.vh;
    const cx = w * 0.5;
    const cy = h * 0.48;
    const R = this.baseRadius() * (state.radiusScale || 1);
    const lam0 = state.lon * DEG;
    const phi0 = state.lat * DEG;
    const cosLat0 = Math.cos(phi0);
    const sinLat0 = Math.sin(phi0);
    const cosLam0 = Math.cos(lam0);
    const sinLam0 = Math.sin(lam0);

    ctx.clearRect(0, 0, w, h);

    // Warm rim glow when zoomed near 1x
    const glowAmt = Math.max(0, Math.min(1, state.highlightWave || 0));
    if (glowAmt > 0.02 && (state.radiusScale || 1) < 2.2) {
      ctx.save();
      ctx.beginPath();
      ctx.arc(cx, cy, R * (1.03 + 0.02 * glowAmt), 0, Math.PI * 2);
      ctx.strokeStyle = pal.glow;
      ctx.lineWidth = Math.max(8, R * 0.068);
      ctx.stroke();
      ctx.restore();
    }

    ctx.save();
    ctx.beginPath();
    ctx.arc(cx, cy, R, 0, Math.PI * 2);
    ctx.fillStyle = pal.ocean;
    ctx.fill();
    ctx.clip();

    // Graticule meridians & parallels
    ctx.strokeStyle = pal.graticule;
    ctx.lineWidth = 1;
    for (let lon = -150; lon <= 180; lon += 30) {
      ctx.beginPath();
      let pen = false;
      for (let lat = -84; lat <= 84; lat += 6) {
        const [x, y, z] = projectPoint(lon, lat, cosLat0, sinLat0, lam0);
        if (z > 0) {
          if (!pen) { ctx.moveTo(cx + x * R, cy + y * R); pen = true; }
          else ctx.lineTo(cx + x * R, cy + y * R);
        } else pen = false;
      }
      ctx.stroke();
    }
    for (let lat = -60; lat <= 60; lat += 30) {
      ctx.beginPath();
      let pen = false;
      for (let lon = -180; lon <= 180; lon += 6) {
        const [x, y, z] = projectPoint(lon, lat, cosLat0, sinLat0, lam0);
        if (z > 0) {
          if (!pen) { ctx.moveTo(cx + x * R, cy + y * R); pen = true; }
          else ctx.lineTo(cx + x * R, cy + y * R);
        } else pen = false;
      }
      ctx.stroke();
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

    const drawArc = (fromName, toName, prog, color, wAdj = 0, showDot = true, phase = 0) => {
      if (prog <= 0.005) return;
      const aLL = GLOBE_CITIES[fromName], bLL = GLOBE_CITIES[toName];
      if (!aLL || !bLL) return;
      const av = lonLatToVec(aLL[0], aLL[1]), bv = lonLatToVec(bLL[0], bLL[1]);
      const steps = 42, maxStep = Math.floor(steps * Math.min(1, prog));
      ctx.save();
      ctx.strokeStyle = color;
      ctx.lineWidth = Math.max(1.2, 2.5 + wAdj);
      ctx.lineCap = 'round';
      ctx.beginPath();
      let pen = false, head = null;
      for (let i = 0; i <= maxStep; i += 1) {
        const t = i / steps;
        const v = slerpVec(av, bv, t);
        const lift = 1 + Math.sin(t * Math.PI) * 0.105;
        const [x, y, z] = projectVec(v, cosLat0, sinLat0, cosLam0, sinLam0, lift);
        if (z > -0.15) {
          const px = cx + x * R, py = cy + y * R;
          if (!pen) { ctx.moveTo(px, py); pen = true; }
          else ctx.lineTo(px, py);
          head = [px, py];
        } else pen = false;
      }
      ctx.stroke();
      const [ax, ay, az] = projectVec(av, cosLat0, sinLat0, cosLam0, sinLam0, 1);
      if (az > 0) { ctx.beginPath(); ctx.arc(cx + ax * R, cy + ay * R, 4.5, 0, Math.PI * 2); ctx.fillStyle = pal.pinA; ctx.fill(); }
      if (prog > 0.92) {
        const [bx, by, bz] = projectVec(bv, cosLat0, sinLat0, cosLam0, sinLam0, 1);
        if (bz > 0) { ctx.beginPath(); ctx.arc(cx + bx * R, cy + by * R, 5.5, 0, Math.PI * 2); ctx.fillStyle = pal.pinB; ctx.fill(); }
      }
      if (showDot && head) {
        const pulse = 1 + 0.35 * Math.sin(phase * Math.PI * 2);
        ctx.beginPath(); ctx.arc(head[0], head[1], 11 * pulse, 0, Math.PI * 2);
        ctx.fillStyle = color; ctx.globalAlpha = 0.25; ctx.fill(); ctx.globalAlpha = 1;
        ctx.beginPath(); ctx.arc(head[0], head[1], 5.5, 0, Math.PI * 2);
        ctx.fillStyle = pal.pulseBg; ctx.fill();
        ctx.strokeStyle = pal.pulseFg; ctx.lineWidth = 1.6; ctx.stroke();
      }
      ctx.restore();
    };

    if (state.arcProgress > 0.01) {
      drawArc('nyc', state.targetCity || 'tokyo', state.arcProgress, pal.arcSingle, 0.5, true, state.arcProgress * 3);
    }
    const gf = state.groupFanout || 0;
    if (gf > 0.01) {
      const ex = state.extraLines || 0;
      if (ex > 0.01) {
        EXTRA_LINES.forEach(([a, b], i) => {
          drawArc(a, b, Math.max(0, Math.min(1, (ex - i * 0.08) / 0.45)), pal.arcGroup, -0.9, false, ex * 2 + i * 0.3);
        });
      }
      GROUP_TARGETS.forEach((city, i) => {
        drawArc('nyc', city, Math.max(0, Math.min(1, (gf - i * 0.08) / 0.65)), i % 2 === 0 ? pal.arcSingle : pal.arcGroup, 0.6, true, gf * 4 + i * 0.22);
      });
    }
  }
}
