# -*- coding: utf-8 -*-
"""生成 16 张专辑封面（纯 SVG，无外部素材），输出到 frontend/public/covers/cXX.svg"""
import math
import os
import random

BASE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT_DIR = os.path.join(BASE, "frontend", "public", "covers")

PALETTES = [
    ("#070b18", "#1b3a6b", "#4fd1ff"),
    ("#120821", "#3b1b6b", "#b388ff"),
    ("#06121b", "#1b4965", "#66e0d1"),
    ("#190b13", "#6b1b3a", "#ff7ab6"),
    ("#09120f", "#1f4e5f", "#8fffe1"),
    ("#161006", "#5c3a11", "#ffb454"),
    ("#07120f", "#14523f", "#5ef2a0"),
    ("#100a1c", "#45266b", "#d0a2ff"),
    ("#140a0a", "#5c1a1a", "#ff8a8a"),
    ("#060f18", "#14364f", "#7dd3fc"),
    ("#0d0d0f", "#3d3d3d", "#e5e7eb"),
    ("#0a1220", "#233d63", "#9ec5ff"),
    ("#120f0b", "#4a2c1d", "#ffc48c"),
    ("#070d16", "#1e3a5f", "#6ee7ff"),
    ("#0d0918", "#38215e", "#c4a5ff"),
    ("#081312", "#1f4d4d", "#6ff2e0"),
    ("#1b0b0b", "#5a1f24", "#ff9a8b"),
    ("#070d14", "#123a4d", "#5eead4"),
    ("#141007", "#4d3a12", "#fcd34d"),
    ("#0b0f1c", "#22405e", "#93c5fd"),
    ("#150a18", "#4a1d52", "#e879f9"),
    ("#0a1210", "#1c3f35", "#86efac"),
]


def stars(rnd, n, w=600):
    out = []
    for _ in range(n):
        x = rnd.uniform(0, w)
        y = rnd.uniform(0, w * 0.9)
        r = rnd.choice([0.5, 0.7, 0.9, 1.1, 1.4])
        o = rnd.uniform(0.25, 0.9)
        out.append('<circle cx="%.1f" cy="%.1f" r="%.2f" fill="#ffffff" opacity="%.2f"/>' % (x, y, r, o))
    return "".join(out)


def wave_lines(rnd, color, y0=380):
    out = []
    for i in range(7):
        amp = 18 + i * 3
        y = y0 + i * 26
        pts = []
        for x in range(0, 621, 20):
            pts.append("%.1f,%.1f" % (x, y + math.sin((x / 90.0) + i * 0.6) * amp))
        out.append('<polyline points="%s" fill="none" stroke="%s" stroke-width="1.4" opacity="%.2f"/>'
                   % (" ".join(pts), color, 0.5 - i * 0.05))
    return "".join(out)


def orbit_rings(rnd, accent, cx, cy):
    out = []
    for i, (rx, ry, rot, op) in enumerate([
        (250, 96, -18, 0.55), (290, 118, 12, 0.32), (205, 74, -38, 0.4),
    ]):
        out.append('<ellipse cx="%d" cy="%d" rx="%d" ry="%d" transform="rotate(%d %d %d)" '
                   'fill="none" stroke="%s" stroke-width="%.1f" opacity="%.2f"/>'
                   % (cx, cy, rx, ry, rot, cx, cy, accent, 1.4 - i * 0.2, op))
    return "".join(out)


