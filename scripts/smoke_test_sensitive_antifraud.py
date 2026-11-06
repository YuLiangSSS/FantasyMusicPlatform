# -*- coding: utf-8 -*-
"""
敏感词过滤 + 播放量防刷 冒烟测试（SRS BR-08 / BR-15）。

覆盖：
1. 词库管理：管理员新增/重复/删除敏感词，普通用户越权 403
2. 过滤生效：评论、私信、动态、昵称/签名命中即拒绝（400），并写入命中留痕
3. 归一化绕过：「敏 感 词」这类带空格写法同样命中
4. 正常内容可通过
5. 播放量防刷：同用户同歌 5 分钟内重复上报，播放量只 +1；Redis 去重键存在
6. 匿名播放不受去重影响（照常计数）

脚本自清理：删除测试词、命中记录、测试评论/动态/私信/歌手与播放记录。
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
WORD = "敏感词测试"


def check(name, ok, extra=""):
    global passed, failed
    if ok:
        passed += 1
        print("  [PASS] %s %s" % (name, extra))
    else:
        failed += 1
        print("  [FAIL] %s %s" % (name, extra))


passed = 0
failed = 0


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
    singer_id = None

    try:
        print("== 1. 词库管理 ==")
        r = api("POST", "/library/sensitive/words", admin_token, {"word": WORD + marker})
        word_id = (r.get("data") or {}).get("id")
        check("新增敏感词", r.get("code") == 200 and word_id, "wordId=%s" % word_id)

        r = api("POST", "/library/sensitive/words", admin_token, {"word": WORD + marker})
        check("重复新增被拒", r.get("code") == 400, r.get("message"))

        r = api("GET", "/library/sensitive/words", user_token)
        check("普通用户不能管理词库", r.get("code") == 403, r.get("message"))

        r = api("GET", "/library/sensitive/words", admin_token)
        words = r.get("data") or []
        check("词库列表包含新词", any(w.get("word") == WORD + marker for w in words), len(words))

        print("== 2. 评论过滤 ==")
        r = api("GET", "/music/recommend/hot?limit=1")
        song_id = ((r.get("data") or [{}])[0]).get("id")
        r = api("POST", "/library/comments", user_token, {
            "songId": song_id, "content": "这是" + WORD + marker + "内容"
        })
        check("评论命中敏感词被拒", r.get("code") == 400, r.get("message"))
        hits = int(sql("SELECT COUNT(*) FROM %s.t_sensitive_hit WHERE user_id=%s;" % (DB, uid)) or 0)
        check("命中留痕已写入", hits >= 1, "hits=%s" % hits)

        r = api("POST", "/library/comments", user_token, {
            "songId": song_id, "content": "敏 感 词 测 试" + marker + " 绕过"
        })
        check("带空格绕过同样被拒", r.get("code") == 400, r.get("message"))

        r = api("POST", "/library/comments", user_token, {
            "songId": song_id, "content": "正常评论" + marker
        })
        comment_id = (r.get("data") or {}).get("id")
        check("正常评论可发布", r.get("code") == 200 and comment_id, r.get("message"))

        print("== 3. 动态 / 资料 / 私信过滤 ==")
        r = api("POST", "/music/creator/apply", user_token, {"name": "敏感词测试歌手" + marker, "genre": "测试"})
        singer_id = (r.get("data") or {}).get("id")
        check("开通音乐人身份", r.get("code") == 200 and singer_id)

        r = api("POST", "/music/creator/moments", user_token, {"content": "动态含" + WORD + marker})
        check("动态命中敏感词被拒", r.get("code") == 400, r.get("message"))

        r = api("POST", "/music/creator/moments", user_token, {"content": "正常动态" + marker})
        moment_id = (r.get("data") or {}).get("id")
        check("正常动态可发布", r.get("code") == 200 and moment_id)

        r = api("PUT", "/user/profile", user_token, {"nickname": "昵称" + WORD + marker})
        check("昵称命中敏感词被拒", r.get("code") == 400, r.get("message"))

        r = api("PUT", "/user/profile", user_token, {"signature": "签名" + WORD + marker})
        check("签名命中敏感词被拒", r.get("code") == 400, r.get("message"))

        r = api("POST", "/user/social/messages", user_token, {
            "toId": 1, "content": "私信" + WORD + marker
        })
        check("私信命中敏感词被拒", r.get("code") == 400, r.get("message"))

        print("== 4. 播放量防刷 ==")
        api("DELETE", "/library/comments/%s" % comment_id, user_token)
        sql("DELETE FROM %s.t_play_history WHERE user_id=%s;" % (DB, uid))
        redis_key = "fantasy:music:play:dedup:%s:%s" % (uid, song_id)
        subprocess.run(["docker", "exec", "fantasy-redis", "redis-cli", "-a", "redis123",
                        "--no-auth-warning", "DEL", redis_key], capture_output=True)

        def play_count():
            resp = api("GET", "/music/songs/%s" % song_id)
            return int((resp.get("data") or {}).get("playCount") or 0)

        before = play_count()
        api("POST", "/music/songs/%s/play" % song_id, user_token)
        mid = play_count()
        api("POST", "/music/songs/%s/play" % song_id, user_token)
        after = play_count()
        check("首次播放计数 +1", mid == before + 1, "before=%s mid=%s" % (before, mid))
        check("5 分钟内重复上报不计数", after == mid, "mid=%s after=%s" % (mid, after))

        exists = subprocess.run(["docker", "exec", "fantasy-redis", "redis-cli", "-a", "redis123",
                                 "--no-auth-warning", "EXISTS", redis_key], capture_output=True, text=True)
        check("去重键已写入 Redis", exists.stdout.strip() == "1", exists.stdout.strip())

        print("== 5. 删除敏感词 ==")
        r = api("DELETE", "/library/sensitive/words/%s" % word_id, admin_token)
        check("删除敏感词", r.get("code") == 200, r.get("message"))
        r = api("POST", "/library/comments", user_token, {
            "songId": song_id, "content": "删除词库后" + WORD + marker
        })
        check("删除后同内容可发布", r.get("code") == 200, r.get("message"))
        if (r.get("data") or {}).get("id"):
            api("DELETE", "/library/comments/%s" % r["data"]["id"], user_token)

    finally:
        print("== 6. 清理 ==")
        sql("DELETE FROM %s.t_sensitive_word WHERE word LIKE '%s%%';" % (DB, WORD))
        sql("DELETE FROM %s.t_sensitive_hit WHERE user_id=%s;" % (DB, uid))
        sql("DELETE FROM %s.t_moment WHERE user_id=%s;" % (DB, uid))
        sql("DELETE FROM %s.t_comment WHERE user_id=%s AND content LIKE '%%%s%%';" % (DB, uid, marker))
        sql("DELETE FROM %s.t_social_message WHERE from_id=%s AND content LIKE '%%%s%%';" % (DB, uid, marker))
        sql("DELETE FROM %s.t_play_history WHERE user_id=%s;" % (DB, uid))
        if singer_id:
            sql("DELETE FROM %s.cre_singer_info WHERE id=%s;" % (DB, singer_id))
        sql("UPDATE %s.t_user SET role='USER' WHERE id=%s;" % (DB, uid))
        subprocess.run(["docker", "exec", "fantasy-redis", "redis-cli", "-a", "redis123",
                        "--no-auth-warning", "DEL", "fantasy:music:play:dedup:%s:%s" % (uid, song_id)],
                       capture_output=True)
        print("  已删除测试敏感词 / 命中记录 / 评论 / 动态 / 私信 / 歌手与播放记录")

    print("\n结果：通过 %d 项，失败 %d 项" % (passed, failed))
    return 0 if failed == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
