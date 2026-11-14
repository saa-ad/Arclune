import React, { useState, useEffect } from 'react';
import { NavView, Track, RepeatMode, RightPanelTab } from './types';
import { DEMO_TRACKS, DEMO_LYRICS } from './mock/demoData';
import { AppShell } from './components/layout/AppShell';
import { HomeView } from './views/HomeView';
import { DiscoverView } from './views/DiscoverView';
import { SearchView } from './views/SearchView';
import { LibraryView } from './views/LibraryView';
import { PlaylistDetailView } from './views/PlaylistDetailView';
import { AndroidDownloadView } from './views/AndroidDownloadView';
import { CreditsView } from './views/CreditsView';
import { MiscellaneousView } from './views/MiscellaneousView';
import { PlaybackProvider, usePlayback } from './services/player/PlaybackContext';
import { LyricsProvider } from './services/lyrics/LyricsContext';
import { StorageProvider, useLibrary } from './services/storage/StorageContext';
import { settingsRepository } from './services/storage/SettingsRepository';
import { CreatePlaylistModal } from './components/playlists/CreatePlaylistModal';
import { AddToPlaylistModal } from './components/playlists/AddToPlaylistModal';
import { KeyboardShortcutsManager } from './services/system/KeyboardShortcutsManager';
import {
  parseRouteFromHash,
  formatHashFromRoute,
  setupBrowserNavigationListener,
  RouteState
} from './services/navigation/AppRouter';

