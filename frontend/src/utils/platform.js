import { Capacitor } from '@capacitor/core'

const API_BASE_KEY = 'fantasy_api_base'

/** 是否运行在原生 App 容器（Capacitor）中 */
export function isNative() {
  try {
    return Capacitor.isNativePlatform()
  } catch {
    return false
  }
}

export function currentPlatform() {
  try {
    return Capacitor.getPlatform()
  } catch {
    return 'web'
  }
}

/** 原生环境返回用户配置的服务器地址（不含 /api），Web 环境返回空串（走同源代理） */
export function getApiBase() {
  if (!isNative()) return ''
  const saved = localStorage.getItem(API_BASE_KEY) || ''
  return saved.trim().replace(/\/+$/, '')
}

export function setApiBase(base) {
  const normalized = String(base || '').trim().replace(/\/+$/, '')
  localStorage.setItem(API_BASE_KEY, normalized)
}

export function clearApiBase() {
  localStorage.removeItem(API_BASE_KEY)
}

/** 处理上传文件等由后端返回的相对地址（原生环境下需要拼接服务器地址） */
export function resolveAsset(url) {
  if (!url) return url
  if (/^(https?:|data:|blob:|file:)/i.test(url)) return url
  const base = getApiBase()
  if (!base) return url
  return base + (url.startsWith('/') ? url : '/' + url)
}

/**
 * 测试服务器连通性：调用 /api/meta/config
 * @returns {Promise<object>} 服务器返回的平台信息
 */
export async function testServer(base, timeoutMs = 6000) {
  const target = String(base || '').trim().replace(/\/+$/, '')
  if (!/^https?:\/\/.+/.test(target)) {
    throw new Error('请输入以 http:// 或 https:// 开头的完整地址')
  }
  const controller = new AbortController()
  const timer = setTimeout(() => controller.abort(), timeoutMs)
  try {
    const res = await fetch(target + '/api/meta/config', {
      signal: controller.signal,
      headers: { Accept: 'application/json' }
    })
    if (!res.ok) throw new Error(`服务器返回 HTTP ${res.status}`)
    const body = await res.json()
    if (body?.code === 200 && body.data) return body.data
    throw new Error(body?.message || '服务器返回数据异常')
  } catch (e) {
    if (e.name === 'AbortError') throw new Error('连接超时：请确认手机与电脑在同一 Wi-Fi，且防火墙已放行 8080 端口')
    throw new Error(e.message || '无法连接到服务器')
  } finally {
    clearTimeout(timer)
  }
}
