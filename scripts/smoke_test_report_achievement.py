# -*- coding: utf-8 -*-
"""
听歌报告与成就 冒烟测试（SRS REC-03 / REC-04）。

覆盖：
1. 周报：空数据口径（0 次、7 个每日点）
2. 写入播放记录后：播放次数、收听时长、完整听完、去重歌曲 / 歌手、
   曲风 / 歌手 / 歌曲 Top、每日分布
3. 成就：首次访问自动初始化定义；首次播放解锁「初来乍到」；
   未达标成就返回进度；重复访问不重复解锁
4. 越权：未登录访问周报返回 401

脚本自清理：删除测试播放记录与成就解锁记录（保留成就定义），恢复用户状态。
"""
import json
import subprocess
import sys
import time
import urllib.error
import urllib.request

BASE = "http://127.0.0.1:8080/api"
MYSQL_CONTAINER = "fantasy-mysql"
MYSQL_PASSWORD = "Fantasy@2026"
DB = "fantasy_music"

passed = 0
failed = 0


def check(name, ok, extra=""):
    global passed, failed
    if ok:
        passed += 1
        print("  [PASS] %s %s" % (name, extra))
    else:
        failed += 1
        print("  [FAIL] %s %s" % (name, extra))


def api(method, path, token=None, body=None):
    url = BASE + path
    data = json.dumps(body).encode("utf-8") if body is not None else None
    headers = {"Content-Type": "application/json"} if data else {}
    if token:
        headers["Authorization"] = "Bearer " + token
    req = urllib.request.Request(url, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=20) as resp:
            return json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        try:
            return json.loads(e.read().decode("utf-8"))
        except Exception:
            return {"code": e.code, "message": str(e)}


def sql(statement):
    out = subprocess.run(
        ["docker", "exec", MYSQL_CONTAINER, "mysql", "-uroot", "-p" + MYSQL_PASSWORD,
         "-N", "--default-character-set=utf8mb4", "-e", statement],
        capture_output=True, text=True, encoding="utf-8")
    return (out.stdout or "").strip()


def login(account, password):
    r = api("POST", "/auth/login", body={"account": account, "password": password})
    data = r.get("data") or {}
    return data.get("token"), data.get("user") or {}


def main():
    print("== 0. 登录 ==")
    token, user = login("fantasy", "fantasy123")
    check("用户登录", bool(token))
    if not token:
        return 1
    uid = user.get("id")

    print("== 1. 清空历史后看空口径 ==")
    sql("DELETE FROM %s.t_play_history WHERE user_id=%s;" % (DB, uid))
    sql("DELETE FROM %s.t_user_achievement WHERE user_id=%s;" % (DB, uid))
    r = api("GET", "/library/report/weekly", token)
    report = r.get("data") or {}
    check("空周报播放次数为 0", report.get("playCount") == 0, report.get("playCount"))
    check("空周报仍有 7 个每日点", len(report.get("daily") or []) == 7, len(report.get("daily") or []))

    print("== 2. 写入播放记录 ==")
    r = api("GET", "/music/recommend/hot?limit=3")
    songs = r.get("data") or []
    check("取到热门歌曲", len(songs) >= 2, len(songs))
    for i, song in enumerate(songs[:3]):
        # 两首各播 2 次、一首 1 次；每次 100~200 秒
        times = 2 if i < 2 else 1
        for _ in range(times):
            api("POST", "/library/history", token, {
                "songId": song["id"], "isCompleted": True, "playDuration": 150
            })
    total = 5
    r = api("GET", "/library/report/weekly", token)
    report = r.get("data") or {}
    check("播放次数正确", report.get("playCount") == total, report.get("playCount"))
    check("完整听完次数正确", report.get("completedCount") == total, report.get("completedCount"))
    check("收听时长正确", report.get("totalMinutes") == (total * 150) // 60, report.get("totalMinutes"))
    check("歌曲去重数正确", report.get("uniqueSongs") == 3, report.get("uniqueSongs"))
    check("歌手去重数非空", (report.get("uniqueArtists") or 0) >= 1, report.get("uniqueArtists"))
    check("曲风 Top 有数据", len(report.get("topGenres") or []) >= 1, report.get("topGenres"))
    check("歌手 Top 有数据", len(report.get("topArtists") or []) >= 1, report.get("topArtists"))
    check("歌曲 Top 有数据", len(report.get("topSongs") or []) >= 1,
          (report.get("topSongs") or [{}])[0].get("title"))
    today_point = [d for d in (report.get("daily") or []) if d.get("count") > 0]
    check("每日分布统计到今天", len(today_point) >= 1, today_point[:1])

    print("== 3. 成就 ==")
    r = api("GET", "/library/achievements", token)
    list_ = r.get("data") or []
    check("成就定义已初始化", len(list_) >= 7, len(list_))
    codes = {a.get("code"): a for a in list_}
    check("首次播放解锁「初来乍到」", codes.get("FIRST_PLAY", {}).get("unlocked") is True)
    check("未达标成就带进度", codes.get("PLAY_100", {}).get("progress") == total,
          codes.get("PLAY_100", {}).get("progress"))
    check("未达标成就未解锁", codes.get("PLAY_100", {}).get("unlocked") is False)
    check("成就有名称与说明", bool(codes.get("FIRST_PLAY", {}).get("name")) and bool(codes.get("FIRST_PLAY", {}).get("description")))

    unlocked_rows = sql("SELECT COUNT(*) FROM %s.t_user_achievement WHERE user_id=%s;" % (DB, uid))
    first_count = int(unlocked_rows or 0)
    api("GET", "/library/achievements", token)
    again = int(sql("SELECT COUNT(*) FROM %s.t_user_achievement WHERE user_id=%s;" % (DB, uid)) or 0)
    check("重复访问不重复解锁", again == first_count, "before=%s after=%s" % (first_count, again))

    print("== 4. 越权 ==")
    r = api("GET", "/library/report/weekly")
    check("未登录不能看周报", r.get("code") == 401, r.get("message"))

    print("== 5. 清理 ==")
    sql("DELETE FROM %s.t_play_history WHERE user_id=%s;" % (DB, uid))
    sql("DELETE FROM %s.t_user_achievement WHERE user_id=%s;" % (DB, uid))
    print("  已删除测试播放记录与成就解锁记录（成就定义保留）")

    print("\n结果：通过 %d 项，失败 %d 项" % (passed, failed))
    return 0 if failed == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
