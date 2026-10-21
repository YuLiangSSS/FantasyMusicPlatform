# -*- coding: utf-8 -*-
"""在需求表中追加「构建平台专属手机应用（Web内嵌）」Epic 下的 Feature/Story/Task

说明：这些编号是开发侧规划的占位编号（71187001+），
在华为云 CodeArts 网站上创建真实工作项后，可把编号替换成平台生成的编号。
"""
import os
import sys
from copy import copy
from datetime import datetime

import openpyxl

sys.stdout.reconfigure(encoding="utf-8")
BASE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
XLSX = os.path.join(BASE, "docs", "需求任务清单.xlsx")

EPIC_ID = 71180893
NOW = datetime.now().strftime("%Y/%m/%d %H:%M:%S")

APP_NOTE = "开发侧新增规划（网站创建后请替换为真实编号），实现见 frontend/android 与 docs/移动端安装与局域网访问说明.md"

ITEMS = [
    # ---------------- Feature 1 ----------------
    dict(type="Feature", id=71187001, parent=EPIC_ID, title="移动端容器与局域网接入",
         desc="作为移动端用户，我希望安装一个独立的幻乐 App，并通过局域网访问电脑上的服务，以便于在手机上随时听歌、收藏与管理歌单。"),
    dict(type="Story", id=71187011, parent=71187001, title="App 容器搭建",
         desc="作为移动端用户，我想要一个可安装的原生容器承载前端页面，以便于获得接近原生的启动速度、状态栏与返回键体验。"),
    dict(type="Task", id=71187012, parent=71187011, title="引入 Capacitor 并生成 Android 工程，打通 Web 构建产物到 APK 的链路",
         desc="集成 Capacitor 8，生成 android 工程，配置 appId=com.fantasy.music，执行 cap sync 将 dist 同步进 assets/public。"),
    dict(type="Task", id=71187013, parent=71187011, title="前端移动端构建改造：相对资源路径、Hash 路由、运行时 API 基地址",
         desc="新增 vite build --base=./ 的移动端构建脚本；原生环境切换 hash 路由；axios baseURL 改为运行时读取 localStorage 中的服务器地址。"),
    dict(type="Task", id=71187014, parent=71187011, title="Android 清单配置：网络权限、明文流量、竖屏与返回键",
         desc="AndroidManifest 增加 usesCleartextTraffic、network_security_config、screenOrientation=portrait；Capacitor App 插件监听返回键。"),

    # ---------------- Feature 1 / Story 2 ----------------
    dict(type="Story", id=71187015, parent=71187001, title="服务器连接与局域网访问",
         desc="作为移动端用户，我想要在 App 里填写电脑的局域网地址并检测连通性，以便于换网络后自行切换服务器而无需重新安装。"),
    dict(type="Task", id=71187016, parent=71187015, title="首启「服务器地址」引导页与连通性检测",
         desc="新增 /setup 页面：输入 http://IP:8080，调用 /api/meta/config 探活，成功后写入 localStorage 并跳转首页。"),
    dict(type="Task", id=71187017, parent=71187015, title="局域网 IP 探测与 Windows 防火墙放行脚本",
         desc="scripts/lan-info.ps1 列出 IPv4 并自检 8080；scripts/open-firewall.ps1 以管理员身份放行 TCP 8080（专用网络）。"),
    dict(type="Task", id=71187018, parent=71187015, title="服务器不可达的统一提示、重试与设置入口",
         desc="请求失败时提示服务器地址与网络检查；个人中心新增「移动端设置」，可查看并修改当前服务器地址。"),

    # ---------------- Feature 2 ----------------
    dict(type="Feature", id=71187002, parent=EPIC_ID, title="签名打包与移动端体验",
         desc="作为课程验收者，我希望拿到一个已签名、可直接安装的 APK，并且界面在手机上显示正常，以便于在真机上演示完整听歌流程。"),
    dict(type="Story", id=71187021, parent=71187002, title="签名与 APK 打包",
         desc="作为开发者，我想要一套可重复执行的签名打包流程，以便于每次改完前端都能产出可直接安装的安装包。"),
    dict(type="Task", id=71187022, parent=71187021, title="生成 release 签名证书并配置 signingConfig",
         desc="使用 keytool 生成 fantasy-release.jks（RSA2048），keystore.properties 提供密码，app/build.gradle 配置 signingConfigs.release。"),
    dict(type="Task", id=71187023, parent=71187021, title="构建已签名 APK 并校验签名、包名与权限",
         desc="执行 gradlew assembleRelease，使用 apksigner verify 与 aapt2 dump badging 校验签名版本、包名 com.fantasy.music、版本号与权限。"),
    dict(type="Task", id=71187024, parent=71187021, title="输出安装包与安装说明文档",
         desc="APK 复制到 mobile/dist/幻乐-FantasyMusic-v1.0.0.apk；docs 中补充安装、局域网访问与重新打包说明。"),

    # ---------------- Feature 2 / Story 4 ----------------
    dict(type="Story", id=71187031, parent=71187002, title="移动端 UI 与交互适配",
         desc="作为移动端用户，我希望页面在手机小屏上排版正常、按钮好点、返回键符合直觉，以便于顺畅地浏览与播放。"),
    dict(type="Task", id=71187032, parent=71187031, title="应用图标与启动屏（自适应图标 + Splash）",
         desc="脚本生成 5 档 mipmap 图标与 drawable 启动屏，配置 adaptive-icon 深色背景，启动屏展示品牌标识。"),
    dict(type="Task", id=71187033, parent=71187031, title="移动端响应式与刘海屏安全区适配",
         desc="使用 env(safe-area-inset-*) 适配刘海与手势条；补充小屏断点；压缩迷你播放器与首页栅格，禁用页面回弹。"),
    dict(type="Task", id=71187034, parent=71187031, title="返回键、状态栏与全屏播放器交互适配",
         desc="返回键优先关闭全屏播放器/队列，其次返回上一页，首页再按退出 App；状态栏深色背景与页面配色统一。"),
]


