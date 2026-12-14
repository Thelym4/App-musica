<script>
  import { onMount } from 'svelte';
  import { toggleLike } from './lib/actions.js';
  import { api, setUnauthorizedHandler } from './lib/api.js';
  import { connectDownloads, disconnectDownloads, downloads } from './lib/downloads.svelte.js';
  import { player } from './lib/player.svelte.js';
  import { isNative, nativeCall } from './lib/native.js';
  import { navigate, route } from './lib/router.svelte.js';
  import { settings } from './lib/settings.svelte.js';
  import { accentFromCover, hexToRgb, themeById, themeForGenre } from './lib/themes.js';
  import { refreshPlaylists, toast, ui } from './lib/ui.svelte.js';

  import Background from './components/Background.svelte';
  import MobileNav from './components/MobileNav.svelte';
  import NowPlaying from './components/NowPlaying.svelte';
  import Overlays from './components/Overlays.svelte';
  import PlayerBar from './components/PlayerBar.svelte';
  import QueuePanel from './components/QueuePanel.svelte';
  import Sidebar from './components/Sidebar.svelte';
  import Album from './views/Album.svelte';
  import Artist from './views/Artist.svelte';
  import Downloads from './views/Downloads.svelte';
  import Home from './views/Home.svelte';
  import Library from './views/Library.svelte';
  import Login from './views/Login.svelte';
  import Playlist from './views/Playlist.svelte';
  import Search from './views/Search.svelte';
  import Settings from './views/Settings.svelte';
  import Smart from './views/Smart.svelte';
  import Stats from './views/Stats.svelte';

  let auth = $state({ checked: false, ok: false, required: false });
  let installPrompt = $state(null);
  let sharedText = $state('');

  // ------------------------------------------------------------------ tema
  const themeId = $derived((settings.autoTheme && themeForGenre(player.current?.genre)) || settings.theme);
  const theme = $derived(themeById(themeId));
  const coverColors = $derived(player.current?.color ? accentFromCover(player.current.color) : null);
  const vizStyle = $derived(settings.visualizer === 'auto' ? theme.visualizer : settings.visualizer);

  function onAccent(color) {
    if (color.startsWith('hsl')) return '#0b0b10';
    const [r, g, b] = hexToRgb(color);
    return (r * 299 + g * 587 + b * 114) / 1000 > 150 ? '#0b0b10' : '#ffffff';
  }

  $effect(() => {
    const root = document.documentElement;
    const vars = { '--radius': '14px', '--heading-transform': 'none', '--heading-spacing': '-0.01em', ...theme.vars };
    if (coverColors && (theme.dynamic || (settings.coverAccent && theme.id !== 'minimal'))) {
      vars['--accent'] = coverColors.accent;
      vars['--accent-2'] = coverColors.accent2;
    }
    vars['--on-accent'] = onAccent(vars['--accent']);
    for (const [k, v] of Object.entries(vars)) root.style.setProperty(k, v);
    root.dataset.theme = theme.id;
    document.querySelector('meta[name="theme-color"]')?.setAttribute('content', theme.vars['--bg']);
    nativeCall('setThemeColor', theme.vars['--bg']);
  });

  // --------------------------------------------------------------- sesión
  async function checkAuth() {
    try {
      const me = await api.me();
      auth = { checked: true, ok: me.authenticated, required: me.password_required };
      if (me.authenticated) start();
    } catch {
      auth = { checked: true, ok: false, required: true };
    }
  }
  function start() {
    refreshPlaylists();
    connectDownloads();
  }
  setUnauthorizedHandler(() => {
    if (auth.ok) {
      auth.ok = false;
      disconnectDownloads();
    }
  });
  async function logout() {
    await api.logout();
    disconnectDownloads();
    player.pause();
    auth.ok = false;
  }

  // ------------------------------------------------- compartir (Android)
  $effect(() => {
    if (route.name !== 'share' || !auth.ok) return;
    const all = [route.query.url, route.query.text, route.query.title].filter(Boolean).join(' ');
    const url = all.match(/https?:\/\/\S+/)?.[0];
    const input = url || route.query.text || route.query.title || '';
    navigate('/downloads', { replace: true });
    sharedText = url ? '' : input;
    if (url) {
      api.download(input).then(
        () => toast('¡Recibido! Descargando en tu servidor…'),
        (e) => {
          sharedText = input;
          toast(e.message, { type: 'error' });
        },
      );
    }
  });

  const activeDownloads = $derived(downloads.jobs.filter((j) => j.status === 'running' || j.status === 'queued').length);

  // --------------------------------------------------------------- teclado
  function onKey(e) {
    if (!auth.ok || e.target.closest('input, textarea, select, [contenteditable]') || e.ctrlKey || e.metaKey || e.altKey) return;
    const k = e.key;
    if (k === ' ') {
      e.preventDefault();
      player.toggle();
    } else if (k === 'ArrowRight') {
      e.preventDefault();
      e.shiftKey ? player.next() : player.seek(player.time + 5);
    } else if (k === 'ArrowLeft') {
      e.preventDefault();
      e.shiftKey ? player.prev() : player.seek(player.time - 5);
    } else if (k === 'ArrowUp') {
      e.preventDefault();
      player.setVolume(settings.volume + 0.05);
    } else if (k === 'ArrowDown') {
      e.preventDefault();
      player.setVolume(settings.volume - 0.05);
    } else if (k === 'm' || k === 'M') player.toggleMute();
    else if ((k === 'l' || k === 'L') && player.current) toggleLike(player.current);
    else if (k === 'f' || k === 'F') ui.nowPlaying = !ui.nowPlaying;
    else if (k === '/') {
      e.preventDefault();
      navigate('/search');
      setTimeout(() => document.getElementById('global-search')?.focus(), 50);
    }
  }

  // ------------------------------------------- app Android (atrás y compartir)
  function nativeBack() {
    if (ui.menu) ui.menu = null;
    else if (ui.modal) {
      ui.modal.resolve?.(null);
      ui.modal = null;
    } else if (ui.nowPlaying) ui.nowPlaying = false;
    else if (ui.queueOpen) ui.queueOpen = false;
    else if (route.name !== 'home') {
      // Las entradas creadas por el router tienen estado {}; la primera página cargada tiene null.
      if (history.state !== null) history.back();
      else navigate('/', { replace: true });
    }
    else return false;
    return true;
  }

  onMount(() => {
    if (isNative) {
      window.__ondaBack = nativeBack;
      window.__ondaShare = (text) => navigate('/share?text=' + encodeURIComponent(text));
    }
    checkAuth();
    window.addEventListener('beforeinstallprompt', (e) => {
      e.preventDefault();
      installPrompt = e;
    });
  });

  async function install() {
    if (!installPrompt) return;
    installPrompt.prompt();
    await installPrompt.userChoice;
    installPrompt = null;
  }

  // Cerrar "reproduciendo ahora" al navegar
  $effect(() => {
    route.path;
    ui.nowPlaying = false;
  });
