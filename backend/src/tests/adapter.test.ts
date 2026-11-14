import test from 'node:test';
import assert from 'node:assert/strict';
import { decryptMediaUrl, selectBitrateUrl, upgradeArtworkUrl } from '../utils/crypto';
import { cleanHtmlText } from '../utils/htmlEntities';
import { JioSaavnProvider } from '../providers/JioSaavnProvider';
import { KuGouProvider } from '../providers/KuGouProvider';
import { NetEaseProvider } from '../providers/NetEaseProvider';
import { ProviderRegistry } from '../providers/ProviderRegistry';
import { createApp } from '../app';

test('decryptMediaUrl: decrypts valid JioSaavn encrypted URL', () => {
  const encrypted = 'ID2ieOjCrwfgWvL5sXl4B1ImC5QfbsDyok8+Kkj4UVVjmqr+I7Pa/cfiBl0GDvlxr/4/xBOO0rPWqTqdHcZrbhw7tS9a8Gtq';
  const decrypted = decryptMediaUrl(encrypted);
  assert.equal(decrypted, 'https://aac.saavncdn.com/508/a35c046d7dd92e617b4db70036dd1651_96.mp4');
});

test('decryptMediaUrl: returns null for invalid or empty inputs', () => {
  assert.equal(decryptMediaUrl(null), null);
  assert.equal(decryptMediaUrl(''), null);
  assert.equal(decryptMediaUrl('   '), null);
  assert.equal(decryptMediaUrl('invalid-base64-random-text'), null);
});

test('selectBitrateUrl: selects 320kbps when available', () => {
  const base96 = 'https://aac.saavncdn.com/508/sample_96.mp4';
  const url320 = selectBitrateUrl(base96, true, 320);
  assert.equal(url320, 'https://aac.saavncdn.com/508/sample_320.mp4');
});

test('selectBitrateUrl: falls back to 160kbps when 320kbps is false', () => {
  const base96 = 'https://aac.saavncdn.com/508/sample_96.mp4';
  const url160 = selectBitrateUrl(base96, false, 320);
  assert.equal(url160, 'https://aac.saavncdn.com/508/sample_160.mp4');
});

test('upgradeArtworkUrl: replaces low-res thumbnail with 500x500', () => {
  const lowRes = 'http://c.saavncdn.com/508/album-150x150.jpg';
  const highRes = upgradeArtworkUrl(lowRes);
  assert.equal(highRes, 'https://c.saavncdn.com/508/album-500x500.jpg');
});

test('cleanHtmlText: unescapes HTML entities', () => {
  assert.equal(cleanHtmlText('Rock &amp; Roll'), 'Rock & Roll');
  assert.equal(cleanHtmlText('&quot;Taare&quot;'), '"Taare"');
  assert.equal(cleanHtmlText("It&#039;s My Life"), "It's My Life");
});

test('JioSaavnProvider.mapToProviderTrack: maps complete track schema', () => {
  const provider = new JioSaavnProvider();
  const rawItem = {
    id: 'track123',
    title: 'Taare &amp; Sitare',
    image: 'https://c.saavncdn.com/123/album-150x150.jpg',
    more_info: {
      album: 'Deewar Ke Uss Paar',
      duration: '180',
      '320kbps': 'true',
      has_lyrics: 'true',
      encrypted_media_url: 'ID2ieOjCrwfgWvL5sXl4B1ImC5QfbsDyok8+Kkj4UVVjmqr+I7Pa/cfiBl0GDvlxr/4/xBOO0rPWqTqdHcZrbhw7tS9a8Gtq',
      artistMap: {
        primary_artists: [{ name: 'Aric' }, { name: 'Banjaree' }]
      }
    }
  };

  const track = provider.mapToProviderTrack(rawItem);

  assert.equal(track.providerId, 'jiosaavn');
  assert.equal(track.providerTrackId, 'track123');
  assert.equal(track.title, 'Taare & Sitare');
  assert.equal(track.artist, 'Aric, Banjaree');
  assert.equal(track.album, 'Deewar Ke Uss Paar');
  assert.equal(track.durationMs, 180000);
  assert.equal(track.artworkUrl, 'https://c.saavncdn.com/123/album-500x500.jpg');
  assert.equal(track.streamUri, 'https://aac.saavncdn.com/508/a35c046d7dd92e617b4db70036dd1651_320.mp4');
  assert.deepEqual(track.capabilities, ['SEARCH', 'METADATA', 'STREAM', 'LYRICS']);
});

