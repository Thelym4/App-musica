<script>
  import { fmtTime } from '../lib/api.js';
  import { player } from '../lib/player.svelte.js';
  import { ui } from '../lib/ui.svelte.js';
  import Cover from './Cover.svelte';
  import Icon from './Icon.svelte';
</script>

{#if ui.queueOpen}
  <aside class="queue glass">
    <header>
      <h3>Cola de reproducción</h3>
      <button class="icon" onclick={() => (ui.queueOpen = false)} aria-label="Cerrar"><Icon name="close" size={20} /></button>
    </header>
    <div class="scroll">
      {#if player.current}
        <h4>Sonando ahora</h4>
        <div class="item current">
          <Cover cover={player.current.cover} />
          <div class="meta"><div>{player.current.title}</div><small>{player.current.artist}</small></div>
        </div>
      {/if}
      {#if player.upNext.length}
        <h4>A continuación {#if player.source?.label}<span>· {player.source.label}</span>{/if}</h4>
        {#each player.upNext.slice(0, 200) as t, i (i + '-' + t.id)}
          <div class="item">
            <button class="main" onclick={() => player.jumpTo(player.pos + 1 + i)}>
              <Cover cover={t.cover} />
              <div class="meta"><div>{t.title}</div><small>{t.artist}</small></div>
              <span class="dur">{fmtTime(t.duration)}</span>
            </button>
            <button class="icon rm" onclick={() => player.removeFromQueue(player.pos + 1 + i)} aria-label="Quitar"><Icon name="close" size={16} /></button>
          </div>
        {/each}
      {:else}
        <p class="empty">No hay más canciones en la cola.</p>
      {/if}
    </div>
  </aside>
{/if}

<style>
  .queue {
    display: flex;
    flex-direction: column;
    min-height: 0;
    border-radius: var(--radius);
    padding: 14px 10px 10px;
    animation: slide 0.25s ease-out;
  }
  @keyframes slide {
    from {
      transform: translateX(30px);
      opacity: 0;
    }
  }
  header {
    display: flex;
    align-items: center;
    justify-content: space-between;
    padding: 0 6px 8px;
  }
  h3 {
    margin: 0;
    font-size: 1.05rem;
  }
  h4 {
    font-size: 0.8rem;
    color: var(--text-dim);
    text-transform: uppercase;
    letter-spacing: 0.06em;
    margin: 14px 6px 6px;
  }
  h4 span {
    text-transform: none;
    letter-spacing: 0;
  }
  .scroll {
    overflow-y: auto;
    min-height: 0;
  }
  .item {
    display: flex;
    align-items: center;
    gap: 6px;
    border-radius: calc(var(--radius) * 0.6);
  }
  .item:hover {
    background: var(--surface-2);
  }
  .item.current {
    padding: 6px;
    gap: 10px;
  }
  .item.current .meta div {
    color: var(--accent);
  }
  .main {
    flex: 1;
    min-width: 0;
    display: flex;
    align-items: center;
    gap: 10px;
    padding: 6px;
    text-align: left;
  }
  .item :global(.cover) {
    width: 40px;
    height: 40px;
  }
  .meta {
    flex: 1;
    min-width: 0;
  }
  .meta div {
    font-weight: 600;
    font-size: 0.9rem;
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
  }
  .meta small {
    color: var(--text-dim);
    display: block;
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
  }
  .dur {
    font-size: 0.78rem;
    color: var(--text-dim);
  }
  .icon {
    display: grid;
    place-items: center;
    width: 32px;
    height: 32px;
    border-radius: 50%;
    color: var(--text-dim);
  }
  .icon:hover {
    color: var(--text);
  }
  .rm {
    opacity: 0;
  }
  .item:hover .rm {
    opacity: 1;
  }
  .empty {
    color: var(--text-dim);
    padding: 10px 6px;
    font-size: 0.9rem;
  }
  @media (max-width: 760px) {
    .queue {
      position: fixed;
      inset: 0;
      z-index: 45;
      border-radius: 0;
      padding-top: calc(14px + env(safe-area-inset-top));
      background: color-mix(in srgb, var(--bg) 94%, transparent);
    }
    .rm {
      opacity: 1;
    }
  }
</style>
