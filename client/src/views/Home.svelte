<script>
  import { api, fmtDuration, fmtSize } from '../lib/api.js';
  import { player } from '../lib/player.svelte.js';
  import { albumHref } from '../lib/router.svelte.js';
  import { ui } from '../lib/ui.svelte.js';
  import Card from '../components/Card.svelte';
  import Cover from '../components/Cover.svelte';
  import Icon from '../components/Icon.svelte';

  let data = $state(null);
  $effect(() => {
    ui.libraryVersion;
    api.home().then((d) => (data = d)).catch(() => {});
  });

  const h = new Date().getHours();
  const greeting = h < 6 ? 'Buenas noches' : h < 13 ? 'Buenos días' : h < 21 ? 'Buenas tardes' : 'Buenas noches';

  const smart = [
    { kind: 'liked', label: 'Tus favoritas', icon: 'heart-fill', g: 'linear-gradient(135deg, #7c3aed, #db2777)' },
    { kind: 'most-played', label: 'Las más escuchadas', icon: 'star', g: 'linear-gradient(135deg, #ea580c, #facc15)' },
    { kind: 'recent', label: 'Añadidas recientemente', icon: 'sparkles', g: 'linear-gradient(135deg, #0891b2, #22c55e)' },
    { kind: 'unplayed', label: 'Aún sin escuchar', icon: 'disc', g: 'linear-gradient(135deg, #2563eb, #06b6d4)' },
    { kind: 'history', label: 'Escuchadas hace poco', icon: 'clock', g: 'linear-gradient(135deg, #be123c, #f97316)' },
    { kind: 'forgotten', label: 'Olvidadas', icon: 'refresh', g: 'linear-gradient(135deg, #4d7c0f, #14b8a6)' },
  ];

  async function playSmart(kind) {
    const d = await api.smart(kind);
    player.playList(d.tracks, 0, { source: { label: d.name, href: `/smart/${kind}` } });
  }
  async function playPlaylist(id) {
    const p = await api.playlist(id);
    player.playList(p.tracks, 0, { source: { label: p.name, href: `/playlist/${id}` } });
  }
  async function playAlbum(a) {
    const d = await api.album(a.name, a.artist);
    player.playList(d.tracks, 0, { source: { label: d.name, href: albumHref(a.name, a.artist) } });
  }
</script>

