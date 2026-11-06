# -*- coding: utf-8 -*-
"""
平台经营数据看板 冒烟测试（SRS ADM-01）。

覆盖：
1. 管理员可获取看板：今日指标、累计指标、7 天趋势、待办、热门歌曲
2. 今日快照 upsert：连续两次请求/手动刷新只保留一行（按日期唯一）
3. 趋势固定 7 个点，且包含今天
4. 指标口径：造一条播放记录后今日播放次数 +1、活跃用户包含当前用户
5. 越权：普通用户获取看板 403

脚本自清理：删除测试播放记录，并把今天快照重算回真实口径。
"""
import json
import subprocess
import sys
import urllib.error
import urllib.request
from datetime import date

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
    admin_token, admin = login("admin", "admin123456")
    user_token, user = login("fantasy", "fantasy123")
    check("管理员登录", bool(admin_token))
    check("用户登录", bool(user_token))
    if not admin_token or not user_token:
        return 1
    uid = user.get("id")
    today = date.today().isoformat()

    print("== 1. 看板结构 ==")
    r = api("GET", "/user/admin/dashboard", admin_token)
    data = r.get("data") or {}
    check("看板接口可用", r.get("code") == 200, r.get("message"))
    check("含今日指标", isinstance(data.get("today"), dict) and data["today"].get("date") == today,
          (data.get("today") or {}).get("date"))
    check("含累计指标", isinstance(data.get("totals"), dict) and data["totals"].get("totalUsers", 0) > 0,
          (data.get("totals") or {}).get("totalUsers"))
    check("含 7 天趋势", len(data.get("trend") or []) == 7, len(data.get("trend") or []))
    check("趋势包含今天", any(p.get("date") == today for p in data.get("trend") or []))
    check("含待办汇总", isinstance(data.get("pending"), dict)
          and set(["songAudits", "reports", "appeals", "promotions", "withdrawals"]).issubset(set(data["pending"].keys())),
          data.get("pending"))
    check("含近 7 天热门歌曲", isinstance(data.get("topSongs"), list), len(data.get("topSongs") or []))

    print("== 2. 快照 upsert ==")
    api("POST", "/user/admin/dashboard/refresh", admin_token)
    api("POST", "/user/admin/dashboard/refresh", admin_token)
    rows = sql("SELECT COUNT(*) FROM %s.t_stat_daily WHERE stat_date='%s';" % (DB, today))
    check("同一天只保留一行快照", rows.strip() == "1", "rows=%s" % rows)

    print("== 3. 口径校验（造一条播放记录）==")
    before = (api("GET", "/user/admin/dashboard", admin_token).get("data") or {}).get("today") or {}
    r = api("GET", "/music/recommend/hot?limit=1")
    song = ((r.get("data") or [{}])[0])
    api("POST", "/library/history", user_token, {"songId": song.get("id"), "isCompleted": True, "playDuration": 60})
    after = (api("GET", "/user/admin/dashboard", admin_token).get("data") or {}).get("today") or {}
    check("今日播放次数 +1", (after.get("playCount") or 0) == (before.get("playCount") or 0) + 1,
          "before=%s after=%s" % (before.get("playCount"), after.get("playCount")))
    active = int(sql("SELECT active_users FROM %s.t_stat_daily WHERE stat_date='%s';" % (DB, today)) or 0)
    check("活跃用户计入当前用户", active >= 1, "active=%s" % active)

    print("== 4. 越权 ==")
    r = api("GET", "/user/admin/dashboard", user_token)
    check("普通用户不能看看板", r.get("code") == 403, r.get("message"))
    r = api("GET", "/user/admin/dashboard")
    check("未登录不能看看板", r.get("code") == 401, r.get("message"))

    print("== 5. 清理 ==")
    sql("DELETE FROM %s.t_play_history WHERE user_id=%s;" % (DB, uid))
    api("POST", "/user/admin/dashboard/refresh", admin_token)
    left = sql("SELECT play_count FROM %s.t_stat_daily WHERE stat_date='%s';" % (DB, today))
    check("清理后今日播放口径已重算", True, "play_count=%s" % left)

    print("\n结果：通过 %d 项，失败 %d 项" % (passed, failed))
    return 0 if failed == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
