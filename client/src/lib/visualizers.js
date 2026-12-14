// La animación sigue la posición del audio, incluso tras pausar o saltar de pista.
import { player } from './player.svelte.js';
import { analysis, bands } from './analysis.js';

const peaks = new WeakMap();
const smooth = new WeakMap();

function smoothBands(ctx, count) {
  const raw = bands(count);
  let prev = smooth.get(ctx);
  if (!prev || prev.length !== count) prev = new Float32Array(count);
  for (let i = 0; i < count; i++) {
    // Subida rápida, bajada suave: se ve más "musical".
    prev[i] = raw[i] > prev[i] ? prev[i] + (raw[i] - prev[i]) * 0.6 : prev[i] * 0.88 + raw[i] * 0.12;
  }
  smooth.set(ctx, prev);
  return prev;
}

function gradient(ctx, x0, y0, x1, y1, c1, c2) {
  const g = ctx.createLinearGradient(x0, y0, x1, y1);
  g.addColorStop(0, c1);
  g.addColorStop(1, c2);
  return g;
}

function bars(ctx, w, h, { accent, accent2, compact }) {
  const count = compact ? 24 : Math.min(96, Math.max(32, Math.floor(w / 14)));
  const v = smoothBands(ctx, count);
  const gap = compact ? 2 : Math.max(2, w / count * 0.25);
  const bw = (w - gap * (count - 1)) / count;
  let pk = peaks.get(ctx);
  if (!pk || pk.length !== count) pk = new Float32Array(count);
  ctx.fillStyle = gradient(ctx, 0, h, 0, 0, accent, accent2);
  for (let i = 0; i < count; i++) {
    const bh = Math.max(compact ? 2 : 3, v[i] * h * 0.95);
    const x = i * (bw + gap);
    roundRect(ctx, x, h - bh, bw, bh, Math.min(bw / 2, 6));
    if (!compact) {
      pk[i] = Math.max(pk[i] - 0.008, v[i]);
      ctx.globalAlpha = 0.8;
      ctx.fillRect(x, h - pk[i] * h * 0.95 - 6, bw, 3);
      ctx.globalAlpha = 1;
    }
  }
  peaks.set(ctx, pk);
}

function mirror(ctx, w, h, { accent, accent2, compact }) {
  const count = compact ? 24 : Math.min(80, Math.max(28, Math.floor(w / 16)));
  const v = smoothBands(ctx, count);
  const gap = compact ? 2 : Math.max(2, w / count * 0.3);
  const bw = (w - gap * (count - 1)) / count;
  const mid = h / 2;
  ctx.fillStyle = gradient(ctx, 0, 0, w, 0, accent, accent2);
  for (let i = 0; i < count; i++) {
    // Graves en el centro, agudos a los lados
    const idx = Math.abs(i - (count - 1) / 2) / ((count - 1) / 2);
    const val = v[Math.floor(idx * (count - 1))];
    const bh = Math.max(2, val * h * 0.92);
    roundRect(ctx, i * (bw + gap), mid - bh / 2, bw, bh, Math.min(bw / 2, 6));
  }
}

function circle(ctx, w, h, { accent, accent2, compact, inner }) {
  const count = compact ? 32 : 120;
  const v = smoothBands(ctx, count / 2);
  const cx = w / 2, cy = h / 2;
  const base = inner ?? Math.min(w, h) * 0.28;
  const radius = base * (1 + analysis.bass * 0.06);
  const maxLen = Math.min(w, h) / 2 - radius - 4;
  const rot = player.audio.currentTime / 12;
  ctx.lineCap = 'round';
  ctx.lineWidth = compact ? 2 : Math.max(2, (Math.PI * 2 * radius) / count * 0.55);
  for (let i = 0; i < count; i++) {
    const half = i < count / 2 ? i : count - 1 - i; // simétrico
    const val = v[half];
    const ang = (i / count) * Math.PI * 2 + rot - Math.PI / 2;
    const len = 3 + val * maxLen;
    const cos = Math.cos(ang), sin = Math.sin(ang);
    ctx.strokeStyle = i % 2 ? accent : accent2;
    ctx.globalAlpha = 0.55 + val * 0.45;
    ctx.beginPath();
    ctx.moveTo(cx + cos * (radius + 4), cy + sin * (radius + 4));
    ctx.lineTo(cx + cos * (radius + 4 + len), cy + sin * (radius + 4 + len));
    ctx.stroke();
  }
  ctx.globalAlpha = 1;
  // Anillo que late con el beat
  ctx.strokeStyle = accent;
  ctx.lineWidth = 2;
  ctx.globalAlpha = 0.25 + analysis.beatPulse * 0.6;
  ctx.beginPath();
  ctx.arc(cx, cy, radius + analysis.beatPulse * 10, 0, Math.PI * 2);
  ctx.stroke();
  ctx.globalAlpha = 1;
}

