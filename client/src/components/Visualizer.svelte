<script>
  import { onDestroy, onMount } from 'svelte';
  import { updateAnalysis } from '../lib/analysis.js';
  import { drawers } from '../lib/visualizers.js';

  let { style = 'bars', compact = false, inner = null, class: cls = '' } = $props();
  let canvas;
  let raf = 0;

  function colors() {
    const cs = getComputedStyle(canvas);
    return { accent: cs.getPropertyValue('--accent').trim() || '#8b5cf6', accent2: cs.getPropertyValue('--accent-2').trim() || '#22d3ee' };
  }

  let cached = null;
  let frame = 0;
  function loop(now) {
    raf = requestAnimationFrame(loop);
    if (document.hidden || !canvas) return;
    const dpr = Math.min(devicePixelRatio || 1, 2);
    const w = canvas.clientWidth, h = canvas.clientHeight;
    if (!w || !h) return;
    if (canvas.width !== Math.round(w * dpr) || canvas.height !== Math.round(h * dpr)) {
      canvas.width = Math.round(w * dpr);
      canvas.height = Math.round(h * dpr);
    }
    if (!cached || frame++ % 30 === 0) cached = colors();
    updateAnalysis(now);
    const ctx = canvas.getContext('2d');
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    ctx.clearRect(0, 0, w, h);
    drawers[style]?.(ctx, w, h, { ...cached, compact, inner });
  }

  onMount(() => (raf = requestAnimationFrame(loop)));
  onDestroy(() => cancelAnimationFrame(raf));
</script>

<canvas bind:this={canvas} class="viz {cls}" aria-hidden="true"></canvas>

<style>
  .viz {
    width: 100%;
    height: 100%;
    display: block;
  }
</style>
