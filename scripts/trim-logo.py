#!/usr/bin/env python3
"""
Extracts the FitLink monogram from a source image and produces the two assets
the app needs.

  logo-mark.png        the letters alone on transparency — the in-app mark,
                       rendered as a CSS mask so its colour follows the surface
  logo-tile.png        the letters in white on the brand cyan, rounded-square —
                       the app icon look, used on the app's white screens. White
                       rather than two-tone so the mark reads the same here as
                       it does over the hero photography.
  logo-favicon-*.png   the same letters flattened to a single colour, one for
                       light browser chrome and one for dark. A favicon is a
                       static file with no CSS to mask it, and the artwork is
                       two-tone — a white F and a black L — so whichever tab
                       colour you are on, one of the two letters would vanish.
                       Two files plus a media query is the only way to keep the
                       mark legible without inventing a background for it.

Handles the three shapes the artwork arrives in:

  * already cut out — a transparent PNG/WebP export. Nothing to remove; it is
    only trimmed. Checked for first, because running background removal over a
    transparent image treats "transparent" as black and destroys it.
  * the cyan rounded-square app icon on a black field
  * the plain lettermark on white

The second is the awkward one. Its F is *white*, separated from the white page
by nothing but a hairline outline, so keying out "white" would delete the letter
and leave a wire outline. Instead the background is removed by flood-filling
inward from the corners: that only consumes pixels connected to the outside
edge, and the F's interior is fenced off from it by its own outline. The letters
therefore come through solid, exactly as drawn.

Usage:
    python3 scripts/trim-logo.py [source]
    (default source: public/img/logo-source.png)
"""

import sys
from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parent.parent
SOURCE = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / "public/img/logo-source.png"
OUT_MARK = ROOT / "public/img/logo-mark.png"
OUT_FAVICON_DARK = ROOT / "public/img/logo-favicon-dark.png"
OUT_FAVICON_LIGHT = ROOT / "public/img/logo-favicon-light.png"
OUT_TILE = ROOT / "public/img/logo-tile.png"

BRAND_CYAN = (0, 196, 204)

# How close a pixel must be to the background colour to be swallowed by the
# flood fill. Loose enough to cross JPEG noise and soft edges, tight enough to
# stop at a hairline outline.
FLOOD_THRESHOLD = 45

# Alpha at or below this counts as background. A lossy WebP/JPEG export leaves a
# faint haze of 1-20 alpha across what should be empty canvas; left in, it is
# invisible but still counts as content, so the trim keeps the whole 1024px
# frame instead of hugging the letters.
ALPHA_FLOOR = 12


def despeckle(img):
    """Zero out sub-threshold alpha so the bounding box reflects real ink."""
    px = img.load()
    w, h = img.size
    for y in range(h):
        for x in range(w):
            r, g, b, a = px[x, y]
            if a <= ALPHA_FLOOR:
                px[x, y] = (0, 0, 0, 0)
    return img


def drop_border_artifacts(img):
    """
    Delete anything faintly opaque that reaches the edge of the canvas.

    Exports often carry a hairline of the page they were cut from — in this
    artwork, a grey line two pixels in from the left, running the full height at
    alpha 23-45. Invisible, but it counts as content, so the trim keeps the
    entire frame instead of hugging the letters. Raising the alpha floor high
    enough to erase it would also eat the F's own hairline outline, so the test
    is topological rather than tonal: the letters do not touch the edge, and
    artifacts like this do.
    """
    mask = img.getchannel("A").point(lambda a: 255 if a > ALPHA_FLOOR else 0)
    w, h = mask.size
    mpx = mask.load()
    edge = [(x, 0) for x in range(w)] + [(x, h - 1) for x in range(w)] \
         + [(0, y) for y in range(h)] + [(w - 1, y) for y in range(h)]
    for xy in edge:
        if mpx[xy[0], xy[1]] == 255:
            ImageDraw.floodfill(mask, xy, 0)

    px = img.load()
    removed = 0
    for y in range(h):
        for x in range(w):
            if mpx[x, y] == 0 and px[x, y][3] > 0:
                px[x, y] = (0, 0, 0, 0)
                removed += 1
    if removed:
        print(f"        dropped {removed} px of edge artifact")
    return img


def is_cyan(rgb):
    r, g, b = rgb[:3]
    return (g + b) - 2 * r > 120


