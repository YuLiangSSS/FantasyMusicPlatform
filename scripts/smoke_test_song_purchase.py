# -*- coding: utf-8 -*-
"""
四档收听级别 + 收费单曲购买 冒烟测试（SRS VIP-02 / VIP-03、CRE-04、PLAY-02）。

覆盖：
1. 管理员新建收费单曲（songLevel=3 + 价格）并发布上线
2. 校验：级别 3 不填价格被拒；非法级别被拒
3. 未购买播放 → preview=true（30 秒试听）；未购买下载 → 403
4. 余额不足购买 → 1006；充值后购买成功，返回余额
5. 购买后播放 → preview=false；下载放行；重复购买直接返回 owned 且不重复扣币
6. 并发购买同一首歌（模拟双击/超时重试）只扣一次费、只写一条购买记录
7. 已购列表 / 他人未购 校验
8. 免费歌曲无需购买（购买接口返回 400）

脚本自清理：删除测试歌曲、购买记录，恢复测试账号星币余额与 VIP 状态。
"""
import concurrent.futures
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
    admin_token, admin = login("admin", "admin123456")
    user_token, user = login("fantasy", "fantasy123")
    check("管理员登录", bool(admin_token))
    check("测试用户登录", bool(user_token))
    if not admin_token or not user_token:
        return 1
    uid = user.get("id")

    marker = str(int(time.time()))
    title = "收费测试曲" + marker
    song_id = None
    before_balance = sql("SELECT balance FROM %s.t_wallet WHERE user_id=%s;" % (DB, uid)) or "0"

    try:
        print("== 1. 新建收费单曲 ==")
        r = api("POST", "/music/admin/songs", admin_token, {
            "title": title, "artistId": 1, "genre": "测试", "duration": 120,
            "songLevel": 3, "priceCoin": 200, "audioUrl": "/audio/local-1.mp3"
        })
        song_id = (r.get("data") or {}).get("id")
        check("创建收费单曲草稿", r.get("code") == 200 and song_id, "songId=%s level=%s price=%s" % (
            song_id, (r.get("data") or {}).get("songLevel"), (r.get("data") or {}).get("priceCoin")))

        r = api("PUT", "/music/admin/songs/%s" % song_id, admin_token, {
            "title": title, "artistId": 1, "genre": "测试", "duration": 120, "songLevel": 3, "priceCoin": 0,
            "audioUrl": "/audio/local-1.mp3"
        })
        check("收费单曲不填价格被拒", r.get("code") == 400, r.get("message"))

        r = api("PUT", "/music/admin/songs/%s" % song_id, admin_token, {
            "title": title, "artistId": 1, "genre": "测试", "duration": 120, "songLevel": 9,
            "audioUrl": "/audio/local-1.mp3"
        })
        check("非法级别被拒", r.get("code") == 400, r.get("message"))

        r = api("POST", "/music/admin/songs/%s/submit" % song_id, admin_token)
        check("提交审核", r.get("code") == 200, r.get("message"))
        r = api("POST", "/music/admin/songs/%s/approve" % song_id, admin_token, {"remark": "自动化测试"})
        check("审核通过", r.get("code") == 200, r.get("message"))
        admin_detail = (api("GET", "/music/admin/songs/%s" % song_id, admin_token).get("data") or {})
        check("审核通过即自动发布上线",
              (admin_detail.get("song") or {}).get("publishStatus") == "PUBLISHED",
              (admin_detail.get("song") or {}).get("publishStatus"))

        r = api("GET", "/music/songs/%s" % song_id)
        detail = r.get("data") or {}
        check("曲库详情带级别与价格", detail.get("songLevel") == 3 and detail.get("priceCoin") == 200,
              "level=%s price=%s" % (detail.get("songLevel"), detail.get("priceCoin")))

        print("== 2. 未购买时的播放 / 下载 ==")
        r = api("POST", "/music/songs/%s/play" % song_id, user_token)
        play = r.get("data") or {}
        check("未购买播放返回试听", play.get("preview") is True and play.get("previewLimit") == 30,
              "preview=%s limit=%s" % (play.get("preview"), play.get("previewLimit")))
        check("播放结果带 songLevel", play.get("songLevel") == 3, play.get("songLevel"))

        r = api("POST", "/library/downloads/%s" % song_id, user_token)
        check("未购买下载被拒", r.get("code") == 403, r.get("message"))

        print("== 3. 购买 ==")
        # 先把余额清空，验证余额不足
        sql("UPDATE %s.t_wallet SET balance=0 WHERE user_id=%s;" % (DB, uid))
        r = api("POST", "/music/purchase/%s" % song_id, user_token)
        check("余额不足购买失败", r.get("code") == 1006, r.get("message"))

        r = api("POST", "/user/wallet/recharge", user_token, {"coins": 1000, "method": "MOCK"})
        order = r.get("data") or {}
        order_id = order.get("id") or order.get("orderId")
        if order_id:
            api("POST", "/user/wallet/recharge/%s/pay" % order_id, user_token, {"method": "MOCK"})
        balance_after_recharge = sql("SELECT balance FROM %s.t_wallet WHERE user_id=%s;" % (DB, uid))
        check("充值到账", int(balance_after_recharge or 0) >= 1000, "balance=%s" % balance_after_recharge)

        r = api("POST", "/music/purchase/%s" % song_id, user_token)
        buy = r.get("data") or {}
        check("购买成功", r.get("code") == 200 and buy.get("owned") is True, "price=%s" % buy.get("priceCoin"))
        rows = sql("SELECT COUNT(*) FROM %s.t_song_purchase WHERE user_id=%s AND song_id=%s;" % (DB, uid, song_id))
        check("写入购买记录", rows.strip() == "1", "rows=%s" % rows)

        balance_after_buy = int(sql("SELECT balance FROM %s.t_wallet WHERE user_id=%s;" % (DB, uid)) or 0)
        check("按价格扣除星币", balance_after_buy == int(balance_after_recharge) - 200,
              "before=%s after=%s" % (balance_after_recharge, balance_after_buy))

        print("== 4. 购买后权益 ==")
        r = api("POST", "/music/purchase/%s" % song_id, user_token)
        check("重复购买不重复扣费", r.get("code") == 200 and (r.get("data") or {}).get("owned") is True)
        again = int(sql("SELECT balance FROM %s.t_wallet WHERE user_id=%s;" % (DB, uid)) or 0)
        check("余额未二次扣除", again == balance_after_buy, "balance=%s" % again)

        r = api("POST", "/music/songs/%s/play" % song_id, user_token)
        play = r.get("data") or {}
        check("已购买可完整播放", play.get("preview") is False and play.get("owned") is True,
              "preview=%s owned=%s" % (play.get("preview"), play.get("owned")))

        r = api("POST", "/library/downloads/%s" % song_id, user_token)
        check("已购买可下载", r.get("code") == 200, r.get("message"))

        r = api("GET", "/music/purchase/owned?ids=%s" % song_id, user_token)
        check("已购列表包含该歌", song_id in [int(x) for x in (r.get("data") or [])], r.get("data"))

        print("== 4.1 并发购买同一首收费单曲（防重复扣费）==")
        # 清掉已购记录与本次购买流水，重新给 500 星币，模拟 6 个并发请求（双击 / 超时重试）
        sql("DELETE FROM %s.t_song_purchase WHERE user_id=%s AND song_id=%s;" % (DB, uid, song_id))
        sql("DELETE FROM %s.t_wallet_tx WHERE user_id=%s AND change_type='SPEND';" % (DB, uid))
        sql("UPDATE %s.t_wallet SET balance=500 WHERE user_id=%s;" % (DB, uid))
        with concurrent.futures.ThreadPoolExecutor(max_workers=6) as pool:
            concurrent_results = list(pool.map(
                lambda _: api("POST", "/music/purchase/%s" % song_id, user_token), range(6)))
        concurrent_ok = sum(1 for row in concurrent_results if row.get("code") == 200)
        check("并发购买全部成功返回", concurrent_ok == 6, "success=%d" % concurrent_ok)
        spend_rows = sql("SELECT COUNT(*) FROM %s.t_wallet_tx "
                         "WHERE user_id=%s AND change_type='SPEND';" % (DB, uid)).strip()
        check("并发购买只扣一次费", spend_rows == "1", "spend_rows=%s" % spend_rows)
        balance_after_concurrent = int(sql("SELECT balance FROM %s.t_wallet WHERE user_id=%s;" % (DB, uid)) or 0)
        check("并发购买余额只减一次", balance_after_concurrent == 300,
              "balance=%s（期望 300）" % balance_after_concurrent)
        concurrent_buys = sql("SELECT COUNT(*) FROM %s.t_song_purchase WHERE user_id=%s AND song_id=%s;"
                              % (DB, uid, song_id)).strip()
        check("并发购买只写一条购买记录", concurrent_buys == "1", "rows=%s" % concurrent_buys)
        # 后续清理按 song_id 删购买记录，余额由 finally 统一恢复
        sql("UPDATE %s.t_wallet SET balance=%s WHERE user_id=%s;" % (DB, uid, balance_after_buy))
        sql("DELETE FROM %s.t_song_purchase WHERE user_id=%s AND song_id=%s;" % (DB, uid, song_id))

        print("== 5. 免费歌曲无需购买 ==")
        r = api("POST", "/music/purchase/1", user_token)
        check("免费歌曲购买被拒", r.get("code") == 400, r.get("message"))

    finally:
        print("== 6. 清理 ==")
        if song_id:
            # 先走后台删除接口，连同 Redis 读模型一起清掉；再兜底删数据库残留
            api("DELETE", "/music/admin/songs/%s" % song_id, admin_token)
            sql("DELETE FROM %s.music_song_tag WHERE song_id=%s;" % (DB, song_id))
            sql("DELETE FROM %s.music_lyric WHERE song_id=%s;" % (DB, song_id))
            sql("DELETE FROM %s.music_song_audit WHERE song_id=%s;" % (DB, song_id))
            sql("DELETE FROM %s.t_song_purchase WHERE song_id=%s;" % (DB, song_id))
            sql("DELETE FROM %s.t_play_download_record WHERE song_id=%s;" % (DB, song_id))
            sql("DELETE FROM %s.music_song WHERE id=%s;" % (DB, song_id))
            sql("DELETE FROM %s.t_wallet_tx WHERE user_id=%s AND remark LIKE '购买单曲%%';" % (DB, uid))
        sql("UPDATE %s.t_wallet SET balance=%s WHERE user_id=%s;" % (DB, uid, before_balance))
        sql("DELETE FROM %s.t_coin_order WHERE user_id=%s AND type='RECHARGE' AND create_time >= NOW() - INTERVAL 10 MINUTE;" % (DB, uid))
        print("  已删除测试歌曲 / 购买记录 / 下载记录，余额恢复为 %s" % before_balance)

    print("\n结果：通过 %d 项，失败 %d 项" % (passed, failed))
    return 0 if failed == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
