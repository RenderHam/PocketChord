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


def _draw_arc_with_head(
    draw: ImageDraw.ImageDraw,
    cx: float,
    cy: float,
    r: float,
    start_deg: float,
    end_deg: float,
    tip: tuple[float, float],
    left_wing: tuple[float, float],
    right_wing: tuple[float, float],
    width: float,
) -> None:
    box = [cx - r, cy - r, cx + r, cy + r]
    draw.arc(box, start=start_deg, end=end_deg, fill=INK, width=round(width))
    draw.line([left_wing, tip], fill=INK, width=round(width))
    draw.line([tip, right_wing], fill=INK, width=round(width))


def build_joystick_ring_png(out_dir: Path) -> None:
    size = 240
    s = SCALE
    img = Image.new("RGBA", (size * s, size * s), TRANSPARENT)
    draw = ImageDraw.Draw(img)

    cx = cy = 120 * s
    r_arrow = 92 * s
    lw = 2.4 * s

    # Outer rotation arcs + arrowheads (matching vd_joystick_ring.xml)
    _draw_arc_with_head(
        draw, cx, cy, r_arrow, 214, 246,
        (94 * s, 33 * s), (84 * s, 28 * s), (86 * s, 41 * s), lw,
    )
    _draw_arc_with_head(
        draw, cx, cy, r_arrow, 294, 326,
        (183 * s, 55 * s), (180 * s, 44 * s), (172 * s, 53 * s), lw,
    )
    _draw_arc_with_head(
        draw, cx, cy, r_arrow, 34, 66,
        (146 * s, 207 * s), (156 * s, 212 * s), (154 * s, 199 * s), lw,
    )
    _draw_arc_with_head(
        draw, cx, cy, r_arrow, 124, 156,
        (57 * s, 185 * s), (60 * s, 196 * s), (68 * s, 187 * s), lw,
    )

    # Outer & inner rotary rings
    r_out = 78 * s
    draw.ellipse([cx - r_out, cy - r_out, cx + r_out, cy + r_out], fill=CREAM, outline=INK, width=round(3.2 * s))
    r_in = 64 * s
    draw.ellipse([cx - r_in, cy - r_in, cx + r_in, cy + r_in], fill=RING_INNER, outline=INK, width=round(2.4 * s))

    # Cardinal tick ladders
    tick_w = round(2.2 * s)
    ticks = [
        ((114, 50), (126, 50)), ((115, 55), (125, 55)), ((116, 60), (124, 60)),
        ((114, 190), (126, 190)), ((115, 185), (125, 185)), ((116, 180), (124, 180)),
        ((50, 114), (50, 126)), ((55, 115), (55, 125)), ((60, 116), (60, 124)),
        ((190, 114), (190, 126)), ((185, 115), (185, 125)), ((180, 116), (180, 124)),
    ]
    for (x0, y0), (x1, y1) in ticks:
        draw.line([x0 * s, y0 * s, x1 * s, y1 * s], fill=INK, width=tick_w)

    # Cardinal pointers
    pointers = [
        [(120, 64), (116, 70), (124, 70)],
        [(120, 176), (116, 170), (124, 170)],
        [(64, 120), (70, 116), (70, 124)],
        [(176, 120), (170, 116), (170, 124)],
    ]
    for poly in pointers:
        draw.polygon([(x * s, y * s) for x, y in poly], fill=INK)

    # Lower-right hatching
    hatch_w = round(1.8 * s)
    for (x0, y0), (x1, y1) in [((138, 136), (150, 148)), ((132, 143), (144, 155)), ((124, 149), (136, 160))]:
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


