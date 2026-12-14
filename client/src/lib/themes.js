// Temas: colores, tipografía, fondo animado y visualizador por defecto.
const SANS = '"Inter", "Segoe UI Variable Text", "Segoe UI", system-ui, -apple-system, Roboto, sans-serif';
const MONO = '"JetBrains Mono", "Cascadia Code", "Consolas", ui-monospace, monospace';
const ROUND = '"Nunito", "Segoe UI Variable Text", "Segoe UI", system-ui, sans-serif';

export const themes = [
  {
    id: 'space',
    name: 'Espacial',
    emoji: '🌌',
    description: 'Viaje entre estrellas y nebulosas que aceleran con los graves',
    background: 'space',
    visualizer: 'circle',
    preview: 'radial-gradient(circle at 30% 30%, #4c1d95, #0b0b20 60%), #05050f',
    vars: {
      '--bg': '#05050f',
      '--surface': 'rgba(18, 16, 40, 0.55)',
      '--surface-2': 'rgba(40, 34, 84, 0.55)',
      '--border': 'rgba(160, 140, 255, 0.14)',
      '--text': '#ece9ff',
      '--text-dim': '#a29cc8',
      '--accent': '#8b5cf6',
      '--accent-2': '#22d3ee',
      '--font': SANS,
    },
  },
  {
    id: 'nature',
    name: 'Naturaleza',
    emoji: '🌿',
    description: 'Auroras boreales y luciérnagas sobre un bosque nocturno',
    background: 'nature',
    visualizer: 'mirror',
    preview: 'linear-gradient(180deg, #0f3d3e, #052e16 70%, #021a0c)',
    vars: {
      '--bg': '#03140c',
      '--surface': 'rgba(8, 40, 28, 0.55)',
      '--surface-2': 'rgba(20, 70, 48, 0.55)',
      '--border': 'rgba(134, 239, 172, 0.14)',
      '--text': '#e8fff1',
      '--text-dim': '#9cc9ad',
      '--accent': '#4ade80',
      '--accent-2': '#a3e635',
      '--font': ROUND,
    },
  },
  {
    id: 'cyberpunk',
    name: 'Cyberpunk',
    emoji: '🌆',
    description: 'Neón, ciudad nocturna, lluvia digital y glitch en cada golpe',
    background: 'cyberpunk',
    visualizer: 'bars',
    preview: 'linear-gradient(180deg, #1a0033, #3b0764 60%, #ff2a6d 140%)',
    vars: {
      '--bg': '#0a0014',
      '--surface': 'rgba(26, 4, 46, 0.6)',
      '--surface-2': 'rgba(60, 10, 90, 0.55)',
      '--border': 'rgba(255, 42, 109, 0.28)',
      '--text': '#f5f3ff',
      '--text-dim': '#b8a6d9',
      '--accent': '#ff2a6d',
      '--accent-2': '#05d9e8',
      '--font': MONO,
      '--radius': '4px',
      '--heading-transform': 'uppercase',
      '--heading-spacing': '0.06em',
    },
  },
  {
    id: 'synthwave',
    name: 'Synthwave',
    emoji: '📼',
    description: 'Atardecer retro de los 80 con rejilla infinita',
    background: 'synthwave',
    visualizer: 'mirror',
    preview: 'linear-gradient(180deg, #2b1055, #d53369 70%, #ffb86c)',
    vars: {
      '--bg': '#12052a',
      '--surface': 'rgba(36, 10, 66, 0.55)',
      '--surface-2': 'rgba(80, 20, 110, 0.5)',
      '--border': 'rgba(255, 120, 200, 0.2)',
      '--text': '#fff0fb',
      '--text-dim': '#d4a5d8',
      '--accent': '#ff6ac1',
      '--accent-2': '#ffb86c',
      '--font': SANS,
      '--heading-transform': 'uppercase',
      '--heading-spacing': '0.04em',
    },
  },
  {
    id: 'ocean',
    name: 'Océano',
    emoji: '🌊',
    description: 'Olas, burbujas y rayos de luz bajo el agua',
    background: 'ocean',
    visualizer: 'wave',
    preview: 'linear-gradient(180deg, #0ea5e9, #075985 50%, #082f49)',
    vars: {
      '--bg': '#031525',
      '--surface': 'rgba(6, 40, 66, 0.55)',
      '--surface-2': 'rgba(12, 74, 110, 0.5)',
      '--border': 'rgba(125, 211, 252, 0.16)',
      '--text': '#e6f7ff',
      '--text-dim': '#8fbcd4',
      '--accent': '#38bdf8',
      '--accent-2': '#2dd4bf',
      '--font': ROUND,
    },
  },
  {
    id: 'fire',
    name: 'Fuego',
    emoji: '🔥',
    description: 'Brasas y llamas que crecen con los graves',
    background: 'fire',
    visualizer: 'bars',
    preview: 'linear-gradient(0deg, #f97316, #7c2d12 45%, #1c0a05)',
    vars: {
      '--bg': '#0f0603',
      '--surface': 'rgba(40, 14, 6, 0.6)',
      '--surface-2': 'rgba(80, 28, 10, 0.5)',
      '--border': 'rgba(251, 146, 60, 0.18)',
      '--text': '#fff4ec',
      '--text-dim': '#d6a98d',
      '--accent': '#f97316',
      '--accent-2': '#facc15',
      '--font': SANS,
    },
  },
  {
    id: 'sakura',
    name: 'Lo-fi Sakura',
    emoji: '🌸',
    description: 'Atardecer tranquilo con pétalos de cerezo, ideal para estudiar',
    background: 'sakura',
    visualizer: 'wave',
    preview: 'linear-gradient(180deg, #fbcfe8, #f9a8d4 40%, #7c3aed 120%)',
    vars: {
      '--bg': '#1d0f1f',
      '--surface': 'rgba(50, 22, 48, 0.5)',
      '--surface-2': 'rgba(90, 40, 80, 0.45)',
      '--border': 'rgba(249, 168, 212, 0.2)',
      '--text': '#fff1f7',
      '--text-dim': '#dcb3c8',
      '--accent': '#f472b6',
      '--accent-2': '#fdba74',
      '--font': ROUND,
    },
  },
  {
    id: 'dynamic',
    name: 'Dinámico',
    emoji: '🎨',
    description: 'Los colores salen de la carátula de cada canción',
    background: 'dynamic',
    visualizer: 'circle',
    preview: 'conic-gradient(from 90deg, #f43f5e, #f59e0b, #10b981, #3b82f6, #8b5cf6, #f43f5e)',
    dynamic: true,
    vars: {
      '--bg': '#0a0a0f',
      '--surface': 'rgba(20, 20, 28, 0.55)',
      '--surface-2': 'rgba(50, 50, 64, 0.5)',
      '--border': 'rgba(255, 255, 255, 0.1)',
      '--text': '#f5f5f7',
      '--text-dim': '#a1a1aa',
      '--accent': '#a78bfa',
      '--accent-2': '#f472b6',
      '--font': SANS,
    },
  },
  {
    id: 'minimal',
    name: 'Minimal OLED',
    emoji: '🖤',
    description: 'Negro puro, elegante y con el máximo ahorro de batería',
    background: null,
    visualizer: 'bars',
    preview: '#000',
    vars: {
      '--bg': '#000000',
      '--surface': 'rgba(18, 18, 18, 0.9)',
      '--surface-2': 'rgba(32, 32, 32, 0.9)',
      '--border': 'rgba(255, 255, 255, 0.08)',
      '--text': '#ffffff',
      '--text-dim': '#9a9a9a',
      '--accent': '#ffffff',
      '--accent-2': '#9a9a9a',
      '--font': SANS,
    },
  },
];

