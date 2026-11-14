import React, { useState } from 'react';
import { Play, MoreHorizontal } from 'lucide-react';
import { Track } from '../../types';
import { Artwork } from '../common/Artwork';
import { PlaylistArtwork } from '../common/PlaylistArtwork';
import { TrackContextMenu } from './TrackContextMenu';
import { TrackInfoModal } from './TrackInfoModal';

export interface TrackCardProps {
  id: string;
  title: string;
  subtitle: string;
  coverUrl?: string;
  tracks?: Track[];
  track?: Track;
  onClick: () => void;
  onPlay?: () => void;
  badge?: string;
  className?: string;
  onAddToPlaylist?: (track: Track) => void;
  onPlayNext?: (track: Track) => void;
  onAddToQueue?: (track: Track) => void;
  onLikeToggle?: (track: Track) => void;
}

export const TrackCard: React.FC<TrackCardProps> = ({
  title,
  subtitle,
  coverUrl,
  tracks,
  track,
  onClick,
  onPlay,
  badge,
  className = '',
  onAddToPlaylist,
  onPlayNext,
  onAddToQueue,
  onLikeToggle
}) => {
  const [menuOpen, setMenuOpen] = useState(false);
  const [showInfoModal, setShowInfoModal] = useState(false);

  const hasContextOptions = Boolean(track && (onAddToPlaylist || onPlayNext || onAddToQueue || onLikeToggle));

  return (
    <div
      onClick={onClick}
      className={`group relative flex flex-col p-3.5 bg-arclune-surface/50 hover:bg-arclune-card/80 border border-arclune-border-strong/60 hover:border-arclune-border rounded-2xl cursor-pointer select-none transition-all duration-200 hover:-translate-y-1 hover:shadow-card active:scale-[0.98] ${className}`}
    >
      {/* Artwork Container */}
      <div className="relative aspect-square w-full rounded-xl overflow-hidden mb-3">
        {tracks !== undefined ? (
          <PlaylistArtwork
            tracks={tracks}
            customCoverUrl={coverUrl}
            title={title}
            size="100%"
            rounded="xl"
            className="w-full h-full"
          />
        ) : (
          <Artwork
            src={coverUrl}
            title={title}
            artist={subtitle}
            size="100%"
            rounded="xl"
            className="w-full h-full"
          />
        )}

        {/* Hover Floating Play Button */}
        <button
          type="button"
          onClick={(e) => {
            e.stopPropagation();
            onPlay?.();
          }}
          aria-label={`Play ${title}`}
          className="absolute bottom-2.5 right-2.5 w-11 h-11 rounded-full bg-arclune-crimson hover:bg-arclune-crimson-bright text-white shadow-crimson-glow flex items-center justify-center opacity-0 translate-y-2 group-hover:opacity-100 group-hover:translate-y-0 transition-all duration-200 active:scale-90"
        >
          <Play size={18} className="fill-white text-white ml-0.5" />
        </button>

        {/* Optional Context Menu in Card */}
        {hasContextOptions && track && (
          <div className="absolute top-2.5 right-2.5" onClick={(e) => e.stopPropagation()}>
            <button
              type="button"
              onClick={() => setMenuOpen(!menuOpen)}
              aria-label={`Options for ${title}`}
              className={`w-7 h-7 rounded-full bg-black/60 backdrop-blur-md border border-white/10 text-white flex items-center justify-center transition-all ${
                menuOpen ? 'opacity-100 bg-arclune-crimson text-white' : 'opacity-0 group-hover:opacity-100 hover:bg-white/20'
              }`}
            >
              <MoreHorizontal size={14} />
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
              isLiked={track.isLiked}
            />
          </div>
        )}

        {/* Optional Pill Badge */}
        {badge && (
          <span className="absolute top-2.5 left-2.5 text-[9.5px] font-semibold tracking-wider uppercase px-2 py-0.5 rounded-full bg-black/60 backdrop-blur-md border border-white/10 text-arclune-crimson-peak">
            {badge}
          </span>
        )}
      </div>

      {/* Title & Subtitle */}
      <h3 className="text-sm font-semibold text-arclune-text-primary truncate leading-tight group-hover:text-arclune-crimson-peak transition-colors">
        {title}
      </h3>
      <p className="text-xs text-arclune-text-muted truncate mt-1 leading-normal">
        {subtitle}
      </p>

      {/* Track Info Modal */}
      {track && (
        <TrackInfoModal
          isOpen={showInfoModal}
          track={track}
          onClose={() => setShowInfoModal(false)}
        />
      )}
    </div>
  );
};
