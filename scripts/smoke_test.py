# -*- coding: utf-8 -*-
"""幻乐 Fantasy Music 后端接口冒烟测试（走网关 8080）

用法：python scripts/smoke_test.py
"""
import json
import random
import sys
import urllib.error
import urllib.request

BASE = "http://127.0.0.1:8080"
sys.stdout.reconfigure(encoding="utf-8")

passed, failed = [], []


def call(method, path, body=None, token=None, expect_code=200):
    url = BASE + path
    data = json.dumps(body).encode("utf-8") if body is not None else None
    req = urllib.request.Request(url, data=data, method=method)
    req.add_header("Content-Type", "application/json")
    if token:
        req.add_header("Authorization", "Bearer " + token)
    try:
        with urllib.request.urlopen(req, timeout=15) as resp:
            status = resp.status
            payload = json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        status = e.code
        raw = e.read().decode("utf-8", "ignore")
        try:
            payload = json.loads(raw)
        except Exception:
            payload = {"raw": raw}
    return status, payload


def check(name, cond, detail=""):
    if cond:
        passed.append(name)
        print("  [PASS] %s %s" % (name, detail))
    else:
        failed.append(name)
        print("  [FAIL] %s %s" % (name, detail))


def main():
    suffix = random.randint(1000, 9999)
    username = "smoke_%d" % suffix
    print("== 1. 注册 / 登录 / 鉴权 ==")
    st, r = call("POST", "/api/auth/register", {
        "username": username, "password": "test123456",
        "nickname": "冒烟测试用户", "email": "smoke%d@fantasy.fm" % suffix,
    })
    check("注册", st == 200 and r.get("code") == 200, "user=%s" % username)
    token = (r.get("data") or {}).get("token", "")
    check("注册返回 token", bool(token))

    st, r = call("POST", "/api/auth/login", {"account": username, "password": "test123456"})
    check("登录", st == 200 and r.get("code") == 200, "nickname=%s" % (r.get("data", {}).get("user", {}).get("nickname")))

    st, r = call("POST", "/api/auth/login", {"account": username, "password": "wrong-pass"})
    check("错误密码被拒绝", r.get("code") in (1005,), "code=%s" % r.get("code"))

    st, r = call("GET", "/api/user/me")
    check("未登录访问 /api/user/me 返回 401", st == 401, "status=%s" % st)

    st, r = call("GET", "/api/user/me", token=token)
    check("获取当前用户", r.get("code") == 200, "username=%s" % (r.get("data", {}).get("username")))

    print("== 2. 个人资料 ==")
    st, r = call("PUT", "/api/user/profile", {"nickname": "幻乐测试员", "signature": "在星海里听歌"}, token=token)
    check("更新资料", r.get("code") == 200, "nickname=%s" % (r.get("data", {}).get("nickname")))

    print("== 3. 曲库 / 搜索 ==")
    st, r = call("GET", "/api/music/home")
    home = r.get("data") or {}
    check("首页聚合", r.get("code") == 200 and len(home.get("banners", [])) >= 3,
          "banners=%d hot=%d" % (len(home.get("banners", [])), len(home.get("hotSongs", []))))
    st, r = call("GET", "/api/music/search?keyword=xinghai&type=song")
    check("拼音搜索", (r.get("data") or {}).get("total", 0) >= 1, "total=%s" % (r.get("data") or {}).get("total"))
    st, r = call("GET", "/api/music/search?keyword=%E5%8F%A4%E9%A3%8E&type=song")
    check("中文搜索", (r.get("data") or {}).get("total", 0) >= 1, "total=%s" % (r.get("data") or {}).get("total"))
    st, r = call("GET", "/api/music/songs/1")
    check("歌曲详情", r.get("code") == 200, "title=%s" % (r.get("data") or {}).get("title"))
    st, r = call("GET", "/api/music/songs/1/lyric")
    lyric = (r.get("data") or {}).get("lyric", "")
    check("歌词接口", "[00:" in lyric, "lines=%d" % len(lyric.splitlines()))
    st, r = call("POST", "/api/music/songs/1/play")
    check("播放量上报", r.get("code") == 200, "playCount=%s" % (r.get("data") or {}).get("playCount"))

    print("== 4. 收藏 ==")
    st, r = call("POST", "/api/library/favorites/1/toggle", token=token)
    check("收藏歌曲", (r.get("data") or {}).get("favorited") is True, "count=%s" % (r.get("data") or {}).get("favoriteCount"))
    st, r = call("GET", "/api/library/favorites/ids", token=token)
    check("收藏 ID 列表", 1 in (r.get("data") or []), "ids=%s" % (r.get("data")))
    st, r = call("GET", "/api/library/favorites", token=token)
    check("收藏分页列表", (r.get("data") or {}).get("total") == 1,
          "total=%s" % (r.get("data") or {}).get("total"))

    print("== 5. 歌单 ==")
    st, r = call("POST", "/api/library/playlists", {"name": "我的星空歌单", "description": "夜里听的歌"}, token=token)
    playlist_id = (r.get("data") or {}).get("id")
    check("创建歌单", r.get("code") == 200 and playlist_id, "id=%s" % playlist_id)
    st, r = call("POST", "/api/library/playlists/%s/songs" % playlist_id, {"songIds": [1, 2, 33]}, token=token)
    check("添加歌曲到歌单", (r.get("data") or {}).get("added") == 3, "added=%s" % (r.get("data") or {}).get("added"))
    st, r = call("GET", "/api/library/playlists/%s/songs" % playlist_id, token=token)
    check("歌单歌曲列表", len(r.get("data") or []) == 3, "songs=%d" % len(r.get("data") or []))
    st, r = call("GET", "/api/library/playlists", token=token)
    pl = r.get("data") or []
    check("我的歌单列表", len(pl) == 1 and pl[0].get("coverUrl"), "count=%s cover=%s" % (len(pl), pl[0].get("coverUrl") if pl else None))
    st, r = call("PUT", "/api/library/playlists/%s" % playlist_id, {"name": "星空夜航", "description": "改个名"}, token=token)
    check("修改歌单", (r.get("data") or {}).get("name") == "星空夜航")
    st, r = call("DELETE", "/api/library/playlists/%s/songs/2" % playlist_id, token=token)
    check("移出歌单歌曲", r.get("code") == 200)
    st, r = call("GET", "/api/library/playlists/%s" % playlist_id, token=token)
    check("歌单歌曲数同步", (r.get("data") or {}).get("songCount") == 2, "songCount=%s" % (r.get("data") or {}).get("songCount"))

    st, r = call("GET", "/api/library/stats", token=token)
    check("我的音乐统计", r.get("code") == 200,
          "favorite=%s playlist=%s" % ((r.get("data") or {}).get("favoriteCount"), (r.get("data") or {}).get("playlistCount")))

    print("== 6. 播放记录 ==")
    st, r = call("POST", "/api/library/history", {"songId": 1, "isCompleted": True, "playDuration": 98}, token=token)
    check("播放记录上报", r.get("code") == 200)
    st, r = call("GET", "/api/library/history/recent", token=token)
    check("最近播放", len(r.get("data") or []) >= 1, "count=%d" % len(r.get("data") or []))

    print("== 7. 登出 ==")
    st, r = call("POST", "/api/auth/logout", token=token)
    check("登出", r.get("code") == 200)
    st, r = call("GET", "/api/user/me", token=token)
    check("登出后 token 失效", st == 401 or r.get("code") == 401, "status=%s" % st)

    print("\n结果：通过 %d 项，失败 %d 项" % (len(passed), len(failed)))
    if failed:
        print("失败项：", failed)
        sys.exit(1)


if __name__ == "__main__":
    main()
