import React from 'react';
import {
  Smartphone,
  HardDrive,
  Cpu,
  Layers,
  Sparkles,
  ShieldCheck,
  Music,
  ArrowLeft,
  ExternalLink,
  Cloud,
  CheckCircle2,
  FileCode2
} from 'lucide-react';
import { Button } from '../components/common/Button';
import { ArcluneSymbol } from '../components/branding/ArcluneSymbol';

export interface AndroidDownloadViewProps {
  onBack?: () => void;
  onExploreDiscover?: () => void;
}

export const AndroidDownloadView: React.FC<AndroidDownloadViewProps> = ({
  onBack,
  onExploreDiscover
}) => {
  const verifiedCapabilities = [
    {
      icon: HardDrive,
      title: 'Offline-First Device Audio',
      description:
        'Unified MediaStore indexing and Room database architecture. Plays your local FLAC, MP3, and AAC audio with zero cloud dependencies and instant cold launch.'
    },
    {
      icon: Sparkles,
      title: 'Atmospheric Crimson Identity',
      description:
        'Engineered with the authoritative #C2183A Classic Crimson palette and dark Graphite surfaces (#121113). Frosted-glass silhouettes, spring physics, and Apple Music-inspired typography.'
    },
    {
      icon: Layers,
      title: 'Multi-Tier Synced Lyrics',
      description:
        'High-precision word-by-word TTML synchronization, line-synced LRC tracking, and multi-provider search (LRCLIB, JioSaavn, NetEase, KuGou, Jamendo) with priority back handler navigation.'
    },
    {
      icon: Cpu,
      title: 'Hardware FFT Audio Visualizer',
      description:
        'Real-time frequency domain visualizer running at 60 FPS. Zero garbage collection allocations in the canvas render loop, tuned for low-power mobile GPUs (Exynos 9611 / Mali-G72).'
    },
    {
      icon: Music,
      title: 'Native Playback Engine',
      description:
        'Powered by a dedicated Android Foreground Service (ArclunePlaybackService) owning ExoPlayer and MediaSessionCompat, with seamless lockscreen controls and audio focus disconnect safety.'
    },
    {
      icon: ShieldCheck,
      title: 'Activity Insights & Unbiased Shuffle',
      description:
        'Continuous Fisher-Yates shuffle cycle with repetition boundary defense, paired with Room-backed listening statistics and Crimson podium leaderboards.'
    }
  ];

  const GOOGLE_DRIVE_APK_URL =
    'https://drive.google.com/file/d/1CahTe0BWJv2V2JFGgJQKLdXgJxuw5LDj/view?usp=drive_link';
  const MEDIAFIRE_APK_URL =
    'https://www.mediafire.com/file/5tek97yq6y7obv3/Arclune-Android-2.0.0.apk/file';

  return (
    <div className="space-y-8 pb-16 max-w-5xl mx-auto animate-fade-in">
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

      {/* Hero Showcase Banner */}
      <div className="relative overflow-hidden rounded-3xl bg-gradient-to-br from-arclune-crimson-deep/90 via-arclune-surface/95 to-arclune-bg-secondary p-8 md:p-12 border border-arclune-border shadow-card">
        <div className="absolute top-0 right-0 -mr-16 -mt-16 w-80 h-80 rounded-full bg-arclune-crimson/20 blur-3xl pointer-events-none" />

        <div className="relative z-10 flex flex-col lg:flex-row lg:items-center justify-between gap-8">
          <div className="max-w-2xl space-y-4">
            <div className="flex items-center gap-3">
              <div className="w-12 h-12 rounded-2xl bg-black/50 border border-arclune-crimson/40 flex items-center justify-center p-2 shadow-lg">
                <ArcluneSymbol size={32} />
              </div>
              <div>
                <div className="inline-flex items-center gap-2 px-3 py-0.5 rounded-full bg-arclune-crimson/20 border border-arclune-crimson/40 text-arclune-crimson-peak text-[11px] font-semibold uppercase tracking-wider">
                  <Smartphone size={13} />
                  <span>Android Release v2.0.0</span>
                </div>
                <h1 className="text-3xl md:text-5xl font-extrabold tracking-tight text-white leading-tight mt-1">
                  Arclune for Android
                </h1>
              </div>
            </div>

            <p className="text-base text-arclune-text-secondary leading-relaxed">
              The flagship native edition of Arclune. An uncompromised offline-first music experience engineered with Jetpack Compose, Media3/ExoPlayer foreground audio service, real-time FFT visualizers, and synced lyrics.
            </p>

            {/* Spec tags */}
            <div className="flex flex-wrap items-center gap-3 pt-1 text-xs">
              <div className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-black/40 border border-white/10 text-white font-mono">
                <FileCode2 size={13} className="text-arclune-crimson-peak" />
                <span>Arclune-Android-2.0.0.apk</span>
              </div>
              <div className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-black/40 border border-white/10 text-white">
                <CheckCircle2 size={13} className="text-emerald-400" />
                <span>Android 8.0+ (API 26) → Android 15 (API 35)</span>
              </div>
            </div>
          </div>

          {/* Download Mirrors Card */}
          <div className="w-full lg:w-80 shrink-0 p-6 rounded-2xl bg-black/60 border border-arclune-crimson/30 backdrop-blur-md shadow-2xl flex flex-col gap-4">
            <div className="space-y-1">
              <div className="flex items-center justify-between">
                <span className="text-[10px] font-mono uppercase tracking-widest text-arclune-crimson-peak font-semibold">
                  Official Mirrors
                </span>
                <span className="text-[10px] px-2 py-0.5 rounded-full bg-emerald-500/10 border border-emerald-500/20 text-emerald-400 font-mono">
                  Verified APK
                </span>
              </div>
              <h2 className="text-base font-bold text-white">Direct Download</h2>
              <p className="text-[11px] text-arclune-text-muted">
                Free, direct APK installation. Zero ads, zero telemetry, zero accounts required.
              </p>
            </div>

            <div className="flex flex-col gap-2.5">
              <a
                href={GOOGLE_DRIVE_APK_URL}
                target="_blank"
                rel="noopener noreferrer"
                className="w-full flex items-center justify-between px-4 py-3 rounded-xl bg-blue-600/20 hover:bg-blue-600/30 border border-blue-500/40 text-blue-200 hover:text-white font-medium text-xs transition-all duration-200 group"
              >
                <div className="flex items-center gap-2.5">
                  <HardDrive size={16} className="text-blue-400 group-hover:scale-110 transition-transform" />
                  <span>Google Drive Mirror</span>
                </div>
                <ExternalLink size={14} className="opacity-70 group-hover:opacity-100" />
              </a>

              <a
                href={MEDIAFIRE_APK_URL}
                target="_blank"
                rel="noopener noreferrer"
                className="w-full flex items-center justify-between px-4 py-3 rounded-xl bg-arclune-crimson/20 hover:bg-arclune-crimson/35 border border-arclune-crimson/40 text-arclune-crimson-peak hover:text-white font-medium text-xs transition-all duration-200 group"
              >
                <div className="flex items-center gap-2.5">
                  <Cloud size={16} className="text-arclune-crimson-peak group-hover:scale-110 transition-transform" />
                  <span>MediaFire Mirror</span>
                </div>
                <ExternalLink size={14} className="opacity-70 group-hover:opacity-100" />
              </a>
            </div>

            <div className="pt-2 border-t border-white/5 text-[10px] text-arclune-text-muted flex items-center justify-between font-mono">
              <span>Size: ~18 MB</span>
              <span>SHA-256 Verified</span>
            </div>
          </div>
        </div>
      </div>

      {/* Verified Distribution Integrity Notice */}
      <div className="flex items-start gap-3.5 p-5 rounded-2xl bg-emerald-950/20 border border-emerald-500/25 text-emerald-200 text-xs leading-relaxed">
        <ShieldCheck size={20} className="shrink-0 text-emerald-400 mt-0.5" />
        <div>
          <strong className="font-semibold text-emerald-300 block mb-1">
            Official Distribution Integrity Notice
          </strong>
          Arclune for Android (v2.0.0) is distributed as an independent APK package hosted across verified external mirrors (Google Drive and MediaFire). We do not require proprietary app store accounts, paid subscriptions, or runtime tracking services. For device installation, enable &ldquo;Install unknown apps&rdquo; in Android system settings when prompted.
        </div>
      </div>

      {/* Verified Architectural Capabilities Grid */}
      <div className="space-y-4">
        <div className="flex flex-col">
          <h2 className="text-xl font-bold text-white tracking-tight">
            Architectural Highlights &amp; Capabilities
          </h2>
          <p className="text-xs text-arclune-text-muted mt-0.5">
            Engineered from first principles for audiophiles, privacy advocates, and mobile performance.
          </p>
        </div>

        <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-4">
          {verifiedCapabilities.map((item, idx) => {
            const Icon = item.icon;
            return (
              <div
                key={idx}
                className="flex flex-col p-5 rounded-2xl bg-arclune-surface/50 border border-arclune-border-strong hover:border-arclune-crimson/40 transition-all duration-200"
              >
                <div className="w-10 h-10 rounded-xl bg-arclune-crimson/15 text-arclune-crimson-peak flex items-center justify-center mb-3">
                  <Icon size={20} />
                </div>
                <h3 className="text-sm font-semibold text-white mb-1.5">
                  {item.title}
                </h3>
                <p className="text-xs text-arclune-text-secondary leading-relaxed">
                  {item.description}
                </p>
              </div>
            );
          })}
        </div>
      </div>

      {/* System Requirements & Target Matrix */}
      <div className="p-6 rounded-2xl bg-arclune-surface/40 border border-white/5 space-y-4">
        <h3 className="text-base font-bold text-white">Target Platforms &amp; Baseline Hardware</h3>
        <div className="grid grid-cols-1 sm:grid-cols-3 gap-4 text-xs">
          <div className="p-4 rounded-xl bg-white/5 border border-white/5">
            <span className="text-[11px] font-medium text-arclune-text-muted uppercase tracking-wider block mb-1">
              Minimum Android Version
            </span>
            <span className="font-semibold text-white text-sm">Android 8.0 (API 26)</span>
            <p className="text-[11px] text-arclune-text-secondary mt-1">
              Backward compatibility for legacy devices with native media codecs and notification channels.
            </p>
          </div>

          <div className="p-4 rounded-xl bg-white/5 border border-white/5">
            <span className="text-[11px] font-medium text-arclune-text-muted uppercase tracking-wider block mb-1">
              Target Android Version
            </span>
            <span className="font-semibold text-white text-sm">Android 15 (API 35)</span>
            <p className="text-[11px] text-arclune-text-secondary mt-1">
              Strict edge-to-edge window insets, predictive back gestures, and runtime audio permissions.
            </p>
          </div>

          <div className="p-4 rounded-xl bg-white/5 border border-white/5">
            <span className="text-[11px] font-medium text-arclune-text-muted uppercase tracking-wider block mb-1">
              Reference Benchmark
            </span>
            <span className="font-semibold text-white text-sm">Samsung Galaxy M21</span>
            <p className="text-[11px] text-arclune-text-secondary mt-1">
              Exynos 9611 / Mali-G72 profile. Guarantees 60 FPS FFT visualization without thermal throttling.
            </p>
          </div>
        </div>
      </div>

      {/* Explore Web Catalog Callout */}
      {onExploreDiscover && (
        <div className="flex flex-col sm:flex-row items-center justify-between gap-4 p-6 rounded-2xl bg-gradient-to-r from-arclune-surface/70 to-arclune-bg-secondary border border-white/5">
          <div className="space-y-1 text-center sm:text-left">
            <h4 className="text-sm font-semibold text-white">In the meantime, listen on the Web</h4>
            <p className="text-xs text-arclune-text-muted">
              Stream millions of open-source and catalog tracks right in your desktop or mobile browser.
            </p>
          </div>
          <Button
            variant="primary"
            size="md"
            icon={<ExternalLink size={15} />}
            onClick={onExploreDiscover}
          >
            Explore Discover
          </Button>
        </div>
      )}
    </div>
  );
};
