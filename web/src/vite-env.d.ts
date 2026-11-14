/// <reference types="vite/client" />

interface ImportMetaEnv {
  readonly VITE_BACKEND_URL?: string;
  readonly VITE_AUDIUS_BASE_URL?: string;
  readonly VITE_AUDIUS_APP_NAME?: string;
  readonly VITE_ITUNES_BASE_URL?: string;
}

interface ImportMeta {
  readonly env: ImportMetaEnv;
}

declare const __BUILD_INFO__: {
  readonly version: string;
  readonly buildTime: string;
  readonly commitHash: string;
};
