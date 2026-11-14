import React from 'react';
import {
  Play,
  Pause,
  SkipBack,
  SkipForward,
  Shuffle,
  Repeat,
  Repeat1,
  Volume2,
  VolumeX,
  Heart,
  ListMusic,
  Mic2,
  Maximize2,
  Loader2,
  AlertCircle
} from 'lucide-react';
import { Track, PlaybackState, RightPanelTab } from '../../types';
import { Artwork } from '../common/Artwork';
import { Slider } from '../common/Slider';
import { IconButton } from '../common/IconButton';
import { AudioVisualizer } from './AudioVisualizer';
import { formatDuration } from '../tracks/TrackRow';

export interface BottomPlayerBarProps {
  playbackState: PlaybackState;
  onPlayPauseToggle: () => void;
  onSkipNext: () => void;
  onSkipPrevious: () => void;
  onShuffleToggle: () => void;
  onRepeatCycle: () => void;
  onSeek: (positionMs: number) => void;
  onVolumeChange: (volume: number) => void;
  onMuteToggle: () => void;
  onLikeToggle?: (track: Track) => void;
  isLiked?: boolean;
  isRightPanelOpen: boolean;
  rightPanelTab: RightPanelTab;
  onToggleRightPanel: (tab: RightPanelTab) => void;
  onOpenMobileModal?: () => void;
  className?: string;
}

