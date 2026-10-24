# -*- coding: utf-8 -*-
"""同步本轮已实现功能到需求任务清单（docs/需求任务清单.xlsx）

规则（用户要求）：
1. 本轮已实现/已验收的 Feature/Story/Task 状态改为「已解决」，整行（A~AE）背景标红；
2. 在 VIP 会员与支付体系 Feature 下补录「VIP 过期提醒与续费弹窗」Story + 若干 Task（用户补充需求，之前未录入），
   同样标为已解决并整行标红；
3. 不改变未实现的其它工作项；如需把整表所有「新建/进行中」都置为已解决，可加 `--all-unfinished`。

用法：
    python scripts/update_excel_vip_forum_import.py --dry-run   # 预览
    python scripts/update_excel_vip_forum_import.py             # 写入（自动备份）
    python scripts/update_excel_vip_forum_import.py --all-unfinished
"""
import argparse
import os
import re
import shutil
import sys
from copy import copy
from datetime import datetime, timedelta, timezone

import openpyxl
from openpyxl.styles import Font, PatternFill

BASE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
XLSX = os.path.join(BASE, "docs", "需求任务清单.xlsx")
NOW = datetime.now(timezone(timedelta(hours=8))).strftime("%Y/%m/%d %H:%M:%S GMT+08:00")

# 本轮已实现（Feature / Story / Task 编号）
DONE_IDS = [
    # ---- VIP 会员与支付体系 ----
    71180867,  # Feature VIP会员与支付体系
    71181119,  # Story 购买与开通VIP
    71181120,  # Story VIP身份展示与鉴权
    71182788,  # Story 新用户 VIP 体验卡发放与限制
    71181157, 71181158, 71181159, 71181160, 71181161,
    71181167, 71181168, 71181169,
    71182790, 71182791, 71182792, 71182793, 71182794,
    # ---- 本地音乐导入（高级音频管理功能） ----
    71180763,  # Feature 高级音频管理功能（定时关闭/本地导入/迷你播放条 三个 Story 均已完成）
    71180768,  # Story 本地音乐导入
    71180781, 71180782,
    # ---- 歌曲论坛 / 查看&发表评论（音乐社区与互动） ----
    71180737,  # Story 查看&发表评论
    71180738, 71180739, 71180740,
]

# 补录的「VIP 过期提醒与续费弹窗」Story / Task（本地规划占位编号，未在 CodeArts 创建）
NEW_STORY_ID = 71188101
NEW_ITEMS = [
    dict(type="Story", id=NEW_STORY_ID, parent=71180867, title="VIP 过期提醒与续费弹窗",
         desc="作为用户，当我的 VIP 会员过期后，我希望应用主动提醒我续费，并在确认后直接打开支付窗口，以便于快速恢复会员权益。"),
    dict(type="Task", id=71188102, parent=NEW_STORY_ID,
         title="后端 VIP 状态接口返回过期标记、已过期天数与剩余天数，供前端判断是否需要弹出续费提醒",
         desc="GET /api/user/vip/status 返回 vipType、vipExpireTime、active、expired、remainingDays、expiredDays，前端据此判断过期状态。"),
    dict(type="Task", id=71188103, parent=NEW_STORY_ID,
         title="前端全局检测 VIP 过期：登录/刷新后判断到期时间，已过期时弹出「VIP 已过期，是否立即续费？」确认弹窗",
         desc="App 启动、登录成功、支付完成与个人主页刷新时检测；同一登录会话只主动提示一次，用户选择「暂不」后不再打扰。"),
    dict(type="Task", id=NEW_STORY_ID + 3, parent=NEW_STORY_ID,
         title="点击弹窗「是，去续费」直接打开模拟支付窗口（选择套餐 → 完成支付），支付成功后实时刷新 VIP 状态、铭牌与到期时间",
         desc="复用 VIP 充值中心的套餐/订单/模拟支付流程，不接真实支付接口；支付成功后同步刷新 Pinia 用户状态与全局 VIP 铭牌。"),
    dict(type="Task", id=NEW_STORY_ID + 4, parent=NEW_STORY_ID,
         title="移动端适配：过期提醒与支付弹窗在小屏上采用底部弹出、近全屏布局，并适配刘海屏/手势条安全区",
         desc="max-width:640px 时弹窗贴底、按钮全宽、触控区域 ≥40px，使用 env(safe-area-inset-bottom) 适配全面屏。"),
    dict(type="Task", id=NEW_STORY_ID + 5, parent=NEW_STORY_ID,
         title="内测账号提供「VIP 续费测试」面板（免费续费任意天数 / 模拟过期），用于验收过期提醒与续费流程",
         desc="仅 role=TESTER 的内测账号在个人主页最下方可见；免费续费 1~3650 天任意时长，并可一键模拟过期以触发过期提醒弹窗。"),
]

