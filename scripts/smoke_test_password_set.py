# -*- coding: utf-8 -*-
"""验证「验证码建号的账号第一次设置密码不需要原密码」

覆盖：
1. 邮箱验证码登录自动建号 → /api/user/me 返回 hasPassword=false
2. 免原密码设置密码成功 → hasPassword=true，且可以用「用户名 + 新密码」登录
3. 之后再改密码必须校验原密码（拒绝空原密码 / 错误原密码，正确原密码通过）

脚本自行清理测试账号（含钱包、收藏等关联数据）。
"""
import json
import subprocess
import sys
import time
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
        ("t_comment_like", "user_id"), ("t_comment", "user_id"), ("t_favorite", "user_id"),
        ("t_play_history", "user_id"), ("t_user_settings", "user_id"), ("t_vip_order", "user_id"),
        ("t_wallet", "user_id"), ("t_wallet_tx", "user_id"), ("t_coin_order", "user_id"),
        ("t_notification", "receiver_id"), ("t_appeal", "user_id"),
    ):
        sql("DELETE FROM %s.%s WHERE %s=%s;" % (DB, table, col, uid))
    sql("DELETE ps FROM %s.t_playlist_song ps JOIN %s.t_playlist p ON ps.playlist_id=p.id WHERE p.user_id=%s;" % (DB, DB, uid))
    sql("DELETE FROM %s.t_playlist WHERE user_id=%s;" % (DB, uid))
    sql("DELETE FROM %s.t_user WHERE id=%s;" % (DB, uid))
    print("  已清理测试账号 %s (id=%s)" % (username, uid))


print("=" * 70)
print("验证码建号 → 首次设置登录密码 免原密码")
print("=" * 70)

# 保证邮箱干净（上一次测试可能残留）
for stale in sql("SELECT username FROM %s.t_user WHERE email='%s';" % (DB, TEST_EMAIL)).splitlines():
    stale = stale.strip()
    if stale:
        cleanup_user(stale)

# 1. 邮箱验证码登录（自动建号）
sent = api("POST", "/api/auth/email/send", {"email": TEST_EMAIL, "scene": "LOGIN"})
code = (sent.get("data") or {}).get("devCode")
check("发送邮箱验证码（测试邮箱回显）", sent.get("code") == 200 and bool(code), "code=%s" % sent.get("code"))

login = api("POST", "/api/auth/email/login", {"email": TEST_EMAIL, "code": code or "000000"})
token = (login.get("data") or {}).get("token")
username = ((login.get("data") or {}).get("user") or {}).get("username")
check("邮箱验证码登录（自动建号）", login.get("code") == 200 and bool(token), "username=%s" % username)

try:
    if token:
        me = api("GET", "/api/user/me", token=token).get("data") or {}
        check("新建的验证码账号 hasPassword=false", me.get("hasPassword") is False,
              "hasPassword=%s" % me.get("hasPassword"))

        set_body = api("PUT", "/api/user/password", {"newPassword": "newpass123456"}, token=token)
        check("免原密码设置密码成功", set_body.get("code") == 200,
              "code=%s msg=%s" % (set_body.get("code"), set_body.get("message")))

        me2 = api("GET", "/api/user/me", token=token).get("data") or {}
        check("设置后 hasPassword=true", me2.get("hasPassword") is True, "hasPassword=%s" % me2.get("hasPassword"))

        pwd_login = api("POST", "/api/auth/login", {"account": username, "password": "newpass123456"})
        check("可以用「用户名 + 新密码」登录", pwd_login.get("code") == 200, "code=%s" % pwd_login.get("code"))

        # 2. 设置过密码之后，改密必须校验原密码
        no_old = api("PUT", "/api/user/password", {"newPassword": "another123456"}, token=token)
        check("已设置密码后再改密必须给原密码", no_old.get("code") != 200,
              "code=%s msg=%s" % (no_old.get("code"), no_old.get("message")))

        wrong_old = api("PUT", "/api/user/password",
                        {"oldPassword": "wrong-old", "newPassword": "another123456"}, token=token)
        check("原密码错误被拒绝", wrong_old.get("code") != 200, "code=%s" % wrong_old.get("code"))

        right_old = api("PUT", "/api/user/password",
                        {"oldPassword": "newpass123456", "newPassword": "another123456"}, token=token)
        check("原密码正确可改密", right_old.get("code") == 200,
              "code=%s msg=%s" % (right_old.get("code"), right_old.get("message")))

        final_login = api("POST", "/api/auth/login", {"account": username, "password": "another123456"})
        check("改密后新密码可登录", final_login.get("code") == 200, "code=%s" % final_login.get("code"))
finally:
    if username:
        cleanup_user(username)

print("\n结果：通过 %d 项，失败 %d 项" % (len(passed), len(failed)))
if failed:
    print("失败项：", failed)
    sys.exit(1)
