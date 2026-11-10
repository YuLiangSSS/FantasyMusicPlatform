# -*- coding: utf-8 -*-
"""创建/准备本轮演示账号与论坛演示数据（幂等，可重复执行）

新增四个账号：
- 普通演示账号：fantasy / fantasy123（登录页有提示，由其它初始化流程创建时本脚本只兜底）
- VIP 账号（2 天普通 VIP）：vip_member / vip123456
- SVIP 账号（365 天超级会员）：svip_member / svip123456
- 内测账号（role=TESTER，个人主页最下方有「VIP 续费测试」按钮，可免费任意续费、可模拟过期）：
  internal_test / test123456
- 管理员账号（role=ADMIN，可访问申诉管理 /admin/appeals 与用户管理 /admin/users）：
  admin / admin123456
- 歌手演示账号（role=ARTIST，自动开通音乐人身份，可进创作者中心发布/管理作品）：
  artist_demo / artist123456

说明：
- 账号通过网关的注册接口创建（密码 BCrypt 由后端生成）；
- VIP 状态与 TESTER / ADMIN / ARTIST 角色通过 MySQL 直接写入，写入方式自动适配：
  * 本地开发：`docker exec fantasy-mysql mysql ...`
  * 原生部署（Linux 服务器，MySQL 由 apt 安装）：`mysql -uroot ...`
  也可用环境变量覆盖：FANTASY_MYSQL_CMD（自定义命令前缀）、FANTASY_MYSQL_PASSWORD；
- 歌手账号的歌手资料通过创作者中心「开通音乐人身份」接口创建（cre_singer_info.user_id 指向该账号），
  已有歌手资料时自动跳过，可重复执行；
- 网关地址可用 FANTASY_API 覆盖（默认 http://127.0.0.1:8080）；
- 重复执行会把 VIP 账号的到期时间刷新为「当前时间 + 2 天」，方便重新演示；
- `--with-forum-demo`（默认开启）会以两个账号发布少量歌曲乐评/楼中楼/点赞，方便展示论坛；
- 部分演示账密会展示在登录页下方的提示条中。
"""
import argparse
import json
import os
import shlex
import shutil
import subprocess
import sys
import time
import urllib.error
import urllib.request

BASE = os.environ.get("FANTASY_API", "http://127.0.0.1:8080")
MYSQL_CONTAINER = os.environ.get("FANTASY_MYSQL_CONTAINER", "fantasy-mysql")
MYSQL_ROOT_PASSWORD = os.environ.get("FANTASY_MYSQL_PASSWORD", "Fantasy@2026")
MYSQL_CMD = os.environ.get("FANTASY_MYSQL_CMD", "")
DB_NAME = "fantasy_music"

VIP_USER = {
    "username": "vip_member",
    "password": "vip123456",
    "nickname": "星河 VIP",
    "email": "vip_member@demo.fm",
    "vip_days": 2,
    "vip_type": "VIP",
    "role": "USER",
}
SVIP_USER = {
    "username": "svip_member",
    "password": "svip123456",
    "nickname": "极光 SVIP",
    "email": "svip_member@demo.fm",
    "vip_days": 365,
    "vip_type": "SVIP",
    "role": "USER",
}
TEST_USER = {
    "username": "internal_test",
    "password": "test123456",
    "nickname": "幻乐内测员",
    "email": "internal_test@demo.fm",
    "vip_days": 365,
    "vip_type": "VIP",
    "role": "TESTER",
}
ADMIN_USER = {
    "username": "admin",
    "password": "admin123456",
    "nickname": "平台管理员",
    "email": "admin@demo.fm",
    "vip_days": 0,
    "vip_type": "VIP",
    "role": "ADMIN",
    "vip": False,
}
# 歌手演示账号：歌手本质是用户，只是多一个音乐人身份（ARTIST + cre_singer_info 资料）
ARTIST_USER = {
    "username": "artist_demo",
    "password": "artist123456",
    "nickname": "拾光旅人",
    "email": "artist_demo@demo.fm",
    "vip_days": 0,
    "role": "ARTIST",
    "vip": False,
    "reset_vip": True,
    "singer": {
        "name": "拾光旅人",
        "region": "上海",
        "genre": "华语流行",
        "bio": "幻乐演示歌手：把城市的光收进歌里，用声音记录傍晚到凌晨。",
        "avatarUrl": "/avatars/a20.svg",
        "coverUrl": "/covers/c20.svg",
    },
}

