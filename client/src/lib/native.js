// Puente con la app nativa de Android (WebView). En el navegador `native` es null y nada cambia.
// La app expone `window.OndaNative` (Java) y llama a `window.__ondaNative`, `__ondaBack` y `__ondaShare` (JS).
export const native = typeof window !== 'undefined' && window.OndaNative ? window.OndaNative : null;
export const isNative = !!native;

export function nativeCall(method, ...args) {
  if (!native) return;
  try {
    native[method](...args);
  } catch (e) {
    console.warn('OndaNative.' + method, e);
  }
}
