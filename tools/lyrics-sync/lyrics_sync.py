#!/usr/bin/env python3
"""
CLI entry point for the Arclune Real Audio -> Word-Level Lyrics Alignment tool.
"""

import os
import sys
import argparse
from aligner import AudioLyricsAligner
from report import generate_human_readable_inspection, generate_quality_report


def main():
    parser = argparse.ArgumentParser(
        prog="lyrics-sync",
        description="ARCLUNE: Real audio-to-lyrics word-level forced alignment tool."
    )
    parser.add_argument(
        "--audio",
        required=True,
        help="Path to source audio file (e.g. Maikhana.mp3)"
    )
    parser.add_argument(
        "--lyrics",
        required=True,
        help="Path to canonical text lyrics file (e.g. Maikhana_canonical.txt)"
    )
    parser.add_argument(
        "--output",
        required=True,
        help="Output base path without extension (e.g. Maikhana_Aric)"
    )
    parser.add_argument(
        "--title",
        default="Maikhana",
        help="Track title (default: Maikhana)"
    )
    parser.add_argument(
        "--artist",
        default="Aric",
        help="Artist name (default: Aric)"
    )
    parser.add_argument(
        "--language",
        default="hi",
        help="Language code for alignment tokenizer (default: hi)"
    )
    parser.add_argument(
        "--model",
        default="base",
        help="Whisper model to use: tiny, base, small (default: base)"
    )
    parser.add_argument(
        "--device",
        default="cpu",
        help="Inference device: cpu (default: cpu)"
    )

    args = parser.parse_args()

    if not os.path.exists(args.audio):
        print(f"Error: Audio file not found at {args.audio}", file=sys.stderr)
        sys.exit(1)

    if not os.path.exists(args.lyrics):
        print(f"Error: Lyrics file not found at {args.lyrics}", file=sys.stderr)
        sys.exit(1)

    with open(args.lyrics, "r", encoding="utf-8") as f:
        canonical_lyrics = f.read()

    print("============================================================")
    print("           ARCLUNE REAL AUDIO LYRICS ALIGNER")
    print("============================================================")
    print(f"Audio file:    {args.audio}")
    print(f"Lyrics file:   {args.lyrics}")
    print(f"Output prefix: {args.output}")
    print(f"Model:         {args.model} ({args.device})")
    print(f"Language:      {args.language}")
    print("Initializing alignment engine...")

    aligner = AudioLyricsAligner(model_name=args.model, device=args.device)

    print("Executing forced alignment against audio...")
    doc, elapsed = aligner.align(
        audio_path=args.audio,
        canonical_lyrics=canonical_lyrics,
        title=args.title,
        artist=args.artist,
        language=args.language
    )

    print(f"Alignment completed successfully in {elapsed:.2f} seconds.")

    # 1. Output Standard LRC
    lrc_path = f"{args.output}.lrc"
    with open(lrc_path, "w", encoding="utf-8") as f:
        f.write(doc.to_lrc())
    print(f"Exported standard LRC:      {lrc_path}")

    # 2. Output Word-level JSON
    json_path = f"{args.output}.json"
    with open(json_path, "w", encoding="utf-8") as f:
        f.write(doc.to_json(indent=2))
    print(f"Exported word-level JSON:   {json_path}")

    # 3. Output Human-readable Inspection Report
    inspection_path = f"{args.output}_inspection.txt"
    with open(inspection_path, "w", encoding="utf-8") as f:
        f.write(generate_human_readable_inspection(doc))
    print(f"Exported inspection report: {inspection_path}")

    # 4. Output Quality Report
    quality_path = f"{args.output}_quality.txt"
    quality_text = generate_quality_report(
        doc=doc,
        total_audio_duration_ms=doc.durationMs,
        engine_name="stable-ts (OpenAI Whisper forced alignment via cross-attention DTW)",
        model_name=f"whisper-{args.model}",
        model_version="2.19.1",
        processing_time_s=elapsed
    )
    with open(quality_path, "w", encoding="utf-8") as f:
        f.write(quality_text)
    print(f"Exported quality report:    {quality_path}")

    print("============================================================")
    print("SUCCESS: All alignment deliverables generated.")
    print("============================================================")


if __name__ == "__main__":
    main()