def main():
    if not SOURCE.exists():
        sys.exit(f"Source not found: {SOURCE}\nSave the logo there and re-run.")

    img = Image.open(SOURCE).convert("RGBA")
    w, h = img.size

    # Already transparent? Then the background is gone and any further keying
    # would only damage the letters. Decided from the border, since that is
    # where a background lives.
    border = [img.getpixel((x, 0)) for x in range(0, w, 8)]
    border += [img.getpixel((x, h - 1)) for x in range(0, w, 8)]
    border += [img.getpixel((0, y)) for y in range(0, h, 8)]
    border += [img.getpixel((w - 1, y)) for y in range(0, h, 8)]
    if sum(1 for p in border if p[3] < 10) > len(border) * 0.9:
        print("source: already cut out (transparent background) — trimming only")
        img = drop_border_artifacts(despeckle(img))
        box = img.getbbox()
        mark = img.crop(box) if box else img
        write_outputs(mark)
        return

    # The corner tells us which artwork this is: black field means the app icon,
    # anything light means the plain lettermark.
    corner = img.getpixel((2, 2))[:3]
    tile_source = sum(corner) < 120 or is_cyan(corner)
    print(f"source: {'app icon (tile on dark field)' if tile_source else 'lettermark on light background'}")

    work = img
    if tile_source:
        # Crop to the cyan tile first, so the black field is gone before the
        # letters are lifted out of it.
        px = img.load()
        left, top, right, bottom = w, h, 0, 0
        for y in range(h):
            for x in range(w):
                if is_cyan(px[x, y]):
                    left, top = min(left, x), min(top, y)
                    right, bottom = max(right, x), max(bottom, y)
        if right <= left:
            sys.exit("Expected a cyan tile but could not find one.")
        work = img.crop((left, top, right + 1, bottom + 1))

    # Remove everything connected to the outside edge. Flood fill marks it with
    # a sentinel colour that cannot occur in the artwork, so it can be matched
    # exactly afterwards without a tolerance that might eat the letters.
    SENTINEL = (255, 0, 255)
    flat = work.convert("RGB")
    fw, fh = flat.size
    for corner_xy in ((0, 0), (fw - 1, 0), (0, fh - 1), (fw - 1, fh - 1)):
        ImageDraw.floodfill(flat, corner_xy, SENTINEL, thresh=FLOOD_THRESHOLD)

    mark = work.copy()
    mpx, fpx = mark.load(), flat.load()
    for y in range(fh):
        for x in range(fw):
            if fpx[x, y] == SENTINEL:
                mpx[x, y] = (0, 0, 0, 0)

    box = mark.getbbox()
    if not box:
        sys.exit("Nothing left after removing the background — check the source.")
    write_outputs(mark.crop(box))


def write_outputs(mark):
    mark.save(OUT_MARK)
    print(f"mark  -> {OUT_MARK.relative_to(ROOT)}  {mark.size[0]}x{mark.size[1]}")

    # The tile: the extracted letters on the brand cyan, both letters white.
    # Only alpha carries the shape, so filling it white keeps the letterforms
    # exactly as drawn — the same treatment the hero uses, just with a
    # background behind it, so the mark reads identically on both surfaces.
    white_mark = Image.new("RGBA", mark.size, (255, 255, 255, 255))
    white_mark.putalpha(mark.getchannel("A"))

    side = int(max(mark.size) / 0.56)
    tile = Image.new("RGBA", (side, side), (0, 0, 0, 0))
    ImageDraw.Draw(tile).rounded_rectangle(
        [0, 0, side - 1, side - 1], radius=int(side * 0.235), fill=(*BRAND_CYAN, 255)
    )
    tile.alpha_composite(white_mark, ((side - mark.width) // 2, (side - mark.height) // 2))
    tile.save(OUT_TILE)
    print(f"tile  -> {OUT_TILE.relative_to(ROOT)}  {side}x{side}  (letters on brand cyan)")

    # Flattened favicons. Only alpha carries the shape, so recolouring is a
    # straight fill — the letterforms are untouched.
    for path, rgb, label in (
        (OUT_FAVICON_DARK, (15, 23, 42), "for light browser chrome"),
        (OUT_FAVICON_LIGHT, (255, 255, 255), "for dark chrome + iOS home screen"),
    ):
        solid = Image.new("RGBA", mark.size, (*rgb, 255))
        solid.putalpha(mark.getchannel("A"))
        # Square it off so browsers don't stretch a non-square icon.
        side = max(mark.size)
        square = Image.new("RGBA", (side, side), (0, 0, 0, 0))
        square.alpha_composite(solid, ((side - mark.width) // 2, (side - mark.height) // 2))
        square.save(path)
        print(f"icon  -> {path.relative_to(ROOT)}  {side}x{side}  ({label})")


if __name__ == "__main__":
    main()
