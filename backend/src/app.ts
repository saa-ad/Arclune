import express, { Request, Response } from 'express';
import cors from 'cors';
import { ProviderRegistry } from './providers/ProviderRegistry';
import { JioSaavnProvider } from './providers/JioSaavnProvider';
import { KuGouProvider } from './providers/KuGouProvider';
import { NetEaseProvider } from './providers/NetEaseProvider';

export function createApp(registry?: ProviderRegistry): express.Application {
  const app = express();
  const providerRegistry = registry || new ProviderRegistry();

  // If no providers registered yet, register standard backend providers
  if (providerRegistry.list().length === 0) {
    providerRegistry.register(new JioSaavnProvider());
    providerRegistry.register(new KuGouProvider());
    providerRegistry.register(new NetEaseProvider());
  }

  app.use(cors());
  app.use(express.json());

  // 1. GET /health
  app.get('/health', (_req: Request, res: Response) => {
    res.json({
      status: 'ok',
      service: 'arclune-media-adapter',
      uptime: process.uptime(),
      timestamp: new Date().toISOString()
    });
  });

  // 2. GET /providers
  app.get('/providers', (_req: Request, res: Response) => {
    res.json(providerRegistry.list());
  });

  // 3. GET /search?q=<query>&provider=<providerId>&limit=<limit>
  app.get('/search', async (req: Request, res: Response) => {
    const query = typeof req.query.q === 'string' ? req.query.q.trim() : '';
    if (!query) {
      res.status(400).json({ error: "Query parameter 'q' is required" });
      return;
    }

    const providerId = typeof req.query.provider === 'string' ? req.query.provider.trim() : '';
    const limitParam = typeof req.query.limit === 'string' ? parseInt(req.query.limit, 10) : 20;
    const limit = isNaN(limitParam) ? 20 : limitParam;

    const provider = providerId
      ? providerRegistry.get(providerId)
      : providerRegistry.getDefault();

    if (!provider) {
      res.status(404).json({
        error: `Provider '${providerId}' not found. Available providers: ${providerRegistry.list().map(p => p.providerId).join(', ')}`
      });
      return;
    }

    try {
      const tracks = await provider.search(query, limit);
      res.json(tracks);
    } catch (err: any) {
      res.status(500).json({ error: `Search failed: ${err.message}` });
    }
  });

  // 4. GET /track/:providerId/:trackId
  app.get('/track/:providerId/:trackId', async (req: Request, res: Response) => {
    const rawProviderId = req.params.providerId;
    const rawTrackId = req.params.trackId;
    const providerId = Array.isArray(rawProviderId) ? rawProviderId[0] : (rawProviderId || '');
    const trackId = Array.isArray(rawTrackId) ? rawTrackId[0] : (rawTrackId || '');

    const provider = providerRegistry.get(providerId);
    if (!provider) {
      res.status(404).json({
        error: `Provider '${providerId}' not found. Available providers: ${providerRegistry.list().map(p => p.providerId).join(', ')}`
      });
      return;
    }

    try {
      const track = await provider.getTrack(trackId);
      if (!track) {
        res.status(404).json({ error: `Track '${trackId}' not found on provider '${providerId}'` });
        return;
      }
      res.json(track);
    } catch (err: any) {
      res.status(500).json({ error: `Failed to retrieve track: ${err.message}` });
    }
  });

  // Track ID validator for JioSaavn lyrics
  function validateTrackId(rawId: any): { valid: boolean; id: string; error?: string } {
    if (!rawId || typeof rawId !== 'string' || !rawId.trim()) {
      return { valid: false, id: '', error: "Track ID is required" };
    }
    const trimmed = rawId.trim();
    if (trimmed.length > 64) {
      return { valid: false, id: trimmed, error: "Track ID exceeds maximum length of 64 characters" };
    }
    if (!/^[a-zA-Z0-9_-]+$/.test(trimmed)) {
      return { valid: false, id: trimmed, error: "Track ID contains invalid characters" };
    }
    return { valid: true, id: trimmed };
  }

  // 5. GET /lyrics/jiosaavn/:trackId and /lyrics/jiosaavn (and /lyrics?id=...)
  app.get(['/lyrics/jiosaavn/:trackId', '/lyrics/jiosaavn', '/lyrics'], async (req: Request, res: Response) => {
    // Check if an explicit non-jiosaavn provider was requested via query parameter
    const queryProvider = typeof req.query.provider === 'string' ? req.query.provider.trim().toLowerCase() : '';
    if (queryProvider && queryProvider !== 'jiosaavn') {
      res.status(400).json({
        error: `Provider '${req.query.provider}' does not support lyrics lookup. Only 'jiosaavn' is supported.`
      });
      return;
    }

    const rawTrackId = req.params.trackId || req.query.id;
    const validation = validateTrackId(Array.isArray(rawTrackId) ? rawTrackId[0] : rawTrackId);

    if (!validation.valid) {
      res.status(400).json({ error: validation.error });
      return;
    }

    const provider = providerRegistry.get('jiosaavn');
    if (!provider || typeof (provider as any).getLyrics !== 'function') {
      res.status(500).json({ error: "JioSaavn provider is unavailable or lyrics lookup not supported" });
      return;
    }

    try {
      const lyrics = await (provider as any).getLyrics(validation.id);
      if (!lyrics) {
        res.status(404).json({ error: `Lyrics not found for track '${validation.id}'` });
        return;
      }
      res.json({
        provider: 'jiosaavn',
        lyrics
      });
    } catch (err: any) {
      if (
        err.name === 'TimeoutError' ||
        err.name === 'AbortError' ||
        err.message?.includes('timeout') ||
        err.message?.includes('aborted')
      ) {
        res.status(504).json({ error: "Upstream JioSaavn request timed out" });
        return;
      }
      res.status(502).json({ error: `Upstream JioSaavn service error: ${err.message}` });
    }
  });

  // 6. Explicit rejection for other providers on /lyrics/:providerId/:trackId?
  app.get('/lyrics/:providerId/:trackId?', (req: Request, res: Response) => {
    const rawProviderId = req.params.providerId;
    const providerId = Array.isArray(rawProviderId) ? rawProviderId[0] : (rawProviderId || '');
    if (providerId.toLowerCase() === 'jiosaavn') {
      res.status(400).json({ error: "Track ID is required" });
      return;
    }
    res.status(400).json({
      error: `Provider '${providerId}' does not support lyrics lookup. Only 'jiosaavn' is supported.`
    });
  });

  return app;
}