RED_FILL = PatternFill(fill_type="solid", fgColor="FFFFC7CE")
RED_FONT = Font(bold=True, color="FF9C0006")
STATUS_COL = 10
TITLE_COL = 2
ID_COL = 3
PARENT_COL = 4
MAX_COL = 31

COL_ALIASES = {
    "type": 1, "title": 2, "id": 3, "parent": 4, "priority_order": 7, "priority": 8,
    "importance": 9, "status": 10, "desc": 11, "note": 14, "est": 17, "actual": 18,
    "story_point": 19, "finish": 20, "owner": 21, "cc": 22, "creator": 23,
    "create_time": 25, "update_time": 26, "end_time": 27, "sort": 30,
}


def parse_id(value):
    if value is None:
        return None
    if isinstance(value, (int, float)):
        return int(value)
    text = str(value)
    if text.startswith("="):
        numbers = re.findall(r"(\d{6,})", text)
        return int(numbers[-1]) if numbers else None
    try:
        return int(float(text))
    except ValueError:
        return None


def id_rows(ws):
    mapping = {}
    for row in range(2, ws.max_row + 1):
        item_id = parse_id(ws.cell(row=row, column=ID_COL).value)
        if item_id is not None:
            mapping[item_id] = row
    return mapping


def fill_row_red(ws, row):
    for col in range(1, MAX_COL + 1):
        ws.cell(row=row, column=col).fill = RED_FILL
    status = ws.cell(row=row, column=STATUS_COL)
    status.font = RED_FONT


def mark_done(ws, row, set_times=True):
    ws.cell(row=row, column=STATUS_COL).value = "已解决"
    if set_times:
        ws.cell(row=row, column=COL_ALIASES["update_time"]).value = NOW
        ws.cell(row=row, column=COL_ALIASES["end_time"]).value = NOW
    fill_row_red(ws, row)


