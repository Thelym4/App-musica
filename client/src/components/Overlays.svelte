<script>
  // Menú contextual, diálogos y avisos.
  import { tick } from 'svelte';
  import { api } from '../lib/api.js';
  import { player } from '../lib/player.svelte.js';
  import { dismissToast, libraryChanged, toast, ui } from '../lib/ui.svelte.js';
  import Cover from './Cover.svelte';
  import Icon from './Icon.svelte';

  // ---------------- Menú contextual
  let menuEl = $state();
  let menuPos = $state({ x: 0, y: 0 });
  $effect(() => {
    if (!ui.menu) return;
    menuPos = { x: ui.menu.x, y: ui.menu.y };
    tick().then(() => {
      if (!menuEl) return;
      const r = menuEl.getBoundingClientRect();
      menuPos = {
        x: Math.max(8, Math.min(ui.menu.x, innerWidth - r.width - 8)),
        y: ui.menu.y + r.height > innerHeight - 8 ? Math.max(8, ui.menu.y - r.height) : ui.menu.y,
      };
    });
  });
  function runItem(item) {
    ui.menu = null;
    Promise.resolve(item.action?.()).catch((e) => toast(e.message, { type: 'error' }));
  }

  // ---------------- Diálogos
  let input = $state('');
  let newName = $state('');
  let edit = $state({});
  $effect(() => {
    const m = ui.modal;
    if (!m) return;
    if (m.type === 'prompt') input = m.value || '';
    if (m.type === 'add-to-playlist') newName = '';
    if (m.type === 'edit-track') {
      const t = m.track;
      edit = { title: t.title, artist: t.artist, album: t.album || '', album_artist: t.album_artist || '', genre: t.genre || '', year: t.year || '' };
    }
  });
  function closeModal(result) {
    ui.modal?.resolve?.(result);
    ui.modal = null;
  }
  async function addTo(playlist) {
    const ids = ui.modal.tracks.map((t) => t.id);
    await api.addToPlaylist(playlist.id, ids);
    toast(`Añadida a «${playlist.name}»`);
    libraryChanged();
    closeModal();
  }
  async function createAndAdd() {
    if (!newName.trim()) return;
    const p = await api.createPlaylist(newName.trim());
    await addTo(p);
  }
  async function saveEdit() {
    const t = ui.modal.track;
    const body = { ...edit, year: edit.year ? Number(edit.year) : null };
    const updated = await api.updateTrack(t.id, body);
    Object.assign(t, updated);
    player.updateTrack(t.id, updated);
    toast('Información actualizada');
    libraryChanged();
    closeModal();
  }
  function focus(node) {
    setTimeout(() => node.focus(), 30);
  }
</script>

<svelte:window
  onkeydown={(e) => {
    if (e.key === 'Escape') {
      if (ui.menu) ui.menu = null;
      else if (ui.modal) closeModal(null);
    }
  }}
/>