sys.stdout.reconfigure(encoding="utf-8")


def call(method, path, body=None, token=None, expect_ok=True):
    data = json.dumps(body).encode("utf-8") if body is not None else None
    req = urllib.request.Request(BASE + path, data=data, method=method)
    req.add_header("Content-Type", "application/json")
    if token:
        req.add_header("Authorization", "Bearer " + token)
    try:
        with urllib.request.urlopen(req, timeout=15) as resp:
            payload = json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        try:
            payload = json.loads(e.read().decode("utf-8"))
        except Exception:
            payload = {"code": e.code, "message": "HTTP %s" % e.code}
    if expect_ok and payload.get("code") != 200:
        raise RuntimeError("%s %s -> %s" % (method, path, payload))
    return payload


def _mysql_prefix():
    """返回 mysql 客户端命令前缀（到 -e 为止），自动适配 Docker / 原生部署。"""
    if MYSQL_CMD:
        return shlex.split(MYSQL_CMD) + ["-e"]
    # 优先 Docker 容器（本地开发环境）
    if shutil.which("docker"):
        probe = subprocess.run(
            ["docker", "ps", "--filter", "name=%s" % MYSQL_CONTAINER, "--format", "{{.Names}}"],
            capture_output=True, text=True,
        )
        if MYSQL_CONTAINER in (probe.stdout or ""):
            return ["docker", "exec", MYSQL_CONTAINER, "mysql",
                    "-uroot", "-p" + MYSQL_ROOT_PASSWORD, "-N", "-e"]
    # 回退原生 MySQL（apt 安装的服务器）
    if shutil.which("mysql"):
        return ["mysql", "-uroot", "-N", "-e"]
    raise RuntimeError(
        "找不到可用的 MySQL 客户端：本地请启动 fantasy-mysql 容器，"
        "或在服务器上安装 mysql-client，或用 FANTASY_MYSQL_CMD 指定命令"
    )


def mysql_exec(sql):
    cmd = _mysql_prefix() + [sql]
    proc = subprocess.run(cmd, capture_output=True, text=True, encoding="utf-8", errors="replace")
    if proc.returncode != 0:
        raise RuntimeError("MySQL 执行失败: %s\n%s" % (sql, proc.stderr.strip()))
    return proc.stdout.strip()


def login(username, password):
    try:
        payload = call("POST", "/api/auth/login", {"account": username, "password": password})
        return payload["data"]
    except RuntimeError:
        return None


def ensure_account(cfg):
    """注册账号（已存在则登录），返回登录 token。"""
    session = login(cfg["username"], cfg["password"])
    if session:
        print("  账号已存在：%-14s（登录成功）" % cfg["username"])
        return session["token"], False

    reg = call("POST", "/api/auth/register", {
        "username": cfg["username"],
        "password": cfg["password"],
        "nickname": cfg["nickname"],
        "email": cfg["email"],
    })
    print("  已注册账号：%-14s" % cfg["username"])
    return reg["data"]["token"], True


def apply_db_state(cfg):
    if cfg.get("vip", True):
        sql = (
            "UPDATE `{db}`.`t_user` SET `vip_type`='{vip_type}', "
            "`vip_expire_time`=DATE_ADD(NOW(), INTERVAL {days} DAY), `role`='{role}' "
            "WHERE `username`='{name}';"
        ).format(db=DB_NAME, vip_type=cfg.get("vip_type", "VIP"),
                 days=cfg["vip_days"], role=cfg["role"], name=cfg["username"])
    else:
        # 非 VIP 账号（如管理员）：只写角色，不动 VIP 字段
        sql = (
            "UPDATE `{db}`.`t_user` SET `role`='{role}' "
            "WHERE `username`='{name}';"
        ).format(db=DB_NAME, role=cfg["role"], name=cfg["username"])
    mysql_exec(sql)
    if cfg.get("reset_vip"):
        # 注册接口会送 3 天体验卡：歌手演示账号固定为普通用户，避免演示状态漂移
        mysql_exec(
            "UPDATE `{db}`.`t_user` SET `vip_type`='NORMAL', `vip_expire_time`=NULL "
            "WHERE `username`='{name}';".format(db=DB_NAME, name=cfg["username"])
        )
    row = mysql_exec(
        "SELECT `id`,`username`,`role`,`vip_type`,DATE_FORMAT(`vip_expire_time`,'%Y-%m-%d %H:%i:%s') "
        "FROM `{db}`.`t_user` WHERE `username`='{name}';".format(db=DB_NAME, name=cfg["username"])
    )
    print("  数据库状态：%s" % row)


