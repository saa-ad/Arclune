import React, { createContext, useContext, useEffect, useState, useMemo, useCallback } from 'react';
import { Track, Playlist } from '../../types';
import { StorageStatus, HistoryTrack } from './StorageTypes';
import { favoritesRepository, FavoritesRepository } from './FavoritesRepository';
import { playlistsRepository, PlaylistsRepository } from './PlaylistsRepository';
import { historyRepository, HistoryRepository } from './HistoryRepository';
import { indexedDbClient, IndexedDbClient } from './IndexedDbClient';
import { IndexedDbStorageScrubber } from './IndexedDbStorageScrubber';

export interface StorageContextValue {
  favorites: Track[];
  playlists: Playlist[];
  history: HistoryTrack[];
  isLoading: boolean;
  storageStatus: StorageStatus;
  isFavorite: (trackId: string) => boolean;
  toggleFavorite: (track: Track) => Promise<boolean>;
  recordHistory: (track: Track) => Promise<void>;
  clearHistory: () => Promise<void>;
  clearAllLocalData: () => Promise<void>;
  createPlaylist: (title: string, description?: string) => Promise<Playlist>;
  updatePlaylist: (id: string, updates: { title?: string; description?: string; coverUrl?: string }) => Promise<Playlist>;
  deletePlaylist: (id: string) => Promise<boolean>;
  addTrackToPlaylist: (playlistId: string, track: Track) => Promise<Playlist>;
  removeTrackFromPlaylist: (playlistId: string, trackIndex: number) => Promise<Playlist>;
  reorderPlaylistTracks: (playlistId: string, fromIndex: number, toIndex: number) => Promise<Playlist>;
  refreshLibrary: () => Promise<void>;
}

const StorageContext = createContext<StorageContextValue | null>(null);

export interface StorageProviderProps {
  children: React.ReactNode;
  favRepo?: FavoritesRepository;
  plRepo?: PlaylistsRepository;
  histRepo?: HistoryRepository;
  dbClient?: IndexedDbClient;
}