{#if ui.menu}
  <div class="backdrop clear" onclick={() => (ui.menu = null)} oncontextmenu={(e) => (e.preventDefault(), (ui.menu = null))} role="presentation"></div>
  <div class="menu glass-strong" bind:this={menuEl} style:left="{menuPos.x}px" style:top="{menuPos.y}px" role="menu">
    {#each ui.menu.items as item}
      {#if item.sep}
        <hr />
      {:else}
        <button class="mi" class:danger={item.danger} onclick={() => runItem(item)} role="menuitem">
          {#if item.icon}<Icon name={item.icon} size={17} />{/if}
          <span>{item.label}</span>
        </button>
      {/if}
    {/each}
  </div>
{/if}

{#if ui.modal}
  <div class="backdrop" onclick={() => closeModal(null)} role="presentation"></div>
  <div class="modal glass-strong" role="dialog" aria-modal="true">
    {#if ui.modal.type === 'confirm'}
      <h3>{ui.modal.title}</h3>
      <p>{ui.modal.text}</p>
      <div class="actions">
        <button class="btn ghost" onclick={() => closeModal(false)}>Cancelar</button>
        <button class="btn" class:danger={ui.modal.danger} onclick={() => closeModal(true)} use:focus>{ui.modal.confirmLabel}</button>
      </div>
    {:else if ui.modal.type === 'prompt'}
      <h3>{ui.modal.title}</h3>
      <form onsubmit={(e) => (e.preventDefault(), closeModal(input.trim() || null))}>
        <input class="field" bind:value={input} placeholder={ui.modal.placeholder} use:focus />
        <div class="actions">
          <button type="button" class="btn ghost" onclick={() => closeModal(null)}>Cancelar</button>
          <button class="btn" type="submit">Guardar</button>
        </div>
      </form>
    {:else if ui.modal.type === 'add-to-playlist'}
      <h3>Añadir a playlist</h3>
      <form class="row" onsubmit={(e) => (e.preventDefault(), createAndAdd())}>
        <input class="field" bind:value={newName} placeholder="Nueva playlist…" use:focus />
        <button class="btn" type="submit" disabled={!newName.trim()}><Icon name="plus" size={18} /></button>
      </form>
      <div class="pl-list">
        {#each ui.playlists as p (p.id)}
          <button class="pl" onclick={() => addTo(p)}>
            <Cover cover={p.cover} />
            <div><div>{p.name}</div><small>{p.tracks} canciones</small></div>
          </button>
        {:else}
          <p class="dim">Aún no tienes playlists. Escribe un nombre arriba para crear una.</p>
        {/each}
      </div>
    {:else if ui.modal.type === 'edit-track'}
      <h3>Editar información</h3>
      <form class="edit" onsubmit={(e) => (e.preventDefault(), saveEdit())}>
        <label>Título<input class="field" bind:value={edit.title} required /></label>
        <label>Artista<input class="field" bind:value={edit.artist} required /></label>
        <label>Álbum<input class="field" bind:value={edit.album} /></label>
        <label>Artista del álbum<input class="field" bind:value={edit.album_artist} /></label>
        <div class="two">
          <label>Género<input class="field" bind:value={edit.genre} /></label>
          <label>Año<input class="field" type="number" bind:value={edit.year} min="1900" max="2100" /></label>
        </div>
        <div class="actions">
          <button type="button" class="btn ghost" onclick={() => closeModal(null)}>Cancelar</button>
          <button class="btn" type="submit">Guardar</button>
        </div>
      </form>
    {/if}
  </div>
{/if}

<div class="toasts">
  {#each ui.toasts as t (t.id)}
    <div class="toast glass-strong" class:error={t.type === 'error'} role="status">
      <Icon name={t.type === 'error' ? 'alert' : 'check'} size={18} />
      <span>{t.text}</span>
      {#if t.action}
        <button
          onclick={() => {
            t.action.run();
            dismissToast(t.id);
          }}>{t.action.label}</button
        >
      {/if}
    </div>
  {/each}
</div>

<style>
  .backdrop {
    position: fixed;
    inset: 0;
    z-index: 90;
    background: rgba(0, 0, 0, 0.5);
    backdrop-filter: blur(4px);
    animation: fade 0.15s;
  }
  .backdrop.clear {
    background: transparent;
    backdrop-filter: none;
  }
  @keyframes fade {
    from {
      opacity: 0;
    }
  }
  .menu {
    position: fixed;
    z-index: 91;
    min-width: 230px;
    padding: 6px;
    border-radius: calc(var(--radius) * 0.8);
    animation: pop 0.12s ease-out;
  }
  @keyframes pop {
    from {
      transform: scale(0.96);
      opacity: 0;
    }
  }
  .mi {
    display: flex;
    align-items: center;
    gap: 12px;
    width: 100%;
    padding: 10px 12px;
    border-radius: calc(var(--radius) * 0.5);
    text-align: left;
    font-size: 0.92rem;
    font-weight: 550;
  }
  .mi:hover {
    background: var(--surface-2);
  }
  .mi.danger {
    color: #f87171;
  }
  hr {
    border: 0;
    border-top: 1px solid var(--border);
    margin: 4px 6px;
  }
  .modal {
    position: fixed;
    z-index: 91;
    left: 50%;
    top: 50%;
    transform: translate(-50%, -50%);
    width: min(440px, calc(100vw - 32px));
    max-height: calc(100dvh - 40px);
    overflow: auto;
    padding: 22px;
    border-radius: var(--radius);
    animation: pop 0.18s ease-out;
  }
  h3 {
    margin: 0 0 14px;
  }
  p {
    color: var(--text-dim);
    margin: 0 0 16px;
  }
  .actions {
    display: flex;
    justify-content: flex-end;
    gap: 10px;
    margin-top: 18px;
  }
  .btn.danger {
    background: #ef4444;
    color: white;
  }
  .row {
    display: flex;
    gap: 8px;
  }
  .row .field {
    flex: 1;
  }
  .pl-list {
    display: flex;
    flex-direction: column;
    gap: 2px;
    margin-top: 12px;
    max-height: 50vh;
    overflow: auto;
  }
  .pl {
    display: flex;
    align-items: center;
    gap: 12px;
    padding: 8px;
    border-radius: calc(var(--radius) * 0.6);
    text-align: left;
    font-weight: 600;
  }
  .pl:hover {
    background: var(--surface-2);
  }
  .pl :global(.cover) {
    width: 44px;
    height: 44px;
  }
  .pl small {
    color: var(--text-dim);
    font-weight: 500;
  }
  .dim {
    color: var(--text-dim);
    font-size: 0.9rem;
  }
  .edit {
    display: flex;
    flex-direction: column;
    gap: 10px;
  }
  .edit label {
    display: flex;
    flex-direction: column;
    gap: 4px;
    font-size: 0.8rem;
    color: var(--text-dim);
    font-weight: 600;
  }
  .two {
    display: grid;
    grid-template-columns: 1fr 120px;
    gap: 10px;
  }
  .toasts {
    position: fixed;
    z-index: 100;
    left: 50%;
    bottom: calc(110px + env(safe-area-inset-bottom));
    transform: translateX(-50%);
    display: flex;
    flex-direction: column;
    gap: 8px;
    align-items: center;
    pointer-events: none;
  }
  .toast {
    display: flex;
    align-items: center;
    gap: 10px;
    padding: 10px 16px;
    border-radius: 99px;
    font-weight: 600;
    font-size: 0.9rem;
    pointer-events: auto;
    animation: pop 0.2s ease-out;
    white-space: nowrap;
  }
  .toast :global(svg) {
    color: var(--accent);
  }
  .toast.error :global(svg) {
    color: #f87171;
  }
  .toast button {
    color: var(--accent);
    font-weight: 800;
    margin-left: 6px;
  }
  @media (max-width: 760px) {
    .toasts {
      bottom: calc(150px + env(safe-area-inset-bottom));
    }
    .toast {
      white-space: normal;
      max-width: calc(100vw - 32px);
    }
  }
</style>
