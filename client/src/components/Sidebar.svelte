<script>
  import { api } from '../lib/api.js';
  import { navigate, route } from '../lib/router.svelte.js';
  import { libraryChanged, promptDialog, toast, ui } from '../lib/ui.svelte.js';
  import Cover from './Cover.svelte';
  import Icon from './Icon.svelte';

  let { downloadsActive = 0 } = $props();

  const nav = [
    { href: '/', name: 'home', label: 'Inicio', icon: 'home' },
    { href: '/search', name: 'search', label: 'Buscar', icon: 'search' },
    { href: '/library', name: 'library', label: 'Tu biblioteca', icon: 'library' },
    { href: '/downloads', name: 'downloads', label: 'Descargar', icon: 'download' },
    { href: '/stats', name: 'stats', label: 'Tu Onda', icon: 'chart' },
    { href: '/settings', name: 'settings', label: 'Temas y ajustes', icon: 'palette' },
  ];

  async function newPlaylist() {
    const name = await promptDialog('Nueva playlist', '', 'Mi playlist');
    if (!name) return;
    const p = await api.createPlaylist(name);
    libraryChanged();
    toast('Playlist creada');
    navigate(`/playlist/${p.id}`);
  }
</script>

<aside class="sidebar glass">
  <a class="brand" href="/">
    <img src="/favicon.svg" alt="" width="32" height="32" />
    <span>Onda</span>
  </a>
  <nav>
    {#each nav as item}
      <a href={item.href} class:active={route.name === item.name}>
        <Icon name={item.icon} size={21} />
        <span>{item.label}</span>
        {#if item.name === 'downloads' && downloadsActive}
          <span class="badge">{downloadsActive}</span>
        {/if}
      </a>
    {/each}
  </nav>

  <div class="section">
    <span>Playlists</span>
    <button onclick={newPlaylist} aria-label="Nueva playlist" title="Nueva playlist"><Icon name="plus" size={18} /></button>
  </div>
  <div class="playlists">
    <a href="/smart/liked" class="pl" class:active={route.name === 'smart' && route.params.kind === 'liked'}>
      <div class="liked"><Icon name="heart-fill" size={16} /></div>
      <div class="pl-meta"><div>Tus favoritas</div><small>Lista automática</small></div>
    </a>
    {#each ui.playlists as p (p.id)}
      <a href="/playlist/{p.id}" class="pl" class:active={route.name === 'playlist' && route.params.id == p.id}>
        <Cover cover={p.cover} />
        <div class="pl-meta"><div>{p.name}</div><small>{p.tracks} canciones</small></div>
      </a>
    {/each}
  </div>
</aside>

<style>
  .sidebar {
    display: flex;
    flex-direction: column;
    gap: 6px;
    padding: 18px 12px;
    overflow: hidden;
    min-height: 0;
  }
  .brand {
    display: flex;
    align-items: center;
    gap: 10px;
    font-size: 1.45rem;
    font-weight: 800;
    letter-spacing: -0.02em;
    padding: 0 10px 14px;
    text-transform: var(--heading-transform, none);
  }
  nav {
    display: flex;
    flex-direction: column;
    gap: 2px;
  }
  nav a {
    display: flex;
    align-items: center;
    gap: 14px;
    padding: 10px 12px;
    border-radius: calc(var(--radius) * 0.7);
    color: var(--text-dim);
    font-weight: 600;
    transition: all 0.15s;
  }
  nav a:hover {
    color: var(--text);
    background: var(--surface-2);
  }
  nav a.active {
    color: var(--text);
    background: color-mix(in srgb, var(--accent) 18%, transparent);
  }
  nav a.active :global(svg) {
    color: var(--accent);
  }
  .badge {
    margin-left: auto;
    background: var(--accent);
    color: var(--on-accent);
    font-size: 0.72rem;
    font-weight: 800;
    padding: 2px 7px;
    border-radius: 99px;
  }
  .section {
    display: flex;
    align-items: center;
    justify-content: space-between;
    padding: 18px 12px 6px;
    color: var(--text-dim);
    font-size: 0.78rem;
    font-weight: 700;
    text-transform: uppercase;
    letter-spacing: 0.08em;
  }
  .section button {
    color: var(--text-dim);
    display: grid;
    place-items: center;
    width: 28px;
    height: 28px;
    border-radius: 50%;
  }
  .section button:hover {
    color: var(--text);
    background: var(--surface-2);
  }
  .playlists {
    overflow-y: auto;
    display: flex;
    flex-direction: column;
    gap: 2px;
    margin: 0 -4px;
    padding: 0 4px;
  }
  .pl {
    display: flex;
    align-items: center;
    gap: 10px;
    padding: 6px 8px;
    border-radius: calc(var(--radius) * 0.6);
  }
  .pl:hover,
  .pl.active {
    background: var(--surface-2);
  }
  .pl :global(.cover),
  .liked {
    width: 40px;
    height: 40px;
  }
  .liked {
    display: grid;
    place-items: center;
    border-radius: calc(var(--radius) * 0.5);
    background: linear-gradient(135deg, var(--accent), var(--accent-2));
    color: white;
    flex-shrink: 0;
  }
  .pl-meta {
    min-width: 0;
    font-size: 0.92rem;
    font-weight: 600;
  }
  .pl-meta > div {
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
  }
  .pl-meta small {
    color: var(--text-dim);
    font-weight: 500;
  }
</style>
