import { Capacitor } from '@capacitor/core'

const API_BASE_KEY = 'fantasy_api_base'

/** 打包内置的服务器地址（来自 .env.mobile 的 VITE_DEFAULT_API_BASE），Web 端不使用 */
const DEFAULT_API_BASE = normalizeBase(import.meta.env.VITE_DEFAULT_API_BASE)

/** 是否禁用「修改服务器地址」：打包时 VITE_LOCK_API_BASE=true 即锁定（release 版 APK 用） */
const API_BASE_LOCKED = /^(1|true|yes|on)$/i.test(String(import.meta.env.VITE_LOCK_API_BASE || '').trim())

function normalizeBase(value) {
  return String(value || '').trim().replace(/\/+$/, '')
}

let warned = false

function warnOnce(message) {
  if (warned) return
  warned = true
  console.warn('[服务器地址] ' + message)
}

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

/**
 * 服务器地址是否被锁定：只有在原生 App 且打包时设了 VITE_LOCK_API_BASE 才为 true。
 * Web 端永远为 false（走同源代理，本来就没有可改的地址）。
 * 锁了却没配内置地址时自动退回手动配置，避免把 App 锁成打不开的状态。
 */
export function isApiBaseLocked() {
  const locked = isNative() && API_BASE_LOCKED && !!DEFAULT_API_BASE
  if (isNative() && API_BASE_LOCKED && !DEFAULT_API_BASE) {
    warnOnce('VITE_LOCK_API_BASE=true 但 VITE_DEFAULT_API_BASE 为空，已退回手动配置服务器地址')
  }
  return locked
}

/** 打包内置的服务器地址（原生环境且配置了才有值） */
export function getDefaultApiBase() {
  return isNative() ? DEFAULT_API_BASE : ''
}

/**
 * 原生环境返回当前服务器地址（不含 /api），Web 环境返回空串（走同源代理）。
 * 锁定后一律用打包内置的地址，忽略用户在本地改过的值。
 */
export function getApiBase() {
  if (!isNative()) return ''
  if (isApiBaseLocked()) return DEFAULT_API_BASE
  const saved = normalizeBase(localStorage.getItem(API_BASE_KEY))
  return saved || DEFAULT_API_BASE
}

export function setApiBase(base) {
  // 锁定后不再写入：即使旧版存过别的地址，getApiBase 也不会用它
  if (isApiBaseLocked()) return
  localStorage.setItem(API_BASE_KEY, normalizeBase(base))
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
  const target = normalizeBase(base)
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
