# ARCLUNE: Real Audio → Word-Level Lyrics Alignment Tool (`lyrics-sync`)

## Overview
`lyrics-sync` is an offline-capable, high-precision forced-alignment tool designed for the ARCLUNE offline music player. It takes an authentic musical recording (`.mp3`, `.m4a`, `.flac`, `.wav`) and canonical text lyrics, and derives real start and end timestamps down to individual words using cross-attention Dynamic Time Warping (DTW) forced alignment.

## Architecture
- **Engine**: OpenAI Whisper (`whisper-base` / `whisper-small`) through `stable-ts` (Stable Whisper v2.19.1).
- **Execution Mode**: CPU-native execution using PyTorch CPU (AVX2 optimized). Zero external cloud dependencies.
- **Timestamp Precision**: Real millisecond timestamps derived from acoustic attention matrices. Zero interpolation or synthetic guessing.
- **Outputs**:
  - `[name].lrc`: Standard line-level LRC file compatible with all media players and existing Arclune LRC parser.
  - `[name].json`: Word-level structured JSON file preserving line bounds, word bounds, and model confidence scores.
  - `[name]_inspection.txt`: Human-readable line and word timing verification dump.
  - `[name]_quality.txt`: Quality metrics report (line/word counts, duration, processing speed, confidence).

## Quick Start

### 1. Setup Virtual Environment
```bash
cd tools/lyrics-sync
python3 -m venv .venv
./.venv/bin/pip install torch torchaudio --extra-index-url https://download.pytorch.org/whl/cpu
./.venv/bin/pip install stable-ts
```

### 2. Run Forced Alignment
```bash
./tools/lyrics-sync/lyrics-sync \
  --audio /path/to/song.mp3 \
  --lyrics /path/to/canonical_lyrics.txt \
  --output /path/to/output_base \
  --title "Song Title" \
  --artist "Artist Name" \
  --language "hi" \
  --model "base"
```

### 3. Run Automated Tests
```bash
./tools/lyrics-sync/.venv/bin/python tools/lyrics-sync/test_lyrics_sync.py
```