function wave(ctx, w, h, { accent, accent2, compact }) {
  const data = analysis.wave;
  const n = data.length;
  const step = Math.max(1, Math.floor(n / (compact ? 64 : 512)));
  const amp = h * (compact ? 0.45 : 0.42) * (1 + analysis.bass * 0.3);
  ctx.lineJoin = 'round';
  for (const pass of compact ? [1] : [0, 1]) {
    ctx.strokeStyle = gradient(ctx, 0, 0, w, 0, accent, accent2);
    ctx.lineWidth = pass ? (compact ? 2 : 3) : 12;
    ctx.globalAlpha = pass ? 1 : 0.18;
    ctx.beginPath();
    for (let i = 0, k = 0; i < n; i += step, k++) {
      const x = (i / (n - 1)) * w;
      const y = h / 2 + ((data[i] - 128) / 128) * amp;
      k ? ctx.lineTo(x, y) : ctx.moveTo(x, y);
    }
    ctx.stroke();
  }
  ctx.globalAlpha = 1;
}

function roundRect(ctx, x, y, w, h, r) {
  if (ctx.roundRect) {
    ctx.beginPath();
    ctx.roundRect(x, y, w, h, r);
    ctx.fill();
  } else ctx.fillRect(x, y, w, h);
}

function spectrum(style) {
  return (ctx, w, h, { accent, accent2, compact }) => {
    const n = compact ? 18 : style === 'pills' ? 23 : 48;
    const values = smoothBands(ctx, n);
    const step = w / n, t = player.audio.currentTime;
    ctx.save();
    ctx.fillStyle = gradient(ctx, 0, h, w, 0, accent, accent2);
    for (let i = 0; i < n; i++) {
      const level = values[i], x = (i + .5) * step;
      const len = Math.max(2, level * h * .90);
      if (style === 'led' || style === 'meter') {
        const cells = compact ? 6 : 16, dy = h / cells;
        for (let j = 0; j < cells; j++) {
          ctx.globalAlpha = j < level * cells ? 1 : .10;
          if (style === 'meter') ctx.fillStyle = j > cells * .8 ? '#ff7386' : j > cells * .6 ? '#ffc863' : '#59f2b0';
          ctx.fillRect(x - step * .39, h - (j + 1) * dy, step * .78, dy * .73);
        }
      } else if (style === 'helix') {
        const dy = Math.sin(i / n * Math.PI * 4 + t * 2.5) * (.08 * h + .38 * len);
        ctx.globalAlpha = .5;
        ctx.fillRect(x - 1, h / 2 - Math.abs(dy), 2, Math.abs(dy) * 2);
        ctx.globalAlpha = 1;
        for (const sign of [-1, 1]) {
          ctx.fillStyle = sign > 0 ? accent2 : accent;
          ctx.beginPath();
          ctx.arc(x, h / 2 + sign * dy, Math.max(1, step * (.16 + level * .25)), 0, Math.PI * 2);
          ctx.fill();
        }
      } else if (style === 'skyline') {
        ctx.globalAlpha = 1;
        ctx.fillRect(x - step * .46, h * .69 - len * .73, step * .92, len * .73);
        ctx.globalAlpha = .3;
        ctx.fillRect(x - step * .46, h * .72, step * .92, len * .30);
      } else {
        const height = Math.max(step * .57, len);
        roundRect(ctx, x - step * .29, (h - height) / 2, step * .58, height, step * .29);
      }
    }
    ctx.restore();
  };
}

