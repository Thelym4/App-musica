<script>
  import Cover from './Cover.svelte';
  import Icon from './Icon.svelte';

  let { href, cover = null, covers = null, title, subtitle = '', round = false, onplay = null, icon = null, gradient = null } = $props();
</script>

<a class="card" {href}>
  <div class="art">
    {#if gradient}
      <div class="grad" style:background={gradient}><Icon name={icon || 'music'} size={40} /></div>
    {:else}
      <Cover {cover} {covers} size="s" {round} />
    {/if}
    {#if onplay}
      <button
        class="play"
        aria-label="Reproducir"
        onclick={(e) => {
          e.preventDefault();
          e.stopPropagation();
          onplay();
        }}><Icon name="play" size={20} /></button
      >
    {/if}
  </div>
  <div class="title" class:center={round}>{title}</div>
  {#if subtitle}<div class="sub" class:center={round}>{subtitle}</div>{/if}
</a>

<style>
  .card {
    display: flex;
    flex-direction: column;
    gap: 4px;
    padding: 10px;
    border-radius: var(--radius);
    transition: background 0.2s, transform 0.2s;
    min-width: 0;
  }
  .card:hover {
    background: var(--surface-2);
  }
  .art {
    position: relative;
    margin-bottom: 6px;
    box-shadow: 0 8px 24px rgba(0, 0, 0, 0.35);
    border-radius: calc(var(--radius) * 0.75);
  }
  .art :global(.cover.round) {
    box-shadow: none;
  }
  .grad {
    aspect-ratio: 1;
    border-radius: calc(var(--radius) * 0.75);
    display: grid;
    place-items: center;
    color: white;
  }
  .play {
    position: absolute;
    right: 8px;
    bottom: 8px;
    width: 44px;
    height: 44px;
    border-radius: 50%;
    display: grid;
    place-items: center;
    background: var(--accent);
    color: var(--on-accent);
    box-shadow: 0 6px 18px rgba(0, 0, 0, 0.45);
    opacity: 0;
    transform: translateY(8px);
    transition: all 0.2s;
  }
  .card:hover .play,
  .play:focus-visible {
    opacity: 1;
    transform: none;
  }
  .play:hover {
    transform: scale(1.06) !important;
  }
  .title {
    font-weight: 650;
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
  }
  .sub {
    font-size: 0.85rem;
    color: var(--text-dim);
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
  }
  .center {
    text-align: center;
  }
</style>
