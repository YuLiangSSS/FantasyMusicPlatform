# -*- coding: utf-8 -*-
"""验证「音乐人提交审核 → 音频校验 + AI 自动审核并处置 → 平台只看记录和结果」流程

覆盖：
1. 音乐人创建草稿并提交审核：提交成功（不再由音乐人手动点 AI 审核、也不会被 AI 拦住）
2. 提交后自动生成 AI 审核记录（music_song_ai_audit），命中敏感词时为 VIOLATION
3. SAFE → 自动通过并发布上线；VIOLATION → 自动打回并通知音乐人违规原因；
   SUSPECT / SKIPPED → 保留待审核由管理员复核
4. 音频文件缺失 / 没有音频 / 格式不支持时不能通过：自动打回并通知音乐人，不生成 AI 记录
5. 管理员人工审核同样拦截无法播放的音频（不能通过、状态仍为待审核）
6. 后台曲库列表返回 aiAuditLevel / aiAuditReason，详情含 AI 审核历史
7. 删除歌曲时 AI 审核记录级联清理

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
VALID_AUDIO = "/audio/local-1.mp3"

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
print("提交审核 → 音频校验 + AI 自动审核处置 → 后台审核记录")
print("=" * 72)

artist = api("POST", "/api/auth/login", {"account": "artist_demo", "password": "artist123456"})
artist_token = (artist.get("data") or {}).get("token")
admin = api("POST", "/api/auth/login", {"account": "admin", "password": "admin123456"})
admin_token = (admin.get("data") or {}).get("token")
check("歌手 / 管理员登录", bool(artist_token) and bool(admin_token))

stamp = str(int(time.time()))[-6:]
safe_title = "自动审核-正常-" + stamp
bad_title = "自动审核-违规-" + stamp
broken_title = "自动审核-音频缺失-" + stamp
empty_title = "自动审核-无音频-" + stamp
admin_title = "自动审核-后台拦截-" + stamp
tracked_ids = []


def create(title, lyric, audio_url=VALID_AUDIO, token=None):
    body = {"title": title, "genre": "华语流行", "duration": 120, "songLevel": 0, "lyric": lyric}
    if audio_url is not None:
        body["audioUrl"] = audio_url
    return api("POST", "/api/music/creator/songs", body, token or artist_token)


def track(song_id):
    if song_id:
        tracked_ids.append(song_id)
    return song_id


try:
    if artist_token and admin_token:
        safe = create(safe_title, "[00:08.00]晚风把思念轻轻吹散")
        safe_id = track((safe.get("data") or {}).get("id"))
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
        bad_id = track((bad.get("data") or {}).get("id"))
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

        # 音频文件不存在 / 没有音频 / 格式不支持 → 不能通过，且不进入 AI 审核
        missing_url = "/uploads/creator/song/missing-%s.ogg" % stamp
        broken = create(broken_title, "[00:08.00]晚风把思念轻轻吹散", missing_url)
        broken_id = track((broken.get("data") or {}).get("id"))
        sub_broken = api("POST", "/api/music/creator/songs/%s/submit" % broken_id, None, artist_token)
        broken_data = sub_broken.get("data") or {}
        check("音频缺失提交仍返回成功", sub_broken.get("code") == 200, "code=%s" % sub_broken.get("code"))
        check("音频缺失不能通过审核", broken_data.get("reviewStatus") == "REJECTED",
              "review=%s" % broken_data.get("reviewStatus"))
        check("打回意见写明音频无法播放", "音频文件无法正常播放" in (broken_data.get("auditRemark") or ""),
              broken_data.get("auditRemark"))
        broken_audits = (api("GET", "/api/music/admin/songs/%s/ai-audits" % broken_id,
                             token=admin_token).get("data")) or []
        check("音频不可用时不再进入 AI 审核", len(broken_audits) == 0, "records=%d" % len(broken_audits))

        no_audio = create(empty_title, "[00:08.00]晚风把思念轻轻吹散", "")
        no_audio_id = track((no_audio.get("data") or {}).get("id"))
        sub_no = api("POST", "/api/music/creator/songs/%s/submit" % no_audio_id, None, artist_token)
        no_data = sub_no.get("data") or {}
        check("没有音频不能通过审核", no_data.get("reviewStatus") == "REJECTED",
              "review=%s remark=%s" % (no_data.get("reviewStatus"), no_data.get("auditRemark")))
        check("没有音频的打回意见明确", "没有音频文件" in (no_data.get("auditRemark") or ""),
              no_data.get("auditRemark"))

        notes = (api("GET", "/api/library/notifications?page=1&size=50", token=artist_token).get("data") or {})
        note = next((n for n in (notes.get("records") or []) if n.get("songId") == broken_id), None)
        check("音频不可用会通知音乐人", bool(note), "notes=%d" % len(notes.get("records") or []))
        if note:
            check("通知标题为作品审核未通过", note.get("title") == "作品审核未通过", note.get("title"))
            check("通知内容包含音频不可用原因", "音频文件无法正常播放" in (note.get("content") or ""),
                  (note.get("content") or "")[:70])

        # 管理员人工审核也不能放行损坏音频
        admin_song = api("POST", "/api/music/admin/songs", {
            "title": admin_title, "artistId": 1, "genre": "测试", "duration": 120,
            "songLevel": 0, "audioUrl": missing_url
        }, admin_token)
        admin_broken_id = track((admin_song.get("data") or {}).get("id"))
        check("后台创建损坏音频草稿", admin_song.get("code") == 200 and bool(admin_broken_id),
              "songId=%s" % admin_broken_id)
        api("POST", "/api/music/admin/songs/%s/submit" % admin_broken_id, None, admin_token)
        approve = api("POST", "/api/music/admin/songs/%s/approve" % admin_broken_id,
                      {"remark": "自动化测试"}, admin_token)
        check("后台审核拦截无法播放的音频", approve.get("code") != 200
              and "音频文件无法正常播放" in (approve.get("message") or ""),
              "code=%s msg=%s" % (approve.get("code"), (approve.get("message") or "")[:60]))
        admin_detail = (api("GET", "/api/music/admin/songs/%s" % admin_broken_id,
                            token=admin_token).get("data") or {}).get("song") or {}
        check("拦截后歌曲仍是待审核", admin_detail.get("reviewStatus") == "PENDING",
              "review=%s" % admin_detail.get("reviewStatus"))

        # 删除歌曲 → AI 记录级联清理
        api("DELETE", "/api/music/creator/songs/%s" % bad_id, None, artist_token)
        left = sql("SELECT COUNT(*) FROM %s.music_song_ai_audit WHERE song_id=%s;" % (DB, bad_id))
        check("删除歌曲后 AI 审核记录被清理", left.strip() == "0", "rows=%s" % left)
finally:
    for song_id in tracked_ids:
        api("DELETE", "/api/music/creator/songs/%s" % song_id, None, artist_token)
        api("DELETE", "/api/music/admin/songs/%s" % song_id, None, admin_token)
    for song_id in tracked_ids:
        sql("DELETE FROM %s.t_notification WHERE song_id=%s;" % (DB, song_id))
    if tracked_ids:
        left = sql("SELECT COUNT(*) FROM %s.music_song_ai_audit WHERE song_id IN (%s);"
                   % (DB, ",".join(str(i) for i in tracked_ids)))
        print("  清理测试歌曲后 AI 记录剩余：%s" % left)

print("\n结果：通过 %d 项，失败 %d 项" % (len(passed), len(failed)))
if failed:
    print("失败项：", failed)
    sys.exit(1)
