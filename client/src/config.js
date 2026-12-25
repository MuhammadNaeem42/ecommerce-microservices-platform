/** Every service is reached through the same origin: nginx (Docker) or the Vite proxy (dev) routes /api/<name>/. */
export const API = {
  auth: '/api/auth',
  catalog: '/api/catalog',
  payment: '/api/payment',
  search: '/api/search',
};

export const STORE_NAME = import.meta.env.VITE_STORE_NAME || 'Storefront';

/** Uploaded images are stored by the catalog service as /images/<file>; external URLs are used as they are. */
export function imageSrc(url) {
  if (!url) return null;
  return url.startsWith('/images/') ? `${API.catalog}${url}` : url;
}
