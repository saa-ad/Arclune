import React, { useState, useEffect, useRef, useTransition, useMemo } from 'react';
import {
  Search as SearchIcon,
  X,
  Music2,
  AlertCircle,
  RefreshCw,
  CheckCircle2,
  SlidersHorizontal,
  Clock,
  ArrowUpDown
} from 'lucide-react';
import { Track } from '../types';
import { Badge } from '../components/common/Badge';
import { TrackRow } from '../components/tracks/TrackRow';
import { EmptyState } from '../components/common/EmptyState';
import { TrackRowSkeleton } from '../components/common/ShimmerSkeleton';
import { providerService } from '../services/api/ProviderService';
import { ProviderStatus } from '../services/api/ApiTypes';

export type DurationFilter = 'all' | 'short' | 'medium' | 'long';
export type SortOption = 'relevance' | 'title-asc' | 'artist-asc' | 'duration-asc' | 'duration-desc';

export interface SearchViewProps {
  currentTrack: Track | null;
  isPlaying: boolean;
  onPlayTrack: (track: Track, contextTracks?: Track[]) => void;
  onLikeToggle: (track: Track) => void;
  initialQuery?: string;
  isLiked?: (trackId: string) => boolean;
  onAddToPlaylist?: (track: Track) => void;
  onPlayNext?: (track: Track) => void;
  onAddToQueue?: (track: Track) => void;
}

