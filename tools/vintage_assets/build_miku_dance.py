#!/usr/bin/env python3
"""Dancing-Miku sprite sheet for the second OLED.

Turns the AI-generated source (source/miku-sheet.jpg: 4×2 frames of cyan
line art on black, several near-identical shades) into one theme-independent
asset: app/src/main/res/drawable-nodpi/miku_dance.png, eight 64×64 frames in
a row, exactly three levels per pixel — off (alpha 0), dim (alpha 190) and
bright (alpha 255) — with white RGB. The app tints it at runtime
(MikuDisplay), so the same sheet lights amber on GRUVBOX and cyan on MIKU.

Per frame: cut the 352 px cell, centre the square window on the figure's own
bounding box (the AI drifted a few pixels between frames), take the window
that spans the figures' vertical extent, threshold the line art and sample
64×64 cells of coverage — bright where the untouched art covers ≥ 45 % of a
cell, at least dim where the art thickened by one pixel covers ≥ 20 %.

    python3 tools/vintage_assets/build_miku_dance.py
"""
from pathlib import Path
from PIL import Image, ImageFilter

REPO = Path(__file__).resolve().parents[2]
SOURCE = Path(__file__).resolve().parent / "source" / "miku-sheet.jpg"
TARGET = REPO / "app/src/main/res/drawable-nodpi/miku_dance.png"

COLS, ROWS = 4, 2            # frame grid in the source sheet
FRAME = 64                   # cells per frame side (the sheet is 8·FRAME wide)
TOP, BOTTOM = 40, 334        # vertical window: the figures span rows 52–322
LINE_THRESHOLD = 70          # luminance above this is line art
BRIGHT = 0.45                # cell coverage of the untouched art → bright
DIM = 0.20                   # cell coverage of the thickened art → at least dim
DIM_ALPHA = 190
SUPERSAMPLE = 8              # coverage samples per cell side before thresholding


def figure_boxes(sheet: Image.Image):
    """Luminance bounding boxes of the figures, one per frame cell."""
    cw, ch = sheet.width // COLS, sheet.height // ROWS
    boxes = []
    for r in range(ROWS):
        for c in range(COLS):
            px = sheet.crop((c * cw, r * ch, (c + 1) * cw, (r + 1) * ch)).load()
            xs = [x for y in range(0, ch, 2) for x in range(0, cw, 2) if px[x, y] > LINE_THRESHOLD]
            boxes.append((c * cw, min(xs), max(xs)))
    return boxes


def frame_grid(sheet: Image.Image, cell_x0: int, centre: int):
    """One FRAME×FRAME grid of 0/1/2 for the frame in [cell_x0], centred on [centre].

    Two passes over the same line art: a cell is bright where the untouched
    art covers it (solid hair and skin), and at least dim where the art
    thickened by one pixel covers it — that reconnects outlines thinner than
    a cell without smearing the facial features.
    """
    side = BOTTOM - TOP
    left = cell_x0 + centre - side // 2
    art = sheet.crop((left, TOP, left + side, BOTTOM)).point(
        lambda v: 255 if v > LINE_THRESHOLD else 0
    )
    thickened = art.filter(ImageFilter.MaxFilter(3))

    def coverage(mask: Image.Image):
        small = mask.resize((FRAME * SUPERSAMPLE, FRAME * SUPERSAMPLE), Image.Resampling.BOX)
        px = small.load()
        return [
            [
                sum(
                    1
                    for y in range(SUPERSAMPLE)
                    for x in range(SUPERSAMPLE)
                    if px[gx * SUPERSAMPLE + x, gy * SUPERSAMPLE + y] > 100
                )
                / (SUPERSAMPLE * SUPERSAMPLE)
                for gx in range(FRAME)
            ]
            for gy in range(FRAME)
        ]

    base, grown = coverage(art), coverage(thickened)
    return [
        [
            2 if base[gy][gx] >= BRIGHT else 1 if grown[gy][gx] >= DIM else 0
            for gx in range(FRAME)
        ]
        for gy in range(FRAME)
    ]


def main() -> None:
    sheet = Image.open(SOURCE).convert("L")
    boxes = figure_boxes(sheet)

    out = Image.new("RGBA", (len(boxes) * FRAME, FRAME), (255, 255, 255, 0))
    px = out.load()
    for i, (cell_x0, lo, hi) in enumerate(boxes):
        # Centre the window on this frame's own bounding box, so every figure
        # lands centred whatever the AI's drift was.
        grid = frame_grid(sheet, cell_x0, (lo + hi) // 2)
        for y, row in enumerate(grid):
            for x, level in enumerate(row):
                if level:
                    px[i * FRAME + x, y] = (255, 255, 255, 255 if level == 2 else DIM_ALPHA)
    TARGET.parent.mkdir(parents=True, exist_ok=True)
    out.save(TARGET, "PNG")
    print(f"Wrote {TARGET.relative_to(REPO)} ({out.width}x{out.height}, {len(boxes)} frames)")


if __name__ == "__main__":
    main()
