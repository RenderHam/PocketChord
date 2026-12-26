#!/usr/bin/env python3
import argparse
import math
from pathlib import Path
from PIL import Image, ImageDraw

INK = (0x23, 0x1F, 0x1D, 255)
CREAM = (0xE8, 0xD9, 0xBC, 255)
CREAM_PRESSED = (0xD1, 0xBE, 0x9B, 255)
RING_INNER = (0xDA, 0xC7, 0xA4, 255)
CAP_INNER_PRESSED = (0xC4, 0xAE, 0x89, 255)
HATCH_INK = (0x23, 0x1F, 0x1D, 178)
TRANSPARENT = (0, 0, 0, 0)
SCALE = 3


def build_joystick_ring_png(out_dir: Path) -> None:
    size = 240
    s = SCALE
    img = Image.new("RGBA", (size * s, size * s), TRANSPARENT)
    draw = ImageDraw.Draw(img)

    cx = cy = 120 * s

    # Outer & inner rotary rings. Geometry is the original design scaled ×1.2
    # about the centre so the ring fills more of the cell (bigger on screen).
    r_out = 94 * s
    draw.ellipse([cx - r_out, cy - r_out, cx + r_out, cy + r_out], fill=CREAM, outline=INK, width=round(3.2 * s))
    r_in = 77 * s
    draw.ellipse([cx - r_in, cy - r_in, cx + r_in, cy + r_in], fill=RING_INNER, outline=INK, width=round(2.4 * s))

    # Cardinal tick ladders
    tick_w = round(2.2 * s)
    ticks = [
        ((113, 36), (127, 36)), ((114, 42), (126, 42)), ((115, 48), (125, 48)),
        ((113, 204), (127, 204)), ((114, 198), (126, 198)), ((115, 192), (125, 192)),
        ((36, 113), (36, 127)), ((42, 114), (42, 126)), ((48, 115), (48, 125)),
        ((204, 113), (204, 127)), ((198, 114), (198, 126)), ((192, 115), (192, 125)),
    ]
    for (x0, y0), (x1, y1) in ticks:
        draw.line([x0 * s, y0 * s, x1 * s, y1 * s], fill=INK, width=tick_w)

    # Cardinal pointers
    pointers = [
        [(120, 53), (115, 60), (125, 60)],
        [(120, 187), (115, 180), (125, 180)],
        [(53, 120), (60, 115), (60, 125)],
        [(187, 120), (180, 115), (180, 125)],
    ]
    for poly in pointers:
        draw.polygon([(x * s, y * s) for x, y in poly], fill=INK)

    # Lower-right hatching
    hatch_w = round(1.8 * s)
    for (x0, y0), (x1, y1) in [((142, 139), (156, 154)), ((134, 148), (149, 162)), ((125, 155), (139, 168))]:
        draw.line([x0 * s, y0 * s, x1 * s, y1 * s], fill=HATCH_INK, width=hatch_w)

    img.resize((size, size), Image.Resampling.LANCZOS).save(out_dir / "joystick_ring.png", "PNG")


def build_joystick_caps_png(out_dir: Path) -> None:
    size = 96
    s = SCALE
    variants = (
        ("rest", CREAM, RING_INNER, 0.0, 0.0),
        ("pressed", CREAM_PRESSED, CAP_INNER_PRESSED, 2.0, 2.0),
    )
    for suffix, fill_outer, fill_inner, tx, ty in variants:
        img = Image.new("RGBA", (size * s, size * s), TRANSPARENT)
        draw = ImageDraw.Draw(img)

        cx = (48 + tx) * s
        cy = (48 + ty) * s
        r_out = 34 * s
        r_in = 15 * s
        draw.ellipse([cx - r_out, cy - r_out, cx + r_out, cy + r_out], fill=fill_outer, outline=INK, width=round(2.8 * s))
        draw.ellipse([cx - r_in, cy - r_in, cx + r_in, cy + r_in], fill=fill_inner, outline=INK, width=round(2.4 * s))

        img.resize((size, size), Image.Resampling.LANCZOS).save(
            out_dir / f"joystick_cap_{suffix}.png", "PNG"
        )


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--out-dir", default="app/src/main/res/drawable")
    args = ap.parse_args()

    out_dir = Path(args.out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)

    build_joystick_ring_png(out_dir)
    build_joystick_caps_png(out_dir)
    print(f"Wrote joystick PNG drawables to {out_dir}")


if __name__ == "__main__":
    main()
