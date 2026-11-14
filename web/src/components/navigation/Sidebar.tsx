import React from 'react';
import { Home, Compass, Search, Library, Heart, Plus, ListMusic, PanelLeftClose, PanelLeftOpen, Smartphone, Settings } from 'lucide-react';
import { NavView, Playlist } from '../../types';
import { ArcluneLogo } from '../branding/ArcluneLogo';

export interface SidebarProps {
  currentView: NavView;
  onNavigate: (view: NavView, playlistId?: string) => void;
  playlists: Playlist[];
  selectedPlaylistId?: string;
  isTabletCollapsed?: boolean;
  isCompact?: boolean;
  onToggleCompact?: () => void;
  onCreatePlaylist?: () => void;
}

export const Sidebar: React.FC<SidebarProps> = ({
  currentView,
  onNavigate,
  playlists,
  selectedPlaylistId,
  isTabletCollapsed = false,
  isCompact = false,
  onToggleCompact,
  onCreatePlaylist
}) => {
  const isCollapsed = isTabletCollapsed || isCompact;

  const navItems = [
    { id: 'home' as NavView, label: 'Home', icon: Home },
    { id: 'discover' as NavView, label: 'Discover', icon: Compass },
    { id: 'search' as NavView, label: 'Search', icon: Search },
    { id: 'library' as NavView, label: 'Library', icon: Library }
  ];

  return (
    <aside
      className={`hidden md:flex flex-col h-full bg-arclune-bg-secondary/70 backdrop-blur-xl border-r border-arclune-border-strong select-none shrink-0 transition-all duration-200 z-20 ${
        isCollapsed ? 'w-[72px] items-center px-2 py-5' : 'w-[240px] px-4 py-5'
      }`}
    >
      {/* Brand Logo & Compact Mode Toggle */}
      <div className={`mb-6 flex items-center justify-between w-full ${isCollapsed ? 'flex-col gap-3 justify-center' : 'px-2'}`}>
        <ArcluneLogo
          collapsed={isCollapsed}
          onClick={() => onNavigate('home')}
        />
        {!isTabletCollapsed && onToggleCompact && (
          <button
            type="button"
            onClick={onToggleCompact}
            title={isCompact ? 'Expand sidebar' : 'Collapse sidebar'}
            aria-label={isCompact ? 'Expand sidebar' : 'Collapse sidebar'}
            className="p-1.5 rounded-lg text-arclune-text-muted hover:text-white hover:bg-white/5 transition-colors focus-visible:ring-2 focus-visible:ring-arclune-crimson outline-none shrink-0"
          >
            {isCompact ? <PanelLeftOpen size={16} /> : <PanelLeftClose size={16} />}
          </button>
        )}
      </div>

      {/* Main Navigation */}
      <nav className="space-y-1 mb-6 w-full" aria-label="Main Navigation">
        {navItems.map((item) => {
          const Icon = item.icon;
          const isActive = currentView === item.id;
          return (
            <button
              key={item.id}
              onClick={() => onNavigate(item.id)}
              title={isCollapsed ? item.label : undefined}
              className={`w-full flex items-center gap-3.5 px-3 py-2.5 rounded-xl font-medium text-sm transition-all duration-150 relative ${
                isActive
                  ? 'bg-arclune-crimson/15 text-arclune-text-primary font-semibold shadow-crimson-sm'
                  : 'text-arclune-text-secondary hover:text-arclune-text-primary hover:bg-white/5'
              } ${isCollapsed ? 'justify-center px-0' : ''}`}
            >
              {/* Active Left Crimson Bar */}
              {isActive && (
                <span className="absolute left-0 top-1.5 bottom-1.5 w-1 bg-arclune-crimson rounded-r-full" />
              )}
              <Icon
                size={20}
                className={`shrink-0 transition-colors ${
                  isActive ? 'text-arclune-crimson-peak' : 'text-arclune-text-muted group-hover:text-white'
                }`}
              />
              {!isCollapsed && <span>{item.label}</span>}
            </button>
          );
        })}
      </nav>

      {/* Divider */}
      <div className="h-px bg-arclune-border-strong/80 w-full mb-6" />

      {/* Library & Playlists Section */}
      {!isCollapsed ? (
        <div className="flex-1 flex flex-col min-h-0 w-full">
          {/* Section Header */}
          <div className="flex items-center justify-between px-2 mb-2">
            <span className="text-[11px] font-semibold uppercase tracking-wider text-arclune-text-muted">
              Playlists
            </span>
            <button
              type="button"
              onClick={onCreatePlaylist || (() => onNavigate('library'))}
              title="Create new playlist"
              aria-label="Create new playlist"
              className="p-1 rounded text-arclune-text-muted hover:text-white hover:bg-white/5 transition-colors focus-visible:ring-2 focus-visible:ring-arclune-crimson outline-none"
            >
              <Plus size={15} />
            </button>
          </div>

          {/* Quick Liked Songs Link */}
          <button
            onClick={() => onNavigate('liked')}
            className={`w-full flex items-center gap-3 px-3 py-2 rounded-xl text-sm transition-all duration-150 mb-1 ${
              currentView === 'liked'
                ? 'bg-arclune-crimson/15 text-arclune-text-primary font-semibold'
                : 'text-arclune-text-secondary hover:text-arclune-text-primary hover:bg-white/5'
            }`}
          >
            <div className="w-6 h-6 rounded-md bg-gradient-to-br from-arclune-crimson to-arclune-crimson-deep flex items-center justify-center shrink-0 shadow-crimson-sm">
              <Heart size={13} className="text-white fill-white" />
            </div>
            <span className="truncate">Liked Songs</span>
          </button>

          {/* User Playlists List (Scrollable) */}
          <div className="flex-1 overflow-y-auto space-y-0.5 pr-1 mt-1">
            {playlists.filter(p => p.id !== 'pl-liked').map((pl) => {
              const isSelected = currentView === 'playlist' && selectedPlaylistId === pl.id;
              return (
                <button
                  key={pl.id}
                  onClick={() => onNavigate('playlist', pl.id)}
                  className={`w-full text-left px-3 py-2 rounded-lg text-xs truncate transition-all duration-150 flex items-center gap-2.5 ${
                    isSelected
                      ? 'text-arclune-crimson-peak font-semibold bg-white/5'
                      : 'text-arclune-text-muted hover:text-arclune-text-primary hover:bg-white/5'
                  }`}
                >
                  <ListMusic
                    size={14}
                    className={`shrink-0 ${pl.isCurated ? 'text-arclune-crimson-peak opacity-90' : 'opacity-70'}`}
                  />
                  <span className="truncate">{pl.title}</span>
                </button>
              );
            })}
          </div>
        </div>
      ) : (
        /* Collapsed Quick Icon */
        <div className="flex flex-col items-center gap-3 w-full">
          <button
            onClick={() => onNavigate('liked')}
            title="Liked Songs"
            className={`p-2.5 rounded-xl transition-all duration-150 ${
              currentView === 'liked' ? 'bg-arclune-crimson/20 text-arclune-crimson-peak' : 'text-arclune-text-muted hover:text-white'
            }`}
          >
            <Heart size={20} className={currentView === 'liked' ? 'fill-arclune-crimson text-arclune-crimson' : ''} />
          </button>
        </div>
      )}

      {/* Footer Navigation: Android & Settings */}
      <div className={`mt-auto pt-3 border-t border-arclune-border-strong/60 w-full ${isCollapsed ? 'flex flex-col items-center gap-2' : 'space-y-1'}`}>
        {!isCollapsed ? (
          <>
            <button
              onClick={() => onNavigate('android')}
              className={`w-full flex items-center justify-between px-3 py-2 rounded-xl text-xs transition-all duration-150 ${
                currentView === 'android'
                  ? 'bg-arclune-crimson/15 text-arclune-crimson-peak font-semibold'
                  : 'text-arclune-text-secondary hover:text-white hover:bg-white/5'
              }`}
            >
              <div className="flex items-center gap-2.5 truncate">
                <Smartphone size={15} className="shrink-0 text-arclune-crimson" />
                <span>Arclune for Android</span>
              </div>
              <span className="text-[9px] px-1.5 py-0.5 rounded-full bg-arclune-crimson/20 text-arclune-crimson-peak font-semibold uppercase tracking-wider">
                v2.0.0
              </span>
            </button>

            <button
              onClick={() => onNavigate('misc')}
              className={`w-full flex items-center gap-2.5 px-3 py-2 rounded-xl text-xs transition-all duration-150 ${
                currentView === 'misc' || currentView === 'credits'
                  ? 'bg-arclune-crimson/15 text-arclune-crimson-peak font-semibold'
                  : 'text-arclune-text-secondary hover:text-white hover:bg-white/5'
              }`}
            >
              <Settings size={15} className="shrink-0 text-arclune-text-muted" />
              <span>Settings & Privacy</span>
            </button>
          </>
        ) : (
          <>
            <button
              onClick={() => onNavigate('android')}
              title="Arclune for Android (v2.0.0 APK)"
              className={`p-2 rounded-lg transition-all ${
                currentView === 'android' ? 'text-arclune-crimson-peak bg-white/5' : 'text-arclune-text-muted hover:text-white'
              }`}
            >
              <Smartphone size={18} />
            </button>
            <button
              onClick={() => onNavigate('misc')}
              title="Settings & Privacy"
              className={`p-2 rounded-lg transition-all ${
                currentView === 'misc' ? 'text-arclune-crimson-peak bg-white/5' : 'text-arclune-text-muted hover:text-white'
              }`}
            >
              <Settings size={18} />
            </button>
          </>
        )}

        {/* Subtle Storage / Engine Status Footer Indicator */}
        <div className={`pt-2 ${isCollapsed ? 'text-center' : 'px-2'}`}>
          <div className="inline-flex items-center gap-2">
            <span className="w-2 h-2 rounded-full bg-emerald-500 shadow-[0_0_8px_rgba(16,185,129,0.7)] shrink-0" />
            {!isCollapsed && (
              <span className="text-[10px] font-medium tracking-wide uppercase text-arclune-text-muted">
                Local-First Client
              </span>
            )}
          </div>
        </div>
      </div>
    </aside>
  );
};
