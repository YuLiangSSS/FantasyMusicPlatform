/**
 * 开发脚本共用的浏览器启动器。
 *
 * 本机可能只装了 Chrome，也可能只有 Windows 自带的 Edge —— 所以不再在脚本里写死
 * `C:/Program Files/Google/Chrome/Application/chrome.exe`，改为按顺序探测：
 * 环境变量 CHROME_PATH → Chrome（x64 / x86 / 用户目录）→ Edge（x64 / x86）。
 */
import { existsSync } from 'node:fs'
import { chromium } from 'playwright-core'

const CANDIDATES = [
  process.env.CHROME_PATH,
  'C:/Program Files/Google/Chrome/Application/chrome.exe',
  'C:/Program Files (x86)/Google/Chrome/Application/chrome.exe',
  process.env.LOCALAPPDATA ? `${process.env.LOCALAPPDATA}/Google/Chrome/Application/chrome.exe` : null,
  'C:/Program Files/Microsoft/Edge/Application/msedge.exe',
  'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe'
].filter(Boolean)

/** 返回第一个存在的 Chromium 内核浏览器路径；都找不到时给出明确提示 */
export function resolveChromium() {
  const found = CANDIDATES.find((path) => existsSync(path))
  if (found) return found
  throw new Error(
    '未找到可用的 Chrome / Edge，请安装其中之一，或设置环境变量 CHROME_PATH 指向浏览器可执行文件。\n' +
      '已尝试：\n  ' + CANDIDATES.join('\n  ')
  )
}

/** 统一入口：默认无头启动，其余参数可覆盖 */
export function launchBrowser(options = {}) {
  return chromium.launch({ executablePath: resolveChromium(), headless: true, ...options })
}
