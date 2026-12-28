#!/usr/bin/env python3
"""
Temporary local Wi-Fi HTTP server and QR generator for Arclune debug APKs.

Uses only Python 3 standard library modules so developers need zero third-party
Python or Node dependencies. Serves only the session-protected landing page and
the validated Arclune debug APK over a reachable local LAN interface.
"""

from __future__ import annotations

import argparse
from dataclasses import dataclass
from datetime import datetime
from http import HTTPStatus
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import hashlib
import html
import ipaddress
import os
from pathlib import Path
import re
import secrets
import shutil
import signal
import socket
import struct
import subprocess
import sys
import tempfile
from typing import Iterable
from urllib.parse import unquote
import zipfile
import zlib


APK_MIME_TYPE = "application/vnd.android.package-archive"
DOWNLOAD_FILENAME = "Arclune-debug.apk"
EXPECTED_PACKAGE_ID = "com.arclune.redesigned"
READ_CHUNK_BYTES = 64 * 1024

# Virtual/tunnel interface prefixes to deprioritize when choosing the laptop's Wi-Fi/LAN IP.
VIRTUAL_IFACE_PREFIXES = (
    "lo",
    "lxc",
    "docker",
    "br-",
    "veth",
    "virbr",
    "waydroid",
    "tun",
    "tap",
    "wg",
    "tailscale",
    "zt",
    "vmnet",
    "vboxnet",
)

# ISO/IEC 18004 QR Code Error Correction Level M parameters for Versions 1..10.
# Tuple fields: (total_codewords, ec_per_block, g1_blocks, g1_data, g2_blocks, g2_data, align_centers, remainder_bits)
_QR_VERSION_SPECS: dict[int, tuple[int, int, int, int, int, int, tuple[int, ...], int]] = {
    1: (26, 10, 1, 16, 0, 0, (), 0),
    2: (44, 16, 1, 28, 0, 0, (6, 18), 7),
    3: (70, 26, 1, 44, 0, 0, (6, 22), 7),
    4: (100, 18, 2, 32, 0, 0, (6, 26), 7),
    5: (134, 24, 2, 43, 0, 0, (6, 30), 7),
    6: (172, 16, 4, 27, 0, 0, (6, 34), 7),
    7: (196, 18, 4, 31, 0, 0, (6, 22, 38), 0),
    8: (242, 22, 2, 38, 2, 39, (6, 24, 42), 0),
    9: (292, 22, 3, 36, 2, 37, (6, 26, 46), 0),
    10: (346, 26, 4, 43, 1, 44, (6, 28, 50), 3),
}

# GF(256) with primitive polynomial 0x11D (285)
_GF_EXP = [0] * 512
_GF_LOG = [0] * 256
_val = 1
for _i in range(255):
    _GF_EXP[_i] = _val
    _GF_LOG[_val] = _i
    _val <<= 1
    if _val & 0x100:
        _val ^= 0x11D
for _i in range(255, 512):
    _GF_EXP[_i] = _GF_EXP[_i - 255]


def _gf_mul(a: int, b: int) -> int:
    if a == 0 or b == 0:
        return 0
    return _GF_EXP[_GF_LOG[a] + _GF_LOG[b]]


def _rs_generator_poly(degree: int) -> list[int]:
    poly = [1]
    for i in range(degree):
        next_poly = [0] * (len(poly) + 1)
        root = _GF_EXP[i]
        for j, coeff in enumerate(poly):
            next_poly[j] ^= coeff
            next_poly[j + 1] ^= _gf_mul(coeff, root)
        poly = next_poly
    return poly


def _rs_encode(data: list[int], ec_len: int) -> list[int]:
    gen = _rs_generator_poly(ec_len)
    buf = list(data) + [0] * ec_len
    for i in range(len(data)):
        coef = buf[i]
        if coef != 0:
            for j in range(1, len(gen)):
                buf[i + j] ^= _gf_mul(gen[j], coef)
    return buf[len(data):]


def _bch_digit(value: int) -> int:
    return value.bit_length()


def _qr_format_bits(mask: int) -> int:
    # EC Level M = 0b00, combined with 3-bit mask -> 5 data bits, BCH(15, 5) with 0x537, XOR 0x5412
    data = (0b00 << 3) | (mask & 0b111)
    d = data << 10
    g = 0x537
    while _bch_digit(d) >= _bch_digit(g):
        d ^= g << (_bch_digit(d) - _bch_digit(g))
    return ((data << 10) | d) ^ 0x5412


def _qr_version_bits(version: int) -> int:
    d = version << 12
    g = 0x1F25
    while _bch_digit(d) >= _bch_digit(g):
        d ^= g << (_bch_digit(d) - _bch_digit(g))
    return (version << 12) | d


