import assert from 'node:assert/strict';
import { test } from 'node:test';
import handler from '../api/catalogue.js';

async function read(path, baseUrl) {
  const calls = [];
  process.env.VITE_API_BASE_URL = baseUrl;
  globalThis.fetch = async (url) => {
    calls.push(url);
    return new Response('[]', { headers: { 'content-type': 'application/json' } });
  };
  let code;
  const response = { setHeader() {}, status(value) { code = value; return this; }, json() { return this; } };
  await handler({ method: 'GET', query: { chemin: path } }, response);
  return { code, calls };
}

test('une adresse collée avec un blanc reste utilisable', async () => {
  for (const base of ['https://api.example.test', '\thttps://api.example.test/', ' https://api.example.test/ \n']) {
    const { code, calls } = await read('/paroisses/public', base);
    assert.equal(code, 200);
    assert.deepEqual(calls, ['https://api.example.test/paroisses/public']);
  }
});

test('sans adresse sûre ou hors du catalogue, rien n’est demandé au serveur', async () => {
  assert.deepEqual(await read('/paroisses/public', ''), { code: 503, calls: [] });
  assert.deepEqual(await read('/paroisses/public', 'http://api.example.test'), { code: 503, calls: [] });
  assert.deepEqual(await read('/demandes', 'https://api.example.test'), { code: 404, calls: [] });
});
