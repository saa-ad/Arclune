import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { BackendApiClient } from '../services/api/BackendApiClient';
import { API_CONFIG } from '../services/api/ApiConfig';
import { ProviderService } from '../services/api/ProviderService';

describe('JioSaavn Timeout Policy & Lifecycle (Slice 1.1)', () => {
  let client: BackendApiClient;
  const mockBaseUrl = 'http://localhost:8080';

  beforeEach(() => {
    vi.restoreAllMocks();
    client = new BackendApiClient(mockBaseUrl);
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  describe('1. Timeout configuration verification', () => {
    it('API_CONFIG defines correct timeout hierarchy', () => {
      expect(API_CONFIG.defaultTimeoutMs).toBe(10000);
      expect(API_CONFIG.jiosaavnSearchTimeoutMs).toBe(18000);
      expect(API_CONFIG.jiosaavnTrackTimeoutMs).toBe(15000);
      expect(API_CONFIG.jiosaavnTimeouts.searchMs).toBe(18000);
      expect(API_CONFIG.jiosaavnTimeouts.trackMs).toBe(15000);
    });

    it('JioSaavn search uses the 18-second timeout', async () => {
      const setTimeoutSpy = vi.spyOn(globalThis, 'setTimeout');
      vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce({
        ok: true,
        json: async () => []
      } as Response);

      await client.search('Coldplay', 10, undefined, 'jiosaavn');

      // Find the timeout call corresponding to fetchWithTimeout
      const timeoutCalls = setTimeoutSpy.mock.calls.map(c => c[1]);
      expect(timeoutCalls).toContain(18000);
    });

    it('JioSaavn track resolution uses the 15-second timeout', async () => {
      const setTimeoutSpy = vi.spyOn(globalThis, 'setTimeout');
      vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce({
        ok: true,
        json: async () => ({
          providerId: 'jiosaavn',
          providerTrackId: '123',
          title: 'Song',
          streamUri: 'https://cdn.example.com/audio.mp4'
        })
      } as Response);

      await client.getTrack('jiosaavn', '123');

      const timeoutCalls = setTimeoutSpy.mock.calls.map(c => c[1]);
      expect(timeoutCalls).toContain(15000);
    });

    it('Other providers retain the existing 10-second default for search and track', async () => {
      const setTimeoutSpy = vi.spyOn(globalThis, 'setTimeout');

      // KuGou search
      vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce({
        ok: true,
        json: async () => []
      } as Response);
      await client.search('Test', 10, undefined, 'kugou');
      expect(setTimeoutSpy.mock.calls[0][1]).toBe(10000);

      // NetEase search
      setTimeoutSpy.mockClear();
      vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce({
        ok: true,
        json: async () => []
      } as Response);
      await client.search('Test', 10, undefined, 'netease');
      expect(setTimeoutSpy.mock.calls[0][1]).toBe(10000);

      // KuGou track resolution
      setTimeoutSpy.mockClear();
      vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce({
        ok: true,
        json: async () => ({ providerId: 'kugou', providerTrackId: 'k1', title: 'KuGou Track' })
      } as Response);
      await client.getTrack('kugou', 'k1');
      expect(setTimeoutSpy.mock.calls[0][1]).toBe(10000);
    });
  });

  describe('2. ProviderService integration verification', () => {
    it('ProviderService routes JioSaavn search to BackendApiClient with jiosaavn provider tag', async () => {
      const searchSpy = vi.spyOn(client, 'search').mockResolvedValueOnce([]);
      const service = new ProviderService(client);

      await service.searchAll('Arijit', { providerFilter: 'jiosaavn' });

      expect(searchSpy).toHaveBeenCalledTimes(1);
      expect(searchSpy).toHaveBeenCalledWith('Arijit', 30, undefined, 'jiosaavn');
    });

    it('ProviderService routes JioSaavn track resolution to BackendApiClient getTrack with jiosaavn', async () => {
      const getTrackSpy = vi.spyOn(client, 'getTrack').mockResolvedValueOnce({
        id: 'jiosaavn:iycr0gEh',
        provider: 'jiosaavn',
        providerTrackId: 'iycr0gEh',
        title: 'Taare',
        artist: 'Artist',
        album: 'Deewar',
        durationMs: 180000,
        streamUri: 'https://aac.saavncdn.com/test_320.mp4',
        playbackType: 'full',
        capabilities: ['STREAM']
      });
      const service = new ProviderService(client);

      const resolved = await service.resolveTrackStream({
        id: 'jiosaavn:iycr0gEh',
        provider: 'jiosaavn',
        providerTrackId: 'iycr0gEh',
        title: 'Taare',
        artist: 'Artist',
        album: 'Deewar',
        durationMs: 180000,
        playbackType: 'none',
        capabilities: ['STREAM']
      });

      expect(getTrackSpy).toHaveBeenCalledWith('jiosaavn', 'iycr0gEh', undefined);
      expect(resolved?.streamUri).toBe('https://aac.saavncdn.com/test_320.mp4');
    });
  });

  describe('3. Cancellation & timeout lifecycle', () => {
    it('distinguishes external AbortSignal cancellation from timeout', async () => {
      const userAbort = new AbortController();
      userAbort.abort(); // Pre-aborted

      await expect(client.search('Cancelled', 10, userAbort.signal, 'jiosaavn'))
        .rejects.toThrow('Request aborted');
    });

    it('user-initiated in-flight abort is cleanly identified as AbortError', async () => {
      const userAbort = new AbortController();

      vi.spyOn(globalThis, 'fetch').mockImplementationOnce((_url, init) => {
        return new Promise((_, reject) => {
          init?.signal?.addEventListener('abort', () => {
            const err = new DOMException('The user aborted a request.', 'AbortError');
            reject(err);
          });
        });
      });

      const searchPromise = client.search('AbortMe', 10, userAbort.signal, 'jiosaavn');
      userAbort.abort();

      await expect(searchPromise).rejects.toMatchObject({ name: 'AbortError' });
    });

    it('timeout remains active while response body is being consumed', async () => {
      const customClient = new BackendApiClient(mockBaseUrl, 100, {
        jiosaavnSearchTimeoutMs: 100,
        jiosaavnTrackTimeoutMs: 100
      });

      // Headers arrive immediately, but body streaming hangs and times out
      vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce({
        ok: true,
        json: () => new Promise((_, reject) => {
          setTimeout(() => {
            const abortErr = new DOMException('The operation was aborted.', 'AbortError');
            reject(abortErr);
          }, 150);
        })
      } as Response);

      await expect(customClient.search('StallBody', 10, undefined, 'jiosaavn'))
        .rejects.toThrow('JioSaavn search error: Request timed out after 100ms');
    });

    it('cleans up timeout timer and abort event listeners on success', async () => {
      const clearTimeoutSpy = vi.spyOn(globalThis, 'clearTimeout');
      const userAbort = new AbortController();
      const removeEventListenerSpy = vi.spyOn(userAbort.signal, 'removeEventListener');

      vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce({
        ok: true,
        json: async () => []
      } as Response);

      await client.search('CleanMe', 10, userAbort.signal, 'jiosaavn');

      expect(clearTimeoutSpy).toHaveBeenCalled();
      expect(removeEventListenerSpy).toHaveBeenCalledWith('abort', expect.any(Function));
    });

    it('cleans up timeout timer and abort event listeners on 404 response without body read', async () => {
      const clearTimeoutSpy = vi.spyOn(globalThis, 'clearTimeout');
      const userAbort = new AbortController();
      const removeEventListenerSpy = vi.spyOn(userAbort.signal, 'removeEventListener');

      vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce({
        status: 404,
        ok: false
      } as Response);

      const result = await client.getTrack('jiosaavn', 'missing_id', userAbort.signal);

      expect(result).toBeNull();
      expect(clearTimeoutSpy).toHaveBeenCalled();
      expect(removeEventListenerSpy).toHaveBeenCalledWith('abort', expect.any(Function));
    });

    it('cleans up timeout timer and abort event listeners on HTTP error', async () => {
      const clearTimeoutSpy = vi.spyOn(globalThis, 'clearTimeout');
      const userAbort = new AbortController();
      const removeEventListenerSpy = vi.spyOn(userAbort.signal, 'removeEventListener');

      vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce({
        status: 500,
        statusText: 'Internal Error',
        ok: false,
        text: async () => 'Error message'
      } as Response);

      await expect(client.search('FailingSearch', 10, userAbort.signal, 'jiosaavn'))
        .rejects.toThrow('JioSaavn search error: Backend search failed with HTTP 500: Error message');

      expect(clearTimeoutSpy).toHaveBeenCalled();
      expect(removeEventListenerSpy).toHaveBeenCalledWith('abort', expect.any(Function));
    });

    it('cleans up timeout timer and abort event listeners when response is returned but body is never consumed', async () => {
      const clearTimeoutSpy = vi.spyOn(globalThis, 'clearTimeout');
      const userAbort = new AbortController();
      const removeEventListenerSpy = vi.spyOn(userAbort.signal, 'removeEventListener');

      const realResponse = new Response('unconsumed stream', { status: 200 });
      vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce(realResponse);

      const response = await (client as any).fetchWithTimeout('http://localhost:8080/test', userAbort.signal, 5000);
      expect(response.ok).toBe(true);

      // Caller explicitly abandons response without calling json() or text()
      (response as any).cleanup?.();

      expect(clearTimeoutSpy).toHaveBeenCalled();
      expect(removeEventListenerSpy).toHaveBeenCalledWith('abort', expect.any(Function));
    });

    it('preserves native Response compatibility through Proxy: status, ok, statusText, headers', async () => {
      const realHeaders = new Headers({
        'Content-Type': 'application/json',
        'X-Arclune-Source': 'JioSaavn',
        'Cache-Control': 'no-cache'
      });
      const realResponse = new Response(JSON.stringify([{ providerId: 'jiosaavn', providerTrackId: 'p1', title: 'Song' }]), {
        status: 200,
        statusText: 'OK',
        headers: realHeaders
      });

      vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce(realResponse);

      const response = await (client as any).fetchWithTimeout('http://localhost:8080/test', undefined, 5000);
      try {
        // Assert access to native getters using target as receiver does NOT throw Illegal invocation
        expect(response.status).toBe(200);
        expect(response.ok).toBe(true);
        expect(response.statusText).toBe('OK');
        expect(response.headers).toBeInstanceOf(Headers);
        expect(response.headers.get('Content-Type')).toBe('application/json');
        expect(response.headers.get('X-Arclune-Source')).toBe('JioSaavn');
        expect(response.headers.get('Cache-Control')).toBe('no-cache');
      } finally {
        response.cleanup?.();
      }
    });

    it('actual abortable body-stream times out and aborts stream when body stalls', async () => {
      const customClient = new BackendApiClient(mockBaseUrl, 100, {
        jiosaavnSearchTimeoutMs: 100,
        jiosaavnTrackTimeoutMs: 100
      });

      let streamAborted = false;
      vi.spyOn(globalThis, 'fetch').mockImplementationOnce((_url, init) => {
        init?.signal?.addEventListener('abort', () => {
          streamAborted = true;
        });

        const stallingStream = new ReadableStream({
          start() {
            // Deliberately stall: do not enqueue any data
          }
        });

        return Promise.resolve(new Response(stallingStream, {
          status: 200,
          headers: { 'Content-Type': 'application/json' }
        }));
      });

      await expect(customClient.search('StallStream', 10, undefined, 'jiosaavn'))
        .rejects.toThrow('JioSaavn search error: Request timed out after 100ms');

      expect(streamAborted).toBe(true);
    });
  });
});
