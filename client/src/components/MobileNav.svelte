<script>
  import { route } from '../lib/router.svelte.js';
  import Icon from './Icon.svelte';

  let { downloadsActive = 0 } = $props();
  const nav = [
    { href: '/', name: 'home', label: 'Inicio', icon: 'home' },
    { href: '/search', name: 'search', label: 'Buscar', icon: 'search' },
    { href: '/library', name: 'library', label: 'Biblioteca', icon: 'library' },
    { href: '/downloads', name: 'downloads', label: 'Descargar', icon: 'download' },
    { href: '/settings', name: 'settings', label: 'Temas', icon: 'palette' },
  ];
</script>

<nav class="mnav">
  {#each nav as item}
    <a href={item.href} class:active={route.name === item.name}>
      <span class="ic">
        <Icon name={item.icon} size={23} />
        {#if item.name === 'downloads' && downloadsActive}<span class="dot">{downloadsActive}</span>{/if}
      </span>
      <span>{item.label}</span>
    </a>
  {/each}
</nav>

<style>
  .mnav {
    display: none;
  }
  @media (max-width: 760px) {
    .mnav {
      display: grid;
      grid-template-columns: repeat(5, 1fr);
      padding: 6px 4px calc(6px + env(safe-area-inset-bottom));
      background: linear-gradient(to top, var(--bg) 40%, color-mix(in srgb, var(--bg) 70%, transparent));
      backdrop-filter: blur(18px);
      -webkit-backdrop-filter: blur(18px);
    }
  }
  a {
    display: flex;
    flex-direction: column;
    align-items: center;
    gap: 3px;
    font-size: 0.68rem;
    font-weight: 600;
    color: var(--text-dim);
    padding: 4px 0;
  }
  a.active {
    color: var(--text);
  }
  a.active :global(svg) {
    color: var(--accent);
  }
  .ic {
    position: relative;
  }
  .dot {
    position: absolute;
    top: -4px;
    right: -10px;
    background: var(--accent);
    color: var(--on-accent);
    font-size: 0.6rem;
    font-weight: 800;
    padding: 1px 5px;
    border-radius: 99px;
  }
</style>
