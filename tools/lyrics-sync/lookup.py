"""
High-performance lookup engine for lyrics synchronization.
Calculates current line and word index from player position in O(log N) time.
"""

from typing import Tuple, Optional
from bisect import bisect_right
from models import LyricsDocument, LyricsLine, LyricsWord


class LyricsLookupEngine:
    def __init__(self, doc: LyricsDocument):
        self.doc = doc
        self.line_starts = [line.startMs for line in doc.lines]
        self.line_ends = [line.endMs for line in doc.lines]

    def lookup(self, position_ms: int) -> Tuple[int, int, bool]:
        """
        Given the player's position in milliseconds, returns:
        (line_index, word_index, is_instrumental_gap)

        - line_index: -1 if before first line, otherwise index of active or most recent line.
        - word_index: -1 if no word is active (e.g. before line, after line, or in gap).
        - is_instrumental_gap: True if position is between lines or in intro/outro.
        """
        if not self.doc.lines or position_ms < self.doc.lines[0].startMs:
            return -1, -1, True

        # Binary search for the line
        idx = bisect_right(self.line_starts, position_ms) - 1
        if idx < 0:
            return -1, -1, True

        current_line = self.doc.lines[idx]

        # Check if position has passed the current line's endMs
        if position_ms > current_line.endMs:
            # Check if it has entered the next line
            if idx + 1 < len(self.doc.lines):
                next_line = self.doc.lines[idx + 1]
                if position_ms >= next_line.startMs:
                    # Actually in next line
                    return self._lookup_word_in_line(idx + 1, next_line, position_ms)
                else:
                    # In instrumental gap between current_line and next_line
                    return idx, -1, True
            else:
                # Past the end of all lyrics (outro)
                return idx, -1, True

        # Position is within [current_line.startMs, current_line.endMs]
        return self._lookup_word_in_line(idx, current_line, position_ms)

    def _lookup_word_in_line(self, line_idx: int, line: LyricsLine, position_ms: int) -> Tuple[int, int, bool]:
        if not line.words:
            return line_idx, -1, False

        word_starts = [w.startMs for w in line.words]
        w_idx = bisect_right(word_starts, position_ms) - 1

        if w_idx < 0:
            # Before first word of the line
            return line_idx, 0, False

        active_word = line.words[w_idx]
        if position_ms <= active_word.endMs:
            return line_idx, w_idx, False

        # Between words or after last word of the line
        if w_idx + 1 < len(line.words):
            next_word = line.words[w_idx + 1]
            if position_ms >= next_word.startMs:
                return line_idx, w_idx + 1, False
            # In brief intra-line pause between words: hold current word or advance
            return line_idx, w_idx, False

        return line_idx, w_idx, False
