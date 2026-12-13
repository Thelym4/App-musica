// Utilidades compartidas por los fondos animados.
export const rand = (a = 0, b = 1) => a + Math.random() * (b - a);

/** Sprite de brillo radial precalculado (mucho más rápido que shadowBlur). */
export function glowSprite(color, size = 64) {
  const c = document.createElement('canvas');
  c.width = c.height = size;
  const g = c.getContext('2d');
  const grad = g.createRadialGradient(size / 2, size / 2, 0, size / 2, size / 2, size / 2);
  grad.addColorStop(0, color);
  grad.addColorStop(0.25, color.replace(/[\d.]+\)$/, '0.5)'));
  grad.addColorStop(1, color.replace(/[\d.]+\)$/, '0)'));
  g.fillStyle = grad;
  g.fillRect(0, 0, size, size);
  return c;
}

/** Suelo de rejilla en perspectiva (cyberpunk / synthwave). */
export function drawGrid(ctx, w, h, horizon, offset, color, glow, energy = 0) {
  const cx = w / 2;
  const floorH = h - horizon;
  ctx.save();
  ctx.beginPath();
  ctx.rect(0, horizon, w, floorH);
  ctx.clip();
  const lines = [];
  // Líneas horizontales que avanzan hacia el espectador
  for (let i = 0; i < 18; i++) {
    const p = (i + (offset % 1)) / 18;
    const y = horizon + Math.pow(p, 2.6) * floorH;
    lines.push([0, y, w, y, p]);
  }
  // Líneas verticales que convergen en el punto de fuga
  const count = 26;
  for (let i = -count; i <= count; i++) {
    const xb = cx + (i / count) * w * 2.2;
    lines.push([cx + (i / count) * w * 0.05, horizon, xb, h, 1]);
  }
  for (const pass of [0, 1]) {
    ctx.strokeStyle = pass ? color : glow;
    ctx.lineWidth = pass ? 1.2 : 5 + energy * 6;
    ctx.globalAlpha = pass ? 0.9 : 0.25;
    ctx.beginPath();
    for (const [x1, y1, x2, y2] of lines) {
      ctx.moveTo(x1, y1);
      ctx.lineTo(x2, y2);
    }
    ctx.stroke();
  }
  ctx.restore();
  ctx.globalAlpha = 1;
  // Niebla en el horizonte
  const fog = ctx.createLinearGradient(0, horizon - 2, 0, horizon + floorH * 0.35);
  fog.addColorStop(0, glow.replace(/[\d.]+\)$/, '0.55)'));
  fog.addColorStop(1, glow.replace(/[\d.]+\)$/, '0)'));
  ctx.fillStyle = fog;
  ctx.fillRect(0, horizon - 2, w, floorH * 0.35);
}

export function starfield(w, h, n) {
  return Array.from({ length: n }, () => ({ x: rand(0, w), y: rand(0, h), r: rand(0.3, 1.4), p: rand(0, Math.PI * 2) }));
}

export function drawStars(ctx, stars, t, alpha = 1) {
  ctx.fillStyle = '#fff';
  for (const s of stars) {
    ctx.globalAlpha = alpha * (0.35 + 0.65 * Math.abs(Math.sin(t * 0.8 + s.p)));
    ctx.fillRect(s.x, s.y, s.r, s.r);
  }
  ctx.globalAlpha = 1;
}
