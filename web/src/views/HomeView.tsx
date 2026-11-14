import React from 'react';
import { Play, Sparkles, Music2 } from 'lucide-react';
import { Track, Playlist } from '../types';
import { SectionShelf } from '../components/tracks/SectionShelf';
import { TrackCard } from '../components/tracks/TrackCard';
import { TrackRow } from '../components/tracks/TrackRow';
import { Button } from '../components/common/Button';
import { EmptyState } from '../components/common/EmptyState';
import { WelcomeBanner } from '../components/common/WelcomeBanner';

export interface HomeViewProps {
  playlists: Playlist[];
  recentTracks: Track[];
  currentTrack: Track | null;
  isPlaying: boolean;
  showWelcome?: boolean;
  onDismissWelcome?: () => void;
  onStartSearch?: () => void;
  onExploreDiscover?: () => void;
  onPlayTrack: (track: Track, contextTracks?: Track[]) => void;
  onSelectPlaylist: (playlistId: string) => void;
  onLikeToggle: (track: Track) => void;
  isLiked?: (trackId: string) => boolean;
  onAddToPlaylist?: (track: Track) => void;
  onPlayNext?: (track: Track) => void;
  onAddToQueue?: (track: Track) => void;
}

export const HomeView: React.FC<HomeViewProps> = ({
  playlists,
  recentTracks,
  currentTrack,
  isPlaying,
  showWelcome = false,
  onDismissWelcome,
  onStartSearch,
  onExploreDiscover,
  onPlayTrack,
  onSelectPlaylist,
  onLikeToggle,
  isLiked,
  onAddToPlaylist,
  onPlayNext,
  onAddToQueue
}) => {
  const featuredPlaylist = playlists[0] || {
    id: 'featured',
    title: 'Atmospheric Showcase',
    description: 'Immersive soundscapes tuned for deep focus and late-night listening.',
    trackCount: recentTracks.length,
    durationMs: 0,
    tracks: recentTracks,
    isPinned: true
  };
  const fallbackShowcaseTrack = (featuredPlaylist.tracks && featuredPlaylist.tracks[0]) || recentTracks[0] || null;

  const hasFeaturedTracks = featuredPlaylist.tracks && featuredPlaylist.tracks.length > 0;

  return (
    <div className="space-y-8 pb-12 animate-fade-in">
      {/* ── Optional Dismissible First-Launch Welcome Guide ─────────────── */}
      {showWelcome && onDismissWelcome && (
        <WelcomeBanner
          onStartSearch={onStartSearch || (() => {})}
          onExploreDiscover={onExploreDiscover || (() => {})}
          onPlayShowcase={() => {
            if (fallbackShowcaseTrack) {
              onPlayTrack(fallbackShowcaseTrack, featuredPlaylist.tracks || recentTracks);
            }
          }}
          onDismiss={onDismissWelcome}
        />
      )}

      {/* ── Featured Hero Spotlight Banner ─────────────────────────────── */}
      <div className="relative overflow-hidden rounded-3xl bg-gradient-to-r from-arclune-crimson-deep/80 via-arclune-surface/90 to-arclune-bg-secondary p-6 md:p-8 border border-arclune-border shadow-card">
        {/* Ambient background glow */}
        <div className="absolute top-0 right-0 -mr-12 -mt-12 w-64 h-64 rounded-full bg-arclune-crimson/20 blur-3xl pointer-events-none" />

        <div className="relative z-10 max-w-xl">
          <div className="inline-flex items-center gap-2 px-3 py-1 rounded-full bg-arclune-crimson/20 border border-arclune-crimson/30 text-arclune-crimson-peak text-xs font-semibold uppercase tracking-wider mb-3">
            <Sparkles size={13} />
            <span>Editorial Highlight</span>
          </div>

          <h2 className="text-2xl md:text-3xl font-extrabold tracking-tight text-white mb-2 leading-tight">
            {featuredPlaylist.title}
          </h2>

          <p className="text-sm text-arclune-text-secondary mb-6 leading-relaxed">
            {featuredPlaylist.description}
          </p>

          <div className="flex items-center gap-3">
            {hasFeaturedTracks && (
              <Button
                variant="primary"
                size="md"
                icon={<Play size={16} className="fill-white" />}
                onClick={() => onPlayTrack(featuredPlaylist.tracks[0], featuredPlaylist.tracks)}
              >
                Play Spotlight
              </Button>
            )}
            <Button
              variant={hasFeaturedTracks ? 'secondary' : 'primary'}
              size="md"
              onClick={() => onSelectPlaylist(featuredPlaylist.id)}
            >
              View Playlist
            </Button>
          </div>
        </div>
      </div>

      {/* ── Quick Picks / Recent Listening Shelf ───────────────────────── */}
      <SectionShelf
        title="Recent Listening"
        subtitle="Continue right where you left off"
      >
        {recentTracks.length > 0 ? (
          <div className="grid grid-cols-1 lg:grid-cols-2 gap-2">
            {recentTracks.slice(0, 6).map((track, idx) => (
              <TrackRow
                key={track.id}
                track={{ ...track, isLiked: isLiked ? isLiked(track.id) : track.isLiked }}
                index={idx}
                isActive={currentTrack?.id === track.id}
                isPlaying={isPlaying}
                onPlayToggle={(t) => onPlayTrack(t, recentTracks)}
                onLikeToggle={onLikeToggle}
                onAddToPlaylist={onAddToPlaylist}
                onPlayNext={onPlayNext}
                onAddToQueue={onAddToQueue}
              />
            ))}
          </div>
        ) : (
          <EmptyState
            icon={Music2}
            title="No Recent Listening"
            description="Songs you play during this session will appear here for fast re-access."
            actionLabel={onExploreDiscover ? 'Discover Music' : undefined}
            onAction={onExploreDiscover}
          />
        )}
      </SectionShelf>

      {/* ── Featured Curated Playlists Shelf ──────────────────────────── */}
      {playlists.length > 0 && (
        <SectionShelf
          title="Atmospheric Playlists"
          subtitle="Soundscapes tuned for focus, night driving, and deep reverie"
        >
          <div className="grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-4 gap-4">
            {playlists.map((playlist) => (
              <TrackCard
                key={playlist.id}
                id={playlist.id}
                title={playlist.title}
                subtitle={`${playlist.trackCount} tracks • ${playlist.description ? playlist.description.slice(0, 48) : ''}...`}
                onClick={() => onSelectPlaylist(playlist.id)}
                onPlay={() => playlist.tracks.length > 0 && onPlayTrack(playlist.tracks[0], playlist.tracks)}
                badge={playlist.isCurated ? 'Developer Gift' : (playlist.isPinned ? 'Curated' : undefined)}
              />
            ))}
          </div>
        </SectionShelf>
      )}
    </div>
  );
};
