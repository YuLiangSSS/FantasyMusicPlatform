# -*- coding: utf-8 -*-
"""把团队共享测试音乐导入曲库（幂等，不重置数据库、不覆盖已有歌曲）

前置：
1. 后端网关已启动（默认 http://127.0.0.1:8080，可用环境变量 FANTASY_BASE_URL 覆盖）；
2. 已执行过 scripts\\reset-db.ps1 或 scripts\\seed_vip_accounts.py（存在 artist_demo 账号）；
3. 共享音频已随 Git 拉取到 frontend/public/audio/team/。

用法：
    python scripts\\seed_shared_music.py
    # 没有本地后端、想直接导到服务器时（配合 SSH 隧道）：
    #   ssh -N -L 18080:127.0.0.1:8080 root@<服务器>
    #   $env:FANTASY_BASE_URL="http://127.0.0.1:18080"; python scripts\\seed_shared_music.py

行为：
- 按歌名查找自己的作品：已存在就跳过，不修改任何已有歌曲；
- 不存在才创建，audioUrl 指向 /audio/team/...（随仓库分发，不依赖 uploads/）；
- 提交后优先走 AI 自动审核；AI 未配置/返回疑似时由管理员接口复核通过并发布。

重复执行不会产生重复歌曲，也不会影响其它数据。
"""
import json
import os
import sys
import urllib.error
import urllib.request

# 默认连本机网关；要导到别的环境（如通过 SSH 隧道连服务器）用 FANTASY_BASE_URL 覆盖
BASE = os.environ.get("FANTASY_BASE_URL", "http://127.0.0.1:8080").rstrip("/")
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))

# 需要共享的测试曲；新增歌曲时在这里加一条，并把音频放进 frontend/public/audio/team/
SHARED = [
    {
        "title": "最初的记忆",
        "audio_url": "/audio/team/chuji-de-jiyi.ogg",
        "genre": "华语流行",
        "duration": 232,
        "cover_url": "/covers/c20.svg",
        "song_level": 0,
    },
]

sys.stdout.reconfigure(encoding="utf-8")


def call(method, path, body=None, token=None, timeout=120):
    data = json.dumps(body).encode("utf-8") if body is not None else None
    req = urllib.request.Request(BASE + path, data=data, method=method)
    req.add_header("Content-Type", "application/json")
    if token:
        req.add_header("Authorization", "Bearer " + token)
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            return json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        raw = e.read().decode("utf-8", "ignore")
        try:
            return json.loads(raw)
        except Exception:
            return {"code": e.code, "message": raw[:200]}
    except urllib.error.URLError as e:
        # 连不上后端时给一句人话，别甩 traceback（初学者常被 traceback 吓到）
        print("连不上后端 %s：%s" % (BASE, e.reason))
        print("请确认网关已启动，或用 FANTASY_BASE_URL 指定地址（配合 SSH 隧道导到服务器）")
        sys.exit(1)


def check_local_files():
    missing = []
    for item in SHARED:
        path = os.path.join(ROOT, "frontend", "public", item["audio_url"].lstrip("/"))
        if not os.path.isfile(path):
            missing.append(item["audio_url"])
    if missing:
        print("缺少共享音频文件，请先 git pull：")
        for item in missing:
            print("  -", item)
        sys.exit(1)


def main():
    check_local_files()

    artist = call("POST", "/api/auth/login", {"account": "artist_demo", "password": "artist123456"})
    artist_token = (artist.get("data") or {}).get("token")
    admin = call("POST", "/api/auth/login", {"account": "admin", "password": "admin123456"})
    admin_token = (admin.get("data") or {}).get("token")
    if not artist_token or not admin_token:
        print("登录失败：请先启动后端并执行 scripts\\reset-db.ps1（或 seed_vip_accounts.py）创建 artist_demo / admin 账号")
        sys.exit(1)

    mine = call("GET", "/api/music/creator/songs", token=artist_token).get("data") or []
    existing = {song.get("title"): song for song in mine}

    created = skipped = repaired = 0
    for item in SHARED:
        title = item["title"]
        song_id = None
        song = existing.get(title)

        if song:
            # 已经是上架状态：完全不改动
            if song.get("publishStatus") == "PUBLISHED":
                print("跳过：%s 已存在（id=%s，%s/%s），不修改" % (
                    title, song.get("id"), song.get("reviewStatus"), song.get("publishStatus")))
                skipped += 1
                continue
            # 之前审核没过（例如当时音频校验不通过）：重新提交审核并发布，帮队友把状态修正
            print("修复：%s 已存在但状态异常（id=%s，%s/%s），重新提交审核" % (
                title, song.get("id"), song.get("reviewStatus"), song.get("publishStatus")))
            song_id = song.get("id")
            repaired += 1
        else:
            body = {
                "title": title,
                "genre": item.get("genre", "华语流行"),
                "duration": item.get("duration", 0),
                "songLevel": item.get("song_level", 0),
                "audioUrl": item["audio_url"],
                "coverUrl": item.get("cover_url"),
            }
            result = call("POST", "/api/music/creator/songs", body, artist_token)
            song_id = (result.get("data") or {}).get("id")
            if result.get("code") != 200 or not song_id:
                print("创建失败：%s %s" % (title, result.get("message")))
                sys.exit(1)
            print("已创建：%s（id=%s）" % (title, song_id))

        submitted = call("POST", "/api/music/creator/songs/%s/submit" % song_id, None, artist_token)
        data = submitted.get("data") or {}
        if submitted.get("code") != 200:
            print("提交审核失败：%s %s" % (title, submitted.get("message")))
            sys.exit(1)
        if data.get("reviewStatus") == "REJECTED":
            print("审核未通过：%s %s" % (title, data.get("auditRemark")))
            sys.exit(1)

        if data.get("reviewStatus") != "APPROVED":
            approved = call("POST", "/api/music/admin/songs/%s/approve" % song_id,
                            {"remark": "团队共享测试曲"}, admin_token)
            if approved.get("code") != 200:
                print("管理员复核失败：%s %s" % (title, approved.get("message")))
                sys.exit(1)
            print("  管理员复核通过并发布")
        else:
            print("  AI 审核通过并发布")

        detail = call("GET", "/api/music/admin/songs/%s" % song_id, token=admin_token).get("data") or {}
        song = detail.get("song") or {}
        if song.get("publishStatus") != "PUBLISHED":
            print("发布状态异常：%s %s" % (title, song.get("publishStatus")))
            sys.exit(1)
        created += 1

    print("\n完成：新增 %d 首，跳过 %d 首，修复 %d 首" % (created, skipped, repaired))
    print("队友执行后可在搜索中按歌名找到并播放；音频来自 frontend/public/audio/team/，不需要 uploads/ 目录。")


if __name__ == "__main__":
    main()
