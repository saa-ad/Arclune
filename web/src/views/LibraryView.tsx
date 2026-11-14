import React, { useState } from 'react';
import { Plus, Heart, AlertCircle, Compass } from 'lucide-react';
import { Playlist, Track } from '../types';
import { TrackCard } from '../components/tracks/TrackCard';
import { TrackRow } from '../components/tracks/TrackRow';
import { Button } from '../components/common/Button';

export interface LibraryViewProps {
  playlists: Playlist[];
  likedTracks: Track[];
  currentTrack: Track | null;
  isPlaying: boolean;
  onSelectPlaylist: (playlistId: string) => void;
  onNavigateToLiked: () => void;
  onNavigateToDiscover?: () => void;
  onPlayTrack: (track: Track, contextTracks?: Track[]) => void;
  onLikeToggle: (track: Track) => void;
  onCreatePlaylist?: () => void;
  onAddToPlaylist?: (track: Track) => void;
  onPlayNext?: (track: Track) => void;
  onAddToQueue?: (track: Track) => void;
  storageWarning?: string;
}

export const LibraryView: React.FC<LibraryViewProps> = ({
  playlists,
  likedTracks,
  currentTrack,
  isPlaying,
  onSelectPlaylist,
  onNavigateToLiked,
  onNavigateToDiscover,
  onPlayTrack,
  onLikeToggle,
  onCreatePlaylist,
  onAddToPlaylist,
  onPlayNext,
  onAddToQueue,
  storageWarning
}) => {
  const [activeTab, setActiveTab] = useState<'playlists' | 'liked'>('playlists');

  return (
    <div className="space-y-6 pb-12 animate-fade-in">
      {/* Storage Warning Banner (if IndexedDB running in transient fallback) */}
      {storageWarning && (
        <div className="flex items-center gap-2.5 px-4 py-2.5 rounded-2xl bg-amber-950/20 border border-amber-500/30 text-amber-300 text-xs">
          <AlertCircle size={16} className="shrink-0 text-amber-400" />
          <span>{storageWarning}</span>
        </div>
      )}

      {/* ── Library Header & Controls ─────────────────────────────────── */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        {/* Navigation Tabs */}
        <div className="flex items-center gap-1.5 p-1 rounded-xl bg-arclune-surface/60 border border-arclune-border-strong w-fit">
          <button
            onClick={() => setActiveTab('playlists')}
            className={`px-4 py-2 rounded-lg text-xs font-medium transition-all ${
              activeTab === 'playlists'
                ? 'bg-arclune-crimson text-white font-semibold shadow-crimson-sm'
                : 'text-arclune-text-secondary hover:text-white'
            }`}
          >
            Playlists ({playlists.length})
          </button>
          <button
            onClick={() => setActiveTab('liked')}
            className={`px-4 py-2 rounded-lg text-xs font-medium transition-all ${
              activeTab === 'liked'
                ? 'bg-arclune-crimson text-white font-semibold shadow-crimson-sm'
                : 'text-arclune-text-secondary hover:text-white'
            }`}
          >
            Liked Songs ({likedTracks.length})
          </button>
        </div>

        {/* Action Button */}
        {activeTab === 'playlists' && onCreatePlaylist && (
          <Button
            variant="secondary"
            size="sm"
            icon={<Plus size={16} />}
            onClick={onCreatePlaylist}
          >
            New Playlist
          </Button>
        )}
      </div>

      {/* ── Tab Content: Playlists ───────────────────────────────────── */}
      {activeTab === 'playlists' && (
        <div className="grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-4 gap-4">
          {/* Quick Liked Songs Hero Card */}
          <div
            onClick={onNavigateToLiked}
            className="group relative flex flex-col justify-between p-5 rounded-2xl bg-gradient-to-br from-arclune-crimson to-arclune-crimson-deep border border-arclune-crimson/50 hover:border-arclune-crimson shadow-card cursor-pointer select-none transition-all duration-200 hover:-translate-y-1 hover:shadow-crimson-glow active:scale-[0.98]"
          >
            <div className="w-12 h-12 rounded-xl bg-white/20 backdrop-blur-md flex items-center justify-center text-white mb-6">
              <Heart size={24} className="fill-white" />
            </div>

            <div>
              <h3 className="text-lg font-bold text-white mb-1 leading-tight">
                Liked Songs
              </h3>
              <p className="text-xs text-white/80 font-medium">
                {likedTracks.length} {likedTracks.length === 1 ? 'favorite song' : 'favorite songs'}
              </p>
            </div>
          </div>

          {/* User & Curated Playlists */}
          {playlists.map((playlist) => (
            <TrackCard
              key={playlist.id}
              id={playlist.id}
              title={playlist.title}
              subtitle={`${playlist.trackCount} ${playlist.trackCount === 1 ? 'track' : 'tracks'}${
                playlist.description ? ` • ${playlist.description.slice(0, 36)}...` : ''
              }`}
              tracks={playlist.tracks}
              coverUrl={playlist.coverUrl}
              onClick={() => onSelectPlaylist(playlist.id)}
              onPlay={() => playlist.tracks.length > 0 && onPlayTrack(playlist.tracks[0], playlist.tracks)}
              badge={playlist.isCurated ? 'Developer Gift' : (playlist.isPinned ? 'Curated' : undefined)}
            />
          ))}

          {/* Quick Create Playlist Card */}
          {onCreatePlaylist && (
            <div
              role="button"
              tabIndex={0}
              aria-label="Create a new playlist"
              onClick={onCreatePlaylist}
              onKeyDown={(e) => {
                if (e.key === 'Enter' || e.key === ' ') {
                  e.preventDefault();
                  onCreatePlaylist();
                }
              }}
              className="group flex flex-col items-center justify-center p-6 rounded-2xl border-2 border-dashed border-white/10 hover:border-arclune-crimson/50 hover:bg-white/5 cursor-pointer select-none transition-all duration-200 text-center min-h-[160px] focus-visible:ring-2 focus-visible:ring-arclune-crimson outline-none"
            >
              <div className="w-10 h-10 rounded-full bg-white/5 group-hover:bg-arclune-crimson/20 text-arclune-text-muted group-hover:text-arclune-crimson-peak flex items-center justify-center mb-3 transition-colors">
                <Plus size={20} />
              </div>
              <h4 className="text-sm font-semibold text-white group-hover:text-arclune-crimson-peak transition-colors">
                New Playlist
              </h4>
              <p className="text-[11px] text-arclune-text-muted mt-1">
                Custom offline collection
              </p>
            </div>
          )}
        </div>
      )}

      {/* ── Tab Content: Liked Songs ─────────────────────────────────── */}
      {activeTab === 'liked' && (
        <div className="space-y-2">
          {likedTracks.length > 0 ? (
            likedTracks.map((track, idx) => (
              <TrackRow
                key={`${track.id}-${idx}`}
                track={track}
                index={idx}
                isActive={currentTrack?.id === track.id}
                isPlaying={isPlaying}
                onPlayToggle={(t) => onPlayTrack(t, likedTracks)}
                onLikeToggle={onLikeToggle}
                onAddToPlaylist={onAddToPlaylist}
                onPlayNext={onPlayNext}
                onAddToQueue={onAddToQueue}
              />
            ))
          ) : (
            <div className="flex flex-col items-center justify-center py-16 text-center space-y-3 rounded-2xl bg-white/5 border border-dashed border-white/10">
              <div className="w-12 h-12 rounded-full bg-arclune-crimson/10 text-arclune-crimson-peak flex items-center justify-center">
                <Heart size={22} />
              </div>
              <div>
                <h4 className="text-sm font-semibold text-white">No liked songs yet</h4>
                <p className="text-xs text-arclune-text-muted mt-0.5 max-w-sm">
                  Click the heart icon on any track in Search or Discover to save it to your local library.
                </p>
              </div>
              {onNavigateToDiscover && (
                <Button
                  variant="secondary"
                  size="sm"
                  icon={<Compass size={14} />}
                  onClick={onNavigateToDiscover}
                >
                  Explore Discover
                </Button>
              )}
            </div>
          )}
        </div>
      )}
    </div>
  );
};
