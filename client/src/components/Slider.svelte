<script>
  // Barra deslizante accesible (progreso de la canción, volumen).
  let { value = 0, max = 1, step = 0.001, buffered = 0, onchange, oninput = null, label = '', thick = false } = $props();
  let dragging = $state(false);
  let local = $state(0);
  const shown = $derived(dragging ? local : value);
  const pct = $derived(max ? Math.min(100, (shown / max) * 100) : 0);
  const bpct = $derived(max ? Math.min(100, (buffered / max) * 100) : 0);
</script>

<input
  type="range"
  class="slider"
  class:thick
  min="0"
  {max}
  {step}
  value={shown}
  aria-label={label}
  style="--p: {pct}%; --b: {bpct}%"
  onpointerdown={() => {
    dragging = true;
    local = value;
  }}
  oninput={(e) => {
    local = Number(e.currentTarget.value);
    dragging = true;
    oninput?.(local);
  }}
  onchange={(e) => {
    onchange?.(Number(e.currentTarget.value));
    dragging = false;
  }}
  onpointerup={() => setTimeout(() => (dragging = false), 50)}
/>

<style>
  .slider {
    -webkit-appearance: none;
    appearance: none;
    width: 100%;
    height: 16px;
    background: transparent;
    cursor: pointer;
    margin: 0;
    --track: 4px;
  }
  .slider.thick {
    --track: 6px;
  }
  .slider::-webkit-slider-runnable-track {
    height: var(--track);
    border-radius: 99px;
    background: linear-gradient(to right, var(--accent) var(--p), color-mix(in srgb, var(--text) 30%, transparent) var(--p), color-mix(in srgb, var(--text) 30%, transparent) var(--b), color-mix(in srgb, var(--text) 15%, transparent) var(--b));
  }
  .slider::-moz-range-track {
    height: var(--track);
    border-radius: 99px;
    background: linear-gradient(to right, var(--accent) var(--p), color-mix(in srgb, var(--text) 30%, transparent) var(--p), color-mix(in srgb, var(--text) 30%, transparent) var(--b), color-mix(in srgb, var(--text) 15%, transparent) var(--b));
  }
  .slider::-webkit-slider-thumb {
    -webkit-appearance: none;
    width: 14px;
    height: 14px;
    margin-top: calc((var(--track) - 14px) / 2);
    border-radius: 50%;
    background: var(--text);
    box-shadow: 0 0 0 4px color-mix(in srgb, var(--accent) 35%, transparent);
    opacity: 0;
    transition: opacity 0.15s;
  }
  .slider::-moz-range-thumb {
    width: 14px;
    height: 14px;
    border: 0;
    border-radius: 50%;
    background: var(--text);
    opacity: 0;
  }
  .slider:hover::-webkit-slider-thumb,
  .slider:focus-visible::-webkit-slider-thumb,
  .slider:active::-webkit-slider-thumb {
    opacity: 1;
  }
  .slider:hover::-moz-range-thumb,
  .slider:active::-moz-range-thumb {
    opacity: 1;
  }
  @media (hover: none) {
    .slider::-webkit-slider-thumb {
      opacity: 1;
    }
  }
</style>
