<script>
  import { api } from '../lib/api.js';
  import { navigate } from '../lib/router.svelte.js';
  import { confirmDialog, libraryChanged, openMenu, promptDialog, toast, ui } from '../lib/ui.svelte.js';
  import CollectionHeader from '../components/CollectionHeader.svelte';
  import TrackList from '../components/TrackList.svelte';

  let { id } = $props();
  let p = $state(null);
  let error = $state(null);

  function load() {
    api.playlist(id).then((d) => ((p = d), (error = null))).catch((e) => (error = e.message));
  }
  $effect(() => {
    id;
    ui.libraryVersion;
    load();
  });

  function menu(e) {
    openMenu(e, [
      {
        label: 'Cambiar nombre',
        icon: 'edit',
        action: async () => {
          const name = await promptDialog('Cambiar nombre', p.name);
          if (!name) return;
          await api.updatePlaylist(p.id, { name });
          libraryChanged();
        },
      },
      {
        label: 'Descargar más canciones aquí',
        icon: 'download',
        action: () => navigate(`/downloads?playlist=${p.id}`),
      },
      { sep: true },
      {
        label: 'Eliminar playlist',
        icon: 'trash',
        danger: true,
        action: async () => {
          if (!(await confirmDialog('¿Eliminar playlist?', `Se eliminará «${p.name}». Las canciones seguirán en tu biblioteca.`, 'Eliminar', true))) return;
          await api.deletePlaylist(p.id);
          toast('Playlist eliminada');
          libraryChanged();
          navigate('/library/playlists');
        },
      },
    ]);
  }
</script>

<div class="page">
  {#if error}
    <p class="muted">{error}</p>
  {:else if p}
    <CollectionHeader kind="Playlist" title={p.name} subtitle={p.description} covers={p.covers} color={p.color} tracks={p.tracks} source={{ label: p.name, href: `/playlist/${p.id}` }} {menu} />
    {#if p.tracks.length}
      <TrackList tracks={p.tracks} playlistId={p.id} source={{ label: p.name, href: `/playlist/${p.id}` }} onRemoved={load} />
    {:else}
      <div class="empty-hint">
        <p>Esta playlist está vacía.</p>
        <p class="muted">Añade canciones desde su menú <b>⋯ → Añadir a playlist</b> o descarga nuevas directamente aquí.</p>
        <a class="btn" href="/downloads?playlist={p.id}">Descargar canciones</a>
      </div>
    {/if}
  {/if}
</div>
