<script>
  import { api } from '../lib/api.js';
  import { albumHref, artistHref } from '../lib/router.svelte.js';
  import { ui } from '../lib/ui.svelte.js';
  import CollectionHeader from '../components/CollectionHeader.svelte';
  import TrackList from '../components/TrackList.svelte';

  let { name, artist } = $props();
  let a = $state(null);
  let error = $state(null);
  $effect(() => {
    ui.libraryVersion;
    api.album(name, artist).then((d) => ((a = d), (error = null))).catch((e) => (error = e.message));
  });
  const source = $derived({ label: name, href: albumHref(name, artist) });
</script>

<div class="page">
  {#if error}
    <p class="muted">{error}</p>
  {:else if a}
    <CollectionHeader kind="Álbum{a.year ? ' · ' + a.year : ''}" title={a.name} subtitle={a.artist} subtitleHref={artistHref(a.artist)} cover={a.cover} color={a.color} tracks={a.tracks} {source} />
    <TrackList tracks={a.tracks} showCover={false} showAlbum={false} numbered {source} />
  {/if}
</div>
