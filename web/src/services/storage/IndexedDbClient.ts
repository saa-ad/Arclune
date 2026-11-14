import { StorageStatus, StorageMode } from './StorageTypes';

const DB_NAME = 'arclune_web_db';
const DB_VERSION = 2;

export class IndexedDbClient {
  private db: IDBDatabase | null = null;
  private initPromise: Promise<IDBDatabase> | null = null;
  private memoryStores: Map<string, Map<string, any>> = new Map();
  private mode: StorageMode = 'indexeddb';
  private warningMessage: string | undefined;

  constructor() {
    this.memoryStores.set('favorites', new Map());
    this.memoryStores.set('playlists', new Map());
    this.memoryStores.set('settings', new Map());
    this.memoryStores.set('session', new Map());
    this.memoryStores.set('history', new Map());
  }

  public getStatus(): StorageStatus {
    return {
      mode: this.mode,
      isAvailable: this.mode === 'indexeddb',
      warning: this.warningMessage
    };
  }

  public async getDb(): Promise<IDBDatabase> {
    if (this.db) return this.db;
    if (this.initPromise) return this.initPromise;

    this.initPromise = new Promise<IDBDatabase>((resolve, reject) => {
      if (typeof window === 'undefined' || typeof indexedDB === 'undefined') {
        this.fallbackToMemory('IndexedDB is not available in this environment. Falling back to in-memory storage.');
        return reject(new Error('IndexedDB not supported'));
      }

      try {
        const request = indexedDB.open(DB_NAME, DB_VERSION);

        request.onupgradeneeded = (event) => {
          const db = request.result;
          this.performMigrations(db, event.oldVersion, event.newVersion || DB_VERSION);
        };

        request.onsuccess = () => {
          this.db = request.result;
          this.mode = 'indexeddb';
          resolve(this.db);
        };

        request.onerror = () => {
          console.warn('[IndexedDbClient] Database open failed:', request.error);
          this.fallbackToMemory('Could not open persistent storage. Operating in transient session memory.');
          resolve(this.db as any); // Returns dummy/memory
        };

        request.onblocked = () => {
          console.warn('[IndexedDbClient] Database open blocked by another tab or lock.');
          this.fallbackToMemory('Database locked by another session. Operating in memory.');
          resolve(this.db as any);
        };
      } catch (err: any) {
        console.warn('[IndexedDbClient] Exception during IndexedDB init:', err.message);
        this.fallbackToMemory('Storage initialization error. Operating in memory.');
        resolve(this.db as any);
      }
    });

    return this.initPromise;
  }

  private fallbackToMemory(warning: string): void {
    this.mode = 'memory';
    this.warningMessage = warning;
  }

  private performMigrations(db: IDBDatabase, oldVersion: number, _newVersion: number): void {
    // Version 1 Migration
    if (oldVersion < 1) {
      // Favorites Store
      if (!db.objectStoreNames.contains('favorites')) {
        const favStore = db.createObjectStore('favorites', { keyPath: 'id' });
        favStore.createIndex('addedAt', 'addedAt', { unique: false });
      }

      // Playlists Store
      if (!db.objectStoreNames.contains('playlists')) {
        const plStore = db.createObjectStore('playlists', { keyPath: 'id' });
        plStore.createIndex('updatedAt', 'updatedAt', { unique: false });
        plStore.createIndex('title', 'title', { unique: false });
      }

      // Settings Store
      if (!db.objectStoreNames.contains('settings')) {
        db.createObjectStore('settings', { keyPath: 'key' });
      }

      // Playback Session Store
      if (!db.objectStoreNames.contains('session')) {
        db.createObjectStore('session', { keyPath: 'key' });
      }
    }

    // Version 2 Migration — Listening History
    if (oldVersion < 2 || !db.objectStoreNames.contains('history')) {
      if (!db.objectStoreNames.contains('history')) {
        const histStore = db.createObjectStore('history', { keyPath: 'id' });
        histStore.createIndex('playedAt', 'playedAt', { unique: false });
      }
    }
  }

  // ── Transaction Operations ──────────────────────────────────────────

  public async get<T>(storeName: string, key: string): Promise<T | null> {
    if (this.mode === 'memory') {
      const store = this.memoryStores.get(storeName);
      return store?.get(key) || null;
    }

    try {
      const db = await this.getDb();
      return new Promise<T | null>((resolve, reject) => {
        const tx = db.transaction(storeName, 'readonly');
        const store = tx.objectStore(storeName);
        const req = store.get(key);

        req.onsuccess = () => resolve(req.result || null);
        req.onerror = () => reject(req.error);
      });
    } catch (_err) {
      const store = this.memoryStores.get(storeName);
      return store?.get(key) || null;
    }
  }

  public async getAll<T>(storeName: string, indexName?: string): Promise<T[]> {
    if (this.mode === 'memory') {
      const store = this.memoryStores.get(storeName);
      return store ? Array.from(store.values()) : [];
    }

    try {
      const db = await this.getDb();
      return new Promise<T[]>((resolve, reject) => {
        const tx = db.transaction(storeName, 'readonly');
        const store = tx.objectStore(storeName);
        const target = indexName ? store.index(indexName) : store;
        const req = target.getAll();

        req.onsuccess = () => resolve(req.result || []);
        req.onerror = () => reject(req.error);
      });
    } catch (_err) {
      const store = this.memoryStores.get(storeName);
      return store ? Array.from(store.values()) : [];
    }
  }

  public async put<T>(storeName: string, value: T): Promise<void> {
    const valKey = (value as any).id || (value as any).key;
    if (this.mode === 'memory') {
      const store = this.memoryStores.get(storeName);
      if (store && valKey) {
        store.set(valKey, value);
      }
      return;
    }

    try {
      const db = await this.getDb();
      return new Promise<void>((resolve, reject) => {
        const tx = db.transaction(storeName, 'readwrite');
        const store = tx.objectStore(storeName);
        const req = store.put(value);

        req.onsuccess = () => resolve();
        req.onerror = () => reject(req.error);
      });
    } catch (_err) {
      const store = this.memoryStores.get(storeName);
      if (store && valKey) {
        store.set(valKey, value);
      }
    }
  }

  public async delete(storeName: string, key: string): Promise<void> {
    if (this.mode === 'memory') {
      const store = this.memoryStores.get(storeName);
      store?.delete(key);
      return;
    }

    try {
      const db = await this.getDb();
      return new Promise<void>((resolve, reject) => {
        const tx = db.transaction(storeName, 'readwrite');
        const store = tx.objectStore(storeName);
        const req = store.delete(key);

        req.onsuccess = () => resolve();
        req.onerror = () => reject(req.error);
      });
    } catch (_err) {
      const store = this.memoryStores.get(storeName);
      store?.delete(key);
    }
  }

  public async clear(storeName: string): Promise<void> {
    if (this.mode === 'memory') {
      const store = this.memoryStores.get(storeName);
      store?.clear();
      return;
    }

    try {
      const db = await this.getDb();
      return new Promise<void>((resolve, reject) => {
        const tx = db.transaction(storeName, 'readwrite');
        const store = tx.objectStore(storeName);
        const req = store.clear();

        req.onsuccess = () => resolve();
        req.onerror = () => reject(req.error);
      });
    } catch (_err) {
      const store = this.memoryStores.get(storeName);
      store?.clear();
    }
  }
}

export const indexedDbClient = new IndexedDbClient();
