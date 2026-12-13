// Reproductor: cola, aleatorio, repetición, Media Session (pantalla de bloqueo), estadísticas y análisis de audio.
import { api, coverUrl, streamUrl } from './api.js';
import { analysis, attachAnalyser } from './analysis.js';
import { isNative, nativeCall } from './native.js';
import { settings } from './settings.svelte.js';

const STORE = 'onda:player';

class Player {
  queue = $state([]); // canciones en orden original
  order = $state([]); // índices de reproducción (permite aleatorio sin perder el orden)
  pos = $state(-1); // posición dentro de `order`
  playing = $state(false);
  loading = $state(false);
  time = $state(0);
  duration = $state(0);
  buffered = $state(0);
  shuffle = $state(false);
  repeat = $state('off'); // off | all | one
  muted = $state(false);
  source = $state(null); // { label, href } de dónde viene la cola
  sleepAt = $state(null); // timestamp del temporizador para dormir
  error = $state(null);

  current = $derived(this.pos >= 0 && this.order.length ? this.queue[this.order[this.pos]] : null);
  upNext = $derived(this.order.slice(this.pos + 1).map((i) => this.queue[i]));

  audio;
  ctx = null;
  #reported = false;
  #listened = 0;
  #lastTick = 0;
  #sleepTimer = null;
  #fade = null;

