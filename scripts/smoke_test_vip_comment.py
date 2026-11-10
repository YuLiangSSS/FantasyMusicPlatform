# -*- coding: utf-8 -*-
"""VIP 会员 / 模拟支付 / 歌曲论坛评论 接口冒烟测试

前置：
1. 后端 gateway(8080) + user-service + library-service 已启动
2. 已执行 scripts/seed_vip_accounts.py（创建 vip_member / internal_test 两个演示账号）

用法：
    python scripts/smoke_test_vip_comment.py

说明：脚本结束时会通过 MySQL 把内测账号恢复为 365 天 VIP、把 fantasy 账号恢复为普通账号，
并清理自动注册的 trial_smoke_* 测试账号，保证演示数据不受影响。
"""
import json
import subprocess
import sys
import time
import urllib.error
import urllib.request

BASE = "http://127.0.0.1:8080"
MYSQL_CONTAINER = "fantasy-mysql"
MYSQL_ROOT_PASSWORD = "Fantasy@2026"
DB_NAME = "fantasy_music"

VIP = ("vip_member", "vip123456")
TESTER = ("internal_test", "test123456")
NORMAL = ("fantasy", "fantasy123")

sys.stdout.reconfigure(encoding="utf-8")

results = []


def check(name, ok, detail=""):
    results.append((name, ok, detail))
    print("%s %s %s" % ("[PASS]" if ok else "[FAIL]", name, ("— " + str(detail)) if detail else ""))


def api(method, path, body=None, token=None):
    data = json.dumps(body).encode("utf-8") if body is not None else None
    req = urllib.request.Request(BASE + path, data=data, method=method)
    req.add_header("Content-Type", "application/json")
    if token:
        req.add_header("Authorization", "Bearer " + token)
    try:
        with urllib.request.urlopen(req, timeout=20) as resp:
            return json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        try:
            return json.loads(e.read().decode("utf-8"))
        except Exception:
            return {"code": e.code, "message": "HTTP %s" % e.code}


def mysql(sql):
    cmd = [
        "docker", "exec", MYSQL_CONTAINER, "mysql",
        "-uroot", "-p" + MYSQL_ROOT_PASSWORD, "-N", "-e", sql,
    ]
    proc = subprocess.run(cmd, capture_output=True, text=True, encoding="utf-8", errors="replace")
    if proc.returncode != 0:
        raise RuntimeError(proc.stderr.strip())
    return proc.stdout.strip()


def login(username, password):
    body = api("POST", "/api/auth/login", {"account": username, "password": password})
    if body.get("code") != 200:
        raise RuntimeError("登录失败 %s -> %s" % (username, body))
    return body["data"]


