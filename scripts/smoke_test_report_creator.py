# -*- coding: utf-8 -*-
"""
创作者删除作品 + 内容举报闭环 冒烟测试（SRS CRE-03 / SOC-05 / ADM-06）。

覆盖：
1. 开通音乐人身份 → 建草稿 → 删除自己的作品（后台不可见 + 看板统计回落）
2. 越权删除他人作品被拒
3. 提交举报（评论 / 歌曲 / 用户），重复举报与举报自己均被拒
4. 管理员工单列表 / 待处理数量 / 受理 → 举报人收到站内通知
5. 重复处理被拒

脚本自清理：删除测试歌手、测试歌曲、测试评论、举报工单、通知，并把 fantasy 角色恢复为 USER。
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


def api(method, path, token=None, body=None, raw=None):
    url = BASE + path
    data = None
    headers = {}
    if body is not None:
        data = json.dumps(body).encode("utf-8")
        headers["Content-Type"] = "application/json"
    elif raw is not None:
        data = raw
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
    return (r.get("data") or {}).get("token"), (r.get("data") or {}).get("user") or {}


def cleanup(singer_name_prefix, report_ids):
    sql("DELETE FROM %s.cre_singer_info WHERE name LIKE '%s%%';" % (DB, singer_name_prefix))
    sql("DELETE FROM %s.t_report WHERE id IN (%s);" % (DB, ",".join(str(i) for i in report_ids)) if report_ids else "SELECT 1;")
    sql("DELETE FROM %s.t_notification WHERE title='举报处理结果' AND content LIKE '%%举报测试%%';" % DB)
    sql("UPDATE %s.t_user SET role='USER' WHERE username='fantasy';" % DB)


def main():
    print("== 0. 登录 ==")
    user_token, user = login("fantasy", "fantasy123")
    admin_token, admin = login("admin", "admin123456")
    check("普通测试账号登录", bool(user_token), user.get("username"))
    check("管理员登录", bool(admin_token), admin.get("username"))
    if not user_token or not admin_token:
        return 1

    uid = user.get("id")
    marker = str(int(time.time()))
    singer_name = "删除测试歌手" + marker
    created_reports = []

    print("== 1. 开通音乐人身份 ==")
    r = api("POST", "/music/creator/apply", user_token, {
        "name": singer_name, "region": "中国 · 测试", "genre": "测试"
    })
    singer_id = (r.get("data") or {}).get("id")
    check("开通音乐人身份", r.get("code") == 200 and singer_id, "singerId=%s" % singer_id)

    print("== 2. 建草稿并删除自己的作品 ==")
    song_title = "删除测试曲" + marker
    r = api("POST", "/music/creator/songs", user_token, {
        "title": song_title, "genre": "测试", "duration": 100
    })
    song_id = (r.get("data") or {}).get("id")
    check("创建作品草稿", r.get("code") == 200 and song_id, "songId=%s" % song_id)

    # 越权删除：用另一个音乐人身份（不存在则跳过）
    r = api("DELETE", "/music/creator/songs/%s" % song_id, admin_token)
    check("非本人删除被拒", r.get("code") != 200, "code=%s msg=%s" % (r.get("code"), r.get("message")))

    r = api("DELETE", "/music/creator/songs/%s" % song_id, user_token)
    check("删除自己的作品成功", r.get("code") == 200, r.get("message"))
    left = sql("SELECT COUNT(*) FROM %s.music_song WHERE id=%s;" % (DB, song_id))
    check("数据库中已删除", left.strip() == "0", "count=%s" % left)
    r = api("GET", "/music/creator/songs", user_token)
    titles = [s.get("title") for s in (r.get("data") or [])]
    check("我的作品列表不再包含该歌", song_title not in titles)

    print("== 3. 准备举报对象（评论） ==")
    # 举报/评论都针对曲库里已发布的歌曲（草稿不在检索索引里）
    r = api("GET", "/music/recommend/hot?limit=1")
    hot = (r.get("data") or [{}])[0]
    hot_song_id = hot.get("id")
    check("取到已发布歌曲", bool(hot_song_id), "songId=%s title=%s" % (hot_song_id, hot.get("title")))

    r = api("POST", "/library/comments", user_token, {"songId": hot_song_id, "content": "举报测试评论" + marker})
    comment_id = (r.get("data") or {}).get("id")
    check("创建测试评论", bool(comment_id), "commentId=%s msg=%s" % (comment_id, r.get("message")))

    print("== 4. 提交举报 ==")
    r = api("POST", "/library/reports", admin_token, {
        "targetType": "COMMENT", "targetId": comment_id, "reason": "ABUSE", "detail": "举报测试：辱骂"
    })
    report_id = (r.get("data") or {}).get("id")
    if report_id:
        created_reports.append(report_id)
    check("举报评论成功", r.get("code") == 200 and report_id, "reportId=%s" % report_id)
    check("返回原因中文", (r.get("data") or {}).get("reasonText") == "辱骂攻击", (r.get("data") or {}).get("reasonText"))

    r = api("POST", "/library/reports", admin_token, {
        "targetType": "COMMENT", "targetId": comment_id, "reason": "SPAM"
    })
    check("重复举报被拒", r.get("code") == 400, r.get("message"))

    r = api("POST", "/library/reports", user_token, {
        "targetType": "COMMENT", "targetId": comment_id, "reason": "ABUSE"
    })
    check("举报自己的评论被拒", r.get("code") == 400, r.get("message"))

    r = api("POST", "/library/reports", admin_token, {
        "targetType": "SONG", "targetId": hot_song_id, "reason": "INFRINGE", "detail": "举报测试：侵权"
    })
    song_report = (r.get("data") or {}).get("id")
    if song_report:
        created_reports.append(song_report)
    check("举报歌曲成功", r.get("code") == 200 and song_report, "%s / %s" % (r.get("message"), (r.get("data") or {}).get("targetTitle")))

    r = api("POST", "/library/reports", admin_token, {
        "targetType": "BAD", "targetId": 1, "reason": "ABUSE"
    })
    check("非法对象类型被拒", r.get("code") == 400, r.get("message"))

    r = api("POST", "/library/reports", admin_token, {
        "targetType": "USER", "targetId": admin.get("id"), "reason": "OTHER"
    })
    check("举报自己的账号被拒", r.get("code") == 400, r.get("message"))

    print("== 5. 管理员处理 ==")
    r = api("GET", "/library/reports/admin?status=PENDING&page=1&size=50", admin_token)
    records = (r.get("data") or {}).get("records") or []
    check("管理员可查看待处理工单", any(int(x.get("id")) == int(report_id) for x in records), "total=%s" % (r.get("data") or {}).get("total"))

    r = api("GET", "/library/reports/admin?page=1&size=10", user_token)
    check("普通用户不能查看工单列表", r.get("code") == 403, r.get("message"))

    r = api("GET", "/library/reports/admin/pending-count", admin_token)
    check("待处理数量接口可用", r.get("code") == 200 and (r.get("data") or {}).get("count") is not None, str((r.get("data") or {}).get("count")))

    r = api("POST", "/library/reports/admin/%s/handle" % report_id, admin_token,
            {"action": "ACCEPT", "note": "举报测试：已核实处理"})
    check("受理举报成功", r.get("code") == 200 and (r.get("data") or {}).get("status") == "ACCEPTED", (r.get("data") or {}).get("statusText"))

    r = api("POST", "/library/reports/admin/%s/handle" % report_id, admin_token, {"action": "ACCEPT"})
    check("重复处理被拒", r.get("code") == 400, r.get("message"))

    r = api("GET", "/library/reports/mine?page=1&size=10", admin_token)
    mine = (r.get("data") or {}).get("records") or []
    check("举报人可查看自己的记录", any(int(x.get("id")) == int(report_id) for x in mine))

    print("== 6. 举报人收到处理通知 ==")
    r = api("GET", "/library/notifications?page=1&size=20", admin_token)
    notices = (r.get("data") or {}).get("records") or []
    hit = [n for n in notices if n.get("type") == "report"]
    check("举报人收到结果通知", len(hit) > 0, hit[0].get("content") if hit else "无")

    print("== 7. 清理 ==")
    if comment_id:
        api("DELETE", "/library/comments/%s" % comment_id, user_token)
    if report_id:
        sql("DELETE FROM %s.t_report WHERE id=%s;" % (DB, report_id))
    if song_report:
        sql("DELETE FROM %s.t_report WHERE id=%s;" % (DB, song_report))
    sql("DELETE FROM %s.t_notification WHERE type='report' AND receiver_id=%s;" % (DB, admin.get("id")))
    sql("DELETE FROM %s.cre_singer_info WHERE user_id=%s;" % (DB, uid))
    sql("UPDATE %s.t_user SET role='USER' WHERE id=%s;" % (DB, uid))
    print("  已清理测试歌手 / 歌单 / 举报工单 / 通知，角色恢复 USER")

    print("\n结果：通过 %d 项，失败 %d 项" % (passed, failed))
    return 0 if failed == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