  constructor() {
    this.audio = new Audio();
    this.audio.preload = 'auto';
    this.audio.crossOrigin = 'anonymous';
    this.audio.volume = settings.volume;
    const a = this.audio;
    a.addEventListener('play', () => {
      this.playing = true;
      analysis.active = true;
      this.#updateSession();
    });
    a.addEventListener('pause', () => {
      this.playing = false;
      analysis.active = false;
      this.#persist();
      this.#syncNative();
    });
    a.addEventListener('waiting', () => (this.loading = true));
    a.addEventListener('playing', () => (this.loading = false));
    a.addEventListener('canplay', () => (this.loading = false));
    a.addEventListener('loadedmetadata', () => {
      this.duration = a.duration;
      this.#updatePosition();
      this.#updateSession();
    });
    a.addEventListener('seeked', () => this.#syncNative());
    a.addEventListener('progress', () => {
      if (a.buffered.length) this.buffered = a.buffered.end(a.buffered.length - 1);
    });
    a.addEventListener('timeupdate', () => this.#onTime());
    a.addEventListener('ended', () => this.#onEnded());
    a.addEventListener('error', () => {
      if (!a.src) return;
      this.loading = false;
      this.error = 'No se pudo reproducir esta canción';
      setTimeout(() => (this.error = null), 4000);
    });
    this.#setupMediaSession();
    this.#setupNative();
    this.#restore();
    window.addEventListener('beforeunload', () => this.#persist());
  }

  // ------------------------------------------------------------ audio graph
  #ensureContext() {
    if (this.ctx) {
      if (this.ctx.state === 'suspended') this.ctx.resume();
      return;
    }
    try {
      const Ctx = window.AudioContext || window.webkitAudioContext;
      this.ctx = new Ctx({ latencyHint: 'playback' });
      const src = this.ctx.createMediaElementSource(this.audio);
      const analyser = this.ctx.createAnalyser();
      analyser.fftSize = 2048;
      analyser.smoothingTimeConstant = 0.78;
      src.connect(analyser);
      analyser.connect(this.ctx.destination);
      attachAnalyser(analyser);
      // Al volver a primer plano, reanudar el contexto si el sistema lo suspendió.
      document.addEventListener('visibilitychange', () => {
        if (!document.hidden && this.ctx.state === 'suspended' && this.playing) this.ctx.resume();
      });
    } catch (e) {
      console.warn('Web Audio no disponible, sin visualizador', e);
    }
  }

  // --------------------------------------------------------------- control
  playList(tracks, startIndex = 0, { shuffle = null, source = null } = {}) {
    if (!tracks?.length) return;
    this.queue = tracks.slice();
    if (shuffle !== null) this.shuffle = shuffle;
    this.source = source;
    this.#buildOrder(startIndex, shuffle === true);
    this.#load(true);
  }

  #buildOrder(startIndex, randomStart = false) {
    const idx = this.queue.map((_, i) => i);
    if (this.shuffle) {
      const first = randomStart ? Math.floor(Math.random() * idx.length) : startIndex;
      const rest = idx.filter((i) => i !== first);
      for (let i = rest.length - 1; i > 0; i--) {
        const j = Math.floor(Math.random() * (i + 1));
        [rest[i], rest[j]] = [rest[j], rest[i]];
      }
      this.order = [first, ...rest];
      this.pos = 0;
    } else {
      this.order = idx;
      this.pos = startIndex;
    }
  }

  toggleShuffle() {
    this.shuffle = !this.shuffle;
    if (!this.current) return;
    const curIdx = this.order[this.pos];
    if (this.shuffle) {
      const rest = this.order.slice(this.pos + 1);
      for (let i = rest.length - 1; i > 0; i--) {
        const j = Math.floor(Math.random() * (i + 1));
        [rest[i], rest[j]] = [rest[j], rest[i]];
      }
      this.order = [...this.order.slice(0, this.pos + 1), ...rest];
    } else {
      this.order = this.queue.map((_, i) => i);
      this.pos = curIdx;
    }
    this.#persist();
  }

  cycleRepeat() {
    this.repeat = this.repeat === 'off' ? 'all' : this.repeat === 'all' ? 'one' : 'off';
  }

  playNext(track) {
    this.#insert([track], this.pos + 1);
  }

  addToQueue(tracks) {
    this.#insert(Array.isArray(tracks) ? tracks : [tracks], this.order.length);
  }

  #insert(tracks, at) {
    if (!this.current) return this.playList(tracks, 0);
    const base = this.queue.length;
    this.queue = [...this.queue, ...tracks];
    const newIdx = tracks.map((_, i) => base + i);
    this.order = [...this.order.slice(0, at), ...newIdx, ...this.order.slice(at)];
    this.#persist();
  }

  removeFromQueue(orderPos) {
    if (orderPos === this.pos) return;
    this.order = this.order.filter((_, i) => i !== orderPos);
    if (orderPos < this.pos) this.pos -= 1;
  }

  jumpTo(orderPos) {
    this.pos = orderPos;
    this.#load(true);
  }

  toggle() {
    if (!this.current) return;
    if (this.audio.paused) this.play();
    else this.pause();
  }

  play() {
    if (!this.current) return;
    this.#ensureContext();
    if (!this.audio.src) this.#load(true);
    else this.audio.play().catch(() => {});
  }

  pause() {
    this.audio.pause();
  }

  next() {
    if (!this.order.length) return;
    if (this.pos < this.order.length - 1) {
      this.pos += 1;
      return this.#load(true);
    }
    // Fin de la cola
    if (this.repeat === 'all') {
      if (this.shuffle) this.#buildOrder(0, true);
      else this.pos = 0;
      return this.#load(true);
    }
    this.pos = 0;
    this.#load(false);
  }

  prev() {
    if (this.audio.currentTime > 3 || this.pos === 0) {
      this.seek(0);
      return;
    }
    this.pos -= 1;
    this.#load(true);
  }

  seek(t) {
    if (!isFinite(t)) return;
    this.audio.currentTime = Math.max(0, Math.min(t, this.duration || t));
    this.time = this.audio.currentTime;
    this.#updatePosition();
  }

  setVolume(v) {
    v = Math.max(0, Math.min(1, v));
    this.audio.volume = v;
    settings.volume = v;
    if (v > 0) this.muted = false;
    this.audio.muted = this.muted;
  }

  toggleMute() {
    this.muted = !this.muted;
    this.audio.muted = this.muted;
  }

  updateTrack(id, patch) {
    this.queue = this.queue.map((t) => (t.id === id ? { ...t, ...patch } : t));
  }

  /** Temporizador para dormir: baja el volumen poco a poco y pausa. minutes=0 lo cancela. */
  setSleepTimer(minutes) {
    clearTimeout(this.#sleepTimer);
    clearInterval(this.#fade);
    this.audio.volume = settings.volume;
    if (!minutes) {
      this.sleepAt = null;
      return;
    }
    this.sleepAt = Date.now() + minutes * 60000;
    const fadeMs = Math.min(30000, minutes * 60000 * 0.5);
    this.#sleepTimer = setTimeout(() => {
      const start = this.audio.volume;
      const t0 = Date.now();
      this.#fade = setInterval(() => {
        const k = 1 - (Date.now() - t0) / fadeMs;
        if (k <= 0) {
          clearInterval(this.#fade);
          this.pause();
          this.audio.volume = settings.volume;
          this.sleepAt = null;
        } else this.audio.volume = start * k;
      }, 200);
    }, minutes * 60000 - fadeMs);
  }