</script>

<svelte:window onkeydown={onKey} />

<Background kind={settings.motion === 'off' && theme.id === 'minimal' ? null : theme.background} colors={coverColors} />

{#if !auth.checked}
  <div class="splash"><img src="/icons/icon-192.png" alt="Onda" width="72" height="72" /></div>
{:else if !auth.ok}
  <Login
    onLogin={() => {
      auth.ok = true;
      start();
    }}
  />
{:else}
  <div class="shell" class:has-player={!!player.current} class:has-queue={ui.queueOpen} class:behind={ui.nowPlaying}>
    <Sidebar downloadsActive={activeDownloads} />
    <main>
      {#key route.name + JSON.stringify(route.params) + (route.name === 'album' || route.name === 'artist' ? route.path : '')}
        <div class="view">
          {#if route.name === 'home'}
            <Home />
          {:else if route.name === 'search'}
            <Search />
          {:else if route.name === 'library'}
            <Library tab={route.params.tab || 'songs'} />
          {:else if route.name === 'downloads' || route.name === 'share'}
            <Downloads initial={sharedText} />
          {:else if route.name === 'settings'}
            <Settings {installPrompt} {isNative} onInstall={install} onLogout={logout} passwordRequired={auth.required} />
          {:else if route.name === 'stats'}
            <Stats />
          {:else if route.name === 'playlist'}
            <Playlist id={route.params.id} />
          {:else if route.name === 'smart'}
            <Smart kind={route.params.kind} />
          {:else if route.name === 'album'}
            <Album name={route.query.name} artist={route.query.artist} />
          {:else if route.name === 'artist'}
            <Artist name={route.query.name} />
          {/if}
        </div>
      {/key}
    </main>
    <QueuePanel />
    <footer class="dock">
      <PlayerBar {vizStyle} />
      <MobileNav downloadsActive={activeDownloads} />
    </footer>
  </div>
  {#if ui.nowPlaying}
    <NowPlaying {vizStyle} />
  {/if}
  {#if player.error}
    <div class="perr">{player.error}</div>
  {/if}
{/if}

<Overlays />

<style>
  .splash {
    position: fixed;
    inset: 0;
    display: grid;
    place-items: center;
  }
  .splash img {
    border-radius: 18px;
    animation: breathe 1.4s ease-in-out infinite;
  }
  @keyframes breathe {
    50% {
      transform: scale(0.92);
      opacity: 0.7;
    }
  }
  .shell {
    height: 100dvh;
    display: grid;
    grid-template-columns: 270px minmax(0, 1fr);
    grid-template-rows: minmax(0, 1fr) auto;
    grid-template-areas: 'side main' 'dock dock';
    gap: 8px;
    padding: 8px;
  }
  .shell.behind {
    visibility: hidden;
  }
  .shell.has-queue {
    grid-template-columns: 270px minmax(0, 1fr) 330px;
    grid-template-areas: 'side main queue' 'dock dock dock';
  }
  .shell > :global(.sidebar) {
    grid-area: side;
    border-radius: var(--radius);
  }
  .shell > :global(.queue) {
    grid-area: queue;
  }
  main {
    grid-area: main;
    overflow-y: auto;
    overflow-x: hidden;
    border-radius: var(--radius);
    background: color-mix(in srgb, var(--bg) 52%, transparent);
    backdrop-filter: blur(10px) saturate(1.2);
    -webkit-backdrop-filter: blur(10px) saturate(1.2);
    border: 1px solid var(--border);
    scroll-behavior: smooth;
  }
  .view {
    animation: viewin 0.28s ease-out;
  }
  @keyframes viewin {
    from {
      opacity: 0;
      transform: translateY(6px);
    }
  }
  .dock {
    grid-area: dock;
  }
  .perr {
    position: fixed;
    top: 16px;
    left: 50%;
    transform: translateX(-50%);
    background: #7f1d1d;
    color: white;
    padding: 8px 16px;
    border-radius: 99px;
    z-index: 60;
    font-weight: 600;
  }
  @media (max-width: 760px) {
    .shell,
    .shell.has-queue {
      grid-template-columns: minmax(0, 1fr);
      grid-template-areas: 'main' 'dock';
      padding: 0;
      gap: 0;
    }
    .shell > :global(.sidebar) {
      display: none;
    }
    main {
      border-radius: 0;
      border: 0;
      background: color-mix(in srgb, var(--bg) 35%, transparent);
      padding-top: env(safe-area-inset-top);
    }
    .dock {
      position: relative;
      display: flex;
      flex-direction: column;
      gap: 6px;
      padding-top: 6px;
      background: linear-gradient(to top, var(--bg) 60%, transparent);
    }
  }
</style>
