import React, { useRef, useEffect } from 'react';
import { Plus, ListPlus, CornerDownRight, Heart, Info, Trash2 } from 'lucide-react';
import { Track } from '../../types';

export interface TrackContextMenuProps {
  track: Track;
  isOpen: boolean;
  onClose: () => void;
  onAddToPlaylist?: (track: Track) => void;
  onPlayNext?: (track: Track) => void;
  onAddToQueue?: (track: Track) => void;
  onLikeToggle?: (track: Track) => void;
  onViewTrackInfo?: (track: Track) => void;
  onRemoveFromPlaylist?: (track: Track) => void;
  isLiked?: boolean;
  align?: 'right' | 'left';
  className?: string;
}

export const TrackContextMenu: React.FC<TrackContextMenuProps> = ({
  track,
  isOpen,
  onClose,
  onAddToPlaylist,
  onPlayNext,
  onAddToQueue,
  onLikeToggle,
  onViewTrackInfo,
  onRemoveFromPlaylist,
  isLiked,
  align = 'right',
  className = ''
}) => {
  const menuRef = useRef<HTMLDivElement | null>(null);

  useEffect(() => {
    if (!isOpen) return;

    const handleClickOutside = (e: MouseEvent) => {
      if (menuRef.current && !menuRef.current.contains(e.target as Node)) {
        onClose();
      }
    };

    const handleKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        onClose();
      }
    };

    document.addEventListener('mousedown', handleClickOutside);
    document.addEventListener('keydown', handleKeyDown);

    return () => {
      document.removeEventListener('mousedown', handleClickOutside);
      document.removeEventListener('keydown', handleKeyDown);
    };
  }, [isOpen, onClose]);

  if (!isOpen) return null;

  const trackIsLiked = isLiked !== undefined ? isLiked : !!track.isLiked;
  const alignmentClass = align === 'right' ? 'right-0' : 'left-0';

  return (
    <div
      ref={menuRef}
      role="menu"
      aria-label={`Options for ${track.title}`}
      className={`absolute top-full mt-1.5 w-52 bg-arclune-bg-secondary/95 backdrop-blur-xl border border-arclune-border-strong rounded-2xl shadow-2xl py-1.5 z-50 animate-scale-up text-left select-none ${alignmentClass} ${className}`}
      onClick={(e) => e.stopPropagation()}
    >
      {/* 1. Add to Playlist */}
      {onAddToPlaylist && (
        <button
          type="button"
          role="menuitem"
          onClick={() => {
            onClose();
            onAddToPlaylist(track);
          }}
          className="w-full flex items-center gap-2.5 px-3.5 py-2 text-xs font-medium text-white hover:bg-white/10 transition-colors"
        >
          <Plus size={15} className="text-arclune-crimson-peak" />
          <span>Add to Playlist</span>
        </button>
      )}

      {/* 2. Play Next */}
      {onPlayNext && (
        <button
          type="button"
          role="menuitem"
          onClick={() => {
            onClose();
            onPlayNext(track);
          }}
          className="w-full flex items-center gap-2.5 px-3.5 py-2 text-xs font-medium text-white hover:bg-white/10 transition-colors"
        >
          <CornerDownRight size={15} className="text-arclune-text-muted" />
          <span>Play Next</span>
        </button>
      )}

      {/* 3. Add to Queue */}
      {onAddToQueue && (
        <button
          type="button"
          role="menuitem"
          onClick={() => {
            onClose();
            onAddToQueue(track);
          }}
          className="w-full flex items-center gap-2.5 px-3.5 py-2 text-xs font-medium text-white hover:bg-white/10 transition-colors"
        >
          <ListPlus size={15} className="text-arclune-text-muted" />
          <span>Add to Queue</span>
        </button>
      )}

      {/* 4. Like / Unlike Toggle */}
      {onLikeToggle && (
        <button
          type="button"
          role="menuitem"
          onClick={() => {
            onClose();
            onLikeToggle(track);
          }}
          className="w-full flex items-center gap-2.5 px-3.5 py-2 text-xs font-medium text-white hover:bg-white/10 transition-colors"
        >
          <Heart
            size={15}
            className={trackIsLiked ? 'fill-arclune-crimson text-arclune-crimson' : 'text-arclune-text-muted'}
          />
          <span>{trackIsLiked ? 'Remove from Favorites' : 'Add to Favorites'}</span>
        </button>
      )}

      {/* 5. View Track Info */}
      {onViewTrackInfo && (
        <button
          type="button"
          role="menuitem"
          onClick={() => {
            onClose();
            onViewTrackInfo(track);
          }}
          className="w-full flex items-center gap-2.5 px-3.5 py-2 text-xs font-medium text-white hover:bg-white/10 transition-colors"
        >
          <Info size={15} className="text-arclune-text-muted" />
          <span>View Track Info</span>
        </button>
      )}

      {/* 6. Remove from Playlist (if applicable) */}
      {onRemoveFromPlaylist && (
        <button
          type="button"
          role="menuitem"
          onClick={() => {
            onClose();
            onRemoveFromPlaylist(track);
          }}
          className="w-full flex items-center gap-2.5 px-3.5 py-2 text-xs font-medium text-rose-400 hover:bg-rose-950/30 transition-colors border-t border-white/5 mt-1"
        >
          <Trash2 size={15} />
          <span>Remove from Playlist</span>
        </button>
      )}
    </div>
  );
};
