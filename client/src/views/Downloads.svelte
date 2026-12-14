<script>
  import { api } from '../lib/api.js';
  import { downloads } from '../lib/downloads.svelte.js';
  import { player } from '../lib/player.svelte.js';
  import { route } from '../lib/router.svelte.js';
  import { libraryChanged, toast, ui } from '../lib/ui.svelte.js';
  import VersionPicker from '../components/VersionPicker.svelte';
  import Cover from '../components/Cover.svelte';
  import Icon from '../components/Icon.svelte';

  let { initial = '' } = $props();
  let text = $state('');
  $effect(() => {
    if (initial) text = initial;
  });
  let target = $state(route.query.playlist ? String(route.query.playlist) : '');
  let newName = $state('');
  let sending = $state(false);

  const lines = $derived(text.split(/\n+/).map((l) => l.trim()).filter(Boolean));
  const terms = $derived(lines.filter(line => !/^(https?:\/\/|spotify:)/i.test(line)));
  let search = $state('');
  $effect(() => { if (!terms.includes(search)) search = ''; });
  const active = $derived(downloads.jobs.filter((j) => j.status === 'running' || j.status === 'queued'));
  const failed = $derived(downloads.jobs.filter((j) => j.status === 'error'));
  const finished = $derived(downloads.jobs.filter((j) => j.status === 'done' || j.status === 'skipped'));

  async function choose(input, selected = true) {
    const opts = { selected };
    if (target === 'new') {
      if (!newName.trim()) throw new Error('Dale un nombre a la nueva playlist.');
      opts.new_playlist = newName.trim();
    } else if (target) opts.playlist_id = Number(target);
    await api.download(input, opts);
    toast('Añadido a la cola de descargas');
    if (opts.new_playlist) {
      libraryChanged();
      newName = '';
      target = '';
    }
    if (selected && lines.length > 1) text = lines.filter(line => line !== search).join('\n');
  }

  async function submit(e) {
    e?.preventDefault();
    if (!lines.length || sending) return;
    if (terms.length) {
      search = terms[0];
      return;
    }
    sending = true;
    try {
      await choose(lines.join('\n'), false);
      text = '';
    } catch (err) {
      toast(err.message, { type: 'error' });
    } finally {
      sending = false;
    }
  }

  async function paste() {
    try {
      const clip = await navigator.clipboard.readText();
      if (clip) text = (text ? text + '\n' : '') + clip.trim();
    } catch {
      toast('No se pudo leer el portapapeles', { type: 'error' });
    }
  }

  function sourceIcon(input) {
    if (/spotify/i.test(input)) return ['Spotify', '#1db954'];
    if (/youtu/i.test(input)) return ['YouTube', '#ff0033'];
    if (/soundcloud/i.test(input)) return ['SoundCloud', '#ff5500'];
    if (/dailymotion/i.test(input)) return ['Dailymotion', '#1267e4'];
    if (/bandcamp/i.test(input)) return ['Bandcamp', '#1da0c3'];
    if (/^https?:/i.test(input)) return ['Web', '#64748b'];
    return ['Búsqueda', '#8b5cf6'];
  }

  async function playTrack(id) {
    const t = await api.track(id);
    player.playList([t], 0, { source: { label: 'Descargas', href: '/downloads' } });
  }
</script>