const AppContent: React.FC = () => {
  const initial = parseRouteFromHash(typeof window !== 'undefined' ? window.location.hash : '');
  const [currentView, setCurrentView] = useState<NavView>(initial.view);
  const [searchQuery, setSearchQuery] = useState<string>(initial.query);
  const [selectedPlaylistId, setSelectedPlaylistId] = useState<string>(initial.playlistId);
  const [isPlayerModalOpen, setIsPlayerModalOpen] = useState(false);

  // First-launch welcome banner state
  const [showWelcome, setShowWelcome] = useState<boolean>(false);
  const [isSidebarCompact, setIsSidebarCompact] = useState<boolean>(false);

  // Right Contextual Panel State (Queue & Lyrics)
  const [isRightPanelOpen, setIsRightPanelOpen] = useState(false);
  const [rightPanelTab, setRightPanelTab] = useState<RightPanelTab>('queue');

  // Modals for Playlist Creation & Adding Tracks
  const [isCreatePlaylistOpen, setIsCreatePlaylistOpen] = useState(false);
  const [trackForPlaylistModal, setTrackForPlaylistModal] = useState<Track | null>(null);

  // Authoritative Persistent Library Context (IndexedDB)
  const {
    favorites,
    playlists,
    history,
    storageStatus,
    isFavorite,
    toggleFavorite,
    recordHistory,
    createPlaylist,
    updatePlaylist,
    deletePlaylist,
    addTrackToPlaylist,
    removeTrackFromPlaylist
  } = useLibrary();

  // Authoritative Playback Engine Context
  const {
    controller,
    state: playbackState,
    queue,
    playTrack,
    togglePlay,
    skipNext,
    skipPrevious,
    toggleShuffle,
    cycleRepeatMode,
    seek,
    setVolume,
    toggleMute,
    removeFromQueue,
    reorderQueue,
    clearQueue,
    addToQueue,
    playNext
  } = usePlayback();

  // Record genuinely started track playback into history
  useEffect(() => {
    const unsub = controller.subscribePlaybackStarted((track) => {
      recordHistory(track);
    });
    return () => {
      unsub();
    };
  }, [controller, recordHistory]);

  // Restore persistent settings on mount
  useEffect(() => {
    let isCancelled = false;
    settingsRepository.getSettings().then(saved => {
      if (isCancelled) return;
      if (!saved.hasDismissedWelcome) {
        setShowWelcome(true);
      }
      if (saved.sidebarCompact !== undefined) {
        setIsSidebarCompact(saved.sidebarCompact);
      }
      if (saved.volume !== undefined && saved.volume !== playbackState.volume) {
        setVolume(saved.volume);
      }
      if (saved.isMuted && !playbackState.isMuted) {
        toggleMute();
      }
      if (saved.shuffle && !playbackState.shuffle) {
        toggleShuffle();
      }
      if (saved.repeatMode && saved.repeatMode !== playbackState.repeatMode) {
        const cycleMap: Record<RepeatMode, RepeatMode> = { off: 'all', all: 'one', one: 'off' };
        let mode = playbackState.repeatMode;
        let count = 0;
        while (mode !== saved.repeatMode && count < 3) {
          cycleRepeatMode();
          mode = cycleMap[mode];
          count++;
        }
      }
    });
    return () => { isCancelled = true; };
  }, []);

  const handleVolumeChange = (vol: number) => {
    setVolume(vol);
    settingsRepository.saveSetting('volume', vol);
  };

  const handleMuteToggle = () => {
    toggleMute();
    settingsRepository.saveSetting('isMuted', !playbackState.isMuted);
  };

  const handleShuffleToggle = () => {
    toggleShuffle();
    settingsRepository.saveSetting('shuffle', !playbackState.shuffle);
  };

  const handleRepeatCycle = () => {
    const cycleMap: Record<RepeatMode, RepeatMode> = { off: 'all', all: 'one', one: 'off' };
    const nextMode = cycleMap[playbackState.repeatMode];
    cycleRepeatMode();
    settingsRepository.saveSetting('repeatMode', nextMode);
  };

  const handleDismissWelcome = () => {
    setShowWelcome(false);
    settingsRepository.saveSetting('hasDismissedWelcome', true);
  };

  const handleToggleSidebarCompact = () => {
    setIsSidebarCompact(prev => {
      const next = !prev;
      settingsRepository.saveSetting('sidebarCompact', next);
      return next;
    });
  };

  const handleLikeToggle = async (track: Track) => {
    const isNowLiked = await toggleFavorite(track);
    controller.updateTrackLikeStatus(track.id, isNowLiked);
  };

  const handleToggleRightPanel = (tab: RightPanelTab) => {
    if (isRightPanelOpen && rightPanelTab === tab) {
      setIsRightPanelOpen(false);
    } else {
      setRightPanelTab(tab);
      setIsRightPanelOpen(true);
    }
  };

  // Synchronize browser history and Back/Forward buttons
  useEffect(() => {
    const unsub = setupBrowserNavigationListener((route: RouteState) => {
      setCurrentView(route.view);
      if (route.playlistId) {
        setSelectedPlaylistId(route.playlistId);
      }
      if (route.query) {
        setSearchQuery(route.query);
      }
      const stage = document.getElementById('main-stage');
      if (stage) stage.scrollTop = 0;
    });

    return () => {
      unsub();
    };
  }, []);

  // Navigation handler
  const handleNavigate = (view: NavView, playlistId?: string, query?: string) => {
    setCurrentView(view);
    if (playlistId) {
      setSelectedPlaylistId(playlistId);
    }
    if (query !== undefined) {
      setSearchQuery(query);
    }

    if (typeof window !== 'undefined') {
      const targetHash = formatHashFromRoute(view, playlistId, query);
      if (window.location.hash !== targetHash) {
        window.location.hash = targetHash;
      }
    }

    const stage = document.getElementById('main-stage');
    if (stage) stage.scrollTop = 0;
  };

  // Play a specific track (optionally with context queue)
  const handlePlayTrack = (track: Track, contextTracks?: Track[]) => {
    playTrack(track, contextTracks || [track]);
    setIsPlayerModalOpen(true);
  };

  // Keyboard Shortcuts (Space, Arrows, Mute, Search, Lyrics, Queue)
  useEffect(() => {
    const shortcuts = new KeyboardShortcutsManager({
      onPlayPauseToggle: () => togglePlay(),
      onSeekBackward: (sec) => {
        const cur = playbackState.currentPositionMs;
        seek(Math.max(0, cur - sec * 1000));
      },
      onSeekForward: (sec) => {
        const cur = playbackState.currentPositionMs;
        const dur = playbackState.durationMs || 1000;
        seek(Math.min(dur, cur + sec * 1000));
      },
      onSkipNext: () => skipNext(),
      onSkipPrevious: () => skipPrevious(),
      onMuteToggle: () => handleMuteToggle(),
      onFocusSearch: () => handleNavigate('search'),
      onToggleLyrics: () => handleToggleRightPanel('lyrics'),
      onToggleQueue: () => handleToggleRightPanel('queue'),
      onDismissModal: () => {
        setIsCreatePlaylistOpen(false);
        setTrackForPlaylistModal(null);
        if (isPlayerModalOpen) setIsPlayerModalOpen(false);
        if (isRightPanelOpen) setIsRightPanelOpen(false);
      }
    });

    return () => {
      shortcuts.destroy();
    };
  }, [togglePlay, skipNext, skipPrevious, seek, playbackState, handleMuteToggle, handleNavigate, isPlayerModalOpen, isRightPanelOpen, rightPanelTab]);

  // Play all tracks in playlist
  const handlePlayAll = (playlistTracks: Track[]) => {
    if (playlistTracks.length === 0) return;
    playTrack(playlistTracks[0], playlistTracks);
    setIsPlayerModalOpen(true);
  };

  // Shuffle play all tracks
  const handleShuffleAll = (playlistTracks: Track[]) => {
    if (playlistTracks.length === 0) return;
    if (!playbackState.shuffle) {
      handleShuffleToggle();
    }
    playTrack(playlistTracks[0], playlistTracks);
    setIsPlayerModalOpen(true);
  };

  // Fallback safe playlist target
  const selectedPlaylist = playlists.find(p => p.id === selectedPlaylistId) || playlists[0] || {
    id: 'empty',
    title: 'Playlist',
    description: 'Empty collection',
    trackCount: 0,
    durationMs: 0,
    tracks: []
  };

  // Candidate pool for recommendation engine (catalog + library + favorites)
  const candidatePool = React.useMemo(() => {
    const map = new Map<string, Track>();
    for (const t of DEMO_TRACKS) {
      if (t && t.id) map.set(t.id, t);
    }
    for (const pl of playlists) {
      for (const t of pl.tracks || []) {
        if (t && t.id) map.set(t.id, t);
      }
    }
    for (const t of favorites) {
      if (t && t.id) map.set(t.id, t);
    }
    for (const t of history) {
      if (t && t.id) map.set(t.id, t);
    }
    return Array.from(map.values());
  }, [playlists, favorites, history]);

  return (
    <AppShell
      currentView={currentView}
      onNavigate={handleNavigate}
      playlists={playlists}
      selectedPlaylistId={selectedPlaylistId}
      playbackState={playbackState}
      queue={queue}
      lyrics={DEMO_LYRICS}
      onPlayPauseToggle={togglePlay}
      onSkipNext={skipNext}
      onSkipPrevious={skipPrevious}
      onShuffleToggle={handleShuffleToggle}
      onRepeatCycle={handleRepeatCycle}
      onSeek={seek}
      onVolumeChange={handleVolumeChange}
      onMuteToggle={handleMuteToggle}
      onLikeToggle={handleLikeToggle}
      isLiked={isFavorite}
      onAddToPlaylist={(t) => setTrackForPlaylistModal(t)}
      onTrackSelect={handlePlayTrack}
      onRemoveFromQueue={removeFromQueue}
      onReorderQueue={reorderQueue}
      onClearQueue={clearQueue}
      onCreatePlaylist={() => setIsCreatePlaylistOpen(true)}
      isSidebarCompact={isSidebarCompact}
      onToggleSidebarCompact={handleToggleSidebarCompact}
      isRightPanelOpen={isRightPanelOpen}
      rightPanelTab={rightPanelTab}
      onToggleRightPanel={handleToggleRightPanel}
      onCloseRightPanel={() => setIsRightPanelOpen(false)}
      isPlayerModalOpen={isPlayerModalOpen}
      onOpenPlayerModal={() => setIsPlayerModalOpen(true)}
      onClosePlayerModal={() => setIsPlayerModalOpen(false)}
      onPlayNext={playNext}
      onAddToQueue={addToQueue}
    >
      {currentView === 'home' && (
        <HomeView
          playlists={playlists}
          recentTracks={history}
          currentTrack={playbackState.currentTrack}
          isPlaying={playbackState.isPlaying}
          showWelcome={showWelcome}
          onDismissWelcome={handleDismissWelcome}
          onStartSearch={() => handleNavigate('search')}
          onExploreDiscover={() => handleNavigate('discover')}
          onPlayTrack={handlePlayTrack}
          onSelectPlaylist={(id) => handleNavigate('playlist', id)}
          onLikeToggle={handleLikeToggle}
          isLiked={isFavorite}
          onAddToPlaylist={(t) => setTrackForPlaylistModal(t)}
          onPlayNext={playNext}
          onAddToQueue={addToQueue}
        />
      )}

      {currentView === 'discover' && (
        <DiscoverView
          fallbackTracks={DEMO_TRACKS}
          currentTrack={playbackState.currentTrack}
          isPlaying={playbackState.isPlaying}
          onPlayTrack={handlePlayTrack}
          onLikeToggle={handleLikeToggle}
          onSelectGenre={() => handleNavigate('search')}
          isLiked={isFavorite}
          onAddToPlaylist={(t) => setTrackForPlaylistModal(t)}
          onPlayNext={playNext}
          onAddToQueue={addToQueue}
        />
      )}

      {currentView === 'search' && (
        <SearchView
          initialQuery={searchQuery}
          currentTrack={playbackState.currentTrack}
          isPlaying={playbackState.isPlaying}
          onPlayTrack={handlePlayTrack}
          onLikeToggle={handleLikeToggle}
          isLiked={isFavorite}
          onAddToPlaylist={(t) => setTrackForPlaylistModal(t)}
          onPlayNext={playNext}
          onAddToQueue={addToQueue}
        />
      )}

      {currentView === 'library' && (
        <LibraryView
          playlists={playlists}
          likedTracks={favorites}
          currentTrack={playbackState.currentTrack}
          isPlaying={playbackState.isPlaying}
          onSelectPlaylist={(id) => handleNavigate('playlist', id)}
          onNavigateToLiked={() => handleNavigate('liked')}
          onNavigateToDiscover={() => handleNavigate('discover')}
          onPlayTrack={handlePlayTrack}
          onLikeToggle={handleLikeToggle}
          onCreatePlaylist={() => setIsCreatePlaylistOpen(true)}
          onAddToPlaylist={(t) => setTrackForPlaylistModal(t)}
          onPlayNext={playNext}
          onAddToQueue={addToQueue}
          storageWarning={storageStatus.warning}
        />
      )}

      {currentView === 'liked' && (
        <PlaylistDetailView
          playlist={{
            id: 'pl-liked',
            title: 'Liked Songs',
            description: 'Your saved favorite songs across all browser listening sessions.',
            trackCount: favorites.length,
            durationMs: favorites.reduce((acc, t) => acc + (t.durationMs || 0), 0),
            tracks: favorites,
            isPinned: true
          }}
          currentTrack={playbackState.currentTrack}
          isPlaying={playbackState.isPlaying}
          onBack={() => handleNavigate('library')}
          onPlayTrack={handlePlayTrack}
          onPlayAll={handlePlayAll}
          onShuffleAll={handleShuffleAll}
          onLikeToggle={handleLikeToggle}
          onAddToPlaylist={(t) => setTrackForPlaylistModal(t)}
          onAddTrackToCurrentPlaylist={(t) => toggleFavorite(t)}
          candidatePool={candidatePool}
          onPlayNext={playNext}
          onAddToQueue={addToQueue}
          onNavigateToDiscover={() => handleNavigate('discover')}
        />
      )}

      {currentView === 'playlist' && (
        <PlaylistDetailView
          playlist={selectedPlaylist}
          currentTrack={playbackState.currentTrack}
          isPlaying={playbackState.isPlaying}
          onBack={() => handleNavigate('library')}
          onPlayTrack={handlePlayTrack}
          onPlayAll={handlePlayAll}
          onShuffleAll={handleShuffleAll}
          onLikeToggle={handleLikeToggle}
          onUpdatePlaylist={updatePlaylist}
          onDeletePlaylist={deletePlaylist}
          onRemoveTrack={removeTrackFromPlaylist}
          onAddToPlaylist={(t) => setTrackForPlaylistModal(t)}
          onAddTrackToCurrentPlaylist={(t) => addTrackToPlaylist(selectedPlaylist.id, t)}
          candidatePool={candidatePool}
          onPlayNext={playNext}
          onAddToQueue={addToQueue}
          onNavigateToDiscover={() => handleNavigate('discover')}
        />
      )}

      {currentView === 'android' && (
        <AndroidDownloadView
          onBack={() => handleNavigate('home')}
          onExploreDiscover={() => handleNavigate('discover')}
        />
      )}

      {currentView === 'credits' && (
        <CreditsView
          onBack={() => handleNavigate('misc')}
        />
      )}

      {currentView === 'misc' && (
        <MiscellaneousView
          onNavigate={handleNavigate}
          onBack={() => handleNavigate('home')}
        />
      )}

      {/* ── Dialog Modals ────────────────────────────────────────────── */}
      <CreatePlaylistModal
        isOpen={isCreatePlaylistOpen}
        onClose={() => setIsCreatePlaylistOpen(false)}
        onCreate={async (title, desc) => {
          const created = await createPlaylist(title, desc);
          handleNavigate('playlist', created.id);
        }}
      />

      <AddToPlaylistModal
        isOpen={!!trackForPlaylistModal}
        track={trackForPlaylistModal}
        playlists={playlists.filter(p => !p.isPinned && p.id !== 'pl-liked')}
        onClose={() => setTrackForPlaylistModal(null)}
        onAddToPlaylist={async (pId, t) => {
          await addTrackToPlaylist(pId, t);
        }}
        onCreateAndAdd={async (title, t) => {
          const created = await createPlaylist(title);
          await addTrackToPlaylist(created.id, t);
          handleNavigate('playlist', created.id);
        }}
      />
    </AppShell>
  );
};

export const App: React.FC = () => {
  return (
    <StorageProvider>
      <PlaybackProvider initialTracks={[]}>
        <LyricsProvider>
          <AppContent />
        </LyricsProvider>
      </PlaybackProvider>
    </StorageProvider>
  );
};

export default App;
