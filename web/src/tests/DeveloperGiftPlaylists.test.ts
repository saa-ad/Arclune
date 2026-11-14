import { describe, it, expect, beforeEach } from 'vitest';
import { PlaylistsRepository } from '../services/storage/PlaylistsRepository';
import { IndexedDbClient } from '../services/storage/IndexedDbClient';
import {
  DEV_GIFT_PLAYLIST_1_ID,
  DEV_GIFT_PLAYLIST_2_ID,
  DIL_SE_TRACKS,
  SOMEWHERE_BETWEEN_TRACKS,
  INITIAL_DEVELOPER_GIFT_PLAYLIST_1,
  INITIAL_DEVELOPER_GIFT_PLAYLIST_2
} from '../services/storage/DeveloperGiftPlaylists';

describe('Developer Gift Playlists (Phase 8.6)', () => {
  let dbClient: IndexedDbClient;
  let repo: PlaylistsRepository;

  beforeEach(() => {
    // IndexedDbClient in memory mode (node environment)
    dbClient = new IndexedDbClient();
    repo = new PlaylistsRepository(dbClient);
  });

  // Track counts and exact order verification
  it('Playlist One has exactly 12 tracks in the required order', () => {
    expect(DIL_SE_TRACKS).toHaveLength(12);

    const expectedOrder = [
      { title: 'Maikhana', artist: 'Aric' },
      { title: 'I Met Her Again', artist: 'Maan Panu & Tav' },
      { title: 'Ansuna', artist: 'Rishabh Vyas' },
      { title: 'Nafrat', artist: 'Darshan Raval' },
      { title: 'O Re Bewafa', artist: 'Asad Naeem' },
      { title: 'PYAAR?', artist: 'Naam Sujal & Aditya Pushkarna' },
      { title: 'Khamoshi', artist: 'Munawar Faruqui & Farhan Khan' },
      { title: 'Cigarette', artist: 'Farhan Khan & Mr.Doss' },
      { title: 'Tum Se Tum Tak', artist: 'Niyam' },
      { title: 'Koi Apna Hoga', artist: 'Tony Kakkar' },
      { title: 'Dua', artist: 'Hardbone Boy, Sinash' },
      { title: 'Barsaat', artist: 'Banjaare & Roni' }
    ];

    expectedOrder.forEach((expected, index) => {
      expect(DIL_SE_TRACKS[index].title).toBe(expected.title);
      expect(DIL_SE_TRACKS[index].artist).toBe(expected.artist);
    });
  });

  it('Playlist Two has exactly 11 tracks in the required order', () => {
    expect(SOMEWHERE_BETWEEN_TRACKS).toHaveLength(11);

    const expectedOrder = [
      { title: 'Notion', artist: 'The Rare Occasions' },
      { title: 'Sailor Song', artist: 'Gigi Perez' },
      { title: 'her', artist: 'JVKE' },
      { title: 'Dance With The Devil', artist: 'Immortal Technique' },
      { title: 'Chamber Of Reflections', artist: 'Mac DeMarco' },
      { title: 'Until I Found You', artist: 'Stephen Sanchez' },
      { title: "Where'd All the Time Go", artist: 'Dr. Dog' },
      { title: 'Dracula', artist: 'Tame Impala' },
      { title: 'back to friends', artist: 'sombr' },
      { title: 'babydoll', artist: 'Dominic Fike' },
      { title: 'Self Aware', artist: 'Temper City' }
    ];

    expectedOrder.forEach((expected, index) => {
      expect(SOMEWHERE_BETWEEN_TRACKS[index].title).toBe(expected.title);
      expect(SOMEWHERE_BETWEEN_TRACKS[index].artist).toBe(expected.artist);
    });
  });

  it('Curated playlist titles, descriptions, and developer attribution are correct', () => {
    expect(INITIAL_DEVELOPER_GIFT_PLAYLIST_1.title).toBe('Dil Se, For You');
    expect(INITIAL_DEVELOPER_GIFT_PLAYLIST_1.subtitle).toBe('A gift from the developer.');
    expect(INITIAL_DEVELOPER_GIFT_PLAYLIST_1.description).toContain('A little collection of songs worth keeping close.');

    expect(INITIAL_DEVELOPER_GIFT_PLAYLIST_2.title).toBe('Somewhere Between');
    expect(INITIAL_DEVELOPER_GIFT_PLAYLIST_2.subtitle).toBe('A gift from the developer.');
    expect(INITIAL_DEVELOPER_GIFT_PLAYLIST_2.description).toContain('For the moments between everything else.');
  });

  it('seeds both developer gift playlists on clean installation', async () => {
    const playlists = await repo.getAll();

    expect(playlists.length).toBeGreaterThanOrEqual(2);
    const p1 = playlists.find(p => p.id === DEV_GIFT_PLAYLIST_1_ID);
    const p2 = playlists.find(p => p.id === DEV_GIFT_PLAYLIST_2_ID);

    expect(p1).toBeDefined();
    expect(p1?.title).toBe('Dil Se, For You');
    expect(p1?.trackCount).toBe(12);
    expect(p1?.isCurated).toBe(true);

    expect(p2).toBeDefined();
    expect(p2?.title).toBe('Somewhere Between');
    expect(p2?.trackCount).toBe(11);
    expect(p2?.isCurated).toBe(true);
  });

  it('seeding is idempotent: repeated calls never create duplicate playlists', async () => {
    // Call 1
    await repo.getAll();
    // Call 2
    await repo.ensureCuratedPlaylistsSeeded();
    // Call 3
    const playlists = await repo.getAll();

    const p1Count = playlists.filter(p => p.id === DEV_GIFT_PLAYLIST_1_ID).length;
    const p2Count = playlists.filter(p => p.id === DEV_GIFT_PLAYLIST_2_ID).length;

    expect(p1Count).toBe(1);
    expect(p2Count).toBe(1);
  });

  it('preserves existing user-created playlists without modification', async () => {
    // User creates a custom playlist first
    const custom = await repo.create('My Synthwave Mix', 'Retro synth tunes');

    // Retrieve all playlists (triggers seeding)
    const playlists = await repo.getAll();

    const foundCustom = playlists.find(p => p.id === custom.id);
    expect(foundCustom).toBeDefined();
    expect(foundCustom?.title).toBe('My Synthwave Mix');

    // Both dev gift playlists also exist
    expect(playlists.find(p => p.id === DEV_GIFT_PLAYLIST_1_ID)).toBeDefined();
    expect(playlists.find(p => p.id === DEV_GIFT_PLAYLIST_2_ID)).toBeDefined();
  });

  it('prevents deletion of developer gift playlists', async () => {
    await repo.getAll();

    await expect(repo.delete(DEV_GIFT_PLAYLIST_1_ID)).rejects.toThrow(/Cannot delete/);
    await expect(repo.delete(DEV_GIFT_PLAYLIST_2_ID)).rejects.toThrow(/Cannot delete/);

    const playlists = await repo.getAll();
    expect(playlists.some(p => p.id === DEV_GIFT_PLAYLIST_1_ID)).toBe(true);
  });

  it('tracks can be added to user playlists from gift playlists without mutating the gift playlist', async () => {
    await repo.getAll();
    const userPl = await repo.create('Favorites Subset');

    const sampleGiftTrack = DIL_SE_TRACKS[0];
    const updatedUserPl = await repo.addTrack(userPl.id, sampleGiftTrack);

    expect(updatedUserPl.tracks).toHaveLength(1);
    expect(updatedUserPl.tracks[0].title).toBe('Maikhana');

    // Gift playlist is untouched
    const giftPl = await repo.getById(DEV_GIFT_PLAYLIST_1_ID);
    expect(giftPl?.tracks).toHaveLength(12);
  });
});
