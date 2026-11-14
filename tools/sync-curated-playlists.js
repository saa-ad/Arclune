#!/usr/bin/env node

/**
 * Sync Curated Playlists from Web Source of Truth to Android Assets
 *
 * Source of Truth: web/src/services/storage/DeveloperGiftPlaylists.ts
 * Destination 1:  app/src/main/assets/playlists/curated_playlists.json (Android runtime)
 * Destination 2:  app/src/main/resources/playlists/curated_playlists.json (JVM unit test classpath)
 */

const fs = require('fs');
const path = require('path');

const projectRoot = path.resolve(__dirname, '..');
const jitiPath = path.join(projectRoot, 'web', 'node_modules', 'jiti');
const webSourcePath = path.join(projectRoot, 'web', 'src', 'services', 'storage', 'DeveloperGiftPlaylists.ts');
const androidAssetDir = path.join(projectRoot, 'app', 'src', 'main', 'assets', 'playlists');
const androidResourceDir = path.join(projectRoot, 'app', 'src', 'main', 'resources', 'playlists');

if (!fs.existsSync(webSourcePath)) {
  console.error(`[sync-curated-playlists] Error: Web source file not found at ${webSourcePath}`);
  process.exit(1);
}

const jiti = require(jitiPath)(projectRoot);
const devGiftModule = jiti(webSourcePath);

const playlist1 = devGiftModule.INITIAL_DEVELOPER_GIFT_PLAYLIST_1;
const playlist2 = devGiftModule.INITIAL_DEVELOPER_GIFT_PLAYLIST_2;

if (!playlist1 || !playlist2) {
  console.error('[sync-curated-playlists] Error: Could not find INITIAL_DEVELOPER_GIFT_PLAYLIST_1 or INITIAL_DEVELOPER_GIFT_PLAYLIST_2');
  process.exit(1);
}

const curatedPlaylists = [
  {
    id: playlist1.id,
    title: playlist1.title,
    subtitle: playlist1.subtitle,
    description: playlist1.description,
    coverUrl: playlist1.coverUrl,
    isPinned: playlist1.isPinned,
    isCurated: playlist1.isCurated,
    createdAt: playlist1.createdAt,
    updatedAt: playlist1.updatedAt,
    tracks: playlist1.tracks.map(t => ({
      id: t.id,
      title: t.title,
      artist: t.artist,
      album: t.album,
      durationMs: t.durationMs,
      artworkUrl: t.artworkUrl,
      provider: t.provider,
      providerTrackId: t.providerTrackId,
      playbackType: t.playbackType,
      capabilities: t.capabilities || []
    }))
  },
  {
    id: playlist2.id,
    title: playlist2.title,
    subtitle: playlist2.subtitle,
    description: playlist2.description,
    coverUrl: playlist2.coverUrl,
    isPinned: playlist2.isPinned,
    isCurated: playlist2.isCurated,
    createdAt: playlist2.createdAt,
    updatedAt: playlist2.updatedAt,
    tracks: playlist2.tracks.map(t => ({
      id: t.id,
      title: t.title,
      artist: t.artist,
      album: t.album,
      durationMs: t.durationMs,
      artworkUrl: t.artworkUrl,
      provider: t.provider,
      providerTrackId: t.providerTrackId,
      playbackType: t.playbackType,
      capabilities: t.capabilities || []
    }))
  }
];

const jsonOutput = JSON.stringify(curatedPlaylists, null, 2);

[androidAssetDir, androidResourceDir].forEach(dir => {
  if (!fs.existsSync(dir)) {
    fs.mkdirSync(dir, { recursive: true });
  }
});

const assetFile = path.join(androidAssetDir, 'curated_playlists.json');
const resourceFile = path.join(androidResourceDir, 'curated_playlists.json');

fs.writeFileSync(assetFile, jsonOutput + '\n', 'utf8');
fs.writeFileSync(resourceFile, jsonOutput + '\n', 'utf8');

console.log(`[sync-curated-playlists] Successfully synced 2 curated playlists:`);
console.log(`  1. "${playlist1.title}" (${playlist1.tracks.length} tracks) -> ID: ${playlist1.id}`);
console.log(`  2. "${playlist2.title}" (${playlist2.tracks.length} tracks) -> ID: ${playlist2.id}`);
console.log(`  Saved to:`);
console.log(`    - ${assetFile}`);
console.log(`    - ${resourceFile}`);
