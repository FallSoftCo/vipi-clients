/* Real Natural Earth 110m orthographic spherical globe renderer (2x DPR <canvas>, zero deps) */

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

// Project lon/lat (degrees) onto unit sphere rotated so (centerLon, centerLat) faces viewer (+z)
function projectPoint(lon, lat, cosLat0, sinLat0, lam0) {
  const phi = lat * DEG;
  const dLam = lon * DEG - lam0;
  const cosPhi = Math.cos(phi);
  const sinPhi = Math.sin(phi);
  const cosD = Math.cos(dLam);
  const sinD = Math.sin(dLam);
  const z = sinLat0 * sinPhi + cosLat0 * cosPhi * cosD;
  const x = cosPhi * sinD;
  const y = -(cosLat0 * sinPhi - sinLat0 * cosPhi * cosD);
  return [x, y, z];
}

function projectVec(v, cosLat0, sinLat0, cosLam0, sinLam0, lift = 1) {
  // v = [x=cos(lat)cos(lon), y=sin(lat), z=cos(lat)sin(lon)]
  const rx = v[0] * cosLam0 + v[2] * sinLam0;
  const rz = -v[0] * sinLam0 + v[2] * cosLam0;
  const ry = v[1];
  const z = sinLat0 * ry + cosLat0 * rx;
  const y = -(cosLat0 * ry - sinLat0 * rx);
  return [rz * lift, y * lift, z];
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
    glow: 'rgba(245, 204, 107, 0.28)',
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
    glow: 'rgba(245, 204, 107, 0.22)',
  },
};

// Coordinates [lon, lat] for sender, recipients, and branching group lines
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
  ['paris', 'tokyo'],
  ['nyc', 'mexico'],
  ['madrid', 'rio'],
  ['cairo', 'mumbai'],
  ['berlin', 'nairobi'],
  ['tokyo', 'sydney'],
  ['seoul', 'london'],
  ['mexico', 'paris'],
];

