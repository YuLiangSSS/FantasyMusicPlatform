# -*- coding: utf-8 -*-
"""验证每日签到（SRS 2.12 UC-MSG-02）

覆盖：
1. 未登录访问签到状态 → 401
2. 首次签到：基础奖励 5 星币、连续 1 天、余额增加、签到日历包含今天
3. 重复签到被拒（唯一键 + 业务校验），余额不变
4. 签到状态返回本月签到日历（signCalendar）、里程碑倒数与余额
5. 月度签到记录接口返回当月明细，非法月份被拒
6. 签到记录落库 sign_ip 与 reward_trans_no，且与 t_wallet_tx.biz_no 对账一致
7. 连续签到满 5 天：额外 +10 星币里程碑奖励（重置后预置前 4 天记录验证）

脚本自行清理测试账号（含签到记录、钱包、流水、通知等关联数据）。
"""
import datetime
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

BASE_REWARD = 5
MILESTONE_REWARD = 10
MILESTONE_INTERVAL = 5

today = datetime.date.today()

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
        ("t_sign_in_record", "user_id"), ("t_comment_like", "user_id"), ("t_comment", "user_id"),
        ("t_favorite", "user_id"), ("t_play_history", "user_id"), ("t_user_settings", "user_id"),
        ("t_vip_order", "user_id"), ("t_wallet", "user_id"), ("t_wallet_tx", "user_id"),
        ("t_coin_order", "user_id"), ("t_notification", "receiver_id"), ("t_appeal", "user_id"),
    ):
        sql("DELETE FROM %s.%s WHERE %s=%s;" % (DB, table, col, uid))
    sql("DELETE ps FROM %s.t_playlist_song ps JOIN %s.t_playlist p ON ps.playlist_id=p.id WHERE p.user_id=%s;" % (DB, DB, uid))
    sql("DELETE FROM %s.t_playlist WHERE user_id=%s;" % (DB, uid))
    sql("DELETE FROM %s.t_user WHERE id=%s;" % (DB, uid))
    print("  已清理测试账号 %s (id=%s)" % (username, uid))


print("=" * 70)
print("每日签到（基础奖励 + 连续签到达标奖励 + 签到日历 / 记录）")
print("=" * 70)

# 保证测试邮箱干净（上一次测试可能残留）
for stale in sql("SELECT username FROM %s.t_user WHERE email='%s';" % (DB, TEST_EMAIL)).splitlines():
    stale = stale.strip()
    if stale:
        cleanup_user(stale)

sent = api("POST", "/api/auth/email/send", {"email": TEST_EMAIL, "scene": "LOGIN"})
code = (sent.get("data") or {}).get("devCode")
login = api("POST", "/api/auth/email/login", {"email": TEST_EMAIL, "code": code or "000000"})
login_data = login.get("data") or {}
token = login_data.get("token")
user = login_data.get("user") or {}
username = user.get("username")
uid = user.get("id")
check("邮箱验证码登录（测试账号）", bool(token) and bool(uid), "username=%s" % username)

