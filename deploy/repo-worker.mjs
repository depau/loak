// Keep the OCI registry identity on repo.loak.app while GHCR stores the images: Flatpak's
// system helper checks signatures against the remote's host (flatpak#6962), so the registry
// must answer here too. Only our package, read-only: this is not a general GHCR proxy.
const REPOSITORY = '/v2/loakapp/flatpak/';

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (!url.pathname.startsWith('/v2/')) return env.ASSETS.fetch(request);
    if (url.pathname !== '/v2/' && !url.pathname.startsWith(REPOSITORY)) {
      return new Response('Not found', { status: 404 });
    }
    if (request.method !== 'GET' && request.method !== 'HEAD') {
      return new Response('Method not allowed', { status: 405, headers: { Allow: 'GET, HEAD' } });
    }
    url.hostname = 'ghcr.io';
    url.port = '';
    url.protocol = 'https:';
    const headers = new Headers(request.headers);
    headers.delete('host');
    return fetch(new Request(url, { method: request.method, headers, redirect: 'manual', cache: 'no-store' }));
  },
};
