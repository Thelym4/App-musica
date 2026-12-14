// Cliente HTTP para la API del servidor Onda.
export class ApiError extends Error {
  constructor(status, message) {
    super(message);
    this.status = status;
  }
}

let onUnauthorized = () => {};
export function setUnauthorizedHandler(fn) {
  onUnauthorized = fn;
}

async function request(method, path, body) {
  const opts = { method, credentials: 'same-origin', headers: {} };
  if (body !== undefined) {
    opts.headers['Content-Type'] = 'application/json';
    opts.body = JSON.stringify(body);
  }
  const res = await fetch(`/api${path}`, opts);
  if (res.status === 401 && !path.startsWith('/auth/')) {
    onUnauthorized();
  }
  if (!res.ok) {
    let msg = res.statusText;
    try {
      const data = await res.json();
      msg = data.detail || msg;
    } catch {}
    throw new ApiError(res.status, typeof msg === 'string' ? msg : 'Error del servidor');
  }
  return res.status === 204 ? null : res.json();
}

const qs = (params) => {
  const p = new URLSearchParams();
  for (const [k, v] of Object.entries(params)) if (v !== undefined && v !== null && v !== '') p.set(k, v);
  const s = p.toString();
  return s ? `?${s}` : '';
};

export const api = {
  me: () => request('GET', '/auth/me'),
  login: (password) => request('POST', '/auth/login', { password }),
  logout: () => request('POST', '/auth/logout'),

  home: () => request('GET', '/home'),
  tracks: (params = {}) => request('GET', `/tracks${qs(params)}`),
  track: (id) => request('GET', `/tracks/${id}`),
  updateTrack: (id, data) => request('PATCH', `/tracks/${id}`, data),
  deleteTrack: (id) => request('DELETE', `/tracks/${id}`),
  lyrics: (id) => request('GET', `/tracks/${id}/lyrics`),
  refreshLyrics: (id) => request('POST', `/tracks/${id}/lyrics/refresh`),
  played: (id, seconds) => request('POST', `/tracks/${id}/played`, { seconds }),
  versions: (q, page, source) => request('GET', `/versions${qs({ q, page, source })}`),
  search: (q) => request('GET', `/search${qs({ q })}`),
  albums: () => request('GET', '/albums'),
  album: (name, artist) => request('GET', `/album${qs({ name, artist })}`),
  artists: () => request('GET', '/artists'),
  artist: (name) => request('GET', `/artist${qs({ name })}`),
  smart: (kind) => request('GET', `/smart/${kind}`),
  stats: (days = 30) => request('GET', `/stats${qs({ days })}`),
  scan: () => request('POST', '/library/scan'),

  playlists: () => request('GET', '/playlists'),
  playlist: (id) => request('GET', `/playlists/${id}`),
  createPlaylist: (name, description = '') => request('POST', '/playlists', { name, description }),
  updatePlaylist: (id, data) => request('PATCH', `/playlists/${id}`, data),
  deletePlaylist: (id) => request('DELETE', `/playlists/${id}`),
  addToPlaylist: (id, trackIds) => request('POST', `/playlists/${id}/tracks`, { track_ids: trackIds }),
  removeFromPlaylist: (id, trackId) => request('DELETE', `/playlists/${id}/tracks/${trackId}`),
  reorderPlaylist: (id, trackIds) => request('PUT', `/playlists/${id}/order`, { track_ids: trackIds }),

  downloads: () => request('GET', '/downloads'),
  download: (input, opts = {}) => request('POST', '/downloads', { input, ...opts }),
  retryDownload: (id) => request('POST', `/downloads/${id}/retry`),
  cancelDownload: (id) => request('DELETE', `/downloads/${id}`),
  clearDownloads: () => request('DELETE', '/downloads/finished'),
};

export const coverUrl = (cover, size = 'l') => (cover ? `/api/covers/${cover}${size === 's' ? '?size=s' : ''}` : null);
export const streamUrl = (id) => `/api/tracks/${id}/stream`;

export function fmtTime(sec) {
  if (!isFinite(sec) || sec < 0) sec = 0;
  const m = Math.floor(sec / 60);
  const s = Math.floor(sec % 60);
  if (m >= 60) return `${Math.floor(m / 60)}:${String(m % 60).padStart(2, '0')}:${String(s).padStart(2, '0')}`;
  return `${m}:${String(s).padStart(2, '0')}`;
}

export function fmtDuration(sec) {
  sec = Math.round(sec || 0);
  const h = Math.floor(sec / 3600);
  const m = Math.floor((sec % 3600) / 60);
  if (h) return `${h} h ${m} min`;
  return `${m} min`;
}

export function fmtSize(bytes) {
  if (!bytes) return '0 MB';
  const gb = bytes / 1024 ** 3;
  return gb >= 1 ? `${gb.toFixed(1)} GB` : `${(bytes / 1024 ** 2).toFixed(0)} MB`;
}
