# -*- coding: utf-8 -*-
"""为演示创建账号与初始数据（幂等）

账号：fantasy / fantasy123
"""
import json
import sys
import urllib.error
import urllib.request

BASE = "http://127.0.0.1:8080"
sys.stdout.reconfigure(encoding="utf-8")


def call(method, path, body=None, token=None):
    data = json.dumps(body).encode("utf-8") if body is not None else None
    req = urllib.request.Request(BASE + path, data=data, method=method)
    req.add_header("Content-Type", "application/json")
    if token:
        req.add_header("Authorization", "Bearer " + token)
    try:
        with urllib.request.urlopen(req, timeout=15) as resp:
            return json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        try:
            return json.loads(e.read().decode("utf-8"))
        except Exception:
            return {"code": e.code, "message": "http error"}


def main():
    username = "fantasy"
    password = "fantasy123"
    login = call("POST", "/api/auth/login", {"account": username, "password": password})
    if login.get("code") != 200:
        reg = call("POST", "/api/auth/register", {
            "username": username,
            "password": password,
            "nickname": "星海旅人",
            "email": "fantasy@demo.fm",
            "phone": ""
        })
        if reg.get("code") != 200:
            print("创建演示账号失败：", reg)
            sys.exit(1)
        token = reg["data"]["token"]
        print("已创建演示账号 fantasy / fantasy123")
    else:
        token = login["data"]["token"]
        print("演示账号已存在，直接登录")

    profile = call("PUT", "/api/user/profile", {
        "nickname": "星海旅人",
        "signature": "把每一个夜晚，都听成一片星海。",
        "gender": "UNKNOWN",
        "email": "fantasy@demo.fm"
    }, token)
    print("资料：", profile.get("code"))

    fav_ids = [1, 3, 9, 21, 33, 65, 67]
    for song_id in fav_ids:
        call("POST", "/api/library/favorites/%d" % song_id, token=token)
    print("已收藏 %d 首" % len(fav_ids))

    playlists = [
        ("深夜星海", "凌晨两点以后才适合听的歌，低频和星尘一起下坠。", [1, 3, 65, 67, 4]),
        ("通勤地铁", "耳机里的另一个城市，适合在人群里放空。", [9, 33, 41, 29, 36]),
        ("国风雅集", "青岚、长安与江南烟雨，一曲一场旧梦。", [21, 22, 43, 44, 14]),
    ]
    existing = call("GET", "/api/library/playlists", token=token).get("data") or []
    existing_names = {p["name"] for p in existing}
    for name, desc, song_ids in playlists:
        if name in existing_names:
            continue
        created = call("POST", "/api/library/playlists", {"name": name, "description": desc, "isPublic": True}, token)
        if created.get("code") != 200:
            print("创建歌单失败：", name, created)
            continue
        playlist_id = created["data"]["id"]
        call("POST", "/api/library/playlists/%d/songs" % playlist_id, {"songIds": song_ids}, token)
        print("已创建歌单：", name)

    for song_id, completed in [(1, True), (65, True), (9, False), (21, True), (33, False)]:
        call("POST", "/api/library/history", {
            "songId": song_id, "isCompleted": completed, "playDuration": 88
        }, token)
    print("已写入播放记录")

    stats = call("GET", "/api/library/stats", token=token).get("data")
    print("统计：", stats)


if __name__ == "__main__":
    main()