def ensure_artist_profile(cfg, token):
    """开通歌手身份（幂等）：已有歌手资料时跳过，否则调创作者中心「开通音乐人身份」。

    歌手就是平台用户：开通会在 cre_singer_info 建一条 user_id = 当前账号 的资料，
    并把 t_user.role 升级为 ARTIST（apply 内部会调 user-service 升级角色）。
    """
    singer = cfg.get("singer")
    if not singer:
        return
    dashboard = call("GET", "/api/music/creator/dashboard", token=token)
    if (dashboard.get("data") or {}).get("enrolled"):
        print("  歌手身份已存在：%s（跳过开通）" % singer["name"])
        return
    payload = call("POST", "/api/music/creator/apply", singer, token=token)
    data = payload.get("data") or {}
    print("  已开通歌手身份：%s（singerId=%s）" % (data.get("name"), data.get("id")))


def ensure_vip_accounts():
    result = {}
    for cfg in (VIP_USER, SVIP_USER, TEST_USER, ADMIN_USER, ARTIST_USER):
        print("\n>> 准备账号 %s" % cfg["username"])
        token, created = ensure_account(cfg)
        apply_db_state(cfg)
        if cfg.get("singer"):
            ensure_artist_profile(cfg, token)
        result[cfg["username"]] = token
    return result


def normalize_plain_demo_account():
    """把 fantasy 复位成「普通账号」。

    注册接口会给新用户送 3 天体验卡（EXPERIENCE），而 seed_demo_data.py 是用注册接口建 fantasy 的，
    所以刚重置完的库里 fantasy 会带一个生效中的体验 VIP，导致演示状态和
    smoke_test_vip_comment.py 的「普通账号未开通 VIP」断言不一致。这里只在它是体验卡时复位，
    已经手动开通正式 VIP 的账号不受影响。
    """
    mysql_exec(
        "UPDATE `{db}`.`t_user` SET `vip_type`='NORMAL', `vip_expire_time`=NULL "
        "WHERE `username`='fantasy' AND `vip_type`='EXPERIENCE';".format(db=DB_NAME)
    )
    row = mysql_exec(
        "SELECT `username`,`vip_type` FROM `{db}`.`t_user` WHERE `username`='fantasy';".format(db=DB_NAME)
    )
    print("  普通账号 fantasy 的 VIP 状态：%s" % (row or "账号不存在，跳过"))


def seed_forum_demo(tokens):
    """以两个演示账号发布少量歌曲论坛内容（幂等：先检查是否已有本人评论）。"""
    print("\n>> 准备歌曲论坛演示数据")
    comments = [
        (VIP_USER["username"], 1, "凌晨两点听这首歌，像是把整片星海装进了耳机。"),
        (TEST_USER["username"], 1, "同感，副歌一进来鸡皮疙瘩都起来了。"),
        (VIP_USER["username"], 3, "通勤路上循环了一整周，低音一响整个世界都安静了。"),
        (TEST_USER["username"], 65, "本地珍藏版本的音质更透，推荐戴耳机听。"),
    ]
    posted = {}
    for username, song_id, content in comments:
        token = tokens[username]
        listing = call("GET", "/api/library/comments?songId=%d&page=1&size=50" % song_id, token=token)
        data = listing.get("data") or {}
        records = data.get("records") or []
        mine_exists = any(
            c.get("userId") and c.get("mine") and c.get("content", "").startswith(content[:6])
            for c in records
        )
        if mine_exists:
            print("  [跳过] %s 已评论过歌曲 %d" % (username, song_id))
            continue
        created = call("POST", "/api/library/comments", {
            "songId": song_id, "content": content,
        }, token=token)
        comment = created.get("data") or {}
        posted[(username, song_id)] = comment
        print("  [发布] %s -> 歌曲 %d：%s" % (username, song_id, content[:18] + "…"))
        time.sleep(0.3)

    # 楼中楼 + 点赞：内测账号回复 VIP 账号在歌曲 1 的评论
    vip_root = posted.get((VIP_USER["username"], 1))
    if vip_root and vip_root.get("userId"):
        call("POST", "/api/library/comments", {
            "songId": 1,
            "content": "握手！把夜晚听成星海的人都是同类。",
            "rootId": vip_root["id"],
            "replyToUserId": vip_root["userId"],
        }, token=tokens[TEST_USER["username"]])
        call("POST", "/api/library/comments/%d/like" % vip_root["id"], token=tokens[TEST_USER["username"]])
        print("  [互动] 内测账号回复并点赞了歌曲 1 的乐评")

    # 列表回读校验
    check = call("GET", "/api/library/comments?songId=1&page=1&size=10", token=tokens[VIP_USER["username"]])
    data = check.get("data") or {}
    print("  歌曲 1 评论总数：%s（根评论 %s 条）" % (data.get("total"), len(data.get("records") or [])))


