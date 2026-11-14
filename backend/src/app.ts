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

  return app;
}
