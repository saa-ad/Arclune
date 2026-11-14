import { StoredPlaylist } from './StorageTypes';
import { Track } from '../../types';

export const DEV_GIFT_PLAYLIST_1_ID = 'dev-gift-dil-se';
export const DEV_GIFT_PLAYLIST_2_ID = 'dev-gift-somewhere-between';

export const DEV_GIFT_PLAYLIST_IDS = new Set([DEV_GIFT_PLAYLIST_1_ID, DEV_GIFT_PLAYLIST_2_ID]);

export const DIL_SE_TRACKS: Track[] = [
  {
    id: 'jiosaavn:9-spl1EK',
    title: 'Maikhana',
    artist: 'Aric',
    album: 'Maikhana',
    durationMs: 147000,
    artworkUrl: 'https://c.saavncdn.com/916/Maikhana-Hindi-2026-20260805202809-500x500.jpg',
    provider: 'jiosaavn',
    providerTrackId: '9-spl1EK',
    playbackType: 'full',
    capabilities: ['SEARCH', 'METADATA', 'STREAM', 'LYRICS']
  },
  {
    id: 'jiosaavn:M0BSUtZd',
    title: 'I Met Her Again',
    artist: 'Maan Panu & Tav',
    album: 'I Met Her Again',
    durationMs: 216000,
    artworkUrl: 'https://c.saavncdn.com/470/I-Met-Her-Again-Hindi-2026-20260916181511-500x500.jpg',
    provider: 'jiosaavn',
    providerTrackId: 'M0BSUtZd',
    playbackType: 'full',
    capabilities: ['SEARCH', 'METADATA', 'STREAM']
  },
  {
    id: 'jiosaavn:toFSmKvK',
    title: 'Ansuna',
    artist: 'Rishabh Vyas',
    album: 'Ansuna',
    durationMs: 201000,
    artworkUrl: 'https://c.saavncdn.com/621/Ansuna-English-2026-20260616193030-500x500.jpg',
    provider: 'jiosaavn',
    providerTrackId: 'toFSmKvK',
    playbackType: 'full',
    capabilities: ['SEARCH', 'METADATA', 'STREAM']
  },
  {
    id: 'jiosaavn:-FTwmpbp',
    title: 'Nafrat',
    artist: 'Darshan Raval',
    album: 'I Loved You',
    durationMs: 214000,
    artworkUrl: 'https://c.saavncdn.com/631/I-Loved-You-Hindi-2025-20251013195634-500x500.jpg',
    provider: 'jiosaavn',
    providerTrackId: '-FTwmpbp',
    playbackType: 'full',
    capabilities: ['SEARCH', 'METADATA', 'STREAM', 'LYRICS']
  },
  {
    id: 'jiosaavn:0zdT1ESD',
    title: 'O Re Bewafa',
    artist: 'Asad Naeem',
    album: 'O Re Bewafa',
    durationMs: 175000,
    artworkUrl: 'https://c.saavncdn.com/420/O-Re-Bewafa-Urdu-2026-20261029163236-500x500.jpg',
    provider: 'jiosaavn',
    providerTrackId: '0zdT1ESD',
    playbackType: 'full',
    capabilities: ['SEARCH', 'METADATA', 'STREAM']
  },
  {
    id: 'jiosaavn:l5dvt7-f',
    title: 'PYAAR?',
    artist: 'Naam Sujal & Aditya Pushkarna',
    album: 'MTV Hustle 4 - Episode 14',
    durationMs: 205000,
    artworkUrl: 'https://c.saavncdn.com/116/MTV-Hustle-4-Episode-14-Hindi-2024-20241201174201-500x500.jpg',
    provider: 'jiosaavn',
    providerTrackId: 'l5dvt7-f',
    playbackType: 'full',
    capabilities: ['SEARCH', 'METADATA', 'STREAM', 'LYRICS']
  },
  {
    id: 'jiosaavn:Omx5LuZc',
    title: 'Khamoshi',
    artist: 'Munawar Faruqui & Farhan Khan',
    album: 'Khamoshi',
    durationMs: 225000,
    artworkUrl: 'https://c.saavncdn.com/957/Khamoshi-Hindi-2022-20220211102434-500x500.jpg',
    provider: 'jiosaavn',
    providerTrackId: 'Omx5LuZc',
    playbackType: 'full',
    capabilities: ['SEARCH', 'METADATA', 'STREAM', 'LYRICS']
  },
  {
    id: 'jiosaavn:JA9nko9Z',
    title: 'Cigarette',
    artist: 'Farhan Khan & Mr.Doss',
    album: 'Alif Laila',
    durationMs: 215000,
    artworkUrl: 'https://c.saavncdn.com/423/Alif-Laila-Hindi-2025-20250919125632-500x500.jpg',
    provider: 'jiosaavn',
    providerTrackId: 'JA9nko9Z',
    playbackType: 'full',
    capabilities: ['SEARCH', 'METADATA', 'STREAM', 'LYRICS']
  },
  {
    id: 'jiosaavn:8tbgtHVB',
    title: 'Tum Se Tum Tak',
    artist: 'Niyam',
    album: 'Tum Se Tum Tak',
    durationMs: 157000,
    artworkUrl: 'https://c.saavncdn.com/236/Tum-Se-Tum-Tak-Hindi-2026-20261009224746-500x500.jpg',
    provider: 'jiosaavn',
    providerTrackId: '8tbgtHVB',
    playbackType: 'full',
    capabilities: ['SEARCH', 'METADATA', 'STREAM']
  },
  {
    id: 'jiosaavn:Sk9cDcWn',
    title: 'Koi Apna Hoga',
    artist: 'Tony Kakkar',
    album: 'Koi Apna Hoga',
    durationMs: 134000,
    artworkUrl: 'https://c.saavncdn.com/843/Koi-Apna-Hoga-Hindi-2025-20250421133547-500x500.jpg',
    provider: 'jiosaavn',
    providerTrackId: 'Sk9cDcWn',
    playbackType: 'full',
    capabilities: ['SEARCH', 'METADATA', 'STREAM']
  },
  {
    id: 'jiosaavn:bCBGhdun',
    title: 'Dua',
    artist: 'Hardbone Boy, Sinash',
    album: 'Dua',
    durationMs: 153000,
    artworkUrl: 'https://c.saavncdn.com/945/Dua-Hindi-2025-20250812053648-500x500.jpg',
    provider: 'jiosaavn',
    providerTrackId: 'bCBGhdun',
    playbackType: 'full',
    capabilities: ['SEARCH', 'METADATA', 'STREAM']
  },
  {
    id: 'jiosaavn:L5ZBgl5T',
    title: 'Barsaat',
    artist: 'Banjaare & Roni',
    album: 'Barsaat',
    durationMs: 185000,
    artworkUrl: 'https://c.saavncdn.com/236/Barsaat-Unknown-2026-20260708180612-500x500.jpg',
    provider: 'jiosaavn',
    providerTrackId: 'L5ZBgl5T',
    playbackType: 'full',
    capabilities: ['SEARCH', 'METADATA', 'STREAM', 'LYRICS']
  }
];

