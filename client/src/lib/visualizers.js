// Visualizadores: barras, espejo, circular y onda. Dibujan sobre un canvas a partir del análisis de audio.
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
  const rot = performance.now() / 12000;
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

export const drawers = { bars, mirror, circle, wave };
