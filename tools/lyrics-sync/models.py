"""
Data models for word-level and line-level lyrics timing.
"""

from dataclasses import dataclass, field, asdict
from typing import List, Optional
import json


@dataclass
class LyricsWord:
    text: str
    startMs: int
    endMs: int
    confidence: Optional[float] = None

    def validate(self) -> None:
        if self.startMs < 0 or self.endMs < 0:
            raise ValueError(f"Negative timestamp in word: {self}")
        if self.endMs < self.startMs:
            raise ValueError(f"Word endMs ({self.endMs}) precedes startMs ({self.startMs}) in: {self.text}")


@dataclass
class LyricsLine:
    text: str
    startMs: int
    endMs: int
    confidence: Optional[float] = None
    words: List[LyricsWord] = field(default_factory=list)

    def validate(self) -> None:
        if self.startMs < 0 or self.endMs < 0:
            raise ValueError(f"Negative timestamp in line: {self}")
        if self.endMs < self.startMs:
            raise ValueError(f"Line endMs ({self.endMs}) precedes startMs ({self.startMs}) in: {self.text}")
        for word in self.words:
            word.validate()
            if word.startMs < self.startMs or word.endMs > self.endMs:
                raise ValueError(
                    f"Word '{word.text}' [{word.startMs}-{word.endMs}] exceeds line [{self.startMs}-{self.endMs}]"
                )


@dataclass
class LyricsDocument:
    title: str
    artist: str
    durationMs: int
    lines: List[LyricsLine] = field(default_factory=list)

    def validate(self) -> None:
        last_start = -1
        for line in self.lines:
            line.validate()
            if line.startMs < last_start:
                raise ValueError(f"Out of order line: {line.text} at {line.startMs}ms (previous was {last_start}ms)")
            last_start = line.startMs

    def to_dict(self) -> dict:
        return asdict(self)

    def to_json(self, indent: int = 2) -> str:
        return json.dumps(self.to_dict(), indent=indent, ensure_ascii=False)

    @classmethod
    def from_dict(cls, data: dict) -> "LyricsDocument":
        lines = []
        for line_data in data.get("lines", []):
            words = [
                LyricsWord(
                    text=w["text"],
                    startMs=w["startMs"],
                    endMs=w["endMs"],
                    confidence=w.get("confidence")
                )
                for w in line_data.get("words", [])
            ]
            lines.append(
                LyricsLine(
                    text=line_data["text"],
                    startMs=line_data["startMs"],
                    endMs=line_data["endMs"],
                    confidence=line_data.get("confidence"),
                    words=words
                )
            )
        return cls(
            title=data.get("title", ""),
            artist=data.get("artist", ""),
            durationMs=data.get("durationMs", 0),
            lines=lines
        )

    @classmethod
    def from_json(cls, json_str: str) -> "LyricsDocument":
        return cls.from_dict(json.loads(json_str))

    def to_lrc(self, enhanced: bool = True) -> str:
        """
        Exports the document to LRC format with [mm:ss.xx] timestamps.
        If enhanced=True and words are present, embeds word-level timing tags:
        [mm:ss.xx]<mm:ss.xx>word1<mm:ss.xx> <mm:ss.xx>word2<mm:ss.xx>
        """
        output = [
            f"[ti:{self.title}]",
            f"[ar:{self.artist}]",
            ""
        ]
        for line in self.lines:
            total_seconds = line.startMs / 1000.0
            minutes = int(total_seconds // 60)
            seconds = total_seconds % 60
            ts = f"[{minutes:02d}:{seconds:05.2f}]"

            if enhanced and line.words:
                parts = [ts]
                for w in line.words:
                    w_start_sec = w.startMs / 1000.0
                    w_start_ts = f"<{int(w_start_sec // 60):02d}:{w_start_sec % 60:05.2f}>"
                    w_end_sec = w.endMs / 1000.0
                    w_end_ts = f"<{int(w_end_sec // 60):02d}:{w_end_sec % 60:05.2f}>"
                    parts.append(f"{w_start_ts}{w.text}{w_end_ts}")
                output.append(f"{ts}" + " ".join(parts[1:]))
            else:
                output.append(f"{ts}{line.text}")
        return "\n".join(output) + "\n"

