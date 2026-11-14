import React, { useState } from 'react';
import { ListMusic } from 'lucide-react';
import { Track } from '../../types';

export interface PlaylistArtworkProps {
  tracks?: (Track | { artworkUrl?: string; title?: string })[];
  artworkUrls?: string[];
  customCoverUrl?: string;
  title?: string;
  size?: number | string;
  rounded?: 'sm' | 'md' | 'lg' | 'xl' | '2xl' | '3xl' | 'full';
  showShadow?: boolean;
  className?: string;
}

export const PlaylistArtwork: React.FC<PlaylistArtworkProps> = ({
  tracks,
  artworkUrls,
  customCoverUrl,
  title = 'Playlist',
  size = 48,
  rounded = 'xl',
  showShadow = true,
  className = ''
}) => {
  const [failedUrls, setFailedUrls] = useState<Set<string>>(new Set());

  const handleImageError = (url: string) => {
    setFailedUrls(prev => new Set([...prev, url]));
  };

  // Derive artworks: customCoverUrl takes precedence if provided, otherwise gather unique valid track artwork URLs
  let resolvedUrls: string[] = [];
  if (customCoverUrl && customCoverUrl.trim()) {
    resolvedUrls = [customCoverUrl.trim()];
  } else if (artworkUrls && artworkUrls.length > 0) {
    resolvedUrls = artworkUrls.filter(u => Boolean(u && u.trim() && !failedUrls.has(u)));
  } else if (tracks && tracks.length > 0) {
    const raw = tracks
      .map(t => t.artworkUrl)
      .filter((u): u is string => Boolean(u && u.trim() && !failedUrls.has(u)));
    // Keep first 4 distinct or sequential artworks
    resolvedUrls = Array.from(new Set(raw)).slice(0, 4);
  }

  const roundedClass = {
    sm: 'rounded',
    md: 'rounded-md',
    lg: 'rounded-lg',
    xl: 'rounded-xl',
    '2xl': 'rounded-2xl',
    '3xl': 'rounded-3xl',
    full: 'rounded-full'
  }[rounded] || 'rounded-xl';

  const dimensionStyle = typeof size === 'number' ? { width: size, height: size } : {};

  // Case 0: 0 tracks or no valid artworks -> designed Arclune fallback gradient + icon
  if (resolvedUrls.length === 0) {
    return (
      <div
        style={dimensionStyle}
        className={`relative shrink-0 overflow-hidden bg-gradient-to-br from-[#3D0A14] via-[#221016] to-[#121113] border border-white/5 select-none flex items-center justify-center ${roundedClass} ${
          showShadow ? 'shadow-card' : ''
        } ${className}`}
        aria-label={`${title} cover placeholder`}
      >
        <div className="flex flex-col items-center justify-center text-arclune-crimson-peak/80">
          <ListMusic size={typeof size === 'number' ? Math.max(16, Math.round(size * 0.35)) : 24} />
        </div>
      </div>
    );
  }

  // Case 1: 1 track -> single art
  if (resolvedUrls.length === 1) {
    return (
      <div
        style={dimensionStyle}
        className={`relative shrink-0 overflow-hidden bg-arclune-card select-none border border-white/5 ${roundedClass} ${
          showShadow ? 'shadow-card' : ''
        } ${className}`}
      >
        <img
          src={resolvedUrls[0]}
          alt={title}
          onError={() => handleImageError(resolvedUrls[0])}
          className="w-full h-full object-cover"
          loading="lazy"
        />
      </div>
    );
  }

  // Case 2: 2 tracks -> balanced 2-image split (left / right 50%)
  if (resolvedUrls.length === 2) {
    return (
      <div
        style={dimensionStyle}
        className={`relative shrink-0 overflow-hidden bg-arclune-card select-none grid grid-cols-2 border border-white/5 ${roundedClass} ${
          showShadow ? 'shadow-card' : ''
        } ${className}`}
      >
        <div className="relative w-full h-full border-r border-black/40 overflow-hidden">
          <img
            src={resolvedUrls[0]}
            alt={`${title} track 1`}
            onError={() => handleImageError(resolvedUrls[0])}
            className="w-full h-full object-cover"
            loading="lazy"
          />
        </div>
        <div className="relative w-full h-full overflow-hidden">
          <img
            src={resolvedUrls[1]}
            alt={`${title} track 2`}
            onError={() => handleImageError(resolvedUrls[1])}
            className="w-full h-full object-cover"
            loading="lazy"
          />
        </div>
      </div>
    );
  }

  // Case 3: 3 tracks -> 3-image layout (left tall 50%, right stacked 2 images 50%)
  if (resolvedUrls.length === 3) {
    return (
      <div
        style={dimensionStyle}
        className={`relative shrink-0 overflow-hidden bg-arclune-card select-none grid grid-cols-2 border border-white/5 ${roundedClass} ${
          showShadow ? 'shadow-card' : ''
        } ${className}`}
      >
        <div className="relative w-full h-full border-r border-black/40 overflow-hidden">
          <img
            src={resolvedUrls[0]}
            alt={`${title} track 1`}
            onError={() => handleImageError(resolvedUrls[0])}
            className="w-full h-full object-cover"
            loading="lazy"
          />
        </div>
        <div className="relative w-full h-full grid grid-rows-2 overflow-hidden">
          <div className="relative w-full h-full border-b border-black/40 overflow-hidden">
            <img
              src={resolvedUrls[1]}
              alt={`${title} track 2`}
              onError={() => handleImageError(resolvedUrls[1])}
              className="w-full h-full object-cover"
              loading="lazy"
            />
          </div>
          <div className="relative w-full h-full overflow-hidden">
            <img
              src={resolvedUrls[2]}
              alt={`${title} track 3`}
              onError={() => handleImageError(resolvedUrls[2])}
              className="w-full h-full object-cover"
              loading="lazy"
            />
          </div>
        </div>
      </div>
    );
  }

  // Case 4+: 4+ tracks -> 2x2 four-quadrant collage of representative tracks
  return (
    <div
      style={dimensionStyle}
      className={`relative shrink-0 overflow-hidden bg-arclune-card select-none grid grid-cols-2 grid-rows-2 border border-white/5 ${roundedClass} ${
        showShadow ? 'shadow-card' : ''
      } ${className}`}
    >
      <div className="relative w-full h-full border-r border-b border-black/40 overflow-hidden">
        <img
          src={resolvedUrls[0]}
          alt={`${title} track 1`}
          onError={() => handleImageError(resolvedUrls[0])}
          className="w-full h-full object-cover"
          loading="lazy"
        />
      </div>
      <div className="relative w-full h-full border-b border-black/40 overflow-hidden">
        <img
          src={resolvedUrls[1]}
          alt={`${title} track 2`}
          onError={() => handleImageError(resolvedUrls[1])}
          className="w-full h-full object-cover"
          loading="lazy"
        />
      </div>
      <div className="relative w-full h-full border-r border-black/40 overflow-hidden">
        <img
          src={resolvedUrls[2]}
          alt={`${title} track 3`}
          onError={() => handleImageError(resolvedUrls[2])}
          className="w-full h-full object-cover"
          loading="lazy"
        />
      </div>
      <div className="relative w-full h-full overflow-hidden">
        <img
          src={resolvedUrls[3]}
          alt={`${title} track 4`}
          onError={() => handleImageError(resolvedUrls[3])}
          className="w-full h-full object-cover"
          loading="lazy"
        />
      </div>
    </div>
  );
};
