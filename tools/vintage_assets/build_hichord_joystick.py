#!/usr/bin/env python3
"""Joystick ring + cap art for each theme palette.

Writes joystick_{ring,cap_rest,cap_pressed}_<theme>.png. Geometry is the
original design (ring scaled ×1.2 about the centre) and never changes; only
the colors come from PALETTES. Keep the theme list in sync with Theme.kt
(ink / cream / creamPressed per theme) and validate_assets.py.

    python3 tools/vintage_assets/build_hichord_joystick.py [--out-dir DIR]
"""
import argparse
from pathlib import Path
from PIL import Image, ImageDraw

# The ink / cream / cream-pressed triple each theme renders with (Theme.kt).
PALETTES = {
    "gruvbox": {"ink": "#282828", "cream": "#fbf1c7", "cream_pressed": "#d5c4a1"},
    "miku": {"ink": "#0b2121", "cream": "#8cded8", "cream_pressed": "#4cc5bb"},
}
SCALE = 3
TRANSPARENT = (0, 0, 0, 0)


def rgba(hex_color: str):
    h = hex_color.lstrip("#")
    return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16), 255)


def mix(a, b, t):
    """Linear blend of two opaque colors; alpha is taken from [a]."""
    return tuple(round(a[i] + (b[i] - a[i]) * t) for i in range(3)) + (a[3],)


class Art:
    """One theme's drawing colors, derived from its three palette colors."""

    def __init__(self, pal: dict) -> None:
        self.ink = rgba(pal["ink"])
        self.cream = rgba(pal["cream"])
        self.cream_pressed = rgba(pal["cream_pressed"])
        self.ring_inner = mix(self.cream, self.cream_pressed, 0.65)
        self.cap_inner_pressed = mix(self.cream_pressed, self.ink, 0.10)
        self.hatch_ink = self.ink[:3] + (178,)


def build_joystick_ring_png(out_dir: Path, theme: str, art: Art) -> None:
    size = 240
    s = SCALE
    img = Image.new("RGBA", (size * s, size * s), TRANSPARENT)
    draw = ImageDraw.Draw(img)

    cx = cy = 120 * s

    # Outer & inner rotary rings. Geometry is the original design scaled ×1.2
    # about the centre so the ring fills more of the cell (bigger on screen).
    r_out = 94 * s
    draw.ellipse([cx - r_out, cy - r_out, cx + r_out, cy + r_out], fill=art.cream, outline=art.ink, width=round(3.2 * s))
    r_in = 77 * s
    draw.ellipse([cx - r_in, cy - r_in, cx + r_in, cy + r_in], fill=art.ring_inner, outline=art.ink, width=round(2.4 * s))

    # Cardinal tick ladders
    tick_w = round(2.2 * s)
    ticks = [
        ((113, 36), (127, 36)), ((114, 42), (126, 42)), ((115, 48), (125, 48)),
        ((113, 204), (127, 204)), ((114, 198), (126, 198)), ((115, 192), (125, 192)),
        ((36, 113), (36, 127)), ((42, 114), (42, 126)), ((48, 115), (48, 125)),
        ((204, 113), (204, 127)), ((198, 114), (198, 126)), ((192, 115), (192, 125)),
    ]
    for (x0, y0), (x1, y1) in ticks:
        draw.line([x0 * s, y0 * s, x1 * s, y1 * s], fill=art.ink, width=tick_w)

    # Cardinal pointers
    pointers = [
        [(120, 53), (115, 60), (125, 60)],
        [(120, 187), (115, 180), (125, 180)],
        [(53, 120), (60, 115), (60, 125)],
        [(187, 120), (180, 115), (180, 125)],
    ]
    for poly in pointers:
        draw.polygon([(x * s, y * s) for x, y in poly], fill=art.ink)

    # Lower-right hatching
    hatch_w = round(1.8 * s)
    for (x0, y0), (x1, y1) in [((142, 139), (156, 154)), ((134, 148), (149, 162)), ((125, 155), (139, 168))]:
        draw.line([x0 * s, y0 * s, x1 * s, y1 * s], fill=art.hatch_ink, width=hatch_w)

    img.resize((size, size), Image.Resampling.LANCZOS).save(out_dir / f"joystick_ring_{theme}.png", "PNG")


def build_joystick_caps_png(out_dir: Path, theme: str, art: Art) -> None:
    size = 96
    s = SCALE
    variants = (
        ("rest", art.cream, art.ring_inner, 0.0, 0.0),
        ("pressed", art.cream_pressed, art.cap_inner_pressed, 2.0, 2.0),
    )
    for suffix, fill_outer, fill_inner, tx, ty in variants:
        img = Image.new("RGBA", (size * s, size * s), TRANSPARENT)
        draw = ImageDraw.Draw(img)

        cx = (48 + tx) * s
        cy = (48 + ty) * s
        r_out = 34 * s
        r_in = 15 * s
        draw.ellipse([cx - r_out, cy - r_out, cx + r_out, cy + r_out], fill=fill_outer, outline=art.ink, width=round(2.8 * s))
        draw.ellipse([cx - r_in, cy - r_in, cx + r_in, cy + r_in], fill=fill_inner, outline=art.ink, width=round(2.4 * s))

        img.resize((size, size), Image.Resampling.LANCZOS).save(
            out_dir / f"joystick_cap_{suffix}_{theme}.png", "PNG"
        )


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--out-dir", default="app/src/main/res/drawable")
    args = ap.parse_args()

    out_dir = Path(args.out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)
    for theme, pal in PALETTES.items():
        art = Art(pal)
        build_joystick_ring_png(out_dir, theme, art)
        build_joystick_caps_png(out_dir, theme, art)
        print(f"Wrote joystick ring/cap PNGs for {theme} to {out_dir}")


if __name__ == "__main__":
    main()
