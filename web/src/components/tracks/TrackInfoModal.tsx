import React, { useEffect } from 'react';
import { X, Info, Disc, User, Clock, Radio, ShieldCheck } from 'lucide-react';
import { Track } from '../../types';
import { Artwork } from '../common/Artwork';
import { formatDuration } from './TrackRow';

export interface TrackInfoModalProps {
  isOpen: boolean;
  track: Track | null;
  onClose: () => void;
}

export const TrackInfoModal: React.FC<TrackInfoModalProps> = ({
  isOpen,
  track,
  onClose
}) => {
  useEffect(() => {
    if (!isOpen) return;
    const handleKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose();
    };
    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, [isOpen, onClose]);

  if (!isOpen || !track) return null;

  const getProviderLabel = (provider?: string) => {
    if (!provider || provider === 'arclune-catalog') return 'Arclune Catalog';
    if (provider === 'jiosaavn') return 'JioSaavn Stream';
    if (provider === 'audius') return 'Audius Discovery';
    if (provider === 'itunes') return 'Apple iTunes';
    return provider;
  };

  return (
    <div
      className="fixed inset-0 z-[70] flex items-center justify-center p-4 bg-black/75 backdrop-blur-md animate-fade-in select-none"
      onClick={onClose}
    >
      <div
        role="dialog"
        aria-modal="true"
        aria-labelledby="track-info-title"
        className="w-full max-w-md bg-arclune-bg-secondary border border-arclune-border-strong rounded-3xl p-6 shadow-2xl animate-scale-up"
        onClick={(e) => e.stopPropagation()}
      >
        {/* Header */}
        <div className="flex items-center justify-between pb-3 border-b border-white/5 mb-5">
          <div className="flex items-center gap-2">
            <Info size={18} className="text-arclune-crimson-peak" />
            <h3 id="track-info-title" className="text-sm font-bold text-white">Track Details</h3>
          </div>
          <button
            onClick={onClose}
            aria-label="Close track info"
            className="p-1 rounded-full text-arclune-text-muted hover:text-white transition-colors focus-visible:ring-2 focus-visible:ring-arclune-crimson outline-none"
          >
            <X size={16} />
          </button>
        </div>

        {/* Hero Track Artwork & Header */}
        <div className="flex items-center gap-4 p-3.5 rounded-2xl bg-white/5 border border-white/5 mb-5">
          <Artwork
            src={track.artworkUrl}
            title={track.title}
            artist={track.artist}
            size={68}
            rounded="xl"
            className="shrink-0 shadow-lg"
          />
          <div className="flex-1 min-w-0">
            <h4 className="text-base font-bold text-white truncate leading-snug">{track.title}</h4>
            <p className="text-xs text-arclune-text-secondary truncate mt-0.5">{track.artist}</p>
            {track.album && (
              <p className="text-[11px] text-arclune-text-muted truncate mt-0.5">{track.album}</p>
            )}
          </div>
        </div>

        {/* Metadata Details Grid */}
        <div className="space-y-3 text-xs mb-6">
          <div className="flex items-center justify-between py-1.5 border-b border-white/5">
            <span className="flex items-center gap-2 text-arclune-text-muted">
              <Radio size={14} className="text-arclune-crimson-peak" />
              <span>Provider</span>
            </span>
            <span className="font-semibold text-white uppercase tracking-wider text-[11px]">
              {getProviderLabel(track.provider)}
            </span>
          </div>

          <div className="flex items-center justify-between py-1.5 border-b border-white/5">
            <span className="flex items-center gap-2 text-arclune-text-muted">
              <Clock size={14} className="text-arclune-crimson-peak" />
              <span>Duration</span>
            </span>
            <span className="font-mono text-white">
              {formatDuration(track.durationMs)} ({track.durationMs ? `${Math.round(track.durationMs / 1000)}s` : 'Unknown'})
            </span>
          </div>

          <div className="flex items-center justify-between py-1.5 border-b border-white/5">
            <span className="flex items-center gap-2 text-arclune-text-muted">
              <ShieldCheck size={14} className="text-arclune-crimson-peak" />
              <span>Playback Tier</span>
            </span>
            <span className="inline-flex items-center gap-1.5">
              <span className={`w-2 h-2 rounded-full ${track.playbackType === 'full' ? 'bg-emerald-400' : 'bg-amber-400'}`} />
              <span className="font-medium text-white">
                {track.playbackType === 'full' ? 'Full Streaming Audio' : '30-Second Preview'}
              </span>
            </span>
          </div>

          {track.capabilities && track.capabilities.length > 0 && (
            <div className="flex items-center justify-between py-1.5 border-b border-white/5">
              <span className="flex items-center gap-2 text-arclune-text-muted">
                <Disc size={14} className="text-arclune-crimson-peak" />
                <span>Capabilities</span>
              </span>
              <div className="flex gap-1 flex-wrap justify-end">
                {track.capabilities.map((cap) => (
                  <span
                    key={cap}
                    className="text-[9px] font-semibold px-1.5 py-0.5 rounded bg-white/10 text-arclune-text-primary"
                  >
                    {cap}
                  </span>
                ))}
              </div>
            </div>
          )}

          <div className="flex items-center justify-between py-1.5 border-b border-white/5">
            <span className="flex items-center gap-2 text-arclune-text-muted">
              <User size={14} className="text-arclune-crimson-peak" />
              <span>Catalog ID</span>
            </span>
            <span className="font-mono text-[10px] text-arclune-text-muted truncate max-w-[180px]">
              {track.id}
            </span>
          </div>
        </div>

        {/* Action Button */}
        <button
          type="button"
          onClick={onClose}
          className="w-full py-2.5 rounded-xl bg-white/10 hover:bg-white/15 text-xs font-semibold text-white transition-colors"
        >
          Close
        </button>
      </div>
    </div>
  );
};