export const StorageProvider: React.FC<StorageProviderProps> = ({
  children,
  favRepo = favoritesRepository,
  plRepo = playlistsRepository,
  histRepo = historyRepository,
  dbClient = indexedDbClient
}) => {
  const [favorites, setFavorites] = useState<Track[]>([]);
  const [playlists, setPlaylists] = useState<Playlist[]>([]);
  const [history, setHistory] = useState<HistoryTrack[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [storageStatus, setStorageStatus] = useState<StorageStatus>(() => dbClient.getStatus());

  const favoriteIdsSet = useMemo(() => new Set(favorites.map(t => t.id)), [favorites]);

  const loadData = useCallback(async () => {
    setIsLoading(true);
    try {
      const [favs, pls, hist] = await Promise.all([
        favRepo.getAll(),
        plRepo.getAll(),
        histRepo.getAll()
      ]);
      setFavorites(favs);
      setPlaylists(pls);
      setHistory(hist);
      setStorageStatus(dbClient.getStatus());
    } catch (err: any) {
      console.warn('[StorageProvider] Error loading library data:', err.message);
    } finally {
      setIsLoading(false);
    }
  }, [favRepo, plRepo, histRepo, dbClient]);

  useEffect(() => {
    loadData();
    // Non-blocking background scrubber associated with the provided dbClient
    const scrubber = new IndexedDbStorageScrubber(dbClient);
    scrubber.startScrubbing().catch(err => {
      console.warn('[StorageContext] Background scrub notice:', err?.message);
    });
    const unsubHistory = histRepo.subscribe(setHistory);
    return () => {
      unsubHistory();
    };
  }, [loadData, histRepo, dbClient]);

  const isFavorite = useCallback((trackId: string): boolean => {
    return favoriteIdsSet.has(trackId);
  }, [favoriteIdsSet]);

  const toggleFavorite = useCallback(async (track: Track): Promise<boolean> => {
    const isNowLiked = await favRepo.toggle(track);
    setFavorites(prev => {
      if (isNowLiked) {
        return [{ ...track, isLiked: true }, ...prev];
      } else {
        return prev.filter(t => t.id !== track.id);
      }
    });
    return isNowLiked;
  }, [favRepo]);

  const createPlaylist = useCallback(async (title: string, description?: string): Promise<Playlist> => {
    const created = await plRepo.create(title, description);
    setPlaylists(prev => [created, ...prev]);
    return created;
  }, [plRepo]);

  const updatePlaylist = useCallback(async (
    id: string,
    updates: { title?: string; description?: string; coverUrl?: string }
  ): Promise<Playlist> => {
    const updated = await plRepo.update(id, updates);
    setPlaylists(prev => prev.map(p => (p.id === id ? updated : p)));
    return updated;
  }, [plRepo]);

  const deletePlaylist = useCallback(async (id: string): Promise<boolean> => {
    const success = await plRepo.delete(id);
    if (success) {
      setPlaylists(prev => prev.filter(p => p.id !== id));
    }
    return success;
  }, [plRepo]);

  const addTrackToPlaylist = useCallback(async (playlistId: string, track: Track): Promise<Playlist> => {
    const updated = await plRepo.addTrack(playlistId, track);
    setPlaylists(prev => prev.map(p => (p.id === playlistId ? updated : p)));
    return updated;
  }, [plRepo]);

  const removeTrackFromPlaylist = useCallback(async (playlistId: string, trackIndex: number): Promise<Playlist> => {
    const updated = await plRepo.removeTrack(playlistId, trackIndex);
    setPlaylists(prev => prev.map(p => (p.id === playlistId ? updated : p)));
    return updated;
  }, [plRepo]);

  const reorderPlaylistTracks = useCallback(async (
    playlistId: string,
    fromIndex: number,
    toIndex: number
  ): Promise<Playlist> => {
    const updated = await plRepo.reorderTracks(playlistId, fromIndex, toIndex);
    setPlaylists(prev => prev.map(p => (p.id === playlistId ? updated : p)));
    return updated;
  }, [plRepo]);

  const recordHistory = useCallback(async (track: Track): Promise<void> => {
    await histRepo.record(track);
  }, [histRepo]);

  const clearHistory = useCallback(async (): Promise<void> => {
    await histRepo.clear();
    setHistory([]);
  }, [histRepo]);

  const clearAllLocalData = useCallback(async (): Promise<void> => {
    await dbClient.clear('favorites');
    await dbClient.clear('playlists');
    await dbClient.clear('history');
    await dbClient.clear('settings');
    await dbClient.clear('session');
    await loadData();
  }, [dbClient, loadData]);

  const value: StorageContextValue = useMemo(() => ({
    favorites,
    playlists,
    history,
    isLoading,
    storageStatus,
    isFavorite,
    toggleFavorite,
    recordHistory,
    clearHistory,
    clearAllLocalData,
    createPlaylist,
    updatePlaylist,
    deletePlaylist,
    addTrackToPlaylist,
    removeTrackFromPlaylist,
    reorderPlaylistTracks,
    refreshLibrary: loadData
  }), [
    favorites,
    playlists,
    history,
    isLoading,
    storageStatus,
    isFavorite,
    toggleFavorite,
    recordHistory,
    clearHistory,
    clearAllLocalData,
    createPlaylist,
    updatePlaylist,
    deletePlaylist,
    addTrackToPlaylist,
    removeTrackFromPlaylist,
    reorderPlaylistTracks,
    loadData
  ]);

  return (
    <StorageContext.Provider value={value}>
      {children}
    </StorageContext.Provider>
  );
};

export const useLibrary = (): StorageContextValue => {
  const ctx = useContext(StorageContext);
  if (!ctx) {
    throw new Error('useLibrary must be used within a StorageProvider');
  }
  return ctx;
};