try:
    if token:
        # 0. 未登录被拒
        anon = api("GET", "/api/user/signin/status")
        check("未登录查签到状态 → 401", anon.get("code") == 401, "code=%s" % anon.get("code"))

        # 1. 首次签到前的状态
        st = api("GET", "/api/user/signin/status", token=token).get("data") or {}
        check("签到状态：今日未签到", st.get("signedToday") is False, "signedToday=%s" % st.get("signedToday"))
        check("签到状态：今日基础奖励 %d 星币" % BASE_REWARD,
              st.get("rewardCoins") == BASE_REWARD, "rewardCoins=%s" % st.get("rewardCoins"))
        check("签到状态：连续天数为 0", st.get("continuousDays") == 0, "continuousDays=%s" % st.get("continuousDays"))
        cal = st.get("signCalendar") or {}
        check("签到状态：本月签到日历（%d 年 %d 月）" % (today.year, today.month),
              cal.get("year") == today.year and cal.get("month") == today.month,
              "signCalendar=%s" % json.dumps(cal, ensure_ascii=False))
        check("签到状态：日历为空且标记今天", (cal.get("signedDays") or []) == [] and cal.get("today") == today.day,
              "signedDays=%s today=%s" % (cal.get("signedDays"), cal.get("today")))
        check("签到状态：再签 %d 天到里程碑（今天算第 1 天）" % (MILESTONE_INTERVAL - 1),
              st.get("daysToMilestone") == MILESTONE_INTERVAL - 1,
              "daysToMilestone=%s" % st.get("daysToMilestone"))

        # 2. 今日签到
        sign = api("POST", "/api/user/signin", {}, token=token)
        body = sign.get("data") or {}
        check("首次签到成功", sign.get("code") == 200, "code=%s msg=%s" % (sign.get("code"), sign.get("message")))
        check("签到奖励 = 基础 %d 星币" % BASE_REWARD,
              body.get("rewardCoins") == BASE_REWARD and body.get("bonusCoins") == 0,
              "rewardCoins=%s bonusCoins=%s" % (body.get("rewardCoins"), body.get("bonusCoins")))
        check("签到后连续 1 天", body.get("continuousDays") == 1, "continuousDays=%s" % body.get("continuousDays"))
        check("签到后余额 = %d 星币" % BASE_REWARD, body.get("balance") == BASE_REWARD,
              "balance=%s" % body.get("balance"))
        check("签到后日历包含今天", today.day in (body.get("signCalendar") or {}).get("signedDays", []),
              "signCalendar=%s" % json.dumps(body.get("signCalendar"), ensure_ascii=False))

        # 3. 重复签到被拒
        dup = api("POST", "/api/user/signin", {}, token=token)
        check("重复签到被拒（400）", dup.get("code") == 400, "code=%s msg=%s" % (dup.get("code"), dup.get("message")))
        st2 = api("GET", "/api/user/signin/status", token=token).get("data") or {}
        check("重复签到后余额不变", st2.get("balance") == BASE_REWARD, "balance=%s" % st2.get("balance"))
        check("签到后状态：signedToday=true / 累计 1 天",
              st2.get("signedToday") is True and st2.get("totalDays") == 1,
              "signedToday=%s totalDays=%s" % (st2.get("signedToday"), st2.get("totalDays")))

        # 4. 落库字段：签到 IP + 奖励流水号（与钱包流水对账）
        row = sql("SELECT CONCAT_WS('|', reward_coins, continuous_days, IFNULL(sign_ip,''), "
                  "IFNULL(reward_trans_no,'')) FROM %s.t_sign_in_record WHERE user_id=%s AND sign_date='%s';"
                  % (DB, uid, today.isoformat()))
        parts = (row.split("|") + ["", "", "", ""])[:4]
        trans_no = "SIGNIN-%s-%s" % (today.isoformat(), uid)
        check("签到记录落库：奖励 %d / 连续 1 天" % BASE_REWARD,
              parts[0] == str(BASE_REWARD) and parts[1] == "1", "row=%s" % row)
        check("签到记录落库：记录签到 IP", bool(parts[2]), "sign_ip=%s" % parts[2])
        check("签到记录落库：奖励流水号 %s" % trans_no, parts[3] == trans_no, "reward_trans_no=%s" % parts[3])
        tx = sql("SELECT CONCAT_WS('|', coins, IFNULL(biz_no,'')) FROM %s.t_wallet_tx "
                 "WHERE user_id=%s AND change_type='REWARD';" % (DB, uid))
        check("钱包 REWARD 流水与签到对账一致", tx == "%d|%s" % (BASE_REWARD, trans_no), "wallet_tx=%s" % tx)

        # 5. 月度签到记录接口
        rec = api("GET", "/api/user/signin/records?year=%d&month=%d" % (today.year, today.month), token=token)
        rec_data = rec.get("data") or {}
        items = rec_data.get("records") or []
        check("月度签到记录接口可用", rec.get("code") == 200 and rec_data.get("month") == today.month,
              "code=%s month=%s" % (rec.get("code"), rec_data.get("month")))
        check("月度签到记录包含今天且奖励正确",
              len(items) == 1 and items[0].get("signDate") == today.isoformat()
              and items[0].get("rewardCoins") == BASE_REWARD,
              "records=%s" % json.dumps(items, ensure_ascii=False))
        bad_month = api("GET", "/api/user/signin/records?month=13", token=token)
        check("非法月份查询被拒", bad_month.get("code") == 400, "code=%s" % bad_month.get("code"))

        # 6. 连续满 5 天：额外 +10 星币里程碑奖励
        #    重置该测试账号的签到与钱包数据，预置前 4 天记录后重新签到
        sql("DELETE FROM %s.t_sign_in_record WHERE user_id=%s;" % (DB, uid))
        sql("DELETE FROM %s.t_wallet_tx WHERE user_id=%s;" % (DB, uid))
        sql("DELETE FROM %s.t_wallet WHERE user_id=%s;" % (DB, uid))
        for offset in range(MILESTONE_INTERVAL - 1, 0, -1):
            day = today - datetime.timedelta(days=offset)
            sql("INSERT INTO %s.t_sign_in_record (user_id, sign_date, reward_coins, continuous_days) "
                "VALUES (%s, '%s', 0, %d);"
                % (DB, uid, day.isoformat(), MILESTONE_INTERVAL - offset))

        st_b = api("GET", "/api/user/signin/status", token=token).get("data") or {}
        check("连续 4 天时状态：连续 4 天 / 今天签完 5 天",
              st_b.get("continuousDays") == 4 and st_b.get("todayContinuousDays") == 5,
              "continuousDays=%s todayContinuousDays=%s"
              % (st_b.get("continuousDays"), st_b.get("todayContinuousDays")))
        check("连续 4 天时状态：今日可得 %d 星币（含里程碑）" % (BASE_REWARD + MILESTONE_REWARD),
              st_b.get("rewardCoins") == BASE_REWARD + MILESTONE_REWARD
              and st_b.get("bonusCoins") == MILESTONE_REWARD,
              "rewardCoins=%s bonusCoins=%s" % (st_b.get("rewardCoins"), st_b.get("bonusCoins")))
        check("连续 4 天时状态：今天签到即达标（daysToMilestone=0）",
              st_b.get("daysToMilestone") == 0, "daysToMilestone=%s" % st_b.get("daysToMilestone"))

        sign_b = api("POST", "/api/user/signin", {}, token=token)
        body_b = sign_b.get("data") or {}
        check("连续第 5 天签到成功", sign_b.get("code") == 200,
              "code=%s msg=%s" % (sign_b.get("code"), sign_b.get("message")))
        check("第 5 天奖励 = 基础 %d + 里程碑 %d" % (BASE_REWARD, MILESTONE_REWARD),
              body_b.get("rewardCoins") == BASE_REWARD + MILESTONE_REWARD
              and body_b.get("bonusCoins") == MILESTONE_REWARD,
              "rewardCoins=%s bonusCoins=%s" % (body_b.get("rewardCoins"), body_b.get("bonusCoins")))
        check("第 5 天连续天数 = 5", body_b.get("continuousDays") == 5,
              "continuousDays=%s" % body_b.get("continuousDays"))
        check("第 5 天余额 = %d 星币" % (BASE_REWARD + MILESTONE_REWARD),
              body_b.get("balance") == BASE_REWARD + MILESTONE_REWARD, "balance=%s" % body_b.get("balance"))
        check("里程碑后距下一次奖励还有 5 天", body_b.get("daysToMilestone") == MILESTONE_INTERVAL,
              "daysToMilestone=%s" % body_b.get("daysToMilestone"))
        rec_b = api("GET", "/api/user/signin/records?year=%d&month=%d" % (today.year, today.month), token=token)
        check("第 5 天月度记录 = 5 条", len((rec_b.get("data") or {}).get("records") or []) == MILESTONE_INTERVAL,
              "records=%s" % len((rec_b.get("data") or {}).get("records") or []))
finally:
    if username:
        cleanup_user(username)

print("\n结果：通过 %d 项，失败 %d 项" % (len(passed), len(failed)))
if failed:
    print("失败项：", failed)
    sys.exit(1)
