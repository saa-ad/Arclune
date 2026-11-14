import { SyncedLyricLine, SyncedWord } from '../../types';

const TIMESTAMP_GLOBAL_REGEX = /\[(\d{1,2}):(\d{2})(?:\.(\d{1,3}))?\]/g;
const OFFSET_REGEX = /\[offset:\s*([+-]?\d+)\s*\]/i;
const METADATA_TAG_REGEX = /^\[[a-zA-Z]+:[^\]]*\]$/;
const WORD_TAG_REGEX = /<\d{1,2}:\d{2}(?:\.\d{1,3})?>/g;
const WORD_TAG_MATCH_REGEX = /<(\d{1,2}):(\d{2})(?:\.(\d{1,3}))?>([^<]+)/g;

export interface LrcParseResult {
  lines: SyncedLyricLine[];
  offsetMs: number;
  metadata: Record<string, string>;
}

export class LrcParser {
  /**
   * Parse a raw LRC string into chronological SyncedLyricLine objects.
   * Supports standard LRC and enhanced LRC with word-level timestamps.
   */
  static parse(rawLrc: string): SyncedLyricLine[] {
    return this.parseDetailed(rawLrc).lines;
  }

  /**
   * Parse a raw LRC string returning lines, offset and extracted metadata.
   */
  static parseDetailed(rawLrc: string): LrcParseResult {
    if (!rawLrc || typeof rawLrc !== 'string') {
      return { lines: [], offsetMs: 0, metadata: {} };
    }

    const lines = rawLrc.split(/\r?\n/);
    const parsedLines: SyncedLyricLine[] = [];
    const metadata: Record<string, string> = {};
    let offsetMs = 0;

    // First pass: extract offset if present
    for (const line of lines) {
      const trimmed = line.trim();
      const offsetMatch = trimmed.match(OFFSET_REGEX);
      if (offsetMatch) {
        const parsedOffset = parseInt(offsetMatch[1], 10);
        if (!isNaN(parsedOffset)) {
          offsetMs = parsedOffset;
        }
      }

      // Metadata tags like [ar:Coldplay], [ti:Yellow]
      const metaMatch = trimmed.match(/^\[([a-zA-Z]+):(.*)\]$/);
      if (metaMatch && !TIMESTAMP_GLOBAL_REGEX.test(trimmed)) {
        const key = metaMatch[1].toLowerCase();
        const value = metaMatch[2].trim();
        metadata[key] = value;
      }
    }

    // Second pass: extract lyrics and timestamps
    for (const line of lines) {
      const trimmed = line.trim();
      if (!trimmed) continue;

      // Skip metadata-only lines
      if (METADATA_TAG_REGEX.test(trimmed) && !TIMESTAMP_GLOBAL_REGEX.test(trimmed)) {
        continue;
      }

      // Find all timestamps in this line
      const matches = Array.from(trimmed.matchAll(TIMESTAMP_GLOBAL_REGEX));
      if (matches.length === 0) continue;

      // Check if line contains inline word timestamps: <mm:ss.xx>word
      let words: SyncedWord[] | undefined;
      if (WORD_TAG_REGEX.test(trimmed)) {
        const wordMatches = Array.from(trimmed.matchAll(WORD_TAG_MATCH_REGEX));
        if (wordMatches.length > 0) {
          words = wordMatches.map((wm) => {
            const min = parseInt(wm[1], 10);
            const sec = parseInt(wm[2], 10);
            const frac = (wm[3] || '0').padEnd(3, '0').slice(0, 3);
            const timeMs = Math.max(0, (min * 60 + sec) * 1000 + parseInt(frac, 10) + offsetMs);
            return {
              text: wm[4],
              timeMs
            };
          });
          // Assign endTimeMs
          words.forEach((w, idx) => {
            w.endTimeMs = words![idx + 1]?.timeMs || w.timeMs + 400;
          });
        }
      }

      // Extract lyric text by stripping all timestamps and inline word tags
      let text = trimmed.replace(TIMESTAMP_GLOBAL_REGEX, '');
      text = text.replace(WORD_TAG_REGEX, '').trim();

      // Create a lyric line for every timestamp present on this line
      for (const match of matches) {
        const minutes = parseInt(match[1], 10);
        const seconds = parseInt(match[2], 10);
        const fractionRaw = match[3] || '0';
        
        // Normalize fraction to 3-digit millisecond value
        const fractionMs = parseInt(fractionRaw.padEnd(3, '0').slice(0, 3), 10);

        let timeMs = (minutes * 60 + seconds) * 1000 + fractionMs;
        timeMs += offsetMs;

        // Ensure non-negative timestamp
        timeMs = Math.max(0, timeMs);

        parsedLines.push({
          timeMs,
          text,
          words: words && words.length > 0 ? words : undefined
        });
      }
    }

    // Sort chronologically (stable sort)
    parsedLines.sort((a, b) => a.timeMs - b.timeMs);

    return {
      lines: parsedLines,
      offsetMs,
      metadata
    };
  }