<div class="page">
  <h1 class="greet">{greeting}</h1>

  {#if data && data.stats.tracks === 0}
    <div class="empty glass">
      <div class="big"><Icon name="download" size={40} /></div>
      <h2>Tu biblioteca está vacía</h2>
      <p>Pega enlaces de YouTube, Spotify, SoundCloud o cualquier web de música y Onda los descargará en tu servidor.</p>
      <a class="btn" href="/downloads"><Icon name="plus" size={18} /> Descargar mi primera canción</a>
    </div>
  {/if}

  <div class="quick">
    {#each smart.slice(0, 6) as s}
      <a class="qi glass" href="/smart/{s.kind}">
        <div class="qic" style:background={s.g}><Icon name={s.icon} size={22} /></div>
        <span>{s.label}</span>
        <button class="qplay" onclick={(e) => (e.preventDefault(), playSmart(s.kind))} aria-label="Reproducir"><Icon name="play" size={18} /></button>
      </a>
    {/each}
  </div>

  {#if data?.recent_played.length}
    <section>
      <h2 class="section-title">Escuchado recientemente</h2>
      <div class="scroller">
        {#each data.recent_played as t, i (t.id)}
          <button class="tile" onclick={() => player.playList(data.recent_played, i, { source: { label: 'Escuchado recientemente', href: '/smart/history' } })}>
            <Cover cover={t.cover} />
            <div class="tt">{t.title}</div>
            <div class="ts">{t.artist}</div>
          </button>
        {/each}
      </div>
    </section>
  {/if}

  {#if data?.recent_added.length}
    <section>
      <h2 class="section-title">Añadidas recientemente <a href="/smart/recent">Ver todo</a></h2>
      <div class="scroller">
        {#each data.recent_added as t, i (t.id)}
          <button class="tile" onclick={() => player.playList(data.recent_added, i, { source: { label: 'Añadidas recientemente', href: '/smart/recent' } })}>
            <Cover cover={t.cover} />
            <div class="tt">{t.title}</div>
            <div class="ts">{t.artist}</div>
          </button>
        {/each}
      </div>
    </section>
  {/if}

  {#if data?.playlists.length}
    <section>
      <h2 class="section-title">Tus playlists <a href="/library/playlists">Ver todo</a></h2>
      <div class="cards">
        {#each data.playlists as p (p.id)}
          <Card href="/playlist/{p.id}" cover={p.cover} title={p.name} subtitle="{p.tracks} canciones" onplay={() => playPlaylist(p.id)} />
        {/each}
      </div>
    </section>
  {/if}

  {#if data?.albums.length}
    <section>
      <h2 class="section-title">Álbumes <a href="/library/albums">Ver todo</a></h2>
      <div class="cards">
        {#each data.albums as a}
          <Card href={albumHref(a.name, a.artist)} cover={a.cover} title={a.name} subtitle={a.artist} onplay={() => playAlbum(a)} />
        {/each}
      </div>
    </section>
  {/if}

  {#if data?.stats.tracks}
    <section class="stats glass">
      <div><b>{data.stats.tracks}</b><span>canciones</span></div>
      <div><b>{data.stats.artists}</b><span>artistas</span></div>
      <div><b>{data.stats.albums}</b><span>álbumes</span></div>
      <div><b>{fmtDuration(data.stats.duration)}</b><span>de música</span></div>
      <div><b>{fmtSize(data.stats.size)}</b><span>en el servidor</span></div>
    </section>
  {/if}
</div>

<style>
  .greet {
    font-size: clamp(1.8rem, 4vw, 2.6rem);
    margin: 18px 0 18px;
    letter-spacing: -0.02em;
  }
  .empty {
    text-align: center;
    padding: 40px 24px;
    border-radius: var(--radius);
    margin-bottom: 28px;
  }
  .empty .big {
    width: 80px;
    height: 80px;
    margin: 0 auto 10px;
    border-radius: 50%;
    display: grid;
    place-items: center;
    background: linear-gradient(135deg, var(--accent), var(--accent-2));
    color: white;
  }
  .empty p {
    color: var(--text-dim);
    max-width: 460px;
    margin: 8px auto 20px;
  }
  .quick {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(250px, 1fr));
    gap: 10px;
    margin-bottom: 32px;
  }
  .qi {
    position: relative;
    display: flex;
    align-items: center;
    gap: 14px;
    border-radius: calc(var(--radius) * 0.7);
    overflow: hidden;
    font-weight: 700;
    padding-right: 12px;
    transition: background 0.2s;
  }
  .qi:hover {
    background: var(--surface-2);
  }
  .qic {
    width: 60px;
    height: 60px;
    display: grid;
    place-items: center;
    color: white;
    flex-shrink: 0;
  }
  .qplay {
    margin-left: auto;
    width: 38px;
    height: 38px;
    border-radius: 50%;
    display: grid;
    place-items: center;
    background: var(--accent);
    color: var(--on-accent);
    opacity: 0;
    transition: opacity 0.2s;
    flex-shrink: 0;
  }
  .qi:hover .qplay {
    opacity: 1;
  }
  section {
    margin-bottom: 30px;
  }
  .scroller {
    display: grid;
    grid-auto-flow: column;
    grid-auto-columns: 150px;
    gap: 14px;
    overflow-x: auto;
    padding-bottom: 8px;
    scroll-snap-type: x mandatory;
    scrollbar-width: thin;
  }
  .tile {
    text-align: left;
    scroll-snap-align: start;
    min-width: 0;
    padding: 0;
  }
  .tile :global(.cover) {
    box-shadow: 0 8px 22px rgba(0, 0, 0, 0.35);
    margin-bottom: 8px;
    transition: transform 0.2s;
  }
  .tile:hover :global(.cover) {
    transform: translateY(-3px);
  }
  .tt {
    font-weight: 650;
    font-size: 0.92rem;
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
  }
  .ts {
    color: var(--text-dim);
    font-size: 0.82rem;
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
  }
  .stats {
    display: flex;
    flex-wrap: wrap;
    justify-content: space-around;
    gap: 16px;
    padding: 20px;
    border-radius: var(--radius);
  }
  .stats div {
    display: flex;
    flex-direction: column;
    align-items: center;
  }
  .stats b {
    font-size: 1.4rem;
    background: linear-gradient(90deg, var(--accent), var(--accent-2));
    -webkit-background-clip: text;
    background-clip: text;
    color: transparent;
  }
  .stats span {
    color: var(--text-dim);
    font-size: 0.82rem;
  }
  @media (max-width: 760px) {
    .quick {
      grid-template-columns: 1fr 1fr;
      gap: 8px;
    }
    .qic {
      width: 50px;
      height: 50px;
    }
    .qi {
      font-size: 0.82rem;
      gap: 10px;
    }
    .qplay {
      display: none;
    }
    .scroller {
      grid-auto-columns: 130px;
    }
  }
</style>
