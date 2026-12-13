// 🌆 Cyberpunk: ciudad de neón, rejilla infinita, lluvia digital y glitch en cada golpe.
import { drawGrid, rand } from './common.js';

const CHARS = 'アイウエオカキクケコサシスセソタチツテトナニヌネノハヒフヘホ0123456789ABCDEF<>/#$%';

export default function cyberpunk(q) {
  let w = 0, h = 0, city = null, offset = 0, glitch = 0, columns = [];
  const fontSize = 16;

  function buildCity(horizon) {
    const c = document.createElement('canvas');
    c.width = w;
    c.height = horizon;
    const g = c.getContext('2d');
    for (const layer of [0, 1]) {
      let x = -10;
      while (x < w) {
        const bw = rand(30, 90) * (layer ? 1.2 : 0.8);
        const bh = rand(0.15, 0.55) * horizon * (layer ? 1 : 0.75);
        g.fillStyle = layer ? '#12002a' : '#1e0440';
        g.fillRect(x, horizon - bh, bw, bh);
        if (layer) {
          for (let wy = horizon - bh + 8; wy < horizon - 6; wy += 9) {
            for (let wx = x + 5; wx < x + bw - 6; wx += 8) {
              if (Math.random() < 0.18) {
                g.fillStyle = Math.random() < 0.5 ? 'rgba(5,217,232,0.75)' : 'rgba(255,42,109,0.7)';
                g.fillRect(wx, wy, 3, 4);
              }
            }
          }
          if (Math.random() < 0.25) {
            g.fillStyle = 'rgba(255,42,109,0.9)';
            g.fillRect(x + bw / 2 - 1, horizon - bh - 14, 2, 14);
          }
        }
        x += bw + rand(0, 8);
      }
    }
    return c;
  }

  return {
    resize(W, H) {
      w = W;
      h = H;
      city = buildCity(Math.round(h * 0.58));
      columns = Array.from({ length: Math.round((w / fontSize) * 0.45 * q) }, () => ({
        x: Math.floor(rand(0, w / fontSize)) * fontSize,
        y: rand(-h, 0),
        v: rand(60, 180),
        len: Math.floor(rand(6, 18)),
      }));
    },
    draw(ctx, t, dt, a) {
      const horizon = Math.round(h * 0.58);
      const sky = ctx.createLinearGradient(0, 0, 0, horizon);
      sky.addColorStop(0, '#05000d');
      sky.addColorStop(0.7, '#1a0336');
      sky.addColorStop(1, '#4c0a5e');
      ctx.fillStyle = sky;
      ctx.fillRect(0, 0, w, horizon);
      ctx.fillStyle = '#07000f';
      ctx.fillRect(0, horizon, w, h - horizon);

      // Luna de neón
      const mx = w * 0.72, my = horizon * 0.42, mr = Math.min(w, h) * 0.09 * (1 + a.bass * 0.12);
      const mg = ctx.createRadialGradient(mx, my, mr * 0.6, mx, my, mr * 2.6);
      mg.addColorStop(0, 'rgba(255,42,109,0.5)');
      mg.addColorStop(1, 'rgba(255,42,109,0)');
      ctx.fillStyle = mg;
      ctx.fillRect(mx - mr * 3, my - mr * 3, mr * 6, mr * 6);
      ctx.strokeStyle = '#ff2a6d';
      ctx.lineWidth = 3;
      ctx.beginPath();
      ctx.arc(mx, my, mr, 0, Math.PI * 2);
      ctx.stroke();

      // Lluvia digital
      ctx.font = `${fontSize}px monospace`;
      for (const c of columns) {
        c.y += c.v * dt * (1 + a.energy * 1.5);
        if (c.y - c.len * fontSize > h) {
          c.y = rand(-200, 0);
          c.x = Math.floor(rand(0, w / fontSize)) * fontSize;
        }
        for (let i = 0; i < c.len; i++) {
          const y = c.y - i * fontSize;
          if (y < 0 || y > horizon) continue;
          ctx.fillStyle = i === 0 ? 'rgba(220,255,255,0.8)' : `rgba(5,217,232,${0.32 * (1 - i / c.len)})`;
          ctx.fillText(CHARS[(Math.floor(t * 8 + i * 7 + c.x)) % CHARS.length], c.x, y);
        }
      }

      if (city) ctx.drawImage(city, 0, 0);

      // Rejilla
      offset += dt * (0.5 + a.bass * 2.5 + a.beatPulse);
      drawGrid(ctx, w, h, horizon, offset, '#ff2a6d', 'rgba(255,42,109,1)', a.bass);

      // Glitch
      if (a.beat && Math.random() < 0.55) glitch = 0.14;
      if (glitch > 0) {
        glitch -= dt;
        const slices = 6;
        for (let i = 0; i < slices; i++) {
          const sy = rand(0, h), sh = rand(4, 40), dx = rand(-30, 30);
          ctx.drawImage(ctx.canvas, 0, sy, w, sh, dx, sy, w, sh);
        }
        ctx.globalCompositeOperation = 'lighter';
        ctx.fillStyle = Math.random() < 0.5 ? 'rgba(5,217,232,0.07)' : 'rgba(255,42,109,0.07)';
        ctx.fillRect(0, 0, w, h);
        ctx.globalCompositeOperation = 'source-over';
      }

      // Scanlines sutiles
      ctx.fillStyle = 'rgba(0,0,0,0.12)';
      for (let y = 0; y < h; y += 4) ctx.fillRect(0, y, w, 1);
    },
  };
}
