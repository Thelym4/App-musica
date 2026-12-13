// Estado global de la interfaz: avisos, menús contextuales, diálogos y caché de playlists.
import { api } from './api.js';

export const ui = $state({
  toasts: [],
  menu: null, // { x, y, items: [{label, icon, action, danger, sub}] }
  modal: null, // { type: 'add-to-playlist' | 'edit-track' | 'confirm' | 'prompt', ... }
  nowPlaying: false,
  queueOpen: false,
  playlists: [],
  libraryVersion: 0, // aumenta cuando cambia la biblioteca para que las vistas recarguen
});

let toastId = 0;
export function toast(text, { type = 'info', action = null, timeout = 3500 } = {}) {
  const id = ++toastId;
  ui.toasts.push({ id, text, type, action });
  setTimeout(() => dismissToast(id), timeout);
}
export function dismissToast(id) {
  const i = ui.toasts.findIndex((t) => t.id === id);
  if (i >= 0) ui.toasts.splice(i, 1);
}

export function openMenu(event, items) {
  event.preventDefault();
  event.stopPropagation();
  const r = event.currentTarget?.getBoundingClientRect?.();
  const x = event.clientX || (r ? r.left : 0);
  const y = event.clientY || (r ? r.bottom : 0);
  ui.menu = { x, y, items };
}

export async function refreshPlaylists() {
  try {
    ui.playlists = await api.playlists();
  } catch {}
}

export function libraryChanged() {
  ui.libraryVersion++;
  refreshPlaylists();
}

export function confirmDialog(title, text, confirmLabel = 'Aceptar', danger = false) {
  return new Promise((resolve) => {
    ui.modal = { type: 'confirm', title, text, confirmLabel, danger, resolve };
  });
}

export function promptDialog(title, value = '', placeholder = '') {
  return new Promise((resolve) => {
    ui.modal = { type: 'prompt', title, value, placeholder, resolve };
  });
}