def sun_disc(accent, glow):
    out = []
    for i in range(9):
        y = 300 + i * 16
        w = 250 - i * 14
        out.append('<rect x="%d" y="%d" width="%d" height="7" rx="3.5" fill="%s" opacity="%.2f"/>'
                   % (300 - w // 2, y, w, accent, 0.75 - i * 0.05))
    out.append('<circle cx="300" cy="300" r="118" fill="none" stroke="%s" stroke-width="1.2" opacity="0.5"/>' % glow)
    return "".join(out)


def grid(accent):
    out = []
    for i in range(1, 12):
        x = 300 + (i - 6) * 58
        out.append('<line x1="%d" y1="600" x2="300" y2="360" stroke="%s" stroke-width="0.8" opacity="0.22"/>'
                   % (x, accent))
    for i in range(1, 8):
        y = 360 + (i ** 1.65) * 5
        out.append('<line x1="0" y1="%.1f" x2="600" y2="%.1f" stroke="%s" stroke-width="0.8" opacity="0.16"/>'
                   % (y, y, accent))
    return "".join(out)


def cover(idx, palette, motif):
    rnd = random.Random(1000 + idx)
    base, mid, accent = palette
    cx = rnd.choice([210, 300, 390])
    cy = rnd.choice([230, 270, 300])
    starfield = stars(rnd, 46)
    art = ""
    if motif == 0:
        art = orbit_rings(rnd, accent, cx, cy) + (
            '<circle cx="%d" cy="%d" r="86" fill="url(#planet%d)"/>' % (cx, cy, idx)
        ) + ('<circle cx="%d" cy="%d" r="86" fill="none" stroke="%s" stroke-width="1" opacity="0.5"/>'
             % (cx, cy, accent))
    elif motif == 1:
        art = wave_lines(rnd, accent) + (
            '<circle cx="300" cy="250" r="62" fill="url(#planet%d)" opacity="0.9"/>' % idx
        )
    elif motif == 2:
        art = sun_disc(accent, mid)
    else:
        art = grid(accent) + (
            '<circle cx="300" cy="330" r="70" fill="url(#planet%d)"/>' % idx
        )

    svg = f'''<svg xmlns="http://www.w3.org/2000/svg" width="600" height="600" viewBox="0 0 600 600">
  <defs>
    <linearGradient id="bg{idx}" x1="0" y1="0" x2="1" y2="1">
      <stop offset="0%" stop-color="{base}"/>
      <stop offset="55%" stop-color="{mid}" stop-opacity="0.55"/>
      <stop offset="100%" stop-color="{base}"/>
    </linearGradient>
    <radialGradient id="glow{idx}" cx="50%" cy="50%" r="50%">
      <stop offset="0%" stop-color="{accent}" stop-opacity="0.45"/>
      <stop offset="55%" stop-color="{mid}" stop-opacity="0.22"/>
      <stop offset="100%" stop-color="{base}" stop-opacity="0"/>
    </radialGradient>
    <radialGradient id="planet{idx}" cx="35%" cy="28%" r="80%">
      <stop offset="0%" stop-color="{accent}" stop-opacity="0.95"/>
      <stop offset="45%" stop-color="{mid}" stop-opacity="0.9"/>
      <stop offset="100%" stop-color="{base}" stop-opacity="0.98"/>
    </radialGradient>
    <linearGradient id="fade{idx}" x1="0" y1="0" x2="0" y2="1">
      <stop offset="55%" stop-color="#000000" stop-opacity="0"/>
      <stop offset="100%" stop-color="#000000" stop-opacity="0.55"/>
    </linearGradient>
  </defs>
  <rect width="600" height="600" fill="url(#bg{idx})"/>
  <circle cx="{cx}" cy="{cy}" r="330" fill="url(#glow{idx})"/>
  {starfield}
  {art}
  <rect width="600" height="600" fill="url(#fade{idx})"/>
  <rect x="0.5" y="0.5" width="599" height="599" fill="none" stroke="#ffffff" stroke-opacity="0.06"/>
</svg>
'''
    return svg


def main():
    os.makedirs(OUT_DIR, exist_ok=True)
    total = max(22, len(PALETTES))
    for i in range(1, total + 1):
        svg = cover(i, PALETTES[(i - 1) % len(PALETTES)], (i - 1) % 4)
        with open(os.path.join(OUT_DIR, "c%02d.svg" % i), "w", encoding="utf-8") as f:
            f.write(svg)
    print("生成 %d 张封面 -> %s" % (total, OUT_DIR))


if __name__ == "__main__":
    main()
