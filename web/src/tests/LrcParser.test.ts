import { describe, it, expect } from 'vitest';
import { LrcParser } from '../services/lyrics/LrcParser';
import { SyncedLyricLine } from '../types';

describe('LrcParser', () => {
  describe('parse & parseDetailed', () => {
    it('parses standard two-digit and three-digit LRC timestamps', () => {
      const raw = `
        [00:10.50]First line of lyrics
        [00:15.250]Second line of lyrics
        [01:02.00]Third line in next minute
      `;

      const lines = LrcParser.parse(raw);
      expect(lines).toHaveLength(3);
      expect(lines[0]).toEqual({ timeMs: 10500, text: 'First line of lyrics' });
      expect(lines[1]).toEqual({ timeMs: 15250, text: 'Second line of lyrics' });
      expect(lines[2]).toEqual({ timeMs: 62000, text: 'Third line in next minute' });
    });

    it('parses multiple timestamps on a single line', () => {
      const raw = `
        [00:10.00][00:20.00][00:30.00]Chorus line repeated three times
      `;

      const lines = LrcParser.parse(raw);
      expect(lines).toHaveLength(3);
      expect(lines[0]).toEqual({ timeMs: 10000, text: 'Chorus line repeated three times' });
      expect(lines[1]).toEqual({ timeMs: 20000, text: 'Chorus line repeated three times' });
      expect(lines[2]).toEqual({ timeMs: 30000, text: 'Chorus line repeated three times' });
    });

    it('extracts metadata tags and ignores them from lyric lines', () => {
      const raw = `
        [ti:Yellow]
        [ar:Coldplay]
        [al:Parachutes]
        [by:Arclune]
        [00:35.66]Look at the stars
        [00:38.46]Look how they shine for you
      `;

      const result = LrcParser.parseDetailed(raw);
      expect(result.metadata.ti).toBe('Yellow');
      expect(result.metadata.ar).toBe('Coldplay');
      expect(result.metadata.al).toBe('Parachutes');
      expect(result.metadata.by).toBe('Arclune');

      expect(result.lines).toHaveLength(2);
      expect(result.lines[0].text).toBe('Look at the stars');
      expect(result.lines[1].text).toBe('Look how they shine for you');
    });

    it('applies offset tags correctly', () => {
      const raw = `
        [offset:500]
        [00:10.00]Line with +500ms offset
      `;

      const result = LrcParser.parseDetailed(raw);
      expect(result.offsetMs).toBe(500);
      expect(result.lines[0].timeMs).toBe(10500);
    });

    it('strips inline word-sync tags cleanly', () => {
      const raw = `
        [00:35.66]<00:35.66>Look <00:36.10>at <00:36.40>the <00:36.80>stars
      `;

      const lines = LrcParser.parse(raw);
      expect(lines).toHaveLength(1);
      expect(lines[0].text).toBe('Look at the stars');
    });

    it('sorts lines chronologically if input timestamps are scrambled', () => {
      const raw = `
        [00:30.00]Third line
        [00:10.00]First line
        [00:20.00]Second line
      `;

      const lines = LrcParser.parse(raw);
      expect(lines[0].text).toBe('First line');
      expect(lines[1].text).toBe('Second line');
      expect(lines[2].text).toBe('Third line');
    });

    it('tolerates malformed input without throwing exceptions', () => {
      const malformed = `
        Not an LRC line
        [invalid:timestamp] broken
        [9999:99] crazy
        [00:12.34] valid line here
        random garbage [[][[]]]
      `;

      const lines = LrcParser.parse(malformed);
      expect(lines.length).toBeGreaterThanOrEqual(1);
      expect(lines.some(l => l.text === 'valid line here')).toBe(true);
    });

    it('handles null, undefined, or empty string gracefully', () => {
      expect(LrcParser.parse('')).toEqual([]);
      expect(LrcParser.parse('   \n\t  ')).toEqual([]);
      expect(LrcParser.parse(null as any)).toEqual([]);
    });
  });

  describe('findActiveLyricIndex', () => {
    const lines: SyncedLyricLine[] = [
      { timeMs: 10000, text: 'Intro' },
      { timeMs: 25000, text: 'Verse 1' },
      { timeMs: 40000, text: 'Chorus' },
      { timeMs: 60000, text: 'Outro' }
    ];

    it('returns -1 when position is before the first lyric line', () => {
      expect(LrcParser.findActiveLyricIndex(lines, 0)).toBe(-1);
      expect(LrcParser.findActiveLyricIndex(lines, 9999)).toBe(-1);
    });

    it('returns 0 exactly at first line timestamp and until next line', () => {
      expect(LrcParser.findActiveLyricIndex(lines, 10000)).toBe(0);
      expect(LrcParser.findActiveLyricIndex(lines, 15000)).toBe(0);
      expect(LrcParser.findActiveLyricIndex(lines, 24999)).toBe(0);
    });

    it('advances active line index accurately as playback progresses', () => {
      expect(LrcParser.findActiveLyricIndex(lines, 25000)).toBe(1);
      expect(LrcParser.findActiveLyricIndex(lines, 39999)).toBe(1);
      expect(LrcParser.findActiveLyricIndex(lines, 40000)).toBe(2);
      expect(LrcParser.findActiveLyricIndex(lines, 59999)).toBe(2);
      expect(LrcParser.findActiveLyricIndex(lines, 60000)).toBe(3);
    });

    it('returns last line for positions beyond the final timestamp', () => {
      expect(LrcParser.findActiveLyricIndex(lines, 90000)).toBe(3);
      expect(LrcParser.findActiveLyricIndex(lines, 500000)).toBe(3);
    });

    it('handles seek jumps backwards and forwards correctly', () => {
      // Seek from chorus (45s) back to intro (12s)
      expect(LrcParser.findActiveLyricIndex(lines, 45000)).toBe(2);
      expect(LrcParser.findActiveLyricIndex(lines, 12000)).toBe(0);

      // Seek forward to outro (65s)
      expect(LrcParser.findActiveLyricIndex(lines, 65000)).toBe(3);
    });

    it('returns -1 for empty line lists', () => {
      expect(LrcParser.findActiveLyricIndex([], 10000)).toBe(-1);
    });
  });
});