export const themeById = (id) => themes.find((t) => t.id === id) || themes[0];

// Tema automático según el género de la canción.
const GENRE_THEMES = [
  [/metal|rock|punk|hardcore/i, 'fire'],
  [/electr|techno|house|edm|dance|dubstep|trance|drum/i, 'cyberpunk'],
  [/synth|80s|retro|disco|funk/i, 'synthwave'],
  [/lo-?fi|chill|jazz|ambient|study|acoustic|j-?pop|anime/i, 'sakura'],
  [/classical|cl[aá]sica|piano|new age|folk|country/i, 'nature'],
  [/reggae|latin|reggaet|salsa|bachata|tropical|pop/i, 'ocean'],
  [/hip.?hop|rap|trap|r&b|soul/i, 'space'],
];
export function themeForGenre(genre) {
  for (const [re, id] of GENRE_THEMES) if (re.test(genre || '')) return id;
  return null;
}

export const visualizerStyles = [
  { id: 'auto', name: 'Según el tema' },
  { id: 'bars', name: 'Prisma' },
  { id: 'mirror', name: 'Espejo' },
  { id: 'circle', name: 'Órbita' },
  { id: 'led', name: 'Matriz LED' },
  { id: 'pills', name: 'Cápsulas' },
  { id: 'meter', name: 'Vúmetro' },
  { id: 'tunnel', name: 'Túnel' },
  { id: 'skyline', name: 'Horizonte' },
  { id: 'helix', name: 'Doble hélice' },
  { id: 'blackhole', name: 'Agujero negro' },
  { id: 'nebula', name: 'Nebulosa' },
  { id: 'wave', name: 'Onda de luz' },
  { id: 'nova', name: 'Supernova' },
  { id: 'none', name: 'Desactivado' },
];

// Utilidades de color
export function hexToRgb(hex) {
  const h = (hex || '#888888').replace('#', '');
  return [parseInt(h.slice(0, 2), 16), parseInt(h.slice(2, 4), 16), parseInt(h.slice(4, 6), 16)];
}

export function rgbToHsl(r, g, b) {
  r /= 255; g /= 255; b /= 255;
  const max = Math.max(r, g, b), min = Math.min(r, g, b);
  let h = 0, s = 0;
  const l = (max + min) / 2;
  if (max !== min) {
    const d = max - min;
    s = l > 0.5 ? d / (2 - max - min) : d / (max + min);
    h = max === r ? (g - b) / d + (g < b ? 6 : 0) : max === g ? (b - r) / d + 2 : (r - g) / d + 4;
    h *= 60;
  }
  return [h, s * 100, l * 100];
}

/** Ajusta un color de carátula para que sea un acento legible sobre fondo oscuro. */
export function accentFromCover(hex) {
  const [h, s, l] = rgbToHsl(...hexToRgb(hex));
  const sat = Math.max(55, Math.min(90, s + 15));
  const light = Math.max(60, Math.min(72, l + 15));
  return { accent: `hsl(${h.toFixed(0)} ${sat}% ${light}%)`, accent2: `hsl(${((h + 40) % 360).toFixed(0)} ${sat}% ${light - 5}%)`, hue: h };
}
