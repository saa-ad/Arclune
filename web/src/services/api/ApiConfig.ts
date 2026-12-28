/**
 * API configuration and endpoints for Arclune Web.
 * Base URLs are configurable via Vite environment variables.
 */

export const API_CONFIG = {
  get backendBaseUrl(): string {
    const rawEnv = (import.meta.env.VITE_BACKEND_URL as string | undefined)?.trim();
    // If explicitly set to an external remote URL (not localhost), respect it
    if (rawEnv && !rawEnv.includes('localhost') && !rawEnv.includes('127.0.0.1')) {
      return rawEnv;
    }
    // Dynamic runtime resolution: if accessed over LAN (e.g. 192.168.x.x), route to backend on that same host
    if (typeof window !== 'undefined' && window.location && window.location.hostname) {
      const hostname = window.location.hostname;
      const protocol = window.location.protocol || 'http:';
      return `${protocol}//${hostname}:8080`;
    }
    return rawEnv || 'http://localhost:8080';
  },
  get audiusBaseUrl(): string {
    return (import.meta.env.VITE_AUDIUS_BASE_URL as string) || 'https://discoveryprovider.audius.co/v1';
  },
  get audiusAppName(): string {
    return (import.meta.env.VITE_AUDIUS_APP_NAME as string) || 'arclune';
  },
  get itunesBaseUrl(): string {
    return (import.meta.env.VITE_ITUNES_BASE_URL as string) || 'https://itunes.apple.com';
  },
  get jamendoBaseUrl(): string {
    return (import.meta.env.VITE_JAMENDO_BASE_URL as string) || 'https://api.jamendo.com/v3.0';
  },
  get jamendoClientId(): string {
    return (import.meta.env.VITE_JAMENDO_CLIENT_ID as string) || '56d30c95';
  },
  get archiveOrgBaseUrl(): string {
    return (import.meta.env.VITE_ARCHIVE_ORG_BASE_URL as string) || 'https://archive.org';
  },
  defaultTimeoutMs: 10000,
  jiosaavnSearchTimeoutMs: 18000,
  jiosaavnTrackTimeoutMs: 15000,
  jiosaavnTimeouts: {
    searchMs: 18000,
    trackMs: 15000
  }
};
