import React, { useState, useMemo } from 'react';
import { Play, Shuffle, Clock, ArrowLeft, MoreHorizontal, Music, Compass, Heart, Sparkles, RefreshCw, Plus, Check, ListPlus, Volume2 } from 'lucide-react';
import { Playlist, Track } from '../types';
import { PlaylistArtwork } from '../components/common/PlaylistArtwork';
import { Artwork } from '../components/common/Artwork';
import { Button } from '../components/common/Button';
import { TrackRow, formatDuration } from '../components/tracks/TrackRow';
import { PlaylistActionsModal } from '../components/playlists/PlaylistActionsModal';
import { recommendationEngine } from '../services/recommendation/RecommendationEngine';

export interface PlaylistDetailViewProps {
  playlist: Playlist;
  currentTrack: Track | null;
  isPlaying: boolean;
  onBack: () => void;
  onPlayTrack: (track: Track, contextTracks?: Track[]) => void;
  onPlayAll: (tracks: Track[]) => void;
  onShuffleAll: (tracks: Track[]) => void;
  onLikeToggle: (track: Track) => void;
  onUpdatePlaylist?: (id: string, updates: { title?: string; description?: string }) => Promise<any>;
  onDeletePlaylist?: (id: string) => Promise<any>;
  onRemoveTrack?: (playlistId: string, trackIndex: number) => Promise<any>;
  onAddToPlaylist?: (track: Track) => void;
  onAddTrackToCurrentPlaylist?: (track: Track) => Promise<any> | void;
  candidatePool?: Track[];
  onPlayNext?: (track: Track) => void;
  onAddToQueue?: (track: Track) => void;
  onNavigateToDiscover?: () => void;
}

