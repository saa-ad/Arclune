import React, { useState, useEffect } from 'react';
import { NavView, RightPanelTab, Track, Playlist, PlaybackState, SyncedLyricLine } from '../../types';
import { Sidebar } from '../navigation/Sidebar';
import { MobileBottomNav } from '../navigation/MobileBottomNav';
import { Header } from './Header';
import { RightPanel } from './RightPanel';
import { BottomPlayerBar } from '../player/BottomPlayerBar';
import { MiniPlayer } from '../player/MiniPlayer';
import { FullscreenPlayerModal } from '../player/FullscreenPlayerModal';

export interface AppShellProps {
  currentView: NavView;
  onNavigate: (view: NavView, playlistId?: string) => void;
  playlists: Playlist[];
  selectedPlaylistId?: string;
  playbackState: PlaybackState;
  queue: Track[];
  lyrics: SyncedLyricLine[];
  onPlayPauseToggle: () => void;
  onSkipNext: () => void;
  onSkipPrevious: () => void;
  onShuffleToggle: () => void;
  onRepeatCycle: () => void;
  onSeek: (positionMs: number) => void;
  onVolumeChange: (volume: number) => void;
  onMuteToggle: () => void;
  onLikeToggle: (track: Track) => void;
  isLiked?: (trackId: string) => boolean;
  onAddToPlaylist?: (track: Track) => void;
  onTrackSelect: (track: Track) => void;
  onRemoveFromQueue?: (index: number) => void;
  onReorderQueue?: (fromIndex: number, toIndex: number) => void;
  onClearQueue?: () => void;
  onCreatePlaylist?: () => void;
  isSidebarCompact?: boolean;
  onToggleSidebarCompact?: () => void;
  isRightPanelOpen?: boolean;
  rightPanelTab?: RightPanelTab;
  onToggleRightPanel?: (tab: RightPanelTab) => void;
  onCloseRightPanel?: () => void;
  isPlayerModalOpen?: boolean;
  onOpenPlayerModal?: () => void;
  onClosePlayerModal?: () => void;
  onPlayNext?: (track: Track) => void;
  onAddToQueue?: (track: Track) => void;
  children: React.ReactNode;
}

