import React, { useState, useRef, useEffect } from 'react';
import {
  ChevronDown,
  Play,
  Pause,
  SkipBack,
  SkipForward,
  Shuffle,
  Repeat,
  Repeat1,
  Heart,
  Mic2,
  ListMusic,
  ListPlus,
  Volume2,
  VolumeX,
  Sparkles,
  Loader2,
  AlertCircle,
  RefreshCw,
  Music,
  ArrowDown,
  Trash2,
  MoreHorizontal,
  ChevronUp,
  GripVertical
} from 'lucide-react';
import { Track, PlaybackState, SyncedLyricLine } from '../../types';
import { Artwork } from '../common/Artwork';
import { Slider } from '../common/Slider';
import { AudioVisualizer } from './AudioVisualizer';
import { formatDuration } from '../tracks/TrackRow';
import { useLyrics } from '../../services/lyrics/LyricsContext';
import { TrackContextMenu } from '../tracks/TrackContextMenu';
import { TrackInfoModal } from '../tracks/TrackInfoModal';

export interface FullscreenPlayerModalProps {
  isOpen: boolean;
  onClose: () => void;
  playbackState: PlaybackState;
  queue?: Track[];
  lyrics?: SyncedLyricLine[];
  onPlayPauseToggle: () => void;
  onSkipNext: () => void;
  onSkipPrevious: () => void;
  onShuffleToggle: () => void;
  onRepeatCycle: () => void;
  onSeek: (positionMs: number) => void;
  onVolumeChange?: (volume: number) => void;
  onMuteToggle?: () => void;
  onLikeToggle?: (track: Track) => void;
  onAddToPlaylist?: (track: Track) => void;
  onTrackSelect?: (track: Track) => void;
  onRemoveFromQueue?: (index: number) => void;
  onReorderQueue?: (fromIndex: number, toIndex: number) => void;
  onClearQueue?: () => void;
  onPlayNext?: (track: Track) => void;
  onAddToQueue?: (track: Track) => void;
  isLiked?: boolean;
}

type ModalViewMode = 'artwork' | 'lyrics' | 'queue';

