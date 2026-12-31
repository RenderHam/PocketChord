#!/usr/bin/env python3
"""Static validation for the committed vintage-comic drawables.

Runs in cloud CI (ubuntu-latest system python3, no Pillow, no Android SDK):
checks PNG integrity, expected dimensions, XML shape, and that every committed
drawable is referenced from Kotlin — and vice versa.

Why these rules exist (see docs/vintage-comic-ui.md):
- The app UI is 100% Jetpack Compose. Compose's painterResource() decodes
  plain PNGs and <vector> XML only: 9-patch stretch chunks are never applied
  by BitmapPainter, and <selector> StateList drawables have no consumer.
  Committing them would ship dead (or misleading) resources, so they are
  rejected here.
"""
from __future__ import annotations

import re
import struct
import sys
import xml.etree.ElementTree as ET
import zlib
from pathlib import Path

REPO = Path(__file__).resolve().parents[2]
# Density-independent folders the Compose UI ships art in. Pixel art that
# must decode 1:1 (the Miku sprite sheet) lives in drawable-nodpi.
DRAWABLE_DIRS = [
    REPO / "app/src/main/res/drawable",
    REPO / "app/src/main/res/drawable-nodpi",
]
KOTLIN_DIR = REPO / "app/src/main/java"

# Files the Compose UI loads via painterResource / imageResource — one
# generated joystick set per theme, kept in sync with Theme.kt and
# build_hichord_joystick.py. Dimensions come from the generators' IHDR.
THEMES = ("gruvbox", "miku")
EXPECTED_PNGS = {
    **{f"joystick_ring_{theme}.png": (240, 240) for theme in THEMES},
    **{f"joystick_cap_rest_{theme}.png": (96, 96) for theme in THEMES},
    **{f"joystick_cap_pressed_{theme}.png": (96, 96) for theme in THEMES},
    # Theme-independent: eight 40×40 frames as a three-level white alpha mask
    # (build_miku_dance.py), tinted at runtime by MikuDisplay.
    "miku_dance.png": (320, 40),
}

PNG_SIGNATURE = b"\x89PNG\r\n\x1a\n"
R_DRAWABLE_REF = re.compile(r"\bR\.drawable\.([A-Za-z0-9_]+)")


def parse_png(path: Path) -> tuple[int, int, list[str]]:
    """Validate PNG signature, chunk CRCs and IDAT stream; return (w, h)."""
    errors: list[str] = []
    data = path.read_bytes()
    if not data.startswith(PNG_SIGNATURE):
        return 0, 0, ["not a PNG (bad signature)"]
    pos = len(PNG_SIGNATURE)
    width = height = 0
    idat = bytearray()
    saw_iend = False
    while pos + 8 <= len(data):
        (length,) = struct.unpack(">I", data[pos : pos + 4])
        ctype = data[pos + 4 : pos + 8]
        body = data[pos + 8 : pos + 8 + length]
        if len(body) != length:
            errors.append(f"truncated chunk {ctype!r}")
            break
        expected_crc = struct.unpack(">I", data[pos + 8 + length : pos + 12 + length])[0]
        actual_crc = zlib.crc32(ctype + body) & 0xFFFFFFFF
        if expected_crc != actual_crc:
            errors.append(f"CRC mismatch in chunk {ctype!r}")
            break
        if ctype == b"IHDR":
            width, height = struct.unpack(">II", body[:8])
        elif ctype == b"IDAT":
            idat += body
        elif ctype == b"IEND":
            saw_iend = True
            break
        pos += 12 + length
    if not saw_iend:
        errors.append("missing IEND chunk")
    if not idat:
        errors.append("missing IDAT chunk")
    else:
        try:
            zlib.decompress(bytes(idat))
        except zlib.error as exc:
            errors.append(f"IDAT stream corrupt: {exc}")
    return width, height, errors


def check_drawables() -> list[str]:
    errors: list[str] = []
    if not any(d.is_dir() for d in DRAWABLE_DIRS):
        return [f"missing drawable dirs: {[str(d) for d in DRAWABLE_DIRS]}"]
    files = sorted(p for d in DRAWABLE_DIRS if d.is_dir() for p in d.iterdir() if p.is_file())
    names = {p.name for p in files}

    for name in EXPECTED_PNGS:
        if name not in names:
            errors.append(f"missing committed drawable: {name}")

    for path in files:
        if path.name.endswith(".9.png"):
            errors.append(
                f"{path.name}: 9-patch committed — Compose does not apply "
                "nine-patch stretch chunks; restyle in Kotlin instead "
                "(docs/vintage-comic-ui.md)"
            )
            continue
        if path.suffix == ".xml":
            try:
                root = ET.parse(path).getroot()
            except ET.ParseError as exc:
                errors.append(f"{path.name}: malformed XML ({exc})")
                continue
            tag = root.tag.rsplit("}", 1)[-1]
            if tag != "vector":
                errors.append(
                    f"{path.name}: root <{tag}> is not consumed by the Compose "
                    "UI (only plain PNG and <vector> XML load via painterResource)"
                )
            continue
        if path.suffix == ".png":
            expected = EXPECTED_PNGS.get(path.name)
            width, height, png_errors = parse_png(path)
            errors.extend(f"{path.name}: {msg}" for msg in png_errors)
            if expected and (width, height) != expected:
                errors.append(
                    f"{path.name}: size {width}x{height}, expected "
                    f"{expected[0]}x{expected[1]} (generator drift?)"
                )

    # Reference check both ways: committed ↔ Kotlin R.drawable.<name>.
    referenced: set[str] = set()
    for kt in KOTLIN_DIR.rglob("*.kt"):
        referenced.update(R_DRAWABLE_REF.findall(kt.read_text(encoding="utf-8")))
    on_disk = {p.stem for p in files}
    for name in sorted(referenced - on_disk):
        errors.append(f"R.drawable.{name} referenced in Kotlin but not committed")
    for name in sorted(on_disk - referenced):
        errors.append(f"{name} committed but never referenced (dead resource)")
    return errors


def main() -> int:
    errors = check_drawables()
    if errors:
        print("vintage asset validation FAILED:")
        for err in errors:
            print(f"  - {err}")
        return 1
    print(
        f"vintage asset validation OK: {len(EXPECTED_PNGS)} PNGs in "
        f"{', '.join(d.name for d in DRAWABLE_DIRS)}, all referenced from Kotlin"
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
