# -*- coding: utf-8 -*-
"""验证「音乐人提交审核 → AI 自动审核并处置 → 平台只看记录和结果」流程

覆盖：
1. 音乐人创建草稿并提交审核：提交成功（不再由音乐人手动点 AI 审核、也不会被 AI 拦住）
2. 提交后自动生成 AI 审核记录（music_song_ai_audit），命中敏感词时为 VIOLATION
3. SAFE → 自动通过并发布上线；VIOLATION → 自动打回并通知音乐人违规原因；
   SUSPECT / SKIPPED → 保留待审核由管理员复核
4. 后台曲库列表返回 aiAuditLevel / aiAuditReason，详情含 AI 审核历史
5. 删除歌曲时 AI 审核记录级联清理

脚本自清理：删除测试歌曲（记录随之清理）和测试通知。
"""
import json
import subprocess
import sys
import time
import urllib.error
import urllib.parse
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
    data = json.dumps(body).encode() if body is not None else None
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
            return {"code": e.code, "message": raw[:120]}


def sql(statement):
    proc = subprocess.run(
        ("docker", "exec", MYSQL_CONTAINER, "mysql", "-uroot", "-p" + MYSQL_PASSWORD, "-N", "-e", statement),
        capture_output=True, text=True, encoding="utf-8"
    )
    return proc.stdout.strip()


print("=" * 72)
print("提交审核 → AI 自动审核处置 → 后台审核记录")
print("=" * 72)

artist = api("POST", "/api/auth/login", {"account": "artist_demo", "password": "artist123456"})
artist_token = (artist.get("data") or {}).get("token")
admin = api("POST", "/api/auth/login", {"account": "admin", "password": "admin123456"})
admin_token = (admin.get("data") or {}).get("token")
check("歌手 / 管理员登录", bool(artist_token) and bool(admin_token))

stamp = str(int(time.time()))[-6:]
safe_title = "自动审核-正常-" + stamp
bad_title = "自动审核-违规-" + stamp
safe_id = bad_id = bad_song_id = None


def create(title, lyric):
    body = {"title": title, "genre": "华语流行", "duration": 120, "songLevel": 0, "lyric": lyric}
    return api("POST", "/api/music/creator/songs", body, artist_token)


