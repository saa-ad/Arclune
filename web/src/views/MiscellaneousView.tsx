import React, { useState } from 'react';
import {
  ShieldCheck,
  Database,
  Trash2,
  Smartphone,
  Heart,
  Sparkles,
  CheckCircle2,
  AlertTriangle,
  ArrowLeft
} from 'lucide-react';
import { Button } from '../components/common/Button';
import { NavView } from '../types';
import { useLibrary } from '../services/storage/StorageContext';
import { API_CONFIG } from '../services/api/ApiConfig';

export interface MiscellaneousViewProps {
  onNavigate: (view: NavView) => void;
  onBack?: () => void;
}

export const MiscellaneousView: React.FC<MiscellaneousViewProps> = ({
  onNavigate,
  onBack
}) => {
  const {
    favorites,
    playlists,
    history,
    storageStatus,
    clearHistory,
    clearAllLocalData
  } = useLibrary();

  const [confirmClearHistory, setConfirmClearHistory] = useState(false);
  const [confirmClearAll, setConfirmClearAll] = useState(false);
  const [successToast, setSuccessToast] = useState<string | null>(null);

  const showToast = (msg: string) => {
    setSuccessToast(msg);
    setTimeout(() => setSuccessToast(null), 3000);
  };

  const handleClearHistory = async () => {
    await clearHistory();
    setConfirmClearHistory(false);
    showToast('Listening history cleared successfully.');
  };

  const handleClearAll = async () => {
    await clearAllLocalData();
    setConfirmClearAll(false);
    showToast('All local library and settings data reset.');
  };

  return (
    <div className="space-y-8 pb-16 max-w-4xl mx-auto animate-fade-in">
      {/* Toast Notification */}
      {successToast && (
        <div className="fixed bottom-24 right-6 z-50 flex items-center gap-2 px-4 py-2.5 rounded-xl bg-emerald-950/90 border border-emerald-500/40 text-emerald-200 text-xs shadow-xl backdrop-blur-md animate-fade-in">
          <CheckCircle2 size={16} className="text-emerald-400" />
          <span>{successToast}</span>
        </div>
      )}

      {/* Top Navigation */}
      {onBack && (
        <div className="flex items-center justify-between">
          <button
            onClick={onBack}
            className="inline-flex items-center gap-2 text-xs font-medium text-arclune-text-secondary hover:text-white transition-colors py-1"
          >
            <ArrowLeft size={16} />
            <span>Back</span>
          </button>
        </div>
      )}

      {/* Header */}
      <div className="space-y-2">
        <div className="inline-flex items-center gap-2 px-3 py-1 rounded-full bg-arclune-crimson/20 border border-arclune-crimson/30 text-arclune-crimson-peak text-xs font-semibold uppercase tracking-wider">
          <Sparkles size={13} />
          <span>Application Settings & Information</span>
        </div>
        <h1 className="text-3xl md:text-4xl font-extrabold text-white tracking-tight">
          Settings & Privacy
        </h1>
        <p className="text-sm text-arclune-text-secondary leading-relaxed">
          Manage local client storage, review privacy guarantees, and explore platform details.
        </p>
      </div>

      {/* Navigation Quick Cards */}
      <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
        <div
          onClick={() => onNavigate('android')}
          className="group p-5 rounded-2xl bg-gradient-to-br from-arclune-surface/80 to-arclune-bg-secondary border border-arclune-border-strong hover:border-arclune-crimson/50 cursor-pointer transition-all duration-200 hover:-translate-y-0.5 shadow-card"
        >
          <div className="flex items-center justify-between mb-3">
            <div className="w-10 h-10 rounded-xl bg-arclune-crimson/15 text-arclune-crimson-peak flex items-center justify-center">
              <Smartphone size={20} />
            </div>
            <span className="text-[10px] font-semibold uppercase tracking-wider px-2 py-0.5 rounded-full bg-arclune-crimson/20 text-arclune-crimson-peak border border-arclune-crimson/30">
              v2.0.0 Available
            </span>
          </div>
          <h3 className="text-base font-bold text-white group-hover:text-arclune-crimson-peak transition-colors">
            Arclune for Android
          </h3>
          <p className="text-xs text-arclune-text-secondary mt-1">
            Download the official Android v2.0.0 APK release via Google Drive or MediaFire mirrors.
          </p>
        </div>

        <div
          onClick={() => onNavigate('credits')}
          className="group p-5 rounded-2xl bg-gradient-to-br from-arclune-surface/80 to-arclune-bg-secondary border border-arclune-border-strong hover:border-arclune-crimson/50 cursor-pointer transition-all duration-200 hover:-translate-y-0.5 shadow-card"
        >
          <div className="flex items-center justify-between mb-3">
            <div className="w-10 h-10 rounded-xl bg-arclune-crimson/15 text-arclune-crimson-peak flex items-center justify-center">
              <Heart size={20} className="fill-arclune-crimson/20" />
            </div>
            <span className="text-[10px] font-semibold uppercase tracking-wider px-2 py-0.5 rounded-full bg-white/5 text-arclune-text-muted border border-white/10">
              Open Source
            </span>
          </div>
          <h3 className="text-base font-bold text-white group-hover:text-arclune-crimson-peak transition-colors">
            Credits & Attributions
          </h3>
          <p className="text-xs text-arclune-text-secondary mt-1">
            Review third-party providers, audio APIs, framework credits, and project philosophy.
          </p>
        </div>
      </div>

      {/* Privacy & Browser Data Isolation Policy */}
      <div className="p-6 md:p-8 rounded-3xl bg-arclune-surface/50 border border-arclune-border-strong space-y-4">
        <div className="flex items-center gap-3">
          <div className="w-10 h-10 rounded-xl bg-emerald-500/10 text-emerald-400 flex items-center justify-center shrink-0">
            <ShieldCheck size={22} />
          </div>
          <div>
            <h2 className="text-lg font-bold text-white">Strict Client-Side Data Isolation</h2>
            <span className="text-xs text-emerald-400 font-medium">100% Local-First Architecture</span>
          </div>
        </div>

        <div className="space-y-3 text-xs md:text-sm text-arclune-text-secondary leading-relaxed">
          <p>
            Arclune Web has <strong>zero user accounts, zero tracking cookies, and zero central user databases</strong>.
            All personal listening history, liked songs, custom playlists, and playback settings are stored exclusively inside your browser's private <code>IndexedDB</code> sandbox (<code>arclune_web_db</code>).
          </p>
          <p>
            The media backend acts purely as a stateless gateway for provider search queries and public stream resolution.
            No personal playback records, IP listening logs, or library contents are ever transmitted to or stored on our servers.
          </p>
          <p>
            <strong>Browser Profile Independence:</strong> If you open Arclune in a separate clean browser profile, Incognito tab, or different browser, you will receive a completely independent library environment. Data never leaks across profiles.
          </p>
        </div>
      </div>

      {/* Local Storage Metrics & Maintenance */}
      <div className="p-6 md:p-8 rounded-3xl bg-arclune-surface/50 border border-arclune-border-strong space-y-6">
        <div className="flex items-center gap-3">
          <div className="w-10 h-10 rounded-xl bg-arclune-crimson/15 text-arclune-crimson-peak flex items-center justify-center shrink-0">
            <Database size={22} />
          </div>
          <div>
            <h2 className="text-lg font-bold text-white">Browser Storage Engine</h2>
            <span className="text-xs text-arclune-text-muted font-mono">
              Database: arclune_web_db (v2) • Mode: {storageStatus.mode.toUpperCase()}
            </span>
          </div>
        </div>

        {/* Current Storage Counts */}
        <div className="grid grid-cols-3 gap-3 text-center">
          <div className="p-4 rounded-2xl bg-white/5 border border-white/5">
            <span className="text-xl md:text-2xl font-extrabold text-white block">
              {history.length}
            </span>
            <span className="text-[11px] text-arclune-text-muted uppercase tracking-wider">
              Recent Plays
            </span>
          </div>
          <div className="p-4 rounded-2xl bg-white/5 border border-white/5">
            <span className="text-xl md:text-2xl font-extrabold text-white block">
              {favorites.length}
            </span>
            <span className="text-[11px] text-arclune-text-muted uppercase tracking-wider">
              Liked Songs
            </span>
          </div>
          <div className="p-4 rounded-2xl bg-white/5 border border-white/5">
            <span className="text-xl md:text-2xl font-extrabold text-white block">
              {playlists.length}
            </span>
            <span className="text-[11px] text-arclune-text-muted uppercase tracking-wider">
              Playlists
            </span>
          </div>
        </div>

        {/* Storage Maintenance Actions */}
        <div className="pt-2 border-t border-white/5 space-y-4">
          <h3 className="text-xs font-semibold uppercase tracking-wider text-arclune-text-muted">
            Storage Actions
          </h3>

          {/* Clear History */}
          <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 p-4 rounded-2xl bg-white/5 border border-white/5">
            <div>
              <h4 className="text-sm font-semibold text-white">Clear Listening History</h4>
              <p className="text-xs text-arclune-text-muted mt-0.5">
                Remove all recorded plays from your Recent Listening shelf.
              </p>
            </div>
            {confirmClearHistory ? (
              <div className="flex items-center gap-2">
                <Button variant="primary" size="sm" className="bg-rose-600 hover:bg-rose-500 border-rose-500 text-white" onClick={handleClearHistory}>
                  Confirm Clear
                </Button>
                <Button variant="secondary" size="sm" onClick={() => setConfirmClearHistory(false)}>
                  Cancel
                </Button>
              </div>
            ) : (
              <Button
                variant="secondary"
                size="sm"
                icon={<Trash2 size={14} />}
                onClick={() => setConfirmClearHistory(true)}
              >
                Clear History
              </Button>
            )}
          </div>

          {/* Reset All Local Data */}
          <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 p-4 rounded-2xl bg-rose-950/20 border border-rose-500/20">
            <div>
              <h4 className="text-sm font-semibold text-rose-200">Reset All Local Data</h4>
              <p className="text-xs text-rose-300/70 mt-0.5">
                Permanently wipes all favorites, custom playlists, listening history, and local settings.
              </p>
            </div>
            {confirmClearAll ? (
              <div className="flex items-center gap-2">
                <Button variant="primary" size="sm" className="bg-rose-600 hover:bg-rose-500 border-rose-500 text-white" onClick={handleClearAll}>
                  Permanently Reset
                </Button>
                <Button variant="secondary" size="sm" onClick={() => setConfirmClearAll(false)}>
                  Cancel
                </Button>
              </div>
            ) : (
              <Button
                variant="secondary"
                size="sm"
                className="bg-rose-950/40 hover:bg-rose-900/60 border-rose-500/30 text-rose-300 hover:text-white"
                icon={<AlertTriangle size={14} />}
                onClick={() => setConfirmClearAll(true)}
              >
                Reset Everything
              </Button>
            )}
          </div>
        </div>
      </div>

      {/* System & Build Information */}
      <div className="p-5 rounded-2xl bg-arclune-surface/50 border border-arclune-border-strong text-xs text-arclune-text-secondary space-y-2">
        <div className="flex items-center justify-between">
          <span className="font-semibold text-white">Arclune Web Build Info</span>
          <span className="font-mono text-[11px] px-2 py-0.5 rounded bg-white/10 text-arclune-crimson-peak">
            v{typeof __BUILD_INFO__ !== 'undefined' ? __BUILD_INFO__.version : '1.0.0'} ({typeof __BUILD_INFO__ !== 'undefined' ? __BUILD_INFO__.commitHash : 'dev'})
          </span>
        </div>
        <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-1 text-[11px] text-arclune-text-muted">
          <span>Build Timestamp: {typeof __BUILD_INFO__ !== 'undefined' ? __BUILD_INFO__.buildTime : 'Local Dev'}</span>
          <span>Backend Target: {API_CONFIG.backendBaseUrl}</span>
        </div>
      </div>
    </div>
  );
};
