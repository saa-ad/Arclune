"""
Unit and regression test suite for Arclune lyrics-sync tool.
Verifies all Section 26 requirements.
"""

import unittest
import json
from models import LyricsDocument, LyricsLine, LyricsWord
from lookup import LyricsLookupEngine


class TestLyricsSyncModelsAndValidation(unittest.TestCase):

    def test_word_containment_and_timestamp_ordering(self):
        # Word must be contained within line start and end
        word1 = LyricsWord(text="Oh", startMs=1000, endMs=1500)
        word2 = LyricsWord(text="Jaana", startMs=1500, endMs=2000)
        line = LyricsLine(text="Oh Jaana", startMs=1000, endMs=2000, words=[word1, word2])
        line.validate()  # Should not raise

        # Word exceeding line boundary should fail validation
        bad_word = LyricsWord(text="Exceed", startMs=1500, endMs=2500)
        bad_line = LyricsLine(text="Bad", startMs=1000, endMs=2000, words=[bad_word])
        with self.assertRaises(ValueError):
            bad_line.validate()

    def test_negative_timestamp_rejection(self):
        bad_word = LyricsWord(text="Neg", startMs=-100, endMs=500)
        with self.assertRaises(ValueError):
            bad_word.validate()

        bad_line = LyricsLine(text="NegLine", startMs=-50, endMs=1000)
        with self.assertRaises(ValueError):
            bad_line.validate()

    def test_end_before_start_rejection(self):
        bad_word = LyricsWord(text="Backwards", startMs=2000, endMs=1000)
        with self.assertRaises(ValueError):
            bad_word.validate()

    def test_json_serialization_and_roundtrip(self):
        word = LyricsWord(text="chalta", startMs=14230, endMs=14790, confidence=0.91)
        line = LyricsLine(text="tu chalta", startMs=14000, endMs=15000, words=[word])
        doc = LyricsDocument(title="Maikhana", artist="Aric", durationMs=147725, lines=[line])

        json_str = doc.to_json()
        doc_restored = LyricsDocument.from_json(json_str)

        self.assertEqual(doc.title, doc_restored.title)
        self.assertEqual(doc.artist, doc_restored.artist)
        self.assertEqual(doc.durationMs, doc_restored.durationMs)
        self.assertEqual(len(doc_restored.lines), 1)
        self.assertEqual(doc_restored.lines[0].text, "tu chalta")
        self.assertEqual(doc_restored.lines[0].words[0].text, "chalta")
        self.assertEqual(doc_restored.lines[0].words[0].startMs, 14230)
        self.assertAlmostEqual(doc_restored.lines[0].words[0].confidence, 0.91)

    def test_lrc_serialization(self):
        line1 = LyricsLine(text="Line one", startMs=75230, endMs=78000)  # 1m 15.23s
        line2 = LyricsLine(text="Line two", startMs=125890, endMs=128000)  # 2m 05.89s
        doc = LyricsDocument(title="TestTitle", artist="TestArtist", durationMs=180000, lines=[line1, line2])

        lrc_text = doc.to_lrc()
        self.assertIn("[ti:TestTitle]", lrc_text)
        self.assertIn("[ar:TestArtist]", lrc_text)
        self.assertIn("[01:15.23]Line one", lrc_text)
        self.assertIn("[02:05.89]Line two", lrc_text)

    def test_repeated_lines_different_timestamps(self):
        # Section 15: Repeated chorus occurrences must receive distinct timestamps
        line1 = LyricsLine(text="Oh Jaana", startMs=18840, endMs=23000)
        line2 = LyricsLine(text="Oh Jaana", startMs=28360, endMs=32600)
        doc = LyricsDocument(title="Maikhana", artist="Aric", durationMs=147725, lines=[line1, line2])
        doc.validate()

        self.assertNotEqual(doc.lines[0].startMs, doc.lines[1].startMs)
        self.assertNotEqual(doc.lines[0].endMs, doc.lines[1].endMs)
        self.assertEqual(doc.lines[0].text, doc.lines[1].text)

    def test_repeated_words_within_line(self):
        w1 = LyricsWord(text="Oh", startMs=18840, endMs=19380)
        w2 = LyricsWord(text="Jaana", startMs=19380, endMs=20000)
        w3 = LyricsWord(text="Oh", startMs=20000, endMs=20600)
        w4 = LyricsWord(text="Jaana", startMs=20600, endMs=21200)
        line = LyricsLine(text="Oh Jaana Oh Jaana", startMs=18840, endMs=21200, words=[w1, w2, w3, w4])
        line.validate()

        self.assertEqual(w1.text, w3.text)
        self.assertNotEqual(w1.startMs, w3.startMs)


