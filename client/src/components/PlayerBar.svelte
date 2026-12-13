<script>
  import { toggleLike, trackMenu } from '../lib/actions.js';
  import { fmtTime } from '../lib/api.js';
  import { player } from '../lib/player.svelte.js';
  import { artistHref } from '../lib/router.svelte.js';
  import { settings } from '../lib/settings.svelte.js';
  import { openMenu, ui } from '../lib/ui.svelte.js';
  import Cover from './Cover.svelte';
  import Icon from './Icon.svelte';
  import Slider from './Slider.svelte';
  import Visualizer from './Visualizer.svelte';

  let { vizStyle } = $props();
  const t = $derived(player.current);
  const volIcon = $derived(player.muted || settings.volume === 0 ? 'volume-x' : settings.volume < 0.5 ? 'volume-low' : 'volume');

  // Gestos en móvil: deslizar el mini reproductor para cambiar de canción.
  let sx = 0, sy = 0, dx = $state(0);
  function ts(e) {
    sx = e.touches[0].clientX;
    sy = e.touches[0].clientY;
  }
  function tm(e) {
    const x = e.touches[0].clientX - sx;
    if (Math.abs(x) > Math.abs(e.touches[0].clientY - sy)) dx = x;
  }
  function te() {
    if (dx < -70) player.next();
    else if (dx > 70) player.prev();
    dx = 0;
  }
</script>