  // -------------------------------------------------------------- interno
  #load(autoplay) {
    const t = this.current;
    if (!t) return;
    this.#reported = false;
    this.#listened = 0;
    this.time = 0;
    this.duration = t.duration || 0;
    this.buffered = 0;
    this.error = null;
    this.loading = autoplay;
    this.audio.src = streamUrl(t.id);
    if (autoplay) {
      this.#ensureContext();
      this.audio.play().catch(() => (this.loading = false));
    }
    this.#updateSession();
    this.#persist();
  }

  #onTime() {
    const a = this.audio;
    this.time = a.currentTime;
    const now = performance.now();
    if (this.playing && this.#lastTick) this.#listened += Math.min(1, (now - this.#lastTick) / 1000);
    this.#lastTick = now;
    // Cuenta como escuchada tras 30 s o la mitad de la canción.
    if (!this.#reported && this.current && (this.#listened >= 30 || (a.duration && this.#listened >= a.duration * 0.5))) {
      this.#reported = true;
      const t = this.current;
      api.played(t.id, this.#listened).catch(() => {});
      this.updateTrack(t.id, { play_count: (t.play_count || 0) + 1 });
    }
    if (Math.floor(a.currentTime) % 5 === 0) this.#updatePosition();
    if (Math.floor(a.currentTime) % 15 === 0) this.#persist();
  }

  #onEnded() {
    if (this.repeat === 'one') {
      this.audio.currentTime = 0;
      this.audio.play();
      this.#reported = false;
      this.#listened = 0;
      return;
    }
    this.next();
  }

  #setupMediaSession() {
    if (isNative || !('mediaSession' in navigator)) return;
    const ms = navigator.mediaSession;
    const handlers = {
      play: () => this.play(),
      pause: () => this.pause(),
      previoustrack: () => this.prev(),
      nexttrack: () => this.next(),
      seekto: (d) => this.seek(d.seekTime),
      seekbackward: (d) => this.seek(this.audio.currentTime - (d.seekOffset || 10)),
      seekforward: (d) => this.seek(this.audio.currentTime + (d.seekOffset || 10)),
      stop: () => this.pause(),
    };
    for (const [k, fn] of Object.entries(handlers)) {
      try {
        ms.setActionHandler(k, fn);
      } catch {}
    }
  }

  // Órdenes que llegan de la notificación, la pantalla de bloqueo o los auriculares (app Android).
  #setupNative() {
    if (!isNative) return;
    window.__ondaNative = {
      command: (cmd, arg) => {
        if (cmd === 'play') this.play();
        else if (cmd === 'pause') this.pause();
        else if (cmd === 'toggle') this.toggle();
        else if (cmd === 'next') this.next();
        else if (cmd === 'prev') this.prev();
        else if (cmd === 'seek') this.seek(Number(arg) / 1000);
        else if (cmd === 'stop') this.pause();
      },
    };
  }

  #syncNative() {
    if (!isNative || !this.current) return;
    const d = isFinite(this.audio.duration) ? this.audio.duration : this.duration || 0;
    nativeCall('updateState', !this.audio.paused, Math.round((this.audio.currentTime || 0) * 1000), Math.round(d * 1000));
  }

  #updateSession() {
    if (isNative) {
      const t = this.current;
      if (!t) return;
      const d = isFinite(this.audio.duration) && this.audio.duration > 0 ? this.audio.duration : t.duration || 0;
      const art = t.cover ? new URL(coverUrl(t.cover), location.origin).href : '';
      nativeCall('updateMetadata', t.title || '', t.artist || '', t.album || '', art, Math.round(d * 1000));
      this.#syncNative();
      return;
    }
    if (!('mediaSession' in navigator) || !this.current) return;
    const t = this.current;
    const art = t.cover
      ? [
          { src: new URL(coverUrl(t.cover, 's'), location.origin).href, sizes: '300x300', type: 'image/jpeg' },
          { src: new URL(coverUrl(t.cover), location.origin).href, sizes: '1000x1000', type: 'image/jpeg' },
        ]
      : [{ src: '/icons/icon-512.png', sizes: '512x512', type: 'image/png' }];
    navigator.mediaSession.metadata = new MediaMetadata({ title: t.title, artist: t.artist, album: t.album || '', artwork: art });
    navigator.mediaSession.playbackState = this.playing ? 'playing' : 'paused';
  }

  #updatePosition() {
    if (isNative) return this.#syncNative();
    if (!('mediaSession' in navigator) || !navigator.mediaSession.setPositionState) return;
    const d = this.audio.duration;
    if (!isFinite(d) || d <= 0) return;
    try {
      navigator.mediaSession.setPositionState({ duration: d, position: Math.min(this.audio.currentTime, d), playbackRate: 1 });
    } catch {}
  }

  #persist() {
    try {
      localStorage.setItem(
        STORE,
        JSON.stringify({
          queue: this.queue.slice(0, 1000),
          order: this.order.slice(0, 1000),
          pos: this.pos,
          time: this.audio.currentTime || 0,
          shuffle: this.shuffle,
          repeat: this.repeat,
          source: this.source,
        }),
      );
    } catch {}
  }

  #restore() {
    try {
      const s = JSON.parse(localStorage.getItem(STORE) || 'null');
      if (!s?.queue?.length) return;
      this.queue = s.queue;
      this.order = s.order?.length ? s.order.filter((i) => i < s.queue.length) : s.queue.map((_, i) => i);
      this.pos = Math.min(Math.max(0, s.pos), this.order.length - 1);
      this.shuffle = !!s.shuffle;
      this.repeat = s.repeat || 'off';
      this.source = s.source || null;
      if (this.current) {
        this.audio.src = streamUrl(this.current.id);
        this.duration = this.current.duration || 0;
        const t = s.time || 0;
        this.time = t;
        this.audio.addEventListener('loadedmetadata', () => (this.audio.currentTime = t), { once: true });
        this.#updateSession();
      }
    } catch {}
  }
}

export const player = new Player();
