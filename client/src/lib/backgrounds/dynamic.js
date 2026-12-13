// 🎨 Dinámico: manchas de color de la carátula que respiran con la música.
export default function dynamic() {
  let w = 0, h = 0;
  let hue = 260, targetHue = 260;
  const blobs = [
    { dh: 0, fx: 0.13, fy: 0.17, px: 0, py: 1, r: 0.55 },
    { dh: 40, fx: 0.11, fy: 0.07, px: 2, py: 0.5, r: 0.5 },
    { dh: -40, fx: 0.07, fy: 0.12, px: 4, py: 3, r: 0.45 },
    { dh: 180, fx: 0.09, fy: 0.1, px: 1, py: 5, r: 0.35 },
  ];
  return {
    resize(W, H) {
      w = W;
      h = H;
    },
    draw(ctx, t, dt, a, colors) {
      if (colors?.hue !== undefined) targetHue = colors.hue;
      // Transición suave de color al cambiar de canción
      let d = ((targetHue - hue + 540) % 360) - 180;
      hue = (hue + d * Math.min(1, dt * 1.5) + 360) % 360;

      ctx.fillStyle = '#07070b';
      ctx.fillRect(0, 0, w, h);
      ctx.globalCompositeOperation = 'lighter';
      const m = Math.max(w, h);
      for (const b of blobs) {
        const x = w * (0.5 + Math.sin(t * b.fx + b.px) * 0.35);
        const y = h * (0.5 + Math.cos(t * b.fy + b.py) * 0.35);
        const r = m * b.r * (0.9 + a.bass * 0.35 + a.beatPulse * 0.1);
        const g = ctx.createRadialGradient(x, y, 0, x, y, r);
        const hh = (hue + b.dh + 360) % 360;
        g.addColorStop(0, `hsla(${hh}, 75%, 55%, ${0.32 + a.energy * 0.25})`);
        g.addColorStop(1, `hsla(${hh}, 75%, 40%, 0)`);
        ctx.fillStyle = g;
        ctx.fillRect(0, 0, w, h);
      }
      ctx.globalCompositeOperation = 'source-over';
    },
  };
}
