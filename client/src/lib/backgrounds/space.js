// 🌌 Espacial: viaje por un campo de estrellas que acelera con los graves + nebulosas.
import { glowSprite, rand } from './common.js';

export default function space(q) {
  let w = 0, h = 0;
  const N = Math.round(650 * q);
  const stars = Array.from({ length: N }, () => ({ x: rand(-1, 1), y: rand(-1, 1), z: rand(0.05, 1), hue: rand(200, 300) }));
  const nebulae = [
    { c: 'rgba(139, 92, 246, 1)', x: 0.25, y: 0.3, r: 0.7, s: 0.07 },
    { c: 'rgba(34, 211, 238, 1)', x: 0.8, y: 0.7, r: 0.6, s: 0.05 },
    { c: 'rgba(236, 72, 153, 1)', x: 0.6, y: 0.15, r: 0.5, s: 0.09 },
  ];
  const sprite = glowSprite('rgba(255,255,255,1)', 32);
  let speed = 0.08;
  const shooting = [];

  return {
    resize(W, H) {
      w = W;
      h = H;
    },
    draw(ctx, t, dt, a) {
      ctx.globalCompositeOperation = 'source-over';
      ctx.fillStyle = '#04040d';
      ctx.fillRect(0, 0, w, h);

      // Nebulosas
      ctx.globalCompositeOperation = 'lighter';
      for (const n of nebulae) {
        const x = (n.x + Math.sin(t * n.s) * 0.08) * w;
        const y = (n.y + Math.cos(t * n.s * 1.3) * 0.08) * h;
        const r = n.r * Math.max(w, h) * (1 + a.bass * 0.15);
        const g = ctx.createRadialGradient(x, y, 0, x, y, r);
        g.addColorStop(0, n.c.replace('1)', `${0.16 + a.energy * 0.18})`));
        g.addColorStop(1, n.c.replace('1)', '0)'));
        ctx.fillStyle = g;
        ctx.fillRect(0, 0, w, h);
      }

      // Estrellas en movimiento
      const target = 0.06 + a.bass * 0.9 + a.beatPulse * 0.5;
      speed += (target - speed) * Math.min(1, dt * 4);
      const cx = w / 2, cy = h / 2, f = Math.max(w, h) * 0.5;
      ctx.lineCap = 'round';
      for (const s of stars) {
        const pz = s.z;
        s.z -= speed * dt;
        if (s.z <= 0.02) {
          s.x = rand(-1, 1);
          s.y = rand(-1, 1);
          s.z = 1;
          continue;
        }
        const sx = cx + (s.x / s.z) * f, sy = cy + (s.y / s.z) * f;
        if (sx < -50 || sx > w + 50 || sy < -50 || sy > h + 50) {
          s.z = 1;
          continue;
        }
        const px = cx + (s.x / pz) * f, py = cy + (s.y / pz) * f;
        const size = (1 - s.z) * 2.6 + 0.3;
        const alpha = Math.min(1, (1 - s.z) * 1.6);
        ctx.strokeStyle = `hsla(${s.hue}, 90%, 85%, ${alpha})`;
        ctx.lineWidth = size;
        ctx.beginPath();
        ctx.moveTo(px, py);
        ctx.lineTo(sx, sy);
        ctx.stroke();
        if (size > 2.2) ctx.drawImage(sprite, sx - size * 3, sy - size * 3, size * 6, size * 6);
      }

      // Estrellas fugaces con los golpes fuertes
      if (a.beat && a.bass > 0.6 && shooting.length < 3) {
        shooting.push({ x: rand(0, w), y: rand(0, h * 0.5), vx: rand(600, 1000) * (Math.random() < 0.5 ? -1 : 1), vy: rand(200, 400), life: 1 });
      }
      for (let i = shooting.length - 1; i >= 0; i--) {
        const s = shooting[i];
        s.x += s.vx * dt;
        s.y += s.vy * dt;
        s.life -= dt * 1.4;
        if (s.life <= 0) {
          shooting.splice(i, 1);
          continue;
        }
        const g = ctx.createLinearGradient(s.x, s.y, s.x - s.vx * 0.15, s.y - s.vy * 0.15);
        g.addColorStop(0, `rgba(255,255,255,${s.life})`);
        g.addColorStop(1, 'rgba(255,255,255,0)');
        ctx.strokeStyle = g;
        ctx.lineWidth = 2;
        ctx.beginPath();
        ctx.moveTo(s.x, s.y);
        ctx.lineTo(s.x - s.vx * 0.15, s.y - s.vy * 0.15);
        ctx.stroke();
      }
      ctx.globalCompositeOperation = 'source-over';
    },
  };
}
