import React from 'react';
import { Search as SearchIcon, Settings } from 'lucide-react';
import { NavView } from '../../types';

export interface HeaderProps {
  title: string;
  subtitle?: string;
  currentView: NavView;
  onNavigate: (view: NavView) => void;
  onToggleSettings?: () => void;
  className?: string;
}

export const Header: React.FC<HeaderProps> = ({
  title,
  subtitle,
  currentView,
  onNavigate,
  onToggleSettings,
  className = ''
}) => {
  return (
    <header
      className={`sticky top-0 z-10 flex items-center justify-between px-6 py-4 bg-arclune-bg/80 backdrop-blur-xl border-b border-white/5 select-none ${className}`}
    >
      {/* Title & Subtitle */}
      <div className="flex flex-col">
        <h1 className="text-xl md:text-2xl font-bold tracking-tight text-arclune-text-primary leading-tight">
          {title}
        </h1>
        {subtitle && (
          <span className="text-xs text-arclune-text-muted mt-0.5">
            {subtitle}
          </span>
        )}
      </div>

      {/* Right Quick Controls */}
      <div className="flex items-center gap-2.5">
        {currentView !== 'search' && (
          <button
            onClick={() => onNavigate('search')}
            className="hidden sm:flex items-center gap-2 px-3 py-1.5 rounded-full bg-arclune-surface/60 hover:bg-arclune-card text-arclune-text-muted hover:text-arclune-text-primary text-xs border border-arclune-border-strong transition-all duration-150"
          >
            <SearchIcon size={14} className="text-arclune-crimson" />
            <span>Search tracks, artists...</span>
          </button>
        )}

        <button
          onClick={() => (onToggleSettings ? onToggleSettings() : onNavigate('misc'))}
          title="Settings & Privacy"
          aria-label="Settings and Privacy"
          className={`p-2 rounded-full border transition-all duration-150 ${
            currentView === 'misc' || currentView === 'credits'
              ? 'bg-arclune-crimson/20 border-arclune-crimson/40 text-arclune-crimson-peak'
              : 'bg-arclune-surface/60 hover:bg-arclune-card border-arclune-border-strong text-arclune-text-muted hover:text-white'
          }`}
        >
          <Settings size={16} />
        </button>
      </div>
    </header>
  );
};
