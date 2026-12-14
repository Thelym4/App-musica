<script>
  import { api, fmtTime } from '../lib/api.js';
  import { toast } from '../lib/ui.svelte.js';
  import Icon from './Icon.svelte';

  let { query, choose } = $props();
  let items = $state([]);
  let source = $state('');
  let sources = $state([]);
  let loading = $state(false);
  let page = $state(0);
  let more = $state(false);
  let errors = $state([]);
  let failed = $state('');
  let picking = $state('');
  let queued = $state([]);
  let serial = 0;

  $effect(() => {
    const term = query;
    const provider = source;
    items = [];
    page = 0;
    more = false;
    errors = [];
    load(term, provider, 1);
    return () => { serial++; };
  });

  async function load(term, provider, next) {
    const id = ++serial;
    loading = true;
    failed = '';
    try {
      const result = await api.versions(term, next, provider);
      if (id !== serial) return;
      errors = result.errors;
      sources = result.sources;
      const seen = new Set(items.map(item => item.url));
      items = [...items, ...result.items.filter(item => !seen.has(item.url))];
      more = result.more;
      page = result.page;
    } catch (e) {
      if (id === serial) failed = e.message;
    } finally {
      if (id === serial) loading = false;
    }
  }

  async function pick(item) {
    if (picking || queued.includes(item.url)) return;
    picking = item.url;
    try {
      await choose(item.url);
      queued = [...queued, item.url];
    } catch (e) {
      toast(e.message, { type: 'error' });
    } finally {
      picking = '';
    }
  }
</script>

<section class="results glass" aria-label="Versiones en internet" aria-busy={loading}>
  <header>
    <h2>Versiones de «{query}»</h2>
    <select class="field" aria-label="Filtrar por fuente" bind:value={source}>
      <option value="">Todas las fuentes</option>
      {#each sources as s}<option value={s}>{s}</option>{/each}
    </select>
  </header>
  {#each items as item (item.url)}
    {@const sent = queued.includes(item.url)}
    <div class="result">
      <div class="details">
        <small>{item.source} · {item.kind}{item.duration ? ' · ' + fmtTime(item.duration) : ''}</small>
        <a href={item.url} target="_blank" rel="noopener noreferrer">{item.title}</a>
        <span>{item.artist}{item.track_id ? ' · En tu biblioteca' : ''}</span>
      </div>
      <button class="btn ghost" disabled={!!picking || sent} onclick={() => pick(item)} aria-label={'Descargar ' + item.title + ' de ' + item.source}>
        <Icon name="download" size={16} />
        {sent ? 'En cola' : picking === item.url ? 'Añadiendo…' : 'Descargar'}
      </button>
    </div>
  {/each}
  <div role="status">
    {#if loading}Buscando versiones…
    {:else if failed}{failed}
    {:else if !items.length && !errors.length}No hay resultados. Prueba con el artista y el título.
    {/if}
    {#if errors.length && !loading}<p>Sin respuesta de {errors.join(', ')}.</p>{/if}
  </div>
  {#if (errors.length || failed) && !loading}
    <button class="chip" onclick={() => load(query, source, failed ? page + 1 : page)}>Reintentar</button>
  {/if}
  {#if more && !loading && !failed}
    <button class="btn" onclick={() => load(query, source, page + 1)}>Ver más versiones</button>
  {/if}
</section>

<style>
  .results { margin: 18px 0 24px; padding: 18px; border-radius: var(--radius); }
  header, .result { display: flex; align-items: center; flex-wrap: wrap; gap: 12px; justify-content: space-between; }
  header { margin-bottom: 14px; }
  h2 { font-size: 1.18rem; margin: 0; overflow-wrap: anywhere; }
  select { width: auto; }
  .result { border-top: 1px solid var(--border); padding: 13px 0; }
  .details { flex: 1 1 210px; overflow-wrap: anywhere; display: grid; gap: 4px; }
  small { color: var(--accent); font-weight: 700; }
  a { font-weight: 650; }
  a:hover { text-decoration: underline; }
  span, [role=status] { font-size: .87rem; color: var(--text-dim); }
</style>
