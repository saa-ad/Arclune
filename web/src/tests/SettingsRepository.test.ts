import { describe, it, expect, beforeEach } from 'vitest';
import { SettingsRepository } from '../services/storage/SettingsRepository';
import { IndexedDbClient } from '../services/storage/IndexedDbClient';

describe('SettingsRepository', () => {
  let client: IndexedDbClient;
  let repo: SettingsRepository;

  beforeEach(() => {
    client = new IndexedDbClient();
    repo = new SettingsRepository(client);
  });

  it('returns default playback settings when none are saved', async () => {
    const settings = await repo.getSettings();
    expect(settings).toEqual({
      volume: 0.8,
      isMuted: false,
      repeatMode: 'off',
      shuffle: false,
      hasDismissedWelcome: false,
      sidebarCompact: false
    });
  });

  it('persists hasDismissedWelcome setting', async () => {
    await repo.saveSetting('hasDismissedWelcome', true);
    const settings = await repo.getSettings();
    expect(settings.hasDismissedWelcome).toBe(true);
  });

  it('persists volume setting', async () => {
    await repo.saveSetting('volume', 0.45);
    const settings = await repo.getSettings();
    expect(settings.volume).toBe(0.45);
  });

  it('persists isMuted setting', async () => {
    await repo.saveSetting('isMuted', true);
    const settings = await repo.getSettings();
    expect(settings.isMuted).toBe(true);
  });

  it('persists repeatMode setting', async () => {
    await repo.saveSetting('repeatMode', 'all');
    const settings = await repo.getSettings();
    expect(settings.repeatMode).toBe('all');
  });

  it('persists shuffle setting', async () => {
    await repo.saveSetting('shuffle', true);
    const settings = await repo.getSettings();
    expect(settings.shuffle).toBe(true);
  });
});
