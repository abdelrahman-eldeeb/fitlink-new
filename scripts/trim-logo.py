#!/usr/bin/env python3
"""
Builds the FitLink logo assets from the source artwork.

The artwork (2026-09-12) is the app icon: a white F and a white L on the brand
cyan rounded square, on a black field. Both letters are white. The earlier
two-tone mark (white F, black L) is retired, so nothing here reproduces a black
letter any more.

  logo-mark.png         the letters alone, white on transparency. Its alpha is
                        the shape; FLLogo renders it as a CSS mask so the colour
                        follows the surface (white over the hero photography).
  logo-tile.png         the letters in white on the brand cyan, rounded-square —
                        the app icon, used on the app's white screens.
  logo-favicon.png      the tile at favicon size. One file: a cyan tile reads on
                        light and dark browser chrome alike, which bare white
                        letters could not.
  apple-touch-icon.png  the letters on a full-bleed cyan square. iOS rounds the
                        corners itself and fills transparency with black, so
                        this one must not carry rounded corners of its own.

and, once the Capacitor iOS project exists (ios/), the native app's own:

  AppIcon-512@2x.png    the full-bleed tile at 1024px, the one size Xcode needs
                        (it derives the rest). Opaque RGB: the App Store
                        rejects an icon with an alpha channel.
  splash-2732x2732.png  the launch screen: the rounded tile centred on the
                        app's white surface. LaunchScreen.storyboard aspect-
                        fills it, so it is square and the mark sits well inside
                        the part every screen shape keeps. White rather than a
                        dark variant because FitLink opens in light mode
                        whatever the phone's setting (ThemeContext).

The tile is always redrawn on BRAND_CYAN rather than cropped from the source, so
the icon is the app's teal-500 exactly instead of a JPEG's approximation of it.
Every output is scaled to about 3x the largest size it is displayed at, rather
than shipping the source resolution: the in-app logo is never wider than 56 CSS
px, and the previous 832px tile weighed 71KB to draw a 32px icon.

Handles two shapes of source:

  * already cut out — a transparent PNG/WebP of the letters. Only trimmed.
    Checked for first, because keying a transparent image treats "transparent"
    as black and destroys it.
  * the app icon — white letters on the cyan tile, on any background. The
    letters are keyed by lightness: the cyan's red channel sits near 20 and the
    white letters' near 250, so red alone separates them and gives a smooth
    anti-aliased edge. The black field (red near 0) falls out with the cyan.

A plain lettermark on a white page is not handled: white letters on white have
nothing to key against. Export that artwork with a transparent background.

Usage:
    python3 scripts/trim-logo.py [source]
    (default source: design-system/fitlink/logo-source.jpg — kept outside
    public/ so the full-resolution artwork is not shipped with the app)
"""

import sys
from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parent.parent
SOURCE = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / "design-system/fitlink/logo-source.jpg"
IMG = ROOT / "public/img"
OUT_MARK = IMG / "logo-mark.png"
OUT_TILE = IMG / "logo-tile.png"
OUT_FAVICON = IMG / "logo-favicon.png"
OUT_TOUCH = IMG / "apple-touch-icon.png"
IOS_ASSETS = ROOT / "ios/App/App/Assets.xcassets"
OUT_IOS_ICON = IOS_ASSETS / "AppIcon.appiconset/AppIcon-512@2x.png"
OUT_IOS_SPLASH = IOS_ASSETS / "Splash.imageset/splash-2732x2732.png"

BRAND_CYAN = (0, 196, 204)  # teal-500 in tailwind.config.js

# Output sizes in device pixels: 56 CSS px at 3x density, rounded up.
MARK_PX = 192
TILE_PX = 192
FAVICON_PX = 64
TOUCH_PX = 180
IOS_ICON_PX = 1024
IOS_SPLASH_PX = 2732
# The splash tile's side as a share of the square image. Aspect-filled onto an
# iPhone, 2732px spans the screen's height (~850pt), so this is a ~100pt mark.
IOS_SPLASH_TILE_SHARE = 0.11
SURFACE = (255, 255, 255)  # --color-surface in index.css (light)

# Share of the tile the letters span, measured from the previous tile so the
# mark sits in the same place it always has.
LETTER_SHARE = 0.56

# Red channel bounds for the lightness key. At or below LOW is cyan (or the
# black field); at or above HIGH is letter; between is the anti-aliased edge.
KEY_LOW = 60
KEY_HIGH = 220

# Alpha at or below this counts as background. A lossy export leaves a faint
# haze of 1-20 alpha across what should be empty canvas; left in, it is
# invisible but still counts as content, so the trim keeps the whole frame
# instead of hugging the letters.
ALPHA_FLOOR = 12


def despeckle(img):
    """Zero out sub-threshold alpha so the bounding box reflects real ink."""
    px = img.load()
    w, h = img.size
    for y in range(h):
        for x in range(w):
            if px[x, y][3] <= ALPHA_FLOOR:
                px[x, y] = (0, 0, 0, 0)
    return img


