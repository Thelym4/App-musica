<script>
  import { api } from '../lib/api.js';
  import { player } from '../lib/player.svelte.js';
  import { albumHref, artistHref } from '../lib/router.svelte.js';
  import { ui } from '../lib/ui.svelte.js';
  import Card from '../components/Card.svelte';
  import CollectionHeader from '../components/CollectionHeader.svelte';
  import TrackList from '../components/TrackList.svelte';

  let { name } = $props();
  let a = $state(null);
  let error = $state(null);
  let showAll = $state(false);
  $effect(() => {
    ui.libraryVersion;
    showAll = false;
    api.artist(name).then((d) => ((a = d), (error = null))).catch((e) => (error = e.message));
  });
  const source = $derived({ label: name, href: artistHref(name) });

  async function playAlbum(al) {
    const d = await api.album(al.name, al.artist);
    player.playList(d.tracks, 0, { source: { label: d.name, href: albumHref(al.name, al.artist) } });
  }
</script>

<div class="page">
  {#if error}
    <p class="muted">{error}</p>
  {:else if a}
    <CollectionHeader kind="Artista" title={a.name} cover={a.cover} round color={a.color} tracks={a.tracks} {source} />
    <h2 class="section-title">Populares en tu biblioteca</h2>
    <TrackList tracks={showAll ? a.tracks : a.tracks.slice(0, 10)} {source} />
    {#if a.tracks.length > 10}
      <button class="btn ghost more" onclick={() => (showAll = !showAll)}>{showAll ? 'Ver menos' : `Ver las ${a.tracks.length}`}</button>
    {/if}
    {#if a.albums.length}
      <h2 class="section-title" style="margin-top: 32px">Álbumes</h2>
      <div class="cards">
        {#each a.albums as al}
          <Card href={albumHref(al.name, al.artist)} cover={al.cover} title={al.name} subtitle="{al.year || ''} · {al.tracks} canciones" onplay={() => playAlbum(al)} />
        {/each}
      </div>
    {/if}
  {/if}
</div>

<style>
  .more {
    margin-top: 10px;
  }
</style>