  /**
   * Parse LRCLIB lyricsfile format (YAML structure containing lines and word timestamps).
   */
  static parseLyricsFile(yamlContent: string): SyncedLyricLine[] {
    if (!yamlContent || typeof yamlContent !== 'string') return [];

    const lines = yamlContent.split(/\r?\n/);
    const result: SyncedLyricLine[] = [];

    let currentLine: {
      text: string;
      start_ms?: number;
      end_ms?: number;
      words: Array<{ text: string; start_ms?: number; end_ms?: number }>;
    } | null = null;

    let inWords = false;
    let currentWord: { text: string; start_ms?: number } | null = null;

    const unquote = (str: string) => {
      let s = str.trim();
      if ((s.startsWith("'") && s.endsWith("'")) || (s.startsWith('"') && s.endsWith('"'))) {
        s = s.slice(1, -1);
      }
      return s.replace(/''/g, "'");
    };

    const finalizeWord = () => {
      if (currentLine && currentWord && currentWord.text !== undefined && currentWord.start_ms !== undefined) {
        currentLine.words.push(currentWord);
      }
      currentWord = null;
    };

    const finalizeLine = () => {
      finalizeWord();
      if (currentLine && currentLine.text !== undefined && currentLine.start_ms !== undefined) {
        const sortedWords = currentLine.words
          .filter(w => typeof w.start_ms === 'number')
          .sort((a, b) => (a.start_ms || 0) - (b.start_ms || 0));

        result.push({
          timeMs: currentLine.start_ms,
          text: currentLine.text,
          words: sortedWords.length > 0 ? sortedWords.map((w, idx) => ({
            text: w.text,
            timeMs: w.start_ms || 0,
            endTimeMs: sortedWords[idx + 1]?.start_ms || currentLine?.end_ms || (w.start_ms || 0) + 350
          })) : undefined
        });
      }
      currentLine = null;
      inWords = false;
    };

    for (const rawLine of lines) {
      const trimmed = rawLine.trim();
      if (!trimmed || trimmed.startsWith('#')) continue;

      // Top-level sections outside lines: (e.g. plain: | or metadata:) with 0 leading indentation
      if (/^[a-zA-Z0-9_-]+:/.test(rawLine) && !rawLine.startsWith('lines:')) {
        finalizeLine();
        continue;
      }

      // Check for line item "- text:" at outer indentation (0 spaces)
      if (rawLine.startsWith('- text:') || (rawLine.match(/^-\s*text:\s*(.*)$/))) {
        finalizeLine();
        const textVal = rawLine.replace(/^-\s*text:\s*/, '');
        currentLine = {
          text: unquote(textVal),
          words: []
        };
        inWords = false;
        continue;
      }

      // Inside words block: "- text:" with indentation
      const wordTextMatch = rawLine.match(/^\s+-\s*text:\s*(.*)$/);
      if (wordTextMatch) {
        finalizeWord();
        currentWord = {
          text: unquote(wordTextMatch[1])
        };
        continue;
      }

      // words: section marker
      if (/^\s+words:/.test(rawLine)) {
        finalizeWord();
        inWords = true;
        continue;
      }

      // start_ms
      const startMatch = rawLine.match(/^\s*start_ms:\s*(\d+)/);
      if (startMatch) {
        const ms = parseInt(startMatch[1], 10);
        if (inWords && currentWord) {
          currentWord.start_ms = ms;
          finalizeWord();
        } else if (currentLine && currentLine.start_ms === undefined) {
          currentLine.start_ms = ms;
        }
        continue;
      }

      // end_ms
      const endMatch = rawLine.match(/^\s*end_ms:\s*(\d+)/);
      if (endMatch) {
        const ms = parseInt(endMatch[1], 10);
        if (currentLine) {
          currentLine.end_ms = ms;
        }
        continue;
      }
    }

    finalizeLine();
    result.sort((a, b) => a.timeMs - b.timeMs);
    return result;
  }

  /**
   * Find the active lyric line index for a given playback position in milliseconds.
   * Returns -1 if the position is before the first lyric line.
   */
  static findActiveLyricIndex(lines: SyncedLyricLine[], positionMs: number): number {
    if (!lines || lines.length === 0) return -1;
    if (positionMs < lines[0].timeMs) return -1;

    let low = 0;
    let high = lines.length - 1;
    let result = 0;

    while (low <= high) {
      const mid = Math.floor((low + high) / 2);
      if (lines[mid].timeMs <= positionMs) {
        result = mid;
        low = mid + 1;
      } else {
        high = mid - 1;
      }
    }

    return result;
  }

  /**
   * Find the active word index within a lyric line for real-time word highlighting.
   */
  static findActiveWordIndex(words: SyncedWord[] | undefined, positionMs: number): number {
    if (!words || words.length === 0) return -1;
    if (positionMs < words[0].timeMs) return -1;

    let activeIdx = -1;
    for (let i = 0; i < words.length; i++) {
      if (words[i].timeMs <= positionMs) {
        activeIdx = i;
      } else {
        break;
      }
    }
    return activeIdx;
  }
}
