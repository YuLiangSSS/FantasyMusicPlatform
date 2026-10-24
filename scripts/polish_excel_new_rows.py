# -*- coding: utf-8 -*-
"""微调补录 Story/Task 行高与换行，保证长标题/描述在 Excel 中可读（可重复执行）"""
import os
import re

import openpyxl
from openpyxl.styles import Alignment

BASE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
XLSX = os.path.join(BASE, "docs", "需求任务清单.xlsx")
NEW_IDS = {71188101, 71188102, 71188103, 71188104, 71188105, 71188106}


def parse_id(value):
    if value is None:
        return None
    if isinstance(value, (int, float)):
        return int(value)
    text = str(value)
    if text.startswith("="):
        nums = re.findall(r"(\d{6,})", text)
        return int(nums[-1]) if nums else None
    try:
        return int(float(text))
    except ValueError:
        return None


wb = openpyxl.load_workbook(XLSX)
ws = wb.worksheets[0]
count = 0
for row in range(2, ws.max_row + 1):
    if parse_id(ws.cell(row=row, column=3).value) in NEW_IDS:
        ws.row_dimensions[row].height = 42
        for col in (2, 11):
            cell = ws.cell(row=row, column=col)
            cell.alignment = Alignment(
                horizontal="left", vertical="center", wrap_text=True,
                shrink_to_fit=False, indent=cell.alignment.indent
            )
        count += 1
wb.save(XLSX)
print("已调整补录行样式：%d 行，%s" % (count, XLSX))
