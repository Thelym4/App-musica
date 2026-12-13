// 🌸 Lo-fi Sakura: atardecer tranquilo, montaña lejana y pétalos de cerezo llevados por el viento.
import { rand } from './common.js';

export default function sakura(q) {
  let w = 0, h = 0, land = null, wind = 0;
  const petals = Array.from({ length: Math.round(70 * q) + 10 }, () => newPetal(true));

  function newPetal(anywhere = false) {
    return {
      x: rand(-0.1, 1.1), y: anywhere ? rand(-0.1, 1) : rand(-0.15, -0.02),
      s: rand(5, 11), rot: rand(0, 6.28), vr: rand(-2, 2), vy: rand(0.03, 0.07), p: rand(0, 6.28),
      hue: rand(330, 350), l: rand(78, 90),
    };
  }

  function buildLand() {
    const c = document.createElement('canvas');
    c.width = w;
    c.height = h;
    const g = c.getContext('2d');
    // Montaña lejana con nieve
    const mx = w * 0.62, mt = h * 0.42, base = h * 0.78, half = w * 0.42;
    g.fillStyle = '#4c1d4f';
    g.beginPath();
    g.moveTo(mx - half, base);
    g.quadraticCurveTo(mx - half * 0.3, mt + (base - mt) * 0.25, mx - half * 0.08, mt);
    g.lineTo(mx + half * 0.08, mt);
    g.quadraticCurveTo(mx + half * 0.3, mt + (base - mt) * 0.25, mx + half, base);
    g.fill();
    g.fillStyle = 'rgba(255,240,248,0.85)';
    g.beginPath();
    g.moveTo(mx - half * 0.08, mt);
    g.lineTo(mx + half * 0.08, mt);
    g.lineTo(mx + half * 0.2, mt + (base - mt) * 0.18);
    g.lineTo(mx + half * 0.07, mt + (base - mt) * 0.13);
    g.lineTo(mx - half * 0.02, mt + (base - mt) * 0.2);
    g.lineTo(mx - half * 0.12, mt + (base - mt) * 0.12);
    g.lineTo(mx - half * 0.2, mt + (base - mt) * 0.18);
    g.fill();
    // Colinas delanteras
    for (const [y0, col] of [[0.8, '#3b0f3a'], [0.88, '#2a0a2a']]) {
      g.fillStyle = col;
      g.beginPath();
      g.moveTo(0, h);
      for (let x = 0; x <= w; x += 10) g.lineTo(x, h * y0 + Math.sin(x / w * 5 + y0 * 10) * h * 0.02);
      g.lineTo(w, h);
      g.fill();
    }
    return c;
  }

  return {
    resize(W, H) {
      w = W;
      h = H;
      land = buildLand();
    },
    draw(ctx, t, dt, a) {
      const sky = ctx.createLinearGradient(0, 0, 0, h);
      sky.addColorStop(0, '#2e1065');
      sky.addColorStop(0.4, '#9d174d');
      sky.addColorStop(0.7, '#f97316');
      sky.addColorStop(0.85, '#fdba74');
      ctx.fillStyle = sky;
      ctx.fillRect(0, 0, w, h);

      // Sol bajo
      const sr = Math.min(w, h) * 0.12 * (1 + a.bass * 0.06);
      const sx = w * 0.3, sy = h * 0.66;
      const sg = ctx.createRadialGradient(sx, sy, sr * 0.2, sx, sy, sr * 3);
      sg.addColorStop(0, 'rgba(255,237,213,0.95)');
      sg.addColorStop(0.3, 'rgba(253,186,116,0.5)');
      sg.addColorStop(1, 'rgba(253,186,116,0)');
      ctx.fillStyle = sg;
      ctx.fillRect(0, 0, w, h);

      if (land) ctx.drawImage(land, 0, 0);

      // Pétalos
      wind += ((a.energy * 0.12 + a.beatPulse * 0.08 + 0.02) - wind) * Math.min(1, dt * 2);
      for (const p of petals) {
        p.y += p.vy * dt * (1 + a.energy);
        p.x += (wind + Math.sin(t * 0.8 + p.p) * 0.02) * dt;
        p.rot += p.vr * dt;
        if (p.y > 1.05 || p.x > 1.15) Object.assign(p, newPetal());
        const x = p.x * w, y = p.y * h;
        ctx.save();
        ctx.translate(x, y);
        ctx.rotate(p.rot);
        ctx.scale(1, Math.abs(Math.sin(t * 1.5 + p.p)) * 0.6 + 0.4);
        ctx.fillStyle = `hsla(${p.hue}, 85%, ${p.l}%, 0.9)`;
        ctx.beginPath();
        ctx.moveTo(0, -p.s);
        ctx.bezierCurveTo(p.s, -p.s * 0.6, p.s * 0.7, p.s * 0.6, 0, p.s);
        ctx.bezierCurveTo(-p.s * 0.7, p.s * 0.6, -p.s, -p.s * 0.6, 0, -p.s);
        ctx.fill();
        ctx.restore();
      }
    },
  };
}
