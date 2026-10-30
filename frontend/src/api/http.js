import axios from 'axios'
import { getApiBase } from '@/utils/platform'

const TOKEN_KEY = 'fantasy_token'

export const http = axios.create({
  baseURL: (getApiBase() || '') + '/api',
  timeout: 15000
})

/** 原生 App 中修改服务器地址后，刷新 axios 的 baseURL */
export function refreshApiBase() {
  http.defaults.baseURL = (getApiBase() || '') + '/api'
}

export function getToken() {
  return localStorage.getItem(TOKEN_KEY) || ''
}

export function setToken(token) {
  if (token) localStorage.setItem(TOKEN_KEY, token)
  else localStorage.removeItem(TOKEN_KEY)
}

http.interceptors.request.use((config) => {
  const token = getToken()
  if (token) config.headers.Authorization = `Bearer ${token}`
  // 记下「这次请求用的是哪个 token」，401 时用来判断它是不是当前会话
  config.__authToken = token
  return config
})

http.interceptors.response.use(
  (response) => {
    const body = response.data
    if (body && typeof body === 'object' && 'code' in body) {
      if (body.code === 200) return body.data
      const err = new Error(body.message || '请求失败')
      err.code = body.code
      if (body.code === 401) handleUnauthorized(response.config?.__authToken)
      if (body.code === 403 && typeof body.message === 'string' && body.message.includes('封禁') && getToken()) {
        window.dispatchEvent(new CustomEvent('fantasy:banned', { detail: body.message }))
      }
      return Promise.reject(err)
    }
    return body
  },
  (error) => {
    const status = error.response?.status
    const bodyMessage = error.response?.data?.message
    const message = bodyMessage || (status === 401 ? '登录状态已失效，请重新登录' : '网络异常，请稍后再试')
    if (status === 401) handleUnauthorized(error.config?.__authToken)
    // 网关封禁拦截：已登录用户被 403 封禁时实时踢到申诉页（body 与 HTTP 状态两种形态都覆盖）
    if (status === 403 && typeof message === 'string' && message.includes('封禁') && getToken()) {
      window.dispatchEvent(new CustomEvent('fantasy:banned', { detail: message }))
    }
    const err = new Error(message)
    err.code = status
    return Promise.reject(err)
  }
)

/** 1.5 秒内只处理一次 401：并发请求一起失败时不该叠多条提示、多压一条历史记录 */
let lastUnauthorizedAt = 0

function handleUnauthorized(usedToken) {
  const current = getToken()
  // 没登录态的 401（比如登录页密码错）不需要清理会话
  if (!current) return
  // 旧会话的 401 迟到时不能动新会话：用户在会话过期后重新登录，页面已经拿到新 token，
  // 这时上一个会话的慢请求返回 401，若无条件清 token 就会把刚登录的用户又踢回登录页
  if (usedToken && usedToken !== current) return
  const now = Date.now()
  if (now - lastUnauthorizedAt < 1500) return
  lastUnauthorizedAt = now
  setToken('')
  localStorage.removeItem('fantasy_user')
  // 原生 App 用 hash 路由，pathname 恒为 '/'，所以两条都要判断，否则停在登录页也会被反复弹提示
  const atLogin = window.location.pathname.startsWith('/login')
    || window.location.hash.startsWith('#/login')
  if (!atLogin) {
    window.dispatchEvent(new CustomEvent('fantasy:unauthorized'))
  }
}

export default http
