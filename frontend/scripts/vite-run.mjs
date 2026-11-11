/**
 * Vite 启动包装器：先切换到项目的真实路径，再启动 Vite CLI。
 *
 * 背景：Windows 上桌面目录常常是 Junction，例如
 *   C:\Users\<user>\Desktop -> D:\Users\<user>\Desktop
 * 如果直接执行 `npm run dev`，Vite 会以 C 盘 Junction 路径作为 root，而模块 realpath
 * 在 D 盘，开发服务器会把 /src/main.js 当静态文件返回（不重写裸模块），浏览器报
 * "Failed to resolve module specifier vue"，页面白屏。
 *
 * 这里用 realpathSync 切到真实目录后再启动，C 盘/真实盘都能正常工作；
 * 普通非 Junction 路径下 realpath 不变，行为与直接执行 vite 完全一致。
 */
import { realpathSync } from 'node:fs'
import { spawn } from 'node:child_process'
import path from 'node:path'

const realCwd = realpathSync(process.cwd())
const viteBin = path.join(realCwd, 'node_modules', 'vite', 'bin', 'vite.js')

const child = spawn(process.execPath, [viteBin, ...process.argv.slice(2)], {
  cwd: realCwd,
  stdio: 'inherit',
  env: process.env
})

child.on('error', (error) => {
  console.error('[vite-run] 启动失败：', error.message)
  process.exit(1)
})

child.on('exit', (code) => {
  process.exit(code == null ? 0 : code)
})
