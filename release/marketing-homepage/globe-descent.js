/* Flat-matte cloud deck & 30° isometric street-grid orbital descent layers (zero gradients) */

const CLOUD_PUFFS = [
  [-190, -115, 62], [185, -105, 68], [-220, 75, 58], [215, 92, 64],
  [-45, -175, 54], [75, 165, 56], [-125, 130, 48], [135, -155, 50],
];

export function drawDescentLayers(ctx, w, h, cx, cy, diveT, pal) {
  if (diveT <= 0.04) return;
  const gridT = Math.max(0, Math.min(1, (diveT - 0.34) / 0.50));
  if (gridT > 0.01) {
    ctx.save();
    ctx.translate(cx, cy);
    const sp = 24 + gridT * 42;
    const alpha = Math.sin(Math.min(1, gridT * 1.15) * Math.PI * 0.5) * 0.34;
    ctx.strokeStyle = pal.landStroke;
    ctx.globalAlpha = alpha;
    ctx.lineWidth = 1.2;
    const span = Math.hypot(w, h) * 0.7;
    for (let k = -8; k <= 8; k += 1) {
      const o = k * sp;
      ctx.beginPath();
      ctx.moveTo(-span, o - span * 0.577); ctx.lineTo(span, o + span * 0.577);
      ctx.moveTo(-span, o + span * 0.577); ctx.lineTo(span, o - span * 0.577);
      ctx.stroke();
    }
    ctx.globalAlpha = alpha * 1.8;
    ctx.strokeStyle = pal.pinB;
    ctx.lineWidth = 2;
    for (let r = 0; r < 3; r += 1) {
      const rr = (gridT * 180 + r * 54) % 190;
      ctx.beginPath(); ctx.ellipse(0, 0, rr, rr * 0.577, 0, 0, Math.PI * 2); ctx.stroke();
    }
    ctx.restore();
  }
  const cloudIn = Math.max(0, Math.min(1, (diveT - 0.06) / 0.28));
  const cloudOut = 1 - Math.max(0, Math.min(1, (diveT - 0.58) / 0.36));
  const isDark = pal.ocean === '#281F29';
  const cAlpha = cloudIn * cloudOut * (isDark ? 0.26 : 0.78);
  if (cAlpha > 0.02) {
    const spread = 0.55 + diveT * 2.15;
    ctx.save();
    ctx.translate(cx, cy);
    ctx.fillStyle = pal.envPaper;
    ctx.globalAlpha = cAlpha;
    for (let i = 0; i < CLOUD_PUFFS.length; i += 1) {
      const [bx, by, br] = CLOUD_PUFFS[i];
      const px = bx * spread, py = by * spread, rr = br * (0.7 + diveT * 0.9);
      const lobes = [
        [px, py, rr],
        [px - rr * 0.68, py + rr * 0.22, rr * 0.68],
        [px + rr * 0.68, py + rr * 0.24, rr * 0.64],
      ];
      ctx.beginPath();
      for (let j = 0; j < lobes.length; j += 1) {
        const [lx, ly, lr] = lobes[j];
        ctx.moveTo(lx + lr, ly);
        ctx.arc(lx, ly, lr, 0, Math.PI * 2);
      }
      ctx.fill('nonzero');
    }
    ctx.restore();
  }
}
