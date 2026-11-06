# -*- coding: utf-8 -*-
"""
收益结算与提现 冒烟测试（SRS SET-02 / SET-03）。

覆盖：
1. 打赏 / 收费单曲分成进入收益账单（PENDING），汇总口径正确
2. 未结算不可提现；非法档位（2000 星币）被拒
3. 管理员按月执行结算 → SETTLED，可提现金额增加
4. 三档提现（1000 星币 ≈ 7 元）：申请后占用额度，重复申请超额被拒
5. 后台提现审核：打款（PAY）→ PAID 且收益转已提现；重复处理被拒
6. 驳回（REJECT）释放额度

脚本自清理：删除测试歌手、收益账单、提现申请、打赏记录与钱包流水，恢复角色与余额。
"""
import json
import subprocess
import sys
import time
import urllib.error
import urllib.request
from datetime import datetime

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
    order_id = (r.get("data") or {}).get("id")
    if order_id:
        api("POST", "/user/wallet/recharge/%s/pay" % order_id, token, {"method": "MOCK"})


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
    month = datetime.now().strftime("%Y-%m")
    before_balance = sql("SELECT balance FROM %s.t_wallet WHERE user_id=%s;" % (DB, uid)) or "0"
    singer_id = None

    try:
        print("== 1. 开通音乐人身份并产生收益 ==")
        r = api("POST", "/music/creator/apply", user_token, {"name": "收益测试歌手" + marker, "genre": "测试"})
        singer_id = (r.get("data") or {}).get("id")
        check("开通音乐人身份", r.get("code") == 200 and singer_id, "singerId=%s" % singer_id)

        recharge(admin_token, 3000)
        r = api("POST", "/music/tips", admin_token, {"singerId": singer_id, "coins": 100, "remark": "收益测试" + marker})
        check("打赏入账成功", r.get("code") == 200, r.get("message"))

        r = api("GET", "/music/creator/income/summary", user_token)
        summary = r.get("data") or {}
        check("收益汇总：累计 100", summary.get("total") == 100, "total=%s" % summary.get("total"))
        check("收益汇总：待结算 100", summary.get("pending") == 100, "pending=%s" % summary.get("pending"))
        check("未结算时不可提现", summary.get("withdrawable") == 0, "withdrawable=%s" % summary.get("withdrawable"))
        check("提现档位为三档", len(summary.get("tiers") or []) == 3, summary.get("tiers"))

        r = api("GET", "/music/creator/income?page=1&size=10", user_token)
        bills = (r.get("data") or {}).get("records") or []
        check("收益账单可见", len(bills) == 1 and bills[0].get("bizType") == "TIP", bills[0].get("bizType") if bills else "空")

        print("== 2. 未结算/非法档位校验 ==")
        r = api("POST", "/music/creator/withdraw", user_token, {"coins": 1000, "channel": "ALIPAY"})
        check("未结算提现被拒", r.get("code") == 400, r.get("message"))
        r = api("POST", "/music/creator/withdraw", user_token, {"coins": 2000, "channel": "ALIPAY"})
        check("非法档位被拒", r.get("code") == 400, r.get("message"))

        print("== 3. 结算后可提现 ==")
        r = api("POST", "/music/admin/settlement/run?month=%s" % month, admin_token)
        result = r.get("data") or {}
        check("执行月度结算", r.get("code") == 200 and result.get("count", 0) >= 1,
              "batch=%s count=%s coins=%s" % (result.get("batch"), result.get("count"), result.get("coins")))
        r = api("GET", "/music/creator/income/summary", user_token)
        summary = r.get("data") or {}
        check("结算后状态变为已结算", summary.get("settled") == 100 and summary.get("pending") == 0,
              "settled=%s pending=%s" % (summary.get("settled"), summary.get("pending")))

        # 再补 1000 打赏并结算，凑够 1000 档
        r = api("POST", "/music/tips", admin_token, {"singerId": singer_id, "coins": 1000, "remark": "收益测试" + marker})
        check("再打赏 1000", r.get("code") == 200, r.get("message"))
        api("POST", "/music/admin/settlement/run?month=%s" % month, admin_token)
        r = api("GET", "/music/creator/income/summary", user_token)
        summary = r.get("data") or {}
        check("可提现额度 = 1100", summary.get("withdrawable") == 1100, "withdrawable=%s" % summary.get("withdrawable"))

        print("== 4. 提现申请 ==")
        r = api("POST", "/music/creator/withdraw", user_token, {"coins": 1000, "channel": "ALIPAY", "account": "test@alipay"})
        apply_id = (r.get("data") or {}).get("id")
        check("1000 星币提现申请成功", r.get("code") == 200 and apply_id, "applyId=%s 元=%s" % (apply_id, (r.get("data") or {}).get("amountYuan")))
        check("折算 7 元", (r.get("data") or {}).get("amountYuan") == 7)

        r = api("GET", "/music/creator/income/summary", user_token)
        summary = r.get("data") or {}
        check("申请后占用额度", summary.get("withdrawable") == 100, "withdrawable=%s" % summary.get("withdrawable"))

        r = api("POST", "/music/creator/withdraw", user_token, {"coins": 1000, "channel": "ALIPAY"})
        check("超额重复申请被拒", r.get("code") == 400, r.get("message"))

        r = api("GET", "/music/creator/withdrawals?page=1&size=10", user_token)
        mine = (r.get("data") or {}).get("records") or []
        check("提现记录可见", len(mine) == 1 and mine[0].get("status") == "PENDING", mine[0].get("status") if mine else "空")

        print("== 5. 后台审核打款 ==")
        r = api("GET", "/music/admin/withdrawals?status=PENDING&page=1&size=10", admin_token)
        pending = (r.get("data") or {}).get("records") or []
        check("管理员可见待打款申请", any(int(x.get("id")) == int(apply_id) for x in pending))

        r = api("GET", "/music/admin/withdrawals?page=1&size=10", user_token)
        check("普通用户不能看待审核列表", r.get("code") == 403, r.get("message"))

        r = api("POST", "/music/admin/withdrawals/%s/handle" % apply_id, admin_token, {"action": "PAY", "note": "自动化测试打款"})
        check("标记打款成功", r.get("code") == 200 and (r.get("data") or {}).get("status") == "PAID", (r.get("data") or {}).get("status"))

        r = api("POST", "/music/admin/withdrawals/%s/handle" % apply_id, admin_token, {"action": "PAY"})
        check("重复处理被拒", r.get("code") == 400, r.get("message"))

        r = api("GET", "/music/creator/income/summary", user_token)
        summary = r.get("data") or {}
        check("打款后收益转已提现", summary.get("withdrawn") >= 1000, "withdrawn=%s" % summary.get("withdrawn"))
        check("多扣的差额退回已结算", summary.get("settled") + summary.get("pending") == 100,
              "settled=%s pending=%s" % (summary.get("settled"), summary.get("pending")))

        print("== 6. 驳回释放额度 ==")
        # 再打赏 1000 并结算，凑够第二笔 1000 档
        api("POST", "/music/tips", admin_token, {"singerId": singer_id, "coins": 1000, "remark": "收益测试" + marker})
        api("POST", "/music/admin/settlement/run?month=%s" % month, admin_token)
        r = api("POST", "/music/creator/withdraw", user_token, {"coins": 1000, "channel": "WXPAY"})
        reject_id = (r.get("data") or {}).get("id")
        check("再次申请提现", r.get("code") == 200 and reject_id, "applyId=%s" % reject_id)
        r = api("POST", "/music/admin/withdrawals/%s/handle" % reject_id, admin_token, {"action": "REJECT", "note": "自动化测试驳回"})
        check("驳回成功", r.get("code") == 200 and (r.get("data") or {}).get("status") == "REJECTED", (r.get("data") or {}).get("status"))

        r = api("GET", "/music/creator/income/summary", user_token)
        summary = r.get("data") or {}
        check("驳回后额度释放", summary.get("withdrawable") >= 1000, "withdrawable=%s" % summary.get("withdrawable"))

    finally:
        print("== 7. 清理 ==")
        if singer_id:
            sql("DELETE FROM %s.t_singer_income WHERE singer_id=%s;" % (DB, singer_id))
            sql("DELETE FROM %s.t_withdraw_apply WHERE singer_id=%s;" % (DB, singer_id))
            sql("DELETE FROM %s.t_tip WHERE singer_id=%s OR remark LIKE '收益测试%%';" % (DB, singer_id))
            sql("DELETE FROM %s.cre_singer_info WHERE id=%s;" % (DB, singer_id))
        sql("DELETE FROM %s.t_wallet_tx WHERE user_id=%s AND create_time >= NOW() - INTERVAL 30 MINUTE;" % (DB, uid))
        sql("DELETE FROM %s.t_coin_order WHERE user_id=%s AND create_time >= NOW() - INTERVAL 30 MINUTE;" % (DB, uid))
        sql("UPDATE %s.t_wallet SET balance=%s WHERE user_id=%s;" % (DB, uid, before_balance))
        sql("UPDATE %s.t_user SET role='USER' WHERE id=%s;" % (DB, uid))
        print("  已删除测试歌手 / 收益账单 / 提现申请 / 打赏与钱包流水，角色与余额已恢复")

    print("\n结果：通过 %d 项，失败 %d 项" % (passed, failed))
    return 0 if failed == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
