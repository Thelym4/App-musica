// Cola de descargas en tiempo real (Server-Sent Events).
import { libraryChanged } from './ui.svelte.js';

export const downloads = $state({ jobs: [], connected: false });

let es = null;
let doneIds = null;
let changeTimer;

export function connectDownloads() {
  if (es) return;
  es = new EventSource('/api/downloads/events');
  es.onopen = () => (downloads.connected = true);
  es.onerror = () => {
    downloads.connected = false;
    // EventSource reintenta solo; si el servidor nos rechaza, cerramos y reintentamos más tarde.
    if (es.readyState === EventSource.CLOSED) {
      es = null;
      setTimeout(connectDownloads, 5000);
    }
  };
  es.onmessage = (e) => {
    const jobs = JSON.parse(e.data);
    const done = new Set(jobs.filter((j) => j.status === 'done' && j.kind === 'track').map((j) => j.id));
    if (doneIds && [...done].some((id) => !doneIds.has(id))) {
      // Llegaron canciones nuevas: refrescar vistas (agrupado para no recargar en exceso).
      clearTimeout(changeTimer);
      changeTimer = setTimeout(libraryChanged, 800);
    }
    doneIds = done;
    downloads.jobs = jobs;
  };
}

export function disconnectDownloads() {
  es?.close();
  es = null;
}
