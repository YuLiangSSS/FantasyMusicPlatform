# -*- coding: utf-8 -*-
"""
广告投放 + 看广告免费听 冒烟测试（SRS ADM-05 / VIP-05）。

覆盖：
1. 后台广告 CRUD：新建（启用）、编辑、停用/启用、删除、非管理员越权被拒
2. 取广告：启用时能取到，停用后取不到
3. 解锁校验：观看 <15 秒被拒；同歌每天最多 3 次
4. 解锁后播放收费单曲 → preview=false 且 adUnlocked=true；解锁过期后恢复试听
5. 解锁状态查询接口

脚本自清理：删除测试广告、解锁记录、测试歌曲与钱包流水，恢复角色与余额。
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
    print("== 0. 登录 ==")
    user_token, user = login("fantasy", "fantasy123")
    admin_token, admin = login("admin", "admin123456")
    check("用户登录", bool(user_token))
    check("管理员登录", bool(admin_token))
    if not user_token or not admin_token:
        return 1
    uid = user.get("id")
    marker = str(int(time.time()))
    ad_id = None
    song_id = None
    before_balance = sql("SELECT balance FROM %s.t_wallet WHERE user_id=%s;" % (DB, uid)) or "0"

    try:
        print("== 1. 后台广告 CRUD ==")
        r = api("POST", "/music/admin/ads", admin_token, {
            "title": "广告测试" + marker, "advertiser": "测试广告主",
            "coverUrl": "/covers/c01.svg", "linkUrl": "https://example.com",
            "durationSeconds": 15, "weight": 2, "status": "ENABLED"
        })
        ad_id = (r.get("data") or {}).get("id")
        check("新建广告", r.get("code") == 200 and ad_id, "adId=%s" % ad_id)

        r = api("PUT", "/music/admin/ads/%s" % ad_id, admin_token, {
            "title": "广告测试" + marker + "改", "durationSeconds": 15, "weight": 3, "status": "ENABLED"
        })
        check("编辑广告", r.get("code") == 200 and "改" in ((r.get("data") or {}).get("title") or ""))

        r = api("GET", "/music/admin/ads?page=1&size=20", admin_token)
        ads = (r.get("data") or {}).get("records") or []
        check("后台列表包含该广告", any(int(a.get("id")) == int(ad_id) for a in ads))

        r = api("GET", "/music/admin/ads?page=1&size=20", user_token)
        check("普通用户不能管理广告", r.get("code") == 403, r.get("message"))

        print("== 2. 取广告与停用 ==")
        r = api("GET", "/music/ads/next")
        ad = r.get("data") or {}
        check("未登录也能取到启用广告", r.get("code") == 200 and ad.get("id"), ad.get("title"))
        check("广告带最少观看秒数", ad.get("minWatchSeconds") == 15, ad.get("minWatchSeconds"))

        api("POST", "/music/admin/ads/%s/status?status=DISABLED" % ad_id, admin_token)
        sql("UPDATE %s.t_ad_material SET status='DISABLED' WHERE id<>%s;" % (DB, ad_id))
        r = api("GET", "/music/ads/next")
        check("全部停用时取不到广告", r.get("data") is None, r.get("data"))
        sql("UPDATE %s.t_ad_material SET status='ENABLED' WHERE id<>%s;" % (DB, ad_id))
        api("POST", "/music/admin/ads/%s/status?status=ENABLED" % ad_id, admin_token)

        print("== 3. 收费单曲与解锁 ==")
        r = api("POST", "/music/admin/songs", admin_token, {
            "title": "广告解锁测试曲" + marker, "artistId": 1, "genre": "测试",
            "duration": 90, "songLevel": 3, "priceCoin": 100, "audioUrl": "/audio/local-1.mp3"
        })
        song_id = (r.get("data") or {}).get("id")
        check("创建收费单曲", r.get("code") == 200 and song_id, "songId=%s" % song_id)
        api("POST", "/music/admin/songs/%s/submit" % song_id, admin_token)
        api("POST", "/music/admin/songs/%s/approve" % song_id, admin_token, {"remark": "ad test"})
        api("POST", "/music/admin/songs/%s/publish" % song_id, admin_token)

        r = api("POST", "/music/songs/%s/play" % song_id, user_token)
        check("未解锁时只能试听", (r.get("data") or {}).get("preview") is True)

        r = api("POST", "/music/ads/unlock", user_token, {"songId": song_id, "adId": ad_id, "watchedSeconds": 5})
        check("观看不足 15 秒被拒", r.get("code") == 400, r.get("message"))

        r = api("POST", "/music/ads/unlock", user_token, {"songId": song_id, "adId": ad_id, "watchedSeconds": 20})
        check("观看满 15 秒解锁成功", r.get("code") == 200 and (r.get("data") or {}).get("unlockedUntil"), r.get("message"))

        r = api("GET", "/music/ads/unlocked?songId=%s" % song_id, user_token)
        check("解锁状态可查询", (r.get("data") or {}).get("unlocked") is True)

        r = api("POST", "/music/songs/%s/play" % song_id, user_token)
        play = r.get("data") or {}
        check("解锁后可完整播放", play.get("preview") is False and play.get("adUnlocked") is True,
              "preview=%s adUnlocked=%s" % (play.get("preview"), play.get("adUnlocked")))

        # 同歌每天最多 3 次：已用 1 次，再解锁 2 次后第 4 次应被拒
        for i in range(2):
            api("POST", "/music/ads/unlock", user_token, {"songId": song_id, "adId": ad_id, "watchedSeconds": 20})
        r = api("POST", "/music/ads/unlock", user_token, {"songId": song_id, "adId": ad_id, "watchedSeconds": 20})
        check("每日 3 次上限生效", r.get("code") == 400, r.get("message"))

        # 解锁过期后恢复试听
        sql("UPDATE %s.t_ad_view_record SET unlock_expire_time = NOW() - INTERVAL 1 MINUTE WHERE user_id=%s AND song_id=%s;"
            % (DB, uid, song_id))
        r = api("POST", "/music/songs/%s/play" % song_id, user_token)
        play = r.get("data") or {}
        check("解锁过期后恢复试听", play.get("preview") is True and play.get("adUnlocked") is False,
              "preview=%s adUnlocked=%s" % (play.get("preview"), play.get("adUnlocked")))

        print("== 4. 删除广告 ==")
        r = api("DELETE", "/music/admin/ads/%s" % ad_id, admin_token)
        check("删除广告", r.get("code") == 200, r.get("message"))
        left = sql("SELECT COUNT(*) FROM %s.t_ad_material WHERE id=%s;" % (DB, ad_id))
        check("广告已从库中删除", left.strip() == "0")
        ad_id = None

    finally:
        print("== 5. 清理 ==")
        if ad_id:
            sql("DELETE FROM %s.t_ad_material WHERE id=%s;" % (DB, ad_id))
        sql("DELETE FROM %s.t_ad_view_record WHERE user_id=%s;" % (DB, uid))
        if song_id:
            # 先走后台删除接口，连同 Redis 读模型一起清掉；再兜底删数据库残留
            api("DELETE", "/music/admin/songs/%s" % song_id, admin_token)
            sql("DELETE FROM %s.music_song_tag WHERE song_id=%s;" % (DB, song_id))
            sql("DELETE FROM %s.music_lyric WHERE song_id=%s;" % (DB, song_id))
            sql("DELETE FROM %s.music_song_audit WHERE song_id=%s;" % (DB, song_id))
            sql("DELETE FROM %s.music_song WHERE id=%s;" % (DB, song_id))
        sql("UPDATE %s.t_wallet SET balance=%s WHERE user_id=%s;" % (DB, uid, before_balance))
        print("  已删除测试广告 / 解锁记录 / 测试歌曲")

    print("\n结果：通过 %d 项，失败 %d 项" % (passed, failed))
    return 0 if failed == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
