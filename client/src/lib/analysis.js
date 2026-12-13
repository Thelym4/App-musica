// Análisis de audio en tiempo real (Web Audio API): espectro, onda, graves y detección de beats.
export const analysis = {
  analyser: null,
  freq: new Uint8Array(1024),
  wave: new Uint8Array(2048),
  bass: 0, // 0..1 suavizado
  mid: 0,
  treble: 0,
  energy: 0,
  beat: false, // true durante el fotograma en que se detecta un golpe
  beatPulse: 0, // decae de 1 a 0 tras cada golpe (útil para animaciones)
  active: false,
  _last: 0,
  _hist: [],
  _lastBeat: 0,
};

export function attachAnalyser(analyser) {
  analysis.analyser = analyser;
  analysis.freq = new Uint8Array(analyser.frequencyBinCount);
  analysis.wave = new Uint8Array(analyser.fftSize);
}

const avg = (arr, from, to) => {
  let s = 0;
  for (let i = from; i < to; i++) s += arr[i];
  return s / Math.max(1, to - from) / 255;
};

/** Actualiza los datos como mucho una vez por fotograma (lo llaman fondo y visualizadores). */
export function updateAnalysis(now = performance.now()) {
  if (now - analysis._last < 12) return analysis;
  const dt = Math.min(0.1, (now - analysis._last) / 1000);
  analysis._last = now;
  const a = analysis.analyser;
  if (!a || !analysis.active) {
    analysis.freq.fill(0);
    analysis.wave.fill(128);
    analysis.bass *= 0.9;
    analysis.mid *= 0.9;
    analysis.treble *= 0.9;
    analysis.energy *= 0.9;
    analysis.beatPulse = Math.max(0, analysis.beatPulse - dt * 3);
    analysis.beat = false;
    return analysis;
  }
  a.getByteFrequencyData(analysis.freq);
  a.getByteTimeDomainData(analysis.wave);
  const n = analysis.freq.length; // 1024 bins para fftSize 2048 (~21,5 Hz por bin a 44,1 kHz)
  const bass = avg(analysis.freq, 1, 8); // ~20-170 Hz
  const mid = avg(analysis.freq, 8, 90);
  const treble = avg(analysis.freq, 90, Math.min(n, 400));
  analysis.bass += (bass - analysis.bass) * 0.5;
  analysis.mid += (mid - analysis.mid) * 0.35;
  analysis.treble += (treble - analysis.treble) * 0.35;
  analysis.energy = analysis.bass * 0.5 + analysis.mid * 0.35 + analysis.treble * 0.15;

  // Beat: energía de graves claramente por encima de la media del último segundo.
  const h = analysis._hist;
  h.push(bass);
  if (h.length > 50) h.shift();
  const mean = h.reduce((s, v) => s + v, 0) / h.length;
  const variance = h.reduce((s, v) => s + (v - mean) ** 2, 0) / h.length;
  const threshold = mean * 1.15 + Math.sqrt(variance) * 0.9;
  analysis.beat = bass > threshold && bass > 0.35 && now - analysis._lastBeat > 260;
  if (analysis.beat) {
    analysis._lastBeat = now;
    analysis.beatPulse = 1;
  } else {
    analysis.beatPulse = Math.max(0, analysis.beatPulse - dt * 3.5);
  }
  return analysis;
}

/** Agrupa el espectro en `count` bandas con escala logarítmica (como un ecualizador real). */
export function bands(count, minBin = 2, maxBin = 700) {
  const out = new Float32Array(count);
  const f = analysis.freq;
  const max = Math.min(maxBin, f.length);
  const ratio = Math.log(max / minBin);
  for (let i = 0; i < count; i++) {
    const from = Math.floor(minBin * Math.exp((ratio * i) / count));
    const to = Math.max(from + 1, Math.floor(minBin * Math.exp((ratio * (i + 1)) / count)));
    let peak = 0;
    for (let j = from; j < to; j++) if (f[j] > peak) peak = f[j];
    // Realza ligeramente los agudos, que siempre llegan más débiles.
    const boost = 1 + (i / count) * 0.45;
    out[i] = Math.min(1, (peak / 255) * boost);
  }
  return out;
}