def verify(tokens):
    print("\n>> 校验账号状态")
    vip = call("GET", "/api/user/vip/status", token=tokens[VIP_USER["username"]])["data"]
    print("  vip_member      : vipType=%s level=%s active=%s remainingDays=%s isTester=%s"
          % (vip.get("vipType"), vip.get("level"), vip.get("active"), vip.get("remainingDays"), vip.get("isTester")))
    svip = call("GET", "/api/user/vip/status", token=tokens[SVIP_USER["username"]])["data"]
    print("  svip_member     : vipType=%s level=%s active=%s remainingDays=%s"
          % (svip.get("vipType"), svip.get("level"), svip.get("active"), svip.get("remainingDays")))
    tester = call("GET", "/api/user/vip/status", token=tokens[TEST_USER["username"]])["data"]
    print("  internal_test   : vipType=%s active=%s remainingDays=%s isTester=%s"
          % (tester.get("vipType"), tester.get("active"), tester.get("remainingDays"), tester.get("isTester")))
    if not vip.get("active") or vip.get("isTester"):
        raise RuntimeError("VIP 账号状态异常")
    if not svip.get("active") or svip.get("level") != 2:
        raise RuntimeError("SVIP 账号状态异常")
    if not tester.get("isTester"):
        raise RuntimeError("内测账号 role=TESTER 未生效")

    # 内测续费测试通道冒烟：免费续 1 天，然后用 SQL 把到期时间恢复到 365 天，避免影响演示观感
    renewed = call("POST", "/api/user/vip/test/renew", {"days": 1}, token=tokens[TEST_USER["username"]])["data"]
    print("  内测免费续费 1 天：remainingDays=%s" % renewed.get("remainingDays"))
    apply_db_state(TEST_USER)
    reset = call("GET", "/api/user/vip/status", token=tokens[TEST_USER["username"]])["data"]
    print("  内测演示天数已复位：remainingDays=%s" % reset.get("remainingDays"))


def main():
    parser = argparse.ArgumentParser(description="创建 VIP / 内测演示账号")
    parser.add_argument("--skip-forum-demo", action="store_true", help="不写入论坛演示评论")
    args = parser.parse_args()

    print("=" * 74)
    print("幻乐 Fantasy Music · 演示账号初始化")
    print("=" * 74)

    tokens = ensure_vip_accounts()
    verify(tokens)
    print("\n>> 复位普通演示账号")
    normalize_plain_demo_account()
    if not args.skip_forum_demo:
        seed_forum_demo(tokens)

    print("\n" + "=" * 74)
    print("完成。演示账号如下（仅供本机测试使用）：")
    print("  普通账号（已有） : fantasy        / fantasy123")
    print("  普通 VIP（2 天） : vip_member     / vip123456")
    print("  超级 SVIP（365天）: svip_member    / svip123456")
    print("  内测账号         : internal_test  / test123456")
    print("  歌手账号         : artist_demo    / artist123456")
    print("  内测账号进入「我的 → 个人中心」页面最下方，可使用「VIP 续费测试」免费续费或模拟过期。")
    print("  歌手账号已开通音乐人身份，登录后进「创作者中心」可看数据看板 / 发布作品；")
    print("  账号对应的歌手主页：/artist/<singerId>（艺名「拾光旅人」，资料在创作者中心维护）。")
    print("=" * 74)


if __name__ == "__main__":
    main()
