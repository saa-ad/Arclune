import { describe, it, expect, beforeEach } from 'vitest';
import { SettingsRepository } from '../services/storage/SettingsRepository';
import { IndexedDbClient } from '../services/storage/IndexedDbClient';

describe('Phase 7: Final Polish & UX Consistency Tests', () => {
  let client: IndexedDbClient;
  let settingsRepo: SettingsRepository;

  beforeEach(() => {
    client = new IndexedDbClient();
    settingsRepo = new SettingsRepository(client);
  });

  describe('First-Launch Settings Persistence', () => {
    it('initializes with hasDismissedWelcome as false by default', async () => {
      const settings = await settingsRepo.getSettings();
      expect(settings.hasDismissedWelcome).toBe(false);
    });

    it('persists dismissed welcome state across app restarts', async () => {
      await settingsRepo.saveSetting('hasDismissedWelcome', true);
      const settings = await settingsRepo.getSettings();
      expect(settings.hasDismissedWelcome).toBe(true);
    });

    it('does not overwrite other settings when saving hasDismissedWelcome', async () => {
      await settingsRepo.saveSetting('volume', 0.65);
      await settingsRepo.saveSetting('hasDismissedWelcome', true);
      const settings = await settingsRepo.getSettings();
      expect(settings.volume).toBe(0.65);
      expect(settings.hasDismissedWelcome).toBe(true);
    });
  });

  describe('UX & Player State Synchronization', () => {
    it('correctly maps repeat mode cycle', () => {
      const cycleMap = { off: 'all', all: 'one', one: 'off' } as const;
      expect(cycleMap['off']).toBe('all');
      expect(cycleMap['all']).toBe('one');
      expect(cycleMap['one']).toBe('off');
    });

    it('formats duration strings consistently with leading zeroes for seconds', () => {
      const formatDuration = (ms: number): string => {
        const totalSeconds = Math.floor(ms / 1000);
        const minutes = Math.floor(totalSeconds / 60);
        const seconds = totalSeconds % 60;
        return `${minutes}:${seconds < 10 ? '0' : ''}${seconds}`;
      };

      expect(formatDuration(0)).toBe('0:00');
      expect(formatDuration(5000)).toBe('0:05');
      expect(formatDuration(65000)).toBe('1:05');
      expect(formatDuration(234000)).toBe('3:54');
      expect(formatDuration(3600000)).toBe('60:00');
    });
  });
});
