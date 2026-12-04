import assert from 'node:assert/strict';
import worker from './repo-worker.mjs';

let sent;
globalThis.fetch = async request => {
  sent = request;
  return new Response(null, { status: 401, headers: { 'WWW-Authenticate': 'Bearer realm="https://ghcr.io/token"' } });
};
const env = { ASSETS: { fetch: async () => new Response('asset') } };
assert.equal(await (await worker.fetch(new Request('https://repo.loak.app/flatpak/index/static'), env)).text(), 'asset');
for (const method of ['GET', 'HEAD']) {
  const response = await worker.fetch(new Request('https://repo.loak.app/v2/loakapp/flatpak/manifests/sha256:abc?x=1', {
    method, headers: { authorization: 'Bearer test', accept: 'application/vnd.oci.image.manifest.v1+json' },
  }), env);
  assert.equal(sent.url, 'https://ghcr.io/v2/loakapp/flatpak/manifests/sha256:abc?x=1');
  assert.equal(sent.method, method);
  assert.equal(sent.headers.get('authorization'), 'Bearer test');
  assert.equal(sent.redirect, 'manual');
  assert.equal(sent.cache, 'no-store');
  assert.equal(response.status, 401);
  assert.equal(response.headers.get('www-authenticate'), 'Bearer realm="https://ghcr.io/token"');
}
assert.equal((await worker.fetch(new Request('https://repo.loak.app/v2/loakapp/flatpak/blobs/x', { method: 'PUT' }), env)).status, 405);
assert.equal((await worker.fetch(new Request('https://repo.loak.app/v2/someone/else/manifests/latest'), env)).status, 404);
console.log('registry proxy: OK');
