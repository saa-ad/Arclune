import test from 'node:test';
import assert from 'node:assert/strict';
import { JioSaavnProvider } from '../providers/JioSaavnProvider';
import { ProviderRegistry } from '../providers/ProviderRegistry';
import { createApp } from '../app';

test('JioSaavnProvider.getLyrics: parses valid lyrics, replaces <br> with newlines, and decodes HTML entities', async () => {
  const mockFetch = async () => {
    const rawJson = JSON.stringify({
      lyrics: 'Line 1<br>Line 2<br/>Line 3<br />&quot;Quoted&quot; &amp; &#039;Apos&#039;',
      script_tracking_url: 'https://www.jiosaavn.com/stats.php',
      lyrics_copyright: 'Lyrics powered by JioSaavn',
      snippet: 'Snippet'
    });
    return new Response(rawJson, {
      status: 200,
      headers: { 'Content-Type': 'application/json' }
    });
  };

  const provider = new JioSaavnProvider();
  const lyrics = await provider.getLyrics('track123', { fetchFn: mockFetch as any });
  assert.equal(lyrics, 'Line 1\nLine 2\nLine 3\n"Quoted" & \'Apos\'');
});

test('JioSaavnProvider.getLyrics: parses JSON correctly despite Content-Type: text/html', async () => {
  const mockFetch = async () => {
    const rawJson = JSON.stringify({
      lyrics: 'Tum Hi Ho<br>Hum Tere Bin',
      lyrics_copyright: 'Lyrics powered by JioSaavn'
    });
    return new Response(rawJson, {
      status: 200,
      headers: { 'Content-Type': 'text/html; charset=UTF-8' }
    });
  };

  const provider = new JioSaavnProvider();
  const lyrics = await provider.getLyrics('aRZbUYD7', { fetchFn: mockFetch as any });
  assert.equal(lyrics, 'Tum Hi Ho\nHum Tere Bin');
});

test('JioSaavnProvider.getLyrics: returns null when upstream returns status: failure', async () => {
  const mockFetch = async () => {
    const rawJson = JSON.stringify({
      status: 'failure',
      error: { msg: 'Something went wrong please try again' }
    });
    return new Response(rawJson, {
      status: 200,
      headers: { 'Content-Type': 'application/json' }
    });
  };

  const provider = new JioSaavnProvider();
  const lyrics = await provider.getLyrics('noLyricsTrack', { fetchFn: mockFetch as any });
  assert.equal(lyrics, null);
});

test('JioSaavnProvider.getLyrics: returns null when lyrics field is missing or empty', async () => {
  const provider = new JioSaavnProvider();

  // Missing lyrics field
  const mockMissing = async () => new Response(JSON.stringify({ status: 'success' }), { status: 200 });
  const resMissing = await provider.getLyrics('track1', { fetchFn: mockMissing as any });
  assert.equal(resMissing, null);

  // Empty lyrics string
  const mockEmpty = async () => new Response(JSON.stringify({ lyrics: '   ' }), { status: 200 });
  const resEmpty = await provider.getLyrics('track2', { fetchFn: mockEmpty as any });
  assert.equal(resEmpty, null);
});

test('JioSaavnProvider.getLyrics: throws on malformed JSON upstream body', async () => {
  const mockFetch = async () => new Response('<html><body>Error Page</body></html>', {
    status: 200,
    headers: { 'Content-Type': 'text/html' }
  });

  const provider = new JioSaavnProvider();
  await assert.rejects(
    async () => provider.getLyrics('track123', { fetchFn: mockFetch as any }),
    /Malformed JSON received from upstream JioSaavn lyrics/
  );
});

test('JioSaavnProvider.getLyrics: throws on unexpected response structures', async () => {
  const provider = new JioSaavnProvider();

  // Array payload instead of object
  const mockArray = async () => new Response(JSON.stringify([1, 2, 3]), { status: 200 });
  await assert.rejects(
    async () => provider.getLyrics('trackArr', { fetchFn: mockArray as any }),
    /Unexpected response structure/
  );

  // Unrelated object payload without lyrics or recognized failure status
  const mockUnrelated = async () => new Response(JSON.stringify({ unexpected: 'payload', code: 500 }), { status: 200 });
  await assert.rejects(
    async () => provider.getLyrics('trackUnrelated', { fetchFn: mockUnrelated as any }),
    /Unexpected response structure/
  );
});

