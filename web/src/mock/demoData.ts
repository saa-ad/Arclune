import { Track, Playlist, GenreCategory, SyncedLyricLine } from '../types';

export const DEMO_TRACKS: Track[] = [
  {
    id: 'track-1',
    title: 'Crimson Horizon',
    artist: 'Aero Resonance',
    album: 'Atmospheres Vol. 1',
    durationMs: 234000,
    isLiked: false,
    provider: 'arclune-catalog',
    playbackType: 'full',
    streamUri: 'https://www.soundhelix.com/examples/mp3/SoundHelix-Song-1.mp3',
    capabilities: ['STREAM', 'METADATA']
  },
  {
    id: 'track-2',
    title: 'Midnight Transmission',
    artist: 'Lunar Static',
    album: 'Frequencies After Dark',
    durationMs: 198000,
    isLiked: false,
    provider: 'arclune-catalog',
    playbackType: 'full',
    streamUri: 'https://www.soundhelix.com/examples/mp3/SoundHelix-Song-2.mp3',
    capabilities: ['STREAM', 'METADATA']
  },
  {
    id: 'track-3',
    title: 'Glass Reflection',
    artist: 'Sora Takahashi',
    album: 'Prisms of Light',
    durationMs: 275000,
    isLiked: false,
    provider: 'arclune-catalog',
    playbackType: 'full',
    streamUri: 'https://www.soundhelix.com/examples/mp3/SoundHelix-Song-3.mp3',
    capabilities: ['STREAM', 'METADATA']
  },
  {
    id: 'track-4',
    title: 'Aero Drift',
    artist: 'Skyline Architecture',
    album: 'Stratosphere EP',
    durationMs: 212000,
    isLiked: false,
    provider: 'arclune-catalog',
    playbackType: 'full',
    streamUri: 'https://www.soundhelix.com/examples/mp3/SoundHelix-Song-4.mp3',
    capabilities: ['STREAM', 'METADATA']
  },
  {
    id: 'track-5',
    title: 'Subtle Geometry',
    artist: 'Kanso Ensemble',
    album: 'Minimal Spaces',
    durationMs: 310000,
    isLiked: false,
    provider: 'arclune-catalog',
    playbackType: 'full',
    streamUri: 'https://www.soundhelix.com/examples/mp3/SoundHelix-Song-5.mp3',
    capabilities: ['STREAM', 'METADATA']
  },
  {
    id: 'track-6',
    title: 'Echoes in Burgundy',
    artist: 'Velvet Meridian',
    album: 'Nocturne Suite',
    durationMs: 245000,
    isLiked: false,
    provider: 'arclune-catalog',
    playbackType: 'full',
    streamUri: 'https://www.soundhelix.com/examples/mp3/SoundHelix-Song-6.mp3',
    capabilities: ['STREAM', 'METADATA']
  },
  {
    id: 'track-7',
    title: 'Orbit 04',
    artist: 'Starlight telemetry',
    album: 'Deep Voyage',
    durationMs: 288000,
    isLiked: false,
    provider: 'arclune-catalog',
    playbackType: 'full',
    streamUri: 'https://www.soundhelix.com/examples/mp3/SoundHelix-Song-7.mp3',
    capabilities: ['STREAM', 'METADATA']
  },
  {
    id: 'track-8',
    title: 'Paper Lanterns',
    artist: 'Kyoto Rain Club',
    album: 'Memories of Shijo',
    durationMs: 184000,
    isLiked: false,
    provider: 'arclune-catalog',
    playbackType: 'full',
    streamUri: 'https://www.soundhelix.com/examples/mp3/SoundHelix-Song-8.mp3',
    capabilities: ['STREAM', 'METADATA']
  }
];

export const DEMO_PLAYLISTS: Playlist[] = [
  {
    id: 'pl-1',
    title: 'Late Night Resonance',
    description: 'Deep crimson atmospheres, textured synthesizers, and midnight moods.',
    trackCount: 5,
    durationMs: 1229000,
    isPinned: true,
    tracks: [DEMO_TRACKS[0], DEMO_TRACKS[1], DEMO_TRACKS[3], DEMO_TRACKS[5], DEMO_TRACKS[6]]
  },
  {
    id: 'pl-2',
    title: 'Focus & Ambient Echoes',
    description: 'Minimal acoustic and electronic compositions for deep concentration.',
    trackCount: 4,
    durationMs: 1079000,
    isPinned: false,
    tracks: [DEMO_TRACKS[2], DEMO_TRACKS[4], DEMO_TRACKS[7], DEMO_TRACKS[0]]
  },
  {
    id: 'pl-3',
    title: 'Aero Sky Reverie',
    description: 'Luminous melodies, sparkling chords, and uplifting progressive arrangements.',
    trackCount: 3,
    durationMs: 734000,
    isPinned: false,
    tracks: [DEMO_TRACKS[3], DEMO_TRACKS[6], DEMO_TRACKS[1]]
  }
];

export const GENRE_CATEGORIES: GenreCategory[] = [
  {
    id: 'genre-ambient',
    name: 'Ambient & Drone',
    gradient: 'from-[#2A080C] to-[#160306]',
    iconName: 'Radio'
  },
  {
    id: 'genre-synthwave',
    name: 'Crimson Synth',
    gradient: 'from-[#420B15] to-[#1A0409]',
    iconName: 'Activity'
  },
  {
    id: 'genre-electronic',
    name: 'Minimal Deep Tech',
    gradient: 'from-[#22060B] to-[#120306]',
    iconName: 'Disc'
  },
  {
    id: 'genre-japanese',
    name: 'Neo Tokyo Lo-Fi',
    gradient: 'from-[#380E18] to-[#150408]',
    iconName: 'Sparkles'
  },
  {
    id: 'genre-focus',
    name: 'Acoustic Solitude',
    gradient: 'from-[#2C1014] to-[#140608]',
    iconName: 'Coffee'
  },
  {
    id: 'genre-cinematic',
    name: 'Cinematic Darkness',
    gradient: 'from-[#3A0713] to-[#180308]',
    iconName: 'Film'
  }
];

export const DEMO_GENRES = GENRE_CATEGORIES;

export const DEMO_LYRICS: SyncedLyricLine[] = [
  { timeMs: 0, text: '••• Instrumental Intro •••' },
  { timeMs: 12000, text: 'Across the glowing neon sea' },
  { timeMs: 24000, text: 'Static pulses through the night' },
  { timeMs: 38000, text: 'Reflections cast in burgundy' },
  { timeMs: 52000, text: 'A silhouette dissolved in light' },
  { timeMs: 68000, text: 'We breathe between the frequencies' },
  { timeMs: 84000, text: 'Echoes linger where you stood' },
  { timeMs: 102000, text: 'In the cold electric morning' },
  { timeMs: 120000, text: 'Nothing lost, but understood' },
  { timeMs: 140000, text: '••• Synthesizer Solo •••' },
  { timeMs: 180000, text: 'Fade into the crimson dusk' }
];
