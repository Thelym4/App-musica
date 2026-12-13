<script>
  import { api } from '../lib/api.js';
  import { player } from '../lib/player.svelte.js';
  import { albumHref, artistHref, navigate } from '../lib/router.svelte.js';
  import { libraryChanged, promptDialog, ui } from '../lib/ui.svelte.js';
  import Card from '../components/Card.svelte';
  import Icon from '../components/Icon.svelte';
  import TrackList from '../components/TrackList.svelte';

  let { tab = 'songs' } = $props();
  const tabs = [
    ['songs', 'Canciones'],
    ['albums', 'Álbumes'],
    ['artists', 'Artistas'],
    ['playlists', 'Playlists'],
  ];
  let sort = $state(localStorage.getItem('onda:sort') || 'added');
  let filter = $state('');
  let tracks = $state([]);
  let albums = $state([]);
  let artists = $state([]);

  $effect(() => {
    ui.libraryVersion;
    localStorage.setItem('onda:sort', sort);
    if (tab === 'songs') api.tracks({ sort }).then((d) => (tracks = d));
    if (tab === 'albums') api.albums().then((d) => (albums = d));
    if (tab === 'artists') api.artists().then((d) => (artists = d));
  });

  const f = $derived(filter.trim().toLowerCase());
  const shownTracks = $derived(f ? tracks.filter((t) => `${t.title} ${t.artist} ${t.album} ${t.genre}`.toLowerCase().includes(f)) : tracks);
  const shownAlbums = $derived(f ? albums.filter((a) => `${a.name} ${a.artist}`.toLowerCase().includes(f)) : albums);
  const shownArtists = $derived(f ? artists.filter((a) => a.name.toLowerCase().includes(f)) : artists);
  const shownPlaylists = $derived(f ? ui.playlists.filter((p) => p.name.toLowerCase().includes(f)) : ui.playlists);

  async function newPlaylist() {
    const name = await promptDialog('Nueva playlist', '', 'Mi playlist');
    if (!name) return;
    const p = await api.createPlaylist(name);
    libraryChanged();
    navigate(`/playlist/${p.id}`);
  }
  async function playAlbum(a) {
    const d = await api.album(a.name, a.artist);
    player.playList(d.tracks, 0, { source: { label: d.name, href: albumHref(a.name, a.artist) } });
  }
  async function playArtist(a) {
    const d = await api.artist(a.name);
    player.playList(d.tracks, 0, { shuffle: true, source: { label: d.name, href: artistHref(a.name) } });
  }
  async function playPlaylist(p) {
    const d = await api.playlist(p.id);
    player.playList(d.tracks, 0, { source: { label: d.name, href: `/playlist/${p.id}` } });
  }
</script>

<div class="page">
  <div class="top">
    <h1>Tu biblioteca</h1>
    <div class="tools">
      <div class="search-field">
        <Icon name="search" size={17} />
        <input class="field" placeholder="Filtrar…" bind:value={filter} />
      </div>
      {#if tab === 'songs'}
        <select class="field" bind:value={sort} aria-label="Ordenar">
          <option value="added">Recientes</option>
          <option value="title">Título</option>
          <option value="artist">Artista</option>
          <option value="album">Álbum</option>
          <option value="plays">Más escuchadas</option>
          <option value="duration">Duración</option>
        </select>
      {/if}
      {#if tab === 'playlists'}
        <button class="btn" onclick={newPlaylist}><Icon name="plus" size={18} /> Nueva</button>
      {/if}
    </div>
  </div>

  <div class="tabs">
    {#each tabs as [id, label]}
      <a href={id === 'songs' ? '/library' : `/library/${id}`} class="chip" class:on={tab === id}>{label}</a>
    {/each}
  </div>

  {#if tab === 'songs'}
    {#if shownTracks.length}
      <div class="bar">
        <button class="btn" onclick={() => player.playList(shownTracks, 0, { shuffle: true, source: { label: 'Tu biblioteca', href: '/library' } })}>
          <Icon name="shuffle" size={18} /> Aleatorio ({shownTracks.length})
        </button>
      </div>
      <TrackList tracks={shownTracks} source={{ label: 'Tu biblioteca', href: '/library' }} />
    {:else}
      <p class="muted empty-hint">No hay canciones{f ? ' que coincidan' : ''}. <a href="/downloads">Descarga alguna</a>.</p>
    {/if}
  {:else if tab === 'albums'}
    <div class="cards">
      {#each shownAlbums as a}
        <Card href={albumHref(a.name, a.artist)} cover={a.cover} title={a.name} subtitle={a.artist} onplay={() => playAlbum(a)} />
      {/each}
    </div>
  {:else if tab === 'artists'}
    <div class="cards">
      {#each shownArtists as a}
        <Card href={artistHref(a.name)} cover={a.cover} round title={a.name} subtitle="{a.tracks} canciones" onplay={() => playArtist(a)} />
      {/each}
    </div>
  {:else}
    <div class="cards">
      <Card href="/smart/liked" title="Tus favoritas" subtitle="Lista automática" gradient="linear-gradient(135deg, #7c3aed, #db2777)" icon="heart-fill" />
      {#each shownPlaylists as p (p.id)}
        <Card href="/playlist/{p.id}" cover={p.cover} title={p.name} subtitle="{p.tracks} canciones" onplay={() => playPlaylist(p)} />
      {/each}
    </div>
  {/if}
</div>

<style>
  .top {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 16px;
    flex-wrap: wrap;
    margin: 18px 0 14px;
  }
  h1 {
    margin: 0;
    font-size: clamp(1.7rem, 4vw, 2.4rem);
  }
  .tools {
    display: flex;
    gap: 8px;
    align-items: center;
    flex-wrap: wrap;
  }
  .tabs {
    display: flex;
    gap: 8px;
    margin-bottom: 18px;
    overflow-x: auto;
  }
  .bar {
    margin-bottom: 10px;
  }
  select.field {
    width: auto;
  }
</style>