def insert_new_items(ws):
    mapping = id_rows(ws)
    if NEW_STORY_ID in mapping:
        print("补录 Story %d 已存在，跳过插入" % NEW_STORY_ID)
        return 0

    vip_last_task_row = mapping[71182794]  # VIP 体验卡 Story 的最后一个 Task
    story_src = mapping[71181119]          # Story 样式来源
    task_src = mapping[71182790]           # Task 样式来源
    template_styles = {}
    for col in range(1, MAX_COL + 1):
        template_styles[("Story", col)] = copy(ws.cell(row=story_src, column=col)._style)
        template_styles[("Task", col)] = copy(ws.cell(row=task_src, column=col)._style)
    after_row = vip_last_task_row
    ws.insert_rows(after_row + 1, len(NEW_ITEMS))

    for offset, item in enumerate(NEW_ITEMS):
        row = after_row + 1 + offset
        for col in range(1, MAX_COL + 1):
            ws.cell(row=row, column=col)._style = copy(template_styles[(item["type"], col)])
        values = {
            "type": item["type"],
            "title": ("        " if item["type"] == "Story" else "            ") + item["title"],
            "id": item["id"],
            "parent": item["parent"],
            "priority_order": 1.0,
            "priority": "中",
            "importance": "一般",
            "status": "已解决",
            "desc": item.get("desc", "作为 <用户角色>\n\n我想要 <结果>\n\n以便于 <目的>"),
            "note": "用户补充需求（本地补录，编号为开发规划占位，未在 CodeArts 创建）",
            "est": 0.0,
            "actual": 0.0,
            "story_point": 1.0 if item["type"] == "Story" else "",
            "finish": 0.0,
            "owner": "梁涵禹",
            "cc": "梁涵禹",
            "creator": "梁涵禹",
            "create_time": NOW,
            "update_time": NOW,
            "end_time": NOW,
            "sort": float(item["id"]),
        }
        for key, value in values.items():
            ws.cell(row=row, column=COL_ALIASES[key]).value = value
        ws.cell(row=row, column=5).value = ""
        ws.cell(row=row, column=6).value = ""
        ws.cell(row=row, column=12).value = ""
        ws.cell(row=row, column=15).value = ""
        ws.cell(row=row, column=16).value = ""
        ws.cell(row=row, column=28).value = ""
        ws.cell(row=row, column=29).value = ""
        ws.cell(row=row, column=31).value = ""
        fill_row_red(ws, row)
        print("  补录 %-6s %-9s %s" % (item["type"], item["id"], item["title"][:46]))
    return len(NEW_ITEMS)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--dry-run", action="store_true", help="只预览不写入")
    parser.add_argument("--all-unfinished", action="store_true",
                        help="额外把所有仍为「新建/进行中」的工作项也置为已解决（默认不开启）")
    args = parser.parse_args()

    if not os.path.exists(XLSX):
        print("未找到", XLSX)
        sys.exit(1)

    backup = XLSX.replace(".xlsx", ".before-update-%s.xlsx" % datetime.now().strftime("%Y%m%d-%H%M%S"))
    if not args.dry_run:
        shutil.copyfile(XLSX, backup)
        print("已备份原表：", os.path.basename(backup))

    wb = openpyxl.load_workbook(XLSX)
    ws = wb.worksheets[0]
    links_before = sum(1 for row in range(2, ws.max_row + 1)
                       if isinstance(ws.cell(row=row, column=ID_COL).value, str)
                       and ws.cell(row=row, column=ID_COL).value.startswith("=HYPERLINK"))

    print("工作表：%s，原行数：%d" % (ws.title, ws.max_row))
    print("\n>> 补录 VIP 过期提醒 Story/Task")
    inserted = insert_new_items(ws)

    mapping = id_rows(ws)
    print("\n>> 标记本轮已实现工作项为「已解决」并整行标红")
    missing = []
    changed = 0
    for item_id in DONE_IDS:
        row = mapping.get(item_id)
        if row is None:
            missing.append(item_id)
            continue
        mark_done(ws, row)
        changed += 1
        kind = ws.cell(row=row, column=1).value
        title = str(ws.cell(row=row, column=TITLE_COL).value or "").strip()
        print("  [%s] %-9s %s" % (kind, item_id, title[:52]))

    if args.all_unfinished:
        print("\n>> 额外：把所有「新建/进行中」也置为已解决")
        for row in range(2, ws.max_row + 1):
            status = ws.cell(row=row, column=STATUS_COL).value
            if status in ("新建", "进行中"):
                mark_done(ws, row)
                changed += 1
                print("  [%s] %-9s %s" % (ws.cell(row=row, column=1).value,
                                          parse_id(ws.cell(row=row, column=ID_COL).value),
                                          str(ws.cell(row=row, column=TITLE_COL).value or "").strip()[:48]))

    if missing:
        print("\n警告：以下编号在表中未找到：", missing)

    if args.dry_run:
        print("\n[dry-run] 未写入文件。预计变更 %d 个工作项 + 补录 %d 行。" % (changed, inserted))
        return

    wb.save(XLSX)

    # ---------------- 保存后校验 ----------------
    print("\n>> 保存后校验")
    wb2 = openpyxl.load_workbook(XLSX)
    ws2 = wb2.worksheets[0]
    mapping2 = id_rows(ws2)
    problems = []
    for item_id in DONE_IDS + [item["id"] for item in NEW_ITEMS]:
        row = mapping2.get(item_id)
        if row is None:
            problems.append("缺少编号 %s" % item_id)
            continue
        if ws2.cell(row=row, column=STATUS_COL).value != "已解决":
            problems.append("%s 状态不是已解决" % item_id)
        try:
            fg = ws2.cell(row=row, column=1).fill.fgColor.rgb
            if str(fg).upper() not in ("FFFFC7CE", "00FFC7CE"):
                problems.append("%s 行背景不是红色（%s）" % (item_id, fg))
        except Exception:
            problems.append("%s 行背景色读取失败" % item_id)
    links_after = sum(1 for row in range(2, ws2.max_row + 1)
                      if isinstance(ws2.cell(row=row, column=ID_COL).value, str)
                      and ws2.cell(row=row, column=ID_COL).value.startswith("=HYPERLINK"))
    print("  行数：%d（新增 %d 行）" % (ws2.max_row, inserted))
    print("  编号 HYPERLINK 公式：%d -> %d（应保持不变）" % (links_before, links_after))
    print("  本轮已解决工作项：%d 个 + 补录 %d 条" % (changed, inserted))
    if links_before != links_after:
        problems.append("HYPERLINK 公式数量变化")
    if problems:
        print("\n校验发现问题：")
        for item in problems:
            print("  -", item)
        sys.exit(1)
    print("  校验通过：状态=已解决、整行背景=红色（FFFFC7CE）、原有公式完整。")
    print("\n已写入：", XLSX)


if __name__ == "__main__":
    main()
