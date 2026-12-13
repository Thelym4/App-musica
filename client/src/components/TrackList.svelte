<script>
  import { onDestroy } from 'svelte';
  import { trackMenu, toggleLike } from '../lib/actions.js';
  import { fmtTime } from '../lib/api.js';
  import { player } from '../lib/player.svelte.js';
  import { albumHref, artistHref } from '../lib/router.svelte.js';
  import { openMenu } from '../lib/ui.svelte.js';
  import Cover from './Cover.svelte';
  import Icon from './Icon.svelte';

  let {
    tracks = [],
    showCover = true,
    showAlbum = true,
    numbered = false,
    playlistId = null,
    source = null,
    onRemoved = null,
  } = $props();

  // Renderizado progresivo: listas de miles de canciones siguen siendo fluidas.
  let limit = $state(150);
  let sentinel = $state();
  let observer;
  $effect(() => {
    tracks;
    limit = 150;
  });
  $effect(() => {
    if (!sentinel) return;
    observer?.disconnect();
    observer = new IntersectionObserver((e) => {
      if (e[0].isIntersecting) limit += 250;
    }, { rootMargin: '800px' });
    observer.observe(sentinel);
  });
  onDestroy(() => observer?.disconnect());

  const visible = $derived(tracks.slice(0, limit));

  function play(i) {
    const t = tracks[i];
    if (player.current?.id === t.id) {
      player.toggle();
      return;
    }
    player.playList(tracks, i, { source });
  }

  function onRowClick(e, i) {
    if (e.target.closest('a, button')) return;
    play(i);
  }
</script>

<div class="list">
  {#each visible as t, i (t.id + '-' + i)}
    {@const isCurrent = player.current?.id === t.id}
    <div
      class="row"
      class:current={isCurrent}
      role="button"
      aria-label="{t.title} — {t.artist}"
      onclick={(e) => onRowClick(e, i)}
      oncontextmenu={(e) => openMenu(e, trackMenu(t, { playlistId, onRemoved }))}
      onkeydown={(e) => e.key === 'Enter' && play(i)}
      tabindex="0"
    >
      <div class="idx">
        {#if isCurrent && player.playing}
          <span class="eq"><i></i><i></i><i></i></span>
        {:else}
          <span class="num">{numbered && t.track_no ? t.track_no : i + 1}</span>
        {/if}
        <button class="playbtn" onclick={() => play(i)} aria-label={isCurrent && player.playing ? 'Pausar' : 'Reproducir'}>
          <Icon name={isCurrent && player.playing ? 'pause' : 'play'} size={16} />
        </button>
      </div>
      {#if showCover}
        <Cover cover={t.cover} class="thumb" />
      {/if}
      <div class="meta">
        <div class="title">{t.title}</div>
        <div class="sub">
          <a href={artistHref(t.artist)}>{t.artist}</a>
        </div>
      </div>
      {#if showAlbum}
        <div class="album">
          {#if t.album}<a href={albumHref(t.album, t.album_artist || t.artist)}>{t.album}</a>{/if}
        </div>
      {/if}
      <button class="like" class:on={t.liked} onclick={() => toggleLike(t)} aria-label="Me gusta">
        <Icon name={t.liked ? 'heart-fill' : 'heart'} size={17} />
      </button>
      <div class="dur">{fmtTime(t.duration)}</div>
      <button class="more" onclick={(e) => openMenu(e, trackMenu(t, { playlistId, onRemoved }))} aria-label="Más opciones">
        <Icon name="more-h" size={18} />
      </button>
    </div>
  {/each}
  {#if limit < tracks.length}
    <div bind:this={sentinel} class="sentinel"></div>
  {/if}
</div>

<style>
  .list {
    display: flex;
    flex-direction: column;
    gap: 2px;
  }
  .row {
    display: grid;
    grid-template-columns: 36px auto minmax(0, 1fr) minmax(0, 0.7fr) 36px 52px 36px;
    align-items: center;
    gap: 12px;
    padding: 6px 10px;
    border-radius: calc(var(--radius) * 0.7);
    cursor: pointer;
    transition: background 0.15s;
    outline: none;
  }
  .row:not(:has(.album)) {
    grid-template-columns: 36px auto minmax(0, 1fr) 36px 52px 36px;
  }
  .row:not(:has(:global(.thumb))) {
    grid-template-columns: 36px minmax(0, 1fr) minmax(0, 0.7fr) 36px 52px 36px;
  }
  .row:not(:has(:global(.thumb))):not(:has(.album)) {
    grid-template-columns: 36px minmax(0, 1fr) 36px 52px 36px;
  }
  .row:hover,
  .row:focus-visible {
    background: var(--surface-2);
  }
  .row :global(.thumb) {
    width: 44px;
    height: 44px;
  }
  .idx {
    position: relative;
    display: grid;
    place-items: center;
    color: var(--text-dim);
    font-variant-numeric: tabular-nums;
    font-size: 0.9rem;
  }
  .playbtn {
    position: absolute;
    inset: 0;
    display: none;
    place-items: center;
    color: var(--text);
  }
  @media (hover: hover) {
    .row:hover .playbtn {
      display: grid;
    }
    .row:hover .num,
    .row:hover .eq {
      visibility: hidden;
    }
  }
  .meta {
    min-width: 0;
  }
  .title {
    font-weight: 600;
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
  }
  .current .title {
    color: var(--accent);
  }
  .sub,
  .album {
    font-size: 0.86rem;
    color: var(--text-dim);
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
  }
  .sub a:hover,
  .album a:hover {
    color: var(--text);
    text-decoration: underline;
  }
  .dur {
    color: var(--text-dim);
    font-size: 0.85rem;
    text-align: right;
    font-variant-numeric: tabular-nums;
  }
  .like,
  .more {
    display: grid;
    place-items: center;
    color: var(--text-dim);
    width: 36px;
    height: 36px;
    border-radius: 50%;
  }
  .like:hover,
  .more:hover {
    color: var(--text);
  }
  .like.on {
    color: var(--accent);
  }
  @media (hover: hover) {
    .like:not(.on) {
      opacity: 0;
    }
    .row:hover .like {
      opacity: 1;
    }
  }
  .eq {
    display: flex;
    gap: 2px;
    align-items: flex-end;
    height: 14px;
  }
  .eq i {
    width: 3px;
    background: var(--accent);
    border-radius: 2px;
    animation: eq 0.9s ease-in-out infinite;
  }
  .eq i:nth-child(2) {
    animation-delay: -0.3s;
  }
  .eq i:nth-child(3) {
    animation-delay: -0.6s;
  }
  @keyframes eq {
    0%,
    100% {
      height: 3px;
    }
    50% {
      height: 14px;
    }
  }
  .sentinel {
    height: 1px;
  }
  @media (max-width: 760px) {
    .row,
    .row:not(:has(.album)) {
      grid-template-columns: auto minmax(0, 1fr) 36px;
      gap: 12px;
      padding: 6px 4px;
    }
    .row:not(:has(:global(.thumb))),
    .row:not(:has(:global(.thumb))):not(:has(.album)) {
      grid-template-columns: 28px minmax(0, 1fr) 36px;
    }
    .row:has(:global(.thumb)) .idx,
    .album,
    .dur,
    .like {
      display: none;
    }
    .row :global(.thumb) {
      width: 48px;
      height: 48px;
    }
  }
</style>