function space(style) {
  return (ctx, w, h, { accent, accent2, compact }) => {
    const v = smoothBands(ctx, 48), size = Math.min(w, h);
    const beat = analysis.beatPulse, bass = analysis.bass;
    const t = player.audio.currentTime, tau = Math.PI * 2;
    const core = size * (.135 + .038 * bass + .028 * beat);
    ctx.save();
    ctx.translate(w / 2, h / 2);
    ctx.lineCap = 'round';
    const halo = ctx.createRadialGradient(0, 0, 0, 0, 0, size * .5);
    halo.addColorStop(0, accent2);
    halo.addColorStop(.4, accent);
    halo.addColorStop(1, 'transparent');
    ctx.fillStyle = halo;
    ctx.globalAlpha = .3 + .3 * bass;
    ctx.fillRect(-w / 2, -h / 2, w, h);
    ctx.rotate(-.27);
    if (style === 'blackhole') {
      ctx.globalAlpha = 1;
      ctx.fillStyle = '#03030b';
      ctx.beginPath();
      ctx.arc(0, 0, core, 0, tau);
      ctx.fill();
      ctx.lineWidth = Math.max(1, size * .009);
      ctx.strokeStyle = '#fff6dc';
      ctx.shadowColor = '#ff9249';
      ctx.shadowBlur = size * .045;
      ctx.stroke();
      ctx.shadowBlur = 0;
      for (let i = 0; i < 48; i++) {
        const r = core * 1.05 + size * i / 180;
        ctx.globalAlpha = .2 + v[i] * .7;
        ctx.strokeStyle = i % 3 === 0 ? '#fff1cb' : i % 2 ? '#ff9e61' : accent;
        ctx.lineWidth = Math.max(.8, size * (.002 + .004 * v[i]));
        const a = (t * (1.7 - i / 40) + i * 2.4) % tau;
        ctx.beginPath();
        ctx.ellipse(0, 0, r, r * (.22 + .06 * v[i]), 0, a, a + 1.7 + 2 * v[i]);
        ctx.stroke();
      }
    } else {
      const total = compact ? 48 : (style === 'nebula' ? 384 : 144);
      for (let i = 0; i < total; i++) {
        const level = v[i % 48];
        const a = tau * i / 48 + t * .16;
        const r = size * (.08 + .09 * bass + level * .28);
        ctx.globalAlpha = .22 + .73 * level;
        ctx.strokeStyle = ctx.fillStyle = i % 2 ? accent2 : accent;
        if (style === 'nebula') {
          const swirl = a + i * .31 + t * (.1 + (i % 7) * .03);
          const orbit = r * (.2 + (i % 23) / 27);
          ctx.beginPath();
          ctx.arc(Math.cos(swirl) * orbit, Math.sin(swirl) * orbit, size * (.002 + .007 * level), 0, tau);
          ctx.fill();
        } else {
          const ring = style === 'tunnel';
          const depth = ((i / 48 | 0) + t * .7) % 3 / 3;
          const start = ring ? size * (.05 + depth * .32) : size * (.07 + .05 * beat);
          const end = ring ? start + size * (.01 + level * .11) : r * (1 - Math.floor(i / 48) * .15);
          const angle = ring ? a + depth * .45 : a + Math.floor(i / 48) * .04;
          ctx.lineWidth = Math.max(1, size * (ring ? .012 : .004));
          ctx.beginPath();
          ctx.moveTo(start * Math.cos(angle), start * Math.sin(angle));
          ctx.lineTo(end * Math.cos(angle), end * Math.sin(angle));
          ctx.stroke();
        }
      }
    }
    ctx.restore();
  };
}

export const drawers = {
  bars, mirror, circle, wave,
  led: spectrum('led'), pills: spectrum('pills'), meter: spectrum('meter'),
  skyline: spectrum('skyline'), helix: spectrum('helix'), tunnel: space('tunnel'),
  blackhole: space('blackhole'), nebula: space('nebula'), nova: space('nova')
};
