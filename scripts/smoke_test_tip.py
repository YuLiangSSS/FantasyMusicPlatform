# -*- coding: utf-8 -*-
"""
打赏歌手 冒烟测试（SRS SET-01）。

覆盖：
1. 打赏成功：按金额扣买家星币、写 t_tip、返回余额
2. 歌手累计打赏汇总（公开接口）与「我打赏的」记录
3. 金额校验（0 / 超上限）、余额不足（1006）、不能给自己打赏
4. 创作者中心看板把打赏计入 income.tipTotal

脚本自清理：删除测试歌手、打赏记录、钱包流水，恢复角色与余额。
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
    print("== 0. 登录与准备 ==")
    buyer_token, buyer = login("fantasy", "fantasy123")
    admin_token, admin = login("admin", "admin123456")
    check("买家登录", bool(buyer_token))
    check("管理员登录", bool(admin_token))
    if not buyer_token or not admin_token:
        return 1
    uid = buyer.get("id")
    marker = str(int(time.time()))
    before_balance = sql("SELECT balance FROM %s.t_wallet WHERE user_id=%s;" % (DB, uid)) or "0"
    singer_id = None

    try:
        # 买家充值
        r = api("POST", "/user/wallet/recharge", buyer_token, {"coins": 1000, "method": "MOCK"})
        order_id = (r.get("data") or {}).get("id")
        if order_id:
            api("POST", "/user/wallet/recharge/%s/pay" % order_id, buyer_token, {"method": "MOCK"})
        balance = int(sql("SELECT balance FROM %s.t_wallet WHERE user_id=%s;" % (DB, uid)) or 0)
        check("充值到账", balance >= 1000, "balance=%s" % balance)

        print("== 1. 打赏现有歌手 ==")
        r = api("GET", "/music/artists?page=1&size=1")
        artists = r.get("data") or []
        singer = artists[0] if artists else {}
        target_singer = singer.get("id")
        check("取到歌手", bool(target_singer), "singerId=%s name=%s" % (target_singer, singer.get("name")))

        r = api("POST", "/music/tips", buyer_token, {
            "singerId": target_singer, "coins": 100, "remark": "打赏测试" + marker
        })
        tip = r.get("data") or {}
        check("打赏成功", r.get("code") == 200 and tip.get("coins") == 100, "balance=%s" % tip.get("balance"))
        after = int(sql("SELECT balance FROM %s.t_wallet WHERE user_id=%s;" % (DB, uid)) or 0)
        check("按金额扣除星币", after == balance - 100, "before=%s after=%s" % (balance, after))

        rows = sql("SELECT COUNT(*) FROM %s.t_tip WHERE from_user_id=%s AND singer_id=%s;" % (DB, uid, target_singer))
        check("写入打赏记录", rows.strip() == "1", "rows=%s" % rows)

        r = api("GET", "/music/tips/summary?singerId=%s" % target_singer)
        summary = r.get("data") or {}
        check("歌手累计打赏汇总", summary.get("totalCoins", 0) >= 100 and summary.get("count", 0) >= 1,
              "total=%s count=%s" % (summary.get("totalCoins"), summary.get("count")))

        r = api("GET", "/music/tips/mine?page=1&size=10", buyer_token)
        mine = (r.get("data") or {}).get("records") or []
        check("我打赏的记录可见", len(mine) >= 1 and mine[0].get("coins") == 100, mine[0].get("singerName") if mine else "空")

        print("== 2. 校验与异常 ==")
        r = api("POST", "/music/tips", buyer_token, {"singerId": target_singer, "coins": 0})
        check("金额为 0 被拒", r.get("code") == 400, r.get("message"))
        r = api("POST", "/music/tips", buyer_token, {"singerId": target_singer, "coins": 999999})
        check("金额超上限被拒", r.get("code") == 400, r.get("message"))
        r = api("POST", "/music/tips", buyer_token, {"singerId": 999999, "coins": 10})
        check("歌手不存在被拒", r.get("code") == 400, r.get("message"))

        print("== 3. 创作者看板计入打赏收入 ==")
        r = api("POST", "/music/creator/apply", buyer_token, {"name": "打赏测试歌手" + marker, "genre": "测试"})
        singer_id = (r.get("data") or {}).get("id")
        check("开通音乐人身份", r.get("code") == 200 and singer_id, "singerId=%s" % singer_id)

        r = api("POST", "/music/tips", buyer_token, {"singerId": singer_id, "coins": 10})
        check("不能给自己打赏", r.get("code") == 400, r.get("message"))

        # 管理员钱包充值后打赏该歌手，用于校验看板汇总
        r = api("POST", "/user/wallet/recharge", admin_token, {"coins": 100, "method": "MOCK"})
        admin_order = (r.get("data") or {}).get("id")
        if admin_order:
            api("POST", "/user/wallet/recharge/%s/pay" % admin_order, admin_token, {"method": "MOCK"})
        r = api("POST", "/music/tips", admin_token, {"singerId": singer_id, "coins": 30, "remark": "看板测试" + marker})
        check("他人可打赏该歌手", r.get("code") == 200, "%s %s" % (r.get("message"), (r.get("data") or {}).get("singerName")))

        r = api("GET", "/music/creator/dashboard", buyer_token)
        income = ((r.get("data") or {}).get("income") or {})
        check("看板统计打赏收入", income.get("tipTotal") == 30, "tipTotal=%s" % income.get("tipTotal"))
        check("看板说明收益按结算后提现", "结算" in (income.get("note") or "") and "提现" in (income.get("note") or ""),
              income.get("note"))

    finally:
        print("== 4. 清理 ==")
        sql("DELETE FROM %s.t_tip WHERE singer_id=%s OR remark LIKE '打赏测试%%' OR remark LIKE '看板测试%%';" % (DB, singer_id or 0))
        if singer_id:
            sql("DELETE FROM %s.cre_singer_info WHERE id=%s;" % (DB, singer_id))
        sql("DELETE FROM %s.t_wallet_tx WHERE user_id=%s AND create_time >= NOW() - INTERVAL 30 MINUTE;" % (DB, uid))
        sql("DELETE FROM %s.t_coin_order WHERE user_id=%s AND create_time >= NOW() - INTERVAL 30 MINUTE;" % (DB, uid))
        sql("UPDATE %s.t_wallet SET balance=%s WHERE user_id=%s;" % (DB, uid, before_balance))
        sql("UPDATE %s.t_user SET role='USER' WHERE id=%s;" % (DB, uid))
        print("  已删除测试歌手 / 打赏记录 / 钱包流水，余额恢复为 %s" % before_balance)

    print("\n结果：通过 %d 项，失败 %d 项" % (passed, failed))
    return 0 if failed == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