export class VipiGlobe {
  constructor(canvas, dataUrl = '/assets/world-countries.json') {
    this.canvas = canvas;
    this.ctx = canvas?.getContext('2d') || null;
    this.countries = [];
    this.ready = false;
    this.dpr = Math.min(2, window.devicePixelRatio || 1);
    this.size = 640;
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
    } catch {
      this.ready = false;
    }
  }

  resize(px) {
    if (!this.canvas || !this.ctx) return;
    const dpr = Math.min(2, window.devicePixelRatio || 1);
    this.dpr = dpr;
    this.size = Math.max(240, Math.round(px));
    this.canvas.width = Math.round(this.size * dpr);
    this.canvas.height = Math.round(this.size * dpr);
    this.canvas.style.width = `${this.size}px`;
    this.canvas.style.height = `${this.size}px`;
    this.ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
  }

  setDark(isDark) { this.dark = Boolean(isDark); }

  // state: { lon, lat, highlightWave (0..1), arcProgress (0..1), targetCity, groupFanout (0..1), extraLines (0..1) }
  draw(state) {
    const ctx = this.ctx;
    if (!ctx) return;
    const pal = this.dark ? PALETTES.dark : PALETTES.light;
    const s = this.size;
    const cx = s * 0.5;
    const cy = s * 0.5;
    const R = s * 0.405;
    const lam0 = state.lon * DEG;
    const phi0 = state.lat * DEG;
    const cosLat0 = Math.cos(phi0);
    const sinLat0 = Math.sin(phi0);
    const cosLam0 = Math.cos(lam0);
    const sinLam0 = Math.sin(lam0);

    ctx.clearRect(0, 0, s, s);

    // Subtle soft aura around globe when countries light up
    const glowAmt = Math.max(0, Math.min(1, state.highlightWave || 0));
    if (glowAmt > 0.02) {
      ctx.save();
      ctx.beginPath();
      ctx.arc(cx, cy, R * (1.03 + 0.025 * glowAmt), 0, Math.PI * 2);
      ctx.strokeStyle = pal.glow;
      ctx.lineWidth = R * 0.06;
      ctx.stroke();
      ctx.restore();
    }

    // Ocean circle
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
    ctx.lineWidth = 0.7;
    ctx.strokeStyle = pal.landStroke;
    for (let ci = 0; ci < this.countries.length; ci += 1) {
      const c = this.countries[ci];
      const stagger = ((ci * 17) % 100) / 100;
      const lit = c.h > 0 && glowAmt > stagger * 0.65;
      ctx.fillStyle = lit ? pal.hl[c.h] : pal.land;
      ctx.beginPath();
      let anyVisible = false;
      for (let pi = 0; pi < c.p.length; pi += 1) {
        const poly = c.p[pi];
        for (let ri = 0; ri < poly.length; ri += 1) {
          const ring = poly[ri];
          let started = false;
          for (let k = 0; k < ring.length; k += 2) {
            const [x, y, z] = projectPoint(ring[k], ring[k + 1], cosLat0, sinLat0, lam0);
            if (z < -0.08) { started = false; continue; }
            anyVisible = true;
            const px = cx + x * R;
            const py = cy + y * R;
            if (!started) { ctx.moveTo(px, py); started = true; }
            else ctx.lineTo(px, py);
          }
          if (started) ctx.closePath();
        }
      }
      if (anyVisible) { ctx.fill(); ctx.stroke(); }
    }
    ctx.restore();

    // Outer crisp rim
    ctx.beginPath();
    ctx.arc(cx, cy, R, 0, Math.PI * 2);
    ctx.strokeStyle = pal.oceanRim;
    ctx.lineWidth = 2;
    ctx.stroke();

    const drawArc = (fromName, toName, prog, color, pulseWidth = 0, showDot = true, pulsePhase = 0) => {
      if (prog <= 0.005) return;
      const aLL = GLOBE_CITIES[fromName];
      const bLL = GLOBE_CITIES[toName];
      if (!aLL || !bLL) return;
      const av = lonLatToVec(aLL[0], aLL[1]);
      const bv = lonLatToVec(bLL[0], bLL[1]);
      const steps = 42;
      const maxStep = Math.floor(steps * Math.min(1, prog));
      ctx.save();
      ctx.strokeStyle = color;
      ctx.lineWidth = 2.4 + pulseWidth;
      ctx.lineCap = 'round';
      ctx.beginPath();
      let pen = false;
      let head = null;
      for (let i = 0; i <= maxStep; i += 1) {
        const t = i / steps;
        const v = slerpVec(av, bv, t);
        const lift = 1 + Math.sin(t * Math.PI) * 0.13;
        const [x, y, z] = projectVec(v, cosLat0, sinLat0, cosLam0, sinLam0, lift);
        if (z > -0.15) {
          const px = cx + x * R;
          const py = cy + y * R;
          if (!pen) { ctx.moveTo(px, py); pen = true; }
          else ctx.lineTo(px, py);
          head = [px, py];
        } else pen = false;
      }
      ctx.stroke();

      // Origin & destination surface pins when front-facing
      const [ax, ay, az] = projectVec(av, cosLat0, sinLat0, cosLam0, sinLam0, 1);
      if (az > 0) {
        ctx.beginPath();
        ctx.arc(cx + ax * R, cy + ay * R, 4.5, 0, Math.PI * 2);
        ctx.fillStyle = pal.pinA;
        ctx.fill();
      }
      if (prog > 0.92) {
        const [bx, by, bz] = projectVec(bv, cosLat0, sinLat0, cosLam0, sinLam0, 1);
        if (bz > 0) {
          ctx.beginPath();
          ctx.arc(cx + bx * R, cy + by * R, 5, 0, Math.PI * 2);
          ctx.fillStyle = pal.pinB;
          ctx.fill();
        }
      }

      if (showDot && head) {
        const pulse = 1 + 0.35 * Math.sin(pulsePhase * Math.PI * 2);
        ctx.beginPath();
        ctx.arc(head[0], head[1], 10 * pulse, 0, Math.PI * 2);
        ctx.fillStyle = color;
        ctx.globalAlpha = 0.25;
        ctx.fill();
        ctx.globalAlpha = 1;
        ctx.beginPath();
        ctx.arc(head[0], head[1], 5.5, 0, Math.PI * 2);
        ctx.fillStyle = pal.pulseBg;
        ctx.fill();
        ctx.strokeStyle = pal.pulseFg;
        ctx.lineWidth = 1.6;
        ctx.stroke();
      }
      ctx.restore();
    };

    // Single encrypted message flight (Beat 3)
    if (state.arcProgress > 0.01) {
      drawArc('nyc', state.targetCity || 'tokyo', state.arcProgress, pal.arcSingle, 0.4, true, state.arcProgress * 3);
    }

    // Group fan-out pulsing encrypted copies + growing network lines (Beat 10)
    const gf = state.groupFanout || 0;
    if (gf > 0.01) {
      const ex = state.extraLines || 0;
      if (ex > 0.01) {
        EXTRA_LINES.forEach(([a, b], i) => {
          const ep = Math.max(0, Math.min(1, (ex - i * 0.08) / 0.45));
          drawArc(a, b, ep, pal.arcGroup, -0.9, false, ex * 2 + i * 0.3);
        });
      }
      GROUP_TARGETS.forEach((city, i) => {
        const tp = Math.max(0, Math.min(1, (gf - i * 0.08) / 0.65));
        drawArc('nyc', city, tp, i % 2 === 0 ? pal.arcSingle : pal.arcGroup, 0.5, true, gf * 4 + i * 0.22);
      });
    }
  }
}
