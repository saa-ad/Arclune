import { describe, it, expect, beforeEach, afterEach } from 'vitest';
import {
  parseRouteFromHash,
  formatHashFromRoute,
  setupBrowserNavigationListener,
  DEFAULT_ROUTE,
  VALID_VIEWS
} from '../services/navigation/AppRouter';
import {
  getPlaybackController,
  resetGlobalPlaybackController
} from '../services/player/PlaybackContext';
import { Track } from '../types';

// Lightweight window & event simulation for node test environment
class MockEvent {
  type: string;
  constructor(type: string) {
    this.type = type;
  }
}

const createMockWindow = () => {
  const listeners = new Map<string, Set<Function>>();
  return {
    location: { hash: '' },
    addEventListener(type: string, listener: Function) {
      if (!listeners.has(type)) listeners.set(type, new Set());
      listeners.get(type)!.add(listener);
    },
    removeEventListener(type: string, listener: Function) {
      listeners.get(type)?.delete(listener);
    },
    dispatchEvent(event: { type: string }) {
      listeners.get(event.type)?.forEach(cb => cb(event));
    }
  };
};

describe('Phase 8.9 — Creator Attribution, Playback State Cleanup & Browser Navigation Suite', () => {
  let originalWindow: any;

  beforeEach(() => {
    resetGlobalPlaybackController();
    originalWindow = (globalThis as any).window;
    (globalThis as any).window = createMockWindow();
    (globalThis as any).PopStateEvent = MockEvent;
    (globalThis as any).HashChangeEvent = MockEvent;
  });

  afterEach(() => {
    (globalThis as any).window = originalWindow;
  });

  // ── 1. Initial Playback State & Crimson Horizon Elimination ───────────

  describe('1. Clean Initial Playback State (Crimson Horizon Elimination)', () => {
    it('initializes global playback controller with empty tracks and currentTrack === null', () => {
      const controller = getPlaybackController();
      const state = controller.getState();

      expect(state.currentTrack).toBeNull();
      expect(state.status).toBe('idle');
      expect(state.isPlaying).toBe(false);
      expect(state.isLoading).toBe(false);
      expect(controller.getQueue()).toEqual([]);
    });

    it('guarantees that fresh visitors never receive Crimson Horizon or demo tracks in playback state', () => {
      const controller = getPlaybackController();
      const state = controller.getState();

      expect(state.currentTrack?.title).toBeUndefined();
      expect(state.currentTrack).toBeNull();
      expect(controller.getQueue().length).toBe(0);
    });

    it('populates currentTrack only when a genuine track is explicitly played', async () => {
      const controller = getPlaybackController();
      const realTrack: Track = {
        id: 'jamendo:999',
        title: 'Authentic Night Melody',
        artist: 'Saa\'ad Audio',
        album: 'Arclune Originals',
        durationMs: 210000,
        provider: 'jamendo',
        streamUri: 'https://example.com/audio.mp3',
        playbackType: 'full',
        capabilities: ['STREAM', 'METADATA']
      };
      const upcomingTrack: Track = {
        id: 'jamendo:1000',
        title: 'Upcoming Dawn Melody',
        artist: 'Saa\'ad Audio',
        album: 'Arclune Originals',
        durationMs: 200000,
        provider: 'jamendo',
        streamUri: 'https://example.com/audio2.mp3',
        playbackType: 'full',
        capabilities: ['STREAM', 'METADATA']
      };

      await controller.playTrack(realTrack, [realTrack, upcomingTrack]);
      const state = controller.getState();

      expect(state.currentTrack).not.toBeNull();
      expect(state.currentTrack?.id).toBe('jamendo:999');
      expect(state.currentTrack?.title).toBe('Authentic Night Melody');
      expect(controller.getQueue().length).toBe(1);
      expect(controller.getQueue()[0].id).toBe('jamendo:1000');
    });
  });

  // ── 2. Browser Back & Forward Navigation Routing ──────────────────────

  describe('2. Browser URL & History Synchronization (AppRouter)', () => {
    it('parses empty or root hashes to default home view', () => {
      expect(parseRouteFromHash('')).toEqual(DEFAULT_ROUTE);
      expect(parseRouteFromHash('#')).toEqual(DEFAULT_ROUTE);
      expect(parseRouteFromHash('#/')).toEqual(DEFAULT_ROUTE);
      expect(parseRouteFromHash('#home')).toEqual(DEFAULT_ROUTE);
    });

    it('parses all canonical top-level routes accurately', () => {
      for (const view of VALID_VIEWS) {
        if (view === 'home') continue;
        const result = parseRouteFromHash(`#${view}`);
        expect(result.view).toBe(view);
        expect(result.playlistId).toBe('');
        expect(result.query).toBe('');
      }
    });

    it('parses nested playlist route with id query parameter', () => {
      const parsed = parseRouteFromHash('#playlist?id=dev-gift-1');
      expect(parsed.view).toBe('playlist');
      expect(parsed.playlistId).toBe('dev-gift-1');
      expect(parsed.query).toBe('');
    });

    it('parses nested search route with search query parameter', () => {
      const parsed = parseRouteFromHash('#search?q=atmospheric%20beats');
      expect(parsed.view).toBe('search');
      expect(parsed.query).toBe('atmospheric beats');
      expect(parsed.playlistId).toBe('');
    });

    it('gracefully handles invalid, malformed, or hostile routes by falling back to home', () => {
      expect(parseRouteFromHash('#not-a-real-page')).toEqual(DEFAULT_ROUTE);
      expect(parseRouteFromHash('#../../../etc/passwd')).toEqual(DEFAULT_ROUTE);
      expect(parseRouteFromHash('#<script>alert(1)</script>')).toEqual(DEFAULT_ROUTE);
    });

    it('formats canonical route hashes correctly', () => {
      expect(formatHashFromRoute('home')).toBe('#home');
      expect(formatHashFromRoute('discover')).toBe('#discover');
      expect(formatHashFromRoute('library')).toBe('#library');
      expect(formatHashFromRoute('liked')).toBe('#liked');
      expect(formatHashFromRoute('android')).toBe('#android');
      expect(formatHashFromRoute('credits')).toBe('#credits');
      expect(formatHashFromRoute('misc')).toBe('#misc');
      expect(formatHashFromRoute('playlist', 'pl-sunset')).toBe('#playlist?id=pl-sunset');
      expect(formatHashFromRoute('search', undefined, 'lofi synth')).toBe('#search?q=lofi%20synth');
    });

    it('notifies route listeners when browser navigation events (popstate / hashchange) fire', () => {
      let notifiedRoute = '';
      const unsub = setupBrowserNavigationListener((route) => {
        notifiedRoute = route.view;
      });

      // Simulate browser navigation
      window.location.hash = '#credits';
      window.dispatchEvent(new HashChangeEvent('hashchange'));
      expect(notifiedRoute).toBe('credits');

      window.location.hash = '#discover';
      window.dispatchEvent(new PopStateEvent('popstate'));
      expect(notifiedRoute).toBe('discover');

      unsub();
    });

    it('preserves active playback engine state when navigating between routes', async () => {
      const controller = getPlaybackController();
      const track: Track = {
        id: 'audius:sample-1',
        title: 'Persistent Audio Track',
        artist: 'Ambient Field',
        album: 'Night Waves',
        durationMs: 195000,
        provider: 'audius',
        streamUri: 'https://example.com/audio.mp3',
        playbackType: 'full',
        capabilities: ['STREAM']
      };
      const upcoming: Track = {
        id: 'audius:sample-2',
        title: 'Upcoming Audio Track',
        artist: 'Ambient Field',
        album: 'Night Waves',
        durationMs: 180000,
        provider: 'audius',
        streamUri: 'https://example.com/audio2.mp3',
        playbackType: 'full',
        capabilities: ['STREAM']
      };

      await controller.playTrack(track, [track, upcoming]);

      // Simulate rapid route changes (Home -> Search -> Library -> Playlist -> Back -> Forward)
      const routes = ['#search', '#library', '#playlist?id=dev-gift-2', '#home', '#credits'];
      for (const hash of routes) {
        window.location.hash = hash;
        window.dispatchEvent(new PopStateEvent('popstate'));

        // Playback state and active queue MUST remain completely intact!
        const state = controller.getState();
        expect(state.currentTrack?.id).toBe('audius:sample-1');
        expect(controller.getQueue().length).toBe(1);
        expect(controller.getQueue()[0].id).toBe('audius:sample-2');
      }
    });
  });
});
