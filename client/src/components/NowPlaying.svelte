<script>
  import { toggleLike, trackMenu } from '../lib/actions.js';
  import { coverUrl, fmtTime } from '../lib/api.js';
  import { player } from '../lib/player.svelte.js';
  import { albumHref, artistHref, navigate } from '../lib/router.svelte.js';
  import { settings } from '../lib/settings.svelte.js';
  import { visualizerStyles } from '../lib/themes.js';
  import { openMenu, toast, ui } from '../lib/ui.svelte.js';
  import Cover from './Cover.svelte';
  import Icon from './Icon.svelte';
  import Lyrics from './Lyrics.svelte';
  import Slider from './Slider.svelte';
  import Visualizer from './Visualizer.svelte';

  let { vizStyle } = $props();
  const t = $derived(player.current);
  const scene = $derived(settings.motion !== 'off' && ['blackhole', 'nebula', 'tunnel', 'nova'].includes(vizStyle));
  let pane = $state(ui.nowPlaying === 'lyrics' ? 'lyrics' : 'viz');
  let wide = $state(innerWidth > 1000);

  // Gestos: deslizar hacia abajo para cerrar, a los lados para cambiar de canción.
  let sx = 0, sy = 0, dy = $state(0), dx = $state(0), dragging = false;
  function ts(e) {
    if (e.target.closest('.lyrics, input, .viz-picker')) return;
    dragging = true;
    sx = e.touches[0].clientX;
    sy = e.touches[0].clientY;
  }
  function tm(e) {
    if (!dragging) return;
    const x = e.touches[0].clientX - sx, y = e.touches[0].clientY - sy;
    if (Math.abs(y) > Math.abs(x)) dy = Math.max(0, y);
    else dx = x;
  }
  function te() {
    if (!dragging) return;
    dragging = false;
    if (dy > 120) close();
    else if (dx < -80) player.next();
    else if (dx > 80) player.prev();
    dx = dy = 0;
  }
  function close() {
    ui.nowPlaying = false;
  }

  const sleepOptions = [0, 15, 30, 45, 60, 90];
  function sleepMenu(e) {
    openMenu(
      e,
      sleepOptions.map((m) => ({
        label: m ? `${m} minutos` : 'Desactivar temporizador',
        icon: m ? 'moon' : 'close',
        action: () => {
          player.setSleepTimer(m);
          toast(m ? `La música se detendrá en ${m} min` : 'Temporizador desactivado');
        },
      })),
    );
  }
  function vizMenu(e) {
    openMenu(e, visualizerStyles.map((v) => ({ label: v.name + (settings.visualizer === v.id ? '  ✓' : ''), icon: 'bars', action: () => (settings.visualizer = v.id) })));
  }
  const sleepLeft = $derived(player.sleepAt ? Math.max(0, Math.round((player.sleepAt - Date.now()) / 60000)) : null);
</script>

<svelte:window onresize={() => (wide = innerWidth > 1000)} />

