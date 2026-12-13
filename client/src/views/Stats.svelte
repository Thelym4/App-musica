<script>
  import { api, fmtDuration } from '../lib/api.js';
  import { player } from '../lib/player.svelte.js';
  import { artistHref } from '../lib/router.svelte.js';
  import { ui } from '../lib/ui.svelte.js';
  import Cover from '../components/Cover.svelte';

  let days = $state(30);
  let s = $state(null);
  $effect(() => {
    ui.libraryVersion;
    api.stats(days).then((d) => (s = d));
  });

  const hours = $derived.by(() => {
    const arr = Array(24).fill(0);
    for (const h of s?.by_hour || []) arr[h.hour] = h.n;
    return arr;
  });
  const maxHour = $derived(Math.max(1, ...hours));
  const peak = $derived(hours.indexOf(Math.max(...hours)));
  const persona = $derived.by(() => {
    if (!s?.plays) return null;
    if (peak >= 0 && peak < 6) return ['🦉', 'Noctámbulo musical', 'Tu música suena cuando el mundo duerme'];
    if (peak < 12) return ['🌅', 'Madrugador', 'Empiezas el día con banda sonora'];
    if (peak < 18) return ['☀️', 'Productivo con ritmo', 'Tus tardes tienen música de fondo'];
    return ['🌙', 'Alma nocturna', 'Las noches son tu momento'];
  });
</script>

<div class="page">
  <div class="top">
    <h1>Tu Onda</h1>
    <div class="chips">
      {#each [[7, '7 días'], [30, '30 días'], [365, 'Este año']] as [d, l]}
        <button class="chip" class:on={days === d} onclick={() => (days = d)}>{l}</button>
      {/each}
    </div>
  </div>

  {#if s}
    {#if !s.plays}
      <p class="muted empty-hint">Aún no hay escuchas en este periodo. ¡Dale al play y vuelve más tarde!</p>
    {:else}
      <div class="big glass">
        <div class="metric">
          <b>{Math.round(s.listened_seconds / 60).toLocaleString('es')}</b>
          <span>minutos escuchados</span>
        </div>
        <div class="metric">
          <b>{s.plays.toLocaleString('es')}</b>
          <span>reproducciones</span>
        </div>
        {#if persona}
          <div class="persona">
            <span class="emo">{persona[0]}</span>
            <div><b>{persona[1]}</b><small>{persona[2]}</small></div>
          </div>
        {/if}
      </div>

      <div class="two">
        <section class="glass">
          <h2 class="section-title">Canciones top</h2>
          {#each s.top_tracks as t, i (t.id)}
            <button class="item" onclick={() => player.playList(s.top_tracks, i, { source: { label: 'Tu Onda · Top', href: '/stats' } })}>
              <span class="rank">{i + 1}</span>
              <Cover cover={t.cover} />
              <div class="m"><div>{t.title}</div><small>{t.artist}</small></div>
              <span class="n">{t.n}×</span>
            </button>
          {/each}
        </section>
        <section class="glass">
          <h2 class="section-title">Artistas top</h2>
          {#each s.top_artists as a, i}
            <a class="item" href={artistHref(a.name)}>
              <span class="rank">{i + 1}</span>
              <Cover cover={a.cover} round />
              <div class="m"><div>{a.name}</div></div>
              <span class="n">{a.n}×</span>
            </a>
          {/each}
        </section>
      </div>

      <section class="glass hours-box">
        <h2 class="section-title">¿Cuándo escuchas música?</h2>
        <div class="hours">
          {#each hours as n, h}
            <div class="hcol" title="{h}:00 · {n} reproducciones">
              <div class="hbar" class:peak={h === peak} style:height="{(n / maxHour) * 100}%"></div>
              {#if h % 3 === 0}<small>{h}h</small>{/if}
            </div>
          {/each}
        </div>
      </section>
    {/if}

    <p class="muted lib">Tu biblioteca: {s.library.tracks} canciones · {fmtDuration(s.library.duration)} de música</p>
  {/if}
</div>

<style>
  .top {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 12px;
    flex-wrap: wrap;
    margin: 18px 0;
  }
  h1 {
    margin: 0;
    font-size: clamp(1.7rem, 4vw, 2.4rem);
  }
  .chips {
    display: flex;
    gap: 8px;
  }
  .big {
    display: flex;
    flex-wrap: wrap;
    gap: 28px;
    align-items: center;
    padding: 24px;
    border-radius: var(--radius);
    margin-bottom: 18px;
    background: linear-gradient(135deg, color-mix(in srgb, var(--accent) 30%, var(--surface)), color-mix(in srgb, var(--accent-2) 20%, var(--surface)));
  }
  .metric b {
    display: block;
    font-size: clamp(2rem, 5vw, 3.2rem);
    line-height: 1;
    letter-spacing: -0.03em;
  }
  .metric span {
    color: var(--text-dim);
  }
  .persona {
    display: flex;
    align-items: center;
    gap: 12px;
    margin-left: auto;
  }
  .emo {
    font-size: 2.6rem;
  }
  .persona small {
    display: block;
    color: var(--text-dim);
  }
  .two {
    display: grid;
    grid-template-columns: 1fr 1fr;
    gap: 18px;
  }
  section {
    padding: 8px 16px 14px;
    border-radius: var(--radius);
  }
  .item {
    display: flex;
    align-items: center;
    gap: 12px;
    width: 100%;
    padding: 6px;
    border-radius: calc(var(--radius) * 0.6);
    text-align: left;
  }
  .item:hover {
    background: var(--surface-2);
  }
  .item :global(.cover) {
    width: 42px;
    height: 42px;
  }
  .rank {
    width: 20px;
    text-align: center;
    font-weight: 800;
    color: var(--accent);
  }
  .m {
    flex: 1;
    min-width: 0;
  }
  .m div {
    font-weight: 650;
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
  }
  .m small {
    color: var(--text-dim);
  }
  .n {
    color: var(--text-dim);
    font-size: 0.85rem;
    font-variant-numeric: tabular-nums;
  }
  .hours-box {
    margin-top: 18px;
  }
  .hours {
    display: grid;
    grid-template-columns: repeat(24, 1fr);
    gap: 4px;
    height: 160px;
    align-items: end;
  }
  .hcol {
    height: 100%;
    display: flex;
    flex-direction: column;
    justify-content: flex-end;
    align-items: center;
    gap: 4px;
    position: relative;
    padding-bottom: 18px;
  }
  .hbar {
    width: 100%;
    min-height: 2px;
    border-radius: 4px 4px 0 0;
    background: color-mix(in srgb, var(--accent) 55%, transparent);
  }
  .hbar.peak {
    background: linear-gradient(to top, var(--accent), var(--accent-2));
  }
  .hcol small {
    position: absolute;
    bottom: 0;
    font-size: 0.65rem;
    color: var(--text-dim);
  }
  .lib {
    margin-top: 24px;
    text-align: center;
  }
  @media (max-width: 860px) {
    .two {
      grid-template-columns: 1fr;
    }
    .persona {
      margin-left: 0;
    }
  }
</style>
