"""Draws assets/modupdatechecker/icon.png in the same style as NickHider, ClientTag and ClientMetics.

Glyph: a refresh arrow (update) around a tick (check). Coordinates are on the same 24-unit grid
as oneconfig_icon.svg, so the two stay in step. Run: python art/make_icon.py
"""
import math
from pathlib import Path

from PIL import Image, ImageDraw

SIZE = 640
SS = 4  # supersampling
S = SIZE * SS
OUT = Path(__file__).resolve().parent.parent / "src/main/resources/assets/modupdatechecker/icon.png"

BG_TOP, BG_BOTTOM = (30, 24, 44), (16, 13, 26)
BORDER = (58, 44, 86)
GLYPH_A, GLYPH_B = (149, 100, 247), (192, 132, 252)  # bottom-left -> top-right
DETAIL = (216, 180, 254)
RADIUS = 104

UNIT = 18.3 * SS  # px per grid unit


def p(u, v):
    return (SIZE * SS / 2 + (u - 12) * UNIT, SIZE * SS / 2 + (v - 12) * UNIT)


def lerp(a, b, t):
    return tuple(round(a[i] + (b[i] - a[i]) * t) for i in range(3))


def vgradient(top, bottom):
    g = Image.new("RGB", (1, S))
    for y in range(S):
        g.putpixel((0, y), lerp(top, bottom, y / (S - 1)))
    return g.resize((S, S))


def diag_gradient(a, b):
    small = 64
    g = Image.new("RGB", (small, small))
    for y in range(small):
        for x in range(small):
            g.putpixel((x, y), lerp(a, b, (x + (small - 1 - y)) / (2 * (small - 1))))
    return g.resize((S, S), Image.BILINEAR)


def round_line(d, pts, w):
    d.line(pts, fill=255, width=round(w), joint="curve")
    r = w / 2
    for x, y in (pts[0], pts[-1]):
        d.ellipse((x - r, y - r, x + r, y + r), fill=255)


def round_arc(d, cx, cy, rad, start, end, w):
    # PIL angles: degrees, clockwise from +x (screen coords). The stroke is centred on rad.
    o = rad + w / 2
    d.arc((cx - o, cy - o, cx + o, cy + o), start, end, fill=255, width=round(w))
    for a in (start, end):
        x, y = cx + rad * math.cos(math.radians(a)), cy + rad * math.sin(math.radians(a))
        d.ellipse((x - w / 2, y - w / 2, x + w / 2, y + w / 2), fill=255)


# Glyph geometry (grid units)
CX, CY, R = 12, 12.3, 7.6
ARC_START, ARC_END = 30, 290  # gap at the top right; the arrow runs clockwise into it
HEAD = 2.9  # arrowhead arm length
TICK = [(8.6, 12.5), (10.9, 14.8), (15.4, 9.9)]


def arrowhead():
    a = math.radians(ARC_END)
    tip = (CX + R * math.cos(a), CY + R * math.sin(a))
    tx, ty = -math.sin(a), math.cos(a)  # clockwise tangent
    arms = []
    for turn in (math.radians(140), math.radians(-140)):
        c, s = math.cos(turn), math.sin(turn)
        arms.append((tip[0] + HEAD * (tx * c - ty * s), tip[1] + HEAD * (tx * s + ty * c)))
    return [arms[0], tip, arms[1]]


def main():
    img = Image.new("RGBA", (S, S), (0, 0, 0, 0))

    # Background tile with a thin lighter border
    shape = Image.new("L", (S, S), 0)
    ImageDraw.Draw(shape).rounded_rectangle((4 * SS, 4 * SS, S - 4 * SS, S - 4 * SS), RADIUS * SS, fill=255)
    outer = Image.new("L", (S, S), 0)
    ImageDraw.Draw(outer).rounded_rectangle((2 * SS, 2 * SS, S - 2 * SS, S - 2 * SS), (RADIUS + 2) * SS, fill=255)
    img.paste(Image.new("RGB", (S, S), BORDER), (0, 0), outer)
    img.paste(vgradient(BG_TOP, BG_BOTTOM), (0, 0), shape)

    # Main stroke: the refresh arrow, in the purple gradient
    mask = Image.new("L", (S, S), 0)
    d = ImageDraw.Draw(mask)
    w = 2 * UNIT
    cx, cy = p(CX, CY)
    round_arc(d, cx, cy, R * UNIT, ARC_START, ARC_END, w)
    round_line(d, [p(*q) for q in arrowhead()], w)
    img.paste(diag_gradient(GLYPH_A, GLYPH_B), (0, 0), mask)

    # Detail: the tick, in light lavender
    mask = Image.new("L", (S, S), 0)
    round_line(ImageDraw.Draw(mask), [p(*q) for q in TICK], 1.7 * UNIT)
    img.paste(Image.new("RGB", (S, S), DETAIL), (0, 0), mask)

    OUT.parent.mkdir(parents=True, exist_ok=True)
    img.resize((SIZE, SIZE), Image.LANCZOS).save(OUT)
    print("wrote", OUT, "arrowhead", [tuple(round(c, 2) for c in q) for q in arrowhead()])


if __name__ == "__main__":
    main()
