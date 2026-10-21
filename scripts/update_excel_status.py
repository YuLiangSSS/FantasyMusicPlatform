# -*- coding: utf-8 -*-
"""同步 docs/需求任务清单.xlsx 中的状态列

规则：
- 完成的 Task -> 已完成
- Story 下所有 Task 完成 -> Story 已完成
- Feature 下所有 Story 完成 -> Feature 已完成；仅部分完成 -> Feature 处理中
"""
import os
import sys

import openpyxl

BASE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
XLSX = os.path.join(BASE, "docs", "需求任务清单.xlsx")

# 本阶段完成的工作项编号
DONE_TASKS = {
    # 注册&登录
    71180677, 71180678, 71180679, 71180680,
    # 个人资料管理
    71180687, 71180689, 71180691,
    # 热门推荐&新歌首发
    71180709, 71180710, 71180711,
    # 搜索功能
    71180705, 71180706, 71180707,
    # 播放流程控制
    71180714, 71180715, 71180716,
    # 滚动歌词
    71180720, 71180721, 71180722,
    # 收藏音乐
    71180735, 71180736,
    # 歌单管理
    71180731, 71180732, 71180733, 71180734, 71185911, 71185912, 71185913, 71185914,
    # 定时关闭
    71180777, 71180778,
    # 迷你播放条
    71180779, 71180780,
}

DONE_STORIES = {
    71180675,  # 注册&登录
    71180676,  # 个人资料管理
    71180696,  # 热门推荐&新歌首发
    71180697,  # 搜索功能
    71180712,  # 播放流程控制
    71180713,  # 滚动歌词
    71180726,  # 收藏音乐
    71180727,  # 歌单管理
    71180767,  # 定时关闭
    71180769,  # 迷你播放条
}

DONE_FEATURES = {
    71180672,  # 沉浸式音乐播放器
    71180673,  # 用户收藏&歌单管理
}

DOING_FEATURES = {
    71180670,  # 用户账户管理系统
    71180671,  # 音乐探索与搜索系统
    71180763,  # 高级音频管理功能
}

COL_TYPE = 1
COL_TITLE = 2
COL_ID = 3
COL_STATUS = 10
COL_PARENT = 4


def parse_id(value):
    """编号列可能是 HYPERLINK 公式，需要从中提取数字"""
    if value is None:
        return None
    if isinstance(value, (int, float)):
        return int(value)
    text = str(value)
    if text.startswith("="):
        # =HYPERLINK("https://.../71180893","71180893")
        import re
        numbers = re.findall(r"(\d{6,})", text)
        return int(numbers[-1]) if numbers else None
    try:
        return int(float(text))
    except ValueError:
        return None


def main():
    if not os.path.exists(XLSX):
        print("未找到", XLSX)
        sys.exit(1)
    wb = openpyxl.load_workbook(XLSX)
    ws = wb.worksheets[0]
    print("工作表：", ws.title, "行数：", ws.max_row)

    # 建立 编号 -> 行号 映射
    id_rows = {}
    for row in range(2, ws.max_row + 1):
        item_id = parse_id(ws.cell(row=row, column=COL_ID).value)
        if item_id is not None:
            id_rows[item_id] = row

    changed = {"task": 0, "story": 0, "feature": 0}
    missing = []

    def set_status(item_id, status, kind):
        row = id_rows.get(item_id)
        if row is None:
            missing.append((item_id, kind))
            return
        cell = ws.cell(row=row, column=COL_STATUS)
        if cell.value != status:
            cell.value = status
            changed[kind] += 1
        title = ws.cell(row=row, column=COL_TITLE).value or ""
        print("  %-8s %-10s %s" % (kind, status, str(title).strip()))

    for task_id in sorted(DONE_TASKS):
        set_status(task_id, "已完成", "task")
    for story_id in sorted(DONE_STORIES):
        set_status(story_id, "已完成", "story")
    for feature_id in sorted(DONE_FEATURES):
        set_status(feature_id, "已完成", "feature")
    for feature_id in sorted(DOING_FEATURES):
        set_status(feature_id, "处理中", "feature")

    if missing:
        print("\n未找到的编号：", missing)

    wb.save(XLSX)
    print("\n已写入 %s" % XLSX)
    print("变更统计：Task %d，Story %d，Feature %d" % (changed["task"], changed["story"], changed["feature"]))

    # 校验：打印已完成/处理中的工作项
    print("\n校验（已完成 / 处理中）：")
    for row in range(2, ws.max_row + 1):
        status = ws.cell(row=row, column=COL_STATUS).value
        if status in ("已完成", "处理中"):
            kind = ws.cell(row=row, column=COL_TYPE).value
            title = str(ws.cell(row=row, column=COL_TITLE).value).strip()
            print("  [%s] %s - %s" % (status, kind, title[:40]))


if __name__ == "__main__":
    main()
