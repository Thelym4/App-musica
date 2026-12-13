<script>
  import { api } from '../lib/api.js';
  import { ui } from '../lib/ui.svelte.js';
  import CollectionHeader from '../components/CollectionHeader.svelte';
  import TrackList from '../components/TrackList.svelte';

  let { kind } = $props();
  let d = $state(null);
  $effect(() => {
    ui.libraryVersion;
    api.smart(kind).then((r) => (d = r)).catch(() => (d = { name: 'Lista', tracks: [] }));
  });
  const meta = {
    liked: ['heart-fill', 'linear-gradient(135deg, #7c3aed, #db2777)'],
    'most-played': ['star', 'linear-gradient(135deg, #ea580c, #facc15)'],
    recent: ['sparkles', 'linear-gradient(135deg, #0891b2, #22c55e)'],
    unplayed: ['disc', 'linear-gradient(135deg, #2563eb, #06b6d4)'],
    history: ['clock', 'linear-gradient(135deg, #be123c, #f97316)'],
    forgotten: ['refresh', 'linear-gradient(135deg, #4d7c0f, #14b8a6)'],
  };
  const source = $derived({ label: d?.name, href: `/smart/${kind}` });
</script>

<div class="page">
  {#if d}
    <CollectionHeader kind="Lista inteligente" title={d.name} icon={meta[kind]?.[0]} gradient={meta[kind]?.[1]} tracks={d.tracks} {source} />
    {#if d.tracks.length}
      <TrackList tracks={d.tracks} {source} />
    {:else}
      <p class="muted empty-hint">Todavía no hay canciones aquí.</p>
    {/if}
  {/if}
</div>
