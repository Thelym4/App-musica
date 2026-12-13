<script>
  import { api } from '../lib/api.js';
  import { settings } from '../lib/settings.svelte.js';
  import { themes, visualizerStyles } from '../lib/themes.js';
  import { libraryChanged, toast } from '../lib/ui.svelte.js';
  import Icon from '../components/Icon.svelte';
  import { nativeCall } from '../lib/native.js';

  let { installPrompt = null, isNative = false, onInstall, onLogout, passwordRequired = false } = $props();
  let scanning = $state(false);

  async function scan() {
    scanning = true;
    try {
      const r = await api.scan();
      toast(`Escaneo completado: ${r.added} nuevas, ${r.removed} eliminadas`);
      libraryChanged();
    } catch (e) {
      toast(e.message, { type: 'error' });
    } finally {
      scanning = false;
    }
  }
</script>

<div class="page">
  <h1 class="title">Temas y ajustes</h1>

  <h2 class="section-title">Tema</h2>
  <div class="themes">
    {#each themes as t (t.id)}
      <button class="theme" class:on={settings.theme === t.id} onclick={() => (settings.theme = t.id)}>
        <div class="pv" style:background={t.preview}>
          <span class="emoji">{t.emoji}</span>
          {#if settings.theme === t.id}<span class="check"><Icon name="check" size={16} /></span>{/if}
          <div class="mini" style:--a={t.vars['--accent']} style:--b={t.vars['--accent-2']}>
            {#each [0.4, 0.8, 0.55, 1, 0.65, 0.35, 0.7] as h}<i style:height="{h * 100}%"></i>{/each}
          </div>
        </div>
        <div class="tn">{t.name}</div>
        <div class="td">{t.description}</div>
      </button>
    {/each}
  </div>

  <div class="opts glass">
    <label class="opt">
      <div><b>Tema automático según el género</b><small>Rock → Fuego, electrónica → Cyberpunk, lo-fi → Sakura…</small></div>
      <input type="checkbox" class="switch" bind:checked={settings.autoTheme} />
    </label>
    <label class="opt">
      <div><b>Color de acento de la carátula</b><small>Botones y visualizador toman el color de la canción que suena</small></div>
      <input type="checkbox" class="switch" bind:checked={settings.coverAccent} />
    </label>
  </div>

  <h2 class="section-title">Visualizador</h2>
  <div class="chips">
    {#each visualizerStyles as v}
      <button class="chip" class:on={settings.visualizer === v.id} onclick={() => (settings.visualizer = v.id)}>{v.name}</button>
    {/each}
  </div>
  <div class="opts glass">
    <label class="opt">
      <div><b>Mini visualizador en la barra</b><small>Barras pequeñas junto a los controles (escritorio)</small></div>
      <input type="checkbox" class="switch" bind:checked={settings.barVisualizer} />
    </label>
  </div>

  <h2 class="section-title">Animaciones</h2>
  <div class="chips">
    {#each [['high', 'Altas'], ['low', 'Ahorro (30 fps)'], ['off', 'Desactivadas']] as [id, label]}
      <button class="chip" class:on={settings.motion === id} onclick={() => (settings.motion = id)}>{label}</button>
    {/each}
  </div>
  <p class="muted small">En móviles con poca batería, «Ahorro» reduce partículas y fotogramas. «Desactivadas» deja un fondo estático.</p>

  <h2 class="section-title">Aplicación</h2>
  <div class="opts glass">
    {#if isNative}
      <div class="opt">
        <div><b>Servidor</b><small>{location.host}</small></div>
        <button class="btn ghost" onclick={() => nativeCall('openServerSettings')}><Icon name="settings" size={17} /> Cambiar</button>
      </div>
    {:else}
      <div class="opt">
        <div>
          <b>Instalar Onda</b>
          <small>Android: instala la app Onda (APK). Windows 11: icono de instalar en la barra de direcciones de Edge o Chrome.</small>
        </div>
        {#if installPrompt}<button class="btn" onclick={onInstall}><Icon name="download" size={17} /> Instalar</button>{/if}
      </div>
    {/if}
    <div class="opt">
      <div><b>Escanear carpeta de música</b><small>Añade a la biblioteca archivos copiados a mano en el servidor</small></div>
      <button class="btn ghost" onclick={scan} disabled={scanning}><Icon name="refresh" size={17} /> {scanning ? 'Escaneando…' : 'Escanear'}</button>
    </div>
    {#if passwordRequired}
      <div class="opt">
        <div><b>Cerrar sesión</b><small>En este dispositivo</small></div>
        <button class="btn ghost" onclick={onLogout}><Icon name="logout" size={17} /> Salir</button>
      </div>
    {/if}
  </div>

  <h2 class="section-title">Atajos de teclado</h2>
  <div class="keys glass">
    {#each [['Espacio', 'Reproducir / pausar'], ['← →', 'Retroceder / avanzar 5 s'], ['Shift + ← →', 'Canción anterior / siguiente'], ['↑ ↓', 'Volumen'], ['M', 'Silenciar'], ['L', 'Me gusta'], ['F', 'Pantalla completa'], ['/', 'Buscar']] as [k, d]}
      <div><kbd>{k}</kbd><span>{d}</span></div>
    {/each}
  </div>
</div>

<style>
  .title {
    margin: 18px 0 10px;
    font-size: clamp(1.7rem, 4vw, 2.4rem);
  }
  .themes {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(190px, 1fr));
    gap: 14px;
  }
  .theme {
    text-align: left;
    padding: 8px;
    border-radius: var(--radius);
    border: 2px solid transparent;
    transition: all 0.2s;
  }
  .theme:hover {
    background: var(--surface-2);
  }
  .theme.on {
    border-color: var(--accent);
    background: var(--surface-2);
  }
  .pv {
    position: relative;
    aspect-ratio: 16 / 10;
    border-radius: calc(var(--radius) * 0.7);
    overflow: hidden;
    margin-bottom: 8px;
    border: 1px solid rgba(255, 255, 255, 0.1);
  }
  .emoji {
    position: absolute;
    top: 8px;
    left: 10px;
    font-size: 1.5rem;
  }
  .check {
    position: absolute;
    top: 8px;
    right: 8px;
    width: 26px;
    height: 26px;
    border-radius: 50%;
    display: grid;
    place-items: center;
    background: var(--accent);
    color: var(--on-accent);
  }
  .mini {
    position: absolute;
    left: 12px;
    right: 12px;
    bottom: 10px;
    height: 38%;
    display: flex;
    align-items: flex-end;
    gap: 4px;
  }
  .mini i {
    flex: 1;
    border-radius: 3px;
    background: linear-gradient(to top, var(--a), var(--b));
    animation: bounce 1.2s ease-in-out infinite;
  }
  .mini i:nth-child(odd) {
    animation-delay: -0.4s;
  }
  .mini i:nth-child(3n) {
    animation-delay: -0.8s;
  }
  @keyframes bounce {
    50% {
      transform: scaleY(0.55);
    }
  }
  .mini i {
    transform-origin: bottom;
  }
  .tn {
    font-weight: 750;
  }
  .td {
    font-size: 0.8rem;
    color: var(--text-dim);
    line-height: 1.35;
  }
  .opts {
    margin-top: 16px;
    border-radius: var(--radius);
    padding: 4px 16px;
  }
  .opt {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 16px;
    padding: 14px 0;
    border-bottom: 1px solid var(--border);
    cursor: pointer;
  }
  .opt:last-child {
    border-bottom: 0;
  }
  .opt small {
    display: block;
    color: var(--text-dim);
    margin-top: 2px;
  }
  .chips {
    display: flex;
    gap: 8px;
    flex-wrap: wrap;
  }
  .small {
    font-size: 0.85rem;
    margin-top: 8px;
  }
  .keys {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(240px, 1fr));
    gap: 10px;
    padding: 16px;
    border-radius: var(--radius);
  }
  .keys div {
    display: flex;
    align-items: center;
    gap: 10px;
    font-size: 0.9rem;
  }
  kbd {
    background: var(--surface-2);
    border: 1px solid var(--border);
    border-radius: 6px;
    padding: 2px 8px;
    font-family: inherit;
    font-size: 0.8rem;
    font-weight: 700;
    min-width: 34px;
    text-align: center;
  }
</style>
