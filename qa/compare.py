#!/usr/bin/env python3
"""Compare aligned screen PNGs without resampling. Requires Pillow."""

import argparse
from pathlib import Path

from PIL import Image, ImageChops, ImageDraw


def rect(value):
    try:
        x, y, w, h = map(int, value.split(","))
        if min(x, y) >= 0 and min(w, h) > 0:
            return x, y, w, h
    except ValueError:
        pass
    raise argparse.ArgumentTypeError("expected nonnegative x,y and positive w,h")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("reference", type=Path)
    parser.add_argument("native", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("--native-crop", type=rect, metavar="X,Y,W,H",
                        help="crop bezel/padding off native PNG before alignment")
    parser.add_argument("--exclude", type=rect, action="append", default=[], metavar="X,Y,W,H",
                        help="ignore an OS-/presentation-owned rectangle in screen coordinates; repeatable")
    parser.add_argument("--exclude-mask", type=Path,
                        help="same-size binary PNG: white pixels are excluded, black pixels compared")
    args = parser.parse_args()

    reference = Image.open(args.reference).convert("RGB")
    native = Image.open(args.native).convert("RGB")

    def box(rectangle, size):
        x, y, w, h = rectangle
        if x + w > size[0] or y + h > size[1]:
            parser.error(f"rectangle {rectangle} lies outside image {size}")
        return x, y, x + w, y + h

    if args.native_crop:
        native = native.crop(box(args.native_crop, native.size))
    if reference.size != native.size:
        parser.error(f"unaligned dimensions: reference {reference.size}, native {native.size}; no resizing applied")

    excluded = Image.new("L", reference.size)
    if args.exclude_mask:
        excluded = Image.open(args.exclude_mask).convert("L")
        if excluded.size != reference.size or any(excluded.histogram()[1:255]):
            parser.error("excluded-pixel mask must be binary and match screen size")
    draw = ImageDraw.Draw(excluded)
    for rectangle in args.exclude:
        x1, y1, x2, y2 = box(rectangle, reference.size)
        draw.rectangle((x1, y1, x2 - 1, y2 - 1), fill=255)
    comparisons = excluded.histogram()[0]
    if not comparisons:
        parser.error("mask excludes every pixel")

    size = reference.size
    diff = ImageChops.difference(reference, native)
    red, green, blue = diff.split()
    peak = ImageChops.lighter(red, ImageChops.lighter(green, blue))
    counts = peak.histogram(mask=ImageChops.invert(excluded))
    changed = comparisons - counts[0]
    mean = sum(level * count for level, count in enumerate(counts)) / comparisons

    side = Image.new("RGB", (size[0] * 2, size[1]))
    side.paste(reference, (0, 0))
    side.paste(native, (size[0], 0))
    args.output.mkdir(parents=True, exist_ok=True)
    side.save(args.output / "side-by-side.png")
    Image.blend(reference, native, 0.5).save(args.output / "overlay.png")
    diff.paste((64, 64, 64), (0, 0), excluded)
    diff.save(args.output / "diff.png")
    excluded.save(args.output / "excluded.png")
    report = (f"Changed: {changed}/{comparisons} compared pixels ({changed / comparisons:.2%}); "
              f"mean max-channel delta {mean:.2f}/255; "
              f"excluded {size[0] * size[1] - comparisons} pixels.\n")
    (args.output / "report.txt").write_text(report, encoding="utf-8")
    print(report, end="")


if __name__ == "__main__":
    main()
