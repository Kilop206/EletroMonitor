import assert from 'node:assert/strict';
import { test } from 'node:test';
import { getApiHealth } from '../src/app/api-health.ts';

test('consults the same-origin health endpoint', async () => {
  const actual = await getApiHealth(async (path, options) => {
    assert.equal(path, '/api/health');
    assert.equal(options.cache, 'no-store');
    return globalThis.Response.json({ status: 'UP' });
  });
  assert.equal(actual, 'available');
});

test('reports an unhealthy service or unavailable proxy', async () => {
  assert.equal(await getApiHealth(async () => globalThis.Response.json({ status: 'DOWN' })), 'unavailable');
  assert.equal(await getApiHealth(async () => new globalThis.Response(null, { status: 502 })), 'unavailable');
});

test('reports invalid bodies and rejects network failures as unavailable', async () => {
  assert.equal(await getApiHealth(async () => new globalThis.Response('<html></html>')), 'unavailable');
  assert.equal(await getApiHealth(async () => { throw new TypeError('offline'); }), 'unavailable');
});
