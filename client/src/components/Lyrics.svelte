<script>
  import { api } from '../lib/api.js';
  import { activeLine, parseLrc } from '../lib/lyrics.js';
  import { player } from '../lib/player.svelte.js';
  import { toast } from '../lib/ui.svelte.js';

  let { track } = $props();
  let data = $state(null);
  let loading = $state(false);
  let box = $state();
  let userScrolled = false;
  let scrollTimer;

  $effect(() => {
    const id = track?.id;
    data = null;
    if (!id) return;
    loading = true;
    api
      .lyrics(id)
      .then((d) => {
        if (track?.id === id) data = d;
      })
      .catch(() => {})
      .finally(() => (loading = false));
  });

  const lines = $derived(parseLrc(data?.synced));
  const current = $derived(lines.length ? activeLine(lines, player.time) : -1);

  $effect(() => {
    if (current < 0 || !box || userScrolled) return;
    const el = box.querySelector(`[data-i="${current}"]`);
    if (el) box.scrollTo({ top: el.offsetTop - box.clientHeight * 0.38, behavior: 'smooth' });
  });

  function onScroll() {
    // Si el usuario se desplaza a mano, dejamos de seguir la canción durante unos segundos.
    userScrolled = true;
    clearTimeout(scrollTimer);
    scrollTimer = setTimeout(() => (userScrolled = false), 3500);
  }

  async function refresh() {
    loading = true;
    try {
      data = await api.refreshLyrics(track.id);
      if (!data.synced && !data.plain) toast('No se encontró la letra');
    } finally {
      loading = false;
    }
  }
</script>

<!-- svelte-ignore a11y_no_static_element_interactions -->
<div class="lyrics" bind:this={box} onwheel={onScroll} ontouchmove={onScroll}>
  {#if loading && !data}
    <p class="empty">Cargando letra…</p>
  {:else if lines.length}
    <div class="pad"></div>
    {#each lines as l, i}
      <button
        data-i={i}
        class="line"
        class:active={i === current}
        class:past={i < current}
        onclick={() => {
          userScrolled = false;
          player.seek(l.time);
        }}
      >
        {l.text || '♪'}
      </button>
    {/each}
    <div class="pad"></div>
  {:else if data?.plain}
    <pre class="plain">{data.plain}</pre>
  {:else}
    <div class="empty">
      <p>No hay letra para esta canción.</p>
      <button class="btn" onclick={refresh} disabled={loading}>Buscar letra</button>
    </div>
  {/if}
</div>

<style>
  .lyrics {
    height: 100%;
    overflow-y: auto;
    scrollbar-width: none;
    mask-image: linear-gradient(to bottom, transparent, #000 15%, #000 85%, transparent);
    -webkit-mask-image: linear-gradient(to bottom, transparent, #000 15%, #000 85%, transparent);
    padding: 0 8px;
  }
  .lyrics::-webkit-scrollbar {
    display: none;
  }
  .pad {
    height: 38%;
  }
  .line {
    display: block;
    width: 100%;
    text-align: left;
    font-size: clamp(1.3rem, 2.6vw, 2.1rem);
    font-weight: 800;
    line-height: 1.3;
    padding: 8px 0;
    color: color-mix(in srgb, var(--text) 45%, transparent);
    text-shadow: 0 2px 12px rgba(0, 0, 0, 0.5);
    transition: color 0.3s, transform 0.3s, filter 0.3s;
    transform-origin: left center;
    letter-spacing: -0.01em;
  }
  .line.past {
    color: color-mix(in srgb, var(--text) 55%, transparent);
  }
  .line.active {
    color: var(--text);
    transform: scale(1.04);
    text-shadow: 0 0 24px color-mix(in srgb, var(--accent) 60%, transparent);
  }
  .line:hover {
    color: var(--text);
  }
  .plain {
    white-space: pre-wrap;
    font-family: inherit;
    font-size: 1.15rem;
    line-height: 1.7;
    font-weight: 600;
    padding: 40px 0;
  }
  .empty {
    height: 100%;
    display: flex;
    flex-direction: column;
    align-items: center;
    justify-content: center;
    gap: 14px;
    color: var(--text-dim);
  }
</style>
