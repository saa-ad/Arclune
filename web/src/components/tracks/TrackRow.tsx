import React, { useState } from 'react';
import { Play, Heart, MoreHorizontal, Volume2 } from 'lucide-react';
import { Track } from '../../types';
import { Artwork } from '../common/Artwork';
import { TrackContextMenu } from './TrackContextMenu';
import { TrackInfoModal } from './TrackInfoModal';

export interface TrackRowProps {
  track: Track;
  index: number;
  isActive?: boolean;
  isPlaying?: boolean;
  onPlayToggle: (track: Track) => void;
  onLikeToggle?: (track: Track) => void;
  onAddToPlaylist?: (track: Track) => void;
  onRemoveFromPlaylist?: (track: Track, index: number) => void;
  onPlayNext?: (track: Track) => void;
  onAddToQueue?: (track: Track) => void;
  className?: string;
}

export const formatDuration = (ms: number): string => {
  const totalSeconds = Math.floor(ms / 1000);
  const minutes = Math.floor(totalSeconds / 60);
  const seconds = totalSeconds % 60;
  return `${minutes}:${seconds < 10 ? '0' : ''}${seconds}`;
};

export const TrackRow: React.FC<TrackRowProps> = ({
  track,
  index,
  isActive = false,
  isPlaying = false,
  onPlayToggle,
  onLikeToggle,
  onAddToPlaylist,
  onRemoveFromPlaylist,
  onPlayNext,
  onAddToQueue,
  className = ''
}) => {
  const [menuOpen, setMenuOpen] = useState(false);
  const [showInfoModal, setShowInfoModal] = useState(false);

  return (
    <div
      role="button"
      tabIndex={0}
      aria-label={`Play ${track.title} by ${track.artist}`}
      onClick={() => onPlayToggle(track)}
      onKeyDown={(e) => {
        if (e.key === 'Enter' || e.key === ' ') {
          e.preventDefault();
          onPlayToggle(track);
        }
      }}
      className={`group relative flex items-center gap-3.5 px-3 py-2 rounded-xl transition-all duration-150 cursor-pointer select-none border border-transparent hover:bg-white/5 hover:border-arclune-border-strong/40 focus-visible:ring-2 focus-visible:ring-arclune-crimson outline-none ${
        isActive ? 'bg-arclune-crimson/10 border-arclune-crimson/25' : ''
      } ${className}`}
    >
      {/* Index or Play Button */}
      <div className="w-6 text-center text-xs text-arclune-text-muted shrink-0 flex items-center justify-center">
        {isActive && isPlaying ? (
          <Volume2 size={16} className="text-arclune-crimson animate-pulse" />
        ) : (
          <>
            <span className="group-hover:hidden">{index + 1}</span>
            <Play
              size={14}
              className="hidden group-hover:block text-arclune-crimson-peak fill-arclune-crimson-peak transition-transform group-hover:scale-110"
            />
          </>
        )}
      </div>

      {/* Artwork */}
      <Artwork
        src={track.artworkUrl}
        title={track.title}
        artist={track.artist}
        size={42}
        rounded="md"
        className="shrink-0"
      />

      {/* Title & Artist */}
      <div className="flex-1 min-w-0 pr-2">
        <div className="flex items-center gap-1.5 truncate">
          <h4
            className={`text-sm font-medium truncate leading-tight ${
              isActive ? 'text-arclune-crimson-peak font-semibold' : 'text-arclune-text-primary'
            }`}
          >
            {track.title}
          </h4>
          {track.playbackType === 'preview' && (
            <span className="text-[9px] font-semibold uppercase tracking-wider px-1.5 py-0.5 rounded bg-white/10 text-arclune-crimson-peak shrink-0">
              Preview
            </span>
          )}
        </div>
        <div className="flex items-center gap-1.5 text-xs text-arclune-text-muted truncate mt-0.5">
          <span className="truncate">{track.artist}</span>
          {track.provider && track.provider !== 'arclune-catalog' && (
            <>
              <span className="opacity-40">•</span>
              <span className="text-[10px] font-semibold uppercase tracking-wider text-arclune-crimson-peak/90">
                {track.provider === 'jiosaavn'
                  ? 'JioSaavn'
                  : track.provider === 'audius'
                  ? 'Audius'
                  : track.provider === 'itunes'
                  ? 'iTunes'
                  : track.provider}
              </span>
            </>
          )}
        </div>
      </div>

      {/* Album Name (Hidden on smaller screens) */}
      <div className="hidden md:block flex-1 min-w-0 max-w-xs text-xs text-arclune-text-secondary truncate">
        {track.album}
      </div>

      {/* Like Button */}
      <button
        type="button"
        onClick={(e) => {
          e.stopPropagation();
          onLikeToggle?.(track);
        }}
        aria-label={track.isLiked ? 'Unlike song' : 'Like song'}
        className={`p-1.5 rounded-full transition-all duration-150 active:scale-90 ${
          track.isLiked
            ? 'text-arclune-crimson fill-arclune-crimson'
            : 'text-arclune-text-muted hover:text-white opacity-0 group-hover:opacity-100'
        }`}
      >
        <Heart
          size={16}
          className={track.isLiked ? 'fill-arclune-crimson text-arclune-crimson' : ''}
        />
      </button>

      {/* Duration */}
      <div className="text-xs text-arclune-text-muted w-10 text-right font-mono shrink-0">
        {formatDuration(track.durationMs)}
      </div>

      {/* Context Menu Options Icon */}
      <div className="relative" onClick={(e) => e.stopPropagation()}>
        <button
          type="button"
          onClick={() => setMenuOpen(!menuOpen)}
          aria-label="More options"
          className={`p-1 rounded text-arclune-text-muted hover:text-white transition-opacity ${
            menuOpen ? 'opacity-100 bg-white/10' : 'opacity-0 group-hover:opacity-100'
          }`}
        >
          <MoreHorizontal size={16} />
        </button>

        <TrackContextMenu
          track={track}
          isOpen={menuOpen}
          onClose={() => setMenuOpen(false)}
          onAddToPlaylist={onAddToPlaylist}
          onPlayNext={onPlayNext}
          onAddToQueue={onAddToQueue}
          onLikeToggle={onLikeToggle}
          onViewTrackInfo={() => setShowInfoModal(true)}
          onRemoveFromPlaylist={onRemoveFromPlaylist ? () => onRemoveFromPlaylist(track, index) : undefined}
          isLiked={track.isLiked}
        />
      </div>

      {/* Track Info Modal */}
      <TrackInfoModal
        isOpen={showInfoModal}
        track={track}
        onClose={() => setShowInfoModal(false)}
      />
    </div>
  );
};
