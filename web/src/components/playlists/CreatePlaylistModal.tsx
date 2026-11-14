import React, { useState, useEffect, useRef } from 'react';
import { X, ListMusic, Plus } from 'lucide-react';
import { Button } from '../common/Button';

export interface CreatePlaylistModalProps {
  isOpen: boolean;
  onClose: () => void;
  onCreate: (title: string, description?: string) => Promise<void>;
}

export const CreatePlaylistModal: React.FC<CreatePlaylistModalProps> = ({
  isOpen,
  onClose,
  onCreate
}) => {
  const [title, setTitle] = useState('');
  const [description, setDescription] = useState('');
  const [isSubmitting, setIsSubmitting] = useState(false);
  const inputRef = useRef<HTMLInputElement | null>(null);

  useEffect(() => {
    if (isOpen) {
      setTitle('');
      setDescription('');
      setTimeout(() => inputRef.current?.focus(), 50);

      const handleKeyDown = (e: KeyboardEvent) => {
        if (e.key === 'Escape') onClose();
      };
      window.addEventListener('keydown', handleKeyDown);
      return () => window.removeEventListener('keydown', handleKeyDown);
    }
  }, [isOpen, onClose]);

  if (!isOpen) return null;

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!title.trim() || isSubmitting) return;

    setIsSubmitting(true);
    try {
      await onCreate(title.trim(), description.trim() || undefined);
      onClose();
    } finally {
      setIsSubmitting(false);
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
        aria-labelledby="create-playlist-title"
        className="w-full max-w-md bg-arclune-bg-secondary border border-arclune-border-strong rounded-3xl p-6 shadow-2xl animate-scale-up"
        onClick={(e) => e.stopPropagation()}
      >
        {/* Header */}
        <div className="flex items-center justify-between pb-4 border-b border-white/5 mb-5">
          <div className="flex items-center gap-2.5">
            <div className="w-9 h-9 rounded-xl bg-arclune-crimson/15 text-arclune-crimson-peak flex items-center justify-center">
              <ListMusic size={18} />
            </div>
            <div>
              <h3 id="create-playlist-title" className="text-base font-bold text-white leading-tight">Create Playlist</h3>
              <p className="text-xs text-arclune-text-muted mt-0.5">Add to your persistent browser library</p>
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

        {/* Form */}
        <form onSubmit={handleSubmit} className="space-y-4">
          <div>
            <label className="block text-xs font-semibold uppercase tracking-wider text-arclune-text-secondary mb-1.5">
              Playlist Name <span className="text-arclune-crimson">*</span>
            </label>
            <input
              ref={inputRef}
              type="text"
              value={title}
              onChange={(e) => setTitle(e.target.value)}
              placeholder="e.g. Midnight Reverie, Focus Tech"
              maxLength={80}
              required
              className="w-full px-4 py-2.5 rounded-xl bg-arclune-surface/80 border border-arclune-border-strong text-white text-sm placeholder:text-arclune-text-muted/50 focus:outline-none focus:border-arclune-crimson transition-colors"
            />
          </div>

          <div>
            <label className="block text-xs font-semibold uppercase tracking-wider text-arclune-text-secondary mb-1.5">
              Description <span className="text-arclune-text-muted font-normal text-[11px]">(Optional)</span>
            </label>
            <textarea
              value={description}
              onChange={(e) => setDescription(e.target.value)}
              placeholder="Give your playlist a mood or purpose..."
              maxLength={200}
              rows={3}
              className="w-full px-4 py-2.5 rounded-xl bg-arclune-surface/80 border border-arclune-border-strong text-white text-sm placeholder:text-arclune-text-muted/50 focus:outline-none focus:border-arclune-crimson transition-colors resize-none"
            />
          </div>

          {/* Action buttons */}
          <div className="flex items-center justify-end gap-3 pt-3">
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
              icon={<Plus size={16} />}
              disabled={!title.trim() || isSubmitting}
            >
              {isSubmitting ? 'Creating...' : 'Create Playlist'}
            </Button>
          </div>
        </form>
      </div>
    </div>
  );
};
