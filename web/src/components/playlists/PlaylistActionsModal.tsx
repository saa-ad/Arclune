import React, { useState, useEffect } from 'react';
import { X, Trash2, Edit3, AlertTriangle } from 'lucide-react';
import { Playlist } from '../../types';
import { Button } from '../common/Button';

export interface PlaylistActionsModalProps {
  isOpen: boolean;
  playlist: Playlist | null;
  onClose: () => void;
  onUpdate: (id: string, updates: { title?: string; description?: string }) => Promise<void>;
  onDelete: (id: string) => Promise<void>;
}

export const PlaylistActionsModal: React.FC<PlaylistActionsModalProps> = ({
  isOpen,
  playlist,
  onClose,
  onUpdate,
  onDelete
}) => {
  const [title, setTitle] = useState('');
  const [description, setDescription] = useState('');
  const [isDeleting, setIsDeleting] = useState(false);
  const [isConfirmingDelete, setIsConfirmingDelete] = useState(false);
  const [isSaving, setIsSaving] = useState(false);

  useEffect(() => {
    if (playlist) {
      setTitle(playlist.title);
      setDescription(playlist.description || '');
      setIsConfirmingDelete(false);
    }
  }, [playlist]);

  useEffect(() => {
    if (!isOpen) return;
    const handleKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose();
    };
    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, [isOpen, onClose]);

  if (!isOpen || !playlist) return null;

  const handleSave = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!title.trim() || isSaving) return;

    setIsSaving(true);
    try {
      await onUpdate(playlist.id, {
        title: title.trim(),
        description: description.trim()
      });
      onClose();
    } finally {
      setIsSaving(false);
    }
  };

  const handleDelete = async () => {
    if (isDeleting) return;
    setIsDeleting(true);
    try {
      await onDelete(playlist.id);
      onClose();
    } finally {
      setIsDeleting(false);
    }
  };

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/70 backdrop-blur-md animate-fade-in select-none"
      onClick={onClose}
    >
      <div
        role="dialog"
        aria-modal="true"
        aria-labelledby="playlist-actions-title"
        className="w-full max-w-md bg-arclune-bg-secondary border border-arclune-border-strong rounded-3xl p-6 shadow-2xl animate-scale-up"
        onClick={(e) => e.stopPropagation()}
      >
        {/* Header */}
        <div className="flex items-center justify-between pb-4 border-b border-white/5 mb-5">
          <div className="flex items-center gap-2.5">
            <div className="w-9 h-9 rounded-xl bg-arclune-crimson/15 text-arclune-crimson-peak flex items-center justify-center">
              <Edit3 size={18} />
            </div>
            <div>
              <h3 id="playlist-actions-title" className="text-base font-bold text-white leading-tight">Edit Playlist</h3>
              <p className="text-xs text-arclune-text-muted mt-0.5">Manage playlist metadata or remove</p>
            </div>
          </div>

          <button
            onClick={onClose}
            aria-label="Close dialog"
            className="p-1.5 rounded-full text-arclune-text-muted hover:text-white hover:bg-white/5 transition-colors focus-visible:ring-2 focus-visible:ring-arclune-crimson outline-none"
          >
            <X size={18} />
          </button>
        </div>

        {!isConfirmingDelete ? (
          <form onSubmit={handleSave} className="space-y-4">
            <div>
              <label className="block text-xs font-semibold uppercase tracking-wider text-arclune-text-secondary mb-1.5">
                Playlist Name
              </label>
              <input
                type="text"
                value={title}
                onChange={(e) => setTitle(e.target.value)}
                maxLength={80}
                required
                className="w-full px-4 py-2.5 rounded-xl bg-arclune-surface/80 border border-arclune-border-strong text-white text-sm placeholder:text-arclune-text-muted/50 focus:outline-none focus:border-arclune-crimson transition-colors"
              />
            </div>

            <div>
              <label className="block text-xs font-semibold uppercase tracking-wider text-arclune-text-secondary mb-1.5">
                Description
              </label>
              <textarea
                value={description}
                onChange={(e) => setDescription(e.target.value)}
                maxLength={200}
                rows={3}
                className="w-full px-4 py-2.5 rounded-xl bg-arclune-surface/80 border border-arclune-border-strong text-white text-sm placeholder:text-arclune-text-muted/50 focus:outline-none focus:border-arclune-crimson transition-colors resize-none"
              />
            </div>

            {/* Action buttons */}
            <div className="flex items-center justify-between pt-3">
              {!playlist.isPinned ? (
                <button
                  type="button"
                  onClick={() => setIsConfirmingDelete(true)}
                  className="inline-flex items-center gap-1.5 text-xs text-rose-400 hover:text-rose-300 transition-colors font-medium"
                >
                  <Trash2 size={15} />
                  <span>Delete Playlist</span>
                </button>
              ) : (
                <div />
              )}

              <div className="flex items-center gap-3">
                <button
                  type="button"
                  onClick={onClose}
                  className="px-4 py-2 rounded-xl text-xs font-semibold text-arclune-text-muted hover:text-white transition-colors"
                >
                  Cancel
                </button>
                <Button
                  variant="primary"
                  size="sm"
                  disabled={!title.trim() || isSaving}
                >
                  {isSaving ? 'Saving...' : 'Save Changes'}
                </Button>
              </div>
            </div>
          </form>
        ) : (
          /* Delete Confirmation State */
          <div className="space-y-4 py-2">
            <div className="flex items-center gap-3 p-3 rounded-2xl bg-rose-950/20 border border-rose-500/30 text-rose-300">
              <AlertTriangle size={24} className="shrink-0 text-rose-400" />
              <div className="text-xs">
                <p className="font-semibold text-white mb-0.5">Are you sure you want to delete this playlist?</p>
                <p className="text-rose-300/80">
                  "{playlist.title}" will be permanently removed. Saved songs will remain in your library.
                </p>
              </div>
            </div>

            <div className="flex items-center justify-end gap-3 pt-2">
              <button
                type="button"
                onClick={() => setIsConfirmingDelete(false)}
                className="px-4 py-2 rounded-xl text-xs font-semibold text-arclune-text-muted hover:text-white transition-colors"
              >
                Back
              </button>
              <button
                type="button"
                onClick={handleDelete}
                disabled={isDeleting}
                className="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl text-xs font-semibold bg-rose-600 hover:bg-rose-500 text-white transition-colors"
              >
                <Trash2 size={14} />
                <span>{isDeleting ? 'Deleting...' : 'Confirm Delete'}</span>
              </button>
            </div>
          </div>
        )}
      </div>
    </div>
  );
};
