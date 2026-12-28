import test from 'node:test';
import assert from 'node:assert/strict';
import { JioSaavnProvider } from '../providers/JioSaavnProvider';

test('JioSaavn Retry Policy: configuration constants', () => {
  assert.equal(JioSaavnProvider.RETRY_CONFIG.maxAttempts, 2, 'Maximum attempts must be bounded to 2');
  assert.equal(JioSaavnProvider.RETRY_CONFIG.timeoutMs, 7000, 'Per-attempt timeout must be 7,000ms');
  assert.equal(JioSaavnProvider.RETRY_CONFIG.delayMs, 500, 'Retry delay between attempts must be 500ms');

  // Verify total retry budget is ~14,500ms (7000ms + 500ms + 7000ms)
  const maxBudget = (JioSaavnProvider.RETRY_CONFIG.maxAttempts * JioSaavnProvider.RETRY_CONFIG.timeoutMs) +
    ((JioSaavnProvider.RETRY_CONFIG.maxAttempts - 1) * JioSaavnProvider.RETRY_CONFIG.delayMs);
  assert.equal(maxBudget, 14500, 'Total theoretical retry budget must be exactly 14,500ms');
});

test('JioSaavn Retry Policy: successful first attempt does not trigger retries', async () => {
  const provider = new JioSaavnProvider();
  let callCount = 0;

  const mockFetch = (async (url: any, init: any) => {
    callCount++;
    assert.ok(init?.signal instanceof AbortSignal, 'Must provide an AbortSignal');
    return new Response(JSON.stringify({ ok: true }), { status: 200 });
  }) as typeof fetch;

  const response = await provider.fetchWithRetry('https://api.jiosaavn.com/test', {
    fetchFn: mockFetch
  });

  assert.equal(callCount, 1, 'Successful first attempt must make exactly 1 call');
  assert.equal(response.status, 200);
});

test('JioSaavn Retry Policy: non-retryable 4xx responses (400, 401, 403, 404, 422) are not retried', async () => {
  const provider = new JioSaavnProvider();

  for (const status of [400, 401, 403, 404, 422]) {
    let callCount = 0;
    const mockFetch = (async () => {
      callCount++;
      return new Response(JSON.stringify({ error: 'Client Error' }), { status });
    }) as typeof fetch;

    const response = await provider.fetchWithRetry('https://api.jiosaavn.com/test', {
      fetchFn: mockFetch,
      delayMs: 5
    });

    assert.equal(callCount, 1, `HTTP ${status} is a client error and must not be retried`);
    assert.equal(response.status, status);
  }
});

test('JioSaavn Retry Policy: HTTP 500 and full 5xx range + 429 trigger exactly one retry', async () => {
  const provider = new JioSaavnProvider();

  for (const retryableStatus of [429, 500, 502, 503, 504, 520, 599]) {
    let callCount = 0;
    const mockFetch = (async () => {
      callCount++;
      if (callCount === 1) {
        return new Response('Transient Server Error', { status: retryableStatus });
      }
      return new Response(JSON.stringify({ success: true }), { status: 200 });
    }) as typeof fetch;

    const response = await provider.fetchWithRetry('https://api.jiosaavn.com/test', {
      fetchFn: mockFetch,
      delayMs: 5
    });

    assert.equal(callCount, 2, `HTTP ${retryableStatus} must trigger attempt 2`);
    assert.equal(response.status, 200, 'Attempt 2 must succeed');
  }
});

test('JioSaavn Retry Policy: response-body is safely disposed before retrying', async () => {
  const provider = new JioSaavnProvider();
  let callCount = 0;
  let bodyCancelled = false;

  const mockFetch = (async () => {
    callCount++;
    if (callCount === 1) {
      // Mock response whose body has a cancel hook
      const mockBody = {
        cancel: async () => {
          bodyCancelled = true;
        }
      };
      return {
        status: 500,
        ok: false,
        body: mockBody
      } as unknown as Response;
    }
    return new Response(JSON.stringify({ success: true }), { status: 200 });
  }) as typeof fetch;

  const response = await provider.fetchWithRetry('https://api.jiosaavn.com/test', {
    fetchFn: mockFetch,
    delayMs: 5
  });

  assert.equal(callCount, 2, 'Must retry on HTTP 500');
  assert.equal(bodyCancelled, true, 'Response body must be safely cancelled/disposed before attempt 2');
  assert.equal(response.status, 200);
});

test('JioSaavn Retry Policy: transient network failure triggers exactly one retry after delay', async () => {
  const provider = new JioSaavnProvider();
  let callCount = 0;

  const mockFetch = (async () => {
    callCount++;
    if (callCount === 1) {
      const timeoutErr = new Error('The operation was aborted due to timeout');
      timeoutErr.name = 'TimeoutError';
      throw timeoutErr;
    }
    return new Response(JSON.stringify({ success: true }), { status: 200 });
  }) as typeof fetch;

  const response = await provider.fetchWithRetry('https://api.jiosaavn.com/test', {
    fetchFn: mockFetch,
    delayMs: 10
  });

  assert.equal(callCount, 2, 'Transient failure on attempt 1 must trigger attempt 2');
  assert.equal(response.status, 200);
});

test('JioSaavn Retry Policy: two failed attempts terminate cleanly without infinite loop', async () => {
  const provider = new JioSaavnProvider();
  let callCount = 0;

  const mockFetch = (async () => {
    callCount++;
    const connErr = new Error('fetch failed');
    (connErr as any).cause = { code: 'ECONNRESET' };
    throw connErr;
  }) as typeof fetch;

  await assert.rejects(
    async () => {
      await provider.fetchWithRetry('https://api.jiosaavn.com/test', {
        fetchFn: mockFetch,
        delayMs: 5
      });
    },
    (err: any) => {
      assert.equal(err.message, 'fetch failed');
      return true;
    }
  );

  assert.equal(callCount, 2, 'Must make exactly 2 attempts before throwing');
});
