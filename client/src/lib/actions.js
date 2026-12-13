// Acciones comunes sobre canciones (menú contextual, me gusta, borrar...).
import { api } from './api.js';
import { player } from './player.svelte.js';
import { albumHref, artistHref, navigate } from './router.svelte.js';
import { confirmDialog, libraryChanged, toast, ui } from './ui.svelte.js';

export async function toggleLike(track) {
  const liked = !track.liked;
  track.liked = liked ? 1 : 0;
  player.updateTrack(track.id, { liked: track.liked });
  try {
    await api.updateTrack(track.id, { liked });
    toast(liked ? 'Añadida a tus favoritas' : 'Quitada de favoritas');
    if (!liked) libraryChanged();
  } catch (e) {
    track.liked = liked ? 0 : 1;
    toast(e.message, { type: 'error' });
  }
}

export function trackMenu(track, { playlistId = null, onRemoved = null } = {}) {
  const items = [
    { label: 'Reproducir a continuación', icon: 'next', action: () => (player.playNext(track), toast('Sonará a continuación')) },
    { label: 'Añadir a la cola', icon: 'queue', action: () => (player.addToQueue(track), toast('Añadida a la cola')) },
    { label: 'Añadir a playlist…', icon: 'plus', action: () => (ui.modal = { type: 'add-to-playlist', tracks: [track] }) },
    { label: track.liked ? 'Quitar de favoritas' : 'Añadir a favoritas', icon: track.liked ? 'heart-fill' : 'heart', action: () => toggleLike(track) },
    { sep: true },
    { label: 'Ir al artista', icon: 'user', action: () => navigate(artistHref(track.artist)) },
  ];
  if (track.album) items.push({ label: 'Ir al álbum', icon: 'disc', action: () => navigate(albumHref(track.album, track.album_artist || track.artist)) });
  items.push({ label: 'Editar información', icon: 'edit', action: () => (ui.modal = { type: 'edit-track', track }) });
  items.push({ sep: true });
  if (playlistId) {
    items.push({
      label: 'Quitar de esta playlist',
      icon: 'minus',
      action: async () => {
        await api.removeFromPlaylist(playlistId, track.id);
        toast('Quitada de la playlist');
        onRemoved?.(track);
        libraryChanged();
      },
    });
  }
  items.push({
    label: 'Eliminar del servidor',
    icon: 'trash',
    danger: true,
    action: async () => {
      if (!(await confirmDialog('¿Eliminar canción?', `Se borrará «${track.title}» del servidor. No se puede deshacer.`, 'Eliminar', true))) return;
      await api.deleteTrack(track.id);
      toast('Canción eliminada');
      onRemoved?.(track);
      libraryChanged();
    },
  });
  return items;
}
