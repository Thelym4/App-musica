// Router mínimo basado en la History API.
const routes = [
  ['/', 'home'],
  ['/search', 'search'],
  ['/library', 'library'],
  ['/library/:tab', 'library'],
  ['/downloads', 'downloads'],
  ['/settings', 'settings'],
  ['/stats', 'stats'],
  ['/playlist/:id', 'playlist'],
  ['/smart/:kind', 'smart'],
  ['/album', 'album'],
  ['/artist', 'artist'],
  ['/share', 'share'],
];

function match(pathname) {
  for (const [pattern, name] of routes) {
    const pp = pattern.split('/').filter(Boolean);
    const up = pathname.split('/').filter(Boolean);
    if (pp.length !== up.length) continue;
    const params = {};
    let ok = true;
    pp.forEach((seg, i) => {
      if (seg.startsWith(':')) params[seg.slice(1)] = decodeURIComponent(up[i]);
      else if (seg !== up[i]) ok = false;
    });
    if (ok) return { name, params };
  }
  return { name: 'home', params: {} };
}

function current() {
  const { name, params } = match(location.pathname);
  return { name, params, query: Object.fromEntries(new URLSearchParams(location.search)), path: location.pathname + location.search };
}

export const route = $state(current());

function update() {
  Object.assign(route, current());
}

export function navigate(path, { replace = false } = {}) {
  if (path === location.pathname + location.search) return;
  history[replace ? 'replaceState' : 'pushState']({}, '', path);
  update();
  document.querySelector('main')?.scrollTo({ top: 0 });
}

export function back() {
  if (history.length > 1) history.back();
  else navigate('/');
}

window.addEventListener('popstate', update);

// Intercepta clics en <a href="/..."> internos.
document.addEventListener('click', (e) => {
  const a = e.target.closest?.('a[href]');
  if (!a || a.target || e.ctrlKey || e.metaKey || e.shiftKey || e.button !== 0) return;
  const href = a.getAttribute('href');
  if (!href.startsWith('/') || href.startsWith('/api/')) return;
  e.preventDefault();
  navigate(href);
});

export const albumHref = (name, artist) => `/album?${new URLSearchParams({ name, artist })}`;
export const artistHref = (name) => `/artist?${new URLSearchParams({ name })}`;
