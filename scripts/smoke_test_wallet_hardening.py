# -*- coding: utf-8 -*-
"""星币钱包安全边界冒烟测试（P0 加固回归）

覆盖：
1. 充值不传 method → 4007（不能再静默走模拟支付免费到账）
2. 充值传非法 method → 4007
3. 充值 method=MOCK（dev 演示通道）→ 200 并到账
4. 提现非法渠道 → 4007；提现超过余额 → 4008
5. 充值金额边界：0 / 负数 / 超过单笔上限 → 4009

前置：后端 8080-8083 已启动（dev profile，模拟充值开启）。
脚本自行清理测试账号与钱包数据。
"""
import json
import subprocess
import sys
import urllib.error
import urllib.request

BASE = "http://127.0.0.1:8080"
MYSQL_CONTAINER = "fantasy-mysql"
MYSQL_PASSWORD = "Fantasy@2026"
DB = "fantasy_music"
TEST_EMAIL = "test2@fantasy.fm"

sys.stdout.reconfigure(encoding="utf-8")

passed, failed = [], []


def check(name, cond, detail=""):
    (passed if cond else failed).append(name)
    print("  [%s] %s%s" % ("PASS" if cond else "FAIL", name, (" — " + str(detail)) if detail else ""))


def api(method, path, body=None, token=None):
    data = json.dumps(body).encode() if body is not None else None
    req = urllib.request.Request(BASE + path, data=data, method=method)
    req.add_header("Content-Type", "application/json")
    if token:
        req.add_header("Authorization", "Bearer " + token)
    try:
        with urllib.request.urlopen(req, timeout=20) as resp:
            return json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        raw = e.read().decode("utf-8", "ignore")
        try:
            return json.loads(raw)
        except Exception:
            return {"code": e.code, "message": raw[:120]}


def sql(statement):
    proc = subprocess.run(
        ("docker", "exec", MYSQL_CONTAINER, "mysql", "-uroot", "-p" + MYSQL_PASSWORD, "-N", "-e", statement),
        capture_output=True, text=True, encoding="utf-8"
    )
    return proc.stdout.strip()


def cleanup_user(username):
    uid = sql("SELECT id FROM %s.t_user WHERE username='%s';" % (DB, username))
    if not uid:
        return
    for table, col in (
        ("t_wallet", "user_id"), ("t_wallet_tx", "user_id"), ("t_coin_order", "user_id"),
        ("t_user_settings", "user_id"), ("t_sign_in_record", "user_id"),
    ):
        sql("DELETE FROM %s.%s WHERE %s=%s;" % (DB, table, col, uid))
    sql("DELETE FROM %s.t_user WHERE id=%s;" % (DB, uid))
    print("  已清理测试账号 %s (id=%s)" % (username, uid))


print("=" * 70)
print("星币钱包安全边界（充值方式必填 / 金额边界 / 提现渠道）")
print("=" * 70)

for stale in sql("SELECT username FROM %s.t_user WHERE email='%s';" % (DB, TEST_EMAIL)).splitlines():
    stale = stale.strip()
    if stale:
        cleanup_user(stale)

sent = api("POST", "/api/auth/email/send", {"email": TEST_EMAIL, "scene": "LOGIN"})
code = (sent.get("data") or {}).get("devCode")
login = api("POST", "/api/auth/email/login", {"email": TEST_EMAIL, "code": code or "000000"})
token = (login.get("data") or {}).get("token")
user = (login.get("data") or {}).get("user") or {}
username = user.get("username")
uid = user.get("id")
check("邮箱验证码登录（测试账号）", bool(token) and bool(uid), "username=%s" % username)

try:
    if token:
        no_method = api("POST", "/api/user/wallet/recharge", {"coins": 100}, token)
        check("充值不传 method 被拒（4007）", no_method.get("code") == 4007,
              "code=%s msg=%s" % (no_method.get("code"), (no_method.get("message") or "")[:40]))

        bad_method = api("POST", "/api/user/wallet/recharge", {"coins": 100, "method": "BOGUS"}, token)
        check("充值非法 method 被拒（4007）", bad_method.get("code") == 4007,
              "code=%s" % bad_method.get("code"))

        bal = sql("SELECT balance FROM %s.t_wallet WHERE user_id=%s;" % (DB, uid))
        check("被拒的充值没有产生余额", (bal or "0").strip() in ("", "0"), "balance=%s" % bal)

        mock = api("POST", "/api/user/wallet/recharge", {"coins": 100, "method": "MOCK"}, token)
        bal = int(sql("SELECT balance FROM %s.t_wallet WHERE user_id=%s;" % (DB, uid)) or 0)
        check("dev 下 MOCK 充值仍然可用", mock.get("code") == 200 and bal == 100,
              "code=%s balance=%s" % (mock.get("code"), bal))

        zero = api("POST", "/api/user/wallet/recharge", {"coins": 0, "method": "MOCK"}, token)
        check("充值 0 星币被拒（4009）", zero.get("code") == 4009, "code=%s" % zero.get("code"))
        negative = api("POST", "/api/user/wallet/recharge", {"coins": -1, "method": "MOCK"}, token)
        check("充值负数被拒（4009）", negative.get("code") == 4009, "code=%s" % negative.get("code"))
        over = api("POST", "/api/user/wallet/recharge", {"coins": 1000001, "method": "MOCK"}, token)
        check("充值超过单笔上限被拒（4009）", over.get("code") == 4009, "code=%s" % over.get("code"))

        bad_channel = api("POST", "/api/user/wallet/withdraw", {"coins": 100, "channel": "BOGUS"}, token)
        check("提现非法渠道被拒（4007）", bad_channel.get("code") == 4007,
              "code=%s msg=%s" % (bad_channel.get("code"), (bad_channel.get("message") or "")[:40]))

        too_much = api("POST", "/api/user/wallet/withdraw", {"coins": 100000, "channel": "ALIPAY"}, token)
        check("提现超过余额被拒（4008）", too_much.get("code") == 4008,
              "code=%s msg=%s" % (too_much.get("code"), (too_much.get("message") or "")[:40]))
finally:
    if username:
        cleanup_user(username)

print("\n结果：通过 %d 项，失败 %d 项" % (len(passed), len(failed)))
if failed:
    print("失败项：", failed)
    sys.exit(1)
