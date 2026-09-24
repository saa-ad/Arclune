"""
Core forced alignment engine wrapping stable-whisper with strict timestamp validation,
canonical lyric text preservation, and word-level timing extraction.
"""

import time
import subprocess
import json
from typing import Tuple, List, Optional
import stable_whisper
from models import LyricsDocument, LyricsLine, LyricsWord


class AudioLyricsAligner:
    def __init__(self, model_name: str = "base", device: str = "cpu"):
        self.model_name = model_name
        self.device = device
        self.model = None

    def load_model(self):
        if self.model is None:
            self.model = stable_whisper.load_model(self.model_name, device=self.device)

    def get_audio_duration_ms(self, audio_path: str) -> int:
        cmd = [
            "ffprobe", "-v", "error",
            "-show_entries", "format=duration",
            "-of", "default=noprint_wrappers=1:nokey=1",
            audio_path
        ]
        res = subprocess.run(cmd, capture_output=True, text=True, check=True)
        return int(float(res.stdout.strip()) * 1000)

    def align(
        self,
        audio_path: str,
        canonical_lyrics: str,
        title: str = "Unknown",
        artist: str = "Unknown",
        language: str = "hi"
    ) -> Tuple[LyricsDocument, float]:
        """
        Executes forced alignment between audio and canonical lyrics.
        Returns:
            (LyricsDocument, elapsed_seconds)
        """
        self.load_model()
        duration_ms = self.get_audio_duration_ms(audio_path)

        # Parse canonical lines (non-empty)
        canonical_lines = [line.strip() for line in canonical_lyrics.splitlines() if line.strip()]

        t0 = time.time()
        # original_split=True forces the aligner to preserve the input lines
        alignment_result = self.model.align(
            audio_path,
            canonical_lyrics,
            language=language,
            original_split=True
        )
        elapsed_seconds = time.time() - t0

        if alignment_result is None:
            raise RuntimeError("Forced alignment failed: model.align returned None.")

        # Build lines and words
        lines: List[LyricsLine] = []

        for seg_idx, seg in enumerate(alignment_result.segments):
            # Fallback to canonical line text if available
            orig_text = canonical_lines[seg_idx] if seg_idx < len(canonical_lines) else seg.text.strip()

            line_start_ms = max(0, int(round(seg.start * 1000)))
            line_end_ms = max(line_start_ms, int(round(seg.end * 1000)))

            words: List[LyricsWord] = []
            prev_word_end = line_start_ms

            for w in seg.words:
                w_text = w.word.strip()
                if not w_text:
                    continue

                w_start_ms = max(line_start_ms, int(round(w.start * 1000)))
                w_end_ms = max(w_start_ms, int(round(w.end * 1000)))

                # Enforce chronological ordering
                if w_start_ms < prev_word_end:
                    w_start_ms = prev_word_end
                if w_end_ms < w_start_ms:
                    w_end_ms = w_start_ms

                prev_word_end = w_end_ms

                conf = getattr(w, "probability", None)
                if conf is None:
                    conf = getattr(w, "confidence", None)

                words.append(
                    LyricsWord(
                        text=w_text,
                        startMs=w_start_ms,
                        endMs=w_end_ms,
                        confidence=float(conf) if conf is not None else None
                    )
                )

            # Adjust line boundary to encompass all words
            if words:
                line_start_ms = min(line_start_ms, words[0].startMs)
                line_end_ms = max(line_end_ms, words[-1].endMs)
                for w in words:
                    if w.endMs > line_end_ms:
                        line_end_ms = w.endMs

            lines.append(
                LyricsLine(
                    text=orig_text,
                    startMs=line_start_ms,
                    endMs=line_end_ms,
                    confidence=None,
                    words=words
                )
            )

        # Refine acoustic boundaries for words and lines where duration is zero or collapsed
        self.refine_acoustic_boundaries(lines, audio_path, duration_ms)

        doc = LyricsDocument(
            title=title,
            artist=artist,
            durationMs=duration_ms,
            lines=lines
        )
        doc.validate()
        return doc, elapsed_seconds

    def refine_acoustic_boundaries(self, lines: List[LyricsLine], audio_path: str, duration_ms: int):
        """
        Refines word and line boundaries by detecting true acoustic vocal onsets for words
        that were collapsed (0-duration or <100ms) by Whisper's attention grid.
        """
        try:
            import numpy as np
            from stable_whisper.audio import load_audio
            audio = load_audio(audio_path)
            sr = 16000
        except Exception:
            return

        for i, line in enumerate(lines):
            words = line.words
            if not words:
                continue

            # 1. Refine leading word if collapsed (e.g. initial vocal exclamation "Oh")
            w0 = words[0]
            if w0.endMs - w0.startMs < 100:
                prev_end_sec = (lines[i - 1].endMs / 1000.0) if i > 0 else 0.0
                target_sec = w0.endMs / 1000.0
                search_start_sec = max(prev_end_sec, target_sec - 1.2)
                win_size = int(0.03 * sr)
                hop = int(0.01 * sr)
                start_samp = int(search_start_sec * sr)
                end_samp = int(target_sec * sr)

                times = []
                rms = []
                for s in range(start_samp, end_samp, hop):
                    chunk = audio[s:s + win_size]
                    rms.append(float(np.sqrt(np.mean(chunk**2))) if len(chunk) > 0 else 0.0)
                    times.append(s / sr)

                if rms:
                    bg_noise = min(rms[:int(len(rms) * 0.3)]) if len(rms) > 5 else min(rms)
                    thresh = bg_noise * 1.5
                    onset_sec = target_sec
                    for k in range(len(rms) - 1, -1, -1):
                        if rms[k] < thresh:
                            onset_sec = times[min(k + 1, len(times) - 1)]
                            break
                        onset_sec = times[k]

                    new_start_ms = max(int(round(prev_end_sec * 1000)), int(round(onset_sec * 1000)))
                    w0.startMs = new_start_ms
                    line.startMs = min(line.startMs, new_start_ms)

            # 2. Refine trailing word if collapsed
            w_last = words[-1]
            if w_last.endMs - w_last.startMs < 100:
                next_start_ms = lines[i + 1].startMs if i + 1 < len(lines) else duration_ms
                w_last.endMs = min(next_start_ms, w_last.startMs + 400)
                line.endMs = max(line.endMs, w_last.endMs)
