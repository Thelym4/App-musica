<script>
  import { api } from '../lib/api.js';

  let { onLogin } = $props();
  let password = $state('');
  let error = $state('');
  let busy = $state(false);

  async function submit(e) {
    e.preventDefault();
    busy = true;
    error = '';
    try {
      await api.login(password);
      onLogin();
    } catch (err) {
      error = err.message;
    } finally {
      busy = false;
    }
  }
</script>

<div class="wrap">
  <form class="card glass-strong" onsubmit={submit}>
    <img src="/icons/icon-192.png" alt="" width="84" height="84" />
    <h1>Onda</h1>
    <p>Tu música, en tu servidor.</p>
    <!-- svelte-ignore a11y_autofocus -->
    <input class="field" type="password" placeholder="Contraseña" bind:value={password} autocomplete="current-password" autofocus />
    {#if error}<div class="err">{error}</div>{/if}
    <button class="btn primary" disabled={busy || !password}>{busy ? 'Entrando…' : 'Entrar'}</button>
  </form>
</div>

<style>
  .wrap {
    min-height: 100dvh;
    display: grid;
    place-items: center;
    padding: 20px;
  }
  .card {
    width: min(380px, 100%);
    padding: 36px 28px;
    border-radius: calc(var(--radius) * 1.4);
    display: flex;
    flex-direction: column;
    align-items: center;
    gap: 12px;
    text-align: center;
  }
  img {
    border-radius: 22px;
    box-shadow: 0 14px 40px rgba(0, 0, 0, 0.5);
  }
  h1 {
    margin: 6px 0 0;
    font-size: 2.2rem;
    letter-spacing: -0.03em;
  }
  p {
    margin: 0 0 10px;
    color: var(--text-dim);
  }
  .field,
  .btn {
    width: 100%;
  }
  .btn {
    justify-content: center;
  }
  .err {
    color: #fca5a5;
    font-size: 0.9rem;
  }
</style>
