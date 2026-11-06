# -*- coding: utf-8 -*-
"""
歌手动态与推广委托 冒烟测试（SRS CRE-05 / CRE-06）。

覆盖：
1. 发布动态：正文校验（空 / 超长）、图片最多 9 张、关联歌曲必须是自己作品
2. 动态公开可见（歌手维度 / 全站流），只能删除自己的动态
3. 推广委托：预算 ≥100、只能推广自己作品、余额不足 1006、扣费成功
4. 后台审核：通过（APPROVED）/ 驳回（驳回并退还预算）
5. 内容概览接口

脚本自清理：删除测试歌手、动态、推广委托与钱包流水，恢复角色与余额。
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


def recharge(token, coins):
    r = api("POST", "/user/wallet/recharge", token, {"coins": coins, "method": "MOCK"})
    order = r.get("data") or {}
    oid = order.get("id") or order.get("orderId")
    if oid:
        api("POST", "/user/wallet/recharge/%s/pay" % oid, token, {"method": "MOCK"})


def main():
    print("== 0. 登录与准备 ==")
    user_token, user = login("fantasy", "fantasy123")
    admin_token, admin = login("admin", "admin123456")
    check("歌手账号登录", bool(user_token))
    check("管理员登录", bool(admin_token))
    if not user_token or not admin_token:
        return 1
    uid = user.get("id")
    marker = str(int(time.time()))
    singer_id = None
    song_id = None
    moment_id = None
    before_balance = sql("SELECT balance FROM %s.t_wallet WHERE user_id=%s;" % (DB, uid)) or "0"

    try:
        print("== 1. 开通音乐人与准备作品 ==")
        r = api("POST", "/music/creator/apply", user_token, {"name": "动态测试歌手" + marker, "genre": "测试"})
        singer_id = (r.get("data") or {}).get("id")
        check("开通音乐人身份", r.get("code") == 200 and singer_id, "singerId=%s" % singer_id)

        r = api("POST", "/music/creator/songs", user_token, {
            "title": "动态测试曲" + marker, "genre": "测试", "duration": 90
        })
        song_id = (r.get("data") or {}).get("id")
        check("创建自己的作品", r.get("code") == 200 and song_id, "songId=%s" % song_id)

        print("== 2. 发布动态 ==")
        r = api("POST", "/music/creator/moments", user_token, {"content": "  "})
        check("空正文被拒", r.get("code") == 400, r.get("message"))

        r = api("POST", "/music/creator/moments", user_token, {"content": "很多图片", "images": ["/covers/c01.svg"] * 10})
        check("超过 9 张图片被拒", r.get("code") == 400, r.get("message"))

        r = api("POST", "/music/creator/moments", user_token, {"content": "关联别人作品", "songId": 1})
        check("关联他人作品被拒", r.get("code") == 400, r.get("message"))

        r = api("POST", "/music/creator/moments", user_token, {
            "content": "新歌上线啦，来听听～" + marker,
            "images": ["/covers/c01.svg", "/covers/c02.svg"],
            "songId": song_id
        })
        moment_id = (r.get("data") or {}).get("id")
        check("发布动态成功", r.get("code") == 200 and moment_id, "momentId=%s" % moment_id)
        check("动态带歌手名与关联歌曲", (r.get("data") or {}).get("songTitle") == "动态测试曲" + marker)

        print("== 3. 动态公开可见与权限 ==")
        r = api("GET", "/music/moments/by-singer?singerId=%s&page=1&size=10" % singer_id)
        records = (r.get("data") or {}).get("records") or []
        check("歌手动态公开可见", any(int(m.get("id")) == int(moment_id) for m in records), "count=%s" % len(records))

        r = api("GET", "/music/moments?page=1&size=10")
        feed = (r.get("data") or {}).get("records") or []
        check("动态流公开可见", any(int(m.get("id")) == int(moment_id) for m in feed))

        r = api("DELETE", "/music/creator/moments/%s" % moment_id, admin_token)
        check("他人不能删除动态", r.get("code") == 403 or r.get("code") == 400, r.get("message"))

        r = api("GET", "/music/creator/content/summary", user_token)
        summary = r.get("data") or {}
        check("内容概览返回动态数", summary.get("moments") == 1, summary)

        print("== 4. 推广委托 ==")
        recharge(user_token, 1000)
        r = api("POST", "/music/creator/promotions", user_token, {
            "title": "推广测试" + marker, "songId": song_id, "budgetCoin": 50
        })
        check("预算低于 100 被拒", r.get("code") == 400, r.get("message"))

        r = api("POST", "/music/creator/promotions", user_token, {
            "title": "推广测试" + marker, "songId": 1, "budgetCoin": 100
        })
        check("推广他人作品被拒", r.get("code") == 400, r.get("message"))

        balance_before = int(sql("SELECT balance FROM %s.t_wallet WHERE user_id=%s;" % (DB, uid)) or 0)
        r = api("POST", "/music/creator/promotions", user_token, {
            "title": "推广测试" + marker, "songId": song_id, "budgetCoin": 200, "note": "希望首页推荐位"
        })
        promotion_id = (r.get("data") or {}).get("id")
        check("提交推广委托", r.get("code") == 200 and promotion_id, "promotionId=%s" % promotion_id)
        balance_after = int(sql("SELECT balance FROM %s.t_wallet WHERE user_id=%s;" % (DB, uid)) or 0)
        check("按预算扣除星币", balance_after == balance_before - 200, "before=%s after=%s" % (balance_before, balance_after))

        # 余额不足
        sql("UPDATE %s.t_wallet SET balance=0 WHERE user_id=%s;" % (DB, uid))
        r = api("POST", "/music/creator/promotions", user_token, {
            "title": "余额不足" + marker, "songId": song_id, "budgetCoin": 100
        })
        check("余额不足提交失败", r.get("code") == 1006, r.get("message"))
        # 重新充值后继续（同时校验扣费与退款口径）
        recharge(user_token, 500)
        balance_before2 = int(sql("SELECT balance FROM %s.t_wallet WHERE user_id=%s;" % (DB, uid)) or 0)
        check("重新充值到账", balance_before2 >= 500, "balance=%s" % balance_before2)

        print("== 5. 后台审核 ==")
        r = api("GET", "/music/admin/promotions?status=PENDING&page=1&size=10", admin_token)
        pending = (r.get("data") or {}).get("records") or []
        check("管理员可见待审核委托", any(int(x.get("id")) == int(promotion_id) for x in pending))

        r = api("GET", "/music/admin/promotions?page=1&size=10", user_token)
        check("普通用户不能审核", r.get("code") == 403, r.get("message"))

        r = api("POST", "/music/admin/promotions/%s/handle" % promotion_id, admin_token,
                {"action": "APPROVE", "handleNote": "已排期首页推荐"})
        check("审核通过", r.get("code") == 200 and (r.get("data") or {}).get("status") == "APPROVED",
              (r.get("data") or {}).get("status"))

        r = api("POST", "/music/admin/promotions/%s/handle" % promotion_id, admin_token, {"action": "APPROVE"})
        check("重复审核被拒", r.get("code") == 400, r.get("message"))

        # 再提交一单用于驳回退款
        r = api("POST", "/music/creator/promotions", user_token, {
            "title": "驳回测试" + marker, "songId": song_id, "budgetCoin": 300
        })
        reject_id = (r.get("data") or {}).get("id")
        check("第二笔委托提交", r.get("code") == 200 and reject_id,
              "id=%s code=%s msg=%s" % (reject_id, r.get("code"), r.get("message")))
        r = api("POST", "/music/admin/promotions/%s/handle" % reject_id, admin_token,
                {"action": "REJECT", "handleNote": "内容不符合推广规范"})
        check("审核驳回", r.get("code") == 200 and (r.get("data") or {}).get("status") == "REJECTED")
        refunded = int(sql("SELECT balance FROM %s.t_wallet WHERE user_id=%s;" % (DB, uid)) or 0)
        check("驳回退还预算", refunded == balance_before2, "before=%s after=%s" % (balance_before2, refunded))

        print("== 6. 删除动态 ==")
        r = api("DELETE", "/music/creator/moments/%s" % moment_id, user_token)
        check("删除自己的动态", r.get("code") == 200, r.get("message"))
        left = sql("SELECT status FROM %s.t_moment WHERE id=%s;" % (DB, moment_id))
        check("逻辑删除为 DELETED", left.strip() == "DELETED", left)

    finally:
        print("== 7. 清理 ==")
        sql("DELETE FROM %s.t_moment WHERE singer_id=%s OR content LIKE '%%动态测试%%';" % (DB, singer_id or 0))
        sql("DELETE FROM %s.t_promotion_apply WHERE singer_id=%s OR title LIKE '推广测试%%' OR title LIKE '驳回测试%%';" % (DB, singer_id or 0))
        if song_id:
            sql("DELETE FROM %s.music_song_tag WHERE song_id=%s;" % (DB, song_id))
            sql("DELETE FROM %s.music_song WHERE id=%s;" % (DB, song_id))
        if singer_id:
            sql("DELETE FROM %s.cre_singer_info WHERE id=%s;" % (DB, singer_id))
        sql("DELETE FROM %s.t_wallet_tx WHERE user_id=%s AND create_time >= NOW() - INTERVAL 30 MINUTE;" % (DB, uid))
        sql("DELETE FROM %s.t_coin_order WHERE user_id=%s AND create_time >= NOW() - INTERVAL 30 MINUTE;" % (DB, uid))
        sql("UPDATE %s.t_wallet SET balance=%s WHERE user_id=%s;" % (DB, uid, before_balance))
        sql("UPDATE %s.t_user SET role='USER' WHERE id=%s;" % (DB, uid))
        print("  已删除测试歌手 / 动态 / 推广委托 / 作品与钱包流水，角色与余额已恢复")

    print("\n结果：通过 %d 项，失败 %d 项" % (passed, failed))
    return 0 if failed == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