def write_joystick_ring(out_dir: Path) -> None:
    (out_dir / "vd_joystick_ring.xml").write_text(
        """<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="240dp"
    android:height="240dp"
    android:viewportWidth="240"
    android:viewportHeight="240">

    <path
        android:fillColor="@android:color/transparent"
        android:pathData="M58,54 A92,92 0 0,1 92,33 M84,28 L94,33 L86,41"
        android:strokeColor="#231F1D"
        android:strokeLineCap="round"
        android:strokeWidth="2.4" />
    <path
        android:fillColor="@android:color/transparent"
        android:pathData="M148,33 A92,92 0 0,1 182,54 M180,44 L183,55 L172,53"
        android:strokeColor="#231F1D"
        android:strokeLineCap="round"
        android:strokeWidth="2.4" />
    <path
        android:fillColor="@android:color/transparent"
        android:pathData="M182,186 A92,92 0 0,1 148,207 M156,212 L146,207 L154,199"
        android:strokeColor="#231F1D"
        android:strokeLineCap="round"
        android:strokeWidth="2.4" />
    <path
        android:fillColor="@android:color/transparent"
        android:pathData="M92,207 A92,92 0 0,1 58,186 M60,196 L57,185 L68,187"
        android:strokeColor="#231F1D"
        android:strokeLineCap="round"
        android:strokeWidth="2.4" />

    <path
        android:fillColor="#E8D9BC"
        android:pathData="M120,42 A78,78 0 1,0 120,198 A78,78 0 1,0 120,42 Z"
        android:strokeColor="#231F1D"
        android:strokeWidth="3.2" />
    <path
        android:fillColor="#DAC7A4"
        android:pathData="M120,56 A64,64 0 1,0 120,184 A64,64 0 1,0 120,56 Z"
        android:strokeColor="#231F1D"
        android:strokeWidth="2.4" />

    <path
        android:fillColor="@android:color/transparent"
        android:pathData="M114,50 L126,50 M115,55 L125,55 M116,60 L124,60
            M114,190 L126,190 M115,185 L125,185 M116,180 L124,180
            M50,114 L50,126 M55,115 L55,125 M60,116 L60,124
            M190,114 L190,126 M185,115 L185,125 M180,116 L180,124"
        android:strokeColor="#231F1D"
        android:strokeWidth="2.2" />

    <path
        android:fillColor="#231F1D"
        android:pathData="M120,64 L116,70 L124,70 Z
            M120,176 L116,170 L124,170 Z
            M64,120 L70,116 L70,124 Z
            M176,120 L170,116 L170,124 Z" />

    <path
        android:fillAlpha="0.7"
        android:fillColor="@android:color/transparent"
        android:pathData="M138,136 L150,148 M132,143 L144,155 M124,149 L136,160"
        android:strokeAlpha="0.7"
        android:strokeColor="#231F1D"
        android:strokeLineCap="round"
        android:strokeWidth="1.8" />
</vector>
""",
        encoding="utf-8",
    )


def write_joystick_caps(out_dir: Path) -> None:
    for suffix, fill_outer, fill_inner, tx, ty in (
        ("rest", "#E8D9BC", "#DAC7A4", "0", "0"),
        ("pressed", "#D1BE9B", "#C4AE89", "2", "2"),
    ):
        (out_dir / f"vd_joystick_cap_{suffix}.xml").write_text(
            f"""<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="96dp"
    android:height="96dp"
    android:viewportWidth="96"
    android:viewportHeight="96">
    <group
        android:translateX="{tx}"
        android:translateY="{ty}">
        <path
            android:fillColor="{fill_outer}"
            android:pathData="M48,14 A34,34 0 1,0 48,82 A34,34 0 1,0 48,14 Z"
            android:strokeColor="#231F1D"
            android:strokeWidth="2.8" />
        <path
            android:fillColor="{fill_inner}"
            android:pathData="M48,33 A15,15 0 1,0 48,63 A15,15 0 1,0 48,33 Z"
            android:strokeColor="#231F1D"
            android:strokeWidth="2.4" />
    </group>
</vector>
""",
            encoding="utf-8",
        )


def write_joystick_selector(out_dir: Path) -> None:
    (out_dir / "joystick_cap_selector.xml").write_text(
        """<?xml version="1.0" encoding="utf-8"?>
<selector xmlns:android="http://schemas.android.com/apk/res/android">
    <item android:drawable="@drawable/vd_joystick_cap_pressed" android:state_pressed="true" />
    <item android:drawable="@drawable/vd_joystick_cap_rest" />
</selector>
""",
        encoding="utf-8",
    )


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--out-dir", default="app/src/main/res/drawable")
    args = ap.parse_args()

    out_dir = Path(args.out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)

    build_joystick_ring_png(out_dir)
    build_joystick_caps_png(out_dir)
    write_joystick_ring(out_dir)
    write_joystick_caps(out_dir)
    write_joystick_selector(out_dir)
    print(f"Wrote joystick PNG & XML drawables to {out_dir}")


if __name__ == "__main__":
    main()