def indent_for(kind):
    return {"Feature": "    ", "Story": "        ", "Task": "            "}[kind]


def main():
    wb = openpyxl.load_workbook(XLSX)
    ws = wb.worksheets[0]
    header_row = 1
    style_rows = {"Feature": 4, "Story": 5, "Task": 6}

    existing_ids = set()
    for row in range(2, ws.max_row + 1):
        raw = ws.cell(row=row, column=3).value
        if isinstance(raw, (int, float)):
            existing_ids.add(int(raw))
        elif isinstance(raw, str) and raw.startswith("="):
            digits = "".join(ch if ch.isdigit() else " " for ch in raw).split()
            if digits:
                existing_ids.add(int(digits[-1]))

    start_row = ws.max_row + 1
    added = 0
    for item in ITEMS:
        if item["id"] in existing_ids:
            print("已存在，跳过：", item["id"])
            continue
        row = start_row + added
        src_row = style_rows[item["type"]]
        values = {
            1: item["type"],
            2: indent_for(item["type"]) + item["title"],
            3: item["id"],
            4: item["parent"],
            7: 1.0,
            8: "中",
            9: "一般",
            10: "已完成",
            11: item.get("desc", ""),
            14: APP_NOTE,
            17: 0.0,
            18: 0.0,
            19: 3 if item["type"] == "Story" else None,
            20: 0.0,
            21: "梁涵禹",
            23: "梁涵禹",
            25: NOW,
            26: NOW,
            27: NOW if item["type"] != "Feature" else None,
            30: float(item["id"]),
        }
        for col in range(1, 32):
            cell = ws.cell(row=row, column=col)
            src = ws.cell(row=src_row, column=col)
            if src.has_style:
                cell._style = copy(src._style)
            if col in values:
                cell.value = values[col]
        added += 1
        print("追加 %-7s %-6d %s" % (item["type"], item["id"], item["title"]))

    # Epic 状态置为已完成
    for row in range(2, ws.max_row + 1):
        raw = ws.cell(row=row, column=3).value
        if isinstance(raw, str) and str(EPIC_ID) in raw:
            ws.cell(row=row, column=10).value = "已完成"
            print("Epic 状态更新：", ws.cell(row=row, column=2).value)
            break

    wb.save(XLSX)
    print("\n共追加 %d 行，已保存 %s" % (added, XLSX))


if __name__ == "__main__":
    main()