export const AppShell: React.FC<AppShellProps> = ({
  currentView,
  onNavigate,
  playlists,
  selectedPlaylistId,
  playbackState,
  queue,
  lyrics,
  onPlayPauseToggle,
  onSkipNext,
  onSkipPrevious,
  onShuffleToggle,
  onRepeatCycle,
  onSeek,
  onVolumeChange,
  onMuteToggle,
  onLikeToggle,
  isLiked,
  onAddToPlaylist,
  onTrackSelect,
  onRemoveFromQueue,
  onReorderQueue,
  onClearQueue,
  onCreatePlaylist,
  isSidebarCompact,
  onToggleSidebarCompact,
  isRightPanelOpen: controlledIsRightPanelOpen,
  rightPanelTab: controlledRightPanelTab,
  onToggleRightPanel: controlledOnToggleRightPanel,
  onCloseRightPanel: controlledOnCloseRightPanel,
  isPlayerModalOpen: controlledIsPlayerModalOpen,
  onOpenPlayerModal: controlledOnOpenPlayerModal,
  onClosePlayerModal: controlledOnClosePlayerModal,
  onPlayNext,
  onAddToQueue,
  children
}) => {
  const initialPanelLyrics = typeof window !== 'undefined' && window.location.hash.includes('panel=lyrics');
  const [internalIsRightPanelOpen, setInternalIsRightPanelOpen] = useState(initialPanelLyrics);
  const [internalRightPanelTab, setInternalRightPanelTab] = useState<RightPanelTab>(initialPanelLyrics ? 'lyrics' : 'queue');
  const [internalIsModalOpen, setInternalIsModalOpen] = useState(false);
  const [windowWidth, setWindowWidth] = useState(typeof window !== 'undefined' ? window.innerWidth : 1200);

  const isRightPanelOpen = controlledIsRightPanelOpen !== undefined ? controlledIsRightPanelOpen : internalIsRightPanelOpen;
  const rightPanelTab = controlledRightPanelTab !== undefined ? controlledRightPanelTab : internalRightPanelTab;
  const isPlayerModalOpen = controlledIsPlayerModalOpen !== undefined ? controlledIsPlayerModalOpen : internalIsModalOpen;

  const handleOpenPlayerModal = () => {
    if (controlledOnOpenPlayerModal) controlledOnOpenPlayerModal();
    else setInternalIsModalOpen(true);
  };

  const handleClosePlayerModal = () => {
    if (controlledOnClosePlayerModal) controlledOnClosePlayerModal();
    else setInternalIsModalOpen(false);
  };

  useEffect(() => {
    const handleResize = () => setWindowWidth(window.innerWidth);
    window.addEventListener('resize', handleResize);
    return () => window.removeEventListener('resize', handleResize);
  }, []);

  const isTablet = windowWidth >= 768 && windowWidth < 1024;
  const isMobile = windowWidth < 768;

  const handleToggleRightPanel = (tab: RightPanelTab) => {
    if (controlledOnToggleRightPanel) {
      controlledOnToggleRightPanel(tab);
      return;
    }
    if (isRightPanelOpen && rightPanelTab === tab) {
      setInternalIsRightPanelOpen(false);
    } else {
      setInternalRightPanelTab(tab);
      setInternalIsRightPanelOpen(true);
    }
  };

  const handleTabChange = (tab: RightPanelTab) => {
    if (controlledOnToggleRightPanel) {
      controlledOnToggleRightPanel(tab);
    } else {
      setInternalRightPanelTab(tab);
      setInternalIsRightPanelOpen(true);
    }
  };

  const handleCloseRightPanel = () => {
    if (controlledOnCloseRightPanel) {
      controlledOnCloseRightPanel();
    } else {
      setInternalIsRightPanelOpen(false);
    }
  };

  const getPageHeaderInfo = () => {
    switch (currentView) {
      case 'home':
        return { title: 'Home', subtitle: 'Curated music and your recent soundscapes' };
      case 'discover':
        return { title: 'Discover', subtitle: 'Explore genres, trending catalog, and sound worlds' };
      case 'search':
        return { title: 'Search', subtitle: 'Find songs, albums, and artists' };
      case 'library':
        return { title: 'Your Library', subtitle: 'Saved collections, playlists, and history' };
      case 'liked':
        return { title: 'Liked Songs', subtitle: 'Your favorite tracks' };
      case 'playlist': {
        const found = playlists.find(p => p.id === selectedPlaylistId);
        return {
          title: found ? found.title : 'Playlist',
          subtitle: found ? found.description : 'Curated playlist'
        };
      }
      case 'android':
        return { title: 'Arclune for Android', subtitle: 'Mobile platform capabilities and architecture' };
      case 'credits':
        return { title: 'Credits & Attributions', subtitle: 'Open-source libraries, providers, and acknowledgments' };
      case 'misc':
        return { title: 'Settings & Privacy', subtitle: 'Local storage status, data management, and privacy disclosures' };
      default:
        return { title: 'Arclune', subtitle: 'Music Lives Here' };
    }
  };

  const headerInfo = getPageHeaderInfo();
  const hasActiveTrack = Boolean(playbackState.currentTrack);
  const isCurrentTrackLiked = playbackState.currentTrack && isLiked ? isLiked(playbackState.currentTrack.id) : !!playbackState.currentTrack?.isLiked;

  return (
    <div className="flex h-screen w-screen overflow-hidden bg-arclune-bg text-arclune-text-primary">
      {/* ── A. Left Navigation Sidebar ─────────────────────────────────── */}
      <Sidebar
        currentView={currentView}
        onNavigate={onNavigate}
        playlists={playlists}
        selectedPlaylistId={selectedPlaylistId}
        isTabletCollapsed={isTablet}
        isCompact={isSidebarCompact}
        onToggleCompact={onToggleSidebarCompact}
        onCreatePlaylist={onCreatePlaylist}
      />

      {/* ── B. Central Content Stage + Header ─────────────────────────── */}
      <div className="flex-1 flex flex-col min-w-0 h-full relative overflow-hidden">
        {/* Sticky Top Header */}
        <Header
          title={headerInfo.title}
          subtitle={headerInfo.subtitle}
          currentView={currentView}
          onNavigate={onNavigate}
        />

        {/* Scrollable Stage Content Viewport */}
        <main
          className={`flex-1 overflow-y-auto px-4 md:px-8 py-6 ${
            hasActiveTrack ? 'pb-36 md:pb-28' : 'pb-20 md:pb-6'
          }`}
          id="main-stage"
        >
          {children}
        </main>
      </div>

      {/* ── C. Right Contextual Panel ─────────────────────────────────── */}
      <RightPanel
        isOpen={isRightPanelOpen}
        activeTab={rightPanelTab}
        onTabChange={handleTabChange}
        onClose={handleCloseRightPanel}
        currentTrack={playbackState.currentTrack}
        queue={queue}
        lyrics={lyrics}
        currentPositionMs={playbackState.currentPositionMs}
        onTrackSelect={onTrackSelect}
        onRemoveFromQueue={onRemoveFromQueue}
        onReorderQueue={onReorderQueue}
        onClearQueue={onClearQueue}
        onSeek={onSeek}
      />

      {/* ── D. Persistent Bottom Player Bar (Desktop/Tablet) ───────────── */}
      <BottomPlayerBar
        playbackState={playbackState}
        onPlayPauseToggle={onPlayPauseToggle}
        onSkipNext={onSkipNext}
        onSkipPrevious={onSkipPrevious}
        onShuffleToggle={onShuffleToggle}
        onRepeatCycle={onRepeatCycle}
        onSeek={onSeek}
        onVolumeChange={onVolumeChange}
        onMuteToggle={onMuteToggle}
        onLikeToggle={onLikeToggle}
        isLiked={isCurrentTrackLiked}
        isRightPanelOpen={isRightPanelOpen}
        rightPanelTab={rightPanelTab}
        onToggleRightPanel={handleToggleRightPanel}
        onOpenMobileModal={handleOpenPlayerModal}
        className="hidden md:flex"
      />

      {/* ── Mobile Layout (<768px): MiniPlayer & Bottom Nav ────────────── */}
      {isMobile && (
        <>
          <MiniPlayer
            playbackState={playbackState}
            onPlayPauseToggle={onPlayPauseToggle}
            onExpand={handleOpenPlayerModal}
            onLikeToggle={onLikeToggle}
            isLiked={isCurrentTrackLiked}
          />

          <MobileBottomNav
            currentView={currentView}
            onNavigate={onNavigate}
          />
        </>
      )}

      {/* ── Fullscreen Player Modal (Desktop, Tablet, Mobile) ─────────── */}
      <FullscreenPlayerModal
        isOpen={isPlayerModalOpen}
        onClose={handleClosePlayerModal}
        playbackState={playbackState}
        queue={queue}
        lyrics={lyrics}
        onPlayPauseToggle={onPlayPauseToggle}
        onSkipNext={onSkipNext}
        onSkipPrevious={onSkipPrevious}
        onShuffleToggle={onShuffleToggle}
        onRepeatCycle={onRepeatCycle}
        onSeek={onSeek}
        onVolumeChange={onVolumeChange}
        onMuteToggle={onMuteToggle}
        onLikeToggle={onLikeToggle}
        onAddToPlaylist={onAddToPlaylist}
        onTrackSelect={onTrackSelect}
        onRemoveFromQueue={onRemoveFromQueue}
        onReorderQueue={onReorderQueue}
        onClearQueue={onClearQueue}
        onPlayNext={onPlayNext}
        onAddToQueue={onAddToQueue}
        isLiked={isCurrentTrackLiked}
      />
    </div>
  );
};
