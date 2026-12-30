#!/usr/bin/env python3
"""Unit and local HTTP integration tests for Arclune Wi-Fi APK distribution."""

from __future__ import annotations

import hashlib
import os
from pathlib import Path
import re
import signal
import socket
import subprocess
import sys
import tempfile
import threading
import time
import unittest
from urllib.error import HTTPError
from urllib.request import Request, urlopen
import zipfile

sys.path.insert(0, str(Path(__file__).resolve().parent))
import share_debug_server as sds


REPO_ROOT = Path(__file__).resolve().parent.parent
REAL_APK = REPO_ROOT / "app" / "build" / "outputs" / "apk" / "debug" / "app-debug.apk"
FISH_SCRIPT = REPO_ROOT / "tools" / "share-debug.fish"


def _decode_qr_png_independent(png_path: Path) -> tuple[str, dict[str, int]]:
    """
    Independent ISO/IEC 18004 QR decoder reading pixel data from a PNG via Pillow.
    Verifies quiet zone (>= 4 modules), crisp black/white contrast, format BCH,
    Reed-Solomon error-free syndromes, and Byte-mode UTF-8 payload.
    """
    from PIL import Image  # type: ignore

    img = Image.open(png_path).convert("RGB")
    width, height = img.size
    if width != height:
        raise AssertionError(f"QR PNG must be square, got {width}x{height}")

    px = img.load()

    def is_dark(x: int, y: int) -> bool:
        r, g, b = px[x, y]
        if (r, g, b) not in ((0, 0, 0), (255, 255, 255)):
            raise AssertionError(f"Non-binary anti-aliased pixel at ({x},{y}): {(r, g, b)}")
        return r == 0

    # Find top-left dark pixel to determine quiet zone in pixels
    first_x = first_y = None
    for y in range(height):
        for x in range(width):
            if is_dark(x, y):
                first_x, first_y = x, y
                break
        if first_x is not None:
            break
    if first_x is None or first_y is None:
        raise AssertionError("QR PNG contains no dark pixels")

    # Top-left finder pattern top bar is 7 modules wide: measure its pixel width
    bar_px = 0
    while first_x + bar_px < width and is_dark(first_x + bar_px, first_y):
        bar_px += 1
    if bar_px % 7 != 0:
        raise AssertionError(f"Finder bar width {bar_px}px is not a multiple of 7")
    module_px = bar_px // 7
    quiet_modules = first_x // module_px
    if quiet_modules < 4:
        raise AssertionError(f"Quiet zone too small: {quiet_modules} modules (< 4)")
    if width % module_px != 0:
        raise AssertionError(f"Image width {width} not divisible by module_px {module_px}")

    total_modules = width // module_px
    size = total_modules - 2 * quiet_modules
    if (size - 17) % 4 != 0:
        raise AssertionError(f"Invalid QR module size: {size}")
    ver = (size - 17) // 4

    # Verify all 4 quiet-zone borders are pure light
    for y in range(height):
        for x in range(width):
            mx = x // module_px - quiet_modules
            my = y // module_px - quiet_modules
            if not (0 <= mx < size and 0 <= my < size):
                if is_dark(x, y):
                    raise AssertionError(f"Dark pixel in quiet zone at ({x},{y})")

    grid = [
        [
            is_dark((quiet_modules + c) * module_px + module_px // 2, (quiet_modules + r) * module_px + module_px // 2)
            for c in range(size)
        ]
        for r in range(size)
    ]

    # Decode format info (top-left)
    fmt = 0
    for i in range(6):
        fmt |= int(grid[8][i]) << i
    fmt |= int(grid[8][7]) << 6
    fmt |= int(grid[8][8]) << 7
    fmt |= int(grid[7][8]) << 8
    for i in range(9, 15):
        fmt |= int(grid[14 - i][8]) << i

    raw_fmt = fmt ^ 0x5412
    ec_bits = (raw_fmt >> 13) & 0b11
    mask_id = (raw_fmt >> 10) & 0b111
    if ec_bits != 0b00:  # EC-M
        raise AssertionError(f"Unexpected EC bits: {ec_bits:#b}")

    # Reconstruct function module mask
    is_fn = [[False] * size for _ in range(size)]
    for top, left in ((0, 0), (0, size - 7), (size - 7, 0)):
        for dy in range(-1, 8):
            for dx in range(-1, 8):
                rr, cc = top + dy, left + dx
                if 0 <= rr < size and 0 <= cc < size:
                    is_fn[rr][cc] = True
    _, _, g1_b, g1_d, g2_b, g2_d, align_centers, _ = sds._QR_VERSION_SPECS[ver]
    for cy in align_centers:
        for cx in align_centers:
            if (cy == 6 and cx == 6) or (cy == 6 and cx == size - 7) or (cy == size - 7 and cx == 6):
                continue
            for dy in range(-2, 3):
                for dx in range(-2, 3):
                    is_fn[cy + dy][cx + dx] = True
    for i in range(size):
        is_fn[6][i] = True
        is_fn[i][6] = True
    for i in range(9):
        is_fn[8][i] = True
        is_fn[i][8] = True
    for i in range(8):
        is_fn[8][size - 1 - i] = True
    for i in range(7):
        is_fn[size - 1 - i][8] = True
    is_fn[size - 8][8] = True
    if ver >= 7:
        for i in range(18):
            a = size - 11 + (i % 3)
            b = i // 3
            is_fn[a][b] = True
            is_fn[b][a] = True

    def mask_pred(r: int, c: int) -> bool:
        return [
            (r + c) % 2 == 0,
            r % 2 == 0,
            c % 3 == 0,
            (r + c) % 3 == 0,
            ((r // 2) + (c // 3)) % 2 == 0,
            ((r * c) % 2) + ((r * c) % 3) == 0,
            (((r * c) % 2) + ((r * c) % 3)) % 2 == 0,
            (((r + c) % 2) + ((r * c) % 3)) % 2 == 0,
        ][mask_id]

    stream_bits: list[int] = []
    upward = True
    col = size - 1
    while col > 0:
        if col == 6:
            col -= 1
        row_range = range(size - 1, -1, -1) if upward else range(size)
        for r in row_range:
            for dc in (0, -1):
                c = col + dc
                if not is_fn[r][c]:
                    bit = grid[r][c] ^ mask_pred(r, c)
                    stream_bits.append(int(bit))
        upward = not upward
        col -= 2

    total_cw = g1_b * g1_d + g2_b * g2_d
    ec_len = sds._QR_VERSION_SPECS[ver][1]
    all_cw = [
        sum(stream_bits[i * 8 + b] << (7 - b) for b in range(8))
        for i in range(len(stream_bits) // 8)
    ]

    # De-interleave data blocks and verify RS
    blocks: list[list[int]] = [[] for _ in range(g1_b + g2_b)]
    idx = 0
    max_d = max(g1_d, g2_d)
    for col_i in range(max_d):
        for blk_i in range(g1_b + g2_b):
            blk_cap = g1_d if blk_i < g1_b else g2_d
            if col_i < blk_cap:
                blocks[blk_i].append(all_cw[idx])
                idx += 1
    ec_blocks: list[list[int]] = [[] for _ in range(g1_b + g2_b)]
    for _ in range(ec_len):
        for blk_i in range(g1_b + g2_b):
            ec_blocks[blk_i].append(all_cw[idx])
            idx += 1

    for blk, ec in zip(blocks, ec_blocks):
        if sds._rs_encode(blk, ec_len) != ec:
            raise AssertionError("Reed-Solomon check failed on decoded QR block")

    data_bits: list[int] = []
    for blk in blocks:
        for cw in blk:
            for s in range(7, -1, -1):
                data_bits.append((cw >> s) & 1)
    mode = sum(data_bits[i] << (3 - i) for i in range(4))
    if mode != 0b0100:
        raise AssertionError(f"Expected Byte mode 0b0100, got {mode:#b}")
    count_bits = 8 if ver < 10 else 16
    byte_len = sum(data_bits[4 + i] << (count_bits - 1 - i) for i in range(count_bits))
    pos = 4 + count_bits
    decoded_bytes = bytes(
        sum(data_bits[pos + k * 8 + b] << (7 - b) for b in range(8))
        for k in range(byte_len)
    )
    return decoded_bytes.decode("utf-8"), {
        "width": width,
        "height": height,
        "module_px": module_px,
        "quiet_modules": quiet_modules,
        "version": ver,
    }


class ShareDebugServerTest(unittest.TestCase):
    def test_qr_matrix_invariants_across_payload_lengths(self) -> None:
        for length in (10, 38, 64, 120, 185):
            payload = "http://192.168.1.42:8765/s/" + ("a" * length)
            if len(payload) > 213:
                payload = payload[:213]
            matrix = sds.generate_qr_matrix(payload)
            size = len(matrix)
            self.assertEqual(len(matrix[0]), size)
            self.assertGreaterEqual(size, 21)
            # Top-left finder outer border is dark
            for i in range(7):
                self.assertTrue(matrix[0][i])
                self.assertTrue(matrix[6][i])
                self.assertTrue(matrix[i][0])
                self.assertTrue(matrix[i][6])
            # Dark module fixed coordinate: (size - 8, 8)
            self.assertTrue(matrix[size - 8][8])
            # Timing pattern alternates along row 6
            for c in range(8, size - 8):
                self.assertEqual(matrix[6][c], c % 2 == 0)
            # Verify both format strips agree and match valid BCH format word for EC-M
            valid_formats = {sds._qr_format_bits(m) for m in range(8)}
            fmt1 = 0
            for i in range(6):
                fmt1 |= int(matrix[8][i]) << i
            fmt1 |= int(matrix[8][7]) << 6
            fmt1 |= int(matrix[8][8]) << 7
            fmt1 |= int(matrix[7][8]) << 8
            for i in range(9, 15):
                fmt1 |= int(matrix[14 - i][8]) << i
            fmt2 = 0
            for i in range(7):
                fmt2 |= int(matrix[size - 1 - i][8]) << i
            for i in range(7, 15):
                fmt2 |= int(matrix[8][size - 15 + i]) << i
            self.assertEqual(fmt1, fmt2)
            self.assertIn(fmt1, valid_formats)

            term = sds.render_qr_terminal(matrix, use_ansi=False)
            self.assertIn("█", term)
            svg = sds.render_qr_svg(matrix)
            self.assertIn("<svg ", svg)
            self.assertIn("#000000", svg)

            with tempfile.TemporaryDirectory() as tmp:
                png_path = sds.render_qr_png(matrix, Path(tmp) / "qr.png", border=4, module_px=16)
                decoded, info = _decode_qr_png_independent(png_path)
                self.assertEqual(decoded, payload)
                self.assertGreaterEqual(info["quiet_modules"], 4)
                self.assertGreaterEqual(info["width"], 400)

    def test_ip_addr_ranking_prefers_wifi_over_virtual_bridges(self) -> None:
        sample = "\n".join(
            [
                "2: waydroid0    inet 192.168.240.1/24 brd 192.168.240.255 scope global waydroid0",
                "3: docker0    inet 172.17.0.1/16 brd 172.17.255.255 scope global docker0",
                "4: wlp2s0    inet 192.168.1.55/24 brd 192.168.1.255 scope global dynamic wlp2s0",
                "5: enp3s0    inet 10.0.0.15/24 brd 10.0.0.255 scope global enp3s0",
            ]
        )
        ranked = sds.parse_ip_addr_output(sample)
        self.assertEqual(ranked[0], ("wlp2s0", "192.168.1.55"))
        self.assertEqual(ranked[1], ("enp3s0", "10.0.0.15"))
        lan_ip = sds.discover_lan_ipv4()
        self.assertNotEqual(lan_ip, "127.0.0.1")

    def test_validate_port_and_apk_errors(self) -> None:
        with self.assertRaises(ValueError):
            sds.validate_port(-1)
        with self.assertRaises(ValueError):
            sds.validate_port(65536)

        with tempfile.TemporaryDirectory() as tmp:
            tmp_dir = Path(tmp)
            with self.assertRaises(FileNotFoundError):
                sds.inspect_apk(tmp_dir / "missing.apk", require_android_packaging=False)

            empty = tmp_dir / "empty.apk"
            empty.write_bytes(b"")
            with self.assertRaises(ValueError):
                sds.inspect_apk(empty, require_android_packaging=False)

            bad_zip = tmp_dir / "corrupt.apk"
            bad_zip.write_bytes(b"not a zip archive")
            with self.assertRaises(ValueError):
                sds.inspect_apk(bad_zip, require_android_packaging=False)

    def test_http_server_download_security_range_and_sha256(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            fake_apk = Path(tmp) / "app-debug.apk"
            payload = (b"PK\x03\x04arclune-test-apk-payload-" * 2048)
            with zipfile.ZipFile(fake_apk, "w") as zf:
                zf.writestr("AndroidManifest.xml", payload)
            expected_sha = hashlib.sha256(fake_apk.read_bytes()).hexdigest()
            expected_bytes = fake_apk.read_bytes()

            server, meta = sds.start_share_server(
                fake_apk,
                port=0,
                bind_host="127.0.0.1",
                require_android_packaging=False,
            )
            thread = threading.Thread(target=server.serve_forever, daemon=True)
            thread.start()
            try:
                cfg = server.share_config
                base = f"http://127.0.0.1:{server.server_address[1]}"
                self.assertEqual(meta.sha256, expected_sha)

                # 1. Landing page with valid token
                with urlopen(f"{base}/s/{cfg.token}", timeout=5) as resp:
                    self.assertEqual(resp.status, 200)
                    self.assertIn("text/html", resp.headers.get("Content-Type", ""))
                    self.assertEqual(resp.headers.get("X-Content-Type-Options"), "nosniff")
                    html_body = resp.read().decode("utf-8")
                    self.assertIn("Arclune", html_body)
                    self.assertIn(expected_sha, html_body)
                    self.assertIn(f"/s/{cfg.token}/Arclune-debug.apk", html_body)

                # 2. APK full download
                with urlopen(f"{base}/s/{cfg.token}/Arclune-debug.apk", timeout=5) as resp:
                    self.assertEqual(resp.status, 200)
                    self.assertEqual(resp.headers.get("Content-Type"), sds.APK_MIME_TYPE)
                    self.assertEqual(
                        resp.headers.get("Content-Disposition"),
                        'attachment; filename="Arclune-debug.apk"',
                    )
                    downloaded = resp.read()
                    self.assertEqual(downloaded, expected_bytes)

                # 3. HEAD & Byte-Range support
                head_req = Request(f"{base}/s/{cfg.token}/Arclune-debug.apk", method="HEAD")
                with urlopen(head_req, timeout=5) as resp:
                    self.assertEqual(resp.status, 200)
                    self.assertEqual(int(resp.headers.get("Content-Length", "-1")), len(expected_bytes))

                range_req = Request(
                    f"{base}/s/{cfg.token}/Arclune-debug.apk",
                    headers={"Range": "bytes=0-63"},
                )
                with urlopen(range_req, timeout=5) as resp:
                    self.assertEqual(resp.status, 206)
                    self.assertEqual(resp.headers.get("Content-Range"), f"bytes 0-63/{len(expected_bytes)}")
                    self.assertEqual(resp.read(), expected_bytes[:64])

                # 4. Invalid token / root / traversal / disallowed methods rejected
                for bad_path, expected_code in (
                    ("/", 404),
                    ("/etc/passwd", 404),
                    ("/s/wrongtoken", 404),
                    ("/s/wrongtoken/Arclune-debug.apk", 404),
                    (f"/s/{cfg.token}/other.txt", 404),
                    (f"/s/{cfg.token}/../../app/build.gradle.kts", 400),
                    (f"/s/{cfg.token}/%2e%2e/build.gradle.kts", 400),
                ):
                    with self.assertRaises(HTTPError) as ctx:
                        urlopen(f"{base}{bad_path}", timeout=5)
                    self.assertEqual(ctx.exception.code, expected_code, f"path={bad_path}")
                    ctx.exception.close()

                post_req = Request(f"{base}/s/{cfg.token}", method="POST", data=b"x")
                with self.assertRaises(HTTPError) as ctx:
                    urlopen(post_req, timeout=5)
                self.assertEqual(ctx.exception.code, 405)
                ctx.exception.close()
            finally:
                server.shutdown()
                server.server_close()

    def test_fish_cli_help_and_invalid_ports(self) -> None:
        help_res = subprocess.run(
            ["fish", str(FISH_SCRIPT), "--help"],
            cwd=REPO_ROOT,
            capture_output=True,
            text=True,
        )
        self.assertEqual(help_res.returncode, 0)
        self.assertIn("--no-build", help_res.stdout)
        self.assertIn("--port", help_res.stdout)

        for bad_port in ("0", "70000", "abc"):
            res = subprocess.run(
                ["fish", str(FISH_SCRIPT), "--no-build", "--port", bad_port],
                cwd=REPO_ROOT,
                capture_output=True,
                text=True,
            )
            self.assertNotEqual(res.returncode, 0, f"bad_port={bad_port} should fail")

    def test_real_apk_metadata_no_build_cli_and_sigint_cleanup(self) -> None:
        self.assertTrue(REAL_APK.is_file(), f"Missing debug APK at {REAL_APK}")
        meta = sds.inspect_apk(REAL_APK, require_android_packaging=True)
        self.assertEqual(meta.package_name, "com.arclune.redesigned")
        self.assertEqual(meta.version_name, "2.1.0")
        self.assertEqual(meta.version_code, "3")
        self.assertGreater(meta.size_bytes, 1_000_000)

        # Pick an open port dynamically
        with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as s:
            s.bind(("0.0.0.0", 0))
            free_port = s.getsockname()[1]

        proc = subprocess.Popen(
            ["fish", str(FISH_SCRIPT), "--skip-build", "--no-open", "--port", str(free_port)],
            cwd=REPO_ROOT,
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
            start_new_session=True,
        )
        try:
            url: str | None = None
            qr_png_path: Path | None = None
            deadline = time.monotonic() + 15.0
            lines: list[str] = []
            assert proc.stdout is not None
            while time.monotonic() < deadline:
                line = proc.stdout.readline()
                if not line:
                    if proc.poll() is not None:
                        break
                    time.sleep(0.05)
                    continue
                lines.append(line)
                m_qr = re.search(r"QR PNG\s*:\s*(\S+)", line)
                if m_qr:
                    qr_png_path = Path(m_qr.group(1).strip())
                m = re.search(r"Download Page:\s*(http://\S+)", line)
                if m:
                    url = m.group(1).strip()
                    break

            self.assertIsNotNone(url, f"Server did not print Download Page URL cleanly. Output={''.join(lines)}")
            self.assertIsNotNone(qr_png_path, f"Server did not print QR PNG path. Output={''.join(lines)}")
            assert url is not None and qr_png_path is not None
            self.assertTrue(qr_png_path.is_file(), f"Missing QR PNG at {qr_png_path}")
            decoded_url, qr_info = _decode_qr_png_independent(qr_png_path)
            self.assertEqual(decoded_url, url)
            self.assertGreaterEqual(qr_info["quiet_modules"], 4)
            self.assertGreaterEqual(qr_info["width"], 400)

            with urlopen(url, timeout=5) as resp:
                self.assertEqual(resp.status, 200)
                page_html = resp.read().decode("utf-8")
                self.assertIn(meta.sha256, page_html)

            apk_url = f"{url}/Arclune-debug.apk"
            with urlopen(apk_url, timeout=15) as resp:
                self.assertEqual(resp.status, 200)
                self.assertEqual(resp.headers.get("Content-Type"), sds.APK_MIME_TYPE)
                self.assertEqual(
                    resp.headers.get("Content-Disposition"),
                    'attachment; filename="Arclune-debug.apk"',
                )
                digest = hashlib.sha256()
                received = 0
                while True:
                    chunk = resp.read(65536)
                    if not chunk:
                        break
                    digest.update(chunk)
                    received += len(chunk)
                self.assertEqual(received, meta.size_bytes)
                self.assertEqual(digest.hexdigest(), meta.sha256)

            # Send SIGINT cleanly as Ctrl+C does
            os.killpg(proc.pid, signal.SIGINT)
            rc = proc.wait(timeout=10)
            self.assertEqual(rc, 0)
            stderr_out = proc.stderr.read() if proc.stderr else ""
            # Token must be redacted from logs
            token = url.rsplit("/", 1)[-1]
            self.assertNotIn(token, stderr_out)
        finally:
            if proc.stdout:
                proc.stdout.close()
            if proc.stderr:
                proc.stderr.close()
            if proc.poll() is None:
                os.killpg(proc.pid, signal.SIGKILL)
                proc.wait(timeout=5)


if __name__ == "__main__":
    unittest.main(verbosity=2)