test('JioSaavnProvider.getLyrics: throws on upstream 429 rate limit', async () => {
  const mockFetch = async () => new Response('Too Many Requests', { status: 429 });
  const provider = new JioSaavnProvider();
  await assert.rejects(
    async () => provider.getLyrics('track429', { fetchFn: mockFetch as any }),
    (err: any) => err.statusCode === 429 || /rate limit reached/i.test(err.message)
  );
});

test('JioSaavnProvider.getLyrics: returns null on upstream 404 client error', async () => {
  const mockFetch = async () => new Response('Not Found', { status: 404 });
  const provider = new JioSaavnProvider();
  const lyrics = await provider.getLyrics('track404', { fetchFn: mockFetch as any });
  assert.equal(lyrics, null);
});

test('JioSaavnProvider.getLyrics: throws on upstream 500 server error', async () => {
  const mockFetch = async () => new Response('Server Error', { status: 500 });
  const provider = new JioSaavnProvider();
  await assert.rejects(
    async () => provider.getLyrics('track500', { fetchFn: mockFetch as any }),
    /Upstream JioSaavn lyrics returned HTTP 500/
  );
});

test('JioSaavnProvider.getLyrics: throws on upstream 502/503/504 server errors', async () => {
  const provider = new JioSaavnProvider();
  for (const status of [502, 503, 504]) {
    const mockFetch = async () => new Response('Server Error', { status });
    await assert.rejects(
      async () => provider.getLyrics(`track${status}`, { fetchFn: mockFetch as any }),
      new RegExp(`Upstream JioSaavn lyrics returned HTTP ${status}`)
    );
  }
});

test('JioSaavnProvider.getLyrics: throws TimeoutError on timeout', async () => {
  const mockFetch = async () => {
    const err = new Error('The operation was aborted due to timeout');
    (err as any).name = 'TimeoutError';
    throw err;
  };
  const provider = new JioSaavnProvider();
  await assert.rejects(
    async () => provider.getLyrics('trackTimeout', { fetchFn: mockFetch as any }),
    (err: any) => err.name === 'TimeoutError'
  );
});

test('JioSaavnProvider.getLyrics: propagates AbortError on abort', async () => {
  const controller = new AbortController();
  controller.abort();
  const provider = new JioSaavnProvider();
  await assert.rejects(
    async () => provider.getLyrics('trackAbort', { signal: controller.signal }),
    (err: any) => err.name === 'AbortError'
  );
});

test('JioSaavnProvider.getLyrics: rejects invalid, blank, or oversized track IDs without network calls', async () => {
  let fetchCalled = false;
  const mockFetch = async () => {
    fetchCalled = true;
    return new Response('{}', { status: 200 });
  };
  const provider = new JioSaavnProvider();

  assert.equal(await provider.getLyrics('', { fetchFn: mockFetch as any }), null);
  assert.equal(await provider.getLyrics('   ', { fetchFn: mockFetch as any }), null);
  assert.equal(await provider.getLyrics('a'.repeat(65), { fetchFn: mockFetch as any }), null);
  assert.equal(await provider.getLyrics('track with spaces', { fetchFn: mockFetch as any }), null);
  assert.equal(await provider.getLyrics('track/slash', { fetchFn: mockFetch as any }), null);
  assert.equal(await provider.getLyrics('track?query=1', { fetchFn: mockFetch as any }), null);
  assert.equal(fetchCalled, false);
});

test('REST App: GET /lyrics/jiosaavn/:trackId returns 200 with lyrics when found', async () => {
  const provider = new JioSaavnProvider();
  provider.getLyrics = async (id: string) => {
    if (id === 'validTrack') return 'Verse 1\nVerse 2';
    return null;
  };

  const registry = new ProviderRegistry();
  registry.register(provider);
  const app = createApp(registry);

  const server = app.listen(0);
  const port = (server.address() as any).port;

  try {
    const res = await fetch(`http://127.0.0.1:${port}/lyrics/jiosaavn/validTrack`);
    assert.equal(res.status, 200);
    const body = await res.json() as any;
    assert.equal(body.provider, 'jiosaavn');
    assert.equal(body.lyrics, 'Verse 1\nVerse 2');
  } finally {
    server.close();
  }
});

