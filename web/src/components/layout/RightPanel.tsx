import React, { useRef, useEffect, useState } from 'react';
import { X, ListMusic, Mic2, Sparkles, Volume2, Trash2, RefreshCw, AlertCircle, Music, ArrowDown, ChevronUp, ChevronDown, GripVertical } from 'lucide-react';
import { RightPanelTab, Track, SyncedLyricLine } from '../../types';
import { Artwork } from '../common/Artwork';
import { useLyrics } from '../../services/lyrics/LyricsContext';

export interface RightPanelProps {
  isOpen: boolean;
  activeTab: RightPanelTab;
  onTabChange: (tab: RightPanelTab) => void;
  onClose: () => void;
  currentTrack: Track | null;
  queue: Track[];
  lyrics?: SyncedLyricLine[];
  currentPositionMs: number;
  onTrackSelect?: (track: Track) => void;
  onRemoveFromQueue?: (index: number) => void;
  onReorderQueue?: (fromIndex: number, toIndex: number) => void;
  onClearQueue?: () => void;
  onSeek?: (positionMs: number) => void;
  className?: string;
}

export const RightPanel: React.FC<RightPanelProps> = ({
  isOpen,
  activeTab,
  onTabChange,
  onClose,
  currentTrack,
  queue,
  currentPositionMs = 0,
  onTrackSelect,
  onRemoveFromQueue,
  onReorderQueue,
  onClearQueue,
  onSeek,
  className = ''
}) => {
  const [draggedIdx, setDraggedIdx] = useState<number | null>(null);
  const [dragOverIdx, setDragOverIdx] = useState<number | null>(null);
  const {
    lyricsData,
    activeLyricIndex,
    isManualScrolling,
    setManualScrolling,
    returnToCurrentLine,
    refetch
  } = useLyrics();

  const lyricsContainerRef = useRef<HTMLDivElement>(null);
  const isProgrammaticScrollRef = useRef(false);

  // Auto-scroll active lyric line into view smoothly
  useEffect(() => {
    if (activeTab !== 'lyrics' || isManualScrolling || activeLyricIndex < 0) return;

    const container = lyricsContainerRef.current;
    if (!container) return;

    const activeEl = container.querySelector(`[data-lyric-index="${activeLyricIndex}"]`) as HTMLElement;
    if (activeEl) {
      isProgrammaticScrollRef.current = true;
      activeEl.scrollIntoView({
        behavior: 'smooth',
        block: 'center'
      });
      // Release programmatic lock after animation
      const timer = setTimeout(() => {
        isProgrammaticScrollRef.current = false;
      }, 500);
      return () => clearTimeout(timer);
    }
  }, [activeLyricIndex, activeTab, isManualScrolling]);

  const handleReturnToCurrent = () => {
    returnToCurrentLine();
    const container = lyricsContainerRef.current;
    if (!container) return;
    const activeEl = container.querySelector(`[data-lyric-index="${activeLyricIndex}"]`) as HTMLElement;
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

  // Close panel on Escape key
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

  if (!isOpen) return null;

  return (
    <aside
      className={`fixed lg:static top-0 right-0 bottom-[84px] w-[320px] bg-arclune-bg-secondary/90 backdrop-blur-2xl border-l border-arclune-border-strong flex flex-col z-30 select-none transition-all duration-200 animate-slide-in-right motion-reduce:animate-none ${className}`}
      aria-label="Side Panel: Queue and Lyrics"
    >
      {/* Header Tabs */}
      <div className="flex items-center justify-between px-4 py-3 border-b border-arclune-border-strong/80">
        <div className="flex items-center gap-1 bg-arclune-surface/60 p-1 rounded-xl border border-arclune-border-strong">
          <button
            onClick={() => onTabChange('queue')}
            className={`flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-medium transition-all duration-150 ${
              activeTab === 'queue'
                ? 'bg-arclune-crimson text-white shadow-crimson-sm font-semibold'
                : 'text-arclune-text-muted hover:text-white'
            }`}
          >
            <ListMusic size={14} />
            <span>Up Next</span>
          </button>
          <button
            onClick={() => onTabChange('lyrics')}
            className={`flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-medium transition-all duration-150 ${
              activeTab === 'lyrics'
                ? 'bg-arclune-crimson text-white shadow-crimson-sm font-semibold'
                : 'text-arclune-text-muted hover:text-white'
            }`}
          >
            <Mic2 size={14} />
            <span>Lyrics</span>
          </button>
        </div>

        {/* Close Button */}
        <button
          onClick={onClose}
          aria-label="Close panel"
          className="p-1.5 rounded-full text-arclune-text-muted hover:text-white hover:bg-white/5 transition-colors"
        >
          <X size={18} />
        </button>
      </div>

      {/* Content Area */}
      <div className="relative flex-1 overflow-hidden flex flex-col">
        {activeTab === 'queue' ? (
          /* Queue Tab */
          <div key="queue" className="flex-1 overflow-y-auto p-4 space-y-4 animate-fade-in motion-reduce:animate-none">
            {/* Now Playing Header */}
            <div>
              <span className="text-[11px] font-semibold uppercase tracking-wider text-arclune-text-muted mb-2 block">
                Now Playing
              </span>
              {currentTrack ? (
                <div className="flex items-center gap-3 p-2.5 rounded-xl bg-arclune-crimson/10 border border-arclune-crimson/30">
                  <Artwork
                    src={currentTrack.artworkUrl}
                    title={currentTrack.title}
                    artist={currentTrack.artist}
                    size={46}
                    rounded="lg"
                  />
                  <div className="flex-1 min-w-0">
                    <div className="flex items-center gap-1.5 truncate">
                      <h4 className="text-sm font-semibold text-arclune-crimson-peak truncate">
                        {currentTrack.title}
                      </h4>
                      {currentTrack.playbackType === 'preview' && (
                        <span className="text-[8px] font-semibold uppercase tracking-wider px-1 py-0.2 rounded bg-white/10 text-arclune-crimson-peak shrink-0">
                          Preview
                        </span>
                      )}
                    </div>
                    <p className="text-xs text-arclune-text-secondary truncate mt-0.5">
                      {currentTrack.artist}
                    </p>
                  </div>
                  <Volume2 size={16} className="text-arclune-crimson animate-pulse shrink-0" />
                </div>
              ) : (
                <div className="text-xs text-arclune-text-muted italic p-2">
                  No track queued
                </div>
              )}
            </div>

            {/* Next in Queue List */}
            <div>
              <div className="flex items-center justify-between mb-2">
                <span className="text-[11px] font-semibold uppercase tracking-wider text-arclune-text-muted">
                  Next in Queue
                </span>
                <div className="flex items-center gap-2">
                  <span className="text-[11px] text-arclune-text-muted">
                    {queue.length} {queue.length === 1 ? 'track' : 'tracks'}
                  </span>
                  {queue.length > 0 && onClearQueue && (
                    <button
                      onClick={onClearQueue}
                      className="text-[10px] text-arclune-text-muted hover:text-arclune-crimson-peak transition-colors uppercase font-semibold"
                    >
                      Clear
                    </button>
                  )}
                </div>
              </div>

              {queue.length === 0 ? (
                <div className="text-xs text-arclune-text-muted p-4 text-center border border-dashed border-white/5 rounded-xl space-y-1">
                  <p className="font-medium text-arclune-text-secondary">Your queue is empty</p>
                  <p className="text-[11px] text-arclune-text-muted">Use track context menus ("...") or shortcut Q to manage upcoming songs.</p>
                </div>
              ) : (
                <div className="space-y-1">
                  {queue.map((track, i) => {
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
                        onClick={() => onTrackSelect?.(track)}
                        className={`group flex items-center gap-2 p-2 rounded-xl cursor-pointer transition-all duration-150 ${
                          isDragging
                            ? 'opacity-30 bg-white/5 border border-dashed border-white/20'
                            : isDragOver
                            ? 'border border-arclune-crimson bg-arclune-crimson/15'
                            : 'hover:bg-white/5 border border-transparent hover:border-arclune-border-strong/50'
                        }`}
                      >
                        {/* Drag Handle */}
                        {onReorderQueue && (
                          <div
                            className="cursor-grab active:cursor-grabbing text-arclune-text-muted hover:text-white shrink-0 p-0.5 opacity-40 group-hover:opacity-100 transition-opacity"
                            title="Drag to reorder"
                            onClick={(e) => e.stopPropagation()}
                          >
                            <GripVertical size={14} />
                          </div>
                        )}

                        <Artwork
                          src={track.artworkUrl}
                          title={track.title}
                          artist={track.artist}
                          size={38}
                          rounded="md"
                        />
                        <div className="flex-1 min-w-0">
                          <div className="flex items-center gap-1.5 truncate">
                            <h5 className="text-xs font-medium text-arclune-text-primary group-hover:text-arclune-crimson-peak transition-colors truncate">
                              {track.title}
                            </h5>
                            {track.playbackType === 'preview' && (
                              <span className="text-[8px] font-semibold uppercase tracking-wider px-1 py-0.2 rounded bg-white/10 text-arclune-crimson-peak shrink-0">
                                Preview
                              </span>
                            )}
                          </div>
                          <p className="text-[11px] text-arclune-text-muted truncate mt-0.5">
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
                                <ChevronUp size={13} />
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
                                <ChevronDown size={13} />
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
                              className="p-1 rounded text-arclune-text-muted hover:text-red-400 opacity-0 group-hover:opacity-100 focus:opacity-100 transition-opacity ml-0.5"
                              title="Remove from queue"
                            >
                              <Trash2 size={13} />
                            </button>
                          )}
                        </div>
                      </div>
                    );
                  })}
                </div>
              )}
            </div>
          </div>
        ) : (
          /* Lyrics Tab */
          <div key="lyrics" className="flex-1 flex flex-col h-full overflow-hidden animate-fade-in motion-reduce:animate-none">
            {/* Top Subtitle */}
            <div className="flex items-center justify-between px-4 pt-3 pb-2 shrink-0">
              <div className="flex items-center gap-1.5 text-xs text-arclune-crimson-peak font-semibold tracking-wider uppercase">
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
              {lyricsData.provider && lyricsData.provider !== 'none' && (
                <span className="text-[10px] uppercase font-mono text-arclune-text-muted/70 tracking-wider">
                  {lyricsData.provider}
                </span>
              )}
            </div>

            {/* Lyrics Scrollable Area */}
            <div
              ref={lyricsContainerRef}
              onWheel={() => !isManualScrolling && setManualScrolling(true)}
              onTouchMove={() => !isManualScrolling && setManualScrolling(true)}
              className="flex-1 overflow-y-auto px-4 py-3 space-y-5 scroll-smooth"
            >
              {!currentTrack ? (
                <div className="text-center py-16 text-arclune-text-muted text-xs italic">
                  Play a song to view lyrics.
                </div>
              ) : lyricsData.status === 'loading' ? (
                /* Loading State */
                <div className="space-y-4 py-8 animate-pulse text-center">
                  <div className="flex items-center justify-center gap-2 text-xs text-arclune-crimson-peak">
                    <RefreshCw size={14} className="animate-spin" />
                    <span>
                      {lyricsData.retryAttempt
                        ? `Retrying lyric lookup (Attempt ${lyricsData.retryAttempt} of ${lyricsData.maxRetries || 3})...`
                        : 'Searching lyric databases...'}
                    </span>
                  </div>
                  <div className="space-y-3 pt-4 max-w-[220px] mx-auto">
                    <div className="h-3.5 bg-white/10 rounded-full w-full mx-auto" />
                    <div className="h-3.5 bg-white/10 rounded-full w-4/5 mx-auto" />
                    <div className="h-3.5 bg-white/10 rounded-full w-2/3 mx-auto" />
                    <div className="h-3.5 bg-white/10 rounded-full w-3/4 mx-auto" />
                  </div>
                </div>
              ) : (lyricsData.status === 'synced' || lyricsData.status === 'word_synced') && lyricsData.syncedLines && lyricsData.syncedLines.length > 0 ? (
                /* Synced & Word-Synced Lyrics Lines */
                <div className="space-y-4 pb-12 pt-2">
                  {lyricsData.syncedLines.map((line, idx) => {
                    const isCurrent = idx === activeLyricIndex;
                    return (
                      <p
                        key={`${line.timeMs}-${idx}`}
                        data-lyric-index={idx}
                        onClick={() => onSeek?.(line.timeMs)}
                        className={`text-sm leading-relaxed transition-all duration-200 select-text cursor-pointer rounded-lg px-2 py-1 ${
                          isCurrent
                            ? 'text-arclune-text-primary font-extrabold text-base text-glow-crimson scale-[1.03] origin-left bg-arclune-crimson/10 border-l-2 border-arclune-crimson'
                            : 'text-arclune-text-muted/60 hover:text-arclune-text-secondary hover:bg-white/5'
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
                                    onSeek?.(w.timeMs);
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
                  })}
                </div>
              ) : lyricsData.status === 'plain' && lyricsData.plainLyrics ? (
                /* Plain Unsynchronized Lyrics */
                <div className="space-y-3 pb-8 pt-2">
                  <p className="whitespace-pre-line text-sm text-arclune-text-secondary leading-relaxed select-text font-sans">
                    {lyricsData.plainLyrics}
                  </p>
                </div>
              ) : lyricsData.status === 'instrumental' ? (
                /* Instrumental Notification */
                <div className="flex flex-col items-center justify-center py-16 text-center space-y-3">
                  <div className="w-12 h-12 rounded-2xl bg-white/5 border border-white/10 flex items-center justify-center text-arclune-crimson-peak">
                    <Music size={24} />
                  </div>
                  <h4 className="text-sm font-semibold text-arclune-text-primary">Instrumental Piece</h4>
                  <p className="text-xs text-arclune-text-muted max-w-[200px]">
                    This track is an instrumental recording and contains no lyrical vocals.
                  </p>
                </div>
              ) : lyricsData.status === 'rate_limited' ? (
                /* Rate Limited State */
                <div className="flex flex-col items-center justify-center py-16 text-center space-y-3">
                  <AlertCircle size={28} className="text-amber-400" />
                  <h4 className="text-sm font-semibold text-amber-200">Lyrics Provider Rate Limited</h4>
                  <p className="text-xs text-amber-300/80 max-w-[220px]">
                    {lyricsData.errorMessage || 'Too many requests sent to lyric databases. Please wait a moment.'}
                  </p>
                  <button
                    onClick={() => refetch()}
                    className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs bg-white/10 hover:bg-white/20 text-white font-medium transition-colors"
                  >
                    <RefreshCw size={12} />
                    <span>Try Again</span>
                  </button>
                </div>
              ) : lyricsData.status === 'error' ? (
                /* Error State */
                <div className="flex flex-col items-center justify-center py-16 text-center space-y-3">
                  <AlertCircle size={28} className="text-rose-400" />
                  <h4 className="text-sm font-semibold text-rose-200">Unable to Load Lyrics</h4>
                  <p className="text-xs text-rose-300/80 max-w-[220px]">
                    {lyricsData.errorMessage || 'Network connection to lyrics provider failed.'}
                  </p>
                  <button
                    onClick={() => refetch()}
                    className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs bg-white/10 hover:bg-white/20 text-white font-medium transition-colors"
                  >
                    <RefreshCw size={12} />
                    <span>Try Again</span>
                  </button>
                </div>
              ) : lyricsData.status === 'idle' ? (
                /* Idle / Pending State */
                <div className="flex flex-col items-center justify-center py-16 text-center space-y-3">
                  <div className="w-12 h-12 rounded-2xl bg-white/5 border border-white/10 flex items-center justify-center text-arclune-crimson-peak">
                    <RefreshCw size={18} className="animate-spin text-arclune-crimson" />
                  </div>
                  <h4 className="text-sm font-medium text-arclune-text-primary">Loading Lyrics</h4>
                  <p className="text-xs text-arclune-text-muted max-w-[210px]">
                    Connecting to lyric database...
                  </p>
                </div>
              ) : (
                /* Not Found / Unavailable */
                <div className="flex flex-col items-center justify-center py-16 text-center space-y-3">
                  <div className="w-12 h-12 rounded-2xl bg-white/5 border border-white/10 flex items-center justify-center text-arclune-text-muted/60">
                    <Mic2 size={24} />
                  </div>
                  <h4 className="text-sm font-medium text-arclune-text-primary">No Lyrics Available</h4>
                  <p className="text-xs text-arclune-text-muted max-w-[210px]">
                    We couldn't locate synchronized or plain lyrics for "{currentTrack.title}".
                  </p>
                </div>
              )}
            </div>

            {/* Floating "Sync to Playback" pill when user has manually scrolled */}
            {isManualScrolling && lyricsData.status === 'synced' && (
              <div className="absolute bottom-4 left-0 right-0 flex justify-center pointer-events-none animate-slide-up">
                <button
                  onClick={handleReturnToCurrent}
                  className="pointer-events-auto inline-flex items-center gap-1.5 px-3 py-1.5 rounded-full bg-arclune-crimson text-white text-xs font-semibold shadow-crimson hover:bg-arclune-crimson-hover transition-all active:scale-95"
                >
                  <ArrowDown size={13} />
                  <span>Sync to track</span>
                </button>
              </div>
            )}
          </div>
        )}
      </div>
    </aside>
  );
};