def drop_border_artifacts(img):
    """
    Delete anything faintly opaque that reaches the edge of the canvas.

    Transparent exports often carry a hairline of the page they were cut from —
    invisible, but it counts as content, so the trim keeps the entire frame. The
    test is topological rather than tonal: the letters do not touch the edge,
    and artifacts like this do.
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


def key_letters(img):
    """White letters on the cyan tile -> white letters on transparency."""
    span = KEY_HIGH - KEY_LOW
    alpha = img.convert("RGB").getchannel("R").point(
        lambda r: 0 if r <= KEY_LOW else 255 if r >= KEY_HIGH else (r - KEY_LOW) * 255 // span
    )
    mark = Image.new("RGBA", img.size, (255, 255, 255, 255))
    mark.putalpha(alpha)
    return mark


def main():
    if not SOURCE.exists():
        sys.exit(f"Source not found: {SOURCE}\nSave the logo there and re-run.")

    img = Image.open(SOURCE).convert("RGBA")
    w, h = img.size

    # Already transparent? Decided from the border, since that is where a
    # background lives.
    border = [img.getpixel((x, 0)) for x in range(0, w, 8)]
    border += [img.getpixel((x, h - 1)) for x in range(0, w, 8)]
    border += [img.getpixel((0, y)) for y in range(0, h, 8)]
    border += [img.getpixel((w - 1, y)) for y in range(0, h, 8)]
    if sum(1 for p in border if p[3] < 10) > len(border) * 0.9:
        print("source: already cut out (transparent background) — trimming only")
        mark = drop_border_artifacts(despeckle(img))
    else:
        px = img.load()
        samples = [px[x, y] for y in range(0, h, 4) for x in range(0, w, 4)]
        if sum(1 for p in samples if is_cyan(p)) < len(samples) * 0.2:
            sys.exit("Expected the app icon (white letters on the cyan tile), but the source "
                     "is barely cyan. Export a plain lettermark with a transparent background.")
        print("source: app icon (white letters on the cyan tile)")
        mark = despeckle(key_letters(img))

    box = mark.getbbox()
    if not box:
        sys.exit("Nothing left after keying out the background — check the source.")
    write_outputs(mark.crop(box).getchannel("A"))


def fit(size, longest):
    """Scale (w, h) so its longer side is `longest`."""
    w, h = size
    scale = longest / max(w, h)
    return max(1, round(w * scale)), max(1, round(h * scale))


def letters(alpha, size):
    """
    White letters at `size`. Only the alpha channel is resampled, so there is
    no colour under the transparent pixels to bleed a dark fringe into the edge.
    """
    out = Image.new("RGBA", size, (255, 255, 255, 255))
    out.putalpha(alpha.resize(size, Image.LANCZOS))
    return out


def icon(alpha, side, rounded):
    """
    The letters centred on the brand cyan. Drawn at 4x and downsampled so the
    rounded corners come out anti-aliased; the transparent corners are cyan
    under zero alpha, so the downsample cannot darken the edge.
    """
    big = side * 4
    canvas = Image.new("RGBA", (big, big), (*BRAND_CYAN, 0))
    draw = ImageDraw.Draw(canvas)
    if rounded:
        draw.rounded_rectangle([0, 0, big - 1, big - 1], radius=int(big * 0.235),
                               fill=(*BRAND_CYAN, 255))
    else:
        draw.rectangle([0, 0, big - 1, big - 1], fill=(*BRAND_CYAN, 255))
    glyph = letters(alpha, fit(alpha.size, int(big * LETTER_SHARE)))
    canvas.alpha_composite(glyph, ((big - glyph.width) // 2, (big - glyph.height) // 2))
    return canvas.resize((side, side), Image.LANCZOS)


def save(img, path, note):
    img.save(path, optimize=True)
    kb = path.stat().st_size / 1024
    print(f"{path.relative_to(ROOT)}  {img.size[0]}x{img.size[1]}  {kb:.1f}KB  ({note})")


def write_outputs(alpha):
    save(letters(alpha, fit(alpha.size, MARK_PX)), OUT_MARK, "white letters, CSS mask")
    save(icon(alpha, TILE_PX, rounded=True), OUT_TILE, "letters on brand cyan")
    save(icon(alpha, FAVICON_PX, rounded=True), OUT_FAVICON, "browser tab, light and dark chrome")
    save(icon(alpha, TOUCH_PX, rounded=False), OUT_TOUCH, "iOS home screen, full-bleed")

    if not IOS_ASSETS.exists():
        print("ios/ not generated yet (npx cap add ios) — skipping the native app icon")
        return
    save(icon(alpha, IOS_ICON_PX, rounded=False).convert("RGB"), OUT_IOS_ICON,
         "iOS app icon, opaque")
    splash = Image.new("RGBA", (IOS_SPLASH_PX, IOS_SPLASH_PX), (*SURFACE, 255))
    tile = icon(alpha, int(IOS_SPLASH_PX * IOS_SPLASH_TILE_SHARE), rounded=True)
    splash.alpha_composite(tile, ((IOS_SPLASH_PX - tile.width) // 2, (IOS_SPLASH_PX - tile.height) // 2))
    save(splash.convert("RGB"), OUT_IOS_SPLASH, "iOS launch screen")


if __name__ == "__main__":
    main()