test('JioSaavnProvider.mapToProviderTrack: handles missing and malformed fields gracefully', () => {
  const provider = new JioSaavnProvider();
  const rawMinimal = {
    id: 'sparse_99'
  };

  const track = provider.mapToProviderTrack(rawMinimal);

  assert.equal(track.providerId, 'jiosaavn');
  assert.equal(track.providerTrackId, 'sparse_99');
  assert.equal(track.title, 'Unknown Title');
  assert.equal(track.artist, 'Unknown Artist');
  assert.equal(track.album, '');
  assert.equal(track.durationMs, 0);
  assert.equal(track.artworkUrl, '');
  assert.equal(track.streamUri, null);
  // Omit STREAM when streamUri is null
  assert.deepEqual(track.capabilities, ['SEARCH', 'METADATA']);
});

test('ProviderRegistry: registers and lists providers', () => {
  const registry = new ProviderRegistry();
  const jio = new JioSaavnProvider();
  registry.register(jio);

  assert.equal(registry.has('jiosaavn'), true);
  assert.equal(registry.has('JIOSAAVN'), true);
  assert.equal(registry.get('jiosaavn')?.providerName, 'JioSaavn');

  const list = registry.list();
  assert.equal(list.length, 1);
  assert.equal(list[0].providerId, 'jiosaavn');
  assert.deepEqual(list[0].capabilities, ['SEARCH', 'METADATA', 'STREAM', 'LYRICS']);
});

test('REST App: GET /health returns status ok and uptime', async () => {
  const app = createApp();
  const server = app.listen(0);
  const address = server.address() as any;
  const port = address.port;

  try {
    const res = await fetch(`http://127.0.0.1:${port}/health`);
    assert.equal(res.status, 200);
    const body = await res.json() as any;
    assert.equal(body.status, 'ok');
    assert.equal(body.service, 'arclune-media-adapter');
    assert.equal(typeof body.uptime, 'number');
  } finally {
    server.close();
  }
});

test('REST App: GET /providers lists active providers', async () => {
  const app = createApp();
  const server = app.listen(0);
  const address = server.address() as any;
  const port = address.port;

  try {
    const res = await fetch(`http://127.0.0.1:${port}/providers`);
    assert.equal(res.status, 200);
    const list = await res.json() as any[];
    assert.equal(list.length, 3);
    const ids = list.map(p => p.providerId);
    assert.ok(ids.includes('jiosaavn'));
    assert.ok(ids.includes('kugou'));
    assert.ok(ids.includes('netease'));
  } finally {
    server.close();
  }
});

test('REST App: GET /search returns 400 when query parameter q is missing', async () => {
  const app = createApp();
  const server = app.listen(0);
  const address = server.address() as any;
  const port = address.port;

  try {
    const res = await fetch(`http://127.0.0.1:${port}/search`);
    assert.equal(res.status, 400);
    const body = await res.json() as any;
    assert.match(body.error, /required/);
  } finally {
    server.close();
  }
});

test('REST App: GET /search returns 404 when unknown provider requested', async () => {
  const app = createApp();
  const server = app.listen(0);
  const address = server.address() as any;
  const port = address.port;

  try {
    const res = await fetch(`http://127.0.0.1:${port}/search?q=test&provider=nonexistent`);
    assert.equal(res.status, 404);
    const body = await res.json() as any;
    assert.match(body.error, /not found/);
  } finally {
    server.close();
  }
});

test('KuGouProvider: initializes and exposes contract', () => {
  const provider = new KuGouProvider();
  assert.equal(provider.providerId, 'kugou');
  assert.equal(provider.providerName, 'KuGou Music');
  assert.deepEqual(provider.supportedCapabilities, ['SEARCH', 'METADATA', 'STREAM']);
});

test('NetEaseProvider: initializes and exposes contract', () => {
  const provider = new NetEaseProvider();
  assert.equal(provider.providerId, 'netease');
  assert.equal(provider.providerName, 'NetEase Cloud Music');
  assert.deepEqual(provider.supportedCapabilities, ['SEARCH', 'METADATA', 'STREAM']);
});
