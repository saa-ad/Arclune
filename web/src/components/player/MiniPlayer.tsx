import React from 'react';
import { Play, Pause, Loader2, Heart } from 'lucide-react';
import { PlaybackState, Track } from '../../types';
import { Artwork } from '../common/Artwork';

export interface MiniPlayerProps {
  playbackState: PlaybackState;
  onPlayPauseToggle: () => void;
  onExpand: () => void;
  onLikeToggle?: (track: Track) => void;
  isLiked?: boolean;
  className?: string;
}

export const MiniPlayer: React.FC<MiniPlayerProps> = ({
  playbackState,
  onPlayPauseToggle,
  onExpand,
  onLikeToggle,
  isLiked = false,
  className = ''
}) => {
  const { currentTrack, isPlaying, isBuffering, isLoading, currentPositionMs, durationMs } = playbackState;

  if (!currentTrack) return null;

  const effectiveDuration = durationMs || currentTrack.durationMs || 1000;
  const progressRatio = Math.min(100, Math.max(0, (currentPositionMs / effectiveDuration) * 100));
  const trackIsLiked = isLiked || !!currentTrack.isLiked;

  return (
    <div
      onClick={onExpand}
      className={`md:hidden fixed bottom-[60px] left-2 right-2 h-[56px] rounded-2xl bg-arclune-bg-secondary/95 backdrop-blur-2xl border border-arclune-border-strong px-3 flex items-center justify-between z-30 select-none shadow-card cursor-pointer ${className}`}
    >
      {/* Mini Progress Line on top */}
      <div className="absolute top-0 left-3 right-3 h-[2px] bg-white/10 rounded-full overflow-hidden">
        <div
          className="h-full bg-gradient-to-r from-arclune-crimson to-arclune-crimson-bright rounded-full transition-all duration-150"
          style={{ width: `${progressRatio}%` }}
        />
      </div>

      {/* Track Info */}
      <div className="flex items-center gap-3 min-w-0 flex-1">
        <Artwork
          src={currentTrack.artworkUrl}
          title={currentTrack.title}
          artist={currentTrack.artist}
          size={40}
          rounded="lg"
        />
        <div className="flex flex-col min-w-0 pr-2">
          <div className="flex items-center gap-1.5 truncate">
            <span className="text-xs font-semibold text-arclune-text-primary truncate">
              {currentTrack.title}
            </span>
            {currentTrack.playbackType === 'preview' && (
              <span className="text-[8px] font-semibold uppercase tracking-wider px-1 py-0.2 rounded bg-white/10 text-arclune-crimson-peak shrink-0">
                Preview
              </span>
            )}
          </div>
          <span className="text-[11px] text-arclune-text-muted truncate">
            {currentTrack.artist}
          </span>
        </div>
      </div>

      {/* Quick Play/Pause & Favorite */}
      <div className="flex items-center gap-1.5 shrink-0" onClick={(e) => e.stopPropagation()}>
        {onLikeToggle && (
          <button
            type="button"
            onClick={() => onLikeToggle(currentTrack)}
            aria-label={trackIsLiked ? 'Unlike song' : 'Like song'}
            className="p-1.5 rounded-full text-arclune-text-muted hover:text-white transition-all active:scale-90"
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
        )}

        <button
          type="button"
          onClick={onPlayPauseToggle}
          aria-label={isPlaying ? 'Pause' : 'Play'}
          className="w-9 h-9 rounded-full bg-arclune-crimson text-white flex items-center justify-center active:scale-90 transition-transform shadow-crimson-sm"
        >
          {isLoading || isBuffering ? (
            <Loader2 size={16} className="animate-spin text-white" />
          ) : isPlaying ? (
            <Pause size={16} className="fill-white" />
          ) : (
            <Play size={16} className="fill-white ml-0.5" />
          )}
        </button>
      </div>
    </div>
  );
};