export const SOMEWHERE_BETWEEN_TRACKS: Track[] = [
  {
    id: 'jiosaavn:lI-UlXSP',
    title: 'Notion',
    artist: 'The Rare Occasions',
    album: 'Notion',
    durationMs: 195000,
    artworkUrl: 'https://c.saavncdn.com/576/Notion-English-2021-20211201233758-500x500.jpg',
    provider: 'jiosaavn',
    providerTrackId: 'lI-UlXSP',
    playbackType: 'full',
    capabilities: ['SEARCH', 'METADATA', 'STREAM', 'LYRICS']
  },
  {
    id: 'jiosaavn:Y40_BDwl',
    title: 'Sailor Song',
    artist: 'Gigi Perez',
    album: 'Sailor Song',
    durationMs: 211000,
    artworkUrl: 'https://c.saavncdn.com/366/Sailor-Song-English-2024-20240925043104-500x500.jpg',
    provider: 'jiosaavn',
    providerTrackId: 'Y40_BDwl',
    playbackType: 'full',
    capabilities: ['SEARCH', 'METADATA', 'STREAM', 'LYRICS']
  },
  {
    id: 'jiosaavn:GNxqbRJY',
    title: 'her',
    artist: 'JVKE',
    album: 'her',
    durationMs: 171000,
    artworkUrl: 'https://c.saavncdn.com/360/her-English-2024-20240829140035-500x500.jpg',
    provider: 'jiosaavn',
    providerTrackId: 'GNxqbRJY',
    playbackType: 'full',
    capabilities: ['SEARCH', 'METADATA', 'STREAM', 'LYRICS']
  },
  {
    id: 'jiosaavn:KijrbCL6',
    title: 'Dance With The Devil',
    artist: 'Immortal Technique',
    album: 'Revolutionary, Vol. 1',
    durationMs: 579000,
    artworkUrl: 'https://c.saavncdn.com/694/Revolutionary-Vol-1-English-2001-20220928191823-500x500.jpg',
    provider: 'jiosaavn',
    providerTrackId: 'KijrbCL6',
    playbackType: 'full',
    capabilities: ['SEARCH', 'METADATA', 'STREAM', 'LYRICS']
  },
  {
    id: 'jiosaavn:t5wDsWew',
    title: 'Chamber Of Reflections',
    artist: 'Mac DeMarco',
    album: 'Salad Days',
    durationMs: 232000,
    artworkUrl: 'https://c.saavncdn.com/495/Salad-Days-English-2014-20260711040721-500x500.jpg',
    provider: 'jiosaavn',
    providerTrackId: 't5wDsWew',
    playbackType: 'full',
    capabilities: ['SEARCH', 'METADATA', 'STREAM', 'LYRICS']
  },
  {
    id: 'jiosaavn:EPBDk0UM',
    title: 'Until I Found You',
    artist: 'Stephen Sanchez',
    album: 'Until I Found You',
    durationMs: 178000,
    artworkUrl: 'https://c.saavncdn.com/000/Until-I-Found-You-English-2021-20210901105938-500x500.jpg',
    provider: 'jiosaavn',
    providerTrackId: 'EPBDk0UM',
    playbackType: 'full',
    capabilities: ['SEARCH', 'METADATA', 'STREAM', 'LYRICS']
  },
  {
    id: 'jiosaavn:KENvMBbc',
    title: "Where'd All the Time Go",
    artist: 'Dr. Dog',
    album: 'Shame, Shame (Deluxe Edition)',
    durationMs: 234000,
    artworkUrl: 'https://c.saavncdn.com/450/Shame-Shame-Deluxe-Edition-English-2010-20230921031142-500x500.jpg',
    provider: 'jiosaavn',
    providerTrackId: 'KENvMBbc',
    playbackType: 'full',
    capabilities: ['SEARCH', 'METADATA', 'STREAM', 'LYRICS']
  },
  {
    id: 'jiosaavn:oA9tb9sB',
    title: 'Dracula',
    artist: 'Tame Impala',
    album: 'Dracula (with JENNIE) + Instrumental',
    durationMs: 205000,
    artworkUrl: 'https://c.saavncdn.com/592/Dracula-Remix-Instrumental-English-2026-20260429221757-500x500.jpg',
    provider: 'jiosaavn',
    providerTrackId: 'oA9tb9sB',
    playbackType: 'full',
    capabilities: ['SEARCH', 'METADATA', 'STREAM', 'LYRICS']
  },
  {
    id: 'jiosaavn:eBvHvDYw',
    title: 'back to friends',
    artist: 'sombr',
    album: 'back to friends',
    durationMs: 199000,
    artworkUrl: 'https://c.saavncdn.com/118/back-to-friends-English-2024-20241224113822-500x500.jpg',
    provider: 'jiosaavn',
    providerTrackId: 'eBvHvDYw',
    playbackType: 'full',
    capabilities: ['SEARCH', 'METADATA', 'STREAM', 'LYRICS']
  },
  {
    id: 'jiosaavn:agwq8RJ9',
    title: 'babydoll',
    artist: 'Dominic Fike',
    album: "Don't Forget About Me, Demos",
    durationMs: 98000,
    artworkUrl: 'https://c.saavncdn.com/168/Don-t-Forget-About-Me-Demos-English-2020-20200107235155-500x500.jpg',
    provider: 'jiosaavn',
    providerTrackId: 'agwq8RJ9',
    playbackType: 'full',
    capabilities: ['SEARCH', 'METADATA', 'STREAM', 'LYRICS']
  },
  {
    id: 'jiosaavn:8msKqEsu',
    title: 'Self Aware',
    artist: 'Temper City',
    album: 'Self Aware',
    durationMs: 180000,
    artworkUrl: 'https://c.saavncdn.com/353/Self-Aware-English-2026-20260417063113-500x500.jpg',
    provider: 'jiosaavn',
    providerTrackId: '8msKqEsu',
    playbackType: 'full',
    capabilities: ['SEARCH', 'METADATA', 'STREAM']
  }
];

