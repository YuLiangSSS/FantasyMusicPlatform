# -*- coding: utf-8 -*-
"""VIP 分级（普通 VIP / 超级 SVIP）冒烟测试

覆盖：
1. 普通 VIP 状态 level=1，SVIP 状态 level=2，套餐包含 VIP/SVIP 两组
2. 超级会员歌曲：普通用户/普通 VIP 只能试听，SVIP 完整播放
3. 下载权限：普通 VIP 不能下载超级会员歌曲，SVIP 可以，离线有效期 90 天
4. SVIP 生效期间不能购买普通 VIP（4009）
5. 普通 VIP 升级 SVIP：剩余天数按 1:1 折算，到期时间 = 原到期 + 新购天数

脚本自清理：临时歌曲、临时账号、钱包/订单/下载记录。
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

sys.stdout.reconfigure(encoding="utf-8")
passed, failed = [], []


def check(name, cond, detail=""):
    (passed if cond else failed).append(name)
    print("  [%s] %s%s" % ("PASS" if cond else "FAIL", name, (" — " + str(detail)) if detail else ""))


def api(method, path, body=None, token=None, timeout=120):
    data = json.dumps(body).encode("utf-8") if body is not None else None
    req = urllib.request.Request(BASE + path, data=data, method=method)
    req.add_header("Content-Type", "application/json")
    if token:
        req.add_header("Authorization", "Bearer " + token)
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            return json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        raw = e.read().decode("utf-8", "ignore")
        try:
            return json.loads(raw)
        except Exception:
            return {"code": e.code, "message": raw[:200]}


def sql(statement):
    proc = subprocess.run(
        ("docker", "exec", MYSQL_CONTAINER, "mysql", "-uroot", "-p" + MYSQL_PASSWORD, "-N", "-e", statement),
        capture_output=True, text=True, encoding="utf-8"
    )
    return proc.stdout.strip()


def login(account, password):
    return (api("POST", "/api/auth/login", {"account": account, "password": password}).get("data") or {}).get("token")


print("=" * 72)
print("VIP 分级：普通 VIP / 超级 SVIP")
print("=" * 72)

vip_token = login("vip_member", "vip123456")
svip_token = login("svip_member", "svip123456")
normal_token = login("fantasy", "fantasy123")
admin_token = login("admin", "admin123456")
check("普通/超级/普通用户/管理员登录", all([vip_token, svip_token, normal_token, admin_token]))

vip_status = (api("GET", "/api/user/vip/status", token=vip_token).get("data") or {})
svip_status = (api("GET", "/api/user/vip/status", token=svip_token).get("data") or {})
check("普通 VIP 等级为 1", vip_status.get("level") == 1 and vip_status.get("vipType") == "VIP",
      "vipType=%s level=%s" % (vip_status.get("vipType"), vip_status.get("level")))
check("超级 SVIP 等级为 2", svip_status.get("level") == 2 and svip_status.get("vipType") == "SVIP",
      "vipType=%s level=%s" % (svip_status.get("vipType"), svip_status.get("level")))

plans = (api("GET", "/api/user/vip/plans", token=normal_token).get("data") or [])
check("套餐包含 VIP/SVIP 两级共 8 个", len(plans) == 8 and {p.get("tier") for p in plans} == {"VIP", "SVIP"},
      "%d 个" % len(plans))
check("SVIP 套餐价格按 12/30/78/258 元", sorted(round(float(p["price"]), 2) for p in plans if p.get("tier") == "SVIP")
      == [12.0, 30.0, 78.0, 258.0])

stamp = str(int(time.time()))[-6:]
song_id = None
probe_username = "svip_probe_" + stamp
probe_uid = None

try:
    # ---------------------------------------------------------------- 超级会员曲目权益
    title = "SVIP 分级测试曲-" + stamp
    created = api("POST", "/api/music/admin/songs", {
        "title": title, "artistId": 1, "genre": "测试", "duration": 100,
        "songLevel": 2, "audioUrl": "/audio/local-1.mp3"
    }, admin_token)
    song_id = (created.get("data") or {}).get("id")
    check("后台创建超级会员歌曲", created.get("code") == 200 and bool(song_id), "songId=%s" % song_id)
    api("POST", "/api/music/admin/songs/%s/submit" % song_id, None, admin_token)
    approved = api("POST", "/api/music/admin/songs/%s/approve" % song_id,
                   {"remark": "SVIP 冒烟测试"}, admin_token)
    check("超级会员歌曲审核发布", approved.get("code") == 200, approved.get("message"))

    for name, token, expected in (("普通用户", normal_token, True), ("普通 VIP", vip_token, True),
                                  ("超级 SVIP", svip_token, False)):
        play = api("POST", "/api/music/songs/%s/play" % song_id, token=token).get("data") or {}
        check("%s 播放超级会员歌曲 preview=%s" % (name, expected), play.get("preview") is expected,
              "preview=%s level=%s" % (play.get("preview"), play.get("songLevel")))

    vip_dl = api("POST", "/api/library/downloads/%s" % song_id, token=vip_token)
    check("普通 VIP 不能下载超级会员歌曲", vip_dl.get("code") == 403, vip_dl.get("message"))
    svip_dl = api("POST", "/api/library/downloads/%s" % song_id, token=svip_token)
    check("超级 SVIP 可以下载超级会员歌曲", svip_dl.get("code") == 200, svip_dl.get("message"))
    downloads = (api("GET", "/api/library/downloads", token=svip_token).get("data") or [])
    item = next((d for d in downloads if (d.get("song") or {}).get("id") == song_id), None)
    check("SVIP 离线有效期为 90 天", bool(item) and item.get("remainingDays", 0) >= 89,
          "remaining=%s" % (item or {}).get("remainingDays"))
    api("DELETE", "/api/library/downloads/%s" % song_id, token=svip_token)

    # ---------------------------------------------------------------- 过期回收
    svip_uid = sql("SELECT id FROM %s.t_user WHERE username='svip_member';" % DB).strip()
    sql("UPDATE %s.t_user SET vip_expire_time=DATE_SUB(NOW(), INTERVAL 1 DAY) WHERE id=%s;"
        % (DB, svip_uid))
    expired_play = api("POST", "/api/music/songs/%s/play" % song_id, token=svip_token).get("data") or {}
    check("SVIP 过期后超级会员歌只给试听", expired_play.get("preview") is True,
          "preview=%s" % expired_play.get("preview"))
    sql("UPDATE %s.t_user SET vip_expire_time=DATE_ADD(NOW(), INTERVAL 365 DAY) WHERE id=%s;"
        % (DB, svip_uid))

    # ---------------------------------------------------------------- 降级拦截
    downgrade = api("POST", "/api/user/vip/orders", {"planId": 101}, svip_token)
    check("SVIP 生效时购买普通 VIP 被拒", downgrade.get("code") == 4009, downgrade.get("message"))

    # ---------------------------------------------------------------- 升级折算
    reg = api("POST", "/api/auth/register", {
        "username": probe_username, "password": "svip123456",
        "nickname": "分级测试用户", "email": probe_username + "@demo.fm"
    })
    probe_token = (reg.get("data") or {}).get("token")
    check("创建升级测试账号", reg.get("code") == 200 and bool(probe_token), reg.get("message"))
    probe_uid = int(sql("SELECT id FROM %s.t_user WHERE username='%s';" % (DB, probe_username)) or 0)
    # 测试账号先设为剩余 2 天的普通 VIP
    sql("UPDATE %s.t_user SET vip_type='VIP', vip_expire_time=DATE_ADD(NOW(), INTERVAL 2 DAY) WHERE id=%s;"
        % (DB, probe_uid))
    before = api("GET", "/api/user/vip/status", token=probe_token).get("data") or {}
    check("升级前为普通 VIP 剩 2 天", before.get("level") == 1 and before.get("remainingDays") == 2,
          "level=%s remaining=%s" % (before.get("level"), before.get("remainingDays")))

    recharge = api("POST", "/api/user/wallet/recharge", {"coins": 4000, "method": "MOCK"}, token=probe_token)
    check("测试账号充值星币", recharge.get("code") == 200, recharge.get("message"))
    order = api("POST", "/api/user/vip/orders", {"planId": 202}, probe_token).get("data") or {}
    check("创建 SVIP 订单记录 tier", order.get("tier") == "SVIP", "tier=%s" % order.get("tier"))
    paid = api("POST", "/api/user/vip/orders/%s/pay?method=COIN" % order.get("id"), token=probe_token)
    after = (paid.get("data") or {}).get("vip") or {}
    check("升级后等级为 SVIP", after.get("level") == 2 and after.get("vipType") == "SVIP",
          "level=%s type=%s" % (after.get("level"), after.get("vipType")))
    check("升级后剩余天数 = 原 2 天 + 新购 30 天", after.get("remainingDays", 0) >= 32,
          "remaining=%s" % after.get("remainingDays"))
finally:
    if song_id:
        api("DELETE", "/api/music/admin/songs/%s" % song_id, token=admin_token)
    if probe_uid:
        sql("DELETE FROM %s.t_wallet_tx WHERE user_id=%s;" % (DB, probe_uid))
        sql("DELETE FROM %s.t_coin_order WHERE user_id=%s;" % (DB, probe_uid))
        sql("DELETE FROM %s.t_vip_order WHERE user_id=%s;" % (DB, probe_uid))
        sql("DELETE FROM %s.t_wallet WHERE user_id=%s;" % (DB, probe_uid))
        sql("DELETE FROM %s.t_user WHERE id=%s;" % (DB, probe_uid))
        print("  已清理临时账号 id=%s" % probe_uid)
    if song_id:
        left = sql("SELECT COUNT(*) FROM %s.t_play_download_record WHERE song_id=%s;" % (DB, song_id))
        print("  临时歌曲下载记录剩余：%s" % left)

print("\n结果：通过 %d 项，失败 %d 项" % (len(passed), len(failed)))
if failed:
    print("失败项：", failed)
    sys.exit(1)