def generate_qr_matrix(text: str) -> list[list[bool]]:
    """Encodes UTF-8 text into a Byte-mode EC-M QR code boolean matrix (Versions 1..10)."""
    payload = text.encode("utf-8")
    selected_version: int | None = None
    for ver in range(1, 11):
        _, _, g1_b, g1_d, g2_b, g2_d, _, _ = _QR_VERSION_SPECS[ver]
        total_data_cw = g1_b * g1_d + g2_b * g2_d
        count_bits = 8 if ver < 10 else 16
        capacity = (total_data_cw * 8 - 4 - count_bits) // 8
        if len(payload) <= capacity:
            selected_version = ver
            break
    if selected_version is None:
        raise ValueError(f"QR payload too long ({len(payload)} bytes); max supported is 213 bytes")

    ver = selected_version
    _, ec_len, g1_b, g1_d, g2_b, g2_d, align_centers, rem_bits = _QR_VERSION_SPECS[ver]
    total_data_cw = g1_b * g1_d + g2_b * g2_d
    count_bits = 8 if ver < 10 else 16

    bits: list[int] = []

    def append_bits(val: int, width: int) -> None:
        for shift in range(width - 1, -1, -1):
            bits.append((val >> shift) & 1)

    append_bits(0b0100, 4)  # Byte mode indicator
    append_bits(len(payload), count_bits)
    for byte in payload:
        append_bits(byte, 8)

    max_data_bits = total_data_cw * 8
    terminator_len = min(4, max_data_bits - len(bits))
    append_bits(0, terminator_len)
    while len(bits) % 8 != 0:
        bits.append(0)

    codewords: list[int] = []
    for i in range(0, len(bits), 8):
        byte_val = 0
        for b in bits[i : i + 8]:
            byte_val = (byte_val << 1) | b
        codewords.append(byte_val)

    pad_bytes = (0xEC, 0x11)
    pad_idx = 0
    while len(codewords) < total_data_cw:
        codewords.append(pad_bytes[pad_idx % 2])
        pad_idx += 1

    # Split into RS blocks and interleave data + EC codewords
    blocks: list[list[int]] = []
    ec_blocks: list[list[int]] = []
    offset = 0
    for count, size in ((g1_b, g1_d), (g2_b, g2_d)):
        for _ in range(count):
            blk = codewords[offset : offset + size]
            offset += size
            blocks.append(blk)
            ec_blocks.append(_rs_encode(blk, ec_len))

    interleaved: list[int] = []
    max_data_blk = max(len(b) for b in blocks)
    for i in range(max_data_blk):
        for blk in blocks:
            if i < len(blk):
                interleaved.append(blk[i])
    for i in range(ec_len):
        for ec in ec_blocks:
            interleaved.append(ec[i])

    stream_bits: list[int] = []
    for cw in interleaved:
        for shift in range(7, -1, -1):
            stream_bits.append((cw >> shift) & 1)
    stream_bits.extend([0] * rem_bits)

    size = 17 + 4 * ver
    modules: list[list[bool | None]] = [[None] * size for _ in range(size)]
    is_function = [[False] * size for _ in range(size)]

    def set_fn(r: int, c: int, dark: bool) -> None:
        modules[r][c] = dark
        is_function[r][c] = True

    def place_finder(top: int, left: int) -> None:
        for dy in range(-1, 8):
            for dx in range(-1, 8):
                r, c = top + dy, left + dx
                if not (0 <= r < size and 0 <= c < size):
                    continue
                if 0 <= dy <= 6 and 0 <= dx <= 6:
                    dist = max(abs(dy - 3), abs(dx - 3))
                    dark = dist != 2
                else:
                    dark = False
                set_fn(r, c, dark)

    place_finder(0, 0)
    place_finder(0, size - 7)
    place_finder(size - 7, 0)

    # Alignment patterns
    for cy in align_centers:
        for cx in align_centers:
            if (cy == 6 and cx == 6) or (cy == 6 and cx == size - 7) or (cy == size - 7 and cx == 6):
                continue
            for dy in range(-2, 3):
                for dx in range(-2, 3):
                    dist = max(abs(dy), abs(dx))
                    set_fn(cy + dy, cx + dx, dist != 1)

    # Timing patterns & dark module
    for i in range(8, size - 8):
        dark = i % 2 == 0
        if not is_function[6][i]:
            set_fn(6, i, dark)
        if not is_function[i][6]:
            set_fn(i, 6, dark)
    set_fn(size - 8, 8, True)

    # Reserve format info cells cleanly before data placement.
    # Bottom-left vertical strip on col 8 occupies 7 cells (size-1..size-7);
    # (size-8, 8) stays dark! Top-right horizontal strip on row 8 occupies 8 cells.
    for i in range(9):
        if i != 6:
            set_fn(8, i, False)
            set_fn(i, 8, False)
    for i in range(8):
        set_fn(8, size - 1 - i, False)
    for i in range(7):
        set_fn(size - 1 - i, 8, False)

    # Version information blocks for Version >= 7
    if ver >= 7:
        ver_bits = _qr_version_bits(ver)
        for i in range(18):
            dark = bool((ver_bits >> i) & 1)
            a = size - 11 + (i % 3)
            b = i // 3
            set_fn(a, b, dark)
            set_fn(b, a, dark)

    # Place data bits in zig-zag columns
    bit_idx = 0
    upward = True
    col = size - 1
    while col > 0:
        if col == 6:
            col -= 1
        row_range = range(size - 1, -1, -1) if upward else range(size)
        for r in row_range:
            for dc in (0, -1):
                c = col + dc
                if not is_function[r][c]:
                    bit = stream_bits[bit_idx] if bit_idx < len(stream_bits) else 0
                    modules[r][c] = bool(bit)
                    bit_idx += 1
        upward = not upward
        col -= 2

    def mask_predicate(mask_id: int, r: int, c: int) -> bool:
        if mask_id == 0:
            return (r + c) % 2 == 0
        if mask_id == 1:
            return r % 2 == 0
        if mask_id == 2:
            return c % 3 == 0
        if mask_id == 3:
            return (r + c) % 3 == 0
        if mask_id == 4:
            return ((r // 2) + (c // 3)) % 2 == 0
        if mask_id == 5:
            return ((r * c) % 2) + ((r * c) % 3) == 0
        if mask_id == 6:
            return (((r * c) % 2) + ((r * c) % 3)) % 2 == 0
        return (((r + c) % 2) + ((r * c) % 3)) % 2 == 0

    def draw_format(grid: list[list[bool]], mask_id: int) -> None:
        fmt = _qr_format_bits(mask_id)
        for i in range(6):
            dark = bool((fmt >> i) & 1)
            grid[8][i] = dark
            grid[size - 1 - i][8] = dark
        grid[8][7] = bool((fmt >> 6) & 1)
        grid[size - 7][8] = bool((fmt >> 6) & 1)
        grid[8][8] = bool((fmt >> 7) & 1)
        grid[8][size - 8] = bool((fmt >> 7) & 1)
        grid[7][8] = bool((fmt >> 8) & 1)
        grid[8][size - 7] = bool((fmt >> 8) & 1)
        for i in range(9, 15):
            dark = bool((fmt >> i) & 1)
            grid[14 - i][8] = dark
            grid[8][size - 15 + i] = dark

    def penalty_score(grid: list[list[bool]]) -> int:
        score = 0
        # N1: runs >= 5
        for line in grid:
            run_val = line[0]
            run_len = 1
            for cell in line[1:]:
                if cell == run_val:
                    run_len += 1
                else:
                    if run_len >= 5:
                        score += 3 + (run_len - 5)
                    run_val = cell
                    run_len = 1
            if run_len >= 5:
                score += 3 + (run_len - 5)
        for c in range(size):
            run_val = grid[0][c]
            run_len = 1
            for r in range(1, size):
                cell = grid[r][c]
                if cell == run_val:
                    run_len += 1
                else:
                    if run_len >= 5:
                        score += 3 + (run_len - 5)
                    run_val = cell
                    run_len = 1
            if run_len >= 5:
                score += 3 + (run_len - 5)
        # N2: 2x2 blocks
        for r in range(size - 1):
            for c in range(size - 1):
                v = grid[r][c]
                if v == grid[r][c + 1] == grid[r + 1][c] == grid[r + 1][c + 1]:
                    score += 3
        # N3: finder-like 1:1:3:1:1 patterns
        pat1 = (True, False, True, True, True, False, True, False, False, False, False)
        pat2 = (False, False, False, False, True, False, True, True, True, False, True)
        for r in range(size):
            for c in range(size - 10):
                row_slice = tuple(grid[r][c : c + 11])
                if row_slice == pat1 or row_slice == pat2:
                    score += 40
        for c in range(size):
            for r in range(size - 10):
                col_slice = tuple(grid[r + k][c] for k in range(11))
                if col_slice == pat1 or col_slice == pat2:
                    score += 40
        # N4: dark ratio balance
        dark_count = sum(1 for row in grid for cell in row if cell)
        percent = (dark_count * 100) // (size * size)
        k = abs(percent - 50) // 5
        score += k * 10
        return score

    best_grid: list[list[bool]] | None = None
    best_penalty = sys.maxsize
    for mask_id in range(8):
        candidate = [
            [
                (bool(modules[r][c]) ^ (not is_function[r][c] and mask_predicate(mask_id, r, c)))
                for c in range(size)
            ]
            for r in range(size)
        ]
        draw_format(candidate, mask_id)
        p = penalty_score(candidate)
        if p < best_penalty:
            best_penalty = p
            best_grid = candidate

    assert best_grid is not None
    return best_grid


def render_qr_terminal(matrix: list[list[bool]], *, use_ansi: bool = True, border: int = 4) -> str:
    """Renders QR matrix compactly using UTF-8 half-block characters (black on bright white)."""
    size = len(matrix)
    padded_size = size + border * 2

    def at(r: int, c: int) -> bool:
        rr = r - border
        cc = c - border
        if 0 <= rr < size and 0 <= cc < size:
            return matrix[rr][cc]
        return False  # quiet zone is light

    lines: list[str] = []
    reset = "\033[0m" if use_ansi else ""
    if use_ansi:
        colorterm = os.environ.get("COLORTERM", "").lower()
        if colorterm in ("truecolor", "24bit"):
            prefix = "\033[38;2;0;0;0;48;2;255;255;255m"
        else:
            prefix = "\033[30;107m"
    else:
        prefix = ""

    for r in range(0, padded_size, 2):
        row_chars: list[str] = []
        for c in range(padded_size):
            top = at(r, c)
            bottom = at(r + 1, c) if (r + 1) < padded_size else False
            if top and bottom:
                row_chars.append("█")
            elif top and not bottom:
                row_chars.append("▀")
            elif not top and bottom:
                row_chars.append("▄")
            else:
                row_chars.append(" ")
        lines.append(f"{prefix}{''.join(row_chars)}{reset}")
    return "\n".join(lines)


def render_qr_svg(matrix: list[list[bool]], border: int = 4, size_px: int = 360) -> str:
    """Renders the QR code as a crisp black-on-white SVG with a standard 4-module quiet zone."""
    size = len(matrix)
    total = size + border * 2
    rects = []
    for r, row in enumerate(matrix):
        for c, dark in enumerate(row):
            if dark:
                rects.append(f'<rect x="{c + border}" y="{r + border}" width="1" height="1"/>')
    body = "".join(rects)
    return (
        f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {total} {total}" '
        f'width="{size_px}" height="{size_px}" shape-rendering="crispEdges" role="img" aria-label="Download URL QR code">'
        f'<rect width="{total}" height="{total}" fill="#ffffff"/>'
        f'<g fill="#000000">{body}</g></svg>'
    )


def _encode_png_grayscale_1bit(width: int, height: int, rows_bits: list[bytes]) -> bytes:
    """Pure-stdlib PNG encoder for crisp 1-bit grayscale images (fallback if Pillow is unavailable)."""
    def chunk(tag: bytes, data: bytes) -> bytes:
        crc = zlib.crc32(tag + data) & 0xFFFFFFFF
        return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", crc)

    ihdr = struct.pack(">IIBBBBB", width, height, 1, 0, 0, 0, 0)
    raw = b"".join(b"\x00" + row for row in rows_bits)
    idat = zlib.compress(raw, level=9)
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", ihdr) + chunk(b"IDAT", idat) + chunk(b"IEND", b"")


def render_qr_png(
    matrix: list[list[bool]],
    output_path: Path,
    *,
    border: int = 4,
    module_px: int = 16,
) -> Path:
    """Writes a high-resolution, sharp, pure black-on-white PNG QR code with quiet zone."""
    if border < 4:
        raise ValueError(f"QR quiet zone border must be >= 4 modules (got {border})")
    if module_px < 4:
        raise ValueError(f"QR module_px must be >= 4 (got {module_px})")

    size = len(matrix)
    total_modules = size + border * 2
    img_px = total_modules * module_px
    output_path.parent.mkdir(parents=True, exist_ok=True)

    try:
        from PIL import Image  # type: ignore

        img = Image.new("RGB", (img_px, img_px), (255, 255, 255))
        pixels = img.load()
        for r, row in enumerate(matrix):
            y0 = (r + border) * module_px
            for c, dark in enumerate(row):
                if dark:
                    x0 = (c + border) * module_px
                    for dy in range(module_px):
                        for dx in range(module_px):
                            pixels[x0 + dx, y0 + dy] = (0, 0, 0)
        img.save(output_path, format="PNG")
    except ImportError:
        row_bytes_len = (img_px + 7) // 8
        white_row = bytes([0xFF] * row_bytes_len)
        rows_bits: list[bytes] = []
        for _ in range(border * module_px):
            rows_bits.append(white_row)
        for row in matrix:
            buf = bytearray([0xFF] * row_bytes_len)
            for c, dark in enumerate(row):
                if dark:
                    x0 = (c + border) * module_px
                    for x in range(x0, x0 + module_px):
                        buf[x // 8] &= ~(1 << (7 - (x % 8)))
            row_bytes = bytes(buf)
            for _ in range(module_px):
                rows_bits.append(row_bytes)
        for _ in range(border * module_px):
            rows_bits.append(white_row)
        output_path.write_bytes(_encode_png_grayscale_1bit(img_px, img_px, rows_bits))

    return output_path


@dataclass(frozen=True)
class ApkMetadata:
    path: Path
    package_name: str
    version_name: str
    version_code: str
    size_bytes: int
    modified_iso: str
    sha256: str
    signer_dn: str
    signer_sha256: str

    @property
    def human_size(self) -> str:
        mib = self.size_bytes / (1024 * 1024)
        return f"{mib:.2f} MiB ({self.size_bytes:,} bytes)"


def find_sdk_tool(tool_name: str) -> str | None:
    """Finds an Android SDK build-tool (apksigner / aapt2) without touching secrets."""
    search_roots: list[Path] = []
    for env_var in ("ANDROID_SDK_ROOT", "ANDROID_HOME"):
        raw = os.environ.get(env_var)
        if raw:
            search_roots.append(Path(raw) / "build-tools")
    search_roots.extend(
        [
            Path.home() / "Android" / "Sdk" / "build-tools",
            Path("/usr/lib/android-sdk/build-tools"),
            Path("/opt/android-sdk/build-tools"),
        ]
    )
    candidates: list[Path] = []
    for root in search_roots:
        if root.is_dir():
            for child in sorted(root.iterdir(), reverse=True):
                tool_path = child / tool_name
                if tool_path.is_file() and os.access(tool_path, os.X_OK):
                    candidates.append(tool_path)
    if candidates:
        return str(candidates[0])
    return shutil.which(tool_name)


def compute_sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as fh:
        while True:
            chunk = fh.read(READ_CHUNK_BYTES)
            if not chunk:
                break
            digest.update(chunk)
    return digest.hexdigest()


def inspect_apk(apk_path: Path, *, require_android_packaging: bool = True) -> ApkMetadata:
    """Validates APK existence, ZIP/manifest integrity, SDK signature, and extracts metadata."""
    resolved = apk_path.resolve()
    if not resolved.is_file():
        raise FileNotFoundError(f"Debug APK not found: {resolved}")
    stat = resolved.stat()
    if stat.st_size <= 0:
        raise ValueError(f"Debug APK is empty (0 bytes): {resolved}")

    try:
        with zipfile.ZipFile(resolved, "r") as zf:
            names = set(zf.namelist())
            if require_android_packaging and "AndroidManifest.xml" not in names:
                raise ValueError(f"Invalid APK archive (missing AndroidManifest.xml): {resolved}")
            corrupt_entry = zf.testzip()
            if corrupt_entry is not None:
                raise ValueError(f"Corrupt ZIP entry inside APK: {corrupt_entry}")
    except zipfile.BadZipFile as exc:
        raise ValueError(f"File is not a valid APK/ZIP archive: {resolved}") from exc

    pkg_name = EXPECTED_PACKAGE_ID
    version_name = "unknown"
    version_code = "unknown"
    signer_dn = "unverified"
    signer_sha256 = "unverified"

    if require_android_packaging:
        aapt2 = find_sdk_tool("aapt2")
        if aapt2:
            res = subprocess.run([aapt2, "dump", "badging", str(resolved)], capture_output=True, text=True)
            if res.returncode != 0:
                raise ValueError(f"aapt2 failed to parse APK ({res.returncode}): {res.stderr.strip()}")
            m = re.search(
                r"package:\s+name='([^']+)'\s+versionCode='([^']+)'\s+versionName='([^']*)'",
                res.stdout,
            )
            if not m:
                raise ValueError("Unable to parse package/version metadata from aapt2 output")
            pkg_name, version_code, version_name = m.group(1), m.group(2), m.group(3)
            if pkg_name != EXPECTED_PACKAGE_ID:
                raise ValueError(
                    f"Unexpected APK applicationId '{pkg_name}'; expected '{EXPECTED_PACKAGE_ID}'"
                )

        apksigner = find_sdk_tool("apksigner")
        if apksigner:
            res = subprocess.run(
                [apksigner, "verify", "--print-certs", str(resolved)],
                capture_output=True,
                text=True,
            )
            if res.returncode != 0:
                raise ValueError(f"APK signature verification failed: {res.stderr.strip()}")
            dn_match = re.search(r"Signer #1 certificate DN:\s*(.+)", res.stdout)
            sha_match = re.search(r"Signer #1 certificate SHA-256 digest:\s*([0-9a-fA-F]+)", res.stdout)
            if dn_match:
                signer_dn = dn_match.group(1).strip()
            if sha_match:
                signer_sha256 = sha_match.group(1).strip().lower()

    modified_iso = datetime.fromtimestamp(stat.st_mtime).astimezone().strftime("%Y-%m-%d %H:%M:%S %Z")
    return ApkMetadata(
        path=resolved,
        package_name=pkg_name,
        version_name=version_name,
        version_code=version_code,
        size_bytes=stat.st_size,
        modified_iso=modified_iso,
        sha256=compute_sha256(resolved),
        signer_dn=signer_dn,
        signer_sha256=signer_sha256,
    )


def _is_usable_private_ipv4(ip_str: str) -> bool:
    try:
        addr = ipaddress.ip_address(ip_str)
    except ValueError:
        return False
    return (
        isinstance(addr, ipaddress.IPv4Address)
        and addr.is_private
        and not addr.is_loopback
        and not addr.is_link_local
        and not addr.is_unspecified
    )


def _rank_interface(iface_name: str) -> int:
    lower = iface_name.lower()
    if any(lower.startswith(prefix) for prefix in VIRTUAL_IFACE_PREFIXES):
        return 3
    if lower.startswith(("wl", "wlan", "wifi")):
        return 0
    if lower.startswith(("en", "eth")):
        return 1
    return 2


def parse_ip_addr_output(output: str) -> list[tuple[str, str]]:
    """Extracts (interface_name, ipv4_address) pairs from `ip -4 -o addr show scope global`."""
    found: list[tuple[str, str]] = []
    for line in output.splitlines():
        parts = line.split()
        if len(parts) >= 4 and parts[2] == "inet":
            iface = parts[1].rstrip(":")
            ip_only = parts[3].split("/", 1)[0]
            if _is_usable_private_ipv4(ip_only):
                found.append((iface, ip_only))
    return sorted(found, key=lambda item: (_rank_interface(item[0]), item[0], item[1]))


def discover_lan_interface() -> tuple[str, str]:
    """Discovers a reachable private LAN (interface_name, ipv4_address) on the host."""
    udp_candidate: str | None = None
    for target in (("192.0.2.1", 80), ("10.255.255.255", 1)):
        try:
            with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as sock:
                sock.connect(target)
                ip = sock.getsockname()[0]
                if _is_usable_private_ipv4(ip):
                    udp_candidate = ip
                    break
        except OSError:
            continue

    iface_candidates: list[tuple[str, str]] = []
    if shutil.which("ip"):
        # Only consider UP interfaces (`up`) so link-down bridges like lxcbr0 are excluded.
        res = subprocess.run(
            ["ip", "-4", "-o", "addr", "show", "up", "scope", "global"],
            capture_output=True,
            text=True,
        )
        if res.returncode == 0:
            iface_candidates = parse_ip_addr_output(res.stdout)

    if iface_candidates:
        physical = [c for c in iface_candidates if _rank_interface(c[0]) <= 2]
        if udp_candidate:
            for iface, ip in physical:
                if ip == udp_candidate:
                    return (iface, ip)
        if physical:
            return physical[0]
        if udp_candidate:
            for iface, ip in iface_candidates:
                if ip == udp_candidate:
                    return (iface, ip)
        return iface_candidates[0]

    if udp_candidate:
        return ("unknown", udp_candidate)

    raise RuntimeError(
        "No reachable private LAN IPv4 address was found. "
        "Connect your laptop to the same Wi-Fi/LAN network as your phone and retry."
    )


def discover_lan_ipv4() -> str:
    """Discovers a reachable private LAN IPv4 address on the host."""
    return discover_lan_interface()[1]


def check_firewall_status(iface: str, port: int) -> list[str]:
    """Non-destructively inspects local firewall state and returns diagnostic lines."""
    notes: list[str] = []
    ufw_conf = Path("/etc/ufw/ufw.conf")
    if ufw_conf.is_file():
        try:
            text = ufw_conf.read_text(encoding="utf-8", errors="ignore")
            if re.search(r"^\s*ENABLED\s*=\s*yes\s*$", text, re.MULTILINE | re.IGNORECASE):
                iface_hint = iface if iface and iface != "unknown" else "wlp1s0"
                notes.append(
                    f"UFW firewall is enabled. If your phone cannot connect, allow this session port "
                    f"temporarily: sudo ufw allow in on {iface_hint} to any port {port} proto tcp"
                )
        except OSError:
            pass

    firewall_cmd = shutil.which("firewall-cmd")
    if firewall_cmd:
        try:
            res = subprocess.run([firewall_cmd, "--state"], capture_output=True, text=True, timeout=2)
            if res.returncode == 0 and res.stdout.strip() == "running":
                notes.append(
                    f"firewalld is running. If your phone cannot connect, allow TCP port {port}: "
                    f"sudo firewall-cmd --add-port={port}/tcp"
                )
        except (OSError, subprocess.SubprocessError):
            pass

    return notes


def render_download_page(meta: ApkMetadata, token: str, page_url: str) -> bytes:
    """Renders the static mobile-friendly local download page without leaking filesystem paths."""
    apk_href = f"/s/{token}/{DOWNLOAD_FILENAME}"
    qr_svg = render_qr_svg(generate_qr_matrix(page_url), border=4, size_px=240)
    page = f"""<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Arclune Debug APK</title>
<style>
  :root {{ color-scheme: dark; }}
  body {{
    margin: 0; font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
    background: #0d1017; color: #f3f5f8; padding: 20px;
    display: flex; justify-content: center;
  }}
  .card {{
    width: 100%; max-width: 480px; background: #161b26; border: 1px solid #273043;
    border-radius: 18px; padding: 22px; box-shadow: 0 18px 40px rgba(0,0,0,0.45);
  }}
  h1 {{ margin: 0 0 6px; font-size: 22px; letter-spacing: 0.4px; }}
  .sub {{ color: #9aa7bd; font-size: 13px; margin-bottom: 18px; }}
  .btn {{
    display: block; text-align: center; background: #e84855; color: #fff; text-decoration: none;
    font-weight: 700; font-size: 16px; padding: 14px 18px; border-radius: 12px; margin: 14px 0 18px;
  }}
  .btn:active {{ opacity: 0.88; }}
  dl {{ display: grid; grid-template-columns: auto 1fr; gap: 8px 12px; font-size: 13px; margin: 0; }}
  dt {{ color: #9aa7bd; font-weight: 600; }}
  dd {{ margin: 0; word-break: break-all; color: #eef2f8; }}
  .note {{
    margin-top: 18px; padding: 12px; border-radius: 10px; background: #111622;
    border: 1px solid #232c3e; color: #c7d1e0; font-size: 12.5px; line-height: 1.45;
  }}
  .qr {{ display: flex; justify-content: center; margin-top: 16px; }}
  code {{ font-family: ui-monospace, SFMono-Regular, Menlo, monospace; font-size: 11.5px; }}
</style>
</head>
<body>
  <main class="card">
    <h1>Arclune</h1>
    <div class="sub">Local Wi-Fi Debug Build ({html.escape(meta.package_name)})</div>
    <a class="btn" href="{apk_href}" download="{DOWNLOAD_FILENAME}">Download {DOWNLOAD_FILENAME}</a>
    <dl>
      <dt>Version</dt><dd>{html.escape(meta.version_name)}</dd>
      <dt>Version code</dt><dd>{html.escape(meta.version_code)}</dd>
      <dt>Size</dt><dd>{html.escape(meta.human_size)}</dd>
      <dt>Built</dt><dd>{html.escape(meta.modified_iso)}</dd>
      <dt>SHA-256</dt><dd><code>{html.escape(meta.sha256)}</code></dd>
    </dl>
    <div class="note">
      <strong>Install steps:</strong><br>
      1. Your device must be on the same Wi-Fi/LAN network.<br>
      2. Tap Download above, then open the completed file.<br>
      3. Allow <em>Install unknown apps</em> for your browser if Android prompts.<br>
      4. If Android reports a package or signature conflict, stop and compare the signing certificate instead of clearing app data.
    </div>
    <div class="qr">{qr_svg}</div>
  </main>
</body>
</html>
"""
    return page.encode("utf-8")


@dataclass(frozen=True)
class ShareConfig:
    apk_meta: ApkMetadata
    token: str
    page_url: str
    page_bytes: bytes


class ShareHttpServer(ThreadingHTTPServer):
    allow_reuse_address = True
    daemon_threads = True

    def __init__(self, server_address: tuple[str, int], config: ShareConfig) -> None:
        self.share_config = config
        super().__init__(server_address, ShareRequestHandler)


class ShareRequestHandler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"
    server_version = "ArcluneLocalShare/1.0"
    sys_version = ""

    def setup(self) -> None:
        super().setup()
        self.connection.settimeout(30.0)

    def log_message(self, format: str, *args: object) -> None:
        # Redact session token before writing HTTP request logs.
        msg = format % args
        token = self.server.share_config.token
        safe_msg = msg.replace(token, "<session>")
        sys.stderr.write(f"[share] {self.address_string()} - {safe_msg}\n")

    def do_GET(self) -> None:
        self._handle_request(send_body=True)

    def do_HEAD(self) -> None:
        self._handle_request(send_body=False)

    def do_POST(self) -> None:
        self._send_text(HTTPStatus.METHOD_NOT_ALLOWED, "Method not allowed\n")

    def do_PUT(self) -> None:
        self._send_text(HTTPStatus.METHOD_NOT_ALLOWED, "Method not allowed\n")

    def do_DELETE(self) -> None:
        self._send_text(HTTPStatus.METHOD_NOT_ALLOWED, "Method not allowed\n")

    def _normalized_route(self) -> str | None:
        raw_path = self.path.split("?", 1)[0].split("#", 1)[0]
        decoded = unquote(raw_path)
        if "\x00" in decoded or "\\" in decoded:
            return None
        parts = [seg for seg in decoded.split("/") if seg != ""]
        if any(seg in (".", "..") for seg in parts):
            return None
        return "/" + "/".join(parts)

    def _handle_request(self, *, send_body: bool) -> None:
        route = self._normalized_route()
        if route is None:
            self._send_text(HTTPStatus.BAD_REQUEST, "Invalid path\n", send_body=send_body)
            return

        cfg: ShareConfig = self.server.share_config
        page_route = f"/s/{cfg.token}"
        apk_route = f"/s/{cfg.token}/{DOWNLOAD_FILENAME}"

        if route == page_route:
            body = cfg.page_bytes
            self.send_response(HTTPStatus.OK)
            self.send_header("Content-Type", "text/html; charset=utf-8")
            self.send_header("Content-Length", str(len(body)))
            self._send_security_headers()
            self.end_headers()
            if send_body:
                self.wfile.write(body)
            return

        if route == apk_route:
            self._serve_apk(cfg.apk_meta, send_body=send_body)
            return

        self._send_text(HTTPStatus.NOT_FOUND, "Not found\n", send_body=send_body)

    def _serve_apk(self, meta: ApkMetadata, *, send_body: bool) -> None:
        size = meta.size_bytes
        range_header = self.headers.get("Range")
        start = 0
        end = size - 1
        status = HTTPStatus.OK

        if range_header:
            match = re.fullmatch(r"bytes=(\d*)-(\d*)", range_header.strip())
            if not match or (not match.group(1) and not match.group(2)):
                self.send_response(HTTPStatus.REQUESTED_RANGE_NOT_SATISFIABLE)
                self.send_header("Content-Range", f"bytes */{size}")
                self.send_header("Content-Length", "0")
                self._send_security_headers()
                self.end_headers()
                return
            if match.group(1):
                start = int(match.group(1))
                end = int(match.group(2)) if match.group(2) else size - 1
            else:
                suffix_len = int(match.group(2))
                start = max(0, size - suffix_len)
                end = size - 1
            if start >= size or end < start or end >= size:
                self.send_response(HTTPStatus.REQUESTED_RANGE_NOT_SATISFIABLE)
                self.send_header("Content-Range", f"bytes */{size}")
                self.send_header("Content-Length", "0")
                self._send_security_headers()
                self.end_headers()
                return
            status = HTTPStatus.PARTIAL_CONTENT

        content_length = (end - start) + 1
        self.send_response(status)
        self.send_header("Content-Type", APK_MIME_TYPE)
        self.send_header("Content-Disposition", f'attachment; filename="{DOWNLOAD_FILENAME}"')
        self.send_header("Accept-Ranges", "bytes")
        if status == HTTPStatus.PARTIAL_CONTENT:
            self.send_header("Content-Range", f"bytes {start}-{end}/{size}")
        self.send_header("Content-Length", str(content_length))
        self.send_header("ETag", f'"{meta.sha256}"')
        self._send_security_headers()
        self.end_headers()

        if not send_body:
            return

        remaining = content_length
        with meta.path.open("rb") as fh:
            fh.seek(start)
            while remaining > 0:
                chunk = fh.read(min(READ_CHUNK_BYTES, remaining))
                if not chunk:
                    break
                try:
                    self.wfile.write(chunk)
                except (BrokenPipeError, ConnectionResetError):
                    self.close_connection = True
                    break
                remaining -= len(chunk)

    def _send_security_headers(self) -> None:
        self.send_header("Cache-Control", "no-store")
        self.send_header("X-Content-Type-Options", "nosniff")
        self.send_header("Referrer-Policy", "no-referrer")
        self.send_header("X-Frame-Options", "DENY")

    def _send_text(self, status: HTTPStatus, text: str, *, send_body: bool = True) -> None:
        body = text.encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "text/plain; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self._send_security_headers()
        self.end_headers()
        if send_body:
            self.wfile.write(body)


def validate_port(raw_port: int) -> int:
    if raw_port < 0 or raw_port > 65535:
        raise ValueError(f"Port {raw_port} out of valid range (1..65535)")
    return raw_port


def parse_args(argv: Iterable[str] | None = None) -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="Serve Arclune debug APK over local Wi-Fi with a session token and QR code."
    )
    parser.add_argument(
        "--apk",
        type=Path,
        required=True,
        help="Path to app-debug.apk",
    )
    parser.add_argument(
        "--port",
        type=int,
        default=0,
        help="TCP port to listen on (0 selects an open ephemeral port automatically).",
    )
    parser.add_argument(
        "--bind",
        default=None,
        help="Optional explicit bind IPv4 address (defaults to discovered LAN IPv4).",
    )
    parser.add_argument(
        "--qr-out",
        type=Path,
        default=None,
        help="Optional output path for the generated high-res PNG QR code.",
    )
    parser.add_argument(
        "--no-open",
        action="store_true",
        help="Do not automatically open the generated QR PNG image.",
    )
    return parser.parse_args(list(argv) if argv is not None else None)


def start_share_server(
    apk_path: Path,
    *,
    port: int = 0,
    bind_host: str | None = None,
    require_android_packaging: bool = True,
) -> tuple[ShareHttpServer, ApkMetadata]:
    validate_port(port)
    meta = inspect_apk(apk_path, require_android_packaging=require_android_packaging)
    host = bind_host or discover_lan_ipv4()
    token = secrets.token_urlsafe(16)

    # Create server first so automatic port selection (port=0) reveals actual bound port.
    placeholder_cfg = ShareConfig(apk_meta=meta, token=token, page_url="", page_bytes=b"")
    server = ShareHttpServer((host, port), placeholder_cfg)
    actual_port = server.server_address[1]
    page_url = f"http://{host}:{actual_port}/s/{token}"
    page_bytes = render_download_page(meta, token, page_url)
    server.share_config = ShareConfig(
        apk_meta=meta,
        token=token,
        page_url=page_url,
        page_bytes=page_bytes,
    )
    return server, meta


def main(argv: Iterable[str] | None = None) -> int:
    args = parse_args(argv)
    if args.bind:
        iface_name, host_ip = ("explicit", args.bind)
    else:
        try:
            iface_name, host_ip = discover_lan_interface()
        except RuntimeError as exc:
            sys.stderr.write(f"Error: {exc}\n")
            return 1

    try:
        server, meta = start_share_server(
            args.apk,
            port=args.port,
            bind_host=host_ip,
        )
    except (ValueError, FileNotFoundError, RuntimeError, OSError) as exc:
        sys.stderr.write(f"Error: {exc}\n")
        return 1

    cfg = server.share_config
    actual_port = server.server_address[1]
    qr = generate_qr_matrix(cfg.page_url)
    use_ansi = sys.stdout.isatty() and os.environ.get("NO_COLOR") is None

    qr_dir = Path(tempfile.gettempdir()) / "arclune-share"
    qr_png_path = args.qr_out or (qr_dir / f"arclune-qr-{actual_port}.png")
    qr_svg_path = qr_png_path.with_suffix(".svg")
    render_qr_png(qr, qr_png_path, border=4, module_px=16)
    qr_svg_path.parent.mkdir(parents=True, exist_ok=True)
    qr_svg_path.write_text(render_qr_svg(qr, border=4, size_px=400), encoding="utf-8")

    fw_notes = check_firewall_status(iface_name, actual_port)

    print("")
    print("=== Arclune Debug APK Local Wi-Fi Distribution ===")
    print(f"Interface    : {iface_name} ({host_ip})")
    print(f"Listening    : {host_ip}:{actual_port}")
    print(f"Package      : {meta.package_name}")
    print(f"Version      : {meta.version_name} (code {meta.version_code})")
    print(f"Size         : {meta.human_size}")
    print(f"Modified     : {meta.modified_iso}")
    print(f"SHA-256      : {meta.sha256}")
    print(f"Signer       : {meta.signer_dn}")
    print(f"Cert SHA-256 : {meta.signer_sha256}")
    print("")
    print(render_qr_terminal(qr, use_ansi=use_ansi, border=4))
    print("")
    print(f"QR PNG       : {qr_png_path}")
    print(f"QR SVG       : {qr_svg_path}")
    print(f"Download Page: {cfg.page_url}")
    print(f"Direct APK   : {cfg.page_url}/{DOWNLOAD_FILENAME}")
    print("")
    for note in fw_notes:
        print(f"Firewall     : {note}")
    print("Note: Connect your Android device to the same Wi-Fi/LAN network.")
    print("      If the terminal QR does not scan cleanly, scan the opened PNG image.")
    print("Press Ctrl+C to stop the server.")
    sys.stdout.flush()

    if not args.no_open and (os.environ.get("DISPLAY") or os.environ.get("WAYLAND_DISPLAY")):
        opener = shutil.which("xdg-open")
        if opener:
            try:
                subprocess.Popen(
                    [opener, str(qr_png_path)],
                    stdout=subprocess.DEVNULL,
                    stderr=subprocess.DEVNULL,
                    start_new_session=True,
                )
            except OSError:
                pass

    def handle_signal(signum: int, _frame: object) -> None:
        raise KeyboardInterrupt()

    signal.signal(signal.SIGINT, handle_signal)
    signal.signal(signal.SIGTERM, handle_signal)

    try:
        server.serve_forever()
    except KeyboardInterrupt:
        print("\nStopping local APK share server...")
    finally:
        server.server_close()
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
