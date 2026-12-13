// 🔥 Fuego: llamas que crecen con los graves y brasas que saltan con cada golpe.
import { glowSprite, rand } from './common.js';

export default function fire(q) {
  let w = 0, h = 0;
  const embers = [];
  const spark = glowSprite('rgba(255,180,60,1)', 32);
  const layers = [
    { color: [220, 38, 38], hgt: 0.34, f: 7, s: 2.1, a: 0.55 },
    { color: [249, 115, 22], hgt: 0.26, f: 11, s: 2.8, a: 0.6 },
    { color: [250, 204, 21], hgt: 0.16, f: 15, s: 3.6, a: 0.55 },
  ];

  const spawn = (burst = false) =>
    embers.push({ x: rand(0, w), y: h + 5, vx: rand(-20, 20), vy: -rand(60, burst ? 260 : 140), life: 1, s: rand(2, burst ? 7 : 5), p: rand(0, 6.28) });

  return {
    resize(W, H) {
      w = W;
      h = H;
    },
    draw(ctx, t, dt, a) {
      ctx.fillStyle = '#0c0503';
      ctx.fillRect(0, 0, w, h);

      // Resplandor inferior
      const glow = ctx.createRadialGradient(w / 2, h * 1.1, 0, w / 2, h * 1.1, h * (0.8 + a.bass * 0.4));
      glow.addColorStop(0, `rgba(249,115,22,${0.45 + a.bass * 0.35})`);
      glow.addColorStop(0.5, 'rgba(124,45,18,0.25)');
      glow.addColorStop(1, 'rgba(12,5,3,0)');
      ctx.fillStyle = glow;
      ctx.fillRect(0, 0, w, h);

      // Lenguas de fuego
      ctx.globalCompositeOperation = 'lighter';
      for (const L of layers) {
        const base = h * L.hgt * (0.7 + a.bass * 0.9 + a.beatPulse * 0.3);
        const g = ctx.createLinearGradient(0, h - base * 1.6, 0, h);
        const [r, gg, b] = L.color;
        g.addColorStop(0, `rgba(${r},${gg},${b},0)`);
        g.addColorStop(0.6, `rgba(${r},${gg},${b},${L.a * 0.6})`);
        g.addColorStop(1, `rgba(${r},${gg},${b},${L.a})`);
        ctx.fillStyle = g;
        ctx.beginPath();
        ctx.moveTo(0, h);
        for (let x = 0; x <= w; x += 10) {
          const n =
            Math.sin(x / w * L.f + t * L.s) * 0.5 +
            Math.sin(x / w * L.f * 2.3 - t * L.s * 1.7) * 0.3 +
            Math.sin(x / w * L.f * 5.1 + t * L.s * 2.9) * 0.2;
          ctx.lineTo(x, h - base * (0.75 + n * 0.55));
        }
        ctx.lineTo(w, h);
        ctx.fill();
      }

      // Brasas
      if (a.beat) for (let i = 0; i < 18 * q; i++) spawn(true);
      if (Math.random() < 0.6 * q) spawn();
      for (let i = embers.length - 1; i >= 0; i--) {
        const e = embers[i];
        e.x += (e.vx + Math.sin(t * 3 + e.p) * 25) * dt;
        e.y += e.vy * dt;
        e.life -= dt * 0.35;
        if (e.life <= 0 || e.y < -20) {
          embers.splice(i, 1);
          continue;
        }
        const s = e.s * 3 * e.life;
        ctx.globalAlpha = e.life;
        ctx.drawImage(spark, e.x - s, e.y - s, s * 2, s * 2);
      }
      ctx.globalAlpha = 1;
      ctx.globalCompositeOperation = 'source-over';
    },
  };
}
