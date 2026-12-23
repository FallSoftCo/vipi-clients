/* Flat-matte cloud deck & 30° isometric street-grid orbital descent/ascent layers (zero gradients) */

const CLOUD_PUFFS = [
  [-190, -115, 62], [185, -105, 68], [-220, 75, 58], [215, 92, 64],
  [-45, -175, 54], [75, 165, 56], [-125, 130, 48], [135, -155, 50],
];

const ISO_SLOPE = 0.57735;
const clamp01 = (v) => Math.max(0, Math.min(1, v));

export function drawDescentLayers(ctx, w, h, cx, cy, diveT, pal, isAscent = false) {
  const t = clamp01(Number.isFinite(diveT) ? diveT : 0);
  if (!ctx || t <= 0.04) return;
  const isDark = pal.ocean === '#281F29';
  const gridT = clamp01((t - 0.34) / 0.50);
  if (gridT > 0.01) {
    ctx.save();
    ctx.translate(cx, cy);
    if (isAscent) {
      ctx.fillStyle = isDark ? '#1B141C' : '#FBF4E6';
      ctx.globalAlpha = clamp01(gridT * (isDark ? 0.30 : 0.34));
      ctx.fillRect(-cx, -cy, w, h);
    }
    const sp = 24 + gridT * 42;
    const alpha = clamp01(Math.sin(clamp01(gridT * 1.15) * Math.PI * 0.5) * 0.34);
    ctx.strokeStyle = pal.landStroke;
    ctx.globalAlpha = alpha;
    ctx.lineWidth = 1.2;
    const span = Math.max(cx, w - cx) + 2;
    const kMax = Math.ceil((Math.max(cy, h - cy) + span * ISO_SLOPE) / sp) + 1;
    ctx.beginPath();
    for (let k = -kMax; k <= kMax; k += 1) {
      const o = k * sp;
      ctx.moveTo(-span, o - span * ISO_SLOPE); ctx.lineTo(span, o + span * ISO_SLOPE);
      ctx.moveTo(-span, o + span * ISO_SLOPE); ctx.lineTo(span, o - span * ISO_SLOPE);
    }
    ctx.stroke();
    const pinColor = isAscent ? pal.pinA : pal.pinB;
    if (isAscent) {
      const haloR = 34 + gridT * 46;
      ctx.fillStyle = pinColor;
      ctx.globalAlpha = clamp01(alpha * 0.36);
      ctx.beginPath();
      ctx.ellipse(0, 0, haloR, haloR * ISO_SLOPE, 0, 0, Math.PI * 2);
      ctx.fill();
    }
    ctx.strokeStyle = pinColor;
    ctx.lineWidth = 2;
    for (let r = 0; r < 3; r += 1) {
      const rr = (gridT * 180 + r * 54) % 190;
      const rFade = clamp01(rr / 18) * clamp01((190 - rr) / 36);
      ctx.globalAlpha = clamp01(alpha * 1.8 * rFade);
      ctx.beginPath(); ctx.ellipse(0, 0, rr, rr * ISO_SLOPE, 0, 0, Math.PI * 2); ctx.stroke();
    }
    ctx.restore();
  }
  const cloudIn = clamp01((t - 0.06) / 0.28);
  const cloudOut = 1 - clamp01((t - 0.58) / 0.36);
  const cAlpha = clamp01(cloudIn * cloudOut * (isDark ? 0.26 : 0.78));
  if (cAlpha > 0.02) {
    const spread = isAscent ? 0.45 + t * 1.75 : 0.55 + t * 2.15;
    const radScale = isAscent ? 0.68 + t * 0.78 : 0.7 + t * 0.9;
    ctx.save();
    ctx.translate(cx, cy);
    ctx.fillStyle = pal.envPaper;
    ctx.globalAlpha = cAlpha;
    ctx.beginPath();
    for (let i = 0; i < CLOUD_PUFFS.length; i += 1) {
      const [bx, by, br] = CLOUD_PUFFS[i];
      const px = bx * spread, py = by * spread, rr = br * radScale;
      const lobes = [
        [px, py, rr],
        [px - rr * 0.68, py + rr * 0.22, rr * 0.68],
        [px + rr * 0.68, py + rr * 0.24, rr * 0.64],
      ];
      for (let j = 0; j < lobes.length; j += 1) {
        const [lx, ly, lr] = lobes[j];
        ctx.moveTo(lx + lr, ly);
        ctx.arc(lx, ly, lr, 0, Math.PI * 2);
      }
    }
    ctx.fill('nonzero');
    ctx.restore();
  }
}

export function drawAscentLayers(ctx, w, h, cx, cy, ascentT, pal) {
  drawDescentLayers(ctx, w, h, cx, cy, ascentT, pal, true);
}