try:
    if artist_token and admin_token:
        safe = create(safe_title, "[00:08.00]晚风把思念轻轻吹散")
        safe_id = (safe.get("data") or {}).get("id")
        check("创建正常歌曲草稿", safe.get("code") == 200 and bool(safe_id), "songId=%s" % safe_id)

        sub = api("POST", "/api/music/creator/songs/%s/submit" % safe_id, None, artist_token)
        check("提交审核成功（音乐人无需手动点 AI 审核）", sub.get("code") == 200,
              "code=%s msg=%s" % (sub.get("code"), (sub.get("message") or "")[:40]))

        audits = (api("GET", "/api/music/admin/songs/%s/ai-audits" % safe_id, token=admin_token).get("data")) or []
        check("提交后自动生成 AI 审核记录", len(audits) >= 1, "records=%d" % len(audits))
        first = audits[0] if audits else {}
        level = first.get("level")
        check("AI 记录包含等级与依据", bool(level) and bool(first.get("source")),
              "level=%s source=%s model=%s" % (level, first.get("source"), first.get("model")))

        # AI 结果决定提交后的状态：SAFE 自动发布、VIOLATION 自动打回、其余转人工
        submitted = sub.get("data") or {}
        review, publish = submitted.get("reviewStatus"), submitted.get("publishStatus")
        if level == "SAFE":
            check("SAFE 自动通过并发布上线", review == "APPROVED" and publish == "PUBLISHED",
                  "review=%s publish=%s" % (review, publish))
        elif level == "VIOLATION":
            check("VIOLATION 自动打回", review == "REJECTED", "review=%s" % review)
        else:
            check("SUSPECT/SKIPPED 保留待审核转人工", review == "PENDING",
                  "level=%s review=%s" % (level, review))

        listing = (api("GET", "/api/music/admin/songs?keyword=%s" % urllib.parse.quote(safe_title),
                       token=admin_token).get("data")) or {}
        row = (listing.get("records") or [{}])[0]
        check("后台列表带最新 AI 审核结果", row.get("aiAuditLevel") == level,
              "list=%s / record=%s" % (row.get("aiAuditLevel"), level))

        detail = (api("GET", "/api/music/admin/songs/%s" % safe_id, token=admin_token).get("data")) or {}
        check("后台歌曲详情含 AI 审核历史", len(detail.get("aiAudits") or []) == len(audits),
              "detail=%d" % len(detail.get("aiAudits") or []))

        # 违规歌词：提交成功，但 AI 判定 VIOLATION → 自动打回并通知音乐人
        bad = create(bad_title, "[00:08.00]今晚一起去赌博")
        bad_id = (bad.get("data") or {}).get("id")
        bad_song_id = bad_id
        sub_bad = api("POST", "/api/music/creator/songs/%s/submit" % bad_id, None, artist_token)
        check("违规歌曲提交接口仍返回成功", sub_bad.get("code") == 200, "code=%s" % sub_bad.get("code"))
        rejected = sub_bad.get("data") or {}
        check("违规歌曲被自动打回", rejected.get("reviewStatus") == "REJECTED",
              "review=%s" % rejected.get("reviewStatus"))
        check("打回意见写明 AI 审核未通过", "AI 审核未通过" in (rejected.get("auditRemark") or ""),
              rejected.get("auditRemark"))

        bad_audits = (api("GET", "/api/music/admin/songs/%s/ai-audits" % bad_id, token=admin_token).get("data")) or []
        bad_first = bad_audits[0] if bad_audits else {}
        check("违规歌词自动记录为 VIOLATION", bad_first.get("level") == "VIOLATION",
              "level=%s hit=%s" % (bad_first.get("level"), bad_first.get("hitWord")))
        check("违规记录带命中词", bad_first.get("hitWord") == "赌博", bad_first.get("hitWord"))

        notes = (api("GET", "/api/library/notifications?page=1&size=50", token=artist_token).get("data") or {})
        note = next((n for n in (notes.get("records") or []) if n.get("songId") == bad_id), None)
        check("违规打回后给音乐人发送通知", bool(note), "notes=%d" % len(notes.get("records") or []))
        if note:
            check("通知标题为作品审核未通过", note.get("title") == "作品审核未通过", note.get("title"))
            check("通知内容包含违规原因 / 命中词", "赌博" in (note.get("content") or ""),
                  (note.get("content") or "")[:60])

        # 删除歌曲 → 记录级联清理
        api("DELETE", "/api/music/creator/songs/%s" % bad_id, None, artist_token)
        left = sql("SELECT COUNT(*) FROM %s.music_song_ai_audit WHERE song_id=%s;" % (DB, bad_id))
        check("删除歌曲后 AI 审核记录被清理", left.strip() == "0", "rows=%s" % left)
        bad_id = None
finally:
    for song_id in (safe_id, bad_id):
        if song_id:
            api("DELETE", "/api/music/creator/songs/%s" % song_id, None, artist_token)
    for song_id in (safe_id, bad_song_id):
        if song_id:
            sql("DELETE FROM %s.t_notification WHERE song_id=%s;" % (DB, song_id))
    if safe_id:
        left = sql("SELECT COUNT(*) FROM %s.music_song_ai_audit WHERE song_id=%s;" % (DB, safe_id))
        print("  清理正常歌曲后 AI 记录剩余：%s" % left)

print("\n结果：通过 %d 项，失败 %d 项" % (len(passed), len(failed)))
if failed:
    print("失败项：", failed)
    sys.exit(1)