export const FullscreenPlayerModal: React.FC<FullscreenPlayerModalProps> = ({
  isOpen,
  onClose,
  playbackState,
  queue = [],
  onPlayPauseToggle,
  onSkipNext,
  onSkipPrevious,
  onShuffleToggle,
  onRepeatCycle,
  onSeek,
  onVolumeChange,
  onMuteToggle,
  onLikeToggle,
  onAddToPlaylist,
  onTrackSelect,
  onRemoveFromQueue,
  onReorderQueue,
  onClearQueue,
  onPlayNext,
  onAddToQueue,
  isLiked
}) => {
  const [viewMode, setViewMode] = useState<ModalViewMode>('artwork');
  const [isManualScroll, setIsManualScroll] = useState<boolean>(false);
  const [menuOpen, setMenuOpen] = useState(false);
  const [showInfoModal, setShowInfoModal] = useState(false);
  const [draggedIdx, setDraggedIdx] = useState<number | null>(null);
  const [dragOverIdx, setDragOverIdx] = useState<number | null>(null);

  const { lyricsData, activeLyricIndex, refetch } = useLyrics();
  const lyricsContainerRef = useRef<HTMLDivElement>(null);
  const isProgrammaticScrollRef = useRef<boolean>(false);

  const {
    currentTrack,
    isPlaying,
    isLoading,
    isBuffering,
    currentPositionMs,
    durationMs,
    volume,
    isMuted,
    shuffle,
    repeatMode,
    error
  } = playbackState;

  // Auto-scroll active lyric line when in lyrics view
  useEffect(() => {
    if (viewMode !== 'lyrics' || isManualScroll || activeLyricIndex < 0) return;
    const container = lyricsContainerRef.current;
    if (!container) return;

    const activeEl = container.querySelector(`[data-fs-lyric-index="${activeLyricIndex}"]`) as HTMLElement;
    if (activeEl) {
      isProgrammaticScrollRef.current = true;
      activeEl.scrollIntoView({
        behavior: 'smooth',
        block: 'center'
      });
      const timer = setTimeout(() => {
        isProgrammaticScrollRef.current = false;
      }, 500);
      return () => clearTimeout(timer);
    }
  }, [activeLyricIndex, viewMode, isManualScroll]);

  // Return to synced line smoothly
  const handleReturnToCurrentLyric = () => {
    setIsManualScroll(false);
    const container = lyricsContainerRef.current;
    if (!container) return;
    const activeEl = container.querySelector(`[data-fs-lyric-index="${activeLyricIndex}"]`) as HTMLElement;
    if (activeEl) {
      isProgrammaticScrollRef.current = true;
      activeEl.scrollIntoView({
        behavior: 'smooth',
        block: 'center'
      });
      setTimeout(() => {
        isProgrammaticScrollRef.current = false;
      }, 500);
    }
  };

  // Keyboard navigation inside modal (Escape to minimize)
  useEffect(() => {
    if (!isOpen) return;
    const handleKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        onClose();
      }
    };
    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, [isOpen, onClose]);

  if (!isOpen || !playbackState.currentTrack || !currentTrack) return null;

  const effectiveDuration = durationMs || currentTrack.durationMs || 1000;
  const progressRatio = Math.min(1, Math.max(0, currentPositionMs / effectiveDuration));
  const trackIsLiked = isLiked !== undefined ? isLiked : !!currentTrack.isLiked;

  const getProviderName = (provider?: string) => {
    if (!provider || provider === 'arclune-catalog') return 'Catalog';
    if (provider === 'jiosaavn') return 'JioSaavn';
    if (provider === 'audius') return 'Audius';
    if (provider === 'itunes') return 'iTunes';
    return provider;
  };

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-label="Full screen music player"
      className="fixed inset-0 z-50 bg-[#121113] flex flex-col p-3 sm:p-5 md:p-6 lg:p-8 animate-slide-up select-none overflow-hidden max-h-screen"
      style={{
        background: 'radial-gradient(circle at 50% 12%, rgba(74, 11, 23, 0.55) 0%, #121113 78%)'
      }}
    >
      {/* ── Top Header Navigation Bar ──────────────────────────────────── */}
      <div className="flex items-center justify-between mb-2 sm:mb-3 max-w-4xl w-full mx-auto shrink-0">
        {/* Explicit Minimize Button */}
        <button
          onClick={onClose}
          aria-label="Minimize player (keep listening)"
          title="Minimize player (keep listening) (Esc)"
          className="p-2 -ml-2 rounded-full text-arclune-text-secondary hover:text-white hover:bg-white/5 active:scale-90 transition-all focus-visible:ring-2 focus-visible:ring-arclune-crimson outline-none flex items-center gap-1.5"
        >
          <ChevronDown size={26} className="text-arclune-text-primary" />
          <span className="text-xs font-semibold text-arclune-text-muted hover:text-white hidden sm:inline">
            Minimize
          </span>
        </button>

        {/* Center: Context Info */}
        <div className="flex flex-col items-center text-center px-4 min-w-0">
          <span className="text-[10px] font-semibold tracking-widest uppercase text-arclune-crimson-peak truncate">
            {currentTrack.playbackType === 'preview'
              ? 'Preview Playback (30s)'
              : `Playing from ${getProviderName(currentTrack.provider)}`}
          </span>
          <span className="text-xs font-medium text-arclune-text-primary truncate max-w-xs md:max-w-md">
            {currentTrack.album || currentTrack.title}
          </span>
        </div>

        {/* Right: Tab Mode Switchers */}
        <div className="flex items-center gap-1 -mr-2">
          {/* Lyrics View Switcher */}
          <button
            onClick={() => setViewMode(viewMode === 'lyrics' ? 'artwork' : 'lyrics')}
            aria-label="Toggle Lyrics View"
            title="Synchronized Lyrics"
            className={`p-2 rounded-full transition-all ${
              viewMode === 'lyrics'
                ? 'text-arclune-crimson-peak bg-arclune-crimson/20 shadow-crimson-sm'
                : 'text-arclune-text-secondary hover:text-white hover:bg-white/5'
            }`}
          >
            <Mic2 size={19} />
          </button>

          {/* Queue View Switcher */}
          <button
            onClick={() => setViewMode(viewMode === 'queue' ? 'artwork' : 'queue')}
            aria-label="Toggle Queue View"
            title="Up Next Queue"
            className={`p-2 rounded-full transition-all ${
              viewMode === 'queue'
                ? 'text-arclune-crimson-peak bg-arclune-crimson/20 shadow-crimson-sm'
                : 'text-arclune-text-secondary hover:text-white hover:bg-white/5'
            }`}
          >
            <ListMusic size={19} />
          </button>
        </div>
      </div>

      {/* ── Main Stage Area: Artwork, Lyrics, or Queue ──────────────────── */}
      <div className="flex-1 min-h-0 flex flex-col items-center justify-center max-w-2xl w-full mx-auto overflow-hidden">
        {/* VIEW 1: Artwork & Spectrum Visualizer */}
        {viewMode === 'artwork' && (
          <div className="flex flex-col items-center justify-center w-full h-full max-h-full animate-fade-in motion-reduce:animate-none">
            <div className="max-h-[30vh] sm:max-h-[36vh] md:max-h-[40vh] aspect-square w-auto rounded-3xl overflow-hidden shadow-2xl border border-white/10 mb-3 relative group transition-transform hover:scale-[1.01] duration-300">
              <Artwork
                src={currentTrack.artworkUrl}
                title={currentTrack.title}
                artist={currentTrack.artist}
                size="100%"
                rounded="2xl"
                className="w-full h-full object-cover"
              />
              <div className="absolute inset-0 bg-gradient-to-t from-black/40 via-transparent to-transparent opacity-60" />
            </div>

            {/* Real-time spectrum visualizer */}
            <div className="w-full max-w-[260px] sm:max-w-[320px] flex justify-center py-1 shrink-0">
              <AudioVisualizer barCount={26} height={24} />
            </div>
          </div>
        )}

        {/* VIEW 2: Synchronized & Word-Level Lyrics */}
        {viewMode === 'lyrics' && (
          <div className="relative w-full h-full min-h-0 flex flex-col animate-fade-in motion-reduce:animate-none">
            <div className="flex items-center justify-center gap-1.5 text-xs text-arclune-crimson-peak font-semibold uppercase tracking-wider mb-2 shrink-0">
              <Sparkles size={14} />
              <span>
                {lyricsData.status === 'word_synced'
                  ? 'Word-Synced Lyrics'
                  : lyricsData.status === 'synced'
                  ? 'Synchronized Lyrics'
                  : lyricsData.status === 'plain'
                  ? 'Plain Lyrics'
                  : 'Lyrics'}
              </span>
            </div>

            <div
              ref={lyricsContainerRef}
              onWheel={() => !isManualScroll && setIsManualScroll(true)}
              onTouchMove={() => !isManualScroll && setIsManualScroll(true)}
              className="flex-1 min-h-0 overflow-y-auto px-4 py-2 space-y-4 text-center scroll-smooth pb-16"
            >
              {lyricsData.status === 'loading' ? (
                <div className="space-y-4 py-16 text-center animate-pulse">
                  <RefreshCw size={24} className="animate-spin text-arclune-crimson mx-auto" />
                  <span className="text-xs text-arclune-text-muted">
                    {lyricsData.retryAttempt
                      ? `Retrying lyric lookup (Attempt ${lyricsData.retryAttempt} of ${lyricsData.maxRetries || 3})...`
                      : 'Loading synchronized lyrics...'}
                  </span>
                </div>
              ) : (lyricsData.status === 'synced' || lyricsData.status === 'word_synced') && lyricsData.syncedLines && lyricsData.syncedLines.length > 0 ? (
                lyricsData.syncedLines.map((line, idx) => {
                  const isCurrent = idx === activeLyricIndex;
                  return (
                    <p
                      key={`${line.timeMs}-${idx}`}
                      data-fs-lyric-index={idx}
                      onClick={() => onSeek(line.timeMs)}
                      className={`text-base md:text-lg leading-relaxed transition-all cursor-pointer rounded-xl px-4 py-2 ${
                        isCurrent
                          ? 'text-arclune-text-primary font-bold text-lg md:text-xl text-glow-crimson scale-105 bg-arclune-crimson/15 border-l-2 md:border-l-4 border-arclune-crimson shadow-crimson-sm'
                          : 'text-arclune-text-muted/60 hover:text-white hover:bg-white/5'
                      }`}
                    >
                      {line.words && line.words.length > 0 ? (
                        <span>
                          {line.words.map((w, wIdx) => {
                            const isWordActive = isCurrent && currentPositionMs >= w.timeMs;
                            return (
                              <span
                                key={wIdx}
                                onClick={(e) => {
                                  e.stopPropagation();
                                  onSeek(w.timeMs);
                                }}
                                className={`transition-all duration-150 rounded px-0.5 ${
                                  isWordActive
                                    ? 'text-arclune-crimson-peak text-glow-crimson font-black'
                                    : isCurrent
                                    ? 'text-white/80 font-semibold'
                                    : ''
                                }`}
                              >
                                {w.text}
                              </span>
                            );
                          })}
                        </span>
                      ) : (
                        line.text || '♪'
                      )}
                    </p>
                  );
                })
              ) : lyricsData.status === 'plain' && lyricsData.plainLyrics ? (
                <p className="whitespace-pre-line text-sm md:text-base text-arclune-text-secondary leading-relaxed font-sans max-w-lg mx-auto py-4">
                  {lyricsData.plainLyrics}
                </p>
              ) : lyricsData.status === 'instrumental' ? (
                <div className="py-16 space-y-2">
                  <Music size={32} className="text-arclune-crimson mx-auto" />
                  <p className="text-sm font-semibold text-white">Instrumental Recording</p>
                  <p className="text-xs text-arclune-text-muted">No vocal lyrics in this track.</p>
                </div>
              ) : lyricsData.status === 'rate_limited' ? (
                <div className="py-16 space-y-2">
                  <AlertCircle size={32} className="text-amber-400 mx-auto" />
                  <p className="text-xs text-amber-300">Lyrics provider rate limit reached.</p>
                  <button
                    onClick={() => refetch()}
                    className="px-3 py-1.5 rounded-lg bg-white/10 hover:bg-white/20 text-xs text-white transition-colors"
                  >
                    Retry
                  </button>
                </div>
              ) : lyricsData.status === 'error' ? (
                <div className="py-16 space-y-2">
                  <AlertCircle size={32} className="text-rose-400 mx-auto" />
                  <p className="text-xs text-rose-300">Unable to load lyrics.</p>
                  <button
                    onClick={() => refetch()}
                    className="px-3 py-1.5 rounded-lg bg-white/10 hover:bg-white/20 text-xs text-white transition-colors"
                  >
                    Retry
                  </button>
                </div>
              ) : lyricsData.status === 'idle' ? (
                <div className="py-16 space-y-2">
                  <RefreshCw size={24} className="animate-spin text-arclune-crimson mx-auto" />
                  <p className="text-xs text-arclune-text-muted">Loading lyrics...</p>
                </div>
              ) : (
                <div className="py-16 text-xs text-arclune-text-muted">
                  No lyrics available for this song.
                </div>
              )}
            </div>

            {/* Sync to track resumption pill */}
            {isManualScroll && (lyricsData.status === 'synced' || lyricsData.status === 'word_synced') && (
              <div className="absolute bottom-4 left-0 right-0 flex justify-center pointer-events-none animate-slide-up">
                <button
                  onClick={handleReturnToCurrentLyric}
                  className="pointer-events-auto inline-flex items-center gap-1.5 px-3 py-1.5 rounded-full bg-arclune-crimson text-white text-xs font-semibold shadow-crimson hover:bg-arclune-crimson-hover transition-all active:scale-95"
                >
                  <ArrowDown size={13} />
                  <span>Sync to track</span>
                </button>
              </div>
            )}
          </div>
        )}

        {/* VIEW 3: Up Next Queue */}
        {viewMode === 'queue' && (
          <div className="w-full h-full min-h-0 flex flex-col p-2 animate-fade-in motion-reduce:animate-none">
            <div className="flex items-center justify-between pb-2 mb-2 border-b border-white/5 shrink-0">
              <span className="text-xs font-semibold text-arclune-text-muted uppercase tracking-wider">
                Up Next Queue ({queue.length})
              </span>
              {queue.length > 0 && onClearQueue && (
                <button
                  onClick={onClearQueue}
                  className="text-xs text-arclune-text-muted hover:text-arclune-crimson-peak transition-colors uppercase font-semibold"
                >
                  Clear Queue
                </button>
              )}
            </div>

            <div className="flex-1 min-h-0 overflow-y-auto space-y-1.5 pr-1">
              {queue.length === 0 ? (
                <div className="text-xs text-arclune-text-muted p-8 text-center border border-dashed border-white/5 rounded-2xl">
                  <p className="font-semibold text-white mb-1">Queue is empty</p>
                  <p>Browse search or catalog to queue upcoming songs.</p>
                </div>
              ) : (
                queue.map((track, i) => {
                  const isDragging = draggedIdx === i;
                  const isDragOver = dragOverIdx === i;

                  return (
                    <div
                      key={`${track.id}-${i}`}
                      draggable={!!onReorderQueue}
                      onDragStart={(e) => {
                        e.dataTransfer.effectAllowed = 'move';
                        e.dataTransfer.setData('text/plain', String(i));
                        setDraggedIdx(i);
                      }}
                      onDragOver={(e) => {
                        if (!onReorderQueue) return;
                        e.preventDefault();
                        e.dataTransfer.dropEffect = 'move';
                        if (dragOverIdx !== i) setDragOverIdx(i);
                      }}
                      onDragLeave={() => {
                        if (dragOverIdx === i) setDragOverIdx(null);
                      }}
                      onDrop={(e) => {
                        e.preventDefault();
                        const srcStr = e.dataTransfer.getData('text/plain');
                        const srcIdx = srcStr ? parseInt(srcStr, 10) : draggedIdx;
                        if (srcIdx !== null && !isNaN(srcIdx) && srcIdx !== i) {
                          onReorderQueue?.(srcIdx, i);
                        }
                        setDraggedIdx(null);
                        setDragOverIdx(null);
                      }}
                      onDragEnd={() => {
                        setDraggedIdx(null);
                        setDragOverIdx(null);
                      }}
                      onClick={() => {
                        onTrackSelect?.(track);
                        setViewMode('artwork');
                      }}
                      className={`flex items-center gap-2.5 p-2 rounded-xl cursor-pointer transition-all group ${
                        isDragging
                          ? 'opacity-30 bg-white/5 border border-dashed border-white/20'
                          : isDragOver
                          ? 'border border-arclune-crimson bg-arclune-crimson/15'
                          : 'hover:bg-white/5 border border-transparent hover:border-white/5'
                      }`}
                    >
                      {/* Drag Handle */}
                      {onReorderQueue && (
                        <div
                          className="cursor-grab active:cursor-grabbing text-arclune-text-muted hover:text-white shrink-0 p-0.5 opacity-40 group-hover:opacity-100 transition-opacity"
                          title="Drag to reorder"
                          onClick={(e) => e.stopPropagation()}
                        >
                          <GripVertical size={15} />
                        </div>
                      )}

                      <Artwork
                        src={track.artworkUrl}
                        title={track.title}
                        artist={track.artist}
                        size={40}
                        rounded="lg"
                      />
                      <div className="flex-1 min-w-0">
                        <div className="flex items-center gap-1.5 truncate">
                          <h5 className="text-sm font-semibold text-white group-hover:text-arclune-crimson-peak transition-colors truncate">
                            {track.title}
                          </h5>
                          {track.playbackType === 'preview' && (
                            <span className="text-[8px] font-semibold uppercase tracking-wider px-1 py-0.2 rounded bg-white/10 text-arclune-crimson-peak shrink-0">
                              Preview
                            </span>
                          )}
                        </div>
                        <p className="text-xs text-arclune-text-muted truncate mt-0.5">
                          {track.artist}
                        </p>
                      </div>

                      {/* Reorder Up/Down buttons + Remove button */}
                      <div className="flex items-center gap-0.5 shrink-0">
                        {onReorderQueue && (
                          <>
                            <button
                              type="button"
                              disabled={i === 0}
                              onClick={(e) => {
                                e.stopPropagation();
                                if (i > 0) onReorderQueue(i, i - 1);
                              }}
                              aria-label={`Move ${track.title} up`}
                              className="p-1 rounded text-arclune-text-muted hover:text-white disabled:opacity-20 disabled:hover:text-arclune-text-muted opacity-0 group-hover:opacity-100 focus:opacity-100 transition-opacity"
                              title="Move up"
                            >
                              <ChevronUp size={14} />
                            </button>
                            <button
                              type="button"
                              disabled={i === queue.length - 1}
                              onClick={(e) => {
                                e.stopPropagation();
                                if (i < queue.length - 1) onReorderQueue(i, i + 1);
                              }}
                              aria-label={`Move ${track.title} down`}
                              className="p-1 rounded text-arclune-text-muted hover:text-white disabled:opacity-20 disabled:hover:text-arclune-text-muted opacity-0 group-hover:opacity-100 focus:opacity-100 transition-opacity"
                              title="Move down"
                            >
                              <ChevronDown size={14} />
                            </button>
                          </>
                        )}

                        {onRemoveFromQueue && (
                          <button
                            type="button"
                            onClick={(e) => {
                              e.stopPropagation();
                              onRemoveFromQueue(i);
                            }}
                            aria-label={`Remove ${track.title} from queue`}
                            className="p-1.5 rounded text-arclune-text-muted hover:text-rose-400 opacity-60 group-hover:opacity-100 transition-opacity ml-0.5"
                            title="Remove from queue"
                          >
                            <Trash2 size={15} />
                          </button>
                        )}
                      </div>
                    </div>
                  );
                })
              )}
            </div>
          </div>
        )}
      </div>

      {/* ── Bottom Section: Metadata, Scrubber & Controls ──────────────── */}
      <div className="max-w-2xl w-full mx-auto mt-2 sm:mt-3 shrink-0">
        {/* Track Title, Artist & Action Buttons */}
        <div className="flex items-center justify-between mb-3">
          <div className="flex flex-col min-w-0 pr-4">
            <div className="flex items-center gap-2 truncate">
              <h2 className="text-lg sm:text-xl md:text-2xl font-bold text-arclune-text-primary truncate">
                {currentTrack.title}
              </h2>
              {currentTrack.playbackType === 'preview' && (
                <span className="text-[10px] font-semibold uppercase tracking-wider px-2 py-0.5 rounded bg-white/10 text-arclune-crimson-peak shrink-0">
                  Preview (30s)
                </span>
              )}
            </div>
            <p className="text-xs sm:text-sm text-arclune-text-secondary truncate mt-0.5">
              {currentTrack.artist}
            </p>
            {error && (
              <div className="flex items-center gap-1.5 text-xs text-rose-400 mt-1">
                <AlertCircle size={14} className="shrink-0" />
                <span className="truncate">{error}</span>
              </div>
            )}
          </div>

          <div className="flex items-center gap-1 shrink-0">
            {/* Add to Playlist button */}
            {onAddToPlaylist && (
              <button
                type="button"
                onClick={() => onAddToPlaylist(currentTrack)}
                aria-label="Add track to playlist"
                title="Add to playlist"
                className="p-2 sm:p-2.5 rounded-full text-arclune-text-muted hover:text-white hover:bg-white/5 active:scale-90 transition-all focus-visible:ring-2 focus-visible:ring-arclune-crimson outline-none"
              >
                <ListPlus size={20} />
              </button>
            )}

            {/* Favorite toggle button */}
            <button
              type="button"
              onClick={() => onLikeToggle?.(currentTrack)}
              aria-label={trackIsLiked ? 'Remove from favorites' : 'Add to favorites'}
              title={trackIsLiked ? 'Remove from favorites' : 'Add to favorites'}
              className="p-2 sm:p-2.5 rounded-full text-arclune-text-muted hover:text-white hover:bg-white/5 active:scale-90 transition-all focus-visible:ring-2 focus-visible:ring-arclune-crimson outline-none"
            >
              <Heart
                size={22}
                className={
                  trackIsLiked
                    ? 'fill-arclune-crimson text-arclune-crimson'
                    : 'text-arclune-text-muted hover:text-white'
                }
              />
            </button>

            {/* Contextual Options Three-Dot Menu */}
            <div className="relative">
              <button
                type="button"
                onClick={() => setMenuOpen(!menuOpen)}
                aria-label="Track options"
                title="Track options"
                className={`p-2 sm:p-2.5 rounded-full transition-all focus-visible:ring-2 focus-visible:ring-arclune-crimson outline-none ${
                  menuOpen ? 'bg-white/10 text-white' : 'text-arclune-text-muted hover:text-white hover:bg-white/5'
                }`}
              >
                <MoreHorizontal size={20} />
              </button>

              <TrackContextMenu
                track={currentTrack}
                isOpen={menuOpen}
                onClose={() => setMenuOpen(false)}
                onAddToPlaylist={onAddToPlaylist}
                onPlayNext={onPlayNext}
                onAddToQueue={onAddToQueue}
                onLikeToggle={onLikeToggle}
                onViewTrackInfo={() => setShowInfoModal(true)}
                isLiked={trackIsLiked}
                align="right"
              />
            </div>
          </div>
        </div>

        {/* Continuous Progress Scrubber */}
        <div className="space-y-1 mb-3">
          <Slider
            value={progressRatio}
            onChange={(newRatio) => onSeek(newRatio * effectiveDuration)}
            label="Playback seek progress"
          />
          <div className="flex items-center justify-between text-xs text-arclune-text-muted font-mono pt-0.5">
            <span>{formatDuration(currentPositionMs)}</span>
            <span>{formatDuration(effectiveDuration)}</span>
          </div>
        </div>

        {/* Playback Controls & Volume Row */}
        <div className="flex items-center justify-between px-2 mb-1">
          {/* Shuffle Toggle */}
          <button
            type="button"
            onClick={onShuffleToggle}
            aria-label="Toggle Shuffle"
            title={shuffle ? 'Shuffle: On' : 'Shuffle: Off'}
            className={`p-2 sm:p-2.5 rounded-full transition-colors ${
              shuffle ? 'text-arclune-crimson-peak' : 'text-arclune-text-muted hover:text-white'
            }`}
          >
            <Shuffle size={19} />
          </button>

          {/* Previous Track */}
          <button
            type="button"
            onClick={onSkipPrevious}
            aria-label="Previous track"
            title="Previous track"
            className="p-2 sm:p-3 text-arclune-text-primary hover:text-white active:scale-90 transition-transform"
          >
            <SkipBack size={26} />
          </button>

          {/* Large Main Play/Pause Button */}
          <button
            type="button"
            onClick={onPlayPauseToggle}
            disabled={isLoading}
            aria-label={isPlaying ? 'Pause' : 'Play'}
            title={isPlaying ? 'Pause' : 'Play'}
            className="w-14 h-14 sm:w-16 sm:h-16 md:w-18 md:h-18 rounded-full bg-arclune-crimson hover:bg-arclune-crimson-bright text-white flex items-center justify-center shadow-crimson hover:shadow-crimson-glow active:scale-95 transition-all"
          >
            {isLoading || isBuffering ? (
              <Loader2 size={28} className="animate-spin text-white" />
            ) : isPlaying ? (
              <Pause size={28} fill="currentColor" />
            ) : (
              <Play size={28} fill="currentColor" className="ml-1" />
            )}
          </button>

          {/* Next Track */}
          <button
            type="button"
            onClick={onSkipNext}
            aria-label="Next track"
            title="Next track"
            className="p-2 sm:p-3 text-arclune-text-primary hover:text-white active:scale-90 transition-transform"
          >
            <SkipForward size={26} />
          </button>

          {/* Repeat Mode Cycle */}
          <button
            type="button"
            onClick={onRepeatCycle}
            aria-label={`Cycle repeat mode: current ${repeatMode}`}
            title={`Repeat: ${repeatMode}`}
            className={`p-2 sm:p-2.5 rounded-full transition-colors relative ${
              repeatMode !== 'off' ? 'text-arclune-crimson-peak' : 'text-arclune-text-muted hover:text-white'
            }`}
          >
            {repeatMode === 'one' ? <Repeat1 size={19} /> : <Repeat size={19} />}
            {repeatMode !== 'off' && (
              <span className="absolute bottom-1 right-1 w-1.5 h-1.5 bg-arclune-crimson rounded-full" />
            )}
          </button>
        </div>

        {/* Volume Slider (Desktop / Tablet) */}
        {onVolumeChange && (
          <div className="hidden sm:flex items-center justify-center gap-3 pt-1 max-w-xs mx-auto">
            <button
              type="button"
              onClick={onMuteToggle}
              aria-label={isMuted ? 'Unmute' : 'Mute'}
              className="p-1 rounded text-arclune-text-muted hover:text-white transition-colors"
            >
              {isMuted || volume === 0 ? <VolumeX size={17} /> : <Volume2 size={17} />}
            </button>
            <Slider
              value={isMuted ? 0 : volume}
              min={0}
              max={1}
              label="Modal Volume Slider"
              onChange={onVolumeChange}
              className="flex-1"
            />
          </div>
        )}
      </div>

      {/* Track Info Modal */}
      <TrackInfoModal
        isOpen={showInfoModal}
        track={currentTrack}
        onClose={() => setShowInfoModal(false)}
      />
    </div>
  );
};
