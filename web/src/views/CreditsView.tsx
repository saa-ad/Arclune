import React from 'react';
import { ArrowLeft, Heart, Shield, Radio, Code2, Globe, Sparkles } from 'lucide-react';

export interface CreditsViewProps {
  onBack?: () => void;
}

export const CreditsView: React.FC<CreditsViewProps> = ({ onBack }) => {
  const providers = [
    {
      name: 'Jamendo Music',
      badge: 'Creative Commons',
      description: 'Independent artist catalog providing licensed music for open listening and discovery.',
      url: 'https://www.jamendo.com'
    },
    {
      name: 'Internet Archive',
      badge: 'Public Domain / Open Library',
      description: 'Decades of live recordings, cultural audio, and historical music archives.',
      url: 'https://archive.org'
    },
    {
      name: 'Musopen',
      badge: 'Public Domain',
      description: 'Preserving and licensing classical music recordings and sheet music for the public.',
      url: 'https://musopen.org'
    },
    {
      name: 'Audius',
      badge: 'Decentralized Audio',
      description: 'Decentralized audio protocol giving artists direct connections to fans and listeners.',
      url: 'https://audius.co'
    },
    {
      name: 'LRCLIB',
      badge: 'Synchronized Lyrics',
      description: 'Open, community-driven synchronized lyrics service powering line and word sync.',
      url: 'https://lrclib.net'
    },
    {
      name: 'Apple iTunes Search API',
      badge: 'Metadata & Previews',
      description: 'Global catalog metadata, high-resolution album artwork, and audio preview clips.',
      url: 'https://developer.apple.com'
    },
    {
      name: 'JioSaavn',
      badge: 'Catalog & Audio',
      description: 'Extensive regional and international catalog metadata and high-bitrate stream resolution.',
      url: 'https://www.jiosaavn.com'
    },
    {
      name: 'KuGou & NetEase Music',
      badge: 'Metadata & Lyric Transcripts',
      description: 'Lyric candidate fallback and multilingual synchronized lyric transcripts.',
      url: 'https://music.163.com'
    }
  ];

  const frameworks = [
    { name: 'React 18', role: 'Component hierarchy, concurrent rendering, and hooks' },
    { name: 'TypeScript', role: 'Strict end-to-end type safety, contracts, and error prevention' },
    { name: 'Tailwind CSS', role: 'Design token scaling, glassmorphism, and responsive layout' },
    { name: 'Lucide Icons', role: 'Crisp, accessible iconography tailored for dark mode' },
    { name: 'Vite & Vitest', role: 'High-speed build bundling, hot module replacement, and unit testing' },
    { name: 'Express & Node.js', role: 'Stateless CORS proxy and upstream provider orchestration' }
  ];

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

      {/* Header */}
      <div className="space-y-2">
        <div className="inline-flex items-center gap-2 px-3 py-1 rounded-full bg-arclune-crimson/20 border border-arclune-crimson/30 text-arclune-crimson-peak text-xs font-semibold uppercase tracking-wider">
          <Heart size={13} className="fill-arclune-crimson" />
          <span>Acknowledgments & Attribution</span>
        </div>
        <h1 className="text-3xl md:text-4xl font-extrabold text-white tracking-tight">
          Credits & Open Source
        </h1>
        <p className="text-sm text-arclune-text-secondary max-w-2xl leading-relaxed">
          Arclune is built on the shoulders of the open-source community, free public audio archives, and independent music ecosystems.
        </p>
      </div>

      {/* ── Creator Attribution Hero ───────────────────────────────── */}
      <div className="relative overflow-hidden rounded-3xl bg-gradient-to-br from-arclune-crimson-deep/80 via-arclune-surface/90 to-arclune-bg-secondary p-8 md:p-10 border border-arclune-crimson/40 shadow-card">
        {/* Subtle ambient light glow */}
        <div className="absolute top-0 right-0 -mr-16 -mt-16 w-72 h-72 rounded-full bg-arclune-crimson/25 blur-3xl pointer-events-none" />

        <div className="relative z-10 max-w-2xl space-y-4">
          <div className="inline-flex items-center gap-2 px-3 py-1 rounded-full bg-arclune-crimson/25 border border-arclune-crimson/50 text-arclune-crimson-peak text-xs font-semibold uppercase tracking-wider">
            <Sparkles size={13} />
            <span>Project Creator & Lead Architect</span>
          </div>

          <h2 className="text-3xl md:text-5xl font-extrabold text-white tracking-tight leading-tight">
            Saa'ad
          </h2>

          <div className="flex flex-wrap items-center gap-2 pt-1">
            <span className="px-3 py-1 rounded-lg bg-arclune-crimson/20 border border-arclune-crimson/30 text-arclune-crimson-peak text-xs font-bold tracking-wide uppercase">
              Creator
            </span>
            <span className="px-3 py-1 rounded-lg bg-white/10 border border-white/10 text-white text-xs font-semibold tracking-wide uppercase">
              Designer
            </span>
            <span className="px-3 py-1 rounded-lg bg-white/10 border border-white/10 text-white text-xs font-semibold tracking-wide uppercase">
              Developer
            </span>
            <span className="px-3 py-1 rounded-lg bg-white/10 border border-white/10 text-white text-xs font-semibold tracking-wide uppercase">
              Programmer
            </span>
          </div>

          <p className="text-sm md:text-base text-arclune-text-secondary leading-relaxed pt-1">
            Conceived, designed, developed, and programmed Arclune from its architectural foundations to its visual identity and audio pipelines.
            Saa'ad crafted Arclune as an uncompromising, offline-first personal music sanctuary—combining Apple Music-caliber typographic precision, immersive crimson soundscapes, real-time audio visualization, and strict client-side privacy.
          </p>
        </div>
      </div>

      {/* Design & Architecture Identity */}
      <div className="p-6 md:p-8 rounded-3xl bg-arclune-surface/50 border border-arclune-border-strong space-y-4">
        <h2 className="text-lg font-bold text-white flex items-center gap-2.5">
          <Code2 size={20} className="text-arclune-crimson-peak" />
          <span>The Arclune Philosophy</span>
        </h2>
        <p className="text-xs md:text-sm text-arclune-text-secondary leading-relaxed">
          Arclune was conceived as a refusal of bloated, invasive, and algorithmic music platforms.
          We believe personal music listening should be fast, offline-first, deeply aesthetic, and completely private.
          Your library, listening history, and preferences belong strictly to your device—not in a cloud telemetry database.
        </p>
        <div className="pt-2 flex flex-wrap gap-2 text-[11px] font-mono text-arclune-crimson-peak">
          <span className="px-3 py-1 rounded-lg bg-arclune-crimson/10 border border-arclune-crimson/20">
            Accent: #C2183A Classic Crimson
          </span>
          <span className="px-3 py-1 rounded-lg bg-white/5 border border-white/10 text-white">
            Base: #121113 Pure Graphite
          </span>
          <span className="px-3 py-1 rounded-lg bg-white/5 border border-white/10 text-white">
            Architecture: Offline-First Client Storage
          </span>
        </div>
      </div>

      {/* Music Providers & Audio APIs */}
      <div className="space-y-4">
        <h2 className="text-lg font-bold text-white flex items-center gap-2.5">
          <Radio size={20} className="text-arclune-crimson-peak" />
          <span>Supported Providers & Audio APIs</span>
        </h2>
        <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
          {providers.map((p, idx) => (
            <div
              key={idx}
              className="p-5 rounded-2xl bg-arclune-surface/40 border border-white/5 hover:border-arclune-crimson/30 transition-all duration-150 flex flex-col justify-between space-y-3"
            >
              <div>
                <div className="flex items-center justify-between gap-2 mb-1.5">
                  <h3 className="text-sm font-semibold text-white">{p.name}</h3>
                  <span className="text-[10px] px-2 py-0.5 rounded-full bg-white/5 border border-white/10 text-arclune-text-muted font-medium">
                    {p.badge}
                  </span>
                </div>
                <p className="text-xs text-arclune-text-secondary leading-relaxed">
                  {p.description}
                </p>
              </div>
              <a
                href={p.url}
                target="_blank"
                rel="noopener noreferrer"
                className="inline-flex items-center gap-1.5 text-[11px] text-arclune-crimson-peak hover:underline font-medium pt-1"
              >
                <Globe size={12} />
                <span>Visit {p.name}</span>
              </a>
            </div>
          ))}
        </div>
      </div>

      {/* Libraries & Frameworks */}
      <div className="space-y-4">
        <h2 className="text-lg font-bold text-white flex items-center gap-2.5">
          <Shield size={20} className="text-arclune-crimson-peak" />
          <span>Core Technologies & Open Source Libraries</span>
        </h2>
        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-3">
          {frameworks.map((f, idx) => (
            <div
              key={idx}
              className="p-4 rounded-xl bg-arclune-surface/30 border border-white/5 space-y-1"
            >
              <h4 className="text-xs font-bold text-white">{f.name}</h4>
              <p className="text-[11px] text-arclune-text-muted leading-snug">{f.role}</p>
            </div>
          ))}
        </div>
      </div>

      {/* License & Rights Transparency */}
      <div className="p-6 rounded-2xl bg-white/5 border border-white/5 text-xs text-arclune-text-muted space-y-3">
        <h3 className="text-xs font-bold text-white uppercase tracking-wider flex items-center gap-2">
          <Shield size={14} className="text-arclune-crimson-peak" />
          <span>Software Licensing & Content Rights</span>
        </h3>
        <p className="leading-relaxed">
          The Arclune application codebase and user interface designs are authored by <strong>Saa'ad</strong> and released under the MIT License.
        </p>
        <p className="leading-relaxed">
          Underlying open-source frameworks and libraries (such as React, TypeScript, Tailwind CSS, Lucide, Express, and ExoPlayer) are used under their respective open-source licenses (MIT, Apache 2.0, and BSD-3-Clause).
        </p>
        <p className="leading-relaxed">
          Music audio recordings, album artwork, track metadata, and synchronized lyric transcripts remain the sole intellectual property of their respective creators, publishers, and upstream music services. Content is accessed through public domain archives, Creative Commons licenses, decentralized audio protocols, or documented developer API terms of use.
        </p>
      </div>
    </div>
  );
};
