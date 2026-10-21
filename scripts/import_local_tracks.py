# -*- coding: utf-8 -*-
"""把本地真实音频导入项目（用户授权：G:\\Music&Video）

- 复制到 frontend/public/audio/local-N.mp3
- 生成 scripts/local_tracks.json 供曲库生成器使用
- 缺少 ID3 标签时使用「歌手 - 歌名」文件名推断元信息
"""
import json
import os
import re
import shutil
import subprocess

BASE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
AUDIO_DIR = os.path.join(BASE, "frontend", "public", "audio")
OUT_JSON = os.path.join(BASE, "scripts", "local_tracks.json")

TRACKS = [
    {
        "src": r"G:\Music&Video\Chinese\三无MarBlue - 敢归云间宿.mp3",
        "title": "敢归云间宿",
        "artist": "三无MarBlue",
        "album": "云间宿",
        "genre": "古风",
        "tags": ["本地珍藏", "国风", "女声"],
    },
    {
        "src": r"G:\Music&Video\Melody\S9ryne - StarrySea.mp3",
        "title": "StarrySea",
        "artist": "S9ryne",
        "album": "Starry Sea",
        "genre": "电子",
        "tags": ["本地珍藏", "星空", "氛围"],
    },
    {
        "src": r"G:\Music&Video\Melody\polysha - Jasmine Tea Girl.mp3",
        "title": "Jasmine Tea Girl",
        "artist": "polysha",
        "album": "Jasmine Tea Girl",
        "genre": "电子",
        "tags": ["本地珍藏", "轻快", "旋律"],
    },
    {
        "src": r"G:\Music&Video\NIGHTkilla\NIGHTkilla - Nightfall.mp3",
        "title": "Nightfall",
        "artist": "NIGHTkilla",
        "album": "Nightfall",
        "genre": "电子",
        "tags": ["本地珍藏", "暗夜", "低音"],
    },
    {
        "src": r"G:\Music&Video\SensitiveHeart\Sensitive Heart - 幻秋.mp3",
        "title": "幻秋",
        "artist": "Sensitive Heart",
        "album": "幻秋",
        "genre": "轻音乐",
        "tags": ["本地珍藏", "器乐", "东方"],
    },
]


def probe(path):
    cmd = ["ffprobe", "-v", "quiet", "-print_format", "json", "-show_format", path]
    out = subprocess.run(cmd, capture_output=True, text=True, encoding="utf-8").stdout
    data = json.loads(out or "{}")
    fmt = data.get("format", {})
    return {
        "duration": round(float(fmt.get("duration", 0))),
        "bitrate": int(fmt.get("bit_rate", 0)),
    }


def main():
    os.makedirs(AUDIO_DIR, exist_ok=True)
    result = []
    for index, track in enumerate(TRACKS, start=1):
        src = track["src"]
        if not os.path.exists(src):
            raise FileNotFoundError(src)
        name = "local-%d.mp3" % index
        dest = os.path.join(AUDIO_DIR, name)
        shutil.copyfile(src, dest)
        info = probe(dest)
        if not re.search(r"[A-Za-z]", track["title"]):
            pinyin_note = "中文"
        else:
            pinyin_note = "英文"
        result.append({
            "file": "/audio/" + name,
            "title": track["title"],
            "artist": track["artist"],
            "album": track["album"],
            "genre": track["genre"],
            "tags": track["tags"],
            "duration": info["duration"],
            "bitrate": info["bitrate"],
            "size": os.path.getsize(dest),
            "lang": pinyin_note,
        })
        print("导入 %s -> %s (%.1fs, %.2fMB)" % (
            os.path.basename(src), name, info["duration"], os.path.getsize(dest) / 1048576))

    with open(OUT_JSON, "w", encoding="utf-8") as f:
        json.dump(result, f, ensure_ascii=False, indent=2)
    total = sum(item["size"] for item in result) / 1048576
    print("共 %d 首，合计 %.2f MB，元数据写入 %s" % (len(result), total, OUT_JSON))


if __name__ == "__main__":
    main()
