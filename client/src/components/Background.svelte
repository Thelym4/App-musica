<script>
  // Fondo animado del tema activo, sincronizado con la música.
  import { onDestroy } from 'svelte';
  import { analysis, updateAnalysis } from '../lib/analysis.js';
  import cyberpunk from '../lib/backgrounds/cyberpunk.js';
  import dynamic from '../lib/backgrounds/dynamic.js';
  import fire from '../lib/backgrounds/fire.js';
  import nature from '../lib/backgrounds/nature.js';
  import ocean from '../lib/backgrounds/ocean.js';
  import sakura from '../lib/backgrounds/sakura.js';
  import space from '../lib/backgrounds/space.js';
  import synthwave from '../lib/backgrounds/synthwave.js';
  import { settings } from '../lib/settings.svelte.js';

  let { kind, colors } = $props();
  const factories = { space, nature, cyberpunk, synthwave, ocean, fire, sakura, dynamic };

  let canvas = $state();
  let renderer = null;
  let raf = 0;
  let last = 0;
  let w = 0, h = 0;

  function setup() {
    cancelAnimationFrame(raf);
    renderer = null;
    if (!canvas || !kind || !factories[kind]) return;
    const quality = settings.motion === 'low' ? 0.5 : 1;
    renderer = factories[kind](quality);
    resize();
    last = performance.now();
    if (settings.motion === 'off') {
      renderer.draw(canvas.getContext('2d'), 0, 0.016, analysis, colors);
      return;
    }
    raf = requestAnimationFrame(loop);
  }

  function resize() {
    if (!canvas) return;
    // Resolución reducida en pantallas grandes: el fondo no necesita nitidez y así ahorra batería.
    const scale = settings.motion === 'low' ? 0.5 : Math.min(1, 1600 / Math.max(innerWidth, innerHeight)) * Math.min(devicePixelRatio, 1.25);
    w = Math.round(innerWidth * scale);
    h = Math.round(innerHeight * scale);
    canvas.width = w;
    canvas.height = h;
    renderer?.resize(w, h);
    if (settings.motion === 'off' && renderer) renderer.draw(canvas.getContext('2d'), 0, 0.016, analysis, colors);
  }

  function loop(now) {
    raf = requestAnimationFrame(loop);
    if (document.hidden) return;
    const dt = Math.min(0.05, (now - last) / 1000);
    // En modo "bajo" se limita a ~30 fps
    if (settings.motion === 'low' && now - last < 32) return;
    last = now;
    updateAnalysis(now);
    renderer.draw(canvas.getContext('2d'), now / 1000, dt, analysis, colors);
  }

  $effect(() => {
    kind;
    settings.motion;
    setup();
  });

  onDestroy(() => cancelAnimationFrame(raf));
</script>

<svelte:window onresize={resize} />

{#if kind}
  <canvas bind:this={canvas} class="bg" aria-hidden="true"></canvas>
{/if}
<div class="veil" aria-hidden="true"></div>

<style>
  .bg {
    position: fixed;
    inset: 0;
    width: 100vw;
    height: 100vh;
    height: 100dvh;
    z-index: -2;
    display: block;
  }
  .veil {
    position: fixed;
    inset: 0;
    z-index: -1;
    pointer-events: none;
    background: radial-gradient(ellipse at center, transparent 30%, rgba(0, 0, 0, 0.45) 100%), rgba(0, 0, 0, 0.18);
  }
</style>
