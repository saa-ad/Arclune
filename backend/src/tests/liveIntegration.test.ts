import test from 'node:test';
import assert from 'node:assert/strict';
import { JioSaavnProvider } from '../providers/JioSaavnProvider';

test('Live Integration: search and stream resolution for South Asian tracks', async (t) => {
  const provider = new JioSaavnProvider();
  const testQueries = ['Taare', 'Pasoori', 'Kesariya'];

  for (const q of testQueries) {
    await t.test(`Query: "${q}"`, async () => {
      const results = await provider.search(q, 5);

      assert.ok(results.length > 0, `Search for "${q}" returned empty results`);
      const top = results[0];

      console.log(`\n[Live Test: ${q}]`);
      console.log(`- Title:    ${top.title}`);
      console.log(`- Artist:   ${top.artist}`);
      console.log(`- Album:    ${top.album}`);
      console.log(`- Duration: ${top.durationMs}ms`);
      console.log(`- Artwork:  ${top.artworkUrl}`);
      console.log(`- Stream:   ${top.streamUri}`);
      console.log(`- Caps:     ${top.capabilities.join(', ')}`);

      assert.ok(top.providerTrackId.length > 0, 'providerTrackId must not be empty');
      assert.ok(top.title.length > 0, 'title must not be empty');
      assert.ok(top.streamUri, `streamUri must be resolved for top result of "${q}"`);
      assert.ok(top.capabilities.includes('STREAM'), 'STREAM capability must be present');

      // Verify stream URL with a range request (HTTP 206 / 200 partial content check)
      const headResponse = await fetch(top.streamUri!, {
        method: 'GET',
        headers: { Range: 'bytes=0-1024' }
      });

      console.log(`- Stream Status: ${headResponse.status} ${headResponse.statusText}`);
      console.log(`- Content-Type:  ${headResponse.headers.get('content-type')}`);
      console.log(`- Accept-Ranges: ${headResponse.headers.get('accept-ranges')}`);

      assert.ok(
        headResponse.status === 200 || headResponse.status === 206,
        `Stream URI returned HTTP ${headResponse.status}, expected 200 or 206`
      );

      const contentType = headResponse.headers.get('content-type') || '';
      assert.ok(
        contentType.includes('audio/') || contentType.includes('video/mp4') || contentType.includes('application/octet-stream'),
        `Unexpected Content-Type: ${contentType}`
      );
    });
  }
});
