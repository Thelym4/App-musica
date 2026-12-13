// Ajustes del usuario guardados en el dispositivo.
const KEY = 'onda:settings';

const defaults = {
  theme: 'space',
  visualizer: 'auto', // auto (según tema) | bars | mirror | circle | wave | none
  motion: 'high', // high | low | off
  coverAccent: true, // usar el color de la carátula como acento
  barVisualizer: true, // mini visualizador en la barra del reproductor
  volume: 0.9,
  autoTheme: false, // cambiar el tema según el género de la canción
};

let saved = {};
try {
  saved = JSON.parse(localStorage.getItem(KEY) || '{}');
} catch {}

export const settings = $state({ ...defaults, ...saved });

$effect.root(() => {
  $effect(() => {
    localStorage.setItem(KEY, JSON.stringify(settings));
  });
});