def main():
    print("=" * 78)
    print("幻乐 Fantasy Music · VIP / 支付 / 歌曲论坛 冒烟测试")
    print("=" * 78)

    # ---------------------------------------------------------------- 登录
    try:
        vip_session = login(*VIP)
        tester_session = login(*TESTER)
        normal_session = login(*NORMAL)
    except Exception as e:
        print("登录失败，请先执行 scripts/seed_vip_accounts.py：", e)
        sys.exit(1)

    vip_token = vip_session["token"]
    tester_token = tester_session["token"]
    normal_token = normal_session["token"]

    # ---------------------------------------------------------------- VIP 状态 / 套餐
    status = api("GET", "/api/user/vip/status", token=vip_token).get("data") or {}
    check("VIP 账号状态为生效普通 VIP", status.get("active") is True and status.get("vipType") == "VIP"
          and status.get("level") == 1,
          "vipType=%s level=%s active=%s 剩余=%s" % (status.get("vipType"), status.get("level"),
                                                    status.get("active"), status.get("remainingDays")))
    check("VIP 账号状态包含到期时间/剩余天数", bool(status.get("vipExpireTime")) and status.get("remainingDays", 0) >= 1,
          status.get("vipExpireTime"))
    check("普通 VIP 账号 isTester=false", status.get("isTester") is False)

    plans = api("GET", "/api/user/vip/plans", token=normal_token).get("data") or []
    check("VIP 套餐列表包含普通与超级两级", len(plans) >= 8
          and {p.get("tier") for p in plans} >= {"VIP", "SVIP"}, "%d 个套餐" % len(plans))
    plan_ok = bool(plans) and all(k in plans[0] for k in ("id", "name", "days", "price", "recommended", "tier"))
    check("套餐字段完整（id/name/days/price/recommended/tier）", plan_ok)
    default_plan = next((p for p in plans if p.get("days") == 30 and p.get("tier") == "VIP"),
                        next((p for p in plans if p.get("days") == 30), plans[0] if plans else None))

    # ---------------------------------------------------------------- 下单 / 星币支付
    order_body = api("POST", "/api/user/vip/orders", {"planId": default_plan["id"]}, token=vip_token)
    order = order_body.get("data") or {}
    check("创建 VIP 订单返回 PENDING", order.get("status") == "PENDING" and bool(order.get("orderNo")),
          order.get("orderNo"))

    # 会员改为只接受星币支付（人民币侧只用于充值星币）：先充值再付，1 元 = 100 星币
    recharge_coins = int(float(order.get("price") or 0) * 100) + 1000
    recharge = api("POST", "/api/user/wallet/recharge",
                   {"coins": recharge_coins, "method": "MOCK"}, token=vip_token)
    check("星币充值成功", recharge.get("code") == 200,
          "coins=%s code=%s" % (recharge_coins, recharge.get("code")))

    pay_body = api("POST", "/api/user/vip/orders/%s/pay?method=COIN" % order.get("id"), token=vip_token)
    pay = pay_body.get("data") or {}
    vip_after = pay.get("vip") or {}
    check("星币支付成功并返回 PAID", pay.get("status") == "PAID" and bool(pay.get("payTime")),
          "code=%s msg=%s" % (pay_body.get("code"), pay_body.get("message")))
    check("支付后 VIP 到期时间延长", vip_after.get("active") is True and vip_after.get("remainingDays", 0) >= default_plan.get("days", 30),
          "剩余 %s 天" % vip_after.get("remainingDays"))

    me = api("GET", "/api/user/me", token=vip_token).get("data") or {}
    check("用户信息接口返回 VIP 状态", me.get("vipType") == "VIP" and bool(me.get("vipExpireTime")))

    orders = api("GET", "/api/user/vip/orders?limit=5", token=vip_token).get("data") or []
    check("最近订单列表包含已支付订单", any(o.get("id") == order.get("id") for o in orders), "%d 条" % len(orders))

    bad_order = api("POST", "/api/user/vip/orders/99999999/pay?method=COIN", token=vip_token)
    check("支付不存在/他人的订单被拒绝", bad_order.get("code") != 200, "code=%s" % bad_order.get("code"))

    # ---------------------------------------------------------------- 内测账号特权
    tester_status = api("GET", "/api/user/vip/status", token=tester_token).get("data") or {}
    check("内测账号 isTester=true", tester_status.get("isTester") is True)

    renew_body = api("POST", "/api/user/vip/test/renew", {"days": 7}, token=tester_token)
    renewed = renew_body.get("data") or {}
    check("内测账号可免费续费 7 天", renew_body.get("code") == 200 and renewed.get("remainingDays", 0) > tester_status.get("remainingDays", 0),
          "剩余 %s 天" % renewed.get("remainingDays"))

    normal_renew = api("POST", "/api/user/vip/test/renew", {"days": 7}, token=normal_token)
    check("普通账号调用内测续费接口被拒绝", normal_renew.get("code") == 403, "code=%s" % normal_renew.get("code"))

    expire_body = api("POST", "/api/user/vip/test/expire", token=tester_token)
    expired = expire_body.get("data") or {}
    check("内测账号模拟过期成功", expired.get("expired") is True and expired.get("active") is False,
          "expired=%s active=%s" % (expired.get("expired"), expired.get("active")))

    normal_status = api("GET", "/api/user/vip/status", token=normal_token).get("data") or {}
    check("普通账号未开通 VIP", normal_status.get("active") is False and normal_status.get("vipType") in ("NORMAL", "EXPERIENCE"),
          "vipType=%s" % normal_status.get("vipType"))

    # ---------------------------------------------------------------- 新用户 3 天体验卡
    trial_username = "trial_s%06d" % (int(time.time()) % 1000000)
    trial_reg = api("POST", "/api/auth/register", {
        "username": trial_username,
        "password": "trial123456",
        "nickname": "体验卡测试",
        "email": "%s@demo.fm" % trial_username,
    })
    trial = (trial_reg.get("data") or {}).get("user") or {}
    trial_status = api("GET", "/api/user/vip/status", token=trial_reg["data"]["token"]).get("data") if trial_reg.get("code") == 200 else {}
    check("新注册用户赠送 3 天体验 VIP",
          trial.get("vipType") == "EXPERIENCE" and (trial_status or {}).get("active") is True
          and 1 <= (trial_status or {}).get("remainingDays", 0) <= 3,
          "vipType=%s 剩余=%s" % (trial.get("vipType"), (trial_status or {}).get("remainingDays")))

    # 清理体验卡测试账号
    try:
        mysql("DELETE FROM `%s`.`t_user` WHERE `username`='%s';" % (DB_NAME, trial_username))
    except Exception:
        pass

    # ---------------------------------------------------------------- 歌曲论坛评论
    song_id = 1
    root_content = "冒烟测试乐评 · 星海之下 %d" % int(time.time())
    root_body = api("POST", "/api/library/comments", {"songId": song_id, "content": root_content}, token=normal_token)
    root = root_body.get("data") or {}
    check("发表根评论成功", root_body.get("code") == 200 and root.get("id") and root.get("mine") is True)
    root_id = root.get("id")

    reply_body = api("POST", "/api/library/comments", {
        "songId": song_id,
        "content": "冒烟测试楼中楼回复",
        "rootId": root_id,
        "replyToUserId": normal_session["user"]["id"],
    }, token=vip_token)
    check("发表楼中楼回复成功", reply_body.get("code") == 200 and (reply_body.get("data") or {}).get("rootId") == root_id)

    listing = api("GET", "/api/library/comments?songId=%d&page=1&size=20&sort=latest" % song_id, token=normal_token).get("data") or {}
    records = listing.get("records") or []
    target = next((c for c in records if c.get("id") == root_id), None)
    check("评论列表返回根评论与回复", target is not None and len(target.get("replies") or []) >= 1,
          "total=%s 根评论=%d" % (listing.get("total"), len(records)))
    check("评论列表标记 mine 状态", (target or {}).get("mine") is True)

    like_body = api("POST", "/api/library/comments/%s/like" % root_id, token=normal_token).get("data") or {}
    check("点赞评论成功", like_body.get("liked") is True and like_body.get("likeCount") == 1)
    unlike_body = api("POST", "/api/library/comments/%s/like" % root_id, token=normal_token).get("data") or {}
    check("再次点赞为取消点赞", unlike_body.get("liked") is False and unlike_body.get("likeCount") == 0)

    hot = api("GET", "/api/library/comments/hot-songs?limit=10", token=normal_token).get("data") or []
    hot_target = next((h for h in hot if (h.get("song") or {}).get("id") == song_id), None)
    check("热门讨论歌曲接口返回歌曲与评论数", bool(hot) and hot_target is not None and hot_target.get("commentCount", 0) >= 1,
          "共 %d 首" % len(hot))

    # 越权：内测账号删除普通账号的评论应被拒绝
    forbidden = api("DELETE", "/api/library/comments/%s" % root_id, token=tester_token)
    check("删除他人的评论被拒绝", forbidden.get("code") != 200, "code=%s" % forbidden.get("code"))

    empty_content = api("POST", "/api/library/comments", {"songId": song_id, "content": "   "}, token=normal_token)
    check("空评论被拒绝", empty_content.get("code") != 200)

    bad_song = api("POST", "/api/library/comments", {"songId": 999999, "content": "不存在的歌曲"}, token=normal_token)
    check("不存在的歌曲禁止评论", bad_song.get("code") != 200)

    delete_body = api("DELETE", "/api/library/comments/%s" % root_id, token=normal_token)
    check("删除自己的根评论成功", delete_body.get("code") == 200)
    after = api("GET", "/api/library/comments?songId=%d&page=1&size=20" % song_id, token=normal_token).get("data") or {}
    check("删除根评论后回复被级联清理", all(c.get("id") != root_id for c in (after.get("records") or [])))

    # ---------------------------------------------------------------- 数据复位（演示环境）
    print("\n>> 复位演示数据 ...")
    try:
        mysql("UPDATE `%s`.`t_user` SET `vip_type`='VIP', `vip_expire_time`=DATE_ADD(NOW(), INTERVAL 365 DAY), `role`='TESTER' WHERE `username`='internal_test';" % DB_NAME)
        mysql("UPDATE `%s`.`t_user` SET `vip_type`='NORMAL', `vip_expire_time`=NULL, `role`='USER' WHERE `username`='fantasy';" % DB_NAME)
        print("   内测账号已恢复 365 天 VIP；fantasy 已恢复普通账号")
    except Exception as e:
        print("   数据复位失败（请手动检查）：", e)

    failed = [r for r in results if not r[1]]
    print("\n结果：通过 %d / %d" % (len(results) - len(failed), len(results)))
    if failed:
        print("失败项：")
        for name, _, detail in failed:
            print("  - %s %s" % (name, detail))
        sys.exit(1)


if __name__ == "__main__":
    main()
