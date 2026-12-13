// 🌿 Naturaleza: aurora boreal sobre colinas con pinos y luciérnagas que laten con la música.
import { drawStars, glowSprite, rand, starfield } from './common.js';

export default function nature(q) {
  let w = 0, h = 0, stars = [], hills = null;
  const flies = Array.from({ length: Math.round(45 * q) }, () => ({ x: rand(), y: rand(0.55, 0.95), p: rand(0, 6.28), s: rand(0.2, 0.6) }));
  const fly = glowSprite('rgba(220,255,140,1)', 48);
  const ribbons = [
    { y: 0.22, amp: 0.06, f: 1.6, s: 0.25, h: 0.22, c1: '74, 222, 128', c2: '45, 212, 191' },
    { y: 0.3, amp: 0.05, f: 2.3, s: -0.18, h: 0.16, c1: '163, 230, 53', c2: '34, 197, 94' },
    { y: 0.17, amp: 0.04, f: 3.1, s: 0.35, h: 0.12, c1: '167, 139, 250', c2: '56, 189, 248' },
  ];

  function buildHills() {
    const c = document.createElement('canvas');
    c.width = w;
    c.height = h;
    const g = c.getContext('2d');
    const layers = [
      { base: 0.68, amp: 0.05, color: '#0b3b2a', trees: 0 },
      { base: 0.76, amp: 0.04, color: '#062a1c', trees: 26 },
      { base: 0.86, amp: 0.03, color: '#021a10', trees: 18 },
    ];
    layers.forEach((L, li) => {
      const seed = rand(0, 100);
      const yAt = (x) => h * (L.base + Math.sin(x / w * 4 + seed) * L.amp + Math.sin(x / w * 11 + seed * 2) * L.amp * 0.3);
      g.fillStyle = L.color;
      g.beginPath();
      g.moveTo(0, h);
      for (let x = 0; x <= w; x += 8) g.lineTo(x, yAt(x));
      g.lineTo(w, h);
      g.fill();
      for (let i = 0; i < L.trees; i++) {
        const x = rand(0, w);
        const th = rand(30, 70) * (1 + li * 0.5) * (h / 900);
        const y = yAt(x) + 4;
        g.beginPath();
        g.moveTo(x, y - th);
        g.lineTo(x - th * 0.28, y);
        g.lineTo(x + th * 0.28, y);
        g.fill();
      }
    });
    return c;
  }

  return {
    resize(W, H) {
      w = W;
      h = H;
      stars = starfield(w, h * 0.6, Math.round(160 * q));
      hills = buildHills();
    },
    draw(ctx, t, dt, a) {
      const sky = ctx.createLinearGradient(0, 0, 0, h);
      sky.addColorStop(0, '#020617');
      sky.addColorStop(0.5, '#062a2a');
      sky.addColorStop(1, '#03140c');
      ctx.fillStyle = sky;
      ctx.fillRect(0, 0, w, h);
      drawStars(ctx, stars, t, 0.8);

      // Aurora
      ctx.globalCompositeOperation = 'lighter';
      for (const r of ribbons) {
        const amp = h * r.amp * (1 + a.mid * 1.2);
        const thick = h * r.h * (0.8 + a.bass * 0.8 + a.beatPulse * 0.25);
        const pts = [];
        for (let x = -20; x <= w + 20; x += 18) {
          const y = h * r.y + Math.sin(x / w * r.f * 3.14 + t * r.s) * amp + Math.sin(x / w * 7 + t * r.s * 2.3) * amp * 0.35;
          pts.push([x, y]);
        }
        const top = Math.min(...pts.map((p) => p[1])) - thick;
        const g = ctx.createLinearGradient(0, top, 0, top + thick * 2 + amp * 2);
        const al = 0.22 + a.energy * 0.35;
        g.addColorStop(0, `rgba(${r.c2}, 0)`);
        g.addColorStop(0.45, `rgba(${r.c2}, ${al * 0.6})`);
        g.addColorStop(0.75, `rgba(${r.c1}, ${al})`);
        g.addColorStop(1, `rgba(${r.c1}, 0)`);
        ctx.fillStyle = g;
        ctx.beginPath();
        pts.forEach(([x, y], i) => (i ? ctx.lineTo(x, y - thick) : ctx.moveTo(x, y - thick)));
        for (let i = pts.length - 1; i >= 0; i--) ctx.lineTo(pts[i][0], pts[i][1] + thick * 0.15);
        ctx.fill();
      }
      ctx.globalCompositeOperation = 'source-over';

      if (hills) ctx.drawImage(hills, 0, 0);

      // Luciérnagas
      ctx.globalCompositeOperation = 'lighter';
      for (const f of flies) {
        f.x += Math.sin(t * f.s + f.p) * 0.0006 + 0.0002;
        f.y += Math.cos(t * f.s * 1.3 + f.p) * 0.0005;
        if (f.x > 1.05) f.x = -0.05;
        const glow = 0.3 + 0.7 * Math.abs(Math.sin(t * 1.5 + f.p)) * (0.6 + a.beatPulse * 0.8);
        const size = 10 + glow * 14 + a.bass * 10;
        ctx.globalAlpha = Math.min(1, glow);
        ctx.drawImage(fly, f.x * w - size / 2, f.y * h - size / 2, size, size);
      }
      ctx.globalAlpha = 1;
      ctx.globalCompositeOperation = 'source-over';
    },
  };
}
