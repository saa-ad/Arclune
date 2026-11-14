import { describe, it, expect, beforeEach } from 'vitest';
import { QueueManager } from '../services/player/QueueManager';
import { Track } from '../types';

const mockTracks: Track[] = [
  {
    id: 't-1',
    title: 'Track 1',
    artist: 'Artist 1',
    album: 'Album 1',
    durationMs: 180000,
    playbackType: 'full',
    streamUri: 'https://example.com/1.mp3'
  },
  {
    id: 't-2',
    title: 'Track 2',
    artist: 'Artist 2',
    album: 'Album 2',
    durationMs: 200000,
    playbackType: 'full',
    streamUri: 'https://example.com/2.mp3'
  },
  {
    id: 't-3',
    title: 'Track 3',
    artist: 'Artist 3',
    album: 'Album 3',
    durationMs: 220000,
    playbackType: 'preview',
    previewUrl: 'https://example.com/3-preview.m4a'
  },
  {
    id: 't-4',
    title: 'Track 4',
    artist: 'Artist 4',
    album: 'Album 4',
    durationMs: 240000,
    playbackType: 'full',
    streamUri: 'https://example.com/4.mp3'
  }
];

describe('QueueManager', () => {
  let qm: QueueManager;

  beforeEach(() => {
    qm = new QueueManager(mockTracks, 0);
  });

  it('initializes with current track and upcoming queue', () => {
    expect(qm.getCurrentTrack()?.id).toBe('t-1');
    const queue = qm.getQueue();
    expect(queue.length).toBe(3);
    expect(queue[0].id).toBe('t-2');
    expect(queue[1].id).toBe('t-3');
    expect(queue[2].id).toBe('t-4');
  });

  it('handles empty initialization gracefully', () => {
    const emptyQm = new QueueManager([]);
    expect(emptyQm.getCurrentTrack()).toBeNull();
    expect(emptyQm.getQueue()).toEqual([]);
    expect(emptyQm.getNextTrack()).toBeNull();
    expect(emptyQm.getPreviousTrack()).toBeNull();
  });

  it('adds track to end of upcoming queue', () => {
    const newTrack: Track = {
      id: 't-5',
      title: 'Track 5',
      artist: 'Artist 5',
      album: 'Album 5',
      durationMs: 150000
    };
    qm.addToQueue(newTrack);
    const queue = qm.getQueue();
    expect(queue.length).toBe(4);
    expect(queue[3].id).toBe('t-5');
  });

  it('inserts track immediately next with playNext', () => {
    const nextTrack: Track = {
      id: 't-next',
      title: 'Priority Next',
      artist: 'Artist Next',
      album: 'Album Next',
      durationMs: 120000
    };
    qm.playNext(nextTrack);
    const queue = qm.getQueue();
    expect(queue.length).toBe(4);
    expect(queue[0].id).toBe('t-next');
  });

  it('removes track from upcoming queue by index', () => {
    const removed = qm.removeFromQueue(1);
    expect(removed?.id).toBe('t-3');
    const queue = qm.getQueue();
    expect(queue.length).toBe(2);
    expect(queue.map(t => t.id)).toEqual(['t-2', 't-4']);
  });

  it('reorders tracks in upcoming queue', () => {
    // Current queue: ['t-2', 't-3', 't-4']
    qm.reorderQueue(0, 2);
    const queue = qm.getQueue();
    expect(queue.map(t => t.id)).toEqual(['t-3', 't-4', 't-2']);
  });

  it('clears the upcoming queue', () => {
    qm.clearQueue();
    expect(qm.getQueue()).toEqual([]);
    expect(qm.getCurrentTrack()?.id).toBe('t-1');
  });

  it('advances through queue sequentially and tracks history', () => {
    const next1 = qm.getNextTrack();
    expect(next1?.id).toBe('t-2');
    expect(qm.getCurrentTrack()?.id).toBe('t-2');
    expect(qm.getHistory().map(t => t.id)).toEqual(['t-1']);

    const next2 = qm.getNextTrack();
    expect(next2?.id).toBe('t-3');
    expect(qm.getHistory().map(t => t.id)).toEqual(['t-1', 't-2']);

    const next3 = qm.getNextTrack();
    expect(next3?.id).toBe('t-4');

    const end = qm.getNextTrack();
    expect(end).toBeNull();
  });

  it('navigates back to previous track in history', () => {
    qm.getNextTrack(); // now on t-2, history has t-1
    const prev = qm.getPreviousTrack();
    expect(prev?.id).toBe('t-1');
    expect(qm.getCurrentTrack()?.id).toBe('t-1');
    expect(qm.getQueue()[0].id).toBe('t-2'); // t-2 is pushed back to upcoming
  });

  it('handles repeat-one mode on track end', () => {
    qm.setRepeatMode('one');
    const result = qm.onTrackEnded();
    expect(result.shouldLoopCurrent).toBe(true);
    expect(result.nextTrack?.id).toBe('t-1');
    expect(qm.getQueue().length).toBe(3); // queue remains intact
  });

  it('handles repeat-all mode when reaching end of queue', () => {
    qm.setRepeatMode('all');
    qm.getNextTrack(); // t-2
    qm.getNextTrack(); // t-3
    qm.getNextTrack(); // t-4
    expect(qm.getQueue().length).toBe(0);

    // Track 4 ends in repeat-all mode
    const looped = qm.getNextTrack();
    expect(looped?.id).toBe('t-1');
    expect(qm.getQueue().map(t => t.id)).toEqual(['t-2', 't-3', 't-4']);
  });

  it('handles repeat-off mode when reaching end of queue', () => {
    qm.setRepeatMode('off');
    qm.getNextTrack(); // t-2
    qm.getNextTrack(); // t-3
    qm.getNextTrack(); // t-4
    const result = qm.onTrackEnded();
    expect(result.shouldLoopCurrent).toBe(false);
    expect(result.nextTrack).toBeNull();
  });

  it('enables shuffle and restores original order when toggled off', () => {
    const originalIds = qm.getQueue().map(t => t.id);
    qm.setShuffle(true);
    expect(qm.getShuffle()).toBe(true);

    qm.setShuffle(false);
    expect(qm.getShuffle()).toBe(false);
    expect(qm.getQueue().map(t => t.id)).toEqual(originalIds);
  });

  it('playTrack updates current track and context upcoming queue', () => {
    const newContext = [mockTracks[2], mockTracks[3]];
    qm.playTrack(mockTracks[2], newContext);
    expect(qm.getCurrentTrack()?.id).toBe('t-3');
    expect(qm.getQueue().map(t => t.id)).toEqual(['t-4']);
  });
});
