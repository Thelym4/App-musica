<script>
  import { coverUrl } from '../lib/api.js';
  import Icon from './Icon.svelte';

  let { cover = null, covers = null, size = 's', round = false, alt = '', class: cls = '' } = $props();
  let failed = $state(false);
  $effect(() => {
    cover;
    failed = false;
  });
</script>

<div class="cover {cls}" class:round>
  {#if covers && covers.length >= 4}
    <div class="grid">
      {#each covers.slice(0, 4) as c (c)}
        <img src={coverUrl(c, 's')} alt="" loading="lazy" decoding="async" />
      {/each}
    </div>
  {:else if (cover || covers?.[0]) && !failed}
    <img src={coverUrl(cover || covers[0], size)} {alt} loading="lazy" decoding="async" onerror={() => (failed = true)} />
  {:else}
    <div class="ph"><Icon name="music" size={28} /></div>
  {/if}
</div>

<style>
  .cover {
    position: relative;
    aspect-ratio: 1;
    border-radius: calc(var(--radius) * 0.75);
    overflow: hidden;
    background: var(--surface-2);
    flex-shrink: 0;
  }
  .cover.round {
    border-radius: 50%;
  }
  img {
    width: 100%;
    height: 100%;
    object-fit: cover;
    display: block;
  }
  .grid {
    display: grid;
    grid-template-columns: 1fr 1fr;
    width: 100%;
    height: 100%;
  }
  .ph {
    width: 100%;
    height: 100%;
    display: grid;
    place-items: center;
    color: var(--text-dim);
    background: linear-gradient(135deg, color-mix(in srgb, var(--accent) 35%, transparent), color-mix(in srgb, var(--accent-2) 25%, transparent));
  }
</style>
