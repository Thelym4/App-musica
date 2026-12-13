<script>
  import { fmtDuration } from '../lib/api.js';
  import { player } from '../lib/player.svelte.js';
  import Cover from './Cover.svelte';
  import Icon from './Icon.svelte';

  let { kind, title, subtitle = '', subtitleHref = null, cover = null, covers = null, round = false, color = null, tracks = [], source = null, gradient = null, icon = null, menu = null, children } = $props();
  const total = $derived(tracks.reduce((s, t) => s + (t.duration || 0), 0));
  const isThis = $derived(player.source?.href && player.source.href === source?.href);
</script>

<header class="hero" style:--hero={color || 'var(--accent)'}>
  <div class="art">
    {#if gradient}
      <div class="grad" style:background={gradient}><Icon name={icon || 'music'} size={64} /></div>
    {:else}
      <Cover {cover} {covers} size="l" {round} />
    {/if}
  </div>
  <div class="info">
    <span class="kind">{kind}</span>
    <h1 class:long={title.length > 24}>{title}</h1>
    <p>
      {#if subtitle}{#if subtitleHref}<a href={subtitleHref}>{subtitle}</a>{:else}{subtitle}{/if} · {/if}{tracks.length} {tracks.length === 1 ? 'canción' : 'canciones'}{#if total} · {fmtDuration(total)}{/if}
    </p>
  </div>
</header>

<div class="actions">
  <button
    class="bigplay"
    disabled={!tracks.length}
    onclick={() => (isThis && player.current ? player.toggle() : player.playList(tracks, 0, { shuffle: false, source }))}
    aria-label="Reproducir"
  >
    <Icon name={isThis && player.playing ? 'pause' : 'play'} size={26} />
  </button>
  <button class="icon" disabled={!tracks.length} onclick={() => player.playList(tracks, 0, { shuffle: true, source })} aria-label="Aleatorio" title="Aleatorio">
    <Icon name="shuffle" size={24} />
  </button>
  {@render children?.()}
  {#if menu}
    <button class="icon" onclick={menu} aria-label="Más opciones"><Icon name="more-h" size={24} /></button>
  {/if}
</div>

<style>
  .hero {
    display: flex;
    align-items: flex-end;
    gap: 28px;
    padding: 28px 0 22px;
    position: relative;
  }
  .hero::before {
    content: '';
    position: absolute;
    inset: -80px -40px 0;
    background: linear-gradient(180deg, color-mix(in srgb, var(--hero) 40%, transparent), transparent);
    z-index: -1;
    border-radius: var(--radius);
    pointer-events: none;
  }
  .art {
    width: clamp(150px, 22vw, 232px);
    flex-shrink: 0;
    box-shadow: 0 18px 50px rgba(0, 0, 0, 0.5);
    border-radius: calc(var(--radius) * 0.75);
  }
  .grad {
    aspect-ratio: 1;
    display: grid;
    place-items: center;
    border-radius: calc(var(--radius) * 0.75);
    color: white;
  }
  .info {
    min-width: 0;
  }
  .kind {
    font-size: 0.78rem;
    font-weight: 700;
    text-transform: uppercase;
    letter-spacing: 0.08em;
  }
  h1 {
    font-size: clamp(2rem, 6vw, 4.5rem);
    line-height: 1.02;
    margin: 6px 0 12px;
    letter-spacing: -0.03em;
    overflow-wrap: anywhere;
  }
  h1.long {
    font-size: clamp(1.7rem, 4vw, 3rem);
  }
  p {
    margin: 0;
    color: var(--text-dim);
    font-weight: 500;
  }
  p :global(a) {
    color: var(--text);
    font-weight: 700;
  }
  p :global(a:hover) {
    text-decoration: underline;
  }
  .actions {
    display: flex;
    align-items: center;
    gap: 16px;
    padding: 8px 0 18px;
  }
  .bigplay {
    width: 58px;
    height: 58px;
    border-radius: 50%;
    display: grid;
    place-items: center;
    background: var(--accent);
    color: var(--on-accent);
    box-shadow: 0 8px 24px color-mix(in srgb, var(--accent) 45%, transparent);
    transition: transform 0.15s;
  }
  .bigplay:hover:not(:disabled) {
    transform: scale(1.06);
  }
  .bigplay:disabled,
  .icon:disabled {
    opacity: 0.4;
  }
  .icon {
    display: grid;
    place-items: center;
    width: 44px;
    height: 44px;
    border-radius: 50%;
    color: var(--text-dim);
  }
  .icon:hover:not(:disabled) {
    color: var(--text);
  }
  @media (max-width: 760px) {
    .hero {
      flex-direction: column;
      align-items: center;
      text-align: center;
      gap: 16px;
      padding-top: 8px;
    }
    .art {
      width: min(60vw, 240px);
    }
  }
</style>
