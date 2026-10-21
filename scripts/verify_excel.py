# -*- coding: utf-8 -*-
"""校验需求表格状态更新结果"""
import os
import sys

import openpyxl

sys.stdout.reconfigure(encoding="utf-8")
BASE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
XLSX = os.path.join(BASE, "docs", "需求任务清单.xlsx")

wb = openpyxl.load_workbook(XLSX)
ws = wb.worksheets[0]
print("工作表：%s，行数：%d，列数：%d" % (ws.title, ws.max_row, ws.max_column))
print("表头：", [ws.cell(row=1, column=c).value for c in range(1, 11)])

counts = {}
for row in range(2, ws.max_row + 1):
    status = ws.cell(row=row, column=10).value or "空"
    kind = ws.cell(row=row, column=1).value
    counts[(kind, status)] = counts.get((kind, status), 0) + 1

print("\n状态统计：")
for (kind, status), count in sorted(counts.items(), key=lambda x: (str(x[0][0]), str(x[0][1]))):
    print("  %-8s %-8s %d" % (kind, status, count))

print("\n编号列是否保留 HYPERLINK 公式：", str(ws.cell(row=2, column=3).value)[:60])
print("\n已完成/处理中的 Story 与 Feature：")
for row in range(2, ws.max_row + 1):
    kind = ws.cell(row=row, column=1).value
    status = ws.cell(row=row, column=10).value
    if kind in ("Story", "Feature") and status in ("已完成", "处理中"):
        print("  [%s] %s - %s" % (status, kind, str(ws.cell(row=row, column=2).value).strip()[:36]))
