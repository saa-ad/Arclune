import React from 'react';
import { Sparkles, Search, Compass, Play, X, Keyboard } from 'lucide-react';
import { Button } from './Button';

export interface WelcomeBannerProps {
  onStartSearch: () => void;
  onExploreDiscover: () => void;
  onPlayShowcase: () => void;
  onDismiss: () => void;
}

export const WelcomeBanner: React.FC<WelcomeBannerProps> = ({
  onStartSearch,
  onExploreDiscover,
  onPlayShowcase,
  onDismiss
}) => {
  return (
    <div
      role="region"
      aria-label="Welcome Guide"
      className="relative overflow-hidden rounded-3xl bg-gradient-to-r from-arclune-crimson-deep/90 via-arclune-surface/95 to-arclune-bg-secondary p-6 md:p-8 border border-arclune-crimson/40 shadow-card animate-fade-in"
    >
      {/* Ambient background glow */}
      <div className="absolute top-0 right-0 -mr-16 -mt-16 w-80 h-80 rounded-full bg-arclune-crimson/25 blur-3xl pointer-events-none" />

      {/* Dismiss Button */}
      <button
        onClick={onDismiss}
        aria-label="Dismiss welcome guide"
        className="absolute top-4 right-4 p-2 rounded-full text-arclune-text-muted hover:text-white hover:bg-white/10 transition-colors z-20 focus-visible:ring-2 focus-visible:ring-arclune-crimson outline-none"
      >
        <X size={18} />
      </button>

      <div className="relative z-10 max-w-2xl">
        {/* Brand Badge */}
        <div className="inline-flex items-center gap-2 px-3 py-1 rounded-full bg-arclune-crimson/20 border border-arclune-crimson/30 text-arclune-crimson-peak text-xs font-semibold uppercase tracking-wider mb-3">
          <Sparkles size={13} />
          <span>Welcome to Arclune Web</span>
        </div>

        {/* Headline */}
        <h2 className="text-2xl md:text-3xl font-extrabold tracking-tight text-white mb-2 leading-tight">
          Pure Music Streaming & Local Library
        </h2>

        {/* Narrative Description */}
        <p className="text-sm text-arclune-text-secondary mb-6 leading-relaxed">
          Simultaneously search JioSaavn, Audius, and iTunes. Save favorites and create playlists stored directly in your browser. No accounts, no login, zero tracking, and complete privacy.
        </p>

        {/* Primary Action Paths */}
        <div className="flex flex-wrap items-center gap-3 mb-6">
          <Button
            variant="primary"
            size="md"
            icon={<Play size={16} className="fill-white" />}
            onClick={onPlayShowcase}
          >
            Play Showcase
          </Button>

          <Button
            variant="secondary"
            size="md"
            icon={<Search size={15} className="text-arclune-crimson-peak" />}
            onClick={onStartSearch}
          >
            Search Music
          </Button>

          <Button
            variant="secondary"
            size="md"
            icon={<Compass size={15} />}
            onClick={onExploreDiscover}
          >
            Explore Discover
          </Button>
        </div>

        {/* Quick Power-User Shortcuts */}
        <div className="pt-4 border-t border-white/10 flex flex-wrap items-center gap-3 text-xs text-arclune-text-muted">
          <div className="flex items-center gap-1.5 font-medium text-arclune-text-secondary">
            <Keyboard size={14} className="text-arclune-crimson-peak" />
            <span>Shortcuts:</span>
          </div>

          <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded bg-white/5 border border-white/10 font-mono text-[11px] text-white">
            Space
            <span className="text-arclune-text-muted font-sans text-[10px]">Play/Pause</span>
          </span>

          <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded bg-white/5 border border-white/10 font-mono text-[11px] text-white">
            /
            <span className="text-arclune-text-muted font-sans text-[10px]">Search</span>
          </span>

          <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded bg-white/5 border border-white/10 font-mono text-[11px] text-white">
            Shift + →
            <span className="text-arclune-text-muted font-sans text-[10px]">Next</span>
          </span>

          <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded bg-white/5 border border-white/10 font-mono text-[11px] text-white">
            L
            <span className="text-arclune-text-muted font-sans text-[10px]">Lyrics</span>
          </span>

          <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded bg-white/5 border border-white/10 font-mono text-[11px] text-white">
            Q
            <span className="text-arclune-text-muted font-sans text-[10px]">Queue</span>
          </span>
        </div>
      </div>
    </div>
  );
};