{#if t}
  <div class="bar glass">
    <!-- Progreso fino en móvil -->
    <div class="mprog"><div style:width="{player.duration ? (player.time / player.duration) * 100 : 0}%"></div></div>

    <div
      class="left"
      role="button"
      tabindex="0"
      onclick={(e) => !e.target.closest('a,button') && (ui.nowPlaying = true)}
      onkeydown={(e) => e.key === 'Enter' && (ui.nowPlaying = true)}
      ontouchstart={ts}
      ontouchmove={tm}
      ontouchend={te}
      style:transform="translateX({dx * 0.4}px)"
    >
      <Cover cover={t.cover} class="art" />
      <div class="meta">
        <div class="title">{t.title}</div>
        <a class="artist" href={artistHref(t.artist)}>{t.artist}</a>
      </div>
      <button class="icon like" class:on={t.liked} onclick={() => toggleLike(t)} aria-label="Me gusta">
        <Icon name={t.liked ? 'heart-fill' : 'heart'} size={19} />
      </button>
      <button class="icon mobile-play" onclick={() => player.toggle()} aria-label={player.playing ? 'Pausar' : 'Reproducir'}>
        <Icon name={player.playing ? 'pause' : 'play'} size={26} />
      </button>
    </div>

    <div class="center">
      <div class="controls">
        <button class="icon" class:on={player.shuffle} onclick={() => player.toggleShuffle()} aria-label="Aleatorio" title="Aleatorio">
          <Icon name="shuffle" size={18} />
        </button>
        <button class="icon" onclick={() => player.prev()} aria-label="Anterior"><Icon name="prev" size={20} /></button>
        <button class="play" onclick={() => player.toggle()} aria-label={player.playing ? 'Pausar' : 'Reproducir'} class:loading={player.loading}>
          <Icon name={player.playing ? 'pause' : 'play'} size={20} />
        </button>
        <button class="icon" onclick={() => player.next()} aria-label="Siguiente"><Icon name="next" size={20} /></button>
        <button class="icon" class:on={player.repeat !== 'off'} onclick={() => player.cycleRepeat()} aria-label="Repetir" title="Repetir">
          <Icon name={player.repeat === 'one' ? 'repeat-one' : 'repeat'} size={18} />
        </button>
      </div>
      <div class="progress">
        <span>{fmtTime(player.time)}</span>
        <Slider value={player.time} max={player.duration || 1} buffered={player.buffered} step={0.1} label="Posición" onchange={(v) => player.seek(v)} />
        <span>{fmtTime(player.duration)}</span>
      </div>
    </div>

    <div class="right">
      {#if settings.barVisualizer && vizStyle !== 'none' && settings.motion !== 'off'}
        <div class="miniviz"><Visualizer style={vizStyle === 'circle' ? 'mirror' : vizStyle} compact /></div>
      {/if}
      <button class="icon" onclick={() => (ui.nowPlaying = 'lyrics')} aria-label="Letra" title="Letra"><Icon name="mic" size={18} /></button>
      <button class="icon" class:on={ui.queueOpen} onclick={() => (ui.queueOpen = !ui.queueOpen)} aria-label="Cola" title="Cola"><Icon name="queue" size={18} /></button>
      <button class="icon" onclick={() => player.toggleMute()} aria-label="Silenciar"><Icon name={volIcon} size={18} /></button>
      <div class="vol">
        <Slider value={player.muted ? 0 : settings.volume} max={1} step={0.01} label="Volumen" oninput={(v) => player.setVolume(v)} onchange={(v) => player.setVolume(v)} />
      </div>
      <button class="icon" onclick={(e) => openMenu(e, trackMenu(t))} aria-label="Más"><Icon name="more-h" size={18} /></button>
      <button class="icon" onclick={() => (ui.nowPlaying = true)} aria-label="Pantalla completa" title="Pantalla completa"><Icon name="maximize" size={18} /></button>
    </div>
  </div>
{/if}

<style>
  .bar {
    position: relative;
    display: grid;
    grid-template-columns: minmax(180px, 1fr) minmax(320px, 1.4fr) minmax(180px, 1fr);
    align-items: center;
    gap: 16px;
    padding: 10px 16px;
    border-radius: var(--radius);
  }
  .left {
    display: flex;
    align-items: center;
    gap: 12px;
    min-width: 0;
    cursor: pointer;
    transition: transform 0.1s;
  }
  .left :global(.art) {
    width: 56px;
    height: 56px;
    box-shadow: 0 4px 14px rgba(0, 0, 0, 0.4);
  }
  .meta {
    min-width: 0;
  }
  .title {
    font-weight: 650;
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
  }
  .artist {
    display: block;
    font-size: 0.85rem;
    color: var(--text-dim);
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
  }
  .artist:hover {
    color: var(--text);
    text-decoration: underline;
  }
  .icon {
    display: grid;
    place-items: center;
    width: 36px;
    height: 36px;
    border-radius: 50%;
    color: var(--text-dim);
    flex-shrink: 0;
    transition: color 0.15s, transform 0.1s;
  }
  .icon:hover {
    color: var(--text);
  }
  .icon:active {
    transform: scale(0.92);
  }
  .icon.on {
    color: var(--accent);
  }
  .center {
    display: flex;
    flex-direction: column;
    align-items: center;
    gap: 4px;
  }
  .controls {
    display: flex;
    align-items: center;
    gap: 14px;
  }
  .play {
    width: 40px;
    height: 40px;
    border-radius: 50%;
    display: grid;
    place-items: center;
    background: var(--text);
    color: var(--bg);
    transition: transform 0.12s;
  }
  .play:hover {
    transform: scale(1.06);
  }
  .play.loading {
    animation: pulse 1s ease-in-out infinite;
  }
  @keyframes pulse {
    50% {
      opacity: 0.6;
    }
  }
  .progress {
    display: flex;
    align-items: center;
    gap: 10px;
    width: 100%;
    font-size: 0.75rem;
    color: var(--text-dim);
    font-variant-numeric: tabular-nums;
  }
  .progress span {
    min-width: 40px;
    text-align: center;
  }
  .right {
    display: flex;
    align-items: center;
    justify-content: flex-end;
    gap: 4px;
  }
  .miniviz {
    width: 90px;
    height: 30px;
    margin-right: 6px;
    opacity: 0.9;
  }
  .vol {
    width: 100px;
  }
  .mobile-play,
  .mprog {
    display: none;
  }
  @media (max-width: 1100px) {
    .miniviz {
      display: none;
    }
  }
  @media (max-width: 760px) {
    .bar {
      grid-template-columns: 1fr;
      padding: 8px 8px 10px;
      margin: 0 8px;
      overflow: hidden;
    }
    .center,
    .right {
      display: none;
    }
    .mobile-play {
      display: grid;
      color: var(--text);
    }
    .left :global(.art) {
      width: 44px;
      height: 44px;
    }
    .meta {
      flex: 1;
    }
    .mprog {
      display: block;
      position: absolute;
      left: 10px;
      right: 10px;
      bottom: 3px;
      height: 2px;
      background: color-mix(in srgb, var(--text) 20%, transparent);
      border-radius: 2px;
    }
    .mprog div {
      height: 100%;
      background: var(--text);
      border-radius: 2px;
    }
  }
</style>
