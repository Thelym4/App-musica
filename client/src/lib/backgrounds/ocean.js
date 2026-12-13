// 🌊 Océano: rayos de luz bajo el agua, burbujas, plancton y algas que se mecen.
import { glowSprite, rand } from './common.js';

export default function ocean(q) {
  let w = 0, h = 0;
  const bubbles = [];
  const plankton = Array.from({ length: Math.round(90 * q) }, () => ({ x: rand(), y: rand(), s: rand(0.5, 2), p: rand(0, 6.28) }));
  const weeds = Array.from({ length: Math.round(22 * q) + 4 }, () => ({ x: rand(), hgt: rand(0.12, 0.32), p: rand(0, 6.28), c: Math.random() < 0.5 ? '#064e3b' : '#065f46' }));
  const dot = glowSprite('rgba(165,243,252,1)', 24);

  const spawn = (y = h + 10) =>
    bubbles.push({ x: rand(0, w), y, r: rand(2, 9), v: rand(30, 90), wob: rand(0, 6.28) });

  return {
    resize(W, H) {
      w = W;
      h = H;
      bubbles.length = 0;
      for (let i = 0; i < 40 * q; i++) spawn(rand(0, h));
    },
    draw(ctx, t, dt, a) {
      const g = ctx.createLinearGradient(0, 0, 0, h);
      g.addColorStop(0, '#0e7490');
      g.addColorStop(0.35, '#0c4a6e');
      g.addColorStop(1, '#020617');
      ctx.fillStyle = g;
      ctx.fillRect(0, 0, w, h);

      // Rayos de luz
      ctx.globalCompositeOperation = 'lighter';
      for (let i = 0; i < 7; i++) {
        const x = w * (i / 6) + Math.sin(t * 0.3 + i) * w * 0.05;
        const spread = w * 0.08 + Math.sin(t * 0.5 + i * 2) * w * 0.02;
        const ray = ctx.createLinearGradient(0, 0, 0, h * 0.85);
        const al = 0.05 + a.treble * 0.1 + a.beatPulse * 0.03;
        ray.addColorStop(0, `rgba(186,230,253,${al})`);
        ray.addColorStop(1, 'rgba(186,230,253,0)');
        ctx.fillStyle = ray;
        ctx.beginPath();
        ctx.moveTo(x - spread * 0.3, 0);
        ctx.lineTo(x + spread * 0.3, 0);
        ctx.lineTo(x + spread * 2 + w * 0.1, h * 0.85);
        ctx.lineTo(x - spread + w * 0.1, h * 0.85);
        ctx.fill();
      }

      // Plancton
      for (const p of plankton) {
        p.y -= dt * 0.006 * p.s;
        p.x += Math.sin(t * 0.4 + p.p) * 0.0003;
        if (p.y < -0.02) p.y = 1.02;
        ctx.globalAlpha = 0.25 + 0.5 * Math.abs(Math.sin(t + p.p)) * (0.6 + a.mid);
        const s = p.s * 4;
        ctx.drawImage(dot, p.x * w - s, p.y * h - s, s * 2, s * 2);
      }
      ctx.globalAlpha = 1;
      ctx.globalCompositeOperation = 'source-over';

      // Burbujas
      if (a.beat) for (let i = 0; i < 6 * q; i++) spawn();
      if (bubbles.length < 40 * q && Math.random() < 0.3) spawn();
      ctx.strokeStyle = 'rgba(224,242,254,0.55)';
      ctx.fillStyle = 'rgba(224,242,254,0.08)';
      ctx.lineWidth = 1.2;
      for (let i = bubbles.length - 1; i >= 0; i--) {
        const b = bubbles[i];
        b.y -= b.v * dt * (1 + a.energy * 1.5);
        b.wob += dt * 3;
        const x = b.x + Math.sin(b.wob) * 3;
        if (b.y < -20) {
          bubbles.splice(i, 1);
          continue;
        }
        ctx.beginPath();
        ctx.arc(x, b.y, b.r, 0, Math.PI * 2);
        ctx.fill();
        ctx.stroke();
      }

      // Algas
      ctx.lineCap = 'round';
      for (const wd of weeds) {
        const bx = wd.x * w, top = h - wd.hgt * h * (1 + a.bass * 0.15);
        const sway = Math.sin(t * 0.9 + wd.p) * 30 * (1 + a.mid);
        ctx.strokeStyle = wd.c;
        ctx.lineWidth = 7;
        ctx.beginPath();
        ctx.moveTo(bx, h + 5);
        ctx.quadraticCurveTo(bx + sway * 0.4, (h + top) / 2, bx + sway, top);
        ctx.stroke();
      }
    },
  };
}