export const SearchView: React.FC<SearchViewProps> = ({
  currentTrack,
  isPlaying,
  onPlayTrack,
  onLikeToggle,
  initialQuery = '',
  isLiked,
  onAddToPlaylist,
  onPlayNext,
  onAddToQueue
}) => {
  const [query, setQuery] = useState(initialQuery);
  const [selectedProvider, setSelectedProvider] = useState<string>('all');
  const [durationFilter, setDurationFilter] = useState<DurationFilter>('all');
  const [sortBy, setSortBy] = useState<SortOption>('relevance');
  const [results, setResults] = useState<Track[]>([]);
  const [isLoading, setIsLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [retryCount, setRetryCount] = useState(0);
  const [providerStatuses, setProviderStatuses] = useState<Record<string, ProviderStatus>>({});
  const [, startTransition] = useTransition();

  // AbortController reference to cancel stale in-flight requests
  const abortControllerRef = useRef<AbortController | null>(null);

  const providers = [
    { id: 'all', label: 'All Providers' },
    { id: 'jiosaavn', label: 'JioSaavn' },
    { id: 'audius', label: 'Audius' },
    { id: 'jamendo', label: 'Jamendo' },
    { id: 'internet_archive', label: 'Internet Archive' },
    { id: 'musopen', label: 'Musopen' },
    { id: 'kugou', label: 'KuGou' },
    { id: 'netease', label: 'NetEase' },
    { id: 'itunes', label: 'iTunes' }
  ];

  // Debounced search effect with request cancellation
  useEffect(() => {
    const trimmed = query.trim();

    // Cancel any ongoing network request
    if (abortControllerRef.current) {
      abortControllerRef.current.abort();
      abortControllerRef.current = null;
    }

    if (!trimmed) {
      setResults([]);
      setIsLoading(false);
      setError(null);
      setProviderStatuses({});
      return;
    }

    const controller = new AbortController();
    abortControllerRef.current = controller;

    setIsLoading(true);
    setError(null);

    const timer = setTimeout(async () => {
      try {
        const response = await providerService.searchAll(trimmed, {
          providerFilter: selectedProvider,
          limitPerProvider: selectedProvider === 'all' ? 12 : 30,
          signal: controller.signal
        });

        // Ensure we only update state if this request hasn't been superseded
        if (!controller.signal.aborted) {
          startTransition(() => {
            setResults(response.tracks);
            setProviderStatuses(response.providerStatuses);
            setIsLoading(false);
          });
        }
      } catch (err: any) {
        if (err.name === 'AbortError') return;

        console.error('[SearchView] Search failed:', err);
        if (!controller.signal.aborted) {
          setError(err.message || 'Failed to search music providers');
          setIsLoading(false);
        }
      }
    }, 350);

    return () => {
      clearTimeout(timer);
      controller.abort();
    };
  }, [query, selectedProvider, retryCount]);

  // Client-side filtering & sorting of fetched results
  const filteredResults = useMemo(() => {
    let list = [...results];

    // 1. Duration Filter
    if (durationFilter === 'short') {
      list = list.filter((t) => t.durationMs > 0 && t.durationMs < 180000); // < 3 min
    } else if (durationFilter === 'medium') {
      list = list.filter((t) => t.durationMs >= 180000 && t.durationMs <= 300000); // 3-5 min
    } else if (durationFilter === 'long') {
      list = list.filter((t) => t.durationMs > 300000); // > 5 min
    }

    // 2. Sorting
    if (sortBy === 'title-asc') {
      list.sort((a, b) => a.title.localeCompare(b.title));
    } else if (sortBy === 'artist-asc') {
      list.sort((a, b) => a.artist.localeCompare(b.artist));
    } else if (sortBy === 'duration-asc') {
      list.sort((a, b) => a.durationMs - b.durationMs);
    } else if (sortBy === 'duration-desc') {
      list.sort((a, b) => b.durationMs - a.durationMs);
    }

    return list;
  }, [results, durationFilter, sortBy]);

  const quickPicks = ['Coldplay', 'Arijit Singh', 'Pasoori', 'Electronic Ambient', 'Taare'];
  const genreTags = ['Rock', 'Electronic', 'Pop', 'Acoustic', 'Ambient', 'Classical'];

  return (
    <div className="space-y-6 pb-12 animate-fade-in max-w-5xl">
      {/* ── Search Input Field ────────────────────────────────────────── */}
      <div className="relative w-full">
        <SearchIcon
          size={20}
          className={`absolute left-4 top-1/2 -translate-y-1/2 transition-colors pointer-events-none ${
            isLoading ? 'text-arclune-crimson animate-pulse' : 'text-arclune-text-muted'
          }`}
        />
        <input
          type="text"
          value={query}
          onChange={(e) => setQuery(e.target.value)}
          placeholder="Search songs, artists, or albums across JioSaavn, Audius, iTunes... (Press / to focus)"
          autoFocus
          className="w-full h-14 pl-12 pr-12 rounded-2xl bg-arclune-surface/80 border border-arclune-border-strong text-arclune-text-primary text-base placeholder:text-arclune-text-muted focus:border-arclune-crimson focus:ring-2 focus:ring-arclune-crimson/30 outline-none transition-all shadow-card"
        />
        {query && (
          <button
            onClick={() => setQuery('')}
            aria-label="Clear search"
            className="absolute right-4 top-1/2 -translate-y-1/2 p-1 rounded-full text-arclune-text-muted hover:text-white transition-colors"
          >
            <X size={18} />
          </button>
        )}
      </div>

      {/* ── Filter Chips: Providers ───────────────────────────────────── */}
      <div className="flex flex-wrap items-center justify-between gap-3 pt-1">
        <div className="flex flex-wrap items-center gap-2">
          <span className="text-xs font-semibold uppercase tracking-wider text-arclune-text-muted mr-1">
            Source:
          </span>
          {providers.map((p) => (
            <Badge
              key={p.id}
              active={selectedProvider === p.id}
              onClick={() => setSelectedProvider(p.id)}
              variant={selectedProvider === p.id ? 'crimson' : 'surface'}
              size="md"
            >
              {p.label}
            </Badge>
          ))}
        </div>

        {/* Quick Genre Suggestions when query is active or empty */}
        <div className="hidden sm:flex items-center gap-1.5 text-xs text-arclune-text-muted">
          <span>Explore:</span>
          {genreTags.map((tag) => (
            <button
              key={tag}
              onClick={() => setQuery(tag)}
              className="px-2 py-0.5 rounded-md bg-white/5 hover:bg-white/10 text-arclune-text-secondary hover:text-white transition-colors"
            >
              {tag}
            </button>
          ))}
        </div>
      </div>

      {/* ── Refine Results: Filter & Sort Bar (When results exist) ──────── */}
      {results.length > 0 && !isLoading && (
        <div className="flex flex-wrap items-center justify-between gap-3 p-3 rounded-xl bg-arclune-surface/60 border border-arclune-border-strong/70 text-xs">
          {/* Duration Filters */}
          <div className="flex items-center gap-1.5">
            <Clock size={13} className="text-arclune-crimson mr-1" />
            <span className="font-semibold text-arclune-text-secondary">Duration:</span>
            {(['all', 'short', 'medium', 'long'] as DurationFilter[]).map((dur) => (
              <button
                key={dur}
                onClick={() => setDurationFilter(dur)}
                className={`px-2.5 py-1 rounded-lg text-xs font-medium transition-colors ${
                  durationFilter === dur
                    ? 'bg-arclune-crimson text-white font-semibold shadow-crimson-sm'
                    : 'text-arclune-text-muted hover:text-white bg-white/5'
                }`}
              >
                {dur === 'all'
                  ? 'All'
                  : dur === 'short'
                  ? '< 3m'
                  : dur === 'medium'
                  ? '3-5m'
                  : '> 5m'}
              </button>
            ))}
          </div>

          {/* Sort By Dropdown */}
          <div className="flex items-center gap-2">
            <ArrowUpDown size={13} className="text-arclune-crimson" />
            <span className="font-semibold text-arclune-text-secondary">Sort:</span>
            <select
              value={sortBy}
              onChange={(e) => setSortBy(e.target.value as SortOption)}
              className="bg-arclune-bg-secondary border border-arclune-border-strong rounded-lg px-2.5 py-1 text-arclune-text-primary text-xs outline-none focus:border-arclune-crimson cursor-pointer"
            >
              <option value="relevance">Relevance</option>
              <option value="title-asc">Title (A-Z)</option>
              <option value="artist-asc">Artist (A-Z)</option>
              <option value="duration-asc">Duration (Shortest)</option>
              <option value="duration-desc">Duration (Longest)</option>
            </select>
          </div>
        </div>
      )}

      {/* ── Provider Status Diagnostics Bar ──────────────────────────── */}
      {query.trim() !== '' && Object.keys(providerStatuses).length > 0 && !isLoading && (
        <div className="flex flex-wrap items-center gap-3 p-3 rounded-xl bg-arclune-surface/40 border border-arclune-border-strong/60 text-xs">
          <span className="font-semibold text-arclune-text-secondary">Providers:</span>
          {Object.values(providerStatuses).map((status) => (
            <div
              key={status.providerId}
              className={`inline-flex items-center gap-1.5 px-2.5 py-1 rounded-lg ${
                status.success
                  ? 'bg-emerald-500/10 text-emerald-400 border border-emerald-500/20'
                  : 'bg-amber-500/10 text-amber-300 border border-amber-500/20'
              }`}
            >
              {status.success ? (
                <CheckCircle2 size={13} className="shrink-0" />
              ) : (
                <AlertCircle size={13} className="shrink-0" />
              )}
              <span>
                <strong>{status.providerName}:</strong>{' '}
                {status.success ? `${status.count} tracks (${status.durationMs}ms)` : 'Offline / Error'}
              </span>
            </div>
          ))}
        </div>
      )}

      {/* ── Search Results Area ──────────────────────────────────────── */}
      <div className="mt-4">
        {query.trim() === '' ? (
          /* Empty Search Prompt + Quick Suggestions */
          <div className="text-center py-12 space-y-4">
            <div className="w-16 h-16 rounded-2xl bg-white/5 border border-white/5 flex items-center justify-center mx-auto text-arclune-crimson-peak shadow-crimson-sm">
              <SearchIcon size={28} />
            </div>
            <div>
              <h3 className="text-lg font-semibold text-arclune-text-primary">
                Unified Music Discovery
              </h3>
              <p className="text-sm text-arclune-text-muted max-w-md mx-auto mt-1">
                Simultaneously search JioSaavn catalog, Audius decentralized tracks, and iTunes previews with isolated error protection.
              </p>
            </div>

            <div className="pt-2">
              <span className="text-xs uppercase font-semibold tracking-wider text-arclune-text-muted block mb-2.5">
                Popular Searches
              </span>
              <div className="flex flex-wrap justify-center gap-2">
                {quickPicks.map((pick) => (
                  <button
                    key={pick}
                    onClick={() => setQuery(pick)}
                    className="text-xs px-3.5 py-1.5 rounded-full bg-arclune-surface hover:bg-arclune-card border border-arclune-border-strong text-arclune-text-secondary hover:text-white transition-all active:scale-95"
                  >
                    {pick}
                  </button>
                ))}
              </div>
            </div>
          </div>
        ) : isLoading ? (
          /* Shimmer Loading State */
          <div className="space-y-2">
            <div className="flex items-center gap-2 text-xs text-arclune-text-muted px-2 mb-2">
              <RefreshCw size={14} className="animate-spin text-arclune-crimson" />
              <span>Querying providers concurrently...</span>
            </div>
            {Array.from({ length: 6 }).map((_, idx) => (
              <TrackRowSkeleton key={idx} />
            ))}
          </div>
        ) : error ? (
          /* Error State */
          <div className="p-6 rounded-2xl bg-rose-950/20 border border-rose-500/30 text-center space-y-3 max-w-lg mx-auto">
            <AlertCircle size={28} className="text-rose-400 mx-auto" />
            <h4 className="text-sm font-semibold text-rose-200">Search Encountered an Error</h4>
            <p className="text-xs text-rose-300/80">{error}</p>
            <button
              onClick={() => setRetryCount((c) => c + 1)}
              className="inline-flex items-center gap-1.5 px-3.5 py-1.5 rounded-lg text-xs bg-rose-500/20 hover:bg-rose-500/30 text-rose-200 font-medium transition-colors"
            >
              <RefreshCw size={13} />
              <span>Retry Search</span>
            </button>
          </div>
        ) : filteredResults.length > 0 ? (
          /* Matched Results List */
          <div className="space-y-3">
            <div className="flex items-center justify-between text-xs text-arclune-text-muted px-2">
              <span>
                Showing {filteredResults.length} {filteredResults.length !== results.length ? `of ${results.length}` : ''} tracks for "{query}"
              </span>
              <span>Click any track to play</span>
            </div>

            <div className="space-y-1">
              {filteredResults.map((track, idx) => (
                <TrackRow
                  key={`${track.id}-${idx}`}
                  track={{ ...track, isLiked: isLiked ? isLiked(track.id) : track.isLiked }}
                  index={idx}
                  isActive={currentTrack?.id === track.id}
                  isPlaying={isPlaying}
                  onPlayToggle={(t) => onPlayTrack(t, filteredResults)}
                  onLikeToggle={onLikeToggle}
                  onAddToPlaylist={onAddToPlaylist}
                  onPlayNext={onPlayNext}
                  onAddToQueue={onAddToQueue}
                />
              ))}
            </div>
          </div>
        ) : results.length > 0 ? (
          /* Results exist but filtered out by duration */
          <EmptyState
            icon={SlidersHorizontal}
            title="No tracks match active filters"
            description={`Found ${results.length} tracks for "${query}", but none match duration filter (${durationFilter}).`}
            actionLabel="Reset Duration Filter"
            onAction={() => setDurationFilter('all')}
          />
        ) : (
          /* No Matches Found */
          <EmptyState
            icon={Music2}
            title={`No results found for "${query}"`}
            description="None of the active music providers returned matching tracks. Try searching for a different keyword or relaxing the provider filter."
            actionLabel="Clear Search"
            onAction={() => setQuery('')}
          />
        )}
      </div>
    </div>
  );
};
