#!/usr/bin/env python3
"""Draws the NightFrame icon (viewfinder corners around a crescent moon and a Milky Way streak):
launcher foreground/monochrome PNGs and store/icon-512.png.
    python3 tools/make_icon.py      (needs: pip install cairocffi)"""
import math, os, random
import cairocffi as cairo

HERE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
BG_TOP = (0x1B / 255, 0x16 / 255, 0x4A / 255)
BG_BOTTOM = (0x07 / 255, 0x0B / 255, 0x18 / 255)
WHITE = (0.93, 0.92, 0.88)
VIOLET = (0.71, 0.55, 1.0)
GOLD = (1.0, 0.71, 0.28)


def draw(cr, s, mono=False):
    """Draws on a 108-unit adaptive icon canvas scaled by s; the visible part is the central 72 units."""
    def p(v): return (18 + v * 72 / 100) * s   # design units 0..100 inside the visible 72 dp
    u = 72 / 100 * s
    cr.set_line_cap(cairo.LINE_CAP_ROUND); cr.set_line_join(cairo.LINE_JOIN_ROUND)
    # Milky Way streak: a soft diagonal band of dots
    rnd = random.Random(7)
    for i in range(260):
        t = rnd.random()
        x = 12 + t * 76
        y = 70 - t * 44 + rnd.gauss(0, 4.5)
        r = rnd.choice([0.3, 0.4, 0.5, 0.6, 0.8, 1.0])
        a = 0.25 + 0.6 * rnd.random() * (1 - abs(t - 0.5))
        if mono: cr.set_source_rgba(1, 1, 1, a)
        else: cr.set_source_rgba(*(VIOLET if rnd.random() < 0.45 else WHITE), a)
        cr.arc(p(x), p(y), r * u, 0, 2 * math.pi); cr.fill()
    # Crescent moon (upper right): a disc minus an offset disc
    cx, cy, R = 64, 36, 15
    cr.push_group()
    cr.set_source_rgb(*((1, 1, 1) if mono else WHITE))
    cr.arc(p(cx), p(cy), R * u, 0, 2 * math.pi); cr.fill()
    cr.set_operator(cairo.OPERATOR_CLEAR)
    cr.arc(p(cx - 7), p(cy - 4), R * 0.86 * u, 0, 2 * math.pi); cr.fill()
    cr.pop_group_to_source(); cr.paint()
    # A bright star
    cr.set_source_rgb(*((1, 1, 1) if mono else GOLD))
    sx, sy, k = 33, 62, 4.2
    cr.move_to(p(sx), p(sy - k)); cr.line_to(p(sx + k * 0.25), p(sy - k * 0.25)); cr.line_to(p(sx + k), p(sy))
    cr.line_to(p(sx + k * 0.25), p(sy + k * 0.25)); cr.line_to(p(sx), p(sy + k)); cr.line_to(p(sx - k * 0.25), p(sy + k * 0.25))
    cr.line_to(p(sx - k), p(sy)); cr.line_to(p(sx - k * 0.25), p(sy - k * 0.25)); cr.close_path(); cr.fill()
    # Viewfinder corners
    cr.set_source_rgb(*((1, 1, 1) if mono else WHITE))
    cr.set_line_width(5.2 * u)
    m, L = 8, 17
    for (x, y, dx, dy) in [(m, m, 1, 1), (100 - m, m, -1, 1), (m, 100 - m, 1, -1), (100 - m, 100 - m, -1, -1)]:
        cr.move_to(p(x), p(y + dy * L)); cr.line_to(p(x), p(y)); cr.line_to(p(x + dx * L), p(y)); cr.stroke()


def background(cr, px):
    g = cairo.LinearGradient(0, 0, 0, px)
    g.add_color_stop_rgb(0, *BG_TOP); g.add_color_stop_rgb(1, *BG_BOTTOM)
    cr.set_source(g); cr.paint()


def png(path, px, bg=False, mono=False, full=False, only_bg=False):
    surf = cairo.ImageSurface(cairo.FORMAT_ARGB32, px, px)
    cr = cairo.Context(surf)
    if bg: background(cr, px)
    if only_bg: pass
    elif full:  # store icon: the visible 72 dp fill the whole picture
        s = px / 72
        cr.translate(-18 * s, -18 * s)
        draw(cr, s)
    else:
        draw(cr, px / 108, mono)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    surf.write_to_png(path)


for name, px in [("mdpi", 108), ("hdpi", 162), ("xhdpi", 216), ("xxhdpi", 324), ("xxxhdpi", 432)]:
    d = os.path.join(HERE, f"app/src/main/res/mipmap-{name}")
    png(os.path.join(d, "ic_launcher_fg.png"), px)
    png(os.path.join(d, "ic_launcher_mono.png"), px, mono=True)
    png(os.path.join(d, "ic_launcher_bg.png"), px, bg=True, only_bg=True)
png(os.path.join(HERE, "store/icon-512.png"), 512, bg=True, full=True)
print("icons written")
