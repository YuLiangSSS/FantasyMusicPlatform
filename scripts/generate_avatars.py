# -*- coding: utf-8 -*-
"""生成音乐人头像（圆形 SVG），输出到 frontend/public/avatars/aXX.svg"""
import math
import os
import random
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from generate_covers import PALETTES  # noqa: E402

BASE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT_DIR = os.path.join(BASE, "frontend", "public", "avatars")
SIZE = 240


def avatar(idx, palette):
    rnd = random.Random(5000 + idx)
    base, mid, accent = palette
    cx = SIZE / 2 + rnd.uniform(-10, 10)
    cy = SIZE / 2 + rnd.uniform(-10, 10)
    stars = "".join(
        '<circle cx="%.1f" cy="%.1f" r="%.2f" fill="#fff" opacity="%.2f"/>'
        % (rnd.uniform(0, SIZE), rnd.uniform(0, SIZE), rnd.uniform(0.4, 1.1), rnd.uniform(0.3, 0.8))
        for _ in range(14)
    )
    rings = "".join(
        '<ellipse cx="%.1f" cy="%.1f" rx="%.1f" ry="%.1f" transform="rotate(%d %.1f %.1f)" '
        'fill="none" stroke="%s" stroke-width="%.1f" opacity="%.2f"/>'
        % (cx, cy, rx, ry, rot, cx, cy, accent, 0.9, op)
        for rx, ry, rot, op in [(96, 34, -22, 0.55), (108, 40, 18, 0.3)]
    )
    return f'''<svg xmlns="http://www.w3.org/2000/svg" width="{SIZE}" height="{SIZE}" viewBox="0 0 {SIZE} {SIZE}">
  <defs>
    <radialGradient id="bg{idx}" cx="50%" cy="40%" r="65%">
      <stop offset="0%" stop-color="{mid}"/>
      <stop offset="62%" stop-color="{base}"/>
      <stop offset="100%" stop-color="#05060d"/>
    </radialGradient>
    <radialGradient id="orb{idx}" cx="34%" cy="28%" r="78%">
      <stop offset="0%" stop-color="{accent}" stop-opacity="0.95"/>
      <stop offset="50%" stop-color="{mid}" stop-opacity="0.9"/>
      <stop offset="100%" stop-color="{base}" stop-opacity="0.95"/>
    </radialGradient>
    <linearGradient id="v{idx}" x1="0" y1="0" x2="0" y2="1">
      <stop offset="60%" stop-color="#000" stop-opacity="0"/>
      <stop offset="100%" stop-color="#000" stop-opacity="0.45"/>
    </linearGradient>
  </defs>
  <circle cx="{SIZE/2}" cy="{SIZE/2}" r="{SIZE/2}" fill="url(#bg{idx})"/>
  {stars}
  {rings}
  <circle cx="{cx}" cy="{cy}" r="56" fill="url(#orb{idx})"/>
  <circle cx="{cx}" cy="{cy}" r="56" fill="none" stroke="{accent}" stroke-width="0.9" opacity="0.45"/>
  <circle cx="{SIZE/2}" cy="{SIZE/2}" r="{SIZE/2 - 1}" fill="url(#v{idx})"/>
</svg>
'''


def main():
    os.makedirs(OUT_DIR, exist_ok=True)
    total = 22
    for i in range(1, total + 1):
        with open(os.path.join(OUT_DIR, "a%02d.svg" % i), "w", encoding="utf-8") as f:
            f.write(avatar(i, PALETTES[(i - 1) % len(PALETTES)]))
    print("生成 %d 张头像 -> %s" % (total, OUT_DIR))


if __name__ == "__main__":
    main()
