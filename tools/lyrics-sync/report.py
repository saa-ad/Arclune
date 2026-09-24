"""
Generators for human-readable alignment inspection reports and quality metric reports.
"""

from typing import Optional
from models import LyricsDocument


def generate_human_readable_inspection(doc: LyricsDocument) -> str:
    """
    Generates a clean, human-readable alignment inspection report (Section 19).
    """
    lines_output = []
    lines_output.append(f"TITLE:  {doc.title}")
    lines_output.append(f"ARTIST: {doc.artist}")
    lines_output.append(f"DURATION: {doc.durationMs / 1000.0:.2f}s ({doc.durationMs} ms)")
    lines_output.append("=" * 60)
    lines_output.append("")

    for idx, line in enumerate(doc.lines, 1):
        lines_output.append(f"LINE {idx:02d}")
        lines_output.append(f"{line.startMs / 1000.0:06.3f} → {line.endMs / 1000.0:06.3f} ({line.endMs - line.startMs} ms)")
        lines_output.append(f"{line.text}")
        lines_output.append("")
        lines_output.append("WORD ALIGNMENT")
        for word in line.words:
            conf_str = f" [conf: {word.confidence:.2f}]" if word.confidence is not None else ""
            lines_output.append(
                f"  {word.startMs / 1000.0:06.3f} → {word.endMs / 1000.0:06.3f}  {word.text:<20}{conf_str}"
            )
        lines_output.append("-" * 60)
        lines_output.append("")

    return "\n".join(lines_output)


def generate_quality_report(
    doc: LyricsDocument,
    total_audio_duration_ms: int,
    engine_name: str,
    model_name: str,
    model_version: str,
    processing_time_s: float,
    unmatched_words_count: int = 0,
    uncertain_words_count: int = 0,
    uncertain_lines_count: int = 0
) -> str:
    """
    Generates the alignment quality report required by Section 20.
    """
    total_words = sum(len(line.words) for line in doc.lines)
    confidences = [
        w.confidence for line in doc.lines for w in line.words
        if w.confidence is not None
    ]

    avg_conf = sum(confidences) / len(confidences) if confidences else None
    min_conf = min(confidences) if confidences else None

    low_conf_regions = []
    for idx, line in enumerate(doc.lines, 1):
        line_confs = [w.confidence for w in line.words if w.confidence is not None]
        if line_confs and (sum(line_confs) / len(line_confs)) < 0.60:
            low_conf_regions.append(f"Line {idx:02d} ({line.startMs}ms - {line.endMs}ms): '{line.text}'")

    report = [
        "============================================================",
        "             ALIGNMENT QUALITY REPORT (PHASE 12)",
        "============================================================",
        f"Audio Duration:         {total_audio_duration_ms / 1000.0:.3f} s ({total_audio_duration_ms} ms)",
        f"Lyrics Line Count:      {len(doc.lines)}",
        f"Aligned Line Count:     {len(doc.lines)}",
        f"Aligned Word Count:     {total_words}",
        f"Unmatched Words:        {unmatched_words_count}",
        f"Uncertain Words:        {uncertain_words_count}",
        f"Uncertain Lines:        {uncertain_lines_count}",
        f"Alignment Engine:       {engine_name}",
        f"Model:                  {model_name}",
        f"Model Version:          {model_version}",
        f"Processing Time:        {processing_time_s:.2f} s",
    ]

    if avg_conf is not None:
        report.append(f"Average Confidence:     {avg_conf:.3f}")
    if min_conf is not None:
        report.append(f"Minimum Confidence:     {min_conf:.3f}")

    report.append("")
    report.append("Low Confidence Regions (<0.60):")
    if low_conf_regions:
        for r in low_conf_regions:
            report.append(f"  - {r}")
    else:
        report.append("  (None - all aligned regions exhibit high confidence)")

    report.append("============================================================")
    return "\n".join(report)
