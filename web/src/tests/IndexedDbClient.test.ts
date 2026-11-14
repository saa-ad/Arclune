import { describe, it, expect } from 'vitest';
import { IndexedDbClient } from '../services/storage/IndexedDbClient';

describe('IndexedDbClient & In-Memory Fallback', () => {
  it('falls back to memory mode in non-browser/unsupported environments with warning', async () => {
    const client = new IndexedDbClient();
    // In node test environment without indexedDB, should fall back to memory
    await client.get('playlists', 'pl-1');
    const status = client.getStatus();
    expect(status.mode).toBe('memory');
    expect(status.isAvailable).toBe(false);
    expect(status.warning).toBeDefined();
  });

  it('supports transactional get, put, delete, and clear in memory mode', async () => {
    const client = new IndexedDbClient();
    await client.put('settings', { key: 'test_key', value: 'test_val' });

    const retrieved = await client.get<{ key: string; value: string }>('settings', 'test_key');
    expect(retrieved?.value).toBe('test_val');

    await client.delete('settings', 'test_key');
    const afterDelete = await client.get('settings', 'test_key');
    expect(afterDelete).toBeNull();
  });

  it('starts with clean empty playlists on fallback without demo playlists', async () => {
    const client = new IndexedDbClient();
    const playlists = await client.getAll('playlists');
    expect(playlists.length).toBe(0);
  });
});
