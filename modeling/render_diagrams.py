#!/usr/bin/env python3
"""把 modeling/ 下（含子目录）的 .puml 渲染成 SVG/PNG（用 kroki.io，失败则跳过）。

用法：py -3 modeling/render_diagrams.py [--png]
输出：modeling/preview/<相对路径同名>.svg / .png
"""
import base64
import os
import sys
import time
import urllib.request
import zlib

ROOT = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(ROOT, "preview")
KROKI = "https://kroki.io/plantuml/{fmt}/{payload}"


def encode(text: str) -> str:
    data = zlib.compress(text.encode("utf-8"), 9)
    return base64.urlsafe_b64encode(data).decode("ascii").rstrip("=")


def fetch(text: str, fmt: str) -> bytes:
    url = KROKI.format(fmt=fmt, payload=encode(text))
    last = None
    req = urllib.request.Request(
        url,
        headers={
            "User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) PlantUML-Render/1.0",
            "Accept": "*/*",
        },
    )
    for attempt in range(3):
        try:
            with urllib.request.urlopen(req, timeout=90) as resp:
                return resp.read()
        except Exception as exc:  # noqa: BLE001
            last = exc
            time.sleep(1.5 * (attempt + 1))
    raise RuntimeError(f"kroki 渲染失败：{last}")


def main() -> int:
    want_png = "--png" in sys.argv
    files = []
    for base, _dirs, names in os.walk(ROOT):
        if os.path.abspath(base).startswith(os.path.abspath(OUT)):
            continue
        for name in names:
            if name.endswith(".puml"):
                files.append(os.path.join(base, name))
    files.sort()
    if not files:
        print("没有找到 .puml 文件")
        return 1
    os.makedirs(OUT, exist_ok=True)
    failed = 0
    for path in files:
        rel = os.path.relpath(path, ROOT)
        stem = os.path.splitext(rel)[0]
        target_dir = os.path.dirname(os.path.join(OUT, stem))
        os.makedirs(target_dir, exist_ok=True)
        with open(path, encoding="utf-8") as fh:
            text = fh.read()
        try:
            svg = fetch(text, "svg")
            with open(os.path.join(OUT, stem + ".svg"), "wb") as fh:
                fh.write(svg)
            print(f"[OK] {stem}.svg ({len(svg)} B)")
        except Exception as exc:  # noqa: BLE001
            failed += 1
            print(f"[FAIL] {stem}.svg -> {exc}")
        if want_png:
            try:
                png = fetch(text, "png")
                with open(os.path.join(OUT, stem + ".png"), "wb") as fh:
                    fh.write(png)
                print(f"[OK] {stem}.png ({len(png)} B)")
            except Exception as exc:  # noqa: BLE001
                failed += 1
                print(f"[FAIL] {stem}.png -> {exc}")
    return 1 if failed else 0


if __name__ == "__main__":
    raise SystemExit(main())
