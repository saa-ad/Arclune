import { NavView } from '../../types';

export interface RouteState {
  view: NavView;
  playlistId: string;
  query: string;
}

export const VALID_VIEWS: readonly NavView[] = [
  'home',
  'discover',
  'search',
  'library',
  'liked',
  'playlist',
  'android',
  'credits',
  'misc'
] as const;

export const DEFAULT_ROUTE: RouteState = {
  view: 'home',
  playlistId: '',
  query: ''
};

/**
 * Parses route state (view, playlistId, search query) from a browser URL hash.
 * Handles paths such as:
 * - "" | "#" | "#/" | "#home" -> view: 'home'
 * - "#discover" -> view: 'discover'
 * - "#search?q=ambient" -> view: 'search', query: 'ambient'
 * - "#playlist?id=pl-123" -> view: 'playlist', playlistId: 'pl-123'
 * - "#invalid-path" -> falls back safely to 'home'
 */
export function parseRouteFromHash(hash: string): RouteState {
  if (!hash || typeof hash !== 'string') {
    return { ...DEFAULT_ROUTE };
  }

  const cleanHash = hash.replace(/^#\/?/, '').trim();
  if (!cleanHash) {
    return { ...DEFAULT_ROUTE };
  }

  const [rawView, queryString] = cleanHash.split('?');
  const viewPart = (rawView || '').toLowerCase().trim();
  const searchParams = new URLSearchParams(queryString || '');

  const q = searchParams.get('q') || '';
  const id = searchParams.get('id') || '';

  const isValidView = VALID_VIEWS.includes(viewPart as NavView);
  if (!isValidView) {
    return { ...DEFAULT_ROUTE };
  }

  return {
    view: viewPart as NavView,
    playlistId: id,
    query: q
  };
}

/**
 * Formats route state into a canonical URL hash string.
 * Example outputs:
 * - 'home' -> '#home'
 * - 'playlist', 'dev-gift-1' -> '#playlist?id=dev-gift-1'
 * - 'search', undefined, 'chill' -> '#search?q=chill'
 */
export function formatHashFromRoute(
  view: NavView,
  playlistId?: string,
  query?: string
): string {
  if (view === 'playlist' && playlistId) {
    return `#playlist?id=${encodeURIComponent(playlistId)}`;
  }

  if (view === 'search' && query) {
    return `#search?q=${encodeURIComponent(query)}`;
  }

  return `#${view}`;
}

/**
 * Subscribes to browser popstate and hashchange events to ensure bidirectional synchronization
 * between browser navigation (Back, Forward, Direct URL, Reload) and application state.
 */
export function setupBrowserNavigationListener(
  onRouteChanged: (route: RouteState) => void
): () => void {
  if (typeof window === 'undefined') {
    return () => {};
  }

  const handleNavigationEvent = () => {
    const currentHash = window.location.hash;
    const parsed = parseRouteFromHash(currentHash);
    onRouteChanged(parsed);
  };

  window.addEventListener('popstate', handleNavigationEvent);
  window.addEventListener('hashchange', handleNavigationEvent);

  return () => {
    window.removeEventListener('popstate', handleNavigationEvent);
    window.removeEventListener('hashchange', handleNavigationEvent);
  };
}
