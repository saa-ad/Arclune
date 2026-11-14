import React, { useState, useEffect } from 'react';
import { Music2 } from 'lucide-react';

export interface ArtworkProps {
  src?: string;
  title: string;
  artist?: string;
  size?: number | string;
  className?: string;
  rounded?: 'sm' | 'md' | 'lg' | 'xl' | '2xl' | 'full';
  showShadow?: boolean;
}

// Deterministic seed-based gradient palettes inspired by Arclune themes
const GRADIENT_PALETTES = [
  'from-[#3A0A12] via-[#201E22] to-[#121113]',
  'from-[#4A0B17] via-[#28262B] to-[#18171A]',
  'from-[#6B0E1E] via-[#22060B] to-[#121113]',
  'from-[#2D1B36] via-[#1E1A24] to-[#121113]',
  'from-[#1E2340] via-[#121526] to-[#0A0C1A]',
  'from-[#3D261E] via-[#241E1C] to-[#121113]'
];

export const Artwork: React.FC<ArtworkProps> = ({
  src,
  title,
  artist,
  size = 48,
  className = '',
  rounded = 'lg',
  showShadow = true
}) => {
  const [imgError, setImgError] = useState(false);

  // Reset error state if image src changes
  useEffect(() => {
    setImgError(false);
  }, [src]);

  // Generate deterministic gradient based on title string
  const hash = (title + (artist || '')).split('').reduce((acc, char) => acc + char.charCodeAt(0), 0);
  const palette = GRADIENT_PALETTES[hash % GRADIENT_PALETTES.length];

  const roundedClass = {
    sm: 'rounded',
    md: 'rounded-md',
    lg: 'rounded-lg',
    xl: 'rounded-xl',
    '2xl': 'rounded-2xl',
    full: 'rounded-full'
  }[rounded];

  const dimensionStyle = typeof size === 'number' ? { width: size, height: size } : {};

  return (
    <div
      style={dimensionStyle}
      className={`relative shrink-0 overflow-hidden bg-arclune-card select-none flex items-center justify-center border border-white/5 ${roundedClass} ${
        showShadow ? 'shadow-card' : ''
      } ${className}`}
    >
      {src && !imgError ? (
        <img
          src={src}
          alt={title}
          onError={() => setImgError(true)}
          className="w-full h-full object-cover"
          loading="lazy"
        />
      ) : (
        /* Original Procedural Abstract Artwork */
        <div
          className={`w-full h-full bg-gradient-to-br ${palette} flex flex-col items-center justify-center p-2 relative`}
        >
          {/* Subtle concentric sound wave texture */}
          <div className="absolute inset-0 opacity-15 bg-[radial-gradient(circle_at_center,_var(--tw-gradient-stops))] from-white via-transparent to-transparent pointer-events-none" />
          
          {/* Center brand glyph or music icon */}
          <div className="relative z-10 flex flex-col items-center text-center">
            <Music2 className="text-arclune-crimson-peak/80 drop-shadow-sm opacity-80" size={typeof size === 'number' && size < 60 ? 18 : 28} />
            {typeof size === 'number' && size >= 96 && (
              <span className="text-[10px] font-medium tracking-wider text-arclune-text-secondary/70 uppercase mt-2 px-2 truncate max-w-full">
                {title}
              </span>
            )}
          </div>
        </div>
      )}
    </div>
  );
};