export const INITIAL_DEVELOPER_GIFT_PLAYLIST_1: StoredPlaylist = {
  id: DEV_GIFT_PLAYLIST_1_ID,
  title: 'Dil Se, For You',
  subtitle: 'A gift from the developer.',
  description:
    'A little collection of songs worth keeping close. Put together by the developer, with a mix of voices, stories and melodies. Hope you find something here that stays with you.',
  coverUrl: DIL_SE_TRACKS[0]?.artworkUrl,
  isPinned: true,
  isCurated: true,
  createdAt: 1700000000000,
  updatedAt: 1700000000000,
  tracks: DIL_SE_TRACKS
};

export const INITIAL_DEVELOPER_GIFT_PLAYLIST_2: StoredPlaylist = {
  id: DEV_GIFT_PLAYLIST_2_ID,
  title: 'Somewhere Between',
  subtitle: 'A gift from the developer.',
  description:
    'For the moments between everything else. Different sounds, different perspectives, and songs that deserve a place in your library. Curated with care by the developer.',
  coverUrl: SOMEWHERE_BETWEEN_TRACKS[0]?.artworkUrl,
  isPinned: true,
  isCurated: true,
  createdAt: 1700000000001,
  updatedAt: 1700000000001,
  tracks: SOMEWHERE_BETWEEN_TRACKS
};
