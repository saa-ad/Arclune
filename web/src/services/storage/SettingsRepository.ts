import { ISettingsRepository, StoredSettings } from './StorageTypes';
import { IndexedDbClient, indexedDbClient } from './IndexedDbClient';

const DEFAULT_SETTINGS: StoredSettings = {
  volume: 0.8,
  isMuted: false,
  repeatMode: 'off',
  shuffle: false,
  hasDismissedWelcome: false,
  sidebarCompact: false
};

export class SettingsRepository implements ISettingsRepository {
  private client: IndexedDbClient;

  constructor(client: IndexedDbClient = indexedDbClient) {
    this.client = client;
  }

  async getSettings(): Promise<StoredSettings> {
    try {
      const records = await this.client.getAll<{ key: string; value: any }>('settings');
      const settings = { ...DEFAULT_SETTINGS };

      records.forEach(item => {
        if (item.key in settings) {
          (settings as any)[item.key] = item.value;
        }
      });

      return settings;
    } catch (_err) {
      return { ...DEFAULT_SETTINGS };
    }
  }

  async saveSetting<K extends keyof StoredSettings>(key: K, value: StoredSettings[K]): Promise<void> {
    try {
      await this.client.put('settings', { key, value });
    } catch (err: any) {
      console.warn(`[SettingsRepository] Failed to save setting "${key}":`, err.message);
    }
  }
}

export const settingsRepository = new SettingsRepository();