test('REST App: GET /lyrics/jiosaavn/:trackId returns 404 when lyrics not found', async () => {
  const provider = new JioSaavnProvider();
  provider.getLyrics = async () => null;

  const registry = new ProviderRegistry();
  registry.register(provider);
  const app = createApp(registry);

  const server = app.listen(0);
  const port = (server.address() as any).port;

  try {
    const res = await fetch(`http://127.0.0.1:${port}/lyrics/jiosaavn/missingTrack`);
    assert.equal(res.status, 404);
    const body = await res.json() as any;
    assert.match(body.error, /Lyrics not found/);
  } finally {
    server.close();
  }
});

test('REST App: GET /lyrics/jiosaavn returns 400 for missing, blank, malformed, or oversized IDs', async () => {
  const app = createApp();
  const server = app.listen(0);
  const port = (server.address() as any).port;

  try {
    // Missing ID
    const resEmpty = await fetch(`http://127.0.0.1:${port}/lyrics/jiosaavn`);
    assert.equal(resEmpty.status, 400);

    // Oversized ID
    const resOversized = await fetch(`http://127.0.0.1:${port}/lyrics/jiosaavn/${'a'.repeat(65)}`);
    assert.equal(resOversized.status, 400);
    const bodyOversized = await resOversized.json() as any;
    assert.match(bodyOversized.error, /maximum length/);

    // Malformed ID
    const resMalformed = await fetch(`http://127.0.0.1:${port}/lyrics/jiosaavn/bad%20id%20here`);
    assert.equal(resMalformed.status, 400);
    const bodyMalformed = await resMalformed.json() as any;
    assert.match(bodyMalformed.error, /invalid characters/);
  } finally {
    server.close();
  }
});

test('REST App: rejects arbitrary/unsupported provider names', async () => {
  const app = createApp();
  const server = app.listen(0);
  const port = (server.address() as any).port;

  try {
    // Non-jiosaavn provider path
    const resKugou = await fetch(`http://127.0.0.1:${port}/lyrics/kugou/123`);
    assert.equal(resKugou.status, 400);
    const bodyKugou = await resKugou.json() as any;
    assert.match(bodyKugou.error, /Only 'jiosaavn' is supported/);

    // Arbitrary provider path
    const resArbitrary = await fetch(`http://127.0.0.1:${port}/lyrics/arbitraryProvider/123`);
    assert.equal(resArbitrary.status, 400);
    const bodyArbitrary = await resArbitrary.json() as any;
    assert.match(bodyArbitrary.error, /Only 'jiosaavn' is supported/);

    // Non-jiosaavn query param
    const resQuery = await fetch(`http://127.0.0.1:${port}/lyrics?provider=netease&id=123`);
    assert.equal(resQuery.status, 400);
    const bodyQuery = await resQuery.json() as any;
    assert.match(bodyQuery.error, /Only 'jiosaavn' is supported/);
  } finally {
    server.close();
  }
});

test('REST App: maps upstream timeout to 504 and upstream error to 502', async () => {
  const provider = new JioSaavnProvider();
  provider.getLyrics = async (id: string) => {
    if (id === 'timeoutTrack') {
      const err = new Error('JioSaavn lyrics request timed out');
      (err as any).name = 'TimeoutError';
      throw err;
    }
    throw new Error('Connection reset by peer');
  };

  const registry = new ProviderRegistry();
  registry.register(provider);
  const app = createApp(registry);

  const server = app.listen(0);
  const port = (server.address() as any).port;

  try {
    // Timeout
    const resTimeout = await fetch(`http://127.0.0.1:${port}/lyrics/jiosaavn/timeoutTrack`);
    assert.equal(resTimeout.status, 504);
    const bodyTimeout = await resTimeout.json() as any;
    assert.match(bodyTimeout.error, /timed out/);

    // 502 Service error
    const resError = await fetch(`http://127.0.0.1:${port}/lyrics/jiosaavn/errorTrack`);
    assert.equal(resError.status, 502);
    const bodyError = await resError.json() as any;
    assert.match(bodyError.error, /Upstream JioSaavn service error/);
  } finally {
    server.close();
  }
});
