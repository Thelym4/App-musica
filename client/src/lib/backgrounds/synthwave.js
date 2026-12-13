// 📼 Synthwave: sol retro de los 80, montañas de neón y rejilla infinita.
import { drawGrid, drawStars, rand, starfield } from './common.js';

export default function synthwave(q) {
  let w = 0, h = 0, stars = [], mountains = null, offset = 0;

  function buildMountains(horizon) {
    const c = document.createElement('canvas');
    c.width = w;
    c.height = horizon + 2;
    const g = c.getContext('2d');
    for (const [k, fill, stroke] of [[0.22, '#2a0b4a', 'rgba(255,106,193,0.5)'], [0.14, '#1a0633', 'rgba(255,106,193,0.9)']]) {
      const pts = [[0, horizon]];
      let x = 0;
      while (x < w) {
        x += rand(40, 120);
        pts.push([x, horizon - rand(0.2, 1) * horizon * k]);
      }
      pts.push([w, horizon]);
      g.fillStyle = fill;
      g.strokeStyle = stroke;
      g.lineWidth = 2;
      g.beginPath();
      pts.forEach(([px, py], i) => (i ? g.lineTo(px, py) : g.moveTo(px, py)));
      g.closePath();
      g.fill();
      g.stroke();
    }
    return c;
  }

  return {
    resize(W, H) {
      w = W;
      h = H;
      stars = starfield(w, h * 0.45, Math.round(120 * q));
      mountains = buildMountains(Math.round(h * 0.62));
    },
    draw(ctx, t, dt, a) {
      const horizon = Math.round(h * 0.62);
      const sky = ctx.createLinearGradient(0, 0, 0, horizon);
      sky.addColorStop(0, '#0d0221');
      sky.addColorStop(0.55, '#2b1055');
      sky.addColorStop(1, '#a4267a');
      ctx.fillStyle = sky;
      ctx.fillRect(0, 0, w, horizon);
      ctx.fillStyle = '#0d0221';
      ctx.fillRect(0, horizon, w, h - horizon);
      drawStars(ctx, stars, t, 0.7);

      // Sol a rayas
      const r = Math.min(w, h) * 0.2 * (1 + a.bass * 0.08 + a.beatPulse * 0.04);
      const cx = w / 2, cy = horizon - r * 0.35;
      const glow = ctx.createRadialGradient(cx, cy, r * 0.8, cx, cy, r * 2.2);
      glow.addColorStop(0, `rgba(255,106,193,${0.35 + a.energy * 0.3})`);
      glow.addColorStop(1, 'rgba(255,106,193,0)');
      ctx.fillStyle = glow;
      ctx.fillRect(cx - r * 2.5, cy - r * 2.5, r * 5, r * 5);
      ctx.save();
      ctx.beginPath();
      ctx.arc(cx, cy, r, 0, Math.PI * 2);
      ctx.clip();
      const sg = ctx.createLinearGradient(0, cy - r, 0, cy + r);
      sg.addColorStop(0, '#ffe066');
      sg.addColorStop(0.5, '#ff8e53');
      sg.addColorStop(1, '#ff2a8a');
      ctx.fillStyle = sg;
      ctx.fillRect(cx - r, cy - r, r * 2, r * 2);
      // Rayas que se desplazan hacia abajo
      ctx.fillStyle = '#2b1055';
      const shift = (t * 12) % (r * 0.16);
      for (let i = 0; i < 9; i++) {
        const y = cy + i * r * 0.16 + shift - r * 0.05;
        const hh = 2 + i * 1.6;
        ctx.fillRect(cx - r, y, r * 2, hh);
      }
      ctx.restore();

      if (mountains) ctx.drawImage(mountains, 0, 0);

      offset += dt * (0.35 + a.bass * 2 + a.beatPulse * 0.8);
      drawGrid(ctx, w, h, horizon, offset, '#ff6ac1', 'rgba(255,106,193,1)', a.bass);
    },
  };
}