class TestLyricsLookupEngine(unittest.TestCase):

    def setUp(self):
        # Line 1: 10000 - 15000 (words: "word1"[10000-12000], "word2"[12500-14500])
        # Instrumental gap: 15000 - 20000
        # Line 2: 20000 - 25000 (words: "word3"[20000-22000], "word4"[23000-25000])
        w1 = LyricsWord(text="word1", startMs=10000, endMs=12000)
        w2 = LyricsWord(text="word2", startMs=12500, endMs=14500)
        l1 = LyricsLine(text="word1 word2", startMs=10000, endMs=15000, words=[w1, w2])

        w3 = LyricsWord(text="word3", startMs=20000, endMs=22000)
        w4 = LyricsWord(text="word4", startMs=23000, endMs=25000)
        l2 = LyricsLine(text="word3 word4", startMs=20000, endMs=25000, words=[w3, w4])

        self.doc = LyricsDocument(title="Test", artist="Aric", durationMs=30000, lines=[l1, l2])
        self.engine = LyricsLookupEngine(self.doc)

    def test_seek_before_first_lyric_intro(self):
        line_idx, word_idx, is_gap = self.engine.lookup(5000)
        self.assertEqual(line_idx, -1)
        self.assertEqual(word_idx, -1)
        self.assertTrue(is_gap)

    def test_exact_word_playback_position(self):
        # 11000 is inside word1
        line_idx, word_idx, is_gap = self.engine.lookup(11000)
        self.assertEqual(line_idx, 0)
        self.assertEqual(word_idx, 0)
        self.assertFalse(is_gap)

        # 13000 is inside word2
        line_idx, word_idx, is_gap = self.engine.lookup(13000)
        self.assertEqual(line_idx, 0)
        self.assertEqual(word_idx, 1)
        self.assertFalse(is_gap)

    def test_instrumental_gap_between_lines(self):
        # 17000 is in the gap between line 1 (ends 15000) and line 2 (starts 20000)
        line_idx, word_idx, is_gap = self.engine.lookup(17000)
        self.assertEqual(line_idx, 0)
        self.assertEqual(word_idx, -1)
        self.assertTrue(is_gap)

    def test_line_transition(self):
        # 21000 is inside word3 of line 2
        line_idx, word_idx, is_gap = self.engine.lookup(21000)
        self.assertEqual(line_idx, 1)
        self.assertEqual(word_idx, 0)
        self.assertFalse(is_gap)

    def test_seek_forward_and_backward(self):
        # Seek forward into line 2 word 4
        l_idx, w_idx, _ = self.engine.lookup(24000)
        self.assertEqual(l_idx, 1)
        self.assertEqual(w_idx, 1)

        # Discontinuous seek back into line 1 word 1
        l_idx, w_idx, _ = self.engine.lookup(10500)
        self.assertEqual(l_idx, 0)
        self.assertEqual(w_idx, 0)

    def test_seek_after_last_lyric_outro(self):
        line_idx, word_idx, is_gap = self.engine.lookup(28000)
        self.assertEqual(line_idx, 1)
        self.assertEqual(word_idx, -1)
        self.assertTrue(is_gap)


if __name__ == "__main__":
    unittest.main()