{#if t}
  <div
    class="np"
    style:--np-color={t.color || 'var(--accent)'}
    style:transform="translateY({dy}px)"
    ontouchstart={ts}
    ontouchmove={tm}
    ontouchend={te}
    role="dialog"
    tabindex="-1"
    aria-modal="true"
    aria-label="Reproduciendo ahora"
  >
    {#if t.cover}<div class="blur" style:background-image="url({coverUrl(t.cover, 's')})"></div>{/if}

    <header>
      <button class="icon" onclick={close} aria-label="Cerrar"><Icon name="chevron-down" size={26} /></button>
      <div class="src">
        <small>Reproduciendo desde</small>
        <span>{player.source?.label || 'Tu biblioteca'}</span>
      </div>
      <button class="icon" onclick={(e) => openMenu(e, trackMenu(t))} aria-label="Más"><Icon name="more-h" size={22} /></button>
    </header>

    <div class="body" class:wide>
      <div class="stage" style:transform="translateX({dx * 0.5}px)">
        {#if pane === 'lyrics' && !wide}
          <Lyrics track={t} />
        {:else}
          <div class="art-wrap" class:circle={vizStyle === 'circle'}>
            {#if vizStyle !== 'none' && settings.motion !== 'off'}
              <div class="viz" class:scene class:around={vizStyle === 'circle'}>
                <Visualizer style={vizStyle} />
              </div>
            {/if}
            {#if !scene}<Cover cover={t.cover} size="l" class="big {vizStyle === 'circle' ? 'round-art' : ''} {player.playing ? 'playing' : ''}" round={vizStyle === 'circle'} />{/if}
          </div>
        {/if}
      </div>
      {#if wide}
        <div class="side-lyrics"><Lyrics track={t} /></div>
      {/if}
    </div>

    <footer>
      <div class="info">
        <div class="meta">
          <h2>{t.title}</h2>
          <p>
            <a href={artistHref(t.artist)} onclick={close}>{t.artist}</a>
            {#if t.album}· <a href={albumHref(t.album, t.album_artist || t.artist)} onclick={close}>{t.album}</a>{/if}
          </p>
        </div>
        <button class="icon like" class:on={t.liked} onclick={() => toggleLike(t)} aria-label="Me gusta">
          <Icon name={t.liked ? 'heart-fill' : 'heart'} size={26} />
        </button>
      </div>

      <div class="progress">
        <Slider value={player.time} max={player.duration || 1} buffered={player.buffered} step={0.1} thick label="Posición" onchange={(v) => player.seek(v)} />
        <div class="times"><span>{fmtTime(player.time)}</span><span>-{fmtTime((player.duration || 0) - player.time)}</span></div>
      </div>

      <div class="controls">
        <button class="icon" class:on={player.shuffle} onclick={() => player.toggleShuffle()} aria-label="Aleatorio"><Icon name="shuffle" size={22} /></button>
        <button class="icon lg" onclick={() => player.prev()} aria-label="Anterior"><Icon name="prev" size={30} /></button>
        <button class="play" onclick={() => player.toggle()} aria-label={player.playing ? 'Pausar' : 'Reproducir'}>
          <Icon name={player.playing ? 'pause' : 'play'} size={30} />
        </button>
        <button class="icon lg" onclick={() => player.next()} aria-label="Siguiente"><Icon name="next" size={30} /></button>
        <button class="icon" class:on={player.repeat !== 'off'} onclick={() => player.cycleRepeat()} aria-label="Repetir">
          <Icon name={player.repeat === 'one' ? 'repeat-one' : 'repeat'} size={22} />
        </button>
      </div>

      <div class="extras">
        {#if !wide}
          <button class="chip" class:on={pane === 'lyrics'} onclick={() => (pane = pane === 'lyrics' ? 'viz' : 'lyrics')}>
            <Icon name="mic" size={16} /> Letra
          </button>
        {/if}
        <button class="chip viz-picker" onclick={vizMenu}><Icon name="bars" size={16} /> Visualizador</button>
        <button class="chip" class:on={player.sleepAt} onclick={sleepMenu}>
          <Icon name="moon" size={16} />
          {sleepLeft !== null ? `${sleepLeft} min` : 'Dormir'}
        </button>
        <button
          class="chip"
          onclick={() => {
            close();
            ui.queueOpen = true;
          }}><Icon name="queue" size={16} /> Cola</button
        >
      </div>
    </footer>
  </div>
{/if}

<style>
  .np {
    position: fixed;
    inset: 0;
    z-index: 50;
    display: flex;
    flex-direction: column;
    padding: calc(10px + env(safe-area-inset-top)) clamp(16px, 4vw, 56px) calc(16px + env(safe-area-inset-bottom));
    background: linear-gradient(180deg, color-mix(in srgb, var(--np-color) 22%, rgba(0, 0, 0, 0.25)) 0%, rgba(0, 0, 0, 0.12) 40%, rgba(0, 0, 0, 0.7) 100%);
    animation: up 0.35s cubic-bezier(0.2, 0.9, 0.3, 1);
    overflow: hidden;
  }
  @keyframes up {
    from {
      transform: translateY(100%);
      opacity: 0.5;
    }
  }
  .blur {
    position: absolute;
    inset: -20%;
    background-size: cover;
    background-position: center;
    filter: blur(90px) saturate(1.4);
    opacity: 0.16;
    z-index: -1;
  }
  header {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 12px;
  }
  .src {
    text-align: center;
    min-width: 0;
  }
  .src small {
    display: block;
    font-size: 0.68rem;
    text-transform: uppercase;
    letter-spacing: 0.1em;
    color: var(--text-dim);
  }
  .src span {
    font-weight: 700;
    font-size: 0.9rem;
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
    display: block;
  }
  .body {
    flex: 1;
    min-height: 0;
    display: grid;
    padding: 16px 0;
  }
  .body.wide {
    grid-template-columns: 1fr 1fr;
    gap: 48px;
  }
  .stage {
    min-height: 0;
    display: grid;
    place-items: center;
    transition: transform 0.1s;
  }
  .art-wrap {
    position: relative;
    width: min(100%, 62vh, 560px);
    aspect-ratio: 1;
    display: grid;
    place-items: center;
  }
  .art-wrap :global(.big) {
    width: 100%;
    box-shadow: 0 24px 60px rgba(0, 0, 0, 0.55);
    transition: transform 0.4s cubic-bezier(0.2, 0.9, 0.3, 1);
    transform: scale(0.94);
    z-index: 1;
  }
  .art-wrap :global(.big.playing) {
    transform: scale(1);
  }
  .art-wrap.circle :global(.big) {
    width: 56%;
    animation: spin 30s linear infinite;
    animation-play-state: paused;
  }
  .art-wrap.circle :global(.big.playing) {
    animation-play-state: running;
  }
  @keyframes spin {
    to {
      rotate: 360deg;
    }
  }
  .viz {
    position: absolute;
    left: -4%;
    right: -4%;
    bottom: 3%;
    height: 24%;
    z-index: 2;
    pointer-events: none;
    filter: drop-shadow(0 0 12px color-mix(in srgb, var(--accent) 50%, transparent));
  }
  .viz.scene {
    inset: 0;
    height: auto;
    filter: none;
  }
  .viz.around {
    inset: -8%;
    height: auto;
    z-index: 0;
  }
  .side-lyrics {
    min-height: 0;
  }
  footer {
    display: flex;
    flex-direction: column;
    gap: 14px;
    max-width: 760px;
    width: 100%;
    margin: 0 auto;
  }
  .info {
    display: flex;
    align-items: center;
    gap: 12px;
  }
  .meta {
    flex: 1;
    min-width: 0;
  }
  h2 {
    font-size: clamp(1.3rem, 3vw, 2rem);
    margin: 0;
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
  }
  .meta p {
    margin: 2px 0 0;
    color: var(--text-dim);
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
  }
  .meta a:hover {
    color: var(--text);
    text-decoration: underline;
  }
  .times {
    display: flex;
    justify-content: space-between;
    font-size: 0.78rem;
    color: var(--text-dim);
    font-variant-numeric: tabular-nums;
    margin-top: 2px;
  }
  .controls {
    display: flex;
    align-items: center;
    justify-content: space-between;
    max-width: 420px;
    width: 100%;
    margin: 0 auto;
  }
  .icon {
    display: grid;
    place-items: center;
    width: 44px;
    height: 44px;
    border-radius: 50%;
    color: var(--text-dim);
  }
  .icon:hover,
  .icon.lg {
    color: var(--text);
  }
  .icon.on,
  .like.on {
    color: var(--accent);
  }
  .icon:active {
    transform: scale(0.9);
  }
  .play {
    width: 72px;
    height: 72px;
    border-radius: 50%;
    display: grid;
    place-items: center;
    background: var(--text);
    color: var(--bg);
    box-shadow: 0 10px 30px color-mix(in srgb, var(--accent) 40%, transparent);
    transition: transform 0.15s;
  }
  .play:hover {
    transform: scale(1.05);
  }
  .play:active {
    transform: scale(0.95);
  }
  .extras {
    display: flex;
    justify-content: center;
    gap: 8px;
    flex-wrap: wrap;
  }
  .chip {
    display: inline-flex;
    align-items: center;
    gap: 6px;
    padding: 7px 14px;
    border-radius: 99px;
    background: color-mix(in srgb, var(--text) 10%, transparent);
    font-size: 0.85rem;
    font-weight: 600;
  }
  .chip:hover {
    background: color-mix(in srgb, var(--text) 18%, transparent);
  }
  .chip.on {
    background: var(--accent);
    color: var(--on-accent);
  }
</style>