export const BottomPlayerBar: React.FC<BottomPlayerBarProps> = ({
  playbackState,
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
  isRightPanelOpen,
  rightPanelTab,
  onToggleRightPanel,
  onOpenMobileModal,
  className = ''
}) => {
  const {
    currentTrack,
    isPlaying,
    isBuffering,
    isLoading,
    currentPositionMs,
    durationMs,
    volume,
    isMuted,
    shuffle,
    repeatMode,
    error
  } = playbackState;

  // Lifecycle rule: If no track is selected / active, the bar must be completely hidden (render null)
  if (!currentTrack) {
    return null;
  }

  const effectiveDuration = durationMs || currentTrack?.durationMs || 1000;
  const progressRatio = Math.min(1, Math.max(0, currentPositionMs / effectiveDuration));
  const trackIsLiked = isLiked !== undefined ? isLiked : !!currentTrack?.isLiked;

  return (
    <footer
      className={`fixed bottom-0 left-0 right-0 h-[84px] bg-arclune-bg-secondary/95 backdrop-blur-2xl border-t border-arclune-border-strong px-4 md:px-6 flex items-center justify-between z-40 select-none ${className}`}
      aria-label="Audio Playback Bar"
    >
      {/* ── LEFT: Track Info & Artwork ─────────────────────────────────── */}
      <div className="flex items-center gap-3.5 w-1/4 min-w-[200px] max-w-[300px]">
        {currentTrack ? (
          <>
            <div
              onClick={onOpenMobileModal}
              className="cursor-pointer transition-transform hover:scale-105 active:scale-95 shrink-0"
            >
              <Artwork
                src={currentTrack.artworkUrl}
                title={currentTrack.title}
                artist={currentTrack.artist}
                size={54}
                rounded="lg"
              />
            </div>

            <div
              onClick={onOpenMobileModal}
              className="flex flex-col min-w-0 pr-1 overflow-hidden cursor-pointer group"
            >
              <div className="flex items-center gap-1.5 truncate">
                <span className="text-sm font-semibold text-arclune-text-primary truncate group-hover:text-arclune-crimson-peak transition-colors">
                  {currentTrack.title}
                </span>
                {currentTrack.playbackType === 'preview' && (
                  <span className="text-[9px] font-semibold uppercase tracking-wider px-1.5 py-0.5 rounded bg-white/10 text-arclune-crimson-peak shrink-0">
                    Preview
                  </span>
                )}
              </div>

              <div className="flex items-center gap-1.5 text-xs text-arclune-text-muted truncate mt-0.5">
                <span className="truncate hover:text-arclune-text-secondary transition-colors cursor-pointer">
                  {currentTrack.artist}
                </span>
                {currentTrack.provider && currentTrack.provider !== 'arclune-catalog' && (
                  <>
                    <span className="opacity-40">•</span>
                    <span className="text-[10px] font-semibold uppercase tracking-wider text-arclune-crimson-peak/90">
                      {currentTrack.provider === 'jiosaavn'
                        ? 'JioSaavn'
                        : currentTrack.provider === 'audius'
                        ? 'Audius'
                        : currentTrack.provider === 'itunes'
                        ? 'iTunes'
                        : currentTrack.provider}
                    </span>
                  </>
                )}
              </div>

              {error && (
                <div className="flex items-center gap-1.5 text-[10px] text-rose-400 truncate mt-0.5" title={error}>
                  <AlertCircle size={10} className="shrink-0" />
                  <span className="truncate">{error}</span>
                  <button
                    onClick={(e) => {
                      e.stopPropagation();
                      onPlayPauseToggle();
                    }}
                    className="underline text-rose-300 hover:text-white shrink-0 font-semibold"
                  >
                    Retry
                  </button>
                </div>
              )}
            </div>

            <button
              type="button"
              onClick={() => onLikeToggle?.(currentTrack)}
              aria-label={trackIsLiked ? 'Unlike song' : 'Like song'}
              className="p-1.5 rounded-full text-arclune-text-muted hover:text-white transition-all active:scale-90 shrink-0"
            >
              <Heart
                size={18}
                className={
                  trackIsLiked
                    ? 'fill-arclune-crimson text-arclune-crimson'
                    : 'text-arclune-text-muted hover:text-white'
                }
              />
            </button>
          </>
        ) : (
          <div className="flex items-center gap-3 opacity-60">
            <div className="w-[54px] h-[54px] rounded-lg bg-white/5 border border-white/5" />
            <div className="space-y-1">
              <div className="w-24 h-3.5 bg-white/10 rounded" />
              <div className="w-16 h-2.5 bg-white/5 rounded" />
            </div>
          </div>
        )}
      </div>

      {/* ── CENTER: Primary Controls & Progress Bar ─────────────────────── */}
      <div className="flex flex-col items-center flex-1 max-w-2xl px-4">
        {/* Playback Buttons */}
        <div className="flex items-center gap-3 md:gap-5 mb-1.5">
          {/* Shuffle Toggle */}
          <IconButton
            icon={<Shuffle size={16} />}
            size="sm"
            label="Toggle Shuffle"
            active={shuffle}
            onClick={onShuffleToggle}
            className={shuffle ? 'text-arclune-crimson-peak' : 'text-arclune-text-muted'}
          />

          {/* Previous Track */}
          <IconButton
            icon={<SkipBack size={18} />}
            size="sm"
            label="Previous track"
            onClick={onSkipPrevious}
            className="text-arclune-text-secondary hover:text-white"
          />

          {/* Play / Pause Main Button */}
          <button
            type="button"
            disabled={!currentTrack}
            onClick={onPlayPauseToggle}
            aria-label={isPlaying ? 'Pause' : 'Play'}
            title={!currentTrack ? 'No track selected' : isPlaying ? 'Pause' : 'Play'}
            className="w-10 h-10 rounded-full bg-arclune-crimson hover:bg-arclune-crimson-bright disabled:opacity-40 disabled:hover:scale-100 disabled:cursor-not-allowed text-white shadow-crimson-sm hover:shadow-crimson-glow flex items-center justify-center transition-all duration-150 active:scale-90 hover:scale-105"
          >
            {isLoading || isBuffering ? (
              <Loader2 size={18} className="animate-spin text-white" />
            ) : isPlaying ? (
              <Pause size={18} className="fill-white" />
            ) : (
              <Play size={18} className="fill-white ml-0.5" />
            )}
          </button>

          {/* Next Track */}
          <IconButton
            icon={<SkipForward size={18} />}
            size="sm"
            label="Next track"
            onClick={onSkipNext}
            className="text-arclune-text-secondary hover:text-white"
          />

          {/* Repeat Mode Cycle */}
          <IconButton
            icon={repeatMode === 'one' ? <Repeat1 size={16} /> : <Repeat size={16} />}
            size="sm"
            label={`Repeat mode: ${repeatMode}`}
            active={repeatMode !== 'off'}
            onClick={onRepeatCycle}
            className={repeatMode !== 'off' ? 'text-arclune-crimson-peak' : 'text-arclune-text-muted'}
          />
        </div>

        {/* Scrubber Progress Bar */}
        <div className="flex items-center gap-2.5 w-full">
          <span className="text-[11px] text-arclune-text-muted font-mono w-9 text-right shrink-0">
            {formatDuration(currentPositionMs)}
          </span>

          <Slider
            value={progressRatio}
            min={0}
            max={1}
            label="Track Seek Bar"
            onChange={(ratio) => onSeek(ratio * effectiveDuration)}
            className="flex-1"
          />

          <span className="text-[11px] text-arclune-text-muted font-mono w-9 shrink-0">
            {formatDuration(effectiveDuration)}
          </span>
        </div>
      </div>

      {/* ── RIGHT: Visualizer, Volume & Panel Toggles ──────────────────── */}
      <div className="flex items-center justify-end gap-2.5 w-1/4 min-w-[200px]">
        {/* Real-time Spectrum Visualizer */}
        <div className="hidden xl:block">
          <AudioVisualizer barCount={16} height={22} />
        </div>

        {/* Synced Lyrics Toggle */}
        <IconButton
          icon={<Mic2 size={17} />}
          size="sm"
          label="Toggle Lyrics panel"
          active={isRightPanelOpen && rightPanelTab === 'lyrics'}
          onClick={() => onToggleRightPanel('lyrics')}
          className="text-arclune-text-muted hover:text-white hidden sm:inline-flex"
        />

        {/* Up Next Queue Toggle */}
        <IconButton
          icon={<ListMusic size={18} />}
          size="sm"
          label="Toggle Queue panel"
          active={isRightPanelOpen && rightPanelTab === 'queue'}
          onClick={() => onToggleRightPanel('queue')}
          className="text-arclune-text-muted hover:text-white hidden sm:inline-flex"
        />

        {/* Volume Scrubber */}
        <div className="hidden lg:flex items-center gap-1.5 w-28">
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
            label="Volume Control"
            onChange={onVolumeChange}
            className="flex-1"
          />
        </div>

        {/* Fullscreen player expand trigger */}
        {onOpenMobileModal && (
          <IconButton
            icon={<Maximize2 size={16} />}
            size="sm"
            label="Expand full player"
            onClick={onOpenMobileModal}
            className="text-arclune-text-muted hover:text-white transition-colors"
          />
        )}
      </div>
    </footer>
  );
};
