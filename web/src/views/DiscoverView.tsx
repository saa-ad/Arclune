import React, { useState, useEffect } from 'react';
import { Compass, Music, RefreshCw, Flame, Disc, Radio, X } from 'lucide-react';
import { Track, GenreCategory } from '../types';
import { DEMO_GENRES } from '../mock/demoData';
import { SectionShelf } from '../components/tracks/SectionShelf';
import { TrackRow } from '../components/tracks/TrackRow';
import { TrackRowSkeleton } from '../components/common/ShimmerSkeleton';
import { EmptyState } from '../components/common/EmptyState';
import { providerService } from '../services/api/ProviderService';

export interface DiscoverViewProps {
  fallbackTracks: Track[];
  currentTrack: Track | null;
  isPlaying: boolean;
  onPlayTrack: (track: Track, contextTracks?: Track[]) => void;
  onLikeToggle: (track: Track) => void;
  onSelectGenre?: (genre: GenreCategory) => void;
  isLiked?: (trackId: string) => boolean;
  onAddToPlaylist?: (track: Track) => void;
  onPlayNext?: (track: Track) => void;
  onAddToQueue?: (track: Track) => void;
}

export const DiscoverView: React.FC<DiscoverViewProps> = ({
  fallbackTracks,
  currentTrack,
  isPlaying,
  onPlayTrack,
  onLikeToggle,
  onSelectGenre,
  isLiked,
  onAddToPlaylist,
  onPlayNext,
  onAddToQueue
}) => {
  // Audius Trending
  const [trendingTracks, setTrendingTracks] = useState<Track[]>([]);
  const [isLoadingTrending, setIsLoadingTrending] = useState(true);
  const [isLiveTrending, setIsLiveTrending] = useState(false);

  // iTunes Top Charts
  const [chartTracks, setChartTracks] = useState<Track[]>([]);
  const [isLoadingCharts, setIsLoadingCharts] = useState(true);

  // Genre exploration
  const [selectedGenre, setSelectedGenre] = useState<GenreCategory | null>(null);
  const [genreTracks, setGenreTracks] = useState<Track[]>([]);
  const [isLoadingGenre, setIsLoadingGenre] = useState(false);

  // 1. Fetch live Audius trending tracks
  useEffect(() => {
    let isCancelled = false;
    const fetchTrending = async () => {
      setIsLoadingTrending(true);
      try {
        const live = await providerService.getTrending(6);
        if (!isCancelled && live.length > 0) {
          setTrendingTracks(live);
          setIsLiveTrending(true);
        } else if (!isCancelled) {
          setTrendingTracks(fallbackTracks.slice(0, 6));
          setIsLiveTrending(false);
        }
      } catch (err) {
        if (!isCancelled) {
          setTrendingTracks(fallbackTracks.slice(0, 6));
          setIsLiveTrending(false);
        }
      } finally {
        if (!isCancelled) setIsLoadingTrending(false);
      }
    };

    fetchTrending();
    return () => {
      isCancelled = true;
    };
  }, [fallbackTracks]);

  // 2. Fetch live Apple Music / iTunes Top Charts
  useEffect(() => {
    let isCancelled = false;
    const fetchCharts = async () => {
      setIsLoadingCharts(true);
      try {
        const liveCharts = await providerService.getTopCharts(6);
        if (!isCancelled) {
          setChartTracks(liveCharts);
        }
      } catch (err) {
        if (!isCancelled) {
          console.warn('[DiscoverView] iTunes charts fetch error:', err);
          setChartTracks([]);
        }
      } finally {
        if (!isCancelled) setIsLoadingCharts(false);
      }
    };

    fetchCharts();
    return () => {
      isCancelled = true;
    };
  }, []);

  // 3. Handle Genre Selection and Exploration
  const handleGenreClick = async (genre: GenreCategory) => {
    if (selectedGenre?.id === genre.id) {
      setSelectedGenre(null);
      setGenreTracks([]);
      return;
    }

    setSelectedGenre(genre);
    setIsLoadingGenre(true);
    onSelectGenre?.(genre);

    try {
      // Map category name to Audius genre or search query
      const genreName = genre.name;
      const results = await providerService.getTrending(8, genreName);
      setGenreTracks(results.length > 0 ? results : fallbackTracks.slice(0, 6));
    } catch (err) {
      console.warn('[DiscoverView] Failed to fetch genre tracks:', err);
      setGenreTracks(fallbackTracks.slice(0, 6));
    } finally {
      setIsLoadingGenre(false);
    }
  };

  return (
    <div className="space-y-10 pb-16 animate-fade-in max-w-6xl">
      {/* ── Header Intro ────────────────────────────────────────────── */}
      <div className="flex flex-col">
        <div className="inline-flex items-center gap-2 text-xs font-semibold tracking-wider text-arclune-crimson-peak uppercase mb-1">
          <Compass size={15} />
          <span>Curated Catalog & Live Feeds</span>
        </div>
        <h2 className="text-3xl font-extrabold text-arclune-text-primary tracking-tight">
          Explore Soundscapes & Charts
        </h2>
        <p className="text-sm text-arclune-text-muted mt-1 max-w-2xl">
          Discover community trends from decentralized networks, chart-topping previews, and immersive atmospheric showcases.
        </p>
      </div>

      {/* ── Genre Categories Grid ───────────────────────────────────── */}
      <div className="space-y-3">
        <div className="flex items-center justify-between">
          <span className="text-xs font-semibold tracking-wider uppercase text-arclune-text-muted">
            Genre Worlds
          </span>
          {selectedGenre && (
            <button
              onClick={() => {
                setSelectedGenre(null);
                setGenreTracks([]);
              }}
              className="inline-flex items-center gap-1 text-xs text-arclune-crimson-peak hover:underline"
            >
              <X size={12} />
              <span>Clear filter ({selectedGenre.name})</span>
            </button>
          )}
        </div>

        <div className="grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-6 gap-3">
          {DEMO_GENRES.map((genre) => {
            const isSelected = selectedGenre?.id === genre.id;
            return (
              <div
                key={genre.id}
                role="button"
                tabIndex={0}
                aria-label={`Explore ${genre.name} soundscape`}
                onClick={() => handleGenreClick(genre)}
                onKeyDown={(e) => {
                  if (e.key === 'Enter' || e.key === ' ') {
                    e.preventDefault();
                    handleGenreClick(genre);
                  }
                }}
                className={`group relative h-28 rounded-2xl p-4 bg-gradient-to-br ${genre.gradient} border ${
                  isSelected
                    ? 'border-arclune-crimson ring-2 ring-arclune-crimson/50 shadow-crimson-sm'
                    : 'border-arclune-border-strong/70 hover:border-arclune-crimson/50'
                } shadow-card cursor-pointer select-none transition-all duration-200 hover:-translate-y-1 active:scale-95 flex flex-col justify-between focus-visible:ring-2 focus-visible:ring-arclune-crimson outline-none`}
              >
                <div className="w-8 h-8 rounded-lg bg-white/10 flex items-center justify-center text-white/80 group-hover:text-arclune-crimson-peak transition-colors">
                  <Music size={16} />
                </div>

                <div className="flex items-center justify-between">
                  <span className="text-sm font-bold text-white leading-tight drop-shadow-sm group-hover:text-arclune-crimson-peak transition-colors">
                    {genre.name}
                  </span>
                  {isSelected && (
                    <span className="w-2 h-2 rounded-full bg-arclune-crimson animate-ping" />
                  )}
                </div>
              </div>
            );
          })}
        </div>
      </div>

      {/* ── Genre Explorations (when a genre is selected) ─────────────── */}
      {selectedGenre && (
        <SectionShelf
          title={`${selectedGenre.name} Showcase`}
          subtitle={`Curated tracks and trending releases matching the ${selectedGenre.name} soundscape`}
        >
          {isLoadingGenre ? (
            <div className="space-y-2">
              <div className="flex items-center gap-2 text-xs text-arclune-text-muted px-2 mb-2">
                <RefreshCw size={13} className="animate-spin text-arclune-crimson" />
                <span>Loading {selectedGenre.name} tracks...</span>
              </div>
              {Array.from({ length: 4 }).map((_, idx) => (
                <TrackRowSkeleton key={idx} />
              ))}
            </div>
          ) : genreTracks.length > 0 ? (
            <div className="grid grid-cols-1 lg:grid-cols-2 gap-2">
              {genreTracks.map((track, idx) => (
                <TrackRow
                  key={`${track.id}-${idx}`}
                  track={{ ...track, isLiked: isLiked ? isLiked(track.id) : track.isLiked }}
                  index={idx}
                  isActive={currentTrack?.id === track.id}
                  isPlaying={isPlaying}
                  onPlayToggle={(t) => onPlayTrack(t, genreTracks)}
                  onLikeToggle={onLikeToggle}
                  onAddToPlaylist={onAddToPlaylist}
                  onPlayNext={onPlayNext}
                  onAddToQueue={onAddToQueue}
                />
              ))}
            </div>
          ) : (
            <EmptyState
              icon={Music}
              title={`No tracks found for ${selectedGenre.name}`}
              description="None of the music providers returned tracks for this genre. Try selecting another soundscape."
              actionLabel="Clear Filter"
              onAction={() => {
                setSelectedGenre(null);
                setGenreTracks([]);
              }}
            />
          )}
        </SectionShelf>
      )}

      {/* ── Section 1: Audius Trending Waves ─────────────────────────── */}
      <SectionShelf
        title={
          <div className="flex items-center gap-2">
            <Flame size={18} className="text-arclune-crimson" />
            <span>Trending Waves ({isLiveTrending ? 'Live from Audius' : 'Audius Community'})</span>
          </div>
        }
        subtitle={
          isLiveTrending
            ? 'Real-time community favorites streamed directly from decentralized Audius discovery nodes'
            : 'Community favorites from Audius discovery catalog'
        }
      >
        {isLoadingTrending ? (
          <div className="space-y-2">
            <div className="flex items-center gap-2 text-xs text-arclune-text-muted px-2 mb-2">
              <RefreshCw size={13} className="animate-spin text-arclune-crimson" />
              <span>Fetching live community charts...</span>
            </div>
            {Array.from({ length: 4 }).map((_, idx) => (
              <TrackRowSkeleton key={idx} />
            ))}
          </div>
        ) : (
          <div className="grid grid-cols-1 lg:grid-cols-2 gap-2">
            {trendingTracks.map((track, idx) => (
              <TrackRow
                key={`${track.id}-${idx}`}
                track={{ ...track, isLiked: isLiked ? isLiked(track.id) : track.isLiked }}
                index={idx}
                isActive={currentTrack?.id === track.id}
                isPlaying={isPlaying}
                onPlayToggle={(t) => onPlayTrack(t, trendingTracks)}
                onLikeToggle={onLikeToggle}
                onAddToPlaylist={onAddToPlaylist}
                onPlayNext={onPlayNext}
                onAddToQueue={onAddToQueue}
              />
            ))}
          </div>
        )}
      </SectionShelf>

      {/* ── Section 2: iTunes Global Chart Previews ──────────────────── */}
      {chartTracks.length > 0 && (
        <SectionShelf
          title={
            <div className="flex items-center gap-2">
              <Disc size={18} className="text-arclune-crimson" />
              <span>Top Chart Hits (Apple Music / iTunes Previews)</span>
            </div>
          }
          subtitle="Top songs and global releases with high-fidelity 30-second previews"
        >
          {isLoadingCharts ? (
            <div className="space-y-2">
              {Array.from({ length: 4 }).map((_, idx) => (
                <TrackRowSkeleton key={idx} />
              ))}
            </div>
          ) : (
            <div className="grid grid-cols-1 lg:grid-cols-2 gap-2">
              {chartTracks.map((track, idx) => (
                <TrackRow
                  key={`${track.id}-${idx}`}
                  track={{ ...track, isLiked: isLiked ? isLiked(track.id) : track.isLiked }}
                  index={idx}
                  isActive={currentTrack?.id === track.id}
                  isPlaying={isPlaying}
                  onPlayToggle={(t) => onPlayTrack(t, chartTracks)}
                  onLikeToggle={onLikeToggle}
                  onAddToPlaylist={onAddToPlaylist}
                  onPlayNext={onPlayNext}
                  onAddToQueue={onAddToQueue}
                />
              ))}
            </div>
          )}
        </SectionShelf>
      )}

      {/* ── Section 3: Curated Atmospheric Showcase ─────────────────── */}
      <SectionShelf
        title={
          <div className="flex items-center gap-2">
            <Radio size={18} className="text-arclune-crimson" />
            <span>Atmospheric Soundscapes (Editorial Showcase)</span>
          </div>
        }
        subtitle="Specially mastered demonstration recordings for deep work and late-night listening"
      >
        <div className="grid grid-cols-1 lg:grid-cols-2 gap-2">
          {fallbackTracks.map((track, idx) => (
            <TrackRow
              key={`${track.id}-${idx}`}
              track={{ ...track, isLiked: isLiked ? isLiked(track.id) : track.isLiked }}
              index={idx}
              isActive={currentTrack?.id === track.id}
              isPlaying={isPlaying}
              onPlayToggle={(t) => onPlayTrack(t, fallbackTracks)}
              onLikeToggle={onLikeToggle}
              onAddToPlaylist={onAddToPlaylist}
              onPlayNext={onPlayNext}
              onAddToQueue={onAddToQueue}
            />
          ))}
        </div>
      </SectionShelf>
    </div>
  );
};