export const PlaylistDetailView: React.FC<PlaylistDetailViewProps> = ({
  playlist,
  currentTrack,
  isPlaying,
  onBack,
  onPlayTrack,
  onPlayAll,
  onShuffleAll,
  onLikeToggle,
  onUpdatePlaylist,
  onDeletePlaylist,
  onRemoveTrack,
  onAddToPlaylist,
  onAddTrackToCurrentPlaylist,
  candidatePool = [],
  onPlayNext,
  onAddToQueue,
  onNavigateToDiscover
}) => {
  const [isActionsModalOpen, setIsActionsModalOpen] = useState(false);
  const [isRefreshing, setIsRefreshing] = useState(false);
  const [addedTrackIds, setAddedTrackIds] = useState<Set<string>>(new Set());
  const [refreshCounter, setRefreshCounter] = useState(0);

  const recommendedTracks = useMemo(() => {
    if (!candidatePool || candidatePool.length === 0 || !playlist.tracks || playlist.tracks.length === 0) {
      return [];
    }
    return recommendationEngine.generateRecommendations(
      playlist.tracks,
      candidatePool,
      6,
      refreshCounter > 0
    );
  }, [playlist.tracks, candidatePool, refreshCounter]);

  const handleRefreshRecommendations = () => {
    setIsRefreshing(true);
    setRefreshCounter(prev => prev + 1);
    setTimeout(() => {
      setIsRefreshing(false);
    }, 400);
  };

  const hasTracks = playlist.tracks && playlist.tracks.length > 0;

  return (
    <div className="space-y-8 pb-16 animate-fade-in">
      {/* ── Back Button & Actions ───────────────────────────────────── */}
      <div className="flex items-center justify-between">
        <button
          onClick={onBack}
          className="inline-flex items-center gap-2 text-xs font-medium text-arclune-text-secondary hover:text-white transition-colors py-1"
        >
          <ArrowLeft size={16} />
          <span>Back to Library</span>
        </button>

        {onUpdatePlaylist && onDeletePlaylist && (
          <button
            type="button"
            onClick={() => setIsActionsModalOpen(true)}
            aria-label="Playlist options"
            className="p-1.5 rounded-full text-arclune-text-muted hover:text-white hover:bg-white/5 transition-colors"
          >
            <MoreHorizontal size={18} />
          </button>
        )}
      </div>

      {/* ── Playlist Header Hero ────────────────────────────────────── */}
      <div className="flex flex-col sm:flex-row items-center sm:items-end gap-6 p-6 rounded-3xl bg-gradient-to-b from-arclune-surface/80 to-transparent border border-white/5">
        <PlaylistArtwork
          tracks={playlist.tracks}
          customCoverUrl={playlist.coverUrl}
          title={playlist.title}
          size={180}
          rounded="2xl"
          className="shrink-0 shadow-2xl"
        />

        <div className="flex flex-col text-center sm:text-left min-w-0">
          <span className="text-[11px] font-semibold uppercase tracking-wider text-arclune-crimson-peak mb-1">
            {playlist.subtitle || (playlist.isCurated ? 'A gift from the developer' : (playlist.isPinned ? 'Curated Playlist' : 'Personal Playlist'))}
          </span>
          <h1 className="text-3xl sm:text-4xl font-extrabold text-white tracking-tight leading-tight mb-2">
            {playlist.title}
          </h1>
          <p className="text-sm text-arclune-text-muted mb-4 max-w-xl leading-relaxed">
            {playlist.description || 'Custom playlist saved to your local browser library.'}
          </p>

          <div className="flex flex-wrap items-center justify-center sm:justify-start gap-4 text-xs text-arclune-text-secondary font-medium">
            <span>
              By <strong className="text-white">{playlist.isCurated ? 'The Developer' : (playlist.isPinned ? 'Arclune Editorial' : 'You (Local)')}</strong>
            </span>
            <span>•</span>
            <span>{playlist.tracks.length} {playlist.tracks.length === 1 ? 'song' : 'songs'}</span>
            <span>•</span>
            <span className="flex items-center gap-1 font-mono">
              <Clock size={13} />
              {formatDuration(playlist.durationMs)}
            </span>
          </div>
        </div>
      </div>

      {/* ── Action Buttons ───────────────────────────────────────────── */}
      {hasTracks ? (
        <div className="flex items-center gap-3 px-1">
          <Button
            variant="primary"
            size="md"
            icon={<Play size={18} className="fill-white" />}
            onClick={() => onPlayAll(playlist.tracks)}
          >
            Play All
          </Button>

          <Button
            variant="secondary"
            size="md"
            icon={<Shuffle size={16} />}
            onClick={() => onShuffleAll(playlist.tracks)}
          >
            Shuffle
          </Button>
        </div>
      ) : null}

      {/* ── Tracks List / Empty State ─────────────────────────────────── */}
      {hasTracks ? (
        <div className="space-y-1">
          {/* Table Column Headers */}
          <div className="flex items-center gap-3.5 px-4 py-2 text-xs font-semibold uppercase tracking-wider text-arclune-text-muted border-b border-white/5">
            <div className="w-6 text-center">#</div>
            <div className="w-11"></div>
            <div className="flex-1">Title</div>
            <div className="hidden md:block flex-1 max-w-xs">Album</div>
            <div className="w-6"></div>
            <div className="w-10 text-right font-mono">Time</div>
            <div className="w-6"></div>
          </div>

          {playlist.tracks.map((track, idx) => (
            <TrackRow
              key={`${track.id}-${idx}`}
              track={track}
              index={idx}
              isActive={currentTrack?.id === track.id}
              isPlaying={isPlaying}
              onPlayToggle={(t) => onPlayTrack(t, playlist.tracks)}
              onLikeToggle={onLikeToggle}
              onAddToPlaylist={onAddToPlaylist}
              onRemoveFromPlaylist={onRemoveTrack ? () => onRemoveTrack(playlist.id, idx) : undefined}
              onPlayNext={onPlayNext}
              onAddToQueue={onAddToQueue}
            />
          ))}
        </div>
      ) : (
        /* Polished Empty Playlist State */
        <div className="flex flex-col items-center justify-center p-12 text-center rounded-3xl bg-arclune-surface/30 border border-dashed border-white/10 space-y-4">
          <div className="w-14 h-14 rounded-2xl bg-white/5 flex items-center justify-center text-arclune-text-muted">
            {playlist.id === 'pl-liked' ? (
              <Heart size={28} className="text-arclune-crimson fill-arclune-crimson/20" />
            ) : (
              <Music size={28} />
            )}
          </div>
          <div className="space-y-1 max-w-sm">
            <h3 className="text-base font-bold text-white">
              {playlist.id === 'pl-liked' ? 'No liked songs yet' : 'This playlist is empty'}
            </h3>
            <p className="text-xs text-arclune-text-muted leading-relaxed">
              {playlist.id === 'pl-liked'
                ? 'Click the heart icon on any track in Search or Discover to save it to your local library.'
                : 'Find songs in Discover or Search and click the three dots on any track to add them here.'}
            </p>
          </div>
          {onNavigateToDiscover && (
            <Button
              variant="secondary"
              size="sm"
              icon={<Compass size={15} />}
              onClick={onNavigateToDiscover}
            >
              Explore Discover
            </Button>
          )}
        </div>
      )}

      {/* ── Recommended Songs Section ────────────────────────────── */}
      {recommendedTracks.length > 0 && (
        <div className="pt-8 border-t border-white/5 space-y-4">
          <div className="flex items-center justify-between">
            <div>
              <div className="flex items-center gap-2">
                <Sparkles size={16} className="text-arclune-crimson" />
                <h3 className="text-base font-bold text-white tracking-tight">Recommended Songs</h3>
              </div>
              <p className="text-xs text-arclune-text-muted mt-0.5">
                Based on the musical style, artists, and tempo in this playlist
              </p>
            </div>

            <button
              onClick={handleRefreshRecommendations}
              disabled={isRefreshing}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-full text-xs font-semibold bg-white/5 hover:bg-white/10 text-arclune-text-secondary hover:text-white border border-white/5 transition-all active:scale-95 disabled:opacity-50 cursor-pointer"
            >
              <RefreshCw size={12} className={isRefreshing ? 'animate-spin text-arclune-crimson' : ''} />
              <span>Refresh</span>
            </button>
          </div>

          <div className="space-y-1">
            {recommendedTracks.map((track, idx) => {
              const isCurrentPlaying = currentTrack?.id === track.id && isPlaying;
              const isAdded = addedTrackIds.has(track.id);

              return (
                <div
                  key={`rec-${track.id}-${idx}`}
                  className="group flex items-center gap-3.5 px-4 py-2.5 rounded-2xl hover:bg-white/5 transition-all duration-150 border border-transparent hover:border-arclune-border-strong/50"
                >
                  {/* Play button */}
                  <button
                    onClick={() => onPlayTrack(track)}
                    className="w-8 h-8 rounded-full bg-arclune-surface/80 group-hover:bg-arclune-crimson flex items-center justify-center text-arclune-text-muted group-hover:text-white transition-all shadow-sm shrink-0 cursor-pointer"
                    aria-label={`Play ${track.title}`}
                  >
                    {isCurrentPlaying ? (
                      <Volume2 size={15} className="text-arclune-crimson group-hover:text-white animate-pulse" />
                    ) : (
                      <Play size={13} className="fill-current ml-0.5" />
                    )}
                  </button>

                  {/* Artwork */}
                  <Artwork
                    src={track.artworkUrl}
                    title={track.title}
                    artist={track.artist}
                    size={40}
                    rounded="lg"
                  />

                  {/* Title & Artist */}
                  <div className="flex-1 min-w-0">
                    <h4 className="text-sm font-semibold text-arclune-text-primary group-hover:text-arclune-crimson-peak transition-colors truncate">
                      {track.title}
                    </h4>
                    <p className="text-xs text-arclune-text-muted truncate mt-0.5">
                      {track.artist} {track.album ? `• ${track.album}` : ''}
                    </p>
                  </div>

                  {/* Duration */}
                  <span className="hidden sm:block text-xs font-mono text-arclune-text-muted">
                    {formatDuration(track.durationMs || 0)}
                  </span>

                  {/* Quick Actions: Add to this playlist & Add to Queue */}
                  <div className="flex items-center gap-1.5 shrink-0">
                    {onAddTrackToCurrentPlaylist && (
                      <button
                        onClick={async () => {
                          await onAddTrackToCurrentPlaylist(track);
                          setAddedTrackIds(prev => new Set(prev).add(track.id));
                        }}
                        disabled={isAdded}
                        className={`inline-flex items-center gap-1 px-2.5 py-1 rounded-full text-xs font-semibold transition-all cursor-pointer ${
                          isAdded
                            ? 'bg-emerald-500/20 text-emerald-400 border border-emerald-500/30 cursor-default'
                            : 'bg-white/5 hover:bg-white/10 text-white border border-white/10 hover:border-white/20 active:scale-95'
                        }`}
                        title="Add to this playlist"
                      >
                        {isAdded ? (
                          <>
                            <Check size={12} />
                            <span>Added</span>
                          </>
                        ) : (
                          <>
                            <Plus size={12} />
                            <span>Add</span>
                          </>
                        )}
                      </button>
                    )}

                    {onAddToQueue && (
                      <button
                        onClick={() => onAddToQueue(track)}
                        className="p-1.5 rounded-full text-arclune-text-muted hover:text-white hover:bg-white/10 transition-colors cursor-pointer"
                        title="Add to queue"
                        aria-label={`Add ${track.title} to queue`}
                      >
                        <ListPlus size={15} />
                      </button>
                    )}
                  </div>
                </div>
              );
            })}
          </div>
        </div>
      )}

      {/* Playlist Edit/Delete Modal */}
      {onUpdatePlaylist && onDeletePlaylist && (
        <PlaylistActionsModal
          isOpen={isActionsModalOpen}
          playlist={playlist}
          onClose={() => setIsActionsModalOpen(false)}
          onUpdate={onUpdatePlaylist}
          onDelete={async (id) => {
            await onDeletePlaylist(id);
            onBack();
          }}
        />
      )}
    </div>
  );
};