<div class="page">
  <h1 class="title">Descargar música</h1>
  <p class="lead">Pega enlaces de <b>YouTube</b>, <b>YouTube Music</b>, <b>Spotify</b> (canciones, álbumes y playlists), <b>SoundCloud</b>, <b>Bandcamp</b>, enlaces directos a MP3/FLAC… o simplemente escribe <i>artista - canción</i>. Uno por línea. Para las búsquedas de texto, elige una versión cada vez.</p>

  <form class="box glass" onsubmit={submit}>
    <textarea
      class="field"
      bind:value={text}
      rows="4"
      placeholder={'https://open.spotify.com/playlist/…\nhttps://youtu.be/…\nBad Bunny - Monaco'}
      onkeydown={(e) => (e.ctrlKey || e.metaKey) && e.key === 'Enter' && submit(e)}
    ></textarea>
    <div class="row">
      <button type="button" class="btn ghost" onclick={paste}><Icon name="link" size={17} /> Pegar</button>
      <select class="field" bind:value={target} aria-label="Destino">
        <option value="">Solo a la biblioteca</option>
        <option value="new">➕ Crear playlist nueva…</option>
        {#each ui.playlists as p (p.id)}
          <option value={String(p.id)}>Añadir a «{p.name}»</option>
        {/each}
      </select>
      {#if target === 'new'}
        <input class="field" bind:value={newName} placeholder="Nombre de la playlist" />
      {/if}
      <button class="btn primary" disabled={!lines.length || sending}>
        <Icon name={terms.length ? 'search' : 'download'} size={18} />
        {terms.length ? 'Buscar versiones' : lines.length > 1 ? `Descargar ${lines.length}` : 'Descargar'}
      </button>
    </div>
    <small class="hint">Consejo: en Android, usa <b>Compartir → Onda</b> desde YouTube, Spotify o SoundCloud para descargar al instante. Las playlists de Spotify/YouTube se crean automáticamente.</small>
  </form>

  {#if search}
    {#key search}<VersionPicker query={search} {choose} />{/key}
  {/if}

  {#if active.length}
    <h2 class="section-title">En curso <span class="count">{active.length}</span></h2>
    <div class="jobs">
      {#each active as j (j.id)}
        {@const [src, color] = sourceIcon(j.input)}
        <div class="job glass">
          <div class="badge" style:background={color}>{src}</div>
          <div class="jmeta">
            <div class="jt">{j.title || j.input}</div>
            <div class="js">{j.status === 'queued' ? 'En cola' : j.message || 'Preparando…'}{#if j.playlist_name} · 📁 {j.playlist_name}{/if}</div>
            {#if j.status === 'running'}
              <div class="prog"><div style:width="{Math.max(3, j.progress * 100)}%"></div></div>
            {/if}
          </div>
          <button class="icon" onclick={() => api.cancelDownload(j.id)} aria-label="Cancelar" title="Cancelar"><Icon name="close" size={18} /></button>
        </div>
      {/each}
    </div>
  {/if}

  {#if failed.length}
    <h2 class="section-title">Con errores <span class="count err">{failed.length}</span></h2>
    <div class="jobs">
      {#each failed as j (j.id)}
        <div class="job glass error">
          <div class="ic"><Icon name="alert" size={20} /></div>
          <div class="jmeta">
            <div class="jt">{j.title || j.input}</div>
            <div class="js">{j.message}</div>
          </div>
          <button class="icon" onclick={() => api.retryDownload(j.id)} aria-label="Reintentar" title="Reintentar"><Icon name="refresh" size={18} /></button>
          <button class="icon" onclick={() => api.cancelDownload(j.id)} aria-label="Quitar" title="Quitar"><Icon name="trash" size={18} /></button>
        </div>
      {/each}
    </div>
  {/if}

  {#if finished.length}
    <h2 class="section-title">
      Completadas
      <button class="btn ghost sm" onclick={() => api.clearDownloads()}>Limpiar</button>
    </h2>
    <div class="jobs">
      {#each finished as j (j.id)}
        <div class="job done">
          <Cover cover={j.cover} />
          <div class="jmeta">
            <div class="jt">{j.title || j.input}</div>
            <div class="js">{j.message || (j.kind === 'resolve' ? '' : 'Descargada')}{#if j.playlist_name} · 📁 {j.playlist_name}{/if}</div>
          </div>
          {#if j.track_id}
            <button class="icon" onclick={() => playTrack(j.track_id)} aria-label="Reproducir"><Icon name="play" size={18} /></button>
          {/if}
        </div>
      {/each}
    </div>
  {/if}

  {#if !downloads.jobs.length}
    <div class="sources">
      {#each [['YouTube', '#ff0033', 'Vídeos, YouTube Music y playlists'], ['Spotify', '#1db954', 'Canciones, álbumes y playlists'], ['SoundCloud', '#ff5500', 'Temas, sets y perfiles'], ['Y más', '#8b5cf6', 'Bandcamp, Mixcloud, MP3 directos y +1000 webs']] as [n, c, d]}
        <div class="src glass"><span style:background={c}></span><b>{n}</b><small>{d}</small></div>
      {/each}
    </div>
  {/if}
</div>

<style>
  .title {
    margin: 18px 0 6px;
    font-size: clamp(1.7rem, 4vw, 2.4rem);
  }
  .lead {
    color: var(--text-dim);
    max-width: 760px;
    margin: 0 0 18px;
  }
  .box {
    padding: 16px;
    border-radius: var(--radius);
    display: flex;
    flex-direction: column;
    gap: 12px;
  }
  textarea {
    resize: vertical;
    min-height: 100px;
    font-family: inherit;
  }
  .row {
    display: flex;
    gap: 10px;
    flex-wrap: wrap;
    align-items: center;
  }
  .row select {
    flex: 1;
    min-width: 180px;
  }
  .row input {
    flex: 1;
    min-width: 160px;
  }
  .hint {
    color: var(--text-dim);
  }
  .count {
    font-size: 0.8rem;
    background: var(--accent);
    color: var(--on-accent);
    padding: 1px 8px;
    border-radius: 99px;
    margin-left: 6px;
  }
  .count.err {
    background: #ef4444;
    color: white;
  }
  .jobs {
    display: flex;
    flex-direction: column;
    gap: 6px;
  }
  .job {
    display: flex;
    align-items: center;
    gap: 12px;
    padding: 10px 12px;
    border-radius: calc(var(--radius) * 0.7);
  }
  .job.done {
    padding: 6px 12px;
  }
  .job.done:hover {
    background: var(--surface-2);
  }
  .job :global(.cover) {
    width: 42px;
    height: 42px;
  }
  .badge {
    font-size: 0.68rem;
    font-weight: 800;
    color: white;
    padding: 3px 8px;
    border-radius: 6px;
    flex-shrink: 0;
    min-width: 74px;
    text-align: center;
  }
  .ic {
    color: #f87171;
    width: 42px;
    display: grid;
    place-items: center;
  }
  .jmeta {
    flex: 1;
    min-width: 0;
  }
  .jt {
    font-weight: 650;
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
  }
  .js {
    font-size: 0.82rem;
    color: var(--text-dim);
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
  }
  .error .js {
    white-space: normal;
    color: #fca5a5;
  }
  .prog {
    height: 4px;
    background: color-mix(in srgb, var(--text) 15%, transparent);
    border-radius: 4px;
    margin-top: 6px;
    overflow: hidden;
  }
  .prog div {
    height: 100%;
    background: linear-gradient(90deg, var(--accent), var(--accent-2));
    border-radius: 4px;
    transition: width 0.4s;
  }
  .icon {
    display: grid;
    place-items: center;
    width: 36px;
    height: 36px;
    border-radius: 50%;
    color: var(--text-dim);
    flex-shrink: 0;
  }
  .icon:hover {
    color: var(--text);
    background: var(--surface-2);
  }
  .sm {
    padding: 4px 12px;
    font-size: 0.8rem;
    margin-left: 10px;
  }
  .sources {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(200px, 1fr));
    gap: 12px;
    margin-top: 28px;
  }
  .src {
    padding: 16px;
    border-radius: var(--radius);
    display: flex;
    flex-direction: column;
    gap: 4px;
  }
  .src span {
    width: 28px;
    height: 6px;
    border-radius: 3px;
    margin-bottom: 6px;
  }
  .src small {
    color: var(--text-dim);
  }
</style>
