<script>
  import { api } from '../lib/api.js';
  import { albumHref, artistHref, navigate, route } from '../lib/router.svelte.js';
  import { toast } from '../lib/ui.svelte.js';
  import Card from '../components/Card.svelte';
  import Icon from '../components/Icon.svelte';
  import TrackList from '../components/TrackList.svelte';

  let q = $state(route.query.q || '');
  let res = $state(null);
  let timer;
  let inputEl;

  $effect(() => {
    const query = q.trim();
    clearTimeout(timer);
    if (!query) {
      res = null;
      return;
    }
    timer = setTimeout(async () => {
      history.replaceState({}, '', `/search?q=${encodeURIComponent(query)}`);
      try {
        res = await api.search(query);
      } catch {}
    }, 220);
  });

  async function downloadIt() {
    await api.download(q.trim());
    toast(`Buscando y descargando «${q.trim()}»`, { action: { label: 'Ver', run: () => navigate('/downloads') } });
  }

  const genres = [
    ['Pop', '#ec4899'], ['Rock', '#ef4444'], ['Hip-Hop', '#f59e0b'], ['Electrónica', '#06b6d4'],
    ['Reggaeton', '#22c55e'], ['Latina', '#f97316'], ['Jazz', '#8b5cf6'], ['Clásica', '#64748b'],
    ['Lo-fi', '#a78bfa'], ['Metal', '#71717a'], ['R&B', '#d946ef'], ['Dance', '#3b82f6'],
  ];
</script>

<div class="page">
  <div class="searchbox">
    <Icon name="search" size={22} />
    <!-- svelte-ignore a11y_autofocus -->
    <input bind:this={inputEl} bind:value={q} placeholder="¿Qué quieres escuchar?" autofocus id="global-search" />
    {#if q}<button onclick={() => ((q = ''), inputEl.focus())} aria-label="Borrar"><Icon name="close" size={20} /></button>{/if}
  </div>

  {#if !q.trim()}
    <h2 class="section-title">Explorar por género</h2>
    <div class="genres">
      {#each genres as [g, c]}
        <button class="genre" style:background={c} onclick={() => (q = g)}>{g}</button>
      {/each}
    </div>
  {:else if res}
    {#if res.tracks.length}
      <h2 class="section-title">Canciones</h2>
      <TrackList tracks={res.tracks.slice(0, 20)} source={{ label: `Búsqueda: ${q}`, href: `/search?q=${encodeURIComponent(q)}` }} />
    {/if}
    {#if res.artists.length}
      <h2 class="section-title">Artistas</h2>
      <div class="cards">
        {#each res.artists as a}
          <Card href={artistHref(a.name)} cover={a.cover} round title={a.name} subtitle="{a.tracks} canciones" />
        {/each}
      </div>
    {/if}
    {#if res.albums.length}
      <h2 class="section-title">Álbumes</h2>
      <div class="cards">
        {#each res.albums as a}
          <Card href={albumHref(a.name, a.artist)} cover={a.cover} title={a.name} subtitle={a.artist} />
        {/each}
      </div>
    {/if}
    {#if res.playlists.length}
      <h2 class="section-title">Playlists</h2>
      <div class="cards">
        {#each res.playlists as p}
          <Card href="/playlist/{p.id}" title={p.name} subtitle="Playlist" />
        {/each}
      </div>
    {/if}
    {#if res.lyrics.length}
      <h2 class="section-title">En la letra</h2>
      <TrackList tracks={res.lyrics} />
    {/if}

    <div class="dl glass">
      <div>
        <b>{res.tracks.length ? '¿Buscas otra versión?' : 'No está en tu biblioteca'}</b>
        <p>Onda puede buscar «{q}» en internet y descargarla a tu servidor.</p>
      </div>
      <button class="btn" onclick={downloadIt}><Icon name="download" size={18} /> Descargar</button>
    </div>
  {/if}
</div>

<style>
  .searchbox {
    display: flex;
    align-items: center;
    gap: 12px;
    background: var(--surface-2);
    border: 1px solid var(--border);
    border-radius: 99px;
    padding: 0 18px;
    margin: 18px 0 24px;
    max-width: 560px;
    color: var(--text-dim);
  }
  .searchbox:focus-within {
    border-color: var(--accent);
    box-shadow: 0 0 0 3px color-mix(in srgb, var(--accent) 25%, transparent);
  }
  .searchbox input {
    flex: 1;
    background: none;
    border: 0;
    outline: 0;
    padding: 14px 0;
    color: var(--text);
    font: inherit;
    font-size: 1.05rem;
  }
  .genres {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(160px, 1fr));
    gap: 14px;
  }
  .genre {
    aspect-ratio: 1.7;
    border-radius: var(--radius);
    padding: 14px;
    text-align: left;
    font-size: 1.2rem;
    font-weight: 800;
    color: white;
    display: flex;
    align-items: flex-start;
    background-image: linear-gradient(135deg, rgba(255, 255, 255, 0.15), rgba(0, 0, 0, 0.25)) !important;
    background-blend-mode: overlay;
    transition: transform 0.15s;
  }
  .genre:hover {
    transform: scale(1.03);
  }
  .dl {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 16px;
    padding: 18px 20px;
    border-radius: var(--radius);
    margin-top: 28px;
    flex-wrap: wrap;
  }
  .dl p {
    margin: 4px 0 0;
    color: var(--text-dim);
    font-size: 0.9rem;
  }
</style>
