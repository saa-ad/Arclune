import React, { useState, useEffect } from 'react';
import { X, Check, Plus, ListMusic, Loader2 } from 'lucide-react';
import { Track, Playlist } from '../../types';
import { Artwork } from '../common/Artwork';
import { PlaylistArtwork } from '../common/PlaylistArtwork';

export interface AddToPlaylistModalProps {
  isOpen: boolean;
  track: Track | null;
  playlists: Playlist[];
  onClose: () => void;
  onAddToPlaylist: (playlistId: string, track: Track) => Promise<void>;
  onCreateAndAdd: (title: string, track: Track) => Promise<void>;
}

export const AddToPlaylistModal: React.FC<AddToPlaylistModalProps> = ({
  isOpen,
  track,
  playlists,
  onClose,
  onAddToPlaylist,
  onCreateAndAdd
}) => {
  const [showNewInput, setShowNewInput] = useState(false);
  const [newTitle, setNewTitle] = useState('');
  const [addedPlaylists, setAddedPlaylists] = useState<Set<string>>(new Set());
  const [addingToId, setAddingToId] = useState<string | null>(null);
  const [isCreating, setIsCreating] = useState(false);

  // Reset added state and form whenever the modal opens or a different track is targeted
  useEffect(() => {
    if (isOpen) {
      setAddedPlaylists(new Set());
      setShowNewInput(false);
      setNewTitle('');
      setAddingToId(null);
      setIsCreating(false);
    }
  }, [isOpen, track?.id]);

  useEffect(() => {
    if (!isOpen) return;
    const handleKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose();
    };
    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, [isOpen, onClose]);

  if (!isOpen || !track) return null;

  const handleSelectPlaylist = async (playlist: Playlist) => {
    if (addedPlaylists.has(playlist.id) || addingToId !== null) return;
    try {
      setAddingToId(playlist.id);
      await onAddToPlaylist(playlist.id, track);
      setAddedPlaylists(prev => new Set([...prev, playlist.id]));
    } finally {
      setAddingToId(null);
    }
  };

  const handleCreateNew = async (e: React.FormEvent) => {
    e.preventDefault();
    const trimmed = newTitle.trim();
    if (!trimmed || isCreating) return;
    try {
      setIsCreating(true);
      await onCreateAndAdd(trimmed, track);
      setNewTitle('');
      setShowNewInput(false);
    } finally {
      setIsCreating(false);
    }
  };

  return (
    <div
      className="fixed inset-0 z-[60] flex items-center justify-center p-4 bg-black/70 backdrop-blur-md animate-fade-in select-none"
      onClick={onClose}
    >
      <div
        role="dialog"
        aria-modal="true"
        aria-labelledby="add-to-playlist-title"
        className="w-full max-w-sm bg-arclune-bg-secondary border border-arclune-border-strong rounded-3xl p-5 shadow-2xl animate-scale-up"
        onClick={(e) => e.stopPropagation()}
      >
        {/* Header */}
        <div className="flex items-center justify-between pb-3 border-b border-white/5 mb-4">
          <div className="flex items-center gap-2">
            <ListMusic size={18} className="text-arclune-crimson-peak" />
            <h3 id="add-to-playlist-title" className="text-sm font-bold text-white">Add to Playlist</h3>
          </div>
          <button
            onClick={onClose}
            aria-label="Close dialog"
            className="p-1 rounded-full text-arclune-text-muted hover:text-white transition-colors focus-visible:ring-2 focus-visible:ring-arclune-crimson outline-none"
          >
            <X size={16} />
          </button>
        </div>

        {/* Selected Track Preview */}
        <div className="flex items-center gap-3 p-2.5 rounded-2xl bg-white/5 border border-white/5 mb-4">
          <Artwork
            src={track.artworkUrl}
            title={track.title}
            artist={track.artist}
            size={40}
            rounded="md"
          />
          <div className="flex-1 min-w-0">
            <h4 className="text-xs font-semibold text-white truncate">{track.title}</h4>
            <p className="text-[11px] text-arclune-text-muted truncate mt-0.5">{track.artist}</p>
          </div>
        </div>

        {/* Playlists List */}
        <div className="max-h-56 overflow-y-auto space-y-1 mb-4 pr-1">
          {playlists.length === 0 ? (
            <p className="text-xs text-arclune-text-muted italic py-3 text-center">
              No playlists found. Create your first playlist below.
            </p>
          ) : (
            playlists.map((pl) => {
              const alreadyHasTrack = pl.tracks.some(t => t.id === track.id) || addedPlaylists.has(pl.id);
              const isCurrentlyAdding = addingToId === pl.id;

              return (
                <div
                  key={pl.id}
                  onClick={() => !alreadyHasTrack && !isCurrentlyAdding && handleSelectPlaylist(pl)}
                  className={`flex items-center justify-between p-2.5 rounded-xl transition-all ${
                    alreadyHasTrack
                      ? 'bg-arclune-crimson/10 border border-arclune-crimson/30 text-arclune-crimson-peak cursor-default'
                      : isCurrentlyAdding
                      ? 'bg-white/5 border border-white/10 opacity-70 cursor-wait'
                      : 'hover:bg-white/5 border border-transparent hover:border-arclune-border-strong text-white cursor-pointer active:scale-[0.99]'
                  }`}
                >
                  <div className="flex items-center gap-2.5 min-w-0">
                    <PlaylistArtwork
                      tracks={pl.tracks}
                      customCoverUrl={pl.coverUrl}
                      title={pl.title}
                      size={32}
                      rounded="md"
                      className="shrink-0"
                    />
                    <div className="min-w-0">
                      <h5 className="text-xs font-medium truncate">{pl.title}</h5>
                      <span className="text-[10px] text-arclune-text-muted">{pl.trackCount} {pl.trackCount === 1 ? 'song' : 'songs'}</span>
                    </div>
                  </div>

                  <div className="shrink-0 ml-2">
                    {isCurrentlyAdding ? (
                      <Loader2 size={15} className="animate-spin text-arclune-crimson" />
                    ) : alreadyHasTrack ? (
                      <span className="inline-flex items-center gap-1 text-[11px] font-semibold text-arclune-crimson-peak">
                        <Check size={14} />
                        <span>Added</span>
                      </span>
                    ) : (
                      <span className="text-[11px] font-medium text-arclune-text-muted hover:text-white">
                        + Add
                      </span>
                    )}
                  </div>
                </div>
              );
            })
          )}
        </div>

        {/* New Playlist input or trigger */}
        {!showNewInput ? (
          <button
            type="button"
            onClick={() => setShowNewInput(true)}
            className="w-full flex items-center justify-center gap-2 py-2 rounded-xl text-xs font-semibold text-arclune-crimson-peak hover:bg-arclune-crimson/10 border border-dashed border-arclune-crimson/30 transition-all"
          >
            <Plus size={14} />
            <span>New Playlist</span>
          </button>
        ) : (
          <form onSubmit={handleCreateNew} className="flex gap-2">
            <input
              type="text"
              value={newTitle}
              onChange={(e) => setNewTitle(e.target.value)}
              placeholder="Playlist title"
              maxLength={80}
              autoFocus
              className="flex-1 px-3 py-1.5 rounded-xl bg-arclune-surface border border-arclune-border text-white text-xs focus:outline-none focus:border-arclune-crimson"
            />
            <button
              type="submit"
              disabled={!newTitle.trim() || isCreating}
              className="px-3 py-1.5 rounded-xl bg-arclune-crimson text-white text-xs font-semibold hover:bg-arclune-crimson-bright disabled:opacity-50 flex items-center gap-1"
            >
              {isCreating && <Loader2 size={12} className="animate-spin" />}
              <span>Add</span>
            </button>
          </form>
        )}
      </div>
    </div>
  );
};
